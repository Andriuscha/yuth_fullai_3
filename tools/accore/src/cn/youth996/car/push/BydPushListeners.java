package cn.youth996.car.push;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.hardware.bydauto.BYDAutoEventValue;
import android.hardware.bydauto.ac.AbsBYDAutoAcListener;
import android.hardware.bydauto.adas.AbsBYDAutoADASListener;
import android.hardware.bydauto.audio.AbsBYDAutoAudioListener;
import android.hardware.bydauto.auxiliary.AbsBYDAutoAuxListener;
import android.hardware.bydauto.bigdata.AbsBYDAutoBigDataListener;
import android.hardware.bydauto.bodywork.AbsBYDAutoBodyworkListener;
import android.hardware.bydauto.charging.AbsBYDAutoChargingListener;
import android.hardware.bydauto.collision.AbsBYDAutoCollisionListener;
import android.hardware.bydauto.doorlock.AbsBYDAutoDoorLockListener;
import android.hardware.bydauto.doormirror.AbsBYDAutoRearViewMirrorListener;
import android.hardware.bydauto.energy.AbsBYDAutoEnergyListener;
import android.hardware.bydauto.engine.AbsBYDAutoEngineListener;
import android.hardware.bydauto.funcnotice.AbsBYDAutoFuncNoticeListener;
import android.hardware.bydauto.gb.AbsBYDAutoGBListener;
import android.hardware.bydauto.gearbox.AbsBYDAutoGearboxListener;
import android.hardware.bydauto.instrument.AbsBYDAutoInstrumentListener;
import android.hardware.bydauto.light.AbsBYDAutoLightListener;
import android.hardware.bydauto.location.AbsBYDAutoLocationListener;
import android.hardware.bydauto.motor.AbsBYDAutoMotorListener;
import android.hardware.bydauto.mqtt.AbsBYDAutoMqttListener;
import android.hardware.bydauto.ota.AbsBYDAutoOtaListener;
import android.hardware.bydauto.panorama.AbsBYDAutoPanoramaListener;
import android.hardware.bydauto.phone.AbsBYDAutoPhoneListener;
import android.hardware.bydauto.pm2p5.AbsBYDAutoPM2p5Listener;
import android.hardware.bydauto.power.AbsBYDAutoPowerListener;
import android.hardware.bydauto.qcfs.AbsBYDAutoQcfsListener;
import android.hardware.bydauto.radar.AbsBYDAutoRadarListener;
import android.hardware.bydauto.radio.AbsBYDAutoRadioListener;
import android.hardware.bydauto.reminder.AbsBYDAutoReminderListener;
import android.hardware.bydauto.rescue.AbsBYDAutoRescueListener;
import android.hardware.bydauto.rse.AbsBYDAutoRSEListener;
import android.hardware.bydauto.safetybelt.AbsBYDAutoSafetyBeltListener;
import android.hardware.bydauto.security.AbsBYDAutoSecurityListener;
import android.hardware.bydauto.sensor.AbsBYDAutoSensorListener;
import android.hardware.bydauto.setting.AbsBYDAutoSettingListener;
import android.hardware.bydauto.special.AbsBYDAutoSpecialListener;
import android.hardware.bydauto.speed.AbsBYDAutoSpeedListener;
import android.hardware.bydauto.statistic.AbsBYDAutoStatisticListener;
import android.hardware.bydauto.test.AbsBYDAutoTestListener;
import android.hardware.bydauto.time.AbsBYDAutoTimeListener;
import android.hardware.bydauto.tyre.AbsBYDAutoTyreListener;
import android.hardware.bydauto.vehicledata.AbsBYDAutoVehicleDataListener;
import android.hardware.bydauto.version.AbsBYDAutoVersionListener;
import android.hardware.bydauto.wiper.AbsBYDAutoWiperListener;
import android.hardware.bydauto.yun.AbsBYDAutoYunListener;
import android.os.SystemClock;
import android.util.Log;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Concrete Java subclasses of every AbsBYDAuto*Listener in the BYD firmware.
 * Firmware rejects dynamic Proxy over IBYDAutoListener and declares onDataChanged() final,
 * so each device needs a genuine static subclass overriding onDataEventChanged().
 *
 * Each inner class is loaded lazily by JVM/ART only when that device is requested,
 * so missing vendor classes on a specific head unit only fail that single device.
 */
