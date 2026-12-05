package cn.youth996.ui.core;

import android.content.Context;

/**
 * 桌面卡片画中画设置
 *
 * 音乐卡片支持选择默认音乐应用，并切换为画中画窗口替代显示。
 * 地图卡片的默认应用与画中画开关沿用 {@link FloatingWindowManager}。
 * 桌面布局支持二栏（地图 + 音乐）与三栏（地图缩窄 + 第三栏应用 + 音乐）两种模式。
 */
public final class DesktopCardSettings {

    /** 二栏布局：左侧地图，右侧音乐 */
    public static final int LAYOUT_TWO_COLUMN = 0;
    /** 三栏布局：地图缩窄到左栏，中间栏显示第三栏应用 */
    public static final int LAYOUT_THREE_COLUMN = 1;

    /** 第三栏内容：应用画中画 */
    public static final int THIRD_SOURCE_APP = 0;
    /** 第三栏内容：手机投屏 */
    public static final int THIRD_SOURCE_CAST = 1;
    /** Содержимое 3-й колонки: Техпанель BYD */
    public static final int THIRD_SOURCE_TECH = 2;

    private static final String PREFS_NAME = "desktop_card_settings";
    private static final String KEY_MUSIC_PACKAGE = "music_package";
    private static final String KEY_MUSIC_PIP_MODE = "music_pip_mode";
    private static final String KEY_ONLINE_LYRICS = "online_lyrics_enabled";
    private static final String KEY_LAYOUT_MODE = "layout_mode";
    private static final String KEY_THIRD_PIP_PACKAGE = "third_pip_package";
    private static final String KEY_THIRD_PIP_MODE = "third_pip_mode";
    private static final String KEY_THIRD_SOURCE = "third_column_source";
    private static final String KEY_CAST_WIDTH = "cast_card_width";
    private static final String KEY_CAST_HEIGHT = "cast_card_height";
    private static final String KEY_CAST_X = "cast_card_x";
    private static final String KEY_CAST_Y = "cast_card_y";

    private DesktopCardSettings() {
    }

    /**
     * 获取默认音乐应用包名，未设置时返回空字符串
     */
    public static String getMusicPackage(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MUSIC_PACKAGE, "");
    }

    /**
     * 保存默认音乐应用包名
     */
    public static void setMusicPackage(Context context, String packageName) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MUSIC_PACKAGE, packageName == null ? "" : packageName)
                .apply();
    }

    /**
     * 音乐卡片是否以画中画模式显示
     */
    public static boolean isMusicPipMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MUSIC_PIP_MODE, false);
    }

    /**
     * 音乐卡片画中画模式开关
     */
    public static void setMusicPipMode(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MUSIC_PIP_MODE, enabled)
                .apply();
    }

    /**
     * 播放器不带歌词时是否允许联网匹配歌词（默认开启）
     */
    public static boolean isOnlineLyricsEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ONLINE_LYRICS, true);
    }

    /**
     * 保存联网歌词开关
     */
    public static void setOnlineLyricsEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ONLINE_LYRICS, enabled)
                .apply();
    }

    /**
     * 获取桌面布局模式：{@link #LAYOUT_TWO_COLUMN} 或 {@link #LAYOUT_THREE_COLUMN}
     */
    public static int getLayoutMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_LAYOUT_MODE, LAYOUT_TWO_COLUMN);
    }

    /**
     * 保存桌面布局模式
     */
    public static void setLayoutMode(Context context, int mode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_LAYOUT_MODE, mode)
                .apply();
    }

    /**
     * 第三栏应用包名，未选择时返回空字符串
     */
    public static String getThirdPipPackage(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_THIRD_PIP_PACKAGE, "");
    }

    /**
     * 保存第三栏应用包名
     */
    public static void setThirdPipPackage(Context context, String packageName) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THIRD_PIP_PACKAGE, packageName == null ? "" : packageName)
                .apply();
    }

    /**
     * 第三栏画中画开关（仅三栏布局生效）
     */
    public static boolean isThirdPipMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_THIRD_PIP_MODE, false);
    }

    /**
     * 保存第三栏画中画开关
     */
    public static void setThirdPipMode(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_THIRD_PIP_MODE, enabled)
                .apply();
    }

    /**
     * 第三栏内容来源：{@link #THIRD_SOURCE_APP} 或 {@link #THIRD_SOURCE_CAST}
     */
    public static int getThirdColumnSource(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_THIRD_SOURCE, THIRD_SOURCE_APP);
    }

    /**
     * 保存第三栏内容来源
     */
    public static void setThirdColumnSource(Context context, int source) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_THIRD_SOURCE, source)
                .apply();
    }

    /**
     * 三栏布局下第三栏是否为手机投屏
     */
    public static boolean isThirdCastMode(Context context) {
        return getLayoutMode(context) == LAYOUT_THREE_COLUMN
                && getThirdColumnSource(context) == THIRD_SOURCE_CAST;
    }

    /**
     * 投屏卡片用户自定义宽度（像素），0 表示未自定义
     */
    public static int getCastCardWidth(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_WIDTH, 0);
    }

    /**
     * 投屏卡片用户自定义高度（像素），0 表示未自定义
     */
    public static int getCastCardHeight(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_HEIGHT, 0);
    }

    /**
     * 保存用户拖动调整后的投屏卡片尺寸
     */
    public static void setCastCardSize(Context context, int width, int height) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_CAST_WIDTH, width)
                .putInt(KEY_CAST_HEIGHT, height)
                .apply();
    }

    /**
     * 投屏卡片用户自定义 left 位置（像素），-1 表示未自定义
     */
    public static int getCastCardX(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_X, -1);
    }

    /**
     * 投屏卡片用户自定义 top 位置（像素），-1 表示未自定义
     */
    public static int getCastCardY(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_Y, -1);
    }

    /**
     * 保存用户拖动调整后的投屏卡片位置
     */
    public static void setCastCardPosition(Context context, int x, int y) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_CAST_X, x)
                .putInt(KEY_CAST_Y, y)
                .apply();
    }
}
