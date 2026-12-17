package cn.youth996.ui.telemetry;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import cn.youth996.ui.carcontrol.AcCoreBridge;

/**
 * Гибридный менеджер телеметрии автомобиля BYD (Push + Batch-Poll + Set).
 *
 * Реализация по архитектуре BYDMate:
 *   1. При старте загружает каталог FID прошивки (FIDMAP) и адаптирует адреса под модель авто.
 *   2. Выполняет начальный пакетный опрос (BATCH) всех параметров одним IPC/Socket-вызовом.
 *   3. Открывает постоянный PUSH-поток (SUB) с коалесцированием событий (200 мс) в демоне accore.
 *   4. Периодически доопрашивает не-пушевые и медленные FID (ACC, SOH, температуры ячеек ВВБ,
 *      режим BMS), а при недоступности пуша плавно переключается на полный пакетный опрос.
 *   5. Поддерживает отправку команд (writeCommand / writeFid) с разрешением FID из каталога.
 */
public final class BydTelemetryManager {

    private static final String TAG = "BydTelemetryManager";

    private static final long SLOW_POLL_INTERVAL_MS = 10_000L;
    private static final long FALLBACK_POLL_INTERVAL_MS = 2_400L;
    private static final long PUSH_STALE_MS = 6_000L;
    private static final long PUSH_RECONNECT_INITIAL_MS = 2_000L;
    private static final long PUSH_RECONNECT_MAX_MS = 15_000L;

    public interface TelemetryListener {
        void onTelemetryUpdated(BydVehicleSnapshot snapshot, String changedField);
    }

    public interface PushDiagnosticsCallback {
        void onResult(boolean streamAlive, int subscribedCount, int okCount, String report);
    }

    private static BydTelemetryManager sInstance;

    public static synchronized BydTelemetryManager get() {
        if (sInstance == null) {
            sInstance = new BydTelemetryManager();
        }
        return sInstance;
    }

    private static final long UI_NOTIFY_THROTTLE_MS = 300L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<TelemetryListener> listeners = new CopyOnWriteArrayList<>();
    private final Object snapshotLock = new Object();
    private final Object uiNotifyLock = new Object();
    private final BydVehicleSnapshot snapshot = new BydVehicleSnapshot();

    private volatile Context appContext;
    private volatile boolean running;
    private volatile boolean pushStreamAlive;
    private volatile BydFidCatalog.ResolvedTable resolvedTable = BydFidCatalog.resolve(null);
    private volatile Map<Integer, String> pushSubOutcomes = Collections.emptyMap();
    private volatile boolean catalogLoaded;
    private volatile boolean hybridDetected;
    private volatile boolean hybridChecked;

    private Thread pushThread;
    private volatile Socket activePushSocket;
    private ScheduledExecutorService pollExecutor;
    private volatile long lastPollMs;
    private volatile long lastSlowPollMs;

    private BydVehicleSnapshot pendingUiSnapshot;
    private String pendingUiChangedField;
    private boolean uiNotifyScheduled;
    private long lastUiDispatchMs;
    private final Runnable uiDispatchRunnable = this::flushUiNotification;

    private BydTelemetryManager() {
    }

