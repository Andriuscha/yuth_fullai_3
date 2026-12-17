package cn.youth996.ui.permission;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityManager;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.youth996.ui.adb.AdbAuthorizationKeeper;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.YouthAccessibilityService;
import cn.youth996.ui.service.FloatingMapService;

public class PermissionManager {
    private static final String TAG = "PermissionManager";
    private static final String PREFS_NAME = "launcher_prefs";
    private static final String KEY_OEM_STATUSBAR_ENABLED = "oem_statusbar_enabled";
    private static final String KEY_ACCESSIBILITY_RESTART_COUNT = "accessibility_restart_count";

    private Context context;
    private Handler handler;
    private AtomicBoolean isInitializing = new AtomicBoolean(false);
    private static PermissionManager instance;

    public interface PermissionCallback {
        void onPermissionGranted(String permission);
        void onPermissionDenied(String permission, String reason);
        void onAccessibilityServiceReady(boolean success);
        void onDesktopRestartComplete();
    }

    public static class AccessibilityHelper {
        public static boolean isServiceRunning(Context context, Class<?> serviceClass) {
            if (YouthAccessibilityService.class.equals(serviceClass)) {
                return YouthAccessibilityService.getInstance() != null;
            }
            if (FloatingMapService.class.equals(serviceClass)) {
                return FloatingMapService.getInstance() != null;
            }
            AccessibilityManager am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (am == null) return false;

            List<AccessibilityServiceInfo> enabledServices = am.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_GENERIC
            );

            String serviceName = serviceClass.getName();

            for (AccessibilityServiceInfo service : enabledServices) {
                if (service.getId() != null && service.getId().contains(serviceName)) {
                    return true;
                }
            }
            return false;
        }

        public static boolean isServiceEnabled(Context context, Class<?> serviceClass) {
            AccessibilityManager am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
            return am != null && am.isEnabled();
        }

