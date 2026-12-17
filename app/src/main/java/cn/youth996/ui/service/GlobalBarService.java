package cn.youth996.ui.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import cn.youth996.ui.R;
import cn.youth996.ui.adb.AdbEnhancedClient;
import cn.youth996.ui.carcontrol.AcCoreBridge;
import cn.youth996.ui.carcontrol.CarSdkHelper;
import cn.youth996.ui.core.DesktopCardSettings;
import cn.youth996.ui.core.CastDisplayManager;
import cn.youth996.ui.core.FloatingWindowManager;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.StatusBarPreferences;
import cn.youth996.ui.core.StatusBarViewController;
import cn.youth996.ui.core.TaskbarController;
import cn.youth996.ui.core.TechPanelWindowManager;
import cn.youth996.ui.core.YouthAccessibilityService;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.ui.AppDrawerActivity;
import cn.youth996.ui.view.BatteryView;

/**
 * Служба глобальных верхней строки состояния и нижней панели (поверх всех приложений).
 *
 * Рисуется через TYPE_APPLICATION_OVERLAY поверх других приложений:
 * - Глобальная строка состояния: переиспользует view_status_bar.xml
 * - Глобальная нижняя панель: переиспользует view_taskbar.xml
 *
 * Управляется общими с настройками флагами show_statusbar / show_navbar.
 * Автоматически скрывается, когда сам лаунчер находится на переднем плане.
 */
public class GlobalBarService extends Service {

    private static final String TAG = "GlobalBarService";
    public static final String PREFS_NAME = "system_settings";
    public static final String KEY_SHOW_STATUSBAR = "show_statusbar";
    public static final String KEY_SHOW_NAVBAR = "show_navbar";

    private static final String ACTION_REFRESH = "cn.youth996.ui.action.REFRESH_GLOBAL_BARS";
    private static final int NOTIFICATION_ID = 1001;
    private static final String CHANNEL_ID = "global_bar";

    /** Интервал обновления времени и системного статуса */
    private static final long STATUS_REFRESH_INTERVAL = 15000L;
    /** Интервал обновления данных автомобиля (передача / запас хода / DVR) */
    private static final long VEHICLE_REFRESH_INTERVAL = 5000L;
    /** Интервал обновления состояния климата */
    private static final long AC_REFRESH_INTERVAL = 2000L;

    private static final int MIN_TEMP = 17;
    private static final int MAX_TEMP = 33;

    /** Глобальная политика иммерсивности: скрытие штатных системных баров авто */
    private static final String SETTING_POLICY_CONTROL = "policy_control";
    private static final String POLICY_IMMERSIVE_FULL = "immersive.full=*";
    private static final String POLICY_RESET = "null*";

    private static volatile boolean desktopForeground = true;
    private static GlobalBarService instance;

    private WindowManager windowManager;
    private Handler handler;
    private View statusBarView;
    private View navBarView;
    private boolean statusBarAdded;
    private boolean navBarAdded;

    // ==================== Элементы строки состояния ====================
    private ImageView imgWifi;
    private ImageView imgBluetooth;
    private ImageView img4gSignal;
    private ImageView imgDrivingRecorder;
    private TextView textTime;
    private BatteryView batteryView;
    private StatusBarViewController statusBarController;
    private TaskbarController taskbarController;
    private View islandContainer;
    private ImageView imgIslandWave;
    private TextView textIslandTitle;
    private TextView textIslandLyric;
    private Bitmap waveIdleFrame;
    private Bitmap[] waveFrames;
    private int waveFrameIndex = 0;
    private Runnable waveAnimRunnable;
    private String islandTrackTitle = "";
    private String islandTrackArtist = "";
    private String islandCurrentLyric = "";
    private boolean islandPlaying = false;

    private final BydTelemetryManager.TelemetryListener telemetryListener = (snapshot, changedField) -> {
        if (statusBarController != null) {
            statusBarController.updateTelemetry(snapshot);
        }
        if (taskbarController != null) {
            taskbarController.applyTelemetry(snapshot);
        }
        cn.youth996.ui.adb.AdbAuthorizationKeeper.onTelemetryUpdate(this, snapshot);
    };

    private final MediaNotificationListenerService.OnMediaInfoListener overlayMediaListener =
            (pkg, title, artist, albumArt, playing) -> {
                if (handler == null) return;
                handler.post(() -> {
                    islandTrackTitle = title != null ? title : "";
                    islandTrackArtist = artist != null ? artist : "";
                    islandPlaying = playing;
                    updateOverlayIslandUi();
                });
            };

