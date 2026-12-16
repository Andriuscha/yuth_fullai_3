package cn.youth996.ui;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import cn.youth996.ui.adb.AdbAuthorizationKeeper;
import cn.youth996.ui.core.FloatingWindowManager;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.manager.ThemeManager;

/**
 * 应用级初始化。
 *
 * 在此尽早应用用户保存的昼夜模式，确保任何 Activity 加载资源时
 * values / values-night 选择已经确定。
 *
 * 同时监听 Activity 生命周期：任何非 MainActivity 进入前台时
 * 自动隐藏悬浮地图（避免被遮挡），回到 MainActivity 时自动恢复。
 */
public class YouthApp extends Application {

    private static final String TAG = "YouthApp";

    /** 桌面（HOME）入口别名，清单中默认 enabled=false，运行时可动态启用。 */
    public static final String HOME_ALIAS = "cn.youth996.ui.core.HomeAlias";

    private boolean lastDisplayOn = true;

    private final BroadcastReceiver screenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                lastDisplayOn = false;
                AdbAuthorizationKeeper.onScreenOff(YouthApp.this);
            } else if (Intent.ACTION_SCREEN_ON.equals(action)
                    || Intent.ACTION_USER_PRESENT.equals(action)) {
                if (AdbAuthorizationKeeper.isScreenInteractive(YouthApp.this)) {
                    lastDisplayOn = true;
                    AdbAuthorizationKeeper.onScreenOn(YouthApp.this);
                }
            }
        }
    };

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int displayId) {}
        @Override public void onDisplayRemoved(int displayId) {}

        @Override
        public void onDisplayChanged(int displayId) {
            if (displayId != Display.DEFAULT_DISPLAY) {
                return;
            }
            try {
                DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
                Display display = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
                boolean displayOn = display != null
                        && display.getState() == Display.STATE_ON
                        && AdbAuthorizationKeeper.isScreenInteractive(YouthApp.this);
                if (!displayOn && lastDisplayOn) {
                    lastDisplayOn = false;
                    AdbAuthorizationKeeper.onScreenOff(YouthApp.this);
                } else if (displayOn && !lastDisplayOn) {
                    lastDisplayOn = true;
                    AdbAuthorizationKeeper.onScreenOn(YouthApp.this);
                }
            } catch (Exception e) {
                Log.w(TAG, "Ошибка обработки DisplayListener: " + e.getMessage());
            }
        }
    };

    /**
     * 启用桌面入口别名。
     *
     * 比亚迪系统安装器会拦截清单中 enabled 且带 CATEGORY_HOME 的组件，
     * 因此该别名在清单里必须是 disabled 状态；安装完成后在运行时启用，
     * 以便 Home 键、默认桌面角色和系统“默认应用”列表能正常识别。
     */
    public static void ensureHomeAliasEnabled(Context context) {
        if (context == null) return;
        try {
            ComponentName alias = new ComponentName(context, HOME_ALIAS);
            PackageManager pm = context.getPackageManager();
            if (pm.getComponentEnabledSetting(alias) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(alias,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP);
                Log.i(TAG, "Псевдоним рабочего стола включён: " + HOME_ALIAS);
            }
        } catch (Exception e) {
            Log.w(TAG, "Не удалось включить псевдоним рабочего стола: " + e.getMessage());
        }
    }

    /**
     * 全局 Activity 生命周期监听：
     * - 非 MainActivity → 暂停悬浮地图（被遮挡就隐藏）
     * - 回到 MainActivity → 恢复悬浮地图
     *
     * 注意：SettingsDialogFragment 是 DialogFragment（不是 Activity），
     * 它有自己独立的 onStart/onDismiss 处理，不在这里覆盖。
     */
    private final ActivityLifecycleCallbacks lifecycleCallbacks = new ActivityLifecycleCallbacks() {
        @Override public void onActivityCreated(@NonNull Activity a, Bundle b) {}
        @Override public void onActivityStarted(@NonNull Activity a) {}

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
            if (activity instanceof MainActivity) {
                Log.d(TAG, "Возврат в MainActivity, восстановление плавающей карты");
                FloatingWindowManager.resumeAmapFloatMap(activity);
            } else {
                Log.d(TAG, "Другой экран (" + activity.getClass().getSimpleName()
                        + ") на переднем плане, скрываем плавающую карту");
                FloatingWindowManager.pauseAmapFloatMap(activity);
            }
        }

        @Override public void onActivityPaused(@NonNull Activity a) {}
        @Override public void onActivityStopped(@NonNull Activity a) {}
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) {}
        @Override public void onActivityDestroyed(@NonNull Activity a) {}
    };

    @Override
    public void onCreate() {
        super.onCreate();
        lastDisplayOn = AdbAuthorizationKeeper.isScreenInteractive(this);
        ensureHomeAliasEnabled(this);
        ThemeManager.applyNightMode(this);
        registerActivityLifecycleCallbacks(lifecycleCallbacks);
        registerScreenStateReceiver();
        registerDisplayListener();
        // 注册授权设置变化监听（系统清掉通知监听/无障碍时自动恢复）
        AdbAuthorizationKeeper.startWatch(this);
        // 进程启动时若记住过 ADB 授权，在后台检查并恢复（不阻塞启动）
        AdbAuthorizationKeeper.restoreAfterBoot(this);
    }

    private void registerScreenStateReceiver() {
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            ContextCompat.registerReceiver(this, screenStateReceiver, filter,
                    ContextCompat.RECEIVER_EXPORTED);
        } catch (Exception e) {
            Log.w(TAG, "Не удалось зарегистрировать receiver экрана: " + e.getMessage());
        }
    }

    private void registerDisplayListener() {
        try {
            DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) {
                dm.registerDisplayListener(displayListener, new Handler(Looper.getMainLooper()));
            }
        } catch (Exception e) {
            Log.w(TAG, "Не удалось зарегистрировать DisplayListener: " + e.getMessage());
        }
    }
}
