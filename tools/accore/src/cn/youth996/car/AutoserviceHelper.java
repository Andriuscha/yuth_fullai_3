package cn.youth996.car;

import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Direct Binder gateway to BYD's "autoservice" system service plus firmware FID catalog dumper.
 *
 * Transact codes (verified on BYD DiLink):
 *   tx = 5 : getInt(dev, fid) -> (status, intVal)
 *   tx = 6 : setInt(dev, fid, value) -> (status, retInt)
 *   tx = 7 : getDouble/floatBits(dev, fid) -> (status, rawFloatBits)
 */
public final class AutoserviceHelper {

    private static final String TAG = "AcCoreAutoservice";
    public static final int MAX_BATCH_ITEMS = 128;

    private static IBinder serviceBinder;
    private static String interfaceDescriptor = "";
    private static volatile String cachedFidDump;

    private AutoserviceHelper() {
    }

    public static synchronized void init() {
        if (serviceBinder != null && serviceBinder.pingBinder()) {
            return;
        }
        try {
            Class<?> smClass = Class.forName("android.os.ServiceManager");
            Method getService = smClass.getMethod("getService", String.class);
            Object binderObj = getService.invoke(null, "autoservice");
            if (binderObj instanceof IBinder) {
                serviceBinder = (IBinder) binderObj;
                String desc = null;
                try {
                    desc = serviceBinder.getInterfaceDescriptor();
                } catch (Throwable ignored) {
                }
                interfaceDescriptor = desc != null ? desc : "android.hardware.IBYDAutoService";
                Log.i(TAG, "autoservice connected: iface=" + interfaceDescriptor);
            } else {
                Log.w(TAG, "autoservice binder not found");
            }
        } catch (Throwable t) {
            Log.w(TAG, "autoservice init error: " + t);
        }
    }

    public static boolean isAvailable() {
        if (serviceBinder == null) {
            init();
        }
        return serviceBinder != null && serviceBinder.pingBinder();
    }

    public static String getInterfaceDescriptor() {
        return interfaceDescriptor;
    }

    /**
     * Single autoservice transact. Returns int[]{status, rawInt}.
     *   status == 0     : success
     *   status == 1     : async accepted (write queued)
     *   status == -999  : reply truncated / no status word
     *   status == -998  : binder/exception error
     *   status == -997  : binder unavailable
     */
    public static int[] transact(int tx, int dev, int fid, int value, boolean writeValue) {
        if (!isAvailable()) {
            return new int[]{-997, 0};
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(interfaceDescriptor);
            data.writeInt(dev);
            data.writeInt(fid);
            if (writeValue) {
                data.writeInt(value);
            }
            serviceBinder.transact(tx, data, reply, 0);
            int avail = reply.dataAvail();
            int status = avail >= 4 ? reply.readInt() : -999;
            int retInt = avail >= 8 ? reply.readInt() : 0;
            return new int[]{status, retInt};
        } catch (Throwable t) {
            Log.w(TAG, "transact failed tx=" + tx + " dev=" + dev + " fid=" + fid + ": " + t);
            return new int[]{-998, 0};
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /**
     * Reflects all static int/long constants from BYDAutoFeatureIds and BYDAutoConstants
     * (including nested declaredClasses) into sorted "Prefix.NAME=value" lines.
     */
    public static List<String> dumpFidsLines() {
        String[] targets = {
                "android.hardware.bydauto.BYDAutoFeatureIds",
                "android.hardware.bydauto.BYDAutoConstants"
        };
        List<String> lines = new ArrayList<>();
        for (String rootName : targets) {
            Class<?> rootClass;
            try {
                rootClass = Class.forName(rootName);
            } catch (Throwable ignored) {
                continue;
            }
            List<Class<?>> toScan = new ArrayList<>();
            toScan.add(rootClass);
            try {
                Class<?>[] nested = rootClass.getDeclaredClasses();
                if (nested != null) {
                    Collections.addAll(toScan, nested);
                }
            } catch (Throwable t) {
                Log.w(TAG, "declaredClasses failed for " + rootName + ": " + t);
            }
            for (Class<?> cls : toScan) {
                try {
                    String prefix = cls.getSimpleName();
                    if (prefix == null || prefix.isEmpty()) {
                        prefix = cls.getName();
                    }
                    Field[] fields = cls.getDeclaredFields();
                    for (Field f : fields) {
                        if (!Modifier.isStatic(f.getModifiers())) {
                            continue;
                        }
                        String name = f.getName();
                        if (name.startsWith("$")) {
                            continue;
                        }
                        Class<?> ft = f.getType();
                        if (ft != int.class && ft != long.class) {
                            continue;
                        }
                        f.setAccessible(true);
                        Object val = f.get(null);
                        if (val != null) {
                            lines.add(prefix + "." + name + "=" + val);
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "dumpFids skipping " + cls.getName() + ": " + t);
                }
            }
        }
        Collections.sort(lines);
        return lines;
    }

    public static synchronized String getCachedFidDump() {
        if (cachedFidDump == null) {
            List<String> lines = dumpFidsLines();
            StringBuilder sb = new StringBuilder(lines.size() * 44);
            for (String line : lines) {
                sb.append(line).append('\n');
            }
            cachedFidDump = sb.toString();
        }
        return cachedFidDump;
    }
}
