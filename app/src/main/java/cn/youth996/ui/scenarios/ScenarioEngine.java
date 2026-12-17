package cn.youth996.ui.scenarios;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import cn.youth996.ui.carcontrol.AcCoreBridge;
import cn.youth996.ui.core.FloatingWindowManager;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.SteeringWheelActionExecutor;
import cn.youth996.ui.manager.ThemeManager;
import cn.youth996.ui.manager.WeatherManager;
import cn.youth996.ui.scenarios.ScenarioModels.CombineMode;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioAction;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioCondition;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioRule;
import cn.youth996.ui.service.QuickControlOverlayManager;
import cn.youth996.ui.telemetry.BydFidCatalog;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

/**
 * Движок автоматических сценариев «Условие → Действие».
 * Работает постоянно через подписку на BydTelemetryManager и WeatherManager,
 * отслеживает переходы состояний с гистерезисом и защитой от повторных срабатываний.
 */
public final class ScenarioEngine implements BydTelemetryManager.TelemetryListener {

    private static final String TAG = "ScenarioEngine";
    private static final long TIME_CHECK_INTERVAL_MS = 15_000L;
    private static final long ACTION_STEP_DELAY_MS = 160L;

    private static final class RuleRuntimeState {
        Boolean lastMatched;
        long lastExecutedAtMs;
    }

    private static ScenarioEngine sInstance;

    public static synchronized ScenarioEngine get() {
        if (sInstance == null) {
            sInstance = new ScenarioEngine();
        }
        return sInstance;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object stateLock = new Object();
    private final Map<String, RuleRuntimeState> runtimeStates = new HashMap<>();

    private volatile Context appContext;
    private volatile boolean initialized;
    private volatile BydVehicleSnapshot latestSnapshot;
    private volatile WeatherManager.WeatherInfo latestWeather;
    private volatile List<ScenarioRule> cachedRules = new ArrayList<>();

    private final Runnable timeTickRunnable = new Runnable() {
        @Override
        public void run() {
            Context ctx = appContext;
            if (ctx != null && initialized) {
                evaluate(ctx);
                mainHandler.postDelayed(this, TIME_CHECK_INTERVAL_MS);
            }
        }
    };

    private ScenarioEngine() {
    }

    public void init(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        synchronized (stateLock) {
            this.appContext = app;
            if (initialized) {
                return;
            }
            initialized = true;
            cachedRules = ScenarioPreferences.getRules(app);
            if (latestWeather == null) {
                latestWeather = new WeatherManager(app).loadCached();
            }
        }
        BydTelemetryManager tm = BydTelemetryManager.get();
        tm.addListener(this);
        BydVehicleSnapshot snap = tm.getSnapshot();
        if (snap != null) {
            latestSnapshot = snap;
            evaluate(app);
        }
        mainHandler.removeCallbacks(timeTickRunnable);
        mainHandler.postDelayed(timeTickRunnable, TIME_CHECK_INTERVAL_MS);
        Log.i(TAG, "ScenarioEngine запущен, правил=" + cachedRules.size());
    }

    public void reloadRules(Context context, String resetRuleId) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        List<ScenarioRule> fresh = ScenarioPreferences.getRules(app);
        synchronized (stateLock) {
            this.appContext = app;
            this.cachedRules = fresh;
            Set<String> activeIds = new HashSet<>();
            for (ScenarioRule r : fresh) {
                activeIds.add(r.id);
            }
            runtimeStates.keySet().retainAll(activeIds);
            if (resetRuleId != null) {
                runtimeStates.remove(resetRuleId);
            }
        }
        evaluate(app);
    }

    public void onWeatherUpdated(Context context, WeatherManager.WeatherInfo info) {
        if (info == null) return;
        if (context != null && appContext == null) {
            appContext = context.getApplicationContext();
        }
        this.latestWeather = info;
        Context ctx = appContext;
        if (ctx != null) {
            evaluate(ctx);
        }
    }

