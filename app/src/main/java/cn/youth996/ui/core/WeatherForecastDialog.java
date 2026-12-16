package cn.youth996.ui.core;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import cn.youth996.ui.manager.WeatherManager;

/**
 * Диалоговое окно подробного прогноза погоды на 10 дней вперёд
 * для текущего местоположения (открывается нажатием на виджет погоды).
 */
public final class WeatherForecastDialog {

    private WeatherForecastDialog() {
    }

    public static void show(Context ctx, WeatherManager weatherManager,
                            WeatherManager.Callback onWeatherUpdated) {
        if (ctx == null || weatherManager == null) {
            return;
        }
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, Math.round(12 * d));
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(Color.parseColor("#131822"));
        rootBg.setCornerRadius(14 * d);
        root.setBackground(rootBg);

        // Заголовок + кнопка обновления
        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleView = new TextView(ctx);
        titleView.setTextSize(18f);
        titleView.setTextColor(Color.WHITE);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(titleView);

        TextView subtitleView = new TextView(ctx);
        subtitleView.setTextSize(12.5f);
        subtitleView.setTextColor(Color.parseColor("#9FB1C8"));
        subtitleView.setPadding(0, Math.round(3 * d), 0, 0);
        titleCol.addView(subtitleView);

        headerRow.addView(titleCol);

