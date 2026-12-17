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
 * Инициализация уровня приложения.
 *
 * Применяет сохранённый пользователем дневной/ночной режим как можно раньше,
 * чтобы ресурсы values / values-night были выбраны до загрузки любой Activity.
 *
 * Также отслеживает жизненный цикл Activity: при выходе любой сторонней Activity на передний план
 * плавающая карта скрывается, а при возврате в MainActivity — восстанавливается.
 */
public class YouthApp extends Application {

    private static final String TAG = "YouthApp";

    /** Псевдоним точки входа рабочего стола (HOME): в манифесте enabled=false, включается в рантайме. */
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
     * Включает activity-alias точки входа рабочего стола.
     *
     * Установщик BYD блокирует пакеты с enabled-компонентом CATEGORY_HOME в манифесте,
     * поэтому alias по умолчанию отключён и включается после установки,
     * чтобы кнопка Home и системный список «Лаунчер по умолчанию» видели приложение.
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
     * Глобальный наблюдатель жизненного цикла Activity:
     * - Другая Activity → поставить плавающую карту на паузу (скрыть, чтобы не перекрывала)
     * - Возврат в MainActivity → возобновить плавающую карту
     *
     * Примечание: SettingsDialogFragment — это DialogFragment (не Activity),
     * у него своя логика onStart/onDismiss, здесь не перекрывается.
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
        // Регистрация слушателя изменений системных настроек (автовосстановление доступа к уведомлениям/Accessibility)
        AdbAuthorizationKeeper.startWatch(this);
        // Если при старте процесса сохранена ADB-авторизация, проверяем и восстанавливаем права в фоне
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
