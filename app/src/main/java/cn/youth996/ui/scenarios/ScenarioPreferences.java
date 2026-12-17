package cn.youth996.ui.scenarios;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import cn.youth996.ui.scenarios.ScenarioModels.ActionType;
import cn.youth996.ui.scenarios.ScenarioModels.CombineMode;
import cn.youth996.ui.scenarios.ScenarioModels.ConditionType;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioAction;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioCondition;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioRule;

/**
 * Хранилище сценариев автоматизации и готовых автомобильных шаблонов.
 */
public final class ScenarioPreferences {

    public static final String PREFS_NAME = "automation_scenarios";
    private static final String KEY_ENGINE_ENABLED = "scenarios_enabled";
    private static final String KEY_TOAST_ON_TRIGGER = "toast_on_trigger";
    private static final String KEY_RULES_JSON = "rules_json";

    private static final Object LOCK = new Object();

    private ScenarioPreferences() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEngineEnabled(Context ctx) {
        if (ctx == null) return false;
        return prefs(ctx).getBoolean(KEY_ENGINE_ENABLED, true);
    }

    public static void setEngineEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        prefs(ctx).edit().putBoolean(KEY_ENGINE_ENABLED, enabled).apply();
    }

    public static boolean isToastOnTrigger(Context ctx) {
        if (ctx == null) return true;
        return prefs(ctx).getBoolean(KEY_TOAST_ON_TRIGGER, true);
    }

    public static void setToastOnTrigger(Context ctx, boolean enabled) {
        if (ctx == null) return;
        prefs(ctx).edit().putBoolean(KEY_TOAST_ON_TRIGGER, enabled).apply();
    }

    public static List<ScenarioRule> getRules(Context ctx) {
        synchronized (LOCK) {
            List<ScenarioRule> result = new ArrayList<>();
            if (ctx == null) return result;
            String raw = prefs(ctx).getString(KEY_RULES_JSON, "[]");
            if (raw == null || raw.isEmpty()) return result;
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    ScenarioRule rule = ScenarioRule.fromJson(arr.optJSONObject(i));
                    if (rule != null) {
                        result.add(rule);
                    }
                }
            } catch (Exception ignored) {
            }
            return result;
        }
    }

    public static void saveRules(Context ctx, List<ScenarioRule> rules) {
        if (ctx == null) return;
        synchronized (LOCK) {
            JSONArray arr = new JSONArray();
            if (rules != null) {
                for (ScenarioRule r : rules) {
                    if (r != null) {
                        arr.put(r.toJson());
                    }
                }
            }
            prefs(ctx).edit().putString(KEY_RULES_JSON, arr.toString()).apply();
        }
    }

    public static void upsertRule(Context ctx, ScenarioRule rule) {
        if (ctx == null || rule == null) return;
        synchronized (LOCK) {
            List<ScenarioRule> list = getRules(ctx);
            int idx = -1;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(rule.id)) {
                    idx = i;
                    break;
                }
            }
            if (idx >= 0) {
                list.set(idx, rule.copy());
            } else {
                list.add(rule.copy());
            }
            saveRules(ctx, list);
        }
    }

    public static void deleteRule(Context ctx, String ruleId) {
        if (ctx == null || ruleId == null) return;
        synchronized (LOCK) {
            List<ScenarioRule> list = getRules(ctx);
            for (int i = list.size() - 1; i >= 0; i--) {
                if (ruleId.equals(list.get(i).id)) {
                    list.remove(i);
                }
            }
            saveRules(ctx, list);
        }
    }

    public static void setRuleEnabled(Context ctx, String ruleId, boolean enabled) {
        if (ctx == null || ruleId == null) return;
        synchronized (LOCK) {
            List<ScenarioRule> list = getRules(ctx);
            for (ScenarioRule r : list) {
                if (ruleId.equals(r.id)) {
                    r.enabled = enabled;
                    break;
                }
            }
            saveRules(ctx, list);
        }
    }

    public static void recordExecution(Context ctx, String ruleId, long timestampMs, String status) {
        if (ctx == null || ruleId == null) return;
        synchronized (LOCK) {
            List<ScenarioRule> list = getRules(ctx);
            boolean changed = false;
            for (ScenarioRule r : list) {
                if (ruleId.equals(r.id)) {
                    r.lastTriggeredAt = timestampMs;
                    r.lastResult = status == null ? "" : status;
                    changed = true;
                    break;
                }
            }
            if (changed) {
                saveRules(ctx, list);
            }
        }
    }

    public static String getSummaryText(Context ctx) {
        if (ctx == null) return "Выкл.";
        boolean on = isEngineEnabled(ctx);
        List<ScenarioRule> rules = getRules(ctx);
        int activeCount = 0;
        for (ScenarioRule r : rules) {
            if (r.enabled) activeCount++;
        }
        if (rules.isEmpty()) {
            return on ? "Нет сценариев — нажмите, чтобы добавить или выбрать шаблон" : "Выключено";
        }
        if (!on) {
            return "Приостановлено (сценариев: " + rules.size() + ")";
        }
        return "Активно " + activeCount + " из " + rules.size() + " (условие → действие)";
    }

    /** Готовые автомобильные сценарии для быстрого добавления в один тап. */
    public static List<ScenarioRule> getBuiltInPresets() {
        List<ScenarioRule> presets = new ArrayList<>();

        // 1. Зимний прогрев при старте движения
        ScenarioRule winter = new ScenarioRule();
        winter.id = "preset_winter_start_" + UUID.randomUUID().toString().substring(0, 6);
        winter.name = "Зимний прогрев (D и холод в салоне)";
        winter.combineMode = CombineMode.ALL;
        winter.cooldownSec = 300;
        winter.conditions.add(new ScenarioCondition(ConditionType.GEAR_IS, 4)); // D
        winter.conditions.add(new ScenarioCondition(ConditionType.CABIN_TEMP_BELOW, 12));
        winter.actions.add(new ScenarioAction(ActionType.SEAT_HEAT_DRIVER, 2));
        winter.actions.add(new ScenarioAction(ActionType.STEERING_HEAT, 1));
        winter.actions.add(new ScenarioAction(ActionType.AC_POWER, 1));
        winter.actions.add(new ScenarioAction(ActionType.AC_TEMP, 24));
        presets.add(winter);

        // 2. Дождь в дороге -> антизапотевание
        ScenarioRule rainDefrost = new ScenarioRule();
        rainDefrost.id = "preset_rain_defrost_" + UUID.randomUUID().toString().substring(0, 6);
        rainDefrost.name = "Дождь в движении → антизапотевание";
        rainDefrost.combineMode = CombineMode.ALL;
        rainDefrost.cooldownSec = 180;
        rainDefrost.conditions.add(new ScenarioCondition(ConditionType.WEATHER_IS, 2)); // Дождь
        rainDefrost.conditions.add(new ScenarioCondition(ConditionType.SPEED_ABOVE, 20));
        rainDefrost.actions.add(new ScenarioAction(ActionType.DEFROST_FRONT, 1));
        rainDefrost.actions.add(new ScenarioAction(ActionType.DEFROST_REAR, 1));
        presets.add(rainDefrost);

        // 3. Автоблокировка дверей при наборе скорости
        ScenarioRule autoLock = new ScenarioRule();
        autoLock.id = "preset_speed_lock_" + UUID.randomUUID().toString().substring(0, 6);
        autoLock.name = "Автоблокировка дверей (≥ 20 км/ч)";
        autoLock.combineMode = CombineMode.ALL;
        autoLock.cooldownSec = 30;
        autoLock.conditions.add(new ScenarioCondition(ConditionType.GEAR_IS, 4));
        autoLock.conditions.add(new ScenarioCondition(ConditionType.SPEED_ABOVE, 20));
        autoLock.conditions.add(new ScenarioCondition(ConditionType.DOORS_LOCKED, 0));
        autoLock.actions.add(new ScenarioAction(ActionType.DOOR_LOCK, 1));
        presets.add(autoLock);

        // 4. Разблокировка дверей при переходе в Паркинг
        ScenarioRule parkUnlock = new ScenarioRule();
        parkUnlock.id = "preset_park_unlock_" + UUID.randomUUID().toString().substring(0, 6);
        parkUnlock.name = "Разблокировка дверей в Паркинге (P)";
        parkUnlock.combineMode = CombineMode.ALL;
        parkUnlock.cooldownSec = 10;
        parkUnlock.conditions.add(new ScenarioCondition(ConditionType.GEAR_IS, 1));
        parkUnlock.conditions.add(new ScenarioCondition(ConditionType.DOORS_LOCKED, 1));
        parkUnlock.actions.add(new ScenarioAction(ActionType.DOOR_LOCK, 0));
        presets.add(parkUnlock);

        // 5. Жара в салоне -> охлаждение и вентиляция
        ScenarioRule summerCool = new ScenarioRule();
        summerCool.id = "preset_summer_cool_" + UUID.randomUUID().toString().substring(0, 6);
        summerCool.name = "Жара в салоне → охлаждение и вентиляция";
        summerCool.combineMode = CombineMode.ALL;
        summerCool.cooldownSec = 300;
        summerCool.conditions.add(new ScenarioCondition(ConditionType.GEAR_IS, 4));
        summerCool.conditions.add(new ScenarioCondition(ConditionType.CABIN_TEMP_ABOVE, 27));
        summerCool.actions.add(new ScenarioAction(ActionType.AC_POWER, 1));
        summerCool.actions.add(new ScenarioAction(ActionType.AC_COMPRESSOR, 1));
        summerCool.actions.add(new ScenarioAction(ActionType.AC_TEMP, 21));
        summerCool.actions.add(new ScenarioAction(ActionType.AC_RECIRC, 1));
        summerCool.actions.add(new ScenarioAction(ActionType.SEAT_VENT_DRIVER, 1));
        presets.add(summerCool);

        // 6. Темно или интервал 21:00–06:30 -> Ночная тема лаунчера
        ScenarioRule nightTheme = new ScenarioRule();
        nightTheme.id = "preset_night_theme_" + UUID.randomUUID().toString().substring(0, 6);
        nightTheme.name = "Ночная тема по фарам или с 21:00 до 06:30";
        nightTheme.combineMode = CombineMode.ANY;
        nightTheme.cooldownSec = 60;
        nightTheme.conditions.add(new ScenarioCondition(ConditionType.LOW_LIGHT, 1));
        nightTheme.conditions.add(new ScenarioCondition(ConditionType.TIME_RANGE, 21 * 60, 6 * 60 + 30));
        nightTheme.actions.add(new ScenarioAction(ActionType.THEME_MODE, 1)); // Ночная
        presets.add(nightTheme);

        // 7. Задний ход -> пауза музыки (чтобы слышать парктроники)
        ScenarioRule reverseMute = new ScenarioRule();
        reverseMute.id = "preset_reverse_pause_" + UUID.randomUUID().toString().substring(0, 6);
        reverseMute.name = "Задний ход (R) → пауза музыки";
        reverseMute.combineMode = CombineMode.ALL;
        reverseMute.cooldownSec = 10;
        reverseMute.conditions.add(new ScenarioCondition(ConditionType.GEAR_IS, 2)); // R
        reverseMute.actions.add(new ScenarioAction(ActionType.MEDIA_COMMAND, 1)); // Пауза
        presets.add(reverseMute);

        // 8. Низкий заряд батареи -> напоминание и отключение лишнего обогрева
        ScenarioRule lowSoc = new ScenarioRule();
        lowSoc.id = "preset_low_soc_" + UUID.randomUUID().toString().substring(0, 6);
        lowSoc.name = "Низкий заряд (≤ 20%) → уведомление";
        lowSoc.combineMode = CombineMode.ALL;
        lowSoc.cooldownSec = 600;
        lowSoc.conditions.add(new ScenarioCondition(ConditionType.SOC_BELOW, 20));
        lowSoc.actions.add(new ScenarioAction(ActionType.SHOW_TOAST, 0,
                "Низкий заряд батареи (≤ 20%), запланируйте зарядку", ""));
        presets.add(lowSoc);

        // 9. Утренний выезд (07:30–08:30 и прохладно) -> прогрев сидений, руля и салона
        ScenarioRule morningWarm = new ScenarioRule();
        morningWarm.id = "preset_morning_warm_" + UUID.randomUUID().toString().substring(0, 6);
        morningWarm.name = "Утренний выезд (07:30–08:30) → тёплый старт";
        morningWarm.combineMode = CombineMode.ALL;
        morningWarm.cooldownSec = 1800;
        morningWarm.conditions.add(new ScenarioCondition(ConditionType.IGNITION_ON, 1));
        morningWarm.conditions.add(new ScenarioCondition(ConditionType.TIME_RANGE, 7 * 60 + 30, 8 * 60 + 30));
        morningWarm.conditions.add(new ScenarioCondition(ConditionType.EXT_TEMP_BELOW, 10));
        morningWarm.actions.add(new ScenarioAction(ActionType.SEAT_HEAT_DRIVER, 2));
        morningWarm.actions.add(new ScenarioAction(ActionType.STEERING_HEAT, 1));
        morningWarm.actions.add(new ScenarioAction(ActionType.AC_POWER, 1));
        morningWarm.actions.add(new ScenarioAction(ActionType.AC_TEMP, 23));
        presets.add(morningWarm);

        // 10. Мороз и высокий заряд -> подогрев высоковольтной батареи в движении
        ScenarioRule winterBattery = new ScenarioRule();
        winterBattery.id = "preset_battery_heat_" + UUID.randomUUID().toString().substring(0, 6);
        winterBattery.name = "Мороз (≤ -5°C) и SOC ≥ 30% → подогрев ВВБ";
        winterBattery.combineMode = CombineMode.ALL;
        winterBattery.cooldownSec = 900;
        winterBattery.conditions.add(new ScenarioCondition(ConditionType.GEAR_IS, 4));
        winterBattery.conditions.add(new ScenarioCondition(ConditionType.EXT_TEMP_BELOW, -5));
        winterBattery.conditions.add(new ScenarioCondition(ConditionType.SOC_ABOVE, 30));
        winterBattery.actions.add(new ScenarioAction(ActionType.BATTERY_HEAT, 1));
        presets.add(winterBattery);

        return presets;
    }
}