    @Override
    public void onTelemetryUpdated(BydVehicleSnapshot snapshot, String changedField) {
        if (snapshot == null) return;
        this.latestSnapshot = snapshot;
        Context ctx = appContext;
        if (ctx != null) {
            evaluate(ctx);
        }
    }

    public void testExecuteRule(Context context, ScenarioRule rule) {
        if (context == null || rule == null) return;
        Context ctx = context.getApplicationContext();
        executeRuleActions(ctx, rule, true);
    }

    private void evaluate(Context ctx) {
        if (ctx == null || !ScenarioPreferences.isEngineEnabled(ctx)) {
            return;
        }
        List<ScenarioRule> rulesSnapshot;
        synchronized (stateLock) {
            rulesSnapshot = new ArrayList<>(cachedRules);
        }
        if (rulesSnapshot.isEmpty()) {
            return;
        }

        BydVehicleSnapshot snap = this.latestSnapshot;
        WeatherManager.WeatherInfo weather = this.latestWeather;
        long nowMs = System.currentTimeMillis();

        List<ScenarioRule> toTrigger = null;
        synchronized (stateLock) {
            for (ScenarioRule rule : rulesSnapshot) {
                if (rule == null || !rule.enabled || rule.conditions.isEmpty() || rule.actions.isEmpty()) {
                    continue;
                }
                RuleRuntimeState st = runtimeStates.get(rule.id);
                if (st == null) {
                    st = new RuleRuntimeState();
                    runtimeStates.put(rule.id, st);
                }

                boolean prevMatched = Boolean.TRUE.equals(st.lastMatched);
                Boolean eval = evaluateRule(rule, snap, weather, prevMatched);
                if (eval == null) {
                    continue;
                }

                if (st.lastMatched == null) {
                    st.lastMatched = eval;
                    continue;
                }

                if (!st.lastMatched && eval) {
                    long cooldownMs = Math.max(0, rule.cooldownSec) * 1000L;
                    if (nowMs - st.lastExecutedAtMs >= cooldownMs) {
                        st.lastExecutedAtMs = nowMs;
                        st.lastMatched = true;
                        if (toTrigger == null) {
                            toTrigger = new ArrayList<>();
                        }
                        toTrigger.add(rule);
                    } else {
                        st.lastMatched = true;
                    }
                } else {
                    st.lastMatched = eval;
                }
            }
        }

        if (toTrigger != null) {
            for (ScenarioRule rule : toTrigger) {
                executeRuleActions(ctx, rule, false);
            }
        }
    }

    private Boolean evaluateRule(ScenarioRule rule, BydVehicleSnapshot snap,
                                 WeatherManager.WeatherInfo weather, boolean prevMatched) {
        boolean allMode = rule.combineMode != CombineMode.ANY;
        if (allMode) {
            boolean anyKnown = false;
            for (ScenarioCondition c : rule.conditions) {
                Boolean res = evaluateCondition(c, snap, weather, prevMatched);
                if (res == null) {
                    return null;
                }
                anyKnown = true;
                if (!res) {
                    return false;
                }
            }
            return anyKnown;
        } else {
            boolean anyKnown = false;
            for (ScenarioCondition c : rule.conditions) {
                Boolean res = evaluateCondition(c, snap, weather, prevMatched);
                if (res != null) {
                    anyKnown = true;
                    if (res) {
                        return true;
                    }
                }
            }
            return anyKnown ? Boolean.FALSE : null;
        }
    }

