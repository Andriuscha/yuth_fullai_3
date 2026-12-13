package cn.youth996.ui.core;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.Toast;

import java.util.List;

import cn.youth996.ui.carcontrol.AcCoreBridge;
import cn.youth996.ui.service.MediaNotificationListenerService;
import cn.youth996.ui.service.QuickControlOverlayManager;

/**
 * Выполняет действие, назначенное на кнопку руля.
 * Работает как при активном рабочем столе, так и поверх сторонних приложений (Android 10+).
 */
public final class SteeringWheelActionExecutor {

    private static final String TAG = "SteeringActionExec";
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private SteeringWheelActionExecutor() {
    }

    public static void execute(AccessibilityService service,
                               SteeringWheelKeyPreferences.Binding binding) {
        if (service == null || binding == null) {
            return;
        }
        executeInternal(service.getApplicationContext(), service, binding);
    }

    public static void executeForFallback(Context context,
                                          SteeringWheelKeyPreferences.Binding binding) {
        if (context == null || binding == null) {
            return;
        }
        executeInternal(context.getApplicationContext(), YouthAccessibilityService.getInstance(), binding);
    }

    private static void executeInternal(Context ctx,
                                        AccessibilityService service,
                                        SteeringWheelKeyPreferences.Binding binding) {
        String action = binding.action;
        Log.i(TAG, "[Кнопка руля] keyCode=" + binding.keyCode + " -> " + action
                + (binding.packageName.isEmpty() ? "" : " (" + binding.packageName + ")"));

        switch (action) {
            case SteeringWheelKeyPreferences.ACTION_HOME:
                if (service != null) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                } else {
                    Intent home = new Intent(Intent.ACTION_MAIN);
                    home.addCategory(Intent.CATEGORY_HOME);
                    home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(home);
                }
                break;

            case SteeringWheelKeyPreferences.ACTION_BACK:
                if (service != null) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                }
                break;

