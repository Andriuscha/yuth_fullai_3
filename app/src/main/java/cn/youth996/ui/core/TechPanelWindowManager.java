package cn.youth996.ui.core;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import cn.youth996.ui.R;
import cn.youth996.ui.telemetry.BydMetricRegistry;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

/**
 * Плавающее/встроенное окно «Техпанель BYD» на рабочем столе (по принципу окон музыки и навигатора).
 * Поддерживает перетаскивание за заголовок, изменение размера за нижний правый угол,
 * сохранение пользовательских границ и выбор выводимых параметров из BydMetricRegistry.
 */
public final class TechPanelWindowManager {

    public interface OnStateChangeListener {
        void onStateChanged(boolean showing);
    }

    private static final class TileHolder {
        final String metricId;
        final BydMetricRegistry.MetricDef def;
        final TextView valueView;
        String lastText;
        int lastTone = -1;

        TileHolder(String metricId, BydMetricRegistry.MetricDef def, TextView valueView) {
            this.metricId = metricId;
            this.def = def;
            this.valueView = valueView;
        }
    }

    private static TechPanelWindowManager sInstance;

    public static synchronized TechPanelWindowManager get() {
        if (sInstance == null) {
            sInstance = new TechPanelWindowManager();
        }
        return sInstance;
    }

    private Activity host;
    private FrameLayout layer;
    private OnStateChangeListener stateChangeListener;

    private View windowView;
    private View headerView;
    private View resizeView;
    private GridLayout gridView;
    private TextView emptyView;

    private int currentCols = 2;
    private final List<TileHolder> tiles = new ArrayList<>();

    private TechPanelWindowManager() {
    }

    public void attach(Activity activity, FrameLayout overlay, OnStateChangeListener listener) {
        this.host = activity;
        this.layer = overlay;
        this.stateChangeListener = listener;
    }

    public void detach(Activity activity) {
        if (host != activity) {
            return;
        }
        hideInternal(false);
        host = null;
        layer = null;
        stateChangeListener = null;
    }

    public boolean isShowing() {
        return windowView != null && windowView.getVisibility() == View.VISIBLE;
    }

    /**
     * Показать окно по сохранённым настройкам или в переданном fallback-прямоугольнике (например, в 3-й колонке).
     */
    public void showFromPrefs(int[] fallbackRect) {
        if (host == null || layer == null) {
            return;
        }
        FloatingWindowManager.MapCustomize c = TechPanelPreferences.getCustomize(host);
        int[] rect;
        if (!TechPanelPreferences.isCustomizeEnabled(host) && fallbackRect != null && fallbackRect.length == 4
                && fallbackRect[2] > 0 && fallbackRect[3] > 0) {
            rect = fallbackRect;
        } else {
            rect = TechPanelPreferences.getWindowRectPx(host, layer.getWidth(), layer.getHeight(), c);
        }
        show(rect[0], rect[1], rect[2], rect[3], c.cornerDp);
    }

    public void show(int x, int y, int w, int h, int cornerDp) {
        if (host == null || layer == null) {
            return;
        }
        boolean created = false;
        if (windowView == null) {
            windowView = LayoutInflater.from(host).inflate(R.layout.layout_tech_panel_window, layer, false);
            layer.addView(windowView, new FrameLayout.LayoutParams(w, h));

            headerView = windowView.findViewById(R.id.tech_panel_header);
            resizeView = windowView.findViewById(R.id.tech_panel_resize);
            gridView = windowView.findViewById(R.id.tech_panel_grid);
            emptyView = windowView.findViewById(R.id.tech_panel_empty);

            View closeBtn = windowView.findViewById(R.id.tech_panel_close);
            if (closeBtn != null) {
                closeBtn.setOnClickListener(v -> {
                    if (host != null) {
                        TechPanelPreferences.setVisible(host, false);
                    }
                    hide();
                });
            }

            View configBtn = windowView.findViewById(R.id.tech_panel_config);
            if (configBtn != null) {
                configBtn.setOnClickListener(v -> openMetricPicker());
            }

            if (emptyView != null) {
                emptyView.setOnClickListener(v -> openMetricPicker());
            }

            setupDrag();
            setupResize();
            created = true;
        }

        applyWindowRectAndCorner(x, y, w, h, cornerDp);
        windowView.setVisibility(View.VISIBLE);
        layer.bringChildToFront(windowView);

        if (created || tiles.isEmpty()) {
            rebuildTilesAndBind();
        } else {
            updateColumnCountForWidth(w);
            updateTelemetry(BydTelemetryManager.get().getSnapshot());
        }

        if (stateChangeListener != null) {
            stateChangeListener.onStateChanged(true);
        }
    }