public final class BydPushListeners {

    private static final String TAG = "BydPush";

    public interface Sink {
        void onEvent(int device, int fid, int intValue, double doubleValue, long tsElapsed);
    }

    /**
     * ContextWrapper that bypasses local enforceCallingOrSelfPermission checks
     * (required for BYDAutoBodyworkDevice / BYDAutoTyreDevice under shell uid in app_process).
     */
    public static final class PermissiveContext extends ContextWrapper {
        public PermissiveContext(Context base) {
            super(base);
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }

        @Override
        public int checkCallingOrSelfPermission(String permission) {
            return PackageManager.PERMISSION_GRANTED;
        }

        @Override
        public int checkSelfPermission(String permission) {
            return PackageManager.PERMISSION_GRANTED;
        }

        @Override
        public int checkPermission(String permission, int pid, int uid) {
            return PackageManager.PERMISSION_GRANTED;
        }

        @Override
        public void enforceCallingOrSelfPermission(String permission, String message) {
            // No-op: autoservice validates shell privilege server-side.
        }

        @Override
        public void enforceCallingPermission(String permission, String message) {
            // No-op
        }

        @Override
        public void enforcePermission(String permission, int pid, int uid, String message) {
            // No-op
        }
    }

    public static final Map<Integer, String> DEVICE_CLASSES;

