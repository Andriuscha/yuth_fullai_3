package cn.youth996.ui.telemetry;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Трекер расхода энергии и статистики поездок / за текущий день по телеметрии BYD.
 *
 * Показатели строки 1 (текущая поездка / с момента старта):
 *   3.1 Потрачено за поездку (кВт·ч): kWh при старте авто − текущий остаток.
 *       Окончание поездки: селектор КПП в P (gear == 1) И ремень водителя отстёгнут -> Toast со сводкой.
 *   3.2 Расход с начала дня (кВт·ч/100 км): (остаток при старте за день − текущий остаток) / пробег за день * 100.
 *   3.3 Расход при движении (кВт·ч/100 км): (остаток при начале движения − текущий остаток) / пройденный путь * 100
 *       (фиксируется при скорости > 5 км/ч и пройденном расстоянии > 100 м).
 *   3.4 Траты на стоянке (кВт·ч): суммарное снижение остатка батареи на скорости 0 км/ч за текущую поездку.
 *
 * Показатели строки 2 (итоги за текущий календарный день):
 *   3.6.1 Дневной пробег (км).
 *   3.6.2 Потрачено кВт·ч за день (с учётом нескольких зарядок за день).
 *   3.6.3 Средний расход за день (кВт·ч/100 км) на основе 3.6.1 и 3.6.2.
 *   3.6.4 Дневные траты на стоянке (кВт·ч с точностью 0.01 и % от 3.6.2).
 */
public final class TripEnergyTracker {

    private static final String TAG = "TripEnergyTracker";
    private static final String PREFS_NAME = "trip_energy_tracker_prefs";

    private static final String KEY_DAY_KEY = "day_key";
    private static final String KEY_DAY_START_KWH = "day_start_kwh";
    private static final String KEY_DAY_START_MILEAGE = "day_start_mileage";
    private static final String KEY_DAILY_PRE_CHARGE_KWH = "daily_pre_charge_kwh";
    private static final String KEY_DAILY_SEG_START_KWH = "daily_seg_start_kwh";
    private static final String KEY_DAILY_STATIONARY_KWH = "daily_stationary_kwh";
    private static final String KEY_DAILY_LAST_SEEN_KWH = "daily_last_seen_kwh";
    private static final String KEY_WAS_CHARGING = "was_charging";

    private static final String KEY_TRIP_DAY_KEY = "trip_day_key";
    private static final String KEY_TRIP_START_MS = "trip_start_ms";
    private static final String KEY_TRIP_START_KWH = "trip_start_kwh";
    private static final String KEY_TRIP_START_MILEAGE = "trip_start_mileage";
    private static final String KEY_TRIP_INTEGRATED_KM = "trip_integrated_km";
    private static final String KEY_TRIP_STATIONARY_KWH = "trip_stationary_kwh";
    private static final String KEY_TRIP_HAD_MOVE = "trip_had_move";
    private static final String KEY_TRIP_COMPLETED = "trip_completed";
    private static final String KEY_DRIVE_ACTIVE = "drive_active";
    private static final String KEY_DRIVE_START_KWH = "drive_start_kwh";
    private static final String KEY_DRIVE_START_DIST = "drive_start_dist";
    private static final String KEY_PENDING_DRIVE_ACTIVE = "pending_drive_active";
    private static final String KEY_PENDING_DRIVE_KWH = "pending_drive_kwh";
    private static final String KEY_PENDING_DRIVE_DIST = "pending_drive_dist";
    private static final String KEY_OBS_DRIVE_BELT = "obs_drive_belt";

    public static final class TripUiState {
        public final Double tripKwhSpent;          // 3.1
        public final Double consFromStartPer100;   // 3.2
        public final Double drivingConsPer100;     // 3.3
        public final double tripStationaryKwh;     // 3.4
        public final double dailyDistanceKm;       // 3.6.1
        public final double dailyTotalKwh;         // 3.6.2
        public final Double dailyAvgPer100;        // 3.6.3
        public final double dailyStationaryKwh;    // 3.6.4
        public final int dailyStationaryPct;       // 3.6.4 (%)
        public final boolean tripCompleted;

