package cn.youth996.ui.service;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Всплывающее окно обогрева передних сидений (водитель / пассажир) поверх любых приложений.
 * Отдельное окно от климата.
 *
 * Управление кнопками руля при открытом окне:
 * - Переключение треков: переключение акцента и управления между водительским и пассажирским сиденьем.
 * - Колесико громкости: цикл обогрева выбранного сиденья по кругу (1 стадия -> 2 стадия -> Выкл).
 */
final class SeatHeatingPopup {

    static final int SEAT_DRIVER = 0;
    static final int SEAT_PASSENGER = 1;

    interface Host {
        int overlayType();
        int driverStage();
        int passengerStage();
        void setSeatStage(int seat, int stage);
        void requestRefresh();
        void toast(String message);
        Bitmap asset(String path);
    }

    private static final String TAG = "SeatHeatingPopup";
    private static final long AUTO_HIDE_MS = 12_000L;
    private static final long REFRESH_MS = 2_000L;

    private static final int COLOR_PANEL = 0xF2121A22;
    private static final int COLOR_CARD_IDLE = 0x1AFFFFFF;
    private static final int COLOR_CARD_FOCUS = 0x2EFFFFFF;
    private static final int COLOR_BORDER_IDLE = 0x2AFFFFFF;
    private static final int COLOR_ACCENT_FOCUS = 0xFF00C8E8;
    private static final int COLOR_STAGE_1 = 0xFFFF9800;
    private static final int COLOR_STAGE_2 = 0xFFFF5722;
    private static final int COLOR_BTN = 0x33FFFFFF;

    private final Context context;
    private final Host host;
    private final WindowManager windowManager;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private LinearLayout driverCard;
    private LinearLayout passengerCard;
    private ImageView driverSeatIcon;
    private ImageView passengerSeatIcon;
    private TextView driverFocusBadge;
    private TextView passengerFocusBadge;
    private TextView driverStageText;
    private TextView passengerStageText;
    private View driverBar1;
    private View driverBar2;
    private View passengerBar1;
    private View passengerBar2;
    private final TextView[] driverStageBtns = new TextView[3];
    private final TextView[] passengerStageBtns = new TextView[3];

    private int selectedSeat = SEAT_DRIVER;
    private boolean shown;

