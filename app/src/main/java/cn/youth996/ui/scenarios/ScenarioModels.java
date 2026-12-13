package cn.youth996.ui.scenarios;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Модели данных автоматических сценариев «Если (условие) → То (действие)».
 */
public final class ScenarioModels {

    private ScenarioModels() {
    }

    public enum CombineMode {
        ALL("Все условия (И)"),
        ANY("Любое условие (ИЛИ)");

        public final String title;

        CombineMode(String title) {
            this.title = title;
        }

        public static CombineMode fromName(String raw) {
            if (raw != null) {
                for (CombineMode m : values()) {
                    if (m.name().equals(raw)) {
                        return m;
                    }
                }
            }
            return ALL;
        }
    }

    public enum ValueInputKind {
        OPTIONS,
        NUMBER_RANGE,
        APP_PACKAGE,
        TEXT_MESSAGE
    }

    public enum ConditionType {
        GEAR_IS("Передача", ValueInputKind.OPTIONS, 1, 4, 4, "",
                new String[]{"P (Паркинг)", "R (Задний ход)", "N (Нейтраль)", "D (Движение)"},
                new int[]{1, 2, 3, 4}),
        SPEED_ABOVE("Скорость ≥", ValueInputKind.NUMBER_RANGE, 1, 200, 20, "км/ч", null, null),
        SPEED_BELOW("Скорость ≤", ValueInputKind.NUMBER_RANGE, 0, 200, 5, "км/ч", null, null),
        EXT_TEMP_BELOW("Температура на улице ≤", ValueInputKind.NUMBER_RANGE, -35, 45, 5, "°C", null, null),
        EXT_TEMP_ABOVE("Температура на улице ≥", ValueInputKind.NUMBER_RANGE, -35, 45, 25, "°C", null, null),
        CABIN_TEMP_BELOW("Температура в салоне ≤", ValueInputKind.NUMBER_RANGE, -30, 45, 14, "°C", null, null),
        CABIN_TEMP_ABOVE("Температура в салоне ≥", ValueInputKind.NUMBER_RANGE, -30, 45, 27, "°C", null, null),
        WEATHER_IS("Погода (прогноз)", ValueInputKind.OPTIONS, 0, 3, 2, "",
                new String[]{"Ясно", "Облачно / Туман", "Дождь / Гроза", "Снег"},
                new int[]{0, 1, 2, 3}),
        WIPERS_ACTIVE("Дворники", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключены", "Включены"},
                new int[]{0, 1}),
        LOW_LIGHT("Освещение / Фары", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Светло (фары выкл.)", "Темно (ближний свет)"},
                new int[]{0, 1}),
        IGNITION_ON("Зажигание / Питание", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключено", "Включено (READY/ACC)"},
                new int[]{0, 1}),
        DOORS_LOCKED("Центральный замок", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Разблокирован", "Заблокирован"},
                new int[]{0, 1}),
        SOC_BELOW("Заряд батареи ≤", ValueInputKind.NUMBER_RANGE, 5, 95, 20, "%", null, null),
        SOC_ABOVE("Заряд батареи ≥", ValueInputKind.NUMBER_RANGE, 10, 100, 80, "%", null, null),
        CHARGING_ACTIVE("Зарядка авто", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Отключена", "Подключена / Идёт"},
                new int[]{0, 1}),
        TIME_PERIOD("Время суток", ValueInputKind.OPTIONS, 0, 3, 0, "",
                new String[]{"Ночь (21:00–06:00)", "Утро (06:00–11:00)", "День (11:00–18:00)", "Вечер (18:00–21:00)"},
                new int[]{0, 1, 2, 3});

        public final String title;
        public final ValueInputKind inputKind;
        public final int min;
        public final int max;
        public final int defaultValue;
        public final String unit;
        public final String[] optionLabels;
        public final int[] optionValues;

        ConditionType(String title, ValueInputKind inputKind, int min, int max, int defaultValue,
                      String unit, String[] optionLabels, int[] optionValues) {
            this.title = title;
            this.inputKind = inputKind;
            this.min = min;
            this.max = max;
            this.defaultValue = defaultValue;
            this.unit = unit;
            this.optionLabels = optionLabels;
            this.optionValues = optionValues;
        }

        public static ConditionType fromName(String raw) {
            if (raw != null) {
                for (ConditionType t : values()) {
                    if (t.name().equals(raw)) {
                        return t;
                    }
                }
            }
            return null;
        }

        public String formatValue(int val) {
            if (inputKind == ValueInputKind.OPTIONS && optionLabels != null && optionValues != null) {
                for (int i = 0; i < optionValues.length; i++) {
                    if (optionValues[i] == val) {
                        return optionLabels[i];
                    }
                }
                return optionLabels[0];
            }
            return val + (unit.isEmpty() ? "" : " " + unit);
        }
    }

