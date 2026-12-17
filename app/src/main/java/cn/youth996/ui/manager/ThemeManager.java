package cn.youth996.ui.manager;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

import java.util.Collections;
import cn.youth996.ui.R;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Менеджер тем и обоев рабочего стола
 *
 * Описание:
 * 1. Управление конфигурацией тем
 * 2. Хранение и загрузка настроек обоев
 * 3. Управление режимом темы и акцентным цветом
 * 4. Предустановленные цветовые схемы
 * 5. Настройка стиля иконок
 *
 * Хранение данных:
 * - Конфигурация в SharedPreferences
 * - Обои хранятся в виде URI
 * - Цвета темы хранятся как целые числа (ARGB)
 *
 * Предустановленные темы:
 * - Классический синий
 * - Свежий зелёный
 * - Яркий красный
 * - Элегантный фиолетовый
 * - Энергичный оранжевый
 * - Технологичный бирюзовый
 *
 * @author Andriuscha & AI
 */
public class ThemeManager {

    // ==================== Ключи хранения ====================
    /** Имя файла SharedPreferences */
    private static final String PREFS_NAME = "theme_prefs";

    /** Ключ URI обоев */
    private static final String KEY_WALLPAPER_URI = "wallpaper_uri";

    /** Ключ списка пользовательских обоев (URI локальных изображений через перенос строки) */
    private static final String KEY_CUSTOM_WALLPAPERS = "custom_wallpapers";

    /** Ключ живых обоев — URI видео/GIF (приоритет выше статических обоев) */
    private static final String KEY_DYNAMIC_WALLPAPER = "dynamic_wallpaper_uri";

    /** Ключ списка использованных обоев Bing (для ротации без повторов) */
    private static final String KEY_BING_USED_URLS = "bing_used_urls";

    /** Ключ интервала автосмены обоев (секунды, 0 = выкл.) */
    private static final String KEY_WALLPAPER_ROTATE_SECONDS = "wallpaper_rotate_seconds";

    /** Устаревший ключ интервала в минутах (только для пересчёта при чтении) */
    private static final String KEY_WALLPAPER_ROTATE_MINUTES = "wallpaper_rotate_minutes";

    /** Ключ индекса встроенных обоев */
    private static final String KEY_WALLPAPER_INDEX = "wallpaper_index";

    /** Broadcast-событие смены обоев для обновления рабочего стола */
    public static final String ACTION_WALLPAPER_CHANGED = "cn.youth996.ui.action.WALLPAPER_CHANGED";

    /** Каталог встроенных обоев в assets */
    public static final String[] BUILT_IN_WALLPAPERS = {
        "webui/wallpaper/0.jpg",
        "webui/wallpaper/0_cockpit.jpg",
        "webui/wallpaper/11.jpg",
        "webui/wallpaper/12.jpg",
        "webui/wallpaper/13.jpg",
        "webui/wallpaper/14.jpg",
        "webui/wallpaper/15.jpg",
        "webui/wallpaper/1.jpg",
        "webui/wallpaper/2.jpg",
        "webui/wallpaper/3.jpg",
        "webui/wallpaper/4.jpg",
        "webui/wallpaper/5.jpg",
        "webui/wallpaper/6.jpg",
        "webui/wallpaper/7.jpg",
        "webui/wallpaper/8.jpg",
        "webui/wallpaper/9.jpg",
        "webui/wallpaper/10.jpg"
    };

    /** Префикс asset URI встроенных обоев */
    private static final String ASSET_URI_PREFIX = "file:///android_asset/";

    /**
     * Ключ режима темы:
     * см. {@link ThemeMode}: LIGHT=0 / DARK=1 / AUTO=2
     */
    private static final String KEY_THEME_MODE = "theme_mode";

    /** Broadcast-событие смены темы для обновления Activity */
    public static final String ACTION_THEME_CHANGED = "cn.youth996.ui.action.THEME_CHANGED";

