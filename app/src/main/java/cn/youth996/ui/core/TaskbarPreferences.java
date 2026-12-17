package cn.youth996.ui.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Конфигурация нижней панели (единая для рабочего стола и глобального оверлея):
 *   - какие кнопки включены и в какой группе находятся
 *   - порядок групп и порядок кнопок внутри панели
 *   - единый размер иконок, разделители групп, распределение по ширине
 */
public final class TaskbarPreferences {

    private static final String PREFS_NAME = "taskbar_layout_prefs";

    private static final String KEY_GROUP_ORDER = "tb_group_order";
    private static final String KEY_ITEMS_SPEC = "tb_items_spec";
    private static final String KEY_SHOW_DIVIDERS = "tb_show_dividers";
    private static final String KEY_SPREAD_GROUPS = "tb_spread_groups";
    private static final String KEY_ICON_SIZE_DP = "tb_icon_size_dp";

    public static final String GROUP_NAV = "nav";
    public static final String GROUP_CLIMATE = "climate";
    public static final String GROUP_SEATS = "seats";
    public static final String GROUP_VEHICLE = "vehicle";
    public static final String GROUP_APPS = "apps";

    public static final int MIN_ICON_SIZE_DP = 20;
    public static final int DEFAULT_ICON_SIZE_DP = 26;
    public static final int MAX_ICON_SIZE_DP = 32;

    // Идентификаторы всех поддерживаемых элементов нижней панели
    public static final String ITEM_BACK = "back";
    public static final String ITEM_HOME = "home";
    public static final String ITEM_RECENTS = "recents";

    public static final String ITEM_AC_POWER = "ac_power";
    public static final String ITEM_AC_TEMP = "ac_temp";
    public static final String ITEM_AC_WIND = "ac_wind";
    public static final String ITEM_AC_RECIRCULATION = "ac_recirculation";
    public static final String ITEM_DEFROST_FRONT = "defrost_front";
    public static final String ITEM_DEFROST_REAR = "defrost_rear";
    public static final String ITEM_AC_COMPRESSOR = "ac_compressor";
    public static final String ITEM_AC_AUTO = "ac_auto";
    public static final String ITEM_AC_VENTILATION = "ac_ventilation";
    public static final String ITEM_AC_AIR_CLEAN = "ac_air_clean";
    public static final String ITEM_AC_SEPARATE = "ac_separate";
    public static final String ITEM_CLIMATE_POPUP = "climate_popup";

    public static final String ITEM_SEAT_HEATING_POPUP = "seat_heating";
    public static final String ITEM_SEAT_HEAT_DRIVER = "seat_heat_driver";
    public static final String ITEM_SEAT_HEAT_PASSENGER = "seat_heat_passenger";
    public static final String ITEM_SEAT_VENT_DRIVER = "seat_vent_driver";
    public static final String ITEM_SEAT_VENT_PASSENGER = "seat_vent_passenger";
    public static final String ITEM_STEERING_HEAT = "steering_heat";

    public static final String ITEM_DRL_TOGGLE = "drl_toggle";
    public static final String ITEM_DOOR_LOCK = "door_lock";
    public static final String ITEM_TRUNK = "trunk_toggle";
    public static final String ITEM_FRONT_TRUNK = "front_trunk";
    public static final String ITEM_SUNROOF = "sunroof_toggle";
    public static final String ITEM_SUNSHADE = "sunshade_toggle";
    public static final String ITEM_INSIDE_LIGHT = "inside_light";
    public static final String ITEM_BATTERY_HEAT = "battery_heat";

    public static final String ITEM_FLOATING_MAP = "floating_map";
    public static final String ITEM_CAST = "cast";
    public static final String ITEM_MUSIC = "music";
    public static final String ITEM_TECH_PANEL = "tech_panel";
    public static final String ITEM_VOICE = "voice";
    public static final String ITEM_SETTINGS = "settings";
    public static final String ITEM_APPS = "apps";

    public static final class GroupDef {
        public final String id;
        public final String title;

        GroupDef(String id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    public static final class ItemDef {
        public final String id;
        public final String title;
        public final String subtitle;
        public final String defaultGroupId;
        public final boolean defaultEnabled;
        public final boolean composite;

        ItemDef(String id, String title, String subtitle,
                String defaultGroupId, boolean defaultEnabled, boolean composite) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.defaultGroupId = defaultGroupId;
            this.defaultEnabled = defaultEnabled;
            this.composite = composite;
        }
    }

    public static final class ItemConfig {
        public final String id;
        public String groupId;
        public boolean enabled;

