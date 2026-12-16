package cn.youth996.ui.manager;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import cn.youth996.ui.R;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

/**
 * Менеджер погодного виджета рабочего стола (адаптация для Беларуси)
 *
 * Источники данных:
 *   1. Координаты: GPS / системная геолокация (основной), по IP ipwho.is / ip-api.com (резервные)
 *   2. Название города по GPS: Android Geocoder (основной), OpenStreetMap Nominatim (резервный)
 *   3. Прогноз погоды: Open-Meteo (по координатам, основной), wttr.in (резервный)
 *
 * Данные кэшируются локально и отображаются при отсутствии сети.
 */
public class WeatherManager {

    private static final String TAG = "WeatherManager";

    /** Прогноз на конкретный день */
    public static class DailyForecast {
        public String dateIso;
        public String dateLabel;
        public int tempMin;
        public int tempMax;
        public int code;
        public String text;
        public int iconRes;
        public int precipProbPct;
        public double precipMm;
        public int windMaxKmh;
    }

    /** Информация о погоде */
    public static class WeatherInfo {
        public String city;
        public int temp;
        public int tempMax;
        public int tempMin;
        public int code;
        public String text;
        public int iconRes;
        public int apparentTemp;
        public int windKmh;
        public int humidityPct;
        public long updatedAtMs;
        public List<DailyForecast> dailyForecasts = new ArrayList<>();
    }

    public interface Callback {
        void onWeather(WeatherInfo info);
    }

    private static final String PREFS_NAME = "weather_prefs";
    private static final String KEY_TIME = "weather_time";
    private static final String KEY_TEMP = "weather_temp";
    private static final String KEY_MAX = "weather_max";
    private static final String KEY_MIN = "weather_min";
    private static final String KEY_CODE = "weather_code";
    private static final String KEY_CITY = "weather_city";
    private static final String KEY_APPARENT = "weather_apparent";
    private static final String KEY_WIND = "weather_wind";
    private static final String KEY_HUMIDITY = "weather_humidity";
    private static final String KEY_DAILY_JSON = "weather_daily_json";
    private static final String KEY_LAT = "weather_lat";
    private static final String KEY_LON = "weather_lon";
    private static final String KEY_GEO_TIME = "weather_geo_time";
    private static final String KEY_GEO_SOURCE = "weather_geo_source";

    private static final String GEO_SOURCE_GPS = "gps";
    private static final String GEO_SOURCE_IP = "ip";

    /** Город и координаты по умолчанию (Минск, Беларусь) */
    private static final String DEFAULT_CITY = "Минск";
    private static final double DEFAULT_LAT = 53.9006;
    private static final double DEFAULT_LON = 27.5590;

    /** Время жизни кэша геолокации (24 часа) */
    private static final long GEO_TTL = 24 * 60 * 60 * 1000L;

    /** Интервал обновления GPS и погоды при движении (15 минут) */
    public static final long DRIVING_REFRESH_INTERVAL_MS = 15 * 60 * 1000L;
    private static final long DRIVING_CHECK_INTERVAL_MS = 60 * 1000L;
    private static final long MOVING_GRACE_MS = 3 * 60 * 1000L;

    /** Максимальный возраст кэшированной позиции GPS и таймаут одиночного запроса */
    private static final long GPS_FRESH_MAX_AGE_MS = 15 * 60 * 1000L;
    private static final long GPS_FRESH_DRIVING_MAX_AGE_MS = 60 * 1000L;
    private static final long GPS_SINGLE_FIX_TIMEOUT_MS = 6000L;
    private static final double CITY_REUSE_DELTA_DEG = 0.015;

    /** Интервал и число повторных попыток при сбое сети */
    private static final long RETRY_DELAY_MS = 30 * 1000L;
    private static final int MAX_RETRY = 3;

    private static final Map<String, String> CITY_RU_MAP = new HashMap<>();

