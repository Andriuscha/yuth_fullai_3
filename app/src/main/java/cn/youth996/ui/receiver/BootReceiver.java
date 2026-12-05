package cn.youth996.ui.receiver;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;

import cn.youth996.ui.adb.AdbAuthorizationKeeper;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.YouthAccessibilityService;
import cn.youth996.ui.permission.PermissionManager;
import cn.youth996.ui.service.GlobalBarService;
import cn.youth996.ui.service.MediaNotificationListenerService;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";
    private static final String PREFS_NAME = "launcher_prefs";
    private static final String KEY_OEM_STATUSBAR_ENABLED = "oem_statusbar_enabled";
    private static final String KEY_FIRST_BOOT = "first_boot";

    private static final AtomicBoolean isInitializing = new AtomicBoolean(false);

    public static void requestNotificationListenerSetup(Context context) {
        BootReceiver receiver = new BootReceiver();
        receiver.initializeNotificationListenerService(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();

        if ("android.intent.action.BOOT_COMPLETED".equals(action)) {
            Log.d(TAG, "Получен broadcast завершения загрузки");
            handleBootCompleted(context);
        } else if ("android.intent.action.SCREEN_ON".equals(action)) {
            Log.d(TAG, "Получен broadcast включения экрана");
            handleScreenOn(context);
        }
    }

    private void handleBootCompleted(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean isFirstBoot = prefs.getBoolean(KEY_FIRST_BOOT, true);

        if (isFirstBoot) {
            Log.d(TAG, "Первый запуск, выполнение начальной настройки...");
            SharedPreferences.Editor editor = prefs.edit();
            editor.putBoolean(KEY_FIRST_BOOT, false);
            editor.apply();
        }

        setupStatusBar(context);
        launchMainActivity(context);
        // 恢复全局状态栏/导航栏开关
        GlobalBarService.sync(context);

        // 注册授权设置变化监听，并主动恢复 ADB / 通知监听 / 无障碍
        AdbAuthorizationKeeper.startWatch(context);
        AdbAuthorizationKeeper.restoreAfterBoot(context);

        if (!PermissionManager.AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
            Log.d(TAG, "Служба спецвозможностей не запущена, запуск инициализации...");
            initializeAccessibilityService(context);
        } else {
            Log.d(TAG, "Служба спецвозможностей уже работает");
        }

        initializeNotificationListenerService(context);
    }

    private void handleScreenOn(Context context) {
        Log.d(TAG, "Экран включён, проверка статуса спецвозможностей...");

        if (!PermissionManager.AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
            Log.w(TAG, "Служба спецвозможностей не запущена, попытка запуска...");
            initializeAccessibilityService(context);
        }

        if (MainActivity.getInstance() == null) {
            Log.d(TAG, "MainActivity не запущена, выполняется запуск...");
            launchMainActivity(context);
        }

        initializeNotificationListenerService(context);
    }

    private void setupStatusBar(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean isOemStatusbarEnabled = prefs.getBoolean(KEY_OEM_STATUSBAR_ENABLED, false);

        int statusBarDisableFlag = isOemStatusbarEnabled ? 0 : 0x00980200;

        try {
            @SuppressLint("WrongConstant")
            Object statusBarService = context.getSystemService("statusbar");
            if (statusBarService != null) {
                java.lang.reflect.Method disableMethod = statusBarService.getClass().getMethod("disable", int.class);
                disableMethod.invoke(statusBarService, statusBarDisableFlag);
                Log.d(TAG, "Флаг статус-бара установлен");

                if (!isOemStatusbarEnabled) {
                    try {
                        java.lang.reflect.Method disable2Method = statusBarService.getClass().getMethod("disable2", int.class);
                        disable2Method.invoke(statusBarService, 5);
                        Log.d(TAG, "Флаг статус-бара 2 установлен");
                    } catch (NoSuchMethodException e) {
                        Log.d(TAG, "Метод disable2 недоступен, пропуск");
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка настройки статус-бара: " + e.getMessage());
        }

        if (!isOemStatusbarEnabled) {
            try {
                @SuppressLint("WrongConstant")
                Object statusBarService = context.getSystemService("statusbar");
                if (statusBarService != null) {
                    try {
                        java.lang.reflect.Method collapseMethod = statusBarService.getClass().getMethod("collapsePanels");
                        collapseMethod.invoke(statusBarService);
                        Log.d(TAG, "Статус-бар свёрнут");
                    } catch (NoSuchMethodException e) {
                        java.lang.reflect.Method collapseMethod = statusBarService.getClass().getMethod("collapse");
                        collapseMethod.invoke(statusBarService);
                        Log.d(TAG, "Статус-бар свёрнут");
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Ошибка сворачивания статус-бара: " + e.getMessage());
            }
        }
    }

    private void launchMainActivity(Context context) {
        try {
            Intent intent = new Intent(context, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(intent);
            Log.d(TAG, "MainActivity запущена");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка запуска MainActivity: " + e.getMessage());
        }
    }

    private void initializeAccessibilityService(Context context) {
        if (isInitializing.compareAndSet(false, true)) {
            new Thread(() -> {
                try {
                    Log.d(TAG, "Начало инициализации службы спецвозможностей...");

                    String packageName = context.getPackageName();
                    String serviceClassName = YouthAccessibilityService.class.getName();
                    String serviceId = packageName + "/" + serviceClassName;

                    if (PermissionManager.AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                        Log.d(TAG, "Служба спецвозможностей уже запущена");
                        isInitializing.set(false);
                        return;
                    }

                    boolean success = enableAccessibilityService(context, serviceId);

                    if (success) {
                        Log.d(TAG, "Служба спецвозможностей включена");
                    } else {
                        Log.w(TAG, "Не удалось включить спецвозможности, попытка сброса...");
                        resetAccessibilityService(context, serviceId);
                    }

                    Thread.sleep(1000);

                    if (!PermissionManager.AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                        Log.w(TAG, "Служба спецвозможностей не запущена, принудительный перезапуск...");
                        forceRestartAccessibilityService(context);
                    }

                } catch (Exception e) {
                    Log.e(TAG, "Ошибка инициализации службы спецвозможностей: " + e.getMessage());
                    e.printStackTrace();
                } finally {
                    isInitializing.set(false);
                }
            }, "AccessibilityInit").start();
        } else {
            Log.d(TAG, "Служба спецвозможностей уже инициализируется");
        }
    }

    private boolean enableAccessibilityService(Context context, String serviceId) {
        try {
            Log.d(TAG, "Включение службы спецвозможностей: " + serviceId);

            android.provider.Settings.Secure.putString(
                context.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                buildAccessibilityList(context, serviceId)
            );

            android.provider.Settings.Secure.putInt(
                context.getContentResolver(),
                android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
                1
            );

            Thread.sleep(500);

            return PermissionManager.AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class);

        } catch (Exception e) {
            Log.e(TAG, "Ошибка включения спецвозможностей: " + e.getMessage());
            return false;
        }
    }

    /** 在现有无障碍服务列表中追加本服务，避免覆盖其它无障碍服务 */
    private String buildAccessibilityList(Context context, String serviceId) {
        try {
            String current = android.provider.Settings.Secure.getString(
                context.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            );
            if (current == null || current.trim().isEmpty()
                    || "null".equalsIgnoreCase(current.trim())) {
                return serviceId;
            }
            if (current.contains(serviceId)) {
                return current;
            }
            return current + ":" + serviceId;
        } catch (Exception e) {
            return serviceId;
        }
    }

    /** 在现有通知监听列表中追加本服务，避免覆盖其它监听器 */
    private String buildNotificationListenerList(Context context, String listenerService) {
        try {
            String current = android.provider.Settings.Secure.getString(
                context.getContentResolver(),
                "enabled_notification_listeners"
            );
            if (current == null || current.trim().isEmpty()
                    || "null".equalsIgnoreCase(current.trim())) {
                return listenerService;
            }
            if (current.contains(listenerService)) {
                return current;
            }
            return current + ":" + listenerService;
        } catch (Exception e) {
            return listenerService;
        }
    }

    private void resetAccessibilityService(Context context, String serviceId) {
        try {
            Log.d(TAG, "Сброс службы спецвозможностей...");

            for (int round = 0; round < 3; round++) {
                Log.d(TAG, "Попытка сброса #" + (round + 1));

                android.provider.Settings.Secure.putInt(
                    context.getContentResolver(),
                    android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
                    0
                );
                Thread.sleep(300);

                android.provider.Settings.Secure.putString(
                    context.getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    buildAccessibilityList(context, serviceId)
                );
                Thread.sleep(300);

                android.provider.Settings.Secure.putInt(
                    context.getContentResolver(),
                    android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
                    1
                );

                Thread.sleep(500);

                if (PermissionManager.AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                    Log.d(TAG, "Служба спецвозможностей запущена после сброса");
                    return;
                }
            }

            Log.w(TAG, "Не удалось сбросить службу спецвозможностей");

        } catch (Exception e) {
            Log.e(TAG, "Ошибка сброса службы спецвозможностей: " + e.getMessage());
        }
    }

    private void forceRestartAccessibilityService(Context context) {
        try {
            Log.d(TAG, "Принудительный перезапуск службы спецвозможностей...");

            String packageName = context.getPackageName();
            String serviceId = packageName + "/" + YouthAccessibilityService.class.getName();

            for (int attempt = 0; attempt < 6; attempt++) {
                Log.d(TAG, "Попытка принудительного перезапуска " + (attempt + 1) + "/6");

                android.provider.Settings.Secure.putInt(
                    context.getContentResolver(),
                    android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
                    0
                );
                Thread.sleep(500);

                android.provider.Settings.Secure.putString(
                    context.getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    buildAccessibilityList(context, serviceId)
                );
                Thread.sleep(300);

                android.provider.Settings.Secure.putInt(
                    context.getContentResolver(),
                    android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
                    1
                );

                for (int i = 0; i < 8; i++) {
                    Thread.sleep(500);
                    if (PermissionManager.AccessibilityHelper.isServiceRunning(context, YouthAccessibilityService.class)) {
                        Log.d(TAG, "Принудительный перезапуск успешен");
                        return;
                    }
                }

                Log.w(TAG, "Попытка #" + (attempt + 1) + " не удалась");
            }

            Log.e(TAG, "Слишком много неудачных попыток перезапуска спецвозможностей");

            // 已记住 ADB 授权时，交给 AdbAuthorizationKeeper 后台重试，避免反复弹设置页
            if (!AdbAuthorizationKeeper.isEnabled(context)) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    try {
                        Intent intent = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(intent);
                        Log.d(TAG, "Открыты настройки спецвозможностей");
                    } catch (Exception e) {
                        Log.e(TAG, "Не удалось открыть настройки спецвозможностей: " + e.getMessage());
                    }
                }, 2000);
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка принудительного перезапуска: " + e.getMessage());
        }
    }

    private void initializeNotificationListenerService(Context context) {
        new Thread(() -> {
            try {
                Log.i(TAG, "═══════════════════════════════════════════════════════════");
                Log.i(TAG, "[Слушатель уведомлений] Инициализация службы...");
                Log.i(TAG, "═══════════════════════════════════════════════════════════");

                String packageName = context.getPackageName();
                String serviceClassName = "cn.youth996.ui.service.MediaNotificationListenerService";
                String listenerService = packageName + "/" + serviceClassName;

                boolean isEnabled = checkNotificationListenerEnabled(context, listenerService);

                if (!isEnabled && MediaNotificationListenerService.getInstance() != null) {
                    Log.i(TAG, "[Слушатель уведомлений] ✓ MediaNotificationListenerService запущена");
                    isEnabled = true;
                }

                if (isEnabled) {
                    Log.i(TAG, "[Слушатель уведомлений] ✓ Слушатель уведомлений включён");
                    return;
                }

                Log.w(TAG, "[Слушатель уведомлений] Не включён, запуск повторных попыток...");

                boolean success = setupNotificationListenerWithRetry(context, listenerService);

                if (success) {
                    Log.i(TAG, "[Слушатель уведомлений] ✓ Слушатель уведомлений настроен");
                } else {
                    if (MediaNotificationListenerService.getInstance() != null) {
                        Log.i(TAG, "[Слушатель уведомлений] ✓ MediaNotificationListenerService уже запущена");
                    } else {
                        if (AdbAuthorizationKeeper.isEnabled(context)) {
                            Log.w(TAG, "[Слушатель уведомлений] ADB запомнен, передано на фоновое восстановление");
                        } else {
                            Log.w(TAG, "[Слушатель уведомлений] ⚠️ Права ADB заданы, но служба не запущена");
                            Log.w(TAG, "[Слушатель уведомлений] ⚠️ Возможно ограничение системы BYD, требуется ручное разрешение");

                            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                try {
                                    Log.i(TAG, "[Слушатель уведомлений] Открытие настроек доступа к уведомлениям...");
                                    Intent intent = new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    context.startActivity(intent);
                                    Log.i(TAG, "[Слушатель уведомлений] ✓ Включите \"Youth Desktop\" в списке");
                                } catch (Exception e) {
                                    Log.e(TAG, "[Слушатель уведомлений] Не удалось открыть настройки: " + e.getMessage());
                                    Log.e(TAG, "[Слушатель уведомлений] Откройте вручную: Настройки > Приложения > Youth Desktop > Доступ к уведомлениям");
                                }
                            }, 2000);
                        }
                    }
                }

                Log.i(TAG, "═══════════════════════════════════════════════════════════");

            } catch (Exception e) {
                Log.e(TAG, "[Слушатель уведомлений] Ошибка инициализации: " + e.getMessage());
                e.printStackTrace();
            }
        }, "NotificationListenerInit").start();
    }

    private boolean checkNotificationListenerEnabled(Context context, String listenerService) {
        try {
            Log.d(TAG, "[Слушатель уведомлений] Проверка статуса через экземпляр службы...");

            if (MediaNotificationListenerService.getInstance() != null) {
                Log.i(TAG, "[Слушатель уведомлений] ✓ MediaNotificationListenerService запущена");
                return true;
            }

            Log.w(TAG, "[Слушатель уведомлений] ✗ MediaNotificationListenerService не запущена");
            Log.w(TAG, "[Слушатель уведомлений] Примечание: права ADB заданы, но служба не стартовала");
            return false;

        } catch (Exception e) {
            Log.e(TAG, "[Слушатель уведомлений] Ошибка проверки: " + e.getMessage());
            return false;
        }
    }

    private boolean setupNotificationListenerWithRetry(Context context, String listenerService) {
        try {
            Log.d(TAG, "[Слушатель уведомлений] Запуск цикла повторных попыток...");

            for (int round = 0; round < 3; round++) {
                Log.d(TAG, "═══════════════════════════════════════════════════════════");
                Log.d(TAG, "[Слушатель уведомлений] Попытка #" + (round + 1));

                boolean success = false;

                switch (round) {
                    case 0:
                        success = setupNotificationListenerRound1(context, listenerService);
                        break;
                    case 1:
                        success = setupNotificationListenerRound2(context, listenerService);
                        break;
                    case 2:
                        success = setupNotificationListenerRound3(context, listenerService);
                        break;
                }

                if (success) {
                    Log.i(TAG, "[Слушатель уведомлений] ✓ Попытка #" + (round + 1) + " успешна");
                    return true;
                }

                Log.w(TAG, "[Слушатель уведомлений] Попытка #" + (round + 1) + " не удалась, следующая...");
            }

            return false;

        } catch (Exception e) {
            Log.e(TAG, "[Слушатель уведомлений] Ошибка цикла повторных попыток: " + e.getMessage());
            return false;
        }
    }

    private boolean setupNotificationListenerRound1(Context context, String listenerService) {
        try {
            Log.d(TAG, "[Слушатель-Раунд 1] cmd notification allow_listener + settings");
            
            // 方法1：使用 cmd notification allow_listener（比亚迪车机关键命令）
            try {
                Process process = Runtime.getRuntime().exec("cmd notification allow_listener " + listenerService);
                process.waitFor();
                Log.d(TAG, "[Слушатель-Раунд 1] cmd notification allow_listener выполнен");
            } catch (Exception e) {
                Log.w(TAG, "[Слушатель-Раунд 1] Ошибка cmd notification: " + e.getMessage());
            }
            
            // 方法2：设置 enabled_notification_listeners
            String currentListeners = android.provider.Settings.Secure.getString(
                context.getContentResolver(), 
                "enabled_notification_listeners"
            );
            
            String newListeners;
            if (currentListeners == null || currentListeners.isEmpty()) {
                newListeners = listenerService;
            } else if (currentListeners.contains(listenerService)) {
                newListeners = currentListeners;
            } else {
                newListeners = currentListeners + ":" + listenerService;
            }
            
            android.provider.Settings.Secure.putString(
                context.getContentResolver(),
                "enabled_notification_listeners",
                newListeners
            );
            
            Log.d(TAG, "[Слушатель-Раунд 1] enabled_notification_listeners = " + newListeners);

            Thread.sleep(500);

            for (int i = 0; i < 6; i++) {
                Thread.sleep(500);
                if (checkNotificationListenerEnabled(context, listenerService)) {
                    return true;
                }
            }

            return false;

        } catch (Exception e) {
            Log.e(TAG, "[Слушатель-Раунд 1] Ошибка: " + e.getMessage());
            return false;
        }
    }

    private boolean setupNotificationListenerRound2(Context context, String listenerService) {
        try {
            Log.d(TAG, "[Слушатель-Раунд 2] Перезапись списка слушателей");

            android.provider.Settings.Secure.putString(
                context.getContentResolver(),
                "enabled_notification_listeners",
                buildNotificationListenerList(context, listenerService)
            );
            Thread.sleep(300);

            for (int i = 0; i < 8; i++) {
                Thread.sleep(500);
                if (checkNotificationListenerEnabled(context, listenerService)) {
                    return true;
                }
            }

            return false;

        } catch (Exception e) {
            Log.e(TAG, "[Слушатель-Раунд 2] Ошибка: " + e.getMessage());
            return false;
        }
    }

    private boolean setupNotificationListenerRound3(Context context, String listenerService) {
        try {
            Log.d(TAG, "[Слушатель-Раунд 3] Принудительная переустановка слушателя");

            try {
                Runtime.getRuntime().exec("cmd notification disallow_listener " + listenerService);
                Log.d(TAG, "[Слушатель-Раунд 3] Слушатель отключён");
                Thread.sleep(300);
            } catch (Exception e) {
                Log.w(TAG, "[Слушатель-Раунд 3] Ошибка disallow_listener: " + e.getMessage());
            }

            android.provider.Settings.Secure.putString(
                context.getContentResolver(),
                "enabled_notification_listeners",
                buildNotificationListenerList(context, listenerService)
            );
            Thread.sleep(200);

            try {
                Runtime.getRuntime().exec("cmd notification allow_listener " + listenerService);
                Log.d(TAG, "[Слушатель-Раунд 3] Слушатель включён");
            } catch (Exception e) {
                Log.w(TAG, "[Слушатель-Раунд 3] Ошибка allow_listener: " + e.getMessage());
            }

            for (int i = 0; i < 8; i++) {
                Thread.sleep(500);
                if (checkNotificationListenerEnabled(context, listenerService)) {
                    Log.d(TAG, "[Слушатель-Раунд 3] ✓ Слушатель включён");

                    Log.d(TAG, "[Слушатель-Раунд 3] Перезапуск приложения для активации службы...");
                    String packageName = context.getPackageName();

                    Runtime.getRuntime().exec("am force-stop " + packageName);
                    Thread.sleep(1000);

                    Intent intent = new Intent(context, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                    Log.d(TAG, "[Слушатель-Раунд 3] ✓ MainActivity перезапущена");

                    return true;
                }
            }

            return false;

        } catch (Exception e) {
            Log.e(TAG, "[Слушатель-Раунд 3] Ошибка: " + e.getMessage());
            return false;
        }
    }
}
