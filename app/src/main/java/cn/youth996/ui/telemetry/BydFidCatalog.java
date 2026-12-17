package cn.youth996.ui.telemetry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Полный каталог CAN FID автомобилей BYD (основан на BYDMate FidMap + проверенных FID DiLink).
 * Содержит:
 *   1. Все поддерживаемые параметры телеметрии (для начального пакетного опроса, фонового опроса и PUSH-подписки <= 59 FID).
 *   2. Каталог команд записи (BydWriteKey) с динамическим разрешением по символам BYDAutoFeatureIds.
 *   3. Резолвер символов прошивки (BydFidCatalog.resolveFromDump), адаптирующий FID к конкретной модели BYD.
 */
public final class BydFidCatalog {

    public static final int MAX_PUSH_SUBSCRIPTIONS = 59;

    public enum WriteKey {
        AC_POWER("Ac.AC_POWER_STATE_SET", 1000, 501219364),
        AC_TEMP_MAIN("Ac.AC_TEMP_MAIN_SET", 1000, 501219368),
        AC_TEMP_DEPUTY("Ac.AC_TEMP_DEPUTY_SET", 1000, 501219376),
        AC_WIND_LEVEL("Ac.AC_WIND_LEVEL_SET", 1000, 501219340),
        AC_WIND_MODE("Ac.AC_WIND_MODE_SET", 1000, 501219336),
        AC_CYCLE_MODE("Ac.AC_CYCLE_MODE_SET", 1000, 501219355),
        AC_COMPRESSOR("Ac.AC_COMPRESSOR_MODE_SET", 1000, 501219344),
        AC_DEFROST_FRONT("Ac.AC_DEFROST_FRONT_STATE_SET", 1000, 501219362),
        AC_DEFROST_REAR("Ac.AC_DEFROST_REAR_STATE_SET", 1000, 501219357),
        AC_VENTILATION_ONLY("Ac.AC_VENTILATION_STATE_SET", 1000, 501219394),
        AC_AIR_CLEAN("Ac.AC_QUICK_CLEAN_AIR_SET", 1000, 1330642960),
        AC_SEPARATE("Ac.AC_TEMPCTRL_SEPARATE_STATE_SET", 1000, 501219346),
        AC_MAX_COOLING("Ac.AC_MAX_COOLING_STATE_SET", 1000, 1337983004),
        AC_WARM_STATE("Ac.AC_WARM_STATE_SET", 1000, 1337983018),
        AC_AUTO_AIR_MODE("Setting.SET_AC_AUTO_AIR_SET", 1023, 1311768588),
        DRL_AUTO("Light.LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE_SET", 1001, 1125122118),
        FOG_LIGHT_FRONT("Light.LIGHT_FRONT_FOG_LIGHT_SET", 1004, 871366675),
        FOG_LIGHT_REAR("Light.LIGHT_REAR_FOG_LIGHT_SET", 1004, 871366667),
        LIGHT_ADB("Light.LIGHT_ADB_STATE_SET", 1004, 1125122110),
        SEAT_HEAT_DRIVER_STATE("Setting.SET_DRIVER_SEAT_HEATING_STATE_SET", 1023, 1125122068),
        SEAT_VENT_DRIVER_STATE("Setting.SET_DRIVER_SEAT_VENTILATING_STATE_SET", 1023, 1125122064),
        SEAT_HEAT_PASSENGER_STATE("Setting.SET_PASSENGER_SEAT_HEATING_STATE_SET", 1023, 1125122076),
        SEAT_VENT_PASSENGER_STATE("Setting.SET_PASSENGER_SEAT_VENTILATING_STATE_SET", 1023, 1125122072),
        SEAT_HEAT_RL_STATE("Setting.SET_REAR_LEFT_SEAT_HEATING_STATE_SET", 1023, 1125122091),
        SEAT_HEAT_RR_STATE("Setting.SET_REAR_RIGHT_SEAT_HEATING_STATE_SET", 1023, 1125122099),
        SEAT_VENT_RL_STATE("Setting.SET_REAR_LEFT_SEAT_VENTILATING_STATE_SET", 1023, 1125122088),
        SEAT_VENT_RR_STATE("Setting.SET_REAR_RIGHT_SEAT_VENTILATING_STATE_SET", 1023, 1125122096),
        SEAT_HEAT_DRIVER_LEVEL("Ac.AC_MAIN_DRIVE_SEAT_HEATING_LEVEL_SET", 1000, 1276252180),
        SEAT_VENT_DRIVER_LEVEL("Ac.AC_MAIN_DRIVE_SEAT_VENTILATING_LEVEL_SET", 1000, 1276252176),
        STEERING_WHEEL_HEAT("Setting.SET_STEERING_WHEEL_HEAT_STATE_SET", 1023, 944767029),
        TRUNK("Setting.SET_VOICE_CTRL_BACK_DOOR_SET", 1023, 1125122080),
        FRONT_TRUNK("Setting.SETTING_ELECTRIC_FORECABIN_SWITCH_SET", 1023, 1276182560),
        SUNROOF("Bodywork.BODYWORK_MOON_ROOF_CTL_SET", 1001, 1125122056),
        SUNSHADE("Bodywork.BODYWORK_SUNSHADE_PANEL_CTL_SET", 1001, 1125122060),
        FOUR_DOORS_LOCK("Bodywork.BODYWORK_FOUR_DOOR_SET", 1001, 1276141590),
        CHILD_LOCK_LEFT("Door.DOOR_LOCK_COMMAND_AREA_CHILDLOCK_LEFT_SET", 1041, 1276141584),
        CHILD_LOCK_RIGHT("Door.DOOR_LOCK_COMMAND_AREA_CHILDLOCK_RIGHT_SET", 1041, 1276141586),
        REAR_WINDOW_LOCK("Door.DOOR_LOCK_REAR_WINDOW_LOCK_STATE_SET", 1041, 1276141588),
        WINDOW_CTRL_ALL("Setting.SET_CAR_CTRL_WINDOW_SET", 1023, 1311768604),
        WINDOW_LF_POS("Bodywork.BODYWORK_LF_WINDOW_TARGET_POSITION_SET", 1001, 1276219408),
        WINDOW_RF_POS("Bodywork.BODYWORK_RF_WINDOW_TARGET_POSITION_SET", 1001, 1276219424),
        WINDOW_LR_POS("Bodywork.BODYWORK_LR_WINDOW_TARGET_POSITION_SET", 1001, 1276219416),
        WINDOW_RR_POS("Bodywork.BODYWORK_RR_WINDOW_TARGET_POSITION_SET", 1001, 1276219432),
        WINDOW_CLOSE_RAIN("Bodywork.BODYWORK_CLOSE_WINDOW_FOR_RAIN_SET", 1001, 1125122102),
        WINDOW_CLOSE_ON_LOCK("Setting.SET_CAR_LOCK_CLOSEWINDOW_SET", 1023, 1311768646),
        MIRRORS_FOLD("Setting.SET_CAR_EX_MIRROW_FOLD_SET", 1023, 2069),
        MIRRORS_AUTO_FOLD("Setting.SET_CAR_EXT_REARVIEW_MIRROR_AUTO_FOLD_SET", 1023, 2067),
        TURN_SIGNAL("Light.LIGHT_TURN_SIGNAL_LIGHT_SET", 1004, 871366669),
        AMBIENT_BRIGHTNESS("Setting.SET_INTERIOR_ATMOSPHERE_LAMP_BRIGHTNESS_SET", 1023, 1069547536),
        INSIDE_LIGHT("Setting.SET_INSIDE_LIGHT_STATE_SET", 1023, 1330643002),
        BATTERY_ONE_KEY_HEAT("Charging.CHARGING_PHONE_ONE_KEY_HEAT_SWITCH_SET", 1009, 782237757),
        BATTERY_HEAT_SWITCH("Charging.CHARGING_BATTERRY_HEATING_SWITCH_SET", 1009, 753967158),
        CHARGE_TEMP_CTL("Charging.CHARGING_CHARGE_TEMPERATURE_CTL_STATE_SET", 1009, 1311768644),
        WIRELESS_CHARGER("Charging.CHARGING_CHARGE_WIRELESS_CHARGING_SWITCH_SET", 1009, 1312817218),
        WIRELESS_CHARGER_R("Charging.CHARGING_CHARGE_WIRELESS_CHARGING_R_SWITCH_SET", 1009, 1276182566),
        DRIVE_MODE("Energy.ENERGY_OPERATION_MODE_SET", 1006, 734003229),
        REGEN_LEVEL("Setting.SET_DR_ENERGY_FB_SET", 1023, 1311768613),
        SENTRY_MODE("Special.SPECIAL_SENTRY_MODE_SET", 1049, 782237728),
        APPOINTMENT_YEAR("Charging.CHARGING_CAR_APPOINTMENT_YEAR_SET", 1009, 805306392),
        APPOINTMENT_MONTH("Charging.CHARGING_CAR_APPOINTMENT_MONTH_SET", 1009, 805306400),
        APPOINTMENT_DAY("Charging.CHARGING_CAR_APPOINTMENT_DAY_SET", 1009, 805306408),
        APPOINTMENT_HOUR("Charging.CHARGING_CAR_APPOINTMENT_HOUR_SET", 1009, 805306416),
        APPOINTMENT_MINUTE("Charging.CHARGING_CAR_APPOINTMENT_MINUTE_SET", 1009, 805306424),
        APPOINTMENT_VALID_FLAG("Charging.CHARGING_CAR_APPOINTMENT_VALID_FLAG_SET", 1009, 805306404),
        APPOINTMENT_AC_SWITCH("Charging.CHARGING_CAR_APPOINTMENT_AC_CTRL_SWITCH_SET", 1009, 782237714),
        APPOINTMENT_AC_LEAD_MIN("Charging.CHARGING_CAR_APPOINTMENT_AC_STATR_TIME_SET", 1009, 782237716);

