package cn.youth996.ui.service;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import cn.youth996.ui.R;

/**
 * Служба плавающей карты
 * 
 * Описание:
 * 1. Плавающее окно через AccessibilityService
 * 2. Обновление изображения карты в реальном времени
 * 3. Управление показом, скрытием и позицией окна
 * 
 * Особенности:
 * - Реализация через AccessibilityService
 * - Поддержка перетаскивания
 * - Адаптация под версии Android
 * - Экономичный кэш Bitmap
 * 
 * Использование:
 * 1. Включите Accessibility и разрешение поверх других окон в системных настройках
 * 2. Отправьте Intent-команду для управления окном
 * 
 * Формат Intent:
 * - Показать: intent.putExtra("command", "show")
 * - Скрыть: intent.putExtra("command", "hide")
 * - Переключить: intent.putExtra("command", "toggle")
 * - Обновить: intent.putExtra("command", "update_map")
 * 
 * @author Andriuscha & AI
 */
public class FloatingMapService extends AccessibilityService {

    private static final String TAG = "FloatingMapService";
    
    /** Экземпляр службы */
    private static FloatingMapService instance;
    
    /** Выполняется ли служба */
    private static boolean isRunning = false;

    // ==================== Управление окном ====================
    /** Оконный менеджер */
    private WindowManager windowManager;
    
    /** Контейнер плавающего окна */
    private FrameLayout floatingContainer;
    
    /** View отображения карты */
    private ImageView mapImageView;
    
    /** Текстовое View статуса */
    private TextView statusTextView;
    
    /** Параметры макета плавающего окна */
    private WindowManager.LayoutParams layoutParams;
    
    /** Добавлено ли плавающее окно */
    private boolean isFloatingWindowAdded = false;

    // ==================== Управление состоянием ====================
    /** Handler главного потока */
    private Handler mainHandler;
    
    /** Ширина плавающего окна */
    private int windowWidth = 800;
    
    /** Высота плавающего окна */
    private int windowHeight = 600;
    
    /** Координата X плавающего окна */
    private int windowX = 100;
    
    /** Координата Y плавающего окна */
    private int windowY = 100;
    
    /** Начальная координата X касания */
    private float touchStartX;
    
    /** Начальная координата Y касания */
    private float touchStartY;
    
    /** Начальная координата X окна при касании */
    private int windowStartX;
    
    /** Начальная координата Y окна при касании */
    private int windowStartY;

    /**
     * Возвращает экземпляр службы
     *
     * @return FloatingMapService или null, если служба не запущена
     */
    public static FloatingMapService getInstance() {
        return instance;
    }

    /**
     * Проверяет, запущена ли служба
     *
     * @return true если служба работает, иначе false
     */
    public static boolean isServiceRunning() {
        return isRunning;
    }

    // ==================== Жизненный цикл службы ====================

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        isRunning = true;
        
