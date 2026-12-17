package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.util.Log;

/**
 * Прямой вызов скрытого API BYD (заглушки при сборке, в рантайме связываются с framework ГУ).
 *
 * Рефлексия на скрытом API на Android P+ блокируется blacklist, а прямые вызовы байткода проходят.
 * Работает только на ГУ BYD; на обычных устройствах выбросит NoClassDefFoundError (перехватывается вызывающим кодом).
 */
final class BydDeviceDirect {

    private static final String TAG = "BydDeviceDirect";

    /** На этой модели в приборной панели нет getDrivingRecorder — после первой ошибки не повторяем */
    private static boolean instrumentMethodMissing;

    private BydDeviceDirect() {
    }

    /** getDrivingRecorder приборной панели, при ошибке возвращает null */
    static Integer readInstrumentDrivingRecorder(Context context) {
        if (instrumentMethodMissing) {
            return null;
        }
        android.hardware.bydauto.instrument.BYDAutoInstrumentDevice device =
                android.hardware.bydauto.instrument.BYDAutoInstrumentDevice
                        .getInstance(context.getApplicationContext());
        if (device == null) {
            return null;
        }
        try {
            return device.getDrivingRecorder();
        } catch (NoSuchMethodError e) {
            instrumentMethodMissing = true;
            Log.i(TAG, "Метод getDrivingRecorder отсутствует, используем устройство настроек");
            return null;
        }
    }

    /** getDrivingRecorder настроек, затем getDrivingRecorderSwitchState; при ошибке null */
    static Integer readSettingDrivingRecorder(Context context) {
        android.hardware.bydauto.setting.BYDAutoSettingDevice device =
                android.hardware.bydauto.setting.BYDAutoSettingDevice
                        .getInstance(context.getApplicationContext());
        if (device == null) {
            return null;
        }
        try {
            return device.getDrivingRecorder();
        } catch (Throwable ignored) {
            return device.getDrivingRecorderSwitchState();
        }
    }
}
