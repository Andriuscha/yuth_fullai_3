package cn.youth996.car.push;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * BYDMate-style privileged FID push registry.
 *
 * Key design guarantees:
 * 1. Vendor registerListener / unregisterListener NEVER execute while holding the registry lock.
 * 2. Device errors (missing AbsBYDAuto*Listener, NoClassDefFoundError, firmware quirk) are
 *    isolated per device and logged with root cause rather than aborting the round.
 * 3. Supports ordered candidate devices per FID (e.g. 1001,1032) and confirms real addition via
 *    mIBYDAutoListenerMap.containsId(fid) ("OK" / "NOT_IN_FEATURE_MAP" / "SENT").
 * 4. Coalesces high-frequency events (200 ms window, immediate flush after quiet window) on a
 *    dedicated flusher thread so vendor Binder threads never block on socket I/O.
 * 5. Enforces hardware CAN daemon limit (<= 59 active push FIDs).
 */
public final class BydPushRegistry {

    private static final String TAG = "BydPushRegistry";

    public static final int MAX_PUSH_FIDS = 59;
    private static final long PUSH_FLUSH_MS = 200L;
    private static final long HEARTBEAT_MS = 5_000L;
    private static final long FLUSH_LOG_INTERVAL_MS = 10_000L;

    public static final String OUTCOME_OK = "OK";
    public static final String OUTCOME_SENT = "SENT";
    public static final String OUTCOME_NOT_IN_FEATURE_MAP = "NOT_IN_FEATURE_MAP";
    public static final String OUTCOME_UNSUPPORTED = "UNSUPPORTED";

    public static final class SubSpec {
        public final int fid;
        public final int[] candidateDevs;

        public SubSpec(int fid, int[] candidateDevs) {
            this.fid = fid;
            this.candidateDevs = candidateDevs;
        }
    }

    public static final class SubResult {
        public final int fid;
        public final int device;
        public final String outcome;

        public SubResult(int fid, int device, String outcome) {
            this.fid = fid;
            this.device = device;
            this.outcome = outcome;
        }
    }

    private static final class Registration {
        final int dev;
        final Object device;
        final Object listener;
        final Method unregister;

        Registration(int dev, Object device, Object listener, Method unregister) {
            this.dev = dev;
            this.device = device;
            this.listener = listener;
            this.unregister = unregister;
        }
    }

    private static final class DeviceHandle {
        final int dev;
        final Object device;
        final Object listener;
        final Method register;
        final Method unregister;
        boolean anyLive;

        DeviceHandle(int dev, Object device, Object listener, Method register, Method unregister) {
            this.dev = dev;
            this.device = device;
            this.listener = listener;
            this.register = register;
            this.unregister = unregister;
        }
    }

    private static final class Counters {
        int events;
        int lastInt;
        double lastDouble;
        long lastTs;
    }

    private static final class PendingEvent {
        final int fid;
        final int intValue;
        final double doubleValue;
        final long tsElapsed;

        PendingEvent(int fid, int intValue, double doubleValue, long tsElapsed) {
            this.fid = fid;
            this.intValue = intValue;
            this.doubleValue = doubleValue;
            this.tsElapsed = tsElapsed;
        }
    }

    private static final Object LOCK = new Object();
    private static volatile Context sContext;

    private static OutputStream sActiveStream;
    private static long sSessionToken;
    private static final List<Registration> REGISTRATIONS = new ArrayList<>();
    private static final Map<Integer, SubResult> RESULTS = new LinkedHashMap<>();
    private static final Map<Integer, Counters> COUNTERS = new HashMap<>();
    private static final Map<Integer, PendingEvent> PENDING = new LinkedHashMap<>();

    private static long packetsSent;
    private static long eventsSent;
    private static long coalesced;
    private static long deliverErrors;
    private static long lastFlushAt;
    private static long lastHeartbeatAt;
    private static long lastFlushLogAt;
    private static boolean flusherStarted;
    private static boolean sFlusherHold;

