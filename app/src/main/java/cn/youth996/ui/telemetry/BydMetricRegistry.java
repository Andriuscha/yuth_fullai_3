package cn.youth996.ui.telemetry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Реестр всех доступных параметров телеметрии BYD для Техпанели и настраиваемых карточек.
 * Форматирует значения из {@link BydVehicleSnapshot} и определяет цветовую индикацию.
 */
public final class BydMetricRegistry {

    public static final int TONE_NORMAL = 0;
    public static final int TONE_ACCENT = 1;
    public static final int TONE_WARNING = 2;
    public static final int TONE_ERROR = 3;

    public static final class Category {
        public final String id;
        public final String title;

        Category(String id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    public static final class FormattedValue {
        public final String text;
        public final int tone;

        public FormattedValue(String text, int tone) {
            this.text = text;
            this.tone = tone;
        }
    }

    public interface Formatter {
        FormattedValue format(BydVehicleSnapshot s);
    }

    public static final class MetricDef {
        public final String id;
        public final String categoryId;
        public final String shortLabel;
        public final String barLabel;
        public final String title;
        public final Formatter formatter;

        MetricDef(String id, String categoryId, String shortLabel, String title, Formatter formatter) {
            this(id, categoryId, shortLabel, shortLabel, title, formatter);
        }

        MetricDef(String id, String categoryId, String shortLabel, String barLabel,
                  String title, Formatter formatter) {
            this.id = id;
            this.categoryId = categoryId;
            this.shortLabel = shortLabel;
            this.barLabel = barLabel != null ? barLabel : shortLabel;
            this.title = title;
            this.formatter = formatter;
        }

        public FormattedValue format(BydVehicleSnapshot s) {
            if (s == null) {
                return new FormattedValue("--", TONE_NORMAL);
            }
            FormattedValue v = formatter.format(s);
            return v != null ? v : new FormattedValue("--", TONE_NORMAL);
        }
    }

    public static final String CAT_BATTERY = "battery";
    public static final String CAT_DRIVE = "drive";
    public static final String CAT_MOTORS = "motors";
    public static final String CAT_CLIMATE = "climate";
    public static final String CAT_TIRES = "tires";
    public static final String CAT_CHARGE_BODY = "charge_body";
    public static final String CAT_HYBRID = "hybrid";

    private static final List<Category> CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            new Category(CAT_BATTERY, "Батарея и ВВБ"),
            new Category(CAT_DRIVE, "Движение и расход"),
            new Category(CAT_MOTORS, "Моторы и инверторы"),
            new Category(CAT_CLIMATE, "Климат и салон"),
            new Category(CAT_TIRES, "Шины (TPMS)"),
            new Category(CAT_CHARGE_BODY, "Зарядка и кузов"),
            new Category(CAT_HYBRID, "Гибрид (DM-i)")
    ));

    private static final List<MetricDef> METRICS = new ArrayList<>();
    private static final Map<String, MetricDef> METRIC_MAP = new LinkedHashMap<>();

