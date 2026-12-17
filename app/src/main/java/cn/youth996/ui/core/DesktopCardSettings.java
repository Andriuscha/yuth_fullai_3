package cn.youth996.ui.core;

import android.content.Context;

/**
 * Настройки карточек рабочего стола и режима PiP
 *
 * Музыкальная карточка поддерживает выбор плеера и замену на окно PiP.
 * Для навигатора настройки и переключатель PiP берутся из {@link FloatingWindowManager}.
 * Поддерживаются 2-колоночный (карта + музыка) и 3-колоночный (карта + 3-я колонка + музыка) макеты.
 */
public final class DesktopCardSettings {

    /** 2 колонки: слева карта, справа музыка */
    public static final int LAYOUT_TWO_COLUMN = 0;
    /** 3 колонки: карта слева, в центре 3-е окно/карточка, справа музыка */
    public static final int LAYOUT_THREE_COLUMN = 1;

    /** Источник 3-й колонки: PiP-приложение */
    public static final int THIRD_SOURCE_APP = 0;
    /** Источник 3-й колонки: трансляция экрана телефона */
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
     * Возвращает имя пакета музыкального плеера по умолчанию (или пустую строку)
     */
    public static String getMusicPackage(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MUSIC_PACKAGE, "");
    }

    /**
     * Сохраняет имя пакета музыкального плеера по умолчанию
     */
    public static void setMusicPackage(Context context, String packageName) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MUSIC_PACKAGE, packageName == null ? "" : packageName)
                .apply();
    }

    /**
     * Включён ли режим PiP для музыкальной карточки
     */
    public static boolean isMusicPipMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MUSIC_PIP_MODE, false);
    }

    /**
     * Переключает режим PiP для музыкальной карточки
     */
    public static void setMusicPipMode(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MUSIC_PIP_MODE, enabled)
                .apply();
    }

    /**
     * Разрешён ли онлайн-поиск текстов песен, если плеер не отдаёт их сам (по умолчанию вкл.)
     */
    public static boolean isOnlineLyricsEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ONLINE_LYRICS, true);
    }

    /**
     * Сохраняет настройку онлайн-поиска текстов
     */
    public static void setOnlineLyricsEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ONLINE_LYRICS, enabled)
                .apply();
    }

    /**
     * Возвращает режим макета: {@link #LAYOUT_TWO_COLUMN} или {@link #LAYOUT_THREE_COLUMN}
     */
    public static int getLayoutMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_LAYOUT_MODE, LAYOUT_TWO_COLUMN);
    }

    /**
     * Сохраняет режим макета рабочего стола
     */
    public static void setLayoutMode(Context context, int mode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_LAYOUT_MODE, mode)
                .apply();
    }

    /**
     * Имя пакета приложения для 3-й колонки (или пустая строка)
     */
    public static String getThirdPipPackage(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_THIRD_PIP_PACKAGE, "");
    }

    /**
     * Сохраняет имя пакета для 3-й колонки
     */
    public static void setThirdPipPackage(Context context, String packageName) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THIRD_PIP_PACKAGE, packageName == null ? "" : packageName)
                .apply();
    }

    /**
     * Включён ли PiP для 3-й колонки (актуально в 3-колонном режиме)
     */
    public static boolean isThirdPipMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_THIRD_PIP_MODE, false);
    }

    /**
     * Сохраняет переключатель PiP для 3-й колонки
     */
    public static void setThirdPipMode(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_THIRD_PIP_MODE, enabled)
                .apply();
    }

    /**
     * Источник 3-й колонки: {@link #THIRD_SOURCE_APP} или {@link #THIRD_SOURCE_CAST}
     */
    public static int getThirdColumnSource(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_THIRD_SOURCE, THIRD_SOURCE_APP);
    }

    /**
     * Сохраняет источник 3-й колонки
     */
    public static void setThirdColumnSource(Context context, int source) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_THIRD_SOURCE, source)
                .apply();
    }

    /**
     * Используется ли в 3-й колонке трансляция экрана телефона
     */
    public static boolean isThirdCastMode(Context context) {
        return getLayoutMode(context) == LAYOUT_THREE_COLUMN
                && getThirdColumnSource(context) == THIRD_SOURCE_CAST;
    }

    /**
     * Пользовательская ширина карточки трансляции (px), 0 = по умолчанию
     */
    public static int getCastCardWidth(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_WIDTH, 0);
    }

    /**
     * Пользовательская высота карточки трансляции (px), 0 = по умолчанию
     */
    public static int getCastCardHeight(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_HEIGHT, 0);
    }

    /**
     * Сохраняет размер карточки трансляции после изменения перетаскиванием
     */
    public static void setCastCardSize(Context context, int width, int height) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_CAST_WIDTH, width)
                .putInt(KEY_CAST_HEIGHT, height)
                .apply();
    }

    /**
     * Пользовательская позиция left карточки трансляции (px), -1 = по умолчанию
     */
    public static int getCastCardX(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_X, -1);
    }

    /**
     * Пользовательская позиция top карточки трансляции (px), -1 = по умолчанию
     */
    public static int getCastCardY(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAST_Y, -1);
    }

    /**
     * Сохраняет позицию карточки трансляции после перетаскивания
     */
    public static void setCastCardPosition(Context context, int x, int y) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_CAST_X, x)
                .putInt(KEY_CAST_Y, y)
                .apply();
    }
}
