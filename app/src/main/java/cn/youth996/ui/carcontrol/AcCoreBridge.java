package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import cn.youth996.ui.adb.AdbEnhancedClient;

/**
 * Клиент привилегированного автомобильного сервиса
 *
 * Интерфейс лаунчера не вызывает BYD SDK напрямую, а:
 *   1. Копирует accore.jar в /data/local/tmp и запускает AcCoreServer через app_process от имени shell
 *   2. Внутри привилегированного процесса через рефлексию вызывает android.hardware.bydauto.ac.BYDAutoAcDevice
 *   3. Общается с сервером по локальному сокету 127.0.0.1:18928
 */
public final class AcCoreBridge {

    private static final String TAG = "AcCoreBridge";

    private static final String ASSET = "accore.jar";
    private static final String REMOTE_JAR = "/data/local/tmp/accore.jar";
    private static final String REMOTE_LOG = "/data/local/tmp/accore.log";
    private static final int PORT = 18928;
    private static final String PROCESS_TAG = "cn.youth996.car.AcCoreServe[r]";
    private static final String KILL_CMD =
            "for p in $(pgrep -f '" + PROCESS_TAG + "'); do [ $p -ne $$ ] && kill $p 2>/dev/null; done";

    private static AcCoreBridge sInstance;

    public static synchronized AcCoreBridge get() {
        if (sInstance == null) {
            sInstance = new AcCoreBridge();
        }
        return sInstance;
    }

    /** Снимок состояния климата; -1 означает неподдерживаемый параметр */
    public static final class AcState {
        public int power = -1;
        public int temp = -1;
        public int wind = -1;
        public int mode = -1;
        public int cycle = -1;
        public int frontDefrost = -1;
        public int rearDefrost = -1;

        static AcState parse(String line) {
            AcState state = new AcState();
            String[] parts = line.split("\\s+");
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = parts[i].substring(0, eq);
                int value;
                try {
                    value = Integer.parseInt(parts[i].substring(eq + 1));
                } catch (NumberFormatException e) {
                    continue;
                }
                if ("power".equals(key)) {
                    state.power = value;
                } else if ("temp".equals(key)) {
                    state.temp = value;
                } else if ("wind".equals(key)) {
                    state.wind = value;
                } else if ("mode".equals(key)) {
                    state.mode = value;
                } else if ("cycle".equals(key)) {
                    state.cycle = value;
                } else if ("front".equals(key)) {
                    state.frontDefrost = value;
                } else if ("rear".equals(key)) {
                    state.rearDefrost = value;
                }
            }
            return state;
        }

