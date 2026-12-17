package cn.youth996.ui.telemetry;

import java.util.HashMap;
import java.util.Map;

/**
 * Снимок всей доступной телеметрии автомобиля BYD (объединяет данные пуша и опроса).
 * Null означает "данные ещё не получены или недоступны на данном авто".
 */
public final class BydVehicleSnapshot {

    // Энергия и ВВБ (BMS)
    public Integer soc;                   // %
    public Integer soh;                   // %
    public Double batteryRemainKwh;       // кВт·ч (остаток от BMS)
    public Double totalElecConsumption;   // кВт·ч за всё время
    public Double avgConsumptionPhm;      // кВт·ч / 100 км
    public Double last50KmElecCon;        // кВт·ч / 100 км (за последние 50 км)
    public Double instantElecCon;         // кВт·ч / 100 км (мгновенный расход)
    public Integer evRangeKm;             // км (расчётный электро)
    public Integer hvVoltage;             // В
    public Double hvCurrent;              // А (+ разряд / - заряд)
    public Double batteryPowerW;          // Вт (hvVoltage * hvCurrent)
    public Double maxCellVoltage;         // В (например 3.309)
    public Double minCellVoltage;         // В (например 3.301)
    public Integer maxBatTemp;            // °C
    public Integer minBatTemp;            // °C
    public Integer avgBatTemp;            // °C (от прошивки или среднее от max/min)
    public Integer insulationKohm;        // кОм (сопротивление изоляции ВВБ)
    public Double bmsMaxChargeKw;         // кВт
    public Double maxChargeCurrentAllow;  // А (макс. допустимый ток зарядки)
    public Double bmsMaxDischargeAllowKw; // кВт
    public Integer bmsMaxDischargeKw;     // кВт (STATISTIC_BATTERY_AVAILABLE_POWER)
    public Double voltage12v;             // В (бортсеть 12В)

    // Движение, режимы и привод
    public Integer speed;                 // км/ч
    public Integer avgSpeed;              // км/ч (средняя скорость)
    public Double mileage;                // км (одометр)
    public Double power;                  // кВт (мощность)
    public Integer gear;                  // 1=P, 2=R, 3=N, 4=D, 5=M, 6=S
    public Integer gearActual;            // фактическая передача (606076980)
    public Integer epbState;              // электронный ручник EPB
    public Integer accStatus;             // 0=OFF, 1=ON (зажигание)
    public Integer powerState;            // 0=OFF, 1=ON, 2=DRIVE
    public Integer workMode;              // 0=stop, 1=EV, 2=forced EV, 3=HEV
    public Integer driveMode;             // 1=ECO, 2=SPORT, 3=NORMAL, 4=SNOW
    public Integer driveModeTarget;       // 1=N, 2=E, 3=S, 4=SNOW, 5=SAND, ...
    public Integer cruiseMode;            // 2=OFF, 3..7=активный ACC/ICC/NOA

    // Моторы и инверторы
    public Integer motorTempFront;        // °C
    public Integer motorTempRear;         // °C
    public Integer inverterTempFront;     // °C
    public Integer inverterTempRear;      // °C
    public Integer motorRpmFront;         // об/мин
    public Integer motorRpmRear;          // об/мин
    public Double motorCurrentFront;      // А
    public Double motorCurrentRear;       // А
    public Integer pedalAccel;            // %
    public Integer pedalBrake;            // %

    // Зарядка
    public Integer chargeGunState;        // 1=подключён
    public Integer bmsState;              // 1=CHARGING, 2=FINISH, 13=PAUSE
    public Integer chargingType;          // тип зарядки (AC/DC)
    public Double chargingCapacity;       // кВт·ч залито / ёмкость сессии
    public Double chargingPowerKw;        // кВт (мощность внешней зарядки с приборки)
    public Integer chargeRestHour;        // ч осталось до полного заряда
    public Integer chargeRestMin;         // мин осталось до полного заряда
    public Integer chargerConnectState;
    public Integer chargeConnectIndicator;
    public Integer chargingStatus;        // производный статус: 1=идёт зарядка, 0=нет
    public Integer batteryHeatState;      // CHARGING_ONE_KEY_HEAT_STATE
    public Integer batteryHeatResult;     // CHARGING_ONE_KEY_HEAT_STATR_RESULT
    public Integer batteryNeedHeat;       // CHARGING_POWER_BATTERY_NEED_HEAT_FLAG
    public Integer chargeTempCtlState;    // CHARGING_CHARGE_TEMPERATURE_CTL_STATE
    public Integer acAppointmentFailReason;// CHARGING_CAR_APPOINTMENT_AC_STATR_FAIL_REASON
    public Integer wirelessChargerState;  // CHARGING_CHARGE_WIRELESS_CHARGING_SWITCH
    public Integer regenLevel;            // SET_DR_ENERGY_FB
    public Integer mirrorsFolded;         // SET_CAR_EX_MIRROW_FOLD

