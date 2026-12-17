package cn.youth996.ui.core;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.Keep;

/**
 * Вспомогательный класс управления плавающими окнами
 * 
 * Описание:
 * 1. Создание, показ, скрытие и удаление плавающего окна
 * 2. Проверка и запрос разрешения на показ поверх других окон
 * 3. Единый интерфейс настройки плавающего окна
 * 
 * Использование:
 * - Сначала проверяем разрешение SYSTEM_ALERT_WINDOW
 * - Затем создаём и добавляем View в окно
 * - Управляем показом/скрытием через сервис
 * 
 * @author Andriuscha & AI
 */
@Keep
public class FloatingWindowHelper {

    private static final String TAG = "FloatingWindowHelper";
    
    /** Экземпляр синглтона */
    private static FloatingWindowHelper instance;
    
    /** Контекст приложения */
    private Context context;
    
    /** Оконный менеджер */
    private WindowManager windowManager;
    
    /** Параметры макета плавающего окна */
    private WindowManager.LayoutParams layoutParams;
    
    /** Добавлено ли плавающее окно */
    private boolean isFloatingWindowAdded = false;
    
    /** View плавающего окна */
    private View floatingView;
    
    /** Ширина плавающего окна (px) */
    private int floatingWidth = 600;
    
    /** Высота плавающего окна (px) */
    private int floatingHeight = 400;
    
    /** Начальная позиция X плавающего окна */
    private int floatingX = 100;
    
    /** Начальная позиция Y плавающего окна */
    private int floatingY = 100;

    /**
     * Приватный конструктор (синглтон)
     */
    private FloatingWindowHelper(Context context) {
        this.context = context.getApplicationContext();
        this.windowManager = (WindowManager) this.context.getSystemService(Context.WINDOW_SERVICE);
    }

    /**
     * Возвращает экземпляр синглтона
     *
     * @param context контекст
     * @return экземпляр FloatingWindowHelper
     */
    public static synchronized FloatingWindowHelper getInstance(Context context) {
        if (instance == null) {
            instance = new FloatingWindowHelper(context);
        }
        return instance;
    }

