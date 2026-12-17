package cn.youth996.ui.core;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.view.WindowManager;

import cn.youth996.ui.widget.FloatAmapCorner;

/**
 * Менеджер углового плавающего окна карты
 * 
 * Отвечает за создание и управление WindowManager и LayoutParams плавающего окна
 * 
 * Реализация углового окна FloatAmapCornerWindow
 * 
 * @author Andriuscha & AI
 */
public class FloatAmapCornerWindow {

    private static final String TAG = "FloatAmapCornerWindow";

    /** Экземпляр синглтона */
    private static FloatAmapCornerWindow instance;

    /** WindowManager */
    private WindowManager windowManager;

    /** LayoutParams */
    private WindowManager.LayoutParams layoutParams;

    /** View плавающего окна */
    private FloatAmapCorner floatAmapCorner;

    /** Добавлена ли View в окно */
    private boolean isViewAdded = false;

    /**
     * Приватный конструктор (синглтон)
     */
    private FloatAmapCornerWindow(Context context) {
        // Получаем WindowManager
        windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        
        // Создаём LayoutParams
        layoutParams = new WindowManager.LayoutParams();
        
        // Настраиваем LayoutParams
        configLayoutParams();
    }

    /**
     * Возвращает экземпляр синглтона
     */
    public static synchronized FloatAmapCornerWindow getInstance(Context context) {
        if (instance == null) {
            instance = new FloatAmapCornerWindow(context);
        }
        return instance;
    }

    /**
     * Настройка LayoutParams
     */
    private void configLayoutParams() {
        // Задаём тип окна
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            layoutParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            Log.i(TAG, "Используется TYPE_APPLICATION_OVERLAY (2038)");
        } else {
            layoutParams.type = WindowManager.LayoutParams.TYPE_PHONE;
            Log.i(TAG, "Используется TYPE_PHONE");
        }

        // Задаём формат пикселей
        layoutParams.format = android.graphics.PixelFormat.TRANSLUCENT;

        // Задаём флаги окна
        // 264 = FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_WATCH_OUTSIDE_TOUCH
        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                           WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                           WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;

        // Выравнивание по центру
        layoutParams.gravity = android.view.Gravity.CENTER;

        // Задаём размеры
        layoutParams.width = WindowManager.LayoutParams.WRAP_CONTENT;
        layoutParams.height = WindowManager.LayoutParams.WRAP_CONTENT;

        Log.i(TAG, "LayoutParams настроены: type=" + layoutParams.type + 
              ", flags=" + layoutParams.flags + 
              ", gravity=" + layoutParams.gravity);
    }

    /**
     * Показать плавающее окно
     *
     * @param context контекст
     * @param x      координата X
     * @param y      координата Y
     * @param width  ширина
     * @param height высота
     */
    public void show(Context context, int x, int y, int width, int height) {
        Log.i(TAG, "Показ плавающего окна: x=" + x + ", y=" + y + 
              ", width=" + width + ", height=" + height);

        try {
            // Задаём позицию и размеры
            layoutParams.x = x;
            layoutParams.y = y;
            layoutParams.width = width;
            layoutParams.height = height;

            if (!isViewAdded) {
                // Создаём View плавающего окна
                floatAmapCorner = new FloatAmapCorner(context);
                
                // Добавляем View
                windowManager.addView(floatAmapCorner, layoutParams);
                isViewAdded = true;
                
                Log.i(TAG, "Представление плавающего окна добавлено");
            } else {
                // Обновляем View
                windowManager.updateViewLayout(floatAmapCorner, layoutParams);
                Log.i(TAG, "Представление плавающего окна обновлено");
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка показа плавающего окна: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Показать плавающее окно в позиции по умолчанию
     *
     * @param context контекст
     */
    public void show(Context context) {
        // Получение размеров экрана
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        
        // По умолчанию в правом верхнем углу
        int x = (int) (screenWidth * 0.5);  // Смещено вправо от центра
        int y = (int) (screenHeight * 0.1); // Отступ 10% высоты
        int width = (int) (screenWidth * 0.45); // Ширина 45%
        int height = (int) (screenHeight * 0.35); // Высота 35%
        
        show(context, x, y, width, height);
    }

    /**
     * Скрыть плавающее окно
     */
    public void hide() {
        Log.i(TAG, "Скрытие плавающего окна");

        try {
            if (isViewAdded && floatAmapCorner != null) {
                windowManager.removeView(floatAmapCorner);
                floatAmapCorner = null;
                isViewAdded = false;
                Log.i(TAG, "Представление плавающего окна удалено");
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка скрытия плавающего окна: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Обновить позицию плавающего окна
     *
     * @param x координата X
     * @param y координата Y
     */
    public void updatePosition(int x, int y) {
        Log.i(TAG, "Обновление позиции: x=" + x + ", y=" + y);

        try {
            if (isViewAdded) {
                layoutParams.x = x;
                layoutParams.y = y;
                windowManager.updateViewLayout(floatAmapCorner, layoutParams);
                Log.i(TAG, "Позиция обновлена");
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка обновления позиции: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Обновить размер плавающего окна
     *
     * @param width  ширина
     * @param height высота
     */
    public void updateSize(int width, int height) {
        Log.i(TAG, "Обновление размера: width=" + width + ", height=" + height);

        try {
            if (isViewAdded) {
                layoutParams.width = width;
                layoutParams.height = height;
                windowManager.updateViewLayout(floatAmapCorner, layoutParams);
                Log.i(TAG, "Размер обновлён");
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка обновления размера: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Получить View плавающего окна
     */
    public FloatAmapCorner getFloatAmapCorner() {
        return floatAmapCorner;
    }

    /**
     * Отображается ли сейчас
     */
    public boolean isShowing() {
        return isViewAdded;
    }

    /**
     * Показать маркеры настройки
     */
    public void showControlPoints() {
        if (floatAmapCorner != null) {
            floatAmapCorner.showControlPoints();
        }
    }

    /**
     * Скрыть маркеры настройки
     */
    public void hideControlPoints() {
        if (floatAmapCorner != null) {
            floatAmapCorner.hideControlPoints();
        }
    }

    /**
     * Получить WindowManager
     */
    public WindowManager getWindowManager() {
        return windowManager;
    }

    /**
     * Получить LayoutParams
     */
    public WindowManager.LayoutParams getLayoutParams() {
        return layoutParams;
    }

    /**
     * Уничтожить экземпляр
     */
    public static void destroy() {
        if (instance != null && instance.isViewAdded) {
            instance.hide();
        }
        instance = null;
        Log.i(TAG, "Экземпляр FloatAmapCornerWindow уничтожен");
    }
}