    /** Ключ акцентного цвета */
    private static final String KEY_ACCENT_COLOR = "accent_color";

    /** Выбранная цветовая палитра для тёмной темы */
    private static final String KEY_DARK_STYLE_ID = "dark_style_id";
    public static final String DEFAULT_DARK_STYLE_ID = "cyber_cyan";

    public static final int SURFACE_CARD = 0;
    public static final int SURFACE_STATUSBAR = 1;
    public static final int SURFACE_TASKBAR = 2;

    /** Ключ стиля иконок */
    private static final String KEY_ICON_STYLE = "icon_style";

    // ==================== Поля класса ====================
    /** Контекст приложения для доступа к SharedPreferences */
    private Context context;

    /** Экземпляр SharedPreferences */
    private SharedPreferences prefs;

    /**
     * Конструктор:
     *
     * Инициализация менеджера тем и создание SharedPreferences
     * Создаёт SharedPreferences
     *
     * @param context контекст
     */
    public ThemeManager(Context context) {
        this.context = context;
        // Открываем SharedPreferences в приватном режиме
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Установка обоев:
     *
     * сохраняет URI обоев в SharedPreferences
     * в виде строки Uri.toString()
     *
     * @param uri URI изображения обоев
     */
    public void setWallpaper(Uri uri) {
        // Преобразуем URI в строку и сохраняем
        prefs.edit().putString(KEY_WALLPAPER_URI, uri.toString()).apply();
    }

    /**
     * Сброс пользовательских обоев
     *
     * Вызывается при возврате к встроенным обоям
     */
    public void clearWallpaperUri() {
        prefs.edit().remove(KEY_WALLPAPER_URI).apply();
    }

    /**
     * Установка индекса встроенных обоев
     *
     * @param index индекс в списке встроенных обоев
     */
    public void setWallpaperIndex(int index) {
        prefs.edit().putInt(KEY_WALLPAPER_INDEX, index).apply();
    }

    /**
     * Получение индекса встроенных обоев
     *
     * @return текущий индекс встроенных обоев (по умолчанию 0)
     */
    public int getWallpaperIndex() {
        int index = prefs.getInt(KEY_WALLPAPER_INDEX, 0);
        if (index < 0 || index >= BUILT_IN_WALLPAPERS.length) {
            return 0;
        }
        return index;
    }

    /**
     * Получение списка добавленных локальных обоев
     *
     * @return список URI локальных обоев в порядке добавления
     */
    public List<Uri> getCustomWallpapers() {
        List<Uri> list = new ArrayList<>();
        String raw = prefs.getString(KEY_CUSTOM_WALLPAPERS, null);
        if (raw == null || raw.isEmpty()) {
            return list;
        }
        for (String item : raw.split("\n")) {
            if (!item.isEmpty()) {
                list.add(Uri.parse(item));
            }
        }
        return list;
    }

    /**
     * Добавляет локальные обои в список (с автоматической дедупликацией)
     *
     * @param uri URI локального изображения
     * @return true если добавлено, false если уже существует или пусто
     */
    public boolean addCustomWallpaper(Uri uri) {
        if (uri == null) {
            return false;
        }
        List<Uri> list = getCustomWallpapers();
        if (list.contains(uri)) {
            return false;
        }
        list.add(uri);
        saveCustomWallpapers(list);
        return true;
    }

    /**
     * Удаляет локальные обои из списка вместе с локальной копией файла;
     * если удаляются текущие активные обои, возвращает обои по умолчанию.
     *
     * @param uri URI локальных обоев
     * @return true при успешном удалении
     */
    public boolean removeCustomWallpaper(Uri uri) {
        if (uri == null) {
            return false;
        }
        List<Uri> list = getCustomWallpapers();
        if (!list.remove(uri)) {
            return false;
        }
        saveCustomWallpapers(list);

        // Удаляем локальную копию, созданную при импорте в каталог обоев
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            File file = new File(uri.getPath());
            File parent = file.getParentFile();
            if (parent != null && "wallpapers".equals(parent.getName()) && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }

        boolean wasCurrent = uri.equals(getWallpaperUri());
        if (wasCurrent) {
            clearWallpaperUri();
            setWallpaperIndex(0);
        }
        return wasCurrent;
    }

    /** Сохранение списка локальных обоев */
    private void saveCustomWallpapers(List<Uri> list) {
        StringBuilder sb = new StringBuilder();
        for (Uri item : list) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(item.toString());
        }
        prefs.edit().putString(KEY_CUSTOM_WALLPAPERS, sb.toString()).apply();
    }