    static {
        CITY_RU_MAP.put("minsk", "Минск");
        CITY_RU_MAP.put("brest", "Брест");
        CITY_RU_MAP.put("grodno", "Гродно");
        CITY_RU_MAP.put("hrodna", "Гродно");
        CITY_RU_MAP.put("gomel", "Гомель");
        CITY_RU_MAP.put("homyel", "Гомель");
        CITY_RU_MAP.put("vitebsk", "Витебск");
        CITY_RU_MAP.put("vitsyebsk", "Витебск");
        CITY_RU_MAP.put("mogilev", "Могилёв");
        CITY_RU_MAP.put("mahilyow", "Могилёв");
        CITY_RU_MAP.put("bobruisk", "Бобруйск");
        CITY_RU_MAP.put("babruysk", "Бобруйск");
        CITY_RU_MAP.put("baranovichi", "Барановичи");
        CITY_RU_MAP.put("baranavichy", "Барановичи");
        CITY_RU_MAP.put("borisov", "Борисов");
        CITY_RU_MAP.put("barysaw", "Борисов");
        CITY_RU_MAP.put("pinsk", "Пинск");
        CITY_RU_MAP.put("orsha", "Орша");
        CITY_RU_MAP.put("mozyr", "Мозырь");
        CITY_RU_MAP.put("mazyr", "Мозырь");
        CITY_RU_MAP.put("soligorsk", "Солигорск");
        CITY_RU_MAP.put("salihorsk", "Солигорск");
        CITY_RU_MAP.put("novopolotsk", "Новополоцк");
        CITY_RU_MAP.put("navapolatsk", "Новополоцк");
        CITY_RU_MAP.put("lida", "Лида");
        CITY_RU_MAP.put("molodechno", "Молодечно");
        CITY_RU_MAP.put("maladzyechna", "Молодечно");
        CITY_RU_MAP.put("polotsk", "Полоцк");
        CITY_RU_MAP.put("polatsk", "Полоцк");
        CITY_RU_MAP.put("zhlobin", "Жлобин");
        CITY_RU_MAP.put("svetlogorsk", "Светлогорск");
        CITY_RU_MAP.put("svietlahorsk", "Светлогорск");
        CITY_RU_MAP.put("rechitsa", "Речица");
        CITY_RU_MAP.put("rechytsa", "Речица");
        CITY_RU_MAP.put("kobrin", "Кобрин");
        CITY_RU_MAP.put("kobryn", "Кобрин");
        CITY_RU_MAP.put("slutsk", "Слуцк");
        CITY_RU_MAP.put("slonim", "Слоним");
        CITY_RU_MAP.put("volkovysk", "Волковыск");
        CITY_RU_MAP.put("vawkavysk", "Волковыск");
        CITY_RU_MAP.put("kalinkovichi", "Калинковичи");
        CITY_RU_MAP.put("smorgon", "Сморгонь");
        CITY_RU_MAP.put("smarhon", "Сморгонь");
        CITY_RU_MAP.put("rogachev", "Рогачёв");
        CITY_RU_MAP.put("rahachow", "Рогачёв");
        CITY_RU_MAP.put("zhodino", "Жодино");
        CITY_RU_MAP.put("zhodzina", "Жодино");
        CITY_RU_MAP.put("dzerzhinsk", "Дзержинск");
        CITY_RU_MAP.put("dzyarzhynsk", "Дзержинск");
        CITY_RU_MAP.put("minsk region", "Минск");
        CITY_RU_MAP.put("brest region", "Брест");
        CITY_RU_MAP.put("grodno region", "Гродно");
        CITY_RU_MAP.put("gomel region", "Гомель");
        CITY_RU_MAP.put("vitebsk region", "Витебск");
        CITY_RU_MAP.put("mogilev region", "Могилёв");
    }

    private static final class GeoLocation {
        final String city;
        final double lat;
        final double lon;

        GeoLocation(String city, double lat, double lon) {
            this.city = city;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final Object fetchLock = new Object();
    private volatile boolean fetching;
    private final List<Callback> pendingCallbacks = new ArrayList<>();
    private int retryCount;
    private Callback drivingCallback;
    private boolean drivingMonitorRunning;
    private volatile long lastMovingElapsedMs;
    private long lastDrivingTriggerElapsedMs;
    private Location lastPassiveLocation;
    private LocationListener passiveMovementListener;

    private final Runnable drivingCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (!drivingMonitorRunning) {
                return;
            }
            maybeRefreshWhileDriving(drivingCallback);
            main.postDelayed(this, DRIVING_CHECK_INTERVAL_MS);
        }
    };

    public WeatherManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Загрузить последний кэшированный прогноз погоды
     */
    public WeatherInfo loadCached() {
        if (!prefs.contains(KEY_TEMP)) {
            return null;
        }
        WeatherInfo info = new WeatherInfo();
        info.code = prefs.getInt(KEY_CODE, 113);
        info.city = prefs.getString(KEY_CITY, DEFAULT_CITY);
        info.temp = prefs.getInt(KEY_TEMP, 0);
        info.tempMax = prefs.getInt(KEY_MAX, 0);
        info.tempMin = prefs.getInt(KEY_MIN, 0);
        info.apparentTemp = prefs.getInt(KEY_APPARENT, info.temp);
        info.windKmh = prefs.getInt(KEY_WIND, 0);
        info.humidityPct = prefs.getInt(KEY_HUMIDITY, -1);
        info.updatedAtMs = prefs.getLong(KEY_TIME, 0L);
        info.text = weatherText(info.code);
        info.iconRes = weatherIcon(info.code);
        info.dailyForecasts = parseDailyJson(prefs.getString(KEY_DAILY_JSON, null));
        return info;
    }

    /**
     * Обновить погоду по сети, если кэш устарел, отсутствует, не содержит 10-дневного прогноза
     * или нужно переключиться с IP на GPS
     */
    public void fetchIfStale(long maxAgeMillis, Callback callback) {
        WeatherInfo cached = loadCached();
        long age = System.currentTimeMillis() - prefs.getLong(KEY_TIME, 0L);
        String geoSource = prefs.getString(KEY_GEO_SOURCE, "");
        boolean needGpsUpgrade = hasLocationPermission() && !GEO_SOURCE_GPS.equals(geoSource);
        boolean needMultiDayUpgrade = cached == null
                || cached.dailyForecasts == null
                || cached.dailyForecasts.size() < 10;
        if (cached != null && age < maxAgeMillis && !needGpsUpgrade && !needMultiDayUpgrade) {
            if (callback != null) {
                callback.onWeather(cached);
            }
            return;
        }
        fetch(maxAgeMillis, isVehicleMoving() || needMultiDayUpgrade, callback);
    }

    /**
     * Принудительно обновить погоду (например, после выдачи разрешения GPS)
     */
    public void forceRefresh(Callback callback) {
        retryCount = 0;
        fetch(0L, true, callback);
    }

