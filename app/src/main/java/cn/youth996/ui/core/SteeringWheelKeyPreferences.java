package cn.youth996.ui.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Хранилище и быстрый потокобезопасный кэш настроек переназначения кнопок руля BYD.
 */
public final class SteeringWheelKeyPreferences {

    public static final String PREFS_NAME = "steering_wheel_settings";
    private static final String KEY_ENABLED = "steering_enabled";
    private static final String KEY_BINDINGS_JSON = "steering_bindings_json";

    public static final String ACTION_LAUNCH_APP = "launch_app";
    public static final String ACTION_OPEN_PIP = "open_pip";
    public static final String ACTION_TOGGLE_NAVI = "toggle_navi";
    public static final String ACTION_TOGGLE_TECH = "toggle_tech";
    public static final String ACTION_TOGGLE_MUSIC_CARD = "toggle_music_card";
    public static final String ACTION_MEDIA_PLAY_PAUSE = "media_play_pause";
    public static final String ACTION_MEDIA_NEXT = "media_next";
    public static final String ACTION_MEDIA_PREV = "media_prev";
    public static final String ACTION_HOME = "action_home";
    public static final String ACTION_BACK = "action_back";
    public static final String ACTION_RECENTS = "action_recents";
    public static final String ACTION_WAKE_VOICE = "wake_voice";
    public static final String ACTION_TOGGLE_AC = "ac_toggle";
    public static final String ACTION_TOGGLE_CLIMATE_POPUP = "toggle_climate_popup";
    public static final String ACTION_TOGGLE_SEAT_HEATING_POPUP = "toggle_seat_heating_popup";

    /** Типичные коды кнопок руля BYD (используются для подсказок и быстрого ручного выбора). */
    public static final int[] KNOWN_PRESET_KEYCODES = {
            351, // Правая звезда (короткое)
            352, // Правая звезда (долгое)
            305, // Левая звезда
            320, // Голос
            353, // Нажатие ролика громкости
            321, // Доп. кнопка слева
            383  // Доп. кнопка справа
    };

    /** Специфичные keyCode ролика громкости на ГУ BYD DiLink (Linux scanCode 115/114/113). */
    public static final int KEYCODE_BYD_VOLUME_UP = 291;
    public static final int KEYCODE_BYD_VOLUME_DOWN = 292;
    public static final int KEYCODE_BYD_VOLUME_MUTE = 293;
    public static final int SCANCODE_LINUX_VOLUME_UP = 115;
    public static final int SCANCODE_LINUX_VOLUME_DOWN = 114;

    private static final Map<Integer, String> KNOWN_KEY_NAMES = new LinkedHashMap<>();
    private static final Set<Integer> NON_ASSIGNABLE_KEYCODES = new HashSet<>(Arrays.asList(
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KEYCODE_BYD_VOLUME_UP,
            KEYCODE_BYD_VOLUME_DOWN,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_CALL,
            KeyEvent.KEYCODE_ENDCALL,
            309, // Карусель приборной панели BYD
            310  // Камера 360° BYD
    ));