    // Климат и температуры салона/улицы
    public Integer insideTemp;            // °C в салоне
    public Integer exteriorTemp;          // °C снаружи
    public Integer acStatus;              // 0=OFF, 1=ON
    public Integer acTemp;                // уставка °C
    public Integer fanLevel;              // 0..7
    public Integer acCirc;                // 0=улица, 1=салон
    public Integer acDefrostFront;        // 0/1
    public Integer acDefrostRear;         // 0/1
    public Integer acWindMode;            // 1..5
    public Integer acCtrlMode;            // 0=AUTO, 1=MANUAL
    public Integer compressorState;       // 0/1
    public Integer ventilationOnlyState;  // 0/1 (ONLY вентилятор)
    public Integer autoAirMode;           // 1=Эко, 2=Комфорт
    public Integer compressorW;           // Вт потребление компрессора климата
    public Integer seatHeatDriver;        // 0..5 или 1..3 (в зависимости от прошивки)
    public Integer seatVentDriver;
    public Integer seatHeatPassenger;
    public Integer seatVentPassenger;
    public Integer seatDriverState;       // обогрев водителя Setting 1023 (1=OFF, 2=слабо, 3=сильно)
    public Integer seatDriverVentState;   // вентиляция водителя Setting 1023
    public Integer seatPassengerState;    // обогрев пассажира Setting 1023
    public Integer seatPassengerVentState;// вентиляция пассажира Setting 1023
    public Integer steeringWheelHeatState;// обогрев руля Setting 1023
    public Integer pm25In;                // PM2.5 в салоне
    public Integer pm25Out;               // PM2.5 снаружи

    // Шины (TPMS)
    public Integer tirePressFL;           // кПа
    public Integer tirePressFR;
    public Integer tirePressRL;
    public Integer tirePressRR;
    public Integer tyreTempFL;            // °C
    public Integer tyreTempFR;
    public Integer tyreTempRL;
    public Integer tyreTempRR;

    // Кузов, замки, свет, датчики
    public Integer doorFL;                // 0=закр, 1=откр
    public Integer doorFR;
    public Integer doorRL;
    public Integer doorRR;
    public Integer trunk;                 // 2=закр, 1=откр, 3=движение
    public Integer luggageDoor;           // 0=закр, 1=откр (BODYWORK_LUGGAGE_DOOR)
    public Integer frontTrunk;
    public Integer hood;
    public Integer windowFL;              // 0..100%
    public Integer windowFR;
    public Integer windowRL;
    public Integer windowRR;
    public Integer sunroof;               // 0..100%
    public Integer lockFL;                // 1=откр, 2=закр
    public Integer lightLow;
    public Integer lightHigh;
    public Integer lightSide;
    public Integer drl;
    public Integer drlAuto;               // 1=вкл, 2=выкл
    public Integer turnSignal;            // 1=выкл, 2=лево, 4=право, 6=аварийка
    public Integer lightLevel;            // 1..5
    public Integer lightAuto;             // автосвет SWITCH
    public Integer steeringAngle;         // угол поворота руля
    public Integer seatbeltFL;
    public Integer seatbeltFR;
    public Integer seatbeltRL;
    public Integer seatbeltRM;
    public Integer seatbeltRR;
    public Integer occupancyFL;
    public Integer occupancyFR;
    public Integer occupancyRL;
    public Integer occupancyRM;
    public Integer occupancyRR;
    public Integer keyBatteryStatus;
    public Integer wiperRelay;
    public Integer autoWipers;
    public Integer bsdLeft;
    public Integer bsdRight;
    public Integer bsdState;              // статус системы BSD (1098907656)

    // Гибрид DM-i (заполняются только при наличии гибридной силовой установки)
    public Integer fuelPercent;
    public Integer fuelRangeKm;
    public Double fuelTotalL;
    public Integer mileageHevKm;
    public Integer mileageEvKm;
    public Integer engineRpm;

    public long lastUpdatedMs;
    public final Map<String, Long> fieldTimestamps = new HashMap<>();