    private BydPushRegistry() {
    }

    public static void setSystemContext(Context rawSystemContext) {
        if (rawSystemContext != null) {
            sContext = (rawSystemContext instanceof BydPushListeners.PermissiveContext)
                    ? rawSystemContext
                    : new BydPushListeners.PermissiveContext(rawSystemContext);
        }
    }

    private static void ensureFlusherStarted() {
        synchronized (LOCK) {
            if (flusherStarted) {
                return;
            }
            flusherStarted = true;
            Thread t = new Thread(BydPushRegistry::flusherLoop, "byd-push-flusher");
            t.setDaemon(true);
            t.start();
        }
    }

    /**
     * Installs a new push subscription bound to [streamOut], writes SUB_RES/SUB_END before
     * releasing buffered push events, and keeps streaming until disconnect.
     */
    public static List<SubResult> subscribe(List<SubSpec> specs, OutputStream streamOut) throws java.io.IOException {
        ensureFlusherStarted();
        final long myToken;
        final List<Registration> previous;
        synchronized (LOCK) {
            previous = new ArrayList<>(REGISTRATIONS);
            REGISTRATIONS.clear();
            RESULTS.clear();
            COUNTERS.clear();
            PENDING.clear();
            packetsSent = 0L;
            eventsSent = 0L;
            coalesced = 0L;
            deliverErrors = 0L;
            lastFlushAt = 0L;
            lastHeartbeatAt = SystemClock.elapsedRealtime();
            lastFlushLogAt = 0L;
            sSessionToken++;
            myToken = sSessionToken;
            sFlusherHold = true;
            sActiveStream = streamOut;
        }
        if (!previous.isEmpty()) {
            unregisterAll(previous);
        }

        // Deduplicate & cap at 59 FIDs
        List<SubSpec> capped = new ArrayList<>();
        Set<Integer> seenFids = new LinkedHashSet<>();
        for (SubSpec s : specs) {
            if (s == null || s.candidateDevs == null || s.candidateDevs.length == 0) {
                continue;
            }
            if (!seenFids.add(s.fid)) {
                continue;
            }
            if (capped.size() >= MAX_PUSH_FIDS) {
                break;
            }
            capped.add(s);
        }

        final BydPushListeners.Sink sink = (dev, fid, intValue, doubleValue, tsElapsed) ->
                deliver(myToken, fid, intValue, doubleValue, tsElapsed);

        Map<Integer, DeviceHandle> devCache = new HashMap<>();
        Map<Integer, String> devInitError = new HashMap<>();
        Map<Integer, SubResult> roundResults = new LinkedHashMap<>();

        for (SubSpec spec : capped) {
            SubResult finalRes = null;
            for (int dev : spec.candidateDevs) {
                SubResult attempt = tryRegisterSingle(dev, spec.fid, sink, devCache, devInitError);
                finalRes = attempt;
                if (OUTCOME_OK.equals(attempt.outcome) || OUTCOME_SENT.equals(attempt.outcome)) {
                    break;
                }
            }
            if (finalRes == null) {
                finalRes = new SubResult(spec.fid, 0, OUTCOME_UNSUPPORTED);
            }
            roundResults.put(spec.fid, finalRes);
            Log.i(TAG, "subscribe fid=" + spec.fid + " dev=" + finalRes.device
                    + " -> " + finalRes.outcome);
        }

        List<Registration> made = new ArrayList<>();
        for (DeviceHandle h : devCache.values()) {
            if (h.anyLive) {
                made.add(new Registration(h.dev, h.device, h.listener, h.unregister));
            }
        }

        List<SubResult> resultList = new ArrayList<>(roundResults.values());
        boolean adopted;
        synchronized (LOCK) {
            adopted = (sSessionToken == myToken && sActiveStream == streamOut);
            if (adopted) {
                REGISTRATIONS.addAll(made);
                RESULTS.putAll(roundResults);
                for (SubResult r : resultList) {
                    if (OUTCOME_OK.equals(r.outcome) || OUTCOME_SENT.equals(r.outcome)) {
                        if (!COUNTERS.containsKey(r.fid)) {
                            COUNTERS.put(r.fid, new Counters());
                        }
                    }
                }
            }
        }
        if (!adopted) {
            if (!made.isEmpty()) {
                unregisterAll(made);
            }
            return new ArrayList<>();
        }

        StringBuilder hdr = new StringBuilder();
        hdr.append("SUB_RES ").append(resultList.size()).append('\n');
        for (SubResult r : resultList) {
            hdr.append(r.fid).append(' ').append(r.device).append(' ').append(r.outcome).append('\n');
        }
        hdr.append("SUB_END\n");
        try {
            synchronized (streamOut) {
                streamOut.write(hdr.toString().getBytes(StandardCharsets.UTF_8));
                streamOut.flush();
            }
        } finally {
            synchronized (LOCK) {
                if (sSessionToken == myToken) {
                    sFlusherHold = false;
                    LOCK.notifyAll();
                }
            }
        }
        return resultList;
    }

