package cn.youth996.ui.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Настройки верхней строки состояния (единые для рабочего стола и глобальной панели):
 *   - отображение штатных элементов (голос, передачи, батарея, остров музыки, Wi-Fi, BT, 4G, DVR, часы)
 *   - список цифровых параметров телеметрии BYD из техпанели/пушей
 *   - компактность и размер шрифта телеметрии в верхней панели
 */
public final class StatusBarPreferences {

    private static final String PREFS_NAME = "status_bar_prefs";

    private static final String KEY_SHOW_VOICE = "sb_show_voice";
    private static final String KEY_SHOW_GEAR = "sb_show_gear";
    private static final String KEY_SHOW_BATTERY = "sb_show_battery";
    private static final String KEY_SHOW_ISLAND = "sb_show_island";
    private static final String KEY_SHOW_WIFI = "sb_show_wifi";
    private static final String KEY_SHOW_BLUETOOTH = "sb_show_bluetooth";
    private static final String KEY_SHOW_4G = "sb_show_4g";
    private static final String KEY_SHOW_DVR = "sb_show_dvr";
    private static final String KEY_SHOW_TIME = "sb_show_time";

    private static final String KEY_METRICS = "sb_metrics";
    private static final String KEY_SHOW_METRIC_LABELS = "sb_show_metric_labels";
    private static final String KEY_COMPACT_CHIPS = "sb_compact_chips";
    private static final String KEY_METRIC_TEXT_SP = "sb_metric_text_sp";
    private static final String KEY_STATUSBAR_ALPHA_PCT = "sb_alpha_pct";
    private static final String KEY_TASKBAR_ALPHA_PCT = "tb_alpha_pct";

    public static final int MAX_BAR_METRICS = 8;
    public static final int MIN_TEXT_SP = 10;
    public static final int DEFAULT_TEXT_SP = 12;
    public static final int MAX_TEXT_SP = 15;
    public static final int DEFAULT_BAR_ALPHA_PCT = 75;

    /** Рекомендуемый стартовый пресет для верхней панели при выборе пользователем. */
    public static final List<String> PRESET_POWER_TEMPS = Collections.unmodifiableList(Arrays.asList(
            "hv_voltage",
            "voltage_12v",
            "bat_temp_min_max",
            "inside_temp",
            "exterior_temp"
    ));