    static {
        Map<Integer, String> m = new HashMap<>();
        m.put(1000, "android.hardware.bydauto.ac.BYDAutoAcDevice");
        m.put(1001, "android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice");
        m.put(1002, "android.hardware.bydauto.audio.BYDAutoAudioDevice");
        m.put(1004, "android.hardware.bydauto.light.BYDAutoLightDevice");
        m.put(1005, "android.hardware.bydauto.power.BYDAutoPowerDevice");
        m.put(1006, "android.hardware.bydauto.energy.BYDAutoEnergyDevice");
        m.put(1007, "android.hardware.bydauto.instrument.BYDAutoInstrumentDevice");
        m.put(1008, "android.hardware.bydauto.pm2p5.BYDAutoPM2p5Device");
        m.put(1009, "android.hardware.bydauto.charging.BYDAutoChargingDevice");
        m.put(1010, "android.hardware.bydauto.security.BYDAutoSecurityDevice");
        m.put(1011, "android.hardware.bydauto.gearbox.BYDAutoGearboxDevice");
        m.put(1012, "android.hardware.bydauto.engine.BYDAutoEngineDevice");
        m.put(1013, "android.hardware.bydauto.speed.BYDAutoSpeedDevice");
        m.put(1014, "android.hardware.bydauto.statistic.BYDAutoStatisticDevice");
        m.put(1015, "android.hardware.bydauto.collision.BYDAutoCollisionDevice");
        m.put(1016, "android.hardware.bydauto.tyre.BYDAutoTyreDevice");
        m.put(1017, "android.hardware.bydauto.location.BYDAutoLocationDevice");
        m.put(1019, "android.hardware.bydauto.auxiliary.BYDAutoAuxDevice");
        m.put(1020, "android.hardware.bydauto.motor.BYDAutoMotorDevice");
        m.put(1021, "android.hardware.bydauto.radio.BYDAutoRadioDevice");
        m.put(1022, "android.hardware.bydauto.test.BYDAutoTestDevice");
        m.put(1023, "android.hardware.bydauto.setting.BYDAutoSettingDevice");
        m.put(1024, "android.hardware.bydauto.time.BYDAutoTimeDevice");
        m.put(1025, "android.hardware.bydauto.radar.BYDAutoRadarDevice");
        m.put(1026, "android.hardware.bydauto.reminder.BYDAutoReminderDevice");
        m.put(1027, "android.hardware.bydauto.version.BYDAutoVersionDevice");
        m.put(1028, "android.hardware.bydauto.funcnotice.BYDAutoFuncNoticeDevice");
        m.put(1029, "android.hardware.bydauto.phone.BYDAutoPhoneDevice");
        m.put(1030, "android.hardware.bydauto.cputemprature.BYDAutoCpuTempratureDevice");
        m.put(1031, "android.hardware.bydauto.panorama.BYDAutoPanoramaDevice");
        m.put(1032, "android.hardware.bydauto.ota.BYDAutoOtaDevice");
        m.put(1033, "android.hardware.bydauto.mqtt.BYDAutoMqttDevice");
        m.put(1034, "android.hardware.bydauto.yun.BYDAutoYunDevice");
        m.put(1036, "android.hardware.bydauto.qcfs.BYDAutoQcfsDevice");
        m.put(1037, "android.hardware.bydauto.signal.BYDAutoSignalDevice");
        m.put(1038, "android.hardware.bydauto.adas.BYDAutoADASDevice");
        m.put(1039, "android.hardware.bydauto.gb.BYDAutoGBDevice");
        m.put(1040, "android.hardware.bydauto.rescue.BYDAutoRescueDevice");
        m.put(1041, "android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice");
        m.put(1042, "android.hardware.bydauto.safetybelt.BYDAutoSafetyBeltDevice");
        m.put(1043, "android.hardware.bydauto.sensor.BYDAutoSensorDevice");
        m.put(1045, "android.hardware.bydauto.dtc.BYDAutoDtcDevice");
        m.put(1046, "android.hardware.bydauto.wiper.BYDAutoWiperDevice");
        m.put(1047, "android.hardware.bydauto.doormirror.BYDAutoRearViewMirrorDevice");
        m.put(1048, "android.hardware.bydauto.vehicledata.BYDAutoVehicleDataDevice");
        m.put(1049, "android.hardware.bydauto.special.BYDAutoSpecialDevice");
        m.put(1061, "android.hardware.bydauto.bigdata.BYDAutoBigDataDevice");
        m.put(1062, "android.hardware.bydauto.rse.BYDAutoRSEDevice");
        DEVICE_CLASSES = Collections.unmodifiableMap(m);
    }

    private BydPushListeners() {
    }

    public static Object createForDevice(int dev, Sink sink) {
        switch (dev) {
            case 1000: return new AcListener(dev, sink);
            case 1001: return new BodyworkListener(dev, sink);
            case 1002: return new AudioListener(dev, sink);
            case 1004: return new LightListener(dev, sink);
            case 1005: return new PowerListener(dev, sink);
            case 1006: return new EnergyListener(dev, sink);
            case 1007: return new InstrumentListener(dev, sink);
            case 1008: return new PM2p5Listener(dev, sink);
            case 1009: return new ChargingListener(dev, sink);
            case 1010: return new SecurityListener(dev, sink);
            case 1011: return new GearboxListener(dev, sink);
            case 1012: return new EngineListener(dev, sink);
            case 1013: return new SpeedListener(dev, sink);
            case 1014: return new StatisticListener(dev, sink);
            case 1015: return new CollisionListener(dev, sink);
            case 1016: return new TyreListener(dev, sink);
            case 1017: return new LocationListener(dev, sink);
            case 1019: return new AuxListener(dev, sink);
            case 1020: return new MotorListener(dev, sink);
            case 1021: return new RadioListener(dev, sink);
            case 1022: return new TestListener(dev, sink);
            case 1023: return new SettingListener(dev, sink);
            case 1024: return new TimeListener(dev, sink);
            case 1025: return new RadarListener(dev, sink);
            case 1026: return new ReminderListener(dev, sink);
            case 1027: return new VersionListener(dev, sink);
            case 1028: return new FuncNoticeListener(dev, sink);
            case 1029: return new PhoneListener(dev, sink);
            case 1031: return new PanoramaListener(dev, sink);
            case 1032: return new OtaListener(dev, sink);
            case 1033: return new MqttListener(dev, sink);
            case 1034: return new YunListener(dev, sink);
            case 1036: return new QcfsListener(dev, sink);
            case 1038: return new ADASListener(dev, sink);
            case 1039: return new GBListener(dev, sink);
            case 1040: return new RescueListener(dev, sink);
            case 1041: return new DoorLockListener(dev, sink);
            case 1042: return new SafetyBeltListener(dev, sink);
            case 1043: return new SensorListener(dev, sink);
            case 1046: return new WiperListener(dev, sink);
            case 1047: return new RearViewMirrorListener(dev, sink);
            case 1048: return new VehicleDataListener(dev, sink);
            case 1049: return new SpecialListener(dev, sink);
            case 1061: return new BigDataListener(dev, sink);
            case 1062: return new RSEListener(dev, sink);
            default: return null;
        }
    }

