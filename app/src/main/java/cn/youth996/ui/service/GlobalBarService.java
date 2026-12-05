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
import cn.youth996.ui.core.YouthAccessibilityService;
import cn.youth996.ui.ui.AppDrawerActivity;
import cn.youth996.ui.view.BatteryView;
import cn.youth996.ui.view.WindLevelView;

/**
 * 全局状态栏 / 任务栏悬浮窗服务。
 *
 * 通过 TYPE_APPLICATION_OVERLAY 在其它应用之上绘制：
 * - 全局状态栏：复用桌面 view_status_bar.xml
 * - 全局任务栏：复用桌面 view_taskbar.xml（导航三键 + 空调控制 + 地图/音乐/设置/应用）
 *
 * 开关与设置页「状态栏」「导航栏」共用：show_statusbar / show_navbar。
 * 在桌面自身前台时自动隐藏，避免和桌面自带的栏重复。
 */
public class GlobalBarService extends Service {

    private static final String TAG = "GlobalBarService";
    public static final String PREFS_NAME = "system_settings";
    public static final String KEY_SHOW_STATUSBAR = "show_statusbar";
    public static final String KEY_SHOW_NAVBAR = "show_navbar";

    private static final String ACTION_REFRESH = "cn.youth996.ui.action.REFRESH_GLOBAL_BARS";
    private static final int NOTIFICATION_ID = 1001;
    private static final String CHANNEL_ID = "global_bar";

    /** 时间 / 系统状态刷新间隔 */
    private static final long STATUS_REFRESH_INTERVAL = 15000L;
    /** 车机状态（档位 / 续航 / 行车记录仪）刷新间隔 */
    private static final long VEHICLE_REFRESH_INTERVAL = 5000L;
    /** 空调状态刷新间隔 */
    private static final long AC_REFRESH_INTERVAL = 2000L;

    private static final int MIN_TEMP = 17;
    private static final int MAX_TEMP = 33;

    /** 全局沉浸策略：隐藏原车系统状态栏/导航栏 */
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

    // ==================== 状态栏控件 ====================
    private ImageView imgWifi;
    private ImageView imgBluetooth;
    private ImageView img4gSignal;
    private ImageView imgDrivingRecorder;
    private TextView textTime;
    private BatteryView batteryView;

    private boolean isBluetoothOn;
    private boolean isDrivingRecorderOn;
    private boolean isDrivingRecorderKnown;
    /** 是否已尝试过直读 SDK（避免轮询里反复调用 SDK 刷日志） */
    private boolean dvrDirectReadTried;
    private int currentGear = -1;

    // ==================== 任务栏控件 ====================
    private TextView acTempText;
    private ImageView imgAcPower;
    private ImageView imgDefrostFront;
    private ImageView imgDefrostRear;
    private ImageView imgAirDirection;
    private WindLevelView imgWindLevel;

    private boolean isAcOn = false;
    private boolean isFrontDefrostOn;
    private boolean isRearDefrostOn;
    private int currentTemp = 26;
    private int windLevel = 0;
    private int airDirection = 0;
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

    /** 根据开关状态启动 / 停止服务 */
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