    /**
     * Копирует выбранное изображение во внешнюю директорию приложения (Android/data/<пакет>/files/Pictures/wallpapers),
     * доступную в файловом менеджере, чтобы удаление исходника не влияло на обои.
     * При недоступности внешнего каталога используется внутренний приватный каталог.
     *
     * @param context контекст
     * @param source исходный URI изображения, выбранного пользователем
     * @return file URI локальной копии или null при ошибке импорта
     */
    public Uri importWallpaper(Context context, Uri source) {
        if (source == null) {
            return null;
        }
        try (InputStream in = context.getContentResolver().openInputStream(source)) {
            return saveWallpaperStream(context, in);
        } catch (Exception e) {
            // URI из системного пикера может не иметь права чтения (SecurityException) — возвращаем null
            android.util.Log.w("ThemeManager", "Ошибка импорта обоев: " + source, e);
            return null;
        }
    }

    /**
     * Скачивает сетевые обои (например, «Обои дня» Bing) в локальный каталог обоев.
     *
     * @param context  контекст
     * @param imageUrl URL изображения
     * @return file URI локальной копии или null при ошибке
     */
    public Uri importWallpaperFromUrl(Context context, String imageUrl) {
        if (imageUrl == null || imageUrl.isEmpty()) {
            return null;
        }
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL(imageUrl).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            return saveWallpaperStream(context, connection.getInputStream());
        } catch (IOException e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Импортирует живые обои (видео / GIF) в локальный каталог обоев
     * с сохранением расширения файла для корректного распознавания форматом плеера.
     *
     * Входной поток должен быть открыт в колбэке ActivityResult, так как разрешение на чтение URI
     * на ГУ действует только внутри этого колбэка.
     *
     * @param context  контекст
     * @param source   URI выбранного видео/GIF
     * @param in       открытый InputStream
     * @param mimeType MIME-тип URI или null
     * @return file URI локальной копии или null при ошибке
     */
    public Uri importDynamicWallpaper(Context context, Uri source, InputStream in, String mimeType) {
        if (source == null || in == null) {
            return null;
        }
        String extension = ".mp4";
        if (mimeType != null) {
            if (mimeType.contains("gif")) {
                extension = ".gif";
            } else if (mimeType.startsWith("video/")) {
                int slash = mimeType.indexOf('/');
                if (slash > 0 && slash < mimeType.length() - 1) {
                    extension = "." + mimeType.substring(slash + 1);
                }
            }
        }
        try {
            return saveWallpaperStream(context, in, extension);
        } catch (Exception e) {
            android.util.Log.w("ThemeManager", "Ошибка импорта живых обоев: " + source, e);
            return null;
        }
    }

    /** Возвращает текущие живые обои (видео/GIF) или null */
    public Uri getDynamicWallpaper() {
        String raw = prefs.getString(KEY_DYNAMIC_WALLPAPER, null);
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        return Uri.parse(raw);
    }

    /** Устанавливает живые обои (видео/GIF) */
    public void setDynamicWallpaper(Uri uri) {
        if (uri == null) {
            clearDynamicWallpaper();
            return;
        }
        prefs.edit().putString(KEY_DYNAMIC_WALLPAPER, uri.toString()).apply();
    }

    /** Очищает живые обои и удаляет их локальную копию */
    public void clearDynamicWallpaper() {
        Uri current = getDynamicWallpaper();
        prefs.edit().remove(KEY_DYNAMIC_WALLPAPER).apply();
        if (current != null && "file".equals(current.getScheme()) && current.getPath() != null) {
            File file = new File(current.getPath());
            File parent = file.getParentFile();
            if (parent != null && "wallpapers".equals(parent.getName()) && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    /** Записывает поток в каталог обоев, возвращает file URI */
    private Uri saveWallpaperStream(Context context, InputStream in) {
        return saveWallpaperStream(context, in, ".jpg");
    }

    /** Записывает поток в каталог обоев с указанным расширением, возвращает file URI */
    private Uri saveWallpaperStream(Context context, InputStream in, String extension) {
        if (in == null) {
            return null;
        }
        File base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES);
        if (base == null) {
            base = context.getFilesDir();
        }
        File dir = new File(base, "wallpapers");
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }
        File target = new File(dir, "wall_" + System.currentTimeMillis() + extension);
        try (InputStream input = in;
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = input.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
        } catch (IOException e) {
            // При ошибке записи удаляем недописанный файл
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            return null;
        }
        return Uri.fromFile(target);
    }

    /**
     * Возвращает интервал автосмены обоев
     *
     * Поддерживает миграцию со старой версии (минуты -> секунды).
     *
     * @return интервал в секундах (0 = выкл.)
     */
    public int getWallpaperRotateSeconds() {
        int seconds = prefs.getInt(KEY_WALLPAPER_ROTATE_SECONDS, -1);
        if (seconds < 0) {
            seconds = prefs.getInt(KEY_WALLPAPER_ROTATE_MINUTES, 0) * 60;
            prefs.edit().putInt(KEY_WALLPAPER_ROTATE_SECONDS, seconds).apply();
        }
        return seconds;
    }

    /**
     * Задаёт интервал автосмены обоев
     *
     * @param seconds секунды (0 = выкл.)
     */
    public void setWallpaperRotateSeconds(int seconds) {
        prefs.edit().putInt(KEY_WALLPAPER_ROTATE_SECONDS, Math.max(0, seconds)).apply();
    }

    /** Возвращает множество использованных адресов обоев Bing */
    public java.util.Set<String> getUsedBingWallpapers() {
        return new java.util.HashSet<>(
                prefs.getStringSet(KEY_BING_USED_URLS, new java.util.HashSet<>()));
    }

    /** Помечает обои Bing как использованные для ротации без повторов */
    public void markBingWallpaperUsed(String url) {
        java.util.Set<String> used = getUsedBingWallpapers();
        used.add(url);
        prefs.edit().putStringSet(KEY_BING_USED_URLS, used).apply();
    }

    /** Очищает историю обоев Bing после полного круга */
    public void clearUsedBingWallpapers() {
        prefs.edit().remove(KEY_BING_USED_URLS).apply();
    }

    /**
     * Возвращает asset URI встроенных обоев
     *
     * @param index индекс встроенных обоев
     * @return строка URI для загрузчика изображений
     */
    public static String getBuiltInWallpaperUri(int index) {
        if (index < 0 || index >= BUILT_IN_WALLPAPERS.length) {
            index = 0;
        }
        return ASSET_URI_PREFIX + BUILT_IN_WALLPAPERS[index];
    }

    /**
     * Уведомляет рабочий стол о смене обоев
     *
     * Вызывается из настроек после изменения; стол обновляется по broadcast
     *
     * @param context контекст
     */
    public static void notifyWallpaperChanged(Context context) {
        Intent intent = new Intent(ACTION_WALLPAPER_CHANGED);
        intent.setPackage(context.getPackageName());
        context.sendBroadcast(intent);
    }

    /**
     * Получает URI текущих обоев из SharedPreferences
     *
     * и преобразует его в объект Uri
     * (или null, если не задан)
     *
     * @return URI обоев или null
     */
    public Uri getWallpaperUri() {
        // Читаем строку URI
        String uriString = prefs.getString(KEY_WALLPAPER_URI, null);
        // Если не пуста — преобразуем в Uri
        return uriString != null ? Uri.parse(uriString) : null;
    }

    /**
     * Загружает Bitmap текущих обоев:
     *
     * получает URI обоев,
     * открывает входной поток изображения
     * и декодирует Bitmap
     *
     * @return Bitmap обоев или null при ошибке
     */
    public Bitmap getWallpaperBitmap() {
        // Получаем URI обоев
        Uri uri = getWallpaperUri();
        // Если URI пуст — возвращаем null
        if (uri == null) {
            return null;
        }

        try {
            // Открываем поток через ContentResolver
            InputStream inputStream = context.getContentResolver().openInputStream(uri);
            // Декодируем Bitmap и возвращаем
            return BitmapFactory.decodeStream(inputStream);
        } catch (FileNotFoundException e) {
            // Файл не найден — возвращаем null
            return null;
        }
    }

    /**
     * Устанавливает режим темы и применяет немедленно:
     *
     * сохраняет настройку и вызывает AppCompatDelegate.setDefaultNightMode,
     * чтобы Activity переключилась на values / values-night после recreate.
     *
     * @param mode режим темы (0=светлая, 1=тёмная, 2=авто)
     */
    public void setThemeMode(int mode) {
        if (mode < ThemeMode.LIGHT || mode > ThemeMode.AUTO) {
            mode = ThemeMode.AUTO;
        }
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply();
        AppCompatDelegate.setDefaultNightMode(toNightMode(mode));
    }

    /**
     * Сохраняет режим темы без немедленного применения
     *
     * (для пакетного сохранения перед общим apply; обычно используют {@link #setThemeMode(int)})
     */
    public void persistThemeMode(int mode) {
        if (mode < ThemeMode.LIGHT || mode > ThemeMode.AUTO) {
            mode = ThemeMode.AUTO;
        }
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply();
    }

    /**
     * Возвращает режим темы из SharedPreferences
     *
     * (по умолчанию следует за системой)
     * (см. {@link ThemeMode})
     *
     * @return константа режима темы {@link ThemeMode}
     */
    public int getThemeMode() {
        return prefs.getInt(KEY_THEME_MODE, ThemeMode.AUTO);
    }

    /**
     * Применяет сохранённый дневной/ночной режим
     *
     * Вызывается в начале Application.onCreate или первой Activity.onCreate,
     * чтобы каталоги notnight/night были выбраны до загрузки ресурсов.
     * Идемпотентно: setDefaultNightMode вызывает recreate только при смене значения.
     *
     * @param context любой Context
     */
    public static void applyNightMode(Context context) {
        int mode = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_THEME_MODE, ThemeMode.AUTO);
        AppCompatDelegate.setDefaultNightMode(toNightMode(mode));
    }

    /**
     * Отправляет broadcast о смене темы
     *
     * После изменения режима в настройках Activity.onResume пересоздаётся по этому событию.
     */
    public static void notifyThemeChanged(Context context) {
        Intent intent = new Intent(ACTION_THEME_CHANGED);
        intent.setPackage(context.getPackageName());
        context.sendBroadcast(intent);
    }

    /** Преобразует константу ThemeMode в NightMode для AppCompatDelegate */
    private static int toNightMode(int mode) {
        switch (mode) {
            case ThemeMode.LIGHT:
                return AppCompatDelegate.MODE_NIGHT_NO;
            case ThemeMode.DARK:
                return AppCompatDelegate.MODE_NIGHT_YES;
            case ThemeMode.AUTO:
            default:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }

    /**
     * Задаёт акцентный цвет темы
     *
     * Сохраняет в SharedPreferences для элементов интерфейса (строка состояния, кнопки и др.)
     * (в формате ARGB)
     *
     * @param color цвет ARGB
     */
    public void setAccentColor(int color) {
        // Сохраняем акцентный цвет
        prefs.edit().putInt(KEY_ACCENT_COLOR, color).apply();
    }

    /**
     * Возвращает акцентный цвет темы из SharedPreferences
     *
     * (по умолчанию синий #2196F3)
     * (в формате ARGB)
     *
     * @return текущий акцентный цвет (ARGB)
     */
    public int getAccentColor() {
        // Читаем акцентный цвет (по умолчанию синий)
        return prefs.getInt(KEY_ACCENT_COLOR, 0xFF2196F3);
    }

    /**
     * Задаёт стиль иконок приложений
     *
     * Варианты: скруглённые, квадратные, адаптивные
     * (0=скруглённые, 1=квадратные, 2=адаптивные)
     *
     * @param style стиль иконок (0=скруглённые, 1=квадратные, 2=адаптивные)
     */
    public void setIconStyle(int style) {
        // Сохраняем стиль иконок
        prefs.edit().putInt(KEY_ICON_STYLE, style).apply();
    }

    /**
     * Возвращает стиль иконок из SharedPreferences
     *
     * (по умолчанию скруглённые)
     * (0=скруглённые, 1=квадратные, 2=адаптивные)
     *
     * @return текущий стиль иконок
     */
    public int getIconStyle() {
        // Читаем стиль иконок (по умолчанию скруглённые)
        return prefs.getInt(KEY_ICON_STYLE, IconStyle.ROUND);
    }

    /**
     * Возвращает список 6 предустановленных тем:
     *
     * каждая тема содержит название, основной цвет и цвет фона
     * (классический синий, зелёный, красный, фиолетовый, оранжевый, бирюзовый)
     *
     * Предустановленные темы:
     * 1. Синий — #2196F3
     * 2. Зелёный — #4CAF50
     * 3. Красный — #F44336
     * 4. Фиолетовый — #9C27B0
     * 5. Оранжевый — #FF9800
     * 6. Бирюзовый — #00BCD4
     *
     * @return список предустановленных тем
     */
    public List<ThemePreset> getPresetThemes() {
        // Создаём список предустановленных тем
        List<ThemePreset> presets = new ArrayList<>();

        presets.add(new ThemePreset("Синий", 0xFF2196F3, 0xFFE3F2FD));
        presets.add(new ThemePreset("Зелёный", 0xFF4CAF50, 0xFFE8F5E9));
        presets.add(new ThemePreset("Красный", 0xFFF44336, 0xFFFFEBEE));
        presets.add(new ThemePreset("Фиолетовый", 0xFF9C27B0, 0xFFF3E5F5));
        presets.add(new ThemePreset("Оранжевый", 0xFFFF9800, 0xFFFFF3E0));
        presets.add(new ThemePreset("Бирюзовый", 0xFF00BCD4, 0xFFE0F7FA));

        // Возвращаем список
        return presets;
    }

    /**
     * Применяет предустановленную тему
     *
     * Устанавливает цвета выбранной предустановленной темы
     *
     * @param preset предустановленная тема
     */
    public void applyPreset(ThemePreset preset) {
        // Применяем основной цвет темы
        setAccentColor(preset.primaryColor);
    }

    /**
     * Модель данных предустановленной темы
     *
     * Хранит название, основной цвет и цвет фона
     * (используется для настроек оформления)
     */
    public static class ThemePreset {
        /** Название темы */
        public String name;

        /** Основной цвет (строка состояния, кнопки и др.) */
        public int primaryColor;

        /** Цвет фона (подложки и карточки) */
        public int backgroundColor;

        /**
         * Конструктор:
         *
         * Создаёт экземпляр предустановленной темы
         *
         * @param name            название темы
         * @param primaryColor    основной цвет (ARGB)
         * @param backgroundColor цвет фона (ARGB)
         */
        public ThemePreset(String name, int primaryColor, int backgroundColor) {
            this.name = name;
            this.primaryColor = primaryColor;
            this.backgroundColor = backgroundColor;
        }
    }

    /**
     * Константы режимов темы
     *
     * Доступны три режима:
     */
    public static class ThemeMode {
        /** Светлая тема */
        public static final int LIGHT = 0;

        /** Тёмная тема */
        public static final int DARK = 1;

        /** Авторежим — переключение по системе */
        public static final int AUTO = 2;
    }

    /**
     * Константы стиля иконок
     *
     * Доступны три стиля:
     */
    public static class IconStyle {
        /** Скруглённые иконки */
        public static final int ROUND = 0;

        /** Квадратные иконки */
        public static final int SQUARE = 1;

        /** Адаптивные иконки — подбираются системой */
        public static final int ADAPTIVE = 2;
    }

    // ==================== Стильные тёмные цветовые решения ====================

    public static final class DarkStylePreset {
        public final String id;
        public final String name;
        public final String subtitle;
        public final int accentColor;
        public final int surfaceStart;
        public final int surfaceCenter;
        public final int surfaceEnd;
        public final int floatingBg;
        public final int strokeColor;
        public final int tileBg;

        DarkStylePreset(String id, String name, String subtitle,
                        int accentColor, int surfaceStart, int surfaceCenter, int surfaceEnd,
                        int floatingBg, int strokeColor, int tileBg) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.accentColor = accentColor;
            this.surfaceStart = surfaceStart;
            this.surfaceCenter = surfaceCenter;
            this.surfaceEnd = surfaceEnd;
            this.floatingBg = floatingBg;
            this.strokeColor = strokeColor;
            this.tileBg = tileBg;
        }
    }

    private static final List<DarkStylePreset> DARK_STYLE_PRESETS;

    static {
        List<DarkStylePreset> styles = new ArrayList<>();
        styles.add(new DarkStylePreset(
                "cyber_cyan", "Кибер-циан", "Индиго + неоновый циан",
                0xFF00D4FF, 0xFF1A1A2E, 0xFF0D0D1F, 0xFF1A1A2E,
                0xE60E131B, 0x3300D4FF, 0x1A00D4FF));
        styles.add(new DarkStylePreset(
                "obsidian_platinum", "Обсидиан и платина", "Графит + холодная сталь",
                0xFFDCE6F2, 0xFF181A20, 0xFF0B0C10, 0xFF181A20,
                0xEB0E1015, 0x3DFFFFFF, 0x1ADCE6F2));
        styles.add(new DarkStylePreset(
                "emerald_night", "Изумрудная ночь", "Ночной нефрит + изумруд",
                0xFF14E89E, 0xFF0F241D, 0xFF07120E, 0xFF0F241D,
                0xE8091712, 0x3814E89E, 0x1A14E89E));
        styles.add(new DarkStylePreset(
                "amber_titanium", "Янтарный титан", "Тёмный титан + тёплый янтарь",
                0xFFFFB020, 0xFF241B13, 0xFF120D08, 0xFF241B13,
                0xE816110B, 0x3DFFAA20, 0x1AFFB020));
        styles.add(new DarkStylePreset(
                "amethyst_velvet", "Аметист и индиго", "Глубокий бархат + аметист",
                0xFFBA7BFF, 0xFF1E152E, 0xFF0F091A, 0xFF1E152E,
                0xE8130D20, 0x3DBA7BFF, 0x1ABA7BFF));
        styles.add(new DarkStylePreset(
                "carbon_ruby", "Карбоновый рубин", "Матовый уголь + рубин",
                0xFFFF4D6D, 0xFF261318, 0xFF12080B, 0xFF261318,
                0xE8170B0E, 0x3DFF4D6D, 0x1AFF4D6D));
        styles.add(new DarkStylePreset(
                "cobalt_ice", "Кобальт и лёд", "Ночной кобальт + ледяной синий",
                0xFF4D9EFF, 0xFF111E36, 0xFF080F1D, 0xFF111E36,
                0xE80A1324, 0x3D4D9EFF, 0x1A4D9EFF));
        styles.add(new DarkStylePreset(
                "moss_stealth", "Тёмный стелс", "Тактический хаки + лайм",
                0xFFA6E22E, 0xFF171E14, 0xFF0B0F09, 0xFF171E14,
                0xE80E140C, 0x38A6E22E, 0x1AA6E22E));
        DARK_STYLE_PRESETS = Collections.unmodifiableList(styles);
    }

    public static List<DarkStylePreset> getDarkStylePresets() {
        return DARK_STYLE_PRESETS;
    }

    public static DarkStylePreset findDarkStyle(String id) {
        if (id != null) {
            for (DarkStylePreset p : DARK_STYLE_PRESETS) {
                if (p.id.equals(id)) {
                    return p;
                }
            }
        }
        return DARK_STYLE_PRESETS.get(0);
    }

    public static String getDarkStyleId(Context ctx) {
        if (ctx == null) return DEFAULT_DARK_STYLE_ID;
        String id = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_DARK_STYLE_ID, DEFAULT_DARK_STYLE_ID);
        return findDarkStyle(id).id;
    }

