package cn.youth996.ui.core;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import java.util.Locale;

import cn.youth996.ui.R;
import cn.youth996.ui.manager.CardManager;
import cn.youth996.ui.manager.ThemeManager;

/**
 * Модернизированное всплывающее уведомление об итогах завершённой поездки.
 * Показывается поверх всех окон (включая навигатор) до 1 минуты,
 * автоматически исчезает после прикосновения пользователя или по таймауту.
 */
public final class TripSummaryToast {

    private static final String TAG = "TripSummaryToast";
    private static final long DEFAULT_DURATION_MS = 60_000L;

    public static final class SummaryData {
        public final long durationMs;
        public final double distanceKm;
        public final double tripKwh;
        public final double stationaryKwh;
        public final double regenKwh;
        public final double climateKwh;
        public final double avgSpeedKmh;
        public final double avgConsPer100;
        public final double drivingConsPer100;

        public SummaryData(long durationMs, double distanceKm, double tripKwh,
                           double stationaryKwh, double regenKwh, double climateKwh,
                           double avgSpeedKmh, double avgConsPer100, double drivingConsPer100) {
            this.durationMs = durationMs;
            this.distanceKm = distanceKm;
            this.tripKwh = tripKwh;
            this.stationaryKwh = stationaryKwh;
            this.regenKwh = regenKwh;
            this.climateKwh = climateKwh;
            this.avgSpeedKmh = avgSpeedKmh;
            this.avgConsPer100 = avgConsPer100;
            this.drivingConsPer100 = drivingConsPer100;
        }
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static View activeView;
    private static Runnable activeDismissTask;

    private TripSummaryToast() {
    }

    public static void show(Context ctx, SummaryData data) {
        show(ctx, data, DEFAULT_DURATION_MS);
    }

    public static void show(Context ctx, SummaryData data, long durationMs) {
        if (ctx == null || data == null) return;
        Context appCtx = ctx.getApplicationContext();
        MAIN_HANDLER.post(() -> showOnMain(appCtx, data, Math.max(3_500L, durationMs)));
    }

    private static void showOnMain(Context appCtx, SummaryData data, long durationMs) {
        dismissCurrent(appCtx);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(appCtx)) {
            showFallbackExtendedSystemToast(appCtx, data, durationMs);
            return;
        }

        WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            showFallbackExtendedSystemToast(appCtx, data, durationMs);
            return;
        }

        float d = appCtx.getResources().getDisplayMetrics().density;
        int textPrimary = ContextCompat.getColor(appCtx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(appCtx, R.color.dark_tech_text_secondary);
        int accent = ThemeManager.getEffectiveCardAccentColor(appCtx);

        LinearLayout root = new LinearLayout(appCtx);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = Math.round(16 * d);
        int padV = Math.round(12 * d);
        root.setPadding(padH, padV, padH, padV);

        GradientDrawable bg = CardManager.buildCardBackgroundDrawable(
                appCtx, Math.round(14 * d), 94, d);
        bg.setStroke(Math.max(2, Math.round(1.5f * d)), CardManager.withOpacityPct(accent, 75));
        root.setBackground(bg);
        root.setElevation(10f * d);

        LinearLayout topRow = new LinearLayout(appCtx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(appCtx);
        titleTv.setText("Поездка завершена · " + formatDuration(data.durationMs));
        titleTv.setTextColor(accent);
        titleTv.setTextSize(14.5f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(titleTv);

        TextView closeTv = new TextView(appCtx);
        closeTv.setText("✕");
        closeTv.setTextColor(textSecondary);
        closeTv.setTextSize(15f);
        closeTv.setPadding(Math.round(10 * d), 0, 0, 0);
        topRow.addView(closeTv);
        root.addView(topRow);

        LinearLayout gridRow = new LinearLayout(appCtx);
        gridRow.setOrientation(LinearLayout.HORIZONTAL);
        gridRow.setPadding(0, Math.round(8 * d), 0, Math.round(6 * d));

        String avgStr = data.avgConsPer100 >= 0
                ? String.format(Locale.US, "%.1f", data.avgConsPer100)
                : "--";
        String driveStr = data.drivingConsPer100 >= 0
                ? String.format(Locale.US, "%.1f", data.drivingConsPer100)
                : "--";

        addCell(appCtx, gridRow, "Пробег",
                String.format(Locale.US, "%.1f км", data.distanceKm), textPrimary, textSecondary);
        addCell(appCtx, gridRow, "Потрачено",
                String.format(Locale.US, "%.2f кВт·ч", data.tripKwh), accent, textSecondary);
        addCell(appCtx, gridRow, "Ср. /100 км",
                avgStr, textPrimary, textSecondary);
        addCell(appCtx, gridRow, "В движении",
                driveStr, textPrimary, textSecondary);
        root.addView(gridRow);

        StringBuilder details = new StringBuilder(String.format(Locale.US,
                "Ср. скорость: %.0f км/ч · Стоянка: %.2f кВт·ч",
                Math.max(0.0, data.avgSpeedKmh), Math.max(0.0, data.stationaryKwh)));
        if (data.regenKwh >= 0.02) {
            details.append(String.format(Locale.US, " · ♻ +%.2f", data.regenKwh));
        }
        if (data.climateKwh >= 0.02) {
            details.append(String.format(Locale.US, " · Климат: %.2f", data.climateKwh));
        }
        TextView footerTv = new TextView(appCtx);
        footerTv.setText(details.toString());
        footerTv.setTextColor(textSecondary);
        footerTv.setTextSize(12f);
        root.addView(footerTv);

        int windowType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                Math.round(440 * d),
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = Math.round(118 * d);

        final long shownAtUptime = SystemClock.uptimeMillis();
        root.setAlpha(0f);
        root.setTranslationY(24f * d);
        root.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dismissCurrent(appCtx);
                return true;
            }
            if (action == MotionEvent.ACTION_OUTSIDE
                    && SystemClock.uptimeMillis() - shownAtUptime >= 250L) {
                dismissCurrent(appCtx);
                return false;
            }
            return false;
        });

