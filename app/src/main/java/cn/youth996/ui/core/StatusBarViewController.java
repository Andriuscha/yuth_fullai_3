package cn.youth996.ui.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import cn.youth996.ui.R;
import cn.youth996.ui.manager.CardManager;
import cn.youth996.ui.manager.ThemeManager;
import cn.youth996.ui.telemetry.BydMetricRegistry;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

/**
 * Общий контроллер верхней строки состояния для {@link MainActivity} (рабочий стол)
 * и {@link cn.youth996.ui.service.GlobalBarService} (поверх всех приложений).
 *
 * Управляет:
 *   1. Скрытием/показом любых штатных элементов (голос, передачи, батарея, лирика, Wi-Fi, BT, 4G, DVR, часы)
 *      без пустых зазоров при скрытии.
 *   2. Живым выводом выбранных параметров телеметрии BYD (вольтажи, температуры, токи, SOC, SOH и т.д.).
 */
public final class StatusBarViewController {

    private static final class MetricSlot {
        final BydMetricRegistry.MetricDef def;
        final TextView valueView;
        String lastText;
        int lastTone = -1;

        MetricSlot(BydMetricRegistry.MetricDef def, TextView valueView) {
            this.def = def;
            this.valueView = valueView;
        }
    }

    private final View root;
    private final boolean isOverlay;

    private final View leftGroup;
    private final View rightGroup;
    private final View voiceView;
    private final View gearView;
    private final View batteryView;
    private final View islandView;
    private final TextView islandTitleView;
    private final TextView islandLyricView;
    private final View wifiView;
    private final View bluetoothView;
    private final View signal4gView;
    private final View dvrView;
    private final View timeView;
    private final HorizontalScrollView metricsScroll;
    private final LinearLayout metricsContainer;

    private final List<MetricSlot> slots = new ArrayList<>();
    private View.OnClickListener metricsClickListener;
    private int lastAppliedIslandWidthPx = -1;

    public StatusBarViewController(View root, boolean isOverlay) {
        this.root = root;
        this.isOverlay = isOverlay;

        this.leftGroup = root != null ? root.findViewById(R.id.status_bar_left_group) : null;
        this.rightGroup = root != null ? root.findViewById(R.id.status_bar_right_group) : null;
        this.voiceView = root != null ? root.findViewById(R.id.img_voice_assistant) : null;
        this.gearView = root != null ? root.findViewById(R.id.gear_display) : null;
        this.batteryView = root != null ? root.findViewById(R.id.battery_view) : null;
        this.islandView = root != null ? root.findViewById(R.id.island_lyric_container) : null;
        this.islandTitleView = root != null ? root.findViewById(R.id.text_island_title) : null;
        this.islandLyricView = root != null ? root.findViewById(R.id.text_island_lyric) : null;
        this.wifiView = root != null ? root.findViewById(R.id.img_wifi) : null;
        this.bluetoothView = root != null ? root.findViewById(R.id.img_bluetooth) : null;
        this.signal4gView = root != null ? root.findViewById(R.id.img_4g_signal) : null;
        this.dvrView = root != null ? root.findViewById(R.id.img_driving_recorder) : null;
        this.timeView = root != null ? root.findViewById(R.id.text_time_only) : null;
        this.metricsScroll = root != null ? root.findViewById(R.id.status_bar_metrics_scroll) : null;
        this.metricsContainer = root != null ? root.findViewById(R.id.status_bar_metrics_container) : null;

        if (root != null) {
            root.addOnLayoutChangeListener((v, left, top, right, bottom,
                                            oldLeft, oldTop, oldRight, oldBottom) -> {
                if ((right - left) != (oldRight - oldLeft) && (right - left) > 0) {
                    applyFixedIslandWidth();
                }
            });
        }
    }

    public void setOnMetricsClickListener(View.OnClickListener listener) {
        this.metricsClickListener = listener;
        if (metricsContainer != null && !isOverlay) {
            metricsContainer.setOnClickListener(listener);
        }
    }

    /** Применяет видимость штатных иконок, прозрачность и перестраивает список телеметрии в верхней панели. */
    public void applyConfig() {
        if (root == null) {
            return;
        }
        Context ctx = root.getContext();
        applyStatusBarBackground(root);

        boolean showVoice = StatusBarPreferences.isShowVoice(ctx);
        boolean showGear = StatusBarPreferences.isShowGear(ctx);
        boolean showBattery = StatusBarPreferences.isShowBattery(ctx);
        boolean showIsland = StatusBarPreferences.isShowIsland(ctx);
        boolean showWifi = StatusBarPreferences.isShowWifi(ctx);
        boolean showBt = StatusBarPreferences.isShowBluetooth(ctx);
        boolean show4g = StatusBarPreferences.isShow4g(ctx);
        boolean showDvr = StatusBarPreferences.isShowDvr(ctx);
        boolean showTime = StatusBarPreferences.isShowTime(ctx);

        setVisible(voiceView, showVoice);
        setVisible(gearView, showGear);
        setVisible(batteryView, showBattery);
        if (islandView != null && !showIsland) {
            islandView.setVisibility(View.GONE);
        }

        refreshLeftGroupLayout();

        setVisible(wifiView, showWifi);
        setVisible(bluetoothView, showBt);
        setVisible(signal4gView, show4g);
        setVisible(dvrView, showDvr);
        setVisible(timeView, showTime);

        if (rightGroup != null) {
            rightGroup.setVisibility((showWifi || showBt || show4g || showDvr || showTime)
                    ? View.VISIBLE : View.GONE);
        }

        applyMarginStarts(
                new View[]{wifiView, bluetoothView, signal4gView, dvrView, timeView},
                new int[]{0, 6, 6, 6, 10});

        rebuildMetricViews(ctx);
        updateTelemetry(BydTelemetryManager.get().getSnapshot());
    }