    private Boolean evaluateCondition(ScenarioCondition c, BydVehicleSnapshot snap,
                                      WeatherManager.WeatherInfo weather, boolean prevMatched) {
        if (c == null || c.type == null) return false;
        switch (c.type) {
            case GEAR_IS: {
                if (snap == null || snap.gear == null) return null;
                int g = snap.gear;
                if (c.intValue == 4) {
                    return g == 4 || g == 5 || g == 6;
                }
                return g == c.intValue;
            }
            case SPEED_ABOVE: {
                if (snap == null || snap.speed == null) return null;
                int threshold = prevMatched ? Math.max(0, c.intValue - 2) : c.intValue;
                return snap.speed >= threshold;
            }
            case SPEED_BELOW: {
                if (snap == null || snap.speed == null) return null;
                int threshold = prevMatched ? (c.intValue + 2) : c.intValue;
                return snap.speed <= threshold;
            }
            case EXT_TEMP_BELOW: {
                Integer t = resolveExteriorTemp(snap, weather);
                if (t == null) return null;
                int threshold = prevMatched ? (c.intValue + 1) : c.intValue;
                return t <= threshold;
            }
            case EXT_TEMP_ABOVE: {
                Integer t = resolveExteriorTemp(snap, weather);
                if (t == null) return null;
                int threshold = prevMatched ? (c.intValue - 1) : c.intValue;
                return t >= threshold;
            }
            case CABIN_TEMP_BELOW: {
                if (snap == null || snap.insideTemp == null) return null;
                int threshold = prevMatched ? (c.intValue + 1) : c.intValue;
                return snap.insideTemp <= threshold;
            }
            case CABIN_TEMP_ABOVE: {
                if (snap == null || snap.insideTemp == null) return null;
                int threshold = prevMatched ? (c.intValue - 1) : c.intValue;
                return snap.insideTemp >= threshold;
            }
            case WEATHER_IS: {
                if (weather == null) return null;
                int category = mapWwoToWeatherCategory(weather.code);
                return category == c.intValue;
            }
            case WIPERS_ACTIVE: {
                if (snap == null || snap.wiperRelay == null) return null;
                boolean active = snap.wiperRelay > 0;
                return active == (c.intValue == 1);
            }
            case LOW_LIGHT: {
                if (snap == null || (snap.lightLow == null && snap.lightLevel == null)) return null;
                boolean dark = (snap.lightLow != null && snap.lightLow > 0)
                        || (snap.lightLevel != null && snap.lightLevel == 1);
                return dark == (c.intValue == 1);
            }
            case IGNITION_ON: {
                if (snap == null || (snap.powerState == null && snap.accStatus == null)) return null;
                boolean on = (snap.powerState != null && snap.powerState >= 1)
                        || (snap.accStatus != null && snap.accStatus >= 1);
                return on == (c.intValue == 1);
            }
            case DOORS_LOCKED: {
                if (snap == null || snap.lockFL == null) return null;
                boolean locked = snap.lockFL == 2;
                return locked == (c.intValue == 1);
            }
            case SOC_BELOW: {
                if (snap == null || snap.soc == null) return null;
                int threshold = prevMatched ? Math.min(100, c.intValue + 2) : c.intValue;
                return snap.soc <= threshold;
            }
            case SOC_ABOVE: {
                if (snap == null || snap.soc == null) return null;
                int threshold = prevMatched ? Math.max(0, c.intValue - 2) : c.intValue;
                return snap.soc >= threshold;
            }
            case CHARGING_ACTIVE: {
                if (snap == null || (snap.chargeGunState == null && snap.bmsState == null)) return null;
                boolean charging = (snap.chargeGunState != null && snap.chargeGunState == 1)
                        || (snap.bmsState != null && snap.bmsState == 1);
                return charging == (c.intValue == 1);
            }
            case TIME_RANGE: {
                Calendar cal = Calendar.getInstance();
                int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
                int startMin = ((c.intValue % 1440) + 1440) % 1440;
                int endRaw = c.endIntValue >= 0 ? c.endIntValue : 1200;
                int endMin = ((endRaw % 1440) + 1440) % 1440;
                if (startMin == endMin) {
                    return nowMin == startMin;
                } else if (startMin < endMin) {
                    return nowMin >= startMin && nowMin <= endMin;
                } else {
                    return nowMin >= startMin || nowMin <= endMin;
                }
            }
            case TIME_PERIOD: {
                int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                int period;
                if (hour >= 21 || hour < 6) {
                    period = 0; // Ночь
                } else if (hour < 11) {
                    period = 1; // Утро
                } else if (hour < 18) {
                    period = 2; // День
                } else {
                    period = 3; // Вечер
                }
                return period == c.intValue;
            }
            default:
                return false;
        }
    }

