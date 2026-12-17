package cn.youth996.ui.manager;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import java.util.concurrent.ExecutorService;

import cn.youth996.ui.service.MediaNotificationListenerService;

public class NotificationMonitor {
    private static final String TAG = "NotificationMonitor";
    
    private Activity activity;
    private Handler handler;
    private ExecutorService executor;
    
    private String currentPackage = "";
    private String currentTitle = "";
    private String currentArtist = "";
    private Bitmap currentAlbumArt = null;
    private boolean isPlaying = false;
    private boolean isListeningForNotifications = false;
    private String lastDeliveredPackage = null;
    private String lastDeliveredTitle = null;
    private String lastDeliveredArtist = null;
    private Bitmap lastDeliveredArt = null;
    private boolean lastDeliveredPlaying = false;

    private final MediaNotificationListenerService.OnMediaInfoListener serviceObserver =
            (pkg, title, artist, albumArt, playing) -> {
                currentPackage = pkg != null ? pkg : "";
                currentTitle = title != null ? title : "";
                currentArtist = artist != null ? artist : "";
                currentAlbumArt = albumArt;
                isPlaying = playing;
                dispatchMediaUpdate(false);
            };
    
    private OnMediaInfoListener listener;
    
    public interface OnMediaInfoListener {
        void onMediaInfoChanged(String packageName, String title, String artist, Bitmap albumArt, boolean isPlaying);
        void onNotificationServiceConnected();
    }
    
    public NotificationMonitor(Activity activity) {
        this.activity = activity;
        this.handler = new Handler(Looper.getMainLooper());
    }
    
    public void setOnMediaInfoListener(OnMediaInfoListener l) {
        this.listener = l;
    }
    
    /**
     * Проверяет, выдано ли разрешение NotificationListenerService
     * Из-за особенностей системы BYD наличие права определяется по живому экземпляру службы
     * @return true если доступ есть, иначе false
     */
    public boolean checkNotificationListenerPermission() {
        try {
            ComponentName componentName = new ComponentName(activity, MediaNotificationListenerService.class);
            String serviceString = componentName.flattenToString();
            
            android.util.Log.i(TAG, "═══════════════════════════════════════════════════════════");
            android.util.Log.i(TAG, "[Проверка уведомлений] Служба: " + serviceString);
            
            if (MediaNotificationListenerService.getInstance() != null) {
                android.util.Log.i(TAG, "[Проверка уведомлений] ✓ MediaNotificationListenerService запущен, доступ разрешён");
                android.util.Log.i(TAG, "═══════════════════════════════════════════════════════════");
                return true;
            }
            
            android.util.Log.w(TAG, "[Проверка уведомлений] ✗ MediaNotificationListenerService не запущен");
            android.util.Log.w(TAG, "[Проверка уведомлений] Подсказка: включите доступ к уведомлениям для OceanLauncher в настройках");
            android.util.Log.i(TAG, "═══════════════════════════════════════════════════════════");
            return false;
            
        } catch (Exception e) {
            android.util.Log.e(TAG, "[Проверка уведомлений] Ошибка проверки: " + e.getMessage());
            return false;
        }
    }

    
    /**
     * Проверяет и запрашивает разрешение NotificationListenerService
     * @return true если право уже выдано, иначе false
     */
    public boolean checkAndRequestNotificationPermission() {
        boolean hasPermission = checkNotificationListenerPermission();
        
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Проверка уведомлений] Статус: " + (hasPermission ? "✓ Разрешено" : "✗ Не разрешено"));
        
