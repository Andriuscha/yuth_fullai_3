package cn.youth996.ui.core;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.util.SparseLongArray;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import com.bumptech.glide.Glide;

import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import cn.youth996.ui.R;
import cn.youth996.ui.carcontrol.AcCoreBridge;
import cn.youth996.ui.carcontrol.CarSdkHelper;
import cn.youth996.ui.manager.CardManager;
import cn.youth996.ui.manager.MusicPlayerManager;
import cn.youth996.ui.manager.NotificationMonitor;
import cn.youth996.ui.manager.ThemeManager;
import cn.youth996.ui.manager.WeatherManager;
import cn.youth996.ui.service.MediaNotificationListenerService;
import cn.youth996.ui.service.QuickControlOverlayManager;
import cn.youth996.ui.settings.SettingsDialogFragment;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;
import cn.youth996.ui.view.BatteryView;

/**
 * Главная Activity рабочего стола — основная точка входа OceanLauncher
 *
 * Описание:
 * 1. Управление сеткой ярлыков и карточками рабочего стола
 * 2. Строка состояния (время, дата, индикаторы авто)
 * 3. Нижняя панель (навигация, климат, настройки)
 * 4. Запуск приложений и управление окнами
 * 5. Обновление времени и погоды
 * 6. Управление климатом и системами автомобиля
 *
 * @author Andriuscha & AI
 */
public class MainActivity extends AppCompatActivity {
    
    private static final String TAG = "MainActivity";
    private static MainActivity instance;
    private final Set<Integer> fallbackSteeringDownKeys = new HashSet<>();
    private final SparseLongArray fallbackSteeringLastExecMs = new SparseLongArray();

    // ==================== Поля и компоненты интерфейса ====================
    private FrameLayout desktopContainer;
    private LinearLayout statusBar;
    private StatusBarViewController statusBarController;
    private LinearLayout taskbar;
    private TaskbarController taskbarController;
    private GridLayout iconGrid;
    private LinearLayout cardContainer;
    private HorizontalScrollView cardScrollView;
    private CardManager cardManager;
    private MusicPlayerManager musicPlayerManager;
    private LinearLayout desktopMainLayout;
    private LinearLayout centerArea;

    // Имена пакетов приложений, заменяющих карточки окнами PiP (для переключения при смене настроек)
    private String appliedMusicPipPackage;
    private String appliedMapPipPackage;
    private String appliedThirdPipPackage;

    // В режиме карточки музыки пользователь скрыл её вручную кнопкой на нижней панели
    private boolean musicCardHidden = false;

    // В режиме 3-й колонки с трансляцией пользователь скрыл карточку вручную
    private boolean castCardHidden = false;
    
    // Компоненты строки состояния
    private ImageView imgVoiceAssistant;
    private ImageView imgWifi;
    private ImageView imgBluetooth;
    private ImageView img4gSignal;
    private ImageView imgDrivingRecorder;
    private TextView textGearP;
    private TextView textGearR;
    private TextView textGearN;
    private TextView textGearD;
    private TextView textTimeOnly;
    // Левый блок времени
    private TextView textWidgetTime;
    private TextView textWidgetDate;

    // Правый блок погоды
    private View layoutWeatherWidget;
    private View layoutWeatherForecast3d;
    private final View[] fcDayCards = new View[3];
    private final TextView[] fcDateViews = new TextView[3];
    private final ImageView[] fcIconViews = new ImageView[3];
    private final TextView[] fcTempViews = new TextView[3];
    private final TextView[] fcCondViews = new TextView[3];
    private final TextView[] fcPrecipViews = new TextView[3];
    private ImageView imgWeatherIcon;
    private TextView textWeatherCity;
    private TextView textWeatherTemp;
    private TextView textWeatherDesc;
    private WeatherManager weatherManager;
    /** Срок актуальности кэша погоды: 30 минут */
    private static final long WEATHER_REFRESH_INTERVAL_MS = 30 * 60 * 1000L;
    private BatteryView batteryView;
    
    // Отслеживание плавающего окна навигатора (пакет выбирается в системных настройках)
    private static final String AMAP_STANDALONE_PACKAGE = "com.autonavi.map";
    private boolean isAutoNaviFloating = false;
    private Runnable navMonitorRunnable;

    // Кратковременная пауза опроса после отправки команды климата во избежание перезаписи старым состоянием
    private long acStateCooldownUntil = 0L;

    // Большая музыкальная карточка (стиль винилового проигрывателя)
    private ImageView imgMusicDisc;

    // ==================== Настройки компонентов стола (Основные) ====================
    /** Broadcast изменения основных настроек для мгновенного обновления рабочего стола */
    public static final String ACTION_DESKTOP_WIDGETS_CHANGED =
            "cn.youth996.ui.action.DESKTOP_WIDGETS_CHANGED";
    public static final String EXTRA_STEERING_ACTION = "extra_steering_action";
    public static final String EXTRA_OPEN_TASKBAR_CONFIG = "extra_open_taskbar_config";
    /** Имя файла настроек, общее с SettingsBasicFragment */
    private static final String BASIC_PREFS_NAME = DesktopWidgetPreferences.PREFS_NAME;
    private static final String KEY_TIME_WIDGET_MODE = DesktopWidgetPreferences.KEY_TIME_MODE;
    private static final String KEY_WEATHER_VISIBLE = DesktopWidgetPreferences.KEY_WEATHER_VISIBLE;

    /** Режим отображения часов: 0=скрыто, 1=динамически (затухают при бездействии), 2=постоянно */
    private int timeWidgetMode = 2;
    private boolean weatherWidgetVisible = true;
    private boolean isDraggingTimeWidget = false;
    private volatile boolean launcherVisible = false;
    private BroadcastReceiver desktopWidgetsReceiver;
    private BroadcastReceiver packageChangeReceiver;
    private final Handler widgetHandler = new Handler(Looper.getMainLooper());
    /** В динамическом режиме автоматически скрывает часы после бездействия (погода сохраняется) */
    private final Runnable timeWidgetAutoHideRunnable = new Runnable() {
        @Override
        public void run() {
            if (timeWidgetMode != 1 || isDraggingTimeWidget) {
                return;
            }
            if (weatherWidgetVisible) {
                if (textWidgetTime != null) {
                    textWidgetTime.setVisibility(View.INVISIBLE);
                }
                if (textWidgetDate != null) {
                    textWidgetDate.setVisibility(View.INVISIBLE);
                }
            } else {
                View timeWidget = findViewById(R.id.layout_time_widget);
                if (timeWidget != null) {
                    timeWidget.setVisibility(View.INVISIBLE);
                }
            }
        }
    };

    private ImageView imgAlbumCoverCenter;
    private ImageView imgDiscPointer;
    private ImageView imgMusicBlurBg;
    private ObjectAnimator discRotateAnimator;
    
    // Текущая передача (0=P, 1=R, 2=N, 3=D)
    private int currentGear = 0;
    
    // Иконки состояния в строке статуса
    private boolean isWifiOn = true;
    private boolean isBluetoothOn = true;
    private boolean is4gSignalOn = true;
    private boolean isDrivingRecorderOn = false;
    private boolean isDrivingRecorderKnown = false;
    /** Выполнялось ли прямое чтение SDK (BYD SDK логирует каждый запрос, поэтому читаем однократно при отсутствии push) */
    private boolean dvrDirectReadTried = false;
    
    // Обои
    private int currentWallpaperIndex = 0;
    private ImageView wallpaperImageView;
    /** Живые обои: слой GIF */
    private ImageView wallpaperGifView;
    /** Живые обои: слой видео */
    private VideoView wallpaperVideoView;
    private GestureDetector gestureDetector;
    private ThemeManager themeManager;
    private BroadcastReceiver wallpaperReceiver;

    // ==================== Данные и обработчики ====================
    private Handler handler;
    private Runnable timeUpdateRunnable;

    // Опрос передачи / запаса хода
    private static final long VEHICLE_POLL_INTERVAL_MS = 1000L;
    private boolean vehicleStatePolling = false;
    private Runnable vehicleStatePollRunnable;

    private final BydTelemetryManager.TelemetryListener telemetryListener = (snapshot, changedField) -> {
        if (cardManager != null) {
            cardManager.updateTelemetry(snapshot);
        }
        TechPanelWindowManager.get().updateTelemetry(snapshot);
        if (statusBarController != null) {
            statusBarController.updateTelemetry(snapshot);
        }
        if (taskbarController != null) {
            taskbarController.applyTelemetry(snapshot);
        }
        cn.youth996.ui.adb.AdbAuthorizationKeeper.onTelemetryUpdate(this, snapshot);
        if (weatherManager != null) {
            weatherManager.onTelemetryUpdated(snapshot, this::applyWeatherInfo);
        }
    };

    private final QuickControlOverlayManager.SeatStateListener seatStateListener =
            (driverStage, passengerStage) -> refreshSeatHeatingButtonIcon();

    // ==================== Управление приложениями ====================
    private Set<String> pinnedApps = new HashSet<>();
    private List<AppInfo> installedApps = new ArrayList<>();
    private List<AppInfo> desktopIcons = new ArrayList<>();

    // ==================== Константы компоновки ====================
    private static final int DESKTOP_COLUMNS = 8;
    private static final int DESKTOP_ROWS = 3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        instance = this;

        // Гарантируем, что ресурсы выбраны по values / values-night до загрузки разметки
        ThemeManager.applyNightMode(this);

        // Скрытие системной панели навигации и строки состояния
        hideSystemUI();
        
        setContentView(R.layout.activity_main);

        initViews();
        // Привязка менеджера множественных окон PiP к корневому контейнеру стола
        PipDisplayManager.get().attach(this, desktopContainer);
        TechPanelWindowManager.get().attach(this, desktopContainer, showing -> refreshTechPanelButtonIcon());
        // После перетаскивания/масштабирования PiP сохраняем текущие координаты и размер как базовые
        PipDisplayManager.get().setBoundsChangeListener(this::savePipBoundsAsDefault);
        // При холодном запуске через «Открыть в PiP» из списка приложений может прийти packageName
        String pipPackage = getIntent().getStringExtra(PipDisplayManager.EXTRA_PIP_PACKAGE);
        if (pipPackage != null) {
            getWindow().getDecorView().post(() -> openInPip(pipPackage));
        }
        String steeringAction = getIntent().getStringExtra(EXTRA_STEERING_ACTION);
        if (steeringAction != null) {
            getWindow().getDecorView().post(() -> handleSteeringShortcutAction(steeringAction, null));
        }
        if (getIntent().getBooleanExtra(EXTRA_OPEN_TASKBAR_CONFIG, false)) {
            getWindow().getDecorView().post(() ->
                    CardConfigDialogs.showTaskbarConfigDialog(this, null));
        }
        initCardManager();
        // Нижняя музыкальная карточка берёт управление воспроизведением (после создания CardManager)
        if (cardManager != null && musicPlayerManager != null) {
            cardManager.bindMusicCardControls(musicPlayerManager);
        }
        initDefaultPinnedApps();
        loadInstalledApps();
        setupTimeUpdater();
        initWeatherWidget();
        registerDesktopWidgetsReceiver();
        applyDesktopWidgetSettings();
        setupClickListeners();
        if (taskbarController != null) {
            taskbarController.applyAcState(null);
        }

        // Управление климатом: вызов BYD SDK через привилегированный процесс app_process
        AcCoreBridge.get().ensureStarted(this);
        BydTelemetryManager.get().addListener(telemetryListener);
        BydTelemetryManager.get().start(this);
        cn.youth996.ui.scenarios.ScenarioEngine.get().init(this);
        refreshAcStateFromCar();

        // Запуск проверки разрешения на наложение поверх окон
        checkOverlayPermission();
        checkLocationPermission();

        // Инициализация мониторинга навигации
//        initNavigationMonitor();
        // Проверка и запрос разрешений
//        checkAndRequestPermissions();

