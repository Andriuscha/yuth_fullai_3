package cn.youth996.ui.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import cn.youth996.ui.R;
import cn.youth996.ui.carcontrol.AcCoreBridge;
import cn.youth996.ui.service.QuickControlOverlayManager;
import cn.youth996.ui.telemetry.BydFidCatalog;
import cn.youth996.ui.telemetry.BydMetricRegistry;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;
import cn.youth996.ui.view.WindLevelView;

/**
 * Единый контроллер нижней панели для {@link MainActivity} (рабочий стол)
 * и {@link cn.youth996.ui.service.GlobalBarService} (глобальный оверлей).
 *
 * Строит группы и кнопки по {@link TaskbarPreferences}, выравнивает все иконки к единому размеру,
 * поддерживает все команды климата, сидений, кузова/света BYD и навигации.
 */
public final class TaskbarController {

    public interface Host {
        boolean isNightMode();
        boolean isNavGroupVisible();
        void onBack();
        void onHome();
        void onRecents();
        void onToggleFloatingMap();
        boolean isFloatingMapActive();
        void onToggleCast();
        boolean isCastActive();
        void onToggleMusic();
        boolean isMusicActive();
        void onToggleTechPanel();
        boolean isTechPanelActive();
        void onOpenSettings();
        void onOpenApps();
        void onWakeVoice();
        void onAcCommand(String key, int value);
        void onTrunkStateChanged(boolean open);
        void onDoorLockChanged(boolean locked);
        void onOpenTaskbarCustomize();
    }

    private static final int MIN_TEMP = 17;
    private static final int MAX_TEMP = 33;
    private static final long OPTIMISTIC_COOLDOWN_MS = 2500L;

    private final Context context;
    private final View taskbarRoot;
    private final LinearLayout groupsHost;
    private final Host host;
    private final boolean isOverlay;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> assetCache = new HashMap<>();

    // Активные ссылки на элементы текущего рендера (для быстрого обновления без пересборки)
    private final Map<String, View> buttonBoxes = new HashMap<>();
    private final Map<String, ImageView> iconViews = new HashMap<>();
    private final Map<String, TextView> cornerBadges = new HashMap<>();
    private TextView acTempText;
    private ImageView imgAirDirection;
    private WindLevelView windLevelView;
    private int currentIconSizeDp = TaskbarPreferences.DEFAULT_ICON_SIZE_DP;

    // Последнее состояние авто и климата
    private boolean acOn;
    private int currentTemp = 26;
    private int windLevel;
    private int airDirection;
    private int acCycle = -1; // 0=улица, 1=салон
    private boolean frontDefrostOn;
    private boolean rearDefrostOn;

    private Boolean drlOn;
    private long drlCooldownUntil;
    private Boolean compressorOn;
    private long compressorCooldownUntil;
    private Boolean acAutoOn;
    private long acAutoCooldownUntil;
    private Boolean ventilationOn;
    private long ventilationCooldownUntil;
    private Boolean airCleanOn;
    private long airCleanCooldownUntil;
    private Boolean separateOn;
    private long separateCooldownUntil;

    private int driverVentStage;
    private long driverVentCooldownUntil;
    private int passengerVentStage;
    private long passengerVentCooldownUntil;
    private boolean steeringHeatOn;
    private long steeringHeatCooldownUntil;

    private boolean doorLocked;
    private long doorLockCooldownUntil;
    private boolean trunkOpen;
    private long trunkCooldownUntil;
    private boolean sunroofOpen;
    private long sunroofCooldownUntil;
    private boolean sunshadeOpen;
    private boolean insideLightOn;
    private boolean batteryHeatOn;
    private long batteryHeatCooldownUntil;

    private boolean builtNightMode;

    public TaskbarController(Context context, View taskbarRoot, Host host, boolean isOverlay) {
        this.context = context;
        this.taskbarRoot = taskbarRoot;
        this.groupsHost = taskbarRoot != null ? taskbarRoot.findViewById(R.id.taskbar_groups_host) : null;
        this.host = host;
        this.isOverlay = isOverlay;
    }

