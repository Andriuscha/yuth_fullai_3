package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.util.Log;

/**
 * 直接调用 BYD 隐藏接口（编译期 stub，运行时解析到车机 framework）。
 *
 * 反射调用隐藏 API 在 Android P+ 会被 blacklist 拒绝，但直接字节码调用不受 Hidden API 限制。
 * 仅在 BYD 车机上可用；其它设备引用此类会抛 NoClassDefFoundError，由调用方捕获。
 */
final class BydDeviceDirect {

    private static final String TAG = "BydDeviceDirect";

    /** 该车型仪表设备没有 getDrivingRecorder 方法，首次失败后不再尝试 */
    private static boolean instrumentMethodMissing;

    private BydDeviceDirect() {
    }

    /** 仪表 getDrivingRecorder，失败返回 null */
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

    /** 设置 getDrivingRecorder，失败再试 getDrivingRecorderSwitchState，均失败返回 null */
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
