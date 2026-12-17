package cn.youth996.ui.adb;

import android.content.Context;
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

public class AdbEnhancedClient {
    private static final String TAG = "AdbEnhancedClient";
    private static final String KEY_PRIVATE = "adb_private_key";
    private static final String KEY_PUBLIC = "adb_public_key";
    private static final int DEFAULT_TIMEOUT = 10000;
    private static final int COMMAND_TIMEOUT = 8000;

    private Context context;
    private String deviceIp;
    private int devicePort;
    private AdbConnection adbConnection;
    private AtomicBoolean isConnected = new AtomicBoolean(false);
    private ExecutorService executor;
    private String currentPackageName;

    public interface AdbEnhancedCallback {
        void onConnectionSuccess();
        void onConnectionFailed(String error);
        void onCommandExecuted(boolean success, String output);
        void onPermissionGranted(String permission);
        void onPermissionDenied(String permission, String reason);
    }

    public AdbEnhancedClient(Context context, String ip, int port) {
        this.context = context.getApplicationContext();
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
                Log.d(TAG, "Загрузка существующих ключей ADB");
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
                Log.w(TAG, "Ошибка загрузки ключей, удаление старых и перегенерация");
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
            Log.d(TAG, "Новые ключи ADB сохранены");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка сохранения ключей ADB: " + e.getMessage());
            throw new IOException("Не удалось сохранить ключи ADB", e);
        }

