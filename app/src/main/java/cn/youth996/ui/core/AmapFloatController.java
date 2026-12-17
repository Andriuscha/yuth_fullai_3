package cn.youth996.ui.core;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Контроллер плавающего окна навигатора AutoNavi (Amap)
 * 
 * Описание:
 * Управляет показом и скрытием плавающего окна автомобильной версии AutoNavi через broadcast-команды.
 * 
 * Используемые Intent-команды:
 * - Показать окно: Intent Action = "com.autonavi.plus.showmap"
 * - Скрыть окно: Intent Action = "com.autonavi.plus.closemap"
 * - Целевой пакет: "com.autonavi.amapauto" (AutoNavi Auto)
 * 
 * Использование:
 * 1. Напрямую через showFloatMap() / hideFloatMap()
 * 2. Либо через FloatingWindowManager
 * 
 * @author Andriuscha & AI
 */
public class AmapFloatController {

    private static final String TAG = "AmapFloatController";
    
    /** Имя пакета AutoNavi (Amap) */
    private static final String AMAP_PACKAGE = "com.autonavi.amapauto";
    
    /** Broadcast Action показа плавающего окна */
    private static final String ACTION_SHOW_MAP = "com.autonavi.plus.showmap";
    
    /** Broadcast Action скрытия плавающего окна */
    private static final String ACTION_CLOSE_MAP = "com.autonavi.plus.closemap";
    
    /** Экземпляр синглтона */
    private static AmapFloatController instance;
    
    /** Контекст приложения */
    private Context context;

    /**
     * Приватный конструктор (синглтон)
     */
    private AmapFloatController(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * Возвращает экземпляр синглтона
     *
     * @param context контекст
     * @return экземпляр AmapFloatController
     */
    public static synchronized AmapFloatController getInstance(Context context) {
        if (instance == null) {
            instance = new AmapFloatController(context);
        }
        return instance;
    }

    /**
     * Показать плавающее окно навигатора
     *
     * Отправляет broadcast на показ окна в заданных координатах
     *
     * @param x      координата X (px)
     * @param y      координата Y (px)
     * @param width  ширина (px)
     * @param height высота (px)
     */
    public void showFloatMap(int x, int y, int width, int height) {
        Log.i(TAG, "[Плавающая карта] Показ окна: x=" + x + ", y=" + y + 
              ", width=" + width + ", height=" + height);
        
        try {
            Intent intent = new Intent(ACTION_SHOW_MAP);
            intent.setPackage(AMAP_PACKAGE);
            
            // Установка позиции и размеров плавающего окна
            intent.putExtra("x", x);
            intent.putExtra("y", y);
            intent.putExtra("w", width);
            intent.putExtra("h", height);
            
            context.sendBroadcast(intent);
            
            Log.i(TAG, "[Плавающая карта] Широковещательный запрос показа отправлен");
        } catch (Exception e) {
            Log.e(TAG, "[Плавающая карта] Ошибка показа окна: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Показать плавающее окно навигатора в позиции по умолчанию
     *
     * По умолчанию размещается слева по центру экрана крупным размером для удобного обзора
     */
    public void showFloatMap() {
        // Получение размеров экрана
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;

        // Отступ сверху = реальная высота statusBar (системная шторка может иметь нестандартную высоту)
        int systemStatusBarPx = getSystemStatusBarHeightPx();

        // Размеры выровнены под область навигационной карточки:
        //   - Сверху = statusBar + centerArea_marginTop (8dp)
        //   - Высота = 70% экрана
        //   - Слева = centerArea_padding_h (16dp)
        //   - Справа выровнено до музыкальной карточки (300dp): ширина = экран - левый отступ - 300dp - зазор 8dp - правый отступ 16dp
        int topMarginPx = systemStatusBarPx + (int) (8 * density);
        int y = topMarginPx;
        int x = (int) (16 * density);                              // Левый отступ 16dp
        int musicCardWidthPx = (int) (300 * density);              // Ширина музыкальной карточки 300dp
        int gapPx = (int) (8 * density);                           // Зазор между карточками 8dp
        int rightPaddingPx = (int) (16 * density);                 // Правый отступ 16dp
        int width = screenWidth - x - musicCardWidthPx - gapPx - rightPaddingPx;
        int height = (int) (screenHeight * 0.70f);                 // Высота 70% экрана (компактный режим)

        showFloatMap(x, y, width, height);
    }

    /**
     * Возвращает системную высоту statusBar (в пикселях).
     */
    private int getSystemStatusBarHeightPx() {
        try {
            int resId = context.getResources().getIdentifier(
                    "status_bar_height", "dimen", "android");
            if (resId > 0) {
                return context.getResources().getDimensionPixelSize(resId);
            }
        } catch (Throwable ignored) {
        }
        return (int) (24 * context.getResources().getDisplayMetrics().density);
    }

    /**
     * Показать плавающее окно навигатора в процентах от экрана
     *
     * @param xPercent      координата X в % (0-100)
     * @param yPercent      координата Y в % (0-100)
     * @param widthPercent  ширина в % (0-100)
     * @param heightPercent высота в % (0-100)
     */
    public void showFloatMapPercent(int xPercent, int yPercent, 
                                   int widthPercent, int heightPercent) {
        // Получение размеров экрана
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        
        int x = (screenWidth * xPercent) / 100;
        int y = (screenHeight * yPercent) / 100;
        int width = (screenWidth * widthPercent) / 100;
        int height = (screenHeight * heightPercent) / 100;
        
        showFloatMap(x, y, width, height);
    }

    /**
     * Скрыть плавающее окно навигатора
     *
     * Отправляет broadcast-команду закрытия плавающего окна
     */
    public void hideFloatMap() {
        Log.i(TAG, "[Плавающая карта] Скрытие окна");
        
        try {
            Intent intent = new Intent(ACTION_CLOSE_MAP);
            intent.setPackage(AMAP_PACKAGE);
            
            context.sendBroadcast(intent);
            
            Log.i(TAG, "[Плавающая карта] Широковещательный запрос скрытия отправлен");
        } catch (Exception e) {
            Log.e(TAG, "[Плавающая карта] Ошибка скрытия окна: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Переключить видимость плавающего окна навигатора
     *
     * @param currentlyShowing отображается ли окно сейчас
     */
    public void toggleFloatMap(boolean currentlyShowing) {
        if (currentlyShowing) {
            hideFloatMap();
        } else {
            showFloatMap();
        }
    }

    /**
     * Проверить, установлен ли AutoNavi (Amap)
     *
     * @return true если установлен, иначе false
     */
    public boolean isAmapInstalled() {
        try {
            context.getPackageManager().getPackageInfo(AMAP_PACKAGE, 0);
            Log.i(TAG, "[Плавающая карта] AutoNavi установлен: " + AMAP_PACKAGE);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "[Плавающая карта] AutoNavi не установлен: " + AMAP_PACKAGE);
            return false;
        }
    }

    /**
     * Получить имя пакета AutoNavi
     *
     * @return имя пакета
     */
    public String getAmapPackageName() {
        return AMAP_PACKAGE;
    }

    /**
     * Получить Intent Action показа окна
     *
     * @return строка Action
     */
    public String getShowMapAction() {
        return ACTION_SHOW_MAP;
    }

    /**
     * Получить Intent Action скрытия окна
     *
     * @return строка Action
     */
    public String getCloseMapAction() {
        return ACTION_CLOSE_MAP;
    }
}