    private final Runnable hideRunnable = this::hide;
    private final Runnable refreshTicker = new Runnable() {
        @Override
        public void run() {
            if (!shown) {
                return;
            }
            host.requestRefresh();
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    SeatHeatingPopup(Context context, Host host) {
        this.context = context.getApplicationContext();
        this.host = host;
        this.windowManager = (WindowManager) this.context.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isShown() {
        return shown;
    }

    void show() {
        if (shown) {
            touch();
            return;
        }
        if (!Settings.canDrawOverlays(context)) {
            host.toast("Нет разрешения «Поверх других окон»");
            return;
        }
        if (root == null) {
            buildView();
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(430),
                WindowManager.LayoutParams.WRAP_CONTENT,
                host.overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.START;
        lp.x = dp(12);
        lp.y = dp(56);
        try {
            windowManager.addView(root, lp);
            shown = true;
        } catch (Exception e) {
            Log.e(TAG, "Не удалось показать окно обогрева сидений: " + e.getMessage());
            return;
        }
        refresh();
        host.requestRefresh();
        touch();
        handler.removeCallbacks(refreshTicker);
        handler.postDelayed(refreshTicker, REFRESH_MS);
    }

    void hide() {
        handler.removeCallbacks(hideRunnable);
        handler.removeCallbacks(refreshTicker);
        if (!shown) {
            return;
        }
        shown = false;
        try {
            windowManager.removeView(root);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка скрытия окна обогрева сидений: " + e.getMessage());
        }
    }

    void refresh() {
        if (!shown || root == null) {
            return;
        }
        updateSeatCard(
                SEAT_DRIVER,
                host.driverStage(),
                driverCard,
                driverSeatIcon,
                driverFocusBadge,
                driverStageText,
                driverBar1,
                driverBar2,
                driverStageBtns
        );
        updateSeatCard(
                SEAT_PASSENGER,
                host.passengerStage(),
                passengerCard,
                passengerSeatIcon,
                passengerFocusBadge,
                passengerStageText,
                passengerBar1,
                passengerBar2,
                passengerStageBtns
        );
    }

    /** Переключение акцента между водительским и пассажирским сиденьями (кнопки треков). */
    void switchSeatFocus() {
        if (!shown) {
            return;
        }
        selectedSeat = (selectedSeat == SEAT_DRIVER) ? SEAT_PASSENGER : SEAT_DRIVER;
        touch();
        refresh();
    }

    /**
     * Цикл обогрева выбранного сиденья по кругу (колесико громкости):
     * Вперёд (громкость +): Выкл (0) -> 1 стадия (1) -> 2 стадия (2) -> Выкл (0)
     * Назад  (громкость -): Выкл (0) -> 2 стадия (2) -> 1 стадия (1) -> Выкл (0)
     */
    void cycleSelectedSeatHeating(int direction) {
        if (!shown) {
            return;
        }
        touch();
        int current = selectedSeat == SEAT_DRIVER ? host.driverStage() : host.passengerStage();
        int next;
        if (direction >= 0) {
            next = (current + 1) % 3;
        } else {
            next = (current + 2) % 3;
        }
        host.setSeatStage(selectedSeat, next);
        refresh();
    }

    private void buildView() {
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(14));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(COLOR_PANEL);
        panel.setCornerRadius(dp(20));
        panel.setStroke(dp(1), 0x33FFFFFF);
        root.setBackground(panel);
        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_OUTSIDE) {
                hide();
                return true;
            }
            return false;
        });

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText("Обогрев сидений");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(38), 1f));

        TextView close = new TextView(context);
        close.setText("✕");
        close.setTextColor(Color.WHITE);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        close.setGravity(Gravity.CENTER);
        close.setClickable(true);
        close.setOnClickListener(v -> hide());
        header.addView(close, new LinearLayout.LayoutParams(dp(44), dp(38)));
        root.addView(header);

        LinearLayout cardsRow = new LinearLayout(context);
        cardsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cardsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardsLp.topMargin = dp(10);
        root.addView(cardsRow, cardsLp);

        driverCard = createSeatCard(SEAT_DRIVER, "Водитель", true);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = dp(6);
        cardsRow.addView(driverCard, leftLp);

        passengerCard = createSeatCard(SEAT_PASSENGER, "Пассажир", false);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rightLp.leftMargin = dp(6);
        cardsRow.addView(passengerCard, rightLp);

        TextView hint = new TextView(context);
        hint.setText("Треки: Водитель ↔ Пассажир · Громкость: 1 → 2 → Выкл");
        hint.setTextColor(0x88FFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(10);
        root.addView(hint, hintLp);
    }

    private LinearLayout createSeatCard(final int seat, String label, boolean isDriver) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setClickable(true);
        card.setOnClickListener(v -> {
            touch();
            selectedSeat = seat;
            int current = isDriver ? host.driverStage() : host.passengerStage();
            host.setSeatStage(seat, (current + 1) % 3);
            refresh();
        });

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView seatIcon = new ImageView(context);
        seatIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap seatBmp = host.asset(isDriver
                ? "webui/img/navbar/seat_heat_left.png"
                : "webui/img/navbar/seat_heat_right.png");
        if (seatBmp != null) {
            seatIcon.setImageBitmap(seatBmp);
        }
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        iconLp.rightMargin = dp(6);
        topRow.addView(seatIcon, iconLp);

        TextView title = new TextView(context);
        title.setText(label);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topRow.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = new TextView(context);
        badge.setText("АКТИВНО");
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setPadding(dp(6), dp(2), dp(6), dp(2));
        topRow.addView(badge, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(topRow);

        TextView stageText = new TextView(context);
        stageText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        stageText.setTypeface(Typeface.DEFAULT_BOLD);
        stageText.setGravity(Gravity.START);
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stageLp.topMargin = dp(8);
        card.addView(stageText, stageLp);

        LinearLayout bars = new LinearLayout(context);
        bars.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams barsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6));
        barsLp.topMargin = dp(8);
        card.addView(bars, barsLp);

        View bar1 = new View(context);
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, dp(6), 1f);
        b1Lp.rightMargin = dp(3);
        bars.addView(bar1, b1Lp);

        View bar2 = new View(context);
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, dp(6), 1f);
        b2Lp.leftMargin = dp(3);
        bars.addView(bar2, b2Lp);

        LinearLayout btnRow = new LinearLayout(context);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = dp(10);
        card.addView(btnRow, btnRowLp);

        String[] labels = {"Выкл", "1", "2"};
        TextView[] refs = isDriver ? driverStageBtns : passengerStageBtns;
        for (int i = 0; i < 3; i++) {
            final int targetStage = i;
            TextView b = new TextView(context);
            b.setText(labels[i]);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setGravity(Gravity.CENTER);
            b.setTextColor(Color.WHITE);
            b.setClickable(true);
            b.setOnClickListener(v -> {
                touch();
                selectedSeat = seat;
                host.setSeatStage(seat, targetStage);
                refresh();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1f);
            if (i > 0) lp.leftMargin = dp(4);
            btnRow.addView(b, lp);
            refs[i] = b;
        }

        if (isDriver) {
            driverSeatIcon = seatIcon;
            driverFocusBadge = badge;
            driverStageText = stageText;
            driverBar1 = bar1;
            driverBar2 = bar2;
        } else {
            passengerSeatIcon = seatIcon;
            passengerFocusBadge = badge;
            passengerStageText = stageText;
            passengerBar1 = bar1;
            passengerBar2 = bar2;
        }
        return card;
    }

    private void updateSeatCard(int seat, int stage,
                                LinearLayout card, ImageView seatIcon, TextView badge, TextView stageText,
                                View bar1, View bar2, TextView[] buttons) {
        boolean focused = (selectedSeat == seat);
        int clampedStage = Math.max(0, Math.min(2, stage));

        int strokeColor;
        if (focused) {
            if (clampedStage == 2) {
                strokeColor = COLOR_STAGE_2;
            } else if (clampedStage == 1) {
                strokeColor = COLOR_STAGE_1;
            } else {
                strokeColor = COLOR_ACCENT_FOCUS;
            }
        } else {
            strokeColor = COLOR_BORDER_IDLE;
        }

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(focused ? COLOR_CARD_FOCUS : COLOR_CARD_IDLE);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(focused ? 2 : 1), strokeColor);
        card.setBackground(bg);

        if (seatIcon != null) {
            int iconColor;
            if (clampedStage == 2) {
                iconColor = COLOR_STAGE_2;
            } else if (clampedStage == 1) {
                iconColor = COLOR_STAGE_1;
            } else {
                iconColor = 0xCCFFFFFF;
            }
            seatIcon.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
        }

        if (badge != null) {
            badge.setVisibility(focused ? View.VISIBLE : View.INVISIBLE);
            badge.setTextColor(0xFF0A141C);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(strokeColor);
            badgeBg.setCornerRadius(dp(6));
            badge.setBackground(badgeBg);
        }

        if (stageText != null) {
            if (clampedStage == 2) {
                stageText.setText("2 стадия");
                stageText.setTextColor(COLOR_STAGE_2);
            } else if (clampedStage == 1) {
                stageText.setText("1 стадия");
                stageText.setTextColor(COLOR_STAGE_1);
            } else {
                stageText.setText("Выкл");
                stageText.setTextColor(0x99FFFFFF);
            }
        }

        if (bar1 != null && bar2 != null) {
            int bar1Color = clampedStage >= 1
                    ? (clampedStage == 2 ? COLOR_STAGE_2 : COLOR_STAGE_1)
                    : 0x28FFFFFF;
            int bar2Color = clampedStage == 2 ? COLOR_STAGE_2 : 0x28FFFFFF;
            bar1.setBackground(rounded(bar1Color, dp(3)));
            bar2.setBackground(rounded(bar2Color, dp(3)));
        }

        for (int i = 0; i < buttons.length; i++) {
            TextView b = buttons[i];
            if (b == null) continue;
            boolean active = (i == clampedStage);
            int btnColor;
            if (active) {
                if (i == 2) {
                    btnColor = COLOR_STAGE_2;
                } else if (i == 1) {
                    btnColor = COLOR_STAGE_1;
                } else {
                    btnColor = 0x55FFFFFF;
                }
            } else {
                btnColor = COLOR_BTN;
            }
            b.setBackground(rounded(btnColor, dp(10)));
            b.setTextColor(active ? Color.WHITE : 0xB3FFFFFF);
        }
    }

    private void touch() {
        handler.removeCallbacks(hideRunnable);
        handler.postDelayed(hideRunnable, AUTO_HIDE_MS);
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