    public void hide() {
        hideInternal(true);
    }

    private void hideInternal(boolean notify) {
        if (windowView != null && layer != null) {
            layer.removeView(windowView);
        }
        windowView = null;
        headerView = null;
        resizeView = null;
        gridView = null;
        emptyView = null;
        tiles.clear();
        if (notify && stateChangeListener != null) {
            stateChangeListener.onStateChanged(false);
        }
    }

    public void applyCustomizeFromPrefs(int[] fallbackRect) {
        if (host == null || layer == null || windowView == null) {
            return;
        }
        FloatingWindowManager.MapCustomize c = TechPanelPreferences.getCustomize(host);
        int[] rect;
        if (!TechPanelPreferences.isCustomizeEnabled(host) && fallbackRect != null && fallbackRect.length == 4
                && fallbackRect[2] > 0 && fallbackRect[3] > 0) {
            rect = fallbackRect;
        } else {
            rect = TechPanelPreferences.getWindowRectPx(host, layer.getWidth(), layer.getHeight(), c);
        }
        applyWindowRectAndCorner(rect[0], rect[1], rect[2], rect[3], c.cornerDp);
        updateColumnCountForWidth(rect[2]);
    }

    private void applyWindowRectAndCorner(int x, int y, int w, int h, int cornerDp) {
        if (windowView == null || host == null) {
            return;
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) windowView.getLayoutParams();
        params.width = Math.max(dp(TechPanelPreferences.MIN_WIDTH_DP), w);
        params.height = Math.max(dp(TechPanelPreferences.MIN_HEIGHT_DP), h);
        params.leftMargin = Math.max(0, x);
        params.topMargin = Math.max(0, y);
        windowView.setLayoutParams(params);

        float density = host.getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(Math.max(0, cornerDp) * density);
        bg.setColor(cn.youth996.ui.manager.ThemeManager.getEffectiveFloatingBgColor(host));
        bg.setStroke(Math.max(1, Math.round(density)),
                cn.youth996.ui.manager.ThemeManager.getEffectiveStrokeColor(host));
        windowView.setBackground(bg);
        windowView.setClipToOutline(true);
    }

