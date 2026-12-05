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
     * 检查NotificationListenerService权限是否已授权
     * 由于比亚迪系统限制，我们通过服务实例来判断权限是否已授予
     * @return true如果已授权，false如果未授权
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
            android.util.Log.w(TAG, "[Проверка уведомлений] Подсказка: включите доступ к уведомлениям для Youth Desktop в настройках");
            android.util.Log.i(TAG, "═══════════════════════════════════════════════════════════");
            return false;
            
        } catch (Exception e) {
            android.util.Log.e(TAG, "[Проверка уведомлений] Ошибка проверки: " + e.getMessage());
            return false;
        }
    }

    
    /**
     * 检查并请求NotificationListenerService权限
     * @return true如果已有权限，false如果需要请求权限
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
                    } else {
                        Log.d(TAG, "[Проверка прав] MediaNotificationListenerService ещё запускается...");
                    }
                }, 3000);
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
            registerBroadcastReceiver();
            
            Toast.makeText(activity, "Отслеживание воспроизведения музыки...", Toast.LENGTH_SHORT).show();
            Log.d(TAG, "Broadcast receiver registered");
            
            handler.postDelayed(() -> {
                if (MediaNotificationListenerService.getInstance() != null) {
                    Log.d(TAG, "NotificationListenerService is now available!");
                    if (listener != null) {
                        listener.onNotificationServiceConnected();
                    }
                } else {
                    Log.d(TAG, "NotificationListenerService not yet available, waiting...");
                }
            }, 3000);
            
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

            updateUI();
            
        } catch (Exception e) {
            Log.e(TAG, "Error handling music intent: " + e.getMessage());
        }
    }
    
    private void updateUI() {
        if (listener != null && !currentTitle.isEmpty()) {
            handler.post(() -> {
                listener.onMediaInfoChanged(currentPackage, currentTitle, currentArtist, 
                                      currentAlbumArt, isPlaying);
            });
        }
    }
    
    public void refreshFromNotificationService() {
        MediaNotificationListenerService service = MediaNotificationListenerService.getInstance();
        if (service != null) {
            String pkg = service.getCurrentPackage();
            String title = service.getCurrentTitle();
            String artist = service.getCurrentArtist();
            Bitmap art = service.getCurrentAlbumArt();
            boolean playing = service.isPlaying();
            
            if (pkg != null && !pkg.isEmpty()) {
                currentPackage = pkg;
                currentTitle = title != null ? title : "";
                currentArtist = artist != null ? artist : "";
                currentAlbumArt = art;
                isPlaying = playing;
                
                updateUI();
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
        try {
            if (executor != null) {
                executor.shutdownNow();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error stopping monitor: " + e.getMessage());
        }
    }
}