    private static Integer resolveExteriorTemp(BydVehicleSnapshot snap, WeatherManager.WeatherInfo weather) {
        if (snap != null && snap.exteriorTemp != null) {
            return snap.exteriorTemp;
        }
        if (weather != null) {
            return weather.temp;
        }
        return null;
    }

    /** 0=Ясно, 1=Облачно/Туман, 2=Дождь/Гроза, 3=Снег */
    private static int mapWwoToWeatherCategory(int code) {
        switch (code) {
            case 113:
                return 0;
            case 116:
            case 119:
            case 122:
            case 143:
            case 149:
            case 248:
            case 260:
                return 1;
            case 179:
            case 227:
            case 230:
            case 323:
            case 326:
            case 329:
            case 332:
            case 335:
            case 338:
            case 368:
            case 371:
                return 3;
            default:
                return 2;
        }
    }

    private void executeRuleActions(Context ctx, ScenarioRule rule, boolean manualTest) {
        String label = (rule.name == null || rule.name.trim().isEmpty())
                ? rule.describeIf()
                : rule.name.trim();
        Log.i(TAG, (manualTest ? "[ТЕСТ сценария] " : "[Сработал сценарий] ") + label);

        long now = System.currentTimeMillis();
        ScenarioPreferences.recordExecution(ctx, rule.id, now,
                manualTest ? "Тест выполнен" : "Выполнено");

        if ((manualTest || ScenarioPreferences.isToastOnTrigger(ctx)) && !hasOwnToast(rule)) {
            showToast(ctx, (manualTest ? "Тест: " : "Сценарий: ") + label);
        }

        List<ScenarioAction> actions = new ArrayList<>(rule.actions);
        for (int i = 0; i < actions.size(); i++) {
            final ScenarioAction action = actions.get(i);
            final long delay = i * ACTION_STEP_DELAY_MS;
            mainHandler.postDelayed(() -> dispatchSingleAction(ctx, action), delay);
        }
    }

    private static boolean hasOwnToast(ScenarioRule rule) {
        for (ScenarioAction a : rule.actions) {
            if (a != null && a.type == ScenarioModels.ActionType.SHOW_TOAST) {
                return true;
            }
        }
        return false;
    }

    private void dispatchSingleAction(Context ctx, ScenarioAction action) {
        if (ctx == null || action == null || action.type == null) return;
        BydTelemetryManager tm = BydTelemetryManager.get();
        try {
            switch (action.type) {
                // ---- Климат ----
                case AC_POWER:
                    AcCoreBridge.get().setValue(ctx, "power", action.intValue != 0 ? 1 : 0, null);
                    break;
                case AC_TEMP: {
                    int t = Math.max(17, Math.min(33, action.intValue));
                    AcCoreBridge.get().setValue(ctx, "temp", t, null);
                    break;
                }
                case AC_DEPUTY_TEMP: {
                    int t = Math.max(17, Math.min(33, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AC_TEMP_DEPUTY, t, null);
                    break;
                }
                case AC_WIND: {
                    int w = Math.max(0, Math.min(7, action.intValue));
                    AcCoreBridge.get().setValue(ctx, "wind", w, null);
                    break;
                }
                case AC_WIND_MODE: {
                    int m = Math.max(1, Math.min(5, action.intValue));
                    AcCoreBridge.get().setValue(ctx, "mode", m, null);
                    break;
                }
                case AC_RECIRC:
                    AcCoreBridge.get().setValue(ctx, "cycle", action.intValue != 0 ? 1 : 0, null);
                    break;
                case AC_COMPRESSOR:
                    AcCoreBridge.get().setValue(ctx, "compressor", action.intValue != 0 ? 1 : 0, null);
                    break;
                case AC_AUTO:
                    AcCoreBridge.get().setValue(ctx, "auto", action.intValue != 0 ? 0 : 1, null);
                    break;
                case AC_AUTO_AIR_MODE: {
                    int mode = action.intValue == 1 ? 1 : 2;
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AC_AUTO_AIR_MODE, mode, null);
                    break;
                }
                case AC_SEPARATE: {
                    int val = action.intValue != 0 ? 1 : 0;
                    AcCoreBridge.get().setValue(ctx, "separate", val, null);
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AC_SEPARATE, val, null);
                    break;
                }
                case AC_VENTILATION_ONLY: {
                    int val = action.intValue != 0 ? 1 : 0;
                    AcCoreBridge.get().setValue(ctx, "ventilation", val, null);
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AC_VENTILATION_ONLY, val, null);
                    break;
                }
                case AC_AIR_CLEAN: {
                    int val = action.intValue != 0 ? 1 : 0;
                    AcCoreBridge.get().setValue(ctx, "airClean", val, null);
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AC_AIR_CLEAN, val, null);
                    break;
                }
                case AC_MAX_COOLING:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AC_MAX_COOLING,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case AC_WARM_STATE:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AC_WARM_STATE,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case DEFROST_FRONT:
                    AcCoreBridge.get().setValue(ctx, "frontDefrost", action.intValue != 0 ? 1 : 0, null);
                    break;
                case DEFROST_REAR:
                    AcCoreBridge.get().setValue(ctx, "rearDefrost", action.intValue != 0 ? 1 : 0, null);
                    break;
                case AC_APPOINTMENT:
                    scheduleMcuAcAppointment(ctx, action.intValue);
                    break;