        TripUiState(Double tripKwhSpent, Double consFromStartPer100, Double drivingConsPer100,
                    double tripStationaryKwh, double dailyDistanceKm, double dailyTotalKwh,
                    Double dailyAvgPer100, double dailyStationaryKwh, int dailyStationaryPct,
                    boolean tripCompleted) {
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
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean loaded = false;

    // Дневное состояние
    private String dayKey = "";
    private double dayStartKwh = -1.0;
    private double dayStartMileageKm = -1.0;
    private double dailyPreChargeKwh = 0.0;
    private double dailySegmentStartKwh = -1.0;
    private double dailyStationaryKwh = 0.0;
    private double dailyLastSeenKwh = -1.0;
    private boolean wasCharging = false;

    // Состояние текущей поездки
    private String tripDayKey = "";
    private long tripStartTimeMs = 0L;
    private double tripStartKwh = -1.0;
    private double tripStartMileageKm = -1.0;
    private double tripIntegratedKm = 0.0;
    private double tripStationaryKwh = 0.0;
    private boolean tripHadMoveOrDrive = false;
    private boolean tripCompleted = false;

    // Расход в движении (3.3)
    private boolean drivingActive = false;
    private double drivingStartKwh = -1.0;
    private double drivingStartDistKm = 0.0;
    private boolean pendingDriveActive = false;
    private double pendingDriveStartKwh = -1.0;
    private double pendingDriveStartDistKm = 0.0;

    // Вспомогательные рантайм-переменные
    private double lastKnownKwh = -1.0;
    private double lastKnownMileageKm = -1.0;
    private double stationaryRefKwh = -1.0;
    private long lastTickMs = 0L;
    private int prevSpeed = -1;
    private long powerOffSinceMs = 0L;
    private int observedDrivingSeatbeltFL = -1;
    private long lastPersistMs = 0L;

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
        String completionToast = null;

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
            }

            // 1. Смена календарных суток
            if (!today.equals(dayKey)) {
                dayKey = today;
                dayStartKwh = validKwh != null ? validKwh : -1.0;
                dayStartMileageKm = validMileage != null ? validMileage : -1.0;
                dailyPreChargeKwh = 0.0;
                dailySegmentStartKwh = dayStartKwh;
                dailyStationaryKwh = 0.0;
                dailyLastSeenKwh = dayStartKwh;
                wasCharging = isChargingNow(s);
                stationaryRefKwh = -1.0;

                if (tripCompleted || !tripHadMoveOrDrive) {
                    resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                }
            }

            // Донастройка стартовых дневных баз, если первые пакеты пришли раздельно
            if (dayStartKwh < 0 && validKwh != null) {
                dayStartKwh = validKwh;
                if (dailySegmentStartKwh < 0) {
                    dailySegmentStartKwh = validKwh;
                }
            }
            if (dayStartMileageKm < 0 && validMileage != null) {
                dayStartMileageKm = validMileage;
            }

            // Интеграция пути по скорости (компенсирует 1 км шаг одометра на малых дистанциях)
            double dtSec = lastTickMs > 0
                    ? Math.min(10.0, Math.max(0.0, (nowMs - lastTickMs) / 1000.0))
                    : 0.0;
            lastTickMs = nowMs;
            if (s.speed != null && s.speed > 0 && dtSec > 0 && !tripCompleted) {
                double avgSpd = prevSpeed >= 0 ? (prevSpeed + s.speed) * 0.5 : s.speed;
                tripIntegratedKm += (avgSpd * dtSec) / 3600.0;
            }
            prevSpeed = s.speed != null ? s.speed : -1;

            // 2. Отслеживание выключения/включения зажигания авто
            boolean isPoweredOff = (s.powerState != null && s.powerState == 0)
                    || (s.accStatus != null && s.accStatus == 0 && (s.powerState == null || s.powerState == 0));
            if (isPoweredOff) {
                if (powerOffSinceMs == 0L) {
                    powerOffSinceMs = nowMs;
                }
            } else if (s.powerState != null && s.powerState >= 1) {
                if (powerOffSinceMs > 0L && (nowMs - powerOffSinceMs) > 4000L) {
                    if (validKwh != null) {
                        resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                    }
                }
                powerOffSinceMs = 0L;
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
            }