        public final String symbol;
        public final int defaultDevice;
        public final int defaultFid;

        WriteKey(String symbol, int defaultDevice, int defaultFid) {
            this.symbol = symbol;
            this.defaultDevice = defaultDevice;
            this.defaultFid = defaultFid;
        }
    }

    private static final List<BydFidSpec> ALL_SPECS;
    private static final Map<String, BydFidSpec> BY_FIELD;
    private static final Map<String, String> PREFIX_TO_DEVICE_CONST = new HashMap<>();

    static {
        PREFIX_TO_DEVICE_CONST.put("Ac", "AC");
        PREFIX_TO_DEVICE_CONST.put("Adas", "ADAS");
        PREFIX_TO_DEVICE_CONST.put("Bodywork", "BODYWORK");
        PREFIX_TO_DEVICE_CONST.put("Charging", "CHARGING");
        PREFIX_TO_DEVICE_CONST.put("Collision", "COLLISION");
        PREFIX_TO_DEVICE_CONST.put("Cpu", "CPUTEMPRATURE");
        PREFIX_TO_DEVICE_CONST.put("Door", "DOOR_LOCK");
        PREFIX_TO_DEVICE_CONST.put("DoorLock", "DOOR_LOCK");
        PREFIX_TO_DEVICE_CONST.put("Energy", "ENERGY");
        PREFIX_TO_DEVICE_CONST.put("Engine", "ENGINE");
        PREFIX_TO_DEVICE_CONST.put("Func", "FUNCNOTICE");
        PREFIX_TO_DEVICE_CONST.put("Gb", "GB");
        PREFIX_TO_DEVICE_CONST.put("Gearbox", "GEARBOX");
        PREFIX_TO_DEVICE_CONST.put("Instrument", "INSTRUMENT");
        PREFIX_TO_DEVICE_CONST.put("Light", "LIGHT");
        PREFIX_TO_DEVICE_CONST.put("Ota", "OTA");
        PREFIX_TO_DEVICE_CONST.put("Panorama", "PANORAMA");
        PREFIX_TO_DEVICE_CONST.put("Pm2p5", "PM2P5");
        PREFIX_TO_DEVICE_CONST.put("Power", "POWER");
        PREFIX_TO_DEVICE_CONST.put("Radar", "RADAR");
        PREFIX_TO_DEVICE_CONST.put("Rear", "REAR_VIEW_MIRROR");
        PREFIX_TO_DEVICE_CONST.put("Safety", "SAFETY_BELT");
        PREFIX_TO_DEVICE_CONST.put("SafetyBelt", "SAFETY_BELT");
        PREFIX_TO_DEVICE_CONST.put("Security", "SECURITY");
        PREFIX_TO_DEVICE_CONST.put("Sensor", "SENSOR");
        PREFIX_TO_DEVICE_CONST.put("Setting", "SETTING");
        PREFIX_TO_DEVICE_CONST.put("Speed", "SPEED");
        PREFIX_TO_DEVICE_CONST.put("Statistic", "STATISTIC");
        PREFIX_TO_DEVICE_CONST.put("Tyre", "TYRE");
        PREFIX_TO_DEVICE_CONST.put("Wiper", "WIPER");

        List<BydFidSpec> list = new ArrayList<>();

        // --- 1. Высоковольтная батарея (ВВБ / BMS) и энергия ---
        add(list, "soc", 1014, null, 1246777400, 7, BydFidSpec.Decoder.FLOAT_PERCENT,
                1.0, null, "Statistic.STATISTIC_ELEC_PERCENTAGE", true, true, false, true, false);
        add(list, "soh", 1014, null, 1145045032, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Statistic.STATISTIC_BATTERY_HEALTHY_INDEX", false, true, true, false, false);
        add(list, "batteryRemainKwh", 1005, null, 882901008, 7, BydFidSpec.Decoder.FLOAT_KWH,
                1.0, null, "Power.POWER_BATTERY_REMAIN_ELECTRICITY", true, true, false, true, false);
        add(list, "totalElecConsumption", 1014, null, 1032871984, 7, BydFidSpec.Decoder.FLOAT_KWH,
                1.0, null, "Statistic.STATISTIC_TOTAL_ELEC_CONSUMPTION", true, true, false, true, false);
        add(list, "avgConsumptionPhm", 1014, null, 1246761008, 7, BydFidSpec.Decoder.FLOAT_KWH,
                1.0, null, "Statistic.STATISTIC_TOTAL_ELEC_CON_PHM", true, true, true, false, false);
        add(list, "last50KmElecCon", 1014, null, 1032863794, 7, BydFidSpec.Decoder.FLOAT_KWH,
                1.0, null, "Statistic.STATISTIC_LAST_ELEC_CON_PHM", true, true, true, false, false);
        add(list, "instantElecCon", 1014, null, 1146093616, 7, BydFidSpec.Decoder.FLOAT_KWH,
                1.0, null, "Statistic.STATISTIC_INSTANT_EV_CONSUME", true, true, true, false, false);
        add(list, "evRangeKm", 1014, null, 1246765118, 5, BydFidSpec.Decoder.INT_RANGE_KM,
                1.0, null, "Statistic.STATISTIC_ELEC_DRIVING_RANGE", false, true, true, true, false);
        add(list, "maxCellVoltage", 1014, null, 1147142192, 5, BydFidSpec.Decoder.INT_SCALED,
                0.001, null, "Statistic.STATISTIC_HIGHEST_BATTERY_VOLTAGE", true, true, false, true, false);
        add(list, "minCellVoltage", 1014, null, 1147142160, 5, BydFidSpec.Decoder.INT_SCALED,
                0.001, null, "Statistic.STATISTIC_LOWEST_BATTERY_VOLTAGE", true, true, false, true, false);
        add(list, "maxBatTemp", 1014, null, 1148190752, 5, BydFidSpec.Decoder.INT_TEMP_C_OFS40,
                1.0, null, "Statistic.STATISTIC_HIGHEST_BATTERY_TEMP", false, true, true, false, false);
        add(list, "minBatTemp", 1014, null, 1148190736, 5, BydFidSpec.Decoder.INT_TEMP_C_OFS40,
                1.0, null, "Statistic.STATISTIC_LOWEST_BATTERY_TEMP", false, true, true, false, false);
        add(list, "avgBatTempRaw", 1014, null, 1148190776, 5, BydFidSpec.Decoder.INT_TEMP_C_OFS40,
                1.0, null, "Statistic.STATISTIC_AVERAGE_BATTERY_TEMP", false, true, true, false, false);
        add(list, "hvVoltage", 1009, null, 1145045000, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Charging.CHARGING_CHARGE_BATTERY_VOLT", false, true, false, true, false);
        add(list, "hvCurrent", 1009, null, 1145045016, 7, BydFidSpec.Decoder.FLOAT_AMP,
                1.0, null, "Charging.CHARGING_CHARGE_CURRENT", true, true, false, true, false);
        add(list, "insulationKohm", 1039, new int[]{1039, 1014}, 1134559256, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Gb.GB_BMC_INSULATION_VALUE", false, true, true, true, false);
        add(list, "insulationAlt", 1039, new int[]{1039, 1014}, 639631376, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Gb.GB_INSULATION_VALUE", false, false, false, false, false);
        add(list, "bmsMaxChargeKw", 1014, null, 877658136, 5, BydFidSpec.Decoder.INT_SCALED,
                0.1, null, "Statistic.STATISTIC_MAX_CHARGE_POWER_ALLOW", true, true, false, true, false);
        add(list, "maxChargeCurrentAllow", 1014, null, 877658152, 5, BydFidSpec.Decoder.INT_SCALED,
                0.1, null, "Statistic.STATISTIC_MAX_CHARGE_CURRENT_ALLOW", true, true, false, false, false);
        add(list, "bmsMaxDischargeAllowKw", 1014, null, 877658120, 5, BydFidSpec.Decoder.INT_SCALED,
                0.1, null, "Statistic.STATISTIC_MAX_DISCHARGE_POWER_ALLOW", true, true, false, true, false);
        add(list, "bmsMaxDischargeKw", 1014, null, 1145045048, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Statistic.STATISTIC_BATTERY_AVAILABLE_POWER", false, true, true, false, false);
        add(list, "voltage12v", 1032, new int[]{1032, 1001}, 1128267816, 7, BydFidSpec.Decoder.FLOAT_VOLT,
                1.0, null, "Ota.OTA_BATTERY_POWER_VOLTAGE", true, true, false, true, false);

        // --- 2. Движение, режимы и моторы/инверторы ---
        add(list, "speed", 1013, new int[]{1013, 1014}, -1807745016, 7, BydFidSpec.Decoder.FLOAT_KW,
                1.0, null, "Speed.SPEED_AUTO_SPEED", true, true, false, true, false);
        add(list, "mileage", 1014, null, 1246765072, 5, BydFidSpec.Decoder.INT_SCALED,
                0.1, 1.0, "Statistic.STATISTIC_TOTAL_MILEAGE", true, true, false, true, false);
        add(list, "avgSpeed", 1014, new int[]{1014, 1007}, 1032871976, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Statistic.STATISTIC_TOTAL_AVERAGE_SPEED", false, true, true, false, false);
        add(list, "power", 1012, null, 339738656, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Engine.ENGINE_POWER", false, true, false, true, false);
        add(list, "gear", 1011, null, 555745336, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Gearbox.GEARBOX_AUTO_MODE_TYPE", false, true, false, true, false);
        add(list, "gearActual", 1011, null, 606076980, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Gearbox.GEARBOX_ACTUAL_GERA_STATE", false, true, true, false, false);
        add(list, "epbState", 1011, null, 562036753, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Gearbox.GEARBOX_EPB_STATE", false, true, true, true, false);
        add(list, "accStatus", 1005, null, -1728053193, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Power.POWER_ACC_STATUS", false, true, true, false, false);
        add(list, "powerState", 1023, null, 315621408, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_VEHICLE_STATE", false, true, true, false, false);
        add(list, "driveMode", 1006, null, 555745294, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Energy.ENERGY_OPERATION_MODE", false, true, true, false, false);
        add(list, "driveModeTarget", 1023, null, 255852712, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SETTING_TARGET_DRIVING_MODE", false, true, true, false, false);
        add(list, "workMode", 1006, null, 874512420, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Energy.ENERGY_MODE_INSTRUMENT", false, true, false, true, false);
        add(list, "cruiseMode", 1038, null, 852492340, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Adas.ADAS_ACC_MODE", false, true, false, true, false);
        add(list, "motorTempFront", 1039, null, 1154482192, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Gb.GB_FRONT_MOTOR_TEMP", false, true, true, true, false);
        add(list, "motorTempRear", 1039, null, 1155530768, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Gb.GB_TREAR_MOTOR_TEMP", false, true, true, true, false);
        add(list, "inverterTempFront", 1039, null, 1154482184, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Gb.GB_FRONT_MOTOR_IPM_TEMP", false, true, true, true, false);
        add(list, "inverterTempRear", 1039, null, 1155530760, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Gb.GB_REAR_MOTOR_IPM_TEMP", false, true, true, true, false);
        add(list, "motorRpmFront", 1012, null, 1141899272, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Engine.ENGINE_FRONT_MOTOR_SPEED", false, true, false, true, false);
        add(list, "motorRpmRear", 1012, null, 621805576, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Engine.ENGINE_REAR_MOTOR_SPEED", false, true, false, true, false);
        add(list, "motorCurrentFront", 1009, null, 1186988040, 7, BydFidSpec.Decoder.FLOAT_AMP,
                1.0, null, "Charging.CHARGING_DRIVER_MOTOR_CURRENT", true, true, false, true, false);
        add(list, "motorCurrentRear", 1009, null, 1186988056, 7, BydFidSpec.Decoder.FLOAT_AMP,
                1.0, null, "Charging.CHARGING_REAR_DRIVER_MOTOR_CURRENT", true, true, false, true, false);
        add(list, "pedalAccel", 1013, null, 874512392, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Speed.SPEED_ACCELERATOR_S", false, true, true, false, false);
        add(list, "pedalBrake", 1013, null, 874512400, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Speed.SPEED_BRAKE_S", false, true, true, false, false);

        // --- 3. Зарядка ---
        add(list, "chargeGunState", 1009, null, 876609586, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_GUN_CONNECT_STATE", false, true, true, true, false);
        add(list, "bmsState", 1009, null, 876609560, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_BATTERRY_DEVICE_STATE", false, true, true, false, false);
        add(list, "chargingType", 1009, null, 876609592, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_TYPE", false, true, true, false, false);
        add(list, "chargingCapacity", 1009, null, 666894360, 7, BydFidSpec.Decoder.FLOAT_KWH,
                1.0, null, "Charging.CHARGING_CAPACITY", true, true, true, false, false);
        add(list, "chargingPowerKw", 1007, null, 1246789648, 7, BydFidSpec.Decoder.FLOAT_KW,
                1.0, null, "Instrument.INSTRUMENT_EXTERNAL_CHARGING_POWER", true, true, true, false, false);
        add(list, "chargeRestHour", 1009, null, 1146093592, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Charging.CHARGING_FULL_REST_HOUR", false, true, true, false, false);
        add(list, "chargeRestMin", 1009, null, 1146093600, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Charging.CHARGING_FULL_REST_MINUTE", false, true, true, false, false);
        add(list, "chargerConnectState", 1009, null, 89128973, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Charging.CHARGING_CHARGER_CONNECT_STATE", false, true, false, false, false);
        add(list, "chargeConnectIndicator", 1007, null, 710934572, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Instrument.INSTRUMENT_2IN1_FAULT_POWER_BATTERY_CHARGE_CONNECT_INDICATOR", false, true, false, false, false);
        add(list, "batteryHeatState", 1009, null, 1191211024, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_ONE_KEY_HEAT_STATE", false, true, true, false, false);
        add(list, "batteryHeatResult", 1009, null, 1191211030, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_ONE_KEY_HEAT_STATR_RESULT", false, true, true, false, false);
        add(list, "batteryNeedHeat", 1009, null, 1191211027, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_POWER_BATTERY_NEED_HEAT_FLAG", false, true, true, false, false);
        add(list, "chargeTempCtlState", 1009, null, 1132462112, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_CHARGE_TEMPERATURE_CTL_STATE", false, true, true, false, false);
        add(list, "acAppointmentFailReason", 1009, null, 1033896004, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_CAR_APPOINTMENT_AC_STATR_FAIL_REASON", false, false, true, false, false);
        add(list, "wirelessChargerState", 1009, null, 1105199120, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Charging.CHARGING_CHARGE_WIRELESS_CHARGING_SWITCH", false, false, true, false, false);
        add(list, "regenLevel", 1023, null, 873463842, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_DR_ENERGY_FB", false, false, true, false, false);
        add(list, "mirrorsFolded", 1023, null, 2068, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_CAR_EX_MIRROW_FOLD", false, false, true, false, false);

        // --- 4. Климат, температуры салона/улицы и сиденья ---
        add(list, "insideTemp", 1000, null, 1031798832, 5, BydFidSpec.Decoder.INT_TEMP_C,
                1.0, null, "Ac.AC_TEMP_INSIDE", false, true, false, true, false);
        add(list, "exteriorTemp", 1000, null, 1077936184, 5, BydFidSpec.Decoder.INT_TEMP_C,
                1.0, null, "Ac.AC_TEMP_OUT", false, true, false, true, false);
        add(list, "acStatus", 1000, null, 1077936144, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_POWER_STATE", false, true, false, true, false);
        add(list, "acTemp", 1000, null, 1077936168, 5, BydFidSpec.Decoder.INT_TEMP_C,
                1.0, null, "Ac.AC_TEMP_MAIN", false, true, false, true, false);
        add(list, "fanLevel", 1000, null, 1077936156, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Ac.AC_WIND_LEVEL", false, true, false, true, false);
        add(list, "acCirc", 1000, null, 1077936148, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_CYCLE_MODE", false, true, false, true, false);
        add(list, "acDefrostFront", 1000, null, 1077936150, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_DEFROST_FRONT_STATE", false, true, false, true, false);
        add(list, "acDefrostRear", 1000, null, 1128267825, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_DEFROST_REAR_STATE", false, true, false, true, false);
        add(list, "acWindMode", 1000, null, 1077936152, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_WIND_MODE", false, true, false, true, false);
        add(list, "acCtrlMode", 1000, null, 1077936146, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_CTRL_MODE", false, true, true, false, false);
        add(list, "compressorState", 1000, null, 1077936137, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_COMPRESSOR_MODE", false, true, false, true, false);
        add(list, "ventilationOnlyState", 1000, null, 1314914314, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ac.AC_VENTILATION_STATE", false, true, true, false, false);
        add(list, "autoAirMode", 1000, new int[]{1000, 1023}, 1301291032, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_AC_AUTO_AIR", false, true, true, false, false);
        add(list, "compressorW", 1005, new int[]{1005, 1000}, 1031798840, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Power.POWER_COMPRESSOR_CONSUME_POWER", false, true, false, true, false);
        add(list, "seatHeatDriver", 1000, null, 702545948, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Ac.AC_MAIN_DRIVE_SEAT_HEATING_LEVEL", false, true, false, false, false);
        add(list, "seatVentDriver", 1000, null, 702545944, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Ac.AC_MAIN_DRIVE_SEAT_VENTILATING_LEVEL", false, true, false, false, false);
        add(list, "seatHeatPassenger", 1000, null, 711983132, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Ac.AC_PASSENGER_SEAT_HEATING_LEVEL", false, true, false, false, false);
        add(list, "seatVentPassenger", 1000, null, 711983128, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Ac.AC_PASSENGER_SEAT_VENTILATING_LEVEL", false, true, false, false, false);
        add(list, "seatDriverState", 1023, null, 1335885835, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_DRIVER_SEAT_HEATING_STATE", false, true, true, true, false);
        add(list, "seatDriverVentState", 1023, null, 1335885832, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_DRIVER_SEAT_VENTILATING_STATE", false, true, true, false, false);
        add(list, "seatPassengerState", 1023, null, 1335885843, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_PASSENGER_SEAT_HEATING_STATE", false, true, true, false, false);
        add(list, "seatPassengerVentState", 1023, null, 1335885840, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_PASSENGER_SEAT_VENTILATING_STATE", false, true, true, false, false);
        add(list, "steeringWheelHeatState", 1023, null, 1116733454, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_STEERING_WHEEL_HEAT_STATE", false, true, true, false, false);
        add(list, "pm25In", 1008, null, 1331691536, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Pm2p5.PM2P5_VALUE_IN", false, true, true, false, false);
        add(list, "pm25Out", 1008, null, 1331691548, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Pm2p5.PM2P5_VALUE_OUT", false, true, true, false, false);

        // --- 5. Шины (TPMS: давление и температура) ---
        add(list, "tirePressFL", 1016, null, -1728052956, 5, BydFidSpec.Decoder.INT_KPA,
                1.0, null, "Tyre.TYRE_PRESSURE_VALUE_LEFT_FRONT", false, true, false, true, false);
        add(list, "tirePressFR", 1016, null, -1728052952, 5, BydFidSpec.Decoder.INT_KPA,
                1.0, null, "Tyre.TYRE_PRESSURE_VALUE_RIGHT_FRONT", false, true, false, true, false);
        add(list, "tirePressRL", 1016, null, -1728052948, 5, BydFidSpec.Decoder.INT_KPA,
                1.0, null, "Tyre.TYRE_PRESSURE_VALUE_LEFT_REAR", false, true, false, true, false);
        add(list, "tirePressRR", 1016, null, -1728052944, 5, BydFidSpec.Decoder.INT_KPA,
                1.0, null, "Tyre.TYRE_PRESSURE_VALUE_RIGHT_REAR", false, true, false, true, false);
        add(list, "tyreTempFL", 1007, null, 1246797848, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Instrument.INSTRUMENT_2IN1_LF_TYRE_TEMPERATURE", false, true, false, true, false);
        add(list, "tyreTempFR", 1007, null, 1246797860, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Instrument.INSTRUMENT_2IN1_RF_TYRE_TEMPERATURE", false, true, false, true, false);
        add(list, "tyreTempRL", 1007, null, 1246797872, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Instrument.INSTRUMENT_2IN1_LB_TYRE_TEMPERATURE", false, true, false, true, false);
        add(list, "tyreTempRR", 1007, null, 1246797884, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Instrument.INSTRUMENT_2IN1_RB_TYRE_TEMPERATURE", false, true, false, true, false);

        // --- 6. Кузов, окна, замки, свет, ремни, дворники ---
        add(list, "doorFL", 1001, null, 692060168, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_LEFT_HAND_FRONT_DOOR", false, true, false, true, false);
        add(list, "doorFR", 1001, null, 692060170, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_RIGHT_HAND_FRONT_DOOR", false, true, false, true, false);
        add(list, "doorRL", 1001, null, 692060172, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_LEFT_HAND_REAR_DOOR", false, true, false, true, false);
        add(list, "doorRR", 1001, null, 692060174, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_RIGHT_HAND_REAR_DOOR", false, true, false, true, false);
        add(list, "hood", 1001, null, 692060188, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_HOOD", false, true, true, false, false);
        add(list, "trunk", 1001, null, 1074790416, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_BACKDOOR_CURRENT_POSITION", false, true, true, false, false);
        add(list, "luggageDoor", 1001, null, 692060186, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_LUGGAGE_DOOR", false, true, true, true, false);
        add(list, "frontTrunk", 1001, null, 1156579344, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Bodywork.BODYWORK_FRONT_HATCH_CURRENT_POSITION", false, true, true, false, false);
        add(list, "windowFL", 1001, null, 947912728, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Bodywork.BODYWORK_WINDOW_LEFT_FRONT_PERCENT", false, true, true, false, false);
        add(list, "windowFR", 1001, null, 1267728400, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Bodywork.BODYWORK_WINDOW_RIGHT_FRONT_PERCENT", false, true, true, false, false);
        add(list, "windowRL", 1001, null, 947912736, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Bodywork.BODYWORK_WINDOW_LEFT_REAR_PERCENT", false, true, true, false, false);
        add(list, "windowRR", 1001, null, 947912752, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Bodywork.BODYWORK_WINDOW_RIGHT_REAR_PERCENT", false, true, true, false, false);
        add(list, "windowRRGen3", 1001, null, 1267728408, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Bodywork.BODYWORK_WINDOW_RIGHT_REAR_PERCENT", false, false, false, false, false);
        add(list, "sunroof", 1001, null, 1101004808, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Bodywork.BODYWORK_MOON_ROOF_OPEN_PERCENT", false, true, true, false, false);
        add(list, "lockFL", 1032, new int[]{1032, 1041}, 1081081864, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Ota.OTA_LF_DOOR_LOCK", false, true, false, true, false);
        add(list, "lightLow", 1004, null, 950009866, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Light.LIGHT_LOW_BEAM_LIGHT", false, true, false, true, false);
        add(list, "lightHigh", 1004, null, 950009868, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Light.LIGHT_HIGH_BEAM_LIGHT", false, true, true, false, false);
        add(list, "lightSide", 1004, null, 950009864, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Light.LIGHT_SIDE_LIGHT", false, true, true, false, false);
        add(list, "drl", 1004, null, 1231040528, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Light.LIGHT_CMD_DAY_RUNNING_LIGHT_STATE", false, true, true, false, false);
        add(list, "drlAuto", 1001, new int[]{1001, 1004}, 985661476, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Light.LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE", false, true, false, true, false);
        add(list, "turnSignal", 1004, null, 950009900, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Light.LIGHT_TURN_SIGNAL_LIGHT", false, true, false, true, false);
        add(list, "lightLevel", 1043, null, 315621396, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Sensor.SENSOR_LIGHT", false, true, true, false, false);
        add(list, "lightAuto", 1004, null, 321912880, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Light.LIGHT_AUTO_SWITCH", false, true, true, false, false);
        add(list, "steeringAngle", 1001, null, 300941320, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Bodywork.BODYWORK_STEERING_WHEEL_ANGEL", false, true, false, false, false);
        add(list, "seatbeltFL", 1007, new int[]{1007, 1042}, 692060184, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Instrument.INSTRUMENT_DD_MAIN_SAFETYBELT_STATE", false, true, false, true, false);
        add(list, "seatbeltFR", 1007, null, 638582811, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Instrument.INSTRUMENT_DD_DEPUTY_SAFETYBELT_STATE", false, true, true, false, false);
        add(list, "seatbeltRL", 1007, null, 638582812, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Instrument.INSTRUMENT_DD_REAR_LEFT_SAFETYBELT_STATE", false, true, false, false, false);
        add(list, "seatbeltRM", 1007, null, 638582813, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Instrument.INSTRUMENT_DD_REAR_MID_SAFETYBELT_STATE", false, true, false, false, false);
        add(list, "seatbeltRR", 1007, null, 638582814, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Instrument.INSTRUMENT_DD_REAR_RIGHT_SAFETYBELT_STATE", false, true, false, false, false);
        add(list, "occupancyFL", 1042, null, 824180800, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Safety.SAFETY_BELT_PASSENGER_COMMAND_FRONT_ROW_SEAT_LEFT", false, true, false, false, false);
        add(list, "occupancyFR", 1042, null, 824180758, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Safety.SAFETY_BELT_PASSENGER_COMMAND_FRONT_ROW_SEAT_RIGHT", false, true, false, false, false);
        add(list, "occupancyFRAlt", 1042, null, 315621391, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Safety.SAFETY_BELT_PASSENGER_COMMAND_DEPUTY", false, false, false, false, false);
        add(list, "keyBatteryStatus", 1014, null, 402653200, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Statistic.STATISTIC_KEY_BATTERY_LEVEL", false, true, true, false, false);
        add(list, "wiperRelay", 1046, null, 1336934438, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Wiper.WIPER_RELAY_STATE", false, true, false, true, false);
        add(list, "autoWipers", 1023, new int[]{1023, 1046}, 321912862, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Setting.SET_AUTO_RAIN_WIPER_SWITCH", false, true, true, false, false);
        add(list, "bsdLeft", 1038, null, 1098907664, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Adas.ADAS_RIGHT_RADAR_LCA_WARNINGLEFT", false, false, false, false, false);
        add(list, "bsdRight", 1038, null, 1098907666, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Adas.ADAS_RIGHT_RADAR_LCA_WARNINGRIGHT", false, false, false, false, false);
        add(list, "bsdState", 1038, null, 1098907656, 5, BydFidSpec.Decoder.INT_ENUM,
                1.0, null, "Adas.ADAS_BSD_STATE", false, true, true, false, false);

        // --- 7. Гибрид DM-i ---
        add(list, "fuelPercent", 1014, null, 1246785600, 5, BydFidSpec.Decoder.INT_PERCENT,
                1.0, null, "Statistic.STATISTIC_FUEL_PERCENTAGE", false, false, false, false, true);
        add(list, "fuelRangeKm", 1014, null, 1246773304, 5, BydFidSpec.Decoder.INT_RANGE_KM,
                1.0, null, "Statistic.STATISTIC_FUEL_DRIVING_RANGE", false, false, false, false, true);
        add(list, "fuelTotalL", 1014, null, 1246760976, 7, BydFidSpec.Decoder.FLOAT_LITERS,
                1.0, null, "Statistic.STATISTIC_TOTAL_FUEL_CONSUMPTION", true, false, false, false, true);
        add(list, "mileageHevKm", 1014, null, 1246773264, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Statistic.STATISTIC_MILEAGE_HEV", false, false, false, false, true);
        add(list, "mileageEvKm", 1014, null, 1246773284, 5, BydFidSpec.Decoder.INT_RAW,
                1.0, null, "Statistic.STATISTIC_MILEAGE_EV", false, false, false, false, true);
        add(list, "engineRpm", 1012, null, 339738642, 5, BydFidSpec.Decoder.INT_RPM,
                1.0, null, "Engine.ENGINE_SPEED", false, false, false, false, true);

        ALL_SPECS = Collections.unmodifiableList(list);
        Map<String, BydFidSpec> byField = new LinkedHashMap<>();
        for (BydFidSpec s : ALL_SPECS) {
            byField.put(s.field, s);
        }
        BY_FIELD = Collections.unmodifiableMap(byField);
    }

    private static void add(
            List<BydFidSpec> list,
            String field,
            int dev,
            int[] candidateDevs,
            int fid,
            int tx,
            BydFidSpec.Decoder decoder,
            double scale,
            Double catalogScale,
            String symbol,
            boolean isDouble,
            boolean pollInitial,
            boolean pollSlow,
            boolean push,
            boolean hybridOnly) {
        list.add(new BydFidSpec(
                field, dev, candidateDevs, fid, tx, decoder, scale, catalogScale, symbol,
                isDouble, pollInitial, pollSlow, push, hybridOnly));
    }

    public static List<BydFidSpec> getAllSpecs() {
        return ALL_SPECS;
    }

    public static BydFidSpec getSpec(String field) {
        return BY_FIELD.get(field);
    }

    public static final class FirmwareCatalog {
        public final Map<String, Integer> symbols;
        public final Map<String, Integer> deviceConstants;

        public FirmwareCatalog(Map<String, Integer> symbols, Map<String, Integer> deviceConstants) {
            this.symbols = symbols;
            this.deviceConstants = deviceConstants;
        }

        public static FirmwareCatalog parse(List<String> lines) {
            if (lines == null || lines.isEmpty()) {
                return new FirmwareCatalog(Collections.emptyMap(), Collections.emptyMap());
            }
            Map<String, Integer> sym = new HashMap<>();
            Set<String> ambiguous = new HashSet<>();
            Map<String, Integer> devs = new HashMap<>();

            for (String raw : lines) {
                if (raw == null || raw.startsWith("FIDMAP_BEGIN")) {
                    continue;
                }
                int eq = raw.lastIndexOf('=');
                if (eq <= 0 || eq >= raw.length() - 1) {
                    continue;
                }
                String key = raw.substring(0, eq).trim();
                long valLong;
                try {
                    valLong = Long.parseLong(raw.substring(eq + 1).trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
                if (valLong < Integer.MIN_VALUE || valLong > Integer.MAX_VALUE) {
                    continue;
                }
                int val = (int) valLong;
                if (key.startsWith("BYDAutoConstants.BYDAUTO_DEVICE_")) {
                    String devKey = key.substring("BYDAutoConstants.BYDAUTO_DEVICE_".length());
                    devs.put(devKey, val);
                } else if (!key.startsWith("BYDAutoConstants.")) {
                    int dot = key.indexOf('.');
                    if (dot > 0 && dot < key.length() - 1 && !key.contains(" ")) {
                        Integer prev = sym.put(key, val);
                        if (prev != null && prev != val) {
                            ambiguous.add(key);
                        }
                    }
                }
            }
            for (String a : ambiguous) {
                sym.remove(a);
            }
            return new FirmwareCatalog(sym, devs);
        }
    }

    public static final class ResolvedTable {
        public final Map<String, BydFidSpec.Resolved> byField;
        public final Map<Integer, List<BydFidSpec.Resolved>> byFid;
        public final List<BydFidSpec.Resolved> initialPollList;
        public final List<BydFidSpec.Resolved> slowPollList;
        public final List<BydFidSpec.Resolved> pushList;
        public final Map<WriteKey, Integer> writeFids;
        public final int catalogMovedCount;

        private ResolvedTable(
                Map<String, BydFidSpec.Resolved> byField,
                Map<Integer, List<BydFidSpec.Resolved>> byFid,
                List<BydFidSpec.Resolved> initialPollList,
                List<BydFidSpec.Resolved> slowPollList,
                List<BydFidSpec.Resolved> pushList,
                Map<WriteKey, Integer> writeFids,
                int catalogMovedCount) {
            this.byField = byField;
            this.byFid = byFid;
            this.initialPollList = initialPollList;
            this.slowPollList = slowPollList;
            this.pushList = pushList;
            this.writeFids = writeFids;
            this.catalogMovedCount = catalogMovedCount;
        }
    }

    public static ResolvedTable resolve(FirmwareCatalog catalog) {
        Map<String, BydFidSpec.Resolved> byField = new LinkedHashMap<>();
        Map<Integer, List<BydFidSpec.Resolved>> byFid = new HashMap<>();
        List<BydFidSpec.Resolved> initialPoll = new ArrayList<>();
        List<BydFidSpec.Resolved> slowPoll = new ArrayList<>();
        List<BydFidSpec.Resolved> push = new ArrayList<>();
        int movedCount = 0;

        Set<Integer> reservedPushFids = new HashSet<>();

        for (BydFidSpec spec : ALL_SPECS) {
            int resolvedFid = spec.defaultFid;
            int resolvedDev = spec.defaultDevice;
            double effectiveScale = spec.scale;
            boolean moved = false;

            if (catalog != null && spec.symbol != null) {
                Integer catFid = catalog.symbols.get(spec.symbol);
                if (catFid != null && catFid != spec.defaultFid) {
                    resolvedFid = catFid;
                    moved = true;
                    movedCount++;
                    if (spec.catalogScale != null) {
                        effectiveScale = spec.catalogScale;
                    }
                    int dot = spec.symbol.indexOf('.');
                    if (dot > 0) {
                        String prefix = spec.symbol.substring(0, dot);
                        String devConst = PREFIX_TO_DEVICE_CONST.get(prefix);
                        if (devConst != null) {
                            Integer catDev = catalog.deviceConstants.get(devConst);
                            if (catDev != null && catDev > 0) {
                                // Keep explicit overrides (like autoWipers 1046 or compressorW 1000) unless moved
                                if (!"autoWipers".equals(spec.field) && !"compressorW".equals(spec.field)) {
                                    resolvedDev = catDev;
                                }
                            }
                        }
                    }
                }
            }

            BydFidSpec.Resolved r = new BydFidSpec.Resolved(
                    spec, resolvedDev, resolvedFid, effectiveScale, moved);
            byField.put(spec.field, r);

            // Avoid duplicate windowRR / windowRRGen3 mapping when catalog already moved windowRR to 1267728408
            boolean skipByFid = "windowRRGen3".equals(spec.field)
                    && byField.containsKey("windowRR")
                    && byField.get("windowRR").fid == resolvedFid;
            if (!skipByFid) {
                List<BydFidSpec.Resolved> listForFid = byFid.get(resolvedFid);
                if (listForFid == null) {
                    listForFid = new ArrayList<>(1);
                    byFid.put(resolvedFid, listForFid);
                }
                listForFid.add(r);
            }

            if (spec.pollInInitialBatch) {
                initialPoll.add(r);
            }
            if (spec.pollInPeriodicSlow) {
                slowPoll.add(r);
            }
            if (spec.subscribePush && push.size() < MAX_PUSH_SUBSCRIPTIONS
                    && reservedPushFids.add(resolvedFid)) {
                push.add(r);
            }
        }

        Map<WriteKey, Integer> writeMap = new HashMap<>();
        for (WriteKey wk : WriteKey.values()) {
            Integer catFid = catalog != null ? catalog.symbols.get(wk.symbol) : null;
            writeMap.put(wk, catFid != null ? catFid : wk.defaultFid);
        }

        return new ResolvedTable(
                Collections.unmodifiableMap(byField),
                Collections.unmodifiableMap(byFid),
                Collections.unmodifiableList(initialPoll),
                Collections.unmodifiableList(slowPoll),
                Collections.unmodifiableList(push),
                Collections.unmodifiableMap(writeMap),
                movedCount);
    }

    private BydFidCatalog() {
    }
}