    public BydVehicleSnapshot() {
    }

    public BydVehicleSnapshot(BydVehicleSnapshot other) {
        if (other == null) {
            return;
        }
        this.soc = other.soc;
        this.soh = other.soh;
        this.batteryRemainKwh = other.batteryRemainKwh;
        this.totalElecConsumption = other.totalElecConsumption;
        this.avgConsumptionPhm = other.avgConsumptionPhm;
        this.last50KmElecCon = other.last50KmElecCon;
        this.instantElecCon = other.instantElecCon;
        this.evRangeKm = other.evRangeKm;
        this.hvVoltage = other.hvVoltage;
        this.hvCurrent = other.hvCurrent;
        this.batteryPowerW = other.batteryPowerW;
        this.maxCellVoltage = other.maxCellVoltage;
        this.minCellVoltage = other.minCellVoltage;
        this.maxBatTemp = other.maxBatTemp;
        this.minBatTemp = other.minBatTemp;
        this.avgBatTemp = other.avgBatTemp;
        this.insulationKohm = other.insulationKohm;
        this.bmsMaxChargeKw = other.bmsMaxChargeKw;
        this.maxChargeCurrentAllow = other.maxChargeCurrentAllow;
        this.bmsMaxDischargeAllowKw = other.bmsMaxDischargeAllowKw;
        this.bmsMaxDischargeKw = other.bmsMaxDischargeKw;
        this.voltage12v = other.voltage12v;
        this.speed = other.speed;
        this.avgSpeed = other.avgSpeed;
        this.mileage = other.mileage;
        this.power = other.power;
        this.gear = other.gear;
        this.gearActual = other.gearActual;
        this.epbState = other.epbState;
        this.accStatus = other.accStatus;
        this.powerState = other.powerState;
        this.workMode = other.workMode;
        this.driveMode = other.driveMode;
        this.driveModeTarget = other.driveModeTarget;
        this.cruiseMode = other.cruiseMode;
        this.motorTempFront = other.motorTempFront;
        this.motorTempRear = other.motorTempRear;
        this.inverterTempFront = other.inverterTempFront;
        this.inverterTempRear = other.inverterTempRear;
        this.motorRpmFront = other.motorRpmFront;
        this.motorRpmRear = other.motorRpmRear;
        this.motorCurrentFront = other.motorCurrentFront;
        this.motorCurrentRear = other.motorCurrentRear;
        this.pedalAccel = other.pedalAccel;
        this.pedalBrake = other.pedalBrake;
        this.chargeGunState = other.chargeGunState;
        this.bmsState = other.bmsState;
        this.chargingType = other.chargingType;
        this.chargingCapacity = other.chargingCapacity;
        this.chargingPowerKw = other.chargingPowerKw;
        this.chargeRestHour = other.chargeRestHour;
        this.chargeRestMin = other.chargeRestMin;
        this.chargerConnectState = other.chargerConnectState;
        this.chargeConnectIndicator = other.chargeConnectIndicator;
        this.chargingStatus = other.chargingStatus;
        this.batteryHeatState = other.batteryHeatState;
        this.batteryHeatResult = other.batteryHeatResult;
        this.batteryNeedHeat = other.batteryNeedHeat;
        this.chargeTempCtlState = other.chargeTempCtlState;
        this.acAppointmentFailReason = other.acAppointmentFailReason;
        this.wirelessChargerState = other.wirelessChargerState;
        this.regenLevel = other.regenLevel;
        this.mirrorsFolded = other.mirrorsFolded;
        this.insideTemp = other.insideTemp;
        this.exteriorTemp = other.exteriorTemp;
        this.acStatus = other.acStatus;
        this.acTemp = other.acTemp;
        this.fanLevel = other.fanLevel;
        this.acCirc = other.acCirc;
        this.acDefrostFront = other.acDefrostFront;
        this.acDefrostRear = other.acDefrostRear;
        this.acWindMode = other.acWindMode;
        this.acCtrlMode = other.acCtrlMode;
        this.compressorState = other.compressorState;
        this.ventilationOnlyState = other.ventilationOnlyState;
        this.autoAirMode = other.autoAirMode;
        this.compressorW = other.compressorW;
        this.seatHeatDriver = other.seatHeatDriver;
        this.seatVentDriver = other.seatVentDriver;
        this.seatHeatPassenger = other.seatHeatPassenger;
        this.seatVentPassenger = other.seatVentPassenger;
        this.seatDriverState = other.seatDriverState;
        this.seatDriverVentState = other.seatDriverVentState;
        this.seatPassengerState = other.seatPassengerState;
        this.seatPassengerVentState = other.seatPassengerVentState;
        this.steeringWheelHeatState = other.steeringWheelHeatState;
        this.pm25In = other.pm25In;
        this.pm25Out = other.pm25Out;
        this.tirePressFL = other.tirePressFL;
        this.tirePressFR = other.tirePressFR;
        this.tirePressRL = other.tirePressRL;
        this.tirePressRR = other.tirePressRR;
        this.tyreTempFL = other.tyreTempFL;
        this.tyreTempFR = other.tyreTempFR;
        this.tyreTempRL = other.tyreTempRL;
        this.tyreTempRR = other.tyreTempRR;
        this.doorFL = other.doorFL;
        this.doorFR = other.doorFR;
        this.doorRL = other.doorRL;
        this.doorRR = other.doorRR;
        this.trunk = other.trunk;
        this.luggageDoor = other.luggageDoor;
        this.frontTrunk = other.frontTrunk;
        this.hood = other.hood;
        this.windowFL = other.windowFL;
        this.windowFR = other.windowFR;
        this.windowRL = other.windowRL;
        this.windowRR = other.windowRR;
        this.sunroof = other.sunroof;
        this.lockFL = other.lockFL;
        this.lightLow = other.lightLow;
        this.lightHigh = other.lightHigh;
        this.lightSide = other.lightSide;
        this.drl = other.drl;
        this.drlAuto = other.drlAuto;
        this.turnSignal = other.turnSignal;
        this.lightLevel = other.lightLevel;
        this.lightAuto = other.lightAuto;
        this.steeringAngle = other.steeringAngle;
        this.seatbeltFL = other.seatbeltFL;
        this.seatbeltFR = other.seatbeltFR;
        this.seatbeltRL = other.seatbeltRL;
        this.seatbeltRM = other.seatbeltRM;
        this.seatbeltRR = other.seatbeltRR;
        this.occupancyFL = other.occupancyFL;
        this.occupancyFR = other.occupancyFR;
        this.occupancyRL = other.occupancyRL;
        this.occupancyRM = other.occupancyRM;
        this.occupancyRR = other.occupancyRR;
        this.keyBatteryStatus = other.keyBatteryStatus;
        this.wiperRelay = other.wiperRelay;
        this.autoWipers = other.autoWipers;
        this.bsdLeft = other.bsdLeft;
        this.bsdRight = other.bsdRight;
        this.bsdState = other.bsdState;
        this.fuelPercent = other.fuelPercent;
        this.fuelRangeKm = other.fuelRangeKm;
        this.fuelTotalL = other.fuelTotalL;
        this.mileageHevKm = other.mileageHevKm;
        this.mileageEvKm = other.mileageEvKm;
        this.engineRpm = other.engineRpm;
        this.lastUpdatedMs = other.lastUpdatedMs;
        this.fieldTimestamps.putAll(other.fieldTimestamps);
    }

