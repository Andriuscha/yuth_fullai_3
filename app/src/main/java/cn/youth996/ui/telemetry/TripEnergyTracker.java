package cn.youth996.ui.telemetry;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import cn.youth996.ui.core.TripSummaryToast;

/**
 * Трекер расхода энергии и статистики поездок / за текущий день по телеметрии BYD.
 *
 * Разделение учёта энергии (Вариант 2):
 *   - «Поездка» (tripKwhSpent): расход ТОЛЬКО в рамках активной поездки (когда КПП не в P / авто в движении,
 *     за вычетом стоянки в P во время самой поездки). Пока авто стоит в P до старта или после финиша — не растёт.
 *   - «Стоянка» (tripStationaryKwh / dailyStationaryKwh): расход БЕЗ движения в режиме стоянки
 *     (КПП в P, скорость <= 1 км/ч и ремень водителя отстёгнут, либо до начала движения / после завершения поездки).
 *
 * Показатели строки 1 (текущая поездка):
 *   3.1 Потрачено за поездку (кВт·ч): чистый расход активной поездки без стоянки в P.
 *   3.2 Расход от старта / после зарядки (кВт·ч/100 км).
 *   3.3 Расход при движении (кВт·ч/100 км): фиксируется при скорости > 5 км/ч и пути > 100 м.
 *   3.4 Траты на стоянке (кВт·ч): интеграл мощности ВВБ U*I (с фоллбэком на дельту kWh BMS) в режиме стоянки.
 *
 * Показатели строки 2 (итоги за текущий календарный день):
 *   3.6.1 Дневной пробег (км).
 *   3.6.2 Потрачено кВт·ч за день (с учётом нескольких зарядок за день).
 *   3.6.3 Средний расход за день (кВт·ч/100 км).
 *   3.6.4 Дневные траты на стоянке (кВт·ч с точностью 0.01 и % от 3.6.2).
 */
public final class TripEnergyTracker {

    private static final String TAG = "TripEnergyTracker";
    private static final String PREFS_NAME = "trip_energy_tracker_prefs";

    // Пороги завершения поездки и гистерезиса
    private static final long STOP_CONFIRM_DELAY_MS = 20_000L;       // 20 сек в P + отстёгнутый ремень
    private static final long UNBUCKLED_STOP_DELAY_MS = 25_000L;     // 25 сек в P, если ехали без ремня
    private static final long POWER_OFF_CLOSE_DELAY_MS = 180_000L;   // 3 мин с выкл. зажиганием -> закрыть поездку в БД
    private static final long PRE_START_POWER_RESET_MS = 4_000L;     // 4 сек выкл. зажигания до старта -> обновить базу

    private static final String KEY_DAY_KEY = "day_key";
    private static final String KEY_DAY_START_KWH = "day_start_kwh";
    private static final String KEY_DAY_START_MILEAGE = "day_start_mileage";
    private static final String KEY_DAILY_PRE_CHARGE_KWH = "daily_pre_charge_kwh";
    private static final String KEY_DAILY_SEG_START_KWH = "daily_seg_start_kwh";
    private static final String KEY_DAILY_SEG_START_MILEAGE = "daily_seg_start_mileage";
    private static final String KEY_DAILY_STATIONARY_KWH = "daily_stationary_kwh";
    private static final String KEY_DAILY_REGEN_KWH = "daily_regen_kwh";
    private static final String KEY_DAILY_CLIMATE_KWH = "daily_climate_kwh";
    private static final String KEY_DAILY_LAST_SEEN_KWH = "daily_last_seen_kwh";
    private static final String KEY_DAILY_LAST_SEEN_MILEAGE = "daily_last_seen_mileage";
    private static final String KEY_WAS_CHARGING = "was_charging";

    private static final String KEY_TRIP_DAY_KEY = "trip_day_key";
    private static final String KEY_TRIP_START_MS = "trip_start_ms";
    private static final String KEY_TRIP_START_KWH = "trip_start_kwh";
    private static final String KEY_TRIP_START_MILEAGE = "trip_start_mileage";
    private static final String KEY_TRIP_INTEGRATED_KM = "trip_integrated_km";
    private static final String KEY_TRIP_ODO_ANCHOR_KM = "trip_odo_anchor_km";
    private static final String KEY_TRIP_INT_AT_ODO_ANCHOR = "trip_int_at_odo_anchor";
    private static final String KEY_TRIP_STATIONARY_KWH = "trip_stationary_kwh";
    private static final String KEY_TRIP_IN_TRIP_STATIONARY_KWH = "trip_in_trip_stationary_kwh";
    private static final String KEY_TRIP_REGEN_KWH = "trip_regen_kwh";
    private static final String KEY_TRIP_CLIMATE_KWH = "trip_climate_kwh";
    private static final String KEY_TRIP_HAD_MOVE = "trip_had_move";
    private static final String KEY_TRIP_COMPLETED = "trip_completed";
    private static final String KEY_TRIP_END_KWH = "trip_end_kwh";
    private static final String KEY_TRIP_FINAL_DRIVE_KWH = "trip_final_drive_kwh";
    private static final String KEY_TRIP_COMPLETED_DRIVE_CONS = "trip_completed_drive_cons";
    private static final String KEY_DRIVE_ACTIVE = "drive_active";
    private static final String KEY_DRIVE_START_KWH = "drive_start_kwh";
    private static final String KEY_DRIVE_START_DIST = "drive_start_dist";
    private static final String KEY_PENDING_DRIVE_ACTIVE = "pending_drive_active";
    private static final String KEY_PENDING_DRIVE_KWH = "pending_drive_kwh";
    private static final String KEY_PENDING_DRIVE_DIST = "pending_drive_dist";
    private static final String KEY_OBS_DRIVE_BELT = "obs_drive_belt";

    public static final class TripUiState {
        public final Double tripKwhSpent;          // 3.1 (только поездка, без стоянки)
        public final Double consFromStartPer100;   // 3.2
        public final Double drivingConsPer100;     // 3.3
        public final double tripStationaryKwh;     // 3.4 (только стоянка)
        public final double dailyDistanceKm;       // 3.6.1
        public final double dailyTotalKwh;         // 3.6.2
        public final Double dailyAvgPer100;        // 3.6.3
        public final double dailyStationaryKwh;    // 3.6.4
        public final int dailyStationaryPct;       // 3.6.4 (%)
        public final boolean tripCompleted;
        public final double tripRegenKwh;          // Возвращено рекуперацией за поездку (кВт·ч)
        public final double dailyRegenKwh;         // Возвращено рекуперацией за день (кВт·ч)
        public final double tripClimateKwh;        // Потрачено компрессором климата за поездку (кВт·ч)
        public final double dailyClimateKwh;       // Потрачено компрессором климата за день (кВт·ч)

