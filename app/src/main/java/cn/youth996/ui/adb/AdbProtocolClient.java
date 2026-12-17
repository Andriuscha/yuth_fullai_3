package cn.youth996.ui.adb;

import android.content.Context;
import android.content.Intent;
import android.util.Base64;
import android.util.Log;
import com.tananaev.adblib.AdbBase64;
import com.tananaev.adblib.AdbConnection;
import com.tananaev.adblib.AdbCrypto;
import com.tananaev.adblib.AdbStream;
import java.io.File;
import java.io.IOException;
import java.net.Socket;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class AdbProtocolClient {
    private static final String TAG = "AdbProtocolClient";
    private static final String KEY_PRIVATE = "adb_private_key";
    private static final String KEY_PUBLIC = "adb_public_key";

    private Context context;
    private String deviceIp;
    private int devicePort;
    private AdbConnection adbConnection;
    private AtomicBoolean isConnected = new AtomicBoolean(false);
    private ExecutorService executor;

    public interface AdbCallback {
        void onConnectionSuccess();
        void onConnectionFailed(String error);
        void onCommandExecuted(boolean success, String output);
        void onPermissionGranted();
    }

    public AdbProtocolClient(Context context, String ip, int port) {
        this.context = context;
        this.deviceIp = ip;
        this.devicePort = port;
        this.executor = Executors.newSingleThreadExecutor();
    }

    private File getKeyFile(String keyName) {
        return new File(context.getFilesDir(), keyName);
    }

    private AdbCrypto loadOrCreateAdbCrypto() throws IOException, NoSuchAlgorithmException {
        File privateKeyFile = getKeyFile(KEY_PRIVATE);
        File publicKeyFile = getKeyFile(KEY_PUBLIC);

        if (privateKeyFile.exists() && publicKeyFile.exists()) {
            try {
                Log.d(TAG, "Попытка загрузки существующих ключей ADB");
                AdbCrypto crypto = AdbCrypto.loadAdbKeyPair(
                    new AdbBase64() {
                        @Override
                        public String encodeToString(byte[] data) {
                            return Base64.encodeToString(data, Base64.NO_WRAP);
                        }
                    },
                    privateKeyFile,
                    publicKeyFile
                );
                Log.d(TAG, "Ключи ADB загружены");
                return crypto;
            } catch (Exception e) {
                Log.w(TAG, "Ошибка загрузки ключей: " + e.getMessage());
                Log.w(TAG, "Удаление старых файлов ключей и перегенерация");
                privateKeyFile.delete();
                publicKeyFile.delete();
            }
        }

        Log.d(TAG, "Генерация новой пары ключей ADB");
        AdbCrypto crypto = AdbCrypto.generateAdbKeyPair(new AdbBase64() {
            @Override
            public String encodeToString(byte[] data) {
                return Base64.encodeToString(data, Base64.NO_WRAP);
            }
        });

        try {
            crypto.saveAdbKeyPair(privateKeyFile, publicKeyFile);
            Log.d(TAG, "Приватный ключ сохранён в: " + privateKeyFile.getAbsolutePath());
            Log.d(TAG, "Публичный ключ сохранён в: " + publicKeyFile.getAbsolutePath());
        } catch (Exception e) {
            Log.e(TAG, "Ошибка сохранения ключей: " + e.getMessage());
            throw new IOException("Не удалось сохранить ключи ADB", e);
        }

        return crypto;
    }

    public void connectAndGrantPermission(String packageName, AdbCallback callback) {
        connectAndGrantPermission(packageName, false, callback);
    }

    public void connectAndGrantPermission(String packageName, boolean forceRebindServices, AdbCallback callback) {
        executor.execute(() -> {
            try {
                Log.d(TAG, "Подключение к службе ADB: " + deviceIp + ":" + devicePort);

                Socket socket = new Socket(deviceIp, devicePort);
                socket.setSoTimeout(10000);

                Log.d(TAG, "Соединение Socket установлено");

                AdbCrypto crypto = loadOrCreateAdbCrypto();

                adbConnection = AdbConnection.create(socket, crypto);
                adbConnection.connect();
                isConnected.set(true);
                Log.d(TAG, "ADB подключён");

                callback.onConnectionSuccess();

                grantPermission(packageName, forceRebindServices, new AdbCallback() {
                    @Override
                    public void onConnectionSuccess() {}

                    @Override
                    public void onConnectionFailed(String error) {
                        callback.onConnectionFailed(error);
                    }

                    @Override
                    public void onCommandExecuted(boolean success, String output) {
                        callback.onCommandExecuted(success, output);
                    }
                    
                    @Override
                    public void onPermissionGranted() {
                        callback.onPermissionGranted();
                    }
                });

            } catch (IOException e) {
                Log.e(TAG, "Ошибка подключения: " + e.getMessage());
                callback.onConnectionFailed("Ошибка подключения: " + e.getMessage() + "\n\nУбедитесь, что порт ADB открыт");
                closeConnection();
            } catch (Exception e) {
                Log.e(TAG, "Неизвестная ошибка: " + e.getMessage());
                callback.onConnectionFailed("Неизвестная ошибка: " + e.getMessage());
                closeConnection();
            }
        });
    }

    /**
     * Подключается к ADB и последовательно выполняет список shell-команд
     */
    public void executeShellCommands(String[] commands, AdbCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder();
            try {
                Socket socket = new Socket(deviceIp, devicePort);
                socket.setSoTimeout(10000);
                AdbCrypto crypto = loadOrCreateAdbCrypto();
                adbConnection = AdbConnection.create(socket, crypto);
                adbConnection.connect();
                isConnected.set(true);
                callback.onConnectionSuccess();

                for (String command : commands) {
                    executeCommandAndReport(command, command, output);
                }
                callback.onCommandExecuted(true, output.toString());
            } catch (IOException e) {
                callback.onConnectionFailed("Ошибка подключения: " + e.getMessage()
                        + "\n\nУбедитесь, что отладка по ADB включена (" + deviceIp + ":" + devicePort + ")");
            } catch (Exception e) {
                callback.onConnectionFailed("Неизвестная ошибка: " + e.getMessage());
            } finally {
                closeConnection();
            }
        });
    }

    /**
     * Синхронно отправляет команду на локальный ADB и не ждёт завершения фоновых подпроцессов
     * (используется для отвязанного перезапуска через setsid/nohup до am force-stop).
     */
    public boolean executeShellCommandDetached(String command) {
        try {
            Socket socket = new Socket(deviceIp, devicePort);
            socket.setSoTimeout(8000);
            AdbCrypto crypto = loadOrCreateAdbCrypto();
            adbConnection = AdbConnection.create(socket, crypto);
            adbConnection.connect();
            isConnected.set(true);

            AdbStream stream = adbConnection.open("shell:" + command);
            boolean expectMarker = command != null && command.contains("__DETACHED_OK__");
            long deadline = System.currentTimeMillis() + (expectMarker ? 4500L : 1200L);
            StringBuilder out = new StringBuilder();
            boolean markerSeen = false;

            while (System.currentTimeMillis() < deadline) {
                try {
                    byte[] data = stream.read();
                    if (data == null) {
                        Thread.sleep(60L);
                        continue;
                    }
                    if (data.length > 0) {
                        out.append(new String(data));
                        if (expectMarker && out.toString().contains("__DETACHED_OK__")) {
                            markerSeen = true;
                            break;
                        }
                    }
                } catch (IOException e) {
                    if (e.getMessage() != null
                            && (e.getMessage().contains("closed") || e.getMessage().contains("EOF"))) {
                        break;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }

            try {
                stream.close();
            } catch (IOException ignored) {
            }

            if (expectMarker && !markerSeen) {
                Log.w(TAG, "Отвязанная ADB-команда не подтверждена (__DETACHED_OK__ отсутствует), out="
                        + out.toString().trim());
                return false;
            }
            Log.d(TAG, "Отвязанная ADB-команда подтверждена: " + out.toString().trim());
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка отвязанной ADB-команды: " + e.getMessage());
            return false;
        } finally {
            closeConnection();
        }
    }

    /**
     * Отзывает спецправа, выданные через ADB
     */
    public void revokePermissions(String packageName, AdbCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder("=== Отзыв разрешений ===\n\n");
            try {
                Socket socket = new Socket(deviceIp, devicePort);
                socket.setSoTimeout(10000);
                AdbCrypto crypto = loadOrCreateAdbCrypto();
                adbConnection = AdbConnection.create(socket, crypto);
                adbConnection.connect();
                isConnected.set(true);
                callback.onConnectionSuccess();

                String listenerComponent = packageName + "/" + packageName
                        + ".service.MediaNotificationListenerService";
                executeCommandAndReport("cmd notification disallow_listener " + listenerComponent,
                        "Отзыв слушателя уведомлений", output);

                String listeners = executeCommandWithResult(
                        "settings get secure enabled_notification_listeners");
                executeCommandAndReport("settings put secure enabled_notification_listeners '"
                        + removeComponent(listeners, packageName) + "'", "Очистка списка слушателей", output);

                String services = executeCommandWithResult(
                        "settings get secure enabled_accessibility_services");
                executeCommandAndReport("settings put secure enabled_accessibility_services '"
                        + removeComponent(services, packageName) + "'", "Очистка списка спецвозможностей", output);

                executeCommandAndReport("appops set " + packageName + " SYSTEM_ALERT_WINDOW default",
                        "Отзыв наложения окон", output);
                executeCommandAndReport("appops set " + packageName + " GET_USAGE_STATS default",
                        "Отзыв статистики использования", output);
                executeCommandAndReport("appops set " + packageName + " WRITE_SETTINGS default",
                        "Отзыв изменения настроек", output);
                executeCommandAndReport("pm revoke " + packageName
                        + " android.permission.WRITE_SECURE_SETTINGS", "Отзыв защищённых настроек", output);

                callback.onCommandExecuted(true, output.toString());
            } catch (IOException e) {
                callback.onConnectionFailed("Ошибка подключения: " + e.getMessage()
                        + "\n\nУбедитесь, что отладка по ADB включена (" + deviceIp + ":" + devicePort + ")");
            } catch (Exception e) {
                callback.onConnectionFailed("Неизвестная ошибка: " + e.getMessage());
            } finally {
                closeConnection();
            }
        });
    }

    /**
     * Удаляет компоненты указанного пакета из списка вида "a/b:c/d"
     */
    private static String removeComponent(String rawList, String packageName) {
        if (rawList == null) return "";
        String list = rawList.trim();
        if (list.isEmpty() || "null".equalsIgnoreCase(list)) return "";

        StringBuilder builder = new StringBuilder();
        for (String item : list.split(":")) {
            if (item.isEmpty() || item.startsWith(packageName + "/")) continue;
            if (builder.length() > 0) builder.append(':');
            builder.append(item);
        }
        return builder.toString();
    }

    /**
     * Полная настройка в один клик: выдача прав + перезапуск рабочего стола с повторами
     */
    public void setupComplete(String packageName, boolean restartDesktop, AdbCallback callback) {
        connectAndGrantPermission(packageName, new AdbCallback() {
            @Override
            public void onConnectionSuccess() {}

            @Override
            public void onConnectionFailed(String error) {
                callback.onConnectionFailed(error);
            }

            @Override
            public void onCommandExecuted(boolean success, String output) {
                if (success && restartDesktop) {
                    callback.onCommandExecuted(true, output + "\n\nПерезапуск рабочего стола...");
                    restartDesktopWithRetry(packageName, callback);
                } else {
                    callback.onCommandExecuted(success, output);
                }
            }
            
            @Override
            public void onPermissionGranted() {
                callback.onPermissionGranted();
            }
        });
    }

    /**
     * Перезапуск рабочего стола (с несколькими попытками)
     */
    private void restartDesktopWithRetry(String packageName, AdbCallback callback) {
        executor.execute(() -> {
            try {
                Log.i(TAG, "═══════════════════════════════════════════════════");
                Log.i(TAG, "[Перезапуск рабочего стола] Запуск...");
                Log.i(TAG, "═══════════════════════════════════════════════════");

                String serviceId = packageName + "/" + packageName + ".core.YouthAccessibilityService";
                String shortId = packageName + "/.core.YouthAccessibilityService";

                // Раунд 1: прямой перезапуск (сохраняя сторонние Accessibility-сервисы вроде BYDMate)
                Log.d(TAG, "[Перезапуск рабочего стола] Раунд 1: прямой перезапуск...");
                String existingAcc = executeCommandWithResult("settings get secure enabled_accessibility_services");
                String mergedAcc;
                if (existingAcc == null || existingAcc.trim().isEmpty() || "null".equalsIgnoreCase(existingAcc.trim())) {
                    mergedAcc = serviceId;
                } else if (existingAcc.contains(serviceId) || existingAcc.contains(shortId)) {
                    mergedAcc = existingAcc.trim();
                } else {
                    mergedAcc = existingAcc.trim() + ":" + serviceId;
                }
                executeCommand("settings put secure enabled_accessibility_services '" + mergedAcc + "'");
                Thread.sleep(300);
                String accFlag = executeCommandWithResult("settings get secure accessibility_enabled");
                if (!"1".equals(accFlag == null ? "" : accFlag.trim())) {
                    executeCommand("settings put secure accessibility_enabled 1");
                }

                // Ожидание
                for (int i = 0; i < 6; i++) {
                    Thread.sleep(500);
                    Log.d(TAG, "[Перезапуск рабочего стола] Ожидание " + i + "/6...");
                }

                Log.d(TAG, "[Перезапуск рабочего стола] Раунд 1 завершён");

                callback.onCommandExecuted(true, "Рабочий стол перезапущен");

            } catch (Exception e) {
                Log.e(TAG, "[Перезапуск рабочего стола] Исключение при перезапуске: " + e.getMessage());
                e.printStackTrace();
                callback.onCommandExecuted(false, "Ошибка перезапуска рабочего стола: " + e.getMessage());
            }
        });
    }

    private void executeCommand(String command) {
        try {
            if (adbConnection != null) {
                AdbStream stream = adbConnection.open("shell:" + command);
                Thread.sleep(200);
                try {
                    stream.close();
                } catch (IOException e) {
                }
                Log.d(TAG, "[Перезапуск рабочего стола] Выполнено: " + command);
            }
        } catch (Exception e) {
            Log.e(TAG, "[Перезапуск рабочего стола] Ошибка команды: " + command + " - " + e.getMessage());
        }
    }
    
    /**
     * Выполняет команду и возвращает результат (синхронно)
     */
    private String executeCommandWithResult(String command) {
        try {
            if (adbConnection != null) {
                AdbStream stream = adbConnection.open("shell:" + command);
                Thread.sleep(200);
                
                StringBuilder resultBuilder = new StringBuilder();
                long startTime = System.currentTimeMillis();
                long timeout = 5000;
                
                while (System.currentTimeMillis() - startTime < timeout) {
                    try {
                        byte[] data = stream.read();
                        if (data == null) {
                            Thread.sleep(100);
                            continue;
                        }
                        if (data.length > 0) {
                            resultBuilder.append(new String(data));
                        }
                        if (resultBuilder.length() > 0 && 
                            (resultBuilder.toString().contains("\n") || 
                             resultBuilder.toString().contains("\r"))) {
                            break;
                        }
                    } catch (IOException e) {
                        if (e.getMessage() != null && 
                            (e.getMessage().contains("closed") || 
                             e.getMessage().contains("EOF"))) {
                            break;
                        }
                    }
                }
                
                try {
                    stream.close();
                } catch (IOException e) {
                }
                
                String result = resultBuilder.toString().trim();
                Log.d(TAG, "[Результат команды] " + command + " = " + result);
                return result;
            }
        } catch (Exception e) {
            Log.e(TAG, "[Выполнение команды] " + command + " ошибка: " + e.getMessage());
        }
        return "";
    }

    private void grantPermission(String packageName, boolean forceRebindServices, AdbCallback callback) {
        StringBuilder output = new StringBuilder();
        output.append("=== Результат выдачи разрешений ===\n\n");

        try {
            // Разрешение на изменение системных настроек
            output.append("[Системные разрешения]\n");
            // WRITE_SETTINGS — appop-право, pm grant не работает, выдаём через appops
            executeCommandAndReport(
                "appops set " + packageName + " WRITE_SETTINGS allow",
                "WRITE_SETTINGS",
                output
            );

            executeCommandAndReport(
                "pm grant " + packageName + " android.permission.WRITE_SECURE_SETTINGS",
                "WRITE_SECURE_SETTINGS",
                output
            );

            // Разрешение на отображение поверх других окон
            output.append("\n[Наложение окон и статистика]\n");
            executeCommandAndReport(
                "appops set " + packageName + " SYSTEM_ALERT_WINDOW allow",
                "SYSTEM_ALERT_WINDOW",
                output
            );

            executeCommandAndReport(
                "appops set " + packageName + " GET_USAGE_STATS allow",
                "GET_USAGE_STATS",
                output
            );

            // Runtime-разрешения (только те, что выдаются через pm grant; без normal/signature)
            output.append("\n[Разрешения времени выполнения]\n");
            String[] permissions = {
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.READ_PHONE_STATE",
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
                "android.permission.READ_LOGS",
                "android.permission.BYDAUTO_SETTING_COMMON",
                "android.permission.BYDAUTO_TYRE_COMMON",
                "android.permission.BYDAUTO_DOOR_LOCK_COMMON",
                "android.permission.BYDAUTO_INSTRUMENT_COMMON"
            };

            for (String permission : permissions) {
                String permName = permission.substring(permission.lastIndexOf('.') + 1);
                executeCommandAndReport("pm grant " + packageName + " " + permission, permName, output);
            }

            // Настройка Accessibility (сохраняем сторонние сервисы BYD/BYDMate, не выключая глобальный accessibility_enabled)
            String accessibilityServiceId = packageName + "/" + packageName + ".core.YouthAccessibilityService";
            output.append("\n[Спецвозможности]\n");
            output.append("[Спецвозможности] Целевая служба: " + accessibilityServiceId + "\n");

            String existingServicesRaw = executeCommandWithResult(
                "settings get secure enabled_accessibility_services"
            );
            StringBuilder preservedBuilder = new StringBuilder();
            boolean alreadyInList = false;
            if (existingServicesRaw != null && !existingServicesRaw.isEmpty() && !"null".equalsIgnoreCase(existingServicesRaw.trim())) {
                output.append("[Спецвозможности] Текущий список: " + existingServicesRaw + "\n");
                for (String item : existingServicesRaw.trim().split(":")) {
                    String trimmed = item.trim();
                    if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
                        continue;
                    }
                    if (trimmed.equals(accessibilityServiceId)
                            || trimmed.equals(packageName + "/.core.YouthAccessibilityService")) {
                        alreadyInList = true;
                        continue;
                    }
                    if (preservedBuilder.length() > 0) {
                        preservedBuilder.append(':');
                    }
                    preservedBuilder.append(trimmed);
                }
            }
            String preservedOthers = preservedBuilder.toString();
            String listWithSelf = preservedOthers.isEmpty()
                    ? accessibilityServiceId
                    : (preservedOthers + ":" + accessibilityServiceId);

            if (!alreadyInList) {
                executeCommandAndReport(
                    "settings put secure enabled_accessibility_services '" + listWithSelf + "'",
                    "Добавление службы в список",
                    output
                );
            } else if (forceRebindServices || cn.youth996.ui.core.YouthAccessibilityService.getInstance() == null) {
                // Переподключаем только собственный компонент во избежание влияния на BYDMate и другие сервисы
                executeCommandAndReport(
                    "settings put secure enabled_accessibility_services '" + (preservedOthers.isEmpty() ? "" : preservedOthers) + "'",
                    "Сброс привязки собственной службы",
                    output
                );
                try {
                    Thread.sleep(350);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                executeCommandAndReport(
                    "settings put secure enabled_accessibility_services '" + listWithSelf + "'",
                    "Повторная привязка службы",
                    output
                );
            } else {
                output.append("[Спецвозможности] Служба уже активна и в списке\n");
            }

            String currentAccEnabled = executeCommandWithResult("settings get secure accessibility_enabled");
            if (!"1".equals(currentAccEnabled == null ? "" : currentAccEnabled.trim())) {
                executeCommandAndReport(
                    "settings put secure accessibility_enabled 1",
                    "Включение спецвозможностей",
                    output
                );
            } else {
                output.append("✓ Спецвозможности уже включены (глобальный флаг не сбрасывался)\n");
            }

            // Слушатель уведомлений
            output.append("\n[Слушатель уведомлений]\n");

            if (android.os.Build.VERSION.SDK_INT >= 33) {
                executeCommandAndReport(
                    "appops set " + packageName + " POST_NOTIFICATION allow",
                    "Разрешение на уведомления",
                    output
                );
            }

            String listenerService = packageName + "/" + packageName + ".service.MediaNotificationListenerService";
            output.append("[Слушатель уведомлений] Целевая служба: " + listenerService + "\n");

            executeCommandAndReport(
                "cmd notification allow_listener " + listenerService,
                "Разрешение слушателя уведомлений",
                output
            );

            String existingListeners = executeCommandWithResult(
                "settings get secure enabled_notification_listeners"
            );
            if (existingListeners != null && !existingListeners.isEmpty() && !"null".equalsIgnoreCase(existingListeners.trim())) {
                if (existingListeners.contains(listenerService)) {
                    output.append("[Слушатель уведомлений] Служба уже в списке\n");
                } else {
                    String newList = existingListeners.trim() + ":" + listenerService;
                    executeCommandAndReport(
                        "settings put secure enabled_notification_listeners '" + newList + "'",
                        "Добавление слушателя в список",
                        output
                    );
                }
            } else {
                executeCommandAndReport(
                    "settings put secure enabled_notification_listeners '" + listenerService + "'",
                    "Установка списка слушателей",
                    output
                );
            }

            // Если служба в списке, но не привязана — переподключаем через disallow_listener + allow_listener
            if (cn.youth996.ui.service.MediaNotificationListenerService.getInstance() == null) {
                executeCommandAndReport(
                    "cmd notification disallow_listener " + listenerService,
                    "Перепривязка слушателя (снятие)",
                    output
                );
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                executeCommandAndReport(
                    "cmd notification allow_listener " + listenerService,
                    "Повторное включение слушателя",
                    output
                );
            }

            // Разрешения AppOps (без позиций, отсутствующих в Android 10)
            output.append("\n[Операции приложений (AppOps)]\n");
            String[] appOps = {
                "REQUEST_INSTALL_PACKAGES",
                "RECORD_AUDIO"
            };

            for (String appOp : appOps) {
                executeCommandAndReport(
                    "appops set " + packageName + " " + appOp + " allow",
                    appOp,
                    output
                );
            }

            // Проверка настройки enabled_notification_listeners
            output.append("\n[Проверка] Проверка настроек слушателя уведомлений...\n");
            executeCommandAndReport(
                "settings get secure enabled_notification_listeners",
                "Текущий список слушателей",
                output
            );

            output.append("\n\n=== Выдача разрешений завершена ===");
            callback.onCommandExecuted(true, output.toString());
            callback.onPermissionGranted();
            Log.i(TAG, "[ADB] Все разрешения выданы");

        } catch (Exception e) {
            Log.e(TAG, "Ошибка при выдаче разрешений: " + e.getMessage());
            output.append("\nОшибка: ").append(e.getMessage());
            callback.onCommandExecuted(false, output.toString());
        } finally {
            closeConnection();
        }
    }

    private String readStreamContent(AdbStream stream) {
        StringBuilder content = new StringBuilder();
        try {
            byte[] data;
            long startTime = System.currentTimeMillis();
            long timeout = 5000;

            while ((data = stream.read()) != null) {
                if (data.length > 0) {
                    content.append(new String(data));
                }

                if (System.currentTimeMillis() - startTime > timeout) {
                    Log.w(TAG, "Таймаут чтения потока");
                    break;
                }
            }
        } catch (IOException | InterruptedException e) {
            Log.d(TAG, "Исключение при чтении потока (возможно штатно): " + e.getMessage());
        }
        return content.toString();
    }

    private void executeCommandAndReport(String command, String permissionName, StringBuilder output) {
        AdbStream stream = null;
        try {
            stream = adbConnection.open("shell:" + command);

            long startTime = System.currentTimeMillis();
            long timeout = 8000;
            StringBuilder resultBuilder = new StringBuilder();

            while (System.currentTimeMillis() - startTime < timeout) {
                try {
                    byte[] data = stream.read();

                    if (data == null) {
                        try {
                            Thread.sleep(100);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        continue;
                    }

                    if (data.length > 0) {
                        resultBuilder.append(new String(data));
                    }

                    if (resultBuilder.length() > 0 &&
                        (resultBuilder.toString().contains("\n") ||
                         resultBuilder.toString().contains("\r"))) {
                        break;
                    }

                } catch (IOException e) {
                    if (e.getMessage() != null &&
                        (e.getMessage().contains("closed") ||
                         e.getMessage().contains("EOF"))) {
                        break;
                    }
                }
            }

            String result = resultBuilder.toString().trim();

            try {
                stream.close();
            } catch (IOException e) {
            }

            if (result.isEmpty() || result.contains("granted") ||
                result.contains("allowed") || result.contains("Success")) {
                output.append("✓ ").append(permissionName).append("\n");
                Log.d(TAG, permissionName + " выдано");
            } else if (result.contains("Operation not allowed") ||
                       result.contains("Not allowed")) {
                output.append("⚠ ").append(permissionName)
                      .append(" (требуется системная подпись)\n");
                Log.w(TAG, permissionName + " требует системную подпись");
            } else if (result.contains("requires")) {
                output.append("⚠ ").append(permissionName)
                      .append(" (разрешение времени выполнения)\n");
                Log.w(TAG, permissionName + " требует разрешения времени выполнения");
            } else if (result.contains("Exception") || result.contains("Error")) {
                output.append("⚠ ").append(permissionName)
                      .append(": ").append(result).append("\n");
                Log.w(TAG, permissionName + ": " + result);
            } else {
                output.append("✓ ").append(permissionName)
                      .append(" [").append(result).append("]\n");
                Log.d(TAG, permissionName + ": " + result);
            }

        } catch (Exception e) {
            output.append("✗ ").append(permissionName)
                  .append(" ошибка: ").append(e.getMessage()).append("\n");
            Log.e(TAG, permissionName + " ошибка: " + e.getMessage());

            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException e2) {
                }
            }
        }
    }

    public void disconnect() {
        closeConnection();
    }

    private void closeConnection() {
        try {
            if (adbConnection != null) {
                adbConnection.close();
                adbConnection = null;
            }
            isConnected.set(false);
            Log.d(TAG, "Соединение закрыто");
        } catch (IOException e) {
            Log.e(TAG, "Ошибка закрытия соединения: " + e.getMessage());
        }
    }

    public boolean isConnected() {
        return isConnected.get();
    }

    public String getDeviceAddress() {
        return deviceIp + ":" + devicePort;
    }

    public void shutdown() {
        closeConnection();
        if (executor != null && !executor.isShutdown()) {
            executor.shutdown();
        }
    }

    /**
     * Проверка выдачи прав
     */
    public void verifyPermissions(String packageName, AdbCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder();
            output.append("=== Проверка разрешений ===\n\n");

            try {
                executeCommandAndReport(
                    "dumpsys package " + packageName + " | grep permission",
                    "Список разрешений",
                    output
                );

                output.append("\n=== Проверка завершена ===");
                callback.onCommandExecuted(true, output.toString());

            } catch (Exception e) {
                Log.e(TAG, "Ошибка проверки разрешений: " + e.getMessage());
                output.append("\nОшибка: ").append(e.getMessage());
                callback.onCommandExecuted(false, output.toString());
            } finally {
                closeConnection();
            }
        });
    }

    /**
     * Назначение приложения лаунчером по умолчанию
     */
    public void setAsDefaultLauncher(String packageName, AdbCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder();
            output.append("=== Назначение лаунчера по умолчанию ===\n\n");

            try {
                String launcher = packageName + "/" + packageName + ".core.MainActivity";

                executeCommandAndReport(
                    "cmd package set-home-activity " + launcher,
                    "Настройка лаунчера по умолчанию",
                    output
                );

                String serviceId = packageName + "/" + packageName + ".core.YouthAccessibilityService";
                String shortId = packageName + "/.core.YouthAccessibilityService";
                String existingAcc = executeCommandWithResult("settings get secure enabled_accessibility_services");
                String mergedAcc;
                if (existingAcc == null || existingAcc.trim().isEmpty() || "null".equalsIgnoreCase(existingAcc.trim())) {
                    mergedAcc = serviceId;
                } else if (existingAcc.contains(serviceId) || existingAcc.contains(shortId)) {
                    mergedAcc = existingAcc.trim();
                } else {
                    mergedAcc = existingAcc.trim() + ":" + serviceId;
                }
                executeCommandAndReport(
                    "settings put secure enabled_accessibility_services '" + mergedAcc + "'",
                    "Настройка службы спецвозможностей",
                    output
                );

                String accFlag = executeCommandWithResult("settings get secure accessibility_enabled");
                if (!"1".equals(accFlag == null ? "" : accFlag.trim())) {
                    executeCommandAndReport(
                        "settings put secure accessibility_enabled 1",
                        "Включение спецвозможностей",
                        output
                    );
                }

                output.append("\nПерезагрузите устройство для применения настроек");
                callback.onCommandExecuted(true, output.toString());

            } catch (Exception e) {
                output.append("\nОшибка настройки: ").append(e.getMessage());
                callback.onCommandExecuted(false, output.toString());
            } finally {
                closeConnection();
            }
        });
    }

    /**
     * Перезагрузка устройства
     */
    public void rebootDevice(AdbCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder();
            output.append("Перезагрузка устройства...\n");

            try {
                callback.onCommandExecuted(true, output.toString());
                closeConnection();

                try {
                    Runtime.getRuntime().exec("reboot");
                } catch (Exception e) {
                    callback.onCommandExecuted(true, output.toString() + "\nПерезагрузите устройство вручную");
                }

            } catch (Exception e) {
                output.append("\nОшибка перезагрузки: ").append(e.getMessage());
                callback.onCommandExecuted(false, output.toString());
            }
        });
    }
}