        public ItemConfig(String id, String groupId, boolean enabled) {
            this.id = id;
            this.groupId = groupId;
            this.enabled = enabled;
        }

        public ItemConfig copy() {
            return new ItemConfig(id, groupId, enabled);
        }
    }

    private static final List<GroupDef> GROUPS = Collections.unmodifiableList(Arrays.asList(
            new GroupDef(GROUP_NAV, "Навигация"),
            new GroupDef(GROUP_CLIMATE, "Климат"),
            new GroupDef(GROUP_SEATS, "Сиденья и руль"),
            new GroupDef(GROUP_VEHICLE, "Авто и свет"),
            new GroupDef(GROUP_APPS, "Окна и система")
    ));
    private static final Map<String, GroupDef> GROUP_MAP = new LinkedHashMap<>();

    private static final List<ItemDef> ITEMS = new ArrayList<>();
    private static final Map<String, ItemDef> ITEM_MAP = new LinkedHashMap<>();

    static {
        for (GroupDef g : GROUPS) {
            GROUP_MAP.put(g.id, g);
        }

        reg(ITEM_BACK, "Назад", "Кнопка возврата", GROUP_NAV, true, false);
        reg(ITEM_HOME, "Домой", "Переход на рабочий стол", GROUP_NAV, true, false);
        reg(ITEM_RECENTS, "Недавние приложения", "Диспетчер задач", GROUP_NAV, true, false);

        reg(ITEM_AC_POWER, "Климат: Вкл/Выкл", "Питание климатической системы", GROUP_CLIMATE, true, false);
        reg(ITEM_AC_TEMP, "Температура (− t° +)", "Степперы и окно климата по нажатию на число", GROUP_CLIMATE, true, true);
        reg(ITEM_AC_WIND, "Скорость и направление обдува", "Регулировка вентилятора и заслонок", GROUP_CLIMATE, true, true);
        reg(ITEM_AC_RECIRCULATION, "Рециркуляция воздуха", "Переключение забора воздуха (салон / улица)", GROUP_CLIMATE, true, false);
        reg(ITEM_DEFROST_FRONT, "Обдув лобового стекла", "Интенсивный обдув переднего стекла", GROUP_CLIMATE, true, false);
        reg(ITEM_DEFROST_REAR, "Обогрев заднего стекла", "Подогрев заднего стекла и зеркал", GROUP_CLIMATE, true, false);
        reg(ITEM_AC_COMPRESSOR, "Кондиционер (A/C)", "Включение/выключение компрессора A/C", GROUP_CLIMATE, false, false);
        reg(ITEM_AC_AUTO, "Авто-режим климата", "Автоматическое управление климатом (AUTO)", GROUP_CLIMATE, false, false);
        reg(ITEM_AC_VENTILATION, "Вентиляция салона", "Режим вентиляции без компрессора", GROUP_CLIMATE, false, false);
        reg(ITEM_AC_AIR_CLEAN, "Очистка воздуха PM2.5", "Быстрая очистка воздуха в салоне", GROUP_CLIMATE, false, false);
        reg(ITEM_AC_SEPARATE, "Раздельный климат (Dual)", "Синхронизация/разделение зон водителя и пассажира", GROUP_CLIMATE, false, false);
        reg(ITEM_CLIMATE_POPUP, "Окно климата (кнопка)", "Отдельная кнопка быстрого окна климата", GROUP_CLIMATE, false, false);

        reg(ITEM_SEAT_HEATING_POPUP, "Окно обогрева сидений", "Всплывающее окно обогрева обоих сидений", GROUP_SEATS, true, false);
        reg(ITEM_SEAT_HEAT_DRIVER, "Обогрев сиденья водителя", "Циклически: Выкл → 1 ст. → 2 ст.", GROUP_SEATS, false, false);
        reg(ITEM_SEAT_HEAT_PASSENGER, "Обогрев сиденья пассажира", "Циклически: Выкл → 1 ст. → 2 ст.", GROUP_SEATS, false, false);
        reg(ITEM_SEAT_VENT_DRIVER, "Вентиляция водителя", "Циклически: Выкл → 1 ст. → 2 ст.", GROUP_SEATS, false, false);
        reg(ITEM_SEAT_VENT_PASSENGER, "Вентиляция пассажира", "Циклически: Выкл → 1 ст. → 2 ст.", GROUP_SEATS, false, false);
        reg(ITEM_STEERING_HEAT, "Обогрев руля", "Включение/выключение подогрева руля", GROUP_SEATS, false, false);

        reg(ITEM_DRL_TOGGLE, "ДХО (вкл/выкл)", "Управление дневными ходовыми огнями", GROUP_VEHICLE, true, false);
        reg(ITEM_DOOR_LOCK, "Центральный замок", "Блокировка/разблокировка дверей", GROUP_VEHICLE, false, false);
        reg(ITEM_TRUNK, "Багажник", "Открытие/закрытие крышки багажника", GROUP_VEHICLE, false, false);
        reg(ITEM_FRONT_TRUNK, "Передний багажник", "Открытие переднего отсека / капота", GROUP_VEHICLE, false, false);
        reg(ITEM_SUNROOF, "Люк крыши", "Открытие/закрытие панорамного люка", GROUP_VEHICLE, false, false);
        reg(ITEM_SUNSHADE, "Шторка крыши", "Открытие/закрытие солнцезащитной шторки", GROUP_VEHICLE, false, false);
        reg(ITEM_INSIDE_LIGHT, "Свет в салоне", "Включение/выключение салонного освещения", GROUP_VEHICLE, false, false);
        reg(ITEM_BATTERY_HEAT, "Обогрев батареи (ВВБ)", "Ручной подогрев ВВБ (если разрешено BMS)", GROUP_VEHICLE, false, false);

        reg(ITEM_FLOATING_MAP, "Навигатор", "Плавающее / встроенное окно карты", GROUP_APPS, true, false);
        reg(ITEM_CAST, "Трансляция", "Окно трансляции экрана телефона", GROUP_APPS, true, false);
        reg(ITEM_MUSIC, "Музыка", "Карточка / приложение музыки", GROUP_APPS, true, false);
        reg(ITEM_TECH_PANEL, "Техпанель BYD", "Окно телеметрии автомобиля", GROUP_APPS, true, false);
        reg(ITEM_VOICE, "Голосовой помощник", "Вызов штатного голосового ассистента", GROUP_APPS, false, false);
        reg(ITEM_SETTINGS, "Настройки", "Открытие параметров лаунчера", GROUP_APPS, true, false);
        reg(ITEM_APPS, "Приложения", "Меню всех установленных приложений", GROUP_APPS, true, false);
    }