    static {
        // ---- Батарея и ВВБ ----
        reg("soc", CAT_BATTERY, "Заряд ВВБ", "SOC", "Уровень заряда ВВБ (SOC), %", s -> {
            if (s.soc == null) return dash();
            int tone = s.soc <= 15 ? TONE_ERROR : (s.soc <= 25 ? TONE_WARNING : TONE_ACCENT);
            return val(s.soc + "%", tone);
        });
        reg("soh", CAT_BATTERY, "Здоровье ВВБ", "SOH", "Состояние батареи (SOH), %", s -> {
            if (s.soh == null) return dash();
            int tone = s.soh < 80 ? TONE_ERROR : (s.soh < 90 ? TONE_WARNING : TONE_ACCENT);
            return val(s.soh + "%", tone);
        });
        reg("battery_remain_kwh", CAT_BATTERY, "Остаток ВВБ", "Ост.", "Остаток энергии в ВВБ, кВт·ч", s ->
                s.batteryRemainKwh == null ? dash() : accent(fmt1(s.batteryRemainKwh) + " кВт·ч"));
        reg("soc_remain_kwh", CAT_BATTERY, "Заряд / кВт·ч", "ВВБ", "Заряд ВВБ (% и кВт·ч)", s -> {
            if (s.soc == null && s.batteryRemainKwh == null) return dash();
            String p = s.soc != null ? (s.soc + "%") : "--";
            String k = s.batteryRemainKwh != null ? (fmt1(s.batteryRemainKwh) + " кВт·ч") : "--";
            return accent(p + " · " + k);
        });
        reg("hv_voltage", CAT_BATTERY, "Напр. ВВБ", "ВВБ", "Напряжение ВВБ, В", s ->
                s.hvVoltage == null ? dash() : accent(s.hvVoltage + " В"));
        reg("hv_current", CAT_BATTERY, "Ток ВВБ", "Ток", "Ток ВВБ, А (+ расход / − заряд)", s -> {
            if (s.hvCurrent == null) return dash();
            int tone = s.hvCurrent < -1.0 ? TONE_ACCENT : (s.hvCurrent > 150 ? TONE_WARNING : TONE_NORMAL);
            return val(fmt1(s.hvCurrent) + " А", tone);
        });
        reg("battery_power_kw", CAT_BATTERY, "Мощн. ВВБ", "Мощн.", "Мгновенная мощность ВВБ, кВт", s -> {
            Double kw = s.getBatteryPowerKw();
            if (kw == null) return dash();
            int tone = kw < -1.0 ? TONE_ACCENT : (kw > 80.0 ? TONE_WARNING : TONE_NORMAL);
            return val(fmt1(kw) + " кВт", tone);
        });
        reg("cell_max", CAT_BATTERY, "Макс. ячейка", "Яч+", "Макс. напряжение ячейки, В", s ->
                s.maxCellVoltage == null ? dash() : accent(fmt3(s.maxCellVoltage) + " В"));
        reg("cell_min", CAT_BATTERY, "Мин. ячейка", "Яч−", "Мин. напряжение ячейки, В", s ->
                s.minCellVoltage == null ? dash() : accent(fmt3(s.minCellVoltage) + " В"));
        reg("cell_max_min", CAT_BATTERY, "Ячейки ВВБ", "Яч.", "Макс / Мин ячейка, В", s -> {
            if (s.maxCellVoltage == null && s.minCellVoltage == null) return dash();
            String maxS = s.maxCellVoltage != null ? fmt3(s.maxCellVoltage) : "--";
            String minS = s.minCellVoltage != null ? fmt3(s.minCellVoltage) : "--";
            return accent(maxS + "/" + minS + " В");
        });
        reg("cell_delta_mv", CAT_BATTERY, "Разброс Δ", "Δяч", "Разбалансировка ячеек Δ, мВ", s -> {
            Integer delta = s.getCellDeltaMv();
            if (delta == null) return dash();
            int tone = delta >= 60 ? TONE_ERROR : (delta >= 30 ? TONE_WARNING : TONE_ACCENT);
            return val(delta + " мВ", tone);
        });
        reg("bat_temp_max", CAT_BATTERY, "Т бат. макс", "Тбат+", "Макс. температура батареи, °C", s -> {
            if (s.maxBatTemp == null) return dash();
            int tone = s.maxBatTemp >= 52 ? TONE_ERROR : (s.maxBatTemp >= 44 ? TONE_WARNING : TONE_NORMAL);
            return val(s.maxBatTemp + "°C", tone);
        });
        reg("bat_temp_min", CAT_BATTERY, "Т бат. мин", "Тбат−", "Мин. температура батареи, °C", s -> {
            if (s.minBatTemp == null) return dash();
            int tone = s.minBatTemp <= -15 ? TONE_WARNING : TONE_NORMAL;
            return val(s.minBatTemp + "°C", tone);
        });
        reg("bat_temp_avg", CAT_BATTERY, "Т бат. средн.", "Тбат~", "Средняя температура батареи, °C", s ->
                s.avgBatTemp == null ? dash() : norm(s.avgBatTemp + "°C"));
        reg("bat_temp_min_max", CAT_BATTERY, "Т батареи", "Тбат", "Температура батареи (мин..макс), °C", s -> {
            if (s.minBatTemp == null && s.maxBatTemp == null && s.avgBatTemp == null) return dash();
            if (s.minBatTemp != null && s.maxBatTemp != null) {
                int tone = s.maxBatTemp >= 52 ? TONE_ERROR : (s.maxBatTemp >= 44 ? TONE_WARNING : TONE_NORMAL);
                return val(s.minBatTemp + ".." + s.maxBatTemp + "°C", tone);
            }
            Integer t = s.avgBatTemp != null ? s.avgBatTemp : (s.maxBatTemp != null ? s.maxBatTemp : s.minBatTemp);
            return norm(t + "°C");
        });
        reg("insulation_kohm", CAT_BATTERY, "Изоляция", "Изол.", "Сопротивление изоляции ВВБ, кОм", s -> {
            if (s.insulationKohm == null) return dash();
            int tone = s.insulationKohm < 150 ? TONE_ERROR : (s.insulationKohm < 500 ? TONE_WARNING : TONE_ACCENT);
            return val(s.insulationKohm + " кОм", tone);
        });
        reg("voltage_12v", CAT_BATTERY, "Бортсеть 12В", "12В", "Напряжение АКБ 12В, В", s -> {
            if (s.voltage12v == null) return dash();
            int tone = s.voltage12v < 11.8 ? TONE_ERROR : (s.voltage12v < 12.3 ? TONE_WARNING : TONE_ACCENT);
            return val(fmt1(s.voltage12v) + " В", tone);
        });
        reg("bms_max_charge_kw", CAT_BATTERY, "Лимит заряда", "Зар.макс", "Макс. мощность заряда BMS, кВт", s ->
                s.bmsMaxChargeKw == null ? dash() : norm(fmt1(s.bmsMaxChargeKw) + " кВт"));
        reg("max_charge_current_allow", CAT_BATTERY, "Лимит тока зар.", "Iзар.макс", "Макс. допустимый ток зарядки BMS, А", s ->
                s.maxChargeCurrentAllow == null ? dash() : norm(fmt1(s.maxChargeCurrentAllow) + " А"));
        reg("bms_max_discharge_kw", CAT_BATTERY, "Лимит отдачи", "Отд.макс", "Макс. мощность разряда BMS, кВт", s -> {
            if (s.bmsMaxDischargeAllowKw != null) return norm(fmt1(s.bmsMaxDischargeAllowKw) + " кВт");
            if (s.bmsMaxDischargeKw != null) return norm(s.bmsMaxDischargeKw + " кВт");
            return dash();
        });
        reg("total_elec_con", CAT_BATTERY, "Всего кВт·ч", "Суммарный расход энергии, кВт·ч", s ->
                s.totalElecConsumption == null ? dash() : norm(fmt1(s.totalElecConsumption) + " кВт·ч"));

        // ---- Движение и расход ----
        reg("speed", CAT_DRIVE, "Скорость", "Текущая скорость, км/ч", s ->
                s.speed == null ? dash() : accent(s.speed + " км/ч"));
        reg("avg_speed", CAT_DRIVE, "Ср. скорость", "Средняя скорость, км/ч", s ->
                s.avgSpeed == null ? dash() : norm(s.avgSpeed + " км/ч"));
        reg("mileage", CAT_DRIVE, "Одометр", "Общий пробег, км", s ->
                s.mileage == null ? dash() : norm(Math.round(s.mileage) + " км"));
        reg("ev_range_km", CAT_DRIVE, "Запас хода", "Расчётный запас хода EV, км", s -> {
            if (s.evRangeKm == null) return dash();
            int tone = s.evRangeKm <= 40 ? TONE_ERROR : (s.evRangeKm <= 80 ? TONE_WARNING : TONE_ACCENT);
            return val(s.evRangeKm + " км", tone);
        });
        reg("instant_elec_con", CAT_DRIVE, "Мгн. расход", "Мгновенный расход, кВт·ч/100км", s ->
                s.instantElecCon == null ? dash() : accent(fmt1(s.instantElecCon) + " кВт·ч/100"));
        reg("last50_elec_con", CAT_DRIVE, "Расход 50 км", "Расход за 50 км, кВт·ч/100км", s ->
                s.last50KmElecCon == null ? dash() : norm(fmt1(s.last50KmElecCon) + " кВт·ч/100"));
        reg("avg_elec_con", CAT_DRIVE, "Ср. расход", "Средний расход, кВт·ч/100км", s ->
                s.avgConsumptionPhm == null ? dash() : norm(fmt1(s.avgConsumptionPhm) + " кВт·ч/100"));
        reg("drive_power", CAT_DRIVE, "Мощн. привода", "Мощность тяги / рекуперации, кВт", s -> {
            if (s.power == null) return dash();
            int tone = s.power < 0 ? TONE_ACCENT : TONE_NORMAL;
            return val(fmt1(s.power) + " кВт", tone);
        });
        reg("gear", CAT_DRIVE, "Передача", "Выбранная передача (P/R/N/D)", s ->
                s.gear == null ? dash() : accent(formatGear(s.gear)));
        reg("epb_state", CAT_DRIVE, "Ручник (EPB)", "Электронный стояночный тормоз", s -> {
            if (s.epbState == null) return dash();
            boolean active = s.epbState == 1;
            return val(active ? "Затянут" : "Снят", active ? TONE_WARNING : TONE_NORMAL);
        });
        reg("drive_mode", CAT_DRIVE, "Режим езды", "Режим (ECO / NORMAL / SPORT / SNOW)", s ->
                s.driveMode == null ? dash() : norm(formatDriveMode(s.driveMode)));
        reg("work_mode", CAT_DRIVE, "Режим авто", "Энергорежим (EV / HEV / Стоп)", s ->
                s.workMode == null ? dash() : norm(formatWorkMode(s.workMode)));
        reg("cruise_mode", CAT_DRIVE, "Круиз-контр.", "Состояние ACC / ICC / круиза", s -> {
            if (s.cruiseMode == null) return dash();
            boolean on = s.cruiseMode >= 3;
            return val(on ? "Активен" : "Выкл", on ? TONE_ACCENT : TONE_NORMAL);
        });
        reg("pedals", CAT_DRIVE, "Газ / Тормоз", "Г/Т", "Нажатие педалей газ / тормоз, %", s -> {
            if (s.pedalAccel == null && s.pedalBrake == null) return dash();
            String a = s.pedalAccel != null ? (s.pedalAccel + "%") : "--";
            String b = s.pedalBrake != null ? (s.pedalBrake + "%") : "--";
            return norm(a + " / " + b);
        });
        reg("steering_angle", CAT_DRIVE, "Угол руля", "Руль", "Угол поворота рулевого колеса, °", s ->
                s.steeringAngle == null ? dash() : norm(s.steeringAngle + "°"));

        // ---- Моторы и инверторы ----
        reg("motor_temp_front", CAT_MOTORS, "Т пер. мотора", "Мот1", "Температура переднего мотора, °C", s ->
                formatHotTemp(s.motorTempFront, 95, 120));
        reg("motor_temp_rear", CAT_MOTORS, "Т зад. мотора", "Мот2", "Температура заднего мотора, °C", s ->
                formatHotTemp(s.motorTempRear, 95, 120));
        reg("inv_temp_front", CAT_MOTORS, "Т пер. инверт.", "Инв1", "Температура переднего инвертора, °C", s ->
                formatHotTemp(s.inverterTempFront, 75, 95));
        reg("inv_temp_rear", CAT_MOTORS, "Т зад. инверт.", "Инв2", "Температура заднего инвертора, °C", s ->
                formatHotTemp(s.inverterTempRear, 75, 95));
        reg("motor_rpm_front", CAT_MOTORS, "Об/м пер. мот.", "Об1", "Обороты переднего мотора", s ->
                s.motorRpmFront == null ? dash() : norm(s.motorRpmFront + " об/м"));
        reg("motor_rpm_rear", CAT_MOTORS, "Об/м зад. мот.", "Об2", "Обороты заднего мотора", s ->
                s.motorRpmRear == null ? dash() : norm(s.motorRpmRear + " об/м"));
        reg("motor_curr_front", CAT_MOTORS, "Ток пер. мот.", "Iм1", "Ток переднего мотора, А", s ->
                s.motorCurrentFront == null ? dash() : norm(fmt1(s.motorCurrentFront) + " А"));
        reg("motor_curr_rear", CAT_MOTORS, "Ток зад. мот.", "Iм2", "Ток заднего мотора, А", s ->
                s.motorCurrentRear == null ? dash() : norm(fmt1(s.motorCurrentRear) + " А"));

        // ---- Климат и салон ----
        reg("inside_temp", CAT_CLIMATE, "Т в салоне", "Салон", "Температура в салоне, °C", s ->
                s.insideTemp == null ? dash() : norm(formatSignedTemp(s.insideTemp)));
        reg("exterior_temp", CAT_CLIMATE, "Т снаружи", "Улица", "Температура за бортом, °C", s ->
                s.exteriorTemp == null ? dash() : norm(formatSignedTemp(s.exteriorTemp)));
        reg("temp_in_out", CAT_CLIMATE, "Салон / Улица", "Т С/У", "Температура салон / улица, °C", s -> {
            if (s.insideTemp == null && s.exteriorTemp == null) return dash();
            String inS = s.insideTemp != null ? formatSignedTemp(s.insideTemp) : "--";
            String outS = s.exteriorTemp != null ? formatSignedTemp(s.exteriorTemp) : "--";
            return norm(inS + " / " + outS);
        });
        reg("ac_temp", CAT_CLIMATE, "Уставка клим.", "Уст.", "Заданная температура климата, °C", s ->
                s.acTemp == null ? dash() : accent(s.acTemp + "°C"));
        reg("compressor_w", CAT_CLIMATE, "Компрессор", "Компр.", "Потребление компрессора климата, Вт", s ->
                s.compressorW == null ? dash() : norm(s.compressorW + " Вт"));
        reg("pm25_in", CAT_CLIMATE, "PM2.5 салон", "Качество воздуха PM2.5 в салоне", s -> {
            if (s.pm25In == null) return dash();
            int tone = s.pm25In > 75 ? TONE_ERROR : (s.pm25In > 35 ? TONE_WARNING : TONE_ACCENT);
            return val(String.valueOf(s.pm25In), tone);
        });
        reg("pm25_out", CAT_CLIMATE, "PM2.5 улица", "Качество воздуха PM2.5 снаружи", s -> {
            if (s.pm25Out == null) return dash();
            int tone = s.pm25Out > 75 ? TONE_ERROR : (s.pm25Out > 35 ? TONE_WARNING : TONE_NORMAL);
            return val(String.valueOf(s.pm25Out), tone);
        });
        reg("ac_summary", CAT_CLIMATE, "Климат", "Состояние и уставка климата", s -> {
            if (s.acStatus == null && s.acTemp == null) return dash();
            boolean on = s.acStatus == null || s.acStatus != 0;
            if (!on) return norm("Выкл");
            String temp = s.acTemp != null ? (s.acTemp + "°C") : "Вкл";
            String fan = s.fanLevel != null ? (" · V" + s.fanLevel) : "";
            return accent(temp + fan);
        });
        reg("seats_driver", CAT_CLIMATE, "Сид. водит.", "Обогрев / вентиляция сиденья водителя", s -> {
            Integer h = s.seatDriverState != null ? normalizeSeatSetting(s.seatDriverState) : s.seatHeatDriver;
            Integer v = s.seatDriverVentState != null ? normalizeSeatSetting(s.seatDriverVentState) : s.seatVentDriver;
            return formatSeatText(h, v);
        });
        reg("seats_passenger", CAT_CLIMATE, "Сид. пассаж.", "Обогрев / вентиляция сиденья пассажира", s -> {
            Integer h = s.seatPassengerState != null ? normalizeSeatSetting(s.seatPassengerState) : s.seatHeatPassenger;
            Integer v = s.seatPassengerVentState != null ? normalizeSeatSetting(s.seatPassengerVentState) : s.seatVentPassenger;
            return formatSeatText(h, v);
        });
        reg("steering_heat", CAT_CLIMATE, "Обогрев руля", "Состояние подогрева руля", s -> {
            if (s.steeringWheelHeatState == null) return dash();
            boolean on = s.steeringWheelHeatState > 1;
            return val(on ? "Вкл" : "Выкл", on ? TONE_WARNING : TONE_NORMAL);
        });

        // ---- Шины ----
        reg("tire_press_all", CAT_TIRES, "Давление шин", "Все 4 колеса (бар)", s -> {
            if (s.tirePressFL == null && s.tirePressFR == null && s.tirePressRL == null && s.tirePressRR == null) {
                return dash();
            }
            int worst = worstTireTone(s.tirePressFL, s.tirePressFR, s.tirePressRL, s.tirePressRR);
            String txt = fmtBar(s.tirePressFL) + " / " + fmtBar(s.tirePressFR)
                    + " · " + fmtBar(s.tirePressRL) + " / " + fmtBar(s.tirePressRR);
            return val(txt, worst);
        });
        reg("tire_temp_all", CAT_TIRES, "Темп. шин", "Температура всех 4 шин, °C", s -> {
            if (s.tyreTempFL == null && s.tyreTempFR == null && s.tyreTempRL == null && s.tyreTempRR == null) {
                return dash();
            }
            String txt = fmtT(s.tyreTempFL) + " / " + fmtT(s.tyreTempFR)
                    + " · " + fmtT(s.tyreTempRL) + " / " + fmtT(s.tyreTempRR) + "°";
            return norm(txt);
        });
        reg("tire_fl", CAT_TIRES, "Шина ПЛ", "Передняя левая (бар · °C)", s -> formatWheel(s.tirePressFL, s.tyreTempFL));
        reg("tire_fr", CAT_TIRES, "Шина ПП", "Передняя правая (бар · °C)", s -> formatWheel(s.tirePressFR, s.tyreTempFR));
        reg("tire_rl", CAT_TIRES, "Шина ЗЛ", "Задняя левая (бар · °C)", s -> formatWheel(s.tirePressRL, s.tyreTempRL));
        reg("tire_rr", CAT_TIRES, "Шина ЗП", "Задняя правая (бар · °C)", s -> formatWheel(s.tirePressRR, s.tyreTempRR));

        // ---- Зарядка и кузов ----
        reg("charging_status", CAT_CHARGE_BODY, "Зарядка", "Статус зарядного устройства", s -> {
            if (s.bmsState == null && s.chargeGunState == null) return dash();
            if (s.bmsState != null && s.bmsState == 1) return accent("Идёт заряд");
            if (s.bmsState != null && s.bmsState == 2) return accent("Заряжен");
            if (s.chargeGunState != null && s.chargeGunState == 1) return val("Порт подкл.", TONE_WARNING);
            return norm("Откл.");
        });
        reg("charging_power_kw", CAT_CHARGE_BODY, "Мощн. зарядки", "Мощность внешней зарядки, кВт", s ->
                s.chargingPowerKw == null ? dash() : accent(fmt1(s.chargingPowerKw) + " кВт"));
        reg("charging_capacity", CAT_CHARGE_BODY, "Залито", "Принято за сессию зарядки, кВт·ч", s ->
                s.chargingCapacity == null ? dash() : accent(fmt1(s.chargingCapacity) + " кВт·ч"));
        reg("charge_rest_time", CAT_CHARGE_BODY, "До конца зар.", "Оставшееся время зарядки", s -> {
            if (s.chargeRestHour == null && s.chargeRestMin == null) return dash();
            int h = s.chargeRestHour != null ? s.chargeRestHour : 0;
            int m = s.chargeRestMin != null ? s.chargeRestMin : 0;
            return norm(String.format(Locale.US, "%d ч %02d м", h, m));
        });
        reg("battery_heat_state", CAT_BATTERY, "Обогрев ВВБ", "Греет ВВБ", "Состояние подогрева батареи BMS", s -> {
            boolean active = (s.batteryHeatState != null && s.batteryHeatState > 0)
                    || (s.chargeTempCtlState != null && s.chargeTempCtlState > 0);
            if (active) {
                return val("Активен", TONE_WARNING);
            }
            if (s.batteryNeedHeat != null && s.batteryNeedHeat > 0) {
                return val("Требует", TONE_WARNING);
            }
            if (s.batteryHeatState != null || s.chargeTempCtlState != null) {
                return norm("Выкл");
            }
            return dash();
        });
        reg("regen_level", CAT_BATTERY, "Рекуперация", "Рекуп.", "Уровень рекуперации (Стандарт / Высокая)", s -> {
            if (s.regenLevel == null) return dash();
            if (s.regenLevel == 2) return accent("Высокая");
            if (s.regenLevel == 1) return norm("Стандарт");
            return norm("Реж. " + s.regenLevel);
        });
        reg("wireless_charger", CAT_CHARGE_BODY, "Беспр. заряд", "Беспр. зар.", "Беспроводная зарядка телефона", s -> {
            if (s.wirelessChargerState == null) return dash();
            boolean on = s.wirelessChargerState == 1;
            return val(on ? "Вкл" : "Выкл", on ? TONE_ACCENT : TONE_NORMAL);
        });
        reg("mirrors_fold", CAT_CHARGE_BODY, "Зеркала", "Зеркала", "Складывание боковых зеркал", s -> {
            if (s.mirrorsFolded == null) return dash();
            boolean folded = s.mirrorsFolded == 1;
            return val(folded ? "Сложены" : "Разложены", folded ? TONE_WARNING : TONE_NORMAL);
        });
        reg("ac_appointment_status", CAT_CLIMATE, "Отл. климат", "Отл. кл.", "Статус отложенного климата MCU", s -> {
            if (s.acAppointmentFailReason == null) return dash();
            if (s.acAppointmentFailReason == 0) return accent("Готов");
            return val("Отказ #" + s.acAppointmentFailReason, TONE_WARNING);
        });
        reg("doors_lock", CAT_CHARGE_BODY, "Двери и замки", "Состояние замка и дверей", s -> {
            boolean anyOpen = isOne(s.doorFL) || isOne(s.doorFR) || isOne(s.doorRL) || isOne(s.doorRR);
            if (anyOpen) return val("Дверь откр.", TONE_WARNING);
            if (s.lockFL != null) {
                boolean locked = (s.lockFL == 2);
                return val(locked ? "Закрыто" : "Открыто", locked ? TONE_ACCENT : TONE_NORMAL);
            }
            return dash();
        });
        reg("trunk_hood", CAT_CHARGE_BODY, "Багаж. / Капот", "Состояние багажника и капота", s -> {
            boolean trunkOpen = (s.luggageDoor != null && s.luggageDoor == 1)
                    || (s.trunk != null && s.trunk == 1);
            boolean hoodOpen = isOne(s.hood) || isOne(s.frontTrunk);
            if (trunkOpen && hoodOpen) return val("Оба откр.", TONE_WARNING);
            if (trunkOpen) return val("Багажник откр.", TONE_WARNING);
            if (hoodOpen) return val("Капот откр.", TONE_WARNING);
            if (s.luggageDoor != null || s.trunk != null || s.hood != null) return norm("Закрыты");
            return dash();
        });
        reg("windows_sunroof", CAT_CHARGE_BODY, "Окна и люк", "Открытие стёкол и люка", s -> {
            if (s.windowFL == null && s.windowFR == null && s.windowRL == null && s.windowRR == null && s.sunroof == null) {
                return dash();
            }
            int openCount = 0;
            if (isPos(s.windowFL)) openCount++;
            if (isPos(s.windowFR)) openCount++;
            if (isPos(s.windowRL)) openCount++;
            if (isPos(s.windowRR)) openCount++;
            boolean sunOpen = isPos(s.sunroof);
            if (openCount == 0 && !sunOpen) return norm("Все закр.");
            return val("Откр.: " + openCount + (sunOpen ? " + люк" : ""), TONE_WARNING);
        });
        reg("key_battery", CAT_CHARGE_BODY, "Ключ", "Заряд батарейки ключа", s -> {
            if (s.keyBatteryStatus == null) return dash();
            boolean low = s.keyBatteryStatus == 1;
            return val(low ? "Низкий" : "Норма", low ? TONE_ERROR : TONE_NORMAL);
        });

        // ---- Гибрид DM-i ----
        reg("fuel_percent", CAT_HYBRID, "Топливо", "Бак", "Уровень топлива в баке, %", s ->
                s.fuelPercent == null ? dash() : norm(s.fuelPercent + "%"));
        reg("fuel_range_km", CAT_HYBRID, "Запас топливо", "Бенз.", "Запас хода на топливе, км", s ->
                s.fuelRangeKm == null ? dash() : norm(s.fuelRangeKm + " км"));
        reg("engine_rpm", CAT_HYBRID, "Обороты ДВС", "ДВС", "Обороты двигателя (DM-i)", s ->
                s.engineRpm == null ? dash() : norm(s.engineRpm + " об/м"));
        reg("fuel_total_l", CAT_HYBRID, "Расход топл.", "Топл.", "Суммарный расход топлива (DM-i), л", s ->
                s.fuelTotalL == null ? dash() : norm(fmt1(s.fuelTotalL) + " л"));
        reg("mileage_ev_km", CAT_HYBRID, "Пробег EV", "EV км", "Пробег на электротяге (DM-i), км", s ->
                s.mileageEvKm == null ? dash() : norm(s.mileageEvKm + " км"));
        reg("mileage_hev_km", CAT_HYBRID, "Пробег HEV", "HEV км", "Пробег в гибридном режиме (DM-i), км", s ->
                s.mileageHevKm == null ? dash() : norm(s.mileageHevKm + " км"));
    }

