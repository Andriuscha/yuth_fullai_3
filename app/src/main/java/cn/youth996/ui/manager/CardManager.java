package cn.youth996.ui.manager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import cn.youth996.ui.R;
import cn.youth996.ui.core.AppInfo;
import cn.youth996.ui.core.CardConfigDialogs;
import cn.youth996.ui.core.CardPreferences;
import cn.youth996.ui.core.FloatingWindowManager;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.TripHistoryDialog;
import cn.youth996.ui.telemetry.BydMetricRegistry;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;
import cn.youth996.ui.telemetry.TripEnergyTracker;

public class CardManager {

    private final Activity activity;
    private final LinearLayout cardContainer;
    private final HorizontalScrollView cardScrollView;
    private final Handler handler;

    private View navigationCard;
    private View musicCard;
    private View vehicleControlCard;
    private View tirePressureCard;
    private View techInfoCard;
    private View frequentAppsCard;

    private final List<AppInfo> frequentApps;
    private List<AppInfo> installedApps;
    private final SharedPreferences prefs;

    private int cardHeightPx;
    private int cardPaddingPx;

    private BydVehicleSnapshot lastSnapshot;
    private float[] lastKnownTireKpa = new float[]{-1f, -1f, -1f, -1f};

    // Кэшированные тайлы нижней карточки «Авто-телеметрия» и карточек авто/шин
    private List<String> boundTechMetricIds = new ArrayList<>();
    private final List<TextView> techCardLabelViews = new ArrayList<>();
    private final List<TextView> techCardValueViews = new ArrayList<>();
    private final List<String> techCardLastTexts = new ArrayList<>();
    private final List<Integer> techCardLastTones = new ArrayList<>();

    private final TextView[] vcLabels = new TextView[8];
    private final TextView[] vcValues = new TextView[8];
    private final String[] vcLastTexts = new String[8];
    private final int[] vcLastColors = new int[8];

    private final TextView[] tirePressViews = new TextView[4];
    private final TextView[] tireTempViews = new TextView[4];
    private final String[] tireLastPressTexts = new String[4];
    private final int[] tireLastPressColors = new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    private final String[] tireLastTempTexts = new String[4];

    private Bitmap defaultMusicCoverBitmap;
    private Bitmap lastMusicCardBitmap;

    private static final String PREFS_NAME = "frequent_apps_prefs";
    private static final String KEY_FREQUENT_APPS = "frequent_apps";
    private static final String KEY_FREQUENT_APPS_ORDER = "frequent_apps_order";
    private static final int MAX_FREQUENT_APPS = 8;

    private static final int[] FREQUENT_BTN_IDS = {
            R.id.btn_app_1, R.id.btn_app_2, R.id.btn_app_3, R.id.btn_app_4,
            R.id.btn_app_5, R.id.btn_app_6, R.id.btn_app_7, R.id.btn_app_8
    };
    private static final int[] FREQUENT_IMG_IDS = {
            R.id.img_app_1, R.id.img_app_2, R.id.img_app_3, R.id.img_app_4,
            R.id.img_app_5, R.id.img_app_6, R.id.img_app_7, R.id.img_app_8
    };
    private static final int[] FREQUENT_TEXT_IDS = {
            R.id.text_app_1, R.id.text_app_2, R.id.text_app_3, R.id.text_app_4,
            R.id.text_app_5, R.id.text_app_6, R.id.text_app_7, R.id.text_app_8
    };

