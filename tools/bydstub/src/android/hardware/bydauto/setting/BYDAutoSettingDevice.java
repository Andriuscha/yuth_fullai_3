package android.hardware.bydauto.setting;

import android.content.Context;

/**
 * 编译期桩类：仅用于让应用代码能“直接调用”BYD 隐藏接口，
 * 不会被 dex 打包，运行时解析到车机 framework 中的真实实现。
 */
public class BYDAutoSettingDevice {

    public static BYDAutoSettingDevice getInstance(Context context) {
        return null;
    }

    public int getDrivingRecorder() {
        return -1;
    }

    public int getDrivingRecorderSwitchState() {
        return -1;
    }
}
