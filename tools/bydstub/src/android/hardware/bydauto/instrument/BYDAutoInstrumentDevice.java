package android.hardware.bydauto.instrument;

import android.content.Context;

/**
 * 编译期桩类：仅用于直接调用 BYD 隐藏接口，不参与打包。
 */
public class BYDAutoInstrumentDevice {

    public static BYDAutoInstrumentDevice getInstance(Context context) {
        return null;
    }

    public int getDrivingRecorder() {
        return -1;
    }
}
