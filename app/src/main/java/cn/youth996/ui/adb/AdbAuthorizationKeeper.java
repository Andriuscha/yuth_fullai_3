package cn.youth996.ui.adb;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.youth996.ui.core.YouthAccessibilityService;
import cn.youth996.ui.service.MediaNotificationListenerService;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

/**
 * ADB 授权持久化与重启恢复。
 *
 * 用户通过“ADB 授权”开关授权成功后，会写入 {@link #KEY_ADB_AUTHORIZED} 标记；
 * 之后每次开机 / 进程启动时，如果标记为真，就在这里尝试恢复：
 * 1. 重新开启 ADB 调试（adb_enabled=1）；
 * 2. 通过本机 ADB 重新执行通知监听、无障碍的授权与强制重新绑定；
 * 3. ADB 不可用时，退化为直接写回 Settings.Secure（追加，不清除其它服务）。
 *
 * 另外注册 Settings.Secure 变化监听：系统在开机后把通知监听/无障碍清掉时，
 * 会立刻收到通知并再次恢复。
 *
 * 全流程只写日志，不弹窗、不打断用户。
 */
public final class AdbAuthorizationKeeper {

    private static final String TAG = "AdbAuthKeeper";
    private static final String PREFS_NAME = "launcher_prefs";
    public static final String KEY_ADB_AUTHORIZED = "adb_authorized";
    private static final String KEY_NOTIFICATION_AUTHORIZED = "adb_notification_authorized";
    private static final String KEY_ACCESSIBILITY_AUTHORIZED = "adb_accessibility_authorized";
    /** 用户主动关闭过授权，禁止自动补写标记与自动恢复 */
    private static final String KEY_USER_DISABLED = "adb_authorization_user_disabled";

    private static final String KEY_NOTIFICATION_LISTENERS = "enabled_notification_listeners";
    private static final String NOTIFICATION_LISTENER_CLASS =
            "cn.youth996.ui.service.MediaNotificationListenerService";
    private static final String ACCESSIBILITY_SERVICE_CLASS =
            "cn.youth996.ui.core.YouthAccessibilityService";

    private static final int MAX_ROUNDS = 12;
    private static final long ROUND_INTERVAL_MS = 10000L;
    private static final long FIRST_DELAY_MS = 12000L;
    /** 权限集合版本：新增权限时 +1，升级后自动补授权一次 */
    private static final int PERMISSION_SET_VERSION = 2;
    private static final String KEY_PERMISSION_VERSION = "adb_permission_version";
    private static final String KEY_RECOVERY_PENDING_PID = "acc_recovery_pending_pid";
    private static final String KEY_RECOVERY_PENDING_AT = "acc_recovery_pending_at";
    private static final String KEY_RECOVERY_PENDING_MANUAL = "acc_recovery_pending_manual";
    private static final String KEY_RECOVERY_QUICK_ATTEMPTS = "acc_recovery_quick_attempts";
    private static final String KEY_RECOVERY_COOLDOWN_UNTIL = "acc_recovery_cooldown_until";

    private static final int MAX_QUICK_RECOVERY_ATTEMPTS = 2;
    private static final long RECOVERY_COOLDOWN_MS = 10 * 60_000L;
    private static final long RECOVERY_PENDING_VALID_MS = 90_000L;
    private static final long RECOVERY_STILL_ALIVE_CHECK_MS = 5_000L;
    private static final String RECOVERY_LOG_PATH = "/data/local/tmp/a11y_recover.log";

    private static final AtomicBoolean restoring = new AtomicBoolean(false);
    private static final AtomicBoolean watcherRegistered = new AtomicBoolean(false);
    private static final AtomicBoolean postBootRebindScheduled = new AtomicBoolean(false);
    private static final AtomicBoolean immediateRestoring = new AtomicBoolean(false);
    private static final AtomicBoolean processRecoveryChecked = new AtomicBoolean(false);
    private static final AtomicBoolean detachedRecoveryInFlight = new AtomicBoolean(false);
    private static final AtomicBoolean wakeCheckScheduled = new AtomicBoolean(false);
    private static volatile boolean bootBroadcastReceived = false;
    private static volatile int lastObservedAccStatus = -1;
    private static volatile int lastObservedPowerState = -1;
    private static long lastWatchRepairAt = 0L;
    private static long lastImmediateRestoreAt = 0L;

    private AdbAuthorizationKeeper() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isUserDisabled(Context context) {
        if (context == null) {
            return false;
        }
        return prefs(context).getBoolean(KEY_USER_DISABLED, false);
    }