            case SteeringWheelKeyPreferences.ACTION_RECENTS:
                if (service != null) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS);
                }
                break;

            case SteeringWheelKeyPreferences.ACTION_MEDIA_PLAY_PAUSE:
                dispatchMediaAction(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                break;

            case SteeringWheelKeyPreferences.ACTION_MEDIA_NEXT:
                dispatchMediaAction(ctx, KeyEvent.KEYCODE_MEDIA_NEXT);
                break;

            case SteeringWheelKeyPreferences.ACTION_MEDIA_PREV:
                dispatchMediaAction(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                break;

            case SteeringWheelKeyPreferences.ACTION_WAKE_VOICE:
                wakeBydVoice(ctx);
                break;

            case SteeringWheelKeyPreferences.ACTION_TOGGLE_AC:
                toggleAcPower(ctx);
                break;

            case SteeringWheelKeyPreferences.ACTION_TOGGLE_CLIMATE_POPUP:
                QuickControlOverlayManager.get().toggleClimate(ctx);
                break;

            case SteeringWheelKeyPreferences.ACTION_TOGGLE_SEAT_HEATING_POPUP:
                QuickControlOverlayManager.get().toggleSeatHeating(ctx);
                break;

            case SteeringWheelKeyPreferences.ACTION_LAUNCH_APP:
                launchApp(ctx, binding.packageName);
                break;

            case SteeringWheelKeyPreferences.ACTION_OPEN_PIP:
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_NAVI:
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_TECH:
            case SteeringWheelKeyPreferences.ACTION_TOGGLE_MUSIC_CARD:
                dispatchToMainActivity(ctx, action, binding.packageName);
                break;

            default:
                Log.w(TAG, "[Кнопка руля] Неизвестное действие: " + action);
                break;
        }
    }

    private static void dispatchToMainActivity(Context ctx, String action, String packageName) {
        MainActivity active = MainActivity.getInstance();
        if (active != null && active.isLauncherVisible()) {
            active.runOnUiThread(() -> active.handleSteeringShortcutAction(action, packageName));
            return;
        }
        try {
            Intent intent = new Intent(ctx, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            if (SteeringWheelKeyPreferences.ACTION_OPEN_PIP.equals(action)
                    && packageName != null && !packageName.isEmpty()) {
                intent.putExtra(PipDisplayManager.EXTRA_PIP_PACKAGE, packageName);
            } else {
                intent.putExtra(MainActivity.EXTRA_STEERING_ACTION, action);
            }
            ctx.startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "[Кнопка руля] Ошибка вызова MainActivity: " + e.getMessage());
        }
    }

    private static void launchApp(Context ctx, String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return;
        }
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(packageName);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                ctx.startActivity(launch);
            } else {
                showToast(ctx, "Приложение не найдено: " + packageName);
            }
        } catch (Exception e) {
            Log.e(TAG, "[Кнопка руля] Не удалось открыть приложение " + packageName + ": " + e.getMessage());
        }
    }

    public static void dispatchMediaAction(Context ctx, int mediaKeyCode) {
        if (tryMediaSessionTransport(ctx, mediaKeyCode, null)) {
            return;
        }
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                long now = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, mediaKeyCode, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, mediaKeyCode, 0));
            }
        } catch (Exception e) {
            Log.w(TAG, "[Кнопка руля] Ошибка отправки медиа-клавиши: " + e.getMessage());
        }
    }

    public static void dispatchMediaExplicit(Context ctx, boolean play) {
        int keyCode = play ? KeyEvent.KEYCODE_MEDIA_PLAY : KeyEvent.KEYCODE_MEDIA_PAUSE;
        if (tryMediaSessionTransport(ctx, keyCode, play)) {
            return;
        }
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                long now = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
            }
        } catch (Exception e) {
            Log.w(TAG, "[Медиа] Ошибка отправки команды play/pause: " + e.getMessage());
        }
    }

    private static boolean tryMediaSessionTransport(Context ctx, int mediaKeyCode, Boolean explicitPlay) {
        try {
            MediaSessionManager msm = (MediaSessionManager)
                    ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) {
                return false;
            }
            ComponentName listenerComp = new ComponentName(ctx, MediaNotificationListenerService.class);
            List<MediaController> controllers = msm.getActiveSessions(listenerComp);
            if (controllers == null || controllers.isEmpty()) {
                return false;
            }
            MediaController target = controllers.get(0);
            for (MediaController c : controllers) {
                PlaybackState st = c.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    target = c;
                    break;
                }
            }
            MediaController.TransportControls tc = target.getTransportControls();
            if (explicitPlay != null) {
                if (explicitPlay) {
                    tc.play();
                } else {
                    tc.pause();
                }
                return true;
            }
            if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
                tc.skipToNext();
                return true;
            }
            if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                tc.skipToPrevious();
                return true;
            }
            if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                PlaybackState state = target.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                    tc.pause();
                } else {
                    tc.play();
                }
                return true;
            }
        } catch (SecurityException ignored) {
            // Доступ к уведомлениям ещё не выдан — откатываемся на AudioManager.dispatchMediaKeyEvent
        } catch (Throwable t) {
            Log.w(TAG, "[Кнопка руля] MediaSession ошибка: " + t.getMessage());
        }
        return false;
    }

    private static void wakeBydVoice(Context ctx) {
        try {
            Intent intent = new Intent("com.intent.action.StartVoice_From_Launcher");
            intent.setPackage("com.byd.autovoice");
            ctx.sendBroadcast(intent);
        } catch (Exception e) {
            Log.w(TAG, "[Кнопка руля] Ошибка вызова голосового ассистента: " + e.getMessage());
        }
    }

    private static void toggleAcPower(Context ctx) {
        AcCoreBridge.get().ensureStarted(ctx);
        AcCoreBridge.get().requestState(ctx, (success, message, state) -> {
            if (!success || state == null) {
                showToast(ctx, "Климат-контроль недоступен");
                return;
            }
            int nextPower = state.power > 0 ? 0 : 1;
            AcCoreBridge.get().setValue(ctx, "power", nextPower, (ok, msg, updated) -> {
                if (ok) {
                    showToast(ctx, nextPower == 1 ? "Климат включён" : "Климат выключен");
                }
            });
        });
    }

    private static void showToast(Context ctx, String text) {
        MAIN_HANDLER.post(() -> Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show());
    }
}
