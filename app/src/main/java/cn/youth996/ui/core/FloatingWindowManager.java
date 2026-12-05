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
 * 悬浮窗控制管理器
 * 
 * 功能说明：
 * 1. 提供悬浮窗服务的启动、停止和控制接口
 * 2. 处理悬浮窗权限检查和请求
 * 3. 封装Intent命令发送逻辑
 * 4. 支持通过广播命令控制高德地图悬浮窗
 * 
 * 使用方式：
 * 
 * 【方式一：使用高德地图悬浮窗（推荐）】
 * 1. 检查高德地图是否安装：FloatingWindowManager.isAmapInstalled(context)
 * 2. 显示悬浮窗：FloatingWindowManager.showAmapFloatMap(context, x, y, width, height)
 * 3. 关闭悬浮窗：FloatingWindowManager.hideAmapFloatMap(context)
 * 
 * 【方式二：使用自定义悬浮窗】
 * 1. 首先检查权限：FloatingWindowManager.hasOverlayPermission(context)
 * 2. 如无权限则请求：FloatingWindowManager.requestOverlayPermission(activity)
 * 3. 启动服务：FloatingWindowManager.startService(context)
 * 4. 控制悬浮窗：FloatingWindowManager.show(context) / hide(context) / toggle(context)
 * 
 * @author Youth Desktop Team
 */
public class FloatingWindowManager {

    private static final String TAG = "FloatingWindowManager";
    
    /** 服务包名 */
    private static final String SERVICE_PACKAGE = "cn.youth996.ui";
    
