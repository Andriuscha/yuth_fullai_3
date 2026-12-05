package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * 在应用进程内直接调用 BYD SDK。
 * 门锁等模块需要 BYDAUTO_*_COMMON 运行时权限，shell 进程没有该权限，
 * 所以不能走 accore 的 app_process。
 */
public final class CarSdkHelper {
    private static final String TAG = "CarSdkHelper";
    private static final int ERROR = Integer.MIN_VALUE;

    private static Class<?> settingClass;
    private static Object settingDevice;
    private static boolean settingInit;

    private static Class<?> instrumentClass;
    private static Object instrumentDevice;
    private static boolean instrumentInit;
    private static long lastInstrumentAttemptAt;
    private static int lastDrivingRecorder = -1;

    /**
     * 行车记录仪状态缓存时间。
     * 车机 SDK 每次查询都会打印 getDrivingRecorderSwitchState 日志，
     * 而桌面状态栏每秒轮询一次，这里做节流，避免日志刷屏。
     */
    private static final long DRIVING_RECORDER_CACHE_MS = 10000L;
    private static int lastDrivingRecorderValue = -1;
    private static long lastDrivingRecorderReadAt;

    private CarSdkHelper() {
    }

    private static synchronized boolean initSetting(Context context) {
        if (settingInit) {
            return settingDevice != null;
        }
        settingInit = true;
        try {
            settingClass = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice");
            Method getInstance = settingClass.getMethod("getInstance", Context.class);
            settingDevice = getInstance.invoke(null, context.getApplicationContext());
            Log.i(TAG, "BYDAutoSettingDevice инициализирован");
        } catch (Throwable e) {
            Log.w(TAG, "Ошибка инициализации BYDAutoSettingDevice: " + e);
        }
        return settingDevice != null;
    }

    private static synchronized boolean initInstrument(Context context) {
        if (instrumentInit) {
            return instrumentDevice != null;
        }
        // 未就绪时最多每 60 秒重试一次，避免每秒轮询都初始化
        long now = System.currentTimeMillis();
        if (now - lastInstrumentAttemptAt < 60000L) {
            return false;
        }
        lastInstrumentAttemptAt = now;
        try {
            instrumentClass = Class.forName("android.hardware.bydauto.instrument.BYDAutoInstrumentDevice");
            Method getInstance = instrumentClass.getMethod("getInstance", Context.class);
            instrumentDevice = getInstance.invoke(null, context.getApplicationContext());
            // 权限尚未授予时 getInstance 可能返回 null，允许下次重试
            instrumentInit = instrumentDevice != null;
            Log.i(TAG, "BYDAutoInstrumentDevice: " + (instrumentDevice != null ? "инициализирован" : "вернул null"));
        } catch (Throwable e) {
            Log.w(TAG, "Ошибка инициализации BYDAutoInstrumentDevice: " + e);
        }
        return instrumentDevice != null;
    }

    /**
     * 读取行车记录仪状态。
     *
     * 优先级与第三方桌面一致：
     * 仪表 getDrivingRecorder -> 设置 getDrivingRecorder -> 设置 getDrivingRecorderSwitchState。
     * 返回 1=录制/开启，0=关闭，-1=读取失败。
     */
    public static int readDrivingRecorder(Context context) {
        long now = SystemClock.elapsedRealtime();
        if (lastDrivingRecorderValue >= 0
                && now - lastDrivingRecorderReadAt < DRIVING_RECORDER_CACHE_MS) {
            return lastDrivingRecorderValue;
        }
        Integer value = null;
        // 优先直接调用（不受 Hidden API 反射限制）
        try {
            value = BydDeviceDirect.readInstrumentDrivingRecorder(context);
        } catch (Throwable e) {
            Log.w(TAG, "Ошибка прямого чтения видеорегистратора (приборная панель): " + e);
        }
        if (value == null) {
            try {
                value = BydDeviceDirect.readSettingDrivingRecorder(context);
            } catch (Throwable e) {
                Log.w(TAG, "Ошибка прямого чтения видеорегистратора (настройки): " + e);
            }
        }
        // 直读不可用时回退到反射
        if (value == null && initInstrument(context)) {
            value = invokeInt(instrumentClass, instrumentDevice, "getDrivingRecorder");
        }
        if (value == null && initSetting(context)) {
            value = invokeInt(settingClass, settingDevice, "getDrivingRecorder");
            if (value == null) {
                value = invokeInt(settingClass, settingDevice, "getDrivingRecorderSwitchState");
            }
        }
        int result = value == null ? -1 : (value > 0 ? 1 : 0);
        if (result >= 0) {
            lastDrivingRecorderValue = result;
            lastDrivingRecorderReadAt = now;
        }
        if (result != lastDrivingRecorder) {
            Log.i(TAG, "Состояние видеорегистратора: raw=" + value + " -> " + result);
            lastDrivingRecorder = result;
        }
        return result;
    }

    private static Integer invokeInt(Class<?> cls, Object device, String name) {
        if (cls == null || device == null) {
            return null;
        }
        try {
            Method method = cls.getMethod(name);
            Object result = method.invoke(device);
            return result instanceof Number ? ((Number) result).intValue() : null;
        } catch (Throwable e) {
            Log.w(TAG, "Ошибка чтения " + name + ": " + e);
            return null;
        }
    }

    /**
     * 中控门锁，返回 0 表示命令下发成功。
     */
    public static int setDoorLock(Context context, boolean locked) {
        if (!initSetting(context)) {
            return ERROR;
        }
        int value = locked ? 1 : 0;
        try {
            Method method = settingClass.getMethod("setDoorLock", int.class);
            Object result = method.invoke(settingDevice, value);
            int ret = result instanceof Number ? ((Number) result).intValue() : ERROR;
            Log.i(TAG, "setDoorLock(" + value + ") -> " + ret);
            return ret;
        } catch (Throwable e) {
            Throwable cause = e instanceof InvocationTargetException && e.getCause() != null
                    ? e.getCause() : e;
            Log.w(TAG, "Ошибка setDoorLock (" + cause.getClass().getSimpleName() + "): "
                    + cause.getMessage(), cause);
            return ERROR;
        }
    }

}