        // Динамический расчёт нижнего отступа безопасности, чтобы карточки не перекрывались нижней панелью
        adjustMainLayoutBottomSafeArea();
        // Минимальная высота центральной области (50% экрана) для достаточного размера карточек
        applyCenterAreaMinHeight();
        // Замена карточек музыки/карты окнами PiP согласно настройкам
        setupCardPipWindows();
    }

    /**
     * Применяет настройки PiP после первого прохода разметки и получения реальных координат карточек
     */
    private void setupCardPipWindows() {
        if (centerArea == null) {
            return;
        }
        centerArea.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (right - left > 0 && bottom - top > 0) {
                    v.removeOnLayoutChangeListener(this);
                    // Внутри layout-колбэка координаты ещё не финализированы, ждём следующий кадр
                    v.post(() -> {
                        applyCardPipWindows();
                        applyMusicCardCustomize();
                    });
                }
            }
        });
    }

    /**
     * Применяет режим PiP для карточек музыки и карты
     *
     * - PiP музыки: скрывает карточку плеера и открывает окно PiP на её месте
     * - PiP карты: открывает окно PiP навигатора в зоне карточки навигации
     */
    public void applyCardPipWindows() {
        View musicCard = findViewById(R.id.music_player_card);
        if (musicCard == null || centerArea == null
                || musicCard.getWidth() <= 0 || centerArea.getWidth() <= 0) {
            // Разметка ещё не готова — ждём следующий проход layout
            return;
        }
        PipDisplayManager pip = PipDisplayManager.get();
        boolean threeColumn = DesktopCardSettings.getLayoutMode(this)
                == DesktopCardSettings.LAYOUT_THREE_COLUMN;

        // Карточка музыки: скрывается в режиме PiP;
        // окно PiP показывается только если приложение уже открывалось (есть сессия), без автозапуска
        boolean musicPip = DesktopCardSettings.isMusicPipMode(this);
        String musicPackage = DesktopCardSettings.getMusicPackage(this);
        boolean musicReady = musicPip && !musicPackage.isEmpty()
                && !musicPackage.equals(getPackageName());
        musicCard.setVisibility(musicReady
                ? View.INVISIBLE
                : (musicCardHidden ? View.GONE : View.VISIBLE));
        if (musicReady) {
            if (appliedMusicPipPackage != null && !appliedMusicPipPackage.equals(musicPackage)
                    && pip.isShowing(appliedMusicPipPackage)) {
                pip.hide(appliedMusicPipPackage);
            }
            if (pip.isShowing(musicPackage)) {
                int[] rect = getMusicPipRect();
                pip.show(this, musicPackage, rect[0], rect[1], rect[2], rect[3]);
                appliedMusicPipPackage = musicPackage;
            }
        } else if (appliedMusicPipPackage != null) {
            pip.hide(appliedMusicPipPackage);
            appliedMusicPipPackage = null;
        }

        // Карточка карты: в 3-колонном режиме сужается влево под центральное окно
        // Синхронизируем позицию только при уже существующем окне PiP, не запускаем навигатор принудительно
        boolean mapPip = FloatingWindowManager.isMapPipMode(this);
        String mapPackage = getMapPackage();
        if (mapPip) {
            if (appliedMapPipPackage != null && !appliedMapPipPackage.equals(mapPackage)
                    && pip.isShowing(appliedMapPipPackage)) {
                pip.hide(appliedMapPipPackage);
            }
            if (pip.isShowing(mapPackage)) {
                int[] rect = getMapPipRect(threeColumn);
                pip.show(this, mapPackage, rect[0], rect[1], rect[2], rect[3]);
                appliedMapPipPackage = mapPackage;
            }
        } else if (appliedMapPipPackage != null) {
            pip.hide(appliedMapPipPackage);
            appliedMapPipPackage = null;
        }

        // 3-я колонка PiP: только в 3-колонном макете, занимает центральную зону
        String thirdPackage = DesktopCardSettings.getThirdPipPackage(this);
        int thirdSource = DesktopCardSettings.getThirdColumnSource(this);
        boolean castMode = threeColumn && thirdSource == DesktopCardSettings.THIRD_SOURCE_CAST;
        boolean techColumnMode = threeColumn && thirdSource == DesktopCardSettings.THIRD_SOURCE_TECH;
        boolean thirdReady = threeColumn
                && thirdSource == DesktopCardSettings.THIRD_SOURCE_APP
                && DesktopCardSettings.isThirdPipMode(this)
                && !thirdPackage.isEmpty()
                && !thirdPackage.equals(getPackageName())
                && !thirdPackage.equals(mapPackage)
                && !thirdPackage.equals(musicPackage);
        if (thirdReady) {
            if (appliedThirdPipPackage != null && !appliedThirdPipPackage.equals(thirdPackage)
                    && pip.isShowing(appliedThirdPipPackage)) {
                pip.hide(appliedThirdPipPackage);
            }
            int[] rect = getPipRect(THIRD_PIP_RECT);
            if (pip.show(this, thirdPackage, rect[0], rect[1], rect[2], rect[3])) {
                appliedThirdPipPackage = thirdPackage;
            }
        } else if (appliedThirdPipPackage != null) {
            pip.hide(appliedThirdPipPackage);
            appliedThirdPipPackage = null;
        }

        // Содержимое 3-й колонки: трансляция экрана (взаимоисключающе с PiP-приложением)
        CastDisplayManager cast = CastDisplayManager.get();
        if (castMode && !castCardHidden) {
            int[] rect = getPipRect(THIRD_PIP_RECT);
            cast.attach(this, desktopContainer, () -> {
                // Пользователь закрыл карточку трансляции: откат к PiP-приложению 3-й колонки
                DesktopCardSettings.setThirdColumnSource(this,
                        DesktopCardSettings.THIRD_SOURCE_APP);
                applyCardPipWindows();
            });
            cast.show(rect[0], rect[1], rect[2], rect[3]);
        } else {
            cast.hide();
            if (!castMode) {
                // При выходе из режима трансляции сбрасываем флаг ручного скрытия
                castCardHidden = false;
            }
        }

        // Окно техпанели BYD (самостоятельно или в 3-й колонке)
        if (TechPanelPreferences.isVisible(this)) {
            int[] techFallback = techColumnMode ? getPipRect(THIRD_PIP_RECT) : null;
            TechPanelWindowManager.get().showFromPrefs(techFallback);
        } else {
            TechPanelWindowManager.get().hide();
        }

        refreshFloatingMapButtonIcon();
        refreshCastButtonIcon();
        refreshMusicButtonIcon();
        refreshTechPanelButtonIcon();

        // Пользовательская позиция/размер музыкальной карточки (когда не используется PiP)
        applyMusicCardCustomize();

        // Позиционирование единого блока «Часы + Дата + Погода» с учётом границ и музыки
        updateTimeAndWeatherWidgetPosition();
    }

    /**
     * Вычисляет безопасные границы экрана для блока «Часы + Дата + Погода»:
     * возвращается массив [minX, minY, maxRight, maxBottom].
     */
    private int[] getTimeWidgetSafeBounds(int preset) {
        int containerW = desktopContainer != null ? desktopContainer.getWidth() : 0;
        int containerH = desktopContainer != null ? desktopContainer.getHeight() : 0;
        float density = getResources().getDisplayMetrics().density;

        int minX = Math.round(16 * density);
        int maxRight = containerW - Math.round(16 * density);
        if (preset == DesktopWidgetPreferences.POS_RIGHT) {
            View musicCard = findViewById(R.id.music_player_card);
            if (musicCard != null && musicCard.getVisibility() == View.VISIBLE) {
                int musicLeft = musicCard.getLeft() + Math.round(musicCard.getTranslationX());
                if (musicLeft <= 0) {
                    int cardWidth = musicCard.getWidth() > 0
                            ? musicCard.getWidth()
                            : getResources().getDimensionPixelSize(R.dimen.music_card_width);
                    musicLeft = containerW - cardWidth - Math.round(16 * density);
                }
                if (musicLeft > containerW / 2) {
                    maxRight = Math.min(maxRight, musicLeft - Math.round(24 * density));
                }
            }
        }

        int minY = Math.round(16 * density);
        if (statusBar != null && statusBar.getVisibility() == View.VISIBLE) {
            int sbBottom = statusBar.getBottom();
            minY = (sbBottom > 0 ? sbBottom : Math.round(48 * density)) + Math.round(8 * density);
        }

        int maxBottom = containerH - Math.round(160 * density);
        if (cardScrollView != null && cardScrollView.getVisibility() == View.VISIBLE
                && cardScrollView.getTop() > 0) {
            maxBottom = cardScrollView.getTop() - Math.round(8 * density);
        } else if (taskbar != null && taskbar.getTop() > 0) {
            maxBottom = taskbar.getTop() - Math.round(8 * density);
        }
        if (maxRight < minX) maxRight = minX;
        if (maxBottom < minY) maxBottom = minY;
        return new int[]{minX, minY, maxRight, maxBottom};
    }

    /**
     * Обновляет позицию блока «Часы + Дата + Погода» в безопасных пределах экрана
     * по выбранному пресету или сохранённым процентам (X/Y).
     */
    private void updateTimeAndWeatherWidgetPosition() {
        View timeWidget = findViewById(R.id.layout_time_widget);
        if (timeWidget == null || timeWidget.getVisibility() == View.GONE || isDraggingTimeWidget) {
            return;
        }
        if (desktopContainer == null || desktopContainer.getWidth() <= 0 || desktopContainer.getHeight() <= 0) {
            if (desktopContainer != null) {
                desktopContainer.post(this::updateTimeAndWeatherWidgetPosition);
            }
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int maxAvailW = Math.max(100, desktopContainer.getWidth() - Math.round(32 * density));
        int maxAvailH = Math.max(100, desktopContainer.getHeight() - Math.round(32 * density));
        timeWidget.measure(
                View.MeasureSpec.makeMeasureSpec(maxAvailW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(maxAvailH, View.MeasureSpec.AT_MOST)
        );
        int widgetW = timeWidget.getMeasuredWidth();
        int widgetH = timeWidget.getMeasuredHeight();

        int preset = DesktopWidgetPreferences.getPositionPreset(this);
        int[] bounds = getTimeWidgetSafeBounds(preset);
        int minX = bounds[0];
        int minY = bounds[1];
        int maxRight = bounds[2];
        int maxBottom = bounds[3];

        int spanX = Math.max(0, maxRight - minX - widgetW);
        int spanY = Math.max(0, maxBottom - minY - widgetH);
        int xPct = DesktopWidgetPreferences.getPosXPct(this);
        int yPct = DesktopWidgetPreferences.getPosYPct(this);

        int targetLeft = minX + Math.round(spanX * (xPct / 100f));
        int targetTop = minY + Math.round(spanY * (yPct / 100f));

        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) timeWidget.getLayoutParams();
        if (params.gravity != (Gravity.TOP | Gravity.START)
                || params.leftMargin != targetLeft
                || params.topMargin != targetTop
                || params.rightMargin != 0
                || params.bottomMargin != 0) {
            params.gravity = Gravity.TOP | Gravity.START;
            params.leftMargin = targetLeft;
            params.topMargin = targetTop;
            params.rightMargin = 0;
            params.bottomMargin = 0;
            params.setMarginStart(targetLeft);
            params.setMarginEnd(0);
            timeWidget.setLayoutParams(params);
        }
    }

    /** Регистрация broadcast-приёмника изменений базовых настроек */
    private void registerDesktopWidgetsReceiver() {
        if (desktopWidgetsReceiver != null) {
            return;
        }
        desktopWidgetsReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                applyDesktopWidgetSettings();
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_DESKTOP_WIDGETS_CHANGED);
        ContextCompat.registerReceiver(this, desktopWidgetsReceiver, filter,
                ContextCompat.RECEIVER_NOT_EXPORTED);

        if (packageChangeReceiver == null) {
            packageChangeReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    AppCache.invalidate();
                    loadInstalledApps();
                }
            };
            IntentFilter pkgFilter = new IntentFilter();
            pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
            pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
            pkgFilter.addDataScheme("package");
            ContextCompat.registerReceiver(this, packageChangeReceiver, pkgFilter,
                    ContextCompat.RECEIVER_EXPORTED);
        }
    }

    /**
     * Применяет настройки блока «Часы + Дата + Погода»:
     * видимость, размеры (sp/dp), шрифт часов и позицию на экране.
     */
    private void applyDesktopWidgetSettings() {
        SharedPreferences prefs = getSharedPreferences(BASIC_PREFS_NAME, MODE_PRIVATE);
        timeWidgetMode = prefs.getInt(KEY_TIME_WIDGET_MODE, 2);
        weatherWidgetVisible = prefs.getBoolean(KEY_WEATHER_VISIBLE, true);

        float density = getResources().getDisplayMetrics().density;
        int clockSp = DesktopWidgetPreferences.getClockSizeSp(this);
        int dateSp = DesktopWidgetPreferences.getDateSizeSp(this);
        int forecastSp = DesktopWidgetPreferences.getWeatherForecastSizeSp(this);
        int locationSp = DesktopWidgetPreferences.getWeatherLocationSizeSp(this);
        int iconDp = DesktopWidgetPreferences.getWeatherIconSizeDp(this);
        DesktopWidgetPreferences.FontOption fontOpt = DesktopWidgetPreferences.getFontOption(
                DesktopWidgetPreferences.getClockFontId(this));

        if (textWidgetTime != null) {
            textWidgetTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, clockSp);
            if (fontOpt != null && fontOpt.typeface != null) {
                textWidgetTime.setTypeface(fontOpt.typeface);
            }
            textWidgetTime.setVisibility(timeWidgetMode == 0 ? View.GONE : View.VISIBLE);
        }
        if (textWidgetDate != null) {
            textWidgetDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, dateSp);
            textWidgetDate.setVisibility(timeWidgetMode == 0 ? View.GONE : View.VISIBLE);
        }
        if (textWeatherCity != null) {
            textWeatherCity.setTextSize(TypedValue.COMPLEX_UNIT_SP, locationSp);
        }
        if (textWeatherDesc != null) {
            textWeatherDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, forecastSp);
        }
        if (textWeatherTemp != null) {
            textWeatherTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, forecastSp);
        }
        if (imgWeatherIcon != null) {
            int iconPx = Math.round(iconDp * density);
            ViewGroup.LayoutParams iconLp = imgWeatherIcon.getLayoutParams();
            if (iconLp != null && (iconLp.width != iconPx || iconLp.height != iconPx)) {
                iconLp.width = iconPx;
                iconLp.height = iconPx;
                imgWeatherIcon.setLayoutParams(iconLp);
            }
        }

        float fcScale = Math.max(0.85f, Math.min(1.40f, forecastSp / 20f));
        int fcCardW = Math.round(106 * fcScale * density);
        int fcIconPx = Math.round(20 * fcScale * density);
        for (int i = 0; i < 3; i++) {
            if (fcDayCards[i] != null) {
                ViewGroup.LayoutParams fclp = fcDayCards[i].getLayoutParams();
                if (fclp != null && fclp.width != fcCardW) {
                    fclp.width = fcCardW;
                    fcDayCards[i].setLayoutParams(fclp);
                }
            }
            if (fcDateViews[i] != null) fcDateViews[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * fcScale);
            if (fcTempViews[i] != null) fcTempViews[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fcScale);
            if (fcCondViews[i] != null) fcCondViews[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f * fcScale);
            if (fcPrecipViews[i] != null) fcPrecipViews[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * fcScale);
            if (fcIconViews[i] != null) {
                ViewGroup.LayoutParams filp = fcIconViews[i].getLayoutParams();
                if (filp != null && (filp.width != fcIconPx || filp.height != fcIconPx)) {
                    filp.width = fcIconPx;
                    filp.height = fcIconPx;
                    fcIconViews[i].setLayoutParams(filp);
                }
            }
        }

        View weatherWidget = findViewById(R.id.layout_weather_widget);
        if (weatherWidget != null) {
            weatherWidget.setVisibility(weatherWidgetVisible ? View.VISIBLE : View.GONE);
        }

        View timeWidget = findViewById(R.id.layout_time_widget);
        if (timeWidget != null) {
            boolean showContainer = timeWidgetMode != 0 || weatherWidgetVisible;
            timeWidget.setVisibility(showContainer ? View.VISIBLE : View.GONE);
        }

        if (timeWidgetMode == 1) {
            scheduleTimeWidgetAutoHide();
        } else {
            widgetHandler.removeCallbacks(timeWidgetAutoHideRunnable);
        }

        updateTimeAndWeatherWidgetPosition();

        if (cardManager != null) {
            cardManager.applyConfiguration();
        }
        applyStatusBarConfig();
    }

    /** Включает перетаскивание блока «Часы + Дата + Погода» долгим нажатием на рабочем столе */
    private void setupTimeWidgetDrag() {
        View timeWidget = findViewById(R.id.layout_time_widget);
        if (timeWidget == null) {
            return;
        }
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final long longPressTimeout = ViewConfiguration.getLongPressTimeout();

        final float[] downRaw = new float[2];
        final int[] startMargins = new int[2];
        final int[] widgetSize = new int[2];

        final Runnable longPressTrigger = () -> {
            isDraggingTimeWidget = true;
            widgetHandler.removeCallbacks(timeWidgetAutoHideRunnable);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) timeWidget.getLayoutParams();
            startMargins[0] = lp.leftMargin;
            startMargins[1] = lp.topMargin;
            widgetSize[0] = timeWidget.getWidth();
            widgetSize[1] = timeWidget.getHeight();
            if (timeWidget.getParent() != null) {
                timeWidget.getParent().requestDisallowInterceptTouchEvent(true);
            }
            timeWidget.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            timeWidget.animate().scaleX(1.03f).scaleY(1.03f).alpha(0.9f).setDuration(120).start();
        };

        timeWidget.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    isDraggingTimeWidget = false;
                    downRaw[0] = event.getRawX();
                    downRaw[1] = event.getRawY();
                    widgetHandler.removeCallbacks(longPressTrigger);
                    widgetHandler.postDelayed(longPressTrigger, longPressTimeout);
                    if (gestureDetector != null) {
                        gestureDetector.onTouchEvent(event);
                    }
                    return true;

                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - downRaw[0];
                    float dy = event.getRawY() - downRaw[1];
                    if (!isDraggingTimeWidget) {
                        if (Math.hypot(dx, dy) > touchSlop) {
                            widgetHandler.removeCallbacks(longPressTrigger);
                        }
                        if (gestureDetector != null) {
                            gestureDetector.onTouchEvent(event);
                        }
                        return true;
                    }

                    int[] bounds = getTimeWidgetSafeBounds(DesktopWidgetPreferences.POS_CUSTOM);
                    int minX = bounds[0];
                    int minY = bounds[1];
                    int maxLeft = Math.max(minX, bounds[2] - widgetSize[0]);
                    int maxTop = Math.max(minY, bounds[3] - widgetSize[1]);

                    int nextLeft = Math.max(minX, Math.min(maxLeft, startMargins[0] + Math.round(dx)));
                    int nextTop = Math.max(minY, Math.min(maxTop, startMargins[1] + Math.round(dy)));

                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
                    lp.gravity = Gravity.TOP | Gravity.START;
                    lp.leftMargin = nextLeft;
                    lp.topMargin = nextTop;
                    lp.rightMargin = 0;
                    lp.bottomMargin = 0;
                    lp.setMarginStart(nextLeft);
                    lp.setMarginEnd(0);
                    v.setLayoutParams(lp);
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    widgetHandler.removeCallbacks(longPressTrigger);
                    if (isDraggingTimeWidget) {
                        isDraggingTimeWidget = false;
                        v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).start();
                        int[] endBounds = getTimeWidgetSafeBounds(DesktopWidgetPreferences.POS_CUSTOM);
                        int spanX = endBounds[2] - endBounds[0] - widgetSize[0];
                        int spanY = endBounds[3] - endBounds[1] - widgetSize[1];
                        FrameLayout.LayoutParams endLp = (FrameLayout.LayoutParams) v.getLayoutParams();
                        int xPct = spanX <= 0 ? 0 : Math.round(((endLp.leftMargin - endBounds[0]) * 100f) / spanX);
                        int yPct = spanY <= 0 ? 0 : Math.round(((endLp.topMargin - endBounds[1]) * 100f) / spanY);
                        DesktopWidgetPreferences.setCustomPositionPct(MainActivity.this, xPct, yPct);
                        if (timeWidgetMode == 1) {
                            scheduleTimeWidgetAutoHide();
                        }
                        Toast.makeText(MainActivity.this, "Позиция часов сохранена", Toast.LENGTH_SHORT).show();
                    } else {
                        float tapDist = (float) Math.hypot(event.getRawX() - downRaw[0], event.getRawY() - downRaw[1]);
                        if (event.getActionMasked() == MotionEvent.ACTION_UP
                                && tapDist <= touchSlop
                                && layoutWeatherWidget != null
                                && layoutWeatherWidget.getVisibility() == View.VISIBLE
                                && isRawPointInsideView(event.getRawX(), event.getRawY(), layoutWeatherWidget)) {
                            if (weatherManager == null) {
                                weatherManager = new WeatherManager(MainActivity.this);
                            }
                            WeatherForecastDialog.show(MainActivity.this, weatherManager,
                                    MainActivity.this::applyWeatherInfo);
                        } else if (gestureDetector != null) {
                            gestureDetector.onTouchEvent(event);
                        }
                    }
                    return true;
                default:
                    return false;
            }
        });
    }

    private static boolean isRawPointInsideView(float rawX, float rawY, View view) {
        if (view == null || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return false;
        }
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + view.getWidth()
                && rawY >= loc[1] && rawY <= loc[1] + view.getHeight();
    }

    /** Динамический режим: перезапуск таймера скрытия часов через 30 с бездействия */
    private void scheduleTimeWidgetAutoHide() {
        widgetHandler.removeCallbacks(timeWidgetAutoHideRunnable);
        widgetHandler.postDelayed(timeWidgetAutoHideRunnable, 30 * 1000L);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // В динамическом режиме касание рабочего стола снова показывает часы и сбрасывает таймер
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && timeWidgetMode == 1) {
            View timeWidget = findViewById(R.id.layout_time_widget);
            if (timeWidget != null && timeWidget.getVisibility() != View.VISIBLE) {
                timeWidget.setVisibility(View.VISIBLE);
            }
            if (textWidgetTime != null && textWidgetTime.getVisibility() != View.VISIBLE) {
                textWidgetTime.setVisibility(View.VISIBLE);
            }
            if (textWidgetDate != null && textWidgetDate.getVisibility() != View.VISIBLE) {
                textWidgetDate.setVisibility(View.VISIBLE);
            }
            scheduleTimeWidgetAutoHide();
        }
        return super.dispatchTouchEvent(ev);
    }

    /**
     * Сохраняет текущие позицию и размер окна PiP как значения по умолчанию после перетаскивания/масштабирования
     *
     * Координаты PiP карты и музыки сохраняются в свои настройки
     * и используются при следующем обновлении макета.
     */
    private void savePipBoundsAsDefault(String packageName, int x, int y, int width, int height) {
        if (packageName == null || width <= 0 || height <= 0) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        FloatingWindowManager.MapCustomize value = new FloatingWindowManager.MapCustomize(
                true,
                Math.round(y / density),
                Math.round(x / density),
                Math.round(width / density),
                Math.round(height / density),
                16);
        if (packageName.equals(getMapPackage())) {
            FloatingWindowManager.setMapPipCustomize(this, value);
            Log.i(TAG, "[PipBounds] Сохранена позиция по умолчанию для PiP карты: " + x + "," + y + " " + width + "x" + height);
        } else if (packageName.equals(DesktopCardSettings.getMusicPackage(this))) {
            FloatingWindowManager.setMusicPipCustomize(this, value);
            Log.i(TAG, "[PipBounds] Сохранена позиция по умолчанию для PiP музыки: " + x + "," + y + " " + width + "x" + height);
        }
    }

    /**
     * Применяет пользовательские позицию, размер и скругление музыкальной карточки.
     *
     * Действует только когда карточка VISIBLE (вне режима PiP).
     * Без кастомизации (или при значениях по умолчанию) LayoutParams не меняются,
     * чтобы избежать лишних скачков макета.
     *
     * Вызывается после первой разметки, смены видимости и возврата из настроек.
     */
    public void applyMusicCardCustomize() {
        View musicCard = findViewById(R.id.music_player_card);
        if (musicCard == null) {
            Log.w(TAG, "[MusicCustomize] music_player_card is null");
            return;
        }
        if (musicCard.getVisibility() != View.VISIBLE) {
            Log.d(TAG, "[MusicCustomize] card not VISIBLE, skip (vis=" + musicCard.getVisibility() + ")");
            return;
        }
        boolean enabled = cn.youth996.ui.core.FloatingWindowManager.isMusicCustomizeEnabled(this);
        Log.d(TAG, "[MusicCustomize] enabled=" + enabled);
        if (!enabled) {
            // Без кастомизации: восстанавливаем исходные gravity (end|center_vertical) и marginEnd=16dp
            ViewGroup.LayoutParams lp = musicCard.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams mlp = (FrameLayout.LayoutParams) lp;
                mlp.width = (int) (300 * getResources().getDisplayMetrics().density);
                mlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                mlp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
                musicCard.setLayoutParams(mlp);
                musicCard.setTranslationX(0);
                musicCard.setTranslationY(0);
            }
            applyMusicCardAppearance(musicCard, CardPreferences.getCardCornerRadiusDp(this));
            adjustMusicCardControlsBottomClearance(musicCard);
            return;
        }

        cn.youth996.ui.core.FloatingWindowManager.MapCustomize c =
                cn.youth996.ui.core.FloatingWindowManager.getMusicCustomize(this);
        float density = getResources().getDisplayMetrics().density;

        ViewGroup.LayoutParams lp = musicCard.getLayoutParams();
        Log.d(TAG, "[MusicCustomize] lp type=" + (lp == null ? "null" : lp.getClass().getSimpleName())
                + " parent=" + musicCard.getParent().getClass().getSimpleName());
        if (!(lp instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams mlp = (FrameLayout.LayoutParams) lp;

        int[] rect = cn.youth996.ui.core.FloatingWindowManager.getMusicCardRect(this, c);
        int leftPx = rect[0];
        int topPx = rect[1];
        int widthPx = rect[2];
        int heightPx = rect[3];

        mlp.width = widthPx;
        mlp.height = heightPx;
        mlp.gravity = Gravity.TOP | Gravity.START;
        mlp.setMargins(0, 0, 0, 0);
        musicCard.setLayoutParams(mlp);
        musicCard.setTranslationX(leftPx);
        musicCard.setTranslationY(topPx);
        musicCard.requestLayout();

        Log.i(TAG, "[MusicCustomize] applied: left=" + leftPx + "px(" + c.leftDp + "dp) top=" + topPx
                + "px width=" + widthPx + "px(" + c.widthDp + "dp) height=" + heightPx + "px("
                + c.heightDp + "dp) corner=" + c.cornerDp + "dp translationX=" + musicCard.getTranslationX()
                + " translationY=" + musicCard.getTranslationY());

        applyMusicCardAppearance(musicCard, c.cornerDp);
        adjustMusicCardControlsBottomClearance(musicCard);
    }

    private void adjustMusicCardControlsBottomClearance(View musicCard) {
        if (musicCard == null) return;
        View controls = musicCard.findViewById(R.id.layout_music_controls);
        if (controls == null) return;
        ViewGroup.LayoutParams rawLp = controls.getLayoutParams();
        if (!(rawLp instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams rlp = (RelativeLayout.LayoutParams) rawLp;

        float density = getResources().getDisplayMetrics().density;
        int screenH = desktopContainer != null && desktopContainer.getHeight() > 0
                ? desktopContainer.getHeight()
                : getResources().getDisplayMetrics().heightPixels;

        int cardH;
        int cardBottom;
        ViewGroup.LayoutParams cardLp = musicCard.getLayoutParams();
        if (cardLp instanceof FrameLayout.LayoutParams && FloatingWindowManager.isMusicCustomizeEnabled(this)) {
            int topPx = Math.round(musicCard.getTranslationY());
            cardH = cardLp.height > 0 ? cardLp.height : (musicCard.getHeight() > 0 ? musicCard.getHeight() : screenH);
            cardBottom = topPx + cardH;
        } else {
            cardH = screenH;
            cardBottom = screenH;
        }

        int reservedBottom;
        if (cardScrollView != null && cardScrollView.getVisibility() == View.VISIBLE) {
            int ch = cardScrollView.getHeight() > 0
                    ? cardScrollView.getHeight()
                    : Math.round(CardPreferences.getCardHeightDp(this) * density);
            int marginB = Math.round(getResources().getDimension(R.dimen.card_container_margin_bottom));
            reservedBottom = ch + marginB + Math.round(4 * density);
        } else {
            int th = (taskbar != null && taskbar.getHeight() > 0)
                    ? taskbar.getHeight()
                    : Math.round(48 * density);
            reservedBottom = th + Math.round(4 * density);
        }

        int overlap = Math.max(0, cardBottom - (screenH - reservedBottom));
        int maxSafeShift = Math.max(0, cardH - Math.round(320 * density));
        int desiredBottomMargin = Math.round(4 * density) + Math.min(overlap, maxSafeShift);
        if (rlp.bottomMargin != desiredBottomMargin) {
            rlp.bottomMargin = desiredBottomMargin;
            controls.setLayoutParams(rlp);
        }
    }

    /** Применяет фон, скругление и 0-100% непрозрачность к центральной карточке музыки. */
    private void applyMusicCardAppearance(View musicCard, int cornerDp) {
        if (musicCard == null) return;
        float density = getResources().getDisplayMetrics().density;
        int alphaPct = CardPreferences.getCardAlphaPct(this);
        int cornerPx = Math.max(0, Math.round(cornerDp * density));
        musicCard.setBackground(CardManager.buildCardBackgroundDrawable(this, cornerPx, alphaPct, density));
        musicCard.setClipToOutline(true);

        float factor = Math.max(0f, Math.min(1f, alphaPct / 100f));
        if (imgMusicBlurBg != null) {
            imgMusicBlurBg.setAlpha(0.5f * factor);
        }
        View scrim = findViewById(R.id.view_music_blur_scrim);
        if (scrim != null) {
            scrim.setAlpha(factor);
        }
    }

    /**
     * Вызывается при нажатии на малую карточку: если включён режим PiP, открывает приложение в окне PiP
     *
     * @param music true = музыкальная карточка, false = карточка карты
     * @return true если обработано через PiP (обычный запуск не требуется)
     *
     */
    public boolean openCardPipIfNeeded(boolean music) {
        PipDisplayManager pip = PipDisplayManager.get();
        if (music) {
            if (!DesktopCardSettings.isMusicPipMode(this)) {
                return false;
            }
            String packageName = DesktopCardSettings.getMusicPackage(this);
            if (packageName.isEmpty()) {
                return false;
            }
            if (pip.isShowing(packageName)) {
                return true;
            }
            int[] rect = getMusicPipRect();
            if (pip.show(this, packageName, rect[0], rect[1], rect[2], rect[3])) {
                appliedMusicPipPackage = packageName;
                return true;
            }
            return false;
        }

        if (!FloatingWindowManager.isMapPipMode(this)) {
            return false;
        }
        String packageName = getMapPackage();
        if (pip.isShowing(packageName)) {
            return true;
        }
        boolean threeColumn = DesktopCardSettings.getLayoutMode(this)
                == DesktopCardSettings.LAYOUT_THREE_COLUMN;
        int[] rect = getMapPipRect(threeColumn);
        if (pip.show(this, packageName, rect[0], rect[1], rect[2], rect[3])) {
            appliedMapPipPackage = packageName;
            refreshFloatingMapButtonIcon();
            return true;
        }
        return false;
    }

    /**
     * Прямоугольники окон PiP по умолчанию (в долях экрана)
     *
     * Значения откалиброваны под 2560x1440:
     *   Карта: x=30, y=75, w=1723, h=999
     *   Музыка: x=1812, y=74, w=716, h=996
     */
    private static final float[] MAP_PIP_RECT =
            {30f / 2560f, 75f / 1440f, 1723f / 2560f, 999f / 1440f};
    private static final float[] MUSIC_PIP_RECT =
            {1812f / 2560f, 74f / 1440f, 716f / 2560f, 996f / 1440f};

    /**
     * Прямоугольники в 3-колонном макете: карта сужена влево, центр отдан под 3-ю колонку.
     * Карта 30..820, 3-я колонка 850..1780, музыка 1812..2528.
     */
    private static final float[] MAP_PIP_RECT_THREE =
            {30f / 2560f, 75f / 1440f, 790f / 2560f, 999f / 1440f};
    private static final float[] THIRD_PIP_RECT =
            {850f / 2560f, 75f / 1440f, 930f / 2560f, 999f / 1440f};

    /**
     * Пересчёт долей экрана в пиксельный прямоугольник окна PiP: x, y, width, height
     */
    private int[] getPipRect(float[] ratio) {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int screenWidth = metrics.widthPixels;
        int screenHeight = metrics.heightPixels;
        int x = Math.round(ratio[0] * screenWidth);
        int y = Math.round(ratio[1] * screenHeight);
        int width = Math.min(Math.round(ratio[2] * screenWidth), screenWidth - x);
        int height = Math.min(Math.round(ratio[3] * screenHeight), screenHeight - y);
        return new int[]{x, y, width, height};
    }

    /**
     * Прямоугольник PiP карты: пользовательские настройки или пропорции макета по умолчанию
     */
    private int[] getMapPipRect(boolean threeColumn) {
        if (FloatingWindowManager.isMapPipCustomizeEnabled(this)) {
            return customizeToPipRect(FloatingWindowManager.getMapPipCustomize(this));
        }
        return getPipRect(threeColumn ? MAP_PIP_RECT_THREE : MAP_PIP_RECT);
    }

    /**
     * Прямоугольник PiP музыки: пользовательские настройки или пропорции по умолчанию
     */
    private int[] getMusicPipRect() {
        if (FloatingWindowManager.isMusicPipCustomizeEnabled(this)) {
            return customizeToPipRect(FloatingWindowManager.getMusicPipCustomize(this));
        }
        return getPipRect(MUSIC_PIP_RECT);
    }

    /**
     * Переводит значения dp в пиксельный прямоугольник экрана с ограничением границ
     */
    private int[] customizeToPipRect(FloatingWindowManager.MapCustomize c) {
        return FloatingWindowManager.getPipRect(this, c);
    }

    /**
     * Динамический расчёт нижнего paddingBottom главного вертикального LinearLayout.
     * Резерв = высота taskbar + отступ контейнера карточек + высота контейнера карточек.
     * Так центральные карточки всегда ровно помещаются между строкой статуса и нижней панелью на любом экране.
     * «строкой статуса» и «малыми карточками + taskbar».
     */
    private void adjustMainLayoutBottomSafeArea() {
        if (desktopMainLayout == null || taskbar == null || cardScrollView == null) {
            return;
        }
        // Измеряем после первой разметки контейнера малых карточек (когда CardManager уже задал minHeight)
        cardScrollView.post(() -> cardScrollView.post(this::applyBottomSafeArea));
    }

    public void refreshBottomSafeAreaDelayed() {
        adjustMainLayoutBottomSafeArea();
    }

    /**
     * Записывает сумму «taskbar + малые карточки + отступы» в paddingBottom внешнего LinearLayout.
     * Вызывается после второго post() для cardScrollView, когда minHeight уже применён.
     */
    private void applyBottomSafeArea() {
        try {
            int taskbarHeight = taskbar.getHeight();
            if (taskbarHeight <= 0) {
                taskbarHeight = (int) (getResources().getDimension(R.dimen.taskbar_height));
            }
            int cardScrollMarginBottomPx = (int) (getResources().getDimension(R.dimen.card_container_margin_bottom));
            int cardScrollHeight = cardScrollView.getVisibility() == View.VISIBLE ? cardScrollView.getHeight() : 0;
            int extraPad = (int) (4 * getResources().getDisplayMetrics().density);
            int total = taskbarHeight + cardScrollMarginBottomPx + cardScrollHeight + extraPad;
            desktopMainLayout.setPadding(
                    desktopMainLayout.getPaddingLeft(),
                    desktopMainLayout.getPaddingTop(),
                    desktopMainLayout.getPaddingRight(),
                    total
            );
            android.util.Log.i(TAG, "[Адаптация макета] Динамическая нижняя безопасная зона px=" + total +
                    " (taskbar=" + taskbarHeight +
                    ", cardScrollMargin=" + cardScrollMarginBottomPx +
                    ", cardScrollHeight=" + cardScrollHeight + ")");
            updateTimeAndWeatherWidgetPosition();
            adjustMusicCardControlsBottomClearance(findViewById(R.id.music_player_card));
        } catch (Exception e) {
            android.util.Log.e(TAG, "[Адаптация макета] Ошибка расчёта нижней безопасной зоны: " + e.getMessage());
        }
    }

    /**
     * Задаёт центральной области (карта + музыка) высоту = 80% высоты экрана,
     * чтобы две главные карточки доминировали на рабочем столе,
     * синхронно увеличивая paddingBottom внешнего контейнера для нижней панели,
     * чтобы нижние карточки и taskbar всегда оставались ниже центральной области.
     */
    private void applyCenterAreaMinHeight() {
        if (centerArea == null) {
            return;
        }
        try {
            float density = getResources().getDisplayMetrics().density;
            int screenHeightPx = getResources().getDisplayMetrics().heightPixels;
            int targetHeightPx = (int) (screenHeightPx * 0.80f);
            // Переопределяем wrap_content прямой установкой layoutParams.height
            android.view.ViewGroup.LayoutParams lp = centerArea.getLayoutParams();
            lp.height = targetHeightPx;
            centerArea.setLayoutParams(lp);
            // Синхронизируем paddingBottom = statusBar + centerArea + буфер 8dp
            centerArea.post(() -> {
                int realHeight = centerArea.getHeight();
                int statusBarHeight = statusBar != null ? statusBar.getHeight() : 0;
                int desiredSafe = realHeight + statusBarHeight + (int) (8 * density);
                if (desktopMainLayout != null) {
                    desktopMainLayout.setPadding(
                            desktopMainLayout.getPaddingLeft(),
                            desktopMainLayout.getPaddingTop(),
                            desktopMainLayout.getPaddingRight(),
                            desiredSafe
                    );
                    android.util.Log.i(TAG, "[Адаптация макета] centerArea принудительная высота px=" + realHeight +
                            " (80% экрана), внешний paddingBottom=" + desiredSafe);
                }
            });
        } catch (Exception e) {
            android.util.Log.e(TAG, "[Адаптация макета] Ошибка установки высоты центральной области: " + e.getMessage());
        }
    }

    /**
     * Проверка разрешения на наложение поверх других окон
     */
    private void checkOverlayPermission() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            android.util.Log.w(TAG, "[Разрешение наложения] Требуется разрешение поверх других окон, открытие настроек");
            try {
                Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                intent.setData(android.net.Uri.parse("package:" + getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
                android.util.Log.i(TAG, "[Разрешение наложения] Открыта страница настроек наложения");
            } catch (Exception e) {
                android.util.Log.e(TAG, "[Разрешение наложения] Не удалось открыть настройки: " + e.getMessage());
            }
        } else {
            android.util.Log.i(TAG, "[Разрешение наложения] ✓ Разрешение наложения предоставлено");
            onOverlayPermissionGranted();
        }
    }

    private static final int REQUEST_OVERLAY_PERMISSION = 1001;
    private static final int REQUEST_LOCATION_PERMISSION = 1002;
    private boolean locationPermissionRequestedThisSession = false;

    private void checkLocationPermission() {
        boolean hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (hasFine || hasCoarse) {
            return;
        }
        if (locationPermissionRequestedThisSession) {
            return;
        }
        locationPermissionRequestedThisSession = true;
        Log.i(TAG, "[Геолокация] Запрос разрешения на доступ к GPS для прогноза погоды");
        requestPermissions(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
        }, REQUEST_LOCATION_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCATION_PERMISSION) {
            boolean granted = false;
            for (int result : grantResults) {
                if (result == PackageManager.PERMISSION_GRANTED) {
                    granted = true;
                    break;
                }
            }
            if (granted) {
                Log.i(TAG, "[Геолокация] ✓ Разрешение на доступ к GPS предоставлено");
                if (weatherManager != null) {
                    weatherManager.restartPassiveMovementMonitor();
                    weatherManager.forceRefresh(this::applyWeatherInfo);
                }
            } else {
                Log.w(TAG, "[Геолокация] Доступ к GPS не предоставлен, используется геолокация по IP");
            }
        }
    }

    /**
     * Обработка результата выдачи разрешения на наложение
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (resultCode == RESULT_OK) {
                android.util.Log.i(TAG, "[Разрешение наложения] Разрешение выдано пользователем");
                onOverlayPermissionGranted();
            } else {
                android.util.Log.w(TAG, "[Разрешение наложения] Разрешение не выдано пользователем");
            }
            return;
        }
    }

    /**
     * Колбэк после выдачи разрешения на наложение
     */
    private void onOverlayPermissionGranted() {
        android.util.Log.i(TAG, "[Разрешение наложения] Настройка разрешения завершена");
        // Можно продолжать дальнейшую инициализацию
    }
    
    /**
     * Скрытие системной панели навигации и строки состояния
     */
    private void hideSystemUI() {
        View decorView = getWindow().getDecorView();
        
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            // Android 11 (API 30) и выше: WindowInsetsController
            WindowInsetsController controller = decorView.getWindowInsetsController();
            if (controller != null) {
                controller.hide(android.view.WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                );
            }
        } else {
            // Android 10 (API 29) и ниже: setSystemUiVisibility
            decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            );
        }
        
        // Флаги окна для растяжения содержимого под системные панели
        getWindow().setFlags(
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        );
    }
    
    private void initCardManager() {
        cardContainer = findViewById(R.id.card_container);
        cardScrollView = findViewById(R.id.card_scroll_view);
        
        if (cardContainer != null && cardScrollView != null) {
            cardManager = new CardManager(this, cardContainer, cardScrollView);
            cardManager.initializeCards();
        }
    }

    private void initViews() {
        desktopContainer = findViewById(R.id.desktop_container);
        desktopMainLayout = findViewById(R.id.desktop_main_layout);
        centerArea = findViewById(R.id.center_area);
        statusBar = findViewById(R.id.status_bar);
        taskbar = findViewById(R.id.taskbar);

        // Инициализация центральной области
        initCenterArea();

        // Инициализация строки состояния
        imgVoiceAssistant = findViewById(R.id.img_voice_assistant);
        imgWifi = findViewById(R.id.img_wifi);
        imgBluetooth = findViewById(R.id.img_bluetooth);
        img4gSignal = findViewById(R.id.img_4g_signal);
        imgDrivingRecorder = findViewById(R.id.img_driving_recorder);
        textGearP = findViewById(R.id.text_gear_p);
        textGearR = findViewById(R.id.text_gear_r);
        textGearN = findViewById(R.id.text_gear_n);
        textGearD = findViewById(R.id.text_gear_d);
        textTimeOnly = findViewById(R.id.text_time_only);
        textWidgetTime = findViewById(R.id.text_widget_time);
        textWidgetDate = findViewById(R.id.text_widget_date);
        layoutWeatherWidget = findViewById(R.id.layout_weather_widget);
        layoutWeatherForecast3d = findViewById(R.id.layout_weather_forecast_3d);
        fcDayCards[0] = findViewById(R.id.layout_forecast_day_1);
        fcDayCards[1] = findViewById(R.id.layout_forecast_day_2);
        fcDayCards[2] = findViewById(R.id.layout_forecast_day_3);
        fcDateViews[0] = findViewById(R.id.text_fc_date_1);
        fcDateViews[1] = findViewById(R.id.text_fc_date_2);
        fcDateViews[2] = findViewById(R.id.text_fc_date_3);
        fcIconViews[0] = findViewById(R.id.img_fc_icon_1);
        fcIconViews[1] = findViewById(R.id.img_fc_icon_2);
        fcIconViews[2] = findViewById(R.id.img_fc_icon_3);
        fcTempViews[0] = findViewById(R.id.text_fc_temp_1);
        fcTempViews[1] = findViewById(R.id.text_fc_temp_2);
        fcTempViews[2] = findViewById(R.id.text_fc_temp_3);
        fcCondViews[0] = findViewById(R.id.text_fc_cond_1);
        fcCondViews[1] = findViewById(R.id.text_fc_cond_2);
        fcCondViews[2] = findViewById(R.id.text_fc_cond_3);
        fcPrecipViews[0] = findViewById(R.id.text_fc_precip_1);
        fcPrecipViews[1] = findViewById(R.id.text_fc_precip_2);
        fcPrecipViews[2] = findViewById(R.id.text_fc_precip_3);
        imgWeatherIcon = findViewById(R.id.img_weather_icon);
        textWeatherCity = findViewById(R.id.text_weather_city);
        textWeatherTemp = findViewById(R.id.text_weather_temp);
        textWeatherDesc = findViewById(R.id.text_weather_desc);
        batteryView = findViewById(R.id.battery_view);

        loadStatusBarIcons();
        updateGearDisplay();
        updateTimeDisplay();
        statusBarController = new StatusBarViewController(statusBar, false);
        statusBarController.setOnMetricsClickListener(v ->
                CardConfigDialogs.showStatusBarConfigDialog(this, null));
        initTaskbarController();
        applyStatusBarConfig();

        // Инициализация обоев
        initWallpaper();
        // Настройка перетаскивания блока «Часы + Дата + Погода» долгим нажатием
        setupTimeWidgetDrag();
    }
    
    /**
     * Инициализация центральной области: превью навигации и музыкальная карточка
     */
    private void initCenterArea() {
        Log.d("MainActivity", "=== INIT CENTER AREA ===");
        
        imgAlbumCoverCenter = findViewById(R.id.img_album_cover_center);
        imgMusicDisc = findViewById(R.id.img_music_disc);
        imgDiscPointer = findViewById(R.id.img_disc_pointer);
        imgMusicBlurBg = findViewById(R.id.img_music_blur_bg);
        ImageView btnPreviousCenter = findViewById(R.id.btn_previous_center);
        ImageView btnPlayPauseCenter = findViewById(R.id.btn_play_pause_center);
        ImageView btnNextCenter = findViewById(R.id.btn_next_center);
        View musicPlayerCard = findViewById(R.id.music_player_card);
        
        ImageView imgMusicSource = findViewById(R.id.img_music_source_icon);
        TextView textMusicSource = findViewById(R.id.text_music_source);
        TextView textSongTitle = findViewById(R.id.text_song_title_center);
        TextView textSongArtist = findViewById(R.id.text_song_artist_center);
        
        ViewGroup layoutLyrics = findViewById(R.id.layout_lyrics_center);

        // Текст песни в «Динамическом острове» строки состояния
        View islandContainer = findViewById(R.id.island_lyric_container);
        ImageView imgIslandWave = findViewById(R.id.img_island_wave);
        TextView textIslandTitle = findViewById(R.id.text_island_title);
        TextView textIslandLyric = findViewById(R.id.text_island_lyric);

        Log.d("MainActivity", "Creating MusicPlayerManager...");
        musicPlayerManager = new MusicPlayerManager(this);
        musicPlayerManager.bindViews(imgAlbumCoverCenter, imgMusicSource, textMusicSource,
                                     textSongTitle, textSongArtist, btnPlayPauseCenter);
        musicPlayerManager.bindLyricsViews(layoutLyrics);
        musicPlayerManager.bindIslandViews(islandContainer, imgIslandWave, textIslandTitle, textIslandLyric);
        // Размытый атмосферный фон обложки
        musicPlayerManager.bindBlurBackground(imgMusicBlurBg);
        musicPlayerManager.setOnIslandVisibilityChangedListener(() -> {
            if (statusBarController != null) {
                statusBarController.refreshLeftGroupLayout();
            }
        });
        int initialCornerDp = cn.youth996.ui.core.FloatingWindowManager.isMusicCustomizeEnabled(this)
                ? cn.youth996.ui.core.FloatingWindowManager.getMusicCustomize(this).cornerDp
                : CardPreferences.getCardCornerRadiusDp(this);
        applyMusicCardAppearance(musicPlayerCard, initialCornerDp);
        // Бегущая строка при длинном названии трека
        if (textSongTitle != null) {
            textSongTitle.setSelected(true);
        }
        Log.d("MainActivity", "MusicPlayerManager created, setting listener...");
        
        musicPlayerManager.setOnMusicUpdateListener(new MusicPlayerManager.OnMusicUpdateListener() {
            @Override
            public void onMusicUpdate(String packageName, String title, String artist, Bitmap albumArt, boolean isPlaying) {
//                Log.d("MainActivity", "=== MUSIC UPDATE: " + title + " - " + artist);
                updateMusicPlayerUI(title, artist, isPlaying);
                updateDiscAnimation(isPlaying);
                if (cardManager != null) {
                    cardManager.updateMusicInfo(title, artist, albumArt);
                    cardManager.updateMusicPlayState(isPlaying);
                }
            }

            @Override
            public void onPlaybackStateChanged(boolean isPlaying) {
//                Log.d("MainActivity", "Playback state changed: " + isPlaying);
                musicPlayerManager.updatePlayPauseButton(isPlaying);
                updateDiscAnimation(isPlaying);
                if (cardManager != null) {
                    cardManager.updateMusicPlayState(isPlaying);
                }
            }
        });

        Log.d("MainActivity", "Starting music listening...");
        musicPlayerManager.startListening();
        Log.d("MainActivity", "Music listening started");
        
//        initLyricsAccessibilityService();
        setupMusicControls();
        setupLyricsListener();
    }
    
    private void setupLyricsListener() {
        MediaNotificationListenerService.setLyricsListener(new MediaNotificationListenerService.OnLyricsUpdateListener() {
            @Override
            public void onLyricsUpdate(List<String> lyrics, int index) {
                runOnUiThread(() -> musicPlayerManager.updateLyrics(lyrics, index));
            }
        });
    }
    
    private void setupMusicControls() {
        ImageView btnPreviousCenter = findViewById(R.id.btn_previous_center);
        ImageView btnPlayPauseCenter = findViewById(R.id.btn_play_pause_center);
        ImageView btnNextCenter = findViewById(R.id.btn_next_center);
        View musicPlayerCard = findViewById(R.id.music_player_card);

        // Подложка винилового диска
        loadImageFromAssets("webui/img/widget/music_disc.png", imgMusicDisc);

        // Тонарм: качается вокруг оси верхнего круга (пауза -15°, воспроизведение 0°)
        loadImageFromAssets("webui/img/widget/music_pointer.png", imgDiscPointer);
        if (imgDiscPointer != null) {
            imgDiscPointer.post(() -> {
                imgDiscPointer.setPivotX(imgDiscPointer.getWidth() * 0.70f);
                imgDiscPointer.setPivotY(imgDiscPointer.getHeight() * 0.10f);
                imgDiscPointer.setRotation(-15f);
            });
        }

        // Иконки кнопок управления плеером
        loadUiIcon("webui/img/widget/music_btn_prev.png", btnPreviousCenter);
        loadMirroredUiIcon("webui/img/widget/music_btn_prev.png", btnNextCenter);
        if (musicPlayerManager != null) {
            musicPlayerManager.updatePlayPauseButton(false);
        }

        // Начальная обложка: круглая маска
        try {
            InputStream is = getAssets().open("webui/img/widget/music_cover.jpg");
            Bitmap bitmap = BitmapFactory.decodeStream(is);
            setCircularCover(imgAlbumCoverCenter, bitmap);
            is.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        // Анимация вращения пластинки: 10 сек/оборот, линейный цикл
        if (imgAlbumCoverCenter != null) {
            discRotateAnimator = ObjectAnimator.ofFloat(imgAlbumCoverCenter, "rotation", 0f, 360f);
            discRotateAnimator.setDuration(10000);
            discRotateAnimator.setInterpolator(new LinearInterpolator());
            discRotateAnimator.setRepeatCount(ObjectAnimator.INFINITE);
            discRotateAnimator.setRepeatMode(ObjectAnimator.RESTART);
        }
        
        if (btnPreviousCenter != null) {
            btnPreviousCenter.setOnClickListener(v -> musicPlayerManager.previousTrack());
        }
        if (btnPlayPauseCenter != null) {
            btnPlayPauseCenter.setOnClickListener(v -> musicPlayerManager.playPause());
        }
        if (btnNextCenter != null) {
            btnNextCenter.setOnClickListener(v -> musicPlayerManager.nextTrack());
        }
        if (musicPlayerCard != null) {
            musicPlayerCard.setOnClickListener(v -> musicPlayerManager.openMusicApp());
        }
    }

    private void loadMirroredUiIcon(String assetPath, ImageView imageView) {
        if (imageView == null) return;
        try (InputStream is = getAssets().open(assetPath)) {
            Bitmap src = BitmapFactory.decodeStream(is);
            if (src != null) {
                android.graphics.Matrix matrix = new android.graphics.Matrix();
                matrix.preScale(-1f, 1f);
                Bitmap mirrored = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), matrix, true);
                imageView.setImageBitmap(mirrored);
                boolean isNight = isNightMode();
                int tint = isNight
                        ? getResources().getColor(R.color.icon_tint_dark, getTheme())
                        : getResources().getColor(R.color.icon_tint_light, getTheme());
                imageView.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка отражения иконки " + assetPath + ": " + e.getMessage());
        }
        loadUiIcon(assetPath, imageView);
        imageView.setScaleX(-1f);
    }
    
    private void updateMusicPlayerUI(String title, String artist, boolean isPlaying) {
        // Не заменяем отображение текста песни
    }

    /**
     * Задаёт круглую форму обложки в центре виниловой пластинки
     */
    private void setCircularCover(ImageView imageView, Bitmap bitmap) {
        if (imageView == null || bitmap == null) {
            return;
        }
        RoundedBitmapDrawable circular = RoundedBitmapDrawableFactory.create(getResources(), bitmap);
        circular.setCircular(true);
        imageView.setImageDrawable(circular);
    }

    /**
     * Управляет вращением пластинки и положением тонарма по состоянию воспроизведения:
     * воспроизведение — 10 с/оборот, тонарм на 0°; пауза — остановка, тонарм поднят на -15°.
     */
    private void updateDiscAnimation(boolean isPlaying) {
        if (discRotateAnimator != null) {
            if (isPlaying) {
                if (!discRotateAnimator.isStarted()) {
                    discRotateAnimator.start();
                } else if (discRotateAnimator.isPaused()) {
                    discRotateAnimator.resume();
                }
            } else if (discRotateAnimator.isStarted()) {
                discRotateAnimator.pause();
            }
        }
        if (imgDiscPointer != null) {
            imgDiscPointer.animate().rotation(isPlaying ? 0f : -15f).setDuration(300).start();
        }
    }

    private void initTaskbarController() {
        if (taskbar == null) {
            return;
        }
        taskbarController = new TaskbarController(this, taskbar, new TaskbarController.Host() {
            @Override
            public boolean isNightMode() {
                return MainActivity.this.isNightMode();
            }

            @Override
            public boolean isNavGroupVisible() {
                SharedPreferences sysPrefs = getSharedPreferences("system_settings", Context.MODE_PRIVATE);
                return sysPrefs.getBoolean("show_navbar", true);
            }

            @Override
            public void onBack() {
                finish();
            }

            @Override
            public void onHome() {
                Intent intent = new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_HOME);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            }

            @Override
            public void onRecents() {
                if (!YouthAccessibilityService.openRecents()) {
                    Toast.makeText(MainActivity.this, "Сначала включите службу спец. возможностей", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onToggleFloatingMap() {
                toggleNavigatorWindow();
            }

            @Override
            public boolean isFloatingMapActive() {
                return FloatingWindowManager.isAmapFloatShowing()
                        || PipDisplayManager.get().isShowing(getMapPackage());
            }

            @Override
            public void onToggleCast() {
                toggleCastVisibility();
            }

            @Override
            public boolean isCastActive() {
                return CastDisplayManager.get().isShowing();
            }

            @Override
            public void onToggleMusic() {
                toggleMusicVisibility();
            }

            @Override
            public boolean isMusicActive() {
                String musicPackage = DesktopCardSettings.getMusicPackage(MainActivity.this);
                boolean musicPip = DesktopCardSettings.isMusicPipMode(MainActivity.this)
                        && !musicPackage.isEmpty()
                        && !musicPackage.equals(getPackageName());
                if (musicPip) {
                    return PipDisplayManager.get().isShowing(musicPackage);
                }
                View card = findViewById(R.id.music_player_card);
                return card != null && card.getVisibility() == View.VISIBLE;
            }

            @Override
            public void onToggleTechPanel() {
                toggleTechPanelVisibility();
            }

            @Override
            public boolean isTechPanelActive() {
                return TechPanelWindowManager.get().isShowing();
            }

            @Override
            public void onOpenSettings() {
                showSettingsDialog();
            }

            @Override
            public void onOpenApps() {
                try {
                    Log.i(TAG, "[Список приложений] Запуск AppDrawerActivity");
                    Intent drawerIntent = new Intent(MainActivity.this, cn.youth996.ui.ui.AppDrawerActivity.class);
                    drawerIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(drawerIntent);
                } catch (Exception e) {
                    Log.e(TAG, "Ошибка запуска AppDrawerActivity: " + e.getMessage(), e);
                    Toast.makeText(MainActivity.this, "Не удалось открыть список приложений", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onWakeVoice() {
                wakeVoiceAssistant();
            }

            @Override
            public void onAcCommand(String key, int value) {
                sendAcCommand(key, value);
            }

            @Override
            public void onTrunkStateChanged(boolean open) {
            }

            @Override
            public void onDoorLockChanged(boolean locked) {
            }

            @Override
            public void onOpenTaskbarCustomize() {
                CardConfigDialogs.showTaskbarConfigDialog(MainActivity.this, null);
            }
        }, false);
    }
    
    /**
     * Проверка и запрос необходимых разрешений
     */
    private void checkAndRequestPermissions() {
        if (!hasUsageStatsPermission()) {
            Log.w(TAG, "Требуется разрешение на статистику использования");
            requestUsageStatsPermission();
        }
        
        if (!isNotificationListenerEnabled()) {
            Log.w(TAG, "Требуется разрешение на прослушивание уведомлений");
            requestNotificationListenerPermission();
        }
    }
    
    /**
     * Проверка разрешения статистики использования
     */
    private boolean hasUsageStatsPermission() {
        try {
            android.app.AppOpsManager appOps = (android.app.AppOpsManager) 
                getSystemService(Context.APP_OPS_SERVICE);
            
            if (appOps != null) {
                int mode = appOps.checkOpNoThrow(
                    android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    getPackageName()
                );
                
                return mode == android.app.AppOpsManager.MODE_ALLOWED;
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка проверки доступа к статистике: " + e.getMessage());
        }
        
        return false;
    }
    
    /**
     * Запрос разрешения статистики использования
     */
    private void requestUsageStatsPermission() {
        Toast.makeText(this, "Предоставьте доступ к статистике использования", Toast.LENGTH_LONG).show();
        
        new android.os.Handler().postDelayed(() -> {
            try {
                Intent intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Log.e(TAG, "Не удалось открыть настройки статистики: " + e.getMessage());
                try {
                    Intent intent = new Intent(Settings.ACTION_SETTINGS);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    Toast.makeText(this, "Включите «Доступ к данным об использовании» в настройках", Toast.LENGTH_LONG).show();
                } catch (Exception e2) {
                    Toast.makeText(this, "Разрешите доступ к статистике использования вручную", Toast.LENGTH_LONG).show();
                }
            }
        }, 1000);
    }

    private boolean isNotificationListenerEnabled() {
        try {
            String flat = Settings.Secure.getString(
                getContentResolver(),
                "enabled_notification_listeners"
            );
            
            if (flat != null && flat.contains(getPackageName())) {
                return true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка проверки доступа к уведомлениям: " + e.getMessage());
        }
        return false;
    }

    private void requestNotificationListenerPermission() {
        Toast.makeText(this, "Предоставьте доступ к уведомлениям для чтения треков", Toast.LENGTH_LONG).show();
        
        new android.os.Handler().postDelayed(() -> {
            try {
                Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Log.e(TAG, "Не удалось открыть настройки уведомлений: " + e.getMessage());
                Toast.makeText(this, "Включите «Доступ к уведомлениям» вручную", Toast.LENGTH_LONG).show();
            }
        }, 1000);
    }
    
    /**
     * Инициализация мониторинга навигации
     */
    private void initNavigationMonitor() {
        registerAccessibilityListener();
        
        navMonitorRunnable = new Runnable() {
            @Override
            public void run() {
                checkAutoNaviFloating();
                if (handler != null) {
                    handler.postDelayed(this, 2000);
                }
            }
        };
        
        startNavMonitor();
    }
    
    /**
     * Регистрация слушателя службы Accessibility
     */
    private void registerAccessibilityListener() {
        if (YouthAccessibilityService.isServiceEnabled()) {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService != null) {
                accessibilityService.setOnAppChangeListener(new YouthAccessibilityService.OnAppChangeListener() {
                    @Override
                    public void onAppChanged(String packageName, String className) {
                        Log.d(TAG, "Обнаружено переключение приложения: " + packageName);
                        
                        if (packageName.equals(getMapPackage()) || packageName.equals(AMAP_STANDALONE_PACKAGE)) {
                            Log.d(TAG, "Навигатор перешёл на передний план");
                            isAutoNaviFloating = true;
                        } else {
                            if (isAutoNaviFloating) {
                                Log.d(TAG, "Навигатор ушёл в фоновый режим");
                                isAutoNaviFloating = false;
                            }
                        }
                    }
                });
                Log.d(TAG, "Слушатель службы специальных возможностей зарегистрирован");
            }
        } else {
            Log.w(TAG, "Служба специальных возможностей не включена");
        }
    }
    
    /**
     * Запуск мониторинга навигации
     */
    private void startNavMonitor() {
        if (handler != null && navMonitorRunnable != null) {
            handler.post(navMonitorRunnable);
        }
    }
    
    /**
     * Остановка мониторинга навигации
     */
    private void stopNavMonitor() {
        if (handler != null && navMonitorRunnable != null) {
            handler.removeCallbacks(navMonitorRunnable);
        }
    }
    
    /**
     * Проверяет, работает ли навигатор в плавающем режиме
     */
    private void checkAutoNaviFloating() {
        String topPackage = getTopPackageName();

        boolean isAmapRunning = topPackage != null &&
            (topPackage.equals(getMapPackage()) || topPackage.equals(AMAP_STANDALONE_PACKAGE));

        isAutoNaviFloating = isAmapRunning;
    }

    /**
     * Возвращает имя пакета плавающей карты из настроек
     */
    private String getMapPackage() {
        return cn.youth996.ui.core.FloatingWindowManager.getMapPackage(this);
    }

    /**
     * Возвращает имя пакета активного приложения на переднем плане
     */
    private String getTopPackageName() {
        // Прямая проверка, запущен ли настроенный пакет карты
        String mapPackage = getMapPackage();
        if (isPackageRunning(mapPackage)) {
            Log.d(TAG, "Приложение навигации запущено: " + mapPackage);
            return mapPackage;
        }
        
        if (isPackageRunning(AMAP_STANDALONE_PACKAGE)) {
            Log.d(TAG, "Навигационное приложение запущено: " + AMAP_STANDALONE_PACKAGE);
            return AMAP_STANDALONE_PACKAGE;
        }
        
        // Если навигатор не запущен — возвращаем null
        return null;
    }
    
    /**
     * Проверяет, запущено ли приложение с указанным пакетом
     */
    private boolean isPackageRunning(String packageName) {
        try {
            ActivityManager activityManager = 
                (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            
            if (activityManager == null) {
                Log.w(TAG, "Служба ActivityManager недоступна");
                return false;
            }
            
            // Способ 1: список запущенных процессов
            List<ActivityManager.RunningAppProcessInfo> runningProcesses = 
                activityManager.getRunningAppProcesses();
            
            if (runningProcesses != null) {
                for (ActivityManager.RunningAppProcessInfo processInfo : runningProcesses) {
                    if (processInfo.processName != null && 
                        processInfo.processName.equals(packageName)) {
                        Log.d(TAG, "Приложение найдено в списке процессов: " + packageName);
                        return true;
                    }
                }
            }
            
            // Способ 2: список активных задач на переднем плане
            try {
                List<ActivityManager.RunningTaskInfo> runningTasks = 
                    activityManager.getRunningTasks(100);
                
                if (runningTasks != null) {
                    for (ActivityManager.RunningTaskInfo taskInfo : runningTasks) {
                        if (taskInfo.topActivity != null && 
                            taskInfo.topActivity.getPackageName() != null &&
                            taskInfo.topActivity.getPackageName().equals(packageName)) {
                            Log.d(TAG, "Приложение найдено в активных задачах: " + packageName);
                            return true;
                        }
                        
                        if (taskInfo.baseActivity != null && 
                            taskInfo.baseActivity.getPackageName() != null &&
                            taskInfo.baseActivity.getPackageName().equals(packageName)) {
                            Log.d(TAG, "Приложение найдено в базовом Activity: " + packageName);
                            return true;
                        }
                    }
                }
            } catch (SecurityException e) {
                Log.w(TAG, "Не удалось получить список задач: " + e.getMessage());
            }
            
            // Способ 3: проверка установки через PackageManager
            try {
                PackageManager pm = getPackageManager();
                pm.getPackageInfo(packageName, 0);
                Log.d(TAG, "Приложение установлено: " + packageName);
            } catch (PackageManager.NameNotFoundException e) {
                Log.d(TAG, "Приложение не установлено: " + packageName);
                return false;
            }
            
            Log.d(TAG, "Приложение не запущено: " + packageName);
            return false;
            
        } catch (SecurityException e) {
            Log.w(TAG, "Недостаточно прав: " + e.getMessage());
            return false;
        } catch (Exception e) {
            Log.e(TAG, "Ошибка проверки статуса приложения: " + e.getMessage());
            return false;
        }
    }
    
    /**
     * Инициализация обоев рабочего стола
     */
    private void initWallpaper() {
        // Создание ImageView обоев
        wallpaperImageView = new ImageView(this);
        wallpaperImageView.setLayoutParams(new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));
        wallpaperImageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        
        // Добавление ImageView на нижний слой контейнера
        desktopContainer.addView(wallpaperImageView, 0);

        // Слой GIF-обоев (поверх статических обоев, под затемнением)
        wallpaperGifView = new ImageView(this);
        wallpaperGifView.setLayoutParams(new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));
        wallpaperGifView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallpaperGifView.setVisibility(View.GONE);
        desktopContainer.addView(wallpaperGifView, 1);

        // Слой видео-обоев
        wallpaperVideoView = new VideoView(this);
        wallpaperVideoView.setLayoutParams(new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));
        wallpaperVideoView.setVisibility(View.GONE);
        // VideoView по умолчанию запрашивает AUDIOFOCUS_GAIN; при пересоздании Surface
        // это перехватывало бы фокус и ставило музыку на паузу. Отключаем аудиофокус для беззвучных обоев.
        // Полупрозрачная подложка поверх обоев для читаемости текста и иконок
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            wallpaperVideoView.setAudioFocusRequest(
                    android.media.AudioManager.AUDIOFOCUS_NONE);
        }
        desktopContainer.addView(wallpaperVideoView, 2);

        // как на светлых, так и на тёмных обоях
        // Загрузка и применение сохранённых обоев
        View scrim = new View(this);
        FrameLayout.LayoutParams scrimParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        );
        scrim.setLayoutParams(scrimParams);
        scrim.setBackgroundResource(R.drawable.wallpaper_scrim_layer);
        desktopContainer.addView(scrim, 3);

        // Подписка на смену обоев из настроек
        if (themeManager == null) {
            themeManager = new ThemeManager(this);
        }
        applyWallpaper();
        
        // Настройка распознавателя жестов
        registerWallpaperReceiver();
        
        // Настройка прослушивания жестов
        setupWallpaperGestureListener();
    }
    
    /**
     * Регистрация приёмника смены обоев
     */
    private void registerWallpaperReceiver() {
        if (wallpaperReceiver != null) {
            return;
        }
        wallpaperReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                applyWallpaper();
            }
        };
        IntentFilter filter = new IntentFilter(ThemeManager.ACTION_WALLPAPER_CHANGED);
        ContextCompat.registerReceiver(this, wallpaperReceiver, filter,
            ContextCompat.RECEIVER_NOT_EXPORTED);
    }
    
    /**
     * Применение текущих обоев
     *
     * Приоритет у пользовательских обоев из галереи, иначе — встроенные обои
     */
    private void applyWallpaper() {
        if (wallpaperImageView == null) {
            return;
        }
        if (themeManager == null) {
            themeManager = new ThemeManager(this);
        }

        // Приоритет живых обоев: зацикленное видео, GIF через Glide
        Uri dynamicUri = themeManager.getDynamicWallpaper();
        if (dynamicUri != null) {
            if (isGifWallpaper(dynamicUri)) {
                stopVideoWallpaper();
                if (wallpaperGifView != null) {
                    wallpaperGifView.setVisibility(View.VISIBLE);
                    Glide.with(this).load(dynamicUri).centerCrop().into(wallpaperGifView);
                }
            } else {
                if (wallpaperGifView != null) {
                    Glide.with(this).clear(wallpaperGifView);
                    wallpaperGifView.setVisibility(View.GONE);
                }
                playVideoWallpaper(dynamicUri);
            }
            return;
        }
        stopDynamicWallpaperLayers();

        Uri customUri = themeManager.getWallpaperUri();
        if (customUri != null) {
            currentWallpaperIndex = themeManager.getWallpaperIndex();
            Glide.with(this).load(customUri).centerCrop().into(wallpaperImageView);
            return;
        }
        
        currentWallpaperIndex = themeManager.getWallpaperIndex();
        Glide.with(this)
            .load(ThemeManager.getBuiltInWallpaperUri(currentWallpaperIndex))
            .centerCrop()
            .into(wallpaperImageView);
    }

    /** Проверяет, является ли файл живых обоев GIF-анимацией */
    private boolean isGifWallpaper(Uri uri) {
        String type = null;
        try {
            type = getContentResolver().getType(uri);
        } catch (Exception ignored) {
        }
        if (type != null) {
            return type.contains("gif");
        }
        String path = uri.getPath();
        return path != null && path.toLowerCase(Locale.ROOT).endsWith(".gif");
    }

    /** Запуск видеообоев: беззвучный цикл */
    private void playVideoWallpaper(Uri uri) {
        if (wallpaperVideoView == null) {
            return;
        }
        wallpaperVideoView.setVisibility(View.VISIBLE);
        wallpaperVideoView.setVideoURI(uri);
        wallpaperVideoView.setOnPreparedListener(mp -> {
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            wallpaperVideoView.start();
        });
    }

    /** Пауза и скрытие видеообоев */
    private void stopVideoWallpaper() {
        if (wallpaperVideoView == null) {
            return;
        }
        if (wallpaperVideoView.isPlaying()) {
            wallpaperVideoView.pause();
        }
        wallpaperVideoView.setVisibility(View.GONE);
    }

    /** Скрытие всех слоёв живых обоев при возврате к статическим */
    private void stopDynamicWallpaperLayers() {
        stopVideoWallpaper();
        if (wallpaperGifView != null) {
            Glide.with(this).clear(wallpaperGifView);
            wallpaperGifView.setVisibility(View.GONE);
        }
    }
    
    /**
     * Установка встроенных обоев с сохранением выбора
     */
    private void setWallpaper(int index) {
        if (index < 0 || index >= ThemeManager.BUILT_IN_WALLPAPERS.length) {
            return;
        }
        currentWallpaperIndex = index;
        if (themeManager == null) {
            themeManager = new ThemeManager(this);
        }
        // При ручном переключении встроенных обоев сбрасываем пользовательские и живые обои
        themeManager.clearDynamicWallpaper();
        themeManager.clearWallpaperUri();
        themeManager.setWallpaperIndex(index);
        applyWallpaper();
    }
    
    /**
     * Настройка свайпов влево/вправо для смены обоев
     */
    private void setupWallpaperGestureListener() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) {
                    return false;
                }
                
                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();
                
                // Проверка горизонтального свайпа
                if (Math.abs(diffX) > Math.abs(diffY) && Math.abs(diffX) > 100) {
                    if (diffX > 0) {
                        // Свайп вправо — предыдущие обои
                        previousWallpaper();
                    } else {
                        // Свайп влево — следующие обои
                        nextWallpaper();
                    }
                    return true;
                }
                return false;
            }
        });
        
        desktopContainer.setOnTouchListener((v, event) -> {
            return gestureDetector.onTouchEvent(event);
        });
    }
    
    /**
     * Переключение на следующие обои
     */
    private void nextWallpaper() {
        int count = ThemeManager.BUILT_IN_WALLPAPERS.length;
        currentWallpaperIndex = (currentWallpaperIndex + 1) % count;
        setWallpaper(currentWallpaperIndex);
        Toast.makeText(this, "Обои " + (currentWallpaperIndex + 1) + "/" + count, Toast.LENGTH_SHORT).show();
    }
    
    private void previousWallpaper() {
        int count = ThemeManager.BUILT_IN_WALLPAPERS.length;
        currentWallpaperIndex = (currentWallpaperIndex - 1 + count) % count;
        setWallpaper(currentWallpaperIndex);
        Toast.makeText(this, "Обои " + (currentWallpaperIndex + 1) + "/" + count, Toast.LENGTH_SHORT).show();
    }
    
    /**
     * Загрузка иконки из assets и установка в ImageView
     */
    /**
     * Загрузка иконок строки состояния из assets
     */
    private void loadStatusBarIcons() {
        // Иконка голосового ассистента цветная с градиентом — без монохромного окрашивания
        loadImageFromAssets("webui/img/statusbar/statusbar_intelligent_voice.png", imgVoiceAssistant);
        
        // Загрузка иконки Wi-Fi
        loadUiIcon("webui/img/statusbar/statusbar_wifi_4.png", imgWifi);
        
        // Загрузка иконки Bluetooth
        updateBluetoothIcon();
        
        // Загрузка иконки 4G
        loadUiIcon("webui/img/statusbar/statusbar_data_signal_level_4.png", img4gSignal);
        
        // Загрузка иконки видеорегистратора (DVR)
        updateDrivingRecorderIcon();
    }
    
    /**
     * Обновление иконки статуса Bluetooth
     */
    private void updateBluetoothIcon() {
        if (isBluetoothOn) {
            loadUiIcon("webui/img/statusbar/statusbar_bluetooth1.png", imgBluetooth);
        } else {
            loadUiIcon("webui/img/statusbar/statusbar_bluetooth0.png", imgBluetooth);
        }
    }
    
    /**
     * Обновление иконки статуса видеорегистратора (DVR)
     */
    private void updateDrivingRecorderIcon() {
        if (imgDrivingRecorder == null) {
            return;
        }
        loadUiIcon(isDrivingRecorderOn
                ? "webui/img/statusbar/statusbar_driving_recorder_1.png"
                : "webui/img/statusbar/statusbar_driving_recorder_0.png", imgDrivingRecorder);
        imgDrivingRecorder.setAlpha(isDrivingRecorderKnown ? 1f : 0.25f);
    }

    /**
     * Обновление статусов Wi-Fi / Bluetooth / 4G напрямую из системных служб
     */
    private void refreshSystemStatusIcons() {
        try {
            WifiManager wifiManager = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            isWifiOn = wifiManager != null && wifiManager.isWifiEnabled();
        } catch (Exception e) {
            Log.w(TAG, "Ошибка чтения статуса Wi-Fi: " + e.getMessage());
        }
        setStatusIconEnabled(imgWifi, isWifiOn);

        boolean bluetoothOn = false;
        try {
            BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bluetoothManager != null ? bluetoothManager.getAdapter() : null;
            bluetoothOn = adapter != null && adapter.getState() == BluetoothAdapter.STATE_ON;
        } catch (Exception e) {
            // На Android 12+ без BLUETOOTH_CONNECT читаем состояние из Settings
            try {
                bluetoothOn = Settings.Global.getInt(getContentResolver(), "bluetooth_on", 0) == 1;
            } catch (Exception ignored) {
            }
        }
        if (bluetoothOn != isBluetoothOn) {
            isBluetoothOn = bluetoothOn;
            updateBluetoothIcon();
        }
        if (imgBluetooth != null) {
            imgBluetooth.setAlpha(isBluetoothOn ? 1f : 0.35f);
        }

        is4gSignalOn = isMobileDataConnected();
        setStatusIconEnabled(img4gSignal, is4gSignalOn);
    }

    /**
     * Подключены ли мобильные данные: активная сотовая сеть по умолчанию считается подключённой
     */
    private boolean isMobileDataConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network network = cm.getActiveNetwork();
                NetworkCapabilities capabilities = network != null
                        ? cm.getNetworkCapabilities(network) : null;
                if (capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    return true;
                }
            }
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            return tm != null && tm.getDataState() == TelephonyManager.DATA_CONNECTED;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка чтения статуса мобильных данных: " + e.getMessage());
            return false;
        }
    }

    private void setStatusIconEnabled(ImageView icon, boolean enabled) {
        if (icon != null) {
            icon.setAlpha(enabled ? 1f : 0.3f);
        }
    }
    
    /**
     * Обновление индикатора передач (активная подсвечена зелёным, остальные серым)
     */
    private void updateGearDisplay() {
        boolean isNight = isNightMode();
        int activeGreen = isNight
            ? getResources().getColor(R.color.accent_green_dark, getTheme())
            : getResources().getColor(R.color.accent_green_light, getTheme());
        int dimmed = isNight
            ? getResources().getColor(R.color.gear_dim_dark, getTheme())
            : getResources().getColor(R.color.gear_dim_light, getTheme());

        textGearP.setTextColor(currentGear == 0 ? activeGreen : dimmed);
        textGearR.setTextColor(currentGear == 1 ? activeGreen : dimmed);
        textGearN.setTextColor(currentGear == 2 ? activeGreen : dimmed);
        textGearD.setTextColor(currentGear == 3 ? activeGreen : dimmed);
    }
    
    /**
     * Загружает изображение из assets и устанавливает в ImageView
     * @param assetPath путь внутри assets
     * @param imageView целевой ImageView
     */
    private void loadImageFromAssets(String assetPath, ImageView imageView) {
        if (imageView == null) {
            return;
        }
        
        try {
            InputStream inputStream = getAssets().open(assetPath);
            Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
            imageView.setImageBitmap(bitmap);
            // Сбрасываем прежний цветовой фильтр PorterDuff при переиспользовании ImageView
            imageView.clearColorFilter();
            inputStream.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * Загружает монохромную UI-иконку и окрашивает её под режим DayNight:
     * ночью остаётся белой, днём окрашивается в тёмный цвет для контраста.
     *
     * Исходные иконки выполнены в белом цвете и требуют тонирования PorterDuff.
     */
    private void loadUiIcon(String assetPath, ImageView imageView) {
        loadImageFromAssets(assetPath, imageView);
        if (imageView == null) {
            return;
        }
        boolean isNight = isNightMode();
        int tint = isNight
            ? getResources().getColor(R.color.icon_tint_dark, getTheme())
            : getResources().getColor(R.color.icon_tint_light, getTheme());
        imageView.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
    }

    /** Включена ли сейчас ночная (тёмная) тема */
    private boolean isNightMode() {
        return (getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private void initDefaultPinnedApps() {
        pinnedApps.add("com.android.settings");
        pinnedApps.add("com.android.browser");
        pinnedApps.add("com.android.gallery3d");
        pinnedApps.add("com.android.music");
        pinnedApps.add("com.android.camera2");
        pinnedApps.add("com.android.contacts");
        pinnedApps.add("com.android.calendar");
        pinnedApps.add("com.android.email");
    }

    private void loadInstalledApps() {
        AppCache.loadAsync(this, true, apps -> {
            if (isDestroyed() || isFinishing()) {
                return;
            }
            installedApps.clear();
            desktopIcons.clear();
            installedApps.addAll(apps);
            for (AppInfo appInfo : apps) {
                if (pinnedApps.contains(appInfo.packageName)) {
                    desktopIcons.add(appInfo);
                }
            }
            Collections.sort(desktopIcons, (a1, a2) -> a1.label.compareToIgnoreCase(a2.label));
            if (cardManager != null) {
                cardManager.setInstalledApps(installedApps);
            }
        });
    }

    private void displayDesktopIcons() {
        iconGrid.removeAllViews();

        int count = 0;
        int maxIcons = DESKTOP_COLUMNS * DESKTOP_ROWS;

        for (AppInfo appInfo : desktopIcons) {
            if (count >= maxIcons) break;

            View iconView = createIconView(appInfo);

            int row = count / DESKTOP_COLUMNS;
            int col = count % DESKTOP_COLUMNS;

            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.rowSpec = GridLayout.spec(row, 1, GridLayout.CENTER);
            params.columnSpec = GridLayout.spec(col, 1, GridLayout.CENTER);
            params.setGravity(Gravity.CENTER);
            params.bottomMargin = dpToPx(32);
            params.rightMargin = dpToPx(16);

            iconGrid.addView(iconView, params);
            count++;
        }
    }

    private View createIconView(final AppInfo appInfo) {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(Gravity.CENTER);
        container.setPadding(dpToPx(16), dpToPx(16), dpToPx(16), dpToPx(16));
        container.setBackgroundResource(R.drawable.icon_background_selector);

        ImageView iconView = new ImageView(this);
        iconView.setImageDrawable(appInfo.icon);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
            dpToPx(56), dpToPx(56)
        );
        iconView.setLayoutParams(iconParams);

        TextView labelView = new TextView(this);
        labelView.setText(appInfo.label);
        labelView.setTextSize(12);
        labelView.setTextColor(getResources().getColor(R.color.text_primary, getTheme()));
        labelView.setMaxLines(2);
        labelView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labelView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        labelParams.topMargin = dpToPx(8);
        labelView.setLayoutParams(labelParams);

        container.addView(iconView);
        container.addView(labelView);

        container.setOnClickListener(v -> launchApp(appInfo));
        container.setOnLongClickListener(v -> {
            showIconOptions(appInfo);
            return true;
        });

        return container;
    }

    private void launchApp(AppInfo appInfo) {
        if (appInfo.intent != null) {
            // В режиме PiP карты/музыки открываем приложение прямо в окне PiP, не разворачивая на весь экран
            if (openInCardPipIfNeeded(appInfo.packageName)) {
                addToRecentApps(appInfo);
                return;
            }
            startActivity(appInfo.intent);
            addToRecentApps(appInfo);
        }
    }

    /**
     * Если целевое приложение настроено на режим PiP (музыка/карта), открывает его в окне PiP
     *
     * @return true если обработано через PiP (обычный полноэкранный запуск не требуется)
     */
    public boolean openInCardPipIfNeeded(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        PipDisplayManager pip = PipDisplayManager.get();

        if (DesktopCardSettings.isMusicPipMode(this)
                && packageName.equals(DesktopCardSettings.getMusicPackage(this))) {
            int[] rect = getMusicPipRect();
            if (pip.show(this, packageName, rect[0], rect[1], rect[2], rect[3])) {
                appliedMusicPipPackage = packageName;
                refreshMusicButtonIcon();
                return true;
            }
            return false;
        }

        if (FloatingWindowManager.isMapPipMode(this)
                && packageName.equals(getMapPackage())) {
            boolean threeColumn = DesktopCardSettings.getLayoutMode(this)
                    == DesktopCardSettings.LAYOUT_THREE_COLUMN;
            int[] rect = getMapPipRect(threeColumn);
            if (pip.show(this, packageName, rect[0], rect[1], rect[2], rect[3])) {
                appliedMapPipPackage = packageName;
                refreshFloatingMapButtonIcon();
                return true;
            }
            return false;
        }
        return false;
    }

    /**
     * Открыть приложение в малом окне PiP
     */
    private void openInPip(String packageName) {
        if (openInCardPipIfNeeded(packageName)) {
            return;
        }
        PipDisplayManager.get().show(this, packageName);
    }

    private void showIconOptions(AppInfo appInfo) {
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(this);
        builder.setTitle(appInfo.label);
        builder.setItems(new String[]{"Открыть", "Открыть в окне (PiP)", "Убрать с рабочего стола"}, (dialog, which) -> {
            if (which == 0) {
                launchApp(appInfo);
            } else if (which == 1) {
                openInPip(appInfo.packageName);
            } else if (which == 2) {
                desktopIcons.remove(appInfo);
                displayDesktopIcons();
            }
        });
        builder.show();
    }

    private void addToRecentApps(AppInfo appInfo) {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    private void setupTimeUpdater() {
        handler = new Handler();
        timeUpdateRunnable = new Runnable() {
            @Override
            public void run() {
                updateTimeDisplay();
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(timeUpdateRunnable);
    }

    private void updateTimeDisplay() {
        SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());

        Date currentDate = new Date();
        if (textTimeOnly != null) {
            textTimeOnly.setText(timeFormat.format(currentDate));
        }

        if (textWidgetTime != null) {
            textWidgetTime.setText(timeFormat.format(currentDate));
        }
        if (textWidgetDate != null) {
            String dateText = buildWidgetDateText(currentDate);
            if (!dateText.contentEquals(textWidgetDate.getText())) {
                textWidgetDate.setText(dateText);
            }
        }
    }

    /** Форматирование даты виджета: 2 декабря, среда */
    private static String buildWidgetDateText(Date date) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("d MMMM, EEEE", new Locale("ru"));
        return dateFormat.format(date);
    }

    private void initWeatherWidget() {
        if (weatherManager == null) {
            weatherManager = new WeatherManager(this);
        }
        applyWeatherInfo(weatherManager.loadCached());
        weatherManager.fetchIfStale(WEATHER_REFRESH_INTERVAL_MS, this::applyWeatherInfo);
        weatherManager.startDrivingWeatherUpdates(this::applyWeatherInfo);
    }

    private void applyWeatherInfo(WeatherManager.WeatherInfo info) {
        if (textWeatherTemp == null) {
            return;
        }
        if (info == null) {
            if (textWeatherCity != null) {
                textWeatherCity.setText("Поиск...");
            }
            textWeatherTemp.setText("--°C");
            textWeatherDesc.setText("Нет данных");
            if (layoutWeatherForecast3d != null) {
                layoutWeatherForecast3d.setVisibility(View.GONE);
            }
            return;
        }
        if (textWeatherCity != null) {
            textWeatherCity.setText(info.city);
        }
        textWeatherDesc.setText(info.text);
        textWeatherTemp.setText(info.temp + "°C");
        if (imgWeatherIcon != null) {
            imgWeatherIcon.setImageResource(info.iconRes);
        }

        if (layoutWeatherForecast3d != null) {
            List<WeatherManager.DailyForecast> days = info.dailyForecasts;
            if (days != null && days.size() > 1) {
                layoutWeatherForecast3d.setVisibility(View.VISIBLE);
                for (int i = 0; i < 3; i++) {
                    int idx = i + 1;
                    View dayCard = fcDayCards[i];
                    if (dayCard == null) continue;
                    if (idx < days.size()) {
                        WeatherManager.DailyForecast df = days.get(idx);
                        dayCard.setVisibility(View.VISIBLE);
                        if (fcDateViews[i] != null) {
                            fcDateViews[i].setText(df.dateLabel != null ? df.dateLabel : "--.-- ---");
                        }
                        if (fcIconViews[i] != null) {
                            fcIconViews[i].setImageResource(df.iconRes);
                        }
                        if (fcTempViews[i] != null) {
                            fcTempViews[i].setText(WeatherForecastDialog.formatSignedTemp(df.tempMin)
                                    + ".." + WeatherForecastDialog.formatSignedTemp(df.tempMax) + "°");
                        }
                        if (fcCondViews[i] != null) {
                            fcCondViews[i].setText(df.text != null ? df.text : "");
                        }
                        if (fcPrecipViews[i] != null) {
                            fcPrecipViews[i].setText("Осадки: " + df.precipProbPct + "%");
                        }
                    } else {
                        dayCard.setVisibility(View.GONE);
                    }
                }
            } else {
                layoutWeatherForecast3d.setVisibility(View.GONE);
            }
        }

        cn.youth996.ui.scenarios.ScenarioEngine.get().onWeatherUpdated(this, info);
        updateTimeAndWeatherWidgetPosition();
    }

    /**
     * Вызов штатного голосового ассистента BYD (XiaoDi)
     * Используется встроенный broadcast вызова для стороннего лаунчера (прямой старт открывает настройки).
     */
    private void wakeVoiceAssistant() {
        Intent intent = new Intent("com.intent.action.StartVoice_From_Launcher");
        intent.setPackage("com.byd.autovoice");
        try {
            sendBroadcast(intent);
        } catch (Exception e) {
            Log.w("MainActivity", "Ошибка запуска голосового помощника", e);
        }
    }

    private void setupClickListeners() {
        // Кнопка голосового ассистента
        if (imgVoiceAssistant != null) {
            imgVoiceAssistant.setOnClickListener(v -> wakeVoiceAssistant());
        }
        
        // Область передач — нажатие немедленно обновляет состояние автомобиля
        View gearDisplay = findViewById(R.id.gear_display);
        if (gearDisplay != null) {
            gearDisplay.setOnClickListener(v -> refreshVehicleState());
        }

        if (statusBar != null) {
            statusBar.setOnLongClickListener(v -> {
                CardConfigDialogs.showStatusBarConfigDialog(this, null);
                return true;
            });
        }

        QuickControlOverlayManager.get().addSeatStateListener(seatStateListener);

        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    /**
     * Переключение отображения музыки:
     *   - Режим карточки: показать/скрыть music_player_card
     *   - Режим PiP музыки: показать/скрыть окно PiP музыки
     */
    private void toggleMusicVisibility() {
        String musicPackage = DesktopCardSettings.getMusicPackage(this);
        boolean musicPip = DesktopCardSettings.isMusicPipMode(this)
                && !musicPackage.isEmpty()
                && !musicPackage.equals(getPackageName());
        if (musicPip) {
            if (PipDisplayManager.get().isShowing(musicPackage)) {
                PipDisplayManager.get().hide(musicPackage);
                appliedMusicPipPackage = null;
            } else {
                int[] rect = getMusicPipRect();
                if (PipDisplayManager.get().show(this, musicPackage,
                        rect[0], rect[1], rect[2], rect[3])) {
                    appliedMusicPipPackage = musicPackage;
                }
            }
        } else {
            View card = findViewById(R.id.music_player_card);
            if (card != null) {
                musicCardHidden = card.getVisibility() == View.VISIBLE;
                card.setVisibility(musicCardHidden ? View.GONE : View.VISIBLE);
                updateTimeAndWeatherWidgetPosition();
                if (!musicCardHidden) {
                    applyMusicCardCustomize();
                }
            }
        }
        refreshMusicButtonIcon();
    }

    /**
     * Переключение отображения трансляции экрана:
     *   - Доступно в 3-колонном макете при источнике «Трансляция экрана телефона», иначе выводится подсказка
     *   - Показано -> скрыть карточку трансляции; скрыто -> показать снова
     */
    public void toggleCastVisibility() {
        boolean threeColumn = DesktopCardSettings.getLayoutMode(this)
                == DesktopCardSettings.LAYOUT_THREE_COLUMN;
        boolean castMode = threeColumn
                && DesktopCardSettings.getThirdColumnSource(this)
                == DesktopCardSettings.THIRD_SOURCE_CAST;
        if (!castMode) {
            Toast.makeText(this, "Переключитесь на 3 колонки и выберите «Трансляция» в настройках",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        CastDisplayManager cast = CastDisplayManager.get();
        if (cast.isShowing()) {
            cast.hide();
            castCardHidden = true;
            Toast.makeText(this, "Трансляция скрыта", Toast.LENGTH_SHORT).show();
        } else {
            int[] rect = getPipRect(THIRD_PIP_RECT);
            cast.attach(this, desktopContainer, () -> {
                DesktopCardSettings.setThirdColumnSource(this,
                        DesktopCardSettings.THIRD_SOURCE_APP);
                applyCardPipWindows();
            });
            cast.show(rect[0], rect[1], rect[2], rect[3]);
            castCardHidden = false;
            Toast.makeText(this, "Трансляция показана", Toast.LENGTH_SHORT).show();
        }
        refreshCastButtonIcon();
    }

    /**
     * Обновление иконки кнопки видимости трансляции:
     *   - Отображается -> иконка с перечёркиванием (нажать для скрытия)
     *   - Скрыто       -> обычная иконка (нажать для показа)
     */
    private void refreshCastButtonIcon() {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    private void refreshMusicButtonIcon() {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    // ==================== Живой предпросмотр настройки окна ====================

    /** Предпросмотр настройки окна: показать музыкальную карточку по текущим параметрам */
    public void applyMusicCardCustomizeLive() {
        View card = findViewById(R.id.music_player_card);
        if (card == null || DesktopCardSettings.isMusicPipMode(this)) return;
        musicCardHidden = false;
        card.setVisibility(View.VISIBLE);
        applyMusicCardCustomize();
        refreshMusicButtonIcon();
    }

    /** Предпросмотр настройки окна: переоткрыть плавающую карту по текущим параметрам */
    public void applyMapFloatCustomizeLive() {
        if (FloatingWindowManager.isAmapFloatShowing()) {
            FloatingWindowManager.hideAmapFloatMap(this);
        }
        FloatingWindowManager.showAmapFloatMap(this);
    }

    /** Предпросмотр настройки окна: обновить окно PiP по текущим параметрам */
    public void applyPipCustomizeLive() {
        applyCardPipWindows();
    }

    /** Переключить видимость окна «Техпанель BYD» с нижней панели или карточки */
    public void toggleTechPanelVisibility() {
        boolean nextVisible = !TechPanelWindowManager.get().isShowing();
        TechPanelPreferences.setVisible(this, nextVisible);
        applyTechPanelCustomizeLive();
    }

    /** Открыть окно «Техпанель BYD», если оно сейчас скрыто */
    public void openTechPanelIfHidden() {
        if (!TechPanelWindowManager.get().isShowing()) {
            TechPanelPreferences.setVisible(this, true);
        }
        applyTechPanelCustomizeLive();
    }

    /** Применить положение/размер и видимость окна «Техпанель BYD» в реальном времени */
    public void applyTechPanelCustomizeLive() {
        boolean threeColumn = DesktopCardSettings.getLayoutMode(this)
                == DesktopCardSettings.LAYOUT_THREE_COLUMN;
        boolean techThird = threeColumn
                && DesktopCardSettings.getThirdColumnSource(this)
                == DesktopCardSettings.THIRD_SOURCE_TECH;
        int[] fallbackRect = techThird ? getPipRect(THIRD_PIP_RECT) : null;
        if (TechPanelPreferences.isVisible(this)) {
            TechPanelWindowManager.get().showFromPrefs(fallbackRect);
        } else {
            TechPanelWindowManager.get().hide();
        }
        refreshTechPanelButtonIcon();
    }

    private void refreshTechPanelButtonIcon() {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    private void refreshSeatHeatingButtonIcon() {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    /** Завершение настройки окна: восстановить состояние видимости карточек/PiP */
    public void restoreDesktopWindowsAfterCustomize() {
        applyCardPipWindows();
        refreshMusicButtonIcon();
        refreshTechPanelButtonIcon();
    }

    private void refreshFloatingMapButtonIcon() {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    /**
     * Переключение окна PiP карты (действие кнопки карты на нижней панели в режиме PiP)
     *
     * Рендерит навигатор в VirtualDisplay + TextureView внутри рабочего стола,
     * может работать одновременно с окнами PiP других приложений.
     */
    private void toggleEmbeddedPipMap() {
        String mapPackage = getMapPackage();
        if (PipDisplayManager.get().isShowing(mapPackage)) {
            Log.i(TAG, "[PiP] Закрытие карты");
            PipDisplayManager.get().hide(mapPackage);
            appliedMapPipPackage = null;
            Toast.makeText(this, "Карта в окне закрыта", Toast.LENGTH_SHORT).show();
            refreshFloatingMapButtonIcon();
            return;
        }

        Log.i(TAG, "[PiP] Открытие карты");
        if (!cn.youth996.ui.core.FloatingWindowManager.isAmapInstalled(this)) {
            Toast.makeText(this, "Сначала установите приложение навигации", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean threeColumn = DesktopCardSettings.getLayoutMode(this)
                == DesktopCardSettings.LAYOUT_THREE_COLUMN;
        int[] rect = getMapPipRect(threeColumn);
        boolean shown = rect[2] > 0
                ? PipDisplayManager.get().show(this, mapPackage, rect[0], rect[1], rect[2], rect[3])
                : PipDisplayManager.get().show(this, mapPackage);
        if (shown) {
            appliedMapPipPackage = mapPackage;
            Toast.makeText(this, "Карта в окне открыта", Toast.LENGTH_SHORT).show();
        }
        refreshFloatingMapButtonIcon();
    }

    /**
     * Чтение состояния климата с автомобиля и обновление интерфейса (при недоступности текущее состояние сохраняется)
     */
    private void refreshAcStateFromCar() {
        AcCoreBridge.get().requestState(this, (success, message, state) -> {
            // Сразу после отправки команды чтение может вернуть старое значение — отбрасываем его
            if (System.currentTimeMillis() < acStateCooldownUntil) {
                return;
            }
            if (success && state != null) {
                applyAcState(state);
            }
        });
    }

    /**
     * Запуск опроса передач и запаса хода
     */
    private void startVehicleStatePolling() {
        if (handler == null || vehicleStatePolling) {
            return;
        }
        if (vehicleStatePollRunnable == null) {
            vehicleStatePollRunnable = new Runnable() {
                @Override
                public void run() {
                    if (!vehicleStatePolling) {
                        return;
                    }
                    refreshSystemStatusIcons();
                    refreshVehicleState();
                    // Состояние замков дверей возвращается вместе с VEHICLE по событиям от accore
                    // Состояние климата также опрашивается каждую секунду для синхронизации с кнопками салона
                    if (System.currentTimeMillis() >= acStateCooldownUntil) {
                        refreshAcStateFromCar();
                    }
                    if (handler != null) {
                        handler.postDelayed(this, VEHICLE_POLL_INTERVAL_MS);
                    }
                }
            };
        }
        vehicleStatePolling = true;
        handler.post(vehicleStatePollRunnable);
    }

    private void stopVehicleStatePolling() {
        vehicleStatePolling = false;
        if (handler != null && vehicleStatePollRunnable != null) {
            handler.removeCallbacks(vehicleStatePollRunnable);
        }
    }

    /**
     * Чтение передач / заряда / запаса хода автомобиля (при недоступности текущее состояние сохраняется)
     */
    private void refreshVehicleState() {
        AcCoreBridge.get().requestVehicleState(this, (success, state) -> {
            if (success && state != null) {
                applyVehicleState(state);
            }
        });
    }

    /**
     * Синхронизация передач и запаса хода в левой части строки состояния
     */
    private void applyVehicleState(AcCoreBridge.VehicleState state) {
        int displayGear = mapCarGearToDisplay(state.gear);
        if (displayGear >= 0 && displayGear != currentGear) {
            currentGear = displayGear;
            updateGearDisplay();
        }
        if (batteryView != null) {
            // Для электромобиля используем заряд и запас хода батареи; для ДВС/при отсутствии данных — уровень и запас хода топлива
            if (state.elecPercent >= 0) {
                batteryView.setBatteryLevel(state.elecPercent);
            } else if (state.fuelPercent >= 0) {
                batteryView.setBatteryLevel(state.fuelPercent);
            }
            if (state.elecRange >= 0) {
                batteryView.setRange(state.elecRange);
            } else if (state.fuelRange >= 0) {
                batteryView.setRange(state.fuelRange);
            }
        }
        // Статус DVR: приоритет — данные, ежесекундно приходящие от авто;
        // только при их отсутствии однократно читаем SDK напрямую (во избежание спама в логах)
        int dvr = state.dvr;
        if (dvr < 0 && !dvrDirectReadTried) {
            dvrDirectReadTried = true;
            dvr = CarSdkHelper.readDrivingRecorder(this);
        }
        if (dvr >= 0) {
            boolean recording = dvr != 0;
            if (!isDrivingRecorderKnown || recording != isDrivingRecorderOn) {
                isDrivingRecorderOn = recording;
                isDrivingRecorderKnown = true;
                updateDrivingRecorderIcon();
            } else {
                isDrivingRecorderKnown = true;
            }
        }
        if (cardManager != null) {
            // Давление в шинах: автомобиль отдаёт кПа, карточка отображает в барах
            if (state.tpFl >= 0 || state.tpFr >= 0 || state.tpRl >= 0 || state.tpRr >= 0) {
                cardManager.updateTirePressure(
                        state.tpFl >= 0 ? state.tpFl / 100f : -1f,
                        state.tpFr >= 0 ? state.tpFr / 100f : -1f,
                        state.tpRl >= 0 ? state.tpRl / 100f : -1f,
                        state.tpRr >= 0 ? state.tpRr / 100f : -1f);
            }
        }
        if (taskbarController != null) {
            taskbarController.applyVehicleState(state);
        }
    }

    /**
     * Значение передачи BYD -> индекс на рабочем столе (0=P, 1=R, 2=N, 3=D)
     * BYD：1=P 2=R 3=N 4=D 5=M 6=S
     */
    private int mapCarGearToDisplay(int gear) {
        switch (gear) {
            case 1:
                return 0;
            case 2:
                return 1;
            case 3:
                return 2;
            case 4:
            case 5:
            case 6:
                return 3;
            default:
                return -1;
        }
    }

    /**
     * Синхронизация полученного состояния климата с локальными полями и интерфейсом
     */
    private void applyAcState(AcCoreBridge.AcState state) {
        QuickControlOverlayManager.get().syncAcStateFromHost(state);
        if (taskbarController != null) {
            taskbarController.applyAcState(state);
        }
    }

    /**
     * Отправка команды климата на автомобиль и обновление интерфейса по результату
     */
    private void sendAcCommand(String key, int value) {
        // На время команды приостанавливаем опрос, чтобы старое состояние не перетёрло новый UI
        acStateCooldownUntil = System.currentTimeMillis() + 2500L;
        // Кнопка питания даёт мгновенный локальный отклик при задержке ответа автомобиля
        if ("power".equals(key) && taskbarController != null) {
            AcCoreBridge.AcState opt = new AcCoreBridge.AcState();
            opt.power = value != 0 ? 1 : 0;
            taskbarController.applyAcState(opt);
        }
        AcCoreBridge.get().setValue(this, key, value, (success, message, state) -> {
            if (!success) {
                Toast.makeText(this, "Ошибка климат-контроля: " + message, Toast.LENGTH_SHORT).show();
                refreshAcStateFromCar();
                return;
            }
            if (state != null) {
                applyAcState(state);
            } else {
                refreshAcStateFromCar();
            }
        });
    }

    private void showSettingsDialog() {
        SettingsDialogFragment settingsDialog = new SettingsDialogFragment();
        settingsDialog.show(getSupportFragmentManager(), "settings");
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    // ==================== Автосмена обоев ====================

    private final android.os.Handler wallpaperRotateHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable wallpaperRotateTask = new Runnable() {
        @Override
        public void run() {
            rotateWallpaper();
            scheduleWallpaperRotation();
        }
    };

    /** Перепланирует автосмену обоев по заданному интервалу (0 сек = выкл.) */
    public void scheduleWallpaperRotation() {
        wallpaperRotateHandler.removeCallbacks(wallpaperRotateTask);
        int seconds = new cn.youth996.ui.manager.ThemeManager(this).getWallpaperRotateSeconds();
        if (seconds > 0) {
            wallpaperRotateHandler.postDelayed(wallpaperRotateTask, seconds * 1000L);
        }
    }

    /** Переключает на следующие обои (по кругу: встроенные + локальные) */
    private void rotateWallpaper() {
        cn.youth996.ui.manager.ThemeManager themeManager =
                new cn.youth996.ui.manager.ThemeManager(this);
        int builtInCount = cn.youth996.ui.manager.ThemeManager.BUILT_IN_WALLPAPERS.length;
        java.util.List<android.net.Uri> customs = themeManager.getCustomWallpapers();
        int total = builtInCount + customs.size();
        if (total <= 1) {
            return;
        }

        android.net.Uri current = themeManager.getWallpaperUri();
        int position;
        if (current == null) {
            position = themeManager.getWallpaperIndex();
        } else {
            int index = customs.indexOf(current);
            position = index >= 0 ? builtInCount + index : 0;
        }

        int next = (position + 1) % total;
        if (next < builtInCount) {
            themeManager.clearWallpaperUri();
            themeManager.setWallpaperIndex(next);
        } else {
            themeManager.setWallpaper(customs.get(next - builtInCount));
        }
        cn.youth996.ui.manager.ThemeManager.notifyWallpaperChanged(this);
    }

    /** Показывает/скрывает строку состояния и навигацию стола согласно настройкам */
    private void applyBarVisibilitySettings() {
        android.content.SharedPreferences prefs =
                getSharedPreferences("system_settings", Context.MODE_PRIVATE);
        boolean showStatus = prefs.getBoolean("show_statusbar", true);
        if (statusBar != null) {
            statusBar.setVisibility(showStatus ? View.VISIBLE : View.GONE);
        }
        if (taskbarController != null) {
            taskbarController.rebuild();
        }
    }

    /** Применяет видимость элементов, прозрачность панелей и телеметрию BYD. */
    private void applyStatusBarConfig() {
        if (statusBarController != null) {
            statusBarController.applyConfig();
        }
        if (taskbarController != null) {
            taskbarController.rebuild();
        } else {
            StatusBarViewController.applyTaskbarBackground(taskbar);
        }
        View musicCard = findViewById(R.id.music_player_card);
        int cornerDp = cn.youth996.ui.core.FloatingWindowManager.isMusicCustomizeEnabled(this)
                ? cn.youth996.ui.core.FloatingWindowManager.getMusicCustomize(this).cornerDp
                : CardPreferences.getCardCornerRadiusDp(this);
        applyMusicCardAppearance(musicCard, cornerDp);
        if (musicPlayerManager != null) {
            musicPlayerManager.refreshIslandVisibility();
        }
        TechPanelWindowManager.get().refreshAppearance();
    }

    @Override
    protected void onResume() {
        super.onResume();
        launcherVisible = true;
        // Переключатели строки состояния и навигации управляют и столом, и глобальным оверлеем
        applyBarVisibilitySettings();
        applyStatusBarConfig();
        // При возврате на стол синхронизируем видимость и позицию виджетов из основных настроек
        applyDesktopWidgetSettings();
        // На рабочем столе скрываем глобальный оверлей; убеждаемся, что служба запущена, если включена
        cn.youth996.ui.service.GlobalBarService.setDesktopForeground(true);
        cn.youth996.ui.service.GlobalBarService.sync(this);
        hideSystemUI();
        updateTimeDisplay();
        // При возврате на стол возобновляем живые обои
        if (wallpaperVideoView != null && wallpaperVideoView.getVisibility() == View.VISIBLE) {
            wallpaperVideoView.start();
        }
        startVehicleStatePolling();
        startNavMonitor();
        scheduleWallpaperRotation();
        BydTelemetryManager.get().refreshSeatHeating(this);
        refreshSeatHeatingButtonIcon();
        if (weatherManager != null) {
            long refreshInterval = weatherManager.isVehicleMoving()
                    ? WeatherManager.DRIVING_REFRESH_INTERVAL_MS
                    : WEATHER_REFRESH_INTERVAL_MS;
            weatherManager.fetchIfStale(refreshInterval, this::applyWeatherInfo);
        }
        
        // При возврате на стол автоматически восстанавливаем плавающую карту, если она была включена
        cn.youth996.ui.core.FloatingWindowManager.resumeAmapFloatMap(this);
        // PiP карты/музыки: переподключаем вывод и возвращаем задачи с главного экрана на виртуальный
        PipDisplayManager.get().resumeAll(this);
        cn.youth996.ui.adb.AdbAuthorizationKeeper.ensureAccessibilityOnResume(this);

        handler.postDelayed(() -> {
            checkNotificationPermissionOnResume();
        }, 1000);
    }

    @Override
    protected void onPause() {
        launcherVisible = false;
        super.onPause();
        // При уходе со стола (переход в другое приложение) показываем глобальную панель
        cn.youth996.ui.service.GlobalBarService.setDesktopForeground(false);
        // При уходе со стола ставим видеообои на паузу для экономии ресурсов
        if (wallpaperVideoView != null && wallpaperVideoView.isPlaying()) {
            wallpaperVideoView.pause();
        }
        wallpaperRotateHandler.removeCallbacks(wallpaperRotateTask);
        stopVehicleStatePolling();
        // При переключении в другое приложение скрываем плавающую карту (с сохранением флага активности)
        cn.youth996.ui.core.FloatingWindowManager.pauseAmapFloatMap(this);
        if (!cn.youth996.ui.adb.AdbAuthorizationKeeper.isScreenInteractive(this)) {
            cn.youth996.ui.adb.AdbAuthorizationKeeper.onScreenOff(this);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Приостанавливаем вывод PiP только когда стол полностью не виден;
        // прозрачные Activity вроде меню приложений вызывают лишь onPause — PiP должен оставаться видимым.
        PipDisplayManager.get().pauseAll(this);
        if (!cn.youth996.ui.adb.AdbAuthorizationKeeper.isScreenInteractive(this)) {
            cn.youth996.ui.adb.AdbAuthorizationKeeper.onScreenOff(this);
        }
    }
    
    /**
     * Проверка разрешения слушателя уведомлений в onResume
     * Автоматическое переподключение после возврата из настроек или выдачи прав ADB
     */
    private void checkNotificationPermissionOnResume() {
        if (musicPlayerManager != null) {
            android.util.Log.i(TAG, "[Проверка разрешений] Проверка статуса доступа к уведомлениям...");
            
            NotificationMonitor monitor = getNotificationMonitor();
            if (monitor != null) {
                boolean hasPermission = monitor.checkNotificationListenerPermission();
                
                if (hasPermission) {
                    android.util.Log.i(TAG, "[Проверка разрешений] ✓ Разрешение предоставлено");
                    if (!monitor.isListeningForNotifications()) {
                        android.util.Log.i(TAG, "[Проверка разрешений] Перезапуск прослушивания...");
                        monitor.restartMonitoring();
                    }
                } else {
                    android.util.Log.w(TAG, "[Проверка разрешений] ✗ Разрешение не предоставлено, требуется выдача через ADB");
                }
            }
        }
    }
    
    /**
     * Возвращает экземпляр NotificationMonitor
     */
    private NotificationMonitor getNotificationMonitor() {
        if (musicPlayerManager != null) {
            return musicPlayerManager.getNotificationMonitor();
        }
        return null;
    }
    
    /**
     * Перезапуск слушателя музыки
     * Вызывается из SettingsSystemFragment после выдачи прав ADB
     */
    public void restartMusicMonitoring() {
        android.util.Log.i(TAG, "[Перезапуск музыки] Запуск перезапуска прослушивания музыки...");
        
        if (musicPlayerManager != null) {
            musicPlayerManager.restartListening();
            android.util.Log.i(TAG, "[Перезапуск музыки] ✓ Прослушивание музыки перезапущено");
        } else {
            android.util.Log.w(TAG, "[Перезапуск музыки] ✗ MusicPlayerManager не инициализирован");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (wallpaperReceiver != null) {
            unregisterReceiver(wallpaperReceiver);
            wallpaperReceiver = null;
        }
        if (desktopWidgetsReceiver != null) {
            unregisterReceiver(desktopWidgetsReceiver);
            desktopWidgetsReceiver = null;
        }
        if (packageChangeReceiver != null) {
            unregisterReceiver(packageChangeReceiver);
            packageChangeReceiver = null;
        }
        widgetHandler.removeCallbacks(timeWidgetAutoHideRunnable);
        // Освобождаем ресурсы только если текущий хост ещё актуален, чтобы старый экземпляр не убил новый PiP
        PipDisplayManager.get().detach(this);
        TechPanelWindowManager.get().detach(this);
        CastDisplayManager.get().hide();
        stopVehicleStatePolling();
        QuickControlOverlayManager.get().removeSeatStateListener(seatStateListener);
        BydTelemetryManager.get().removeListener(telemetryListener);
        if (instance == this && !BydTelemetryManager.get().hasListeners()) {
            BydTelemetryManager.get().stop();
        }
        if (handler != null && timeUpdateRunnable != null) {
            handler.removeCallbacks(timeUpdateRunnable);
        }
        if (weatherManager != null) {
            weatherManager.stopDrivingWeatherUpdates();
        }
        stopNavMonitor();
        instance = null;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null) {
            return;
        }
        String packageName = intent.getStringExtra(PipDisplayManager.EXTRA_PIP_PACKAGE);
        if (packageName != null) {
            getWindow().getDecorView().post(() -> openInPip(packageName));
        }
        String steeringAction = intent.getStringExtra(EXTRA_STEERING_ACTION);
        if (steeringAction != null) {
            getWindow().getDecorView().post(() -> handleSteeringShortcutAction(steeringAction, null));
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_TASKBAR_CONFIG, false)) {
            getWindow().getDecorView().post(() ->
                    CardConfigDialogs.showTaskbarConfigDialog(this, null));
        }
    }

    public boolean isLauncherVisible() {
        return launcherVisible && !isFinishing() && !isDestroyed();
    }

    public void handleSteeringShortcutAction(String action, String packageName) {
        if (action == null) {
            return;
        }
        switch (action) {
            case SteeringWheelKeyPreferences.ACTION_OPEN_PIP:
                if (packageName != null && !packageName.isEmpty()) {
                    openInPip(packageName);
                }
                break;
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_NAVI:
                toggleNavigatorWindow();
                break;
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_TECH:
                toggleTechPanelVisibility();
                break;
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_MUSIC_CARD:
                toggleMusicVisibility();
                break;
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_CLIMATE_POPUP:
                QuickControlOverlayManager.get().toggleClimate(this);
                break;
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_SEAT_HEATING_POPUP:
                QuickControlOverlayManager.get().toggleSeatHeating(this);
                break;
            default:
                break;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (QuickControlOverlayManager.get().handleFallbackKeyEvent(this, event)) {
            return true;
        }
        if (event != null) {
            int keyCode = event.getKeyCode();
            int action = event.getAction();
            SteeringWheelKeyPreferences.Binding binding =
                    SteeringWheelKeyPreferences.getBinding(this, keyCode);
            if (action == KeyEvent.ACTION_DOWN) {
                if (binding != null && !YouthAccessibilityService.wasKeyRecentlyConsumed(keyCode)) {
                    if (event.getRepeatCount() == 0) {
                        fallbackSteeringDownKeys.add(keyCode);
                        long now = SystemClock.uptimeMillis();
                        long prev = fallbackSteeringLastExecMs.get(keyCode, 0L);
                        if (now - prev >= 350L) {
                            fallbackSteeringLastExecMs.put(keyCode, now);
                            SteeringWheelActionExecutor.executeForFallback(this, binding);
                        }
                    }
                    return true;
                }
            } else if (action == KeyEvent.ACTION_UP) {
                if (fallbackSteeringDownKeys.remove(keyCode)) {
                    return true;
                }
            } else if (fallbackSteeringDownKeys.contains(keyCode)) {
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void toggleNavigatorWindow() {
        if (cn.youth996.ui.core.FloatingWindowManager.isMapPipMode(this)) {
            toggleEmbeddedPipMap();
        } else if (cn.youth996.ui.core.FloatingWindowManager.isAmapFloatShowing()) {
            Log.i(TAG, "[Плавающая карта] Закрытие");
            cn.youth996.ui.core.FloatingWindowManager.hideAmapFloatMap(this);
            Toast.makeText(this, "Плавающая карта закрыта", Toast.LENGTH_SHORT).show();
        } else {
            Log.i(TAG, "[Плавающая карта] Открытие");
            if (!cn.youth996.ui.core.FloatingWindowManager.isAmapInstalled(this)) {
                Log.w(TAG, "[Плавающая карта] Навигатор не установлен");
                Toast.makeText(this, "Сначала установите приложение навигации", Toast.LENGTH_SHORT).show();
                return;
            }
            cn.youth996.ui.core.FloatingWindowManager.showAmapFloatMap(this);
            Toast.makeText(this, "Плавающая карта открыта", Toast.LENGTH_SHORT).show();
        }
        refreshFloatingMapButtonIcon();
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    public static MainActivity getInstance() {
        return instance;
    }
}
