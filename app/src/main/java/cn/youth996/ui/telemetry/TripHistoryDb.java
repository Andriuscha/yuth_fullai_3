package cn.youth996.ui.telemetry;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Локальная SQLite-база поездок и суточной статистики расхода энергии BYD.
 */
public final class TripHistoryDb extends SQLiteOpenHelper {

    private static final String DB_NAME = "trip_history.db";
    private static final int DB_VERSION = 2;

    private static final String TABLE_DAILY = "daily_stats";
    private static final String TABLE_TRIPS = "trips";

    public static final class DailyRecord {
        public final String dayKey;
        public final double distanceKm;
        public final double totalKwh;
        public final double stationaryKwh;
        public final double avgPer100;
        public final int tripsCount;
        public final long driveDurationMs;
        public final long updatedMs;
        public final double regenKwh;
        public final double climateKwh;

        public DailyRecord(String dayKey, double distanceKm, double totalKwh,
                           double stationaryKwh, double avgPer100, int tripsCount,
                           long driveDurationMs, long updatedMs) {
            this(dayKey, distanceKm, totalKwh, stationaryKwh, avgPer100,
                    tripsCount, driveDurationMs, updatedMs, 0.0, 0.0);
        }

        public DailyRecord(String dayKey, double distanceKm, double totalKwh,
                           double stationaryKwh, double avgPer100, int tripsCount,
                           long driveDurationMs, long updatedMs,
                           double regenKwh, double climateKwh) {
            this.dayKey = dayKey;
            this.distanceKm = distanceKm;
            this.totalKwh = totalKwh;
            this.stationaryKwh = stationaryKwh;
            this.avgPer100 = avgPer100;
            this.tripsCount = tripsCount;
            this.driveDurationMs = driveDurationMs;
            this.updatedMs = updatedMs;
            this.regenKwh = regenKwh;
            this.climateKwh = climateKwh;
        }
    }

    public static final class TripRecord {
        public final long id;
        public final String dayKey;
        public final long startMs;
        public final long endMs;
        public final long durationMs;
        public final double distanceKm;
        public final double tripKwh;
        public final double stationaryKwh;
        public final double avgSpeedKmh;
        public final double avgConsPer100;
        public final double drivingConsPer100;
        public final double regenKwh;
        public final double climateKwh;
        public final String endReason;

        public TripRecord(long id, String dayKey, long startMs, long endMs, long durationMs,
                          double distanceKm, double tripKwh, double stationaryKwh,
                          double avgSpeedKmh, double avgConsPer100, double drivingConsPer100) {
            this(id, dayKey, startMs, endMs, durationMs, distanceKm, tripKwh, stationaryKwh,
                    avgSpeedKmh, avgConsPer100, drivingConsPer100, 0.0, 0.0, "");
        }

        public TripRecord(long id, String dayKey, long startMs, long endMs, long durationMs,
                          double distanceKm, double tripKwh, double stationaryKwh,
                          double avgSpeedKmh, double avgConsPer100, double drivingConsPer100,
                          double regenKwh, double climateKwh, String endReason) {
            this.id = id;
            this.dayKey = dayKey;
            this.startMs = startMs;
            this.endMs = endMs;
            this.durationMs = durationMs;
            this.distanceKm = distanceKm;
            this.tripKwh = tripKwh;
            this.stationaryKwh = stationaryKwh;
            this.avgSpeedKmh = avgSpeedKmh;
            this.avgConsPer100 = avgConsPer100;
            this.drivingConsPer100 = drivingConsPer100;
            this.regenKwh = regenKwh;
            this.climateKwh = climateKwh;
            this.endReason = endReason != null ? endReason : "";
        }
    }

    private static TripHistoryDb sInstance;

    public static synchronized TripHistoryDb get(Context ctx) {
        if (sInstance == null) {
            sInstance = new TripHistoryDb(ctx.getApplicationContext());
        }
        return sInstance;
    }

    private final Object dbLock = new Object();

