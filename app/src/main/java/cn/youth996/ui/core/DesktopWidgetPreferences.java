package cn.youth996.ui.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Настройки размеров, шрифта и положения блока «Часы + Дата + Погода» на рабочем столе.
 * Хранятся в общем файле {@link #PREFS_NAME} ("basic_settings") для совместимости с прежними версиями.
 */
public final class DesktopWidgetPreferences {

    public static final String PREFS_NAME = "basic_settings";

    public static final String KEY_TIME_MODE = "time_widget_mode";
    public static final String KEY_TIME_RIGHT = "time_widget_right";
    public static final String KEY_TIRE_VISIBLE = "tire_card_visible";
    public static final String KEY_WEATHER_VISIBLE = "weather_visible";

    public static final String KEY_CLOCK_SIZE_SP = "clock_size_sp";
    public static final String KEY_DATE_SIZE_SP = "date_size_sp";
    public static final String KEY_WEATHER_FORECAST_SIZE_SP = "weather_forecast_size_sp";
    public static final String KEY_WEATHER_LOCATION_SIZE_SP = "weather_location_size_sp";
    public static final String KEY_WEATHER_ICON_SIZE_DP = "weather_icon_size_dp";
    public static final String KEY_CLOCK_FONT = "clock_font";

    /** 0=слева, 1=центр, 2=справа, -1=свободная позиция */
    public static final String KEY_POS_PRESET = "widget_pos_preset";
    public static final String KEY_POS_X_PCT = "widget_pos_x_pct";
    public static final String KEY_POS_Y_PCT = "widget_pos_y_pct";

    public static final int POS_CUSTOM = -1;
    public static final int POS_LEFT = 0;
    public static final int POS_CENTER = 1;
    public static final int POS_RIGHT = 2;

    public static final int MIN_CLOCK_SP = 48;
    public static final int MAX_CLOCK_SP = 200;
    public static final int DEFAULT_CLOCK_SP = 132;

    public static final int MIN_DATE_SP = 12;
    public static final int MAX_DATE_SP = 48;
    public static final int DEFAULT_DATE_SP = 24;

    public static final int MIN_WEATHER_TEXT_SP = 12;
    public static final int MAX_WEATHER_TEXT_SP = 40;
    public static final int DEFAULT_FORECAST_SP = 20;
    public static final int DEFAULT_LOCATION_SP = 20;

    public static final int MIN_WEATHER_ICON_DP = 24;
    public static final int MAX_WEATHER_ICON_DP = 120;
    public static final int DEFAULT_WEATHER_ICON_DP = 64;

    public static final int DEFAULT_POS_X_LEFT_PCT = 6;
    public static final int DEFAULT_POS_X_CENTER_PCT = 50;
    public static final int DEFAULT_POS_X_RIGHT_PCT = 94;
    public static final int DEFAULT_POS_Y_PCT = 40;

    public static final String DEFAULT_CLOCK_FONT = "sans-serif-light";

    public static final class FontOption {
        public final String id;
        public final String title;
        public final Typeface typeface;

        FontOption(String id, String title, Typeface typeface) {
            this.id = id;
            this.title = title;
            this.typeface = typeface;
        }
    }

    private static final Map<String, FontOption> FONT_OPTIONS = new LinkedHashMap<>();

    static {
        addFont("sans-serif-thin", "Тонкий (Roboto Thin)", Typeface.create("sans-serif-thin", Typeface.NORMAL));
        addFont("sans-serif-light", "Лёгкий (по умолчанию)", Typeface.create("sans-serif-light", Typeface.NORMAL));
        addFont("sans-serif", "Обычный (Roboto)", Typeface.create("sans-serif", Typeface.NORMAL));
        addFont("sans-serif-medium", "Полужирный (Medium)", Typeface.create("sans-serif-medium", Typeface.NORMAL));
        addFont("sans-serif-bold", "Жирный (Bold)", Typeface.create("sans-serif", Typeface.BOLD));
        addFont("sans-serif-condensed", "Узкий (Condensed)", Typeface.create("sans-serif-condensed", Typeface.NORMAL));
        addFont("sans-serif-condensed-light", "Узкий тонкий", Typeface.create("sans-serif-condensed-light", Typeface.NORMAL));
        addFont("monospace", "Моноширинный (Цифровой)", Typeface.MONOSPACE);
        addFont("serif", "С засечками (Serif)", Typeface.SERIF);
    }

    private static void addFont(String id, String title, Typeface tf) {
        FONT_OPTIONS.put(id, new FontOption(id, title, tf));
    }

    private DesktopWidgetPreferences() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static FontOption[] getFontOptions() {
        return FONT_OPTIONS.values().toArray(new FontOption[0]);
    }

    public static FontOption getFontOption(String fontId) {
        if (fontId != null) {
            FontOption opt = FONT_OPTIONS.get(fontId);
            if (opt != null) {
                return opt;
            }
        }
        return FONT_OPTIONS.get(DEFAULT_CLOCK_FONT);
    }

    public static int getClockSizeSp(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_CLOCK_SIZE_SP, DEFAULT_CLOCK_SP), MIN_CLOCK_SP, MAX_CLOCK_SP);
    }

    public static void setClockSizeSp(Context ctx, int sp) {
        prefs(ctx).edit().putInt(KEY_CLOCK_SIZE_SP, clamp(sp, MIN_CLOCK_SP, MAX_CLOCK_SP)).apply();
    }

    public static int getDateSizeSp(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_DATE_SIZE_SP, DEFAULT_DATE_SP), MIN_DATE_SP, MAX_DATE_SP);
    }

    public static void setDateSizeSp(Context ctx, int sp) {
        prefs(ctx).edit().putInt(KEY_DATE_SIZE_SP, clamp(sp, MIN_DATE_SP, MAX_DATE_SP)).apply();
    }

    public static int getWeatherForecastSizeSp(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_WEATHER_FORECAST_SIZE_SP, DEFAULT_FORECAST_SP),
                MIN_WEATHER_TEXT_SP, MAX_WEATHER_TEXT_SP);
    }

    public static void setWeatherForecastSizeSp(Context ctx, int sp) {
        prefs(ctx).edit().putInt(KEY_WEATHER_FORECAST_SIZE_SP,
                clamp(sp, MIN_WEATHER_TEXT_SP, MAX_WEATHER_TEXT_SP)).apply();
    }

    public static int getWeatherLocationSizeSp(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_WEATHER_LOCATION_SIZE_SP, DEFAULT_LOCATION_SP),
                MIN_WEATHER_TEXT_SP, MAX_WEATHER_TEXT_SP);
    }

    public static void setWeatherLocationSizeSp(Context ctx, int sp) {
        prefs(ctx).edit().putInt(KEY_WEATHER_LOCATION_SIZE_SP,
                clamp(sp, MIN_WEATHER_TEXT_SP, MAX_WEATHER_TEXT_SP)).apply();
    }

    public static int getWeatherIconSizeDp(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_WEATHER_ICON_SIZE_DP, DEFAULT_WEATHER_ICON_DP),
                MIN_WEATHER_ICON_DP, MAX_WEATHER_ICON_DP);
    }

    public static void setWeatherIconSizeDp(Context ctx, int dp) {
        prefs(ctx).edit().putInt(KEY_WEATHER_ICON_SIZE_DP,
                clamp(dp, MIN_WEATHER_ICON_DP, MAX_WEATHER_ICON_DP)).apply();
    }

    public static String getClockFontId(Context ctx) {
        String id = prefs(ctx).getString(KEY_CLOCK_FONT, DEFAULT_CLOCK_FONT);
        return FONT_OPTIONS.containsKey(id) ? id : DEFAULT_CLOCK_FONT;
    }

    public static void setClockFontId(Context ctx, String fontId) {
        String safe = FONT_OPTIONS.containsKey(fontId) ? fontId : DEFAULT_CLOCK_FONT;
        prefs(ctx).edit().putString(KEY_CLOCK_FONT, safe).apply();
    }

    public static int getPositionPreset(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (p.contains(KEY_POS_PRESET)) {
            return p.getInt(KEY_POS_PRESET, POS_LEFT);
        }
        return p.getBoolean(KEY_TIME_RIGHT, false) ? POS_RIGHT : POS_LEFT;
    }

    public static void setPositionPreset(Context ctx, int preset) {
        int xPct;
        switch (preset) {
            case POS_CENTER:
                xPct = DEFAULT_POS_X_CENTER_PCT;
                break;
            case POS_RIGHT:
                xPct = DEFAULT_POS_X_RIGHT_PCT;
                break;
            case POS_LEFT:
            default:
                preset = POS_LEFT;
                xPct = DEFAULT_POS_X_LEFT_PCT;
                break;
        }
        prefs(ctx).edit()
                .putInt(KEY_POS_PRESET, preset)
                .putBoolean(KEY_TIME_RIGHT, preset == POS_RIGHT)
                .putInt(KEY_POS_X_PCT, xPct)
                .apply();
    }

    public static int getPosXPct(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (p.contains(KEY_POS_X_PCT)) {
            return clamp(p.getInt(KEY_POS_X_PCT, DEFAULT_POS_X_LEFT_PCT), 0, 100);
        }
        return p.getBoolean(KEY_TIME_RIGHT, false) ? DEFAULT_POS_X_RIGHT_PCT : DEFAULT_POS_X_LEFT_PCT;
    }

    public static int getPosYPct(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_POS_Y_PCT, DEFAULT_POS_Y_PCT), 0, 100);
    }

    public static void setCustomPositionPct(Context ctx, int xPct, int yPct) {
        prefs(ctx).edit()
                .putInt(KEY_POS_PRESET, POS_CUSTOM)
                .putInt(KEY_POS_X_PCT, clamp(xPct, 0, 100))
                .putInt(KEY_POS_Y_PCT, clamp(yPct, 0, 100))
                .apply();
    }

    public static void setPosXPct(Context ctx, int xPct) {
        prefs(ctx).edit()
                .putInt(KEY_POS_PRESET, POS_CUSTOM)
                .putInt(KEY_POS_X_PCT, clamp(xPct, 0, 100))
                .apply();
    }

    public static void setPosYPct(Context ctx, int yPct) {
        prefs(ctx).edit()
                .putInt(KEY_POS_Y_PCT, clamp(yPct, 0, 100))
                .apply();
    }

    public static void resetWidgetAppearanceAndPosition(Context ctx) {
        prefs(ctx).edit()
                .putInt(KEY_CLOCK_SIZE_SP, DEFAULT_CLOCK_SP)
                .putInt(KEY_DATE_SIZE_SP, DEFAULT_DATE_SP)
                .putInt(KEY_WEATHER_FORECAST_SIZE_SP, DEFAULT_FORECAST_SP)
                .putInt(KEY_WEATHER_LOCATION_SIZE_SP, DEFAULT_LOCATION_SP)
                .putInt(KEY_WEATHER_ICON_SIZE_DP, DEFAULT_WEATHER_ICON_DP)
                .putString(KEY_CLOCK_FONT, DEFAULT_CLOCK_FONT)
                .putInt(KEY_POS_PRESET, POS_LEFT)
                .putBoolean(KEY_TIME_RIGHT, false)
                .putInt(KEY_POS_X_PCT, DEFAULT_POS_X_LEFT_PCT)
                .putInt(KEY_POS_Y_PCT, DEFAULT_POS_Y_PCT)
                .apply();
    }

    private static int clamp(int val, int min, int max) {
        if (val < min) return min;
        return Math.min(val, max);
    }
}