        return crypto;
    }

    public void connect(String packageName, AdbEnhancedCallback callback) {
        this.currentPackageName = packageName;

        executor.execute(() -> {
            try {
                Log.d(TAG, "Подключение к ADB: " + deviceIp + ":" + devicePort);

                Socket socket = new Socket(deviceIp, devicePort);
                socket.setSoTimeout(DEFAULT_TIMEOUT);

                AdbCrypto crypto = loadOrCreateAdbCrypto();
                adbConnection = AdbConnection.create(socket, crypto);
                adbConnection.connect();

                isConnected.set(true);
                Log.d(TAG, "ADB подключён");

                if (callback != null) {
                    callback.onConnectionSuccess();
                }

                grantAllPermissions(packageName, callback);

            } catch (IOException e) {
                Log.e(TAG, "Ошибка подключения: " + e.getMessage());
                if (callback != null) {
                    callback.onConnectionFailed("Ошибка подключения: " + e.getMessage() + "\nУбедитесь, что отладка по ADB включена");
                }
                closeConnection();
            } catch (Exception e) {
                Log.e(TAG, "Неизвестная ошибка: " + e.getMessage());
                if (callback != null) {
                    callback.onConnectionFailed("Неизвестная ошибка: " + e.getMessage());
                }
                closeConnection();
            }
        });
    }

    private void grantAllPermissions(String packageName, AdbEnhancedCallback callback) {
        StringBuilder output = new StringBuilder();
        output.append("=== Выдача разрешений ===\n\n");

        try {
            grantSystemPermissions(packageName, output, callback);
            grantOverlayPermissions(packageName, output, callback);
            grantRuntimePermissions(packageName, output, callback);
            grantAccessibilityPermissions(packageName, output, callback);
            grantNotificationPermissions(packageName, output, callback);
            grantAppOpsPermissions(packageName, output, callback);

            output.append("\n=== Выдача разрешений завершена ===");
            if (callback != null) {
                callback.onCommandExecuted(true, output.toString());
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка при выдаче разрешений: " + e.getMessage());
            output.append("\nОшибка: ").append(e.getMessage());
            if (callback != null) {
                callback.onCommandExecuted(false, output.toString());
            }
        } finally {
            closeConnection();
        }
    }

    private void grantSystemPermissions(String packageName, StringBuilder output, AdbEnhancedCallback callback) {
        output.append("[Системные разрешения]\n");

        executeCommandAndReport(
            "pm grant " + packageName + " android.permission.WRITE_SETTINGS",
            "WRITE_SETTINGS",
            output,
            callback
        );

        executeCommandAndReport(
            "pm grant " + packageName + " android.permission.WRITE_SECURE_SETTINGS",
            "WRITE_SECURE_SETTINGS",
            output,
            callback
        );
    }

    private void grantOverlayPermissions(String packageName, StringBuilder output, AdbEnhancedCallback callback) {
        output.append("\n[Разрешения наложения окон]\n");

        executeCommandAndReport(
            "appops set " + packageName + " SYSTEM_ALERT_WINDOW allow",
            "SYSTEM_ALERT_WINDOW",
            output,
            callback
        );

        executeCommandAndReport(
            "appops set " + packageName + " GET_USAGE_STATS allow",
            "GET_USAGE_STATS",
            output,
            callback
        );
    }

    private void grantRuntimePermissions(String packageName, StringBuilder output, AdbEnhancedCallback callback) {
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
            executeCommandAndReport(
                "pm grant " + packageName + " " + permission,
                permission.substring(permission.lastIndexOf('.') + 1),
                output,
                callback
            );
        }
    }

    private void grantAccessibilityPermissions(String packageName, StringBuilder output, AdbEnhancedCallback callback) {
        output.append("\n[Настройка спецвозможностей]\n");

        String serviceId = packageName + "/" + packageName + ".core.YouthAccessibilityService";
        try {
            String existing = executeCommand("settings get secure enabled_accessibility_services").trim();
            String merged = (existing.isEmpty() || "null".equalsIgnoreCase(existing))
                    ? serviceId
                    : (existing.contains(serviceId) ? existing : (existing + ":" + serviceId));
            executeCommandAndReport(
                "settings put secure enabled_accessibility_services '" + merged + "'",
                "Конфигурация спецвозможностей",
                output,
                callback
            );
            String enabled = executeCommand("settings get secure accessibility_enabled").trim();
            if (!"1".equals(enabled)) {
                executeCommandAndReport(
                    "settings put secure accessibility_enabled 1",
                    "Включение спецвозможностей",
                    output,
                    callback
                );
            }
        } catch (Exception e) {
            output.append("⚠ Спецвозможности: ").append(e.getMessage()).append("\n");
        }
    }

    private void grantNotificationPermissions(String packageName, StringBuilder output, AdbEnhancedCallback callback) {
        output.append("\n[Доступ к уведомлениям]\n");

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            executeCommandAndReport(
                "appops set " + packageName + " POST_NOTIFICATION allow",
                "Разрешение на уведомления",
                output,
                callback
            );
        }

        String listenerService = packageName + "/" + packageName + ".service.MediaNotificationListenerService";
        executeCommandAndReport(
            "cmd notification allow_listener " + listenerService,
            "Слушатель уведомлений",
            output,
            callback
        );
    }

    private void grantAppOpsPermissions(String packageName, StringBuilder output, AdbEnhancedCallback callback) {
        output.append("\n[Операции приложений (AppOps)]\n");

        String[] appOps = {
            "REQUEST_INSTALL_PACKAGES",
            "RECORD_AUDIO"
        };

        for (String appOp : appOps) {
            executeCommandAndReport(
                "appops set " + packageName + " " + appOp + " allow",
                appOp,
                output,
                callback
            );
        }
    }

    private void executeCommandAndReport(String command, String permissionName,
                                         StringBuilder output, AdbEnhancedCallback callback) {
        try {
            String result = executeCommand(command);

            if (result.contains("granted") || result.contains("Success") || result.isEmpty()) {
                output.append("✓ ").append(permissionName).append("\n");
                Log.d(TAG, permissionName + " выдано");
                if (callback != null) {
                    callback.onPermissionGranted(permissionName);
                }
            } else if (result.contains("Operation not allowed")) {
                output.append("⚠ ").append(permissionName).append(" (требуется системная подпись)\n");
                Log.w(TAG, permissionName + " требует системную подпись");
                if (callback != null) {
                    callback.onPermissionDenied(permissionName, "Требуется системная подпись");
                }
            } else if (result.contains("requires")) {
                output.append("⚠ ").append(permissionName).append(" (разрешение времени выполнения)\n");
                Log.w(TAG, permissionName + " требует разрешения времени выполнения");
                if (callback != null) {
                    callback.onPermissionDenied(permissionName, "Требуется разрешение времени выполнения");
                }
            } else if (!result.isEmpty() && !result.contains("Exception")) {
                output.append("✓ ").append(permissionName).append(" [").append(result.trim()).append("]\n");
                Log.d(TAG, permissionName + ": " + result.trim());
            } else {
                output.append("✓ ").append(permissionName).append("\n");
                Log.d(TAG, permissionName + " выполнено");
            }

        } catch (Exception e) {
            output.append("✗ ").append(permissionName).append(" ошибка: ").append(e.getMessage()).append("\n");
            Log.e(TAG, permissionName + " ошибка: " + e.getMessage());
            if (callback != null) {
                callback.onPermissionDenied(permissionName, e.getMessage());
            }
        }
    }

    private String executeCommand(String command) throws IOException, InterruptedException {
        if (!isConnected.get()) {
            throw new IOException("ADB не подключён");
        }

        AdbStream stream = adbConnection.open("shell:" + command);
        StringBuilder result = new StringBuilder();
        long startTime = System.currentTimeMillis();

        while (System.currentTimeMillis() - startTime < COMMAND_TIMEOUT) {
            try {
                byte[] data = stream.read();

                if (data == null) {
                    Thread.sleep(50);
                    continue;
                }

                if (data.length > 0) {
                    result.append(new String(data));
                }

                if (result.length() > 0 &&
                    (result.toString().contains("\n") || result.toString().contains("\r"))) {
                    break;
                }

            } catch (IOException e) {
                if (e.getMessage().contains("closed") || e.getMessage().contains("EOF")) {
                    break;
                }
                throw e;
            }
        }

        try {
            stream.close();
        } catch (IOException e) {
        }

        return result.toString().trim();
    }

    public void executeCustomCommand(String command, AdbEnhancedCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder();

            try {
                String result = executeCommand(command);
                output.append("Результат выполнения команды:\n").append(result);

                if (callback != null) {
                    callback.onCommandExecuted(true, output.toString());
                }

            } catch (Exception e) {
                output.append("Ошибка выполнения команды: ").append(e.getMessage());
                if (callback != null) {
                    callback.onCommandExecuted(false, output.toString());
                }
            } finally {
                closeConnection();
            }
        });
    }

    /**
     * Лёгкое выполнение одной shell-команды (подключение -> команда -> отключение) без процедуры авторизации
     *
     * Для задач вроде PiP (например, am start --display).
     * Требует открытого TCP-порта ADB (5555).
     */
    public void runShellCommand(String command, AdbEnhancedCallback callback) {
        executor.execute(() -> {
            try {
                Socket socket = new Socket(deviceIp, devicePort);
                socket.setSoTimeout(DEFAULT_TIMEOUT);
                AdbCrypto crypto = loadOrCreateAdbCrypto();
                adbConnection = AdbConnection.create(socket, crypto);
                adbConnection.connect();
                isConnected.set(true);

                String result = executeCommand(command);
                if (callback != null) {
                    callback.onCommandExecuted(true, result);
                }
            } catch (Exception e) {
                Log.e(TAG, "Ошибка runShellCommand: " + e.getMessage());
                if (callback != null) {
                    callback.onCommandExecuted(false, e.getMessage());
                }
            } finally {
                closeConnection();
            }
        });
    }

    public void setupComplete(String packageName, boolean reboot, AdbEnhancedCallback callback) {
        connect(packageName, new AdbEnhancedCallback() {
            @Override
            public void onConnectionSuccess() {}

            @Override
            public void onConnectionFailed(String error) {
                if (callback != null) {
                    callback.onConnectionFailed(error);
                }
            }

            @Override
            public void onCommandExecuted(boolean success, String output) {
                if (success && reboot) {
                    if (callback != null) {
                        callback.onCommandExecuted(true, output + "\n\nПерезагрузка устройства...");
                    }
                    try {
                        closeConnection();
                        Runtime.getRuntime().exec("reboot");
                    } catch (Exception e) {
                        if (callback != null) {
                            callback.onCommandExecuted(true, output + "\n\nПерезагрузите устройство вручную");
                        }
                    }
                } else {
                    if (callback != null) {
                        callback.onCommandExecuted(success, output);
                    }
                }
            }

            @Override
            public void onPermissionGranted(String permission) {
                if (callback != null) {
                    callback.onPermissionGranted(permission);
                }
            }

            @Override
            public void onPermissionDenied(String permission, String reason) {
                if (callback != null) {
                    callback.onPermissionDenied(permission, reason);
                }
            }
        });
    }

    public void verifyPermissions(String packageName, AdbEnhancedCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder();
            output.append("=== Проверка разрешений ===\n\n");

            try {
                String result = executeCommand("dumpsys package " + packageName + " | grep permission");
                output.append("Список разрешений:\n").append(result).append("\n");
                output.append("\n=== Проверка завершена ===");

                if (callback != null) {
                    callback.onCommandExecuted(true, output.toString());
                }

            } catch (Exception e) {
                output.append("Ошибка проверки: ").append(e.getMessage());
                if (callback != null) {
                    callback.onCommandExecuted(false, output.toString());
                }
            } finally {
                closeConnection();
            }
        });
    }

    public void setAsDefaultLauncher(String packageName, AdbEnhancedCallback callback) {
        executor.execute(() -> {
            StringBuilder output = new StringBuilder();
            output.append("=== Назначение лаунчера по умолчанию ===\n\n");

            try {
                String launcher = packageName + "/.MainActivity";

                executeCommand("settings put secure home_launcher_component \"" + launcher + "\"");
                output.append("✓ Лаунчер по умолчанию установлен\n");

                String serviceId = packageName + "/" + packageName + ".core.YouthAccessibilityService";
                String existingAcc = executeCommand("settings get secure enabled_accessibility_services").trim();
                String mergedAcc = (existingAcc.isEmpty() || "null".equalsIgnoreCase(existingAcc))
                        ? serviceId
                        : (existingAcc.contains(serviceId) ? existingAcc : (existingAcc + ":" + serviceId));
                executeCommand("settings put secure enabled_accessibility_services '" + mergedAcc + "'");
                output.append("✓ Служба спецвозможностей настроена\n");

                String accFlag = executeCommand("settings get secure accessibility_enabled").trim();
                if (!"1".equals(accFlag)) {
                    executeCommand("settings put secure accessibility_enabled 1");
                }
                output.append("✓ Спецвозможности включены\n");

                executeCommand("pm disable-user --user 0 com.android.launcher3");
                output.append("✓ Системный лаунчер отключён\n");

                output.append("\nПерезагрузите устройство для применения настроек");

                if (callback != null) {
                    callback.onCommandExecuted(true, output.toString());
                }

            } catch (Exception e) {
                output.append("\nОшибка настройки: ").append(e.getMessage());
                if (callback != null) {
                    callback.onCommandExecuted(false, output.toString());
                }
            } finally {
                closeConnection();
            }
        });
    }

    public void rebootDevice(AdbEnhancedCallback callback) {
        executor.execute(() -> {
            try {
                if (callback != null) {
                    callback.onCommandExecuted(true, "Перезагрузка устройства...");
                }
                closeConnection();
                Runtime.getRuntime().exec("reboot");
            } catch (Exception e) {
                if (callback != null) {
                    callback.onCommandExecuted(false, "Ошибка перезагрузки: " + e.getMessage());
                }
            }
        });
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
            Log.d(TAG, "Соединение ADB закрыто");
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
}