        TripUiState(Double tripKwhSpent, Double consFromStartPer100, Double drivingConsPer100,
                    double tripStationaryKwh, double dailyDistanceKm, double dailyTotalKwh,
                    Double dailyAvgPer100, double dailyStationaryKwh, int dailyStationaryPct,
                    boolean tripCompleted, double tripRegenKwh, double dailyRegenKwh,
                    double tripClimateKwh, double dailyClimateKwh) {
            this.tripKwhSpent = tripKwhSpent;
            this.consFromStartPer100 = consFromStartPer100;
            this.drivingConsPer100 = drivingConsPer100;
            this.tripStationaryKwh = tripStationaryKwh;
            this.dailyDistanceKm = dailyDistanceKm;
            this.dailyTotalKwh = dailyTotalKwh;
            this.dailyAvgPer100 = dailyAvgPer100;
            this.dailyStationaryKwh = dailyStationaryKwh;
            this.dailyStationaryPct = dailyStationaryPct;
            this.tripCompleted = tripCompleted;
            this.tripRegenKwh = tripRegenKwh;
            this.dailyRegenKwh = dailyRegenKwh;
            this.tripClimateKwh = tripClimateKwh;
            this.dailyClimateKwh = dailyClimateKwh;
        }
    }

    private static TripEnergyTracker sInstance;

    public static synchronized TripEnergyTracker get() {
        if (sInstance == null) {
            sInstance = new TripEnergyTracker();
        }
        return sInstance;
    }

    private final Object lock = new Object();
    private boolean loaded = false;

    // Дневное состояние
    private String dayKey = "";
    private double dayStartKwh = -1.0;
    private double dayStartMileageKm = -1.0;
    private double dailyPreChargeKwh = 0.0;
    private double dailySegmentStartKwh = -1.0;
    private double dailySegmentStartMileageKm = -1.0;
    private double dailyStationaryKwh = 0.0;
    private double dailyRegenKwh = 0.0;
    private double dailyClimateKwh = 0.0;
    private double dailyLastSeenKwh = -1.0;
    private double dailyLastSeenMileageKm = -1.0;
    private boolean wasCharging = false;

    // Состояние текущей поездки
    private String tripDayKey = "";
    private long tripStartTimeMs = 0L;
    private double tripStartKwh = -1.0;
    private double tripStartMileageKm = -1.0;
    private double tripIntegratedKm = 0.0;
    private double tripOdoAnchorKm = 0.0;
    private double tripIntegratedAtOdoAnchorKm = 0.0;
    private double tripStationaryKwh = 0.0;
    private double tripInTripStationaryKwh = 0.0;
    private double tripRegenKwh = 0.0;
    private double tripClimateKwh = 0.0;
    private boolean tripHadMoveOrDrive = false;
    private boolean tripCompleted = false;
    private double tripEndKwh = -1.0;
    private double tripFinalDriveKwh = -1.0;
    private double tripCompletedDrivingCons = -1.0;

    // Расход в движении (3.3)
    private boolean drivingActive = false;
    private double drivingStartKwh = -1.0;
    private double drivingStartDistKm = 0.0;
    private boolean pendingDriveActive = false;
    private double pendingDriveStartKwh = -1.0;
    private double pendingDriveStartDistKm = 0.0;

    // Кандидат на завершение поездки (гистерезис против коротких остановок на P)
    private long pendingEndSinceMs = 0L;
    private double pendingEndKwh = -1.0;
    private double pendingEndDistKm = -1.0;
    private double pendingEndStationaryKwh = 0.0;
    private double pendingEndInTripStationaryKwh = 0.0;
    private double pendingEndRegenKwh = 0.0;
    private double pendingEndClimateKwh = 0.0;
    private double pendingEndDrivingCons = -1.0;

    // Снимок состояния перед выключением зажигания
    private long powerOffSinceMs = 0L;
    private double powerOffKwh = -1.0;
    private double powerOffDistKm = -1.0;
    private double powerOffStationaryKwh = 0.0;
    private double powerOffInTripStationaryKwh = 0.0;
    private double powerOffRegenKwh = 0.0;
    private double powerOffClimateKwh = 0.0;
    private double powerOffDrivingCons = -1.0;

    // Вспомогательные рантайм-переменные
    private double lastKnownKwh = -1.0;
    private double lastKnownMileageKm = -1.0;
    private double stationaryRefKwh = -1.0;
    private boolean stationaryPowerUsedInStop = false;
    private long lastTickMs = 0L;
    private int prevSpeed = -1;
    private double prevBatteryPowerW = Double.NaN;
    private double prevCompressorW = Double.NaN;
    private int observedDrivingSeatbeltFL = -1;
    private long lastPersistMs = 0L;
    private long lastDbSyncMs = 0L;

    private TripEnergyTracker() {
    }

    public void ensureLoaded(Context ctx) {
        if (ctx == null) return;
        synchronized (lock) {
            if (!loaded) {
                loadFromPrefs(ctx.getApplicationContext());
                loaded = true;
            }
        }
    }