    private final MediaNotificationListenerService.OnLyricsUpdateListener overlayLyricsListener =
            (lyrics, index) -> {
                if (handler == null) return;
                handler.post(() -> {
                    if (lyrics == null || lyrics.isEmpty()) {
                        islandCurrentLyric = "";
                    } else {
                        int idx = Math.max(0, Math.min(index, lyrics.size() - 1));
                        islandCurrentLyric = lyrics.get(idx) != null ? lyrics.get(idx) : "";
                    }
                    updateOverlayIslandUi();
                });
            };

    private boolean isBluetoothOn;
    private boolean isDrivingRecorderOn;
    private boolean isDrivingRecorderKnown;
    /** Было ли выполнено прямое чтение SDK (во избежание спама в логах при опросе) */
    private boolean dvrDirectReadTried;
    private int currentGear = -1;

    private final QuickControlOverlayManager.SeatStateListener seatStateListener =
            (driverStage, passengerStage) -> {
                if (taskbarController != null) {
                    taskbarController.refreshDynamicIcons();
                }
            };

    private long acCooldownUntil = 0L;

    private final Runnable statusTicker = new Runnable() {
        @Override
        public void run() {
            if (!statusBarAdded) {
                return;
            }
            updateTimeText();
            refreshSystemIcons();
            handler.postDelayed(this, STATUS_REFRESH_INTERVAL);
        }
    };

    private final Runnable vehicleTicker = new Runnable() {
        @Override
        public void run() {
            if (!statusBarAdded) {
                return;
            }
            refreshVehicleState();
            handler.postDelayed(this, VEHICLE_REFRESH_INTERVAL);
        }
    };

    private final Runnable acTicker = new Runnable() {
        @Override
        public void run() {
            if (!navBarAdded) {
                return;
            }
            refreshAcState();
            handler.postDelayed(this, AC_REFRESH_INTERVAL);
        }
    };

    /** Запуск / остановка службы согласно состоянию переключателей */
    public static void sync(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean showStatus = prefs.getBoolean(KEY_SHOW_STATUSBAR, true);
        boolean showNav = prefs.getBoolean(KEY_SHOW_NAVBAR, true);
        Intent intent = new Intent(context, GlobalBarService.class);
        if (!showStatus && !showNav) {
            context.stopService(intent);
            return;
        }
        intent.setAction(ACTION_REFRESH);
        try {
            ContextCompat.startForegroundService(context, intent);
        } catch (Exception e) {
            Log.e(TAG, "Ошибка запуска службы глобальной панели: " + e.getMessage());
        }
    }

    /** Обновляет конфигурацию верхней/нижней панели (видимость иконок, прозрачность и телеметрию) поверх приложений. */
    public static void refreshStatusBarConfig() {
        GlobalBarService service = instance;
        if (service != null && service.handler != null) {
            service.handler.post(() -> {
                if (service.statusBarAdded && service.statusBarController != null) {
                    service.statusBarController.applyConfig();
                    service.updateOverlayIslandUi();
                }
                if (service.navBarAdded && service.taskbarController != null) {
                    service.taskbarController.rebuild();
                }
            });
        }
    }

    /** Находится ли лаунчер на переднем плане (скрывает глобальные бары на рабочем столе) */
    public static void setDesktopForeground(boolean foreground) {
        desktopForeground = foreground;
        GlobalBarService service = instance;
        if (service != null) {
            service.handler.post(service::updateBars);
        }
    }

