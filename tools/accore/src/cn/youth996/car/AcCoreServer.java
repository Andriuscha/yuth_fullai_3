package cn.youth996.car;

import android.content.Context;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import cn.youth996.car.push.BydPushRegistry;

/**
 * Привилегированный сервис управления автомобилем (AcCore)
 *
 * Автомобильный SDK BYD (android.hardware.bydauto.*) требует системных привилегий и недоступен напрямую.
 * Сервис запускается через app_process от имени shell и вызывает BYD SDK внутри через рефлексию,
 * предоставляя доступ лаунчеру по локальному сокету.
 *
 * Поддерживает два интерфейса BYD SDK:
 *   1) android.hardware.bydauto.ac.BYDAutoAcDevice — вызов методов по имени
 *   2) android.hardware.BYDAutoManager — чтение/запись по Feature ID
 * При недоступности обоих AcVoiceFallback отправляет команду через broadcast голосовому ассистенту.
 *
 * Протокол (построчно, порт 18928):
 *   STATE                  -> STATE power=1 temp=26 wind=3 mode=0 cycle=0 front=0 rear=0
 *   VEHICLE                -> VEHICLE gear=4 elec=85 elecRange=120 fuel=-1 fuelRange=-1 dvr=0 tpfl=230 tpfr=231 tprl=229 tprr=232 lock=1
 *   TRUNK 1|2|3            -> OK TRUNK 1|2|3 (1=открыть 2=пауза 3=закрыть)
 *   SET power 0|1          -> OK power=1
 *   SET temp 16..33        -> OK temp=24
 *   SET wind 0..7          -> OK wind=2
 *   SET mode 0..7          -> OK mode=1
 *   SET cycle 0|1          -> OK cycle=1
 *   SET frontDefrost 0|1   -> OK frontDefrost=1
 *   SET rearDefrost 0|1    -> OK rearDefrost=1
 *   SET compressor 0|1     -> OK compressor=1
 *   SET auto 0|1           -> OK auto=1
 *   SET ventilation 0|1    -> OK ventilation=1
 *   SET separate 0|1       -> OK separate=1
 *   SET airClean 0|1       -> OK airClean=1
 *   при ошибке возвращается ERR <причина>
 */
public final class AcCoreServer {

    private static final String TAG = "AcCoreServer";
    private static final int PORT = 18928;

    private static Object acDevice;
    private static Class<?> acClass;
    private static boolean deviceReady;

    private static Object autoManager;
    private static Class<?> managerClass;
    private static Method managerGetInt;
    private static Method managerSetInt;
    private static boolean managerReady;

    /** Устройство КПП */
    private static Object gearboxDevice;
    private static Class<?> gearboxClass;

    /** Устройство статистики энергопотребления (заряд, запас хода, расход) */
    private static Object statisticDevice;
    private static Class<?> statisticClass;

    /** Устройство приборной панели (статус видеорегистратора) */
    private static Object instrumentDevice;
    private static Class<?> instrumentClass;

    /** Устройство системных настроек (запасной статус видеорегистратора) */
    private static Object settingDevice;
    private static Class<?> settingClass;

    /** Устройство контроля давления в шинах (TPMS) */
    private static Object tyreDevice;
    private static Class<?> tyreClass;

    /** Подписка на события авто: перед getInt из shell нужна регистрация слушателей, иначе замок и др. вернут 0 */
    private static boolean managerSubscribed;

    /** Карта имя -> ID, загружаемая в рантайме из BYDAutoFeatureIds */
    private static final Map<String, Integer> FEATURE_IDS = new HashMap<>();

    /** Резервные ID записи фич BYD */
    private static final Map<String, Integer> SET_FALLBACK = new HashMap<>();

    /** Резервные ID чтения фич BYD */
    private static final Map<String, Integer> STATE_FALLBACK = new HashMap<>();

    private static final Map<String, String[]> DEVICE_GETTERS = new HashMap<>();
    private static final Map<String, String[]> DEVICE_SETTERS = new HashMap<>();