    public void onTelemetry(Context ctx, BydVehicleSnapshot s) {
        if (ctx == null || s == null) return;
        Context appCtx = ctx.getApplicationContext();
        long nowMs = System.currentTimeMillis();
        String today = currentDayKey(nowMs);
        TripSummaryToast.SummaryData summaryToShow = null;

        synchronized (lock) {
            if (!loaded) {
                loadFromPrefs(appCtx);
                loaded = true;
            }

            Double validKwh = (s.batteryRemainKwh != null && s.batteryRemainKwh > 0.05)
                    ? s.batteryRemainKwh : null;
            Double validMileage = (s.mileage != null && s.mileage > 0.0)
                    ? s.mileage : null;

            if (validKwh != null) {
                lastKnownKwh = validKwh;
            }
            if (validMileage != null) {
                lastKnownMileageKm = validMileage;
                dailyLastSeenMileageKm = validMileage;
            }

            // 1. Смена календарных суток
            if (!today.equals(dayKey)) {
                if (!dayKey.isEmpty()) {
                    flushCurrentDayToDbLocked(appCtx, nowMs);
                }
                dayKey = today;
                dayStartKwh = validKwh != null ? validKwh : -1.0;
                dayStartMileageKm = validMileage != null ? validMileage : -1.0;
                dailyPreChargeKwh = 0.0;
                dailySegmentStartKwh = dayStartKwh;
                dailySegmentStartMileageKm = dayStartMileageKm;
                dailyStationaryKwh = 0.0;
                dailyRegenKwh = 0.0;
                dailyClimateKwh = 0.0;
                dailyLastSeenKwh = dayStartKwh;
                dailyLastSeenMileageKm = dayStartMileageKm;
                wasCharging = isActivelyChargingBattery(s);
                stationaryRefKwh = -1.0;
                stationaryPowerUsedInStop = false;

                if (tripCompleted || !tripHadMoveOrDrive) {
                    resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                }
            }

            // Интервал времени с прошлого пакета телеметрии
            double dtSec = lastTickMs > 0
                    ? Math.min(10.0, Math.max(0.0, (nowMs - lastTickMs) / 1000.0))
                    : 0.0;
            lastTickMs = nowMs;

            // Интеграция пути по скорости (компенсирует 1 км шаг одометра на малых дистанциях)
            if (s.speed != null && s.speed > 0 && dtSec > 0 && !tripCompleted) {
                double avgSpd = prevSpeed >= 0 ? (prevSpeed + s.speed) * 0.5 : s.speed;
                tripIntegratedKm += (avgSpd * dtSec) / 3600.0;
            }
            prevSpeed = s.speed != null ? s.speed : -1;

            // Донастройка стартовых дневных баз
            if (dayStartKwh < 0 && validKwh != null) {
                dayStartKwh = validKwh;
                if (dailySegmentStartKwh < 0) {
                    dailySegmentStartKwh = validKwh;
                }
            }
            if (dayStartMileageKm < 0 && validMileage != null) {
                dayStartMileageKm = Math.max(0.0, validMileage - tripIntegratedKm);
                if (dailySegmentStartMileageKm < 0) {
                    dailySegmentStartMileageKm = dayStartMileageKm;
                }
            }
            if (dailySegmentStartMileageKm < 0 && validMileage != null) {
                dailySegmentStartMileageKm = validMileage;
            }

            // Инициализация стартовых значений поездки
            if (tripStartTimeMs == 0L) {
                tripStartTimeMs = nowMs;
            }
            if (tripDayKey.isEmpty()) {
                tripDayKey = today;
            }
            if (tripStartKwh < 0 && validKwh != null) {
                tripStartKwh = validKwh;
            }
            if (tripStartMileageKm < 0 && validMileage != null) {
                tripStartMileageKm = Math.max(0.0, validMileage - tripIntegratedKm);
                tripOdoAnchorKm = 0.0;
                tripIntegratedAtOdoAnchorKm = tripIntegratedKm;
            }

            updateOdometerAnchorLocked(validMileage);

            // 2. Отслеживание выключения/включения зажигания авто
            boolean isPoweredOff = (s.powerState != null && s.powerState == 0)
                    || (s.accStatus != null && s.accStatus == 0 && (s.powerState == null || s.powerState == 0));
            if (isPoweredOff) {
                if (powerOffSinceMs == 0L) {
                    powerOffSinceMs = nowMs;
                    powerOffKwh = validKwh != null ? validKwh : lastKnownKwh;
                    powerOffDistKm = computeBestTripDistanceKmLocked(validMileage);
                    powerOffStationaryKwh = tripStationaryKwh;
                    powerOffInTripStationaryKwh = tripInTripStationaryKwh;
                    powerOffRegenKwh = tripRegenKwh;
                    powerOffClimateKwh = tripClimateKwh;
                    powerOffDrivingCons = computeCurrentDrivingConsLocked(powerOffDistKm, powerOffKwh);
                } else if (!tripCompleted && tripHadMoveOrDrive
                        && (nowMs - powerOffSinceMs) >= POWER_OFF_CLOSE_DELAY_MS) {
                    double endKwh = powerOffKwh >= 0 ? powerOffKwh
                            : (validKwh != null ? validKwh : lastKnownKwh);
                    double endDist = powerOffDistKm >= 0 ? powerOffDistKm
                            : computeBestTripDistanceKmLocked(validMileage);
                    summaryToShow = finalizeTripLocked(
                            appCtx,
                            powerOffSinceMs,
                            today,
                            endDist,
                            endKwh,
                            powerOffStationaryKwh,
                            powerOffInTripStationaryKwh,
                            powerOffRegenKwh,
                            powerOffClimateKwh,
                            powerOffDrivingCons,
                            "POWER_OFF_TIMEOUT"
                    );
                }
            } else if (s.powerState != null && s.powerState >= 1) {
                if (powerOffSinceMs > 0L) {
                    long offDurMs = nowMs - powerOffSinceMs;
                    if (!tripCompleted) {
                        if (!tripHadMoveOrDrive && offDurMs > PRE_START_POWER_RESET_MS && validKwh != null) {
                            resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                        } else if (tripHadMoveOrDrive && offDurMs >= POWER_OFF_CLOSE_DELAY_MS) {
                            double endKwh = powerOffKwh >= 0 ? powerOffKwh
                                    : (validKwh != null ? validKwh : lastKnownKwh);
                            double endDist = powerOffDistKm >= 0 ? powerOffDistKm
                                    : computeBestTripDistanceKmLocked(validMileage);
                            summaryToShow = finalizeTripLocked(
                                    appCtx,
                                    powerOffSinceMs,
                                    today,
                                    endDist,
                                    endKwh,
                                    powerOffStationaryKwh,
                                    powerOffInTripStationaryKwh,
                                    powerOffRegenKwh,
                                    powerOffClimateKwh,
                                    powerOffDrivingCons,
                                    "POWER_OFF_RESUME"
                            );
                            resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                        }
                    }
                }
                powerOffSinceMs = 0L;
                powerOffKwh = -1.0;
                powerOffDistKm = -1.0;
            }

            // 3. Обработка зарядок в течение дня
            boolean charging = isActivelyChargingBattery(s);
            if (!wasCharging && charging) {
                if (dailySegmentStartKwh >= 0 && validKwh != null) {
                    dailyPreChargeKwh += Math.max(0.0, dailySegmentStartKwh - validKwh);
                } else if (dailySegmentStartKwh >= 0 && dailyLastSeenKwh >= 0) {
                    dailyPreChargeKwh += Math.max(0.0, dailySegmentStartKwh - dailyLastSeenKwh);
                }
                wasCharging = true;
                stationaryRefKwh = -1.0;
                stationaryPowerUsedInStop = false;
            } else if (wasCharging && charging) {
                if (validKwh != null) {
                    dailySegmentStartKwh = validKwh;
                }
                if (validMileage != null) {
                    dailySegmentStartMileageKm = validMileage;
                }
            } else if (wasCharging && !charging) {
                wasCharging = false;
                if (validKwh != null) {
                    dailySegmentStartKwh = validKwh;
                }
                if (validMileage != null) {
                    dailySegmentStartMileageKm = validMileage;
                }
            } else if (!charging && dailyLastSeenKwh >= 0 && validKwh != null
                    && validKwh > dailyLastSeenKwh + 0.5) {
                if (dailySegmentStartKwh >= 0) {
                    dailyPreChargeKwh += Math.max(0.0, dailySegmentStartKwh - dailyLastSeenKwh);
                }
                dailySegmentStartKwh = validKwh;
                if (validMileage != null) {
                    dailySegmentStartMileageKm = validMileage;
                }
                if (tripCompleted || !tripHadMoveOrDrive) {
                    resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                }
            }

            if (validKwh != null) {
                dailyLastSeenKwh = validKwh;
            }

            Integer effGear = s.gear != null ? s.gear : s.gearActual;
            boolean isGearP = effGear == null || effGear == 1;
            boolean isDriveGear = effGear != null && (effGear == 2 || effGear == 4 || effGear == 5 || effGear == 6);
            boolean movingOrNonP = isDriveGear || (s.speed != null && s.speed >= 3);
            boolean isStopped = s.speed == null || s.speed <= 1;
            boolean beltUnbuckled = isDriverSeatbeltUnbuckled(s);

            if (movingOrNonP && s.seatbeltFL != null) {
                if (s.seatbeltFL == 0) {
                    observedDrivingSeatbeltFL = 0;
                } else if (observedDrivingSeatbeltFL != 0) {
                    observedDrivingSeatbeltFL = s.seatbeltFL;
                }
            }

            // 4. Начало новой поездки после завершения предыдущей
            if (tripCompleted && movingOrNonP) {
                resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                tripHadMoveOrDrive = true;
                if (s.seatbeltFL != null && s.seatbeltFL == 0) {
                    observedDrivingSeatbeltFL = 0;
                }
                Log.i(TAG, "Новая поездка начата: gear=" + effGear + " speed=" + s.speed
                        + " startKwh=" + tripStartKwh);
            }

            double bestTripKm = computeBestTripDistanceKmLocked(validMileage);
            if (!tripCompleted && (movingOrNonP || bestTripKm >= 0.05)) {
                tripHadMoveOrDrive = true;
            }

            // Определение режима «Стоянка»:
            // машина стоит (<= 1 км/ч), не заряжается, КПП в P и (ремень отстёгнут ИЛИ движение ещё не начато ИЛИ поездка завершена)
            boolean isParkingStandby = !charging && isStopped && isGearP
                    && (beltUnbuckled || !tripHadMoveOrDrive || tripCompleted);

            // Пока поездка ещё не начата (!tripHadMoveOrDrive) и машина в режиме стоянки в P —
            // удерживаем старт поездки на текущем остатке батареи, чтобы ячейка «Поездка» оставалась 0.00,
            // а весь расход шёл строго в «Стоянка».
            if (!tripCompleted && !tripHadMoveOrDrive && isParkingStandby) {
                tripStartTimeMs = nowMs;
                if (validKwh != null) {
                    tripStartKwh = validKwh;
                } else if (lastKnownKwh >= 0) {
                    tripStartKwh = lastKnownKwh;
                }
                if (validMileage != null) {
                    tripStartMileageKm = validMileage;
                }
                tripIntegratedKm = 0.0;
                tripOdoAnchorKm = 0.0;
                tripIntegratedAtOdoAnchorKm = 0.0;
                tripRegenKwh = 0.0;
                tripInTripStationaryKwh = 0.0;
            }

            // 5. Интегрирование мощности ВВБ (U*I), рекуперации, климата и расхода на стоянке
            Double curBatPowerW = getValidBatteryPowerW(s);
            if (dtSec > 0 && curBatPowerW != null) {
                double avgPowerW = !Double.isNaN(prevBatteryPowerW)
                        ? (prevBatteryPowerW + curBatPowerW) * 0.5
                        : curBatPowerW;
                double deltaKwh = (avgPowerW * dtSec) / 3_600_000.0;

                // Рекуперация учитывается только во время поездки при движении
                if (!charging && !isParkingStandby && s.speed != null && s.speed > 0 && deltaKwh < 0.0) {
                    double regen = -deltaKwh;
                    if (regen < 1.0) {
                        if (!tripCompleted) {
                            tripRegenKwh += regen;
                        }
                        dailyRegenKwh += regen;
                    }
                }

                // Расход на стоянке: в режиме isParkingStandby берем модуль мощности разряда
                if (isParkingStandby && Math.abs(deltaKwh) > 0.0 && Math.abs(deltaKwh) < 1.0) {
                    double parkStepKwh = Math.abs(deltaKwh);
                    stationaryPowerUsedInStop = true;
                    tripStationaryKwh += parkStepKwh;
                    dailyStationaryKwh += parkStepKwh;
                    if (tripHadMoveOrDrive && !tripCompleted) {
                        tripInTripStationaryKwh += parkStepKwh;
                    }
                }
            }
            prevBatteryPowerW = curBatPowerW != null ? curBatPowerW : Double.NaN;

            Double curCompW = (s.compressorW != null && s.compressorW >= 0 && s.compressorW <= 15_000)
                    ? s.compressorW.doubleValue() : null;
            if (dtSec > 0 && curCompW != null) {
                double avgCompW = !Double.isNaN(prevCompressorW)
                        ? (prevCompressorW + curCompW) * 0.5
                        : curCompW;
                double compKwh = (avgCompW * dtSec) / 3_600_000.0;
                if (compKwh > 0.0 && compKwh < 0.5) {
                    if (!tripCompleted || isParkingStandby) {
                        tripClimateKwh += compKwh;
                    }
                    dailyClimateKwh += compKwh;
                }
            }
            prevCompressorW = curCompW != null ? curCompW : Double.NaN;

            // Фоллбэк по шагу остатка батареи BMS (если мощность ВВБ на стоянке не отдавалась)
            if (isParkingStandby && validKwh != null) {
                if (stationaryRefKwh < 0) {
                    stationaryRefKwh = validKwh;
                } else if (validKwh < stationaryRefKwh) {
                    double drop = stationaryRefKwh - validKwh;
                    if (!stationaryPowerUsedInStop && drop > 0.0 && drop < 15.0) {
                        tripStationaryKwh += drop;
                        dailyStationaryKwh += drop;
                        if (tripHadMoveOrDrive && !tripCompleted) {
                            tripInTripStationaryKwh += drop;
                        }
                    }
                    stationaryRefKwh = validKwh;
                }
            } else {
                stationaryRefKwh = -1.0;
                stationaryPowerUsedInStop = false;
            }

            // 6. Расход при движении (3.3): скорость > 5 км/ч и путь > 100 м
            if (!tripCompleted && !isParkingStandby && validKwh != null) {
                if (!drivingActive && !pendingDriveActive && s.speed != null && s.speed > 5) {
                    pendingDriveActive = true;
                    pendingDriveStartKwh = validKwh;
                    pendingDriveStartDistKm = bestTripKm;
                }
                if (pendingDriveActive && !drivingActive) {
                    double drivenSincePending = bestTripKm - pendingDriveStartDistKm;
                    if (drivenSincePending > 0.1) {
                        drivingActive = true;
                        drivingStartKwh = pendingDriveStartKwh;
                        drivingStartDistKm = pendingDriveStartDistKm;
                    }
                }
            }

            // 7. Окончание поездки с гистерезисом против коротких остановок
            if (!tripCompleted && tripHadMoveOrDrive) {
                boolean stoppedInP = isGearP && isStopped;
                boolean driverDoorOpened = s.doorFL != null && s.doorFL == 1;
                if (stoppedInP && (beltUnbuckled || observedDrivingSeatbeltFL > 0)) {
                    double evalKwh = validKwh != null ? validKwh : (lastKnownKwh >= 0 ? lastKnownKwh : -1.0);
                    if (pendingEndSinceMs == 0L) {
                        pendingEndSinceMs = nowMs;
                        pendingEndKwh = evalKwh;
                        pendingEndDistKm = bestTripKm;
                        pendingEndStationaryKwh = tripStationaryKwh;
                        pendingEndInTripStationaryKwh = tripInTripStationaryKwh;
                        pendingEndRegenKwh = tripRegenKwh;
                        pendingEndClimateKwh = tripClimateKwh;
                        pendingEndDrivingCons = computeCurrentDrivingConsLocked(bestTripKm, evalKwh);
                    }
                    long holdMs = nowMs - pendingEndSinceMs;
                    long requiredDelayMs = beltUnbuckled ? STOP_CONFIRM_DELAY_MS : UNBUCKLED_STOP_DELAY_MS;
                    boolean immediateExit = beltUnbuckled && (driverDoorOpened || isPoweredOff);
                    if (immediateExit || holdMs >= requiredDelayMs) {
                        double finalEndKwh = pendingEndKwh >= 0 ? pendingEndKwh : evalKwh;
                        double finalDist = pendingEndDistKm >= 0 ? pendingEndDistKm : bestTripKm;
                        summaryToShow = finalizeTripLocked(
                                appCtx,
                                pendingEndSinceMs,
                                today,
                                finalDist,
                                finalEndKwh,
                                pendingEndStationaryKwh,
                                pendingEndInTripStationaryKwh,
                                pendingEndRegenKwh,
                                pendingEndClimateKwh,
                                pendingEndDrivingCons,
                                immediateExit ? "P_BELT_DOOR_OR_OFF" : "P_BELT_HOLD_20S"
                        );
                    }
                } else if (!stoppedInP || (!beltUnbuckled && observedDrivingSeatbeltFL <= 0)) {
                    if (pendingEndSinceMs > 0L) {
                        Log.d(TAG, "Короткая остановка в P отменена, поездка продолжается");
                        clearPendingEndLocked();
                    }
                }
            }

            if (summaryToShow != null) {
                saveToPrefs(appCtx);
                lastPersistMs = nowMs;
            } else {
                if (nowMs - lastPersistMs >= 4000L) {
                    saveToPrefs(appCtx);
                    lastPersistMs = nowMs;
                }
                if (nowMs - lastDbSyncMs >= 15_000L) {
                    flushCurrentDayToDbLocked(appCtx, nowMs);
                    lastDbSyncMs = nowMs;
                }
            }
        }

        if (summaryToShow != null) {
            TripSummaryToast.show(appCtx, summaryToShow);
        }
    }

