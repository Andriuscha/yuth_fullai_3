package cn.youth996.ui.core;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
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
import android.widget.ImageView;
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
 * 多画中画窗口管理器（与迪粉桌面同款实现）
 *
 * 实现思路：
 *   1. 每个画中画应用创建独立的 VirtualDisplay（PRESENTATION 私有屏，无需录屏授权）
 *   2. 用 TextureView 作为虚拟屏输出，画面零拷贝实时显示在桌面内的小窗卡片上
 *   3. 通过本机 ADB shell 执行 {@code am start --display <id>} 把目标应用拉到虚拟屏
 *   4. 触摸事件经 shell 侧 TouchServer 按 displayId 定向注入
 *
 * 相比旧 MediaProjection 方案：
 *   - 不需要系统录屏授权弹窗
 *   - 不受 Android 14 "一个 MediaProjection 只能创建一个虚拟屏" 限制，
 *     可同时存在多个画中画窗口
 *   - 画面直通 TextureView，无逐帧 Bitmap 拷贝
 *
 * 约束：需要 Android 13+（DisplayManager#createVirtualDisplay 公开 API），
 * 且设备需开启 ADB 本机 5555 端口用于启动应用到虚拟屏。
 */
public final class PipDisplayManager {

    private static final String TAG = "PipDisplayManager";

    /** 外部通过 Intent 请求打开画中画时携带的包名 */
    public static final String EXTRA_PIP_PACKAGE = "extra_pip_package";

    /** 画中画窗口拖动/缩放结束回调，用于把当前大小与位置记录为默认值 */
    public interface BoundsChangeListener {
        void onBoundsChanged(String packageName, int x, int y, int width, int height);
    }

    /** 虚拟屏标志：注册为 presentation 屏即可承载应用窗口 */
    private static final int VIRTUAL_DISPLAY_FLAGS = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION;

    /** 窗口可缩放到的最小尺寸（dp） */
    private static final int MIN_WIDTH_DP = 240;
    private static final int MIN_HEIGHT_DP = 160;

    /**
     * 画中画卡片标题栏高度（dp），必须与 layout_pip_card.xml 中
     * pip_card_header 的 36dp 保持一致。
     *
     * 虚拟屏只承载标题栏下方的画面区域；如果按整张卡片高度创建虚拟屏，
     * 应用画面会比 TextureView 高出一个标题栏，右下角内容会被裁掉。
     */
    private static final int PIP_HEADER_DP = 36;

    private static final String TOUCH_JAR_ASSET = "pip_touch_server.jar";
    private static final String TOUCH_JAR_REMOTE = "/data/local/tmp/pip_touch_server.jar";
    private static final String TOUCH_LOG_REMOTE = "/data/local/tmp/pip_touch.log";
    /** 排除 shell 自身（命令行含 TouchServer 字样时 pkill -f 会误杀） */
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
     * 绑定宿主桌面 Activity 与浮层容器
     */
    public void attach(Activity activity, FrameLayout overlay) {
        if (activity == null) {
            return;
        }
        if (host == activity && layer == overlay) {
            return;
        }
        if (host != null && host != activity) {
            // 桌面 Activity 重建时不能直接释放虚拟屏：一旦释放，屏内应用任务会被系统
            // 挪回主屏并全屏盖住桌面。这里保留虚拟屏与应用任务，只把卡片迁移到新窗口。
            rebindToHost(activity, overlay);
            return;
        }
        host = activity;
        layer = overlay;
        layerOwned = false;
        appContext = activity.getApplicationContext();
    }

    /**
     * 桌面 Activity 重建：保留虚拟屏与屏内应用任务，仅重建画中画卡片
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
                // 新窗口建立后同步一次虚拟屏尺寸，保证画面与卡片一致
                resizeDisplay(session);
            }
        }
    }

    /**
     * 桌面 Activity 销毁：只有当前宿主仍是它时才释放资源，
     * 避免旧实例销毁时误杀新实例刚重建的画中画窗口
     */
    public void detach(Activity activity) {
        if (host == activity) {
            releaseAll();
        }
    }

    /**
     * 桌面回到前台：重新绑定画面，并把可能被系统挪回主屏的应用任务拉回虚拟屏
     * （对应悬浮地图 resumeAmapFloatMap 的恢复逻辑）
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
            // 回桌面时强制把虚拟屏与画面缓冲同步到卡片当前尺寸，
            // 防止系统在后台重置虚拟屏后画面尺寸与卡片不一致
            resizeDisplay(session);
            ensureOnDisplay(session);
        }
    }

    /**
     * 桌面退到后台：暂停画面输出（对应悬浮地图 pauseAmapFloatMap 的隐藏逻辑），
     * 虚拟屏与应用任务保持存活，回到桌面可立即恢复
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
     * 是否已有某个应用的画中画窗口在显示
     */
    public boolean isShowing(String packageName) {
        Session session = sessions.get(packageName);
        return session != null && session.card != null;
    }

