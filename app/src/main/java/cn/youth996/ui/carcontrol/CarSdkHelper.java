package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Прямой вызов BYD SDK из процесса приложения.
 * Для модулей вроде замков дверей нужны runtime-разрешения BYDAUTO_*_COMMON, которых нет у shell,
 * поэтому их нельзя выполнять через app_process accore.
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
     * Время кэширования статуса видеорегистратора (DVR).
     * Каждый запрос к SDK пишет в лог getDrivingRecorderSwitchState,
     * а панель статуса опрашивает раз в секунду — троттлинг предотвращает спам в логах.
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
        // Если не готово — повторяем не чаще раза в 60 секунд
        long now = System.currentTimeMillis();
        if (now - lastInstrumentAttemptAt < 60000L) {
            return false;
        }
        lastInstrumentAttemptAt = now;
        try {
            instrumentClass = Class.forName("android.hardware.bydauto.instrument.BYDAutoInstrumentDevice");
            Method getInstance = instrumentClass.getMethod("getInstance", Context.class);
            instrumentDevice = getInstance.invoke(null, context.getApplicationContext());
            // Если права ещё не выданы, getInstance может вернуть null — разрешаем повторную попытку
            instrumentInit = instrumentDevice != null;
            Log.i(TAG, "BYDAutoInstrumentDevice: " + (instrumentDevice != null ? "инициализирован" : "вернул null"));
        } catch (Throwable e) {
            Log.w(TAG, "Ошибка инициализации BYDAutoInstrumentDevice: " + e);
        }
        return instrumentDevice != null;
    }

    /**
     * Чтение статуса видеорегистратора (DVR).
     *
     * Порядок приоритета:
     * приборная панель getDrivingRecorder -> настройки getDrivingRecorder -> getDrivingRecorderSwitchState.
     * Возвращает 1=пишет/вкл, 0=выкл, -1=ошибка чтения.
     */
    public static int readDrivingRecorder(Context context) {
        long now = SystemClock.elapsedRealtime();
        if (lastDrivingRecorderValue >= 0
                && now - lastDrivingRecorderReadAt < DRIVING_RECORDER_CACHE_MS) {
            return lastDrivingRecorderValue;
        }
        Integer value = null;
        // Сначала прямой вызов (обходит ограничения рефлексии Hidden API)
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
        // При недоступности — переходим на рефлексию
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
     * Управление центральным замком; 0 означает успешную отправку команды.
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