    static {
        // ---------- Запись фич ----------
        SET_FALLBACK.put("AC_POWER_STATE_SET", 501219364);
        SET_FALLBACK.put("AC_REAR_POWER_STATE_SET", 1337982988);
        SET_FALLBACK.put("AC_COMPRESSOR_MODE_SET", 501219344);
        SET_FALLBACK.put("AC_CTRL_MODE_SET", 501219352);
        SET_FALLBACK.put("AC_CYCLE_MODE_SET", 501219355);
        SET_FALLBACK.put("AC_TEMP_MAIN_SET", 501219368);
        SET_FALLBACK.put("AC_TEMP_DEPUTY_SET", 501219376);
        SET_FALLBACK.put("AC_TEMPCTRL_SEPARATE_STATE_SET", 501219346);
        SET_FALLBACK.put("AC_WIND_LEVEL_SET", 501219340);
        SET_FALLBACK.put("AC_WIND_MODE_SET", 501219336);
        SET_FALLBACK.put("AC_VENTILATION_STATE_SET", 501219394);
        SET_FALLBACK.put("AC_DEFROST_FRONT_STATE_SET", 501219362);
        SET_FALLBACK.put("AC_DEFROST_REAR_STATE_SET", 501219357);
        SET_FALLBACK.put("AC_QUICK_CLEAN_AIR_SET", 1330642960);

        // ---------- Чтение фич ----------
        STATE_FALLBACK.put("AC_POWER_STATE", 1077936144);
        STATE_FALLBACK.put("AC_CYCLE_MODE", 1077936148);
        STATE_FALLBACK.put("AC_VENTILATION_STATE", 1314914314);
        STATE_FALLBACK.put("AC_COMPRESSOR_MODE", 1077936137);
        STATE_FALLBACK.put("AC_TEMP_MAIN", 1077936168);
        STATE_FALLBACK.put("AC_WIND_LEVEL", 1077936156);
        STATE_FALLBACK.put("AC_WIND_MODE", 1077936152);
        STATE_FALLBACK.put("AC_DEFROST_FRONT_STATE", 1077936150);
        STATE_FALLBACK.put("AC_DEFROST_REAR_STATE", 1128267825);

        // ---------- Методы BYDAutoAcDevice ----------
        DEVICE_GETTERS.put("power", new String[]{"getAcPowerState", "getAcPower", "getAcStartState", "getAcState"});
        DEVICE_GETTERS.put("temp", new String[]{"getAcTemperature", "getAcMainTemp", "getAcTemp"});
        DEVICE_GETTERS.put("wind", new String[]{"getAcWindLevel", "getAcWindSpeed"});
        DEVICE_GETTERS.put("mode", new String[]{"getAcWindMode"});
        DEVICE_GETTERS.put("cycle", new String[]{"getAcCycleMode"});
        DEVICE_GETTERS.put("frontDefrost", new String[]{"getAcDefrostState", "getAcFrontDefrost"});
        DEVICE_GETTERS.put("rearDefrost", new String[]{"getAcRearDefrost", "getAcRearDefrostState"});

        DEVICE_SETTERS.put("power", new String[]{"setAcPowerState", "setAcPower", "setAcStartState"});
        DEVICE_SETTERS.put("temp", new String[]{"setAcTemperature", "setAcTemp", "setAcMainTemp"});
        DEVICE_SETTERS.put("wind", new String[]{"setAcWindLevel", "setAcWindSpeed"});
        DEVICE_SETTERS.put("mode", new String[]{"setAcWindMode"});
        DEVICE_SETTERS.put("cycle", new String[]{"setAcCycleMode"});
        DEVICE_SETTERS.put("frontDefrost", new String[]{"setAcDefrostState", "setAcFrontDefrost", "setDefrostFront"});
        DEVICE_SETTERS.put("rearDefrost", new String[]{"setAcRearDefrostState", "setAcRearDefrost", "setDefrostRear"});
        DEVICE_SETTERS.put("compressor", new String[]{"setAcCompressorMode", "setAcCompressor"});
        DEVICE_SETTERS.put("auto", new String[]{"setAcAutoMode", "setAcCtrlMode"});
        DEVICE_SETTERS.put("ventilation", new String[]{"setAcVentilationState", "setAcVentilation"});
        DEVICE_SETTERS.put("separate", new String[]{"setAcTempCtrlSeparateState"});
        DEVICE_SETTERS.put("airClean", new String[]{"setAcQuickCleanAir", "setAcAirClean"});
    }

    public static void main(String[] args) {
        try {
            Looper.prepareMainLooper();
        } catch (Throwable ignored) {
        }
        Log.i(TAG, "空调核心服务启动");
        Context context = null;
        try {
            Context raw = systemContext();
            if (raw != null) {
                context = new cn.youth996.car.push.BydPushListeners.PermissiveContext(raw);
            }
        } catch (Throwable e) {
            Log.e(TAG, "获取系统 Context 失败: " + e);
        }
        initDevice(context);
        initManager(context);
        initVehicleDevices(context);
        loadFeatureIds();
        AutoserviceHelper.init();
        BydPushRegistry.setSystemContext(context);
        Thread serverThread = new Thread(new Runnable() {
            @Override
            public void run() {
                serve();
            }
        }, "ac-core-server");
        serverThread.start();
        Log.i(TAG, "Защита Looper включена");
        int looperFailures = 0;
        while (looperFailures < 1000) {
            try {
                Looper.loop();
                Log.w(TAG, "Looper завершил работу штатно");
                break;
            } catch (Throwable e) {
                looperFailures++;
                Log.w(TAG, "Looper 退出: " + e + " (возврат в цикл, сбоев: " + looperFailures + ")");
            }
        }
        try {
            Thread.sleep(Long.MAX_VALUE);
        } catch (InterruptedException ignored) {
        }
    }

    /**
     * Получение системного Context (в app_process через рефлексию ActivityThread)
     */
    private static Context systemContext() throws Exception {
        Class<?> activityThread = Class.forName("android.app.ActivityThread");
        Method current = activityThread.getDeclaredMethod("currentActivityThread");
        current.setAccessible(true);
        Object thread = current.invoke(null);
        if (thread == null) {
            Method systemMain = activityThread.getDeclaredMethod("systemMain");
            systemMain.setAccessible(true);
            thread = systemMain.invoke(null);
        }
        Method getSystemContext = activityThread.getDeclaredMethod("getSystemContext");
        getSystemContext.setAccessible(true);
        return (Context) getSystemContext.invoke(thread);
    }