            // 3. Обработка зарядок в течение дня (3.6.2)
            boolean charging = isChargingNow(s);
            if (!wasCharging && charging) {
                if (dailySegmentStartKwh >= 0 && validKwh != null) {
                    dailyPreChargeKwh += Math.max(0.0, dailySegmentStartKwh - validKwh);
                } else if (dailySegmentStartKwh >= 0 && dailyLastSeenKwh >= 0) {
                    dailyPreChargeKwh += Math.max(0.0, dailySegmentStartKwh - dailyLastSeenKwh);
                }
                wasCharging = true;
                stationaryRefKwh = -1.0;
            } else if (wasCharging && charging) {
                if (validKwh != null) {
                    dailySegmentStartKwh = validKwh;
                }
            } else if (wasCharging && !charging) {
                wasCharging = false;
                if (validKwh != null) {
                    dailySegmentStartKwh = validKwh;
                }
            } else if (!charging && dailyLastSeenKwh >= 0 && validKwh != null
                    && validKwh > dailyLastSeenKwh + 0.5) {
                // Машина заряжалась пока ГУ было выключено
                if (dailySegmentStartKwh >= 0) {
                    dailyPreChargeKwh += Math.max(0.0, dailySegmentStartKwh - dailyLastSeenKwh);
                }
                dailySegmentStartKwh = validKwh;
                if (tripCompleted || !tripHadMoveOrDrive) {
                    resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                }
            }

            if (validKwh != null) {
                dailyLastSeenKwh = validKwh;
            }

            // 4. Траты на стоянке (3.4 и 3.6.4): speed == 0 и не идёт зарядка
            if (!charging && s.speed != null && s.speed == 0 && validKwh != null) {
                if (stationaryRefKwh < 0) {
                    stationaryRefKwh = validKwh;
                } else if (validKwh < stationaryRefKwh) {
                    double drop = stationaryRefKwh - validKwh;
                    if (drop > 0.0 && drop < 15.0) {
                        if (!tripCompleted) {
                            tripStationaryKwh += drop;
                        }
                        dailyStationaryKwh += drop;
                    }
                    stationaryRefKwh = validKwh;
                }
            } else {
                stationaryRefKwh = -1.0;
            }

            // 5. Начало новой поездки после завершения предыдущей (если снова поехали / переключили из P)
            boolean isGearP = s.gear != null && s.gear == 1;
            boolean movingOrNonP = (s.gear != null && s.gear != 1)
                    || (s.speed != null && s.speed >= 3);
            if (tripCompleted && movingOrNonP) {
                resetTripBaselineLocked(nowMs, validKwh, validMileage, today);
                tripHadMoveOrDrive = true;
            }

            double bestTripKm = computeBestTripDistanceKmLocked(validMileage);
            if (!tripCompleted && (movingOrNonP || bestTripKm >= 0.05)) {
                tripHadMoveOrDrive = true;
            }

            // 6. Расход при движении (3.3): скорость > 5 км/ч и путь > 100 м
            if (!tripCompleted && validKwh != null) {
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

            // Наблюдение за полярностью датчика ремня во время движения (> 15 км/ч)
            if (!tripCompleted && tripHadMoveOrDrive
                    && s.speed != null && s.speed > 15 && s.seatbeltFL != null) {
                observedDrivingSeatbeltFL = s.seatbeltFL;
            }

            // 7. Окончание поездки: селектор КПП в P И ремень водителя отстёгнут
            if (!tripCompleted && tripHadMoveOrDrive && isGearP && isDriverSeatbeltUnbuckled(s)) {
                tripCompleted = true;
                long durationMs = Math.max(0L, nowMs - tripStartTimeMs);
                double tripKwh = (tripStartKwh >= 0 && validKwh != null)
                        ? Math.max(0.0, tripStartKwh - validKwh)
                        : 0.0;
                double avgSpeedKmh = durationMs >= 5000L
                        ? (bestTripKm / (durationMs / 3600000.0))
                        : 0.0;
                double avgConsPer100 = bestTripKm >= 0.05
                        ? (tripKwh / bestTripKm) * 100.0
                        : -1.0;
                completionToast = formatTripSummaryToast(durationMs, tripKwh, avgSpeedKmh, avgConsPer100);
                saveToPrefs(appCtx);
                lastPersistMs = nowMs;
            } else if (nowMs - lastPersistMs >= 4000L) {
                saveToPrefs(appCtx);
                lastPersistMs = nowMs;
            }
        }

        if (completionToast != null) {
            final String msg = completionToast;
            Log.i(TAG, msg.replace('\n', ' '));
            mainHandler.post(() -> Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show());
        }
    }