    /** 桌面 Activity 前台状态，用于在桌面时隐藏全局栏 */
    public static void setDesktopForeground(boolean foreground) {
        desktopForeground = foreground;
        GlobalBarService service = instance;
        if (service != null) {
            service.handler.post(service::updateBars);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        handler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForegroundCompat();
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
        // 两个开关都关闭时，恢复原车系统栏
        if (!isAnyBarEnabled()) {
            applySystemBarsHidden(false);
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

    /** 通过 policy_control 隐藏 / 恢复原车系统状态栏和导航栏 */
    private void applySystemBarsHidden(boolean hidden) {
        try {
            // 没有悬浮窗权限时不隐藏原车系统栏，否则用户会彻底看不到状态栏
            boolean shouldHide = hidden && Settings.canDrawOverlays(this);
            String desired = shouldHide ? POLICY_IMMERSIVE_FULL : POLICY_RESET;
            String current = Settings.Global.getString(
                    getContentResolver(), SETTING_POLICY_CONTROL);
            if (!desired.equals(current)) {
                Settings.Global.putString(getContentResolver(), SETTING_POLICY_CONTROL, desired);
                Log.i(TAG, "Политика системных панелей: " + current + " -> " + desired);
            }
            if (shouldHide) {
                // 避免进入沉浸模式时弹“滑动退出全屏”的确认提示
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
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Youth Desktop")
                    .setContentText("Глобальная панель состояния и навигации активна")
                    .setOngoing(true)
                    .build();
        } else {
            notification = new Notification.Builder(this)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Youth Desktop")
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

    // ==================== 全局状态栏 ====================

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
    }

    /** 绑定与桌面共用的状态栏控件 */
    private void bindStatusBarViews(View root) {
        textTime = root.findViewById(R.id.text_time_only);
        imgWifi = root.findViewById(R.id.img_wifi);
        imgBluetooth = root.findViewById(R.id.img_bluetooth);
        img4gSignal = root.findViewById(R.id.img_4g_signal);
        imgDrivingRecorder = root.findViewById(R.id.img_driving_recorder);
        batteryView = root.findViewById(R.id.battery_view);

        // 灵动岛歌词区在全局栏不显示
        View island = root.findViewById(R.id.island_lyric_container);
        if (island != null) {
            island.setVisibility(View.GONE);
        }

        // 语音助手图标本身是彩色渐变，不能套单色染色，否则会变成纯色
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
    }

    // ==================== 全局任务栏 ====================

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
            handler.removeCallbacks(acTicker);
            handler.postDelayed(acTicker, AC_REFRESH_INTERVAL);
            Log.i(TAG, "Глобальная панель навигации показана");
        } catch (Exception e) {
            Log.e(TAG, "Ошибка показа глобальной панели навигации: " + e.getMessage());
        }
    }

    private void removeNavBar() {
        handler.removeCallbacks(acTicker);
        if (!navBarAdded || navBarView == null) {
            return;
        }
        try {
            windowManager.removeView(navBarView);
        } catch (Exception ignored) {
        }
        navBarView = null;
        navBarAdded = false;
        acTempText = null;
        imgAcPower = null;
        imgDefrostFront = null;
        imgDefrostRear = null;
        imgAirDirection = null;
        imgWindLevel = null;
    }

    /** 绑定与桌面共用的任务栏控件与交互 */
    private void bindTaskbar(View root) {
        // 悬浮在其他应用上时，用更实的底色保证任务栏清晰可辨
        int taskbarColor = getResources().getColor(
                isNightMode() ? R.color.taskbar_overlay_night : R.color.taskbar_overlay_light,
                getTheme());
        root.setBackgroundColor(taskbarColor);

        acTempText = root.findViewById(R.id.ac_temp_text);
        imgAcPower = root.findViewById(R.id.img_ac_power);
        imgDefrostFront = root.findViewById(R.id.img_defrost_front);
        imgDefrostRear = root.findViewById(R.id.img_defrost_rear);
        imgAirDirection = root.findViewById(R.id.img_air_direction);
        imgWindLevel = root.findViewById(R.id.img_wind_level);

        // 导航按钮
        bindButton(root.findViewById(R.id.btn_back), this::handleBack);
        bindButton(root.findViewById(R.id.btn_home), this::handleHome);
        bindButton(root.findViewById(R.id.btn_recent), this::handleRecents);

        // 图标
        setTintedIcon(root.findViewById(R.id.img_back),
                "webui/img/navbar/sys_nav_bar_back.png");
        setTintedIcon(root.findViewById(R.id.img_home),
                "webui/img/navbar/sys_nav_bar_home.png");
        setTintedIcon(root.findViewById(R.id.img_recent),
                "webui/img/navbar/sys_nav_bar_recents.png");
        setTintedIcon(imgAcPower, "webui/img/navbar/ac_bar_power0.png");
        setTintedIcon(root.findViewById(R.id.img_ac_minus),
                "webui/img/navbar/air_control_jian.png");
        setTintedIcon(root.findViewById(R.id.img_ac_plus),
                "webui/img/navbar/air_control_jia.png");
        setTintedIcon(root.findViewById(R.id.img_wind_minus),
                "webui/img/navbar/air_control_jian.png");
        setTintedIcon(root.findViewById(R.id.img_wind_plus),
                "webui/img/navbar/air_control_jia.png");
        setTintedIcon(imgDefrostFront, "webui/img/navbar/ac_bar_front_defrost0.png");
        setTintedIcon(imgDefrostRear, "webui/img/navbar/ac_bar_back_defrost0.png");
        setTintedIcon(root.findViewById(R.id.img_settings),
                "webui/img/navbar/sys_nav_bar_car.png");
        setTintedIcon(root.findViewById(R.id.img_show_apps),
                "webui/img/navbar/sys_nav_bar_apps.png");
        updateAirDirectionIcon();
        updateWindLevelIcon();
        updateAcTempDisplay(root);

        // 空调控制
        bindButton(root.findViewById(R.id.btn_ac_power),
                () -> sendAcCommand("power", isAcOn ? 0 : 1));
        bindButton(root.findViewById(R.id.btn_ac_minus), () -> {
            if (!isAcOn) {
                toast("Сначала включите климат");
            } else if (currentTemp <= MIN_TEMP) {
                toast("Достигнута минимальная температура");
            } else {
                sendAcCommand("temp", currentTemp - 1);
            }
        });
        bindButton(root.findViewById(R.id.btn_ac_plus), () -> {
            if (!isAcOn) {
                toast("Сначала включите климат");
            } else if (currentTemp >= MAX_TEMP) {
                toast("Достигнута максимальная температура");
            } else {
                sendAcCommand("temp", currentTemp + 1);
            }
        });
        bindButton(root.findViewById(R.id.btn_wind_minus), () -> {
            if (windLevel <= 0) {
                toast("Обдув уже выключен");
            } else {
                sendAcCommand("wind", windLevel - 1);
            }
        });
        bindButton(root.findViewById(R.id.btn_wind_plus), () -> {
            if (windLevel >= 7) {
                toast("Достигнута максимальная скорость обдува");
            } else {
                sendAcCommand("wind", windLevel + 1);
            }
        });
        bindButton(root.findViewById(R.id.btn_air_direction), () -> {
            int next = airDirection >= 1 && airDirection < 7 ? airDirection + 1 : 1;
            sendAcCommand("mode", next);
        });
        bindButton(root.findViewById(R.id.btn_defrost_front),
                () -> sendAcCommand("frontDefrost", isFrontDefrostOn ? 0 : 1));
        bindButton(root.findViewById(R.id.btn_defrost_rear),
                () -> sendAcCommand("rearDefrost", isRearDefrostOn ? 0 : 1));

        // 右侧功能按钮
        bindButton(root.findViewById(R.id.btn_floating_map), this::toggleFloatingMap);
        bindButton(root.findViewById(R.id.btn_cast_toggle), this::toggleCast);
        bindButton(root.findViewById(R.id.btn_music_toggle), this::openMusicApp);
        bindButton(root.findViewById(R.id.btn_tech_panel_toggle), this::toggleTechPanel);
        bindButton(root.findViewById(R.id.btn_desktop_settings), this::openDesktop);
        bindButton(root.findViewById(R.id.btn_show_apps), this::openAppDrawer);
        refreshFloatingMapButtonIcon(root);
        refreshCastButtonIcon(root);
        refreshMusicButtonIcon(root);
        refreshTechPanelButtonIcon(root);
    }

    private void bindButton(View view, Runnable action) {
        if (view == null) {
            return;
        }
        view.setOnClickListener(v -> action.run());
        applyPressScale(view);
    }

    private void applyPressScale(View view) {
        view.setOnTouchListener((v, event) -> {
            float scale = 1.15f;
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(scale).scaleY(scale).setDuration(120).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    break;
                default:
                    break;
            }
            return false;
        });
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
        if (navBarView != null) {
            refreshFloatingMapButtonIcon(navBarView);
        }
    }

    private void refreshFloatingMapButtonIcon(View root) {
        ImageView img = root.findViewById(R.id.img_floating_state_icon);
        if (img == null) {
            return;
        }
        img.setImageResource(FloatingWindowManager.isAmapFloatShowing()
                ? R.drawable.ic_nav_floating_map_close
                : R.drawable.ic_nav_floating_map);
        img.setColorFilter(iconTint(), PorterDuff.Mode.SRC_IN);
    }

    private void refreshMusicButtonIcon(View root) {
        ImageView img = root.findViewById(R.id.img_music_state_icon);
        if (img == null) {
            return;
        }
        img.setImageResource(R.drawable.ic_nav_music);
        img.setColorFilter(iconTint(), PorterDuff.Mode.SRC_IN);
    }

    /**
     * 投屏卡片显示在桌面容器内：优先切换桌面实例中的投屏卡片，
     * 桌面尚未创建时直接打开桌面（桌面会按设置自动显示投屏）。
     */
    private void toggleCast() {
        MainActivity activity = MainActivity.getInstance();
        if (activity != null) {
            activity.toggleCastVisibility();
            if (navBarView != null) {
                refreshCastButtonIcon(navBarView);
            }
        } else {
            openDesktop();
        }
    }

    private void refreshCastButtonIcon(View root) {
        ImageView img = root.findViewById(R.id.img_cast_state_icon);
        if (img == null) {
            return;
        }
        img.setImageResource(CastDisplayManager.get().isShowing()
                ? R.drawable.ic_nav_cast_off
                : R.drawable.ic_nav_cast);
        img.setColorFilter(iconTint(), PorterDuff.Mode.SRC_IN);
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

    private void refreshTechPanelButtonIcon(View root) {
        ImageView img = root.findViewById(R.id.img_tech_panel_state_icon);
        if (img == null) {
            return;
        }
        img.setImageResource(R.drawable.ic_nav_tech_panel);
        img.setColorFilter(iconTint(), PorterDuff.Mode.SRC_IN);
    }

    /** 读取空调状态（轮询） */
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

    /** 下发空调命令到车机，成功后按回读状态刷新界面 */
    private void sendAcCommand(String key, int value) {
        acCooldownUntil = System.currentTimeMillis() + 2500L;
        if ("power".equals(key)) {
            isAcOn = value != 0;
            updateAcTempDisplay(navBarView);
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

    /** 把车机返回的空调状态同步到全局任务栏 */
    private void applyAcState(AcCoreBridge.AcState state) {
        if (state == null) {
            updateAcTempDisplay(navBarView);
            return;
        }
        boolean displayChanged = false;
        if (state.power >= 0) {
            boolean on = state.power != 0;
            if (on != isAcOn) {
                isAcOn = on;
                displayChanged = true;
            }
        }
        if (state.temp >= MIN_TEMP && state.temp <= MAX_TEMP && state.temp != currentTemp) {
            currentTemp = state.temp;
            displayChanged = true;
        }
        if (state.wind >= 0 && state.wind != windLevel) {
            windLevel = state.wind;
            updateWindLevelIcon();
        }
        if (state.mode >= 0) {
            int direction = state.mode % 8;
            if (direction != airDirection) {
                airDirection = direction;
                updateAirDirectionIcon();
            }
        }
        if (state.frontDefrost >= 0) {
            boolean on = state.frontDefrost != 0;
            if (on != isFrontDefrostOn) {
                isFrontDefrostOn = on;
                setTintedIcon(imgDefrostFront, on
                        ? "webui/img/navbar/ac_bar_front_defrost1.png"
                        : "webui/img/navbar/ac_bar_front_defrost0.png");
                setAcIconActive(imgDefrostFront, on);
            }
        }
        if (state.rearDefrost >= 0) {
            boolean on = state.rearDefrost != 0;
            if (on != isRearDefrostOn) {
                isRearDefrostOn = on;
                setAcIconActive(imgDefrostRear, on);
            }
        }
        if (displayChanged) {
            updateAcTempDisplay(navBarView);
        }
    }

    private void updateAcTempDisplay(View root) {
        if (root == null) {
            return;
        }
        TextView temp = root.findViewById(R.id.ac_temp_text);
        ImageView power = root.findViewById(R.id.img_ac_power);
        if (temp != null) {
            if (isAcOn) {
                temp.setText(String.valueOf(currentTemp));
                temp.setTextColor(getResources().getColor(R.color.dark_tech_text, getTheme()));
            } else {
                temp.setText("--");
                temp.setTextColor(getResources().getColor(R.color.text_hint, getTheme()));
            }
        }
        if (power != null) {
            setTintedIcon(power, isAcOn
                    ? "webui/img/navbar/ac_bar_power1.png"
                    : "webui/img/navbar/ac_bar_power0.png");
            setAcIconActive(power, isAcOn);
        }
    }

    /** 空调类图标激活态：叠加青色高亮 */
    private void setAcIconActive(ImageView imageView, boolean active) {
        if (imageView == null) {
            return;
        }
        imageView.setColorFilter(active
                        ? getResources().getColor(R.color.dark_tech_accent, getTheme())
                        : iconTint(),
                PorterDuff.Mode.SRC_IN);
    }

    private void updateWindLevelIcon() {
        if (imgWindLevel != null) {
            imgWindLevel.setLevel(windLevel);
        }
    }

    /** 风向图标用彩色资源，不能套单色染色 */
    private void updateAirDirectionIcon() {
        if (imgAirDirection == null) {
            return;
        }
        Bitmap bitmap = loadAsset(String.format(
                "webui/img/navbar/ac_bar_wind_mode_%d.png", airDirection));
        if (bitmap != null) {
            imgAirDirection.setImageBitmap(bitmap);
            imgAirDirection.clearColorFilter();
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

    // ==================== 状态栏数据刷新 ====================

    private void updateTimeText() {
        if (textTime == null) {
            return;
        }
        textTime.setText(new SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(new Date()));
    }

    /** 刷新 WiFi / 蓝牙 / 移动数据图标（与桌面状态栏逻辑一致） */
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

    /** 移动数据是否已连接：默认网络为蜂窝网络即视为开启 */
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

    /** 读取档位 / 电量续航 / 行车记录仪状态 */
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

        // 优先用车机推送值；拿不到时只直读一次 SDK，避免频繁调用刷日志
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

    /** BYD 档位值 -> 桌面档位下标（0=P, 1=R, 2=N, 3=D） */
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

    /** 当前档位绿色高亮，其余灰色（与桌面一致） */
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

    // ==================== 通用工具 ====================

    private int iconTint() {
        return getResources().getColor(isNightMode()
                ? R.color.icon_tint_dark : R.color.icon_tint_light, getTheme());
    }

    /** 加载 assets 图标并按日夜模式染色 */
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

    /** 唤醒比亚迪语音助手（小迪） */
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