    /** 是否记住过 ADB 授权（兼容旧版本，并在特殊权限仍有效时自动补写标记） */
    public static boolean isEnabled(Context context) {
        SharedPreferences p = prefs(context);
        if (p.getBoolean(KEY_USER_DISABLED, false)) {
            return false;
        }
        if (p.getBoolean(KEY_ADB_AUTHORIZED, false)
                || p.getBoolean(KEY_NOTIFICATION_AUTHORIZED, false)
                || p.getBoolean(KEY_ACCESSIBILITY_AUTHORIZED, false)) {
            return true;
        }
        // 兼容旧版本：授权成功但没写标记时，只要特殊权限仍在（或已有 WRITE_SECURE_SETTINGS），就自动记住
        if (hasSecurePermissions(context) || hasWriteSecureSettings(context)) {
            Log.i(TAG, "Обнаружены действующие спецразрешения, автоматически сохраняем флаг ADB");
            setEnabled(context, true);
            return true;
        }
        return false;
    }

    /** 保存 / 清除 ADB 授权标记 */
    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_ADB_AUTHORIZED, enabled)
                .putBoolean(KEY_NOTIFICATION_AUTHORIZED, enabled)
                .putBoolean(KEY_ACCESSIBILITY_AUTHORIZED, enabled)
                .putBoolean(KEY_USER_DISABLED, !enabled)
                .apply();
    }

    /** ADB 授予的特殊权限是否仍然有效（写设置 / 写安全设置 / 悬浮窗 / 用量统计） */
    public static boolean hasSecurePermissions(Context context) {
        try {
            if (!Settings.System.canWrite(context)) {
                return false;
            }
            if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            AppOpsManager appOps =
                    (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps != null) {
                int uid = Process.myUid();
                String pkg = context.getPackageName();
                if (appOps.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, pkg)
                        != AppOpsManager.MODE_ALLOWED) {
                    return false;
                }
                if (appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, pkg)
                        != AppOpsManager.MODE_ALLOWED) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка проверки спецразрешений: " + e.getMessage());
            return false;
        }
    }

    public static boolean hasWriteSecureSettings(Context context) {
        if (context == null) {
            return false;
        }
        try {
            return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            return false;
        }
    }

    /** 通知监听是否已在系统设置中启用 */
    public static boolean isNotificationListenerEnabled(Context context) {
        try {
            String listeners = Settings.Secure.getString(context.getContentResolver(),
                    KEY_NOTIFICATION_LISTENERS);
            return listeners != null && listeners.contains(context.getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    /** 无障碍服务是否已在系统设置中启用 */
    public static boolean isAccessibilityEnabled(Context context) {
        try {
            String services = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return services != null
                    && services.contains(context.getPackageName() + "/")
                    && services.contains("YouthAccessibilityService");
        } catch (Exception e) {
            return false;
        }
    }

    /** 无障碍总开关是否打开 */
    private static boolean isAccessibilityFlagOn(Context context) {
        try {
            return Settings.Secure.getInt(context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    /** 通知监听服务进程内实例是否已运行 */
    public static boolean isNotificationServiceRunning() {
        return MediaNotificationListenerService.getInstance() != null;
    }

    /** 无障碍服务进程内实例是否已运行 */
    public static boolean isAccessibilityServiceRunning() {
        return YouthAccessibilityService.getInstance() != null;
    }

    /** 权限、设置项与两个服务实例是否全部就绪 */
    public static boolean isFullyRestored(Context context) {
        return hasSecurePermissions(context)
                && isNotificationListenerEnabled(context)
                && isAccessibilityEnabled(context)
                && isAccessibilityFlagOn(context)
                && isNotificationServiceRunning()
                && isAccessibilityServiceRunning();
    }

    /** Диагностическая строка: какие из 6 условий восстановления ещё не выполнены */
    private static String diagnoseMissing(Context context) {
        StringBuilder sb = new StringBuilder();
        if (!hasSecurePermissions(context)) sb.append("securePerms ");
        if (!isNotificationListenerEnabled(context)) sb.append("notifSetting ");
        if (!isAccessibilityEnabled(context)) sb.append("accSetting ");
        if (!isAccessibilityFlagOn(context)) sb.append("accFlag ");
        if (!isNotificationServiceRunning()) sb.append("notifRunning ");
        if (!isAccessibilityServiceRunning()) sb.append("accRunning ");
        return sb.length() == 0 ? "none" : sb.toString().trim();
    }

    /** 追加通知监听（保留列表中已有条目） */
    public static void ensureNotificationListener(Context context) {
        String component = context.getPackageName() + "/" + NOTIFICATION_LISTENER_CLASS;
        appendSecureList(context, KEY_NOTIFICATION_LISTENERS, component);
    }

    /** 追加无障碍服务并启用无障碍功能（保留列表中已有条目） */
    public static void ensureAccessibility(Context context) {
        String component = context.getPackageName() + "/" + ACCESSIBILITY_SERVICE_CLASS;
        appendSecureList(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, component);
        if (!isAccessibilityFlagOn(context)) {
            try {
                Settings.Secure.putInt(context.getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            } catch (Exception e) {
                Log.w(TAG, "Ошибка включения переключателя спецвозможностей: " + e.getMessage());
            }
        }
    }

    /** 追加写入 Settings.Secure 的冒号分隔列表 */
    private static void appendSecureList(Context context, String key, String component) {
        try {
            String current = Settings.Secure.getString(context.getContentResolver(), key);
            if (current != null && current.contains(component)) {
                return;
            }
            String newValue;
            if (current == null || current.trim().isEmpty() || "null".equalsIgnoreCase(current.trim())) {
                newValue = component;
            } else {
                newValue = current + ":" + component;
            }
            Settings.Secure.putString(context.getContentResolver(), key, newValue);
            Log.i(TAG, key + " добавлено: " + component);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка записи " + key + ": " + e.getMessage());
        }
    }

    /** 尝试重新开启 ADB 调试开关（需要写安全设置权限） */
    private static void ensureAdbEnabled(Context context) {
        try {
            Settings.Global.putInt(context.getContentResolver(), "adb_enabled", 1);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка включения adb_enabled: " + e.getMessage());
        }
    }

    /**
     * Мгновенное восстановление YouthAccessibilityService и слушателя уведомлений
     * через WRITE_SECURE_SETTINGS без ожидания порта ADB 5555 и без 12-секундной задержки.
     */
    public static void ensureImmediateAccessibilityRestore(Context context) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        if (isUserDisabled(appContext) || !hasWriteSecureSettings(appContext)) {
            return;
        }
        if (isAccessibilityServiceRunning()
                && isNotificationServiceRunning()
                && isAccessibilityEnabled(appContext)
                && isNotificationListenerEnabled(appContext)
                && isAccessibilityFlagOn(appContext)) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastImmediateRestoreAt < 2_500L) {
            return;
        }
        if (!immediateRestoring.compareAndSet(false, true)) {
            return;
        }
        lastImmediateRestoreAt = now;
        new Thread(() -> {
            try {
                boolean wroteSettings = false;
                if (!isNotificationListenerEnabled(appContext)) {
                    ensureNotificationListener(appContext);
                    wroteSettings = true;
                }
                if (!isAccessibilityEnabled(appContext) || !isAccessibilityFlagOn(appContext)) {
                    ensureAccessibility(appContext);
                    wroteSettings = true;
                }
                if (wroteSettings && (!isAccessibilityServiceRunning() || !isNotificationServiceRunning())) {
                    Thread.sleep(900L);
                }
                if (!isUserDisabled(appContext)) {
                    if (isAccessibilityEnabled(appContext) && !isAccessibilityServiceRunning()) {
                        forceToggleAccessibility(appContext);
                    }
                    if (isNotificationListenerEnabled(appContext) && !isNotificationServiceRunning()) {
                        forceToggleNotificationListener(appContext);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                Log.w(TAG, "Ошибка быстрого восстановления спецвозможностей: " + e.getMessage());
            } finally {
                immediateRestoring.set(false);
            }
        }, "ImmediateAccRestore").start();
    }

    /** Вызывается при старте процесса: учитывает завершённый detached force-stop перезапуск */
    public static void onProcessStarted(Context context) {
        if (context == null || !processRecoveryChecked.compareAndSet(false, true)) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        SharedPreferences p = prefs(appContext);
        int pendingPid = p.getInt(KEY_RECOVERY_PENDING_PID, -1);
        long pendingAt = p.getLong(KEY_RECOVERY_PENDING_AT, 0L);
        boolean pendingManual = p.getBoolean(KEY_RECOVERY_PENDING_MANUAL, false);
        long now = System.currentTimeMillis();
        if (pendingPid > 0) {
            SharedPreferences.Editor ed = p.edit()
                    .putInt(KEY_RECOVERY_PENDING_PID, -1)
                    .putLong(KEY_RECOVERY_PENDING_AT, 0L)
                    .putBoolean(KEY_RECOVERY_PENDING_MANUAL, false);
            if (pendingPid != Process.myPid() && pendingAt > 0L && (now - pendingAt) <= RECOVERY_PENDING_VALID_MS) {
                if (!pendingManual) {
                    int attempts = p.getInt(KEY_RECOVERY_QUICK_ATTEMPTS, 0) + 1;
                    ed.putInt(KEY_RECOVERY_QUICK_ATTEMPTS, attempts);
                    if (attempts >= MAX_QUICK_RECOVERY_ATTEMPTS) {
                        long cooldownUntil = now + RECOVERY_COOLDOWN_MS;
                        ed.putLong(KEY_RECOVERY_COOLDOWN_UNTIL, cooldownUntil);
                        Log.w(TAG, "[A11yRecovery] Процесс перезапущен (попытка #" + attempts
                                + "), включается пауза 10 мин до следующей автопопытки");
                    } else {
                        Log.i(TAG, "[A11yRecovery] Процесс перезапущен (быстрая попытка #" + attempts + ")");
                    }
                } else {
                    Log.i(TAG, "[A11yRecovery] Процесс перезапущен по ручному запросу");
                }
            }
            ed.commit();
        }
    }

    /** Вызывается из YouthAccessibilityService.onServiceConnected(): сбрасывает счётчик попыток */
    public static void onAccessibilityServiceConnected(Context context) {
        if (context == null) {
            return;
        }
        prefs(context).edit()
                .putInt(KEY_RECOVERY_PENDING_PID, -1)
                .putLong(KEY_RECOVERY_PENDING_AT, 0L)
                .putBoolean(KEY_RECOVERY_PENDING_MANUAL, false)
                .putInt(KEY_RECOVERY_QUICK_ATTEMPTS, 0)
                .putLong(KEY_RECOVERY_COOLDOWN_UNTIL, 0L)
                .apply();
        detachedRecoveryInFlight.set(false);
        Log.i(TAG, "[A11yRecovery] Служба спецвозможностей подключена, счётчик автоперезапусков сброшен");
    }

    /** Отслеживает пробуждение питания / ACC (в т.ч. при открытии авто с брелока) */
    public static void onTelemetryUpdate(Context context, BydVehicleSnapshot snapshot) {
        if (context == null || snapshot == null) {
            return;
        }
        boolean wakeTransition = false;
        if (snapshot.accStatus != null) {
            int prev = lastObservedAccStatus;
            lastObservedAccStatus = snapshot.accStatus;
            if (prev == 0 && snapshot.accStatus > 0) {
                wakeTransition = true;
            }
        }
        if (snapshot.powerState != null) {
            int prev = lastObservedPowerState;
            lastObservedPowerState = snapshot.powerState;
            if (prev == 0 && snapshot.powerState > 0) {
                wakeTransition = true;
            }
        }
        if (wakeTransition) {
            Context appContext = context.getApplicationContext();
            Log.i(TAG, "[A11yRecovery] Обнаружено включение питания/ACC ("
                    + "acc=" + snapshot.accStatus + ", power=" + snapshot.powerState + ")");
            ensureImmediateAccessibilityRestore(appContext);
            scheduleWakeAccessibilityCheck(appContext, "ACC/PowerState");
        }
    }

    /** Вызывается при возврате в MainActivity или открытии системных настроек. */
    public static void ensureAccessibilityOnResume(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        onProcessStarted(appContext);
        if (isUserDisabled(appContext)) {
            return;
        }
        ensureImmediateAccessibilityRestore(appContext);
        if (!isAccessibilityServiceRunning() && !isEnabled(appContext)) {
            return;
        }
        if (!isFullyRestored(appContext)) {
            startRestore(appContext, 1_500L);
        }
    }

    /**
     * 开机 / 进程启动后调用：若记住过授权，则在后台多轮尝试恢复。
     * 已有恢复流程在执行时直接返回，避免重复。
     */
    public static void restoreAfterBoot(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        onProcessStarted(appContext);
        ensureImmediateAccessibilityRestore(appContext);
        if (bootBroadcastReceived || SystemClock.elapsedRealtime() < 180_000L) {
            schedulePostBootAccessibilityCheck(appContext);
        }
        startRestore(appContext, FIRST_DELAY_MS);
    }

    public static void onBootCompleted(Context context) {
        if (context == null) {
            return;
        }
        bootBroadcastReceived = true;
        Context appContext = context.getApplicationContext();
        onProcessStarted(appContext);
        startWatch(appContext);
        ensureImmediateAccessibilityRestore(appContext);
        schedulePostBootAccessibilityCheck(appContext);
        if (isEnabled(appContext)) {
            startRestore(appContext, 6_000L);
        } else if (!isUserDisabled(appContext)
                && hasWriteSecureSettings(appContext)
                && !isAccessibilityServiceRunning()) {
            new Thread(() -> forceRebindAccessibilityComponent(appContext, false),
                    "BootAccRebind").start();
        }
    }

    public static void onScreenOn(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        onProcessStarted(appContext);
        ensureImmediateAccessibilityRestore(appContext);
        if (bootBroadcastReceived || SystemClock.elapsedRealtime() < 180_000L) {
            schedulePostBootAccessibilityCheck(appContext);
        }
        scheduleWakeAccessibilityCheck(appContext, "ScreenOn");
        if (isAccessibilityServiceRunning() && isNotificationServiceRunning()) {
            return;
        }
        if (isEnabled(appContext)) {
            startRestore(appContext, 1_500L);
        } else if (!isUserDisabled(appContext)
                && hasWriteSecureSettings(appContext)
                && !isAccessibilityServiceRunning()) {
            new Thread(() -> forceRebindAccessibilityComponent(appContext, false),
                    "ScreenOnAccRebind").start();
        }
    }

    private static void scheduleWakeAccessibilityCheck(Context appContext, String reason) {
        if (appContext == null || isUserDisabled(appContext) || !isEnabled(appContext)) {
            return;
        }
        if (!wakeCheckScheduled.compareAndSet(false, true)) {
            return;
        }
        new Thread(() -> {
            try {
                Thread.sleep(4_000L);
                if (isUserDisabled(appContext) || !isEnabled(appContext) || isAccessibilityServiceRunning()) {
                    return;
                }
                Log.i(TAG, "[A11yRecovery] Служба не активна после " + reason + ", попытка перепривязки...");
                forceRebindAccessibilityComponent(appContext, true);
                Thread.sleep(2_500L);
                if (!isAccessibilityServiceRunning() && !isUserDisabled(appContext) && isEnabled(appContext)) {
                    Log.w(TAG, "[A11yRecovery] Перепривязка не помогла после " + reason
                            + ", запуск detached force-stop восстановления");
                    triggerDetachedForceStopRecovery(appContext, false);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                Log.w(TAG, "[A11yRecovery] Ошибка проверки после пробуждения (" + reason + "): " + e.getMessage());
            } finally {
                wakeCheckScheduled.set(false);
            }
        }, "WakeAccCheck").start();
    }

    private static void schedulePostBootAccessibilityCheck(Context context) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        if (isUserDisabled(appContext) || (!isEnabled(appContext) && !hasWriteSecureSettings(appContext))) {
            return;
        }
        if (!postBootRebindScheduled.compareAndSet(false, true)) {
            return;
        }
        new Thread(() -> {
            try {
                // Контрольная точка 1: ~25 с от старта системы (после инициализации BYD CarService/InputDispatcher)
                long elapsed = SystemClock.elapsedRealtime();
                long waitFirst = Math.max(8_000L, 25_000L - elapsed);
                Thread.sleep(waitFirst);

                if (YouthAccessibilityService.getLastKeyEventElapsedMs() > 0L
                        && isAccessibilityServiceRunning()) {
                    Log.i(TAG, "Кнопки руля уже активны после холодного старта, перепривязка не требуется");
                    return;
                }

                long connectedAt = YouthAccessibilityService.getServiceConnectedElapsedMs();
                if (!isAccessibilityServiceRunning() || connectedAt < 22_000L) {
                    Log.i(TAG, "Холодный старт (точка 1): перепривязка YouthAccessibilityService"
                            + " (running=" + isAccessibilityServiceRunning()
                            + ", connectedAt=" + connectedAt + "ms)");
                    forceRebindAccessibilityComponent(appContext, true);
                    Thread.sleep(3_000L);
                    if (!isAccessibilityServiceRunning() && isEnabled(appContext) && !isUserDisabled(appContext)) {
                        Log.w(TAG, "[A11yRecovery] Холодный старт (точка 1): bind отклонён, запуск force-stop восстановления");
                        if (triggerDetachedForceStopRecovery(appContext, false)) {
                            return;
                        }
                    }
                }

                // Контрольная точка 2: ~50 с от старта системы, если служба так и не подключилась
                long waitSecond = Math.max(18_000L, 50_000L - SystemClock.elapsedRealtime());
                Thread.sleep(waitSecond);

                if (YouthAccessibilityService.getLastKeyEventElapsedMs() > 0L
                        && isAccessibilityServiceRunning()) {
                    Log.i(TAG, "Кнопки руля работают на контрольной точке 2");
                    return;
                }

                connectedAt = YouthAccessibilityService.getServiceConnectedElapsedMs();
                if (!isAccessibilityServiceRunning() || connectedAt < 45_000L) {
                    Log.i(TAG, "Холодный старт (точка 2): повторная перепривязка YouthAccessibilityService"
                            + " (running=" + isAccessibilityServiceRunning()
                            + ", connectedAt=" + connectedAt + "ms)");
                    forceRebindAccessibilityComponent(appContext, true);
                    Thread.sleep(3_000L);
                    if (!isAccessibilityServiceRunning() && isEnabled(appContext) && !isUserDisabled(appContext)) {
                        Log.w(TAG, "[A11yRecovery] Холодный старт (точка 2): запуск force-stop восстановления");
                        triggerDetachedForceStopRecovery(appContext, false);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                Log.w(TAG, "Ошибка отложенной проверки спецвозможностей: " + e.getMessage());
            }
        }, "AdbPostBootAccCheck").start();
    }

    /**
     * Отвязанный (setsid) перезапуск процесса через локальный ADB для обхода ssc_skip в BYD DiLink:
     * снятие YouthAccessibilityService -> am force-stop -> am start MainActivity -> sleep 4 -> возврат в список.
     * С ограничением: 2 быстрые попытки, затем не чаще 1 раза в 10 минут.
     */
    public static synchronized boolean triggerDetachedForceStopRecovery(
            Context context, boolean manualBypassCooldown) {
        if (context == null) {
            return false;
        }
        final Context appContext = context.getApplicationContext();
        if (!manualBypassCooldown && (isUserDisabled(appContext) || !isEnabled(appContext))) {
            return false;
        }

        SharedPreferences p = prefs(appContext);
        long now = System.currentTimeMillis();
        if (!manualBypassCooldown) {
            int attempts = p.getInt(KEY_RECOVERY_QUICK_ATTEMPTS, 0);
            long cooldownUntil = p.getLong(KEY_RECOVERY_COOLDOWN_UNTIL, 0L);
            if (attempts >= MAX_QUICK_RECOVERY_ATTEMPTS && now < cooldownUntil) {
                long remainSec = Math.max(1L, (cooldownUntil - now) / 1000L);
                Log.i(TAG, "[A11yRecovery] Ограничитель: следующая автопопытка через " + remainSec + " с");
                return false;
            }
        }

        if (!detachedRecoveryInFlight.compareAndSet(false, true)) {
            Log.d(TAG, "[A11yRecovery] Перезапуск процесса уже выполняется, пропуск");
            return false;
        }

        final int currentPid = Process.myPid();
        p.edit()
                .putInt(KEY_RECOVERY_PENDING_PID, currentPid)
                .putLong(KEY_RECOVERY_PENDING_AT, now)
                .putBoolean(KEY_RECOVERY_PENDING_MANUAL, manualBypassCooldown)
                .commit();

        if (hasWriteSecureSettings(appContext)) {
            ensureAdbEnabled(appContext);
        }

        String pkg = appContext.getPackageName();
        String targetComponent = pkg + "/" + ACCESSIBILITY_SERVICE_CLASS;
        String shortComponent = pkg + "/.core.YouthAccessibilityService";
        String mainActivity = pkg + "/cn.youth996.ui.core.MainActivity";

        String script =
                "echo \"=== A11yRecovery pid=" + currentPid + " ===\"; "
                        + "sleep 1; "
                        + "CUR=$(settings get secure enabled_accessibility_services); "
                        + "BASE=\"\"; OLD_IFS=\"$IFS\"; IFS=\":\"; "
                        + "for ITEM in $CUR; do case \"$ITEM\" in "
                        + "\"\"|\"null\"|" + targetComponent + "|" + shortComponent + ") ;; "
                        + "*) BASE=\"${BASE:+$BASE:}$ITEM\" ;; esac; done; IFS=\"$OLD_IFS\"; "
                        + "settings put secure enabled_accessibility_services \"$BASE\"; "
                        + "echo \"stripped=$BASE\"; "
                        + "am force-stop " + pkg + "; "
                        + "sleep 1; "
                        + "am start -n " + mainActivity + "; "
                        + "sleep 4; "
                        + "CUR2=$(settings get secure enabled_accessibility_services); "
                        + "BASE2=\"\"; OLD_IFS=\"$IFS\"; IFS=\":\"; "
                        + "for ITEM in $CUR2; do case \"$ITEM\" in "
                        + "\"\"|\"null\"|" + targetComponent + "|" + shortComponent + ") ;; "
                        + "*) BASE2=\"${BASE2:+$BASE2:}$ITEM\" ;; esac; done; IFS=\"$OLD_IFS\"; "
                        + "NEWVAL=\"${BASE2:+$BASE2:}" + targetComponent + "\"; "
                        + "settings put secure enabled_accessibility_services \"$NEWVAL\"; "
                        + "settings put secure accessibility_enabled 1; "
                        + "echo \"restored=$NEWVAL\"";

        String detachedCommand = "setsid sh -c '" + script + "' >" + RECOVERY_LOG_PATH + " 2>&1 </dev/null &";
        Log.i(TAG, "[A11yRecovery] Отправка detached команды перезапуска (manual=" + manualBypassCooldown + ")");

        AdbProtocolClient client = new AdbProtocolClient(appContext, "127.0.0.1", 5555);
        boolean sent;
        try {
            sent = client.executeShellCommandDetached(detachedCommand);
        } finally {
            client.shutdown();
        }

        if (!sent) {
            p.edit()
                    .putInt(KEY_RECOVERY_PENDING_PID, -1)
                    .putLong(KEY_RECOVERY_PENDING_AT, 0L)
                    .putBoolean(KEY_RECOVERY_PENDING_MANUAL, false)
                    .commit();
            detachedRecoveryInFlight.set(false);
            Log.w(TAG, "[A11yRecovery] Не удалось отправить команду через ADB (попытка не засчитана)");
            return false;
        }

        // Проверка выполнения: если через 5 с тот же процесс всё ещё жив, force-stop не сработал
        new Thread(() -> {
            try {
                Thread.sleep(RECOVERY_STILL_ALIVE_CHECK_MS);
                SharedPreferences sp = prefs(appContext);
                if (sp.getInt(KEY_RECOVERY_PENDING_PID, -1) == Process.myPid()) {
                    sp.edit()
                            .putInt(KEY_RECOVERY_PENDING_PID, -1)
                            .putLong(KEY_RECOVERY_PENDING_AT, 0L)
                            .putBoolean(KEY_RECOVERY_PENDING_MANUAL, false)
                            .commit();
                    Log.w(TAG, "[A11yRecovery] Процесс всё ещё жив через 5 с — force-stop не сработал, попытка не засчитывается");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                detachedRecoveryInFlight.set(false);
            }
        }, "A11yRecoveryAliveCheck").start();

        return true;
    }

    public static synchronized boolean forceRebindAccessibilityComponent(Context context, boolean allowAdb) {
        if (context == null) {
            return false;
        }
        Context appContext = context.getApplicationContext();
        if (hasWriteSecureSettings(appContext)) {
            forceToggleAccessibility(appContext);
            try {
                Thread.sleep(1_200L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return isAccessibilityServiceRunning();
            }
            if (isAccessibilityServiceRunning()
                    && YouthAccessibilityService.getServiceConnectedElapsedMs() > SystemClock.elapsedRealtime() - 5_000L) {
                Log.i(TAG, "✓ YouthAccessibilityService перепривязана через Settings.Secure");
                return true;
            }
        }
        if (allowAdb && isEnabled(appContext)) {
            Log.i(TAG, "Перепривязка YouthAccessibilityService через ADB...");
            return grantViaAdb(appContext, true);
        }
        return isAccessibilityServiceRunning();
    }

    /** 启动恢复线程，firstDelayMs 后开始第一轮检查 */
    private static void startRestore(Context context, long firstDelayMs) {
        if (context == null || !isEnabled(context)) {
            return;
        }
        if (!restoring.compareAndSet(false, true)) {
            Log.d(TAG, "Восстановление разрешений уже выполняется, пропуск");
            return;
        }
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                Thread.sleep(firstDelayMs);
                // 新增了 BYD 权限时，先完整授权一次，确保新权限被授予
                if (prefs(appContext).getInt(KEY_PERMISSION_VERSION, 0) < PERMISSION_SET_VERSION) {
                    Log.i(TAG, "Обнаружено обновление набора разрешений, выполняется полная выдача");
                    if (grantViaAdb(appContext)) {
                        prefs(appContext).edit()
                                .putInt(KEY_PERMISSION_VERSION, PERMISSION_SET_VERSION)
                                .apply();
                    }
                }
                for (int round = 1; round <= MAX_ROUNDS; round++) {
                    if (isFullyRestored(appContext)) {
                        Log.i(TAG, "✓ Разрешения ADB полностью восстановлены (проверка #" + round + ")");
                        return;
                    }
                    Log.i(TAG, "Попытка восстановления " + round + "/" + MAX_ROUNDS
                            + " (не готово: " + diagnoseMissing(appContext) + ")");
                    repair(appContext);
                    if (!isFullyRestored(appContext)) {
                        Thread.sleep(600);
                    }
                    if (isFullyRestored(appContext)) {
                        Log.i(TAG, "✓ Разрешения ADB восстановлены (попытка #" + round + ")");
                        return;
                    }
                    Log.w(TAG, "Восстановление " + round + "/" + MAX_ROUNDS
                            + " не завершено (осталось: " + diagnoseMissing(appContext) + ")");
                    if (round < MAX_ROUNDS) {
                        Thread.sleep(ROUND_INTERVAL_MS);
                    }
                }
                Log.e(TAG, "Не удалось восстановить разрешения ADB (осталось: "
                        + diagnoseMissing(appContext) + ")");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                Log.e(TAG, "Ошибка восстановления разрешений: " + e.getMessage());
            } finally {
                restoring.set(false);
            }
        }, "AdbAuthRestore").start();
    }

    /**
     * 执行一轮修复。
     *
     * 注意：即使设置项还在、权限也在，只要通知监听或无障碍服务实例没运行，
     * 也必须通过 ADB 重新执行 allow_listener / 切换 accessibility_enabled，
     * 否则系统不会重新绑定服务（这正是“授权在但服务没了”的原因）。
     */
    private static void repair(Context context) {
        // Сначала моментально восстанавливаем через WRITE_SECURE_SETTINGS (работает и без открытого ADB 5555)
        if (hasWriteSecureSettings(context)) {
            boolean needAcc = !isAccessibilityEnabled(context) || !isAccessibilityFlagOn(context);
            boolean needNotif = !isNotificationListenerEnabled(context);
            if (needNotif) {
                ensureNotificationListener(context);
            }
            if (needAcc) {
                ensureAccessibility(context);
            }
            if ((needNotif || needAcc) && (!isAccessibilityServiceRunning() || !isNotificationServiceRunning())) {
                try {
                    Thread.sleep(900L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (isAccessibilityServiceRunning() && isNotificationServiceRunning() && hasSecurePermissions(context)) {
                return;
            }
        }

        ensureAdbEnabled(context);

        boolean adbGranted = grantViaAdb(context);

        if (!adbGranted && hasWriteSecureSettings(context)) {
            ensureNotificationListener(context);
            ensureAccessibility(context);

            // 设置项已在但服务未运行 → 先移除再写回，触发系统重新绑定
            if (isAccessibilityEnabled(context) && !isAccessibilityServiceRunning()) {
                forceToggleAccessibility(context);
            }
            if (isNotificationListenerEnabled(context) && !isNotificationServiceRunning()) {
                forceToggleNotificationListener(context);
            }
        }
    }

    /**
     * Перепривязка собственной службы спецвозможностей без отключения глобального
     * accessibility_enabled (чтобы не прерывать работу BYDMate и других служб).
     */
    private static void forceToggleAccessibility(Context context) {
        try {
            Log.i(TAG, "Служба спецвозможностей не запущена, перепривязка компонента без сброса глобального флага");
            String key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES;
            String pkg = context.getPackageName();
            String component = pkg + "/" + ACCESSIBILITY_SERVICE_CLASS;
            String shortComponent = pkg + "/.core.YouthAccessibilityService";
            String current = Settings.Secure.getString(context.getContentResolver(), key);
            if (current != null) {
                StringBuilder builder = new StringBuilder();
                for (String item : current.split(":")) {
                    String trimmed = item.trim();
                    if (trimmed.isEmpty() || trimmed.equals(component) || trimmed.equals(shortComponent)) {
                        continue;
                    }
                    if (builder.length() > 0) {
                        builder.append(':');
                    }
                    builder.append(trimmed);
                }
                Settings.Secure.putString(context.getContentResolver(), key, builder.toString());
                Thread.sleep(350);
            }
            ensureAccessibility(context);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка перезапуска спецвозможностей: " + e.getMessage());
        }
    }

    /** 通知监听设置项在但服务未运行：移除后重新追加，触发系统重新绑定 */
    private static void forceToggleNotificationListener(Context context) {
        try {
            Log.i(TAG, "Служба уведомлений не запущена, перезапись списка слушателей");
            String key = KEY_NOTIFICATION_LISTENERS;
            String component = context.getPackageName() + "/" + NOTIFICATION_LISTENER_CLASS;
            String current = Settings.Secure.getString(context.getContentResolver(), key);
            if (current != null) {
                StringBuilder builder = new StringBuilder();
                for (String item : current.split(":")) {
                    if (item.isEmpty() || item.equals(component)) {
                        continue;
                    }
                    if (builder.length() > 0) {
                        builder.append(':');
                    }
                    builder.append(item);
                }
                Settings.Secure.putString(context.getContentResolver(), key, builder.toString());
                Thread.sleep(400);
            }
            ensureNotificationListener(context);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка перезапуска службы уведомлений: " + e.getMessage());
        }
    }

    /**
     * 注册 Settings.Secure 变化监听：系统清掉通知监听/无障碍时立即恢复。
     * 每个进程只注册一次；即使当前未授权也可先注册，后续授权后自动生效。
     */
    public static void startWatch(Context context) {
        if (context == null) {
            return;
        }
        if (!watcherRegistered.compareAndSet(false, true)) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        HandlerThread thread = new HandlerThread("AdbAuthWatch");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        ContentObserver observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                onChange(selfChange, null);
            }

            @Override
            public void onChange(boolean selfChange, Uri uri) {
                if (!isEnabled(appContext)) {
                    return;
                }
                // 只有设置项被真正清掉时才触发，避免我们自己写回后无限自触发
                if (isNotificationListenerEnabled(appContext)
                        && isAccessibilityEnabled(appContext)
                        && isAccessibilityFlagOn(appContext)) {
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastWatchRepairAt < 10000L) {
                    Log.d(TAG, "Слишком частые изменения настроек, пропуск");
                    return;
                }
                lastWatchRepairAt = now;
                Log.i(TAG, "Обнаружено изменение настроек уведомлений/спецвозможностей, запуск восстановления");
                startRestore(appContext, 2000L);
            }
        };
        try {
            ContentResolver resolver = appContext.getContentResolver();
            resolver.registerContentObserver(
                    Settings.Secure.getUriFor(KEY_NOTIFICATION_LISTENERS), false, observer);
            resolver.registerContentObserver(
                    Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                    false, observer);
            resolver.registerContentObserver(
                    Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED),
                    false, observer);
            Log.i(TAG, "Мониторинг статуса разрешений зарегистрирован");
        } catch (Exception e) {
            Log.w(TAG, "Ошибка регистрации мониторинга разрешений: " + e.getMessage());
        }
    }

    /** 通过本机 ADB（127.0.0.1:5555）重新授予权限并重新绑定服务，阻塞等待结果 */
    private static boolean grantViaAdb(Context context) {
        return grantViaAdb(context, false);
    }

    private static boolean grantViaAdb(Context context, boolean forceRebindServices) {
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] granted = {false};
        AdbProtocolClient client = new AdbProtocolClient(context, "127.0.0.1", 5555);
        try {
            client.connectAndGrantPermission(context.getPackageName(), forceRebindServices,
                    new AdbProtocolClient.AdbCallback() {
                        @Override
                        public void onConnectionSuccess() {
                            Log.i(TAG, "ADB подключён, повторная выдача разрешений");
                        }

                        @Override
                        public void onConnectionFailed(String error) {
                            Log.w(TAG, "Ошибка подключения ADB: " + error);
                            latch.countDown();
                        }

                        @Override
                        public void onCommandExecuted(boolean success, String output) {
                            Log.i(TAG, "Команда выдачи разрешений ADB завершена, success=" + success);
                            if (success) {
                                granted[0] = true;
                            }
                            latch.countDown();
                        }

                        @Override
                        public void onPermissionGranted() {
                            granted[0] = true;
                            latch.countDown();
                        }
                    });
            if (!latch.await(30, TimeUnit.SECONDS)) {
                Log.w(TAG, "Таймаут ожидания разрешений ADB");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            Log.e(TAG, "Исключение при выдаче разрешений ADB: " + e.getMessage());
        } finally {
            client.shutdown();
        }
        return granted[0];
    }
}