    private static SubResult tryRegisterSingle(
            int dev,
            int fid,
            BydPushListeners.Sink sink,
            Map<Integer, DeviceHandle> devCache,
            Map<Integer, String> devInitError) {
        if (devInitError.containsKey(dev)) {
            return new SubResult(fid, dev, devInitError.get(dev));
        }
        DeviceHandle handle = devCache.get(dev);
        if (handle == null) {
            String className = BydPushListeners.DEVICE_CLASSES.get(dev);
            if (className == null) {
                devInitError.put(dev, OUTCOME_UNSUPPORTED);
                return new SubResult(fid, dev, OUTCOME_UNSUPPORTED);
            }
            Object listener;
            try {
                listener = BydPushListeners.createForDevice(dev, sink);
            } catch (Throwable t) {
                String err = "ERR:" + describeCause(t);
                devInitError.put(dev, err);
                Log.w(TAG, "listener init failed dev=" + dev + ": " + err);
                return new SubResult(fid, dev, err);
            }
            if (listener == null) {
                devInitError.put(dev, OUTCOME_UNSUPPORTED);
                return new SubResult(fid, dev, OUTCOME_UNSUPPORTED);
            }
            try {
                Object device = acquireDevice(className);
                Method reg = findListenerMethod(device, listener, "registerListener", true);
                Method unreg = findListenerMethod(device, listener, "unregisterListener", false);
                handle = new DeviceHandle(dev, device, listener, reg, unreg);
                devCache.put(dev, handle);
            } catch (Throwable t) {
                String err = "ERR:" + describeCause(t);
                devInitError.put(dev, err);
                Log.w(TAG, "device init failed dev=" + dev + " (" + className + "): " + err);
                return new SubResult(fid, dev, err);
            }
        }

        try {
            handle.register.invoke(handle.device, handle.listener, new int[]{fid});
            String outcome = confirmRegistration(handle.device, fid);
            if (OUTCOME_OK.equals(outcome) || OUTCOME_SENT.equals(outcome)) {
                handle.anyLive = true;
            }
            return new SubResult(fid, dev, outcome);
        } catch (Throwable t) {
            return new SubResult(fid, dev, "ERR:" + describeCause(t));
        }
    }

    public static int unsubscribe() {
        List<Registration> taken;
        synchronized (LOCK) {
            taken = detachLocked();
        }
        return unregisterAll(taken);
    }

    public static void detachIfStream(OutputStream streamOut) {
        List<Registration> taken = null;
        synchronized (LOCK) {
            if (sActiveStream == streamOut) {
                taken = detachLocked();
            }
        }
        if (taken != null && !taken.isEmpty()) {
            final List<Registration> orphans = taken;
            Thread t = new Thread(() -> unregisterAll(orphans), "byd-push-unreg");
            t.setDaemon(true);
            t.start();
        }
    }