                // ---- Сиденья и руль ----
                case SEAT_HEAT_DRIVER:
                    QuickControlOverlayManager.get().setSeatHeatingStage(ctx, true, action.intValue);
                    break;
                case SEAT_HEAT_PASSENGER:
                    QuickControlOverlayManager.get().setSeatHeatingStage(ctx, false, action.intValue);
                    break;
                case SEAT_VENT_DRIVER: {
                    int stage = Math.max(0, Math.min(2, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SEAT_VENT_DRIVER_STATE, stage + 1, null);
                    break;
                }
                case SEAT_VENT_PASSENGER: {
                    int stage = Math.max(0, Math.min(2, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SEAT_VENT_PASSENGER_STATE, stage + 1, null);
                    break;
                }
                case SEAT_HEAT_RL: {
                    int stage = Math.max(0, Math.min(2, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SEAT_HEAT_RL_STATE, stage + 1, null);
                    break;
                }
                case SEAT_HEAT_RR: {
                    int stage = Math.max(0, Math.min(2, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SEAT_HEAT_RR_STATE, stage + 1, null);
                    break;
                }
                case SEAT_VENT_RL: {
                    int stage = Math.max(0, Math.min(2, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SEAT_VENT_RL_STATE, stage + 1, null);
                    break;
                }
                case SEAT_VENT_RR: {
                    int stage = Math.max(0, Math.min(2, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SEAT_VENT_RR_STATE, stage + 1, null);
                    break;
                }
                case STEERING_HEAT:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.STEERING_WHEEL_HEAT,
                            action.intValue != 0 ? 2 : 1, null);
                    break;

                // ---- Батарея, привод и зарядка ----
                case BATTERY_HEAT: {
                    int val = action.intValue != 0 ? 1 : 0;
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.BATTERY_ONE_KEY_HEAT, val,
                            (ok, status, ret, msg) -> tm.writeCommand(
                                    ctx, BydFidCatalog.WriteKey.BATTERY_HEAT_SWITCH, val, null));
                    break;
                }
                case CHARGE_TEMP_CTL:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.CHARGE_TEMP_CTL,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case DRIVE_MODE: {
                    int dm = Math.max(1, Math.min(4, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.DRIVE_MODE, dm, null);
                    break;
                }
                case REGEN_LEVEL:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.REGEN_LEVEL,
                            action.intValue == 2 ? 2 : 1, null);
                    break;
                case WIRELESS_CHARGER: {
                    int val = action.intValue != 0 ? 1 : 0;
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.WIRELESS_CHARGER, val, null);
                    mainHandler.postDelayed(() ->
                            tm.writeCommand(ctx, BydFidCatalog.WriteKey.WIRELESS_CHARGER_R, val, null), 80L);
                    break;
                }

                // ---- Кузов, окна, зеркала и свет ----
                case DOOR_LOCK:
                    AcCoreBridge.get().setDoorLock(ctx, action.intValue != 0, null);
                    break;
                case CHILD_LOCK_REAR: {
                    int val = action.intValue != 0 ? 1 : 0;
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.CHILD_LOCK_LEFT, val, null);
                    mainHandler.postDelayed(() ->
                            tm.writeCommand(ctx, BydFidCatalog.WriteKey.CHILD_LOCK_RIGHT, val, null), 80L);
                    break;
                }
                case REAR_WINDOW_LOCK:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.REAR_WINDOW_LOCK,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case WINDOW_ALL_POS: {
                    int pct = Math.max(0, Math.min(100, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.WINDOW_LF_POS, pct, null);
                    mainHandler.postDelayed(() ->
                            tm.writeCommand(ctx, BydFidCatalog.WriteKey.WINDOW_RF_POS, pct, null), 80L);
                    mainHandler.postDelayed(() ->
                            tm.writeCommand(ctx, BydFidCatalog.WriteKey.WINDOW_LR_POS, pct, null), 160L);
                    mainHandler.postDelayed(() ->
                            tm.writeCommand(ctx, BydFidCatalog.WriteKey.WINDOW_RR_POS, pct, null), 240L);
                    break;
                }
                case WINDOW_CLOSE_ON_LOCK:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.WINDOW_CLOSE_ON_LOCK,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case MIRRORS_FOLD:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.MIRRORS_FOLD,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case MIRRORS_AUTO_FOLD:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.MIRRORS_AUTO_FOLD,
                            action.intValue != 0 ? 1 : 2, null);
                    break;
                case DRL_AUTO:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.DRL_AUTO,
                            action.intValue != 0 ? 1 : 2, null);
                    break;
                case FOG_LIGHT_FRONT:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.FOG_LIGHT_FRONT,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case FOG_LIGHT_REAR:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.FOG_LIGHT_REAR,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case LIGHT_ADB:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.LIGHT_ADB,
                            action.intValue != 0 ? 1 : 0, null);
                    break;
                case INSIDE_LIGHT:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.INSIDE_LIGHT,
                            action.intValue != 0 ? 2 : 1, null);
                    break;
                case AMBIENT_BRIGHTNESS: {
                    int br = Math.max(0, Math.min(100, action.intValue));
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.AMBIENT_BRIGHTNESS, br, null);
                    break;
                }
                case SUNROOF:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SUNROOF,
                            action.intValue != 0 ? 1 : 2, null);
                    break;
                case SUNSHADE:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SUNSHADE,
                            action.intValue != 0 ? 1 : 2, null);
                    break;
                case TRUNK:
                    AcCoreBridge.get().controlTrunk(ctx, action.intValue != 0, null);
                    break;
                case FRONT_TRUNK:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.FRONT_TRUNK, 1, null);
                    break;
                case SENTRY_MODE:
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.SENTRY_MODE,
                            action.intValue != 0 ? 1 : 0, null);
                    break;

                // ---- Лаунчер и мультимедиа ----
                case THEME_MODE: {
                    ThemeManager tmUi = new ThemeManager(ctx);
                    int target = Math.max(0, Math.min(2, action.intValue));
                    if (tmUi.getThemeMode() != target) {
                        tmUi.setThemeMode(target);
                        ThemeManager.notifyThemeChanged(ctx);
                        MainActivity activity = MainActivity.getInstance();
                        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                            activity.recreate();
                        }
                    }
                    break;
                }
                case LAUNCH_APP: {
                    if (action.stringValue != null && !action.stringValue.isEmpty()) {
                        Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(action.stringValue);
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                            ctx.startActivity(launch);
                        }
                    }
                    break;
                }
                case FLOATING_MAP:
                    if (action.intValue != 0) {
                        if (FloatingWindowManager.isAmapInstalled(ctx)) {
                            FloatingWindowManager.showAmapFloatMap(ctx);
                        }
                    } else {
                        FloatingWindowManager.hideAmapFloatMap(ctx);
                    }
                    break;
                case MEDIA_COMMAND:
                    switch (action.intValue) {
                        case 1:
                            SteeringWheelActionExecutor.dispatchMediaExplicit(ctx, false);
                            break;
                        case 2:
                            SteeringWheelActionExecutor.dispatchMediaExplicit(ctx, true);
                            break;
                        case 3:
                            SteeringWheelActionExecutor.dispatchMediaAction(ctx, KeyEvent.KEYCODE_MEDIA_NEXT);
                            break;
                        case 4:
                            SteeringWheelActionExecutor.dispatchMediaAction(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                            break;
                        case 0:
                        default:
                            SteeringWheelActionExecutor.dispatchMediaAction(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                            break;
                    }
                    break;
                case SHOW_TOAST:
                    if (action.stringValue != null && !action.stringValue.trim().isEmpty()) {
                        showToast(ctx, action.stringValue.trim());
                    }
                    break;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Ошибка выполнения действия сценария " + action.type + ": " + t.getMessage());
        }
    }

    /**
     * Записывает расписание отложенного прогрева салона (Departure Appointment) в MCU/BMS автомобиля.
     * Работает даже после выключения ГУ, если блок MCU/телематики поддерживает этот FID и хватает заряда ВВБ.
     */
    private void scheduleMcuAcAppointment(Context ctx, int encodedValue) {
        BydTelemetryManager tm = BydTelemetryManager.get();
        if (encodedValue < 0) {
            tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_AC_SWITCH, 0, null);
            mainHandler.postDelayed(() ->
                    tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_VALID_FLAG, 0,
                            (ok, st, ret, msg) -> showToast(ctx,
                                    ok ? "Расписание климата MCU отключено"
                                            : "MCU не принял отмену расписания")), 80L);
            return;
        }

        Calendar target = Calendar.getInstance();
        if (encodedValue >= 2000) {
            int offsetMin = Math.max(5, encodedValue - 2000);
            target.add(Calendar.MINUTE, offsetMin);
        } else {
            int minOfDay = ((encodedValue % 1440) + 1440) % 1440;
            target.set(Calendar.HOUR_OF_DAY, minOfDay / 60);
            target.set(Calendar.MINUTE, minOfDay % 60);
            target.set(Calendar.SECOND, 0);
            target.set(Calendar.MILLISECOND, 0);
            if (target.getTimeInMillis() <= System.currentTimeMillis() + 60_000L) {
                target.add(Calendar.DAY_OF_MONTH, 1);
            }
        }

        final int year = target.get(Calendar.YEAR);
        final int month = target.get(Calendar.MONTH) + 1;
        final int day = target.get(Calendar.DAY_OF_MONTH);
        final int hour = target.get(Calendar.HOUR_OF_DAY);
        final int minute = target.get(Calendar.MINUTE);

        tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_YEAR, year, null);
        mainHandler.postDelayed(() -> tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_MONTH, month, null), 70L);
        mainHandler.postDelayed(() -> tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_DAY, day, null), 140L);
        mainHandler.postDelayed(() -> tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_HOUR, hour, null), 210L);
        mainHandler.postDelayed(() -> tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_MINUTE, minute, null), 280L);
        mainHandler.postDelayed(() -> tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_AC_LEAD_MIN, 15, null), 350L);
        mainHandler.postDelayed(() -> tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_VALID_FLAG, 1, null), 420L);
        mainHandler.postDelayed(() -> tm.writeCommand(ctx, BydFidCatalog.WriteKey.APPOINTMENT_AC_SWITCH, 1,
                (ok, status, ret, msg) -> {
                    if (ok) {
                        showToast(ctx, String.format(Locale.US,
                                "MCU расписание климата: %02d.%02d %02d:%02d (прогрев за 15 мин)",
                                day, month, hour, minute));
                    } else {
                        showToast(ctx, "MCU отклонил отложенный старт климата (зависит от прошивки авто)");
                    }
                }), 500L);
    }

    private void showToast(Context ctx, String msg) {
        mainHandler.post(() -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show());
    }
}