    public BydVehicleSnapshot copy() {
        return new BydVehicleSnapshot(this);
    }

    /** Разница между самой заряженной и самой слабой ячейкой ВВБ в милливольтах (мВ). */
    public Integer getCellDeltaMv() {
        if (maxCellVoltage == null || minCellVoltage == null) {
            return null;
        }
        return (int) Math.round((maxCellVoltage - minCellVoltage) * 1000.0);
    }

    /** Мгновенная мощность ВВБ в киловаттах (+ расход / - рекуперация или зарядка). */
    public Double getBatteryPowerKw() {
        if (batteryPowerW == null) {
            return null;
        }
        return batteryPowerW / 1000.0;
    }

    public void recomputeDerived() {
        if (hvVoltage != null && hvCurrent != null) {
            batteryPowerW = hvVoltage * hvCurrent;
        }
        if (!fieldTimestamps.containsKey("avgBatTempRaw") && maxBatTemp != null && minBatTemp != null) {
            avgBatTemp = (int) Math.round((maxBatTemp + minBatTemp) / 2.0);
        }
        if (bmsState != null) {
            chargingStatus = (bmsState == 1) ? 1 : 0;
        } else if (chargeGunState != null) {
            chargingStatus = (chargeGunState == 1) ? 1 : 0;
        }
    }

