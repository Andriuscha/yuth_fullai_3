package cn.youth996.ui.core;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import cn.youth996.ui.R;
import cn.youth996.ui.telemetry.TripEnergyTracker;
import cn.youth996.ui.telemetry.TripHistoryDb;

/**
 * Диалог просмотра базы поездок и суточных итогов расхода энергии по дням.
 * Открывается по нажатию на картинку автомобиля в карточке трип-компьютера.
 */
public final class TripHistoryDialog {

    private TripHistoryDialog() {
    }

    public static void show(Context ctx) {
        if (ctx == null) return;

        // Перед открытием принудительно обновим данные текущего дня в SQLite
        TripEnergyTracker.get().syncTodayToDb(ctx);

        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(14 * d);

        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int accent = ThemeManager.getEffectiveCardAccentColor(ctx);
        int cardBg = ContextCompat.getColor(ctx, R.color.settings_field_bg);
        int dividerColor = ContextCompat.getColor(ctx, R.color.settings_divider);

        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(pad, Math.round(8 * d), pad, Math.round(4 * d));

        TextView summaryView = new TextView(ctx);
        summaryView.setTextColor(accent);
        summaryView.setTextSize(13f);
        summaryView.setTypeface(Typeface.DEFAULT_BOLD);
        summaryView.setPadding(0, 0, 0, Math.round(8 * d));
        outer.addView(summaryView);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(380 * d));
        scroll.setLayoutParams(scrollLp);

