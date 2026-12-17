package cn.youth996.ui.core;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.net.Uri;
import android.util.Log;
import android.app.Activity;
import android.os.Build;

import cn.youth996.ui.service.FloatingMapService;

/**
 * Менеджер управления плавающими окнами
 * 
 * Описание:
 * 1. Запуск, остановка и управление службой плавающего окна
 * 2. Проверка и запрос разрешения на показ поверх других окон
 * 3. Логика отправки Intent-команд
 * 4. Управление плавающим окном AutoNavi (Amap) через broadcast
 * 
 * Использование:
 * 
 * [Способ 1: плавающее окно AutoNavi (рекомендуется)]
 * 1. Проверка установки: FloatingWindowManager.isAmapInstalled(context)
 * 2. Показ: FloatingWindowManager.showAmapFloatMap(context, x, y, width, height)
 * 3. Скрытие: FloatingWindowManager.hideAmapFloatMap(context)
 * 
 * [Способ 2: собственное плавающее окно]
 * 1. Проверка разрешения: FloatingWindowManager.hasOverlayPermission(context)
 * 2. Запрос разрешения: FloatingWindowManager.requestOverlayPermission(activity)
 * 3. Запуск службы: FloatingWindowManager.startService(context)
 * 4. Управление: FloatingWindowManager.show(context) / hide(context) / toggle(context)
 * 
 * @author Andriuscha & AI
 */
public class FloatingWindowManager {

    private static final String TAG = "FloatingWindowManager";
    
    /** Пакет службы */
    private static final String SERVICE_PACKAGE = "cn.youth996.ui";
    
    /** Класс службы */
    private static final String SERVICE_CLASS = "cn.youth996.ui.service.FloatingMapService";

    /** Пакет навигатора по умолчанию (Яндекс Навигатор) */
    public static final String DEFAULT_MAP_PACKAGE = "ru.yandex.yandexnavi";

    /** Список поддерживаемых навигаторов, актуальных для Беларуси */
    private static final String[] BELARUS_MAP_PACKAGES = {
            "ru.yandex.yandexnavi",      // Яндекс Навигатор
            "ru.yandex.yandexmaps",      // Яндекс Карты
            "ru.dublgis.dgismobile",     // 2ГИС
            "com.navitel",               // Навител Навигатор
            "app.organicmaps",           // Organic Maps
            "com.mapswithme.maps.pro",   // Maps.me
            "com.waze",                  // Waze
            "com.google.android.apps.maps", // Google Карты
            "com.autonavi.amapauto",
            "com.autonavi.amapauto.chenmo",
            "com.autonavi.map"
    };

    /** Настройки плавающей карты SharedPreferences */
    private static final String MAP_PREFS_NAME = "map_settings";

    /** Ключ пакета карты */
    private static final String KEY_MAP_PACKAGE = "float_map_package";

    /** Режим «картинка в картинке» (PiP) */
    private static final String KEY_MAP_PIP_MODE = "map_pip_mode";

    /** Пользовательские параметры окна карты */
    private static final String KEY_MAP_CUSTOM_TOP = "map_custom_top";
    private static final String KEY_MAP_CUSTOM_LEFT = "map_custom_left";
    private static final String KEY_MAP_CUSTOM_WIDTH = "map_custom_width";
    private static final String KEY_MAP_CUSTOM_HEIGHT = "map_custom_height";
    private static final String KEY_MAP_CUSTOM_CORNER = "map_custom_corner";
    private static final String KEY_MAP_CUSTOM_ENABLED = "map_custom_enabled";

    private static final String KEY_MUSIC_CUSTOM_TOP = "music_custom_top";
    private static final String KEY_MUSIC_CUSTOM_LEFT = "music_custom_left";
    private static final String KEY_MUSIC_CUSTOM_WIDTH = "music_custom_width";
    private static final String KEY_MUSIC_CUSTOM_HEIGHT = "music_custom_height";
    private static final String KEY_MUSIC_CUSTOM_CORNER = "music_custom_corner";
    private static final String KEY_MUSIC_CUSTOM_ENABLED = "music_custom_enabled";

    /** Broadcast показа плавающего окна AutoNavi */
    private static final String ACTION_SHOW_MAP = "com.autonavi.plus.showmap";
    
    /** Broadcast закрытия плавающего окна AutoNavi */
    private static final String ACTION_CLOSE_MAP = "com.autonavi.plus.closemap";

    /** Проверка, является ли пакет навигатором AutoNavi */
    public static boolean isAutoNaviPackage(String pkg) {
        return pkg != null && pkg.startsWith("com.autonavi.");
    }