    /** 服务类名 */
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
     * 保存悬浮地图包名
     *
     * @param context     上下文对象
     * @param packageName 悬浮地图应用包名
     */
    public static void setMapPackage(Context context, String packageName) {
        context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MAP_PACKAGE, packageName)
                .apply();
    }

    /**
     * 查询是否为画中画地图模式
     *
     * @param context 上下文对象
     * @return true=画中画小窗模式，false=悬浮大面板模式（默认）
     */
    public static boolean isMapPipMode(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MAP_PIP_MODE, false);
    }

    /**
     * 保存画中画地图模式开关
     *
     * @param context    上下文对象
     * @param isPipMode  true=画中画小窗模式，false=悬浮大面板模式
     */
    public static void setMapPipMode(Context context, boolean isPipMode) {
        context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MAP_PIP_MODE, isPipMode)
                .apply();
    }

    // ==================== 悬浮地图窗口自定义 ====================

    /** 悬浮地图窗口自定义值快照 */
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
     * 计算默认值（不读 prefs，按当前屏幕尺寸 + 原有 showAmapFloatMap 默认逻辑），
     * 用于设置页"重置"和预览初始值。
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

    /** 读取悬浮地图窗口自定义值（未启用时返回默认值快照但 enabled=false） */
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

    /** 保存悬浮地图窗口自定义值并启用 */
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

    /** 是否启用了悬浮地图窗口自定义（有任何一个值与默认不同也算） */
    public static boolean isMapCustomizeEnabled(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MAP_CUSTOM_ENABLED, false);
    }

    // ==================== 音乐卡片（原生 View）窗口自定义 ====================

    /**
     * 音乐卡片默认位置/尺寸（dp）。
     *
     * 原生 activity_main.xml 里 music_player_card 是：
     *   - width = 300dp (@dimen/music_card_width)
     *   - height = match_parent（与屏幕等高）
     *   - gravity = end|center_vertical，marginEnd = 16dp → left = 屏宽 - 16dp - 300dp
     *   - 没有 marginTop，top = 0
     */
    public static MapCustomize getDefaultMusicCustomize(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        int musicCardWidthPx = (int) (300 * density);

        int rightPaddingPx = (int) (16 * density);
        int leftPx = screenWidth - rightPaddingPx - musicCardWidthPx;

        // 原生卡片 height=match_parent、无 marginTop，直接贴满整个屏幕高度
        int heightPx = screenHeight;
        int topPx = 0;

        return new MapCustomize(
                true,
                Math.round(topPx / density),
                Math.round(leftPx / density),
                Math.round(musicCardWidthPx / density),
                Math.round(heightPx / density),
                16   // 原生 card_background_transparent_rounded 默认圆角 16dp
        );
    }

    /** 读取音乐卡片自定义值（未启用时返回默认值快照，enabled=false） */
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

    /** 保存音乐卡片自定义值并启用 */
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

    /** 是否启用了音乐卡片自定义 */
    public static boolean isMusicCustomizeEnabled(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MUSIC_CUSTOM_ENABLED, false);
    }

    /**
     * 按自定义值计算悬浮地图真实窗口的像素矩形（x,y,w,h）。
     * 裁剪规则与 {@link #showAmapFloatMap(Context)} 完全一致，
     * 供设置页在调整参数时绘制"与真实窗口等大等位"的边框。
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
     * 按自定义值计算音乐卡片真实位置的像素矩形（x,y,w,h）。
     * 与 MainActivity#applyMusicCardCustomize 的定位/裁剪规则保持一致。
     */
    public static int[] getMusicCardRect(Context context, MapCustomize c) {
        android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float density = dm.density;
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;

        // 允许贴边：原生默认卡片就是 top=0、height=屏高，
        // 这里不能再额外加 8dp 边距，否则边框会和真实卡片错位。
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
     * 按自定义值计算画中画窗口的像素矩形（x,y,w,h），限制在屏幕内。
     * 与 MainActivity#customizeToPipRect 的换算规则一致，
     * 供设置页绘制"与画中画窗口等大等位"的边框。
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

    // ==================== 画中画窗口自定义（地图/音乐） ====================
    // 画中画模式下的窗口由 PipDisplayManager 以像素矩形显示，
    // 这里以 dp 保存用户自定义的位置/尺寸，换算后覆盖默认比例矩形。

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
     * 默认地图画中画窗口（dp），与 MainActivity 的 MAP_PIP_RECT 比例一致：
     * x=30/2560, y=75/1440, w=1723/2560, h=999/1440
     */
    public static MapCustomize getDefaultMapPipCustomize(Context context) {
        return ratioToCustomize(context, 30f / 2560f, 75f / 1440f, 1723f / 2560f, 999f / 1440f);
    }

    /**
     * 默认音乐画中画窗口（dp），与 MainActivity 的 MUSIC_PIP_RECT 比例一致：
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

    /** 读取地图画中画自定义值（未启用时返回默认值快照） */
    public static MapCustomize getMapPipCustomize(Context context) {
        return getPipCustomize(context, getDefaultMapPipCustomize(context),
                KEY_MAP_PIP_CUSTOM_ENABLED, KEY_MAP_PIP_CUSTOM_TOP, KEY_MAP_PIP_CUSTOM_LEFT,
                KEY_MAP_PIP_CUSTOM_WIDTH, KEY_MAP_PIP_CUSTOM_HEIGHT);
    }

    /** 保存地图画中画自定义值并启用 */
    public static void setMapPipCustomize(Context context, MapCustomize value) {
        setPipCustomize(context, value, KEY_MAP_PIP_CUSTOM_ENABLED, KEY_MAP_PIP_CUSTOM_TOP,
                KEY_MAP_PIP_CUSTOM_LEFT, KEY_MAP_PIP_CUSTOM_WIDTH, KEY_MAP_PIP_CUSTOM_HEIGHT);
    }

    /** 是否启用了地图画中画窗口自定义 */
    public static boolean isMapPipCustomizeEnabled(Context context) {
        return context.getSharedPreferences(MAP_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MAP_PIP_CUSTOM_ENABLED, false);
    }

    /** 读取音乐画中画自定义值（未启用时返回默认值快照） */
    public static MapCustomize getMusicPipCustomize(Context context) {
        return getPipCustomize(context, getDefaultMusicPipCustomize(context),
                KEY_MUSIC_PIP_CUSTOM_ENABLED, KEY_MUSIC_PIP_CUSTOM_TOP, KEY_MUSIC_PIP_CUSTOM_LEFT,
                KEY_MUSIC_PIP_CUSTOM_WIDTH, KEY_MUSIC_PIP_CUSTOM_HEIGHT);
    }

    /** 保存音乐画中画自定义值并启用 */
    public static void setMusicPipCustomize(Context context, MapCustomize value) {
        setPipCustomize(context, value, KEY_MUSIC_PIP_CUSTOM_ENABLED, KEY_MUSIC_PIP_CUSTOM_TOP,
                KEY_MUSIC_PIP_CUSTOM_LEFT, KEY_MUSIC_PIP_CUSTOM_WIDTH, KEY_MUSIC_PIP_CUSTOM_HEIGHT);
    }

    /** 是否启用了音乐画中画窗口自定义 */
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

    /** 高德悬浮窗当前是否正在显示（由本应用控制） */
    private static boolean isAmapFloatShowing = false;

    /** 用户是否开启了悬浮地图功能（用于前后台切换时自动恢复显示） */
    private static boolean isAmapFloatEnabled = false;

    /**
     * 检查是否有悬浮窗权限
     *
     * Android 6.0及以上需要用户授权
     *
     * @param context 上下文对象
     * @return true表示有权限，false表示无权限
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
     * 显示高德地图悬浮窗（使用默认位置）
     *
     * 根据设置中的模式决定显示形态：
     *   - 悬浮地图模式：屏幕左侧大面板，便于查看
     *   - 画中画模式：屏幕右上角小窗（类视频画中画样式）
     *
     * @param context 上下文对象
     */
    public static void showAmapFloatMap(Context context) {
        if (isMapPipMode(context)) {
            showAmapPipMap(context);
            return;
        }

        float density = context.getResources().getDisplayMetrics().density;

        // 悬浮大面板模式：优先使用用户自定义窗口参数（若已启用）
        if (isMapCustomizeEnabled(context)) {
            MapCustomize c = getMapCustomize(context);
            // 最小安全限制：宽度不能小于 200dp、高度不能小于 150dp、不能超出屏幕
            int[] rect = getMapFloatRect(context, c);

            Log.i(TAG, "[Плавающее окно] Используются пользовательские параметры: top=" + c.topDp + "dp, left=" + c.leftDp
                    + "dp, " + c.widthDp + "x" + c.heightDp + "dp, corner=" + c.cornerDp + "dp");
            showAmapFloatMap(context, rect[0], rect[1], rect[2], rect[3]);
            return;
        }

        // 默认（未自定义）：按原有逻辑计算位置
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;

        // 顶部留出真实 statusBar 高度（系统可能切了刘海/挖孔，固定 32dp 不准）
        int systemStatusBarPx = getSystemStatusBarHeightPx(context);

        // 尺寸与删除前的「左侧导航卡片」完全对齐：
        //   - 顶部 = statusBar(真实高度) + centerArea_marginTop(8dp)
        //   - 高度 = 屏幕 70%（比 80% 更小，避开下方 taskbar 安全区）
        //   - 左边 = centerArea_padding_h(16dp)
        //   - 右边与音乐卡(300dp)对齐：宽度 = 屏宽 - 左边 - 音乐卡(300dp) - 间隙(8dp) - 右边距(16dp)
        int topMarginPx = systemStatusBarPx + (int) (16 * density);
        int y = topMarginPx;
        int x = (int) (20 * density);                              // 16dp 左边距
        int musicCardWidthPx = (int) (300 * density);              // 音乐卡片宽度 300dp
        int gapPx = (int) (8 * density);                           // 中间间隙 8dp
        int rightPaddingPx = (int) (16 * density);                 // 右边距 16dp
        int width = screenWidth - x - musicCardWidthPx - gapPx - rightPaddingPx;
        int height = (int) (screenHeight * 0.68f);                 // 70% 屏幕高度（与原导航卡大致一致且更紧凑）

        showAmapFloatMap(context, x, y, width, height);
    }

    /**
     * 显示高德地图画中画小窗
     *
     * 类视频画中画样式：宽度约为屏宽 40%，16:9 比例，停靠在屏幕右上角
     *
     * @param context 上下文对象
     */
    public static void showAmapPipMap(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;

        int width = (int) (screenWidth * 0.40f);
        int height = (int) (width * 9f / 16f);
        int marginPx = (int) (16 * density);
        int x = screenWidth - width - marginPx;
        int y = getSystemStatusBarHeightPx(context) + marginPx;

        // 宽高由 showAmapFloatMap 内部统一换算成高德需要的右/下边缘坐标
        showAmapFloatMap(context, x, y, width, height);
    }

    /**
     * 获取系统 statusBar 高度（像素）。优先用 system 资源的 status_bar_height，
     * 失败时 fallback 到 24dp。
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
     * 显示高德地图悬浮窗（使用屏幕百分比）
     *
     * @param context        上下文对象
     * @param xPercent      X坐标百分比 (0-100)
     * @param yPercent      Y坐标百分比 (0-100)
     * @param widthPercent  宽度百分比 (0-100)
     * @param heightPercent 高度百分比 (0-100)
     */
    public static void showAmapFloatMapPercent(Context context, int xPercent, int yPercent, 
                                            int widthPercent, int heightPercent) {
        // 获取屏幕尺寸
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        
        int x = (screenWidth * xPercent) / 100;
        int y = (screenHeight * yPercent) / 100;
        int width = (screenWidth * widthPercent) / 100;
        int height = (screenHeight * heightPercent) / 100;
        
        showAmapFloatMap(context, x, y, width, height);
    }

    /**
     * 关闭高德地图悬浮窗（用户主动关闭）
     *
     * 发送广播命令给高德地图，让它关闭悬浮窗，
     * 同时标记用户已关闭悬浮地图功能，回到桌面时不会自动恢复。
     *
     * @param context 上下文对象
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
     * 查询用户是否开启了悬浮地图功能
     *
     * @return true 表示用户已开启悬浮地图
     */
    public static boolean isAmapFloatEnabled() {
        return isAmapFloatEnabled;
    }

    /**
     * 切换高德地图悬浮窗显示状态
     *
     * @param context          上下文对象
     * @param currentlyShowing 当前是否正在显示
     */
    public static void toggleAmapFloatMap(Context context, boolean currentlyShowing) {
        if (currentlyShowing) {
            hideAmapFloatMap(context);
        } else {
            showAmapFloatMap(context);
        }
    }

    /**
     * 切换高德地图悬浮窗显示状态（使用内部记录的状态）
     *
     * @param context 上下文对象
     */
    public static void toggleAmapFloatMap(Context context) {
        toggleAmapFloatMap(context, isAmapFloatShowing);
    }

    /**
     * 查询高德地图悬浮窗当前是否正在显示
     *
     * 注意：此处仅记录本应用通过 showAmapFloatMap / hideAmapFloatMap
     * 触发的状态，不代表高德地图自身悬浮窗的实时状态。
     *
     * @return true 表示正在显示
     */
    public static boolean isAmapFloatShowing() {
        return isAmapFloatShowing;
    }

    /**
     * 检查高德地图是否已安装
     *
     * @param context 上下文对象
     * @return true表示已安装，false表示未安装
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

    // ==================== 自定义悬浮窗服务控制 ====================

    // ==================== 使用 FloatAmapCornerWindow 的悬浮窗控制 ====================

    /**
     * 显示自定义悬浮窗（使用布丁UI架构）
     *
     * 使用 FloatAmapCornerWindow 实现悬浮窗
     *
     * @param context 上下文对象
     * @param x      X坐标
     * @param y      Y坐标
     * @param width  宽度
     * @param height 高度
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