    private static void initDevice(Context context) {
        try {
            acClass = Class.forName("android.hardware.bydauto.ac.BYDAutoAcDevice");
            acDevice = getInstance(acClass, context);
            deviceReady = acDevice != null;
            Log.i(TAG, "BYDAutoAcDevice 初始化" + (deviceReady ? "成功" : "失败"));
        } catch (Throwable e) {
            deviceReady = false;
            acDevice = null;
            Log.w(TAG, "BYDAutoAcDevice 不可用: " + e);
        }
    }

    private static void initManager(Context context) {
        try {
            managerClass = Class.forName("android.hardware.BYDAutoManager");
            managerGetInt = managerClass.getDeclaredMethod("getInt", int.class, int.class);
            managerGetInt.setAccessible(true);
            managerSetInt = managerClass.getDeclaredMethod("setInt", int.class, int.class, int.class);
            managerSetInt.setAccessible(true);
            if (context != null) {
                autoManager = context.getSystemService("auto");
            }
            managerReady = autoManager != null;
            Log.i(TAG, "BYDAutoManager 初始化" + (managerReady ? "成功" : "失败（服务为空）"));
        } catch (Throwable e) {
            managerReady = false;
            autoManager = null;
            Log.w(TAG, "BYDAutoManager 不可用: " + e);
        }
    }

    /**
     * Инициализация устройств КПП и статистики энергопотребления:
     * КПП: android.hardware.bydauto.gearbox.BYDAutoGearboxDevice
     * Статистика: android.hardware.bydauto.statistic.BYDAutoStatisticDevice
     */
    private static void initVehicleDevices(Context context) {
        try {
            gearboxClass = Class.forName("android.hardware.bydauto.gearbox.BYDAutoGearboxDevice");
            gearboxDevice = getInstance(gearboxClass, context);
            Log.i(TAG, "BYDAutoGearboxDevice 初始化"
                    + (gearboxDevice != null ? "成功" : "失败"));
        } catch (Throwable e) {
            gearboxDevice = null;
            gearboxClass = null;
            Log.w(TAG, "BYDAutoGearboxDevice 不可用: " + e);
        }
        try {
            statisticClass = Class.forName("android.hardware.bydauto.statistic.BYDAutoStatisticDevice");
            statisticDevice = getInstance(statisticClass, context);
            Log.i(TAG, "BYDAutoStatisticDevice 初始化"
                    + (statisticDevice != null ? "成功" : "失败"));
        } catch (Throwable e) {
            statisticDevice = null;
            statisticClass = null;
            Log.w(TAG, "BYDAutoStatisticDevice 不可用: " + e);
        }
        try {
            instrumentClass = Class.forName("android.hardware.bydauto.instrument.BYDAutoInstrumentDevice");
            instrumentDevice = getInstance(instrumentClass, context);
            Log.i(TAG, "BYDAutoInstrumentDevice 初始化"
                    + (instrumentDevice != null ? "成功" : "失败"));
        } catch (Throwable e) {
            instrumentDevice = null;
            instrumentClass = null;
            Log.w(TAG, "BYDAutoInstrumentDevice 不可用: " + e);
        }
        try {
            settingClass = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice");
            settingDevice = getInstance(settingClass, context);
            Log.i(TAG, "BYDAutoSettingDevice 初始化"
                    + (settingDevice != null ? "成功" : "失败"));
        } catch (Throwable e) {
            settingDevice = null;
            settingClass = null;
            Log.w(TAG, "BYDAutoSettingDevice 不可用: " + e);
        }
        try {
            tyreClass = Class.forName("android.hardware.bydauto.tyre.BYDAutoTyreDevice");
            tyreDevice = getInstance(tyreClass, context);
            Log.i(TAG, "BYDAutoTyreDevice 初始化"
                    + (tyreDevice != null ? "成功" : "失败"));
        } catch (Throwable e) {
            tyreDevice = null;
            tyreClass = null;
            Log.w(TAG, "BYDAutoTyreDevice 不可用: " + e);
        }
    }

    /**
     * Загружает статические константы android.hardware.bydauto.BYDAutoFeatureIds в карту имя -> ID
     */
    private static void loadFeatureIds() {
        try {
            Class<?> cls = Class.forName("android.hardware.bydauto.BYDAutoFeatureIds");
            for (Field field : cls.getFields()) {
                if (field.getType() != int.class) {
                    continue;
                }
                try {
                    FEATURE_IDS.put(field.getName(), field.getInt(null));
                } catch (Throwable ignored) {
                }
            }
            Log.i(TAG, "BYDAutoFeatureIds 加载数量: " + FEATURE_IDS.size());
        } catch (Throwable e) {
            Log.w(TAG, "BYDAutoFeatureIds 不可用，使用兜底 ID: " + e);
        }
    }

