package cn.youth996.ui.core;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import cn.youth996.ui.R;
import cn.youth996.ui.adb.AdbEnhancedClient;

/**
 * Менеджер множественных окон PiP (реализация через приватный VirtualDisplay)
 *
 * Принцип работы:
 *   1. Для каждого окна PiP создаётся отдельный VirtualDisplay (PRESENTATION-экран без запроса записи экрана)
 *   2. TextureView выводит картинку виртуального экрана на карточку рабочего стола с нулевым копированием
 *   3. Локальный ADB shell запускает целевое приложение на виртуальном экране через {@code am start --display <id>}
 *   4. Касания передаются по displayId через TouchServer на стороне shell
 *
 * Преимущества перед старым подходом MediaProjection:
 *   - Не требует системного диалога подтверждения записи экрана
 *   - Не упирается в ограничение Android 14 (один MediaProjection = один экран),
 *     позволяет держать несколько окон PiP одновременно
 *   - Прямой вывод в TextureView без покадрового копирования Bitmap
 *
 * Требования: Android 13+ (публичный API DisplayManager#createVirtualDisplay)
 * и включённый локальный ADB на порту 5555 для запуска приложений на виртуальном экране.
 */
public final class PipDisplayManager {

    private static final String TAG = "PipDisplayManager";

    /** Имя пакета, переданное через Intent для открытия в PiP */
    public static final String EXTRA_PIP_PACKAGE = "extra_pip_package";

    /** Колбэк окончания перетаскивания/масштабирования окна PiP для сохранения параметров по умолчанию */
    public interface BoundsChangeListener {
        void onBoundsChanged(String packageName, int x, int y, int width, int height);
    }

    /** Флаг виртуального экрана: PRESENTATION-экран может размещать окна приложений */
    private static final int VIRTUAL_DISPLAY_FLAGS = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION;

    /** Минимальный размер окна при масштабировании (dp) */
    private static final int MIN_WIDTH_DP = 240;
    private static final int MIN_HEIGHT_DP = 160;

    /**
     * Виртуальное окно больше не содержит верхней плашки с названием,
     * поэтому TextureView занимает 100% высоты карточки.
     */
    private static final int PIP_HEADER_DP = 0;

    private static final String TOUCH_JAR_ASSET = "pip_touch_server.jar";
    private static final String TOUCH_JAR_REMOTE = "/data/local/tmp/pip_touch_server.jar";
    private static final String TOUCH_LOG_REMOTE = "/data/local/tmp/pip_touch.log";
    /** Исключаем сам shell-процесс (чтобы pkill -f не убил текущую команду с TouchServer) */
    private static final String KILL_TOUCH_SERVER_CMD =
            "for p in $(pgrep -f 'cn.youth996.pip.TouchServe[r]'); do [ $p -ne $$ ] && kill $p 2>/dev/null; done";

    private static PipDisplayManager sInstance;

    public static synchronized PipDisplayManager get() {
        if (sInstance == null) {
            sInstance = new PipDisplayManager();
        }
        return sInstance;
    }

    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private Activity host;
    private FrameLayout layer;
    private boolean layerOwned;
    private Context appContext;
    private boolean touchServerReady;
    private BoundsChangeListener boundsChangeListener;

    private PipDisplayManager() {
    }

    /**
     * Привязка к главной Activity рабочего стола и контейнеру оверлея
     */
    public void attach(Activity activity, FrameLayout overlay) {
        if (activity == null) {
            return;
        }
        if (host == activity && layer == overlay) {
            return;
        }
        if (host != null && host != activity) {
            // При пересоздании Activity нельзя сразу освобождать VirtualDisplay: иначе задачи внутри
            // улетят на главный экран и перекроют лаунчер. Сохраняем экраны и переносим карточки.
            rebindToHost(activity, overlay);
            return;
        }
        host = activity;
        layer = overlay;
        layerOwned = false;
        appContext = activity.getApplicationContext();
    }