    public void refreshAppearance() {
        if (host == null || windowView == null) {
            return;
        }
        FloatingWindowManager.MapCustomize c = TechPanelPreferences.getCustomize(host);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) windowView.getLayoutParams();
        if (params != null) {
            applyWindowRectAndCorner(params.leftMargin, params.topMargin, params.width, params.height, c.cornerDp);
        }
        rebuildTilesAndBind();
    }

    private void openMetricPicker() {
        if (host == null) {
            return;
        }
        List<String> current = TechPanelPreferences.getSelectedMetrics(host);
        CardConfigDialogs.showMetricMultiPickerDialog(
                host,
                "Параметры техпанели BYD",
                current,
                0,
                TechPanelPreferences.DEFAULT_METRICS,
                selected -> {
                    TechPanelPreferences.setSelectedMetrics(host, selected);
                    rebuildTilesAndBind();
                });
    }

    public void rebuildTilesAndBind() {
        if (host == null || gridView == null) {
            return;
        }
        gridView.removeAllViews();
        tiles.clear();

        List<String> metricIds = TechPanelPreferences.getSelectedMetrics(host);
        int wPx = windowView != null && windowView.getLayoutParams() != null
                ? windowView.getLayoutParams().width
                : dp(360);
        currentCols = computeCols(wPx);
        gridView.setColumnCount(currentCols);

        float d = host.getResources().getDisplayMetrics().density;
        int tilePadH = Math.round(10 * d);
        int tilePadV = Math.round(8 * d);
        int tileMargin = Math.round(4 * d);

        int bgColor = cn.youth996.ui.manager.ThemeManager.getEffectiveTileBgColor(host);
        int strokeColor = cn.youth996.ui.manager.ThemeManager.getEffectiveStrokeColor(host);
        int labelColor = ContextCompat.getColor(host, R.color.dark_tech_text_secondary);
        int valueColor = ContextCompat.getColor(host, R.color.card_text_primary);

        for (String id : metricIds) {
            BydMetricRegistry.MetricDef def = BydMetricRegistry.find(id);
            if (def == null) {
                continue;
            }
            LinearLayout tile = new LinearLayout(host);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setPadding(tilePadH, tilePadV, tilePadH, tilePadV);

            GradientDrawable tileBg = new GradientDrawable();
            tileBg.setShape(GradientDrawable.RECTANGLE);
            tileBg.setCornerRadius(10f * d);
            tileBg.setColor(bgColor);
            tileBg.setStroke(Math.max(1, Math.round(0.75f * d)), strokeColor);
            tile.setBackground(tileBg);

            tile.setOnLongClickListener(v -> {
                openMetricPicker();
                return true;
            });

            TextView labelView = new TextView(host);
            labelView.setText(def.shortLabel);
            labelView.setTextColor(labelColor);
            labelView.setTextSize(11f);
            labelView.setSingleLine(true);
            labelView.setEllipsize(TextUtils.TruncateAt.END);
            tile.addView(labelView);

            TextView valueView = new TextView(host);
            valueView.setText("--");
            valueView.setTextColor(valueColor);
            valueView.setTextSize(15f);
            valueView.setTypeface(Typeface.DEFAULT_BOLD);
            valueView.setSingleLine(true);
            valueView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            valLp.topMargin = Math.round(2 * d);
            valueView.setLayoutParams(valLp);
            tile.addView(valueView);

            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = 0;
            gp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            gp.rowSpec = GridLayout.spec(GridLayout.UNDEFINED);
            gp.setMargins(tileMargin, tileMargin, tileMargin, tileMargin);
            tile.setLayoutParams(gp);

            gridView.addView(tile);
            tiles.add(new TileHolder(id, def, valueView));
        }

        if (emptyView != null) {
            emptyView.setVisibility(tiles.isEmpty() ? View.VISIBLE : View.GONE);
        }
        updateTelemetry(BydTelemetryManager.get().getSnapshot());
    }

    private void updateColumnCountForWidth(int widthPx) {
        if (gridView == null || tiles.isEmpty()) {
            return;
        }
        int newCols = computeCols(widthPx);
        if (newCols == currentCols) {
            return;
        }
        currentCols = newCols;
        // GridLayout требует сбросить columnSpec дочерних элементов перед сменой columnCount
        List<View> children = new ArrayList<>();
        for (int i = 0; i < gridView.getChildCount(); i++) {
            children.add(gridView.getChildAt(i));
        }
        gridView.removeAllViews();
        gridView.setColumnCount(currentCols);
        for (View child : children) {
            GridLayout.LayoutParams gp = (GridLayout.LayoutParams) child.getLayoutParams();
            gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            gp.rowSpec = GridLayout.spec(GridLayout.UNDEFINED);
            gridView.addView(child, gp);
        }
    }

    private int computeCols(int widthPx) {
        float density = host == null ? 1f : host.getResources().getDisplayMetrics().density;
        float widthDp = widthPx / density;
        int cols = Math.round(widthDp / 150f);
        return Math.max(1, Math.min(4, cols));
    }

    public void updateTelemetry(BydVehicleSnapshot snapshot) {
        if (host == null || windowView == null || tiles.isEmpty()) {
            return;
        }
        for (TileHolder holder : tiles) {
            BydMetricRegistry.FormattedValue fv = holder.def.format(snapshot);
            if (!fv.text.equals(holder.lastText)) {
                holder.lastText = fv.text;
                holder.valueView.setText(fv.text);
            }
            if (fv.tone != holder.lastTone) {
                holder.lastTone = fv.tone;
                holder.valueView.setTextColor(resolveToneColor(host, fv.tone));
            }
        }
    }

    private static int resolveToneColor(Context ctx, int tone) {
        switch (tone) {
            case BydMetricRegistry.TONE_ACCENT:
                return cn.youth996.ui.manager.ThemeManager.getEffectiveCardAccentColor(ctx);
            case BydMetricRegistry.TONE_WARNING:
                return ContextCompat.getColor(ctx, R.color.card_warning);
            case BydMetricRegistry.TONE_ERROR:
                return ContextCompat.getColor(ctx, R.color.card_error);
            default:
                return ContextCompat.getColor(ctx, R.color.card_text_primary);
        }
    }

    private void setupDrag() {
        if (headerView == null) {
            return;
        }
        headerView.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startLeft;
            private int startTop;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (windowView == null || layer == null) {
                    return false;
                }
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) windowView.getLayoutParams();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startLeft = params.leftMargin;
                        startTop = params.topMargin;
                        layer.bringChildToFront(windowView);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int maxLeft = Math.max(0, layer.getWidth() - params.width);
                        int maxTop = Math.max(0, layer.getHeight() - params.height);
                        params.leftMargin = clamp(startLeft + (int) (event.getRawX() - downRawX), 0, maxLeft);
                        params.topMargin = clamp(startTop + (int) (event.getRawY() - downRawY), 0, maxTop);
                        windowView.setLayoutParams(params);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        saveCurrentBounds(params);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void setupResize() {
        if (resizeView == null) {
            return;
        }
        resizeView.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startWidth;
            private int startHeight;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (windowView == null || layer == null) {
                    return false;
                }
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) windowView.getLayoutParams();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startWidth = params.width;
                        startHeight = params.height;
                        layer.bringChildToFront(windowView);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int minW = dp(TechPanelPreferences.MIN_WIDTH_DP);
                        int minH = dp(TechPanelPreferences.MIN_HEIGHT_DP);
                        int maxW = Math.max(minW, layer.getWidth() - params.leftMargin);
                        int maxH = Math.max(minH, layer.getHeight() - params.topMargin);
                        params.width = clamp(startWidth + (int) (event.getRawX() - downRawX), minW, maxW);
                        params.height = clamp(startHeight + (int) (event.getRawY() - downRawY), minH, maxH);
                        windowView.setLayoutParams(params);
                        updateColumnCountForWidth(params.width);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        updateColumnCountForWidth(params.width);
                        saveCurrentBounds(params);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void saveCurrentBounds(FrameLayout.LayoutParams params) {
        if (host == null || params == null) {
            return;
        }
        float density = host.getResources().getDisplayMetrics().density;
        FloatingWindowManager.MapCustomize old = TechPanelPreferences.getCustomize(host);
        FloatingWindowManager.MapCustomize next = new FloatingWindowManager.MapCustomize(
                true,
                Math.round(params.topMargin / density),
                Math.round(params.leftMargin / density),
                Math.round(params.width / density),
                Math.round(params.height / density),
                old.cornerDp
        );
        TechPanelPreferences.setCustomize(host, next);
    }

    private int dp(int value) {
        float density = host == null ? 1f : host.getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) return min;
        return Math.min(value, max);
    }
}