        Button refreshBtn = new Button(ctx);
        refreshBtn.setText("Обновить");
        refreshBtn.setAllCaps(false);
        refreshBtn.setTextSize(12f);
        refreshBtn.setTextColor(Color.WHITE);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#243145"));
        btnBg.setCornerRadius(8 * d);
        btnBg.setStroke(Math.max(1, Math.round(d)), Color.parseColor("#3B5170"));
        refreshBtn.setBackground(btnBg);
        refreshBtn.setPadding(Math.round(12 * d), 0, Math.round(12 * d), 0);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(34 * d));
        btnLp.setMarginStart(Math.round(10 * d));
        refreshBtn.setLayoutParams(btnLp);
        headerRow.addView(refreshBtn);

        root.addView(headerRow);

        TextView statusView = new TextView(ctx);
        statusView.setTextSize(11.5f);
        statusView.setTextColor(Color.parseColor("#64B5F6"));
        statusView.setPadding(0, Math.round(6 * d), 0, Math.round(8 * d));
        root.addView(statusView);

        ScrollView scroll = new ScrollView(ctx);
        int maxListH = Math.round(390 * d);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxListH);
        scroll.setLayoutParams(scrollLp);

        LinearLayout listContainer = new LinearLayout(ctx);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listContainer);
        root.addView(scroll);

        final WeatherManager.WeatherInfo initial = weatherManager.loadCached();
        renderContent(ctx, d, initial, false, titleView, subtitleView, statusView, listContainer);

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setView(root)
                .setPositiveButton("Закрыть", null)
                .create();

        Runnable triggerRefresh = () -> {
            refreshBtn.setEnabled(false);
            statusView.setVisibility(View.VISIBLE);
            statusView.setText("Определение местоположения и загрузка прогноза на 10 дней...");
            weatherManager.refreshForCurrentLocation(updated -> {
                if (!dialog.isShowing()) {
                    if (updated != null && onWeatherUpdated != null) {
                        onWeatherUpdated.onWeather(updated);
                    }
                    return;
                }
                refreshBtn.setEnabled(true);
                WeatherManager.WeatherInfo toShow = updated != null ? updated : weatherManager.loadCached();
                renderContent(ctx, d, toShow, updated == null,
                        titleView, subtitleView, statusView, listContainer);
                if (updated != null && onWeatherUpdated != null) {
                    onWeatherUpdated.onWeather(updated);
                }
            });
        };

        refreshBtn.setOnClickListener(v -> triggerRefresh.run());

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(rootBg);
        }

        boolean needsRefresh = initial == null
                || initial.dailyForecasts == null
                || initial.dailyForecasts.size() < 11
                || (System.currentTimeMillis() - initial.updatedAtMs) > 3 * 60 * 1000L;
        if (needsRefresh) {
            triggerRefresh.run();
        }
    }

    private static void renderContent(Context ctx, float d, WeatherManager.WeatherInfo info,
                                      boolean failedRefresh,
                                      TextView titleView, TextView subtitleView,
                                      TextView statusView, LinearLayout listContainer) {
        if (info == null) {
            titleView.setText("Прогноз погоды на 10 дней");
            subtitleView.setText("Нет сохранённых данных");
            if (failedRefresh) {
                statusView.setVisibility(View.VISIBLE);
                statusView.setText("Не удалось получить данные о погоде. Проверьте сеть.");
            }
            listContainer.removeAllViews();
            return;
        }

        String city = (info.city != null && !info.city.isEmpty()) ? info.city : "Текущее местоположение";
        titleView.setText("Погода · " + city);

        StringBuilder sub = new StringBuilder();
        sub.append("Сейчас ").append(formatSignedTemp(info.temp)).append("°C, ").append(info.text);
        if (info.apparentTemp != info.temp) {
            sub.append(" · ощущ. ").append(formatSignedTemp(info.apparentTemp)).append("°");
        }
        if (info.windKmh > 0) {
            sub.append(" · ветер ").append(info.windKmh).append(" км/ч");
        }
        if (info.humidityPct >= 0) {
            sub.append(" · влажн. ").append(info.humidityPct).append("%");
        }
        subtitleView.setText(sub.toString());

        if (failedRefresh) {
            statusView.setVisibility(View.VISIBLE);
            statusView.setText("Не удалось обновить по сети — показаны сохранённые данные");
        } else if (info.updatedAtMs > 0) {
            String timeStr = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(info.updatedAtMs));
            statusView.setVisibility(View.VISIBLE);
            statusView.setText("Прогноз на 10 дней вперёд · обновлено в " + timeStr);
        } else {
            statusView.setVisibility(View.GONE);
        }

        listContainer.removeAllViews();
        List<WeatherManager.DailyForecast> days = info.dailyForecasts;
        if (days == null || days.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Данные многодневного прогноза загружаются...");
            empty.setTextColor(Color.parseColor("#9FB1C8"));
            empty.setTextSize(14f);
            empty.setPadding(0, Math.round(16 * d), 0, Math.round(16 * d));
            listContainer.addView(empty);
            return;
        }

        int maxRows = Math.min(days.size(), 11);
        for (int i = 0; i < maxRows; i++) {
            WeatherManager.DailyForecast day = days.get(i);
            listContainer.addView(buildDayRow(ctx, d, day, i == 0));
        }
    }

    private static View buildDayRow(Context ctx, float d, WeatherManager.DailyForecast day, boolean isToday) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = Math.round(12 * d);
        int padV = Math.round(9 * d);
        row.setPadding(padH, padV, padH, padV);

        GradientDrawable rowBg = new GradientDrawable();
        rowBg.setColor(isToday ? Color.parseColor("#1D2A3D") : Color.parseColor("#1B2230"));
        rowBg.setCornerRadius(10 * d);
        rowBg.setStroke(Math.max(1, Math.round(d)),
                isToday ? Color.parseColor("#4064B5F6") : Color.parseColor("#1AFFFFFF"));
        row.setBackground(rowBg);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = Math.round(6 * d);
        row.setLayoutParams(rowLp);

        // Колонка 1: Дата (12.12 срд) и пометка "Сегодня"
        LinearLayout dateCol = new LinearLayout(ctx);
        dateCol.setOrientation(LinearLayout.VERTICAL);
        dateCol.setLayoutParams(new LinearLayout.LayoutParams(
                Math.round(96 * d), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView dateTv = new TextView(ctx);
        dateTv.setText(day.dateLabel != null ? day.dateLabel : "--.-- ---");
        dateTv.setTextColor(isToday ? Color.parseColor("#64B5F6") : Color.WHITE);
        dateTv.setTextSize(14f);
        dateTv.setTypeface(Typeface.DEFAULT_BOLD);
        dateCol.addView(dateTv);

        if (isToday) {
            TextView todayBadge = new TextView(ctx);
            todayBadge.setText("Сегодня");
            todayBadge.setTextColor(Color.parseColor("#90CAF9"));
            todayBadge.setTextSize(11f);
            dateCol.addView(todayBadge);
        }
        row.addView(dateCol);

        // Колонка 2: Иконка погоды
        ImageView iconView = new ImageView(ctx);
        int iconPx = Math.round(30 * d);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconPx, iconPx);
        iconLp.setMarginStart(Math.round(6 * d));
        iconView.setLayoutParams(iconLp);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconView.setImageResource(day.iconRes);
        row.addView(iconView);

        // Колонка 3: Условия + вероятность осадков / ветер
        LinearLayout infoCol = new LinearLayout(ctx);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.setMarginStart(Math.round(10 * d));
        infoCol.setLayoutParams(infoLp);

        TextView condTv = new TextView(ctx);
        condTv.setText(day.text != null ? day.text : "Облачно");
        condTv.setTextColor(Color.parseColor("#F1F5FA"));
        condTv.setTextSize(14f);
        condTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        condTv.setMaxLines(1);
        infoCol.addView(condTv);

        StringBuilder meta = new StringBuilder();
        meta.append("Осадки: ").append(day.precipProbPct).append("%");
        if (day.precipMm >= 0.1) {
            meta.append(String.format(Locale.US, " (%.1f мм)", day.precipMm));
        }
        if (day.windMaxKmh > 0) {
            meta.append(" · ветер ").append(day.windMaxKmh).append(" км/ч");
        }
        TextView metaTv = new TextView(ctx);
        metaTv.setText(meta.toString());
        metaTv.setTextColor(Color.parseColor("#9AB5D0"));
        metaTv.setTextSize(11.5f);
        metaTv.setMaxLines(1);
        infoCol.addView(metaTv);

        row.addView(infoCol);

        // Колонка 4: Разбежка температур
        TextView tempTv = new TextView(ctx);
        tempTv.setText(formatSignedTemp(day.tempMin) + " .. " + formatSignedTemp(day.tempMax) + "°C");
        tempTv.setTextColor(Color.WHITE);
        tempTv.setTextSize(14.5f);
        tempTv.setTypeface(Typeface.DEFAULT_BOLD);
        tempTv.setGravity(Gravity.END);
        LinearLayout.LayoutParams tempLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tempLp.setMarginStart(Math.round(8 * d));
        tempTv.setLayoutParams(tempLp);
        row.addView(tempTv);

        return row;
    }

    public static String formatSignedTemp(int temp) {
        return temp > 0 ? ("+" + temp) : String.valueOf(temp);
    }
}