    /** Внешняя команда управления глобальной панелью и всплывающими окнами */
    public static boolean runCommand(String command) {
        GlobalBarService service = instance;
        if (service == null || command == null) {
            return false;
        }
        switch (command) {
            case "climate":
                service.handler.post(() -> QuickControlOverlayManager.get().toggleClimate(service));
                return true;
            case "seat_heating":
                service.handler.post(() -> QuickControlOverlayManager.get().toggleSeatHeating(service));
                return true;
            case "map":
                service.handler.post(service::toggleFloatingMap);
                return true;
            case "tech":
                service.handler.post(service::toggleTechPanel);
                return true;
            case "music":
                service.handler.post(service::openMusicApp);
                return true;
            case "cast":
                service.handler.post(service::toggleCast);
                return true;
            case "apps":
                service.handler.post(service::openAppDrawer);
                return true;
            case "desktop":
            case "home":
                service.handler.post(service::handleHome);
                return true;
            case "back":
                service.handler.post(service::handleBack);
                return true;
            case "recents":
                service.handler.post(service::handleRecents);
                return true;
            default:
                return false;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        handler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForegroundCompat();
        cn.youth996.ui.scenarios.ScenarioEngine.get().init(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean anyEnabled = isAnyBarEnabled();
        applySystemBarsHidden(anyEnabled);
        updateBars();
        return START_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        removeStatusBar();
        removeNavBar();
        BydTelemetryManager.get().removeListener(telemetryListener);
        QuickControlOverlayManager.get().removeSeatStateListener(seatStateListener);
        if (!BydTelemetryManager.get().hasListeners()) {
            BydTelemetryManager.get().stop();
        }
        // Когда оба переключателя выключены — восстанавливаем штатные системные бары
        if (!isAnyBarEnabled()) {
            applySystemBarsHidden(false);
            QuickControlOverlayManager.get().hideAll();
        }
        handler.removeCallbacksAndMessages(null);
        instance = null;
        super.onDestroy();
    }

    private boolean isAnyBarEnabled() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return prefs.getBoolean(KEY_SHOW_STATUSBAR, true)
                || prefs.getBoolean(KEY_SHOW_NAVBAR, true);
    }

    /** Скрытие / восстановление штатных системных баров через policy_control */
    private void applySystemBarsHidden(boolean hidden) {
        try {
            // Без разрешения SYSTEM_ALERT_WINDOW не скрываем штатную строку, иначе пользователь останется без баров
            boolean shouldHide = hidden && Settings.canDrawOverlays(this);
            String desired = shouldHide ? POLICY_IMMERSIVE_FULL : POLICY_RESET;
            String current = Settings.Global.getString(
                    getContentResolver(), SETTING_POLICY_CONTROL);
            if (!desired.equals(current)) {
                Settings.Global.putString(getContentResolver(), SETTING_POLICY_CONTROL, desired);
                Log.i(TAG, "Политика системных панелей: " + current + " -> " + desired);
            }
            if (shouldHide) {
                // Отключаем всплывающее подтверждение «Проведите для выхода из полноэкранного режима»
                Settings.Secure.putString(getContentResolver(),
                        "immersive_mode_confirmations", "confirmed");
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка настройки policy_control: " + e.getMessage());
        }
    }

    private void startForegroundCompat() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification notification;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Глобальные панели", NotificationManager.IMPORTANCE_MIN);
            channel.setDescription("Отображение строки состояния и панели навигации поверх приложений");
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
            notification = new Notification.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_youth)
                    .setContentTitle("OceanLauncher")
                    .setContentText("Глобальная панель состояния и навигации активна")
                    .setOngoing(true)
                    .build();
        } else {
            notification = new Notification.Builder(this)
                    .setSmallIcon(R.drawable.ic_stat_youth)
                    .setContentTitle("OceanLauncher")
                    .setContentText("Глобальная панель состояния и навигации активна")
                    .setOngoing(true)
                    .build();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateBars() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        boolean wantStatus = prefs.getBoolean(KEY_SHOW_STATUSBAR, true) && !desktopForeground;
        boolean wantNav = prefs.getBoolean(KEY_SHOW_NAVBAR, true) && !desktopForeground;

        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Нет разрешения поверх других окон, глобальные панели скрыты");
            removeStatusBar();
            removeNavBar();
            return;
        }

        if (wantStatus) {
            addStatusBar();
        } else {
            removeStatusBar();
        }