    /**
     * Проверка разрешения на показ поверх других приложений
     *
     * На Android 6.0+ требуется ручное подтверждение пользователя
     * На Android ниже 6.0 выдаётся автоматически
     *
     * @return true при наличии разрешения, иначе false
     */
    public boolean hasOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(context);
        }
        return true;
    }

    /**
     * Запрос разрешения на показ поверх других приложений
     *
     * Открывает экран системных настроек для выдачи доступа
     *
     * @param activity экземпляр Activity
     */
    public void requestOverlayPermission(Activity activity) {
        if (!hasOverlayPermission()) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            activity.startActivity(intent);
            Log.i(TAG, "Открыта страница разрешения наложения поверх окон");
        } else {
            Log.i(TAG, "Разрешение наложения поверх окон уже выдано");
        }
    }

    /**
     * Создаёт LayoutParams плавающего окна
     *
     * Выбирает тип окна под версию Android:
     * - Android 8.0+: TYPE_APPLICATION_OVERLAY
     * - Android 7.0 и ниже: TYPE_PHONE
     *
     * @return экземпляр WindowManager.LayoutParams
     */
    public WindowManager.LayoutParams createLayoutParams() {
        layoutParams = new WindowManager.LayoutParams();

        // Задаём тип окна
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Для Android 8.0+ используется TYPE_APPLICATION_OVERLAY
            layoutParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            // Для Android 7.0 и ниже используется TYPE_PHONE
            layoutParams.type = WindowManager.LayoutParams.TYPE_PHONE;
        }

        // Формат пикселей
        layoutParams.format = PixelFormat.TRANSLUCENT;

        // Флаги окна
        // FLAG_NOT_FOCUSABLE — не перехватывает фокус, клики передаются ниже
        // FLAG_NOT_TOUCH_MODAL — позволяет касаниям вне окна проходить в нижележащие окна
        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                           WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;

        // Задаём позицию и размеры
        layoutParams.gravity = Gravity.TOP | Gravity.START;
        layoutParams.x = floatingX;
        layoutParams.y = floatingY;
        layoutParams.width = floatingWidth;
        layoutParams.height = floatingHeight;

        Log.i(TAG, "Параметры плавающего окна: type=" + layoutParams.type +
              ", x=" + layoutParams.x + ", y=" + layoutParams.y +
              ", width=" + layoutParams.width + ", height=" + layoutParams.height);

        return layoutParams;
    }

    /**
     * Добавить плавающее окно
     *
     * Добавляет указанную View в WindowManager для отображения
     *
     * @param view View плавающего окна
     * @return true при успешном добавлении, иначе false
     */
    public boolean addFloatingWindow(View view) {
        if (!hasOverlayPermission()) {
            Log.e(TAG, "Не удалось добавить окно: нет разрешения поверх других окон");
            return false;
        }

        if (isFloatingWindowAdded) {
            Log.w(TAG, "Плавающее окно уже существует, пересоздание");
            removeFloatingWindow();
        }

        if (view == null) {
            Log.e(TAG, "Не удалось добавить окно: view равен null");
            return false;
        }

        try {
            floatingView = view;
            WindowManager.LayoutParams params = createLayoutParams();
            windowManager.addView(floatingView, params);
            isFloatingWindowAdded = true;
            Log.i(TAG, "Плавающее окно добавлено");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Ошибка добавления плавающего окна: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Удалить плавающее окно
     *
     * Удаляет плавающее окно из WindowManager
     */
    public void removeFloatingWindow() {
        if (isFloatingWindowAdded && floatingView != null) {
            try {
                windowManager.removeView(floatingView);
                Log.i(TAG, "Плавающее окно удалено");
            } catch (Exception e) {
                Log.e(TAG, "Ошибка удаления плавающего окна: " + e.getMessage());
                e.printStackTrace();
            } finally {
                isFloatingWindowAdded = false;
                floatingView = null;
            }
        } else {
            Log.w(TAG, "Плавающее окно не добавлено, удаление не требуется");
        }
    }

    /**
     * Обновить позицию плавающего окна
     *
     * @param x новая координата X
     * @param y новая координата Y
     */
    public void updatePosition(int x, int y) {
        if (isFloatingWindowAdded && layoutParams != null) {
            floatingX = x;
            floatingY = y;
            layoutParams.x = x;
            layoutParams.y = y;
            windowManager.updateViewLayout(floatingView, layoutParams);
            Log.d(TAG, "Позиция плавающего окна обновлена: x=" + x + ", y=" + y);
        }
    }

    /**
     * Обновить размер плавающего окна
     *
     * @param width новая ширина
     * @param height новая высота
     */
    public void updateSize(int width, int height) {
        if (isFloatingWindowAdded && layoutParams != null) {
            floatingWidth = width;
            floatingHeight = height;
            layoutParams.width = width;
            layoutParams.height = height;
            windowManager.updateViewLayout(floatingView, layoutParams);
            Log.d(TAG, "Размер плавающего окна обновлён: width=" + width + ", height=" + height);
        }
    }

    /**
     * Показать плавающее окно
     *
     * Если окно добавлено, но скрыто — показывает его снова
     */
    public void showFloatingWindow() {
        if (floatingView != null && !isFloatingWindowAdded) {
            try {
                WindowManager.LayoutParams params = createLayoutParams();
                windowManager.addView(floatingView, params);
                isFloatingWindowAdded = true;
                Log.i(TAG, "Плавающее окно показано");
            } catch (Exception e) {
                Log.e(TAG, "Ошибка показа плавающего окна: " + e.getMessage());
                e.printStackTrace();
            }
        } else if (isFloatingWindowAdded) {
            Log.w(TAG, "Плавающее окно уже отображается");
        } else {
            Log.w(TAG, "Плавающее окно не создано");
        }
    }

    /**
     * Скрыть плавающее окно
     *
     * Убирает окно с экрана без уничтожения (можно показать повторно)
     */
    public void hideFloatingWindow() {
        if (isFloatingWindowAdded && floatingView != null) {
            try {
                windowManager.removeView(floatingView);
                isFloatingWindowAdded = false;
                Log.i(TAG, "Плавающее окно скрыто");
            } catch (Exception e) {
                Log.e(TAG, "Ошибка скрытия плавающего окна: " + e.getMessage());
                e.printStackTrace();
            }
        } else {
            Log.w(TAG, "Плавающее окно не добавлено или уже скрыто");
        }
    }

    /**
     * Переключение видимости плавающего окна
     *
     * @return новое состояние: true = показано, false = скрыто
     */
    public boolean toggleFloatingWindow() {
        if (isFloatingWindowAdded) {
            hideFloatingWindow();
            return false;
        } else {
            showFloatingWindow();
            return true;
        }
    }

    /**
     * Проверка, отображается ли плавающее окно
     *
     * @return true если показано, иначе false
     */
    public boolean isFloatingWindowShowing() {
        return isFloatingWindowAdded;
    }

    /**
     * Получить View плавающего окна
     *
     * @return текущая View плавающего окна или null
     */
    public View getFloatingView() {
        return floatingView;
    }

    /**
     * Задать начальную позицию плавающего окна
     *
     * @param x координата X
     * @param y координата Y
     */
    public void setInitialPosition(int x, int y) {
        this.floatingX = x;
        this.floatingY = y;
        if (layoutParams != null) {
            layoutParams.x = x;
            layoutParams.y = y;
        }
    }

    /**
     * Задать размер плавающего окна по умолчанию
     *
     * @param width ширина
     * @param height высота
     */
    public void setDefaultSize(int width, int height) {
        this.floatingWidth = width;
        this.floatingHeight = height;
        if (layoutParams != null) {
            layoutParams.width = width;
            layoutParams.height = height;
        }
    }

    /**
     * Освобождение ресурсов помощника плавающего окна
     *
     * Удаляет окно и очищает экземпляр
     */
    public void destroy() {
        removeFloatingWindow();
        instance = null;
        Log.i(TAG, "FloatingWindowHelper уничтожен");
    }
}
