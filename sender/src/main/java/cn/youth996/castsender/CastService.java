package cn.youth996.castsender;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * Foreground-служба трансляции экрана: хранит MediaProjection и запускает сессию захвата.
 * С Android 14 захват экрана обязан работать в foreground-службе типа mediaProjection.
 */
public class CastService extends Service {

    private static final String TAG = "CastService";

    static final String ACTION_STATE = "cn.youth996.castsender.STATE";
    static final String EXTRA_STATE = "state";
    static final String EXTRA_RESULT_CODE = "result_code";
    static final String EXTRA_RESULT_DATA = "result_data";
    static final String EXTRA_HOST = "host";
    static final String EXTRA_FRAME_RATE = "frame_rate";
    static final String EXTRA_ASPECT = "aspect";
    static final String EXTRA_FILL_MODE = "fill_mode";

    private static final String CHANNEL_ID = "cast_sender";
    private static final int NOTIFICATION_ID = 7010;

    /** Активный экземпляр службы для обновления конфигурации во время трансляции */
    private static volatile CastService sActive;

    private MediaProjection projection;
    private ScreenCastSession session;

    static void start(Context context, int resultCode, Intent resultData, String host,
                      int frameRate, float aspect, int fillMode) {
        Intent intent = new Intent(context, CastService.class);
        intent.putExtra(EXTRA_RESULT_CODE, resultCode);
        intent.putExtra(EXTRA_RESULT_DATA, resultData);
        intent.putExtra(EXTRA_HOST, host);
        intent.putExtra(EXTRA_FRAME_RATE, frameRate);
        intent.putExtra(EXTRA_ASPECT, aspect);
        intent.putExtra(EXTRA_FILL_MODE, fillMode);
        context.startForegroundService(intent);
    }

    /**
     * Изменяет пропорции/режим заполнения во время трансляции с отправкой на ГУ
     */
    static void updateDisplayConfig(float aspect, int fillMode) {
        CastService service = sActive;
        if (service != null && service.session != null) {
            service.session.updateDisplayConfig(aspect, fillMode);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sActive = this;
        createChannel();
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        Notification notification = builder
                .setSmallIcon(R.drawable.ic_cast_notification)
                .setContentTitle("OceanCast")
                .setContentText("Идёт трансляция экрана на ГУ")
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            broadcast("Ошибка запуска службы");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (session != null) {
            return START_NOT_STICKY;
        }
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA);
        String host = intent.getStringExtra(EXTRA_HOST);
        int frameRate = intent.getIntExtra(EXTRA_FRAME_RATE, 30);
        float aspect = intent.getFloatExtra(EXTRA_ASPECT, 0f);
        int fillMode = intent.getIntExtra(EXTRA_FILL_MODE, ScreenCastSession.FILL_FIT);
        if (resultData == null || host == null || host.isEmpty()) {
            broadcast("Не указаны параметры трансляции");
            stopSelf();
            return START_NOT_STICKY;
        }
        MediaProjectionManager manager =
                (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        projection = manager == null ? null : manager.getMediaProjection(resultCode, resultData);
        if (projection == null) {
            broadcast("Ошибка разрешения на захват экрана");
            stopSelf();
            return START_NOT_STICKY;
        }
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                Log.i(TAG, "Система остановила трансляцию");
                broadcast("Система остановила трансляцию");
                stopSelf();
            }
        }, null);
        session = new ScreenCastSession(this, projection, host, frameRate, aspect, fillMode,
                this::broadcast);
        session.start();
        broadcast("Подключение к " + host + ":" + ScreenCastSession.PORT);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (sActive == this) {
            sActive = null;
        }
        if (session != null) {
            session.stop();
            session = null;
        }
        if (projection != null) {
            try {
                projection.stop();
            } catch (Exception ignored) {
            }
            projection = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void broadcast(String state) {
        Intent intent = new Intent(ACTION_STATE);
        intent.setPackage(getPackageName());
        intent.putExtra(EXTRA_STATE, state);
        sendBroadcast(intent);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "OceanCast",
                NotificationManager.IMPORTANCE_LOW);
        manager.createNotificationChannel(channel);
    }
}