    public TripUiState getUiState(Context ctx) {
        ensureLoaded(ctx);
        synchronized (lock) {
            double kwhNow = lastKnownKwh;
            double mileageNow = lastKnownMileageKm;
            boolean hasKwh = kwhNow >= 0;

            // 3.1 Потрачено за поездку
            Double tripKwhSpent = (tripStartKwh >= 0 && hasKwh)
                    ? Math.max(0.0, tripStartKwh - kwhNow)
                    : null;

            // 3.6.1 Дневной пробег
            double dailyDist = (dayStartMileageKm >= 0 && mileageNow >= 0)
                    ? Math.max(0.0, mileageNow - dayStartMileageKm)
                    : 0.0;

            // 3.2 Расход от старта в текущий день (кВт·ч / 100 км)
            Double consFromStart = null;
            if (dayStartKwh >= 0 && hasKwh && dailyDist >= 0.1) {
                double rawDelta = dayStartKwh - kwhNow;
                if (rawDelta >= -0.05) {
                    consFromStart = roundToTenth(Math.max(0.0, rawDelta) / dailyDist * 100.0);
                }
            }

            // 3.3 Расход при движении (> 5 км/ч и > 100 м)
            Double drivingCons = null;
            double bestTripKm = computeBestTripDistanceKmLocked(mileageNow >= 0 ? mileageNow : null);
            if (drivingActive && drivingStartKwh >= 0 && hasKwh) {
                double driveDist = bestTripKm - drivingStartDistKm;
                if (driveDist > 0.1) {
                    double driveDelta = Math.max(0.0, drivingStartKwh - kwhNow);
                    drivingCons = roundToTenth((driveDelta / driveDist) * 100.0);
                }
            }

            // 3.6.2 Потрачено кВт·ч за день с учётом зарядок
            double currentSeg = (dailySegmentStartKwh >= 0 && hasKwh && !wasCharging)
                    ? Math.max(0.0, dailySegmentStartKwh - kwhNow)
                    : 0.0;
            double dailyTotal = Math.max(0.0, dailyPreChargeKwh + currentSeg);

            // 3.6.3 Средний расход за день по 3.6.1 и 3.6.2
            Double dailyAvg = dailyDist >= 0.1
                    ? roundToTenth((dailyTotal / dailyDist) * 100.0)
                    : null;

            // 3.6.4 Дневные траты на стоянке и % от дневного расхода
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
                    tripCompleted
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
            dailyStationaryKwh = 0.0;
            dailyLastSeenKwh = dayStartKwh;
            wasCharging = false;
            stationaryRefKwh = -1.0;
            resetTripBaselineLocked(now, k, m, today);
            saveToPrefs(appCtx);
        }
    }

    private void resetTripBaselineLocked(long nowMs, Double currentKwh, Double currentMileage, String today) {
        tripDayKey = today;
        tripStartTimeMs = nowMs;
        tripStartKwh = currentKwh != null ? currentKwh : -1.0;
        tripStartMileageKm = currentMileage != null ? currentMileage : -1.0;
        tripIntegratedKm = 0.0;
        tripStationaryKwh = 0.0;
        tripHadMoveOrDrive = false;
        tripCompleted = false;
        drivingActive = false;
        drivingStartKwh = -1.0;
        drivingStartDistKm = 0.0;
        pendingDriveActive = false;
        pendingDriveStartKwh = -1.0;
        pendingDriveStartDistKm = 0.0;
        observedDrivingSeatbeltFL = -1;
        stationaryRefKwh = -1.0;
    }

    private double computeBestTripDistanceKmLocked(Double currentMileage) {
        double odoDelta = (currentMileage != null && tripStartMileageKm >= 0)
                ? Math.max(0.0, currentMileage - tripStartMileageKm)
                : 0.0;
        if (odoDelta >= 0.1) {
            return odoDelta;
        }
        return Math.max(0.0, tripIntegratedKm);
    }

    private boolean isChargingNow(BydVehicleSnapshot s) {
        if (s.bmsState != null && s.bmsState == 1) {
            return true;
        }
        if (s.chargingStatus != null && s.chargingStatus == 1) {
            return true;
        }
        return s.chargeGunState != null && s.chargeGunState == 1
                && s.chargingPowerKw != null && s.chargingPowerKw > 0.2;
    }