    public boolean applyInt(String field, Integer value, long nowMs) {
        if (value == null) {
            return false;
        }
        fieldTimestamps.put(field, nowMs);
        lastUpdatedMs = nowMs;
        switch (field) {
            case "power": power = value.doubleValue(); return true;
            case "soh": soh = value; return true;
            case "evRangeKm": evRangeKm = value; return true;
            case "hvVoltage":
                hvVoltage = value;
                recomputeDerived();
                return true;
            case "maxBatTemp":
                maxBatTemp = value;
                recomputeDerived();
                return true;
            case "minBatTemp":
                minBatTemp = value;
                recomputeDerived();
                return true;
            case "avgBatTempRaw":
                avgBatTemp = value;
                return true;
            case "insulationKohm":
            case "insulationAlt":
                insulationKohm = value;
                return true;
            case "bmsMaxDischargeKw": bmsMaxDischargeKw = value; return true;
            case "avgSpeed": avgSpeed = value; return true;
            case "gear": gear = value; return true;
            case "gearActual": gearActual = value; return true;
            case "epbState": epbState = value; return true;
            case "accStatus": accStatus = value; return true;
            case "powerState": powerState = value; return true;
            case "workMode": workMode = value; return true;
            case "driveMode": driveMode = value; return true;
            case "driveModeTarget": driveModeTarget = value; return true;
            case "cruiseMode": cruiseMode = value; return true;
            case "motorTempFront": motorTempFront = value; return true;
            case "motorTempRear": motorTempRear = value; return true;
            case "inverterTempFront": inverterTempFront = value; return true;
            case "inverterTempRear": inverterTempRear = value; return true;
            case "motorRpmFront": motorRpmFront = value; return true;
            case "motorRpmRear": motorRpmRear = value; return true;
            case "pedalAccel": pedalAccel = value; return true;
            case "pedalBrake": pedalBrake = value; return true;
            case "chargeGunState":
                chargeGunState = value;
                recomputeDerived();
                return true;
            case "bmsState":
                bmsState = value;
                recomputeDerived();
                return true;
            case "chargingType": chargingType = value; return true;
            case "chargeRestHour": chargeRestHour = value; return true;
            case "chargeRestMin": chargeRestMin = value; return true;
            case "chargerConnectState": chargerConnectState = value; return true;
            case "chargeConnectIndicator": chargeConnectIndicator = value; return true;
            case "batteryHeatState": batteryHeatState = value; return true;
            case "batteryHeatResult": batteryHeatResult = value; return true;
            case "batteryNeedHeat": batteryNeedHeat = value; return true;
            case "chargeTempCtlState": chargeTempCtlState = value; return true;
            case "acAppointmentFailReason": acAppointmentFailReason = value; return true;
            case "wirelessChargerState": wirelessChargerState = value; return true;
            case "regenLevel": regenLevel = value; return true;
            case "mirrorsFolded": mirrorsFolded = value; return true;
            case "insideTemp": insideTemp = value; return true;
            case "exteriorTemp": exteriorTemp = value; return true;
            case "acStatus": acStatus = value; return true;
            case "acTemp": acTemp = value; return true;
            case "fanLevel": fanLevel = value; return true;
            case "acCirc": acCirc = value; return true;
            case "acDefrostFront": acDefrostFront = value; return true;
            case "acDefrostRear": acDefrostRear = value; return true;
            case "acWindMode": acWindMode = value; return true;
            case "acCtrlMode": acCtrlMode = value; return true;
            case "compressorState": compressorState = value; return true;
            case "ventilationOnlyState": ventilationOnlyState = value; return true;
            case "autoAirMode": autoAirMode = value; return true;
            case "compressorW": compressorW = value; return true;
            case "seatHeatDriver": seatHeatDriver = value; return true;
            case "seatVentDriver": seatVentDriver = value; return true;
            case "seatHeatPassenger": seatHeatPassenger = value; return true;
            case "seatVentPassenger": seatVentPassenger = value; return true;
            case "seatDriverState": seatDriverState = value; return true;
            case "seatDriverVentState": seatDriverVentState = value; return true;
            case "seatPassengerState": seatPassengerState = value; return true;
            case "seatPassengerVentState": seatPassengerVentState = value; return true;
            case "steeringWheelHeatState": steeringWheelHeatState = value; return true;
            case "pm25In": pm25In = value; return true;
            case "pm25Out": pm25Out = value; return true;
            case "tirePressFL": tirePressFL = value; return true;
            case "tirePressFR": tirePressFR = value; return true;
            case "tirePressRL": tirePressRL = value; return true;
            case "tirePressRR": tirePressRR = value; return true;
            case "tyreTempFL": tyreTempFL = value; return true;
            case "tyreTempFR": tyreTempFR = value; return true;
            case "tyreTempRL": tyreTempRL = value; return true;
            case "tyreTempRR": tyreTempRR = value; return true;
            case "doorFL": doorFL = value; return true;
            case "doorFR": doorFR = value; return true;
            case "doorRL": doorRL = value; return true;
            case "doorRR": doorRR = value; return true;
            case "trunk": trunk = value; return true;
            case "luggageDoor": luggageDoor = value; return true;
            case "frontTrunk": frontTrunk = value; return true;
            case "hood": hood = value; return true;
            case "windowFL": windowFL = value; return true;
            case "windowFR": windowFR = value; return true;
            case "windowRL": windowRL = value; return true;
            case "windowRR":
            case "windowRRGen3":
                windowRR = value;
                return true;
            case "sunroof": sunroof = value; return true;
            case "lockFL": lockFL = value; return true;
            case "lightLow": lightLow = value; return true;
            case "lightHigh": lightHigh = value; return true;
            case "lightSide": lightSide = value; return true;
            case "drl": drl = value; return true;
            case "drlAuto": drlAuto = value; return true;
            case "turnSignal": turnSignal = value; return true;
            case "lightLevel": lightLevel = value; return true;
            case "lightAuto": lightAuto = value; return true;
            case "steeringAngle": steeringAngle = value; return true;
            case "seatbeltFL": seatbeltFL = value; return true;
            case "seatbeltFR": seatbeltFR = value; return true;
            case "seatbeltRL": seatbeltRL = value; return true;
            case "seatbeltRM": seatbeltRM = value; return true;
            case "seatbeltRR": seatbeltRR = value; return true;
            case "occupancyFL": occupancyFL = value; return true;
            case "occupancyFR":
            case "occupancyFRAlt":
                occupancyFR = value;
                return true;
            case "occupancyRL": occupancyRL = value; return true;
            case "occupancyRM": occupancyRM = value; return true;
            case "occupancyRR": occupancyRR = value; return true;
            case "keyBatteryStatus": keyBatteryStatus = value; return true;
            case "wiperRelay": wiperRelay = value; return true;
            case "autoWipers": autoWipers = value; return true;
            case "bsdLeft": bsdLeft = value; return true;
            case "bsdRight": bsdRight = value; return true;
            case "bsdState": bsdState = value; return true;
            case "fuelPercent": fuelPercent = value; return true;
            case "fuelRangeKm": fuelRangeKm = value; return true;
            case "mileageHevKm": mileageHevKm = value; return true;
            case "mileageEvKm": mileageEvKm = value; return true;
            case "engineRpm": engineRpm = value; return true;
            default:
                return false;
        }
    }