    private static Object getInstance(Class<?> cls, Context context) {
        try {
            Method method = cls.getMethod("getInstance", Context.class);
            method.setAccessible(true);
            return method.invoke(null, context);
        } catch (Throwable ignored) {
        }
        try {
            Method method = cls.getMethod("getInstance");
            method.setAccessible(true);
            return method.invoke(null);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void serve() {
        ServerSocket serverSocket = null;
        try {
            serverSocket = new ServerSocket(PORT);
            Log.i(TAG, "监听 127.0.0.1:" + PORT);
            while (true) {
                final Socket socket = serverSocket.accept();
                Thread worker = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handleClient(socket);
                    }
                }, "ac-core-client");
                worker.start();
            }
        } catch (Throwable e) {
            Log.e(TAG, "服务异常退出: " + e);
        } finally {
            if (serverSocket != null) {
                try {
                    serverSocket.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static void handleClient(Socket socket) {
        OutputStream out = null;
        boolean pushStream = false;
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = socket.getOutputStream();
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                String upper = trimmed.toUpperCase();
                if (upper.startsWith("SUB ")) {
                    pushStream = true;
                    handleSubscribeStream(trimmed, out, reader);
                    break;
                }
                if ("FIDMAP".equals(upper)) {
                    writeFidMap(out);
                    continue;
                }
                if ("PUSH_STATUS".equals(upper)) {
                    writePushStatus(out);
                    continue;
                }
                String response = handleCommand(trimmed);
                synchronized (out) {
                    out.write((response + "\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "客户端连接结束: " + e);
        } finally {
            if (pushStream && out != null) {
                BydPushRegistry.detachIfStream(out);
            }
            try {
                socket.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void handleSubscribeStream(String command, OutputStream out, BufferedReader reader)
            throws Exception {
        String[] parts = command.split("\\s+");
        List<BydPushRegistry.SubSpec> specs = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            int at = parts[i].indexOf('@');
            if (at <= 0 || at >= parts[i].length() - 1) {
                continue;
            }
            try {
                int fid = Integer.parseInt(parts[i].substring(0, at));
                String[] devParts = parts[i].substring(at + 1).split(",");
                List<Integer> devs = new ArrayList<>(devParts.length);
                for (String dp : devParts) {
                    if (!dp.isEmpty()) {
                        devs.add(Integer.parseInt(dp));
                    }
                }
                if (!devs.isEmpty()) {
                    int[] arr = new int[devs.size()];
                    for (int k = 0; k < devs.size(); k++) {
                        arr[k] = devs.get(k);
                    }
                    specs.add(new BydPushRegistry.SubSpec(fid, arr));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        BydPushRegistry.subscribe(specs, out);
        // Keep connection open until client sends UNSUB/QUIT or closes socket
        String nextLine;
        while ((nextLine = reader.readLine()) != null) {
            String t = nextLine.trim().toUpperCase();
            if ("QUIT".equals(t) || "UNSUB".equals(t)) {
                break;
            }
        }
    }

    private static void writeFidMap(OutputStream out) throws Exception {
        String dump = AutoserviceHelper.getCachedFidDump();
        int lineCount = 0;
        if (!dump.isEmpty()) {
            for (int i = 0; i < dump.length(); i++) {
                if (dump.charAt(i) == '\n') {
                    lineCount++;
                }
            }
        }
        StringBuilder sb = new StringBuilder(dump.length() + 48);
        sb.append("FIDMAP_BEGIN ").append(lineCount).append('\n');
        sb.append(dump);
        if (!dump.isEmpty() && dump.charAt(dump.length() - 1) != '\n') {
            sb.append('\n');
        }
        sb.append("FIDMAP_END\n");
        synchronized (out) {
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
    }

    private static void writePushStatus(OutputStream out) throws Exception {
        List<String> lines = BydPushRegistry.buildStatusLines();
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            sb.append(l).append('\n');
        }
        synchronized (out) {
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
    }

    private static String handleCommand(String command) {
        if (command.isEmpty()) {
            return "ERR EMPTY";
        }
        // Запрос статуса авто вызывается периодически — пишем только debug-лог во избежание спама
        if ("VEHICLE".equalsIgnoreCase(command)) {
            Log.d(TAG, "命令: " + command);
            return vehicleLine();
        }
        String upper = command.toUpperCase();
        if (upper.startsWith("BATCH ")) {
            return handleBatch(command.substring(6).trim());
        }
        if ("PING".equals(upper)) {
            return "PONG pid=" + Process.myPid()
                    + " uid=" + Process.myUid()
                    + " auto=" + (AutoserviceHelper.isAvailable() ? 1 : 0)
                    + " iface=" + AutoserviceHelper.getInterfaceDescriptor();
        }
        Log.i(TAG, "命令: " + command);
        if ("STATE".equals(upper)) {
            return stateLine();
        }
        if ("UNSUB".equals(upper)) {
            return "OK UNSUB " + BydPushRegistry.unsubscribe();
        }
        if (upper.startsWith("GETFID ")) {
            return handleGetFid(command);
        }
        if (upper.startsWith("SETFID ")) {
            return handleSetFid(command);
        }
        if (upper.startsWith("TRUNK ")) {
            String[] parts = command.split("\\s+");
            if (parts.length != 2) {
                return "ERR FORMAT";
            }
            try {
                return controlTrunk(Integer.parseInt(parts[1]));
            } catch (NumberFormatException e) {
                return "ERR VALUE";
            }
        }
        if (upper.startsWith("SET ")) {
            String[] parts = command.split("\\s+");
            if (parts.length != 3) {
                return "ERR FORMAT";
            }
            try {
                return setValue(parts[1], Integer.parseInt(parts[2]));
            } catch (NumberFormatException e) {
                return "ERR VALUE";
            }
        }
        return "ERR UNKNOWN_CMD";
    }

    private static String handleBatch(String body) {
        if (body.isEmpty()) {
            return "BATCH 0";
        }
        String[] items = body.split(";");
        int count = Math.min(items.length, AutoserviceHelper.MAX_BATCH_ITEMS);
        StringBuilder sb = new StringBuilder(count * 16 + 16);
        sb.append("BATCH ").append(count);
        for (int i = 0; i < count; i++) {
            String[] parts = items[i].split(",");
            if (parts.length != 3) {
                sb.append(" -999:0");
                continue;
            }
            try {
                int tx = Integer.parseInt(parts[0].trim());
                int dev = Integer.parseInt(parts[1].trim());
                int fid = Integer.parseInt(parts[2].trim());
                int[] res = AutoserviceHelper.transact(tx, dev, fid, 0, false);
                sb.append(' ').append(res[0]).append(':').append(res[1]);
            } catch (Throwable t) {
                sb.append(" -998:0");
            }
        }
        return sb.toString();
    }

    private static String handleGetFid(String command) {
        String[] parts = command.split("\\s+");
        if (parts.length != 4) {
            return "ERR FORMAT";
        }
        try {
            int tx = Integer.parseInt(parts[1]);
            int dev = Integer.parseInt(parts[2]);
            int fid = Integer.parseInt(parts[3]);
            int[] res = AutoserviceHelper.transact(tx, dev, fid, 0, false);
            return "GETFID " + res[0] + " " + res[1];
        } catch (NumberFormatException e) {
            return "ERR VALUE";
        }
    }

    private static String handleSetFid(String command) {
        String[] parts = command.split("\\s+");
        if (parts.length != 4) {
            return "ERR FORMAT";
        }
        try {
            int dev = Integer.parseInt(parts[1]);
            int fid = Integer.parseInt(parts[2]);
            int val = Integer.parseInt(parts[3]);
            ensureCallable();
            int[] res = AutoserviceHelper.transact(6, dev, fid, val, true);
            if (res[0] == -997 && autoManager != null && managerSetInt != null) {
                Object r = managerSetInt.invoke(autoManager, dev, fid, val);
                int status = r instanceof Number ? ((Number) r).intValue() : -1;
                return "OK SETFID status=" + status + " ret=0";
            }
            return "OK SETFID status=" + res[0] + " ret=" + res[1];
        } catch (Throwable e) {
            return "ERR SETFID " + e.getClass().getSimpleName() + ":" + e.getMessage();
        }
    }

    private static String stateLine() {
        if (!deviceReady && !managerReady) {
            return "ERR BYD_SDK_UNAVAILABLE";
        }
        StringBuilder builder = new StringBuilder("STATE");
        builder.append(" power=").append(readState("power"));
        builder.append(" temp=").append(readState("temp"));
        builder.append(" wind=").append(readState("wind"));
        builder.append(" mode=").append(readState("mode"));
        builder.append(" cycle=").append(readState("cycle"));
        builder.append(" front=").append(readState("frontDefrost"));
        builder.append(" rear=").append(readState("rearDefrost"));
        return builder.toString();
    }

    /**
     * Состояние автомобиля: передача + заряд/запас хода + топливо/запас хода
     * Формат: VEHICLE gear=4 elec=85 elecRange=120 fuel=-1 fuelRange=-1 dvr=0
     *        tpfl=230 tpfr=231 tprl=229 tprr=232 lock=1
     *   gear: 1=P 2=R 3=N 4=D 5=M 6=S, -1 если не поддерживается моделью
     *   dvr: 1=запись, 0=не пишет, -1=недоступно
     *   tp*: давление в шинах (кПа), -1 если недоступно
     *   lock: 1=заперто, 0=отперто, -1=недоступно
     */
    private static String vehicleLine() {
        StringBuilder builder = new StringBuilder("VEHICLE");
        builder.append(" gear=").append(readGear());
        builder.append(" elec=").append(readStatisticPercent("getElecPercentageValue"));
        builder.append(" elecRange=").append(readStatisticInt("getElecDrivingRangeValue"));
        builder.append(" fuel=").append(readStatisticPercent("getFuelPercentageValue"));
        builder.append(" fuelRange=").append(readStatisticInt("getFuelDrivingRangeValue"));
        builder.append(" dvr=").append(readDrivingRecorder());
        builder.append(" tpfl=").append(readTyrePressure(1));
        builder.append(" tpfr=").append(readTyrePressure(2));
        builder.append(" tprl=").append(readTyrePressure(3));
        builder.append(" tprr=").append(readTyrePressure(4));
        ensureManagerSubscribed();
        builder.append(" lock=").append(readDoorLock());
        return builder.toString();
    }

    /**
     * Давление в шинах: getTyrePressureValue(area), в кПа
     * area: 1=ПЛ, 2=ПП, 3=ЗЛ, 4=ЗП
     */
    private static int readTyrePressure(int area) {
        if (tyreClass == null || tyreDevice == null) {
            return -1;
        }
        Method method = findMethod(tyreClass, new String[]{"getTyrePressureValue", "getTyrePressure"}, 1);
        if (method == null) {
            return -1;
        }
        try {
            method.setAccessible(true);
            Object result = method.invoke(tyreDevice, area);
            if (!(result instanceof Number)) {
                return -1;
            }
            int value = (int) Math.round(((Number) result).doubleValue());
            // 0 или выход за пределы диапазона считаются отсутствием данных
            return value > 0 && value <= 4094 ? value : -1;
        } catch (Throwable e) {
            Log.d(TAG, "读取胎压失败: " + e);
            return -1;
        }
    }

    /**
     * Состояние замков дверей: 1=заперто, 0=отперто, -1=недоступно
     * 1) Устройство замков 1041 (1=отперто, 2=заперто)
     * 2) OTA-замок передней левой двери (FID зависит от CAN-типа модели, определяется в рантайме)
     * 3) Общий замок кузова 1001 как запасной вариант (1=отперто, 2=заперто)
     */
    private static int readDoorLock() {
        // 1) Устройство замков 1041 — самый прямой источник, приоритет по передней левой двери
        int lf = readManagerInt(1041, 0x39400034);
        if (lf == 1) {
            return 0;
        }
        if (lf == 2) {
            return 1;
        }
        int[] featureIds = {0x39400036, 0x39400038, 0x3940003A};
        boolean hasLocked = false;
        boolean hasUnlocked = false;
        for (int featureId : featureIds) {
            int value = readManagerInt(1041, featureId);
            if (value == 1) {
                hasUnlocked = true;
            } else if (value == 2) {
                hasLocked = true;
            }
        }
        if (hasLocked) {
            return 1;
        }
        if (hasUnlocked) {
            return 0;
        }
        // 2) OTA-замок передней левой двери: 1=заперто, 2=отперто (инверсия относительно 1041)
        Integer otaId = otaFeatureId("OTA_LF_DOOR_LOCK");
        if (otaId != null) {
            int otaLock = readManagerInt(1032, otaId);
            if (otaLock == 1) {
                return 1;
            }
            if (otaLock == 2) {
                return 0;
            }
        }
        // 3) Общий замок устройства кузова
        int whole = readManagerInt(1001, 0x38400032);
        if (whole == 1) {
            return 0;
        }
        if (whole == 2) {
            return 1;
        }
        return -1;
    }

    private static void ensureManagerSubscribed() {
        if (managerSubscribed || !managerReady) {
            return;
        }
        managerSubscribed = true;
        try {
            Class<?> listenerClass = Class.forName("android.hardware.BYDAutoManager$OnBYDAutoListener");
            Object listener = Proxy.newProxyInstance(listenerClass.getClassLoader(),
                    new Class<?>[]{listenerClass}, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            return null;
                        }
                    });
            managerClass.getMethod("registerListener", listenerClass).invoke(autoManager, listener);
            Log.i(TAG, "车机事件订阅完成");
        } catch (Throwable e) {
            Log.w(TAG, "车机事件订阅失败: " + e);
        }
    }

    /** Чтение OTA Feature ID в рантайме (различается для CAN / CANFD / других моделей) */
    private static Integer otaFeatureId(String fieldName) {
        try {
            Class<?> otaClass = Class.forName("android.hardware.bydauto.BYDAutoFeatureIds$Ota");
            Field field = otaClass.getField(fieldName);
            int value = field.getInt(null);
            return value > 0 ? value : null;
        } catch (Throwable e) {
            Log.d(TAG, "读取 OTA 特性号失败: " + fieldName + ", " + e);
            return null;
        }
    }

    private static Field forbidField;

    /** Сброс запрета вызова BYDAutoManager (в контексте shell выставляется политикой в true) */
    private static void ensureCallable() {
        if (managerClass == null) {
            return;
        }
        try {
            if (forbidField == null) {
                forbidField = managerClass.getDeclaredField("mForbidCall");
                forbidField.setAccessible(true);
            }
            forbidField.setBoolean(null, false);
        } catch (Throwable e) {
            Log.w(TAG, "清除 mForbidCall 失败: " + e);
        }
    }

    private static int settingFeature(String name) throws Exception {
        Integer id = FEATURE_IDS.get(name);
        if (id != null) {
            return id;
        }
        Class<?> cls = Class.forName("android.hardware.bydauto.BYDAutoFeatureIds$Setting");
        Field field = cls.getField(name);
        return field.getInt(null);
    }

    /**
     * Управление багажником: SET_VOICE_CTRL_BACK_DOOR_SET (устройство 1023)
     * cmd: 1=открыть, 2=пауза, 3=закрыть
     */
    private static String controlTrunk(int cmd) {
        if (cmd < 1 || cmd > 3) {
            return "ERR RANGE";
        }
        if (autoManager == null || managerSetInt == null) {
            return "ERR NO_MANAGER";
        }
        try {
            int featureId = settingFeature("SET_VOICE_CTRL_BACK_DOOR_SET");
            ensureCallable();
            Object result = managerSetInt.invoke(autoManager, 1023, featureId, cmd);
            int ret = result instanceof Number ? ((Number) result).intValue() : Integer.MIN_VALUE;
            Log.i(TAG, "后备箱控制 cmd=" + cmd + " -> " + ret);
            return ret == 0 ? "OK TRUNK " + cmd : "ERR TRUNK " + ret;
        } catch (Throwable e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            Log.w(TAG, "后备箱控制失败 cmd=" + cmd, cause);
            return "ERR TRUNK " + cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
    }

    private static int readManagerInt(int deviceId, int featureId) {
        if (autoManager == null || managerGetInt == null) {
            return Integer.MIN_VALUE;
        }
        try {
            managerGetInt.setAccessible(true);
            Object result = managerGetInt.invoke(autoManager, deviceId, featureId);
            return result instanceof Number ? ((Number) result).intValue() : Integer.MIN_VALUE;
        } catch (Throwable e) {
            Log.d(TAG, "读取特性失败: dev=" + deviceId + ", fid=0x"
                    + Integer.toHexString(featureId) + ", " + e);
            return Integer.MIN_VALUE;
        }
    }

    /**
     * Видеорегистратор: приоритет у getDrivingRecorder приборной панели, затем настроек
     * Значение > 0 считается активной записью
     */
    private static int readDrivingRecorder() {
        int value = readInstrumentInt("getDrivingRecorder");
        if (value == Integer.MIN_VALUE) {
            value = readSettingInt("getDrivingRecorder");
        }
        if (value == Integer.MIN_VALUE) {
            value = readSettingInt("getDrivingRecorderSwitchState");
        }
        if (value == Integer.MIN_VALUE) {
            return -1;
        }
        return value > 0 ? 1 : 0;
    }

    private static int readInstrumentInt(String name) {
        Object result = invokeNoArg(instrumentClass, instrumentDevice, new String[]{name});
        return result instanceof Number ? ((Number) result).intValue() : Integer.MIN_VALUE;
    }

    private static int readSettingInt(String name) {
        Object result = invokeNoArg(settingClass, settingDevice, new String[]{name});
        return result instanceof Number ? ((Number) result).intValue() : Integer.MIN_VALUE;
    }

    /** Передача: BYDAutoGearboxDevice.getGearboxAutoModeType() */
    private static int readGear() {
        Object result = invokeNoArg(gearboxClass, gearboxDevice,
                new String[]{"getGearboxAutoModeType", "getCurrentGear"});
        return result instanceof Number ? ((Number) result).intValue() : -1;
    }

    private static int readStatisticInt(String name) {
        Object result = invokeNoArg(statisticClass, statisticDevice, new String[]{name});
        if (!(result instanceof Number)) {
            return -1;
        }
        double value = ((Number) result).doubleValue();
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0 || value > 9999) {
            return -1;
        }
        return (int) Math.round(value);
    }

    private static int readStatisticPercent(String name) {
        Object result = invokeNoArg(statisticClass, statisticDevice, new String[]{name});
        if (!(result instanceof Number)) {
            return -1;
        }
        double value = ((Number) result).doubleValue();
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0 || value > 100) {
            return -1;
        }
        return (int) Math.round(value);
    }

    private static Object invokeNoArg(Class<?> cls, Object device, String[] names) {
        if (cls == null || device == null) {
            return null;
        }
        Method method = findMethod(cls, names, 0);
        if (method == null) {
            return null;
        }
        try {
            method.setAccessible(true);
            return method.invoke(device);
        } catch (Throwable e) {
            Log.w(TAG, "读取失败: " + names[0] + ", " + e);
            return null;
        }
    }

    /** Приоритет у методов AcDevice, затем по Feature ID через Manager */
    private static int readState(String key) {
        int value = readDevice(key);
        if (value < 0) {
            value = readManager(key);
        }
        return value;
    }

    private static int readDevice(String key) {
        String[] names = DEVICE_GETTERS.get(key);
        if (!deviceReady || names == null) {
            return -1;
        }
        Method method = findMethod(acClass, names, 0);
        if (method == null) {
            return -1;
        }
        try {
            method.setAccessible(true);
            Object result = method.invoke(acDevice);
            return result instanceof Number ? ((Number) result).intValue() : -1;
        } catch (Throwable e) {
            Log.w(TAG, "读取失败: " + names[0] + ", " + e);
            return -1;
        }
    }

    private static int readManager(String key) {
        if (!managerReady) {
            return -1;
        }
        String featureName = stateFeatureName(key);
        Integer id = featureId(featureName, STATE_FALLBACK.get(featureName));
        if (id == null) {
            return -1;
        }
        int value = managerGetInt(0, id);
        if (value < 0) {
            value = managerGetInt(1000, id);
        }
        return value;
    }

    private static int managerGetInt(int module, int featureId) {
        try {
            Object result = managerGetInt.invoke(autoManager, module, featureId);
            return result instanceof Number ? ((Number) result).intValue() : -1;
        } catch (Throwable e) {
            Log.w(TAG, "Manager.getInt 失败: module=" + module + ", feature=" + featureId + ", " + e);
            return -1;
        }
    }

    private static String setValue(String key, int value) {
        if (!deviceReady && !managerReady) {
            return "ERR BYD_SDK_UNAVAILABLE";
        }
        if (!checkRange(key, value)) {
            return "ERR RANGE";
        }
        if (deviceReady && setDevice(key, value)) {
            Log.i(TAG, "写入成功(AcDevice): " + key + "=" + value);
            return "OK " + key + "=" + value;
        }
        if (managerReady && setManager(key, value)) {
            Log.i(TAG, "写入成功(Manager): " + key + "=" + value);
            return "OK " + key + "=" + value;
        }
        return "ERR NO_SETTER_" + key;
    }

    private static boolean setDevice(String key, int value) {
        String[] setters = DEVICE_SETTERS.get(key);
        if (!deviceReady || setters == null) {
            return false;
        }
        Method method = findMethod(acClass, setters, 1);
        if (method == null) {
            return false;
        }
        try {
            method.setAccessible(true);
            method.invoke(acDevice, convert(method.getParameterTypes()[0], value));
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "写入失败(AcDevice): " + key + "=" + value + ", " + e);
            return false;
        }
    }

    private static boolean setManager(String key, int value) {
        if (!managerReady) {
            return false;
        }
        if ("power".equals(key)) {
            boolean ok = managerSetInt("AC_POWER_STATE_SET", value);
            if (value == 0) {
                managerSetInt("AC_REAR_POWER_STATE_SET", 0);
            }
            return ok;
        }
        String featureName = setFeatureName(key);
        if (featureName == null) {
            return false;
        }
        return managerSetInt(featureName, value);
    }

    private static boolean managerSetInt(String featureName, int value) {
        Integer id = featureId(featureName, SET_FALLBACK.get(featureName));
        if (id == null) {
            return false;
        }
        try {
            managerSetInt.invoke(autoManager, 1000, id, value);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "Manager.setInt 失败: " + featureName + "=" + value + ", " + e);
            return false;
        }
    }

    private static Integer featureId(String name, Integer fallback) {
        Integer id = FEATURE_IDS.get(name);
        return id != null ? id : fallback;
    }

    private static String setFeatureName(String key) {
        switch (key) {
            case "temp":
                return "AC_TEMP_MAIN_SET";
            case "wind":
                return "AC_WIND_LEVEL_SET";
            case "mode":
                return "AC_WIND_MODE_SET";
            case "cycle":
                return "AC_CYCLE_MODE_SET";
            case "frontDefrost":
                return "AC_DEFROST_FRONT_STATE_SET";
            case "rearDefrost":
                return "AC_DEFROST_REAR_STATE_SET";
            case "compressor":
                return "AC_COMPRESSOR_MODE_SET";
            case "auto":
                return "AC_CTRL_MODE_SET";
            case "ventilation":
                return "AC_VENTILATION_STATE_SET";
            case "separate":
                return "AC_TEMPCTRL_SEPARATE_STATE_SET";
            case "airClean":
                return "AC_QUICK_CLEAN_AIR_SET";
            default:
                return null;
        }
    }

    private static String stateFeatureName(String key) {
        switch (key) {
            case "power":
                return "AC_POWER_STATE";
            case "temp":
                return "AC_TEMP_MAIN";
            case "wind":
                return "AC_WIND_LEVEL";
            case "mode":
                return "AC_WIND_MODE";
            case "cycle":
                return "AC_CYCLE_MODE";
            case "frontDefrost":
                return "AC_DEFROST_FRONT_STATE";
            case "rearDefrost":
                return "AC_DEFROST_REAR_STATE";
            default:
                return null;
        }
    }

    private static boolean checkRange(String key, int value) {
        switch (key) {
            case "power":
            case "cycle":
            case "frontDefrost":
            case "rearDefrost":
            case "compressor":
            case "auto":
            case "ventilation":
            case "separate":
            case "airClean":
                return value == 0 || value == 1;
            case "temp":
                return value >= 16 && value <= 33;
            case "wind":
            case "mode":
                return value >= 0 && value <= 7;
            default:
                return false;
        }
    }

    private static Method findMethod(Class<?> cls, String[] names, int paramCount) {
        if (cls == null) {
            return null;
        }
        for (String name : names) {
            for (Method method : cls.getMethods()) {
                if (method.getName().equals(name)
                        && method.getParameterTypes().length == paramCount) {
                    return method;
                }
            }
        }
        return null;
    }

    private static Object convert(Class<?> type, int value) {
        if (type == int.class || type == Integer.class) {
            return value;
        }
        if (type == boolean.class || type == Boolean.class) {
            return value != 0;
        }
        if (type == byte.class || type == Byte.class) {
            return (byte) value;
        }
        if (type == short.class || type == Short.class) {
            return (short) value;
        }
        if (type == long.class || type == Long.class) {
            return (long) value;
        }
        if (type == float.class || type == Float.class) {
            return (float) value;
        }
        if (type == double.class || type == Double.class) {
            return (double) value;
        }
        return value;
    }
}