    public static List<String> buildStatusLines() {
        List<String> lines = new ArrayList<>();
        synchronized (LOCK) {
            boolean alive = sActiveStream != null;
            lines.add("PUSH_STATUS_BEGIN alive=" + (alive ? 1 : 0)
                    + " packets=" + packetsSent
                    + " events=" + eventsSent
                    + " coalesced=" + coalesced
                    + " errs=" + deliverErrors);
            for (SubResult res : RESULTS.values()) {
                Counters c = COUNTERS.get(res.fid);
                String outcome = res.outcome;
                if (c != null && c.events > 0 && OUTCOME_SENT.equals(outcome)) {
                    outcome = OUTCOME_OK;
                }
                lines.add("ROW " + res.fid + " " + res.device + " " + outcome
                        + " " + (c != null ? c.events : 0)
                        + " " + (c != null ? c.lastInt : 0)
                        + " " + (c != null ? c.lastDouble : 0.0)
                        + " " + (c != null ? c.lastTs : 0L));
            }
            lines.add("PUSH_STATUS_END");
        }
        return lines;
    }

    private static void deliver(long token, int fid, int intValue, double doubleValue, long tsElapsed) {
        synchronized (LOCK) {
            if (sSessionToken != token || sActiveStream == null) {
                return;
            }
            Counters c = COUNTERS.get(fid);
            if (c == null) {
                c = new Counters();
                COUNTERS.put(fid, c);
            }
            c.events++;
            c.lastInt = intValue;
            c.lastDouble = doubleValue;
            c.lastTs = tsElapsed;

            if (PENDING.put(fid, new PendingEvent(fid, intValue, doubleValue, tsElapsed)) != null) {
                coalesced++;
            }
            LOCK.notifyAll();
        }
    }