        AcState copy() {
            AcState copy = new AcState();
            copy.power = power;
            copy.temp = temp;
            copy.wind = wind;
            copy.mode = mode;
            copy.cycle = cycle;
            copy.frontDefrost = frontDefrost;
            copy.rearDefrost = rearDefrost;
            return copy;
        }
    }

    /** Снимок состояния автомобиля: передача / заряд / запас хода; -1 если не поддерживается */
    public static final class VehicleState {
        public int gear = -1;
        public int elecPercent = -1;
        public int elecRange = -1;
        public int fuelPercent = -1;
        public int fuelRange = -1;
        /** 1=запись, 0=не пишет, -1=недоступно */
        public int dvr = -1;
        /** Давление в шинах (кПа), -1 если недоступно; порядок: ПЛ, ПП, ЗЛ, ЗП */
        public int tpFl = -1;
        public int tpFr = -1;
        public int tpRl = -1;
        public int tpRr = -1;
        /** 1=заперто, 0=отперто, -1=недоступно */
        public int lock = -1;

        static VehicleState parse(String line) {
            VehicleState state = new VehicleState();
            String[] parts = line.split("\\s+");
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = parts[i].substring(0, eq);
                int value;
                try {
                    value = Integer.parseInt(parts[i].substring(eq + 1));
                } catch (NumberFormatException e) {
                    continue;
                }
                if ("gear".equals(key)) {
                    state.gear = value;
                } else if ("elec".equals(key)) {
                    state.elecPercent = value;
                } else if ("elecRange".equals(key)) {
                    state.elecRange = value;
                } else if ("fuel".equals(key)) {
                    state.fuelPercent = value;
                } else if ("fuelRange".equals(key)) {
                    state.fuelRange = value;
                } else if ("dvr".equals(key)) {
                    state.dvr = value;
                } else if ("tpfl".equals(key)) {
                    state.tpFl = value;
                } else if ("tpfr".equals(key)) {
                    state.tpFr = value;
                } else if ("tprl".equals(key)) {
                    state.tpRl = value;
                } else if ("tprr".equals(key)) {
                    state.tpRr = value;
                } else if ("lock".equals(key)) {
                    state.lock = value;
                }
            }
            return state;
        }
    }

    public interface VehicleStateCallback {
        void onResult(boolean success, VehicleState state);
    }

    public interface StateCallback {
        void onResult(boolean success, String message, AcState state);
    }

    public interface SimpleCommandCallback {
        void onResult(boolean success, String message);
    }

    public interface CommandCallback {
        void onResult(boolean success, String message, AcState state);
    }

    public interface FidWriteCallback {
        void onResult(boolean success, int status, int ret, String message);
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object startLock = new Object();
    private volatile boolean serviceReady;
    /** Последнее известное состояние; используется для оптимистичного UI при голосовом fallback */
    private volatile AcState lastState;
    /** Подтверждено, что канал ADB/shell недоступен — сразу используем голосовой fallback без ожидания таймаута */
    private volatile boolean transportUnavailable;
    /** Пауза при сбое процесса сервиса: на время охлаждения используем голосовой fallback */
    private volatile long transportCooldownUntil;
    private static final long TRANSPORT_COOLDOWN_MS = 15_000L;
    /** Через сколько повторить проверку канала ADB, если он был недоступен */
    private static final long UNAVAILABLE_RETRY_MS = 30_000L;
    private static final long START_BACKOFF_MIN_MS = 5_000L;
    private static final long START_BACKOFF_MAX_MS = 60_000L;
    /** Сколько ждать, пока запущенная служба откроет порт */
    private static final long PORT_WAIT_MS = 8_000L;
    /** Была ошибка соединения с портом: перед следующим запросом проверить службу */
    private volatile boolean serviceSuspect;
    private volatile long transportUnavailableSince;
    /** Раньше этого момента не пытаться перезапускать службу (нарастающая пауза) */
    private volatile long nextStartAttemptAt;
    private long startBackoffMs = START_BACKOFF_MIN_MS;
    private int aliveButClosedRounds;

    private AcCoreBridge() {
    }

    /**
     * Предварительное развёртывание и запуск сервиса при старте приложения (чтобы кнопки откликались мгновенно)
     */
    public void ensureStarted(Context context) {
        final Context appContext = context.getApplicationContext();
        io.execute(() -> {
            try {
                ensureStartedSync(appContext);
            } catch (Exception e) {
                Log.e(TAG, "Ошибка запуска сервиса климат-контроля: " + e.getMessage());
            }
        });
    }

    /**
     * Читает текущее состояние климата.
     * Если сервис недоступен (нет ADB / прав / поддержки моделью), возвращает локальное оптимистичное состояние.
     */
    public void requestState(Context context, StateCallback callback) {
        final Context appContext = context.getApplicationContext();
        io.execute(() -> {
            String response = null;
            if (!transportSkipped()) {
                try {
                    ensureStartedSync(appContext);
                    response = requestWithRetry("STATE");
                } catch (Exception e) {
                    Log.e(TAG, "Ошибка чтения состояния климата: " + e.getMessage());
                }
                transportCooldownUntil = response == null
                        ? System.currentTimeMillis() + TRANSPORT_COOLDOWN_MS : 0;
            }
            final String result = response;
            final AcState parsed = result != null && result.startsWith("STATE")
                    ? AcState.parse(result) : null;
            if (parsed != null) {
                lastState = parsed;
            }
            final AcState local = lastState;
            if (callback != null) {
                main.post(() -> {
                    if (parsed != null) {
                        callback.onResult(true, result, parsed);
                    } else if (local != null) {
                        callback.onResult(true, "Локальное состояние (голосовой резерв)", local.copy());
                    } else {
                        callback.onResult(false, describeError(result), null);
                    }
                });
            }
        });
    }

    /**
     * Читает состояние автомобиля (передача, заряд, запас хода).
     * При недоступности сервиса вызывает ошибку колбэка, интерфейс сохраняет текущие данные.
     */
    public void requestVehicleState(Context context, VehicleStateCallback callback) {
        final Context appContext = context.getApplicationContext();
        io.execute(() -> {
            String response = null;
            if (!transportSkipped()) {
                try {
                    ensureStartedSync(appContext);
                    response = requestWithRetry("VEHICLE");
                } catch (Exception e) {
                    Log.e(TAG, "Ошибка чтения состояния автомобиля: " + e.getMessage());
                }
            }
            final String result = response;
            final VehicleState parsed = result != null && result.startsWith("VEHICLE")
                    ? VehicleState.parse(result) : null;
            if (callback != null) {
                main.post(() -> callback.onResult(parsed != null, parsed));
            }
        });
    }

    /**
     * Управление центральным замком: locked=true — закрыть, false — открыть.
     * После отправки верхний уровень перечитывает состояние VEHICLE для подтверждения.
     */
    public void setDoorLock(Context context, boolean locked, SimpleCommandCallback callback) {
        final Context appContext = context.getApplicationContext();
        io.execute(() -> {
            int ret = CarSdkHelper.setDoorLock(appContext, locked);
            final boolean success = ret == 0;
            if (callback != null) {
                main.post(() -> callback.onResult(success, "ret=" + ret));
            }
        });
    }

    /**
     * Управление багажником: open=true — открыть, false — закрыть.
     * Выполняется через команду TRUNK сервиса accore (SET_VOICE_CTRL_BACK_DOOR_SET).
     */
    public void controlTrunk(Context context, boolean open, SimpleCommandCallback callback) {
        final Context appContext = context.getApplicationContext();
        io.execute(() -> {
            String response = null;
            if (!transportSkipped()) {
                try {
                    ensureStartedSync(appContext);
                    response = requestWithRetry("TRUNK " + (open ? 1 : 3));
                } catch (Exception e) {
                    Log.e(TAG, "Ошибка управления багажником: " + e.getMessage());
                }
                transportCooldownUntil = response == null
                        ? System.currentTimeMillis() + TRANSPORT_COOLDOWN_MS : 0;
            }
            final boolean success = response != null && response.startsWith("OK");
            final String message = success ? null
                    : (response != null ? describeError(response) : "Сервис багажника не отвечает");
            if (callback != null) {
                main.post(() -> callback.onResult(success, message));
            }
        });
    }

    /**
     * Отправляет команду климата и перечитывает актуальное состояние.
     * Если сервис/SDK авто недоступны, автоматически переключается на broadcast голосовому ассистенту.
     *
     * @param key power / temp / wind / mode / cycle / frontDefrost / rearDefrost
     */
    public void setValue(Context context, String key, int value, CommandCallback callback) {
        final Context appContext = context.getApplicationContext();
        io.execute(() -> {
            String response = null;
            String stateLine = null;
            if (!transportSkipped()) {
                try {
                    ensureStartedSync(appContext);
                    response = requestWithRetry("SET " + key + " " + value);
                    if (response != null && response.startsWith("OK")) {
                        stateLine = requestWithRetry("STATE");
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Ошибка отправки команды климата: " + e.getMessage());
                }
                transportCooldownUntil = response == null
                        ? System.currentTimeMillis() + TRANSPORT_COOLDOWN_MS : 0;
            }

            boolean success = response != null && response.startsWith("OK");
            AcState parsed = stateLine != null && stateLine.startsWith("STATE")
                    ? AcState.parse(stateLine) : null;

            if (success) {
                AcState next = parsed != null ? parsed : mergeState(lastState, key, value);
                // Чтение с автомобиля происходит с задержкой: перечитываем для подтверждения после успешной команды
                if (!matches(next, key, value)) {
                    for (int i = 0; i < 2 && !matches(next, key, value); i++) {
                        try {
                            Thread.sleep(600);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        String retryLine = requestWithRetry("STATE");
                        if (retryLine != null && retryLine.startsWith("STATE")) {
                            next = AcState.parse(retryLine);
                        }
                    }
                    if (!matches(next, key, value)) {
                        // Если данные ещё не обновились, временно показываем новое значение и корректируем позже
                        next = mergeState(next, key, value);
                    }
                }
                final AcState finalNext = next;
                lastState = next;
                if (callback != null) {
                    main.post(() -> callback.onResult(true, null, finalNext));
                }
                return;
            }

            // SDK недоступен / нет сеттера / сервис не отвечает -> голосовой fallback
            final String result = response;
            if (canFallback(result) && AcVoiceFallback.send(appContext, key, value)) {
                AcState next = mergeState(lastState, key, value);
                lastState = next;
                if (callback != null) {
                    main.post(() -> callback.onResult(true, "Голосовое управление", next.copy()));
                }
                return;
            }

            if (callback != null) {
                main.post(() -> callback.onResult(false, describeError(result), null));
            }
        });
    }

    /** На голосовой fallback уходим только при недоступности сервиса/функции; выход параметров за диапазон — ошибка */
    private static boolean canFallback(String response) {
        return response == null
                || response.contains("BYD_SDK_UNAVAILABLE")
                || response.contains("NO_SETTER");
    }

    /** Обновление локального состояния при срабатывании голосового fallback */
    /** Проверяет, отражает ли прочитанное состояние только что отправленную команду */
    private static boolean matches(AcState state, String key, int value) {
        if (state == null) {
            return false;
        }
        switch (key) {
            case "power":
                return state.power == value;
            case "temp":
                return state.temp == value;
            case "wind":
                return state.wind == value;
            case "mode":
                return state.mode == value;
            case "cycle":
                return state.cycle == value;
            case "frontDefrost":
                return state.frontDefrost == value;
            case "rearDefrost":
                return state.rearDefrost == value;
            default:
                return true;
        }
    }

    private static AcState mergeState(AcState current, String key, int value) {
        AcState next = current != null ? current.copy() : new AcState();
        switch (key) {
            case "power":
                next.power = value;
                break;
            case "temp":
                next.temp = value;
                break;
            case "wind":
                next.wind = value;
                break;
            case "mode":
                next.mode = value;
                break;
            case "cycle":
                next.cycle = value;
                break;
            case "frontDefrost":
                next.frontDefrost = value;
                break;
            case "rearDefrost":
                next.rearDefrost = value;
                break;
            default:
                break;
        }
        return next;
    }

    // ==================== Развёртывание сервиса ====================

    private boolean transportSkipped() {
        if (transportUnavailable) {
            if (System.currentTimeMillis() - transportUnavailableSince < UNAVAILABLE_RETRY_MS) {
                return true;
            }
            transportUnavailable = false;
            serviceReady = false;
            Log.i(TAG, "Повторная проверка канала ADB после паузы");
        }
        return System.currentTimeMillis() < transportCooldownUntil;
    }

    public void resetTransportUnavailable() {
        transportUnavailable = false;
        transportCooldownUntil = 0L;
        serviceReady = false;
        serviceSuspect = false;
        nextStartAttemptAt = 0L;
    }

    private void markTransportUnavailable(String message) {
        transportUnavailable = true;
        transportUnavailableSince = System.currentTimeMillis();
        Log.w(TAG, message);
    }

    private void markServiceReady(String how) {
        serviceReady = true;
        serviceSuspect = false;
        aliveButClosedRounds = 0;
        startBackoffMs = START_BACKOFF_MIN_MS;
        nextStartAttemptAt = 0L;
        Log.i(TAG, "Сервис климат-контроля " + how + ", порт " + PORT + " открыт");
    }

    private void scheduleNextStartAttempt() {
        nextStartAttemptAt = System.currentTimeMillis() + startBackoffMs;
        Log.w(TAG, "Следующая попытка запуска службы через " + (startBackoffMs / 1000L) + " с");
        startBackoffMs = Math.min(startBackoffMs * 2L, START_BACKOFF_MAX_MS);
    }

    private void noteConnectFailure(Exception e) {
        if (e instanceof ConnectException || e instanceof SocketTimeoutException) {
            serviceSuspect = true;
        }
    }

    private static boolean isPortOpen(int timeoutMs) {
        Socket probe = new Socket();
        try {
            probe.connect(new InetSocketAddress("127.0.0.1", PORT), timeoutMs);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            try {
                probe.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static boolean waitForPort(long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            if (isPortOpen(300)) {
                return true;
            }
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    private String readRemoteLogTail(Context context) {
        try {
            String out = runShellSync(context, "tail -n 25 " + REMOTE_LOG
                    + " 2>&1; echo PID:; pgrep -f '" + PROCESS_TAG + "'; echo END");
            return out == null ? "(нет ответа ADB)" : out.trim();
        } catch (Exception e) {
            return "(не удалось прочитать: " + e.getMessage() + ")";
        }
    }

    public boolean ensureDaemonRunning(Context context) {
        if (context == null) {
            return false;
        }
        try {
            ensureStartedSync(context.getApplicationContext());
        } catch (Exception e) {
            Log.w(TAG, "Ошибка запуска демона телеметрии: " + e.getMessage());
            return false;
        }
        return !transportUnavailable;
    }

    public String sendCommandSync(Context context, String command) {
        if (context == null || command == null) {
            return null;
        }
        if (!ensureDaemonRunning(context)) {
            return null;
        }
        return requestWithRetry(command);
    }

    public List<String> sendMultiLineCommandSync(Context context, String command, String endMarker) {
        if (context == null || command == null || endMarker == null) {
            return null;
        }
        if (!ensureDaemonRunning(context)) {
            return null;
        }
        Socket socket = null;
        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress("127.0.0.1", PORT), 2000);
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            out.write((command + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (endMarker.equals(line)) {
                    break;
                }
                lines.add(line);
            }
            return lines;
        } catch (Exception e) {
            serviceReady = false;
            noteConnectFailure(e);
            Log.w(TAG, "Ошибка многострочного Socket-запроса (" + shortCommand(command) + "): " + e.getMessage());
            return null;
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    public Socket openPushSocket(Context context) {
        if (context == null || !ensureDaemonRunning(context)) {
            return null;
        }
        try {
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress("127.0.0.1", PORT), 2000);
            socket.setSoTimeout(15000);
            return socket;
        } catch (Exception e) {
            serviceReady = false;
            noteConnectFailure(e);
            Log.w(TAG, "Не удалось открыть поток push-телеметрии: " + e.getMessage());
            return null;
        }
    }

    public void setFid(Context context, int dev, int fid, int value, FidWriteCallback callback) {
        final Context appContext = context.getApplicationContext();
        io.execute(() -> {
            String response = null;
            if (!transportSkipped()) {
                try {
                    ensureStartedSync(appContext);
                    response = requestWithRetry("SETFID " + dev + " " + fid + " " + value);
                } catch (Exception e) {
                    Log.w(TAG, "Ошибка отправки SETFID dev=" + dev + " fid=" + fid + ": " + e.getMessage());
                }
            }
            boolean success = false;
            int status = -1;
            int ret = 0;
            String message = response;
            if (response != null && response.startsWith("OK SETFID")) {
                String[] parts = response.split("\\s+");
                for (int i = 2; i < parts.length; i++) {
                    int eq = parts[i].indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String k = parts[i].substring(0, eq);
                    try {
                        int v = Integer.parseInt(parts[i].substring(eq + 1));
                        if ("status".equals(k)) {
                            status = v;
                        } else if ("ret".equals(k)) {
                            ret = v;
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                success = (status == 0 || status == 1);
            }
            final boolean fSuccess = success;
            final int fStatus = status;
            final int fRet = ret;
            final String fMsg = message != null ? message : "Сервис телеметрии недоступен";
            if (callback != null) {
                main.post(() -> callback.onResult(fSuccess, fStatus, fRet, fMsg));
            }
        });
    }

    private void ensureStartedSync(Context context) throws Exception {
        synchronized (startLock) {
            if (transportSkipped()) {
                return;
            }
            if (serviceReady) {
                if (!serviceSuspect) {
                    return;
                }
                if (isPortOpen(500)) {
                    serviceSuspect = false;
                    return;
                }
                serviceReady = false;
                Log.w(TAG, "Сервис климат-контроля не отвечает на порту " + PORT + ", проверяю и перезапускаю");
            }
            if (System.currentTimeMillis() < nextStartAttemptAt) {
                return;
            }

            // Сначала зондируем канал ADB; если он недоступен, пробуем снова через UNAVAILABLE_RETRY_MS
            String running = runShellSync(context, "pgrep -f '" + PROCESS_TAG + "'; echo END");
            if (running == null) {
                markTransportUnavailable(
                        "Канал ADB недоступен, климат-контроль переключён на голосовой резерв");
                return;
            }
            boolean runningAlready = hasPid(running);

            // Проверяем совпадение accore.jar в /data/local/tmp и в assets
            byte[] jarBytes = readAsset(context, ASSET);
            String expectedMd5 = md5Hex(jarBytes);
            String remoteMd5 = runShellSync(context, "md5sum " + REMOTE_JAR + " 2>/dev/null; echo END");
            if (remoteMd5 == null) {
                markTransportUnavailable(
                        "Ошибка проверки канала ADB, климат-контроль переключён на голосовой резерв");
                return;
            }
            boolean jarReady = remoteMd5.trim().startsWith(expectedMd5);
            if (runningAlready && jarReady) {
                if (waitForPort(PORT_WAIT_MS)) {
                    markServiceReady("уже запущен");
                    return;
                }
                aliveButClosedRounds++;
                Log.w(TAG, "Процесс службы жив, но порт " + PORT + " закрыт (проверка "
                        + aliveButClosedRounds + " из 3)");
                if (aliveButClosedRounds < 3) {
                    scheduleNextStartAttempt();
                    return;
                }
                Log.w(TAG, "Процесс службы завис, перезапускаю принудительно");
            }
            aliveButClosedRounds = 0;

            if (!jarReady) {
                String base64 = Base64.encodeToString(jarBytes, Base64.NO_WRAP);
                int chunkSize = 900;
                for (int i = 0; i < base64.length(); i += chunkSize) {
                    String part = base64.substring(i, Math.min(i + chunkSize, base64.length()));
                    String redirect = (i == 0) ? ">" : ">>";
                    runShellSync(context, "echo -n " + part + " " + redirect
                            + " /data/local/tmp/accore.b64; echo OK");
                }
                runShellSync(context, "base64 -d /data/local/tmp/accore.b64 > " + REMOTE_JAR
                        + "; rm -f /data/local/tmp/accore.b64; echo AC_CORE_PUSHED");
                Log.i(TAG, "JAR-файл сервиса климат-контроля скопирован");
            }

            runShellSync(context, KILL_CMD + "; echo AC_CORE_KILLED");
            runShellSync(context, "CLASSPATH=" + REMOTE_JAR
                    + " setsid app_process /system/bin cn.youth996.car.AcCoreServer"
                    + " > " + REMOTE_LOG + " 2>&1 < /dev/null & sleep 1; echo AC_CORE_STARTED");
            Log.i(TAG, "Команда запуска сервиса климат-контроля отправлена");

            if (waitForPort(PORT_WAIT_MS)) {
                markServiceReady("запущен");
                return;
            }
            Log.w(TAG, "Сервис климат-контроля не открыл порт " + PORT + " за " + (PORT_WAIT_MS / 1000L)
                    + " с. Конец accore.log и PID:\n" + readRemoteLogTail(context));
            scheduleNextStartAttempt();
        }
    }

    private String requestWithRetry(String command) {
        for (int attempt = 0; attempt < 2; attempt++) {
            String response = request(command);
            if (response != null) {
                return response;
            }
            try {
                Thread.sleep(250);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    private String request(String command) {
        Socket socket = null;
        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress("127.0.0.1", PORT), 1500);
            socket.setSoTimeout(3000);
            OutputStream out = socket.getOutputStream();
            out.write((command + "\n").getBytes("UTF-8"));
            out.flush();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), "UTF-8"));
            return reader.readLine();
        } catch (Exception e) {
            serviceReady = false;
            noteConnectFailure(e);
            Log.w(TAG, "Ошибка Socket-запроса (" + shortCommand(command) + "): " + e.getMessage());
            return null;
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** Длинные команды (BATCH) в лог целиком не пишем */
    private static String shortCommand(String command) {
        if (command == null) {
            return "null";
        }
        return command.length() > 60 ? command.substring(0, 60) + "…" : command;
    }

    private static String describeError(String response) {
        if (response == null) {
            return "Сервис климата не отвечает, голосовой резерв недоступен для этой команды";
        }
        if (response.contains("BYD_SDK_UNAVAILABLE")) {
            return "SDK климат-контроля недоступен, голосовой резерв не поддерживается";
        }
        if (response.contains("NO_SETTER")) {
            return "Операция не поддерживается на данном автомобиле";
        }
        if (response.contains("RANGE")) {
            return "Значение выходит за допустимые пределы";
        }
        if (response.startsWith("ERR TRUNK")) {
            return "Управление багажником отклонено системой автомобиля";
        }
        return response.startsWith("ERR ") ? response.substring(4) : response;
    }

    // ==================== Утилиты shell ====================

    private String runShellSync(Context context, String command) throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] output = new String[1];
        try {
            AdbEnhancedClient client = new AdbEnhancedClient(
                    context, "127.0.0.1", 5555);
            client.runShellCommand(command, new AdbEnhancedClient.AdbEnhancedCallback() {
                @Override
                public void onConnectionSuccess() {
                }

                @Override
                public void onConnectionFailed(String error) {
                    latch.countDown();
                }

                @Override
                public void onCommandExecuted(boolean success, String out) {
                    output[0] = out;
                    latch.countDown();
                }

                @Override
                public void onPermissionGranted(String permission) {
                }

                @Override
                public void onPermissionDenied(String permission, String reason) {
                }
            });
        } catch (Exception e) {
            latch.countDown();
        }
        latch.await(15, TimeUnit.SECONDS);
        return output[0];
    }

    private static boolean hasPid(String output) {
        if (output == null) {
            return false;
        }
        int end = output.indexOf("END");
        return end > 0 && output.substring(0, end).trim().length() > 0;
    }

    private static String md5Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("MD5").digest(data);
        StringBuilder builder = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            builder.append(String.format("%02x", b));
        }
        return builder.toString();
    }

    private static byte[] readAsset(Context context, String name) throws Exception {
        InputStream in = context.getAssets().open(name);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        in.close();
        return out.toByteArray();
    }
}