    public synchronized void start(Context context) {
        if (context == null) {
            return;
        }
        this.appContext = context.getApplicationContext();
        if (running) {
            return;
        }
        running = true;

        pushThread = new Thread(this::pushLoop, "byd-telemetry-push");
        pushThread.setDaemon(true);
        pushThread.start();

        pollExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "byd-telemetry-poll");
            t.setDaemon(true);
            return t;
        });
        pollExecutor.scheduleWithFixedDelay(this::pollTick, 1500L, 2500L, TimeUnit.MILLISECONDS);
        Log.i(TAG, "BydTelemetryManager запущен");
    }

    public synchronized void stop() {
        running = false;
        pushStreamAlive = false;
        closeQuietly(activePushSocket);
        activePushSocket = null;
        if (pushThread != null) {
            pushThread.interrupt();
            pushThread = null;
        }
        if (pollExecutor != null) {
            pollExecutor.shutdownNow();
            pollExecutor = null;
        }
        synchronized (uiNotifyLock) {
            pendingUiSnapshot = null;
            pendingUiChangedField = null;
            uiNotifyScheduled = false;
        }
        mainHandler.removeCallbacks(uiDispatchRunnable);
        Log.i(TAG, "BydTelemetryManager остановлен");
    }

    public void addListener(TelemetryListener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(TelemetryListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public boolean hasListeners() {
        return !listeners.isEmpty();
    }

    public BydVehicleSnapshot getSnapshot() {
        synchronized (snapshotLock) {
            return snapshot.copy();
        }
    }

    public boolean isPushStreamAlive() {
        return pushStreamAlive;
    }

    public BydFidCatalog.ResolvedTable getResolvedTable() {
        return resolvedTable;
    }

    public void refreshNow() {
        final ScheduledExecutorService exec = pollExecutor;
        if (running && exec != null && !exec.isShutdown()) {
            exec.execute(() -> {
                Context ctx = appContext;
                if (ctx != null) {
                    ensureCatalogLoaded(ctx);
                    executeBatchPoll(ctx, resolvedTable.initialPollList, "MANUAL_BATCH");
                }
            });
        }
    }

    /** Быстрый опрос состояния обогрева сидений (водитель + пассажир, в т.ч. без push). */
    public void refreshSeatHeating(Context context) {
        if (context == null) {
            return;
        }
        final Context ctx = context.getApplicationContext();
        final ScheduledExecutorService exec = pollExecutor;
        Runnable task = () -> {
            ensureCatalogLoaded(ctx);
            List<BydFidSpec.Resolved> list = new ArrayList<>(4);
            String[] fields = {"seatDriverState", "seatPassengerState", "seatHeatDriver", "seatHeatPassenger"};
            for (String f : fields) {
                BydFidSpec.Resolved r = resolvedTable.byField.get(f);
                if (r != null) {
                    list.add(r);
                }
            }
            if (!list.isEmpty()) {
                executeBatchPoll(ctx, list, "SEAT_POLL");
            }
        };
        if (running && exec != null && !exec.isShutdown()) {
            exec.execute(task);
        } else {
            new Thread(task, "byd-seat-poll").start();
        }
    }

    public void writeCommand(
            Context context,
            BydFidCatalog.WriteKey key,
            int value,
            AcCoreBridge.FidWriteCallback callback) {
        if (context == null || key == null) {
            if (callback != null) {
                callback.onResult(false, -1, 0, "Неверные параметры команды");
            }
            return;
        }
        Integer resolvedFid = resolvedTable.writeFids.get(key);
        int fid = resolvedFid != null ? resolvedFid : key.defaultFid;
        AcCoreBridge.get().setFid(context, key.defaultDevice, fid, value, callback);
    }

    public void writeFid(
            Context context,
            int device,
            int fid,
            int value,
            AcCoreBridge.FidWriteCallback callback) {
        if (context == null) {
            if (callback != null) {
                callback.onResult(false, -1, 0, "Нет контекста приложения");
            }
            return;
        }
        AcCoreBridge.get().setFid(context, device, fid, value, callback);
    }

    public void fetchPushDiagnostics(Context context, PushDiagnosticsCallback callback) {
        if (context == null || callback == null) {
            return;
        }
        final Context ctx = context.getApplicationContext();
        Thread t = new Thread(() -> {
            List<String> lines = AcCoreBridge.get().sendMultiLineCommandSync(
                    ctx, "PUSH_STATUS", "PUSH_STATUS_END");
            boolean alive = pushStreamAlive;
            int total = pushSubOutcomes.size();
            int ok = 0;
            StringBuilder sb = new StringBuilder();
            if (lines != null) {
                for (String line : lines) {
                    sb.append(line).append('\n');
                    if (line.startsWith("ROW ")) {
                        String[] parts = line.split("\\s+");
                        if (parts.length >= 4 && ("OK".equals(parts[3]) || "SENT".equals(parts[3]))) {
                            ok++;
                        }
                    }
                }
            }
            final boolean fAlive = alive;
            final int fTotal = total;
            final int fOk = ok;
            final String fReport = sb.toString();
            mainHandler.post(() -> callback.onResult(fAlive, fTotal, fOk, fReport));
        }, "byd-telemetry-diag");
        t.setDaemon(true);
        t.start();
    }

    // ==================== Поток подписки PUSH ====================

    private void pushLoop() {
        long backoffMs = PUSH_RECONNECT_INITIAL_MS;
        while (running) {
            Context ctx = appContext;
            if (ctx == null) {
                sleepQuietly(1000L);
                continue;
            }
            Socket socket = null;
            try {
                if (!AcCoreBridge.get().ensureDaemonRunning(ctx)) {
                    pushStreamAlive = false;
                    sleepQuietly(backoffMs);
                    backoffMs = Math.min(backoffMs * 2L, PUSH_RECONNECT_MAX_MS);
                    continue;
                }

                ensureCatalogLoaded(ctx);
                executeBatchPoll(ctx, resolvedTable.initialPollList, "INIT_BATCH");

                socket = AcCoreBridge.get().openPushSocket(ctx);
                if (socket == null) {
                    pushStreamAlive = false;
                    sleepQuietly(backoffMs);
                    backoffMs = Math.min(backoffMs * 2L, PUSH_RECONNECT_MAX_MS);
                    continue;
                }
                activePushSocket = socket;

                String subCmd = buildSubscribeCommand(resolvedTable.pushList);
                OutputStream out = socket.getOutputStream();
                out.write((subCmd + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

                Map<Integer, String> outcomes = readSubscribeHeader(reader);
                if (outcomes == null) {
                    throw new IllegalStateException("Прерван ответ SUB_RES");
                }
                pushSubOutcomes = outcomes;
                pushStreamAlive = true;
                backoffMs = PUSH_RECONNECT_INITIAL_MS;

                int okCount = 0;
                List<String> failedSamples = new ArrayList<>();
                for (Map.Entry<Integer, String> entry : outcomes.entrySet()) {
                    String o = entry.getValue();
                    if (isOutcomeSuccess(o)) {
                        okCount++;
                    } else if (failedSamples.size() < 8) {
                        failedSamples.add(entry.getKey() + "=" + o);
                    }
                }
                Log.i(TAG, "Push-подписка активна: ok=" + okCount + "/" + outcomes.size()
                        + " (catalogMoved=" + resolvedTable.catalogMovedCount + ")"
                        + (failedSamples.isEmpty() ? "" : " failed=" + failedSamples));

                String line;
                while (running && (line = reader.readLine()) != null) {
                    if (line.startsWith("E ")) {
                        handlePushEventLine(line);
                    }
                    // "H <ts>" — heartbeat, просто подтверждает жизнь потока
                }
            } catch (Exception e) {
                if (running) {
                    Log.w(TAG, "Поток push-телеметрии разорван: " + e.getMessage());
                }
            } finally {
                pushStreamAlive = false;
                closeQuietly(socket);
                if (activePushSocket == socket) {
                    activePushSocket = null;
                }
            }
            if (running) {
                sleepQuietly(backoffMs);
                backoffMs = Math.min(backoffMs * 2L, PUSH_RECONNECT_MAX_MS);
            }
        }
    }

    private String buildSubscribeCommand(List<BydFidSpec.Resolved> pushList) {
        StringBuilder sb = new StringBuilder("SUB");
        int count = Math.min(pushList.size(), BydFidCatalog.MAX_PUSH_SUBSCRIPTIONS);
        for (int i = 0; i < count; i++) {
            BydFidSpec.Resolved r = pushList.get(i);
            sb.append(' ').append(r.fid).append('@');
            int[] devs = r.candidateDevicesForPush();
            for (int d = 0; d < devs.length; d++) {
                if (d > 0) {
                    sb.append(',');
                }
                sb.append(devs[d]);
            }
        }
        return sb.toString();
    }

    private Map<Integer, String> readSubscribeHeader(BufferedReader reader) throws Exception {
        String first = reader.readLine();
        if (first == null || !first.startsWith("SUB_RES ")) {
            return null;
        }
        Map<Integer, String> outcomes = new LinkedHashMap<>();
        String line;
        while ((line = reader.readLine()) != null) {
            if ("SUB_END".equals(line)) {
                return outcomes;
            }
            String[] parts = line.split("\\s+", 3);
            if (parts.length == 3) {
                try {
                    int fid = Integer.parseInt(parts[0]);
                    outcomes.put(fid, parts[1] + ":" + parts[2]);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    private void handlePushEventLine(String line) {
        String[] parts = line.split("\\s+");
        if (parts.length < 4) {
            return;
        }
        int fid;
        int intVal;
        double dblVal;
        try {
            fid = Integer.parseInt(parts[1]);
            intVal = Integer.parseInt(parts[2]);
            dblVal = Double.parseDouble(parts[3]);
        } catch (NumberFormatException e) {
            return;
        }

        List<BydFidSpec.Resolved> resolvedList = resolvedTable.byFid.get(fid);
        if (resolvedList == null || resolvedList.isEmpty()) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        BydVehicleSnapshot updatedCopy = null;
        String firstChangedField = null;

        synchronized (snapshotLock) {
            for (BydFidSpec.Resolved r : resolvedList) {
                boolean applied;
                if (r.spec.isDouble) {
                    Double val = BydParamDecoder.decodeDoubleFromPush(r, intVal, dblVal);
                    applied = snapshot.applyDouble(r.spec.field, val, nowMs);
                } else {
                    Integer val = BydParamDecoder.decodeInt(r.spec, intVal);
                    applied = snapshot.applyInt(r.spec.field, val, nowMs);
                }
                if (applied && firstChangedField == null) {
                    firstChangedField = r.spec.field;
                }
            }
            if (firstChangedField != null) {
                updatedCopy = snapshot.copy();
            }
        }

        if (updatedCopy != null) {
            dispatchTrackerDirect(updatedCopy);
            notifyListeners(updatedCopy, firstChangedField);
        }
    }

    // ==================== Поток пакетного опроса (Batch Poll) ====================

    private static boolean isOutcomeSuccess(String outcome) {
        if (outcome == null) {
            return false;
        }
        return "OK".equals(outcome) || "SENT".equals(outcome)
                || outcome.endsWith(":OK") || outcome.endsWith(":SENT");
    }

    private void pollTick() {
        if (!running) {
            return;
        }
        Context ctx = appContext;
        if (ctx == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastPollMs < FALLBACK_POLL_INTERVAL_MS) {
            return;
        }
        lastPollMs = now;

        if (!AcCoreBridge.get().ensureDaemonRunning(ctx)) {
            return;
        }
        ensureCatalogLoaded(ctx);

        if (!hybridChecked) {
            hybridChecked = true;
            detectHybridIfPresent(ctx);
        }

        List<BydFidSpec.Resolved> list;
        String reason;
        if (!pushStreamAlive) {
            list = new ArrayList<>(resolvedTable.initialPollList);
            reason = "FALLBACK_POLL";
        } else {
            boolean doSlow = (now - lastSlowPollMs >= SLOW_POLL_INTERVAL_MS);
            if (doSlow) {
                lastSlowPollMs = now;
            }
            LinkedHashMap<String, BydFidSpec.Resolved> due = new LinkedHashMap<>();
            if (doSlow) {
                for (BydFidSpec.Resolved r : resolvedTable.slowPollList) {
                    due.put(r.spec.field, r);
                }
            }
            Map<Integer, String> outcomes = pushSubOutcomes;
            Map<String, Long> tsCopy;
            synchronized (snapshotLock) {
                tsCopy = new LinkedHashMap<>(snapshot.fieldTimestamps);
            }
            for (BydFidSpec.Resolved r : resolvedTable.pushList) {
                if (due.containsKey(r.spec.field)) {
                    continue;
                }
                String outcome = outcomes.get(r.fid);
                boolean subFailed = !outcomes.isEmpty() && !isOutcomeSuccess(outcome);
                Long fieldTs = tsCopy.get(r.spec.field);
                boolean stale = fieldTs == null || (now - fieldTs >= PUSH_STALE_MS);
                if (subFailed || stale) {
                    due.put(r.spec.field, r);
                }
            }
            if (due.isEmpty() && !hybridDetected) {
                return;
            }
            list = new ArrayList<>(due.values());
            reason = doSlow ? "SLOW_POLL" : "PUSH_GAP_POLL";
        }

        if (hybridDetected) {
            for (BydFidSpec.Resolved r : resolvedTable.byField.values()) {
                if (r.spec.hybridOnly) {
                    list.add(r);
                }
            }
        }

        executeBatchPoll(ctx, list, reason);
    }

    private void detectHybridIfPresent(Context ctx) {
        BydFidSpec.Resolved fuel = resolvedTable.byField.get("fuelPercent");
        BydFidSpec.Resolved hevKm = resolvedTable.byField.get("mileageHevKm");
        if (fuel == null || hevKm == null) {
            return;
        }
        List<BydFidSpec.Resolved> probe = new ArrayList<>(2);
        probe.add(fuel);
        probe.add(hevKm);
        List<int[]> res = sendBatchRequest(ctx, probe);
        if (res == null || res.size() < 2) {
            return;
        }
        Integer fuelVal = res.get(0)[0] == 0 ? BydParamDecoder.decodeInt(fuel.spec, res.get(0)[1]) : null;
        Integer hevVal = res.get(1)[0] == 0 ? BydParamDecoder.decodeInt(hevKm.spec, res.get(1)[1]) : null;
        if (fuelVal != null || hevVal != null) {
            hybridDetected = true;
            Log.i(TAG, "Обнаружена гибридная силовая установка DM-i, включён опрос ДВС/топлива");
        }
    }

    private synchronized void ensureCatalogLoaded(Context ctx) {
        if (catalogLoaded) {
            return;
        }
        List<String> lines = AcCoreBridge.get().sendMultiLineCommandSync(ctx, "FIDMAP", "FIDMAP_END");
        if (lines != null && !lines.isEmpty()) {
            BydFidCatalog.FirmwareCatalog cat = BydFidCatalog.FirmwareCatalog.parse(lines);
            resolvedTable = BydFidCatalog.resolve(cat);
            catalogLoaded = true;
            Log.i(TAG, "Каталог FID прошивки загружен: symbols=" + cat.symbols.size()
                    + " moved=" + resolvedTable.catalogMovedCount);
        }
    }

    private void executeBatchPoll(Context ctx, List<BydFidSpec.Resolved> list, String tagReason) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<int[]> results = sendBatchRequest(ctx, list);
        if (results == null || results.size() != list.size()) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        boolean anyApplied = false;
        BydVehicleSnapshot updatedCopy;

        // Check hvCurrent float sentinel, windowRR DiLink 3.0 fallback, insulationAlt, occupancyFRAlt, seatbeltFL candidateDevs
        int hvIdx = -1;
        int windowRrIdx = -1;
        int insulationIdx = -1;
        int occupancyFrIdx = -1;
        int seatbeltFlIdx = -1;
        for (int i = 0; i < list.size(); i++) {
            String f = list.get(i).spec.field;
            if ("hvCurrent".equals(f)) {
                hvIdx = i;
            } else if ("windowRR".equals(f)) {
                windowRrIdx = i;
            } else if ("insulationKohm".equals(f)) {
                insulationIdx = i;
            } else if ("occupancyFR".equals(f)) {
                occupancyFrIdx = i;
            } else if ("seatbeltFL".equals(f)) {
                seatbeltFlIdx = i;
            }
        }

        boolean insulationApplied = false;
        boolean occupancyFrApplied = false;
        boolean seatbeltFlApplied = false;

        synchronized (snapshotLock) {
            for (int i = 0; i < list.size(); i++) {
                int[] pair = results.get(i);
                if (pair[0] != 0) {
                    continue;
                }
                BydFidSpec.Resolved r = list.get(i);
                boolean applied;
                if (r.spec.isDouble) {
                    Double val = BydParamDecoder.decodeDoubleFromPoll(r, pair[1]);
                    if ("hvCurrent".equals(r.spec.field) && val != null) {
                        BydParamDecoder.setHvCurrentIntMode(false);
                    }
                    applied = snapshot.applyDouble(r.spec.field, val, nowMs);
                } else {
                    Integer val = BydParamDecoder.decodeInt(r.spec, pair[1]);
                    applied = snapshot.applyInt(r.spec.field, val, nowMs);
                }
                if (applied) {
                    anyApplied = true;
                    if (i == insulationIdx) {
                        insulationApplied = true;
                    } else if (i == occupancyFrIdx) {
                        occupancyFrApplied = true;
                    } else if (i == seatbeltFlIdx) {
                        seatbeltFlApplied = true;
                    }
                }
            }
            updatedCopy = anyApplied ? snapshot.copy() : null;
        }

        // Conditional fallback for hvCurrent tx=5 CAN int mode when tx=7 answers -1.0f sentinel
        if (hvIdx >= 0 && results.get(hvIdx)[0] == 0
                && Float.intBitsToFloat(results.get(hvIdx)[1]) == -1.0f) {
            BydFidSpec.Resolved hvSpec = list.get(hvIdx);
            String resp = AcCoreBridge.get().sendCommandSync(
                    ctx, "GETFID 5 " + hvSpec.device + " " + hvSpec.fid);
            if (resp != null && resp.startsWith("GETFID 0 ")) {
                try {
                    int raw = Integer.parseInt(resp.substring(9).trim());
                    Double amps = BydParamDecoder.decodeHvCurrentFromCanInt(raw);
                    if (amps != null) {
                        BydParamDecoder.setHvCurrentIntMode(true);
                        synchronized (snapshotLock) {
                            if (snapshot.applyDouble("hvCurrent", amps, nowMs)) {
                                updatedCopy = snapshot.copy();
                                anyApplied = true;
                            }
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        // Conditional fallback for DiLink 3.0 windowRR FID when default returns 0xFFFF
        if (windowRrIdx >= 0 && results.get(windowRrIdx)[0] == 0
                && results.get(windowRrIdx)[1] == BydParamDecoder.FEATURE_LINK_ERROR) {
            BydFidSpec.Resolved gen3 = resolvedTable.byField.get("windowRRGen3");
            if (gen3 != null && gen3.fid != list.get(windowRrIdx).fid) {
                String resp = AcCoreBridge.get().sendCommandSync(
                        ctx, "GETFID 5 " + gen3.device + " " + gen3.fid);
                if (resp != null && resp.startsWith("GETFID 0 ")) {
                    try {
                        int raw = Integer.parseInt(resp.substring(9).trim());
                        Integer val = BydParamDecoder.decodeInt(gen3.spec, raw);
                        if (val != null) {
                            synchronized (snapshotLock) {
                                if (snapshot.applyInt("windowRR", val, nowMs)) {
                                    updatedCopy = snapshot.copy();
                                    anyApplied = true;
                                }
                            }
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }

        // Conditional fallback for Gb.GB_INSULATION_VALUE (639631376) when GB_BMC_INSULATION_VALUE fails/0xFFFF
        if (insulationIdx >= 0 && !insulationApplied) {
            BydFidSpec.Resolved alt = resolvedTable.byField.get("insulationAlt");
            if (alt != null) {
                Integer val = queryFallbackInt(ctx, alt);
                if (val != null) {
                    synchronized (snapshotLock) {
                        if (snapshot.applyInt("insulationKohm", val, nowMs)) {
                            updatedCopy = snapshot.copy();
                            anyApplied = true;
                        }
                    }
                }
            }
        }

        // Conditional fallback for Safety.SAFETY_BELT_PASSENGER_COMMAND_DEPUTY (315621391)
        if (occupancyFrIdx >= 0 && !occupancyFrApplied) {
            BydFidSpec.Resolved alt = resolvedTable.byField.get("occupancyFRAlt");
            if (alt != null) {
                Integer val = queryFallbackInt(ctx, alt);
                if (val != null) {
                    synchronized (snapshotLock) {
                        if (snapshot.applyInt("occupancyFR", val, nowMs)) {
                            updatedCopy = snapshot.copy();
                            anyApplied = true;
                        }
                    }
                }
            }
        }

        // Fallback across candidate devices (e.g. 1007 -> 1042) for seatbeltFL
        if (seatbeltFlIdx >= 0 && !seatbeltFlApplied) {
            BydFidSpec.Resolved sb = list.get(seatbeltFlIdx);
            for (int dev : sb.candidateDevicesForPush()) {
                if (dev == sb.device) continue;
                Integer val = queryFallbackInt(ctx, new BydFidSpec.Resolved(
                        sb.spec, dev, sb.fid, sb.effectiveScale, sb.movedByCatalog));
                if (val != null) {
                    synchronized (snapshotLock) {
                        if (snapshot.applyInt("seatbeltFL", val, nowMs)) {
                            updatedCopy = snapshot.copy();
                            anyApplied = true;
                        }
                    }
                    break;
                }
            }
        }

        if (anyApplied && updatedCopy != null) {
            dispatchTrackerDirect(updatedCopy);
            notifyListeners(updatedCopy, tagReason);
        }
    }

    /**
     * Обновляет TripEnergyTracker напрямую из CAN/Batch потоков без UI-троттлинга 300 мс,
     * чтобы интегрирование скорости и мощности U*I имело максимальную точность.
     */
    private void dispatchTrackerDirect(BydVehicleSnapshot copy) {
        Context ctx = appContext;
        if (ctx == null || copy == null) {
            return;
        }
        try {
            TripEnergyTracker.get().onTelemetry(ctx, copy);
        } catch (Throwable t) {
            Log.w(TAG, "Ошибка обновления TripEnergyTracker: " + t.getMessage());
        }
    }

    private Integer queryFallbackInt(Context ctx, BydFidSpec.Resolved resolved) {
        String resp = AcCoreBridge.get().sendCommandSync(
                ctx, "GETFID 5 " + resolved.device + " " + resolved.fid);
        if (resp == null || !resp.startsWith("GETFID 0 ")) {
            return null;
        }
        try {
            int raw = Integer.parseInt(resp.substring(9).trim());
            return BydParamDecoder.decodeInt(resolved.spec, raw);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private List<int[]> sendBatchRequest(Context ctx, List<BydFidSpec.Resolved> list) {
        if (list.isEmpty()) {
            return Collections.emptyList();
        }
        List<int[]> all = new ArrayList<>(list.size());
        int offset = 0;
        while (offset < list.size()) {
            int end = Math.min(offset + 120, list.size());
            StringBuilder cmd = new StringBuilder("BATCH ");
            for (int i = offset; i < end; i++) {
                if (i > offset) {
                    cmd.append(';');
                }
                BydFidSpec.Resolved r = list.get(i);
                cmd.append(r.spec.transact).append(',').append(r.device).append(',').append(r.fid);
            }
            String reply = AcCoreBridge.get().sendCommandSync(ctx, cmd.toString());
            if (reply == null || !reply.startsWith("BATCH ")) {
                return null;
            }
            String[] tokens = reply.split("\\s+");
            int expected = end - offset;
            if (tokens.length < expected + 2) {
                return null;
            }
            for (int i = 0; i < expected; i++) {
                String pairStr = tokens[i + 2];
                int colon = pairStr.indexOf(':');
                if (colon <= 0 || colon >= pairStr.length() - 1) {
                    all.add(new int[]{-999, 0});
                    continue;
                }
                try {
                    int s = Integer.parseInt(pairStr.substring(0, colon));
                    int v = Integer.parseInt(pairStr.substring(colon + 1));
                    all.add(new int[]{s, v});
                } catch (NumberFormatException e) {
                    all.add(new int[]{-999, 0});
                }
            }
            offset = end;
        }
        return all;
    }

    private void notifyListeners(BydVehicleSnapshot copy, String changedField) {
        if (listeners.isEmpty()) {
            return;
        }
        long delayMs;
        synchronized (uiNotifyLock) {
            pendingUiSnapshot = copy;
            if (pendingUiChangedField == null) {
                pendingUiChangedField = changedField;
            } else if (changedField != null && !pendingUiChangedField.equals(changedField)) {
                pendingUiChangedField = "BATCH";
            }
            if (uiNotifyScheduled) {
                return;
            }
            long elapsed = SystemClock.uptimeMillis() - lastUiDispatchMs;
            delayMs = elapsed >= UI_NOTIFY_THROTTLE_MS ? 0L : (UI_NOTIFY_THROTTLE_MS - elapsed);
            uiNotifyScheduled = true;
        }
        if (delayMs == 0L) {
            mainHandler.post(uiDispatchRunnable);
        } else {
            mainHandler.postDelayed(uiDispatchRunnable, delayMs);
        }
    }

    private void flushUiNotification() {
        final BydVehicleSnapshot copy;
        final String changedField;
        synchronized (uiNotifyLock) {
            uiNotifyScheduled = false;
            copy = pendingUiSnapshot;
            changedField = pendingUiChangedField;
            pendingUiSnapshot = null;
            pendingUiChangedField = null;
            if (copy == null) {
                return;
            }
            lastUiDispatchMs = SystemClock.uptimeMillis();
        }
        for (TelemetryListener l : listeners) {
            try {
                l.onTelemetryUpdated(copy, changedField);
            } catch (Throwable t) {
                Log.w(TAG, "Ошибка в слушателе телеметрии: " + t.getMessage());
            }
        }
    }

    private static void closeQuietly(Socket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