        public static boolean isAccessibilityEnabled(Context context, String serviceId) {
            try {
                String enabledServices = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                );

                if (enabledServices == null) return false;

                return enabledServices.contains(serviceId);
            } catch (Exception e) {
                Log.e(TAG, "Ошибка проверки статуса спецвозможностей: " + e.getMessage());
                return false;
            }
        }

        public static void enableAccessibilityService(Context context, Class<?> serviceClass, String packageName) {
            try {
                String serviceId = packageName + "/" + serviceClass.getName();
                if (YouthAccessibilityService.class.equals(serviceClass)) {
                    AdbAuthorizationKeeper.ensureAccessibility(context);
                    Log.d(TAG, "Служба спецвозможностей включена: " + serviceId);
                    return;
                }

                String current = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                );
                String updated = (current == null || current.trim().isEmpty() || "null".equalsIgnoreCase(current.trim()))
                    ? serviceId
                    : (current.contains(serviceId) ? current : current + ":" + serviceId);

                Settings.Secure.putString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    updated
                );

                if (Settings.Secure.getInt(context.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                    Settings.Secure.putInt(
                        context.getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_ENABLED,
                        1
                    );
                }

                Log.d(TAG, "Служба спецвозможностей включена: " + serviceId);
            } catch (Exception e) {
                Log.e(TAG, "Ошибка включения спецвозможностей: " + e.getMessage());
            }
        }

        public static void disableAccessibilityService(Context context, String packageName) {
            try {
                Settings.Secure.putInt(
                    context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0
                );

                Settings.Secure.putString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    ""
                );

                Log.d(TAG, "Служба спецвозможностей отключена");
            } catch (Exception e) {
                Log.e(TAG, "Ошибка отключения спецвозможностей: " + e.getMessage());
            }
        }
    }

    public PermissionManager(Context context) {
        this.context = context.getApplicationContext();
        this.handler = new Handler(Looper.getMainLooper());
        instance = this;
    }

    public static PermissionManager getInstance(Context context) {
        if (instance == null) {
            instance = new PermissionManager(context);
        }
        return instance;
    }

    /**
     * Проверка и запрос разрешения на показ поверх других окон
     * Вызывается при старте приложения
     */
    public void checkOverlayPermissionAtStartup(Activity activity, int requestCode) {
        Log.d(TAG, "[Проверка при запуске] Проверка разрешения наложения окон...");

        if (!Settings.canDrawOverlays(context)) {
            Log.w(TAG, "[Проверка при запуске] Требуется разрешение наложения окон, открываем настройки");
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                intent.setData(Uri.parse("package:" + context.getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivityForResult(intent, requestCode);
                Log.i(TAG, "[Проверка при запуске] Страница настроек наложения открыта");
            } catch (Exception e) {
                Log.e(TAG, "[Проверка при запуске] Не удалось открыть настройки наложения: " + e.getMessage());
            }
        } else {
            Log.i(TAG, "[Проверка при запуске] ✓ Разрешение наложения окон уже выдано");
            onOverlayPermissionGranted();
        }
    }

    /**
     * Обработка результата выдачи разрешения на наложение
     */
    public void onOverlayPermissionResult(int resultCode, int successCode) {
        if (resultCode == successCode) {
            Log.i(TAG, "[Разрешение наложения] Разрешено пользователем");
            onOverlayPermissionGranted();
        } else {
            Log.w(TAG, "[Разрешение наложения] Не разрешено пользователем");
        }
    }

    private void onOverlayPermissionGranted() {
        Log.i(TAG, "[Разрешение наложения] Выдача разрешения завершена");
        // Логика после выдачи разрешения
        // Можно продолжить инициализацию
    }

    public void requestAllPermissions(PermissionCallback callback) {
        new Thread(() -> {
            try {
                Log.d(TAG, "Запрос разрешений, требующих ручного подтверждения...");

                // Запрашиваем только разрешение, требующее ручного подтверждения: поверх других окон
                checkAndRequestOverlayPermission(callback);

            } catch (Exception e) {
                Log.e(TAG, "Ошибка запроса разрешений: " + e.getMessage());
                e.printStackTrace();
            }
        }, "PermissionRequest").start();
    }

    private boolean checkAndRequestWriteSettings(PermissionCallback callback) {
        if (!Settings.System.canWrite(context)) {
            Log.d(TAG, "Требуется WRITE_SETTINGS, переход к настройкам...");

            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (Exception e) {
                Log.w(TAG, "Не удалось открыть настройки WRITE_SETTINGS: " + e.getMessage());
                try {
                    Intent intent = new Intent("android.settings.MANAGE_WRITE_SETTINGS");
                    intent.setData(Uri.parse("package:" + context.getPackageName()));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                } catch (Exception e2) {
                    Log.e(TAG, "Запасной способ также не сработал: " + e2.getMessage());
                }
            }

            if (callback != null) {
                callback.onPermissionDenied("WRITE_SETTINGS", "Требуется разрешение на изменение системных настроек");
            }
            return false;
        }

        if (callback != null) {
            callback.onPermissionGranted("WRITE_SETTINGS");
        }
        return true;
    }

    private boolean checkAndRequestOverlayPermission(PermissionCallback callback) {
        if (!Settings.canDrawOverlays(context)) {
            Log.d(TAG, "Требуется SYSTEM_ALERT_WINDOW, переход к настройкам...");
            openOverlayPermissionSettings();

            if (callback != null) {
                callback.onPermissionDenied("SYSTEM_ALERT_WINDOW", "Требуется разрешение на отображение поверх других окон");
            }
            return false;
        }

        if (callback != null) {
            callback.onPermissionGranted("SYSTEM_ALERT_WINDOW");
        }
        return true;
    }

    private void openOverlayPermissionSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            Log.i(TAG, "Открыта страница разрешений наложения окон");
            Log.i(TAG, "Включите переключатель отображения поверх других приложений");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка открытия настроек разрешений: " + e.getMessage());
            try {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                Log.w(TAG, "Открыты настройки приложений, включите разрешение наложения вручную");
            } catch (Exception e2) {
                Log.e(TAG, "Не удалось открыть настройки приложений: " + e2.getMessage());
            }
        }
    }

    private boolean checkAndRequestAccessibilityPermission(PermissionCallback callback) {
        if (!AccessibilityHelper.isServiceEnabled(context, YouthAccessibilityService.class)) {
            Log.d(TAG, "Требуется служба спецвозможностей, переход к настройкам...");

            try {
                Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (Exception e) {
                Log.e(TAG, "Не удалось открыть настройки спецвозможностей: " + e.getMessage());
            }

            if (callback != null) {
                callback.onPermissionDenied("ACCESSIBILITY_SERVICE", "Требуется включить службу спецвозможностей");
            }
            return false;
        }

        if (callback != null) {
            callback.onPermissionGranted("ACCESSIBILITY_SERVICE");
        }
        return true;
    }

    public void initializeAccessibilityService(PermissionCallback callback) {
        if (AdbAuthorizationKeeper.isSleepBlocked(context)) {
            Log.d(TAG, "Пропуск initializeAccessibilityService: ГУ в режиме сна");
            return;
        }
        new Thread(() -> {
            try {
                if (AdbAuthorizationKeeper.isSleepBlocked(context)) {
                    return;
                }
                String packageName = context.getPackageName();
                String serviceClassName = YouthAccessibilityService.class.getName();
                String serviceId = packageName + "/" + serviceClassName;

                Log.d(TAG, "Инициализация службы спецвозможностей: " + serviceId);

                if (AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                    Log.d(TAG, "Служба спецвозможностей уже запущена");
                    handler.post(() -> {
                        if (callback != null) {
                            callback.onAccessibilityServiceReady(true);
                        }
                    });
                    return;
                }

                enableAccessibilityWithRetry(serviceId, 3, callback);

            } catch (Exception e) {
                Log.e(TAG, "Ошибка инициализации спецвозможностей: " + e.getMessage());
                e.printStackTrace();

                handler.post(() -> {
                    if (callback != null) {
                        callback.onAccessibilityServiceReady(false);
                    }
                });
            }
        }, "AccessibilityInit").start();
    }

    private void enableAccessibilityWithRetry(String serviceId, int maxRetries, PermissionCallback callback) {
        int retryCount = 0;

        while (retryCount < maxRetries) {
            try {
                Log.d(TAG, "Попытка включения спецвозможностей (" + (retryCount + 1) + ")...");

                AdbAuthorizationKeeper.ensureAccessibility(context);
                Thread.sleep(500);

                if (AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                    Log.d(TAG, "Служба спецвозможностей включена");
                    handler.post(() -> {
                        if (callback != null) {
                            callback.onAccessibilityServiceReady(true);
                        }
                    });
                    return;
                }

                retryCount++;

            } catch (Exception e) {
                Log.e(TAG, "Ошибка при включении спецвозможностей: " + e.getMessage());
                retryCount++;
            }
        }

        Log.w(TAG, "Служба не привязана, выполняется безопасная перепривязка компонента...");

        try {
            boolean ok = AdbAuthorizationKeeper.forceRebindAccessibilityComponent(context, true);
            if (ok || AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                Log.d(TAG, "Служба спецвозможностей включена после перепривязки");
                handler.post(() -> {
                    if (callback != null) {
                        callback.onAccessibilityServiceReady(true);
                    }
                });
            } else {
                Log.e(TAG, "Служба спецвозможностей не запущена после перепривязки");
                handler.post(() -> {
                    if (callback != null) {
                        callback.onAccessibilityServiceReady(false);
                    }
                });
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка перепривязки спецвозможностей: " + e.getMessage());
            handler.post(() -> {
                if (callback != null) {
                    callback.onAccessibilityServiceReady(false);
                }
            });
        }
    }

    public void restartDesktop() {
        Log.d(TAG, "Перезапуск рабочего стола...");

        try {
            Intent intent = new Intent(context, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(intent);

            Log.d(TAG, "Рабочий стол перезапущен");

        } catch (Exception e) {
            Log.e(TAG, "Ошибка перезапуска рабочего стола: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public void forceRestartAccessibilityService() {
        if (AdbAuthorizationKeeper.isSleepBlocked(context)) {
            return;
        }
        new Thread(() -> {
            try {
                Log.d(TAG, "Безопасная перепривязка спецвозможностей...");

                for (int round = 0; round < 3; round++) {
                    if (AdbAuthorizationKeeper.isSleepBlocked(context)) {
                        return;
                    }
                    Log.d(TAG, "Попытка перепривязки спецвозможностей (раунд " + (round + 1) + ")...");

                    if (AdbAuthorizationKeeper.forceRebindAccessibilityComponent(context, true)
                            || AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                        Log.d(TAG, "Служба спецвозможностей перезапущена");
                        return;
                    }

                    Log.w(TAG, "Раунд перепривязки " + (round + 1) + " не удался, следующая попытка...");
                    Thread.sleep(1000);
                }

                Log.e(TAG, "Превышено число попыток перепривязки спецвозможностей");

            } catch (Exception e) {
                Log.e(TAG, "Ошибка перепривязки спецвозможностей: " + e.getMessage());
            }
        }, "AccessibilityRestart").start();
    }

    public boolean hasAllRequiredPermissions() {
        return Settings.System.canWrite(context) &&
               Settings.canDrawOverlays(context) &&
               AccessibilityHelper.isServiceEnabled(context, YouthAccessibilityService.class);
    }

    public void monitorAccessibilityService() {
        new Thread(() -> {
            while (true) {
                try {
                    if (!AdbAuthorizationKeeper.isSleepBlocked(context)
                            && !AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                        Log.w(TAG, "Обнаружена остановка спецвозможностей, попытка перезапуска...");

                        String packageName = context.getPackageName();
                        String serviceId = packageName + "/" + YouthAccessibilityService.class.getName();

                        AccessibilityHelper.enableAccessibilityService(context, YouthAccessibilityService.class, packageName);

                        Thread.sleep(1000);

                        if (!AdbAuthorizationKeeper.isSleepBlocked(context)
                                && !AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                            forceRestartAccessibilityService();
                        }
                    }

                    Thread.sleep(5000);

                } catch (Exception e) {
                    Log.e(TAG, "Ошибка мониторинга спецвозможностей: " + e.getMessage());
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }, "AccessibilityMonitor").start();
    }

    public void setupBootCompleted() {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean isOemStatusbarEnabled = prefs.getBoolean(KEY_OEM_STATUSBAR_ENABLED, false);

        int statusBarDisableFlag = isOemStatusbarEnabled ? 0 : 0x00980200;

        try {
            Object statusBarService = context.getSystemService("statusbar");
            if (statusBarService != null) {
                java.lang.reflect.Method disableMethod = statusBarService.getClass().getMethod("disable", int.class);
                disableMethod.invoke(statusBarService, statusBarDisableFlag);

                if (!isOemStatusbarEnabled) {
                    try {
                        java.lang.reflect.Method disable2Method = statusBarService.getClass().getMethod("disable2", int.class);
                        disable2Method.invoke(statusBarService, 5);
                    } catch (Exception e) {
                        Log.d(TAG, "Метод disable2 недоступен, пропуск");
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка настройки статус-бара: " + e.getMessage());
        }

        if (!isOemStatusbarEnabled) {
            try {
                Object statusBarService = context.getSystemService("statusbar");
                if (statusBarService != null) {
                    try {
                        java.lang.reflect.Method collapseMethod = statusBarService.getClass().getMethod("collapsePanels");
                        collapseMethod.invoke(statusBarService);
                    } catch (NoSuchMethodException e) {
                        java.lang.reflect.Method collapseMethod = statusBarService.getClass().getMethod("collapse");
                        collapseMethod.invoke(statusBarService);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Ошибка сворачивания статус-бара: " + e.getMessage());
            }
        }

        if (MainActivity.getInstance() == null) {
            Intent intent = new Intent(context, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        }

        if (!AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
            PermissionManager.getInstance(context).initializeAccessibilityService(null);
        }
    }
}
