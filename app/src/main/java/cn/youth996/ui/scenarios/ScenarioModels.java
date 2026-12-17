package cn.youth996.ui.scenarios;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Модели данных автоматических сценариев «Если (условие) → То (действие)».
 */
public final class ScenarioModels {

    private ScenarioModels() {
    }

    public static String formatMinutes(int totalMinutes) {
        int wrapped = ((totalMinutes % 1440) + 1440) % 1440;
        return String.format(Locale.US, "%02d:%02d", wrapped / 60, wrapped % 60);
    }

    public static String formatDurationMinutes(int mins) {
        if (mins < 60) {
            return mins + " мин";
        }
        int h = mins / 60;
        int m = mins % 60;
        return m == 0 ? (h + " ч") : String.format(Locale.US, "%d ч %02d мин", h, m);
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
        TEXT_MESSAGE,
        TIME_RANGE,
        TIME_OF_DAY
    }

    public enum ActionCategory {
        CLIMATE("Климат, воздух и расписание"),
        SEATS("Сиденья и руль"),
        ENERGY("Батарея, привод и зарядка"),
        BODY("Кузов, окна, зеркала и свет"),
        SYSTEM("Лаунчер и мультимедиа");

        public final String title;

        ActionCategory(String title) {
            this.title = title;
        }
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
        TIME_RANGE("Интервал времени (ч:мин)", ValueInputKind.TIME_RANGE, 0, 1439, 480, "", null, null),
        TIME_PERIOD("Время суток (период)", ValueInputKind.OPTIONS, 0, 3, 0, "",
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

        public String formatValue(int val, int endVal) {
            if (inputKind == ValueInputKind.TIME_RANGE) {
                int end = endVal >= 0 ? endVal : 1200;
                return formatMinutes(val) + " – " + formatMinutes(end);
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

    public enum ActionType {
        // ---- Климат, воздух и расписание MCU ----
        AC_POWER(ActionCategory.CLIMATE, "Климат-контроль", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_TEMP(ActionCategory.CLIMATE, "Температура водителя", ValueInputKind.NUMBER_RANGE, 17, 33, 22, "°C", null, null),
        AC_DEPUTY_TEMP(ActionCategory.CLIMATE, "Температура пассажира", ValueInputKind.NUMBER_RANGE, 17, 33, 22, "°C", null, null),
        AC_WIND(ActionCategory.CLIMATE, "Скорость обдува", ValueInputKind.NUMBER_RANGE, 0, 7, 3, "ур.", null, null),
        AC_WIND_MODE(ActionCategory.CLIMATE, "Направление обдува", ValueInputKind.OPTIONS, 1, 5, 1, "",
                new String[]{"В лицо", "Лицо и ноги", "В ноги", "Ноги и лобовое", "Лобовое стекло"},
                new int[]{1, 2, 3, 4, 5}),
        AC_RECIRC(ActionCategory.CLIMATE, "Рециркуляция воздуха", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"С улицы", "Салон"}, new int[]{0, 1}),
        AC_COMPRESSOR(ActionCategory.CLIMATE, "Кондиционер (A/C)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_AUTO(ActionCategory.CLIMATE, "Авторежим климата (AUTO)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Ручной режим", "Авторежим"}, new int[]{0, 1}),
        AC_AUTO_AIR_MODE(ActionCategory.CLIMATE, "Мощность автоклимата", ValueInputKind.OPTIONS, 1, 2, 2, "",
                new String[]{"Экономичный (Эко)", "Комфортный"}, new int[]{1, 2}),
        AC_SEPARATE(ActionCategory.CLIMATE, "Раздельный климат (Dual)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Синхронно (1 зона)", "Раздельно (2 зоны)"}, new int[]{0, 1}),
        AC_VENTILATION_ONLY(ActionCategory.CLIMATE, "Вентиляция без A/C", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_AIR_CLEAN(ActionCategory.CLIMATE, "Быстрая очистка воздуха (PM2.5)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_MAX_COOLING(ActionCategory.CLIMATE, "Макс. охлаждение (MAX A/C)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_WARM_STATE(ActionCategory.CLIMATE, "Макс. обогрев салона", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        DEFROST_FRONT(ActionCategory.CLIMATE, "Обдув лобового стекла", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        DEFROST_REAR(ActionCategory.CLIMATE, "Обогрев заднего стекла и зеркал", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AC_APPOINTMENT(ActionCategory.CLIMATE, "Отложенный старт климата (MCU при выкл. ГУ)", ValueInputKind.TIME_OF_DAY,
                -1, 3000, 465, "", null, null),

        // ---- Сиденья и руль ----
        SEAT_HEAT_DRIVER(ActionCategory.SEATS, "Подогрев сиденья водителя", ValueInputKind.OPTIONS, 0, 2, 2, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_HEAT_PASSENGER(ActionCategory.SEATS, "Подогрев сиденья пассажира", ValueInputKind.OPTIONS, 0, 2, 2, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_VENT_DRIVER(ActionCategory.SEATS, "Вентиляция сиденья водителя", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_VENT_PASSENGER(ActionCategory.SEATS, "Вентиляция сиденья пассажира", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_HEAT_RL(ActionCategory.SEATS, "Подогрев заднего левого сиденья", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_HEAT_RR(ActionCategory.SEATS, "Подогрев заднего правого сиденья", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_VENT_RL(ActionCategory.SEATS, "Вентиляция заднего левого сиденья", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        SEAT_VENT_RR(ActionCategory.SEATS, "Вентиляция заднего правого сиденья", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Выключить", "1 стадия", "2 стадия"}, new int[]{0, 1, 2}),
        STEERING_HEAT(ActionCategory.SEATS, "Подогрев руля", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),

        // ---- Батарея, привод и зарядка ----
        BATTERY_HEAT(ActionCategory.ENERGY, "Обогрев батареи ВВБ (BMS)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить (если разрешено BMS)"}, new int[]{0, 1}),
        CHARGE_TEMP_CTL(ActionCategory.ENERGY, "Термоконтроль при зарядке", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        DRIVE_MODE(ActionCategory.ENERGY, "Режим движения (Drive Mode)", ValueInputKind.OPTIONS, 1, 4, 3, "",
                new String[]{"ECO", "SPORT", "NORMAL", "SNOW"}, new int[]{1, 2, 3, 4}),
        REGEN_LEVEL(ActionCategory.ENERGY, "Режим рекуперации", ValueInputKind.OPTIONS, 1, 2, 2, "",
                new String[]{"Стандартная", "Высокая"}, new int[]{1, 2}),
        WIRELESS_CHARGER(ActionCategory.ENERGY, "Беспроводная зарядка телефона", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),

        // ---- Кузов, окна, зеркала и свет ----
        DOOR_LOCK(ActionCategory.BODY, "Центральный замок", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Разблокировать двери", "Заблокировать двери"}, new int[]{0, 1}),
        CHILD_LOCK_REAR(ActionCategory.BODY, "Детский замок (задние двери)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        REAR_WINDOW_LOCK(ActionCategory.BODY, "Блокировка задних стёкол", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Разблокировать", "Заблокировать"}, new int[]{0, 1}),
        WINDOW_ALL_POS(ActionCategory.BODY, "Все стёкла (окна)", ValueInputKind.OPTIONS, 0, 100, 0, "",
                new String[]{"Закрыть все (0%)", "Проветривание (15%)", "Открыть все (100%)"},
                new int[]{0, 15, 100}),
        WINDOW_CLOSE_ON_LOCK(ActionCategory.BODY, "Автодожим окон при закрытии", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        MIRRORS_FOLD(ActionCategory.BODY, "Боковые зеркала", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Разложить", "Сложить"}, new int[]{0, 1}),
        MIRRORS_AUTO_FOLD(ActionCategory.BODY, "Автоскладывание зеркал", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        DRL_AUTO(ActionCategory.BODY, "Ходовые огни (ДХО)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        FOG_LIGHT_FRONT(ActionCategory.BODY, "Передние противотуманки", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        FOG_LIGHT_REAR(ActionCategory.BODY, "Задние противотуманки", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        LIGHT_ADB(ActionCategory.BODY, "Адаптивный дальний свет (ADB)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        INSIDE_LIGHT(ActionCategory.BODY, "Свет в салоне", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),
        AMBIENT_BRIGHTNESS(ActionCategory.BODY, "Яркость фоновой подсветки", ValueInputKind.NUMBER_RANGE, 0, 100, 60, "%", null, null),
        SUNROOF(ActionCategory.BODY, "Панорамный люк", ValueInputKind.OPTIONS, 0, 1, 0, "",
                new String[]{"Закрыть", "Открыть"}, new int[]{0, 1}),
        SUNSHADE(ActionCategory.BODY, "Шторка крыши", ValueInputKind.OPTIONS, 0, 1, 0, "",
                new String[]{"Закрыть", "Открыть"}, new int[]{0, 1}),
        TRUNK(ActionCategory.BODY, "Багажник", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Закрыть", "Открыть"}, new int[]{0, 1}),
        FRONT_TRUNK(ActionCategory.BODY, "Передний багажник (капот)", ValueInputKind.OPTIONS, 1, 1, 1, "",
                new String[]{"Открыть"}, new int[]{1}),
        SENTRY_MODE(ActionCategory.BODY, "Режим стража (Sentry)", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Выключить", "Включить"}, new int[]{0, 1}),

        // ---- Лаунчер и мультимедиа ----
        THEME_MODE(ActionCategory.SYSTEM, "Тема интерфейса", ValueInputKind.OPTIONS, 0, 2, 1, "",
                new String[]{"Дневная (светлая)", "Ночная (тёмная)", "Авто (по системе)"}, new int[]{0, 1, 2}),
        LAUNCH_APP(ActionCategory.SYSTEM, "Запустить приложение", ValueInputKind.APP_PACKAGE, 0, 0, 0, "", null, null),
        FLOATING_MAP(ActionCategory.SYSTEM, "Плавающий навигатор", ValueInputKind.OPTIONS, 0, 1, 1, "",
                new String[]{"Скрыть", "Показать"}, new int[]{0, 1}),
        MEDIA_COMMAND(ActionCategory.SYSTEM, "Управление музыкой", ValueInputKind.OPTIONS, 0, 4, 2, "",
                new String[]{"Пауза / Пуск", "Пауза", "Воспроизвести", "След. трек", "Пред. трек"},
                new int[]{0, 1, 2, 3, 4}),
        SHOW_TOAST(ActionCategory.SYSTEM, "Показать уведомление", ValueInputKind.TEXT_MESSAGE, 0, 0, 0, "", null, null);

        public final ActionCategory category;
        public final String title;
        public final ValueInputKind inputKind;
        public final int min;
        public final int max;
        public final int defaultValue;
        public final String unit;
        public final String[] optionLabels;
        public final int[] optionValues;

        ActionType(ActionCategory category, String title, ValueInputKind inputKind, int min, int max, int defaultValue,
                   String unit, String[] optionLabels, int[] optionValues) {
            this.category = category;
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
            if (inputKind == ValueInputKind.TIME_OF_DAY) {
                if (val < 0) {
                    return "Отменить расписание MCU";
                }
                if (val >= 2000) {
                    return "Через " + formatDurationMinutes(val - 2000);
                }
                return "К " + formatMinutes(val) + " (ближ. время)";
            }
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
        public int endIntValue;

        public ScenarioCondition(ConditionType type, int intValue) {
            this(type, intValue, type == ConditionType.TIME_RANGE ? 1200 : -1);
        }

        public ScenarioCondition(ConditionType type, int intValue, int endIntValue) {
            this.type = type;
            this.intValue = intValue;
            this.endIntValue = endIntValue;
        }

        public ScenarioCondition copy() {
            return new ScenarioCondition(type, intValue, endIntValue);
        }

        public String describe() {
            if (type == null) return "";
            if (type.inputKind == ValueInputKind.OPTIONS || type.inputKind == ValueInputKind.TIME_RANGE) {
                return type.title + ": " + type.formatValue(intValue, endIntValue);
            }
            return type.title + " " + type.formatValue(intValue, endIntValue);
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("type", type != null ? type.name() : "");
                obj.put("intValue", intValue);
                if (endIntValue >= 0) {
                    obj.put("endIntValue", endIntValue);
                }
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static ScenarioCondition fromJson(JSONObject obj) {
            if (obj == null) return null;
            ConditionType type = ConditionType.fromName(obj.optString("type", ""));
            if (type == null) return null;
            int val = obj.optInt("intValue", type.defaultValue);
            int defEnd = (type == ConditionType.TIME_RANGE) ? 1200 : -1;
            int endVal = obj.optInt("endIntValue", defEnd);
            return new ScenarioCondition(type, val, endVal);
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