        mainHandler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
        Log.i(TAG, "[Плавающая карта] Служба создана - FloatingMapService");
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
    }

    @Override
    public void onDestroy() {
        Log.w(TAG, "[Плавающая карта] Служба уничтожается");
        if (mainHandler != null) {
            mainHandler.removeCallbacksAndMessages(null);
        }
        // Удаляем плавающее окно
        removeFloatingWindow();
        
        if (instance == this) {
            instance = null;
            isRunning = false;
        }
        super.onDestroy();
        
        Log.w(TAG, "[Плавающая карта] Служба уничтожена, экземпляр очищен");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        Log.w(TAG, "[Плавающая карта] Служба отвязана (onUnbind)");
        if (mainHandler != null) {
            mainHandler.removeCallbacksAndMessages(null);
            if (Looper.myLooper() == Looper.getMainLooper()) {
                removeFloatingWindow();
            } else {
                mainHandler.post(this::removeFloatingWindow);
            }
        } else {
            removeFloatingWindow();
        }
        if (instance == this) {
            instance = null;
            isRunning = false;
        }
        return super.onUnbind(intent);
    }

    /**
     * Чисто отвязывает FloatingMapService в AccessibilityManagerService перед уходом ГУ в сон.
     */
    public static boolean disableSelfForSleep() {
        final FloatingMapService service = instance;
        if (service == null) {
            return false;
        }
        try {
            if (service.mainHandler != null) {
                service.mainHandler.removeCallbacksAndMessages(null);
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    service.removeFloatingWindow();
                } else {
                    service.mainHandler.post(service::removeFloatingWindow);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            service.disableSelf();
            Log.i(TAG, "[Плавающая карта] Вызван disableSelf() перед сном");
        } catch (Throwable t) {
            Log.w(TAG, "[Плавающая карта] Ошибка disableSelf() перед сном: " + t.getMessage());
        }
        if (instance == service) {
            instance = null;
            isRunning = false;
        }
        return true;
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        isRunning = true;
        Log.i(TAG, "[Плавающая карта] Служба подключена");

        // Настройка параметров AccessibilityService
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED |
                            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
            info.flags = AccessibilityServiceInfo.DEFAULT;
            info.notificationTimeout = 100;
            
            setServiceInfo(info);
            Log.i(TAG, "[Плавающая карта] Служба настроена");
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        
        int eventType = event.getEventType();
        
        // Прослушивание событий смены окна
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            String packageName = event.getPackageName() != null ?
                                event.getPackageName().toString() : "null";
            Log.d(TAG, "[Смена окна] Пакет: " + packageName);
        }
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "[Плавающая карта] Служба прервана");
    }

    // ==================== Обработка Intent-команд ====================

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getExtras() != null) {
            String command = intent.getStringExtra("command");
            
            if (command != null) {
                Log.i(TAG, "[Команда службы] Получена команда: " + command);
                
                switch (command) {
                    case "show":
                        showFloatingWindow();
                        break;
                    case "hide":
                        hideFloatingWindow();
                        break;
                    case "toggle":
                        toggleFloatingWindow();
                        break;
                    case "update_map":
                        handleMapUpdate(intent);
                        break;
                    default:
                        Log.w(TAG, "[Команда службы] Неизвестная команда: " + command);
                        break;
                }
            }
        }
        
        return super.onStartCommand(intent, flags, startId);
    }

    // ==================== Основные функции окна ====================

    /**
     * Создаёт LayoutParams плавающего окна
     *
     * Выбирает тип окна под версию Android:
     */
    private WindowManager.LayoutParams createLayoutParams() {
        layoutParams = new WindowManager.LayoutParams();

        // Выбор типа окна по версии Android
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Android 8.0+ (API 26+)
            layoutParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            // Android 7.1 и ниже
            layoutParams.type = WindowManager.LayoutParams.TYPE_PHONE;
        }

        // Задание формата и флагов
        layoutParams.format = PixelFormat.TRANSLUCENT;
        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                           WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                           WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

        // Задаём позицию и размеры
        layoutParams.gravity = Gravity.TOP | Gravity.START;
        layoutParams.x = windowX;
        layoutParams.y = windowY;
        layoutParams.width = windowWidth;
        layoutParams.height = windowHeight;

        return layoutParams;
    }

    /**
     * Создаёт View плавающего окна
     */
    private void createFloatingWindowView() {
        // Создаём контейнер
        floatingContainer = new FrameLayout(this);
        floatingContainer.setBackgroundColor(Color.argb(200, 30, 30, 30));
        
        // Создаём View карты
        mapImageView = new ImageView(this);
        mapImageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mapImageView.setBackgroundColor(Color.rgb(40, 40, 40));
        
        FrameLayout.LayoutParams mapParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        );
        floatingContainer.addView(mapImageView, mapParams);
        
        // Создаём текст статуса
        statusTextView = new TextView(this);
        statusTextView.setText("Плавающая карта");
        statusTextView.setTextColor(Color.WHITE);
        statusTextView.setTextSize(14);
        statusTextView.setPadding(20, 20, 20, 20);
        
        FrameLayout.LayoutParams textParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        );
        textParams.gravity = Gravity.TOP | Gravity.START;
        floatingContainer.addView(statusTextView, textParams);
        
        // Настраиваем перетаскивание
        setupTouchListener();
        
        Log.i(TAG, "[Плавающее окно] Представление создано");
    }

    /**
     * Настройка обработчика касаний для перетаскивания
     */
    private void setupTouchListener() {
        floatingContainer.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    // Запоминаем начальные координаты касания
                    touchStartX = event.getRawX();
                    touchStartY = event.getRawY();
                    windowStartX = layoutParams.x;
                    windowStartY = layoutParams.y;
                    Log.d(TAG, "[Касание] Нажатие: rawX=" + touchStartX + ", rawY=" + touchStartY);
                    return true;
                    
                case MotionEvent.ACTION_MOVE:
                    // Вычисляем смещение и обновляем позицию
                    int newX = windowStartX + (int) (event.getRawX() - touchStartX);
                    int newY = windowStartY + (int) (event.getRawY() - touchStartY);
                    layoutParams.x = newX;
                    layoutParams.y = newY;
                    windowManager.updateViewLayout(floatingContainer, layoutParams);
                    Log.v(TAG, "[Касание] Перемещение: x=" + newX + ", y=" + newY);
                    return true;
                    
                case MotionEvent.ACTION_UP:
                    // Сохраняем итоговую позицию
                    Log.d(TAG, "[Касание] Отпускание: позиция x=" + layoutParams.x + ", y=" + layoutParams.y);
                    return true;
            }
            return false;
        });
    }

    /**
     * Добавление плавающего окна в WindowManager
     */
    public void addFloatingWindow() {
        if (isFloatingWindowAdded) {
            Log.w(TAG, "[Плавающее окно] Окно уже существует");
            return;
        }
        
        try {
            // Создаём View
            createFloatingWindowView();
            
            // Создаём параметры макета
            WindowManager.LayoutParams params = createLayoutParams();
            
            // Добавляем в окно
            windowManager.addView(floatingContainer, params);
            isFloatingWindowAdded = true;
            
            Log.i(TAG, "[Плавающее окно] Добавлено: позиция(" + windowX + ", " + windowY + 
                  "), размер(" + windowWidth + "x" + windowHeight + ")");
            
        } catch (Exception e) {
            Log.e(TAG, "[Плавающее окно] Ошибка добавления: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Удалить плавающее окно
     */
    public void removeFloatingWindow() {
        if (isFloatingWindowAdded && floatingContainer != null) {
            try {
                windowManager.removeView(floatingContainer);
                isFloatingWindowAdded = false;
                floatingContainer = null;
                mapImageView = null;
                statusTextView = null;
                Log.i(TAG, "[Плавающее окно] Удалено");
            } catch (Exception e) {
                Log.e(TAG, "[Плавающее окно] Ошибка удаления: " + e.getMessage());
                e.printStackTrace();
            }
        }
    }

    /**
     * Показать плавающее окно
     */
    public void showFloatingWindow() {
        if (!isFloatingWindowAdded) {
            addFloatingWindow();
        } else {
            Log.w(TAG, "[Плавающее окно] Окно уже отображается");
        }
    }

    /**
     * Скрыть плавающее окно
     */
    public void hideFloatingWindow() {
        removeFloatingWindow();
    }

    /**
     * Переключение видимости плавающего окна
     */
    public void toggleFloatingWindow() {
        if (isFloatingWindowAdded) {
            hideFloatingWindow();
        } else {
            showFloatingWindow();
        }
    }

    /**
     * Обработка обновления карты
     */
    private void handleMapUpdate(Intent intent) {
        // Извлекаем данные карты из Intent
        // Точка расширения для приёма актуальных данных карты
        Log.i(TAG, "[Обновление карты] Получен запрос");
    }

    /**
     * Обновление изображения карты
     *
     * @param bitmap Bitmap карты
     */
    public void updateMapImage(Bitmap bitmap) {
        mainHandler.post(() -> {
            if (mapImageView != null && bitmap != null) {
                mapImageView.setImageBitmap(bitmap);
                if (statusTextView != null) {
                    statusTextView.setText("Плавающая карта — обновлено");
                }
                Log.i(TAG, "[Обновление карты] Изображение карты обновлено");
            }
        });
    }

    /**
     * Установка текста статуса
     *
     * @param text текст статуса
     */
    public void setStatusText(String text) {
        mainHandler.post(() -> {
            if (statusTextView != null) {
                statusTextView.setText(text);
            }
        });
    }

    /**
     * Обновить позицию плавающего окна
     *
     * @param x координата X
     * @param y координата Y
     */
    public void updatePosition(int x, int y) {
        windowX = x;
        windowY = y;
        if (isFloatingWindowAdded && layoutParams != null) {
            layoutParams.x = x;
            layoutParams.y = y;
            windowManager.updateViewLayout(floatingContainer, layoutParams);
            Log.i(TAG, "[Обновление позиции] Новая позиция: (" + x + ", " + y + ")");
        }
    }

    /**
     * Обновить размер плавающего окна
     *
     * @param width ширина
     * @param height высота
     */
    public void updateSize(int width, int height) {
        windowWidth = width;
        windowHeight = height;
        if (isFloatingWindowAdded && layoutParams != null) {
            layoutParams.width = width;
            layoutParams.height = height;
            windowManager.updateViewLayout(floatingContainer, layoutParams);
            Log.i(TAG, "[Обновление размера] Новый размер: " + width + "x" + height);
        }
    }

    /**
     * Проверка, отображается ли плавающее окно
     */
    public boolean isShowing() {
        return isFloatingWindowAdded;
    }
}