    private static void reg(String id, String title, String subtitle,
                            String defaultGroupId, boolean defaultEnabled, boolean composite) {
        ItemDef def = new ItemDef(id, title, subtitle, defaultGroupId, defaultEnabled, composite);
        ITEMS.add(def);
        ITEM_MAP.put(id, def);
    }

    private TaskbarPreferences() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static List<GroupDef> getAllGroups() {
        return GROUPS;
    }

    public static GroupDef findGroup(String groupId) {
        return groupId == null ? null : GROUP_MAP.get(groupId);
    }

    public static List<ItemDef> getAllItemDefs() {
        return Collections.unmodifiableList(ITEMS);
    }

    public static ItemDef findItemDef(String itemId) {
        return itemId == null ? null : ITEM_MAP.get(itemId);
    }

    public static boolean isShowDividers(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_DIVIDERS, true);
    }

    public static void setShowDividers(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_DIVIDERS, v).apply();
    }

    public static boolean isSpreadGroups(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SPREAD_GROUPS, true);
    }

    public static void setSpreadGroups(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SPREAD_GROUPS, v).apply();
    }

    public static int getIconSizeDp(Context ctx) {
        int val = prefs(ctx).getInt(KEY_ICON_SIZE_DP, DEFAULT_ICON_SIZE_DP);
        return Math.max(MIN_ICON_SIZE_DP, Math.min(MAX_ICON_SIZE_DP, val));
    }

    public static void setIconSizeDp(Context ctx, int dp) {
        int clamped = Math.max(MIN_ICON_SIZE_DP, Math.min(MAX_ICON_SIZE_DP, dp));
        prefs(ctx).edit().putInt(KEY_ICON_SIZE_DP, clamped).apply();
    }

    public static List<String> getGroupOrder(Context ctx) {
        String raw = prefs(ctx).getString(KEY_GROUP_ORDER, "");
        List<String> result = new ArrayList<>();
        if (raw != null && !raw.trim().isEmpty()) {
            for (String p : raw.split(",")) {
                String id = p.trim();
                if (GROUP_MAP.containsKey(id) && !result.contains(id)) {
                    result.add(id);
                }
            }
        }
        for (GroupDef g : GROUPS) {
            if (!result.contains(g.id)) {
                result.add(g.id);
            }
        }
        return result;
    }

    public static void setGroupOrder(Context ctx, List<String> groupIds) {
        List<String> clean = new ArrayList<>();
        if (groupIds != null) {
            for (String id : groupIds) {
                if (id != null && GROUP_MAP.containsKey(id) && !clean.contains(id)) {
                    clean.add(id);
                }
            }
        }
        for (GroupDef g : GROUPS) {
            if (!clean.contains(g.id)) {
                clean.add(g.id);
            }
        }
        prefs(ctx).edit().putString(KEY_GROUP_ORDER, TextUtils.join(",", clean)).apply();
    }

    public static List<ItemConfig> getItems(Context ctx) {
        String raw = prefs(ctx).getString(KEY_ITEMS_SPEC, "");
        List<ItemConfig> list = new ArrayList<>();
        Map<String, ItemConfig> seen = new LinkedHashMap<>();

        if (raw != null && !raw.trim().isEmpty()) {
            for (String entry : raw.split(";")) {
                String trimmed = entry.trim();
                if (trimmed.isEmpty()) continue;
                String[] parts = trimmed.split(":");
                if (parts.length < 1) continue;
                String id = parts[0].trim();
                ItemDef def = ITEM_MAP.get(id);
                if (def == null || seen.containsKey(id)) continue;
                String grp = parts.length >= 2 && GROUP_MAP.containsKey(parts[1].trim())
                        ? parts[1].trim() : def.defaultGroupId;
                boolean en = parts.length >= 3 ? "1".equals(parts[2].trim()) : def.defaultEnabled;
                ItemConfig cfg = new ItemConfig(id, grp, en);
                seen.put(id, cfg);
                list.add(cfg);
            }
        }

        // Добавляем недостающие (например, новые кнопки при обновлении приложения)
        for (ItemDef def : ITEMS) {
            if (!seen.containsKey(def.id)) {
                ItemConfig cfg = new ItemConfig(def.id, def.defaultGroupId, def.defaultEnabled);
                seen.put(def.id, cfg);
                list.add(cfg);
            }
        }
        return list;
    }

    public static void setItems(Context ctx, List<ItemConfig> configs) {
        if (configs == null) return;
        Map<String, ItemConfig> seen = new LinkedHashMap<>();
        List<String> encoded = new ArrayList<>();
        for (ItemConfig cfg : configs) {
            if (cfg == null || !ITEM_MAP.containsKey(cfg.id) || seen.containsKey(cfg.id)) {
                continue;
            }
            String grp = GROUP_MAP.containsKey(cfg.groupId)
                    ? cfg.groupId : ITEM_MAP.get(cfg.id).defaultGroupId;
            seen.put(cfg.id, cfg);
            encoded.add(cfg.id + ":" + grp + ":" + (cfg.enabled ? "1" : "0"));
        }
        for (ItemDef def : ITEMS) {
            if (!seen.containsKey(def.id)) {
                encoded.add(def.id + ":" + def.defaultGroupId + ":" + (def.defaultEnabled ? "1" : "0"));
            }
        }
        prefs(ctx).edit().putString(KEY_ITEMS_SPEC, TextUtils.join(";", encoded)).apply();
    }

    public static void applyPreset(Context ctx, boolean extendedVehiclePreset) {
        List<ItemConfig> configs = new ArrayList<>();
        for (ItemDef def : ITEMS) {
            boolean enabled = def.defaultEnabled;
            if (extendedVehiclePreset) {
                if (ITEM_AC_COMPRESSOR.equals(def.id)
                        || ITEM_AC_AUTO.equals(def.id)
                        || ITEM_SEAT_HEAT_DRIVER.equals(def.id)
                        || ITEM_SEAT_HEAT_PASSENGER.equals(def.id)
                        || ITEM_STEERING_HEAT.equals(def.id)
                        || ITEM_DOOR_LOCK.equals(def.id)
                        || ITEM_TRUNK.equals(def.id)) {
                    enabled = true;
                }
            }
            configs.add(new ItemConfig(def.id, def.defaultGroupId, enabled));
        }
        List<String> groups = new ArrayList<>();
        for (GroupDef g : GROUPS) {
            groups.add(g.id);
        }
        setGroupOrder(ctx, groups);
        setItems(ctx, configs);
        setShowDividers(ctx, true);
        setSpreadGroups(ctx, true);
        setIconSizeDp(ctx, DEFAULT_ICON_SIZE_DP);
    }

    public static void resetDefaults(Context ctx) {
        prefs(ctx).edit().clear().apply();
    }

    public static String getSummaryText(Context ctx) {
        List<ItemConfig> items = getItems(ctx);
        int enabledCount = 0;
        for (ItemConfig c : items) {
            if (c.enabled) enabledCount++;
        }
        return "Активно кнопок: " + enabledCount + " · Размер иконок: " + getIconSizeDp(ctx) + " dp";
    }
}