    private static void flusherLoop() {
        while (true) {
            OutputStream stream = null;
            long token = 0L;
            List<PendingEvent> batch = null;
            boolean sendHeartbeat = false;

            synchronized (LOCK) {
                while (sActiveStream == null || sFlusherHold) {
                    try {
                        LOCK.wait(HEARTBEAT_MS);
                    } catch (InterruptedException ignored) {
                    }
                }
                long now = SystemClock.elapsedRealtime();
                if (PENDING.isEmpty()) {
                    long hbWait = HEARTBEAT_MS - (now - lastHeartbeatAt);
                    if (hbWait <= 0L) {
                        sendHeartbeat = true;
                        stream = sActiveStream;
                        token = sSessionToken;
                        lastHeartbeatAt = now;
                    } else {
                        try {
                            LOCK.wait(Math.min(hbWait, PUSH_FLUSH_MS));
                        } catch (InterruptedException ignored) {
                        }
                        continue;
                    }
                } else {
                    long sinceFlush = now - lastFlushAt;
                    if (sinceFlush < PUSH_FLUSH_MS) {
                        try {
                            LOCK.wait(PUSH_FLUSH_MS - sinceFlush);
                        } catch (InterruptedException ignored) {
                        }
                        now = SystemClock.elapsedRealtime();
                    }
                    if (!PENDING.isEmpty() && sActiveStream != null) {
                        lastFlushAt = now;
                        lastHeartbeatAt = now;
                        batch = new ArrayList<>(PENDING.values());
                        PENDING.clear();
                        stream = sActiveStream;
                        token = sSessionToken;
                    }
                }
            }

            if (stream == null) {
                continue;
            }
            try {
                if (sendHeartbeat) {
                    byte[] bytes = ("H " + SystemClock.elapsedRealtime() + "\n")
                            .getBytes(StandardCharsets.UTF_8);
                    synchronized (stream) {
                        stream.write(bytes);
                        stream.flush();
                    }
                } else if (batch != null && !batch.isEmpty()) {
                    StringBuilder sb = new StringBuilder(batch.size() * 48);
                    for (PendingEvent e : batch) {
                        sb.append("E ")
                                .append(e.fid).append(' ')
                                .append(e.intValue).append(' ')
                                .append(e.doubleValue).append(' ')
                                .append(e.tsElapsed).append('\n');
                    }
                    byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
                    synchronized (stream) {
                        stream.write(bytes);
                        stream.flush();
                    }
                    synchronized (LOCK) {
                        if (sSessionToken == token) {
                            packetsSent++;
                            eventsSent += batch.size();
                            long now = SystemClock.elapsedRealtime();
                            if (now - lastFlushLogAt >= FLUSH_LOG_INTERVAL_MS) {
                                lastFlushLogAt = now;
                                Log.i(TAG, "push flush: packets=" + packetsSent
                                        + " events=" + eventsSent
                                        + " fids=" + COUNTERS.size()
                                        + " coalesced=" + coalesced);
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "push stream write failed, detaching: " + describeCause(t));
                synchronized (LOCK) {
                    deliverErrors++;
                }
                detachIfStream(stream);
            }
        }
    }

    private static List<Registration> detachLocked() {
        List<Registration> taken = new ArrayList<>(REGISTRATIONS);
        REGISTRATIONS.clear();
        RESULTS.clear();
        COUNTERS.clear();
        PENDING.clear();
        sActiveStream = null;
        sFlusherHold = false;
        sSessionToken++;
        LOCK.notifyAll();
        return taken;
    }

    private static int unregisterAll(List<Registration> regs) {
        int count = 0;
        for (Registration r : regs) {
            try {
                r.unregister.invoke(r.device, r.listener);
                count++;
            } catch (Throwable t) {
                Log.w(TAG, "unregister dev=" + r.dev + " failed: " + describeCause(t));
            }
        }
        return count;
    }

    private static Object acquireDevice(String className) throws Exception {
        Context ctx = sContext;
        if (ctx == null) {
            throw new IllegalStateException("no system Context");
        }
        Class<?> cls = Class.forName(className);
        Method m = cls.getMethod("getInstance", Context.class);
        m.setAccessible(true);
        Object dev = m.invoke(null, ctx);
        if (dev == null) {
            throw new IllegalStateException("getInstance returned null");
        }
        return dev;
    }

    private static String confirmRegistration(Object device, int fid) {
        Object map = findListenerMap(device);
        if (map == null) {
            return OUTCOME_SENT;
        }
        try {
            Method containsId = map.getClass().getMethod("containsId", int.class);
            containsId.setAccessible(true);
            Object res = containsId.invoke(map, fid);
            if (res instanceof Boolean) {
                return ((Boolean) res) ? OUTCOME_OK : OUTCOME_NOT_IN_FEATURE_MAP;
            }
        } catch (Throwable ignored) {
        }
        return OUTCOME_SENT;
    }

    private static Object findListenerMap(Object device) {
        Class<?> cls = device.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField("mIBYDAutoListenerMap");
                f.setAccessible(true);
                return f.get(device);
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static Method findListenerMethod(
            Object target, Object listener, String name, boolean withFeatureIds)
            throws NoSuchMethodException {
        int expectedParams = withFeatureIds ? 2 : 1;
        for (Method m : target.getClass().getMethods()) {
            if (!m.getName().equals(name)) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if (p.length != expectedParams) {
                continue;
            }
            if (!p[0].isAssignableFrom(listener.getClass())) {
                continue;
            }
            if (withFeatureIds && p[1] != int[].class) {
                continue;
            }
            m.setAccessible(true);
            return m;
        }
        throw new NoSuchMethodException(name);
    }

    private static String describeCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null) {
            cur = cur.getCause();
        }
        String msg = cur.getMessage();
        return cur.getClass().getSimpleName() + (msg != null && !msg.isEmpty() ? ":" + msg : "");
    }
}
