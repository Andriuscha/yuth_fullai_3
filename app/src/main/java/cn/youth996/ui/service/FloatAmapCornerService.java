package cn.youth996.ui.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

import cn.youth996.ui.core.FloatAmapCornerWindow;

/**
 * Служба углового плавающего окна AutoNavi
 * 
 * Реализация службы FloatAmapCornerService
 * Показ, скрытие и изменение позиции плавающего окна
 * 
 * @author Andriuscha & AI
 */
public class FloatAmapCornerService extends Service {

    private static final String TAG = "FloatAmapCornerService";

    /** Экземпляр синглтона */
    private static FloatAmapCornerService instance;

    /** Менеджер плавающего окна */
    private FloatAmapCornerWindow floatAmapCornerWindow;

    /** Выполняется ли служба */
    private boolean isRunning = false;

    /**
     * Возвращает экземпляр синглтона
     */
    public static FloatAmapCornerService getInstance() {
        return instance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        Log.i(TAG, "Служба onCreate");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.i(TAG, "Служба onStartCommand");

        if (intent == null) {
            Log.w(TAG, "Intent равен null");
            return START_NOT_STICKY;
        }

        // Получение команды
        String command = intent.getStringExtra("command");
        Log.i(TAG, "Получена команда: " + command);

        if (command == null) {
            // Показ окна по умолчанию
            showFloatWindow();
        } else {
            switch (command) {
                case "show":
                    showFloatWindow(intent);
                    break;
                case "hide":
                    hideFloatWindow();
                    break;
                case "toggle":
                    toggleFloatWindow();
                    break;
                case "update_position":
                    updatePosition(intent);
                    break;
                case "update_size":
                    updateSize(intent);
                    break;
                case "show_control_points":
                    showControlPoints();
                    break;
                case "hide_control_points":
                    hideControlPoints();
                    break;
                default:
                    Log.w(TAG, "Неизвестная команда: " + command);
                    break;
            }
        }

        return START_STICKY;
    }

    /**
     * Показать плавающее окно с параметрами
     */
    private void showFloatWindow(Intent intent) {
        int x = intent.getIntExtra("x", -1);
        int y = intent.getIntExtra("y", -1);
        int width = intent.getIntExtra("width", -1);
        int height = intent.getIntExtra("height", -1);

        Log.i(TAG, "Показ плавающего окна: x=" + x + ", y=" + y + 
              ", width=" + width + ", height=" + height);

        // Получаем или создаём менеджер окна
        if (floatAmapCornerWindow == null) {
            floatAmapCornerWindow = FloatAmapCornerWindow.getInstance(this);
        }

        if (x >= 0 && y >= 0 && width > 0 && height > 0) {
            // С указанной позицией и размерами
            floatAmapCornerWindow.show(this, x, y, width, height);
        } else {
            // С позицией по умолчанию
            floatAmapCornerWindow.show(this);
        }

        isRunning = true;
        Log.i(TAG, "Плавающее окно показано");
    }

    /**
     * Показать плавающее окно в позиции по умолчанию
     */
    private void showFloatWindow() {
        showFloatWindow(null);
    }

    /**
     * Скрыть плавающее окно
     */
    private void hideFloatWindow() {
        Log.i(TAG, "Скрытие плавающего окна");

        if (floatAmapCornerWindow != null) {
            floatAmapCornerWindow.hide();
            isRunning = false;
            Log.i(TAG, "Плавающее окно скрыто");
        }
    }

    /**
     * Переключение видимости плавающего окна
     */
    private void toggleFloatWindow() {
        Log.i(TAG, "Переключение плавающего окна");

        if (floatAmapCornerWindow == null) {
            floatAmapCornerWindow = FloatAmapCornerWindow.getInstance(this);
        }

        if (floatAmapCornerWindow.isShowing()) {
            hideFloatWindow();
        } else {
            showFloatWindow();
        }
    }

    /**
     * Обновить позицию плавающего окна
     */
    private void updatePosition(Intent intent) {
        int x = intent.getIntExtra("x", 0);
        int y = intent.getIntExtra("y", 0);

        Log.i(TAG, "Обновление позиции: x=" + x + ", y=" + y);

        if (floatAmapCornerWindow != null && floatAmapCornerWindow.isShowing()) {
            floatAmapCornerWindow.updatePosition(x, y);
            Log.i(TAG, "Позиция обновлена");
        }
    }

    /**
     * Обновить размер плавающего окна
     */
    private void updateSize(Intent intent) {
        int width = intent.getIntExtra("width", -1);
        int height = intent.getIntExtra("height", -1);

        Log.i(TAG, "Обновление размера: width=" + width + ", height=" + height);

        if (floatAmapCornerWindow != null && floatAmapCornerWindow.isShowing()) {
            if (width > 0 && height > 0) {
                floatAmapCornerWindow.updateSize(width, height);
                Log.i(TAG, "Размер обновлён");
            }
        }
    }

    /**
     * Показать маркеры настройки
     */
    private void showControlPoints() {
        Log.i(TAG, "Показ точек управления");

        if (floatAmapCornerWindow != null) {
            floatAmapCornerWindow.showControlPoints();
            Log.i(TAG, "Точки управления показаны");
        }
    }

    /**
     * Скрыть маркеры настройки
     */
    private void hideControlPoints() {
        Log.i(TAG, "Скрытие точек управления");

        if (floatAmapCornerWindow != null) {
            floatAmapCornerWindow.hideControlPoints();
            Log.i(TAG, "Точки управления скрыты");
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Log.i(TAG, "Служба onDestroy");

        // Скрыть плавающее окно
        if (floatAmapCornerWindow != null) {
            floatAmapCornerWindow.hide();
            floatAmapCornerWindow = null;
        }

        instance = null;
        isRunning = false;
        Log.i(TAG, "Служба уничтожена");
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /**
     * Проверяет, запущена ли служба
     */
    public static boolean isServiceRunning() {
        return instance != null && instance.isRunning;
    }
}