    /**
     * 设置窗口拖动/缩放结束回调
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
     * 打开指定应用的画中画窗口（支持同时打开多个不同应用）
     *
     * @return true 表示窗口已创建
     */
    public boolean show(Activity activity, String packageName) {
        return showInternal(activity, packageName, -1, -1, -1, -1);
    }

    /**
     * 在指定位置与尺寸打开画中画窗口（用于替代桌面卡片）
     *
     * 若窗口已存在，则只更新位置与尺寸，不会重复拉起应用。
     *
     * @return true 表示窗口已创建 / 已更新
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
            // 任务可能被系统挪回主屏（例如桌面重建后），重新绑定画面并拉回虚拟屏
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
     * 使用调用方给定的矩形作为窗口与虚拟屏尺寸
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
     * 关闭画中画窗口
     *
     * 与迪粉桌面一致：仅解绑画面并移除窗口，虚拟屏与应用任务保留，
     * 再次打开可立即恢复（应用在虚拟屏中继续运行，不占用主屏）。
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
     * 释放全部画中画资源（桌面销毁时调用）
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

    // ==================== 视图与虚拟屏 ====================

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
            // Android 13 以下该方法为隐藏 API，可能被系统拦截（NoSuchMethodError / SecurityException）
            Log.e(TAG, "Исключение создания виртуального экрана: " + e, e);
            toast("Ошибка PiP: виртуальный экран не поддерживается системой");
            return false;
        }
    }

    private void createCard(Session session) {
        View card = LayoutInflater.from(host).inflate(R.layout.layout_pip_card, layer, false);
        ImageView icon = card.findViewById(R.id.pip_card_icon);
        TextView title = card.findViewById(R.id.pip_card_title);
        TextView close = card.findViewById(R.id.pip_card_close);
        View header = card.findViewById(R.id.pip_card_header);
        View resize = card.findViewById(R.id.pip_card_resize);
        TextureView textureView = card.findViewById(R.id.pip_card_texture);

        PackageManager pm = appContext.getPackageManager();
        try {
            icon.setImageDrawable(pm.getApplicationIcon(session.packageName));
        } catch (Exception ignored) {
        }
        try {
            ApplicationInfo info = pm.getApplicationInfo(session.packageName, 0);
            title.setText(pm.getApplicationLabel(info));
        } catch (Exception e) {
            title.setText(session.packageName);
        }

        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams(session.width, session.height);
        params.leftMargin = session.x;
        params.topMargin = session.y;
        layer.addView(card, params);
        layer.bringChildToFront(card);

        session.card = card;
        session.textureView = textureView;

        close.setOnClickListener(v -> hide(session.packageName));
        setupDrag(session, header);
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
     * 右下角手柄拖拽缩放窗口，松手时同步调整虚拟屏分辨率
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
                        // 缩放上限为浮层剩余空间，保证窗口始终完整可见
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
     * 虚拟屏内容区高度 = 卡片高度 - 标题栏高度
     *
     * TextureView 在卡片标题栏下方，其高度就是内容区高度；虚拟屏必须按这个
     * 高度创建/还原，否则画面比可视区域高一个标题栏，底部（含右下角控件）会被裁切。
     */
    private int contentHeight(Session session) {
        return Math.max(1, session.height - dp(PIP_HEADER_DP));
    }

    /**
     * 窗口尺寸变化后同步虚拟屏分辨率与画面缓冲尺寸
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

    // ==================== 启动应用到虚拟屏 ====================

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
     * 确保应用任务位于对应虚拟屏
     *
     * 应用被系统挪回主屏（桌面重建、从主屏启动等）时：
     *   - 任务已存在：用 am display move-stack 拉回虚拟屏，不重建任务；
     *   - 任务不存在（被杀）：用 am start --display 在虚拟屏重新启动。
     */
    private void ensureOnDisplay(Session session) {
        if (session.displayId < 0 || session.component == null) {
            return;
        }
        final int displayId = session.displayId;
        // 已有任务时用 move-stack 拉回虚拟屏（不重建任务、保留应用内状态），
        // 任务不存在时才在主屏启动到虚拟屏；move-stack 失败再兜底 am start。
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
     * 轮询看守任务：应用内部跳转可能把任务带回主屏，持续拉回虚拟屏
     *
     * 注意：Android 10 的 am stack list 输出为「Stack id=N」，不能沿用旧代码里的
     * 「RootTask id=N」匹配，否则看守任务永远解析不到栈 id，应用跑到主屏后拉不回来。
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

    // ==================== shell 触摸服务 ====================

    /**
     * 确保 shell 侧触摸服务已运行（一个进程服务所有虚拟屏）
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

                // 注意：kill 与 start 必须分两条命令执行，
                // 否则 pgrep -f 会匹配到同一条命令里的启动参数而误杀当前 shell
                runShellSync(KILL_TOUCH_SERVER_CMD + "; echo PIP_TOUCH_KILLED");
                // setsid 让服务脱离 adb shell 会话，避免连接关闭时被系统连带杀掉；
                // sleep 给 app_process 留出初始化时间，避免 shell 立即退出导致进程被回收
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

    // ==================== 工具 ====================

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
