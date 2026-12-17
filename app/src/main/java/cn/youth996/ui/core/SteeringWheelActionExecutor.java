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

    public static boolean isOemBydPackage(String pkg) {
        return pkg != null && pkg.toLowerCase(java.util.Locale.ROOT).startsWith("com.byd.");
    }

    public static void dispatchMediaAction(Context ctx, int mediaKeyCode) {
        if (tryMediaSessionTransport(ctx, mediaKeyCode, null)) {
            return;
        }
        dispatchMediaKeyViaAudioManager(ctx, mediaKeyCode);
    }

    public static void dispatchMediaExplicit(Context ctx, boolean play) {
        int keyCode = play ? KeyEvent.KEYCODE_MEDIA_PLAY : KeyEvent.KEYCODE_MEDIA_PAUSE;
        if (tryMediaSessionTransport(ctx, keyCode, play)) {
            return;
        }
        dispatchMediaKeyViaAudioManager(ctx, keyCode);
    }

    private static void dispatchMediaKeyViaAudioManager(Context ctx, int mediaKeyCode) {
        if (ctx == null) {
            return;
        }
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                long now = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, mediaKeyCode, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, mediaKeyCode, 0));
                Log.i(TAG, "[Медиа] AudioManager.dispatchMediaKeyEvent keyCode=" + mediaKeyCode);
            }
        } catch (Exception e) {
            Log.w(TAG, "[Кнопка руля] Ошибка отправки медиа-клавиши: " + e.getMessage());
        }
    }

    private static boolean tryMediaSessionTransport(Context ctx, int mediaKeyCode, Boolean explicitPlay) {
        try {
            long requiredAction = getRequiredPlaybackAction(mediaKeyCode, explicitPlay);
            MediaController target = findBestMediaController(ctx, requiredAction);
            if (target == null) {
                return false;
            }
            String targetPkg = target.getPackageName();
            if (explicitPlay == null
                    && mediaKeyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                    && isOemBydPackage(targetPkg)) {
                // В прошивке BYD DiLink вызов TransportControls.skipToNext() у com.byd.mediacenter
                // ставит воспроизведение на паузу вместо переключения трека — отправляем медиа-клавишу через AudioManager
                Log.i(TAG, "[Медиа] Обход skipToNext для OEM пакета " + targetPkg + " -> AudioManager");
                return false;
            }
            MediaController.TransportControls tc = target.getTransportControls();
            if (explicitPlay != null) {
                if (explicitPlay) {
                    tc.play();
                } else {
                    tc.pause();
                }
                Log.d(TAG, "[Медиа] Transport explicitPlay=" + explicitPlay + " -> " + targetPkg);
                return true;
            }
            if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
                tc.skipToNext();
                Log.d(TAG, "[Медиа] Transport skipToNext -> " + targetPkg);
                return true;
            }
            if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                tc.skipToPrevious();
                Log.d(TAG, "[Медиа] Transport skipToPrevious -> " + targetPkg);
                return true;
            }
            if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                PlaybackState state = target.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                    tc.pause();
                } else {
                    tc.play();
                }
                Log.d(TAG, "[Медиа] Transport play/pause -> " + targetPkg);
                return true;
            }
        } catch (SecurityException ignored) {
            // Доступ к уведомлениям ещё не выдан — откатываемся на AudioManager.dispatchMediaKeyEvent
        } catch (Throwable t) {
            Log.w(TAG, "[Кнопка руля] MediaSession ошибка: " + t.getMessage());
        }
        return false;
    }

    public static MediaController findBestMediaController(Context ctx, long requiredAction) {
        if (ctx == null) {
            return null;
        }
        MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
        if (msm != null) {
            ComponentName listenerComp = new ComponentName(ctx, MediaNotificationListenerService.class);
            List<MediaController> controllers = msm.getActiveSessions(listenerComp);
            if (controllers != null && !controllers.isEmpty()) {
                String ownPkg = ctx.getPackageName();
                String configuredPkg = DesktopCardSettings.getMusicPackage(ctx);
                MediaController playingConfigured = null;
                MediaController playingMusic = null;
                MediaController playingOtherNonByd = null;
                MediaController playingByd = null;
                MediaController configuredPaused = null;
                MediaController musicPaused = null;
                MediaController fallbackPaused = null;

                StringBuilder diag = new StringBuilder();
                for (MediaController c : controllers) {
                    if (c == null) continue;
                    String pkg = c.getPackageName();
                    if (pkg == null || pkg.equals(ownPkg) || isNonMusicSessionPackage(pkg)) {
                        continue;
                    }
                    PlaybackState st = c.getPlaybackState();
                    int pb = st != null ? st.getState() : PlaybackState.STATE_NONE;
                    long actions = st != null ? st.getActions() : 0L;
                    if (diag.length() > 0) diag.append(", ");
                    diag.append(pkg).append("(st=").append(pb).append(",act=0x").append(Long.toHexString(actions)).append(")");

                    if (!supportsActionOrUnknown(c, requiredAction)) {
                        continue;
                    }
                    boolean isPlaying = pb == PlaybackState.STATE_PLAYING;
                    boolean isBuffering = pb == PlaybackState.STATE_BUFFERING
                            || pb == PlaybackState.STATE_CONNECTING;
                    boolean isConfigured = configuredPkg != null && !configuredPkg.isEmpty()
                            && configuredPkg.equalsIgnoreCase(pkg);
                    boolean isKnownMusic = MediaNotificationListenerService.isKnownMusicPackage(ctx, pkg);
                    boolean isByd = isOemBydPackage(pkg);

                    if (isPlaying) {
                        if (isConfigured) {
                            playingConfigured = c;
                            break;
                        }
                        if (isKnownMusic) {
                            if (playingMusic == null) playingMusic = c;
                        } else if (!isByd) {
                            if (playingOtherNonByd == null) playingOtherNonByd = c;
                        } else {
                            if (playingByd == null) playingByd = c;
                        }
                    } else if (isBuffering) {
                        if (isConfigured && playingMusic == null) playingMusic = c;
                        else if (isKnownMusic && playingOtherNonByd == null) playingOtherNonByd = c;
                    } else {
                        if (isConfigured && configuredPaused == null) configuredPaused = c;
                        else if (isKnownMusic && musicPaused == null) musicPaused = c;
                        else if (!isByd && fallbackPaused == null) fallbackPaused = c;
                    }
                }
                if (diag.length() > 0) {
                    Log.d(TAG, "[Медиа] Активные сессии: " + diag);
                }

                MediaController chosen = playingConfigured;
                if (chosen == null) chosen = playingMusic;
                if (chosen == null) chosen = playingOtherNonByd;
                if (chosen == null) chosen = playingByd;
                if (chosen != null) return chosen;

                MediaNotificationListenerService svc = MediaNotificationListenerService.getInstance();
                if (svc != null) {
                    MediaController svcController = svc.getMediaController();
                    if (svcController != null && supportsActionOrUnknown(svcController, requiredAction)) {
                        return svcController;
                    }
                }
                if (configuredPaused != null) return configuredPaused;
                if (musicPaused != null) return musicPaused;
                return fallbackPaused;
            }
        }
        MediaNotificationListenerService svc = MediaNotificationListenerService.getInstance();
        if (svc != null) {
            MediaController svcController = svc.getMediaController();
            if (svcController != null && supportsActionOrUnknown(svcController, requiredAction)) {
                return svcController;
            }
        }
        return null;
    }

    private static boolean supportsActionOrUnknown(MediaController c, long requiredAction) {
        if (requiredAction == 0L) return true;
        PlaybackState st = c.getPlaybackState();
        if (st == null) return true;
        long actions = st.getActions();
        if (actions == 0L) return true;
        return (actions & requiredAction) != 0L;
    }

    private static long getRequiredPlaybackAction(int mediaKeyCode, Boolean explicitPlay) {
        if (explicitPlay != null) {
            return explicitPlay ? PlaybackState.ACTION_PLAY : PlaybackState.ACTION_PAUSE;
        }
        if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
            return PlaybackState.ACTION_SKIP_TO_NEXT;
        }
        if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            return PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        }
        if (mediaKeyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            return PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE;
        }
        return 0L;
    }

    private static boolean isNonMusicSessionPackage(String pkg) {
        String lower = pkg.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("autonavi")
                || lower.contains("maps")
                || lower.contains("yandexnavi")
                || lower.contains("navigator")
                || lower.contains("2gis")
                || lower.contains("autovoice")
                || lower.contains("bluetoothcall")
                || lower.contains("incallui")
                || lower.contains("dialer")
                || lower.contains("google.android.tts")
                || lower.contains("speechkit");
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
