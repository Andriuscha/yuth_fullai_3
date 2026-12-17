package cn.youth996.ui.core;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.List;

/**
 * Вспомогательный класс управления окнами
 *
 * Описание:
 * 1. Список недавно запущенных приложений
 * 2. Кэширование миниатюр иконок приложений
 * 3. Переключение окон и управление задачами
 * 4. Оптимизированный по памяти кэш изображений
 *
 * Особенности:
 * - Эффективный кэш на базе LruCache
 * - Адаптация под разные API Android
 * - Быстрое получение и преобразование иконок
 *
 * Стратегия кэширования:
 * - Ключ кэша — имя пакета приложения
 * - Размер кэша — 1/8 максимальной доступной памяти
 * - Поддержка ручной очистки кэша
 *
 * @author Andriuscha & AI
 */
public class WindowManagerHelper {

    // ==================== Системные службы ====================
    /** Контекст приложения для доступа к системным службам и ресурсам */
    private Context context;

    /** Кэш миниатюр приложений (LruCache) */
    private LruCache<String, Bitmap> thumbnailCache;

    /** ActivityManager для получения списка запущенных приложений */
    private ActivityManager activityManager;

    /** PackageManager для получения сведений об apps и их иконок */
    private PackageManager packageManager;

    /**
     * Конструктор:
     *
     * инициализирует вспомогательный класс управления окнами,
     * получает системные службы и
     * создаёт кэш миниатюр
     *
     * @param context контекст
     */
    public WindowManagerHelper(Context context) {
        this.context = context;

        // Получаем ActivityManager
        this.activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        // Получаем PackageManager
        this.packageManager = context.getPackageManager();

        // Вычисляем максимальную доступную память (в КБ)
        int maxMemory = (int) (Runtime.getRuntime().maxMemory() / 1024);
        // Задаём размер кэша как 1/8 максимальной памяти
        int cacheSize = maxMemory / 8;

        // Создаём экземпляр LruCache
        thumbnailCache = new LruCache<String, Bitmap>(cacheSize) {
            /**
             * Возвращает размер одного элемента кэша
             *
             * @param key ключ кэша
             * @param bitmap изображение
             * @return занимаемая память в КБ
             */
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                // Размер в байтах делим на 1024 для получения КБ
                return bitmap.getByteCount() / 1024;
            }
        };
    }

    /**
     * Возвращает список недавно запущенных приложений
     *
     * Запрашивает недавние задачи системы
     * с учётом версии Android
     * и возвращает список с packageName и Launch Intent.
     *
     * Android 5.0+:
     * - getAppTasks()
     * - RecentTaskInfo из AppTask
     *
     * До Android 5.0:
     * - getRecentTasks()
     *
     * @return список запущенных приложений
     */
    public List<RunningAppInfo> getRunningApps() {
        // Создаём итоговый список
        List<RunningAppInfo> runningApps = new ArrayList<>();

        // Проверяем версию Android
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            // Android 5.0 и выше
            // Получаем список задач приложения
            List<ActivityManager.AppTask> appTasks = activityManager.getAppTasks();

            // Перебираем каждую задачу
            for (ActivityManager.AppTask task : appTasks) {
                // Получаем сведения о задаче
                ActivityManager.RecentTaskInfo taskInfo = task.getTaskInfo();

                // Проверяем корректность данных задачи
                if (taskInfo != null && taskInfo.baseIntent != null) {
                    // Создаём объект AppInfo
                    RunningAppInfo info = new RunningAppInfo();

                    // Получаем packageName
                    if (taskInfo.baseIntent.getComponent() != null) {
                        info.packageName = taskInfo.baseIntent.getComponent().getPackageName();
                    } else {
                        info.packageName = "";
                    }

                    // Задаём Intent запуска
                    info.intent = taskInfo.baseIntent;

                    // Добавляем в список
                    runningApps.add(info);
                }
            }
        } else {
            // До Android 5.0
            // Получаем последние 20 задач
            List<ActivityManager.RecentTaskInfo> recentTasks = activityManager.getRecentTasks(20,
                ActivityManager.RECENT_IGNORE_UNAVAILABLE);

            // Перебираем список задач
            for (ActivityManager.RecentTaskInfo taskInfo : recentTasks) {
                // Проверяем корректность данных задачи
                if (taskInfo.baseIntent != null && taskInfo.baseIntent.getComponent() != null) {
                    // Создаём объект AppInfo
                    RunningAppInfo info = new RunningAppInfo();
                    // Получаем packageName
                    info.packageName = taskInfo.baseIntent.getComponent().getPackageName();
                    // Задаём Intent запуска
                    info.intent = taskInfo.baseIntent;
                    // Добавляем в список
                    runningApps.add(info);
                }
            }
        }

        // Возвращаем список приложений
        return runningApps;
    }

    /**
     * Возвращает миниатюру (иконку) приложения
     *
     * Сначала проверяет кэш;
     * если есть — сразу возвращает,
     * иначе берёт иконку из PackageManager, переводит в Bitmap
     * и сохраняет в кэш
     *
     * Стратегия кэширования:
     * - Ключ: packageName + "_thumbnail"
     * - Автоматическое управление памятью через LruCache
     *
     * @param packageName имя пакета приложения
     * @return Bitmap миниатюры приложения
     */
    public Bitmap getAppThumbnail(String packageName) {
        // Формируем ключ кэша
        String key = packageName + "_thumbnail";

        // Пробуем получить из кэша
        Bitmap cached = thumbnailCache.get(key);
        if (cached != null) {
            // Попадание в кэш — возвращаем сразу
            return cached;
        }

        try {
            // Получаем иконку приложения
            Drawable icon = packageManager.getApplicationIcon(packageName);
            // Конвертируем Drawable в Bitmap
            Bitmap bitmap = drawableToBitmap(icon);
            // Сохраняем в кэш
            thumbnailCache.put(key, bitmap);
            // Возвращаем Bitmap
            return bitmap;
        } catch (PackageManager.NameNotFoundException e) {
            // Приложение не найдено — возвращаем миниатюру по умолчанию
            return createDefaultThumbnail();
        }
    }

    /**
     * Преобразует Drawable в Bitmap:
     *
     * выполняет конвертацию Drawable в Bitmap,
     * обрабатывает граничные случаи нулевых размеров
     * и рисует Drawable на Canvas
     *
     * @param drawable исходный Drawable
     * @return полученный Bitmap
     */
    private Bitmap drawableToBitmap(Drawable drawable) {
        // Проверка корректности размеров Drawable
        if (drawable.getIntrinsicWidth() <= 0 || drawable.getIntrinsicHeight() <= 0) {
            // Возвращаем прозрачный Bitmap 1x1
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        }

        // Создаём Bitmap по исходным размерам Drawable
        Bitmap bitmap = Bitmap.createBitmap(
            drawable.getIntrinsicWidth(),     // Ширина
            drawable.getIntrinsicHeight(),    // Высота
            Bitmap.Config.ARGB_8888           // Формат ARGB_8888 (32 бита)
        );

        // Создаём Canvas
        Canvas canvas = new Canvas(bitmap);
        // Задаём границы отрисовки Drawable
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        // Рисуем Drawable на Canvas
        drawable.draw(canvas);

        // Возвращаем готовый Bitmap
        return bitmap;
    }

    /**
     * Создаёт миниатюру по умолчанию:
     *
     * используется, если не удалось получить иконку;
     * рисует серый квадрат с текстом «APP»
     * в качестве заглушки
     *
     * @return миниатюра по умолчанию
     */
    private Bitmap createDefaultThumbnail() {
        // Создаём серый Bitmap 72x72
        Bitmap bitmap = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
        // Создаём Canvas
        Canvas canvas = new Canvas(bitmap);

        // Заливаем серым фоном
        canvas.drawColor(Color.GRAY);

        // Создаём Paint для текста
        Paint paint = new Paint();
        // Белый цвет текста
        paint.setColor(Color.WHITE);
        // Размер текста 24
        paint.setTextSize(24);
        // Выравнивание текста по центру
        paint.setTextAlign(Paint.Align.CENTER);

        // Рисуем текст «APP» по центру
        canvas.drawText("APP", 36, 45, paint);

        // Возвращаем миниатюру по умолчанию
        return bitmap;
    }

    /**
     * Очистка кэша миниатюр:
     *
     * вызывает LruCache.evictAll(),
     * очищает все кэшированные изображения
     * и освобождает память
     */
    public void clearThumbnailCache() {
        // Очищаем весь кэш
        thumbnailCache.evictAll();
    }

    /**
     * Внутренняя модель информации о запущенном приложении
     *
     * Хранит данные недавнего приложения:
     * packageName, Launch Intent и миниатюру
     */
    public static class RunningAppInfo {
        /** Имя пакета приложения */
        public String packageName;

        /** Intent запуска */
        public Intent intent;

        /** Миниатюра приложения */
        public Bitmap thumbnail;
    }
}