    /**
     * Пересоздание Activity рабочего стола: сохраняем виртуальные экраны и задачи, пересоздаём только карточки
     */
    private void rebindToHost(Activity activity, FrameLayout overlay) {
        Log.i(TAG, "Пересоздание рабочего стола, перенос окон PiP");
        List<Session> visibleSessions = new ArrayList<>();
        for (Session session : sessions.values()) {
            if (session.card != null) {
                visibleSessions.add(session);
            }
            if (session.card != null && session.card.getParent() instanceof ViewGroup) {
                ((ViewGroup) session.card.getParent()).removeView(session.card);
            }
            session.card = null;
            session.textureView = null;
            detachSurface(session);
        }
        host = activity;
        layer = overlay;
        layerOwned = false;
        appContext = activity.getApplicationContext();
        if (layer == null) {
            return;
        }
        for (Session session : visibleSessions) {
            if (session.display != null) {
                createCard(session);
                // После создания нового окна синхронизируем размер виртуального экрана под карточку
                resizeDisplay(session);
            }
        }
    }

    /**
     * Уничтожение Activity рабочего стола: освобождаем ресурсы только если текущий хост актуален,
     * чтобы старый экземпляр не закрыл новые окна PiP
     */
    public void detach(Activity activity) {
        if (host == activity) {
            releaseAll();
        }
    }

    /**
     * Возврат на рабочий стол: переподключаем вывод и возвращаем задачи приложений на виртуальный экран
     * (аналогично логике resumeAmapFloatMap для плавающей карты)
     */
    public void resumeAll(Activity activity) {
        if (activity == null || host != activity) {
            return;
        }
        for (Session session : new ArrayList<>(sessions.values())) {
            if (session.card == null) {
                continue;
            }
            attachSurface(session);
            // При возврате на стол принудительно синхронизируем размер виртуального экрана и буфера с карточкой,
            // чтобы система в фоне не исказила пропорции
            resizeDisplay(session);
            ensureOnDisplay(session);
        }
    }

    /**
     * Уход рабочего стола в фон: приостанавливаем вывод (аналогично pauseAmapFloatMap),
     * виртуальные экраны и задачи сохраняются для мгновенного восстановления
     */
    public void pauseAll(Activity activity) {
        if (activity == null || host != activity) {
            return;
        }
        for (Session session : new ArrayList<>(sessions.values())) {
            if (session.card != null) {
                detachSurface(session);
            }
        }
    }

    /**
     * Проверяет, открыто ли сейчас окно PiP указанного приложения
     */
    public boolean isShowing(String packageName) {
        Session session = sessions.get(packageName);
        return session != null && session.card != null;
    }

    /**
     * Устанавливает колбэк окончания перетаскивания/масштабирования
     */
    public void setBoundsChangeListener(BoundsChangeListener listener) {
        this.boundsChangeListener = listener;
    }

    private void notifyBoundsChanged(Session session) {
        BoundsChangeListener listener = boundsChangeListener;
        if (listener != null) {
            listener.onBoundsChanged(session.packageName,
                    session.x, session.y, session.width, session.height);
        }
    }

    /**
     * Открывает окно PiP для указанного приложения (поддерживается несколько окон одновременно)
     *
     * @return true если окно создано
     */
    public boolean show(Activity activity, String packageName) {
        return showInternal(activity, packageName, -1, -1, -1, -1);
    }

    /**
     * Открывает окно PiP в заданной позиции и размере (для замены карточек рабочего стола)
     *
     * Если окно уже существует — обновляет только позицию и размер без перезапуска приложения.
     *
     * @return true если окно создано или обновлено
     */
    public boolean show(Activity activity, String packageName,
                        int x, int y, int width, int height) {
        return showInternal(activity, packageName, x, y, width, height);
    }

    private boolean showInternal(Activity activity, String packageName,
                                 int x, int y, int width, int height) {
        if (activity == null || packageName == null || packageName.isEmpty()) {
            return false;
        }
        ensureAttached(activity);
        if (layer == null) {
            Log.w(TAG, "Слой PiP недоступен");
            return false;
        }
        boolean explicitBounds = width > 0 && height > 0;

        Session existing = sessions.get(packageName);
        if (existing != null && existing.card != null) {
            if (explicitBounds) {
                applyExplicitBounds(existing, x, y, width, height);
            }
            layer.bringChildToFront(existing.card);
            // Задача могла вернуться на главный экран (например, после пересоздания стола) — переподключаем и возвращаем
            attachSurface(existing);
            ensureOnDisplay(existing);
            return true;
        }

        ComponentName component = resolveLaunchComponent(packageName);
        if (component == null) {
            toast("Это приложение не поддерживает запуск в PiP");
            return false;
        }

        Session session = existing;
        if (session == null) {
            session = new Session(packageName, component.flattenToShortString());
            sessions.put(packageName, session);
        }
        if (explicitBounds) {
            applyExplicitBounds(session, x, y, width, height);
        } else if (session.width <= 0 || session.height <= 0) {
            applyDefaultBounds(session);
        }

        createCard(session);
        if (session.display == null && !createDisplay(session)) {
            removeCard(session);
            return false;
        }
        attachSurface(session);
        launchOnDisplay(session);
        ensureTouchServer();
        Log.i(TAG, "Окно PiP открыто: " + packageName + " display=" + session.displayId);
        return true;
    }