    private static void reg(String id, String catId, String shortLabel, String title, Formatter formatter) {
        MetricDef def = new MetricDef(id, catId, shortLabel, title, formatter);
        METRICS.add(def);
        METRIC_MAP.put(id, def);
    }

    private static void reg(String id, String catId, String shortLabel, String barLabel,
                            String title, Formatter formatter) {
        MetricDef def = new MetricDef(id, catId, shortLabel, barLabel, title, formatter);
        METRICS.add(def);
        METRIC_MAP.put(id, def);
    }

    public static List<Category> getCategories() {
        return CATEGORIES;
    }

    public static List<MetricDef> getAllMetrics() {
        return Collections.unmodifiableList(METRICS);
    }

    public static List<MetricDef> getMetricsForCategory(String categoryId) {
        List<MetricDef> list = new ArrayList<>();
        for (MetricDef m : METRICS) {
            if (m.categoryId.equals(categoryId)) {
                list.add(m);
            }
        }
        return list;
    }

    public static MetricDef find(String id) {
        return id == null ? null : METRIC_MAP.get(id);
    }

    private static FormattedValue dash() {
        return new FormattedValue("--", TONE_NORMAL);
    }

    private static FormattedValue norm(String t) {
        return new FormattedValue(t, TONE_NORMAL);
    }