    private boolean isDriverSeatbeltUnbuckled(BydVehicleSnapshot s) {
        if (s.seatbeltFL == null) {
            return false;
        }
        // На некоторых прошивках индикатор может быть инвертирован; проверяем по наблюдению в движении
        if (observedDrivingSeatbeltFL > 0) {
            return s.seatbeltFL == 0;
        }
        // Стандартный индикатор BYD INSTRUMENT_DD_MAIN_SAFETYBELT_STATE: 0=пристёгнут, 1/2=отстёгнут
        return s.seatbeltFL != 0;
    }

    private static double roundToTenth(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String formatTripSummaryToast(long durationMs, double tripKwh,
                                                 double avgSpeedKmh, double avgConsPer100) {
        long totalSec = durationMs / 1000L;
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        String durStr;
        if (hours > 0) {
            durStr = String.format(Locale.US, "%d ч %02d мин", hours, mins);
        } else if (mins > 0) {
            durStr = String.format(Locale.US, "%d мин", mins);
        } else {
            durStr = String.format(Locale.US, "%d сек", secs);
        }
        String consStr = avgConsPer100 >= 0
                ? String.format(Locale.US, "%.1f кВт·ч/100км", avgConsPer100)
                : "-- кВт·ч/100км";
        return String.format(Locale.US,
                "Поездка завершена\nВремя: %s · Расход: %.2f кВт·ч\nСр. скорость: %.0f км/ч · %s",
                durStr, tripKwh, Math.max(0.0, avgSpeedKmh), consStr);
    }

    private static String currentDayKey(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms));
    }

    private void loadFromPrefs(Context appCtx) {
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String today = currentDayKey(System.currentTimeMillis());
        String savedDay = sp.getString(KEY_DAY_KEY, "");
        if (today.equals(savedDay)) {
            dayKey = savedDay;
            dayStartKwh = readDouble(sp, KEY_DAY_START_KWH, -1.0);
            dayStartMileageKm = readDouble(sp, KEY_DAY_START_MILEAGE, -1.0);
            dailyPreChargeKwh = readDouble(sp, KEY_DAILY_PRE_CHARGE_KWH, 0.0);
            dailySegmentStartKwh = readDouble(sp, KEY_DAILY_SEG_START_KWH, -1.0);
            dailyStationaryKwh = readDouble(sp, KEY_DAILY_STATIONARY_KWH, 0.0);
            dailyLastSeenKwh = readDouble(sp, KEY_DAILY_LAST_SEEN_KWH, -1.0);
            wasCharging = sp.getBoolean(KEY_WAS_CHARGING, false);
        } else {
            dayKey = today;
        }

        String savedTripDay = sp.getString(KEY_TRIP_DAY_KEY, "");
        if (today.equals(savedTripDay)) {
            tripDayKey = savedTripDay;
            tripStartTimeMs = sp.getLong(KEY_TRIP_START_MS, 0L);
            tripStartKwh = readDouble(sp, KEY_TRIP_START_KWH, -1.0);
            tripStartMileageKm = readDouble(sp, KEY_TRIP_START_MILEAGE, -1.0);
            tripIntegratedKm = readDouble(sp, KEY_TRIP_INTEGRATED_KM, 0.0);
            tripStationaryKwh = readDouble(sp, KEY_TRIP_STATIONARY_KWH, 0.0);
            tripHadMoveOrDrive = sp.getBoolean(KEY_TRIP_HAD_MOVE, false);
            tripCompleted = sp.getBoolean(KEY_TRIP_COMPLETED, false);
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
        putDouble(ed, KEY_DAILY_STATIONARY_KWH, dailyStationaryKwh);
        putDouble(ed, KEY_DAILY_LAST_SEEN_KWH, dailyLastSeenKwh);
        ed.putBoolean(KEY_WAS_CHARGING, wasCharging);

        ed.putString(KEY_TRIP_DAY_KEY, tripDayKey);
        ed.putLong(KEY_TRIP_START_MS, tripStartTimeMs);
        putDouble(ed, KEY_TRIP_START_KWH, tripStartKwh);
        putDouble(ed, KEY_TRIP_START_MILEAGE, tripStartMileageKm);
        putDouble(ed, KEY_TRIP_INTEGRATED_KM, tripIntegratedKm);
        putDouble(ed, KEY_TRIP_STATIONARY_KWH, tripStationaryKwh);
        ed.putBoolean(KEY_TRIP_HAD_MOVE, tripHadMoveOrDrive);
        ed.putBoolean(KEY_TRIP_COMPLETED, tripCompleted);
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