    public void rebuild() {
        if (taskbarRoot == null || groupsHost == null) {
            return;
        }
        StatusBarViewController.applyTaskbarBackground(taskbarRoot);
        builtNightMode = host.isNightMode();

        buttonBoxes.clear();
        iconViews.clear();
        cornerBadges.clear();
        acTempText = null;
        imgAirDirection = null;
        windLevelView = null;
        groupsHost.removeAllViews();

        List<String> groupOrder = TaskbarPreferences.getGroupOrder(context);
        List<TaskbarPreferences.ItemConfig> allItems = TaskbarPreferences.getItems(context);
        Map<String, List<TaskbarPreferences.ItemConfig>> byGroup = new LinkedHashMap<>();
        for (String gid : groupOrder) {
            byGroup.put(gid, new ArrayList<>());
        }
        boolean allowNav = host.isNavGroupVisible();
        for (TaskbarPreferences.ItemConfig cfg : allItems) {
            if (!cfg.enabled) {
                continue;
            }
            if (!allowNav && TaskbarPreferences.GROUP_NAV.equals(cfg.groupId)) {
                continue;
            }
            List<TaskbarPreferences.ItemConfig> bucket = byGroup.get(cfg.groupId);
            if (bucket == null) {
                bucket = byGroup.get(TaskbarPreferences.GROUP_APPS);
            }
            if (bucket != null) {
                bucket.add(cfg);
            }
        }

        List<List<TaskbarPreferences.ItemConfig>> visibleGroups = new ArrayList<>();
        for (String gid : groupOrder) {
            List<TaskbarPreferences.ItemConfig> items = byGroup.get(gid);
            if (items != null && !items.isEmpty()) {
                visibleGroups.add(items);
            }
        }

        boolean showDividers = TaskbarPreferences.isShowDividers(context);
        boolean spreadGroups = TaskbarPreferences.isSpreadGroups(context);
        int iconSizeDp = TaskbarPreferences.getIconSizeDp(context);
        currentIconSizeDp = iconSizeDp;
        int dividerColor = ContextCompat.getColor(context, R.color.text_hint);

        if (!spreadGroups) {
            groupsHost.addView(flexSpace());
        }

        for (int gIdx = 0; gIdx < visibleGroups.size(); gIdx++) {
            if (gIdx > 0) {
                if (spreadGroups) {
                    groupsHost.addView(flexSpace());
                }
                if (showDividers) {
                    groupsHost.addView(createGroupDivider(dividerColor, spreadGroups));
                } else if (!spreadGroups) {
                    groupsHost.addView(fixedGap(10));
                }
                if (spreadGroups) {
                    groupsHost.addView(flexSpace());
                }
            }

            List<TaskbarPreferences.ItemConfig> groupItems = visibleGroups.get(gIdx);
            LinearLayout groupRow = new LinearLayout(context);
            groupRow.setOrientation(LinearLayout.HORIZONTAL);
            groupRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams groupLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
            groupRow.setLayoutParams(groupLp);

            for (int i = 0; i < groupItems.size(); i++) {
                TaskbarPreferences.ItemConfig item = groupItems.get(i);
                View v = buildItemView(item.id, iconSizeDp);
                if (v != null) {
                    if (groupRow.getChildCount() > 0) {
                        groupRow.addView(fixedGap(2));
                    }
                    groupRow.addView(v);
                }
            }
            if (groupRow.getChildCount() > 0) {
                groupsHost.addView(groupRow);
            }
        }

        if (!spreadGroups) {
            groupsHost.addView(flexSpace());
        }

        View.OnLongClickListener customizeLongClick = v -> {
            host.onOpenTaskbarCustomize();
            return true;
        };
        taskbarRoot.setOnLongClickListener(customizeLongClick);
        groupsHost.setOnLongClickListener(customizeLongClick);
        View scroll = taskbarRoot.findViewById(R.id.taskbar_scroll);
        if (scroll != null) {
            scroll.setOnLongClickListener(customizeLongClick);
        }

        refreshAllStates();
    }

    public void applyAcState(AcCoreBridge.AcState state) {
        if (state != null) {
            if (state.power >= 0) {
                acOn = state.power != 0;
            }
            if (state.temp >= MIN_TEMP && state.temp <= MAX_TEMP) {
                currentTemp = state.temp;
            }
            if (state.wind >= 0) {
                windLevel = state.wind;
            }
            if (state.mode >= 0) {
                airDirection = state.mode % 8;
            }
            if (state.cycle >= 0) {
                acCycle = state.cycle;
            }
            if (state.frontDefrost >= 0) {
                frontDefrostOn = state.frontDefrost != 0;
            }
            if (state.rearDefrost >= 0) {
                rearDefrostOn = state.rearDefrost != 0;
            }
        }
        refreshAcViews();
    }

    public void applyVehicleState(AcCoreBridge.VehicleState state) {
        if (state == null) {
            return;
        }
        if (state.lock >= 0 && System.currentTimeMillis() >= doorLockCooldownUntil) {
            boolean locked = state.lock == 1;
            if (locked != doorLocked) {
                doorLocked = locked;
                refreshVehicleViews();
            }
        }
    }