        LinearLayout listContainer = new LinearLayout(ctx);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listContainer);
        outer.addView(scroll);

        final Set<String> expandedDays = new HashSet<>();
        String todayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        expandedDays.add(todayKey);

        final Runnable[] rebuildHolder = new Runnable[1];
        rebuildHolder[0] = () -> {
            listContainer.removeAllViews();
            TripHistoryDb db = TripHistoryDb.get(ctx);
            List<TripHistoryDb.DailyRecord> days = db.getAllDays();

            if (days.isEmpty()) {
                summaryView.setText("Записей пока нет");
                TextView empty = new TextView(ctx);
                empty.setText("База заполняется автоматически во время поездок.\n"
                        + "Суточные итоги пишутся постоянно, а отдельные поездки — при завершении (селектор в P и ремень водителя отстёгнут).");
                empty.setTextColor(textSecondary);
                empty.setTextSize(13.5f);
                empty.setPadding(0, Math.round(16 * d), 0, Math.round(16 * d));
                listContainer.addView(empty);
                return;
            }

            double sumDist = 0.0;
            double sumKwh = 0.0;
            double sumPark = 0.0;
            double sumRegen = 0.0;
            double sumClimate = 0.0;
            int sumTrips = 0;
            for (TripHistoryDb.DailyRecord rec : days) {
                sumDist += rec.distanceKm;
                sumKwh += rec.totalKwh;
                sumPark += rec.stationaryKwh;
                sumRegen += rec.regenKwh;
                sumClimate += rec.climateKwh;
                sumTrips += rec.tripsCount;
            }
            String totalAvgStr = sumDist >= 0.1
                    ? String.format(Locale.US, "%.1f кВт·ч/100", (sumKwh / sumDist) * 100.0)
                    : "-- кВт·ч/100";
            StringBuilder summarySb = new StringBuilder(String.format(Locale.US,
                    "Дней: %d · Поездок: %d · %.1f км · %.2f кВт·ч · %s · Стоянка: %.2f",
                    days.size(), sumTrips, sumDist, sumKwh, totalAvgStr, sumPark));
            if (sumRegen >= 0.05) {
                summarySb.append(String.format(Locale.US, " · ♻ %.2f", sumRegen));
            }
            if (sumClimate >= 0.05) {
                summarySb.append(String.format(Locale.US, " · Климат: %.2f", sumClimate));
            }
            summaryView.setText(summarySb.toString());

            for (TripHistoryDb.DailyRecord day : days) {
                View dayCard = buildDayCard(
                        ctx, d, db, day, todayKey,
                        expandedDays.contains(day.dayKey),
                        textPrimary, textSecondary, accent, cardBg, dividerColor,
                        () -> {
                            if (expandedDays.contains(day.dayKey)) {
                                expandedDays.remove(day.dayKey);
                            } else {
                                expandedDays.add(day.dayKey);
                            }
                            rebuildHolder[0].run();
                        },
                        () -> confirmDeleteDay(ctx, day.dayKey, () -> {
                            db.deleteDay(day.dayKey);
                            rebuildHolder[0].run();
                        })
                );
                listContainer.addView(dayCard);
            }
        };

        rebuildHolder[0].run();

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle("База поездок по дням")
                .setView(outer)
                .setNeutralButton("Очистить базу", null)
                .setPositiveButton("Закрыть", null)
                .create();

        dialog.setOnShowListener(dIf -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            new AlertDialog.Builder(ctx)
                    .setTitle("Очистить историю поездок?")
                    .setMessage("Все сохранённые дни и поездки из базы будут удалены.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Очистить", (d2, w) -> {
                        TripHistoryDb.get(ctx).clearAll();
                        rebuildHolder[0].run();
                        Toast.makeText(ctx, "База поездок очищена", Toast.LENGTH_SHORT).show();
                    })
                    .show();
        }));

        dialog.show();
    }

    private static View buildDayCard(
            Context ctx, float d, TripHistoryDb db, TripHistoryDb.DailyRecord day,
            String todayKey, boolean expanded,
            int textPrimary, int textSecondary, int accent, int cardBg, int dividerColor,
            Runnable onToggleExpand, Runnable onLongDelete) {

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        int cardPad = Math.round(10 * d);
        card.setPadding(cardPad, cardPad, cardPad, cardPad);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = Math.round(8 * d);
        card.setLayoutParams(cardLp);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Math.round(10 * d));
        bg.setColor(cardBg);
        bg.setStroke(Math.round(1 * d), dividerColor);
        card.setBackground(bg);

        // Заголовок дня
        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView dateTv = new TextView(ctx);
        dateTv.setText(formatDayTitle(day.dayKey, todayKey));
        dateTv.setTextColor(textPrimary);
        dateTv.setTextSize(14.5f);
        dateTv.setTypeface(Typeface.DEFAULT_BOLD);
        dateTv.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        headerRow.addView(dateTv);

        String metaText = formatTripsBadge(day.tripsCount, day.driveDurationMs)
                + (expanded ? "  ▲" : "  ▼");
        TextView metaTv = new TextView(ctx);
        metaTv.setText(metaText);
        metaTv.setTextColor(textSecondary);
        metaTv.setTextSize(12f);
        headerRow.addView(metaTv);
        card.addView(headerRow);

        // Основные суточные показатели
        LinearLayout metricsRow = new LinearLayout(ctx);
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setPadding(0, Math.round(6 * d), 0, Math.round(2 * d));

        String avgStr = day.avgPer100 >= 0
                ? String.format(Locale.US, "%.1f", day.avgPer100)
                : "--";
        int parkPct = day.totalKwh >= 0.01
                ? (int) Math.min(100L, Math.round((day.stationaryKwh / day.totalKwh) * 100.0))
                : 0;

        addMetricColumn(ctx, metricsRow, "Пробег",
                String.format(Locale.US, "%.1f км", day.distanceKm), textPrimary, textSecondary);
        addMetricColumn(ctx, metricsRow, "Потрачено",
                String.format(Locale.US, "%.2f кВт·ч", day.totalKwh), accent, textSecondary);
        addMetricColumn(ctx, metricsRow, "Ср./100",
                avgStr, textPrimary, textSecondary);
        addMetricColumn(ctx, metricsRow, "Стоянка",
                String.format(Locale.US, "%.2f (%d%%)", day.stationaryKwh, parkPct), textPrimary, textSecondary);
        card.addView(metricsRow);

        // Дополнительная суточная строка: рекуперация и климат
        if (day.regenKwh >= 0.02 || day.climateKwh >= 0.02) {
            StringBuilder extraDaySb = new StringBuilder();
            if (day.regenKwh >= 0.02) {
                extraDaySb.append(String.format(Locale.US, "Рекуперация: +%.2f кВт·ч", day.regenKwh));
            }
            if (day.climateKwh >= 0.02) {
                if (extraDaySb.length() > 0) extraDaySb.append("   ·   ");
                extraDaySb.append(String.format(Locale.US, "Климат: %.2f кВт·ч", day.climateKwh));
            }
            TextView extraDayTv = new TextView(ctx);
            extraDayTv.setText(extraDaySb.toString());
            extraDayTv.setTextColor(textSecondary);
            extraDayTv.setTextSize(11.5f);
            extraDayTv.setPadding(0, Math.round(3 * d), 0, 0);
            card.addView(extraDayTv);
        }

        card.setOnClickListener(v -> onToggleExpand.run());
        card.setOnLongClickListener(v -> {
            onLongDelete.run();
            return true;
        });

        if (expanded) {
            List<TripHistoryDb.TripRecord> trips = db.getTripsForDay(day.dayKey);
            View div = new View(ctx);
            div.setBackgroundColor(dividerColor);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(1 * d));
            divLp.topMargin = Math.round(6 * d);
            divLp.bottomMargin = Math.round(6 * d);
            div.setLayoutParams(divLp);
            card.addView(div);

            if (trips.isEmpty()) {
                TextView noTrips = new TextView(ctx);
                noTrips.setText("Завершённых поездок за этот день нет");
                noTrips.setTextColor(textSecondary);
                noTrips.setTextSize(12f);
                card.addView(noTrips);
            } else {
                SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.US);
                for (int i = 0; i < trips.size(); i++) {
                    TripHistoryDb.TripRecord tr = trips.get(i);
                    String reasonLabel = formatEndReason(tr.endReason);
                    String timeRange = timeFmt.format(new Date(tr.startMs))
                            + " → " + timeFmt.format(new Date(tr.endMs))
                            + " (" + formatDuration(tr.durationMs) + ")"
                            + (reasonLabel.isEmpty() ? "" : "  [" + reasonLabel + "]");
                    String consStr = tr.avgConsPer100 >= 0
                            ? String.format(Locale.US, "%.1f /100", tr.avgConsPer100)
                            : "-- /100";

                    StringBuilder detailsSb = new StringBuilder(String.format(Locale.US,
                            "%.1f км · %.2f кВт·ч · %s · ср. %.0f км/ч · стоянка %.2f",
                            tr.distanceKm, tr.tripKwh, consStr, tr.avgSpeedKmh, tr.stationaryKwh));
                    if (tr.regenKwh >= 0.02) {
                        detailsSb.append(String.format(Locale.US, " · ♻ +%.2f", tr.regenKwh));
                    }
                    if (tr.climateKwh >= 0.02) {
                        detailsSb.append(String.format(Locale.US, " · климат %.2f", tr.climateKwh));
                    }

                    LinearLayout tripRow = new LinearLayout(ctx);
                    tripRow.setOrientation(LinearLayout.VERTICAL);
                    tripRow.setPadding(Math.round(6 * d), Math.round(3 * d), 0, Math.round(4 * d));

                    TextView trHead = new TextView(ctx);
                    trHead.setText("• " + timeRange);
                    trHead.setTextColor(textPrimary);
                    trHead.setTextSize(12.5f);
                    trHead.setTypeface(Typeface.DEFAULT_BOLD);
                    tripRow.addView(trHead);

                    TextView trInfo = new TextView(ctx);
                    trInfo.setText(detailsSb.toString());
                    trInfo.setTextColor(textSecondary);
                    trInfo.setTextSize(12f);
                    tripRow.addView(trInfo);

                    card.addView(tripRow);
                }
            }
        }

        return card;
    }

    private static String formatEndReason(String reason) {
        if (reason == null || reason.isEmpty()) return "";
        switch (reason) {
            case "P_BELT_DOOR_OR_OFF":
                return "P + выход";
            case "P_BELT_HOLD_20S":
                return "P + ремень";
            case "POWER_OFF_TIMEOUT":
            case "POWER_OFF_RESUME":
                return "зажигание выкл.";
            default:
                return "";
        }
    }

    private static void addMetricColumn(Context ctx, LinearLayout parent,
                                        String label, String value, int valColor, int lblColor) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView lTv = new TextView(ctx);
        lTv.setText(label);
        lTv.setTextColor(lblColor);
        lTv.setTextSize(10.5f);
        col.addView(lTv);

        TextView vTv = new TextView(ctx);
        vTv.setText(value);
        vTv.setTextColor(valColor);
        vTv.setTextSize(13f);
        vTv.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(vTv);

        parent.addView(col);
    }

    private static void confirmDeleteDay(Context ctx, String dayKey, Runnable onConfirm) {
        new AlertDialog.Builder(ctx)
                .setTitle("Удалить запись за " + formatShortDate(dayKey) + "?")
                .setMessage("Суточная статистика и поездки за этот день будут удалены из базы.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (d, w) -> onConfirm.run())
                .show();
    }

    private static String formatDayTitle(String dayKey, String todayKey) {
        String shortStr = formatShortDate(dayKey);
        if (dayKey.equals(todayKey)) {
            return "Сегодня · " + shortStr;
        }
        return shortStr;
    }

    private static String formatShortDate(String dayKey) {
        try {
            Date date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dayKey);
            if (date == null) return dayKey;
            Calendar cal = Calendar.getInstance();
            cal.setTime(date);
            String[] weekdays = {"Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб"};
            String dow = weekdays[cal.get(Calendar.DAY_OF_WEEK) - 1];
            return new SimpleDateFormat("dd.MM", Locale.US).format(date) + " · " + dow;
        } catch (ParseException e) {
            return dayKey;
        }
    }

    private static String formatTripsBadge(int count, long totalDurationMs) {
        if (count <= 0) {
            return "без завершённых поездок";
        }
        String word;
        int mod100 = count % 100;
        int mod10 = count % 10;
        if (mod100 >= 11 && mod100 <= 19) {
            word = "поездок";
        } else if (mod10 == 1) {
            word = "поездка";
        } else if (mod10 >= 2 && mod10 <= 4) {
            word = "поездки";
        } else {
            word = "поездок";
        }
        if (totalDurationMs >= 60_000L) {
            return count + " " + word + " · " + formatDuration(totalDurationMs);
        }
        return count + " " + word;
    }

    private static String formatDuration(long durationMs) {
        long totalSec = Math.max(0L, durationMs / 1000L);
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        if (hours > 0) {
            return String.format(Locale.US, "%d ч %02d мин", hours, mins);
        }
        if (mins > 0) {
            return String.format(Locale.US, "%d мин", mins);
        }
        return String.format(Locale.US, "%d сек", totalSec);
    }
}