    public TripUiState getUiState(Context ctx) {
        ensureLoaded(ctx);
        synchronized (lock) {
            double kwhNow = lastKnownKwh;
            double mileageNow = lastKnownMileageKm;
            boolean hasKwh = kwhNow >= 0;

            double tripEvalKwh = (tripCompleted && tripEndKwh >= 0) ? tripEndKwh : kwhNow;
            boolean hasTripEvalKwh = tripEvalKwh >= 0;

            // Вариант 2: «Поездка» — чистый расход активной поездки без стоянки в P
            Double tripKwhSpent;
            if (!tripHadMoveOrDrive && !tripCompleted) {
                tripKwhSpent = hasKwh ? 0.0 : null;
            } else if (tripCompleted && tripFinalDriveKwh >= 0) {
                tripKwhSpent = tripFinalDriveKwh;
            } else if (tripStartKwh >= 0 && hasTripEvalKwh) {
                double grossTripKwh = Math.max(0.0, tripStartKwh - tripEvalKwh);
                tripKwhSpent = Math.max(0.0, grossTripKwh - Math.max(0.0, tripInTripStationaryKwh));
            } else {
                tripKwhSpent = null;
            }

            double dailyDist = (dayStartMileageKm >= 0 && mileageNow >= 0)
                    ? Math.max(0.0, mileageNow - dayStartMileageKm)
                    : 0.0;

            double currentSeg = (dailySegmentStartKwh >= 0 && hasKwh && !wasCharging)
                    ? Math.max(0.0, dailySegmentStartKwh - kwhNow)
                    : 0.0;
            double dailyTotal = Math.max(0.0, dailyPreChargeKwh + currentSeg);

            Double consFromStart = null;
            double segDist = (dailySegmentStartMileageKm >= 0 && mileageNow >= 0)
                    ? Math.max(0.0, mileageNow - dailySegmentStartMileageKm)
                    : dailyDist;
            if (dailySegmentStartKwh >= 0 && hasKwh && !wasCharging && segDist >= 0.1) {
                double segDelta = dailySegmentStartKwh - kwhNow;
                if (segDelta >= -0.05) {
                    consFromStart = roundToTenth((Math.max(0.0, segDelta) / segDist) * 100.0);
                }
            } else if (dailyDist >= 0.1) {
                double netDriveKwh = Math.max(0.0, dailyTotal - dailyStationaryKwh);
                consFromStart = roundToTenth((netDriveKwh / dailyDist) * 100.0);
            }

            Double drivingCons = null;
            double bestTripKm = computeBestTripDistanceKmLocked(mileageNow >= 0 ? mileageNow : null);
            if (tripCompleted && tripCompletedDrivingCons >= 0) {
                drivingCons = tripCompletedDrivingCons;
            } else if (drivingActive && drivingStartKwh >= 0 && hasTripEvalKwh) {
                double driveDist = bestTripKm - drivingStartDistKm;
                if (driveDist > 0.1) {
                    double driveDelta = Math.max(0.0, drivingStartKwh - tripEvalKwh);
                    drivingCons = roundToTenth((driveDelta / driveDist) * 100.0);
                }
            }

            Double dailyAvg = dailyDist >= 0.1
                    ? roundToTenth((dailyTotal / dailyDist) * 100.0)
                    : null;

            int stationaryPct = dailyTotal >= 0.01
                    ? (int) Math.min(100L, Math.round((dailyStationaryKwh / dailyTotal) * 100.0))
                    : 0;

            return new TripUiState(
                    tripKwhSpent,
                    consFromStart,
                    drivingCons,
                    Math.max(0.0, tripStationaryKwh),
                    dailyDist,
                    dailyTotal,
                    dailyAvg,
                    Math.max(0.0, dailyStationaryKwh),
                    stationaryPct,
                    tripCompleted,
                    Math.max(0.0, tripRegenKwh),
                    Math.max(0.0, dailyRegenKwh),
                    Math.max(0.0, tripClimateKwh),
                    Math.max(0.0, dailyClimateKwh)
            );
        }
    }