    public void refreshLeftGroupLayout() {
        if (root == null) {
            return;
        }
        Context ctx = root.getContext();
        boolean showVoice = StatusBarPreferences.isShowVoice(ctx);
        boolean showGear = StatusBarPreferences.isShowGear(ctx);
        boolean showBattery = StatusBarPreferences.isShowBattery(ctx);
        boolean showIsland = StatusBarPreferences.isShowIsland(ctx)
                && islandView != null && islandView.getVisibility() == View.VISIBLE;

        if (leftGroup != null) {
            leftGroup.setVisibility((showVoice || showGear || showBattery || showIsland)
                    ? View.VISIBLE : View.GONE);
        }

        applyFixedIslandWidth();

        applyMarginStarts(
                new View[]{voiceView, gearView, batteryView, islandView},
                new int[]{0, 8, 10, 12});
    }

    /**
     * Фиксирует ширину динамического острова не более 20% ширины строки состояния,
     * чтобы параметры телеметрии по центру не прыгали при смене трека/текста.
     */
    private void applyFixedIslandWidth() {
        if (root == null || islandView == null) {
            return;
        }
        Context ctx = root.getContext();
        int barWidthPx = root.getWidth();
        if (barWidthPx <= 0) {
            barWidthPx = ctx.getResources().getDisplayMetrics().widthPixels;
        }
        int fixedWidthPx = Math.max(0, (int) Math.floor(barWidthPx * 0.20));
        ViewGroup.LayoutParams lp = islandView.getLayoutParams();
        if (lp != null && (lp.width != fixedWidthPx || lastAppliedIslandWidthPx != fixedWidthPx)) {
            lp.width = fixedWidthPx;
            islandView.setLayoutParams(lp);
            lastAppliedIslandWidthPx = fixedWidthPx;
        }
        if (islandTitleView != null && fixedWidthPx > 0) {
            float density = ctx.getResources().getDisplayMetrics().density;
            int waveAndGaps = Math.round((18 + 6 + 6) * density);
            int availTextPx = Math.max(0, fixedWidthPx - waveAndGaps);
            boolean lyricVisible = islandLyricView != null
                    && islandLyricView.getVisibility() == View.VISIBLE
                    && islandLyricView.getText().length() > 0;
            int maxTitlePx = lyricVisible ? Math.round(availTextPx * 0.42f) : availTextPx;
            if (islandTitleView.getMaxWidth() != maxTitlePx) {
                islandTitleView.setMaxWidth(maxTitlePx);
            }
        }
    }