    private StatusBarPreferences() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isShowVoice(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_VOICE, true);
    }

    public static void setShowVoice(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_VOICE, v).apply();
    }

    public static boolean isShowGear(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_GEAR, true);
    }

    public static void setShowGear(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_GEAR, v).apply();
    }

    public static boolean isShowBattery(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_BATTERY, true);
    }

    public static void setShowBattery(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_BATTERY, v).apply();
    }

    public static boolean isShowIsland(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_ISLAND, true);
    }

    public static void setShowIsland(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_ISLAND, v).apply();
    }

    public static boolean isShowWifi(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_WIFI, true);
    }

    public static void setShowWifi(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_WIFI, v).apply();
    }

    public static boolean isShowBluetooth(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_BLUETOOTH, true);
    }

    public static void setShowBluetooth(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_BLUETOOTH, v).apply();
    }

    public static boolean isShow4g(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_4G, true);
    }

    public static void setShow4g(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_4G, v).apply();
    }

    public static boolean isShowDvr(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_DVR, true);
    }

    public static void setShowDvr(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_DVR, v).apply();
    }

    public static boolean isShowTime(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_TIME, true);
    }

    public static void setShowTime(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_TIME, v).apply();
    }

    public static boolean isShowMetricLabels(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_METRIC_LABELS, true);
    }

    public static void setShowMetricLabels(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_METRIC_LABELS, v).apply();
    }

    public static boolean isCompactChips(Context ctx) {
        return prefs(ctx).getBoolean(KEY_COMPACT_CHIPS, true);
    }

    public static void setCompactChips(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_COMPACT_CHIPS, v).apply();
    }

    public static int getMetricTextSp(Context ctx) {
        int val = prefs(ctx).getInt(KEY_METRIC_TEXT_SP, DEFAULT_TEXT_SP);
        return Math.max(MIN_TEXT_SP, Math.min(MAX_TEXT_SP, val));
    }

    public static void setMetricTextSp(Context ctx, int sp) {
        int clamped = Math.max(MIN_TEXT_SP, Math.min(MAX_TEXT_SP, sp));
        prefs(ctx).edit().putInt(KEY_METRIC_TEXT_SP, clamped).apply();
    }

    public static int getStatusBarAlphaPct(Context ctx) {
        int val = prefs(ctx).getInt(KEY_STATUSBAR_ALPHA_PCT, DEFAULT_BAR_ALPHA_PCT);
        return Math.max(0, Math.min(100, val));
    }

    public static void setStatusBarAlphaPct(Context ctx, int alphaPct) {
        int clamped = Math.max(0, Math.min(100, alphaPct));
        prefs(ctx).edit().putInt(KEY_STATUSBAR_ALPHA_PCT, clamped).apply();
    }

    public static int getTaskbarAlphaPct(Context ctx) {
        int val = prefs(ctx).getInt(KEY_TASKBAR_ALPHA_PCT, DEFAULT_BAR_ALPHA_PCT);
        return Math.max(0, Math.min(100, val));
    }

    public static void setTaskbarAlphaPct(Context ctx, int alphaPct) {
        int clamped = Math.max(0, Math.min(100, alphaPct));
        prefs(ctx).edit().putInt(KEY_TASKBAR_ALPHA_PCT, clamped).apply();
    }

    public static List<String> getSelectedMetrics(Context ctx) {
        String raw = prefs(ctx).getString(KEY_METRICS, "");
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String[] parts = raw.split(",");
        List<String> list = new ArrayList<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty() && !list.contains(trimmed)) {
                list.add(trimmed);
                if (list.size() >= MAX_BAR_METRICS) {
                    break;
                }
            }
        }
        return list;
    }

    public static void setSelectedMetrics(Context ctx, List<String> metricIds) {
        if (metricIds == null || metricIds.isEmpty()) {
            prefs(ctx).edit().putString(KEY_METRICS, "").apply();
            return;
        }
        List<String> capped = new ArrayList<>();
        for (String id : metricIds) {
            if (id != null && !id.trim().isEmpty() && !capped.contains(id.trim())) {
                capped.add(id.trim());
                if (capped.size() >= MAX_BAR_METRICS) {
                    break;
                }
            }
        }
        prefs(ctx).edit().putString(KEY_METRICS, TextUtils.join(",", capped)).apply();
    }

    public static void resetDefaults(Context ctx) {
        prefs(ctx).edit()
                .putBoolean(KEY_SHOW_VOICE, true)
                .putBoolean(KEY_SHOW_GEAR, true)
                .putBoolean(KEY_SHOW_BATTERY, true)
                .putBoolean(KEY_SHOW_ISLAND, true)
                .putBoolean(KEY_SHOW_WIFI, true)
                .putBoolean(KEY_SHOW_BLUETOOTH, true)
                .putBoolean(KEY_SHOW_4G, true)
                .putBoolean(KEY_SHOW_DVR, true)
                .putBoolean(KEY_SHOW_TIME, true)
                .putBoolean(KEY_SHOW_METRIC_LABELS, true)
                .putBoolean(KEY_COMPACT_CHIPS, true)
                .putInt(KEY_METRIC_TEXT_SP, DEFAULT_TEXT_SP)
                .putInt(KEY_STATUSBAR_ALPHA_PCT, DEFAULT_BAR_ALPHA_PCT)
                .putInt(KEY_TASKBAR_ALPHA_PCT, DEFAULT_BAR_ALPHA_PCT)
                .putString(KEY_METRICS, "")
                .apply();
    }

    public static int countHiddenBuiltInItems(Context ctx) {
        int hidden = 0;
        if (!isShowVoice(ctx)) hidden++;
        if (!isShowGear(ctx)) hidden++;
        if (!isShowBattery(ctx)) hidden++;
        if (!isShowIsland(ctx)) hidden++;
        if (!isShowWifi(ctx)) hidden++;
        if (!isShowBluetooth(ctx)) hidden++;
        if (!isShow4g(ctx)) hidden++;
        if (!isShowDvr(ctx)) hidden++;
        if (!isShowTime(ctx)) hidden++;
        return hidden;
    }

    public static String getSummaryText(Context ctx) {
        int hidden = countHiddenBuiltInItems(ctx);
        int metrics = getSelectedMetrics(ctx).size();
        String builtInPart = hidden == 0 ? "Все значки вкл." : ("Скрыто значков: " + hidden);
        String metricPart = metrics == 0 ? "телеметрия не выбрана" : ("телеметрия: " + metrics + " пар.");
        return builtInPart + " · " + metricPart;
    }
}