    public static void setDarkStyleId(Context ctx, String id) {
        if (ctx == null) return;
        DarkStylePreset preset = findDarkStyle(id);
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DARK_STYLE_ID, preset.id)
                .putInt(KEY_ACCENT_COLOR, preset.accentColor)
                .apply();
    }

    public static DarkStylePreset getActiveDarkStyle(Context ctx) {
        return findDarkStyle(getDarkStyleId(ctx));
    }

    public static boolean isNightModeActive(Context ctx) {
        if (ctx == null) return true;
        return (ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int getEffectiveAccentColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).accentColor;
        }
        return ContextCompat.getColor(ctx, R.color.dark_tech_accent);
    }

    public static int getEffectiveCardAccentColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).accentColor;
        }
        return ContextCompat.getColor(ctx, R.color.card_accent);
    }

    public static int getEffectiveStrokeColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).strokeColor;
        }
        return ContextCompat.getColor(ctx, R.color.card_frame_stroke);
    }

    public static int getEffectiveFloatingBgColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).floatingBg;
        }
        return ContextCompat.getColor(ctx, R.color.pip_card_bg_night);
    }

    public static int getEffectiveTileBgColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).tileBg;
        }
        return ContextCompat.getColor(ctx, R.color.card_button_normal);
    }

    public static int[] getSurfaceGradientColors(Context ctx, int surfaceType) {
        if (isNightModeActive(ctx)) {
            DarkStylePreset p = getActiveDarkStyle(ctx);
            return new int[]{p.surfaceStart, p.surfaceCenter, p.surfaceEnd};
        }
        switch (surfaceType) {
            case SURFACE_STATUSBAR:
                return new int[]{
                        ContextCompat.getColor(ctx, R.color.statusbar_gradient_start_night),
                        ContextCompat.getColor(ctx, R.color.statusbar_gradient_center_night),
                        ContextCompat.getColor(ctx, R.color.statusbar_gradient_end_night)
                };
            case SURFACE_TASKBAR:
                return new int[]{
                        ContextCompat.getColor(ctx, R.color.taskbar_gradient_start_night),
                        ContextCompat.getColor(ctx, R.color.taskbar_gradient_center_night),
                        ContextCompat.getColor(ctx, R.color.taskbar_gradient_end_night)
                };
            case SURFACE_CARD:
            default:
                return new int[]{
                        ContextCompat.getColor(ctx, R.color.card_gradient_start_night),
                        ContextCompat.getColor(ctx, R.color.card_gradient_center_night),
                        ContextCompat.getColor(ctx, R.color.card_gradient_end_night)
                };
        }
    }
}