    public CardManager(Activity activity, LinearLayout cardContainer, HorizontalScrollView cardScrollView) {
        this.activity = activity;
        this.cardContainer = cardContainer;
        this.cardScrollView = cardScrollView;
        this.handler = new Handler(Looper.getMainLooper());
        this.frequentApps = new ArrayList<>();
        this.installedApps = new ArrayList<>();
        this.prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public void setInstalledApps(List<AppInfo> apps) {
        this.installedApps = apps;
        loadFrequentApps();
        updateFrequentAppsDisplay();
    }

    public void initializeCards() {
        LayoutInflater inflater = LayoutInflater.from(activity);

        navigationCard = inflater.inflate(R.layout.card_navigation, cardContainer, false);
        musicCard = inflater.inflate(R.layout.card_music, cardContainer, false);
        vehicleControlCard = inflater.inflate(R.layout.card_vehicle_control, cardContainer, false);
        tirePressureCard = inflater.inflate(R.layout.card_tire_pressure, cardContainer, false);
        techInfoCard = inflater.inflate(R.layout.card_tech_info, cardContainer, false);
        frequentAppsCard = inflater.inflate(R.layout.card_frequent_apps, cardContainer, false);

        cardContainer.addView(navigationCard);
        cardContainer.addView(musicCard);
        cardContainer.addView(vehicleControlCard);
        cardContainer.addView(tirePressureCard);
        cardContainer.addView(techInfoCard);
        cardContainer.addView(frequentAppsCard);

        setupNavigationCard();
        setupMusicCard();
        setupVehicleControlCard();
        setupTirePressureCard();
        setupTechInfoCard();
        setupFrequentAppsCard();

        setupCardLongPressMenu(navigationCard, CardPreferences.CARD_NAV);
        setupCardLongPressMenu(musicCard, CardPreferences.CARD_MUSIC);
        setupCardLongPressMenu(vehicleControlCard, CardPreferences.CARD_VEHICLE);
        setupCardLongPressMenu(tirePressureCard, CardPreferences.CARD_TIRE);
        setupCardLongPressMenu(techInfoCard, CardPreferences.CARD_TECH);
        setupCardLongPressMenu(frequentAppsCard, CardPreferences.CARD_APPS);

        applyConfiguration();
        lastSnapshot = BydTelemetryManager.get().getSnapshot();
        updateTelemetry(lastSnapshot);
    }

    private void setupCardLongPressMenu(View card, String cardId) {
        if (card == null) return;
        card.setOnLongClickListener(v -> {
            CardConfigDialogs.showSingleCardConfigDialog(activity, cardId, this::applyConfiguration);
            return true;
        });
    }

    /**
     * Применить все настройки размеров, внешнего вида, видимости и выводимой информации карточек.
     */
    public void applyConfiguration() {
        if (cardScrollView != null) {
            boolean showCards = CardPreferences.isShowCards(activity);
            cardScrollView.setVisibility(showCards ? View.VISIBLE : View.GONE);
        }

        float density = activity.getResources().getDisplayMetrics().density;
        int targetHeightDp = CardPreferences.getCardHeightDp(activity);
        int targetHeightPx = Math.round(targetHeightDp * density);
        int buttonSizeDp = Math.max(40, targetHeightDp - 24);
        int buttonSizePx = Math.round(buttonSizeDp * density);
        int iconSizeDp = Math.max(24, Math.round(buttonSizeDp * 0.68f));
        int iconSizePx = Math.round(iconSizeDp * density);
        int paddingDp = Math.max(6, Math.round(targetHeightDp * 0.09f));
        int paddingPx = Math.round(paddingDp * density);

        this.cardHeightPx = targetHeightPx;
        this.cardPaddingPx = paddingPx;

        float textScale = Math.max(0.78f, Math.min(1.35f, targetHeightDp / 100f));
        int cornerPx = Math.round(CardPreferences.getCardCornerRadiusDp(activity) * density);
        int alphaPct = CardPreferences.getCardAlphaPct(activity);
        boolean shadow = CardPreferences.isCardShadow(activity);
        float elevationPx = shadow ? (4f * density) : 0f;

        applyCardShell(navigationCard, CardPreferences.CARD_NAV, targetHeightPx, paddingPx, cornerPx, alphaPct, elevationPx, density);
        applyCardShell(musicCard, CardPreferences.CARD_MUSIC, targetHeightPx, paddingPx, cornerPx, alphaPct, elevationPx, density);
        applyCardShell(vehicleControlCard, CardPreferences.CARD_VEHICLE, targetHeightPx, paddingPx, cornerPx, alphaPct, elevationPx, density);
        applyCardShell(tirePressureCard, CardPreferences.CARD_TIRE, targetHeightPx, paddingPx, cornerPx, alphaPct, elevationPx, density);
        applyCardShell(techInfoCard, CardPreferences.CARD_TECH, targetHeightPx, paddingPx, cornerPx, alphaPct, elevationPx, density);
        applyCardShell(frequentAppsCard, CardPreferences.CARD_APPS, targetHeightPx, paddingPx, cornerPx, alphaPct, elevationPx, density);

        applyNavigationConfig(buttonSizePx, iconSizePx);
        applyMusicConfig(targetHeightDp, paddingDp, textScale, density);
        applyVehicleControlConfig(targetHeightDp, paddingPx, textScale, density);
        applyTireConfig(targetHeightDp, textScale, density);
        applyTechInfoCardConfig(targetHeightDp, textScale, density);
        applyFrequentAppsConfig(targetHeightDp, iconSizePx, textScale, density);

        java.util.Arrays.fill(vcLastTexts, null);
        java.util.Arrays.fill(vcLastColors, Integer.MIN_VALUE);
        java.util.Arrays.fill(tireLastPressColors, Integer.MIN_VALUE);
        java.util.Collections.fill(techCardLastTones, Integer.MIN_VALUE);
        if (lastSnapshot != null) {
            updateTelemetry(lastSnapshot);
        } else {
            renderVehicleTripStats();
            renderTireValues();
        }
        if (activity instanceof MainActivity) {
            ((MainActivity) activity).refreshBottomSafeAreaDelayed();
        }
    }

    private void applyCardShell(View card, String cardId, int heightPx, int paddingPx,
                                int cornerPx, int alphaPct, float elevationPx, float density) {
        if (card == null) return;
        boolean enabled = CardPreferences.isCardEnabled(activity, cardId);
        card.setVisibility(enabled ? View.VISIBLE : View.GONE);

        ViewGroup.LayoutParams lp = card.getLayoutParams();
        if (lp != null) {
            lp.height = heightPx;
            int customW = CardPreferences.getCustomCardWidthDp(activity, cardId);
            if (CardPreferences.CARD_APPS.equals(cardId) && customW <= 0
                    && CardPreferences.getCardWidthScalePct(activity) == CardPreferences.DEFAULT_WIDTH_SCALE) {
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            } else {
                lp.width = Math.round(CardPreferences.getEffectiveCardWidthDp(activity, cardId) * density);
            }
            card.setLayoutParams(lp);
        }

        card.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);
        card.setElevation(alphaPct <= 0 ? 0f : elevationPx);
        card.setBackground(buildCardBackgroundDrawable(activity, cornerPx, alphaPct, density));
        card.setClipToOutline(true);
    }