    public static void applyStatusBarBackground(View statusBarView) {
        if (statusBarView == null) return;
        Context ctx = statusBarView.getContext();
        int alphaPct = StatusBarPreferences.getStatusBarAlphaPct(ctx);
        if (alphaPct <= 0) {
            statusBarView.setBackgroundColor(Color.TRANSPARENT);
            statusBarView.setElevation(0f);
            return;
        }
        int[] colors = ThemeManager.getSurfaceGradientColors(ctx, ThemeManager.SURFACE_STATUSBAR);
        int start = CardManager.withOpacityPct(colors[0], alphaPct);
        int center = CardManager.withOpacityPct(colors[1], alphaPct);
        int end = CardManager.withOpacityPct(colors[2], alphaPct);
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{start, center, end});
        statusBarView.setBackground(gd);
    }

    public static void applyTaskbarBackground(View taskbarView) {
        if (taskbarView == null) return;
        Context ctx = taskbarView.getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        int alphaPct = StatusBarPreferences.getTaskbarAlphaPct(ctx);
        if (alphaPct <= 0) {
            taskbarView.setBackgroundColor(Color.TRANSPARENT);
            taskbarView.setElevation(0f);
            return;
        }
        int[] colors = ThemeManager.getSurfaceGradientColors(ctx, ThemeManager.SURFACE_TASKBAR);
        int start = CardManager.withOpacityPct(colors[0], alphaPct);
        int center = CardManager.withOpacityPct(colors[1], alphaPct);
        int end = CardManager.withOpacityPct(colors[2], alphaPct);
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{start, center, end});
        taskbarView.setBackground(gd);
        taskbarView.setElevation(8f * density * (alphaPct / 100f));
    }

    private void rebuildMetricViews(Context ctx) {
        slots.clear();
        if (metricsContainer == null) {
            return;
        }
        metricsContainer.removeAllViews();

        List<String> selectedIds = StatusBarPreferences.getSelectedMetrics(ctx);
        if (selectedIds.isEmpty()) {
            metricsContainer.setVisibility(View.GONE);
            if (metricsScroll != null) {
                metricsScroll.setClickable(false);
            }
            return;
        }
        metricsContainer.setVisibility(View.VISIBLE);

        float density = ctx.getResources().getDisplayMetrics().density;
        boolean showLabels = StatusBarPreferences.isShowMetricLabels(ctx);
        boolean compactChips = StatusBarPreferences.isCompactChips(ctx);
        int textSp = StatusBarPreferences.getMetricTextSp(ctx);

        int labelColor = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int dividerColor = ContextCompat.getColor(ctx, R.color.settings_divider);
        int padH = Math.round((compactChips ? 6 : 3) * density);
        int padV = Math.round(1 * density);
        int chipGap = Math.round((compactChips ? 5 : 4) * density);

        for (int i = 0; i < selectedIds.size(); i++) {
            BydMetricRegistry.MetricDef def = BydMetricRegistry.find(selectedIds.get(i));
            if (def == null) {
                continue;
            }

            if (!compactChips && !slots.isEmpty()) {
                View sep = new View(ctx);
                LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                        Math.max(1, Math.round(1 * density)), Math.round(12 * density));
                sepLp.setMarginEnd(chipGap);
                sep.setLayoutParams(sepLp);
                sep.setBackgroundColor(dividerColor);
                metricsContainer.addView(sep);
            }

            LinearLayout item = new LinearLayout(ctx);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(padH, padV, padH, padV);
            if (compactChips) {
                item.setBackgroundResource(R.drawable.statusbar_metric_chip_bg);
            }
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(22 * density));
            itemLp.setMarginEnd(chipGap);
            item.setLayoutParams(itemLp);

            if (showLabels) {
                TextView labelTv = new TextView(ctx);
                labelTv.setText(def.barLabel);
                labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(9, textSp - 1));
                labelTv.setTextColor(labelColor);
                labelTv.setSingleLine(true);
                LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                labelLp.setMarginEnd(Math.round(3 * density));
                labelTv.setLayoutParams(labelLp);
                item.addView(labelTv);
            }

            TextView valTv = new TextView(ctx);
            valTv.setText("--");
            valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
            valTv.setTypeface(Typeface.DEFAULT_BOLD);
            valTv.setTextColor(ContextCompat.getColor(ctx, R.color.statusbar_text));
            valTv.setSingleLine(true);
            item.addView(valTv);

            if (!isOverlay && metricsClickListener != null) {
                item.setOnClickListener(metricsClickListener);
            }

            metricsContainer.addView(item);
            slots.add(new MetricSlot(def, valTv));
        }

        if (!isOverlay) {
            metricsContainer.setOnClickListener(metricsClickListener);
        }
    }

    /** Обновляет значения и цвета выбранных параметров телеметрии на верхней панели. */
    public void updateTelemetry(BydVehicleSnapshot snapshot) {
        if (root == null || slots.isEmpty()) {
            return;
        }
        Context ctx = root.getContext();
        int normalColor = ContextCompat.getColor(ctx, R.color.statusbar_text);
        int accentColor = ThemeManager.getEffectiveAccentColor(ctx);
        int warningColor = ContextCompat.getColor(ctx, R.color.card_warning);
        int errorColor = ContextCompat.getColor(ctx, R.color.card_error);

        for (int i = 0; i < slots.size(); i++) {
            MetricSlot slot = slots.get(i);
            BydMetricRegistry.FormattedValue fv = slot.def.format(snapshot);
            if (!fv.text.equals(slot.lastText)) {
                slot.valueView.setText(fv.text);
                slot.lastText = fv.text;
            }
            if (fv.tone != slot.lastTone) {
                int color;
                switch (fv.tone) {
                    case BydMetricRegistry.TONE_ACCENT:
                        color = accentColor;
                        break;
                    case BydMetricRegistry.TONE_WARNING:
                        color = warningColor;
                        break;
                    case BydMetricRegistry.TONE_ERROR:
                        color = errorColor;
                        break;
                    default:
                        color = normalColor;
                        break;
                }
                slot.valueView.setTextColor(color);
                slot.lastTone = fv.tone;
            }
        }
    }

    private static void setVisible(View v, boolean visible) {
        if (v != null) {
            v.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void applyMarginStarts(View[] views, int[] startDpWhenNotFirst) {
        if (root == null) {
            return;
        }
        float density = root.getContext().getResources().getDisplayMetrics().density;
        boolean foundVisible = false;
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            if (v == null || v.getVisibility() == View.GONE) {
                continue;
            }
            ViewGroup.LayoutParams raw = v.getLayoutParams();
            if (raw instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) raw;
                int desiredStart = foundVisible ? Math.round(startDpWhenNotFirst[i] * density) : 0;
                if (lp.getMarginStart() != desiredStart || lp.getMarginEnd() != 0) {
                    lp.setMarginStart(desiredStart);
                    lp.setMarginEnd(0);
                    v.setLayoutParams(lp);
                }
            }
            foundVisible = true;
        }
    }
}