        if (!hasPermission) {
            Log.d(TAG, "[Проверка уведомлений] Требуется разрешение для отслеживания музыки");
        } else {
            Log.d(TAG, "[Проверка уведомлений] ✓ Доступ к уведомлениям предоставлен");
        }
        
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        return hasPermission;
    }
    
    /**
     * Перезапуск мониторинга (после выдачи прав через ADB)
     */
    public void restartMonitoring() {
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
        Log.i(TAG, "[Перезапуск] Повторная проверка прав и запуск мониторинга...");
        
        stopMonitoring();
        
        android.os.Handler mainHandler = new android.os.Handler(activity.getMainLooper());
        mainHandler.postDelayed(() -> {
            boolean hasPermission = checkNotificationListenerPermission();
            
            if (hasPermission) {
                Log.i(TAG, "[Перезапуск] ✓ Доступ получен, запуск мониторинга...");
                startMonitoring();
            } else {
                Log.w(TAG, "[Перезапуск] ✗ Доступ не предоставлен, выполните авторизацию через ADB");
            }
            
            Log.i(TAG, "═══════════════════════════════════════════════════════════");
        }, 500);
    }
    
    /**
     * Проверить доступ и сразу запустить мониторинг
     */
    public boolean checkPermissionAndStart() {
        boolean hasPermission = checkNotificationListenerPermission();
        
        Log.d(TAG, "[Проверка прав] Текущий статус: " + (hasPermission ? "✓ Разрешено" : "✗ Не разрешено"));
        
        if (hasPermission) {
            MediaNotificationListenerService.addMediaObserver(serviceObserver);
            if (!isListeningForNotifications) {
                Log.d(TAG, "[Проверка прав] Доступ есть, запуск мониторинга...");
                registerBroadcastReceiver();
                
                android.os.Handler mainHandler = new android.os.Handler(activity.getMainLooper());
                mainHandler.postDelayed(() -> {
                    if (MediaNotificationListenerService.getInstance() != null) {
                        Log.d(TAG, "[Проверка прав] ✓ MediaNotificationListenerService подключён");
                        if (listener != null) {
                            listener.onNotificationServiceConnected();
                        }
                        refreshFromNotificationService();
                    } else {
                        Log.d(TAG, "[Проверка прав] MediaNotificationListenerService ещё запускается...");
                    }
                }, 500);
            }
            return true;
        } else {
            Log.w(TAG, "[Проверка прав] ✗ Нет доступа, мониторинг невозможен");
            return false;
        }
    }
    
    public void startMonitoring() {
        try {
            Log.d(TAG, "=== START MONITORING ===");
            
            if (!checkAndRequestNotificationPermission()) {
                Log.d(TAG, "NotificationListenerService permission not granted, requesting permission...");
                return;
            }
            
            Log.d(TAG, "NotificationListenerService permission granted, starting monitoring...");
            MediaNotificationListenerService.addMediaObserver(serviceObserver);
            registerBroadcastReceiver();
            
            Log.d(TAG, "Broadcast receiver registered");
            
            handler.postDelayed(() -> {
                if (MediaNotificationListenerService.getInstance() != null) {
                    Log.d(TAG, "NotificationListenerService is now available!");
                    if (listener != null) {
                        listener.onNotificationServiceConnected();
                    }
                    refreshFromNotificationService();
                } else {
                    Log.d(TAG, "NotificationListenerService not yet available, waiting...");
                }
            }, 400);
            
        } catch (Exception e) {
            Log.e(TAG, "Error starting monitor: " + e.getMessage(), e);
            Toast.makeText(activity, "Не удалось запустить отслеживание: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
    
    private void registerBroadcastReceiver() {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                
                String action = intent.getAction();
                Log.d(TAG, "Received broadcast: " + action);
                
                if (action != null && (action.contains("music") || 
                    action.contains("metachanged") || 
                    action.contains("playstate"))) {
                    handleMusicIntent(intent);
                }
            }
        };
        
        IntentFilter filter = new IntentFilter();
        filter.addAction("com.android.music.metachanged");
        filter.addAction("com.android.music.playstatechanged");
        filter.addAction("com.android.music.musicservicecommand");
        filter.addAction("com.htc.music.metachanged");
        filter.addAction("com.htc.music.playstatechanged");
        filter.addAction("fm.last.android.metachanged");
        filter.addAction("com.spotify.music.playbackstatechanged");
        filter.addAction("com.spotify.music.metadatachanged");
        filter.addAction("ru.yandex.music.metachanged");
        filter.addAction("ru.yandex.music.playstatechanged");
        filter.addAction("com.badmanners2.metachanged");
        filter.addAction("com.badmanners2.playstatechanged");
        
        try {
            ContextCompat.registerReceiver(activity, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
            Log.d(TAG, "BroadcastReceiver registered successfully");
            isListeningForNotifications = true;
        } catch (Exception e) {
            Log.e(TAG, "Error registering receiver: " + e.getMessage());
        }
    }
    
    private void handleMusicIntent(Intent intent) {
        try {
            String artist = null;
            String title = null;
            
            if (intent.hasExtra("artist")) {
                artist = intent.getStringExtra("artist");
            }
            if (intent.hasExtra("track")) {
                title = intent.getStringExtra("track");
            }
            if ((title == null || title.isEmpty()) && intent.hasExtra("title")) {
                title = intent.getStringExtra("title");
            }
            if ((artist == null || artist.isEmpty()) && intent.hasExtra("artist")) {
                artist = intent.getStringExtra("artist");
            }
            
            if (title == null || title.isEmpty()) {
                Log.d(TAG, "No music title in intent");
                return;
            }
            
            if (artist == null) artist = "Неизвестный исполнитель";
            
            currentPackage = "music.broadcast";
            currentTitle = title;
            currentArtist = artist;

            dispatchMediaUpdate(true);
            
        } catch (Exception e) {
            Log.e(TAG, "Error handling music intent: " + e.getMessage());
        }
    }
    
    private void dispatchMediaUpdate(boolean force) {
        if (listener == null) return;
        boolean changed = force
                || !java.util.Objects.equals(currentPackage, lastDeliveredPackage)
                || !java.util.Objects.equals(currentTitle, lastDeliveredTitle)
                || !java.util.Objects.equals(currentArtist, lastDeliveredArtist)
                || currentAlbumArt != lastDeliveredArt
                || isPlaying != lastDeliveredPlaying;
        if (!changed) {
            return;
        }
        lastDeliveredPackage = currentPackage;
        lastDeliveredTitle = currentTitle;
        lastDeliveredArtist = currentArtist;
        lastDeliveredArt = currentAlbumArt;
        lastDeliveredPlaying = isPlaying;

        final String pkg = currentPackage;
        final String title = currentTitle;
        final String artist = currentArtist;
        final Bitmap art = currentAlbumArt;
        final boolean playing = isPlaying;
        handler.post(() -> {
            if (listener != null) {
                listener.onMediaInfoChanged(pkg, title, artist, art, playing);
            }
        });
    }
    
    public void refreshFromNotificationService() {
        MediaNotificationListenerService service = MediaNotificationListenerService.getInstance();
        if (service != null) {
            MediaNotificationListenerService.addMediaObserver(serviceObserver);
            String pkg = service.getCurrentPackage();
            String title = service.getCurrentTitle();
            String artist = service.getCurrentArtist();
            Bitmap art = service.getCurrentAlbumArt();
            boolean playing = service.isPlaying();
            
            currentPackage = pkg != null ? pkg : "";
            currentTitle = title != null ? title : "";
            currentArtist = artist != null ? artist : "";
            currentAlbumArt = art;
            isPlaying = playing;

            if (!currentPackage.isEmpty()) {
                dispatchMediaUpdate(false);
            }
        }
    }

    
    public boolean isPlaying() {
        return isPlaying;
    }
    
    public MediaController getMediaController() {
        MediaNotificationListenerService service = MediaNotificationListenerService.getInstance();
        if (service != null) {
            return service.getMediaController();
        }
        return null;
    }
    
    public boolean isListeningForNotifications() {
        return isListeningForNotifications;
    }
    
    public void stopMonitoring() {
        MediaNotificationListenerService.removeMediaObserver(serviceObserver);
        try {
            if (executor != null) {
                executor.shutdownNow();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error stopping monitor: " + e.getMessage());
        }
    }
}