    private TripHistoryDb(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_DAILY + " ("
                + "day_key TEXT PRIMARY KEY,"
                + "distance_km REAL NOT NULL DEFAULT 0,"
                + "total_kwh REAL NOT NULL DEFAULT 0,"
                + "stationary_kwh REAL NOT NULL DEFAULT 0,"
                + "avg_per_100 REAL NOT NULL DEFAULT -1,"
                + "trips_count INTEGER NOT NULL DEFAULT 0,"
                + "drive_duration_ms INTEGER NOT NULL DEFAULT 0,"
                + "updated_ms INTEGER NOT NULL DEFAULT 0,"
                + "regen_kwh REAL NOT NULL DEFAULT 0,"
                + "climate_kwh REAL NOT NULL DEFAULT 0"
                + ")");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_TRIPS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "day_key TEXT NOT NULL,"
                + "start_ms INTEGER NOT NULL,"
                + "end_ms INTEGER NOT NULL,"
                + "duration_ms INTEGER NOT NULL,"
                + "distance_km REAL NOT NULL DEFAULT 0,"
                + "trip_kwh REAL NOT NULL DEFAULT 0,"
                + "stationary_kwh REAL NOT NULL DEFAULT 0,"
                + "avg_speed_kmh REAL NOT NULL DEFAULT 0,"
                + "avg_cons_per_100 REAL NOT NULL DEFAULT -1,"
                + "driving_cons_per_100 REAL NOT NULL DEFAULT -1,"
                + "regen_kwh REAL NOT NULL DEFAULT 0,"
                + "climate_kwh REAL NOT NULL DEFAULT 0,"
                + "end_reason TEXT NOT NULL DEFAULT ''"
                + ")");

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_trips_day ON " + TABLE_TRIPS + " (day_key, start_ms DESC)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        onCreate(db);
        if (oldVersion < 2) {
            safeAddColumn(db, TABLE_DAILY, "regen_kwh REAL NOT NULL DEFAULT 0");
            safeAddColumn(db, TABLE_DAILY, "climate_kwh REAL NOT NULL DEFAULT 0");
            safeAddColumn(db, TABLE_TRIPS, "regen_kwh REAL NOT NULL DEFAULT 0");
            safeAddColumn(db, TABLE_TRIPS, "climate_kwh REAL NOT NULL DEFAULT 0");
            safeAddColumn(db, TABLE_TRIPS, "end_reason TEXT NOT NULL DEFAULT ''");
        }
    }

    private static void safeAddColumn(SQLiteDatabase db, String table, String colDef) {
        try {
            db.execSQL("ALTER TABLE " + table + " ADD COLUMN " + colDef);
        } catch (Exception ignored) {
        }
    }

    public void upsertDailyStats(String dayKey, double distanceKm, double totalKwh,
                                 double stationaryKwh, double avgPer100, long updatedMs) {
        upsertDailyStats(dayKey, distanceKm, totalKwh, stationaryKwh, avgPer100, 0.0, 0.0, updatedMs);
    }

    public void upsertDailyStats(String dayKey, double distanceKm, double totalKwh,
                                 double stationaryKwh, double avgPer100,
                                 double regenKwh, double climateKwh, long updatedMs) {
        if (dayKey == null || dayKey.isEmpty()) return;
        synchronized (dbLock) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                ContentValues cv = new ContentValues();
                cv.put("distance_km", Math.max(0.0, distanceKm));
                cv.put("total_kwh", Math.max(0.0, totalKwh));
                cv.put("stationary_kwh", Math.max(0.0, stationaryKwh));
                cv.put("avg_per_100", avgPer100);
                cv.put("regen_kwh", Math.max(0.0, regenKwh));
                cv.put("climate_kwh", Math.max(0.0, climateKwh));
                cv.put("updated_ms", updatedMs);

                int updated = db.update(TABLE_DAILY, cv, "day_key = ?", new String[]{dayKey});
                if (updated == 0) {
                    cv.put("day_key", dayKey);
                    cv.put("trips_count", 0);
                    cv.put("drive_duration_ms", 0L);
                    db.insert(TABLE_DAILY, null, cv);
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
    }

    public void recordCompletedTrip(TripRecord trip) {
        if (trip == null || trip.dayKey == null || trip.dayKey.isEmpty()) return;
        synchronized (dbLock) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                ContentValues tv = new ContentValues();
                tv.put("day_key", trip.dayKey);
                tv.put("start_ms", trip.startMs);
                tv.put("end_ms", trip.endMs);
                tv.put("duration_ms", Math.max(0L, trip.durationMs));
                tv.put("distance_km", Math.max(0.0, trip.distanceKm));
                tv.put("trip_kwh", Math.max(0.0, trip.tripKwh));
                tv.put("stationary_kwh", Math.max(0.0, trip.stationaryKwh));
                tv.put("avg_speed_kmh", Math.max(0.0, trip.avgSpeedKmh));
                tv.put("avg_cons_per_100", trip.avgConsPer100);
                tv.put("driving_cons_per_100", trip.drivingConsPer100);
                tv.put("regen_kwh", Math.max(0.0, trip.regenKwh));
                tv.put("climate_kwh", Math.max(0.0, trip.climateKwh));
                tv.put("end_reason", trip.endReason != null ? trip.endReason : "");
                db.insert(TABLE_TRIPS, null, tv);

                int prevCount = 0;
                long prevDur = 0L;
                boolean existed = false;
                try (Cursor c = db.rawQuery(
                        "SELECT trips_count, drive_duration_ms FROM " + TABLE_DAILY + " WHERE day_key = ?",
                        new String[]{trip.dayKey})) {
                    if (c.moveToFirst()) {
                        existed = true;
                        prevCount = c.getInt(0);
                        prevDur = c.getLong(1);
                    }
                }
                if (existed) {
                    ContentValues dv = new ContentValues();
                    dv.put("trips_count", prevCount + 1);
                    dv.put("drive_duration_ms", prevDur + Math.max(0L, trip.durationMs));
                    dv.put("updated_ms", trip.endMs);
                    db.update(TABLE_DAILY, dv, "day_key = ?", new String[]{trip.dayKey});
                } else {
                    ContentValues dv = new ContentValues();
                    dv.put("day_key", trip.dayKey);
                    dv.put("distance_km", Math.max(0.0, trip.distanceKm));
                    dv.put("total_kwh", Math.max(0.0, trip.tripKwh));
                    dv.put("stationary_kwh", Math.max(0.0, trip.stationaryKwh));
                    dv.put("avg_per_100", trip.avgConsPer100);
                    dv.put("trips_count", 1);
                    dv.put("drive_duration_ms", Math.max(0L, trip.durationMs));
                    dv.put("updated_ms", trip.endMs);
                    dv.put("regen_kwh", Math.max(0.0, trip.regenKwh));
                    dv.put("climate_kwh", Math.max(0.0, trip.climateKwh));
                    db.insert(TABLE_DAILY, null, dv);
                }

                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
    }

    public void resetDayStats(String dayKey, long updatedMs) {
        if (dayKey == null || dayKey.isEmpty()) return;
        synchronized (dbLock) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.delete(TABLE_TRIPS, "day_key = ?", new String[]{dayKey});
                ContentValues dv = new ContentValues();
                dv.put("distance_km", 0.0);
                dv.put("total_kwh", 0.0);
                dv.put("stationary_kwh", 0.0);
                dv.put("avg_per_100", -1.0);
                dv.put("trips_count", 0);
                dv.put("drive_duration_ms", 0L);
                dv.put("regen_kwh", 0.0);
                dv.put("climate_kwh", 0.0);
                dv.put("updated_ms", updatedMs);
                int updated = db.update(TABLE_DAILY, dv, "day_key = ?", new String[]{dayKey});
                if (updated == 0) {
                    dv.put("day_key", dayKey);
                    db.insert(TABLE_DAILY, null, dv);
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
    }

    public List<DailyRecord> getAllDays() {
        List<DailyRecord> out = new ArrayList<>();
        synchronized (dbLock) {
            SQLiteDatabase db = getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT day_key, distance_km, total_kwh, stationary_kwh, avg_per_100, "
                            + "trips_count, drive_duration_ms, updated_ms, regen_kwh, climate_kwh "
                            + "FROM " + TABLE_DAILY + " ORDER BY day_key DESC", null)) {
                while (c.moveToNext()) {
                    out.add(new DailyRecord(
                            c.getString(0),
                            c.getDouble(1),
                            c.getDouble(2),
                            c.getDouble(3),
                            c.getDouble(4),
                            c.getInt(5),
                            c.getLong(6),
                            c.getLong(7),
                            c.getDouble(8),
                            c.getDouble(9)
                    ));
                }
            }
        }
        return out;
    }

    public List<TripRecord> getTripsForDay(String dayKey) {
        List<TripRecord> out = new ArrayList<>();
        if (dayKey == null || dayKey.isEmpty()) return out;
        synchronized (dbLock) {
            SQLiteDatabase db = getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT id, day_key, start_ms, end_ms, duration_ms, distance_km, trip_kwh, "
                            + "stationary_kwh, avg_speed_kmh, avg_cons_per_100, driving_cons_per_100, "
                            + "regen_kwh, climate_kwh, end_reason "
                            + "FROM " + TABLE_TRIPS + " WHERE day_key = ? ORDER BY start_ms DESC",
                    new String[]{dayKey})) {
                while (c.moveToNext()) {
                    out.add(new TripRecord(
                            c.getLong(0),
                            c.getString(1),
                            c.getLong(2),
                            c.getLong(3),
                            c.getLong(4),
                            c.getDouble(5),
                            c.getDouble(6),
                            c.getDouble(7),
                            c.getDouble(8),
                            c.getDouble(9),
                            c.getDouble(10),
                            c.getDouble(11),
                            c.getDouble(12),
                            c.getString(13)
                    ));
                }
            }
        }
        return out;
    }

    public void deleteDay(String dayKey) {
        if (dayKey == null || dayKey.isEmpty()) return;
        synchronized (dbLock) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.delete(TABLE_TRIPS, "day_key = ?", new String[]{dayKey});
                db.delete(TABLE_DAILY, "day_key = ?", new String[]{dayKey});
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
    }

    public void clearAll() {
        synchronized (dbLock) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.delete(TABLE_TRIPS, null, null);
                db.delete(TABLE_DAILY, null, null);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
    }
}
