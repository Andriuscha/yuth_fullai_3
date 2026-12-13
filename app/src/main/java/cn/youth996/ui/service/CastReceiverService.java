package cn.youth996.ui.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import cn.youth996.ui.R;
import cn.youth996.ui.core.CastReceiverManager;

/**
 * 手机投屏前台服务
 *
 * 仅用于在投屏期间保活进程；实际的 TCP 收发与解码由
 * {@link CastReceiverManager} 单例完成（与桌面同进程，可直接持有 TextureView 的 Surface）。
 * 生命周期跟随桌面：打开投屏卡片时启动，关闭卡片 / 桌面销毁时停止。
 */
public class CastReceiverService extends Service {

    private static final String TAG = "CastReceiverService";
    private static final String CHANNEL_ID = "cast_receiver";
    private static final int NOTIFICATION_ID = 9010;

    public static void start(Context context) {
        Intent intent = new Intent(context, CastReceiverService.class);
        ContextCompat.startForegroundService(context, intent);
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, CastReceiverService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
        CastReceiverManager.get().start(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        CastReceiverManager.get().start(this);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        CastReceiverManager.get().stop();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Трансляция с телефона",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Поддержание работы приёма трансляции с телефона");
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_youth)
                .setContentTitle("Трансляция с телефона")
                .setContentText("Ожидание подключения телефона")
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }
}