    public enum ActionType {
        AC_POWER("Климат-контроль", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_TEMP("Температура климата", ValueInputKind.NUMBER_RANGE, 17, 33, 22, "°C", null, null),
        AC_WIND("Скорость обдува", ValueInputKind.NUMBER_RANGE, 0, 7, 3, "ур.", null, null),
        AC_RECIRC("Рециркуляция воздуха", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"С улицы", "Салон"}, new int[]{0, 1}),
        AC_COMPRESSOR("Кондиционер (A/C)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_AUTO("Авторежим климата", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Ручной режим", "Авторежим"}, new int[]{0, 1}),
        DEFROST_FRONT("Обдув лобового стекла", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        DEFROST_REAR("Обогрев заднего стекла и зеркал", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        SEAT_HEAT_DRIVER("Подогрев сиденья водителя", ValueInputKind.OPTIONS, 0, 2, 2, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_HEAT_PASSENGER("Подогрев сиденья пассажира", ValueInputKind.OPTIONS, 0, 2, 2, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_VENT_DRIVER("Вентиляция сиденья водителя", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_VENT_PASSENGER("Вентиляция сиденья пассажира", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        STEERING_HEAT("Подогрев руля", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        DOOR_LOCK("Центральный замок", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Разблокировать двери", "Заблокировать двери"}, new int[]{0, 1}),
        DRL_AUTO("Ходовые огни (ДХО)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        INSIDE_LIGHT("Свет в салоне", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        SUNROOF("Панорамный люк", ValueInputKind.OPTIONS, 0, 1, 0, "",
                new String[]{"Закрыть", "Открыть"}, new int[]{0, 1}),
        SUNSHADE("Шторка крыши", ValueInputKind.OPTIONS, 0, 1, 0, "",
                new String[]{"Закрыть", "Открыть"}, new int[]{0, 1}),
        TRUNK("Багажник", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Закрыть", "Открыть"}, new int[]{0, 1}),
        THEME_MODE("Тема интерфейса", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Дневная (светлая)", "Ночная (тёмная)", "Авто (по системе)"}, new int[]{0, 1, 2}),
        LAUNCH_APP("Запустить приложение", ValueInputKind.APP_PACKAGE, 0, 0, 0, "", null, null),
        FLOATING_MAP("Плавающий навигатор", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Скрыть", "Показать"}, new int[]{0, 1}),
        MEDIA_COMMAND("Управление музыкой", ValueInputKind.OPTIONS, 0, 4, 2, "",
                new String[]{"Пауза / Пуск", "Пауза", "Воспроизвести", "След. трек", "Пред. трек"},
                new int[]{0, 1, 2, 3, 4}),
        SHOW_TOAST("Показать уведомление", ValueInputKind.TEXT_MESSAGE, 0, 0, 0, "", null, null);

        public final String title;
        public final ValueInputKind inputKind;
        public final int min;
        public final int max;
        public final int defaultValue;
        public final String unit;
        public final String[] optionLabels;
        public final int[] optionValues;

        ActionType(String title, ValueInputKind inputKind, int min, int max, int defaultValue,
                   String unit, String[] optionLabels, int[] optionValues) {
            this.title = title;
            this.inputKind = inputKind;
            this.min = min;
            this.max = max;
            this.defaultValue = defaultValue;
            this.unit = unit;
            this.optionLabels = optionLabels;
            this.optionValues = optionValues;
        }

        public static ActionType fromName(String raw) {
            if (raw != null) {
                for (ActionType t : values()) {
                    if (t.name().equals(raw)) {
                        return t;
                    }
                }
            }
            return null;
        }

        public String formatValue(int val, String stringVal, String extraLabel) {
            if (inputKind == ValueInputKind.APP_PACKAGE) {
                if (extraLabel != null && !extraLabel.isEmpty()) {
                    return extraLabel;
                }
                return stringVal != null && !stringVal.isEmpty() ? stringVal : "Не выбрано";
            }
            if (inputKind == ValueInputKind.TEXT_MESSAGE) {
                return stringVal != null && !stringVal.isEmpty() ? ("«" + stringVal + "»") : "Текст";
            }
            if (inputKind == ValueInputKind.OPTIONS && optionLabels != null && optionValues != null) {
                for (int i = 0; i < optionValues.length; i++) {
                    if (optionValues[i] == val) {
                        return optionLabels[i];
                    }
                }
                return optionLabels[0];
            }
            return val + (unit.isEmpty() ? "" : " " + unit);
        }
    }

    public static final class ScenarioCondition {
        public ConditionType type;
        public int intValue;

        public ScenarioCondition(ConditionType type, int intValue) {
            this.type = type;
            this.intValue = intValue;
        }

        public ScenarioCondition copy() {
            return new ScenarioCondition(type, intValue);
        }

        public String describe() {
            if (type == null) return "";
            if (type.inputKind == ValueInputKind.OPTIONS) {
                return type.title + ": " + type.formatValue(intValue);
            }
            return type.title + " " + type.formatValue(intValue);
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("type", type != null ? type.name() : "");
                obj.put("intValue", intValue);
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static ScenarioCondition fromJson(JSONObject obj) {
            if (obj == null) return null;
            ConditionType type = ConditionType.fromName(obj.optString("type", ""));
            if (type == null) return null;
            int val = obj.optInt("intValue", type.defaultValue);
            return new ScenarioCondition(type, val);
        }
    }

    public static final class ScenarioAction {
        public ActionType type;
        public int intValue;
        public String stringValue;
        public String extraLabel;

        public ScenarioAction(ActionType type, int intValue, String stringValue, String extraLabel) {
            this.type = type;
            this.intValue = intValue;
            this.stringValue = stringValue == null ? "" : stringValue;
            this.extraLabel = extraLabel == null ? "" : extraLabel;
        }

        public ScenarioAction(ActionType type, int intValue) {
            this(type, intValue, "", "");
        }

        public ScenarioAction copy() {
            return new ScenarioAction(type, intValue, stringValue, extraLabel);
        }

        public String describe() {
            if (type == null) return "";
            return type.title + ": " + type.formatValue(intValue, stringValue, extraLabel);
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("type", type != null ? type.name() : "");
                obj.put("intValue", intValue);
                obj.put("stringValue", stringValue);
                obj.put("extraLabel", extraLabel);
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static ScenarioAction fromJson(JSONObject obj) {
            if (obj == null) return null;
            ActionType type = ActionType.fromName(obj.optString("type", ""));
            if (type == null) return null;
            int val = obj.optInt("intValue", type.defaultValue);
            String s = obj.optString("stringValue", "");
            String label = obj.optString("extraLabel", "");
            return new ScenarioAction(type, val, s, label);
        }
    }

    public static final class ScenarioRule {
        public String id;
        public String name;
        public boolean enabled;
        public CombineMode combineMode;
        public int cooldownSec;
        public final List<ScenarioCondition> conditions = new ArrayList<>();
        public final List<ScenarioAction> actions = new ArrayList<>();
        public long lastTriggeredAt;
        public String lastResult = "";

        public ScenarioRule() {
            this.id = UUID.randomUUID().toString();
            this.name = "";
            this.enabled = true;
            this.combineMode = CombineMode.ALL;
            this.cooldownSec = 15;
        }

        public ScenarioRule copy() {
            ScenarioRule r = new ScenarioRule();
            r.id = this.id;
            r.name = this.name;
            r.enabled = this.enabled;
            r.combineMode = this.combineMode;
            r.cooldownSec = this.cooldownSec;
            r.lastTriggeredAt = this.lastTriggeredAt;
            r.lastResult = this.lastResult;
            for (ScenarioCondition c : this.conditions) {
                r.conditions.add(c.copy());
            }
            for (ScenarioAction a : this.actions) {
                r.actions.add(a.copy());
            }
            return r;
        }

        public String describeIf() {
            if (conditions.isEmpty()) return "Нет условий";
            String joiner = combineMode == CombineMode.ANY ? " ИЛИ " : " И ";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < conditions.size(); i++) {
                if (i > 0) sb.append(joiner);
                sb.append(conditions.get(i).describe());
            }
            return sb.toString();
        }

        public String describeThen() {
            if (actions.isEmpty()) return "Нет действий";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < actions.size(); i++) {
                if (i > 0) sb.append(" • ");
                sb.append(actions.get(i).describe());
            }
            return sb.toString();
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id);
                obj.put("name", name == null ? "" : name);
                obj.put("enabled", enabled);
                obj.put("combineMode", combineMode != null ? combineMode.name() : CombineMode.ALL.name());
                obj.put("cooldownSec", cooldownSec);
                obj.put("lastTriggeredAt", lastTriggeredAt);
                obj.put("lastResult", lastResult == null ? "" : lastResult);

                JSONArray condArr = new JSONArray();
                for (ScenarioCondition c : conditions) {
                    condArr.put(c.toJson());
                }
                obj.put("conditions", condArr);

                JSONArray actArr = new JSONArray();
                for (ScenarioAction a : actions) {
                    actArr.put(a.toJson());
                }
                obj.put("actions", actArr);
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static ScenarioRule fromJson(JSONObject obj) {
            if (obj == null) return null;
            ScenarioRule r = new ScenarioRule();
            String id = obj.optString("id", "");
            if (!id.isEmpty()) r.id = id;
            r.name = obj.optString("name", "");
            r.enabled = obj.optBoolean("enabled", true);
            r.combineMode = CombineMode.fromName(obj.optString("combineMode", CombineMode.ALL.name()));
            r.cooldownSec = Math.max(0, obj.optInt("cooldownSec", 15));
            r.lastTriggeredAt = obj.optLong("lastTriggeredAt", 0L);
            r.lastResult = obj.optString("lastResult", "");

            JSONArray condArr = obj.optJSONArray("conditions");
            if (condArr != null) {
                for (int i = 0; i < condArr.length(); i++) {
                    ScenarioCondition c = ScenarioCondition.fromJson(condArr.optJSONObject(i));
                    if (c != null) r.conditions.add(c);
                }
            }
            JSONArray actArr = obj.optJSONArray("actions");
            if (actArr != null) {
                for (int i = 0; i < actArr.length(); i++) {
                    ScenarioAction a = ScenarioAction.fromJson(actArr.optJSONObject(i));
                    if (a != null) r.actions.add(a);
                }
            }
            return r;
        }
    }
}