        try {
            wm.addView(root, lp);
            activeView = root;
            root.animate().alpha(1f).translationY(0f).setDuration(220L).start();
            activeDismissTask = () -> dismissCurrent(appCtx);
            MAIN_HANDLER.postDelayed(activeDismissTask, durationMs);
        } catch (Throwable t) {
            Log.w(TAG, "Не удалось показать оверлей-сводку, откат на Toast: " + t.getMessage());
            showFallbackExtendedSystemToast(appCtx, data, durationMs);
        }
    }

    private static void dismissCurrent(Context appCtx) {
        if (activeDismissTask != null) {
            MAIN_HANDLER.removeCallbacks(activeDismissTask);
            activeDismissTask = null;
        }
        final View view = activeView;
        activeView = null;
        if (view == null) return;
        WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        view.animate()
                .alpha(0f)
                .setDuration(180L)
                .withEndAction(() -> {
                    try {
                        wm.removeViewImmediate(view);
                    } catch (Throwable ignored) {
                    }
                })
                .start();
    }

    private static void showFallbackExtendedSystemToast(Context appCtx, SummaryData data, long durationMs) {
        String consStr = data.avgConsPer100 >= 0
                ? String.format(Locale.US, "%.1f кВт·ч/100км", data.avgConsPer100)
                : "-- кВт·ч/100км";
        String msg = String.format(Locale.US,
                "Поездка завершена (%s)\n%.1f км · %.2f кВт·ч · %s\nСр. %.0f км/ч · Стоянка %.2f · ♻ +%.2f",
                formatDuration(data.durationMs),
                data.distanceKm,
                data.tripKwh,
                consStr,
                Math.max(0.0, data.avgSpeedKmh),
                Math.max(0.0, data.stationaryKwh),
                Math.max(0.0, data.regenKwh));
        long endAt = System.currentTimeMillis() + Math.min(durationMs, 10_000L);
        Runnable repeat = new Runnable() {
            @Override
            public void run() {
                Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show();
                if (System.currentTimeMillis() + 3000L < endAt) {
                    MAIN_HANDLER.postDelayed(this, 3000L);
                }
            }
        };
        repeat.run();
    }

    private static void addCell(Context ctx, LinearLayout parent,
                                String label, String value, int valColor, int lblColor) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView lTv = new TextView(ctx);
        lTv.setText(label);
        lTv.setTextColor(lblColor);
        lTv.setTextSize(10.5f);
        col.addView(lTv);

        TextView vTv = new TextView(ctx);
        vTv.setText(value);
        vTv.setTextColor(valColor);
        vTv.setTextSize(14f);
        vTv.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(vTv);

        parent.addView(col);
    }

    private static String formatDuration(long durationMs) {
        long totalSec = Math.max(0L, durationMs / 1000L);
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0) {
            return String.format(Locale.US, "%d ч %02d мин", hours, mins);
        }
        if (mins > 0) {
            return String.format(Locale.US, "%d мин", mins);
        }
        return String.format(Locale.US, "%d сек", secs);
    }
}