    /**
     * Использует переданный прямоугольник как размер окна и виртуального экрана
     */
    private void applyExplicitBounds(Session session, int x, int y, int width, int height) {
        DisplayMetrics metrics = host.getResources().getDisplayMetrics();
        boolean sizeChanged = session.width != width || session.height != height;
        session.width = width;
        session.height = height;
        session.x = x;
        session.y = y;
        if (session.dpi <= 0) {
            session.dpi = metrics.densityDpi;
        }
        if (session.card != null) {
            FrameLayout.LayoutParams params =
                    (FrameLayout.LayoutParams) session.card.getLayoutParams();
            params.width = width;
            params.height = height;
            params.leftMargin = x;
            params.topMargin = y;
            session.card.setLayoutParams(params);
        }
        if (session.display != null && sizeChanged) {
            resizeDisplay(session);
        }
    }

    /**
     * Закрывает окно PiP
     *
     * Отключает только вывод и убирает карточку, сохраняя виртуальный экран и задачу приложения
     * для мгновенного повторного открытия без потери состояния.
     */
    public void hide(String packageName) {
        Session session = sessions.get(packageName);
        if (session == null) {
            return;
        }
        detachSurface(session);
        removeCard(session);
        Log.i(TAG, "Окно PiP скрыто: " + packageName);
    }

    /**
     * Освобождает все ресурсы PiP (при уничтожении рабочего стола)
     */
    public void releaseAll() {
        releaseAllInternal(true);
    }

    private void releaseAllInternal(boolean killTouchServer) {
        for (Session session : new ArrayList<>(sessions.values())) {
            detachSurface(session);
            removeCard(session);
            releaseDisplay(session);
        }
        sessions.clear();
        PipTouchClient.get().close();
        if (killTouchServer && appContext != null) {
            runShell(KILL_TOUCH_SERVER_CMD, null);
        }
        touchServerReady = false;
        boundsChangeListener = null;
        if (layer != null && layerOwned && layer.getParent() instanceof ViewGroup) {
            ((ViewGroup) layer.getParent()).removeView(layer);
        }
        layer = null;
        layerOwned = false;
        host = null;
    }

    // ==================== View и виртуальный экран ====================