    /**
     * Обновить 10-дневный прогноз строго по текущему местоположению (используется диалогом погоды)
     */
    public void refreshForCurrentLocation(Callback callback) {
        retryCount = 0;
        fetch(0L, true, callback);
    }

    /** Запустить отслеживание движения и обновление GPS + погоды каждые 15 минут в пути */
    public void startDrivingWeatherUpdates(Callback callback) {
        this.drivingCallback = callback;
        if (!drivingMonitorRunning) {
            drivingMonitorRunning = true;
            main.removeCallbacks(drivingCheckRunnable);
            main.postDelayed(drivingCheckRunnable, DRIVING_CHECK_INTERVAL_MS);
        }
        startPassiveMovementMonitor();
    }

    /** Остановить фоновый цикл обновления погоды в движении (при уничтожении Activity) */
    public void stopDrivingWeatherUpdates() {
        drivingMonitorRunning = false;
        drivingCallback = null;
        main.removeCallbacks(drivingCheckRunnable);
        stopPassiveMovementMonitor();
    }

    public void restartPassiveMovementMonitor() {
        stopPassiveMovementMonitor();
        if (drivingMonitorRunning) {
            startPassiveMovementMonitor();
        }
    }

    /** Обработка телеметрии BYD для определения движения авто */
    public void onTelemetryUpdated(BydVehicleSnapshot snapshot, Callback callback) {
        if (callback != null) {
            this.drivingCallback = callback;
        }
        if (snapshot == null) {
            return;
        }
        boolean movingSpeed = snapshot.speed != null && snapshot.speed >= 3;
        boolean movingGear = snapshot.gear != null && snapshot.gear != 1
                && snapshot.speed != null && snapshot.speed > 0;
        if (movingSpeed || movingGear) {
            markVehicleMoving();
            maybeRefreshWhileDriving(callback != null ? callback : drivingCallback);
        }
    }

    public boolean isVehicleMoving() {
        return lastMovingElapsedMs > 0L
                && (SystemClock.elapsedRealtime() - lastMovingElapsedMs) <= MOVING_GRACE_MS;
    }

    private void markVehicleMoving() {
        lastMovingElapsedMs = SystemClock.elapsedRealtime();
    }

    private void maybeRefreshWhileDriving(Callback callback) {
        if (!isVehicleMoving() || callback == null) {
            return;
        }
        long age = System.currentTimeMillis() - prefs.getLong(KEY_TIME, 0L);
        if (age < DRIVING_REFRESH_INTERVAL_MS) {
            return;
        }
        long nowElapsed = SystemClock.elapsedRealtime();
        if (nowElapsed - lastDrivingTriggerElapsedMs < 60_000L) {
            return;
        }
        lastDrivingTriggerElapsedMs = nowElapsed;
        Log.i(TAG, "В движении прошло >= 15 мин: обновление координат по GPS и прогноза погоды");
        retryCount = 0;
        fetch(DRIVING_REFRESH_INTERVAL_MS, true, callback);
    }