    private static void safeDispatch(int dev, Sink sink, int eventType, BYDAutoEventValue eventValue) {
        if (sink == null || eventValue == null) {
            return;
        }
        try {
            sink.onEvent(dev, eventType, eventValue.intValue, eventValue.doubleValue,
                    SystemClock.elapsedRealtime());
        } catch (Throwable t) {
            Log.w(TAG, "dispatch error dev=" + dev + " fid=" + eventType + ": " + t);
        }
    }

    private static void safeError(int dev, int errCode, String errMessage) {
        Log.w(TAG, "listener error dev=" + dev + " code=" + errCode
                + " msg=" + (errMessage != null ? errMessage : "-"));
    }

    public static final class AcListener extends AbsBYDAutoAcListener {
        private final int dev; private final Sink sink;
        public AcListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class BodyworkListener extends AbsBYDAutoBodyworkListener {
        private final int dev; private final Sink sink;
        public BodyworkListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class AudioListener extends AbsBYDAutoAudioListener {
        private final int dev; private final Sink sink;
        public AudioListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class LightListener extends AbsBYDAutoLightListener {
        private final int dev; private final Sink sink;
        public LightListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class PowerListener extends AbsBYDAutoPowerListener {
        private final int dev; private final Sink sink;
        public PowerListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class EnergyListener extends AbsBYDAutoEnergyListener {
        private final int dev; private final Sink sink;
        public EnergyListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class InstrumentListener extends AbsBYDAutoInstrumentListener {
        private final int dev; private final Sink sink;
        public InstrumentListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class PM2p5Listener extends AbsBYDAutoPM2p5Listener {
        private final int dev; private final Sink sink;
        public PM2p5Listener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class ChargingListener extends AbsBYDAutoChargingListener {
        private final int dev; private final Sink sink;
        public ChargingListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class SecurityListener extends AbsBYDAutoSecurityListener {
        private final int dev; private final Sink sink;
        public SecurityListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class GearboxListener extends AbsBYDAutoGearboxListener {
        private final int dev; private final Sink sink;
        public GearboxListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class EngineListener extends AbsBYDAutoEngineListener {
        private final int dev; private final Sink sink;
        public EngineListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class SpeedListener extends AbsBYDAutoSpeedListener {
        private final int dev; private final Sink sink;
        public SpeedListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class StatisticListener extends AbsBYDAutoStatisticListener {
        private final int dev; private final Sink sink;
        public StatisticListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class CollisionListener extends AbsBYDAutoCollisionListener {
        private final int dev; private final Sink sink;
        public CollisionListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class TyreListener extends AbsBYDAutoTyreListener {
        private final int dev; private final Sink sink;
        public TyreListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class LocationListener extends AbsBYDAutoLocationListener {
        private final int dev; private final Sink sink;
        public LocationListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class AuxListener extends AbsBYDAutoAuxListener {
        private final int dev; private final Sink sink;
        public AuxListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class MotorListener extends AbsBYDAutoMotorListener {
        private final int dev; private final Sink sink;
        public MotorListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class RadioListener extends AbsBYDAutoRadioListener {
        private final int dev; private final Sink sink;
        public RadioListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class TestListener extends AbsBYDAutoTestListener {
        private final int dev; private final Sink sink;
        public TestListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class SettingListener extends AbsBYDAutoSettingListener {
        private final int dev; private final Sink sink;
        public SettingListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class TimeListener extends AbsBYDAutoTimeListener {
        private final int dev; private final Sink sink;
        public TimeListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class RadarListener extends AbsBYDAutoRadarListener {
        private final int dev; private final Sink sink;
        public RadarListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class ReminderListener extends AbsBYDAutoReminderListener {
        private final int dev; private final Sink sink;
        public ReminderListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class VersionListener extends AbsBYDAutoVersionListener {
        private final int dev; private final Sink sink;
        public VersionListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class FuncNoticeListener extends AbsBYDAutoFuncNoticeListener {
        private final int dev; private final Sink sink;
        public FuncNoticeListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class PhoneListener extends AbsBYDAutoPhoneListener {
        private final int dev; private final Sink sink;
        public PhoneListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class PanoramaListener extends AbsBYDAutoPanoramaListener {
        private final int dev; private final Sink sink;
        public PanoramaListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class OtaListener extends AbsBYDAutoOtaListener {
        private final int dev; private final Sink sink;
        public OtaListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class MqttListener extends AbsBYDAutoMqttListener {
        private final int dev; private final Sink sink;
        public MqttListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class YunListener extends AbsBYDAutoYunListener {
        private final int dev; private final Sink sink;
        public YunListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class QcfsListener extends AbsBYDAutoQcfsListener {
        private final int dev; private final Sink sink;
        public QcfsListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class ADASListener extends AbsBYDAutoADASListener {
        private final int dev; private final Sink sink;
        public ADASListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class GBListener extends AbsBYDAutoGBListener {
        private final int dev; private final Sink sink;
        public GBListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class RescueListener extends AbsBYDAutoRescueListener {
        private final int dev; private final Sink sink;
        public RescueListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class DoorLockListener extends AbsBYDAutoDoorLockListener {
        private final int dev; private final Sink sink;
        public DoorLockListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class SafetyBeltListener extends AbsBYDAutoSafetyBeltListener {
        private final int dev; private final Sink sink;
        public SafetyBeltListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class SensorListener extends AbsBYDAutoSensorListener {
        private final int dev; private final Sink sink;
        public SensorListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class WiperListener extends AbsBYDAutoWiperListener {
        private final int dev; private final Sink sink;
        public WiperListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class RearViewMirrorListener extends AbsBYDAutoRearViewMirrorListener {
        private final int dev; private final Sink sink;
        public RearViewMirrorListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class VehicleDataListener extends AbsBYDAutoVehicleDataListener {
        private final int dev; private final Sink sink;
        public VehicleDataListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class SpecialListener extends AbsBYDAutoSpecialListener {
        private final int dev; private final Sink sink;
        public SpecialListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class BigDataListener extends AbsBYDAutoBigDataListener {
        private final int dev; private final Sink sink;
        public BigDataListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }

    public static final class RSEListener extends AbsBYDAutoRSEListener {
        private final int dev; private final Sink sink;
        public RSEListener(int dev, Sink sink) { this.dev = dev; this.sink = sink; }
        @Override public void onDataEventChanged(int t, BYDAutoEventValue v) { safeDispatch(dev, sink, t, v); }
        @Override public void onError(int c, String m) { safeError(dev, c, m); }
    }
}