    public void applyTelemetry(BydVehicleSnapshot s) {
        if (s == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (s.acCirc != null && acCycle < 0) {
            acCycle = s.acCirc;
        }
        if (now >= drlCooldownUntil) {
            if (s.drlAuto != null) {
                drlOn = (s.drlAuto == 1);
            } else if (s.drl != null) {
                drlOn = (s.drl != 0);
            }
        }
        if (now >= compressorCooldownUntil && s.compressorState != null) {
            compressorOn = (s.compressorState == 1);
        }
        if (now >= acAutoCooldownUntil && s.acCtrlMode != null) {
            acAutoOn = (s.acCtrlMode == 0);
        }
        if (now >= ventilationCooldownUntil && s.ventilationOnlyState != null) {
            ventilationOn = (s.ventilationOnlyState == 1);
        }
        if (now >= driverVentCooldownUntil) {
            Integer v = s.seatDriverVentState != null
                    ? BydMetricRegistry.normalizeSeatSetting(s.seatDriverVentState)
                    : s.seatVentDriver;
            if (v != null) {
                driverVentStage = Math.max(0, Math.min(2, v));
            }
        }
        if (now >= passengerVentCooldownUntil) {
            Integer v = s.seatPassengerVentState != null
                    ? BydMetricRegistry.normalizeSeatSetting(s.seatPassengerVentState)
                    : s.seatVentPassenger;
            if (v != null) {
                passengerVentStage = Math.max(0, Math.min(2, v));
            }
        }
        if (now >= steeringHeatCooldownUntil && s.steeringWheelHeatState != null) {
            steeringHeatOn = s.steeringWheelHeatState > 1;
        }
        if (now >= doorLockCooldownUntil && s.lockFL != null) {
            doorLocked = (s.lockFL == 2);
        }
        if (now >= trunkCooldownUntil && (s.trunk != null || s.luggageDoor != null)) {
            trunkOpen = (s.trunk != null && s.trunk == 1)
                    || (s.luggageDoor != null && s.luggageDoor == 1);
        }
        if (now >= sunroofCooldownUntil && s.sunroof != null) {
            sunroofOpen = s.sunroof > 0;
        }
        if (now >= batteryHeatCooldownUntil && (s.batteryHeatState != null || s.chargeTempCtlState != null)) {
            batteryHeatOn = (s.batteryHeatState != null && s.batteryHeatState > 0)
                    || (s.chargeTempCtlState != null && s.chargeTempCtlState > 0);
        }
        refreshAllStates();
    }

    public void refreshDynamicIcons() {
        refreshSeatViews();
        refreshAppViews();
        refreshVehicleViews();
        refreshAcViews();
    }

    public void refreshAllStates() {
        if (host.isNightMode() != builtNightMode) {
            builtNightMode = host.isNightMode();
            rebuild();
            return;
        }
        refreshAcViews();
        refreshSeatViews();
        refreshVehicleViews();
        refreshAppViews();
    }

    // ==================== Построение элементов ====================

    private View buildItemView(String id, int iconSizeDp) {
        if (TaskbarPreferences.ITEM_AC_TEMP.equals(id)) {
            return buildTempCluster(iconSizeDp);
        }
        if (TaskbarPreferences.ITEM_AC_WIND.equals(id)) {
            return buildWindCluster(iconSizeDp);
        }

        String badge = null;
        if (TaskbarPreferences.ITEM_SEAT_HEAT_DRIVER.equals(id)
                || TaskbarPreferences.ITEM_SEAT_VENT_DRIVER.equals(id)) {
            badge = "L";
        } else if (TaskbarPreferences.ITEM_SEAT_HEAT_PASSENGER.equals(id)
                || TaskbarPreferences.ITEM_SEAT_VENT_PASSENGER.equals(id)) {
            badge = "R";
        }

        View btn = createUniformIconButton(id, iconSizeDp, badge);
        bindAction(id, btn);
        return btn;
    }

    private View createUniformIconButton(String id, int iconSizeDp, String badgeText) {
        FrameLayout box = new FrameLayout(context);
        int boxPx = dp(42);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(boxPx, boxPx);
        lp.gravity = Gravity.CENTER_VERTICAL;
        box.setLayoutParams(lp);
        box.setBackgroundResource(R.drawable.icon_background_selector);
        box.setClickable(true);
        box.setFocusable(true);
        buttonBoxes.put(id, box);

        ImageView img = new ImageView(context);
        int iconPx = dp(iconSizeDp);
        FrameLayout.LayoutParams imgLp = new FrameLayout.LayoutParams(iconPx, iconPx);
        imgLp.gravity = Gravity.CENTER;
        img.setLayoutParams(imgLp);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setTag(id);
        box.addView(img);
        iconViews.put(id, img);

        if (badgeText != null) {
            TextView tv = new TextView(context);
            tv.setText(badgeText);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setTextColor(neutralTint());
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.gravity = Gravity.BOTTOM | Gravity.END;
            bLp.setMarginEnd(dp(2));
            bLp.bottomMargin = dp(1);
            tv.setLayoutParams(bLp);
            box.addView(tv);
            cornerBadges.put(id, tv);
        }

        applyPressScale(box, 1.12f);
        box.setOnLongClickListener(v -> {
            host.onOpenTaskbarCustomize();
            return true;
        });
        return box;
    }

    private View buildTempCluster(int iconSizeDp) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View minusBtn = createStepperButton("webui/img/navbar/air_control_jian.png", iconSizeDp);
        minusBtn.setOnClickListener(v -> {
            if (!acOn) {
                toast("Сначала включите климат-контроль");
            } else if (currentTemp <= MIN_TEMP) {
                toast("Достигнута минимальная температура");
            } else {
                host.onAcCommand("temp", currentTemp - 1);
            }
        });
        row.addView(minusBtn);

        acTempText = new TextView(context);
        acTempText.setText("--");
        acTempText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f);
        acTempText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        acTempText.setTextColor(ContextCompat.getColor(context, R.color.text_hint));
        acTempText.setGravity(Gravity.CENTER);
        acTempText.setMinWidth(dp(42));
        acTempText.setPadding(dp(4), 0, dp(4), 0);
        acTempText.setBackgroundResource(R.drawable.icon_background_selector);
        acTempText.setOnClickListener(v -> QuickControlOverlayManager.get().toggleClimate(context));
        applyPressScale(acTempText, 1.12f);
        row.addView(acTempText);