    @SuppressWarnings("MissingPermission")
    private void startPassiveMovementMonitor() {
        if (passiveMovementListener != null || !hasLocationPermission()) {
            return;
        }
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                return;
            }
            passiveMovementListener = new LocationListener() {
                @Override
                public void onLocationChanged(Location location) {
                    if (!isValidLocation(location)) {
                        return;
                    }
                    boolean moved = location.hasSpeed() && location.getSpeed() >= 1.5f;
                    Location prev = lastPassiveLocation;
                    if (!moved && prev != null) {
                        long dtMs = Math.max(1_000L, location.getTime() - prev.getTime());
                        float distM = location.distanceTo(prev);
                        if (distM >= 150f && dtMs <= 180_000L) {
                            moved = true;
                        }
                    }
                    lastPassiveLocation = location;
                    if (moved) {
                        markVehicleMoving();
                        maybeRefreshWhileDriving(drivingCallback);
                    }
                }

                @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
                @Override public void onProviderEnabled(String provider) {}
                @Override public void onProviderDisabled(String provider) {}
            };
            lm.requestLocationUpdates(
                    LocationManager.PASSIVE_PROVIDER,
                    15_000L,
                    50f,
                    passiveMovementListener,
                    Looper.getMainLooper());
        } catch (Exception e) {
            Log.w(TAG, "Не удалось запустить пассивный монитор движения GPS: " + e.getMessage());
            passiveMovementListener = null;
        }
    }

    private void stopPassiveMovementMonitor() {
        if (passiveMovementListener == null) {
            return;
        }
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                lm.removeUpdates(passiveMovementListener);
            }
        } catch (Exception ignored) {
        } finally {
            passiveMovementListener = null;
        }
    }

    private boolean hasLocationPermission() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void fetch(long maxAgeMillis, boolean preferFreshGps, Callback callback) {
        synchronized (fetchLock) {
            if (callback != null && !pendingCallbacks.contains(callback)) {
                pendingCallbacks.add(callback);
            }
            if (fetching) {
                return;
            }
            fetching = true;
        }
        new Thread(() -> {
            WeatherInfo info = fetchFromNetwork(preferFreshGps);
            List<Callback> callbacksToNotify;
            synchronized (fetchLock) {
                fetching = false;
                if (info != null) {
                    callbacksToNotify = new ArrayList<>(pendingCallbacks);
                    pendingCallbacks.clear();
                } else {
                    callbacksToNotify = null;
                }
            }
            if (info != null) {
                retryCount = 0;
                info.updatedAtMs = System.currentTimeMillis();
                saveCache(info);
                if (callbacksToNotify != null && !callbacksToNotify.isEmpty()) {
                    main.post(() -> {
                        for (Callback cb : callbacksToNotify) {
                            cb.onWeather(info);
                        }
                    });
                }
            } else if (retryCount < MAX_RETRY) {
                retryCount++;
                Log.w(TAG, "Не удалось получить погоду, повтор через "
                        + (RETRY_DELAY_MS / 1000) + " с (попытка " + retryCount + ")");
                main.postDelayed(() -> fetch(maxAgeMillis, preferFreshGps, null), RETRY_DELAY_MS);
            } else {
                List<Callback> failedCallbacks;
                synchronized (fetchLock) {
                    failedCallbacks = new ArrayList<>(pendingCallbacks);
                    pendingCallbacks.clear();
                }
                if (!failedCallbacks.isEmpty()) {
                    WeatherInfo cached = loadCached();
                    main.post(() -> {
                        for (Callback cb : failedCallbacks) {
                            cb.onWeather(cached);
                        }
                    });
                }
            }
        }).start();
    }

    private void saveCache(WeatherInfo info) {
        prefs.edit()
                .putLong(KEY_TIME, info.updatedAtMs > 0 ? info.updatedAtMs : System.currentTimeMillis())
                .putString(KEY_CITY, info.city)
                .putInt(KEY_TEMP, info.temp)
                .putInt(KEY_MAX, info.tempMax)
                .putInt(KEY_MIN, info.tempMin)
                .putInt(KEY_CODE, info.code)
                .putInt(KEY_APPARENT, info.apparentTemp)
                .putInt(KEY_WIND, info.windKmh)
                .putInt(KEY_HUMIDITY, info.humidityPct)
                .putString(KEY_DAILY_JSON, serializeDailyJson(info.dailyForecasts))
                .apply();
        cn.youth996.ui.scenarios.ScenarioEngine.get().onWeatherUpdated(context, info);
    }

    private static String serializeDailyJson(List<DailyForecast> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (DailyForecast d : list) {
                try {
                    JSONObject obj = new JSONObject();
                    obj.put("dateIso", d.dateIso != null ? d.dateIso : "");
                    obj.put("dateLabel", d.dateLabel != null ? d.dateLabel : "");
                    obj.put("min", d.tempMin);
                    obj.put("max", d.tempMax);
                    obj.put("code", d.code);
                    obj.put("prob", d.precipProbPct);
                    obj.put("mm", d.precipMm);
                    obj.put("wind", d.windMaxKmh);
                    arr.put(obj);
                } catch (Exception ignored) {
                }
            }
        }
        return arr.toString();
    }

    private static List<DailyForecast> parseDailyJson(String raw) {
        List<DailyForecast> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                DailyForecast d = new DailyForecast();
                d.dateIso = obj.optString("dateIso", "");
                String cachedLbl = obj.optString("dateLabel", "");
                d.dateLabel = !d.dateIso.isEmpty() ? formatShortDateWithWeekday(d.dateIso) : cachedLbl;
                d.tempMin = obj.optInt("min", 0);
                d.tempMax = obj.optInt("max", 0);
                d.code = obj.optInt("code", 119);
                d.text = weatherText(d.code);
                d.iconRes = weatherIcon(d.code);
                d.precipProbPct = obj.optInt("prob", 0);
                d.precipMm = obj.optDouble("mm", 0.0);
                d.windMaxKmh = obj.optInt("wind", 0);
                out.add(d);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Получить актуальную погоду из сети; при ошибке вернуть null */
    private WeatherInfo fetchFromNetwork(boolean preferFreshGps) {
        GeoLocation geo = resolveLocation(preferFreshGps);

        // 1. Основной источник: Open-Meteo (быстрый, надёжный, без API-ключа)
        WeatherInfo info = fetchFromOpenMeteo(geo);
        if (info != null) {
            return info;
        }

        // 2. Резервный источник: wttr.in
        return fetchFromWttr(geo.city);
    }

    private WeatherInfo fetchFromOpenMeteo(GeoLocation geo) {
        try {
            String url = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current=temperature_2m,weather_code,apparent_temperature,relative_humidity_2m,wind_speed_10m"
                            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,wind_speed_10m_max"
                            + "&timezone=auto&forecast_days=11",
                    geo.lat, geo.lon);
            JSONObject json = new JSONObject(httpGet(url));
            JSONObject current = json.getJSONObject("current");
            JSONObject daily = json.getJSONObject("daily");

            int wmoCode = current.getInt("weather_code");
            int wwoCode = wmoToWwoCode(wmoCode);

            WeatherInfo info = new WeatherInfo();
            info.city = geo.city;
            info.temp = (int) Math.round(current.getDouble("temperature_2m"));
            info.apparentTemp = (int) Math.round(current.optDouble("apparent_temperature", info.temp));
            info.humidityPct = (int) Math.round(current.optDouble("relative_humidity_2m", -1.0));
            info.windKmh = (int) Math.round(current.optDouble("wind_speed_10m", 0.0));
            info.tempMax = (int) Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0));
            info.tempMin = (int) Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0));
            info.code = wwoCode;
            info.text = weatherText(info.code);
            info.iconRes = weatherIcon(info.code);

            JSONArray timeArr = daily.optJSONArray("time");
            JSONArray codeArr = daily.optJSONArray("weather_code");
            JSONArray maxArr = daily.getJSONArray("temperature_2m_max");
            JSONArray minArr = daily.getJSONArray("temperature_2m_min");
            JSONArray probArr = daily.optJSONArray("precipitation_probability_max");
            JSONArray sumArr = daily.optJSONArray("precipitation_sum");
            JSONArray windArr = daily.optJSONArray("wind_speed_10m_max");

            int count = maxArr.length();
            if (timeArr != null) count = Math.min(count, timeArr.length());
            count = Math.min(count, minArr.length());
            for (int i = 0; i < count; i++) {
                DailyForecast df = new DailyForecast();
                df.dateIso = timeArr != null ? timeArr.optString(i, "") : "";
                df.dateLabel = formatShortDateWithWeekday(df.dateIso);
                df.tempMax = (int) Math.round(maxArr.optDouble(i, info.tempMax));
                df.tempMin = (int) Math.round(minArr.optDouble(i, info.tempMin));
                int dayWmo = codeArr != null ? codeArr.optInt(i, wmoCode) : wmoCode;
                df.code = wmoToWwoCode(dayWmo);
                df.text = weatherText(df.code);
                df.iconRes = weatherIcon(df.code);
                df.precipProbPct = probArr != null && !probArr.isNull(i)
                        ? Math.max(0, Math.min(100, (int) Math.round(probArr.optDouble(i, 0.0))))
                        : 0;
                df.precipMm = sumArr != null && !sumArr.isNull(i)
                        ? Math.max(0.0, sumArr.optDouble(i, 0.0))
                        : 0.0;
                df.windMaxKmh = windArr != null && !windArr.isNull(i)
                        ? (int) Math.round(windArr.optDouble(i, 0.0))
                        : 0;
                info.dailyForecasts.add(df);
            }

            Log.i(TAG, "Погода получена (Open-Meteo): " + info.city
                    + " " + info.text + " " + info.temp + "°C, дней=" + info.dailyForecasts.size());
            return info;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка Open-Meteo: " + e.getMessage());
            return null;
        }
    }

    private WeatherInfo fetchFromWttr(String city) {
        try {
            String queryCity = city == null || city.isEmpty() ? DEFAULT_CITY : city;
            String url = "https://wttr.in/" + URLEncoder.encode(queryCity, "UTF-8")
                    + "?format=j1&lang=ru";
            JSONObject json = new JSONObject(httpGet(url));
            JSONObject current = json.getJSONArray("current_condition").getJSONObject(0);
            JSONArray weatherArr = json.getJSONArray("weather");
            JSONObject today = weatherArr.getJSONObject(0);

            WeatherInfo info = new WeatherInfo();
            info.city = queryCity;
            info.temp = current.getInt("temp_C");
            info.apparentTemp = current.optInt("FeelsLikeC", info.temp);
            info.humidityPct = current.optInt("humidity", -1);
            info.windKmh = current.optInt("windspeedKmph", 0);
            info.code = current.getInt("weatherCode");
            info.tempMax = today.getInt("maxtempC");
            info.tempMin = today.getInt("mintempC");
            info.text = weatherText(info.code);
            info.iconRes = weatherIcon(info.code);

            for (int i = 0; i < weatherArr.length(); i++) {
                JSONObject dayObj = weatherArr.getJSONObject(i);
                DailyForecast df = new DailyForecast();
                df.dateIso = dayObj.optString("date", "");
                df.dateLabel = formatShortDateWithWeekday(df.dateIso);
                df.tempMax = dayObj.optInt("maxtempC", info.tempMax);
                df.tempMin = dayObj.optInt("mintempC", info.tempMin);
                int dayCode = info.code;
                int maxChance = 0;
                int maxWind = 0;
                JSONArray hourly = dayObj.optJSONArray("hourly");
                if (hourly != null && hourly.length() > 0) {
                    int midIdx = hourly.length() / 2;
                    dayCode = hourly.getJSONObject(midIdx).optInt("weatherCode", info.code);
                    for (int h = 0; h < hourly.length(); h++) {
                        JSONObject hr = hourly.getJSONObject(h);
                        maxChance = Math.max(maxChance,
                                Math.max(hr.optInt("chanceofrain", 0), hr.optInt("chanceofsnow", 0)));
                        maxWind = Math.max(maxWind, hr.optInt("windspeedKmph", 0));
                    }
                }
                df.code = dayCode;
                df.text = weatherText(df.code);
                df.iconRes = weatherIcon(df.code);
                df.precipProbPct = Math.max(0, Math.min(100, maxChance));
                df.windMaxKmh = maxWind;
                info.dailyForecasts.add(df);
            }

            Log.i(TAG, "Погода получена (wttr.in): " + info.city
                    + " " + info.text + " " + info.temp + "°C, дней=" + info.dailyForecasts.size());
            return info;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка запроса погоды (wttr.in): " + e.getMessage());
            return null;
        }
    }

    /** Форматировать дату YYYY-MM-DD в вид "12.12 срд" */
    public static String formatShortDateWithWeekday(String isoDate) {
        if (isoDate == null || isoDate.trim().isEmpty()) {
            return "--.-- ---";
        }
        try {
            SimpleDateFormat inFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date date = inFmt.parse(isoDate.trim());
            if (date == null) {
                return isoDate;
            }
            Calendar cal = Calendar.getInstance();
            cal.setTime(date);
            int day = cal.get(Calendar.DAY_OF_MONTH);
            int month = cal.get(Calendar.MONTH) + 1;
            String dow;
            switch (cal.get(Calendar.DAY_OF_WEEK)) {
                case Calendar.MONDAY:    dow = "пнд"; break;
                case Calendar.TUESDAY:   dow = "втр"; break;
                case Calendar.WEDNESDAY: dow = "срд"; break;
                case Calendar.THURSDAY:  dow = "чтв"; break;
                case Calendar.FRIDAY:    dow = "птн"; break;
                case Calendar.SATURDAY:  dow = "сбт"; break;
                case Calendar.SUNDAY:    dow = "вск"; break;
                default:                 dow = "---"; break;
            }
            return String.format(Locale.US, "%02d.%02d %s", day, month, dow);
        } catch (Exception e) {
            return isoDate;
        }
    }

    /** Определить координаты и город: GPS (основной) -> кэш IP (24 ч) -> IP-геолокация -> Минск */
    private GeoLocation resolveLocation(boolean preferFreshGps) {
        // 1. Определение координат по GPS / системному LocationManager
        GeoLocation gpsGeo = resolveGpsLocation(preferFreshGps);
        if (gpsGeo != null) {
            return gpsGeo;
        }

        long geoAge = System.currentTimeMillis() - prefs.getLong(KEY_GEO_TIME, 0L);
        String cachedCity = prefs.getString(KEY_CITY, null);
        float cachedLat = prefs.getFloat(KEY_LAT, Float.NaN);
        float cachedLon = prefs.getFloat(KEY_LON, Float.NaN);
        if (cachedCity != null && !Float.isNaN(cachedLat) && !Float.isNaN(cachedLon)
                && geoAge < GEO_TTL) {
            return new GeoLocation(cachedCity, cachedLat, cachedLon);
        }

        // 2. Резерв: ipwho.is (HTTPS, содержит город и координаты)
        try {
            JSONObject json = new JSONObject(httpGet("https://ipwho.is/"));
            if (json.optBoolean("success", true)) {
                String rawCity = json.optString("city", "");
                if (rawCity.isEmpty()) {
                    rawCity = json.optString("region", "");
                }
                double lat = json.optDouble("latitude", Double.NaN);
                double lon = json.optDouble("longitude", Double.NaN);
                if (!rawCity.isEmpty() && !Double.isNaN(lat) && !Double.isNaN(lon)) {
                    String city = localizeCityName(rawCity);
                    return saveLocation(city, lat, lon, GEO_SOURCE_IP);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка геолокации ipwho.is: " + e.getMessage());
        }

        // 3. Резерв: ip-api.com (поддерживает lang=ru)
        try {
            JSONObject json = new JSONObject(httpGet("http://ip-api.com/json/?lang=ru"));
            if ("success".equalsIgnoreCase(json.optString("status", ""))) {
                String rawCity = json.optString("city", "");
                if (rawCity.isEmpty()) {
                    rawCity = json.optString("regionName", "");
                }
                double lat = json.optDouble("lat", Double.NaN);
                double lon = json.optDouble("lon", Double.NaN);
                if (!rawCity.isEmpty() && !Double.isNaN(lat) && !Double.isNaN(lon)) {
                    String city = localizeCityName(rawCity);
                    return saveLocation(city, lat, lon, GEO_SOURCE_IP);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка геолокации ip-api.com: " + e.getMessage());
        }

        if (cachedCity != null && !Float.isNaN(cachedLat) && !Float.isNaN(cachedLon)) {
            return new GeoLocation(cachedCity, cachedLat, cachedLon);
        }
        return new GeoLocation(DEFAULT_CITY, DEFAULT_LAT, DEFAULT_LON);
    }

    /** Получить координаты через системный GPS / Network LocationManager */
    @SuppressWarnings("MissingPermission")
    private GeoLocation resolveGpsLocation(boolean preferFreshFix) {
        if (!hasLocationPermission()) {
            return null;
        }
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                return null;
            }

            long now = System.currentTimeMillis();
            long maxFreshAge = preferFreshFix ? GPS_FRESH_DRIVING_MAX_AGE_MS : GPS_FRESH_MAX_AGE_MS;
            Location freshBest = null;
            Location recentBest = null;
            Location anyBest = null;

            String[] providers = new String[]{
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER
            };
            for (String provider : providers) {
                try {
                    if (!lm.isProviderEnabled(provider)
                            && !LocationManager.PASSIVE_PROVIDER.equals(provider)) {
                        continue;
                    }
                    Location loc = lm.getLastKnownLocation(provider);
                    if (!isValidLocation(loc)) {
                        continue;
                    }
                    if (anyBest == null || loc.getTime() > anyBest.getTime()) {
                        anyBest = loc;
                    }
                    long age = now - loc.getTime();
                    if (age >= 0 && age <= GPS_FRESH_MAX_AGE_MS) {
                        if (recentBest == null
                                || LocationManager.GPS_PROVIDER.equals(provider)
                                || (!LocationManager.GPS_PROVIDER.equals(recentBest.getProvider())
                                && loc.getTime() > recentBest.getTime())) {
                            recentBest = loc;
                        }
                    }
                    if (age >= 0 && age <= maxFreshAge) {
                        if (freshBest == null
                                || LocationManager.GPS_PROVIDER.equals(provider)
                                || (!LocationManager.GPS_PROVIDER.equals(freshBest.getProvider())
                                && loc.getTime() > freshBest.getTime())) {
                            freshBest = loc;
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            Location chosen = freshBest;
            if (chosen == null) {
                chosen = requestSingleGpsFix(lm);
            }
            if (chosen == null) {
                chosen = recentBest;
            }
            if (chosen == null) {
                chosen = anyBest;
            }
            if (!isValidLocation(chosen)) {
                return null;
            }

            double lat = chosen.getLatitude();
            double lon = chosen.getLongitude();
            String city = resolveCityNameForCoords(lat, lon);
            Log.i(TAG, "Координаты получены по GPS (" + chosen.getProvider() + "): "
                    + city + " (" + lat + ", " + lon + ")");
            return saveLocation(city, lat, lon, GEO_SOURCE_GPS);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка определения координат по GPS: " + e.getMessage());
            return null;
        }
    }

    private static boolean isValidLocation(Location loc) {
        if (loc == null) {
            return false;
        }
        double lat = loc.getLatitude();
        double lon = loc.getLongitude();
        return !Double.isNaN(lat) && !Double.isNaN(lon)
                && (Math.abs(lat) > 0.0001 || Math.abs(lon) > 0.0001);
    }

    /** Запросить одиночное обновление координат GPS / сети с коротким таймаутом */
    @SuppressWarnings("MissingPermission")
    private Location requestSingleGpsFix(LocationManager lm) {
        boolean gpsEnabled = false;
        boolean netEnabled = false;
        try {
            gpsEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (Exception ignored) {
        }
        try {
            netEnabled = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception ignored) {
        }
        if (!gpsEnabled && !netEnabled) {
            return null;
        }

        AtomicReference<Location> resultRef = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (!isValidLocation(location)) {
                    return;
                }
                Location current = resultRef.get();
                if (current == null || LocationManager.GPS_PROVIDER.equals(location.getProvider())) {
                    resultRef.set(location);
                }
                if (LocationManager.GPS_PROVIDER.equals(location.getProvider())) {
                    latch.countDown();
                }
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };

        boolean requested = false;
        try {
            final boolean useGps = gpsEnabled;
            final boolean useNet = netEnabled;
            main.post(() -> {
                try {
                    if (useGps) {
                        lm.requestLocationUpdates(
                                LocationManager.GPS_PROVIDER, 0L, 0f, listener, Looper.getMainLooper());
                    }
                    if (useNet) {
                        lm.requestLocationUpdates(
                                LocationManager.NETWORK_PROVIDER, 0L, 0f, listener, Looper.getMainLooper());
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Не удалось запустить запрос GPS: " + e.getMessage());
                    latch.countDown();
                }
            });
            requested = true;
            latch.await(GPS_SINGLE_FIX_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (requested) {
                main.post(() -> {
                    try {
                        lm.removeUpdates(listener);
                    } catch (Exception ignored) {
                    }
                });
            }
        }
        return resultRef.get();
    }

    /** Определить название города на русском языке по GPS-координатам */
    private String resolveCityNameForCoords(double lat, double lon) {
        long geoAge = System.currentTimeMillis() - prefs.getLong(KEY_GEO_TIME, 0L);
        String cachedCity = prefs.getString(KEY_CITY, null);
        String geoSource = prefs.getString(KEY_GEO_SOURCE, "");
        float cachedLat = prefs.getFloat(KEY_LAT, Float.NaN);
        float cachedLon = prefs.getFloat(KEY_LON, Float.NaN);
        if (GEO_SOURCE_GPS.equals(geoSource)
                && cachedCity != null && !cachedCity.isEmpty()
                && !Float.isNaN(cachedLat) && !Float.isNaN(cachedLon)
                && geoAge < GEO_TTL
                && Math.abs(lat - cachedLat) < CITY_REUSE_DELTA_DEG
                && Math.abs(lon - cachedLon) < CITY_REUSE_DELTA_DEG) {
            return cachedCity;
        }

        // 1. Системный Android Geocoder
        if (Geocoder.isPresent()) {
            try {
                Geocoder geocoder = new Geocoder(context, new Locale("ru"));
                List<Address> addresses = geocoder.getFromLocation(lat, lon, 1);
                if (addresses != null && !addresses.isEmpty()) {
                    Address addr = addresses.get(0);
                    String raw = firstNonEmpty(
                            addr.getLocality(),
                            addr.getSubAdminArea(),
                            addr.getAdminArea());
                    if (!raw.isEmpty()) {
                        return localizeCityName(raw);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Ошибка Geocoder: " + e.getMessage());
            }
        }

        // 2. Резервное обратное геокодирование OpenStreetMap Nominatim (для ГУ без Google-сервисов)
        try {
            String url = String.format(Locale.US,
                    "https://nominatim.openstreetmap.org/reverse?format=jsonv2"
                            + "&lat=%.5f&lon=%.5f&zoom=10&accept-language=ru",
                    lat, lon);
            JSONObject json = new JSONObject(httpGet(url, "YouthDesktop/1.0 (Android; BYD)"));
            JSONObject address = json.optJSONObject("address");
            if (address != null) {
                String raw = firstNonEmpty(
                        address.optString("city", ""),
                        address.optString("town", ""),
                        address.optString("village", ""),
                        address.optString("municipality", ""),
                        address.optString("county", ""),
                        address.optString("state", ""));
                if (!raw.isEmpty()) {
                    return localizeCityName(raw);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка обратного геокодирования Nominatim: " + e.getMessage());
        }

        return (cachedCity != null && !cachedCity.isEmpty()) ? cachedCity : DEFAULT_CITY;
    }

    private static String firstNonEmpty(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (v != null) {
                String trimmed = v.trim();
                if (!trimmed.isEmpty()) {
                    return trimmed;
                }
            }
        }
        return "";
    }

    private GeoLocation saveLocation(String city, double lat, double lon, String source) {
        prefs.edit()
                .putString(KEY_CITY, city)
                .putFloat(KEY_LAT, (float) lat)
                .putFloat(KEY_LON, (float) lon)
                .putLong(KEY_GEO_TIME, System.currentTimeMillis())
                .putString(KEY_GEO_SOURCE, source)
                .apply();
        Log.i(TAG, "Определён город [" + source + "]: " + city + " (" + lat + ", " + lon + ")");
        return new GeoLocation(city, lat, lon);
    }

    private static String localizeCityName(String raw) {
        if (raw == null) {
            return DEFAULT_CITY;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return DEFAULT_CITY;
        }
        String mapped = CITY_RU_MAP.get(trimmed.toLowerCase(Locale.ROOT));
        return mapped != null ? mapped : trimmed;
    }

    private static String httpGet(String url) throws Exception {
        return httpGet(url, "Mozilla/5.0");
    }

    private static String httpGet(String url, String userAgent) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("User-Agent", userAgent);
        try {
            if (connection.getResponseCode() != 200) {
                throw new IllegalStateException("HTTP " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int len;
                while ((len = in.read(buffer)) > 0) {
                    out.write(buffer, 0, len);
                }
                return out.toString("UTF-8");
            }
        } finally {
            connection.disconnect();
        }
    }

    /** Преобразование WMO кода Open-Meteo в код WWO */
    private static int wmoToWwoCode(int wmo) {
        switch (wmo) {
            case 0:
                return 113; // Ясно
            case 1:
            case 2:
                return 116; // Малооблачно
            case 3:
                return 122; // Пасмурно
            case 45:
            case 48:
                return 248; // Туман
            case 51:
            case 53:
            case 61:
            case 80:
                return 296; // Небольшой дождь
            case 55:
            case 63:
            case 81:
                return 302; // Дождь
            case 65:
            case 82:
                return 308; // Ливень
            case 56:
            case 57:
            case 66:
            case 67:
                return 311; // Ледяной дождь
            case 71:
            case 85:
                return 326; // Снег
            case 73:
                return 332; // Умеренный снег
            case 75:
            case 86:
                return 338; // Сильный снег
            case 77:
                return 350; // Снежная крупа / град
            case 95:
            case 96:
            case 99:
                return 389; // Гроза
            default:
                return 119; // Облачно
        }
    }

    /** Описание погоды на русском языке по коду WWO */
    public static String weatherText(int code) {
        switch (code) {
            case 113: return "Ясно";
            case 116: return "Малооблачно";
            case 119: return "Облачно";
            case 122: return "Пасмурно";
            case 143:
            case 248:
            case 260: return "Туман";
            case 149: return "Дымка";
            case 227:
            case 230: return "Метель";
            case 200:
            case 386:
            case 389:
            case 392:
            case 395: return "Гроза";
            case 179:
            case 323:
            case 326:
            case 368: return "Снег";
            case 329:
            case 332:
            case 371: return "Умер. снег";
            case 335:
            case 338: return "Сильный снег";
            case 182:
            case 185:
            case 281:
            case 284:
            case 311:
            case 314: return "Ледяной дождь";
            case 317:
            case 320:
            case 362:
            case 365: return "Мокрый снег";
            case 350:
            case 374:
            case 377: return "Град";
            case 176:
            case 263:
            case 266:
            case 293:
            case 296:
            case 353: return "Небольшой дождь";
            case 299:
            case 302:
            case 356: return "Дождь";
            case 305:
            case 308:
            case 359: return "Ливень";
            default: return "Облачно";
        }
    }

    /** Иконка погоды по коду WWO */
    public static int weatherIcon(int code) {
        switch (code) {
            case 113: return R.drawable.ic_weather_sunny;
            case 116: return R.drawable.ic_weather_partly_cloudy;
            case 119:
            case 122:
            case 143:
            case 149:
            case 248:
            case 260: return R.drawable.ic_weather_cloudy;
            case 179:
            case 227:
            case 230:
            case 323:
            case 326:
            case 329:
            case 332:
            case 335:
            case 338:
            case 368:
            case 371: return R.drawable.ic_weather_snow;
            case 176:
            case 182:
            case 185:
            case 200:
            case 263:
            case 266:
            case 281:
            case 284:
            case 293:
            case 296:
            case 299:
            case 302:
            case 305:
            case 308:
            case 311:
            case 314:
            case 317:
            case 320:
            case 350:
            case 353:
            case 356:
            case 359:
            case 362:
            case 365:
            case 374:
            case 377:
            case 386:
            case 389:
            case 392:
            case 395: return R.drawable.ic_weather_rain;
            default: return R.drawable.ic_weather_cloudy;
        }
    }
}

