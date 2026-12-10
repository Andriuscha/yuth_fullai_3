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
import cn.youth996.ui.telemetry.BydMetricRegistry;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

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

    private TextView vcLabel1;
    private TextView vcVal1;
    private TextView vcLabel2;
    private TextView vcVal2;
    private String vcBoundMetric1;
    private String vcBoundMetric2;
    private final String[] vcLastTexts = new String[2];
    private final int[] vcLastTones = new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE};

    private final TextView[] tirePressViews = new TextView[4];
    private final TextView[] tireTempViews = new TextView[4];
    private final String[] tireLastPressTexts = new String[4];
    private final int[] tireLastPressColors = new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    private final String[] tireLastTempTexts = new String[4];

    private Bitmap defaultMusicCoverBitmap;
    private Bitmap lastMusicCardBitmap;

    public interface OnDoorLockClickListener {
        void onDoorLockClick(boolean locked);
    }

    public interface OnTrunkClickListener {
        void onTrunkClick(boolean open);
    }

    private OnDoorLockClickListener doorLockClickListener;
    private OnTrunkClickListener trunkClickListener;

    private static final String PREFS_NAME = "frequent_apps_prefs";
    private static final String KEY_FREQUENT_APPS = "frequent_apps";
    private static final int MAX_FREQUENT_APPS = 3;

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
        applyMusicConfig(targetHeightDp, textScale, density);
        applyVehicleControlConfig(targetHeightDp, iconSizePx, textScale, density);
        applyTireConfig(targetHeightDp, textScale, density);
        applyTechInfoCardConfig(targetHeightDp, textScale, density);
        applyFrequentAppsConfig(targetHeightDp, iconSizePx, textScale, density);

        java.util.Arrays.fill(vcLastTones, Integer.MIN_VALUE);
        java.util.Arrays.fill(tireLastPressColors, Integer.MIN_VALUE);
        java.util.Collections.fill(techCardLastTones, Integer.MIN_VALUE);
        if (lastSnapshot != null) {
            updateTelemetry(lastSnapshot);
        } else {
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

    private void applyMusicConfig(int heightDp, float textScale, float density) {
        if (musicCard == null) return;
        boolean showCover = CardPreferences.isMusicShowCover(activity);
        boolean showControls = CardPreferences.isMusicShowControls(activity);

        ImageView cover = musicCard.findViewById(R.id.img_album_cover);
        if (cover != null) {
            cover.setVisibility(showCover ? View.VISIBLE : View.GONE);
            int coverSize = Math.round(Math.max(36, Math.min(84, heightDp - 24)) * density);
            ViewGroup.LayoutParams clp = cover.getLayoutParams();
            clp.width = coverSize;
            clp.height = coverSize;
            cover.setLayoutParams(clp);
        }

        View prev = musicCard.findViewById(R.id.btn_previous);
        View controlsParent = prev != null ? (View) prev.getParent() : null;
        if (controlsParent != null) {
            controlsParent.setVisibility(showControls ? View.VISIBLE : View.GONE);
        }

        TextView title = musicCard.findViewById(R.id.text_song_title);
        TextView artist = musicCard.findViewById(R.id.text_song_artist);
        if (title != null) title.setTextSize(15f * textScale);
        if (artist != null) artist.setTextSize(12f * textScale);
    }

    private void applyVehicleControlConfig(int heightDp, int iconSizePx, float textScale, float density) {
        if (vehicleControlCard == null) return;
        ImageView imgCar = vehicleControlCard.findViewById(R.id.img_car);
        if (imgCar != null) {
            int innerHeight = Math.max(0, cardHeightPx - cardPaddingPx * 2);
            int carSize = Math.min(innerHeight, Math.round(78 * density));
            carSize = Math.max(Math.round(40 * density), carSize);
            ViewGroup.LayoutParams carParams = imgCar.getLayoutParams();
            carParams.width = carSize;
            carParams.height = carSize;
            imgCar.setLayoutParams(carParams);
        }

        boolean showLock = CardPreferences.isVehicleShowLock(activity);
        boolean showTrunk = CardPreferences.isVehicleShowTrunk(activity);
        View btnLock = vehicleControlCard.findViewById(R.id.btn_lock_unlock);
        View btnTrunk = vehicleControlCard.findViewById(R.id.btn_trunk);
        if (btnLock != null) btnLock.setVisibility(showLock ? View.VISIBLE : View.GONE);
        if (btnTrunk != null) btnTrunk.setVisibility(showTrunk ? View.VISIBLE : View.GONE);
        setImageSize(vehicleControlCard.findViewById(R.id.img_lock_unlock), Math.round(iconSizePx * 0.85f));
        setImageSize(vehicleControlCard.findViewById(R.id.img_trunk), Math.round(iconSizePx * 0.85f));

        String m1 = CardPreferences.getVehicleExtraMetric1(activity);
        String m2 = CardPreferences.getVehicleExtraMetric2(activity);
        boolean has1 = m1 != null && !m1.isEmpty() && BydMetricRegistry.find(m1) != null;
        boolean has2 = m2 != null && !m2.isEmpty() && BydMetricRegistry.find(m2) != null;

        View infoContainer = vehicleControlCard.findViewById(R.id.vc_info_container);
        View slot1 = vehicleControlCard.findViewById(R.id.vc_slot_1);
        View slot2 = vehicleControlCard.findViewById(R.id.vc_slot_2);
        if (infoContainer != null) {
            infoContainer.setVisibility((has1 || has2) ? View.VISIBLE : View.GONE);
        }
        if (slot1 != null) slot1.setVisibility(has1 ? View.VISIBLE : View.GONE);
        if (slot2 != null) slot2.setVisibility(has2 ? View.VISIBLE : View.GONE);

        vcBoundMetric1 = m1;
        vcBoundMetric2 = m2;
        vcLabel1 = vehicleControlCard.findViewById(R.id.text_vc_label_1);
        vcVal1 = vehicleControlCard.findViewById(R.id.text_vc_val_1);
        vcLabel2 = vehicleControlCard.findViewById(R.id.text_vc_label_2);
        vcVal2 = vehicleControlCard.findViewById(R.id.text_vc_val_2);
        if (vcLabel1 != null) vcLabel1.setTextSize(9f * textScale);
        if (vcVal1 != null) vcVal1.setTextSize(12.5f * textScale);
        if (vcLabel2 != null) vcLabel2.setTextSize(9f * textScale);
        if (vcVal2 != null) vcVal2.setTextSize(12.5f * textScale);

        if (vcLabel1 != null && has1) {
            BydMetricRegistry.MetricDef def1 = BydMetricRegistry.find(m1);
            if (def1 != null) vcLabel1.setText(def1.shortLabel);
        }
        if (vcLabel2 != null && has2) {
            BydMetricRegistry.MetricDef def2 = BydMetricRegistry.find(m2);
            if (def2 != null) vcLabel2.setText(def2.shortLabel);
        }
        vcLastTexts[0] = null;
        vcLastTexts[1] = null;
        vcLastTones[0] = Integer.MIN_VALUE;
        vcLastTones[1] = Integer.MIN_VALUE;

        if (heightDp < 78 && slot2 != null && has1) {
            slot2.setVisibility(View.GONE);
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

        float labelSp = Math.max(8.5f, 9.5f * textScale);
        float valSp = Math.max(11f, (metrics.size() > 4 ? 12f : 13.5f) * textScale);
        if (heightDp < 78) {
            valSp = Math.max(10.5f, valSp - 1.5f);
        }
        for (int i = 0; i < techCardLabelViews.size(); i++) {
            techCardLabelViews.get(i).setTextSize(labelSp);
            techCardValueViews.get(i).setTextSize(valSp);
        }
    }

    private void applyFrequentAppsConfig(int heightDp, int iconSizePx, float textScale, float density) {
        if (frequentAppsCard == null) return;
        boolean showLabels = CardPreferences.isAppsShowLabels(activity);
        int slotH = Math.max(40, Math.round((heightDp - 16) * density));
        int slotW = Math.max(48, Math.round(64 * textScale * density));
        int appIconPx = Math.max(24, Math.min(iconSizePx, Math.round(38 * textScale * density)));

        int[] btnIds = {R.id.btn_app_1, R.id.btn_app_2, R.id.btn_app_3, R.id.btn_manage_apps};
        int[] imgIds = {R.id.img_app_1, R.id.img_app_2, R.id.img_app_3, R.id.img_manage_apps};
        int[] textIds = {R.id.text_app_1, R.id.text_app_2, R.id.text_app_3};

        for (int id : btnIds) {
            View b = frequentAppsCard.findViewById(id);
            if (b != null) {
                ViewGroup.LayoutParams lp = b.getLayoutParams();
                lp.width = slotW;
                lp.height = slotH;
                b.setLayoutParams(lp);
            }
        }
        for (int id : imgIds) {
            setImageSize(frequentAppsCard.findViewById(id), appIconPx);
        }
        for (int id : textIds) {
            TextView tv = frequentAppsCard.findViewById(id);
            if (tv != null) {
                tv.setVisibility(showLabels ? View.VISIBLE : View.GONE);
                tv.setTextSize(10.5f * textScale);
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
        if (s == null) return;

        // 1. Карточка «Управление авто»: доп. параметры 1 и 2
        if (vehicleControlCard != null) {
            bindVehicleSlotIfChanged(s, vcBoundMetric1, vcVal1, 0);
            bindVehicleSlotIfChanged(s, vcBoundMetric2, vcVal2, 1);
        }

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

    private void bindVehicleSlotIfChanged(BydVehicleSnapshot s, String metricId,
                                          TextView valView, int slotIndex) {
        if (valView == null || metricId == null || metricId.isEmpty()) return;
        BydMetricRegistry.MetricDef def = BydMetricRegistry.find(metricId);
        if (def == null) return;
        BydMetricRegistry.FormattedValue fv = def.format(s);
        if (!fv.text.equals(vcLastTexts[slotIndex])) {
            vcLastTexts[slotIndex] = fv.text;
            valView.setText(fv.text);
        }
        if (fv.tone != vcLastTones[slotIndex]) {
            vcLastTones[slotIndex] = fv.tone;
            valView.setTextColor(colorForTone(fv.tone));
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
        ImageView imgLockUnlock = vehicleControlCard.findViewById(R.id.img_lock_unlock);
        ImageView imgTrunk = vehicleControlCard.findViewById(R.id.img_trunk);
        View btnLockUnlock = vehicleControlCard.findViewById(R.id.btn_lock_unlock);
        View btnTrunk = vehicleControlCard.findViewById(R.id.btn_trunk);

        try {
            InputStream is = activity.getAssets().open("webui/img/widget/byd_song.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imgCar.setImageBitmap(bitmap);
            clearTint(imgCar);
            is.close();
        } catch (IOException ignored) {
        }

        setVehicleLockIcon(imgLockUnlock, false);

        try {
            InputStream is = activity.getAssets().open("webui/img/widget/control_trunck0.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imgTrunk.setImageBitmap(bitmap);
            applyMonochromeTint(imgTrunk);
            is.close();
        } catch (IOException ignored) {
        }

        btnLockUnlock.setOnClickListener(v -> {
            boolean isLocked = Boolean.TRUE.equals(imgLockUnlock.getTag());
            boolean targetLocked = !isLocked;
            if (doorLockClickListener != null) {
                doorLockClickListener.onDoorLockClick(targetLocked);
            }
        });

        btnTrunk.setOnClickListener(v -> {
            boolean isTrunkOpen = imgTrunk.getTag() != null && (boolean) imgTrunk.getTag();
            boolean targetOpen = !isTrunkOpen;
            if (targetOpen) {
                new AlertDialog.Builder(activity)
                        .setTitle("Открыть багажник")
                        .setMessage("Вы уверены, что хотите открыть багажник?")
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Открыть", (dialog, which) -> {
                            if (trunkClickListener != null) {
                                trunkClickListener.onTrunkClick(true);
                            }
                        })
                        .show();
                return;
            }
            if (trunkClickListener != null) {
                trunkClickListener.onTrunkClick(false);
            }
        });

        imgTrunk.setTag(false);
    }

    public void setOnDoorLockClickListener(OnDoorLockClickListener listener) {
        this.doorLockClickListener = listener;
    }

    public void setOnTrunkClickListener(OnTrunkClickListener listener) {
        this.trunkClickListener = listener;
    }

    public void updateTrunkState(boolean open) {
        if (vehicleControlCard == null) return;
        ImageView imgTrunk = vehicleControlCard.findViewById(R.id.img_trunk);
        if (imgTrunk == null) return;
        try {
            InputStream is = activity.getAssets().open(open
                    ? "webui/img/widget/control_trunck1.png"
                    : "webui/img/widget/control_trunck0.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imgTrunk.setImageBitmap(bitmap);
            applyMonochromeTint(imgTrunk);
            imgTrunk.setTag(open);
            is.close();
        } catch (IOException ignored) {
        }
    }

    public void updateDoorLock(int lockState) {
        if (vehicleControlCard == null) return;
        ImageView imgLockUnlock = vehicleControlCard.findViewById(R.id.img_lock_unlock);
        if (imgLockUnlock == null) return;
        if (lockState < 0) {
            imgLockUnlock.setAlpha(0.35f);
            return;
        }
        imgLockUnlock.setAlpha(1f);
        setVehicleLockIcon(imgLockUnlock, lockState == 1);
    }

    private void setVehicleLockIcon(ImageView imageView, boolean locked) {
        try {
            InputStream is = activity.getAssets().open(locked
                    ? "webui/img/widget/car_lock1.png"
                    : "webui/img/widget/car_lock2.png");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            imageView.setImageBitmap(bitmap);
            applyMonochromeTint(imageView);
            imageView.setTag(locked);
            is.close();
        } catch (IOException ignored) {
        }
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
        LinearLayout btnApp1 = frequentAppsCard.findViewById(R.id.btn_app_1);
        LinearLayout btnApp2 = frequentAppsCard.findViewById(R.id.btn_app_2);
        LinearLayout btnApp3 = frequentAppsCard.findViewById(R.id.btn_app_3);
        LinearLayout btnManageApps = frequentAppsCard.findViewById(R.id.btn_manage_apps);

        btnApp1.setOnClickListener(v -> {
            if (!frequentApps.isEmpty()) launchApp(frequentApps.get(0));
        });
        btnApp2.setOnClickListener(v -> {
            if (frequentApps.size() > 1) launchApp(frequentApps.get(1));
        });
        btnApp3.setOnClickListener(v -> {
            if (frequentApps.size() > 2) launchApp(frequentApps.get(2));
        });

        btnApp1.setOnLongClickListener(v -> {
            if (!frequentApps.isEmpty()) removeFrequentApp(0);
            return true;
        });
        btnApp2.setOnLongClickListener(v -> {
            if (frequentApps.size() > 1) removeFrequentApp(1);
            return true;
        });
        btnApp3.setOnLongClickListener(v -> {
            if (frequentApps.size() > 2) removeFrequentApp(2);
            return true;
        });

        btnManageApps.setOnClickListener(v -> showAppSelectionDialog());
    }

    private void loadFrequentApps() {
        frequentApps.clear();
        Set<String> savedPackages = prefs.getStringSet(KEY_FREQUENT_APPS, new HashSet<>());
        for (String packageName : savedPackages) {
            for (AppInfo app : installedApps) {
                if (app.packageName.equals(packageName)) {
                    frequentApps.add(app);
                    break;
                }
            }
        }
    }

    private void saveFrequentApps() {
        Set<String> packageNames = new HashSet<>();
        for (AppInfo app : frequentApps) {
            packageNames.add(app.packageName);
        }
        prefs.edit().putStringSet(KEY_FREQUENT_APPS, packageNames).apply();
    }

    private void updateFrequentAppsDisplay() {
        ImageView imgApp1 = frequentAppsCard.findViewById(R.id.img_app_1);
        ImageView imgApp2 = frequentAppsCard.findViewById(R.id.img_app_2);
        ImageView imgApp3 = frequentAppsCard.findViewById(R.id.img_app_3);
        TextView textApp1 = frequentAppsCard.findViewById(R.id.text_app_1);
        TextView textApp2 = frequentAppsCard.findViewById(R.id.text_app_2);
        TextView textApp3 = frequentAppsCard.findViewById(R.id.text_app_3);

        if (frequentApps.size() > 0) {
            AppInfo app1 = frequentApps.get(0);
            imgApp1.setImageDrawable(app1.icon);
            textApp1.setText(app1.label);
        } else {
            imgApp1.setImageResource(android.R.drawable.ic_menu_help);
            textApp1.setText("");
        }

        if (frequentApps.size() > 1) {
            AppInfo app2 = frequentApps.get(1);
            imgApp2.setImageDrawable(app2.icon);
            textApp2.setText(app2.label);
        } else {
            imgApp2.setImageResource(android.R.drawable.ic_menu_help);
            textApp2.setText("");
        }

        if (frequentApps.size() > 2) {
            AppInfo app3 = frequentApps.get(2);
            imgApp3.setImageDrawable(app3.icon);
            textApp3.setText(app3.label);
        } else {
            imgApp3.setImageResource(android.R.drawable.ic_menu_help);
            textApp3.setText("");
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