    static {
        KNOWN_KEY_NAMES.put(351, "Правая звезда (короткое)");
        KNOWN_KEY_NAMES.put(352, "Правая звезда (долгое)");
        KNOWN_KEY_NAMES.put(305, "Левая звезда");
        KNOWN_KEY_NAMES.put(320, "Голосовой ассистент");
        KNOWN_KEY_NAMES.put(353, "Нажатие ролика громкости");
        KNOWN_KEY_NAMES.put(KEYCODE_BYD_VOLUME_MUTE, "Ролик громкости / Mute (BYD)");
        KNOWN_KEY_NAMES.put(309, "Карусель приборки");
        KNOWN_KEY_NAMES.put(310, "Камера 360°");
        KNOWN_KEY_NAMES.put(321, "Доп. кнопка слева");
        KNOWN_KEY_NAMES.put(383, "Доп. кнопка справа");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Медиа: Пауза / Пуск");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_MEDIA_NEXT, "Медиа: След. трек");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Медиа: Пред. трек");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_MEDIA_PLAY, "Медиа: Воспроизведение");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_MEDIA_PAUSE, "Медиа: Пауза");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_VOLUME_UP, "Громкость +");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_VOLUME_DOWN, "Громкость -");
        KNOWN_KEY_NAMES.put(KEYCODE_BYD_VOLUME_UP, "Громкость + (BYD)");
        KNOWN_KEY_NAMES.put(KEYCODE_BYD_VOLUME_DOWN, "Громкость - (BYD)");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_BACK, "Системная «Назад»");
        KNOWN_KEY_NAMES.put(KeyEvent.KEYCODE_HOME, "Системная «Домой»");
    }

    public static boolean isVolumeUpKey(int keyCode, int scanCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KEYCODE_BYD_VOLUME_UP
                || scanCode == SCANCODE_LINUX_VOLUME_UP;
    }

    public static boolean isVolumeDownKey(int keyCode, int scanCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KEYCODE_BYD_VOLUME_DOWN
                || scanCode == SCANCODE_LINUX_VOLUME_DOWN;
    }

    public static final class ActionOption {
        public final String id;
        public final String title;
        public final boolean requiresApp;

        ActionOption(String id, String title, boolean requiresApp) {
            this.id = id;
            this.title = title;
            this.requiresApp = requiresApp;
        }
    }

    private static final List<ActionOption> ACTION_OPTIONS = Arrays.asList(
            new ActionOption(ACTION_LAUNCH_APP, "Открыть приложение", true),
            new ActionOption(ACTION_OPEN_PIP, "Открыть приложение в окне (PiP)", true),
            new ActionOption(ACTION_TOGGLE_NAVI, "Показать / скрыть навигатор", false),
            new ActionOption(ACTION_TOGGLE_TECH, "Показать / скрыть техпанель BYD", false),
            new ActionOption(ACTION_TOGGLE_MUSIC_CARD, "Показать / скрыть окно музыки", false),
            new ActionOption(ACTION_MEDIA_PLAY_PAUSE, "Музыка: Пауза / Воспроизведение", false),
            new ActionOption(ACTION_MEDIA_NEXT, "Музыка: Следующий трек", false),
            new ActionOption(ACTION_MEDIA_PREV, "Музыка: Предыдущий трек", false),
            new ActionOption(ACTION_HOME, "На главный экран (Лаунчер)", false),
            new ActionOption(ACTION_BACK, "Назад", false),
            new ActionOption(ACTION_RECENTS, "Недавние приложения", false),
            new ActionOption(ACTION_WAKE_VOICE, "Штатный голосовой ассистент BYD", false),
            new ActionOption(ACTION_TOGGLE_AC, "Климат-контроль: Вкл / Выкл", false),
            new ActionOption(ACTION_TOGGLE_CLIMATE_POPUP, "Окно климата (всплывающее)", false),
            new ActionOption(ACTION_TOGGLE_SEAT_HEATING_POPUP, "Окно обогрева сидений", false)
    );

    public static final class Binding {
        public final int keyCode;
        public final String action;
        public final String packageName;
        public final String appLabel;

        public Binding(int keyCode, String action, String packageName, String appLabel) {
            this.keyCode = keyCode;
            this.action = action;
            this.packageName = packageName == null ? "" : packageName;
            this.appLabel = appLabel == null ? "" : appLabel;
        }
    }

    private static final Object CACHE_LOCK = new Object();
    private static volatile boolean cacheLoaded = false;
    private static volatile boolean cachedEnabled = true;
    private static volatile Map<Integer, Binding> cachedMap = Collections.emptyMap();

    private SteeringWheelKeyPreferences() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static void ensureLoaded(Context ctx) {
        if (cacheLoaded) {
            return;
        }
        synchronized (CACHE_LOCK) {
            if (cacheLoaded) {
                return;
            }
            SharedPreferences p = prefs(ctx);
            cachedEnabled = p.getBoolean(KEY_ENABLED, true);
            cachedMap = parseJson(p.getString(KEY_BINDINGS_JSON, "[]"));
            cacheLoaded = true;
        }
    }

    private static Map<Integer, Binding> parseJson(String raw) {
        Map<Integer, Binding> result = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                int keyCode = obj.optInt("keyCode", 0);
                String action = obj.optString("action", "");
                if (keyCode <= 0 || action.isEmpty()) continue;
                String pkg = obj.optString("packageName", "");
                String label = obj.optString("appLabel", "");
                result.put(keyCode, new Binding(keyCode, action, pkg, label));
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    private static void saveMapLocked(Context ctx, Map<Integer, Binding> nextMap) {
        JSONArray arr = new JSONArray();
        for (Binding b : nextMap.values()) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("keyCode", b.keyCode);
                obj.put("action", b.action);
                obj.put("packageName", b.packageName);
                obj.put("appLabel", b.appLabel);
                arr.put(obj);
            } catch (Exception ignored) {
            }
        }
        prefs(ctx).edit().putString(KEY_BINDINGS_JSON, arr.toString()).apply();
        cachedMap = Collections.unmodifiableMap(new LinkedHashMap<>(nextMap));
        cacheLoaded = true;
    }

    public static boolean isEnabled(Context ctx) {
        ensureLoaded(ctx);
        return cachedEnabled;
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        synchronized (CACHE_LOCK) {
            ensureLoaded(ctx);
            cachedEnabled = enabled;
            prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
        }
    }

    public static Binding getBinding(Context ctx, int keyCode) {
        ensureLoaded(ctx);
        if (!cachedEnabled || cachedMap.isEmpty()) {
            return null;
        }
        return cachedMap.get(keyCode);
    }

    public static List<Binding> getAllBindings(Context ctx) {
        ensureLoaded(ctx);
        return new ArrayList<>(cachedMap.values());
    }

    public static void putBinding(Context ctx, Binding binding) {
        if (binding == null || binding.keyCode <= 0) {
            return;
        }
        synchronized (CACHE_LOCK) {
            ensureLoaded(ctx);
            Map<Integer, Binding> next = new LinkedHashMap<>(cachedMap);
            next.put(binding.keyCode, binding);
            saveMapLocked(ctx, next);
        }
    }

    public static void removeBinding(Context ctx, int keyCode) {
        synchronized (CACHE_LOCK) {
            ensureLoaded(ctx);
            if (!cachedMap.containsKey(keyCode)) {
                return;
            }
            Map<Integer, Binding> next = new LinkedHashMap<>(cachedMap);
            next.remove(keyCode);
            saveMapLocked(ctx, next);
        }
    }

    public static boolean isAssignableKeyCode(int keyCode) {
        return keyCode > 0 && !NON_ASSIGNABLE_KEYCODES.contains(keyCode);
    }

    public static String getKeyDisplayName(int keyCode) {
        String known = KNOWN_KEY_NAMES.get(keyCode);
        if (known != null) {
            return known;
        }
        String sys = KeyEvent.keyCodeToString(keyCode);
        if (sys != null && !sys.equals(String.valueOf(keyCode))) {
            return sys.replace("KEYCODE_", "");
        }
        return "Кнопка #" + keyCode;
    }

    public static List<ActionOption> getActionOptions() {
        return ACTION_OPTIONS;
    }

    public static String getActionTitle(String actionId) {
        for (ActionOption opt : ACTION_OPTIONS) {
            if (opt.id.equals(actionId)) {
                return opt.title;
            }
        }
        return actionId;
    }

    public static String formatBindingSummary(Binding binding) {
        if (binding == null) {
            return "";
        }
        String base = getActionTitle(binding.action);
        if ((ACTION_LAUNCH_APP.equals(binding.action) || ACTION_OPEN_PIP.equals(binding.action))
                && !binding.packageName.isEmpty()) {
            String app = binding.appLabel.isEmpty() ? binding.packageName : binding.appLabel;
            return base + ": " + app;
        }
        return base;
    }

    /**
     * Проверяет, включена ли служба перехвата кнопок BYDMate в системном списке Accessibility,
     * чтобы предупредить пользователя о возможном конфликте кодов.
     */
    public static boolean isBydMateSteeringServiceEnabled(Context ctx) {
        try {
            String enabled = android.provider.Settings.Secure.getString(
                    ctx.getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return enabled != null && enabled.contains("com.bydmate.app");
        } catch (Throwable ignored) {
            return false;
        }
    }
}
