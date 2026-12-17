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
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.youth996.ui.core.YouthAccessibilityService;
import cn.youth996.ui.service.FloatingMapService;
import cn.youth996.ui.service.MediaNotificationListenerService;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

/**
 * Сохранение и автовосстановление ADB-прав после перезагрузки.
 *
 * После успешного включения «ADB-авторизации» записывается флаг {@link #KEY_ADB_AUTHORIZED};
 * при каждом запуске ГУ/процесса, если флаг установлен, выполняется восстановление:
 * 1. Повторное включение отладки ADB (adb_enabled=1);
 * 2. Перевыдача прав уведомлений и Accessibility через локальный ADB с принудительным биндингом;
 * 3. При недоступности ADB — дозапись в Settings.Secure без удаления чужих служб.
 *
 * Дополнительно слушает изменения Settings.Secure для мгновенного восстановления при сбросе системой.
 * мгновенно получает уведомление и снова восстанавливает их.
 *
 * Работает полностью в фоне, без диалогов и прерывания пользователя.
 */
public final class AdbAuthorizationKeeper {

    private static final String TAG = "AdbAuthKeeper";
    private static final String PREFS_NAME = "launcher_prefs";
    public static final String KEY_ADB_AUTHORIZED = "adb_authorized";
    private static final String KEY_NOTIFICATION_AUTHORIZED = "adb_notification_authorized";
    private static final String KEY_ACCESSIBILITY_AUTHORIZED = "adb_accessibility_authorized";
    /** Пользователь вручную отозвал авторизацию — автовосстановление отключено */
    private static final String KEY_USER_DISABLED = "adb_authorization_user_disabled";

    private static final String KEY_NOTIFICATION_LISTENERS = "enabled_notification_listeners";
    private static final String NOTIFICATION_LISTENER_CLASS =
            "cn.youth996.ui.service.MediaNotificationListenerService";
    private static final String ACCESSIBILITY_SERVICE_CLASS =
            "cn.youth996.ui.core.YouthAccessibilityService";
    private static final String ACCESSIBILITY_SHORT_CLASS =
            ".core.YouthAccessibilityService";
    private static final String FLOATING_SERVICE_CLASS =
            "cn.youth996.ui.service.FloatingMapService";
    private static final String FLOATING_SHORT_CLASS =
            ".service.FloatingMapService";

    private static final int MAX_ROUNDS = 12;
    private static final long ROUND_INTERVAL_MS = 10000L;
    private static final long FIRST_DELAY_MS = 12000L;
    /** Версия набора прав: при добавлении новых прав +1 для однократной довыдачи */
    private static final int PERMISSION_SET_VERSION = 2;
    private static final String KEY_PERMISSION_VERSION = "adb_permission_version";
    private static final String KEY_RECOVERY_PENDING_PID = "acc_recovery_pending_pid";
    private static final String KEY_RECOVERY_PENDING_AT = "acc_recovery_pending_at";
    private static final String KEY_RECOVERY_PENDING_MANUAL = "acc_recovery_pending_manual";
    private static final String KEY_RECOVERY_HOLD_UNTIL = "acc_recovery_hold_until";
    private static final String KEY_RECOVERY_QUICK_ATTEMPTS = "acc_recovery_quick_attempts";
    private static final String KEY_RECOVERY_COOLDOWN_UNTIL = "acc_recovery_cooldown_until";
    private static final String KEY_SLEEP_SUSPENDED = "acc_sleep_suspended";
    private static final String KEY_SLEEP_BOOT_COUNT = "acc_sleep_boot_count";
    private static final String KEY_RESTORE_YOUTH_AFTER_SLEEP = "acc_restore_youth_after_sleep";
    private static final String KEY_RESTORE_FLOATING_AFTER_SLEEP = "acc_restore_floating_after_sleep";

    private static final int MAX_QUICK_RECOVERY_ATTEMPTS = 2;
    private static final long RECOVERY_COOLDOWN_MS = 10 * 60_000L;
    private static final long RECOVERY_PENDING_VALID_MS = 90_000L;
    private static final long RECOVERY_HOLD_WINDOW_MS = 11_000L;
    private static final long RECOVERY_STILL_ALIVE_CHECK_MS = 6_500L;
    private static final String RECOVERY_LOG_PATH = "/data/local/tmp/a11y_recover.log";
    private static final Object ADB_LOCK = new Object();
    private static final Object SLEEP_SUSPEND_LOCK = new Object();

    private static final AtomicBoolean restoring = new AtomicBoolean(false);
    private static final AtomicBoolean watcherRegistered = new AtomicBoolean(false);
    private static final AtomicBoolean postBootRebindScheduled = new AtomicBoolean(false);
    private static final AtomicBoolean immediateRestoring = new AtomicBoolean(false);
    private static final AtomicBoolean processRecoveryChecked = new AtomicBoolean(false);
    private static final AtomicBoolean detachedRecoveryInFlight = new AtomicBoolean(false);
    private static final AtomicBoolean wakeCheckScheduled = new AtomicBoolean(false);
    private static final AtomicBoolean deferredHoldCheckScheduled = new AtomicBoolean(false);
    private static volatile boolean bootBroadcastReceived = false;
    private static volatile boolean wakeCyclePending = false;
    private static volatile long lastScreenOffElapsedMs = 0L;
    private static volatile long lastWakeElapsedMs = 0L;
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