    public void resetCurrentTrip(Context ctx) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        synchronized (lock) {
            Double k = lastKnownKwh >= 0 ? lastKnownKwh : null;
            Double m = lastKnownMileageKm >= 0 ? lastKnownMileageKm : null;
            resetTripBaselineLocked(System.currentTimeMillis(), k, m, currentDayKey(System.currentTimeMillis()));
            saveToPrefs(appCtx);
        }
    }

    public void resetDailyStats(Context ctx) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        long now = System.currentTimeMillis();
        String today = currentDayKey(now);
        synchronized (lock) {
            Double k = lastKnownKwh >= 0 ? lastKnownKwh : null;
            Double m = lastKnownMileageKm >= 0 ? lastKnownMileageKm : null;
            dayKey = today;
            dayStartKwh = k != null ? k : -1.0;
            dayStartMileageKm = m != null ? m : -1.0;
            dailyPreChargeKwh = 0.0;
            dailySegmentStartKwh = dayStartKwh;
            dailySegmentStartMileageKm = dayStartMileageKm;
            dailyStationaryKwh = 0.0;
            dailyRegenKwh = 0.0;
            dailyClimateKwh = 0.0;
            dailyLastSeenKwh = dayStartKwh;
            dailyLastSeenMileageKm = dayStartMileageKm;
            wasCharging = false;
            stationaryRefKwh = -1.0;
            stationaryPowerUsedInStop = false;
            resetTripBaselineLocked(now, k, m, today);
            saveToPrefs(appCtx);
            try {
                TripHistoryDb.get(appCtx).resetDayStats(today, now);
            } catch (Throwable t) {
                Log.w(TAG, "Ошибка сброса дня в БД: " + t.getMessage());
            }
        }
    }

    public void syncTodayToDb(Context ctx) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        ensureLoaded(appCtx);
        synchronized (lock) {
            flushCurrentDayToDbLocked(appCtx, System.currentTimeMillis());
        }
    }

    private TripSummaryToast.SummaryData finalizeTripLocked(
            Context appCtx, long endTimestampMs, String today,
            double finalDistKm, double endKwh,
            double finalTotalStationaryKwh, double finalInTripStationaryKwh,
            double finalRegenKwh, double finalClimateKwh, double finalDrivingCons,
            String reason) {
        tripCompleted = true;
        tripEndKwh = endKwh;
        tripCompletedDrivingCons = finalDrivingCons;
        clearPendingEndLocked();

        long effectiveEndMs = endTimestampMs > 0 ? endTimestampMs : System.currentTimeMillis();
        long durationMs = Math.max(0L, effectiveEndMs - tripStartTimeMs);
        double grossTripKwh = (tripStartKwh >= 0 && endKwh >= 0)
                ? Math.max(0.0, tripStartKwh - endKwh)
                : 0.0;
        double pureDriveTripKwh = Math.max(0.0, grossTripKwh - Math.max(0.0, finalInTripStationaryKwh));
        tripFinalDriveKwh = pureDriveTripKwh;

        double avgSpeedKmh = durationMs >= 5000L
                ? (finalDistKm / (durationMs / 3600000.0))
                : 0.0;
        double avgConsPer100 = finalDistKm >= 0.05
                ? (pureDriveTripKwh / finalDistKm) * 100.0
                : -1.0;

        String recordDay = (tripDayKey != null && !tripDayKey.isEmpty()) ? tripDayKey : today;
        try {
            TripHistoryDb.get(appCtx).recordCompletedTrip(new TripHistoryDb.TripRecord(
                    0L,
                    recordDay,
                    tripStartTimeMs > 0 ? tripStartTimeMs : effectiveEndMs,
                    effectiveEndMs,
                    durationMs,
                    finalDistKm,
                    pureDriveTripKwh,
                    Math.max(0.0, finalTotalStationaryKwh),
                    avgSpeedKmh,
                    avgConsPer100,
                    tripCompletedDrivingCons,
                    Math.max(0.0, finalRegenKwh),
                    Math.max(0.0, finalClimateKwh),
                    reason
            ));
            flushCurrentDayToDbLocked(appCtx, effectiveEndMs);
            lastDbSyncMs = effectiveEndMs;
        } catch (Throwable t) {
            Log.w(TAG, "Ошибка записи поездки в БД: " + t.getMessage());
        }
        Log.i(TAG, "Поездка завершена (" + reason + "): km="
                + String.format(Locale.US, "%.2f", finalDistKm)
                + " driveKwh=" + String.format(Locale.US, "%.2f", pureDriveTripKwh)
                + " parkKwh=" + String.format(Locale.US, "%.2f", finalTotalStationaryKwh)
                + " regenKwh=" + String.format(Locale.US, "%.2f", finalRegenKwh));

        return new TripSummaryToast.SummaryData(
                durationMs,
                finalDistKm,
                pureDriveTripKwh,
                Math.max(0.0, finalTotalStationaryKwh),
                Math.max(0.0, finalRegenKwh),
                Math.max(0.0, finalClimateKwh),
                avgSpeedKmh,
                avgConsPer100,
                tripCompletedDrivingCons
        );
    }

    private double computeCurrentDrivingConsLocked(double currentTripDistKm, double currentKwh) {
        if (drivingActive && drivingStartKwh >= 0 && currentKwh >= 0) {
            double driveDist = currentTripDistKm - drivingStartDistKm;
            if (driveDist > 0.1) {
                return roundToTenth((Math.max(0.0, drivingStartKwh - currentKwh) / driveDist) * 100.0);
            }
        }
        return -1.0;
    }

    private void clearPendingEndLocked() {
        pendingEndSinceMs = 0L;
        pendingEndKwh = -1.0;
        pendingEndDistKm = -1.0;
        pendingEndStationaryKwh = 0.0;
        pendingEndInTripStationaryKwh = 0.0;
        pendingEndRegenKwh = 0.0;
        pendingEndClimateKwh = 0.0;
        pendingEndDrivingCons = -1.0;
    }

    private void flushCurrentDayToDbLocked(Context appCtx, long nowMs) {
        if (dayKey == null || dayKey.isEmpty()) return;
        double mileageRef = lastKnownMileageKm >= 0 ? lastKnownMileageKm : dailyLastSeenMileageKm;
        double kwhRef = lastKnownKwh >= 0 ? lastKnownKwh : dailyLastSeenKwh;
        double dist = (dayStartMileageKm >= 0 && mileageRef >= 0)
                ? Math.max(0.0, mileageRef - dayStartMileageKm)
                : 0.0;
        double currentSeg = (dailySegmentStartKwh >= 0 && kwhRef >= 0 && !wasCharging)
                ? Math.max(0.0, dailySegmentStartKwh - kwhRef)
                : 0.0;
        double total = Math.max(0.0, dailyPreChargeKwh + currentSeg);
        double park = Math.max(0.0, dailyStationaryKwh);
        double regen = Math.max(0.0, dailyRegenKwh);
        double climate = Math.max(0.0, dailyClimateKwh);
        double avg = dist >= 0.1 ? roundToTenth((total / dist) * 100.0) : -1.0;
        if (dist <= 0.0 && total <= 0.0 && park <= 0.0) {
            return;
        }
        try {
            TripHistoryDb.get(appCtx).upsertDailyStats(dayKey, dist, total, park, avg, regen, climate, nowMs);
        } catch (Throwable t) {
            Log.w(TAG, "Ошибка сохранения суточных итогов в БД: " + t.getMessage());
        }
    }

    private void resetTripBaselineLocked(long nowMs, Double currentKwh, Double currentMileage, String today) {
        tripDayKey = today;
        tripStartTimeMs = nowMs;
        tripStartKwh = currentKwh != null ? currentKwh : -1.0;
        tripStartMileageKm = currentMileage != null ? currentMileage : -1.0;
        tripIntegratedKm = 0.0;
        tripOdoAnchorKm = 0.0;
        tripIntegratedAtOdoAnchorKm = 0.0;
        tripStationaryKwh = 0.0;
        tripInTripStationaryKwh = 0.0;
        tripRegenKwh = 0.0;
        tripClimateKwh = 0.0;
        tripHadMoveOrDrive = false;
        tripCompleted = false;
        tripEndKwh = -1.0;
        tripFinalDriveKwh = -1.0;
        tripCompletedDrivingCons = -1.0;
        drivingActive = false;
        drivingStartKwh = -1.0;
        drivingStartDistKm = 0.0;
        pendingDriveActive = false;
        pendingDriveStartKwh = -1.0;
        pendingDriveStartDistKm = 0.0;
        observedDrivingSeatbeltFL = -1;
        stationaryRefKwh = -1.0;
        stationaryPowerUsedInStop = false;
        clearPendingEndLocked();
    }

    private void updateOdometerAnchorLocked(Double currentMileage) {
        if (currentMileage == null || tripStartMileageKm < 0) {
            return;
        }
        double odoDelta = Math.max(0.0, currentMileage - tripStartMileageKm);
        if (odoDelta >= tripOdoAnchorKm + 0.5) {
            tripOdoAnchorKm = odoDelta;
            tripIntegratedAtOdoAnchorKm = tripIntegratedKm;
        }
    }

    private double computeBestTripDistanceKmLocked(Double currentMileage) {
        double odoDelta = (currentMileage != null && tripStartMileageKm >= 0)
                ? Math.max(0.0, currentMileage - tripStartMileageKm)
                : 0.0;
        if (odoDelta < 0.99) {
            return Math.max(0.0, tripIntegratedKm);
        }
        double anchor = Math.max(odoDelta, tripOdoAnchorKm);
        double subKmTail = Math.max(0.0, Math.min(0.99, tripIntegratedKm - tripIntegratedAtOdoAnchorKm));
        return anchor + subKmTail;
    }

    private boolean isActivelyChargingBattery(BydVehicleSnapshot s) {
        if (s.bmsState != null) {
            if (s.bmsState == 1) {
                return s.hvCurrent == null || s.hvCurrent <= 0.5;
            }
            if (s.bmsState == 2 || s.bmsState == 13) {
                return false;
            }
        }
        if (s.chargingStatus != null && s.chargingStatus == 1) {
            return s.hvCurrent == null || s.hvCurrent <= 0.5;
        }
        return s.chargeGunState != null && s.chargeGunState == 1
                && s.chargingPowerKw != null && s.chargingPowerKw > 0.2
                && (s.hvCurrent == null || s.hvCurrent <= 0.5);
    }

    private Double getValidBatteryPowerW(BydVehicleSnapshot s) {
        Double w = s.batteryPowerW;
        if (w == null && s.hvVoltage != null && s.hvCurrent != null) {
            w = s.hvVoltage * s.hvCurrent;
        }
        if (w == null || Double.isNaN(w) || Double.isInfinite(w)) {
            return null;
        }
        return Math.abs(w) <= 350_000.0 ? w : null;
    }

    private boolean isDriverSeatbeltUnbuckled(BydVehicleSnapshot s) {
        if (s.seatbeltFL == null) {
            return false;
        }
        return s.seatbeltFL != 0;
    }

    private static double roundToTenth(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String currentDayKey(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms));
    }

    private void loadFromPrefs(Context appCtx) {
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long nowMs = System.currentTimeMillis();
        String today = currentDayKey(nowMs);
        String savedDay = sp.getString(KEY_DAY_KEY, "");
        if (today.equals(savedDay)) {
            dayKey = savedDay;
            dayStartKwh = readDouble(sp, KEY_DAY_START_KWH, -1.0);
            dayStartMileageKm = readDouble(sp, KEY_DAY_START_MILEAGE, -1.0);
            dailyPreChargeKwh = readDouble(sp, KEY_DAILY_PRE_CHARGE_KWH, 0.0);
            dailySegmentStartKwh = readDouble(sp, KEY_DAILY_SEG_START_KWH, -1.0);
            dailySegmentStartMileageKm = readDouble(sp, KEY_DAILY_SEG_START_MILEAGE, dayStartMileageKm);
            dailyStationaryKwh = readDouble(sp, KEY_DAILY_STATIONARY_KWH, 0.0);
            dailyRegenKwh = readDouble(sp, KEY_DAILY_REGEN_KWH, 0.0);
            dailyClimateKwh = readDouble(sp, KEY_DAILY_CLIMATE_KWH, 0.0);
            dailyLastSeenKwh = readDouble(sp, KEY_DAILY_LAST_SEEN_KWH, -1.0);
            dailyLastSeenMileageKm = readDouble(sp, KEY_DAILY_LAST_SEEN_MILEAGE, -1.0);
            wasCharging = sp.getBoolean(KEY_WAS_CHARGING, false);
        } else {
            if (!savedDay.isEmpty()) {
                double oldStartKwh = readDouble(sp, KEY_DAY_START_KWH, -1.0);
                double oldStartMile = readDouble(sp, KEY_DAY_START_MILEAGE, -1.0);
                double oldPre = readDouble(sp, KEY_DAILY_PRE_CHARGE_KWH, 0.0);
                double oldSeg = readDouble(sp, KEY_DAILY_SEG_START_KWH, -1.0);
                double oldPark = Math.max(0.0, readDouble(sp, KEY_DAILY_STATIONARY_KWH, 0.0));
                double oldRegen = Math.max(0.0, readDouble(sp, KEY_DAILY_REGEN_KWH, 0.0));
                double oldClimate = Math.max(0.0, readDouble(sp, KEY_DAILY_CLIMATE_KWH, 0.0));
                double oldLastKwh = readDouble(sp, KEY_DAILY_LAST_SEEN_KWH, -1.0);
                double oldLastMile = readDouble(sp, KEY_DAILY_LAST_SEEN_MILEAGE, -1.0);
                boolean oldCharging = sp.getBoolean(KEY_WAS_CHARGING, false);
                double oldDist = (oldStartMile >= 0 && oldLastMile >= 0)
                        ? Math.max(0.0, oldLastMile - oldStartMile) : 0.0;
                double oldSegSpent = (oldSeg >= 0 && oldLastKwh >= 0 && !oldCharging)
                        ? Math.max(0.0, oldSeg - oldLastKwh)
                        : ((oldStartKwh >= 0 && oldLastKwh >= 0 && !oldCharging)
                           ? Math.max(0.0, oldStartKwh - oldLastKwh) : 0.0);
                double oldTotal = Math.max(0.0, oldPre + oldSegSpent);
                double oldAvg = oldDist >= 0.1 ? roundToTenth((oldTotal / oldDist) * 100.0) : -1.0;
                if (oldDist > 0.0 || oldTotal > 0.0 || oldPark > 0.0) {
                    try {
                        TripHistoryDb.get(appCtx).upsertDailyStats(
                                savedDay, oldDist, oldTotal, oldPark, oldAvg, oldRegen, oldClimate, nowMs);
                    } catch (Throwable t) {
                        Log.w(TAG, "Ошибка переноса прошлого дня в БД: " + t.getMessage());
                    }
                }
            }
            dayKey = today;
        }

        String savedTripDay = sp.getString(KEY_TRIP_DAY_KEY, "");
        if (today.equals(savedTripDay)) {
            tripDayKey = savedTripDay;
            tripStartTimeMs = sp.getLong(KEY_TRIP_START_MS, 0L);
            tripStartKwh = readDouble(sp, KEY_TRIP_START_KWH, -1.0);
            tripStartMileageKm = readDouble(sp, KEY_TRIP_START_MILEAGE, -1.0);
            tripIntegratedKm = readDouble(sp, KEY_TRIP_INTEGRATED_KM, 0.0);
            tripOdoAnchorKm = readDouble(sp, KEY_TRIP_ODO_ANCHOR_KM, 0.0);
            tripIntegratedAtOdoAnchorKm = readDouble(sp, KEY_TRIP_INT_AT_ODO_ANCHOR, 0.0);
            tripStationaryKwh = readDouble(sp, KEY_TRIP_STATIONARY_KWH, 0.0);
            tripInTripStationaryKwh = readDouble(sp, KEY_TRIP_IN_TRIP_STATIONARY_KWH, tripStationaryKwh);
            tripRegenKwh = readDouble(sp, KEY_TRIP_REGEN_KWH, 0.0);
            tripClimateKwh = readDouble(sp, KEY_TRIP_CLIMATE_KWH, 0.0);
            tripHadMoveOrDrive = sp.getBoolean(KEY_TRIP_HAD_MOVE, false);
            tripCompleted = sp.getBoolean(KEY_TRIP_COMPLETED, false);
            tripEndKwh = readDouble(sp, KEY_TRIP_END_KWH, -1.0);
            tripFinalDriveKwh = readDouble(sp, KEY_TRIP_FINAL_DRIVE_KWH, -1.0);
            tripCompletedDrivingCons = readDouble(sp, KEY_TRIP_COMPLETED_DRIVE_CONS, -1.0);
            drivingActive = sp.getBoolean(KEY_DRIVE_ACTIVE, false);
            drivingStartKwh = readDouble(sp, KEY_DRIVE_START_KWH, -1.0);
            drivingStartDistKm = readDouble(sp, KEY_DRIVE_START_DIST, 0.0);
            pendingDriveActive = sp.getBoolean(KEY_PENDING_DRIVE_ACTIVE, false);
            pendingDriveStartKwh = readDouble(sp, KEY_PENDING_DRIVE_KWH, -1.0);
            pendingDriveStartDistKm = readDouble(sp, KEY_PENDING_DRIVE_DIST, 0.0);
            observedDrivingSeatbeltFL = sp.getInt(KEY_OBS_DRIVE_BELT, -1);
        }
    }

    private void saveToPrefs(Context appCtx) {
        SharedPreferences.Editor ed = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        ed.putString(KEY_DAY_KEY, dayKey);
        putDouble(ed, KEY_DAY_START_KWH, dayStartKwh);
        putDouble(ed, KEY_DAY_START_MILEAGE, dayStartMileageKm);
        putDouble(ed, KEY_DAILY_PRE_CHARGE_KWH, dailyPreChargeKwh);
        putDouble(ed, KEY_DAILY_SEG_START_KWH, dailySegmentStartKwh);
        putDouble(ed, KEY_DAILY_SEG_START_MILEAGE, dailySegmentStartMileageKm);
        putDouble(ed, KEY_DAILY_STATIONARY_KWH, dailyStationaryKwh);
        putDouble(ed, KEY_DAILY_REGEN_KWH, dailyRegenKwh);
        putDouble(ed, KEY_DAILY_CLIMATE_KWH, dailyClimateKwh);
        putDouble(ed, KEY_DAILY_LAST_SEEN_KWH, dailyLastSeenKwh);
        putDouble(ed, KEY_DAILY_LAST_SEEN_MILEAGE, dailyLastSeenMileageKm);
        ed.putBoolean(KEY_WAS_CHARGING, wasCharging);

        ed.putString(KEY_TRIP_DAY_KEY, tripDayKey);
        ed.putLong(KEY_TRIP_START_MS, tripStartTimeMs);
        putDouble(ed, KEY_TRIP_START_KWH, tripStartKwh);
        putDouble(ed, KEY_TRIP_START_MILEAGE, tripStartMileageKm);
        putDouble(ed, KEY_TRIP_INTEGRATED_KM, tripIntegratedKm);
        putDouble(ed, KEY_TRIP_ODO_ANCHOR_KM, tripOdoAnchorKm);
        putDouble(ed, KEY_TRIP_INT_AT_ODO_ANCHOR, tripIntegratedAtOdoAnchorKm);
        putDouble(ed, KEY_TRIP_STATIONARY_KWH, tripStationaryKwh);
        putDouble(ed, KEY_TRIP_IN_TRIP_STATIONARY_KWH, tripInTripStationaryKwh);
        putDouble(ed, KEY_TRIP_REGEN_KWH, tripRegenKwh);
        putDouble(ed, KEY_TRIP_CLIMATE_KWH, tripClimateKwh);
        ed.putBoolean(KEY_TRIP_HAD_MOVE, tripHadMoveOrDrive);
        ed.putBoolean(KEY_TRIP_COMPLETED, tripCompleted);
        putDouble(ed, KEY_TRIP_END_KWH, tripEndKwh);
        putDouble(ed, KEY_TRIP_FINAL_DRIVE_KWH, tripFinalDriveKwh);
        putDouble(ed, KEY_TRIP_COMPLETED_DRIVE_CONS, tripCompletedDrivingCons);
        ed.putBoolean(KEY_DRIVE_ACTIVE, drivingActive);
        putDouble(ed, KEY_DRIVE_START_KWH, drivingStartKwh);
        putDouble(ed, KEY_DRIVE_START_DIST, drivingStartDistKm);
        ed.putBoolean(KEY_PENDING_DRIVE_ACTIVE, pendingDriveActive);
        putDouble(ed, KEY_PENDING_DRIVE_KWH, pendingDriveStartKwh);
        putDouble(ed, KEY_PENDING_DRIVE_DIST, pendingDriveStartDistKm);
        ed.putInt(KEY_OBS_DRIVE_BELT, observedDrivingSeatbeltFL);
        ed.apply();
    }

    private static double readDouble(SharedPreferences sp, String key, double def) {
        if (!sp.contains(key)) return def;
        return Double.longBitsToDouble(sp.getLong(key, Double.doubleToRawLongBits(def)));
    }

    private static void putDouble(SharedPreferences.Editor ed, String key, double val) {
        ed.putLong(key, Double.doubleToRawLongBits(val));
    }
}
