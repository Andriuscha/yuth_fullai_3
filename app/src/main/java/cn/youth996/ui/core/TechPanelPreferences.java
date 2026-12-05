package cn.youth996.ui.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Настройки окна «Техпанель BYD»:
 *   - видимость окна на рабочем столе
 *   - положение, размеры и скругление (в dp, по принципу окон музыки и навигатора)
 *   - список выбранных пользователем параметров телеметрии
 */
public final class TechPanelPreferences {

    private static final String PREFS_NAME = "tech_panel_prefs";
    private static final String KEY_VISIBLE = "tech_panel_visible";
    private static final String KEY_CUSTOM_ENABLED = "tech_custom_enabled";
    private static final String KEY_TOP_DP = "tech_top_dp";
    private static final String KEY_LEFT_DP = "tech_left_dp";
    private static final String KEY_WIDTH_DP = "tech_width_dp";
    private static final String KEY_HEIGHT_DP = "tech_height_dp";
    private static final String KEY_CORNER_DP = "tech_corner_dp";
    private static final String KEY_METRICS = "tech_panel_metrics";

    public static final int MIN_WIDTH_DP = 240;
    public static final int MIN_HEIGHT_DP = 180;

    public static final List<String> DEFAULT_METRICS = Collections.unmodifiableList(Arrays.asList(
            "soc",
            "battery_remain_kwh",
            "hv_voltage",
            "hv_current",
            "battery_power_kw",
            "cell_max_min",
            "cell_delta_mv",
            "bat_temp_min_max",
            "voltage_12v",
            "insulation_kohm",
            "instant_elec_con",
            "last50_elec_con",
            "temp_in_out",
            "tire_press_all"
    ));

    private TechPanelPreferences() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isVisible(Context ctx) {
        return prefs(ctx).getBoolean(KEY_VISIBLE, false);
    }

    public static void setVisible(Context ctx, boolean visible) {
        prefs(ctx).edit().putBoolean(KEY_VISIBLE, visible).apply();
    }

    public static boolean isCustomizeEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_CUSTOM_ENABLED, false);
    }

    /**
     * Положение и размер окна по умолчанию (по центру экрана, не перекрывая панель музыки справа).
     */
    public static FloatingWindowManager.MapCustomize getDefaultCustomize(Context ctx) {
        float density = ctx.getResources().getDisplayMetrics().density;
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int screenWDp = Math.round(screenW / density);
        int screenHDp = Math.round(screenH / density);

        int widthDp = Math.max(360, Math.min(540, Math.round(screenWDp * 0.38f)));
        int heightDp = Math.max(260, Math.min(520, Math.round(screenHDp * 0.60f)));
        int leftDp = Math.max(20, (screenWDp - 320 - widthDp) / 2);
        int topDp = Math.max(48, Math.round(screenHDp * 0.09f));
        return new FloatingWindowManager.MapCustomize(true, topDp, leftDp, widthDp, heightDp, 14);
    }

    public static FloatingWindowManager.MapCustomize getCustomize(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        FloatingWindowManager.MapCustomize def = getDefaultCustomize(ctx);
        if (!sp.getBoolean(KEY_CUSTOM_ENABLED, false)) {
            return def;
        }
        return new FloatingWindowManager.MapCustomize(
                true,
                sp.getInt(KEY_TOP_DP, def.topDp),
                sp.getInt(KEY_LEFT_DP, def.leftDp),
                sp.getInt(KEY_WIDTH_DP, def.widthDp),
                sp.getInt(KEY_HEIGHT_DP, def.heightDp),
                sp.getInt(KEY_CORNER_DP, def.cornerDp)
        );
    }

    public static void setCustomize(Context ctx, FloatingWindowManager.MapCustomize value) {
        prefs(ctx).edit()
                .putBoolean(KEY_CUSTOM_ENABLED, value.enabled)
                .putInt(KEY_TOP_DP, value.topDp)
                .putInt(KEY_LEFT_DP, value.leftDp)
                .putInt(KEY_WIDTH_DP, value.widthDp)
                .putInt(KEY_HEIGHT_DP, value.heightDp)
                .putInt(KEY_CORNER_DP, value.cornerDp)
                .apply();
    }

    /** Пиксельный прямоугольник [x, y, w, h] внутри desktop_container с безопасным ограничением границ. */
    public static int[] getWindowRectPx(Context ctx, int containerW, int containerH,
                                        FloatingWindowManager.MapCustomize c) {
        float density = ctx.getResources().getDisplayMetrics().density;
        int maxContainerW = containerW > 0 ? containerW : ctx.getResources().getDisplayMetrics().widthPixels;
        int maxContainerH = containerH > 0 ? containerH : ctx.getResources().getDisplayMetrics().heightPixels;

        int minW = Math.round(MIN_WIDTH_DP * density);
        int minH = Math.round(MIN_HEIGHT_DP * density);
        int w = Math.max(minW, Math.min(maxContainerW, Math.round(c.widthDp * density)));
        int h = Math.max(minH, Math.min(maxContainerH, Math.round(c.heightDp * density)));
        int x = Math.max(0, Math.min(maxContainerW - w, Math.round(c.leftDp * density)));
        int y = Math.max(0, Math.min(maxContainerH - h, Math.round(c.topDp * density)));
        return new int[]{x, y, w, h};
    }

    public static List<String> getSelectedMetrics(Context ctx) {
        String raw = prefs(ctx).getString(KEY_METRICS, null);
        if (raw == null) {
            return new ArrayList<>(DEFAULT_METRICS);
        }
        if (raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String[] parts = raw.split(",");
        List<String> list = new ArrayList<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty() && !list.contains(trimmed)) {
                list.add(trimmed);
            }
        }
        return list;
    }

    public static void setSelectedMetrics(Context ctx, List<String> metricIds) {
        String joined = (metricIds == null || metricIds.isEmpty()) ? "" : TextUtils.join(",", metricIds);
        prefs(ctx).edit().putString(KEY_METRICS, joined).apply();
    }
}