    private static FormattedValue accent(String t) {
        return new FormattedValue(t, TONE_ACCENT);
    }

    private static FormattedValue val(String t, int tone) {
        return new FormattedValue(t, tone);
    }

    private static String fmt1(double v) {
        return String.format(Locale.US, "%.1f", v);
    }

    private static String fmt3(double v) {
        return String.format(Locale.US, "%.3f", v);
    }

    private static String formatSignedTemp(int t) {
        return (t > 0 ? "+" : "") + t + " °C";
    }

    private static FormattedValue formatHotTemp(Integer t, int warn, int err) {
        if (t == null) return dash();
        int tone = t >= err ? TONE_ERROR : (t >= warn ? TONE_WARNING : TONE_NORMAL);
        return val(t + " °C", tone);
    }

    public static Integer normalizeSeatSetting(Integer settingVal) {
        if (settingVal == null) return null;
        if (settingVal <= 1) return 0;
        return settingVal - 1;
    }

    private static FormattedValue formatSeatText(Integer heat, Integer vent) {
        if (heat == null && vent == null) return dash();
        int h = heat != null ? heat : 0;
        int v = vent != null ? vent : 0;
        if (h > 0 && v > 0) return val("Подогр." + h + " / Вент." + v, TONE_WARNING);
        if (h > 0) return val("Подогрев " + h, TONE_WARNING);
        if (v > 0) return val("Вентил. " + v, TONE_ACCENT);
        return norm("Выкл");
    }