    /**
     * Получить пакет выбранного навигатора; если не задан вручную, ищет установленный в Беларуси навигатор.
     */
    public static String getMapPackage(Context context) {
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.contains(KEY_MAP_PACKAGE)) {
            String saved = prefs.getString(KEY_MAP_PACKAGE, "");
            if (saved != null && !saved.isEmpty()) {
                return saved;
            }
        }
        android.content.pm.PackageManager pm = context.getPackageManager();
        for (String pkg : BELARUS_MAP_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (Exception ignored) {
            }
        }
        return DEFAULT_MAP_PACKAGE;
    }

    /**
     * Сохраняет имя пакета плавающей карты
     *
     * @param context     контекст
     * @param packageName имя пакета навигатора
     */
    public static void setMapPackage(Context context, String packageName) {
        context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MAP_PACKAGE, packageName)
                .apply();
    }

    /**
     * Проверяет, включён ли режим PiP для карты
     *
     * @param context контекст
     * @return true = малое окно PiP, false = большая плавающая панель (по умолчанию)
     */
    public static boolean isMapPipMode(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MAP_PIP_MODE, false);
    }

    /**
     * Сохраняет настройку режима PiP для карты
     *
     * @param context   контекст
     * @param isPipMode true = окно PiP, false = плавающая панель
     */
    public static void setMapPipMode(Context context, boolean isPipMode) {
        context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MAP_PIP_MODE, isPipMode)
                .apply();
    }

    // ==================== Настройка окна плавающей карты ====================

    /** Снимок пользовательских параметров плавающего окна */
    public static final class MapCustomize {
        public boolean enabled;
        public int topDp;
        public int leftDp;
        public int widthDp;
        public int heightDp;
        public int cornerDp;

        public MapCustomize(boolean enabled, int topDp, int leftDp,
                            int widthDp, int heightDp, int cornerDp) {
            this.enabled = enabled;
            this.topDp = topDp;
            this.leftDp = leftDp;
            this.widthDp = widthDp;
            this.heightDp = heightDp;
            this.cornerDp = cornerDp;
        }
    }

    /**
     * Вычисляет параметры по умолчанию (по размерам экрана и базовой логике showAmapFloatMap)
     * для сброса и начального значения предпросмотра.
     */
    public static MapCustomize getDefaultCustomize(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        int systemStatusBarPx = getSystemStatusBarHeightPx(context);

        int topPx = systemStatusBarPx + (int) (16 * density);
        int leftPx = (int) (20 * density);
        int musicCardWidthPx = (int) (300 * density);
        int gapPx = (int) (8 * density);
        int rightPaddingPx = (int) (16 * density);
        int widthPx = screenWidth - leftPx - musicCardWidthPx - gapPx - rightPaddingPx;
        int heightPx = (int) (screenHeight * 0.68f);

        return new MapCustomize(
                true,
                Math.round(topPx / density),
                Math.round(leftPx / density),
                Math.round(widthPx / density),
                Math.round(heightPx / density),
                16
        );
    }

    /** Читает пользовательские параметры окна карты (при выкл. возвращает значения по умолчанию с enabled=false) */
    public static MapCustomize getMapCustomize(Context context) {
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_MAP_CUSTOM_ENABLED, false);
        MapCustomize defaults = getDefaultCustomize(context);
        if (!enabled) {
            return defaults;
        }
        return new MapCustomize(
                true,
                prefs.getInt(KEY_MAP_CUSTOM_TOP, defaults.topDp),
                prefs.getInt(KEY_MAP_CUSTOM_LEFT, defaults.leftDp),
                prefs.getInt(KEY_MAP_CUSTOM_WIDTH, defaults.widthDp),
                prefs.getInt(KEY_MAP_CUSTOM_HEIGHT, defaults.heightDp),
                prefs.getInt(KEY_MAP_CUSTOM_CORNER, defaults.cornerDp)
        );
    }

    /** Сохраняет пользовательские параметры окна карты и включает режим */
    public static void setMapCustomize(Context context, MapCustomize value) {
        context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MAP_CUSTOM_ENABLED, value.enabled)
                .putInt(KEY_MAP_CUSTOM_TOP, value.topDp)
                .putInt(KEY_MAP_CUSTOM_LEFT, value.leftDp)
                .putInt(KEY_MAP_CUSTOM_WIDTH, value.widthDp)
                .putInt(KEY_MAP_CUSTOM_HEIGHT, value.heightDp)
                .putInt(KEY_MAP_CUSTOM_CORNER, value.cornerDp)
                .apply();
    }

    /** Включена ли настройка окна карты (или есть отличия от значений по умолчанию) */
    public static boolean isMapCustomizeEnabled(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MAP_CUSTOM_ENABLED, false);
    }

    // ==================== Настройка музыкальной карточки (нативная View) ====================

    /**
     * Позиция и размеры музыкальной карточки по умолчанию (dp).
     *
     * В activity_main.xml у music_player_card:
     *   - width = 300dp (@dimen/music_card_width)
     *   - height = match_parent (на всю высоту экрана)
     *   - gravity = end|center_vertical, marginEnd = 16dp -> left = экран - 16dp - 300dp
     *   - без marginTop, top = 0
     */
    public static MapCustomize getDefaultMusicCustomize(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        int musicCardWidthPx = (int) (300 * density);

        int rightPaddingPx = (int) (16 * density);
        int leftPx = screenWidth - rightPaddingPx - musicCardWidthPx;

        // Нативная карточка с height=match_parent и без marginTop занимает всю высоту экрана
        int heightPx = screenHeight;
        int topPx = 0;

        return new MapCustomize(
                true,
                Math.round(topPx / density),
                Math.round(leftPx / density),
                Math.round(musicCardWidthPx / density),
                Math.round(heightPx / density),
                16   // Стандартное скругление card_background_transparent_rounded — 16dp
        );
    }

    /** Читает пользовательские параметры музыкальной карточки */
    public static MapCustomize getMusicCustomize(Context context) {
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_MUSIC_CUSTOM_ENABLED, false);
        MapCustomize defaults = getDefaultMusicCustomize(context);
        if (!enabled) {
            return defaults;
        }
        return new MapCustomize(
                true,
                prefs.getInt(KEY_MUSIC_CUSTOM_TOP, defaults.topDp),
                prefs.getInt(KEY_MUSIC_CUSTOM_LEFT, defaults.leftDp),
                prefs.getInt(KEY_MUSIC_CUSTOM_WIDTH, defaults.widthDp),
                prefs.getInt(KEY_MUSIC_CUSTOM_HEIGHT, defaults.heightDp),
                prefs.getInt(KEY_MUSIC_CUSTOM_CORNER, defaults.cornerDp)
        );
    }

    /** Сохраняет пользовательские параметры музыкальной карточки и включает режим */
    public static void setMusicCustomize(Context context, MapCustomize value) {
        context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MUSIC_CUSTOM_ENABLED, value.enabled)
                .putInt(KEY_MUSIC_CUSTOM_TOP, value.topDp)
                .putInt(KEY_MUSIC_CUSTOM_LEFT, value.leftDp)
                .putInt(KEY_MUSIC_CUSTOM_WIDTH, value.widthDp)
                .putInt(KEY_MUSIC_CUSTOM_HEIGHT, value.heightDp)
                .putInt(KEY_MUSIC_CUSTOM_CORNER, value.cornerDp)
                .apply();
    }

    /** Включена ли настройка музыкальной карточки */
    public static boolean isMusicCustomizeEnabled(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MUSIC_CUSTOM_ENABLED, false);
    }

    /**
     * Вычисляет реальный прямоугольник плавающей карты в пикселях (x, y, w, h).
     * Правила обрезки совпадают с {@link #showAmapFloatMap(Context)},
     * чтобы рамка предпросмотра точно совпадала с реальным окном.
     */
    public static int[] getMapFloatRect(Context context, MapCustomize c) {
        android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float density = dm.density;
        int screenWidth = dm.widthPixels;
        int screenHeight = dm.heightPixels;

        int minMargin = (int) (8 * density);
        int x = Math.max(minMargin, Math.round(c.leftDp * density));
        int y = Math.max(getSystemStatusBarHeightPx(context) + minMargin,
                Math.round(c.topDp * density));
        int width = Math.min(screenWidth - x - minMargin,
                Math.max((int) (200 * density), Math.round(c.widthDp * density)));
        int height = Math.min(screenHeight - y - minMargin,
                Math.max((int) (150 * density), Math.round(c.heightDp * density)));
        return new int[]{x, y, Math.max(1, width), Math.max(1, height)};
    }

    /**
     * Вычисляет реальный прямоугольник музыкальной карточки в пикселях (x, y, w, h).
     * Совпадает с правилами позиционирования в MainActivity#applyMusicCardCustomize.
     */
    public static int[] getMusicCardRect(Context context, MapCustomize c) {
        android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float density = dm.density;
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;

        // Допускаем прижатие к краю: стандартная карточка начинается с top=0 и высотой экрана,
        // дополнительный отступ 8dp здесь сломал бы совпадение рамки с карточкой.
        int widthPx = Math.max((int) (100 * density),
                Math.min(screenW, (int) (c.widthDp * density)));
        int heightPx = Math.max((int) (80 * density),
                Math.min(screenH, (int) (c.heightDp * density)));
        int leftPx = Math.max(0,
                Math.min(screenW - widthPx, (int) (c.leftDp * density)));
        int topPx = Math.max(0,
                Math.min(screenH - heightPx, (int) (c.topDp * density)));
        return new int[]{leftPx, topPx, widthPx, heightPx};
    }

    /**
     * Вычисляет прямоугольник окна PiP в пикселях (x, y, w, h) в пределах экрана.
     * Совпадает с MainActivity#customizeToPipRect,
     * чтобы рамка предпросмотра точно совпадала с окном PiP.
     */
    public static int[] getPipRect(Context context, MapCustomize c) {
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float density = metrics.density;
        int screenWidth = metrics.widthPixels;
        int screenHeight = metrics.heightPixels;
        int x = Math.max(0, Math.min(Math.round(c.leftDp * density), screenWidth));
        int y = Math.max(0, Math.min(Math.round(c.topDp * density), screenHeight));
        int width = Math.max(1, Math.min(Math.round(c.widthDp * density), screenWidth - x));
        int height = Math.max(1, Math.min(Math.round(c.heightDp * density), screenHeight - y));
        return new int[]{x, y, width, height};
    }

    // ==================== Настройка окон PiP (карта / музыка) ====================
    // Окна PiP в PipDisplayManager отображаются в пиксельных координатах;
    // настройки хранятся в dp и пересчитываются с перекрытием пропорций по умолчанию.

    private static final String KEY_MAP_PIP_CUSTOM_ENABLED = "map_pip_custom_enabled";
    private static final String KEY_MAP_PIP_CUSTOM_TOP = "map_pip_custom_top";
    private static final String KEY_MAP_PIP_CUSTOM_LEFT = "map_pip_custom_left";
    private static final String KEY_MAP_PIP_CUSTOM_WIDTH = "map_pip_custom_width";
    private static final String KEY_MAP_PIP_CUSTOM_HEIGHT = "map_pip_custom_height";

    private static final String KEY_MUSIC_PIP_CUSTOM_ENABLED = "music_pip_custom_enabled";
    private static final String KEY_MUSIC_PIP_CUSTOM_TOP = "music_pip_custom_top";
    private static final String KEY_MUSIC_PIP_CUSTOM_LEFT = "music_pip_custom_left";
    private static final String KEY_MUSIC_PIP_CUSTOM_WIDTH = "music_pip_custom_width";
    private static final String KEY_MUSIC_PIP_CUSTOM_HEIGHT = "music_pip_custom_height";

    /**
     * Окно PiP карты по умолчанию (dp), соответствует пропорциям MAP_PIP_RECT в MainActivity:
     * x=30/2560, y=75/1440, w=1723/2560, h=999/1440
     */
    public static MapCustomize getDefaultMapPipCustomize(Context context) {
        return ratioToCustomize(context, 30f / 2560f, 75f / 1440f, 1723f / 2560f, 999f / 1440f);
    }

    /**
     * Окно PiP музыки по умолчанию (dp), соответствует пропорциям MUSIC_PIP_RECT в MainActivity:
     * x=1812/2560, y=74/1440, w=716/2560, h=996/1440
     */
    public static MapCustomize getDefaultMusicPipCustomize(Context context) {
        return ratioToCustomize(context, 1812f / 2560f, 74f / 1440f, 716f / 2560f, 996f / 1440f);
    }

    private static MapCustomize ratioToCustomize(Context context, float leftRatio, float topRatio,
                                                 float widthRatio, float heightRatio) {
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        return new MapCustomize(
                true,
                Math.round(topRatio * screenHeight / density),
                Math.round(leftRatio * screenWidth / density),
                Math.round(widthRatio * screenWidth / density),
                Math.round(heightRatio * screenHeight / density),
                16
        );
    }

    /** Читает пользовательские параметры PiP карты */
    public static MapCustomize getMapPipCustomize(Context context) {
        return getPipCustomize(context, getDefaultMapPipCustomize(context),
                KEY_MAP_PIP_CUSTOM_ENABLED, KEY_MAP_PIP_CUSTOM_TOP, KEY_MAP_PIP_CUSTOM_LEFT,
                KEY_MAP_PIP_CUSTOM_WIDTH, KEY_MAP_PIP_CUSTOM_HEIGHT);
    }

    /** Сохраняет пользовательские параметры PiP карты и включает режим */
    public static void setMapPipCustomize(Context context, MapCustomize value) {
        setPipCustomize(context, value, KEY_MAP_PIP_CUSTOM_ENABLED, KEY_MAP_PIP_CUSTOM_TOP,
                KEY_MAP_PIP_CUSTOM_LEFT, KEY_MAP_PIP_CUSTOM_WIDTH, KEY_MAP_PIP_CUSTOM_HEIGHT);
    }

    /** Включена ли настройка PiP карты */
    public static boolean isMapPipCustomizeEnabled(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MAP_PIP_CUSTOM_ENABLED, false);
    }

    /** Читает пользовательские параметры PiP музыки */
    public static MapCustomize getMusicPipCustomize(Context context) {
        return getPipCustomize(context, getDefaultMusicPipCustomize(context),
                KEY_MUSIC_PIP_CUSTOM_ENABLED, KEY_MUSIC_PIP_CUSTOM_TOP, KEY_MUSIC_PIP_CUSTOM_LEFT,
                KEY_MUSIC_PIP_CUSTOM_WIDTH, KEY_MUSIC_PIP_CUSTOM_HEIGHT);
    }

    /** Сохраняет пользовательские параметры PiP музыки и включает режим */
    public static void setMusicPipCustomize(Context context, MapCustomize value) {
        setPipCustomize(context, value, KEY_MUSIC_PIP_CUSTOM_ENABLED, KEY_MUSIC_PIP_CUSTOM_TOP,
                KEY_MUSIC_PIP_CUSTOM_LEFT, KEY_MUSIC_PIP_CUSTOM_WIDTH, KEY_MUSIC_PIP_CUSTOM_HEIGHT);
    }

    /** Включена ли настройка PiP музыки */
    public static boolean isMusicPipCustomizeEnabled(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MUSIC_PIP_CUSTOM_ENABLED, false);
    }

    private static MapCustomize getPipCustomize(Context context, MapCustomize defaults,
                                                String keyEnabled, String keyTop, String keyLeft,
                                                String keyWidth, String keyHeight) {
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(keyEnabled, false)) {
            return defaults;
        }
        return new MapCustomize(
                true,
                prefs.getInt(keyTop, defaults.topDp),
                prefs.getInt(keyLeft, defaults.leftDp),
                prefs.getInt(keyWidth, defaults.widthDp),
                prefs.getInt(keyHeight, defaults.heightDp),
                defaults.cornerDp
        );
    }

    private static void setPipCustomize(Context context, MapCustomize value,
                                        String keyEnabled, String keyTop, String keyLeft,
                                        String keyWidth, String keyHeight) {
        context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(keyEnabled, value.enabled)
                .putInt(keyTop, value.topDp)
                .putInt(keyLeft, value.leftDp)
                .putInt(keyWidth, value.widthDp)
                .putInt(keyHeight, value.heightDp)
                .apply();
    }

    /** Отображается ли сейчас плавающее окно навигатора (под управлением лаунчера) */
    private static boolean isAmapFloatShowing = false;

    /** Включил ли пользователь плавающую карту (для автовосстановления при возврате на стол) */
    private static boolean isAmapFloatEnabled = false;

    /**
     * Проверка разрешения на показ поверх других приложений
     *
     * На Android 6.0+ требуется ручное подтверждение пользователя
     *
     * @param context контекст
     * @return true при наличии разрешения, иначе false
     */
    public static boolean hasOverlayPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean hasPermission = Settings.canDrawOverlays(context);
            Log.i(TAG, "Разрешение наложения окон: " + (hasPermission ? "предоставлено" : "не предоставлено"));
            return hasPermission;
        }
        return true;
    }

    public static void requestOverlayPermission(Activity activity) {
        if (!hasOverlayPermission(activity)) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            intent.setData(Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
            Log.i(TAG, "Открыты настройки разрешения наложения окон");
        } else {
            Log.i(TAG, "Разрешение наложения окон уже предоставлено");
        }
    }

    public static void showAmapFloatMap(Context context, int x, int y, int width, int height) {
        String mapPkg = getMapPackage(context);
        Log.i(TAG, "[Плавающая карта] Показ: pkg=" + mapPkg + " x=" + x + ", y=" + y
                + ", width=" + width + ", height=" + height);
        
        try {
            if (isAutoNaviPackage(mapPkg)) {
                Intent intent = new Intent(ACTION_SHOW_MAP);
                intent.setPackage(mapPkg);
                intent.putExtra("x", x);
                intent.putExtra("y", y);
                intent.putExtra("w", x + width);
                intent.putExtra("h", y + height);
                context.sendBroadcast(intent);
                isAmapFloatShowing = true;
                isAmapFloatEnabled = true;
                Log.i(TAG, "[Плавающая карта] Broadcast показа AutoNavi отправлен");
            } else {
                Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage(mapPkg);
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(launchIntent);
                    isAmapFloatShowing = true;
                    isAmapFloatEnabled = true;
                    Log.i(TAG, "[Плавающая карта] Запущен навигатор: " + mapPkg);
                } else {
                    Log.w(TAG, "[Плавающая карта] Навигатор не найден: " + mapPkg);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "[Плавающая карта] Ошибка показа карты: " + e.getMessage());
        }
    }

    /**
     * Показать плавающее окно навигатора в позиции по умолчанию
     *
     * Выбор режима отображения по настройкам:
     *   - Плавающая карта: крупная панель в левой части экрана
     *   - Режим PiP: компактное окно в правом верхнем углу
     *
     * @param context контекст
     */
    public static void showAmapFloatMap(Context context) {
        if (isMapPipMode(context)) {
            showAmapPipMap(context);
            return;
        }

        float density = context.getResources().getDisplayMetrics().density;

        // Режим большой плавающей панели: при включении приоритет у пользовательских параметров
        if (isMapCustomizeEnabled(context)) {
            MapCustomize c = getMapCustomize(context);
            // Безопасные минимумы: ширина >= 200dp, высота >= 150dp, в пределах экрана
            int[] rect = getMapFloatRect(context, c);

            Log.i(TAG, "[Плавающее окно] Используются пользовательские параметры: top=" + c.topDp + "dp, left=" + c.leftDp
                    + "dp, " + c.widthDp + "x" + c.heightDp + "dp, corner=" + c.cornerDp + "dp");
            showAmapFloatMap(context, rect[0], rect[1], rect[2], rect[3]);
            return;
        }

        // По умолчанию: расчёт стандартной позиции
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;

        // Отступ сверху = реальная высота statusBar (системная шторка может иметь нестандартную высоту)
        int systemStatusBarPx = getSystemStatusBarHeightPx(context);

        // Размеры выровнены под область навигационной карточки:
        //   - Сверху = statusBar + centerArea_marginTop (8dp)
        //   - Высота = 70% экрана (не заходит на нижнюю панель)
        //   - Слева = centerArea_padding_h (16dp)
        //   - Справа выровнено до музыкальной карточки (300dp): ширина = экран - левый отступ - 300dp - зазор 8dp - правый отступ 16dp
        int topMarginPx = systemStatusBarPx + (int) (16 * density);
        int y = topMarginPx;
        int x = (int) (20 * density);                              // Левый отступ 16dp
        int musicCardWidthPx = (int) (300 * density);              // Ширина музыкальной карточки 300dp
        int gapPx = (int) (8 * density);                           // Зазор между карточками 8dp
        int rightPaddingPx = (int) (16 * density);                 // Правый отступ 16dp
        int width = screenWidth - x - musicCardWidthPx - gapPx - rightPaddingPx;
        int height = (int) (screenHeight * 0.68f);                 // 70% высоты экрана (компактный размер)

        showAmapFloatMap(context, x, y, width, height);
    }

    /**
     * Показать малое окно PiP навигатора AutoNavi
     *
     * Формат 16:9 шириной ~40% экрана в правом верхнем углу
     *
     * @param context контекст
     */
    public static void showAmapPipMap(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;

        int width = (int) (screenWidth * 0.40f);
        int height = (int) (width * 9f / 16f);
        int marginPx = (int) (16 * density);
        int x = screenWidth - width - marginPx;
        int y = getSystemStatusBarHeightPx(context) + marginPx;

        // Ширина и высота пересчитываются в координаты правого/нижнего края для AutoNavi
        showAmapFloatMap(context, x, y, width, height);
    }

    /**
     * Возвращает высоту системного statusBar (в пикселях). Использует системный ресурс
     * status_bar_height, при ошибке — запасные 24dp.
     */
    private static int getSystemStatusBarHeightPx(Context context) {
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
     * @param context контекст
     * @param xPercent      координата X в % (0-100)
     * @param yPercent      координата Y в % (0-100)
     * @param widthPercent  ширина в % (0-100)
     * @param heightPercent высота в % (0-100)
     */
    public static void showAmapFloatMapPercent(Context context, int xPercent, int yPercent, 
                                            int widthPercent, int heightPercent) {
        // Получение размеров экрана
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        
        int x = (screenWidth * xPercent) / 100;
        int y = (screenHeight * yPercent) / 100;
        int width = (screenWidth * widthPercent) / 100;
        int height = (screenHeight * heightPercent) / 100;
        
        showAmapFloatMap(context, x, y, width, height);
    }

    /**
     * Скрыть плавающее окно навигатора (по действию пользователя)
     *
     * Отправляет broadcast закрытия окна и сбрасывает флаг активности,
     * чтобы окно не открывалось само при возврате на рабочий стол.
     *
     * @param context контекст
     */
    public static void hideAmapFloatMap(Context context) {
        String mapPkg = getMapPackage(context);
        Log.i(TAG, "[Плавающая карта] Закрытие пользователем: " + mapPkg);
        
        try {
            if (isAutoNaviPackage(mapPkg)) {
                Intent intent = new Intent(ACTION_CLOSE_MAP);
                intent.setPackage(mapPkg);
                context.sendBroadcast(intent);
            }
            isAmapFloatShowing = false;
            isAmapFloatEnabled = false;
            Log.i(TAG, "[Плавающая карта] Плавающая карта закрыта");
        } catch (Exception e) {
            Log.e(TAG, "[Плавающая карта] Ошибка закрытия: " + e.getMessage());
        }
    }

    public static void pauseAmapFloatMap(Context context) {
        if (!isAmapFloatEnabled) {
            return;
        }
        if (!isAmapFloatShowing) {
            return;
        }
        String mapPkg = getMapPackage(context);
        if (!isAutoNaviPackage(mapPkg)) {
            isAmapFloatShowing = false;
            return;
        }
        Log.i(TAG, "[Плавающая карта] Скрытие при уходе в фон");
        
        try {
            Intent intent = new Intent(ACTION_CLOSE_MAP);
            intent.setPackage(mapPkg);
            context.sendBroadcast(intent);
            isAmapFloatShowing = false;
        } catch (Exception e) {
            Log.e(TAG, "[Плавающая карта] Ошибка скрытия: " + e.getMessage());
        }
    }

    public static void resumeAmapFloatMap(Context context) {
        if (!isAmapFloatEnabled || isAmapFloatShowing) {
            return;
        }
        String mapPkg = getMapPackage(context);
        if (!isAutoNaviPackage(mapPkg)) {
            return;
        }
        Log.i(TAG, "[Плавающая карта] Восстановление на рабочем столе");
        showAmapFloatMap(context);
    }

    /**
     * Включена ли у пользователя функция плавающей карты
     *
     * @return true если включена пользователем
     */
    public static boolean isAmapFloatEnabled() {
        return isAmapFloatEnabled;
    }

    /**
     * Переключить видимость плавающего окна навигатора
     *
     * @param context контекст
     * @param currentlyShowing отображается ли окно сейчас
     */
    public static void toggleAmapFloatMap(Context context, boolean currentlyShowing) {
        if (currentlyShowing) {
            hideAmapFloatMap(context);
        } else {
            showAmapFloatMap(context);
        }
    }

    /**
     * Переключить видимость плавающего окна навигатора по внутреннему состоянию
     *
     * @param context контекст
     */
    public static void toggleAmapFloatMap(Context context) {
        toggleAmapFloatMap(context, isAmapFloatShowing);
    }

    /**
     * Проверка, отображается ли сейчас плавающее окно навигатора
     *
     * Примечание: отражает состояние, управляемое через showAmapFloatMap / hideAmapFloatMap,
     * а не внутреннее состояние самого приложения навигатора.
     *
     * @return true если отображается
     */
    public static boolean isAmapFloatShowing() {
        return isAmapFloatShowing;
    }

    /**
     * Проверить, установлен ли AutoNavi (Amap)
     *
     * @param context контекст
     * @return true если установлен, иначе false
     */
    public static boolean isAmapInstalled(Context context) {
        String mapPackage = getMapPackage(context);
        try {
            context.getPackageManager().getPackageInfo(mapPackage, 0);
            Log.i(TAG, "[Плавающая карта] Навигатор установлен: " + mapPackage);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "[Плавающая карта] Навигатор не установлен: " + mapPackage);
            return false;
        }
    }

    // ==================== Управление службой собственного плавающего окна ====================

    // ==================== Управление плавающим окном через FloatAmapCornerWindow ====================

    /**
     * Показать собственное угловое плавающее окно
     *
     * Реализация плавающего окна через FloatAmapCornerWindow
     *
     * @param context контекст
     * @param x      координата X
     * @param y      координата Y
     * @param width  ширина
     * @param height высота
     */
    public static void showCustomFloatWindow(Context context, int x, int y, int width, int height) {
        Log.i(TAG, "[Плавающее окно] Показ: x=" + x + ", y=" + y
                + ", width=" + width + ", height=" + height);

        try {
            FloatAmapCornerWindow window = FloatAmapCornerWindow.getInstance(context);
            window.show(context, x, y, width, height);
            Log.i(TAG, "[Плавающее окно] Окно отображено");
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка показа: " + e.getMessage());
        }
    }

    public static void showCustomFloatWindow(Context context) {
        showCustomFloatWindow(context, -1, -1, -1, -1);
    }

    public static void hideCustomFloatWindow(Context context) {
        Log.i(TAG, "[Плавающее окно] Скрытие");

        try {
            FloatAmapCornerWindow window = FloatAmapCornerWindow.getInstance(context);
            window.hide();
            Log.i(TAG, "[Плавающее окно] Окно скрыто");
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка скрытия: " + e.getMessage());
        }
    }

    public static void updateCustomFloatPosition(Context context, int x, int y) {
        try {
            FloatAmapCornerWindow window = FloatAmapCornerWindow.getInstance(context);
            window.updatePosition(x, y);
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка обновления позиции: " + e.getMessage());
        }
    }

    public static void updateCustomFloatSize(Context context, int width, int height) {
        try {
            FloatAmapCornerWindow window = FloatAmapCornerWindow.getInstance(context);
            window.updateSize(width, height);
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка обновления размера: " + e.getMessage());
        }
    }

    public static void showCustomFloatControlPoints(Context context) {
        try {
            FloatAmapCornerWindow window = FloatAmapCornerWindow.getInstance(context);
            window.showControlPoints();
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка показа маркеров: " + e.getMessage());
        }
    }

    public static void hideCustomFloatControlPoints(Context context) {
        try {
            FloatAmapCornerWindow window = FloatAmapCornerWindow.getInstance(context);
            window.hideControlPoints();
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка скрытия маркеров: " + e.getMessage());
        }
    }

    public static boolean isCustomFloatWindowShowing(Context context) {
        try {
            FloatAmapCornerWindow window = FloatAmapCornerWindow.getInstance(context);
            return window.isShowing();
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка проверки состояния: " + e.getMessage());
            return false;
        }
    }

    public static void destroyCustomFloatWindow() {
        FloatAmapCornerWindow.destroy();
    }

    public static void startService(Context context) {
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(SERVICE_PACKAGE, SERVICE_CLASS));
        
        try {
            context.startService(intent);
            Log.i(TAG, "Служба плавающей карты запущена");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка запуска службы плавающей карты: " + e.getMessage());
        }
    }

    public static void stopService(Context context) {
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(SERVICE_PACKAGE, SERVICE_CLASS));
        
        try {
            context.stopService(intent);
            Log.i(TAG, "Служба плавающей карты остановлена");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка остановки службы плавающей карты: " + e.getMessage());
        }
    }

    public static void show(Context context) {
        Intent intent = new Intent(context, FloatingMapService.class);
        intent.putExtra("command", "show");
        context.startService(intent);
    }

    public static void hide(Context context) {
        Intent intent = new Intent(context, FloatingMapService.class);
        intent.putExtra("command", "hide");
        context.startService(intent);
    }

    public static void toggle(Context context) {
        Intent intent = new Intent(context, FloatingMapService.class);
        intent.putExtra("command", "toggle");
        context.startService(intent);
    }

    public static void updateMap(Context context) {
        Intent intent = new Intent(context, FloatingMapService.class);
        intent.putExtra("command", "update_map");
        context.startService(intent);
    }

    public static void showWithParams(Context context, int x, int y, int width, int height) {
        Intent intent = new Intent(context, FloatingMapService.class);
        intent.putExtra("command", "show");
        intent.putExtra("x", x);
        intent.putExtra("y", y);
        intent.putExtra("width", width);
        intent.putExtra("height", height);
        context.startService(intent);
    }
}