    public boolean applyDouble(String field, Double value, long nowMs) {
        if (value == null) {
            return false;
        }
        fieldTimestamps.put(field, nowMs);
        lastUpdatedMs = nowMs;
        switch (field) {
            case "soc": soc = (int) Math.round(value); return true;
            case "speed": speed = (int) Math.round(value); return true;
            case "mileage": mileage = value; return true;
            case "power": power = value; return true;
            case "totalElecConsumption": totalElecConsumption = value; return true;
            case "avgConsumptionPhm": avgConsumptionPhm = value; return true;
            case "last50KmElecCon": last50KmElecCon = value; return true;
            case "instantElecCon": instantElecCon = value; return true;
            case "batteryRemainKwh": batteryRemainKwh = value; return true;
            case "voltage12v": voltage12v = value; return true;
            case "maxCellVoltage": maxCellVoltage = value; return true;
            case "minCellVoltage": minCellVoltage = value; return true;
            case "hvCurrent":
                hvCurrent = value;
                recomputeDerived();
                return true;
            case "bmsMaxChargeKw": bmsMaxChargeKw = value; return true;
            case "maxChargeCurrentAllow": maxChargeCurrentAllow = value; return true;
            case "bmsMaxDischargeAllowKw": bmsMaxDischargeAllowKw = value; return true;
            case "motorCurrentFront": motorCurrentFront = value; return true;
            case "motorCurrentRear": motorCurrentRear = value; return true;
            case "chargingCapacity": chargingCapacity = value; return true;
            case "chargingPowerKw": chargingPowerKw = value; return true;
            case "fuelTotalL": fuelTotalL = value; return true;
            default:
                return false;
        }
    }
}