    private static String fmtBar(Integer kpa) {
        return kpa == null ? "--" : String.format(Locale.US, "%.1f", kpa / 100.0);
    }

    private static String fmtT(Integer c) {
        return c == null ? "--" : String.valueOf(c);
    }

    private static int tireTone(Integer kpa) {
        if (kpa == null) return TONE_NORMAL;
        double bar = kpa / 100.0;
        if (bar < 2.0) return TONE_ERROR;
        if (bar > 2.7) return TONE_WARNING;
        return TONE_ACCENT;
    }

    private static int worstTireTone(Integer... values) {
        int worst = TONE_ACCENT;
        boolean any = false;
        for (Integer v : values) {
            if (v == null) continue;
            any = true;
            int t = tireTone(v);
            if (t == TONE_ERROR) return TONE_ERROR;
            if (t == TONE_WARNING) worst = TONE_WARNING;
        }
        return any ? worst : TONE_NORMAL;
    }

    private static FormattedValue formatWheel(Integer kpa, Integer tempC) {
        if (kpa == null && tempC == null) return dash();
        String p = kpa != null ? fmtBar(kpa) + " bar" : "--";
        String t = tempC != null ? (" · " + tempC + "°C") : "";
        return val(p + t, tireTone(kpa));
    }

    private static String formatGear(int g) {
        switch (g) {
            case 1: return "P";
            case 2: return "R";
            case 3: return "N";
            case 4: return "D";
            case 5: return "M";
            case 6: return "S";
            default: return String.valueOf(g);
        }
    }

    private static String formatDriveMode(int m) {
        switch (m) {
            case 1: return "ECO";
            case 2: return "SPORT";
            case 3: return "NORMAL";
            case 4: return "SNOW";
            default: return "Реж. " + m;
        }
    }

    private static String formatWorkMode(int m) {
        switch (m) {
            case 0: return "Стоп";
            case 1: return "EV";
            case 2: return "EV принуд.";
            case 3: return "HEV";
            default: return "Реж. " + m;
        }
    }

    private static boolean isOne(Integer v) {
        return v != null && v == 1;
    }

    private static boolean isPos(Integer v) {
        return v != null && v > 0;
    }
}