    public static GradientDrawable buildCardBackgroundDrawable(Context ctx, int cornerPx, int alphaPct, float density) {
        int clampedPct = Math.max(0, Math.min(100, alphaPct));
        GradientDrawable gd;
        if (clampedPct <= 0) {
            gd = new GradientDrawable();
            gd.setShape(GradientDrawable.RECTANGLE);
            gd.setCornerRadius(cornerPx);
            gd.setColor(Color.TRANSPARENT);
            gd.setStroke(0, Color.TRANSPARENT);
            return gd;
        }
        int[] colors = ThemeManager.getSurfaceGradientColors(ctx, ThemeManager.SURFACE_CARD);
        int start = withOpacityPct(colors[0], clampedPct);
        int center = withOpacityPct(colors[1], clampedPct);
        int end = withOpacityPct(colors[2], clampedPct);
        int strokeBase = ThemeManager.getEffectiveStrokeColor(ctx);
        int strokeAlpha = Math.round(Color.alpha(strokeBase) * (clampedPct / 100f));
        int stroke = (strokeBase & 0x00FFFFFF) | (Math.max(0, Math.min(255, strokeAlpha)) << 24);

        gd = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{start, center, end});
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(cornerPx);
        gd.setStroke(Math.max(1, Math.round(1 * density)), stroke);
        return gd;
    }

    public static int withOpacityPct(int color, int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        int alpha = Math.round(255f * (clamped / 100f));
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    private void applyNavigationConfig(int buttonSizePx, int iconSizePx) {
        if (navigationCard == null) return;
        boolean showShortcuts = CardPreferences.isNavShowShortcuts(activity);
        View btnHome = navigationCard.findViewById(R.id.btn_nav_home);
        View btnCompany = navigationCard.findViewById(R.id.btn_nav_company);
        if (btnHome != null) btnHome.setVisibility(showShortcuts ? View.VISIBLE : View.GONE);
        if (btnCompany != null) btnCompany.setVisibility(showShortcuts ? View.VISIBLE : View.GONE);

        setImageSize(navigationCard.findViewById(R.id.img_nav_icon), Math.min(buttonSizePx, iconSizePx + 12));
        setImageSize(navigationCard.findViewById(R.id.img_nav_home), Math.round(iconSizePx * 0.85f));
        setImageSize(navigationCard.findViewById(R.id.img_nav_company), Math.round(iconSizePx * 0.85f));
    }

    private void applyMusicConfig(int heightDp, int paddingDp, float textScale, float density) {
        if (musicCard == null) return;
        boolean showCover = CardPreferences.isMusicShowCover(activity);
        boolean showControls = CardPreferences.isMusicShowControls(activity);
        int cardWidthDp = CardPreferences.getEffectiveCardWidthDp(activity, CardPreferences.CARD_MUSIC);
        int innerWidthDp = Math.max(100, cardWidthDp - paddingDp * 2);

        int coverDp = showCover ? Math.max(36, Math.min(84, heightDp - 24)) : 0;
        int prevNextDp = Math.max(28, Math.min(36, Math.round(36 * textScale)));
        int playDp = Math.max(34, Math.min(44, Math.round(44 * textScale)));
        int textGapDp = showCover ? 10 : 0;
        int controlsGapDp = 6;
        int minTextDp = 64;

        if (showControls) {
            int controlsTotalDp = prevNextDp * 2 + playDp;
            int neededNoText = coverDp + textGapDp + controlsGapDp + controlsTotalDp;
            if (innerWidthDp - neededNoText < minTextDp) {
                if (showCover) {
                    coverDp = Math.max(32, Math.min(coverDp, Math.round(innerWidthDp * 0.22f)));
                    textGapDp = 6;
                }
                controlsGapDp = 4;
                int availForControls = Math.max(82, innerWidthDp - minTextDp - coverDp - textGapDp - controlsGapDp);
                if (controlsTotalDp > availForControls) {
                    float shrink = Math.max(0.70f, availForControls / (float) controlsTotalDp);
                    prevNextDp = Math.max(26, Math.round(prevNextDp * shrink));
                    playDp = Math.max(30, Math.round(playDp * shrink));
                }
            }
        }

        ImageView cover = musicCard.findViewById(R.id.img_album_cover);
        if (cover != null) {
            cover.setVisibility(showCover ? View.VISIBLE : View.GONE);
            int coverPx = Math.round(coverDp * density);
            ViewGroup.LayoutParams clp = cover.getLayoutParams();
            clp.width = coverPx;
            clp.height = coverPx;
            cover.setLayoutParams(clp);
        }

        View textLayout = musicCard.findViewById(R.id.layout_music_card_text);
        if (textLayout != null && textLayout.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams tlp = (ViewGroup.MarginLayoutParams) textLayout.getLayoutParams();
            tlp.setMarginStart(Math.round(textGapDp * density));
            textLayout.setLayoutParams(tlp);
        }

        View controlsContainer = musicCard.findViewById(R.id.layout_music_card_controls);
        if (controlsContainer != null) {
            controlsContainer.setVisibility(showControls ? View.VISIBLE : View.GONE);
            if (controlsContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams clp = (ViewGroup.MarginLayoutParams) controlsContainer.getLayoutParams();
                clp.setMarginStart(Math.round(controlsGapDp * density));
                controlsContainer.setLayoutParams(clp);
            }
        }

        setImageSize(musicCard.findViewById(R.id.btn_previous), Math.round(prevNextDp * density));
        setImageSize(musicCard.findViewById(R.id.btn_play_pause), Math.round(playDp * density));
        setImageSize(musicCard.findViewById(R.id.btn_next), Math.round(prevNextDp * density));

        TextView title = musicCard.findViewById(R.id.text_song_title);
        TextView artist = musicCard.findViewById(R.id.text_song_artist);
        if (title != null) title.setTextSize(15f * textScale);
        if (artist != null) artist.setTextSize(12f * textScale);
    }

    private void applyVehicleControlConfig(int heightDp, int paddingPx, float textScale, float density) {
        if (vehicleControlCard == null) return;
        int cardWidthDp = CardPreferences.getEffectiveCardWidthDp(activity, CardPreferences.CARD_VEHICLE);
        int carColDp = Math.max(46, Math.min(72, Math.round(heightDp * 0.64f)));
        carColDp = Math.min(carColDp, Math.max(44, Math.round(cardWidthDp * 0.19f)));

        View btnCar = vehicleControlCard.findViewById(R.id.btn_vehicle_car);
        if (btnCar != null) {
            ViewGroup.LayoutParams bcp = btnCar.getLayoutParams();
            bcp.width = Math.round(carColDp * density);
            btnCar.setLayoutParams(bcp);
        }

        ImageView imgCar = vehicleControlCard.findViewById(R.id.img_car);
        if (imgCar != null) {
            int innerHeight = Math.max(0, cardHeightPx - paddingPx * 2);
            int carSize = Math.min(innerHeight, Math.round((carColDp - 4) * density));
            carSize = Math.max(Math.round(38 * density), carSize);
            ViewGroup.LayoutParams carParams = imgCar.getLayoutParams();
            carParams.width = carSize;
            carParams.height = carSize;
            imgCar.setLayoutParams(carParams);
        }

        int[] lblIds = {
                R.id.vc_lbl_trip_kwh, R.id.vc_lbl_start_100, R.id.vc_lbl_drive_100, R.id.vc_lbl_park_trip,
                R.id.vc_lbl_day_km, R.id.vc_lbl_day_kwh, R.id.vc_lbl_day_avg, R.id.vc_lbl_day_park
        };
        int[] valIds = {
                R.id.vc_val_trip_kwh, R.id.vc_val_start_100, R.id.vc_val_drive_100, R.id.vc_val_park_trip,
                R.id.vc_val_day_km, R.id.vc_val_day_kwh, R.id.vc_val_day_avg, R.id.vc_val_day_park
        };

        float compactFactor = heightDp < 78 ? 0.90f : 1.0f;
        float fontScale = CardPreferences.getCardFontScalePct(activity, CardPreferences.CARD_VEHICLE) / 100f;
        float lblSp = Math.max(7.2f, 8.4f * textScale * compactFactor * fontScale);
        float valSp = Math.max(9.5f, 11.8f * textScale * compactFactor * fontScale);
        float compactValSp = Math.max(8.6f, 10.3f * textScale * compactFactor * fontScale);

        for (int i = 0; i < 8; i++) {
            vcLabels[i] = vehicleControlCard.findViewById(lblIds[i]);
            vcValues[i] = vehicleControlCard.findViewById(valIds[i]);
            vcLastTexts[i] = null;
            vcLastColors[i] = Integer.MIN_VALUE;
            if (vcLabels[i] != null) {
                vcLabels[i].setTextSize(lblSp);
            }
            if (vcValues[i] != null) {
                vcValues[i].setTextSize((i == 0 || i == 3 || i == 7) ? compactValSp : valSp);
            }
        }
    }

    private void applyTireConfig(int heightDp, float textScale, float density) {
        if (tirePressureCard == null) return;
        boolean showTemp = CardPreferences.isTireShowTemp(activity);
        boolean useKpa = CardPreferences.isTireUnitKpa(activity);

        ImageView imgCarTy = tirePressureCard.findViewById(R.id.img_car_ty);
        if (imgCarTy != null) {
            float scale = Math.max(0.75f, Math.min(1.45f, heightDp / 100f));
            ViewGroup.LayoutParams lp = imgCarTy.getLayoutParams();
            lp.width = Math.round(76 * scale * density);
            lp.height = Math.round(52 * scale * density);
            imgCarTy.setLayoutParams(lp);
        }

        int[] pressIds = {R.id.text_tire_fl, R.id.text_tire_fr, R.id.text_tire_rl, R.id.text_tire_rr};
        int[] unitIds = {R.id.text_tire_unit_fl, R.id.text_tire_unit_fr, R.id.text_tire_unit_rl, R.id.text_tire_unit_rr};
        int[] tempIds = {R.id.text_tire_temp_fl, R.id.text_tire_temp_fr, R.id.text_tire_temp_rl, R.id.text_tire_temp_rr};

        String unitLabel = useKpa ? "кПа" : "bar";
        for (int i = 0; i < 4; i++) {
            TextView p = tirePressureCard.findViewById(pressIds[i]);
            TextView u = tirePressureCard.findViewById(unitIds[i]);
            TextView t = tirePressureCard.findViewById(tempIds[i]);
            tirePressViews[i] = p;
            tireTempViews[i] = t;
            tireLastPressTexts[i] = null;
            tireLastPressColors[i] = Integer.MIN_VALUE;
            tireLastTempTexts[i] = null;
            if (p != null) p.setTextSize(14.5f * textScale);
            if (u != null) {
                u.setText(unitLabel);
                u.setTextSize(9f * textScale);
            }
            if (t != null) {
                t.setVisibility(showTemp ? View.VISIBLE : View.GONE);
                t.setTextSize(10f * textScale);
            }
        }
        renderTireValues();
    }

    private void applyTechInfoCardConfig(int heightDp, float textScale, float density) {
        if (techInfoCard == null) return;
        GridLayout grid = techInfoCard.findViewById(R.id.grid_tech_card_items);
        if (grid == null) return;

        List<String> metrics = CardPreferences.getTechCardMetrics(activity);
        int cols = metrics.size() <= 2 ? Math.max(1, metrics.size()) : (metrics.size() <= 4 ? 2 : 3);
        boolean needsRebuild = !metrics.equals(boundTechMetricIds) || grid.getColumnCount() != cols
                || techCardLabelViews.size() != metrics.size();

        if (needsRebuild) {
            boundTechMetricIds = new ArrayList<>(metrics);
            techCardLabelViews.clear();
            techCardValueViews.clear();
            techCardLastTexts.clear();
            techCardLastTones.clear();
            grid.removeAllViews();
            grid.setColumnCount(cols);

            int labelColor = ContextCompat.getColor(activity, R.color.dark_tech_text_secondary);
            int valColor = ContextCompat.getColor(activity, R.color.dark_tech_text);
            int padH = Math.round(4 * density);
            int padV = Math.round(2 * density);

            for (int i = 0; i < metrics.size(); i++) {
                BydMetricRegistry.MetricDef def = BydMetricRegistry.find(metrics.get(i));
                if (def == null) continue;

                LinearLayout tile = new LinearLayout(activity);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_VERTICAL);
                tile.setPadding(padH, padV, padH, padV);

                GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
                glp.width = 0;
                glp.height = 0;
                glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                glp.rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                tile.setLayoutParams(glp);

                TextView lbl = new TextView(activity);
                lbl.setText(def.shortLabel);
                lbl.setTextColor(labelColor);
                lbl.setMaxLines(1);
                lbl.setIncludeFontPadding(false);

                TextView val = new TextView(activity);
                val.setText("--");
                val.setTextColor(valColor);
                val.setMaxLines(1);
                val.setIncludeFontPadding(false);
                val.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));

                tile.addView(lbl);
                tile.addView(val);
                grid.addView(tile);

                techCardLabelViews.add(lbl);
                techCardValueViews.add(val);
                techCardLastTexts.add("--");
                techCardLastTones.add(Integer.MIN_VALUE);
            }
        }

        float fontScale = CardPreferences.getCardFontScalePct(activity, CardPreferences.CARD_TECH) / 100f;
        float labelSp = Math.max(8.5f, 10.0f * textScale * fontScale);
        float valSp = Math.max(11.5f, (metrics.size() > 4 ? 12.8f : 14.2f) * textScale * fontScale);
        if (heightDp < 78) {
            labelSp = Math.max(8.0f, labelSp * 0.92f);
            valSp = Math.max(10.5f, valSp * 0.92f);
        }
        for (int i = 0; i < techCardLabelViews.size(); i++) {
            techCardLabelViews.get(i).setTextSize(labelSp);
            techCardValueViews.get(i).setTextSize(valSp);
        }
    }

    private void applyFrequentAppsConfig(int heightDp, int iconSizePx, float textScale, float density) {
        if (frequentAppsCard == null) return;
        boolean showLabels = CardPreferences.isAppsShowLabels(activity);
        int innerH = Math.max(Math.round(36 * density), cardHeightPx - cardPaddingPx * 2);
        int rowGapPx = Math.round(2 * density);
        int rowH = Math.max(Math.round(18 * density), (innerH - rowGapPx) / 2);
        int colGapPx = Math.round(4 * density);

        int customW = CardPreferences.getCustomCardWidthDp(activity, CardPreferences.CARD_APPS);
        int widthScale = CardPreferences.getCardWidthScalePct(activity);
        int slotW;
        if (customW > 0 || widthScale != CardPreferences.DEFAULT_WIDTH_SCALE) {
            int effW = Math.round(CardPreferences.getEffectiveCardWidthDp(activity, CardPreferences.CARD_APPS) * density);
            int innerW = Math.max(Math.round(140 * density), effW - cardPaddingPx * 2 - colGapPx * 3);
            slotW = Math.max(Math.round(32 * density), innerW / 4);
        } else {
            slotW = Math.max(Math.round(46 * density), Math.round(58 * textScale * density));
        }

        int labelReservePx = showLabels ? Math.round(17 * textScale * density) : Math.round(6 * density);
        int maxIconByRow = Math.max(Math.round(16 * density), rowH - labelReservePx);
        int maxIconBySlot = Math.max(Math.round(16 * density), slotW - Math.round(10 * density));
        int appIconPx = Math.min(Math.min(maxIconByRow, maxIconBySlot),
                Math.min(iconSizePx, Math.round(28 * textScale * density)));
        appIconPx = Math.max(Math.round(16 * density), appIconPx);

        float labelSp = Math.max(7.5f, Math.min(10.5f, 8.8f * textScale));
        if (heightDp < 78) {
            labelSp = Math.max(7.2f, labelSp - 0.8f);
        }

        for (int i = 0; i < MAX_FREQUENT_APPS; i++) {
            View b = frequentAppsCard.findViewById(FREQUENT_BTN_IDS[i]);
            if (b != null) {
                ViewGroup.LayoutParams lp = b.getLayoutParams();
                lp.width = slotW;
                lp.height = rowH;
                b.setLayoutParams(lp);
            }
            setImageSize(frequentAppsCard.findViewById(FREQUENT_IMG_IDS[i]), appIconPx);
            TextView tv = frequentAppsCard.findViewById(FREQUENT_TEXT_IDS[i]);
            if (tv != null) {
                tv.setVisibility(showLabels ? View.VISIBLE : View.GONE);
                tv.setTextSize(labelSp);
            }
        }
    }

    private static void setImageSize(View v, int sizePx) {
        if (v == null || sizePx <= 0) return;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null) {
            lp.width = sizePx;
            lp.height = sizePx;
            v.setLayoutParams(lp);
        }
    }

    /**
     * Обновить телеметрию из {@link BydVehicleSnapshot} для карточки авто, шин и авто-телеметрии.
     */
    public void updateTelemetry(BydVehicleSnapshot s) {
        this.lastSnapshot = s;
        renderVehicleTripStats();
        if (s == null) return;

        // 2. Карточка «Шины»: температуры + давление (если пришло по фидам)
        if (s.tirePressFL != null || s.tirePressFR != null || s.tirePressRL != null || s.tirePressRR != null) {
            if (s.tirePressFL != null) lastKnownTireKpa[0] = s.tirePressFL;
            if (s.tirePressFR != null) lastKnownTireKpa[1] = s.tirePressFR;
            if (s.tirePressRL != null) lastKnownTireKpa[2] = s.tirePressRL;
            if (s.tirePressRR != null) lastKnownTireKpa[3] = s.tirePressRR;
        }
        renderTireValues();

        // 3. Карточка «Авто-телеметрия»
        int count = Math.min(boundTechMetricIds.size(), techCardValueViews.size());
        for (int i = 0; i < count; i++) {
            BydMetricRegistry.MetricDef def = BydMetricRegistry.find(boundTechMetricIds.get(i));
            if (def == null) continue;
            BydMetricRegistry.FormattedValue fv = def.format(s);
            TextView valView = techCardValueViews.get(i);
            if (valView == null) continue;
            if (!fv.text.equals(techCardLastTexts.get(i))) {
                techCardLastTexts.set(i, fv.text);
                valView.setText(fv.text);
            }
            if (fv.tone != techCardLastTones.get(i)) {
                techCardLastTones.set(i, fv.tone);
                valView.setTextColor(colorForTone(fv.tone));
            }
        }
    }

    private void renderVehicleTripStats() {
        if (vehicleControlCard == null) return;
        TripEnergyTracker.TripUiState st = TripEnergyTracker.get().getUiState(activity);
        int textNormal = ContextCompat.getColor(activity, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(activity, R.color.dark_tech_text_secondary);
        int accent = ThemeManager.getEffectiveCardAccentColor(activity);

        String v0;
        if (st.tripKwhSpent == null) {
            v0 = "--";
        } else if (st.tripRegenKwh >= 0.05) {
            v0 = String.format(Locale.US, "%.2f ♻%.1f", st.tripKwhSpent, st.tripRegenKwh);
        } else {
            v0 = String.format(Locale.US, "%.2f", st.tripKwhSpent);
        }
        String v1 = st.consFromStartPer100 != null ? String.format(Locale.US, "%.1f", st.consFromStartPer100) : "--";
        String v2 = st.drivingConsPer100 != null ? String.format(Locale.US, "%.1f", st.drivingConsPer100) : "--";
        String v3 = st.tripClimateKwh >= 0.02
                ? String.format(Locale.US, "%.2f (кл %.2f)", st.tripStationaryKwh, st.tripClimateKwh)
                : String.format(Locale.US, "%.2f", st.tripStationaryKwh);
        String v4 = String.format(Locale.US, "%.1f", st.dailyDistanceKm);
        String v5 = String.format(Locale.US, "%.2f", st.dailyTotalKwh);
        String v6 = st.dailyAvgPer100 != null ? String.format(Locale.US, "%.1f", st.dailyAvgPer100) : "--";
        String v7 = String.format(Locale.US, "%.2f (%d%%)", st.dailyStationaryKwh, st.dailyStationaryPct);

        String[] texts = {v0, v1, v2, v3, v4, v5, v6, v7};
        int[] colors = {
                st.tripKwhSpent != null ? accent : textSecondary,
                st.consFromStartPer100 != null ? textNormal : textSecondary,
                st.drivingConsPer100 != null ? textNormal : textSecondary,
                textNormal,
                textNormal,
                accent,
                st.dailyAvgPer100 != null ? textNormal : textSecondary,
                textNormal
        };

        for (int i = 0; i < 8; i++) {
            TextView tv = vcValues[i];
            if (tv == null) continue;
            if (!texts[i].equals(vcLastTexts[i])) {
                vcLastTexts[i] = texts[i];
                tv.setText(texts[i]);
            }
            if (colors[i] != vcLastColors[i]) {
                vcLastColors[i] = colors[i];
                tv.setTextColor(colors[i]);
            }
        }
    }

    public int colorForTone(int tone) {
        switch (tone) {
            case BydMetricRegistry.TONE_ACCENT:
                return ThemeManager.getEffectiveCardAccentColor(activity);
            case BydMetricRegistry.TONE_WARNING:
                return ContextCompat.getColor(activity, R.color.card_warning);
            case BydMetricRegistry.TONE_ERROR:
                return ContextCompat.getColor(activity, R.color.card_error);
            default:
                return ContextCompat.getColor(activity, R.color.dark_tech_text);
        }
    }

    /**
     * Установка видимости карточки давления в шинах (из Основных настроек)
     */
    public void setTireCardVisible(boolean visible) {
        if (tirePressureCard == null) {
            return;
        }
        tirePressureCard.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void setupNavigationCard() {
        ImageView imgNavIcon = navigationCard.findViewById(R.id.img_nav_icon);
        ImageView imgNavHome = navigationCard.findViewById(R.id.img_nav_home);
        ImageView imgNavCompany = navigationCard.findViewById(R.id.img_nav_company);
        View btnNavIcon = navigationCard.findViewById(R.id.btn_nav_icon);
        View btnNavHome = navigationCard.findViewById(R.id.btn_nav_home);
        View btnNavCompany = navigationCard.findViewById(R.id.btn_nav_company);

        try {
            InputStream is = activity.getAssets().open("webui/img/widget/automap_logo.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imgNavIcon.setImageBitmap(bitmap);
            clearTint(imgNavIcon);
            is.close();
        } catch (IOException ignored) {
        }

        try {
            InputStream is = activity.getAssets().open("webui/img/widget/nav_btn_home.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imgNavHome.setImageBitmap(bitmap);
            applyMonochromeTint(imgNavHome);
            is.close();
        } catch (IOException ignored) {
        }

        try {
            InputStream is = activity.getAssets().open("webui/img/widget/nav_btn_gongsi.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imgNavCompany.setImageBitmap(bitmap);
            applyMonochromeTint(imgNavCompany);
            is.close();
        } catch (IOException ignored) {
        }

        btnNavIcon.setOnClickListener(v -> {
            if (tryOpenCardPip(false)) {
                return;
            }
            openMapApp();
        });

        btnNavHome.setOnClickListener(v -> naviGoHome());
        btnNavCompany.setOnClickListener(v -> naviGoCompany());

        navigationCard.setOnClickListener(v -> {
            if (tryOpenCardPip(false)) {
                return;
            }
            openMapApp();
        });
    }

    private boolean tryOpenCardPip(boolean music) {
        if (activity instanceof MainActivity) {
            return ((MainActivity) activity).openCardPipIfNeeded(music);
        }
        return false;
    }

    private static final String AMAP_BROADCAST_ACTION = "AUTONAVI_STANDARD_BROADCAST_RECV";
    private static final int AMAP_KEY_TYPE_GO_HOME = 10040;
    private static final String AMAP_WIDGET_ACTION_GO_COMPANY = ".AUTO_WIDGET_GO_COMPANY";

    private void openMapApp() {
        String pkg = FloatingWindowManager.getMapPackage(activity);
        try {
            Intent launchIntent = activity.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launchIntent == null) {
                Toast.makeText(activity, "Навигатор не установлен: " + pkg, Toast.LENGTH_SHORT).show();
                return;
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(launchIntent);
        } catch (Exception e) {
            Toast.makeText(activity, "Не удалось открыть навигатор", Toast.LENGTH_SHORT).show();
        }
    }

    private void naviGoHome() {
        String pkg = FloatingWindowManager.getMapPackage(activity);
        if (!FloatingWindowManager.isAutoNaviPackage(pkg)) {
            openMapApp();
            return;
        }
        try {
            Intent intent = new Intent(AMAP_BROADCAST_ACTION);
            intent.setPackage(pkg);
            intent.putExtra("KEY_TYPE", AMAP_KEY_TYPE_GO_HOME);
            intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            activity.sendBroadcast(intent);
            Toast.makeText(activity, "Построение маршрута домой", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(activity, "Ошибка отправки команды навигации", Toast.LENGTH_SHORT).show();
        }
    }

    private void naviGoCompany() {
        String pkg = FloatingWindowManager.getMapPackage(activity);
        if (!FloatingWindowManager.isAutoNaviPackage(pkg)) {
            openMapApp();
            return;
        }
        try {
            Intent intent = new Intent(pkg + AMAP_WIDGET_ACTION_GO_COMPANY);
            intent.setPackage(pkg);
            intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            activity.sendBroadcast(intent);
            Toast.makeText(activity, "Построение маршрута на работу", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(activity, "Ошибка отправки команды навигации", Toast.LENGTH_SHORT).show();
        }
    }

    private void setupMusicCard() {
        ImageView imgAlbumCover = musicCard.findViewById(R.id.img_album_cover);
        TextView textSongTitle = musicCard.findViewById(R.id.text_song_title);
        TextView textSongArtist = musicCard.findViewById(R.id.text_song_artist);

        try (InputStream is = activity.getAssets().open("webui/img/widget/music_cover.jpg")) {
            defaultMusicCoverBitmap = BitmapFactory.decodeStream(is);
            if (defaultMusicCoverBitmap != null) {
                imgAlbumCover.setImageBitmap(defaultMusicCoverBitmap);
            }
        } catch (IOException ignored) {
        }

        textSongTitle.setText("Нет трека");
        textSongArtist.setText("Включите музыку");
    }

    private void setupVehicleControlCard() {
        ImageView imgCar = vehicleControlCard.findViewById(R.id.img_car);
        View btnCar = vehicleControlCard.findViewById(R.id.btn_vehicle_car);

        try {
            InputStream is = activity.getAssets().open("webui/img/widget/byd_song.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            if (imgCar != null) {
                imgCar.setImageBitmap(bitmap);
                clearTint(imgCar);
            }
            is.close();
        } catch (IOException ignored) {
        }

        TripEnergyTracker.get().ensureLoaded(activity);

        View.OnClickListener openTech = v -> {
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).openTechPanelIfHidden();
            }
        };
        if (btnCar != null) {
            btnCar.setOnClickListener(v -> TripHistoryDialog.show(activity));
            btnCar.setOnLongClickListener(v -> vehicleControlCard.performLongClick());
        }
        vehicleControlCard.setOnClickListener(openTech);
    }

    private void setupTirePressureCard() {
        ImageView imgCarTy = tirePressureCard.findViewById(R.id.img_car_ty);
        try {
            InputStream is = activity.getAssets().open("webui/img/widget/car_ty.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imgCarTy.setImageBitmap(bitmap);
            clearTint(imgCarTy);
            is.close();
        } catch (IOException ignored) {
        }

        tirePressureCard.setOnClickListener(v -> {
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).openTechPanelIfHidden();
            }
        });

        renderTireValues();
    }

    private void setupTechInfoCard() {
        if (techInfoCard == null) return;
        techInfoCard.setOnClickListener(v -> {
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).toggleTechPanelVisibility();
            }
        });
    }

    private void setupFrequentAppsCard() {
        for (int i = 0; i < MAX_FREQUENT_APPS; i++) {
            final int index = i;
            View btn = frequentAppsCard.findViewById(FREQUENT_BTN_IDS[i]);
            if (btn == null) continue;
            btn.setOnClickListener(v -> {
                if (index < frequentApps.size()) {
                    launchApp(frequentApps.get(index));
                } else {
                    showAppSelectionDialog();
                }
            });
            btn.setOnLongClickListener(v -> {
                if (index < frequentApps.size()) {
                    removeFrequentApp(index);
                    return true;
                }
                return frequentAppsCard.performLongClick();
            });
        }
    }

    private void loadFrequentApps() {
        frequentApps.clear();
        String ordered = prefs.getString(KEY_FREQUENT_APPS_ORDER, "");
        if (!ordered.isEmpty()) {
            String[] pkgs = ordered.split(",");
            for (String pkg : pkgs) {
                String trimmed = pkg.trim();
                if (trimmed.isEmpty()) continue;
                for (AppInfo app : installedApps) {
                    if (app.packageName.equals(trimmed) && !frequentApps.contains(app)) {
                        frequentApps.add(app);
                        break;
                    }
                }
                if (frequentApps.size() >= MAX_FREQUENT_APPS) break;
            }
            return;
        }
        Set<String> savedPackages = prefs.getStringSet(KEY_FREQUENT_APPS, new HashSet<>());
        for (String packageName : savedPackages) {
            for (AppInfo app : installedApps) {
                if (app.packageName.equals(packageName) && !frequentApps.contains(app)) {
                    frequentApps.add(app);
                    break;
                }
            }
            if (frequentApps.size() >= MAX_FREQUENT_APPS) break;
        }
    }

    private void saveFrequentApps() {
        Set<String> packageNames = new HashSet<>();
        StringBuilder order = new StringBuilder();
        for (AppInfo app : frequentApps) {
            packageNames.add(app.packageName);
            if (order.length() > 0) order.append(',');
            order.append(app.packageName);
        }
        prefs.edit()
                .putStringSet(KEY_FREQUENT_APPS, packageNames)
                .putString(KEY_FREQUENT_APPS_ORDER, order.toString())
                .apply();
    }

    private void updateFrequentAppsDisplay() {
        if (frequentAppsCard == null) return;
        for (int i = 0; i < MAX_FREQUENT_APPS; i++) {
            ImageView img = frequentAppsCard.findViewById(FREQUENT_IMG_IDS[i]);
            TextView tv = frequentAppsCard.findViewById(FREQUENT_TEXT_IDS[i]);
            if (i < frequentApps.size()) {
                AppInfo app = frequentApps.get(i);
                if (img != null) {
                    img.setImageDrawable(app.icon);
                    img.setAlpha(1.0f);
                }
                if (tv != null) {
                    tv.setText(app.label);
                    tv.setAlpha(1.0f);
                }
            } else if (i == frequentApps.size()) {
                if (img != null) {
                    img.setImageResource(R.drawable.ic_plus);
                    img.setAlpha(0.8f);
                }
                if (tv != null) {
                    tv.setText("Добавить");
                    tv.setAlpha(0.75f);
                }
            } else {
                if (img != null) {
                    img.setImageResource(R.drawable.ic_plus);
                    img.setAlpha(0.25f);
                }
                if (tv != null) {
                    tv.setText("");
                    tv.setAlpha(0.25f);
                }
            }
        }
    }

    private void showAppSelectionDialog() {
        if (installedApps.isEmpty()) {
            Toast.makeText(activity, "Нет доступных приложений", Toast.LENGTH_SHORT).show();
            return;
        }
        List<AppInfo> availableApps = new ArrayList<>();
        for (AppInfo app : installedApps) {
            if (!frequentApps.contains(app)) {
                availableApps.add(app);
            }
        }
        if (availableApps.isEmpty()) {
            Toast.makeText(activity, "Все приложения уже добавлены", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] appNames = new String[availableApps.size()];
        for (int i = 0; i < availableApps.size(); i++) {
            appNames[i] = availableApps.get(i).label;
        }
        new AlertDialog.Builder(activity)
                .setTitle("Выберите приложение")
                .setItems(appNames, (dialog, which) -> addFrequentApp(availableApps.get(which)))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void addFrequentApp(AppInfo app) {
        if (frequentApps.size() >= MAX_FREQUENT_APPS) {
            Toast.makeText(activity, "Список избранного заполнен, сначала удалите приложение", Toast.LENGTH_SHORT).show();
            return;
        }
        frequentApps.add(app);
        saveFrequentApps();
        updateFrequentAppsDisplay();
        Toast.makeText(activity, "Добавлено в избранное: " + app.label, Toast.LENGTH_SHORT).show();
    }

    private void launchApp(AppInfo app) {
        if (app.intent != null) {
            activity.startActivity(app.intent);
        }
    }

    private void removeFrequentApp(int index) {
        if (index >= 0 && index < frequentApps.size()) {
            AppInfo app = frequentApps.get(index);
            frequentApps.remove(index);
            saveFrequentApps();
            updateFrequentAppsDisplay();
            Toast.makeText(activity, "Удалено из избранного: " + app.label, Toast.LENGTH_SHORT).show();
        }
    }

    public void updateMusicInfo(String title, String artist, String albumPath) {
        if (musicCard == null) return;
        TextView textSongTitle = musicCard.findViewById(R.id.text_song_title);
        TextView textSongArtist = musicCard.findViewById(R.id.text_song_artist);
        ImageView imgAlbumCover = musicCard.findViewById(R.id.img_album_cover);
        textSongTitle.setText(title);
        textSongArtist.setText(artist);
        if (albumPath != null && !albumPath.isEmpty()) {
            try (InputStream is = activity.getAssets().open(albumPath)) {
                imgAlbumCover.setImageBitmap(BitmapFactory.decodeStream(is));
            } catch (IOException ignored) {
            }
        }
    }

    public void updateMusicInfo(String title, String artist, Bitmap albumArt) {
        if (musicCard == null) return;
        TextView textSongTitle = musicCard.findViewById(R.id.text_song_title);
        TextView textSongArtist = musicCard.findViewById(R.id.text_song_artist);
        ImageView imgAlbumCover = musicCard.findViewById(R.id.img_album_cover);

        boolean hasTitle = title != null && !title.isEmpty();
        if (textSongTitle != null) {
            textSongTitle.setText(hasTitle ? title : "Нет трека");
        }
        if (textSongArtist != null) {
            textSongArtist.setText(hasTitle ? (artist != null ? artist : "") : "Включите музыку");
        }
        if (imgAlbumCover != null) {
            if (albumArt != null) {
                if (albumArt != lastMusicCardBitmap) {
                    lastMusicCardBitmap = albumArt;
                    imgAlbumCover.setImageBitmap(albumArt);
                }
            } else if (lastMusicCardBitmap != null) {
                lastMusicCardBitmap = null;
                if (defaultMusicCoverBitmap != null) {
                    imgAlbumCover.setImageBitmap(defaultMusicCoverBitmap);
                }
            }
        }
    }

    public void updateMusicPlayState(boolean playing) {
        if (musicCard == null) return;
        ImageView btnPlayPause = musicCard.findViewById(R.id.btn_play_pause);
        if (btnPlayPause != null) {
            btnPlayPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        }
    }

    public void bindMusicCardControls(MusicPlayerManager manager) {
        if (musicCard == null || manager == null) return;

        View btnPrevious = musicCard.findViewById(R.id.btn_previous);
        View btnPlayPause = musicCard.findViewById(R.id.btn_play_pause);
        View btnNext = musicCard.findViewById(R.id.btn_next);

        if (btnPrevious != null) btnPrevious.setOnClickListener(v -> manager.previousTrack());
        if (btnPlayPause != null) btnPlayPause.setOnClickListener(v -> manager.playPause());
        if (btnNext != null) btnNext.setOnClickListener(v -> manager.nextTrack());
        musicCard.setOnClickListener(v -> {
            if (tryOpenCardPip(true)) return;
            manager.openMusicApp();
        });
    }

    public void updateTirePressure(float flBar, float frBar, float rlBar, float rrBar) {
        lastKnownTireKpa[0] = flBar >= 0 ? flBar * 100f : -1f;
        lastKnownTireKpa[1] = frBar >= 0 ? frBar * 100f : -1f;
        lastKnownTireKpa[2] = rlBar >= 0 ? rlBar * 100f : -1f;
        lastKnownTireKpa[3] = rrBar >= 0 ? rrBar * 100f : -1f;
        renderTireValues();
    }

    private void renderTireValues() {
        if (tirePressureCard == null) return;
        boolean useKpa = CardPreferences.isTireUnitKpa(activity);
        Integer[] temps = lastSnapshot == null ? new Integer[]{null, null, null, null}
                : new Integer[]{lastSnapshot.tyreTempFL, lastSnapshot.tyreTempFR, lastSnapshot.tyreTempRL, lastSnapshot.tyreTempRR};

        for (int i = 0; i < 4; i++) {
            TextView tvP = tirePressViews[i];
            if (tvP != null) {
                float kpa = lastKnownTireKpa[i];
                final String text;
                final int color;
                if (kpa < 0) {
                    text = "--";
                    color = ContextCompat.getColor(activity, R.color.dark_tech_text_secondary);
                } else {
                    float bar = kpa / 100f;
                    text = useKpa
                            ? String.valueOf(Math.round(kpa))
                            : String.format(Locale.US, "%.1f", bar);
                    if (bar < 2.0f) {
                        color = ContextCompat.getColor(activity, R.color.card_error);
                    } else if (bar > 2.7f) {
                        color = ContextCompat.getColor(activity, R.color.card_warning);
                    } else {
                        color = ThemeManager.getEffectiveCardAccentColor(activity);
                    }
                }
                if (!text.equals(tireLastPressTexts[i])) {
                    tireLastPressTexts[i] = text;
                    tvP.setText(text);
                }
                if (color != tireLastPressColors[i]) {
                    tireLastPressColors[i] = color;
                    tvP.setTextColor(color);
                }
            }
            TextView tvT = tireTempViews[i];
            if (tvT != null) {
                Integer temp = temps[i];
                String tempText = temp != null ? (temp + "°C") : "--°C";
                if (!tempText.equals(tireLastTempTexts[i])) {
                    tireLastTempTexts[i] = tempText;
                    tvT.setText(tempText);
                }
            }
        }
    }

    private void applyMonochromeTint(ImageView imageView) {
        if (imageView == null) return;
        boolean isNight = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int tint = ContextCompat.getColor(activity,
                isNight ? R.color.icon_tint_dark : R.color.icon_tint_light);
        imageView.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
    }

    private void clearTint(ImageView imageView) {
        if (imageView == null) return;
        imageView.clearColorFilter();
    }
}