        View plusBtn = createStepperButton("webui/img/navbar/air_control_jia.png", iconSizeDp);
        plusBtn.setOnClickListener(v -> {
            if (!acOn) {
                toast("Сначала включите климат-контроль");
            } else if (currentTemp >= MAX_TEMP) {
                toast("Достигнута максимальная температура");
            } else {
                host.onAcCommand("temp", currentTemp + 1);
            }
        });
        row.addView(plusBtn);
        return row;
    }

    private View buildWindCluster(int iconSizeDp) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View minusBtn = createStepperButton("webui/img/navbar/air_control_jian.png", iconSizeDp);
        minusBtn.setOnClickListener(v -> {
            if (windLevel <= 0) {
                toast("Вентилятор выключен");
            } else {
                host.onAcCommand("wind", windLevel - 1);
            }
        });
        row.addView(minusBtn);

        FrameLayout centerBox = new FrameLayout(context);
        LinearLayout.LayoutParams centerLp = new LinearLayout.LayoutParams(dp(50), dp(44));
        centerLp.gravity = Gravity.CENTER_VERTICAL;
        centerBox.setLayoutParams(centerLp);
        centerBox.setBackgroundResource(R.drawable.icon_background_selector);

        windLevelView = new WindLevelView(context);
        FrameLayout.LayoutParams wlLp = new FrameLayout.LayoutParams(dp(40), dp(12));
        wlLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        wlLp.bottomMargin = dp(4);
        windLevelView.setLayoutParams(wlLp);
        centerBox.addView(windLevelView);

        imgAirDirection = new ImageView(context);
        int dirPx = dp(iconSizeDp);
        FrameLayout.LayoutParams dirLp = new FrameLayout.LayoutParams(dirPx, Math.round(dirPx * 0.85f));
        dirLp.gravity = Gravity.CENTER;
        dirLp.bottomMargin = dp(5);
        imgAirDirection.setLayoutParams(dirLp);
        imgAirDirection.setScaleType(ImageView.ScaleType.FIT_CENTER);
        centerBox.addView(imgAirDirection);

        centerBox.setOnClickListener(v -> {
            int next = airDirection >= 1 && airDirection < 7 ? airDirection + 1 : 1;
            host.onAcCommand("mode", next);
        });
        applyPressScale(centerBox, 1.12f);
        row.addView(centerBox);

        View plusBtn = createStepperButton("webui/img/navbar/air_control_jia.png", iconSizeDp);
        plusBtn.setOnClickListener(v -> {
            if (windLevel >= 7) {
                toast("Достигнута максимальная скорость");
            } else {
                host.onAcCommand("wind", windLevel + 1);
            }
        });
        row.addView(plusBtn);
        return row;
    }

    private View createStepperButton(String assetPath, int iconSizeDp) {
        FrameLayout box = new FrameLayout(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(42));
        lp.gravity = Gravity.CENTER_VERTICAL;
        box.setLayoutParams(lp);
        box.setBackgroundResource(R.drawable.icon_background_selector);

        ImageView img = new ImageView(context);
        int sz = dp(Math.max(16, Math.round(iconSizeDp * 0.72f)));
        FrameLayout.LayoutParams imgLp = new FrameLayout.LayoutParams(sz, sz);
        imgLp.gravity = Gravity.CENTER;
        img.setLayoutParams(imgLp);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap bmp = loadAsset(assetPath);
        if (bmp != null) {
            img.setImageBitmap(bmp);
            img.setColorFilter(neutralTint(), PorterDuff.Mode.SRC_IN);
        }
        box.addView(img);

        applyPressScale(box, 1.22f);
        return box;
    }

    private View createGroupDivider(int color, boolean spread) {
        View div = new View(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Math.max(1, dp(1)), dp(24));
        lp.gravity = Gravity.CENTER_VERTICAL;
        int margin = dp(spread ? 6 : 10);
        lp.setMarginStart(margin);
        lp.setMarginEnd(margin);
        div.setLayoutParams(lp);
        div.setBackgroundColor(color);
        div.setAlpha(0.35f);
        return div;
    }

    private View flexSpace() {
        Space sp = new Space(context);
        sp.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 1f));
        return sp;
    }

    private View fixedGap(int gapDp) {
        View v = new View(context);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(gapDp), 0));
        return v;
    }

    // ==================== Привязка действий ====================

    private void bindAction(String id, View btn) {
        switch (id) {
            case TaskbarPreferences.ITEM_BACK:
                btn.setOnClickListener(v -> host.onBack());
                break;
            case TaskbarPreferences.ITEM_HOME:
                btn.setOnClickListener(v -> host.onHome());
                break;
            case TaskbarPreferences.ITEM_RECENTS:
                btn.setOnClickListener(v -> host.onRecents());
                break;
            case TaskbarPreferences.ITEM_AC_POWER:
                btn.setOnClickListener(v -> host.onAcCommand("power", acOn ? 0 : 1));
                break;
            case TaskbarPreferences.ITEM_AC_RECIRCULATION:
                btn.setOnClickListener(v -> {
                    int next = (acCycle == 1) ? 0 : 1;
                    acCycle = next;
                    refreshAcViews();
                    host.onAcCommand("cycle", next);
                    toast(next == 1 ? "Рециркуляция: салон" : "Рециркуляция: с улицы");
                });
                break;
            case TaskbarPreferences.ITEM_DEFROST_FRONT:
                btn.setOnClickListener(v -> host.onAcCommand("frontDefrost", frontDefrostOn ? 0 : 1));
                break;
            case TaskbarPreferences.ITEM_DEFROST_REAR:
                btn.setOnClickListener(v -> host.onAcCommand("rearDefrost", rearDefrostOn ? 0 : 1));
                break;
            case TaskbarPreferences.ITEM_AC_COMPRESSOR:
                btn.setOnClickListener(v -> {
                    boolean next = compressorOn == null || !compressorOn;
                    compressorOn = next;
                    compressorCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
                    refreshAcViews();
                    host.onAcCommand("compressor", next ? 1 : 0);
                });
                break;
            case TaskbarPreferences.ITEM_AC_AUTO:
                btn.setOnClickListener(v -> {
                    boolean nextAuto = acAutoOn == null || !acAutoOn;
                    acAutoOn = nextAuto;
                    acAutoCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
                    refreshAcViews();
                    host.onAcCommand("auto", nextAuto ? 0 : 1);
                });
                break;
            case TaskbarPreferences.ITEM_AC_VENTILATION:
                btn.setOnClickListener(v -> {
                    boolean next = ventilationOn == null || !ventilationOn;
                    ventilationOn = next;
                    ventilationCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
                    refreshAcViews();
                    host.onAcCommand("ventilation", next ? 1 : 0);
                });
                break;
            case TaskbarPreferences.ITEM_AC_AIR_CLEAN:
                btn.setOnClickListener(v -> {
                    boolean next = airCleanOn == null || !airCleanOn;
                    airCleanOn = next;
                    airCleanCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
                    refreshAcViews();
                    host.onAcCommand("airClean", next ? 1 : 0);
                    if (next) {
                        toast("Очистка воздуха PM2.5 включена");
                    }
                });
                break;
            case TaskbarPreferences.ITEM_AC_SEPARATE:
                btn.setOnClickListener(v -> {
                    boolean next = separateOn == null || !separateOn;
                    separateOn = next;
                    separateCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
                    refreshAcViews();
                    host.onAcCommand("separate", next ? 1 : 0);
                });
                break;
            case TaskbarPreferences.ITEM_CLIMATE_POPUP:
                btn.setOnClickListener(v -> QuickControlOverlayManager.get().toggleClimate(context));
                break;
            case TaskbarPreferences.ITEM_SEAT_HEATING_POPUP:
                btn.setOnClickListener(v -> QuickControlOverlayManager.get().toggleSeatHeating(context));
                break;
            case TaskbarPreferences.ITEM_SEAT_HEAT_DRIVER:
                btn.setOnClickListener(v -> cycleSeatHeating(true));
                break;
            case TaskbarPreferences.ITEM_SEAT_HEAT_PASSENGER:
                btn.setOnClickListener(v -> cycleSeatHeating(false));
                break;
            case TaskbarPreferences.ITEM_SEAT_VENT_DRIVER:
                btn.setOnClickListener(v -> cycleSeatVent(true));
                break;
            case TaskbarPreferences.ITEM_SEAT_VENT_PASSENGER:
                btn.setOnClickListener(v -> cycleSeatVent(false));
                break;
            case TaskbarPreferences.ITEM_STEERING_HEAT:
                btn.setOnClickListener(v -> toggleSteeringHeat());
                break;
            case TaskbarPreferences.ITEM_DRL_TOGGLE:
                btn.setOnClickListener(v -> toggleDrl());
                break;
            case TaskbarPreferences.ITEM_DOOR_LOCK:
                btn.setOnClickListener(v -> toggleDoorLock());
                break;
            case TaskbarPreferences.ITEM_TRUNK:
                btn.setOnClickListener(v -> toggleTrunk());
                break;
            case TaskbarPreferences.ITEM_FRONT_TRUNK:
                btn.setOnClickListener(v -> triggerFrontTrunk());
                break;
            case TaskbarPreferences.ITEM_SUNROOF:
                btn.setOnClickListener(v -> toggleSunroof());
                break;
            case TaskbarPreferences.ITEM_SUNSHADE:
                btn.setOnClickListener(v -> toggleSunshade());
                break;
            case TaskbarPreferences.ITEM_INSIDE_LIGHT:
                btn.setOnClickListener(v -> toggleInsideLight());
                break;
            case TaskbarPreferences.ITEM_BATTERY_HEAT:
                btn.setOnClickListener(v -> toggleBatteryHeat());
                break;
            case TaskbarPreferences.ITEM_FLOATING_MAP:
                btn.setOnClickListener(v -> host.onToggleFloatingMap());
                break;
            case TaskbarPreferences.ITEM_CAST:
                btn.setOnClickListener(v -> host.onToggleCast());
                break;
            case TaskbarPreferences.ITEM_MUSIC:
                btn.setOnClickListener(v -> host.onToggleMusic());
                break;
            case TaskbarPreferences.ITEM_TECH_PANEL:
                btn.setOnClickListener(v -> host.onToggleTechPanel());
                break;
            case TaskbarPreferences.ITEM_VOICE:
                btn.setOnClickListener(v -> host.onWakeVoice());
                break;
            case TaskbarPreferences.ITEM_SETTINGS:
                btn.setOnClickListener(v -> host.onOpenSettings());
                break;
            case TaskbarPreferences.ITEM_APPS:
                btn.setOnClickListener(v -> host.onOpenApps());
                break;
            default:
                break;
        }
    }

    // ==================== Управление функциями BYD ====================

    private void cycleSeatHeating(boolean driver) {
        int cur = driver
                ? QuickControlOverlayManager.get().getDriverSeatStage()
                : QuickControlOverlayManager.get().getPassengerSeatStage();
        int next = cur == 0 ? 1 : (cur == 1 ? 2 : 0);
        QuickControlOverlayManager.get().setSeatHeatingStage(context, driver, next);
        refreshSeatViews();
    }

    private void cycleSeatVent(boolean driver) {
        int cur = driver ? driverVentStage : passengerVentStage;
        int next = cur == 0 ? 1 : (cur == 1 ? 2 : 0);
        long until = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
        BydFidCatalog.WriteKey key;
        if (driver) {
            driverVentStage = next;
            driverVentCooldownUntil = until;
            key = BydFidCatalog.WriteKey.SEAT_VENT_DRIVER_STATE;
        } else {
            passengerVentStage = next;
            passengerVentCooldownUntil = until;
            key = BydFidCatalog.WriteKey.SEAT_VENT_PASSENGER_STATE;
        }
        refreshSeatViews();
        BydTelemetryManager.get().writeCommand(context, key, next + 1,
                (success, status, ret, message) -> {
                    if (!success) {
                        toast("Не удалось переключить вентиляцию сиденья");
                    } else {
                        mainHandler.postDelayed(() ->
                                BydTelemetryManager.get().refreshSeatHeating(context), 450L);
                    }
                });
    }

    private void toggleSteeringHeat() {
        boolean next = !steeringHeatOn;
        steeringHeatOn = next;
        steeringHeatCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
        refreshSeatViews();
        BydTelemetryManager.get().writeCommand(context,
                BydFidCatalog.WriteKey.STEERING_WHEEL_HEAT, next ? 2 : 1,
                (success, status, ret, message) -> {
                    if (!success) {
                        toast("Обогрев руля не поддерживается или недоступен");
                    } else {
                        toast(next ? "Обогрев руля включён" : "Обогрев руля выключен");
                    }
                });
    }

    private void toggleDrl() {
        boolean curOn = drlOn == null || drlOn;
        boolean nextOn = !curOn;
        drlOn = nextOn;
        drlCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
        refreshVehicleViews();
        BydTelemetryManager.get().writeCommand(context,
                BydFidCatalog.WriteKey.DRL_AUTO, nextOn ? 1 : 2,
                (success, status, ret, message) -> {
                    if (!success) {
                        toast("Не удалось переключить ДХО");
                    } else {
                        toast(nextOn ? "ДХО включены" : "ДХО выключены");
                    }
                });
    }

    private void toggleDoorLock() {
        boolean nextLocked = !doorLocked;
        doorLocked = nextLocked;
        doorLockCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
        refreshVehicleViews();
        AcCoreBridge.get().setDoorLock(context, nextLocked, (success, msg) -> {
            if (success) {
                host.onDoorLockChanged(nextLocked);
                toast(nextLocked ? "Двери заблокированы" : "Двери разблокированы");
            } else {
                toast("Не удалось управлять центральным замком");
            }
        });
    }

    private void toggleTrunk() {
        boolean nextOpen = !trunkOpen;
        trunkOpen = nextOpen;
        trunkCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
        refreshVehicleViews();
        AcCoreBridge.get().controlTrunk(context, nextOpen, (success, msg) -> {
            if (success) {
                host.onTrunkStateChanged(nextOpen);
                toast(nextOpen ? "Багажник открывается" : "Багажник закрывается");
            } else {
                toast("Не удалось управлять багажником");
            }
        });
    }

    private void triggerFrontTrunk() {
        BydTelemetryManager.get().writeCommand(context,
                BydFidCatalog.WriteKey.FRONT_TRUNK, 1,
                (success, status, ret, message) ->
                        toast(success ? "Передний отсек разблокирован" : "Не поддерживается на данном авто"));
    }

    private void toggleSunroof() {
        boolean nextOpen = !sunroofOpen;
        sunroofOpen = nextOpen;
        sunroofCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
        refreshVehicleViews();
        BydTelemetryManager.get().writeCommand(context,
                BydFidCatalog.WriteKey.SUNROOF, nextOpen ? 1 : 2,
                (success, status, ret, message) -> {
                    if (!success) {
                        toast("Управление люком недоступно");
                    } else {
                        toast(nextOpen ? "Люк открывается" : "Люк закрывается");
                    }
                });
    }

    private void toggleSunshade() {
        boolean nextOpen = !sunshadeOpen;
        sunshadeOpen = nextOpen;
        refreshVehicleViews();
        BydTelemetryManager.get().writeCommand(context,
                BydFidCatalog.WriteKey.SUNSHADE, nextOpen ? 1 : 2,
                (success, status, ret, message) -> {
                    if (!success) {
                        toast("Управление шторкой недоступно");
                    } else {
                        toast(nextOpen ? "Шторка открывается" : "Шторка закрывается");
                    }
                });
    }

    private void toggleInsideLight() {
        boolean nextOn = !insideLightOn;
        insideLightOn = nextOn;
        refreshVehicleViews();
        BydTelemetryManager.get().writeCommand(context,
                BydFidCatalog.WriteKey.INSIDE_LIGHT, nextOn ? 2 : 1,
                (success, status, ret, message) -> {
                    if (!success) {
                        toast("Управление светом в салоне недоступно");
                    }
                });
    }

    private void toggleBatteryHeat() {
        boolean nextOn = !batteryHeatOn;
        batteryHeatOn = nextOn;
        batteryHeatCooldownUntil = System.currentTimeMillis() + OPTIMISTIC_COOLDOWN_MS;
        refreshVehicleViews();
        int val = nextOn ? 1 : 0;
        BydTelemetryManager.get().writeCommand(context,
                BydFidCatalog.WriteKey.BATTERY_ONE_KEY_HEAT, val,
                (success, status, ret, message) -> {
                    if (success) {
                        BydTelemetryManager.get().writeCommand(context,
                                BydFidCatalog.WriteKey.BATTERY_HEAT_SWITCH, val, null);
                        toast(nextOn
                                ? "Команда обогрева батареи отправлена (зависит от условий BMS)"
                                : "Обогрев батареи выключен");
                    } else {
                        BydTelemetryManager.get().writeCommand(context,
                                BydFidCatalog.WriteKey.BATTERY_HEAT_SWITCH, val,
                                (ok2, st2, r2, msg2) -> {
                                    if (ok2) {
                                        toast(nextOn
                                                ? "Обогрев батареи запрошен (если разрешено BMS)"
                                                : "Обогрев батареи выключен");
                                    } else {
                                        batteryHeatOn = !nextOn;
                                        mainHandler.post(this::refreshVehicleViews);
                                        toast("Обогрев батареи отклонен BMS или не поддерживается");
                                    }
                                });
                    }
                });
    }

    // ==================== Обновление иконок ====================

    private void refreshAcViews() {
        if (acTempText != null) {
            if (acOn) {
                acTempText.setText(String.valueOf(currentTemp));
                acTempText.setTextColor(ContextCompat.getColor(context, R.color.dark_tech_text));
            } else {
                acTempText.setText("--");
                acTempText.setTextColor(ContextCompat.getColor(context, R.color.text_hint));
            }
        }
        if (windLevelView != null) {
            windLevelView.setLevel(windLevel);
        }
        if (imgAirDirection != null) {
            Bitmap bmp = loadAsset(String.format(Locale.US,
                    "webui/img/navbar/ac_bar_wind_mode_%d.png", airDirection));
            if (bmp != null) {
                imgAirDirection.setImageBitmap(bmp);
                imgAirDirection.clearColorFilter();
            }
        }

        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_AC_POWER),
                acOn ? "webui/img/navbar/ac_bar_power1.png" : "webui/img/navbar/ac_bar_power0.png",
                acOn ? accentTint() : neutralTint());
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_DEFROST_FRONT),
                frontDefrostOn ? "webui/img/navbar/ac_bar_front_defrost1.png"
                        : "webui/img/navbar/ac_bar_front_defrost0.png",
                frontDefrostOn ? accentTint() : neutralTint());
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_DEFROST_REAR),
                "webui/img/navbar/ac_bar_back_defrost0.png",
                rearDefrostOn ? accentTint() : neutralTint());

        boolean circActive = acCycle == 1;
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_AC_RECIRCULATION),
                circActive ? "webui/img/navbar/ac_bar_recirc_internal.png"
                        : "webui/img/navbar/ac_bar_recirc_outside.png",
                circActive ? accentTint() : neutralTint());
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_AC_COMPRESSOR),
                R.drawable.ic_taskbar_compressor, Boolean.TRUE.equals(compressorOn) ? accentTint() : neutralTint());
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_AC_AUTO),
                R.drawable.ic_taskbar_auto_ac, Boolean.TRUE.equals(acAutoOn) ? accentTint() : neutralTint());
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_AC_VENTILATION),
                R.drawable.ic_taskbar_ventilation, Boolean.TRUE.equals(ventilationOn) ? accentTint() : neutralTint());
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_AC_AIR_CLEAN),
                R.drawable.ic_taskbar_air_clean, Boolean.TRUE.equals(airCleanOn) ? accentTint() : neutralTint());
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_AC_SEPARATE),
                R.drawable.ic_taskbar_dual_zone, Boolean.TRUE.equals(separateOn) ? accentTint() : neutralTint());
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_CLIMATE_POPUP),
                R.drawable.ic_taskbar_climate_popup, QuickControlOverlayManager.get().isClimateShown() ? accentTint() : neutralTint());
    }

    private void refreshSeatViews() {
        int drvHeat = QuickControlOverlayManager.get().getDriverSeatStage();
        int pasHeat = QuickControlOverlayManager.get().getPassengerSeatStage();
        boolean anyHeat = drvHeat > 0 || pasHeat > 0;

        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_SEAT_HEATING_POPUP),
                "webui/img/navbar/seat_heat_left.png",
                anyHeat ? warmStageColor(Math.max(drvHeat, pasHeat)) : neutralTint());

        int drvHeatColor = drvHeat > 0 ? warmStageColor(drvHeat) : neutralTint();
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_SEAT_HEAT_DRIVER),
                "webui/img/navbar/seat_heat_left.png", drvHeatColor);
        updateSeatCornerBadge(TaskbarPreferences.ITEM_SEAT_HEAT_DRIVER, "L", drvHeat, drvHeatColor);

        int pasHeatColor = pasHeat > 0 ? warmStageColor(pasHeat) : neutralTint();
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_SEAT_HEAT_PASSENGER),
                "webui/img/navbar/seat_heat_right.png", pasHeatColor);
        updateSeatCornerBadge(TaskbarPreferences.ITEM_SEAT_HEAT_PASSENGER, "R", pasHeat, pasHeatColor);

        int drvVentColor = driverVentStage > 0 ? coolStageColor(driverVentStage) : neutralTint();
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_SEAT_VENT_DRIVER), R.drawable.ic_taskbar_seat_vent, drvVentColor);
        updateSeatCornerBadge(TaskbarPreferences.ITEM_SEAT_VENT_DRIVER, "L", driverVentStage, drvVentColor);

        int pasVentColor = passengerVentStage > 0 ? coolStageColor(passengerVentStage) : neutralTint();
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_SEAT_VENT_PASSENGER), R.drawable.ic_taskbar_seat_vent_right, pasVentColor);
        updateSeatCornerBadge(TaskbarPreferences.ITEM_SEAT_VENT_PASSENGER, "R", passengerVentStage, pasVentColor);

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_STEERING_HEAT),
                R.drawable.ic_taskbar_steering_heat,
                steeringHeatOn ? warmStageColor(2) : neutralTint());
    }

    private void updateSeatCornerBadge(String itemId, String side, int stage, int color) {
        TextView tv = cornerBadges.get(itemId);
        if (tv == null) {
            return;
        }
        tv.setText(stage > 0 ? (side + stage) : side);
        tv.setTextColor(color);
    }

    private void refreshVehicleViews() {
        boolean drlActive = Boolean.TRUE.equals(drlOn);
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_DRL_TOGGLE),
                R.drawable.ic_taskbar_drl, drlActive ? accentTint() : neutralTint());

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_DOOR_LOCK),
                R.drawable.ic_taskbar_door_lock, doorLocked ? accentTint() : neutralTint());

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_TRUNK),
                R.drawable.ic_taskbar_trunk, trunkOpen ? accentTint() : neutralTint());

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_FRONT_TRUNK),
                R.drawable.ic_taskbar_front_trunk, neutralTint());

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_SUNROOF),
                R.drawable.ic_taskbar_sunroof, sunroofOpen ? accentTint() : neutralTint());

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_SUNSHADE),
                R.drawable.ic_taskbar_sunshade, sunshadeOpen ? accentTint() : neutralTint());

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_INSIDE_LIGHT),
                R.drawable.ic_taskbar_inside_light, insideLightOn ? accentTint() : neutralTint());

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_BATTERY_HEAT),
                R.drawable.ic_taskbar_battery_heat,
                batteryHeatOn ? warmStageColor(2) : neutralTint());
    }

    private void refreshAppViews() {
        int neutral = neutralTint();
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_BACK), "webui/img/navbar/sys_nav_bar_back.png", neutral);
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_HOME), "webui/img/navbar/sys_nav_bar_home.png", neutral);
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_RECENTS), "webui/img/navbar/sys_nav_bar_recents.png", neutral);

        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_FLOATING_MAP),
                host.isFloatingMapActive() ? R.drawable.ic_nav_floating_map_close : R.drawable.ic_nav_floating_map,
                neutral);
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_CAST),
                host.isCastActive() ? R.drawable.ic_nav_cast_off : R.drawable.ic_nav_cast,
                neutral);
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_MUSIC),
                (!isOverlay && host.isMusicActive()) ? R.drawable.ic_nav_music_off : R.drawable.ic_nav_music,
                neutral);
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_TECH_PANEL),
                host.isTechPanelActive() ? R.drawable.ic_nav_tech_panel_off : R.drawable.ic_nav_tech_panel,
                neutral);
        setVectorIcon(iconViews.get(TaskbarPreferences.ITEM_VOICE),
                R.drawable.ic_taskbar_voice, neutral);

        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_SETTINGS), "webui/img/navbar/sys_nav_bar_car.png", neutral);
        setAssetIcon(iconViews.get(TaskbarPreferences.ITEM_APPS), "webui/img/navbar/sys_nav_bar_apps.png", neutral);
    }

    // ==================== Вспомогательные методы ====================

    private void setVectorIcon(ImageView view, int resId, int tint) {
        if (view == null) return;
        applyUniformIconBounds(view, 1f);
        view.setImageResource(resId);
        view.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
    }

    private void setAssetIcon(ImageView view, String path, int tint) {
        if (view == null) return;
        Bitmap bmp = loadAsset(path);
        if (bmp != null) {
            float aspect = bmp.getHeight() > 0
                    ? Math.max(1f, Math.min(2.05f, (float) bmp.getWidth() / bmp.getHeight()))
                    : 1f;
            applyUniformIconBounds(view, aspect);
            view.setImageBitmap(bmp);
            view.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        }
    }

    private void applyUniformIconBounds(ImageView view, float aspectRatio) {
        int iconPx = dp(currentIconSizeDp);
        int targetW = aspectRatio > 1.15f ? Math.round(iconPx * aspectRatio) : iconPx;
        ViewGroup.LayoutParams rawLp = view.getLayoutParams();
        if (rawLp != null && (rawLp.width != targetW || rawLp.height != iconPx)) {
            rawLp.width = targetW;
            rawLp.height = iconPx;
            view.setLayoutParams(rawLp);
        }
        Object tag = view.getTag();
        if (tag instanceof String) {
            View box = buttonBoxes.get((String) tag);
            if (box != null && box.getLayoutParams() != null) {
                int targetBoxW = aspectRatio > 1.15f ? Math.max(dp(42), targetW + dp(10)) : dp(42);
                ViewGroup.LayoutParams boxLp = box.getLayoutParams();
                if (boxLp.width != targetBoxW) {
                    boxLp.width = targetBoxW;
                    box.setLayoutParams(boxLp);
                }
            }
        }
    }

    private Bitmap loadAsset(String path) {
        Bitmap cached = assetCache.get(path);
        if (cached != null) {
            return cached;
        }
        try (InputStream is = context.getAssets().open(path)) {
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp != null) {
                assetCache.put(path, bmp);
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private int neutralTint() {
        return ContextCompat.getColor(context,
                builtNightMode ? R.color.icon_tint_dark : R.color.icon_tint_light);
    }

    private int accentTint() {
        return cn.youth996.ui.manager.ThemeManager.getEffectiveAccentColor(context);
    }

    private static int warmStageColor(int stage) {
        return stage >= 2 ? Color.parseColor("#FF5722") : Color.parseColor("#FF9800");
    }

    private static int coolStageColor(int stage) {
        return stage >= 2 ? Color.parseColor("#00E5FF") : Color.parseColor("#80DEEA");
    }

    private void applyPressScale(View view, float scale) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(scale).scaleY(scale).setDuration(120).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        if (msg == null || msg.isEmpty()) return;
        mainHandler.post(() -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show());
    }
}