    /** Была ли сохранена ADB-авторизация (с автопометкой при наличии спецправ) */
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
        // Совместимость со старыми версиями: если спецправа или WRITE_SECURE_SETTINGS уже есть, помечаем авторизованным
        if (hasSecurePermissions(context) || hasWriteSecureSettings(context)) {
            Log.i(TAG, "Обнаружены действующие спецразрешения, автоматически сохраняем флаг ADB");
            setEnabled(context, true);
            return true;
        }
        return false;
    }

    /** Сохраняет / очищает флаг ADB-авторизации */
    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_ADB_AUTHORIZED, enabled)
                .putBoolean(KEY_NOTIFICATION_AUTHORIZED, enabled)
                .putBoolean(KEY_ACCESSIBILITY_AUTHORIZED, enabled)
                .putBoolean(KEY_USER_DISABLED, !enabled)
                .apply();
    }

    /** Активны ли спецправа от ADB (WRITE_SETTINGS / WRITE_SECURE_SETTINGS / OVERLAY / USAGE_STATS) */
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

    /** Включён ли слушатель уведомлений в системных настройках */
    public static boolean isNotificationListenerEnabled(Context context) {
        try {
            String listeners = Settings.Secure.getString(context.getContentResolver(),
                    KEY_NOTIFICATION_LISTENERS);
            return listeners != null && listeners.contains(context.getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isScreenInteractive(Context context) {
        if (context == null) {
            return true;
        }
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Exception e) {
            return true;
        }
    }

    private static int getCurrentBootCount(Context context) {
        if (context == null) {
            return -1;
        }
        try {
            return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Exception e) {
            return -1;
        }
    }

    public static boolean isSleepSuspended(Context context) {
        if (context == null) {
            return false;
        }
        SharedPreferences p = prefs(context);
        if (!p.getBoolean(KEY_SLEEP_SUSPENDED, false)) {
            return false;
        }
        int savedBoot = p.getInt(KEY_SLEEP_BOOT_COUNT, -1);
        int currBoot = getCurrentBootCount(context);
        if (savedBoot >= 0 && currBoot >= 0 && savedBoot != currBoot) {
            p.edit()
                    .putBoolean(KEY_SLEEP_SUSPENDED, false)
                    .putInt(KEY_SLEEP_BOOT_COUNT, -1)
                    .putBoolean(KEY_RESTORE_YOUTH_AFTER_SLEEP, false)
                    .putBoolean(KEY_RESTORE_FLOATING_AFTER_SLEEP, false)
                    .apply();
            Log.i(TAG, "[A11yRecovery] Сброс флага сна после полной перезагрузки ГУ ("
                    + savedBoot + " -> " + currBoot + ")");
            return false;
        }
        return true;
    }

    public static boolean isSleepBlocked(Context context) {
        return context != null && (!isScreenInteractive(context) || isSleepSuspended(context));
    }

    /** Включена ли служба Accessibility в системных настройках */
    public static boolean isAccessibilityEnabled(Context context) {
        try {
            String services = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return isComponentInColonList(services, context.getPackageName(),
                    ACCESSIBILITY_SERVICE_CLASS, ACCESSIBILITY_SHORT_CLASS);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isFloatingAccessibilityEnabled(Context context) {
        try {
            String services = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return isComponentInColonList(services, context.getPackageName(),
                    FLOATING_SERVICE_CLASS, FLOATING_SHORT_CLASS);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isComponentInColonList(
            String rawList, String pkg, String fullClass, String shortClass) {
        if (rawList == null || pkg == null) {
            return false;
        }
        String full = pkg + "/" + fullClass;
        String shortForm = pkg + "/" + shortClass;
        for (String item : rawList.split(":")) {
            String trimmed = item.trim();
            if (trimmed.equals(full) || trimmed.equals(shortForm)) {
                return true;
            }
        }
        return false;
    }

    /** Включён ли главный переключатель Accessibility */
    private static boolean isAccessibilityFlagOn(Context context) {
        try {
            return Settings.Secure.getInt(context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    /** Работает ли экземпляр слушателя уведомлений в процессе */
    public static boolean isNotificationServiceRunning() {
        return MediaNotificationListenerService.getInstance() != null;
    }

    /** Работает ли экземпляр службы Accessibility в процессе */
    public static boolean isAccessibilityServiceRunning() {
        return YouthAccessibilityService.getInstance() != null;
    }

    /** Готовы ли все права, настройки и оба живых экземпляра служб */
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

    /** Дописывает слушатель уведомлений в список (сохраняя существующие записи) */
    public static void ensureNotificationListener(Context context) {
        String component = context.getPackageName() + "/" + NOTIFICATION_LISTENER_CLASS;
        appendSecureList(context, KEY_NOTIFICATION_LISTENERS, component);
    }

    /** Дописывает службу Accessibility и включает её (сохраняя существующие записи) */
    public static void ensureAccessibility(Context context) {
        String pkg = context.getPackageName();
        String component = pkg + "/" + ACCESSIBILITY_SERVICE_CLASS;
        try {
            String current = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (!isComponentInColonList(current, pkg, ACCESSIBILITY_SERVICE_CLASS, ACCESSIBILITY_SHORT_CLASS)) {
                appendSecureList(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, component);
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка записи enabled_accessibility_services: " + e.getMessage());
        }
        if (!isAccessibilityFlagOn(context)) {
            try {
                Settings.Secure.putInt(context.getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            } catch (Exception e) {
                Log.w(TAG, "Ошибка включения переключателя спецвозможностей: " + e.getMessage());
            }
        }
    }

    private static void ensureFloatingAccessibility(Context context) {
        String pkg = context.getPackageName();
        String component = pkg + "/" + FLOATING_SERVICE_CLASS;
        try {
            String current = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (!isComponentInColonList(current, pkg, FLOATING_SERVICE_CLASS, FLOATING_SHORT_CLASS)) {
                appendSecureList(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, component);
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка записи FloatingMapService в enabled_accessibility_services: " + e.getMessage());
        }
    }

    private static boolean stripOwnAccessibilityServices(Context context) {
        if (context == null || !hasWriteSecureSettings(context)) {
            return false;
        }
        try {
            String pkg = context.getPackageName();
            String prefix = pkg + "/";
            String key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES;
            String current = Settings.Secure.getString(context.getContentResolver(), key);
            if (current == null || current.trim().isEmpty() || "null".equalsIgnoreCase(current.trim())) {
                return false;
            }
            StringBuilder builder = new StringBuilder();
            boolean changed = false;
            for (String item : current.split(":")) {
                String trimmed = item.trim();
                if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
                    changed = true;
                    continue;
                }
                if (trimmed.startsWith(prefix)) {
                    changed = true;
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append(':');
                }
                builder.append(trimmed);
            }
            if (changed) {
                Settings.Secure.putString(context.getContentResolver(), key, builder.toString());
            }
            return changed;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка снятия собственных служб спецвозможностей перед сном: " + e.getMessage());
            return false;
        }
    }

    /**
     * Перед засыпанием ГУ чисто отвязываем собственные AccessibilityService через disableSelf()
     * и убираем их из enabled_accessibility_services (не трогая чужие службы и глобальный флаг),
     * чтобы принудительный stop пакета системой BYD не отравил mBindingServices.
     */
    public static void suspendAccessibilityForSleep(Context context, String reason) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        if (isUserDisabled(appContext)) {
            return;
        }
        synchronized (SLEEP_SUSPEND_LOCK) {
            SharedPreferences p = prefs(appContext);
            boolean prevSuspended = isSleepSuspended(appContext);
            boolean youthRunning = YouthAccessibilityService.getInstance() != null;
            boolean floatingRunning = FloatingMapService.getInstance() != null;
            boolean youthInSettings = isAccessibilityEnabled(appContext);
            boolean floatingInSettings = isFloatingAccessibilityEnabled(appContext);

            if (prevSuspended && !youthRunning && !floatingRunning && !youthInSettings && !floatingInSettings) {
                return;
            }

            boolean restoreYouth = (prevSuspended && p.getBoolean(KEY_RESTORE_YOUTH_AFTER_SLEEP, false))
                    || youthRunning || youthInSettings || isEnabled(appContext);
            boolean restoreFloating = (prevSuspended && p.getBoolean(KEY_RESTORE_FLOATING_AFTER_SLEEP, false))
                    || floatingRunning || floatingInSettings;

            if (!restoreYouth && !restoreFloating) {
                return;
            }

            p.edit()
                    .putBoolean(KEY_SLEEP_SUSPENDED, true)
                    .putInt(KEY_SLEEP_BOOT_COUNT, getCurrentBootCount(appContext))
                    .putBoolean(KEY_RESTORE_YOUTH_AFTER_SLEEP, restoreYouth)
                    .putBoolean(KEY_RESTORE_FLOATING_AFTER_SLEEP, restoreFloating)
                    .commit();

            boolean youthUnbound = YouthAccessibilityService.disableSelfForSleep();
            boolean floatingUnbound = FloatingMapService.disableSelfForSleep();
            boolean stripped = stripOwnAccessibilityServices(appContext);

            Log.i(TAG, "[A11yRecovery] Службы отвязаны перед сном (" + reason
                    + ", youth=" + youthUnbound
                    + ", floating=" + floatingUnbound
                    + ", stripped=" + stripped
                    + ", restoreYouth=" + restoreYouth
                    + ", restoreFloating=" + restoreFloating + ")");
        }
    }

    private static void resumeAccessibilityAfterSleep(Context context) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        synchronized (SLEEP_SUSPEND_LOCK) {
            if (!isSleepSuspended(appContext)) {
                return;
            }
            SharedPreferences p = prefs(appContext);
            boolean restoreYouth = p.getBoolean(KEY_RESTORE_YOUTH_AFTER_SLEEP, false) || isEnabled(appContext);
            boolean restoreFloating = p.getBoolean(KEY_RESTORE_FLOATING_AFTER_SLEEP, false);
            p.edit()
                    .putBoolean(KEY_SLEEP_SUSPENDED, false)
                    .putInt(KEY_SLEEP_BOOT_COUNT, -1)
                    .putBoolean(KEY_RESTORE_YOUTH_AFTER_SLEEP, false)
                    .putBoolean(KEY_RESTORE_FLOATING_AFTER_SLEEP, false)
                    .commit();

            if (!isUserDisabled(appContext) && hasWriteSecureSettings(appContext)) {
                if (restoreYouth) {
                    ensureAccessibility(appContext);
                }
                if (restoreFloating) {
                    ensureFloatingAccessibility(appContext);
                }
            }
            Log.i(TAG, "[A11yRecovery] Возобновление служб после пробуждения ("
                    + "restoreYouth=" + restoreYouth + ", restoreFloating=" + restoreFloating + ")");
        }
    }

    /** Дописывает компонент в список с разделителем «:» в Settings.Secure */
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

    /** Пытается заново включить переключатель ADB (требуется WRITE_SECURE_SETTINGS) */
    private static void ensureAdbEnabled(Context context) {
        try {
            Settings.Global.putInt(context.getContentResolver(), "adb_enabled", 1);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка включения adb_enabled: " + e.getMessage());
        }
    }

    private static long getDetachedRecoveryHoldRemainingMs(Context context) {
        if (context == null) {
            return 0L;
        }
        long holdUntil = prefs(context).getLong(KEY_RECOVERY_HOLD_UNTIL, 0L);
        long now = System.currentTimeMillis();
        if (holdUntil > now) {
            return Math.min(holdUntil - now, 15_000L);
        }
        return 0L;
    }

    private static boolean isDetachedRecoveryHoldActive(Context context) {
        return getDetachedRecoveryHoldRemainingMs(context) > 0L;
    }

    private static void scheduleDeferredHoldCheck(final Context appContext, long holdRemainingMs) {
        if (appContext == null || holdRemainingMs <= 0L) {
            return;
        }
        if (!deferredHoldCheckScheduled.compareAndSet(false, true)) {
            return;
        }
        new Thread(() -> {
            try {
                Thread.sleep(holdRemainingMs + 1_200L);
                if (!isUserDisabled(appContext) && isEnabled(appContext) && !isAccessibilityServiceRunning()) {
                    Log.i(TAG, "[A11yRecovery] Окно ожидания detached-скрипта завершено, проверка привязки...");
                    ensureImmediateAccessibilityRestore(appContext);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                deferredHoldCheckScheduled.set(false);
            }
        }, "DeferredHoldAccCheck").start();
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
        if (isSleepBlocked(appContext)) {
            return;
        }
        long holdRemaining = getDetachedRecoveryHoldRemainingMs(appContext);
        if (holdRemaining > 0L) {
            Log.d(TAG, "[A11yRecovery] Пропуск немедленного восстановления: идёт окно detached force-stop ("
                    + holdRemaining + " мс)");
            scheduleDeferredHoldCheck(appContext, holdRemaining);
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
                if (isDetachedRecoveryHoldActive(appContext) || isSleepBlocked(appContext)) {
                    return;
                }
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
                if (!isUserDisabled(appContext)
                        && !isDetachedRecoveryHoldActive(appContext)
                        && !isSleepBlocked(appContext)) {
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
                .putLong(KEY_RECOVERY_HOLD_UNTIL, 0L)
                .putInt(KEY_RECOVERY_QUICK_ATTEMPTS, 0)
                .putLong(KEY_RECOVERY_COOLDOWN_UNTIL, 0L)
                .apply();
        detachedRecoveryInFlight.set(false);
        Log.i(TAG, "[A11yRecovery] Служба спецвозможностей подключена, счётчик автоперезапусков сброшен");
    }

    private static void clearWakeCooldown(Context context) {
        if (context == null) {
            return;
        }
        SharedPreferences p = prefs(context);
        if (p.getInt(KEY_RECOVERY_QUICK_ATTEMPTS, 0) > 0 || p.getLong(KEY_RECOVERY_COOLDOWN_UNTIL, 0L) > 0L) {
            p.edit()
                    .putInt(KEY_RECOVERY_QUICK_ATTEMPTS, 0)
                    .putLong(KEY_RECOVERY_COOLDOWN_UNTIL, 0L)
                    .apply();
        }
    }

    /** Вызывается при выключении экрана / уходе ГУ в сон (в т.ч. запирание с брелка) */
    public static void onScreenOff(Context context) {
        lastScreenOffElapsedMs = SystemClock.elapsedRealtime();
        wakeCyclePending = true;
        Log.i(TAG, "[A11yRecovery] Экран выключен / переход в сон (t=" + lastScreenOffElapsedMs + "ms)");
        if (context != null) {
            suspendAccessibilityForSleep(context, "screenOff");
        }
    }

    /** Отслеживает пробуждение питания / ACC (в т.ч. при открытии авто с брелока) */
    public static void onTelemetryUpdate(Context context, BydVehicleSnapshot snapshot) {
        if (context == null || snapshot == null) {
            return;
        }
        boolean sleepObserved = false;
        boolean wakeTransition = false;
        if (snapshot.accStatus != null) {
            int prev = lastObservedAccStatus;
            lastObservedAccStatus = snapshot.accStatus;
            if (snapshot.accStatus == 0) {
                sleepObserved = true;
            } else if (snapshot.accStatus > 0 && (prev == 0 || wakeCyclePending)) {
                wakeTransition = true;
            }
        }
        if (snapshot.powerState != null) {
            int prev = lastObservedPowerState;
            lastObservedPowerState = snapshot.powerState;
            if (snapshot.powerState == 0) {
                sleepObserved = true;
            } else if (snapshot.powerState > 0 && (prev == 0 || wakeCyclePending)) {
                wakeTransition = true;
            }
        }
        if (sleepObserved) {
            wakeCyclePending = true;
        }
        if (wakeTransition) {
            Context appContext = context.getApplicationContext();
            if (!isScreenInteractive(appContext)) {
                return;
            }
            if (isSleepSuspended(appContext)) {
                onScreenOn(appContext);
                return;
            }
            wakeCyclePending = false;
            long nowElapsed = SystemClock.elapsedRealtime();
            if (nowElapsed - lastWakeElapsedMs > 8_000L) {
                lastWakeElapsedMs = nowElapsed;
                clearWakeCooldown(appContext);
            }
            Log.i(TAG, "[A11yRecovery] Обнаружено включение питания/ACC ("
                    + "acc=" + snapshot.accStatus + ", power=" + snapshot.powerState + ")");
            YouthAccessibilityService.refreshServiceInfoOnWake("ACC/PowerState");
            ensureImmediateAccessibilityRestore(appContext);
            scheduleWakeAccessibilityCheck(appContext, "ACC/PowerState", lastWakeElapsedMs);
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
        if (!isScreenInteractive(appContext)) {
            suspendAccessibilityForSleep(appContext, "resumeWhileAsleep");
            return;
        }
        if (wakeCyclePending || isSleepSuspended(appContext)) {
            onScreenOn(appContext);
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
     * Вызывается после загрузки/старта: запускает многораундную фоновую проверку и восстановление прав.
     * При уже идущем процессе восстановления сразу возвращается.
     */
    public static void restoreAfterBoot(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        onProcessStarted(appContext);
        if (!isScreenInteractive(appContext)) {
            suspendAccessibilityForSleep(appContext, "processStartWhileAsleep");
            Log.i(TAG, "[A11yRecovery] Пропуск restoreAfterBoot: экран выключен / сон ГУ");
            return;
        }
        if (isSleepSuspended(appContext)) {
            onScreenOn(appContext);
            return;
        }
        ensureImmediateAccessibilityRestore(appContext);
        schedulePostBootAccessibilityCheck(appContext);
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
        if (!isScreenInteractive(appContext)) {
            suspendAccessibilityForSleep(appContext, "bootWhileAsleep");
            return;
        }
        if (isSleepSuspended(appContext)) {
            resumeAccessibilityAfterSleep(appContext);
        }
        ensureImmediateAccessibilityRestore(appContext);
        schedulePostBootAccessibilityCheck(appContext);
        if (isEnabled(appContext)) {
            startRestore(appContext, 6_000L);
        } else if (!isUserDisabled(appContext)
                && hasWriteSecureSettings(appContext)
                && !isAccessibilityServiceRunning()
                && !isDetachedRecoveryHoldActive(appContext)) {
            new Thread(() -> forceRebindAccessibilityComponent(appContext, false),
                    "BootAccRebind").start();
        }
    }

    public static void onScreenOn(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        if (!isScreenInteractive(appContext)) {
            Log.d(TAG, "[A11yRecovery] Пропуск onScreenOn: экран ещё не интерактивен");
            return;
        }
        onProcessStarted(appContext);
        resumeAccessibilityAfterSleep(appContext);
        long nowElapsed = SystemClock.elapsedRealtime();
        boolean newWake = wakeCyclePending
                || lastWakeElapsedMs == 0L
                || (nowElapsed - lastWakeElapsedMs > 8_000L);
        wakeCyclePending = false;
        if (newWake) {
            lastWakeElapsedMs = nowElapsed;
            clearWakeCooldown(appContext);
        }
        Log.i(TAG, "[A11yRecovery] Пробуждение экрана (running=" + isAccessibilityServiceRunning()
                + ", newWake=" + newWake + ")");
        YouthAccessibilityService.refreshServiceInfoOnWake("ScreenOn");
        ensureImmediateAccessibilityRestore(appContext);
        schedulePostBootAccessibilityCheck(appContext);
        scheduleWakeAccessibilityCheck(appContext, "ScreenOn", lastWakeElapsedMs);
        if (isAccessibilityServiceRunning() && isNotificationServiceRunning()) {
            return;
        }
        if (isEnabled(appContext)) {
            startRestore(appContext, 1_500L);
        } else if (!isUserDisabled(appContext)
                && hasWriteSecureSettings(appContext)
                && !isAccessibilityServiceRunning()
                && !isDetachedRecoveryHoldActive(appContext)) {
            new Thread(() -> forceRebindAccessibilityComponent(appContext, false),
                    "ScreenOnAccRebind").start();
        }
    }

    private static void scheduleWakeAccessibilityCheck(
            Context appContext, String reason, long wakeAtMs) {
        if (appContext == null
                || isUserDisabled(appContext)
                || !isEnabled(appContext)
                || isSleepBlocked(appContext)) {
            return;
        }
        if (!wakeCheckScheduled.compareAndSet(false, true)) {
            return;
        }
        new Thread(() -> {
            try {
                long holdRemaining = getDetachedRecoveryHoldRemainingMs(appContext);
                if (holdRemaining > 0L) {
                    Thread.sleep(holdRemaining + 1_500L);
                }
                Thread.sleep(3_200L);
                if (isUserDisabled(appContext) || !isEnabled(appContext) || isSleepBlocked(appContext)) {
                    return;
                }
                boolean running = isAccessibilityServiceRunning();
                boolean enabledInSettings = isAccessibilityEnabled(appContext)
                        && isAccessibilityFlagOn(appContext);
                long connectedAt = YouthAccessibilityService.getServiceConnectedElapsedMs();
                long lastKeyAt = YouthAccessibilityService.getLastKeyEventElapsedMs();
                boolean keyWorkedAfterWake = running && wakeAtMs > 0L && lastKeyAt >= wakeAtMs;
                boolean connectedAfterWake = running && wakeAtMs > 0L && connectedAt >= wakeAtMs;

                if (enabledInSettings && (keyWorkedAfterWake || connectedAfterWake)) {
                    Log.d(TAG, "[A11yRecovery] После " + reason + " служба перехвата активна и свежая");
                    return;
                }

                Log.i(TAG, "[A11yRecovery] Проверка после " + reason
                        + " (running=" + running
                        + ", enabled=" + enabledInSettings
                        + ", connectedAt=" + connectedAt
                        + ", wakeAt=" + wakeAtMs
                        + "), выполняем перепривязку...");
                forceRebindAccessibilityComponent(appContext, !running);
                Thread.sleep(2_800L);

                if (!isAccessibilityServiceRunning()
                        && !isUserDisabled(appContext)
                        && isEnabled(appContext)
                        && !isSleepBlocked(appContext)) {
                    Log.w(TAG, "[A11yRecovery] Перепривязка не помогла после " + reason
                            + ", запуск detached force-stop восстановления");
                    triggerDetachedForceStopRecovery(appContext, false);
                } else if (isAccessibilityServiceRunning()) {
                    YouthAccessibilityService.refreshServiceInfoOnWake(reason + ":postRebind");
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
                if (isSleepBlocked(appContext)) {
                    return;
                }
                long holdRemaining = getDetachedRecoveryHoldRemainingMs(appContext);
                if (holdRemaining > 0L) {
                    Thread.sleep(holdRemaining + 1_500L);
                }

                long elapsed = SystemClock.elapsedRealtime();
                boolean coldBootWindow = bootBroadcastReceived || elapsed < 60_000L;
                long waitFirst = coldBootWindow
                        ? Math.max(8_000L, 25_000L - elapsed)
                        : 5_000L;
                Thread.sleep(waitFirst);

                if (isSleepBlocked(appContext)) {
                    return;
                }
                if (YouthAccessibilityService.getLastKeyEventElapsedMs() > 0L
                        && isAccessibilityServiceRunning()) {
                    Log.i(TAG, "Кнопки руля уже активны после старта процесса, перепривязка не требуется");
                    return;
                }

                long connectedAt = YouthAccessibilityService.getServiceConnectedElapsedMs();
                boolean staleBind = coldBootWindow && connectedAt < 22_000L;
                if (!isAccessibilityServiceRunning() || !isAccessibilityEnabled(appContext) || staleBind) {
                    Log.i(TAG, "Старт процесса (точка 1): перепривязка YouthAccessibilityService"
                            + " (running=" + isAccessibilityServiceRunning()
                            + ", connectedAt=" + connectedAt + "ms, coldBoot=" + coldBootWindow + ")");
                    forceRebindAccessibilityComponent(appContext, true);
                    Thread.sleep(3_000L);
                    if (isSleepBlocked(appContext)) {
                        return;
                    }
                    if (!isAccessibilityServiceRunning() && isEnabled(appContext) && !isUserDisabled(appContext)) {
                        Log.w(TAG, "[A11yRecovery] Старт процесса (точка 1): bind отклонён, запуск force-stop восстановления");
                        if (triggerDetachedForceStopRecovery(appContext, false)) {
                            return;
                        }
                    }
                }

                long waitSecond = coldBootWindow
                        ? Math.max(18_000L, 50_000L - SystemClock.elapsedRealtime())
                        : 12_000L;
                Thread.sleep(waitSecond);

                if (isSleepBlocked(appContext)) {
                    return;
                }
                if (YouthAccessibilityService.getLastKeyEventElapsedMs() > 0L
                        && isAccessibilityServiceRunning()) {
                    Log.i(TAG, "Кнопки руля работают на контрольной точке 2");
                    return;
                }

                connectedAt = YouthAccessibilityService.getServiceConnectedElapsedMs();
                boolean staleBind2 = coldBootWindow && connectedAt < 45_000L;
                if (!isAccessibilityServiceRunning() || !isAccessibilityEnabled(appContext) || staleBind2) {
                    Log.i(TAG, "Старт процесса (точка 2): повторная перепривязка YouthAccessibilityService"
                            + " (running=" + isAccessibilityServiceRunning()
                            + ", connectedAt=" + connectedAt + "ms)");
                    forceRebindAccessibilityComponent(appContext, true);
                    Thread.sleep(3_000L);
                    if (!isAccessibilityServiceRunning()
                            && isEnabled(appContext)
                            && !isUserDisabled(appContext)
                            && !isSleepBlocked(appContext)) {
                        Log.w(TAG, "[A11yRecovery] Старт процесса (точка 2): запуск force-stop восстановления");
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
        if (!manualBypassCooldown && (isUserDisabled(appContext) || !isEnabled(appContext) || isSleepBlocked(appContext))) {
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

        if (!manualBypassCooldown && isAccessibilityServiceRunning()) {
            Log.i(TAG, "[A11yRecovery] Служба уже активна, force-stop не требуется");
            return false;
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
                .putLong(KEY_RECOVERY_HOLD_UNTIL, now + RECOVERY_HOLD_WINDOW_MS)
                .commit();

        if (hasWriteSecureSettings(appContext)) {
            boolean adbWasOff = false;
            try {
                adbWasOff = Settings.Global.getInt(appContext.getContentResolver(), "adb_enabled", 0) != 1;
            } catch (Exception ignored) {
            }
            ensureAdbEnabled(appContext);
            if (adbWasOff) {
                try {
                    Thread.sleep(600L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        String pkg = appContext.getPackageName();
        String targetComponent = pkg + "/" + ACCESSIBILITY_SERVICE_CLASS;
        String floatComponent = pkg + "/" + FLOATING_SERVICE_CLASS;
        String floatShort = pkg + "/" + FLOATING_SHORT_CLASS;
        String mainActivity = pkg + "/cn.youth996.ui.core.MainActivity";

        String script =
                "echo \"=== A11yRecovery pid=" + currentPid + " ===\"; "
                        + "sleep 1; "
                        + "CUR=$(settings get secure enabled_accessibility_services); "
                        + "echo \"before_strip=$CUR\"; "
                        + "BASE=\"\"; HAD_FLOAT=0; OLD_IFS=\"$IFS\"; IFS=\":\"; "
                        + "for ITEM in $CUR; do case \"$ITEM\" in "
                        + "\"\"|\"null\") ;; "
                        + floatComponent + "|" + floatShort + ") HAD_FLOAT=1 ;; "
                        + pkg + "/*) ;; "
                        + "*) BASE=\"${BASE:+$BASE:}$ITEM\" ;; esac; done; IFS=\"$OLD_IFS\"; "
                        + "settings put secure enabled_accessibility_services \"$BASE\"; "
                        + "echo \"stripped=$BASE had_float=$HAD_FLOAT\"; "
                        + "am force-stop " + pkg + "; "
                        + "sleep 1; "
                        + "PIDS_AFTER=$(pidof " + pkg + "); "
                        + "echo \"after_force_stop=$PIDS_AFTER\"; "
                        + "case \" $PIDS_AFTER \" in *\" " + currentPid + " \"*) "
                        + "echo \"old_pid_alive_crashing=" + currentPid + "\"; "
                        + "am crash " + pkg + " 2>/dev/null || cmd activity crash " + pkg + " 2>/dev/null; "
                        + "sleep 1; echo \"after_crash=$(pidof " + pkg + ")\";; esac; "
                        + "am start -n " + mainActivity + "; "
                        + "sleep 4; "
                        + "CUR2=$(settings get secure enabled_accessibility_services); "
                        + "BASE2=\"\"; HAD_SELF2=0; OLD_IFS=\"$IFS\"; IFS=\":\"; "
                        + "for ITEM in $CUR2; do case \"$ITEM\" in "
                        + "\"\"|\"null\") ;; "
                        + pkg + "/*) HAD_SELF2=1 ;; "
                        + "*) BASE2=\"${BASE2:+$BASE2:}$ITEM\" ;; esac; done; IFS=\"$OLD_IFS\"; "
                        + "if [ \"$HAD_SELF2\" = \"1\" ]; then "
                        + "settings put secure enabled_accessibility_services \"$BASE2\"; "
                        + "echo \"re_stripped=$BASE2\"; "
                        + "sleep 1; "
                        + "fi; "
                        + "NEWVAL=\"${BASE2:+$BASE2:}" + targetComponent + "\"; "
                        + "if [ \"$HAD_FLOAT\" = \"1\" ]; then NEWVAL=\"$NEWVAL:" + floatComponent + "\"; fi; "
                        + "settings put secure enabled_accessibility_services \"$NEWVAL\"; "
                        + "settings put secure accessibility_enabled 1; "
                        + "echo \"restored=$NEWVAL\"; "
                        + "sleep 2; "
                        + "SVC=$(dumpsys accessibility | grep -iE \"Bound services|YouthAccessibilityService|enabledServices\" | head -n 8 | tr \"\\n\" \" \"); "
                        + "echo \"service_check=$SVC\"";

        String detachedCommand = "setsid sh -c '" + script + "' >" + RECOVERY_LOG_PATH
                + " 2>&1 </dev/null & sleep 1; echo __DETACHED_OK__";
        Log.i(TAG, "[A11yRecovery] Отправка detached команды перезапуска (manual=" + manualBypassCooldown + ")");

        boolean sent = sendDetachedShellWithRetry(appContext, detachedCommand);

        if (!sent) {
            p.edit()
                    .putInt(KEY_RECOVERY_PENDING_PID, -1)
                    .putLong(KEY_RECOVERY_PENDING_AT, 0L)
                    .putBoolean(KEY_RECOVERY_PENDING_MANUAL, false)
                    .putLong(KEY_RECOVERY_HOLD_UNTIL, 0L)
                    .commit();
            detachedRecoveryInFlight.set(false);
            Log.w(TAG, "[A11yRecovery] Не удалось отправить команду через ADB (попытка не засчитана)");
            return false;
        }

        // Проверка выполнения: если старый процесс всё ещё жив, force-stop не сработал
        new Thread(() -> {
            try {
                Thread.sleep(RECOVERY_STILL_ALIVE_CHECK_MS);
                SharedPreferences sp = prefs(appContext);
                if (sp.getInt(KEY_RECOVERY_PENDING_PID, -1) == Process.myPid()) {
                    sp.edit()
                            .putInt(KEY_RECOVERY_PENDING_PID, -1)
                            .putLong(KEY_RECOVERY_PENDING_AT, 0L)
                            .putBoolean(KEY_RECOVERY_PENDING_MANUAL, false)
                            .putLong(KEY_RECOVERY_HOLD_UNTIL, 0L)
                            .commit();
                    Log.w(TAG, "[A11yRecovery] Процесс всё ещё жив — force-stop не сработал, попытка не засчитывается");
                    detachedRecoveryInFlight.set(false);
                    if (!isAccessibilityServiceRunning() && isEnabled(appContext) && !isUserDisabled(appContext)) {
                        startRestore(appContext, 1_500L);
                    }
                    return;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                detachedRecoveryInFlight.set(false);
            }
        }, "A11yRecoveryAliveCheck").start();

        return true;
    }

    private static boolean sendDetachedShellWithRetry(Context appContext, String detachedCommand) {
        synchronized (ADB_LOCK) {
            for (int attempt = 0; attempt < 2; attempt++) {
                AdbProtocolClient client = new AdbProtocolClient(appContext, "127.0.0.1", 5555);
                try {
                    if (client.executeShellCommandDetached(detachedCommand)) {
                        return true;
                    }
                } finally {
                    client.shutdown();
                }
                if (attempt == 0) {
                    try {
                        Thread.sleep(600L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
            return false;
        }
    }

    public static synchronized boolean forceRebindAccessibilityComponent(Context context, boolean allowAdb) {
        if (context == null) {
            return false;
        }
        Context appContext = context.getApplicationContext();
        if (isSleepBlocked(appContext)) {
            return false;
        }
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
        if (allowAdb && isEnabled(appContext) && !isSleepBlocked(appContext)) {
            Log.i(TAG, "Перепривязка YouthAccessibilityService через ADB...");
            return grantViaAdb(appContext, true);
        }
        return isAccessibilityServiceRunning();
    }

    /** Запускает поток восстановления с первой проверкой через firstDelayMs */
    private static void startRestore(Context context, long firstDelayMs) {
        if (context == null || !isEnabled(context) || isSleepBlocked(context)) {
            return;
        }
        if (!restoring.compareAndSet(false, true)) {
            Log.d(TAG, "Восстановление разрешений уже выполняется, пропуск");
            return;
        }
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                long holdRemaining = getDetachedRecoveryHoldRemainingMs(appContext);
                long effectiveDelay = Math.max(firstDelayMs, holdRemaining > 0L ? holdRemaining + 1_200L : 0L);
                if (effectiveDelay > 0L) {
                    Thread.sleep(effectiveDelay);
                }
                if (isSleepBlocked(appContext)) {
                    return;
                }
                // При появлении новых прав BYD выполняем полную авторизацию один раз
                if (prefs(appContext).getInt(KEY_PERMISSION_VERSION, 0) < PERMISSION_SET_VERSION) {
                    Log.i(TAG, "Обнаружено обновление набора разрешений, выполняется полная выдача");
                    if (grantViaAdb(appContext)) {
                        prefs(appContext).edit()
                                .putInt(KEY_PERMISSION_VERSION, PERMISSION_SET_VERSION)
                                .apply();
                    }
                }
                for (int round = 1; round <= MAX_ROUNDS; round++) {
                    if (isSleepBlocked(appContext)) {
                        return;
                    }
                    if (isFullyRestored(appContext)) {
                        Log.i(TAG, "✓ Разрешения ADB полностью восстановлены (проверка #" + round + ")");
                        return;
                    }
                    if (isDetachedRecoveryHoldActive(appContext)) {
                        Thread.sleep(ROUND_INTERVAL_MS);
                        continue;
                    }
                    Log.i(TAG, "Попытка восстановления " + round + "/" + MAX_ROUNDS
                            + " (не готово: " + diagnoseMissing(appContext) + ")");
                    repair(appContext);
                    if (!isFullyRestored(appContext)) {
                        Thread.sleep(600);
                    }
                    if (isSleepBlocked(appContext)) {
                        return;
                    }
                    if (isFullyRestored(appContext)) {
                        Log.i(TAG, "✓ Разрешения ADB восстановлены (попытка #" + round + ")");
                        return;
                    }
                    if (round >= 3 && round % 3 == 0 && !isAccessibilityServiceRunning()
                            && !isUserDisabled(appContext) && isEnabled(appContext)
                            && !isSleepBlocked(appContext)) {
                        Log.w(TAG, "[A11yRecovery] Служба не подключилась за " + round + " раундов восстановления, "
                                + "запуск detached force-stop восстановления");
                        if (triggerDetachedForceStopRecovery(appContext, false)) {
                            return;
                        }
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
     * Выполняет раунд восстановления.
     *
     * Важно: даже если настройка и права на месте, но экземпляр службы не запущен,
     * необходимо переподключить службу через allow_listener / перепривязку Accessibility,
     * иначе система не перепривяжет сервис.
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

            // Запись в настройках есть, но служба не запущена -> удаляем и возвращаем для перепривязки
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

    /** Слушатель уведомлений прописан, но не запущен: переподключение для ребинда */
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
     * Регистрирует наблюдатель Settings.Secure для немедленного восстановления при сбросе служб системой.
     * Регистрируется один раз на процесс; после выдачи прав срабатывает автоматически.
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
                if (!isEnabled(appContext)
                        || isDetachedRecoveryHoldActive(appContext)
                        || isSleepBlocked(appContext)) {
                    return;
                }
                // Реагируем только если запись действительно удалена, избегая самосрабатывания после нашей записи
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

    /** Повторная выдача прав и перепривязка служб через локальный ADB (127.0.0.1:5555), синхронно */
    private static boolean grantViaAdb(Context context) {
        return grantViaAdb(context, false);
    }

    private static boolean grantViaAdb(Context context, boolean forceRebindServices) {
        synchronized (ADB_LOCK) {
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
                try {
                    Thread.sleep(150L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return granted[0];
        }
    }
}