        if (wantNav) {
            addNavBar();
        } else {
            removeNavBar();
        }
    }

    // ==================== Глобальная строка состояния ====================

    private void addStatusBar() {
        if (statusBarAdded) {
            updateTimeText();
            return;
        }
        try {
            statusBarView = LayoutInflater.from(this)
                    .inflate(R.layout.view_status_bar, null);
            bindStatusBarViews(statusBarView);

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    dp(28),
                    overlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            windowManager.addView(statusBarView, params);
            statusBarAdded = true;

            updateTimeText();
            refreshSystemIcons();
            refreshVehicleState();
            BydTelemetryManager.get().addListener(telemetryListener);
            BydTelemetryManager.get().start(this);
            MediaNotificationListenerService.addMediaObserver(overlayMediaListener);
            MediaNotificationListenerService.addLyricsObserver(overlayLyricsListener);
            syncOverlayIslandFromService();

            handler.removeCallbacks(statusTicker);
            handler.removeCallbacks(vehicleTicker);
            handler.postDelayed(statusTicker, STATUS_REFRESH_INTERVAL);
            handler.postDelayed(vehicleTicker, VEHICLE_REFRESH_INTERVAL);
            Log.i(TAG, "Глобальная строка состояния показана");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка показа глобальной строки состояния: " + e.getMessage());
        }
    }

    private void removeStatusBar() {
        handler.removeCallbacks(statusTicker);
        handler.removeCallbacks(vehicleTicker);
        stopOverlayWaveAnimation();
        MediaNotificationListenerService.removeMediaObserver(overlayMediaListener);
        MediaNotificationListenerService.removeLyricsObserver(overlayLyricsListener);
        if (!navBarAdded) {
            BydTelemetryManager.get().removeListener(telemetryListener);
        }
        statusBarController = null;
        if (!statusBarAdded || statusBarView == null) {
            return;
        }
        try {
            windowManager.removeView(statusBarView);
        } catch (Exception ignored) {
        }
        statusBarView = null;
        statusBarAdded = false;
        imgWifi = null;
        imgBluetooth = null;
        img4gSignal = null;
        imgDrivingRecorder = null;
        textTime = null;
        batteryView = null;
        islandContainer = null;
        imgIslandWave = null;
        textIslandTitle = null;
        textIslandLyric = null;
    }

    /** Привязка общих элементов строки состояния */
    private void bindStatusBarViews(View root) {
        textTime = root.findViewById(R.id.text_time_only);
        imgWifi = root.findViewById(R.id.img_wifi);
        imgBluetooth = root.findViewById(R.id.img_bluetooth);
        img4gSignal = root.findViewById(R.id.img_4g_signal);
        imgDrivingRecorder = root.findViewById(R.id.img_driving_recorder);
        batteryView = root.findViewById(R.id.battery_view);

        islandContainer = root.findViewById(R.id.island_lyric_container);
        imgIslandWave = root.findViewById(R.id.img_island_wave);
        textIslandTitle = root.findViewById(R.id.text_island_title);
        textIslandLyric = root.findViewById(R.id.text_island_lyric);
        if (textIslandLyric != null) {
            textIslandLyric.setSelected(true);
        }
        loadOverlayWaveFrames();

        // Иконка голосового ассистента цветная с градиентом — без монохромного окрашивания
        ImageView voiceIcon = root.findViewById(R.id.img_voice_assistant);
        if (voiceIcon != null) {
            Bitmap voiceBitmap = loadAsset("webui/img/statusbar/statusbar_intelligent_voice.png");
            if (voiceBitmap != null) {
                voiceIcon.setImageBitmap(voiceBitmap);
                voiceIcon.clearColorFilter();
            }
            voiceIcon.setOnClickListener(v -> wakeVoiceAssistant());
        }
        setTintedIcon(imgWifi, "webui/img/statusbar/statusbar_wifi_4.png");
        setTintedIcon(img4gSignal, "webui/img/statusbar/statusbar_data_signal_level_4.png");
        updateDrivingRecorderIcon();

        statusBarController = new StatusBarViewController(root, true);
        statusBarController.applyConfig();
    }

    private void loadOverlayWaveFrames() {
        if (waveIdleFrame != null && waveFrames != null) {
            if (imgIslandWave != null) {
                imgIslandWave.setImageBitmap(waveIdleFrame);
            }
            return;
        }
        waveIdleFrame = loadAsset("webui/img/island/Y1.png");
        waveFrames = new Bitmap[5];
        for (int i = 0; i < waveFrames.length; i++) {
            waveFrames[i] = loadAsset("webui/img/island/Y" + (11 + i) + ".png");
        }
        if (imgIslandWave != null && waveIdleFrame != null) {
            imgIslandWave.setImageBitmap(waveIdleFrame);
        }
    }

    private void syncOverlayIslandFromService() {
        MediaNotificationListenerService mediaService = MediaNotificationListenerService.getInstance();
        if (mediaService != null) {
            String pkg = mediaService.getCurrentPackage();
            if (pkg != null && !pkg.isEmpty()) {
                islandTrackTitle = mediaService.getCurrentTitle() != null ? mediaService.getCurrentTitle() : "";
                islandTrackArtist = mediaService.getCurrentArtist() != null ? mediaService.getCurrentArtist() : "";
                islandCurrentLyric = mediaService.getCurrentLyricText() != null ? mediaService.getCurrentLyricText() : "";
                islandPlaying = mediaService.isPlaying();
            }
        }
        updateOverlayIslandUi();
    }

    private void updateOverlayIslandUi() {
        if (!statusBarAdded || islandContainer == null) {
            return;
        }
        boolean showSetting = StatusBarPreferences.isShowIsland(this);
        boolean hasTitle = islandTrackTitle != null && !islandTrackTitle.isEmpty();
        String secondary = (islandCurrentLyric != null && !islandCurrentLyric.isEmpty())
                ? islandCurrentLyric
                : (hasTitle && islandTrackArtist != null ? islandTrackArtist : "");

        if (textIslandTitle != null) {
            CharSequence old = textIslandTitle.getText();
            if (old == null || !old.toString().equals(islandTrackTitle)) {
                textIslandTitle.setText(islandTrackTitle);
            }
        }
        if (textIslandLyric != null) {
            CharSequence old = textIslandLyric.getText();
            if (old == null || !old.toString().equals(secondary)) {
                textIslandLyric.setText(secondary);
            }
            int lyricVis = secondary.isEmpty() ? View.GONE : View.VISIBLE;
            if (textIslandLyric.getVisibility() != lyricVis) {
                textIslandLyric.setVisibility(lyricVis);
            }
            if (lyricVis == View.VISIBLE) {
                textIslandLyric.setSelected(true);
            }
        }

        boolean showNow = showSetting && (hasTitle || !secondary.isEmpty());
        islandContainer.setVisibility(showNow ? View.VISIBLE : View.GONE);
        if (statusBarController != null) {
            statusBarController.refreshLeftGroupLayout();
        }
        if (showNow && islandPlaying) {
            startOverlayWaveAnimation();
        } else {
            stopOverlayWaveAnimation();
        }
    }

    private void startOverlayWaveAnimation() {
        if (imgIslandWave == null || waveFrames == null || waveAnimRunnable != null) {
            return;
        }
        waveAnimRunnable = new Runnable() {
            @Override
            public void run() {
                if (imgIslandWave != null && waveFrames != null && waveFrames[waveFrameIndex] != null) {
                    imgIslandWave.setImageBitmap(waveFrames[waveFrameIndex]);
                }
                waveFrameIndex = (waveFrameIndex + 1) % waveFrames.length;
                handler.postDelayed(this, 150);
            }
        };
        handler.post(waveAnimRunnable);
    }

    private void stopOverlayWaveAnimation() {
        if (waveAnimRunnable != null && handler != null) {
            handler.removeCallbacks(waveAnimRunnable);
            waveAnimRunnable = null;
        }
        waveFrameIndex = 0;
        if (imgIslandWave != null && waveIdleFrame != null) {
            imgIslandWave.setImageBitmap(waveIdleFrame);
        }
    }

    // ==================== Глобальная нижняя панель ====================

    private void addNavBar() {
        if (navBarAdded) {
            return;
        }
        try {
            navBarView = LayoutInflater.from(this)
                    .inflate(R.layout.view_taskbar, null);
            bindTaskbar(navBarView);

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    dp(48),
                    overlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.BOTTOM | Gravity.START;
            windowManager.addView(navBarView, params);
            navBarAdded = true;

            applyAcState(null);
            refreshAcState();
            QuickControlOverlayManager.get().addSeatStateListener(seatStateListener);
            BydTelemetryManager.get().addListener(telemetryListener);
            BydTelemetryManager.get().start(this);
            BydTelemetryManager.get().refreshSeatHeating(this);
            handler.removeCallbacks(acTicker);
            handler.postDelayed(acTicker, AC_REFRESH_INTERVAL);
            Log.i(TAG, "Глобальная панель навигации показана");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка показа глобальной панели навигации: " + e.getMessage());
        }
    }

    private void removeNavBar() {
        handler.removeCallbacks(acTicker);
        QuickControlOverlayManager.get().removeSeatStateListener(seatStateListener);
        if (!statusBarAdded) {
            BydTelemetryManager.get().removeListener(telemetryListener);
        }
        taskbarController = null;
        if (!navBarAdded || navBarView == null) {
            return;
        }
        try {
            windowManager.removeView(navBarView);
        } catch (Exception ignored) {
        }
        navBarView = null;
        navBarAdded = false;
    }

    /** Привязка общих элементов и действий нижней панели */
    private void bindTaskbar(View root) {
        taskbarController = new TaskbarController(this, root, new TaskbarController.Host() {
            @Override
            public boolean isNightMode() {
                return GlobalBarService.this.isNightMode();
            }

            @Override
            public boolean isNavGroupVisible() {
                return true;
            }

            @Override
            public void onBack() {
                handleBack();
            }

            @Override
            public void onHome() {
                handleHome();
            }

            @Override
            public void onRecents() {
                handleRecents();
            }

            @Override
            public void onToggleFloatingMap() {
                toggleFloatingMap();
            }

            @Override
            public boolean isFloatingMapActive() {
                return FloatingWindowManager.isAmapFloatShowing();
            }

            @Override
            public void onToggleCast() {
                toggleCast();
            }

            @Override
            public boolean isCastActive() {
                return CastDisplayManager.get().isShowing();
            }

            @Override
            public void onToggleMusic() {
                openMusicApp();
            }

            @Override
            public boolean isMusicActive() {
                return false;
            }

            @Override
            public void onToggleTechPanel() {
                toggleTechPanel();
            }

            @Override
            public boolean isTechPanelActive() {
                return TechPanelWindowManager.get().isShowing();
            }

            @Override
            public void onOpenSettings() {
                openDesktop();
            }

            @Override
            public void onOpenApps() {
                openAppDrawer();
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
                openTaskbarConfigFromOverlay();
            }
        }, true);
        taskbarController.rebuild();
    }

    private void openTaskbarConfigFromOverlay() {
        try {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.putExtra(MainActivity.EXTRA_OPEN_TASKBAR_CONFIG, true);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Ошибка открытия настроек нижней панели: " + e.getMessage());
        }
    }

    private void handleBack() {
        if (!YouthAccessibilityService.performBack()) {
            runAdbKeyEvent(4);
        }
    }

    private void handleHome() {
        openDesktop();
    }

    private void handleRecents() {
        if (!YouthAccessibilityService.openRecents()) {
            runAdbKeyEvent(187);
        }
    }

    private void openDesktop() {
        try {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Ошибка открытия рабочего стола: " + e.getMessage());
        }
    }

    private void openAppDrawer() {
        try {
            Intent intent = new Intent(this, AppDrawerActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Ошибка открытия списка приложений: " + e.getMessage());
        }
    }

    private void openMusicApp() {
        try {
            String pkg = DesktopCardSettings.getMusicPackage(this);
            if (pkg != null && !pkg.isEmpty() && !pkg.equals(getPackageName())) {
                Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return;
                }
            }
            String[] belarusPlayers = {
                    "ru.yandex.music",
                    "com.badmanners2",
                    "com.badmanners.murglar",
                    "com.vkontakte.android",
                    "com.vk.music",
                    "com.spotify.music",
                    "ru.mts.music",
                    "com.zvuk.open",
                    "com.maxmpz.audioplayer",
                    "com.aimp.player",
                    "org.videolan.vlc"
            };
            for (String candidate : belarusPlayers) {
                Intent intent = getPackageManager().getLaunchIntentForPackage(candidate);
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return;
                }
            }
            openDesktop();
        } catch (Exception e) {
            Log.e(TAG, "Ошибка открытия музыкального приложения: " + e.getMessage());
        }
    }

    private void toggleFloatingMap() {
        try {
            if (FloatingWindowManager.isAmapFloatShowing()) {
                FloatingWindowManager.hideAmapFloatMap(this);
                toast("Плавающая карта скрыта");
            } else if (!FloatingWindowManager.isAmapInstalled(this)) {
                toast("Установите навигационное приложение");
                return;
            } else {
                FloatingWindowManager.showAmapFloatMap(this);
                toast("Плавающая карта показана");
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка переключения плавающей карты: " + e.getMessage());
            return;
        }
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    private void refreshFloatingMapButtonIcon(View root) {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    private void refreshMusicButtonIcon(View root) {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    /**
     * Карточка трансляции живёт в контейнере рабочего стола: сначала пытаемся переключить её в текущей Activity,
     * иначе запускаем рабочий стол.
     */
    private void toggleCast() {
        MainActivity activity = MainActivity.getInstance();
        if (activity != null) {
            activity.toggleCastVisibility();
            if (taskbarController != null) {
                taskbarController.refreshDynamicIcons();
            }
        } else {
            openDesktop();
        }
    }

    private void refreshCastButtonIcon(View root) {
        if (taskbarController != null) {
            taskbarController.refreshDynamicIcons();
        }
    }

    private void toggleTechPanel() {
        MainActivity activity = MainActivity.getInstance();
        if (activity != null) {
            activity.openTechPanelIfHidden();
        } else {
            cn.youth996.ui.core.TechPanelPreferences.setVisible(this, true);
        }
        openDesktop();
    }

    /** Опрос состояния климата */
    private void refreshAcState() {
        AcCoreBridge.get().requestState(this, (success, message, state) -> {
            if (!success || state == null) {
                return;
            }
            if (System.currentTimeMillis() < acCooldownUntil) {
                return;
            }
            handler.post(() -> {
                if (navBarAdded) {
                    applyAcState(state);
                }
            });
        });
    }

    /** Отправка команды климата и обновление по ответу */
    private void sendAcCommand(String key, int value) {
        acCooldownUntil = System.currentTimeMillis() + 2500L;
        if ("power".equals(key) && taskbarController != null) {
            AcCoreBridge.AcState opt = new AcCoreBridge.AcState();
            opt.power = value != 0 ? 1 : 0;
            taskbarController.applyAcState(opt);
        }
        AcCoreBridge.get().setValue(this, key, value, (success, message, state) -> {
            if (!success) {
                toast("Ошибка управления климатом: " + message);
                return;
            }
            handler.post(() -> {
                if (!navBarAdded) {
                    return;
                }
                if (state != null) {
                    applyAcState(state);
                } else {
                    refreshAcState();
                }
            });
        });
    }

    /** Синхронизация состояния климата на глобальной нижней панели */
    private void applyAcState(AcCoreBridge.AcState state) {
        if (state != null) {
            QuickControlOverlayManager.get().syncAcStateFromHost(state);
        }
        if (taskbarController != null) {
            taskbarController.applyAcState(state);
        }
    }

    private void runAdbKeyEvent(int keyCode) {
        try {
            new AdbEnhancedClient(this, "127.0.0.1", 5555)
                    .runShellCommand("input keyevent " + keyCode,
                            new AdbEnhancedClient.AdbEnhancedCallback() {
                                @Override
                                public void onConnectionSuccess() {
                                }

                                @Override
                                public void onConnectionFailed(String error) {
                                    Log.w(TAG, "Ошибка резервного нажатия ADB: " + error);
                                }

                                @Override
                                public void onCommandExecuted(boolean success, String output) {
                                }

                                @Override
                                public void onPermissionGranted(String permission) {
                                }

                                @Override
                                public void onPermissionDenied(String permission, String reason) {
                                }
                            });
        } catch (Exception e) {
            Log.e(TAG, "Исключение резервного нажатия ADB: " + e.getMessage());
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    // ==================== Обновление данных строки состояния ====================

    private void updateTimeText() {
        if (textTime == null) {
            return;
        }
        textTime.setText(new SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(new Date()));
    }

    /** Обновление иконок Wi-Fi / Bluetooth / 4G (аналогично строке состояния стола) */
    private void refreshSystemIcons() {
        boolean wifiOn = false;
        try {
            WifiManager wifiManager = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            wifiOn = wifiManager != null && wifiManager.isWifiEnabled();
        } catch (Exception e) {
            Log.w(TAG, "Ошибка чтения статуса Wi-Fi: " + e.getMessage());
        }
        if (imgWifi != null) {
            imgWifi.setAlpha(wifiOn ? 1f : 0.3f);
        }

        boolean bluetoothOn = false;
        try {
            BluetoothManager bluetoothManager =
                    (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bluetoothManager != null
                    ? bluetoothManager.getAdapter() : null;
            bluetoothOn = adapter != null && adapter.getState() == BluetoothAdapter.STATE_ON;
        } catch (Exception e) {
            try {
                bluetoothOn = Settings.Global.getInt(getContentResolver(), "bluetooth_on", 0) == 1;
            } catch (Exception ignored) {
            }
        }
        if (bluetoothOn != isBluetoothOn) {
            isBluetoothOn = bluetoothOn;
            setTintedIcon(imgBluetooth, bluetoothOn
                    ? "webui/img/statusbar/statusbar_bluetooth1.png"
                    : "webui/img/statusbar/statusbar_bluetooth0.png");
        }
        if (imgBluetooth != null) {
            imgBluetooth.setAlpha(bluetoothOn ? 1f : 0.35f);
        }

        if (img4gSignal != null) {
            img4gSignal.setAlpha(isMobileDataConnected() ? 1f : 0.3f);
        }
    }

    /** Подключены ли мобильные данные: сотовая сеть по умолчанию считается активной */
    private boolean isMobileDataConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network network = cm.getActiveNetwork();
                NetworkCapabilities capabilities = network != null
                        ? cm.getNetworkCapabilities(network) : null;
                if (capabilities != null
                        && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    return true;
                }
            }
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            return tm != null && tm.getDataState() == TelephonyManager.DATA_CONNECTED;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка чтения статуса мобильной сети: " + e.getMessage());
            return false;
        }
    }

    /** Чтение передачи / запаса хода / статуса DVR */
    private void refreshVehicleState() {
        AcCoreBridge.get().requestVehicleState(this, (success, state) -> {
            if (!success || state == null) {
                return;
            }
            handler.post(() -> {
                if (statusBarAdded) {
                    applyVehicleState(state);
                }
            });
        });
    }

    private void applyVehicleState(AcCoreBridge.VehicleState state) {
        int displayGear = mapCarGearToDisplay(state.gear);
        if (displayGear >= 0 && displayGear != currentGear) {
            currentGear = displayGear;
            updateGearDisplay();
        }

        if (batteryView != null) {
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

        // Приоритет — push-значения авто; иначе однократно читаем SDK без спама в логах
        int dvr = state.dvr;
        if (dvr < 0 && !dvrDirectReadTried) {
            dvrDirectReadTried = true;
            dvr = CarSdkHelper.readDrivingRecorder(this);
        }
        if (dvr >= 0) {
            boolean recording = dvr != 0;
            boolean changed = !isDrivingRecorderKnown || recording != isDrivingRecorderOn;
            isDrivingRecorderOn = recording;
            isDrivingRecorderKnown = true;
            if (changed) {
                updateDrivingRecorderIcon();
            }
        }
        if (taskbarController != null) {
            taskbarController.applyVehicleState(state);
        }
    }

    private void updateDrivingRecorderIcon() {
        if (imgDrivingRecorder == null) {
            return;
        }
        setTintedIcon(imgDrivingRecorder, isDrivingRecorderOn
                ? "webui/img/statusbar/statusbar_driving_recorder_1.png"
                : "webui/img/statusbar/statusbar_driving_recorder_0.png");
        imgDrivingRecorder.setAlpha(isDrivingRecorderKnown ? 1f : 0.25f);
    }

    /** Значение передачи BYD -> индекс на нижней панели (0=P, 1=R, 2=N, 3=D) */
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

    /** Активная передача подсвечена зелёным, остальные серым (как на рабочем столе) */
    private void updateGearDisplay() {
        if (statusBarView == null) {
            return;
        }
        boolean isNight = isNightMode();
        int activeColor = getResources().getColor(isNight
                ? R.color.accent_green_dark : R.color.accent_green_light, getTheme());
        int dimmed = getResources().getColor(isNight
                ? R.color.gear_dim_dark : R.color.gear_dim_light, getTheme());

        TextView gearP = statusBarView.findViewById(R.id.text_gear_p);
        TextView gearR = statusBarView.findViewById(R.id.text_gear_r);
        TextView gearN = statusBarView.findViewById(R.id.text_gear_n);
        TextView gearD = statusBarView.findViewById(R.id.text_gear_d);
        if (gearP != null) gearP.setTextColor(currentGear == 0 ? activeColor : dimmed);
        if (gearR != null) gearR.setTextColor(currentGear == 1 ? activeColor : dimmed);
        if (gearN != null) gearN.setTextColor(currentGear == 2 ? activeColor : dimmed);
        if (gearD != null) gearD.setTextColor(currentGear == 3 ? activeColor : dimmed);
    }

    // ==================== Общие утилиты ====================

    private int iconTint() {
        return getResources().getColor(isNightMode()
                ? R.color.icon_tint_dark : R.color.icon_tint_light, getTheme());
    }

    /** Загрузка иконки из assets и тонирование под режим DayNight */
    private void setTintedIcon(ImageView view, String assetPath) {
        if (view == null) {
            return;
        }
        Bitmap bitmap = loadAsset(assetPath);
        if (bitmap == null) {
            return;
        }
        view.setImageBitmap(bitmap);
        view.setColorFilter(iconTint(), PorterDuff.Mode.SRC_IN);
    }

    /** Вызов штатного голосового ассистента BYD (XiaoDi) */
    private void wakeVoiceAssistant() {
        Intent intent = new Intent("com.intent.action.StartVoice_From_Launcher");
        intent.setPackage("com.byd.autovoice");
        try {
            sendBroadcast(intent);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка запуска голосового помощника", e);
        }
    }

    private boolean isNightMode() {
        return (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int overlayWindowType() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        }
        return WindowManager.LayoutParams.TYPE_PHONE;
    }

    private Bitmap loadAsset(String path) {
        try (InputStream inputStream = getAssets().open(path)) {
            return BitmapFactory.decodeStream(inputStream);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка загрузки иконки: " + path);
            return null;
        }
    }
}