    private void ensureAttached(Activity activity) {
        if (host == activity && layer != null) {
            return;
        }
        host = activity;
        appContext = activity.getApplicationContext();
        if (layer == null) {
            ViewGroup content = activity.findViewById(android.R.id.content);
            layer = new FrameLayout(activity);
            layer.setClipChildren(false);
            layer.setClipToPadding(false);
            content.addView(layer, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            layerOwned = true;
        }
    }

    private void applyDefaultBounds(Session session) {
        DisplayMetrics metrics = host.getResources().getDisplayMetrics();
        int width = (int) (metrics.widthPixels * 0.34f);
        width = Math.max(dp(360), Math.min(width, (int) (metrics.widthPixels * 0.55f)));
        int height = (int) (width * 0.62f);
        session.width = width;
        session.height = height;
        session.dpi = metrics.densityDpi;

        int step = dp(28);
        int index = sessions.size();
        session.x = Math.max(0, metrics.widthPixels - width - dp(24) - (index % 3) * step);
        session.y = dp(48) + (index % 4) * step;
    }

    private boolean createDisplay(Session session) {
        try {
            DisplayManager displayManager =
                    (DisplayManager) host.getSystemService(Context.DISPLAY_SERVICE);
            int width = Math.max(1, session.width);
            int height = contentHeight(session);
            VirtualDisplay display = displayManager.createVirtualDisplay(
                    "youth_pip_" + session.packageName,
                    width, height, session.dpi,
                    null, VIRTUAL_DISPLAY_FLAGS);
            if (display == null || display.getDisplay() == null) {
                Log.e(TAG, "Не удалось создать виртуальный экран");
                toast("Ошибка PiP: не удалось создать виртуальный экран");
                return false;
            }
            session.display = display;
            session.displayId = display.getDisplay().getDisplayId();
            Log.i(TAG, "Виртуальный экран создан: display=" + session.displayId
                    + " карточка=" + session.width + "x" + session.height
                    + " видео=" + width + "x" + height);
            return true;
        } catch (Throwable e) {
            // До Android 13 метод является скрытым API и может блокироваться (NoSuchMethodError / SecurityException)
            Log.e(TAG, "Исключение создания виртуального экрана: " + e, e);
            toast("Ошибка PiP: виртуальный экран не поддерживается системой");
            return false;
        }
    }

    private void createCard(Session session) {
        View card = LayoutInflater.from(host).inflate(R.layout.layout_pip_card, layer, false);
        card.setClipToOutline(true);
        TextView close = card.findViewById(R.id.pip_card_close);
        View dragHandle = card.findViewById(R.id.pip_card_drag_handle);
        View resize = card.findViewById(R.id.pip_card_resize);
        TextureView textureView = card.findViewById(R.id.pip_card_texture);

        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams(session.width, session.height);
        params.leftMargin = session.x;
        params.topMargin = session.y;
        layer.addView(card, params);
        layer.bringChildToFront(card);

        session.card = card;
        session.textureView = textureView;

        close.setOnClickListener(v -> hide(session.packageName));
        setupDrag(session, dragHandle);
        setupResize(session, resize);
        textureView.setOnTouchListener((v, event) -> {
            forwardTouch(session, event);
            return true;
        });
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int width, int height) {
                attachSurface(session);
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surfaceTexture, int width, int height) {
                surfaceTexture.setDefaultBufferSize(
                        Math.max(1, session.width), contentHeight(session));
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
                detachSurfaceAndReleaseLater(session, surfaceTexture);
                return false;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {
            }
        });
        attachSurface(session);
    }

    private void attachSurface(Session session) {
        if (session.display == null || session.textureView == null) {
            return;
        }
        SurfaceTexture surfaceTexture = session.textureView.getSurfaceTexture();
        if (surfaceTexture == null) {
            return;
        }
        try {
            surfaceTexture.setDefaultBufferSize(
                    Math.max(1, session.width), contentHeight(session));
            if (session.surface != null) {
                session.display.setSurface(null);
                final Surface oldSurface = session.surface;
                session.surface = null;
                main.postDelayed(() -> releaseSurfaceQuietly(oldSurface), 150L);
            }
            session.surface = new Surface(surfaceTexture);
            session.display.setSurface(session.surface);
        } catch (Exception e) {
            Log.e(TAG, "Ошибка привязки поверхности виртуального экрана: " + e.getMessage());
        }
    }

    private void detachSurface(Session session) {
        detachSurfaceAndReleaseLater(session, null);
    }

    private void detachSurfaceAndReleaseLater(Session session, final SurfaceTexture destroyedTexture) {
        try {
            if (session.display != null) {
                session.display.setSurface(null);
            }
        } catch (Exception ignored) {
        }
        final Surface oldSurface = session.surface;
        session.surface = null;
        if (oldSurface != null || destroyedTexture != null) {
            main.postDelayed(() -> {
                releaseSurfaceQuietly(oldSurface);
                if (destroyedTexture != null) {
                    try {
                        destroyedTexture.release();
                    } catch (Exception ignored) {
                    }
                }
            }, 150L);
        }
    }

    private static void releaseSurfaceQuietly(Surface surface) {
        if (surface != null) {
            try {
                surface.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void removeCard(Session session) {
        if (session.card != null && layer != null) {
            layer.removeView(session.card);
        }
        session.card = null;
        session.textureView = null;
    }

    private void releaseDisplay(Session session) {
        if (session.display != null) {
            try {
                session.display.release();
            } catch (Exception ignored) {
            }
        }
        session.display = null;
        session.displayId = -1;
    }

    private void setupDrag(Session session, View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startLeft;
            private int startTop;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (session.card == null) {
                    return false;
                }
                FrameLayout.LayoutParams params =
                        (FrameLayout.LayoutParams) session.card.getLayoutParams();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startLeft = params.leftMargin;
                        startTop = params.topMargin;
                        if (layer != null) {
                            layer.bringChildToFront(session.card);
                        }
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int maxLeft = Math.max(0, layer.getWidth() - session.width);
                        int maxTop = Math.max(0, layer.getHeight() - session.height);
                        params.leftMargin = clamp(
                                startLeft + (int) (event.getRawX() - downRawX), 0, maxLeft);
                        params.topMargin = clamp(
                                startTop + (int) (event.getRawY() - downRawY), 0, maxTop);
                        session.card.setLayoutParams(params);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        session.x = params.leftMargin;
                        session.y = params.topMargin;
                        notifyBoundsChanged(session);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    /**
     * Масштабирование окна за правый нижний маркер; при отпускании обновляется разрешение виртуального экрана
     */
    private void setupResize(Session session, View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startWidth;
            private int startHeight;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (session.card == null) {
                    return false;
                }
                FrameLayout.LayoutParams params =
                        (FrameLayout.LayoutParams) session.card.getLayoutParams();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startWidth = params.width;
                        startHeight = params.height;
                        if (layer != null) {
                            layer.bringChildToFront(session.card);
                        }
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        // Ограничение сверху по доступному пространству оверлея, чтобы окно всегда помещалось целиком
                        int maxWidth = Math.max(dp(MIN_WIDTH_DP),
                                layer.getWidth() - params.leftMargin);
                        int maxHeight = Math.max(dp(MIN_HEIGHT_DP),
                                layer.getHeight() - params.topMargin);
                        params.width = clamp(
                                startWidth + (int) (event.getRawX() - downRawX),
                                dp(MIN_WIDTH_DP), maxWidth);
                        params.height = clamp(
                                startHeight + (int) (event.getRawY() - downRawY),
                                dp(MIN_HEIGHT_DP), maxHeight);
                        session.card.setLayoutParams(params);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        session.width = params.width;
                        session.height = params.height;
                        resizeDisplay(session);
                        notifyBoundsChanged(session);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    /**
     * Высота области содержимого виртуального экрана = высота карточки - высота заголовка.
     *
     * TextureView находится под шапкой карточки; виртуальный экран должен иметь именно эту
     * высоту, иначе низ изображения (включая нижние элементы управления) будет обрезан.
     */
    private int contentHeight(Session session) {
        return Math.max(1, session.height - dp(PIP_HEADER_DP));
    }

    /**
     * Синхронизирует разрешение виртуального экрана и размер буфера после изменения размера окна
     */
    private void resizeDisplay(Session session) {
        int width = Math.max(1, session.width);
        int height = contentHeight(session);
        try {
            SurfaceTexture surfaceTexture =
                    session.textureView != null ? session.textureView.getSurfaceTexture() : null;
            if (surfaceTexture != null) {
                surfaceTexture.setDefaultBufferSize(width, height);
            }
            if (session.display != null) {
                session.display.resize(width, height, session.dpi);
            }
            Log.i(TAG, "Размер PiP изменён: " + session.packageName
                    + " карточка=" + width + "x" + session.height
                    + " видео=" + width + "x" + height);
        } catch (Exception e) {
            Log.e(TAG, "Ошибка изменения размера виртуального экрана: " + e.getMessage());
        }
    }

    private void forwardTouch(Session session, MotionEvent event) {
        int action = event.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE
                && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
            return;
        }
        float x = event.getX();
        float y = event.getY();
        View view = session.textureView;
        int displayWidth = Math.max(1, session.width);
        int displayHeight = contentHeight(session);
        if (view != null && view.getWidth() > 0 && view.getHeight() > 0
                && (view.getWidth() != displayWidth || view.getHeight() != displayHeight)) {
            x *= (float) displayWidth / view.getWidth();
            y *= (float) displayHeight / view.getHeight();
        }
        PipTouchClient.get().send(session.displayId, action, x, y);
    }

    // ==================== Запуск приложения на виртуальный экран ====================

    private ComponentName resolveLaunchComponent(String packageName) {
        try {
            Intent intent = appContext.getPackageManager().getLaunchIntentForPackage(packageName);
            return intent != null ? intent.getComponent() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void launchOnDisplay(Session session) {
        if (session.displayId < 0) {
            return;
        }
        String watchdog = buildWatchdogCommand(session.packageName, session.displayId);
        String command = "am start --display " + session.displayId
                + " -n " + session.component + " > /dev/null 2>&1"
                + "; setsid sh -c '" + watchdog.replace("'", "'\\''") + "'"
                + " > /dev/null 2>&1 < /dev/null & echo PIP_WATCH_STARTED";
        Log.i(TAG, "Запуск приложения на виртуальном экране: " + session.component + " -> display " + session.displayId);
        runShell(command, error -> toast("Ошибка запуска PiP: проверьте, включён ли локальный ADB"));
    }

    /**
     * Проверяет, что задача приложения находится на нужном виртуальном экране.
     *
     * Если система перенесла задачу на главный экран:
     *   - Задача есть: перемещаем через am display move-stack без перезапуска;
     *   - Задача отсутствует (убита): запускаем заново через am start --display.
     */
    private void ensureOnDisplay(Session session) {
        if (session.displayId < 0 || session.component == null) {
            return;
        }
        final int displayId = session.displayId;
        // Существующую задачу перемещаем move-stack (сохраняя состояние),
        // новую запускаем через am start; при неудаче move-stack делаем fallback на am start.
        final String command = "LINE=$(am stack list | grep -B2 '" + session.packageName + "/'"
                + " | grep -E 'Stack id=|RootTask id=' | head -1)"
                + "; SID=$(echo \"$LINE\" | cut -d= -f2 | cut -d' ' -f1)"
                + "; CUR=$(echo \"$LINE\" | grep -o 'displayId=[0-9]*' | cut -d= -f2)"
                + "; if [ -z \"$SID\" ]; then"
                + " am start --display " + displayId + " -n " + session.component + " > /dev/null 2>&1;"
                + " elif [ \"$CUR\" != \"" + displayId + "\" ]; then"
                + " am display move-stack $SID " + displayId + " > /dev/null 2>&1"
                + " || am start --display " + displayId + " -n " + session.component + " > /dev/null 2>&1;"
                + " fi";
        io.execute(() -> {
            try {
                runShellSync(command);
            } catch (Exception e) {
                Log.e(TAG, "Ошибка восстановления приложения PiP: " + e.getMessage());
            }
        });
    }

    /**
     * Периодический сторож задачи: внутренние переходы в приложении могут вернуть его на главный экран
     *
     * Важно: на Android 10 am stack list выводит «Stack id=N», поэтому шаблон «RootTask id=N»
     * не срабатывает и сторож не найдёт id стека — приложение нельзя будет вернуть обратно.
     */
    private static String buildWatchdogCommand(String packageName, int displayId) {
        return "for i in 1 2 3 4 5 6 7 8 9 10 11 12; do sleep 1"
                + "; LINE=$(am stack list | grep -B2 '" + packageName + "/'"
                + " | grep -E 'Stack id=|RootTask id=' | head -1)"
                + "; SID=$(echo \"$LINE\" | cut -d= -f2 | cut -d' ' -f1)"
                + "; CUR=$(echo \"$LINE\" | grep -o 'displayId=[0-9]*' | cut -d= -f2)"
                + "; if [ -n \"$SID\" ] && [ \"$CUR\" != \"" + displayId + "\" ]; then"
                + " am display move-stack $SID " + displayId + " > /dev/null 2>&1; echo PIP_MOVED_$SID; fi"
                + "; done; echo PIP_WATCH_DONE";
    }

    // ==================== Служба касаний shell ====================

    /**
     * Проверяет, что служба касаний shell запущена (один процесс обслуживает все виртуальные экраны)
     */
    private void ensureTouchServer() {
        io.execute(() -> {
            if (touchServerReady) {
                return;
            }
            try {
                byte[] jarBytes = readAsset(TOUCH_JAR_ASSET);
                String localMd5 = md5Hex(jarBytes);
                String check = runShellSync("MD5=$(md5sum " + TOUCH_JAR_REMOTE
                        + " 2>/dev/null | cut -d' ' -f1); PID=$(pgrep -f 'cn.youth996.pip.TouchServe[r]');"
                        + " echo \"MD5=${MD5};PID=${PID};END\"");
                boolean jarReady = check != null && check.contains("MD5=" + localMd5 + ";");
                boolean running = check != null && check.contains("PID=") && !check.contains("PID=;END");

                if (running && jarReady) {
                    Log.i(TAG, "Служба касаний уже запущена");
                    touchServerReady = true;
                    return;
                }

                if (!jarReady) {
                    String base64 = Base64.encodeToString(jarBytes, Base64.NO_WRAP);
                    final int chunkSize = 900;
                    for (int i = 0; i < base64.length(); i += chunkSize) {
                        String part = base64.substring(i, Math.min(i + chunkSize, base64.length()));
                        String redirect = (i == 0) ? ">" : ">>";
                        runShellSync("echo -n " + part + " " + redirect
                                + " /data/local/tmp/pip_touch.b64; echo OK");
                    }
                    runShellSync("base64 -d /data/local/tmp/pip_touch.b64 > " + TOUCH_JAR_REMOTE
                            + "; rm -f /data/local/tmp/pip_touch.b64; echo PIP_TOUCH_PUSHED");
                } else {
                    Log.i(TAG, "JAR службы касаний не изменился, отправка пропущена");
                }

                // Важно: kill и start должны выполняться разными командами,
                // иначе pgrep -f совпадёт с аргументами запуска в той же строке и убьёт текущий shell
                runShellSync(KILL_TOUCH_SERVER_CMD + "; echo PIP_TOUCH_KILLED");
                // setsid отвязывает службу от сессии adb shell, чтобы её не убило при закрытии соединения;
                // sleep даёт app_process время на инициализацию до выхода shell
                runShellSync("CLASSPATH=" + TOUCH_JAR_REMOTE
                        + " setsid app_process /system/bin cn.youth996.pip.TouchServer"
                        + " > " + TOUCH_LOG_REMOTE + " 2>&1 < /dev/null & sleep 1; echo PIP_TOUCH_STARTED");
                PipTouchClient.get().close();
                touchServerReady = true;
                Log.i(TAG, "Служба касаний запущена");
            } catch (Exception e) {
                Log.e(TAG, "Ошибка развёртывания службы касаний: " + e.getMessage());
            }
        });
    }

    private static String md5Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("MD5").digest(data);
        StringBuilder builder = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            builder.append(String.format("%02x", b));
        }
        return builder.toString();
    }

    private byte[] readAsset(String name) throws Exception {
        InputStream in = appContext.getAssets().open(name);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        in.close();
        return out.toByteArray();
    }

    private String runShellSync(String command) throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] output = new String[1];
        try {
            AdbEnhancedClient client = new AdbEnhancedClient(appContext, "127.0.0.1", 5555);
            client.runShellCommand(command, new AdbEnhancedClient.AdbEnhancedCallback() {
                @Override
                public void onConnectionSuccess() {
                }

                @Override
                public void onConnectionFailed(String error) {
                    latch.countDown();
                }

                @Override
                public void onCommandExecuted(boolean success, String out) {
                    output[0] = out;
                    latch.countDown();
                }

                @Override
                public void onPermissionGranted(String permission) {
                }

                @Override
                public void onPermissionDenied(String permission, String reason) {
                }
            });
        } catch (Exception e) {
            latch.countDown();
        }
        latch.await(15, TimeUnit.SECONDS);
        return output[0];
    }

    private interface ShellErrorListener {
        void onError(String error);
    }

    private void runShell(String command, ShellErrorListener errorListener) {
        try {
            AdbEnhancedClient client = new AdbEnhancedClient(appContext, "127.0.0.1", 5555);
            client.runShellCommand(command, new AdbEnhancedClient.AdbEnhancedCallback() {
                @Override
                public void onConnectionSuccess() {
                }

                @Override
                public void onConnectionFailed(String error) {
                    Log.e(TAG, "Ошибка подключения ADB: " + error);
                    if (errorListener != null) {
                        main.post(() -> errorListener.onError(error));
                    }
                }

                @Override
                public void onCommandExecuted(boolean success, String output) {
                    Log.i(TAG, "Результат shell: success=" + success + ", output=" + output);
                }

                @Override
                public void onPermissionGranted(String permission) {
                }

                @Override
                public void onPermissionDenied(String permission, String reason) {
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Ошибка выполнения shell: " + e.getMessage());
        }
    }

    // ==================== Утилиты ====================

    private int dp(int value) {
        return (int) (value * host.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }

    private void toast(String message) {
        main.post(() -> {
            if (host != null) {
                Toast.makeText(host, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static final class Session {
        final String packageName;
        final String component;
        int width;
        int height;
        int x;
        int y;
        int dpi;
        int displayId = -1;
        VirtualDisplay display;
        Surface surface;
        View card;
        TextureView textureView;

        Session(String packageName, String component) {
            this.packageName = packageName;
            this.component = component;
        }
    }
}
