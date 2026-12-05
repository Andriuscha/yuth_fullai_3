package cn.youth996.ui.core;

import android.app.Activity;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import cn.youth996.ui.R;
import cn.youth996.ui.service.CastReceiverService;

/**
 * 手机投屏卡片管理器
 *
 * 在三栏布局的中间栏位置显示一张投屏卡片：标题栏展示连接状态，
 * 正文用 TextureView 承载手机镜像画面（由 {@link CastReceiverManager} 的 MediaCodec 输出）。
 */
public final class CastDisplayManager {

    private static final String TAG = "CastDisplayManager";

    /** 拖动调整尺寸时的最小宽高（dp） */
    private static final int MIN_WIDTH_DP = 220;
    private static final int MIN_HEIGHT_DP = 160;

    /** 卡片关闭回调（用户在卡片上点 ✕） */
    public interface OnCloseListener {
        void onClose();
    }

    private static CastDisplayManager sInstance;

    public static synchronized CastDisplayManager get() {
        if (sInstance == null) {
            sInstance = new CastDisplayManager();
        }
        return sInstance;
    }

    private Activity host;
    private FrameLayout layer;
    private Context appContext;
    private OnCloseListener closeListener;

    private View card;
    private View headerView;
    private View exitFullscreenView;
    private View resizeView;
    private TextureView textureView;
    private TextView statusText;
    private TextView hintTitle;
    private TextView hintDesc;
    private Surface surface;
    private int width;
    private int height;
    private int videoWidth = 1280;
    private int videoHeight = 720;
    /** 手机端下发的目标宽高比，0 表示跟随视频原始比例 */
    private float displayAspect;
    /** 0=完整显示 1=铺满裁切 2=拉伸铺满 */
    private int fillMode;
    /** 非全屏时的卡片位置与尺寸，用于退出全屏还原 */
    private final int[] normalRect = new int[4];
    private boolean fullscreen;

    private final CastReceiverManager.DisplayConfigListener displayConfigListener =
            (aspectRatio, mode) -> {
                displayAspect = aspectRatio;
                fillMode = mode;
                applyAspect();
            };

    private final CastReceiverManager.Listener stateListener = (state, info) -> {
        if (card == null) {
            return;
        }
        switch (state) {
            case CastReceiverManager.STATE_LISTENING:
                setStatus("Ожидание");
                showHint("Ожидание трансляции", "Адрес ГУ: " + info);
                break;
            case CastReceiverManager.STATE_CONNECTED:
                setStatus("Подключено");
                showHint("Телефон подключён", "Согласование видео…");
                break;
            case CastReceiverManager.STATE_STREAMING:
                setStatus("Трансляция");
                showHint(null, null);
                updateVideoSize(info);
                break;
            case CastReceiverManager.STATE_ERROR:
                setStatus("Ошибка");
                showHint("Трансляция недоступна", info);
                break;
            default:
                setStatus("Не запущено");
                showHint("Ожидание трансляции", "Подключите телефон к точке доступа ГУ и начните трансляцию");
                break;
        }
    };

    private CastDisplayManager() {
    }

    /**
     * 绑定宿主桌面与卡片容器
     */
    public void attach(Activity activity, FrameLayout overlay, OnCloseListener listener) {
        if (activity == null) {
            return;
        }
        host = activity;
        layer = overlay;
        appContext = activity.getApplicationContext();
        closeListener = listener;
    }

    public boolean isShowing() {
        return card != null;
    }

    /**
     * 在指定矩形显示投屏卡片，并启动接收服务
     */
    public void show(int x, int y, int w, int h) {
        if (host == null || layer == null) {
            Log.w(TAG, "Контейнер карточки трансляции не привязан");
            return;
        }
        // 若用户拖动调整过尺寸，优先沿用自定义尺寸（并限制在容器内）
        int targetW = w;
        int targetH = h;
        int customW = DesktopCardSettings.getCastCardWidth(host);
        int customH = DesktopCardSettings.getCastCardHeight(host);
        if (customW > 0 && customH > 0) {
            int maxW = layer.getWidth() > 0
                    ? Math.max(dp(MIN_WIDTH_DP), layer.getWidth() - x) : customW;
            int maxH = layer.getHeight() > 0
                    ? Math.max(dp(MIN_HEIGHT_DP), layer.getHeight() - y) : customH;
            targetW = Math.min(customW, maxW);
            targetH = Math.min(customH, maxH);
        }
        // 若用户拖动调整过位置，优先沿用自定义位置
        int targetX = x;
        int targetY = y;
        int customX = DesktopCardSettings.getCastCardX(host);
        int customY = DesktopCardSettings.getCastCardY(host);
        if (customX >= 0 && customY >= 0) {
            int maxLeft = layer.getWidth() > 0
                    ? Math.max(0, layer.getWidth() - targetW) : customX;
            int maxTop = layer.getHeight() > 0
                    ? Math.max(0, layer.getHeight() - targetH) : customY;
            targetX = clamp(customX, 0, maxLeft);
            targetY = clamp(customY, 0, maxTop);
        }
        normalRect[0] = targetX;
        normalRect[1] = targetY;
        normalRect[2] = targetW;
        normalRect[3] = targetH;
        width = targetW;
        height = targetH;
        if (card == null) {
            card = LayoutInflater.from(host).inflate(R.layout.layout_cast_card, layer, false);
            layer.addView(card, new FrameLayout.LayoutParams(targetW, targetH));
            layer.bringChildToFront(card);
            // 消费卡片区域的触摸，避免点击穿透到下层导航卡片（否则会弹出“打开导航应用”）
            card.setClickable(true);
            card.setFocusable(true);

            headerView = card.findViewById(R.id.cast_card_header);
            exitFullscreenView = card.findViewById(R.id.cast_card_fullscreen_exit);
            resizeView = card.findViewById(R.id.cast_card_resize);
            View close = card.findViewById(R.id.cast_card_close);
            View fullscreenBtn = card.findViewById(R.id.cast_card_fullscreen);
            statusText = card.findViewById(R.id.cast_card_status);
            hintTitle = card.findViewById(R.id.cast_card_hint_title);
            hintDesc = card.findViewById(R.id.cast_card_hint_desc);
            textureView = card.findViewById(R.id.cast_card_texture);
            // 视频区域同样吞掉触摸，避免事件下传
            textureView.setOnTouchListener((v, event) -> true);
            textureView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (r - l > 0 && b - t > 0) {
                    applyAspect();
                }
            });

            close.setOnClickListener(v -> {
                OnCloseListener target = closeListener;
                if (target != null) {
                    target.onClose();
                } else {
                    hide();
                }
            });
            fullscreenBtn.setOnClickListener(v -> setFullscreen(true));
            exitFullscreenView.setOnClickListener(v -> setFullscreen(false));
            setupResize();
            setupDrag();
            textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int w1, int h1) {
                    attachSurface(surfaceTexture);
                }

                @Override
                public void onSurfaceTextureSizeChanged(SurfaceTexture surfaceTexture, int w1, int h1) {
                    surfaceTexture.setDefaultBufferSize(width, height);
                }

                @Override
                public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
                    detachSurface();
                    return true;
                }

                @Override
                public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {
                }
            });
            CastReceiverManager.get().setListener(stateListener);
            CastReceiverManager.get().setDisplayConfigListener(displayConfigListener);
            displayAspect = CastReceiverManager.get().getDisplayAspect();
            fillMode = CastReceiverManager.get().getFillMode();
            setStatus("Запуск");
            showHint("Ожидание трансляции", "Запуск службы приёма…");
            if (textureView.getSurfaceTexture() != null) {
                attachSurface(textureView.getSurfaceTexture());
            }
        }
        card.setVisibility(View.VISIBLE);
        applyCardLayout();
    }

    /**
     * 按当前全屏状态摆放卡片：全屏铺满整个桌面容器，否则恢复到第三栏矩形
     */
    private void applyCardLayout() {
        if (card == null || layer == null) {
            return;
        }
        ViewGroup.LayoutParams raw = card.getLayoutParams();
        if (!(raw instanceof FrameLayout.LayoutParams)) {
            return;
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) raw;
        if (fullscreen) {
            params.width = layer.getWidth() > 0
                    ? layer.getWidth() : ViewGroup.LayoutParams.MATCH_PARENT;
            params.height = layer.getHeight() > 0
                    ? layer.getHeight() : ViewGroup.LayoutParams.MATCH_PARENT;
            params.leftMargin = 0;
            params.topMargin = 0;
        } else {
            params.width = normalRect[2];
            params.height = normalRect[3];
            params.leftMargin = normalRect[0];
            params.topMargin = normalRect[1];
        }
        card.setLayoutParams(params);
        layer.bringChildToFront(card);
    }

    /**
     * 切换全屏：隐藏标题栏与状态提示条，只保留画面和右上角“退出全屏”按钮
     */
    private void setFullscreen(boolean on) {
        if (fullscreen == on || card == null) {
            return;
        }
        fullscreen = on;
        if (headerView != null) {
            headerView.setVisibility(on ? View.GONE : View.VISIBLE);
        }
        if (exitFullscreenView != null) {
            exitFullscreenView.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        if (resizeView != null) {
            resizeView.setVisibility(on ? View.GONE : View.VISIBLE);
        }
        applyCardLayout();
        applyAspect();
        Log.i(TAG, on ? "Трансляция переключена в полный экран" : "Выход из полноэкранного режима трансляции");
    }

    /**
     * 按住标题栏拖动卡片位置（与画中画地图一致），松手后记住位置
     */
    private void setupDrag() {
        if (headerView == null) {
            return;
        }
        headerView.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startLeft;
            private int startTop;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (card == null || fullscreen || layer == null) {
                    return false;
                }
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) card.getLayoutParams();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startLeft = params.leftMargin;
                        startTop = params.topMargin;
                        layer.bringChildToFront(card);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int maxLeft = Math.max(0, layer.getWidth() - params.width);
                        int maxTop = Math.max(0, layer.getHeight() - params.height);
                        params.leftMargin = clamp(
                                startLeft + (int) (event.getRawX() - downRawX), 0, maxLeft);
                        params.topMargin = clamp(
                                startTop + (int) (event.getRawY() - downRawY), 0, maxTop);
                        card.setLayoutParams(params);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        normalRect[0] = params.leftMargin;
                        normalRect[1] = params.topMargin;
                        if (host != null) {
                            DesktopCardSettings.setCastCardPosition(
                                    host, params.leftMargin, params.topMargin);
                        }
                        Log.i(TAG, "Позиция карточки трансляции изменена: " + params.leftMargin + "," + params.topMargin);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    /**
     * 右下角手柄拖拽缩放卡片（与画中画地图一致），松手后记住尺寸
     */
    private void setupResize() {
        if (resizeView == null) {
            return;
        }
        resizeView.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int startWidth;
            private int startHeight;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (card == null || fullscreen || layer == null) {
                    return false;
                }
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) card.getLayoutParams();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startWidth = params.width;
                        startHeight = params.height;
                        layer.bringChildToFront(card);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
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
                        card.setLayoutParams(params);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        normalRect[2] = params.width;
                        normalRect[3] = params.height;
                        width = params.width;
                        height = params.height;
                        if (host != null) {
                            DesktopCardSettings.setCastCardSize(host, params.width, params.height);
                        }
                        applyAspect();
                        Log.i(TAG, "Размер карточки трансляции изменён: " + params.width + "x" + params.height);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private int dp(int value) {
        float density = host == null
                ? 1f : host.getResources().getDisplayMetrics().density;
        return (int) (value * density + 0.5f);
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }

    /**
     * 隐藏卡片并停止接收服务
     */
    public void hide() {
        detachSurface();
        if (card != null && layer != null) {
            layer.removeView(card);
        }
        card = null;
        headerView = null;
        exitFullscreenView = null;
        resizeView = null;
        textureView = null;
        statusText = null;
        hintTitle = null;
        hintDesc = null;
        fullscreen = false;
        if (appContext != null) {
            CastReceiverService.stop(appContext);
        }
        CastReceiverManager.get().setListener(null);
        CastReceiverManager.get().setDisplayConfigListener(null);
        Log.i(TAG, "Карточка трансляции закрыта");
    }

    private void attachSurface(SurfaceTexture surfaceTexture) {
        if (surfaceTexture == null || appContext == null) {
            return;
        }
        releaseSurface();
        surface = new Surface(surfaceTexture);
        CastReceiverManager.get().setSurface(surface);
        CastReceiverService.start(appContext);
    }

    private void detachSurface() {
        CastReceiverManager.get().clearSurface();
        releaseSurface();
    }

    private void releaseSurface() {
        if (surface != null) {
            try {
                surface.release();
            } catch (Exception ignored) {
            }
            surface = null;
        }
    }

    /**
     * 从状态信息中解析视频分辨率（形如 1280x720）
     */
    private void updateVideoSize(String info) {
        if (info == null) {
            return;
        }
        int split = info.indexOf('x');
        if (split <= 0) {
            return;
        }
        try {
            int w = Integer.parseInt(info.substring(0, split).trim());
            int h = Integer.parseInt(info.substring(split + 1).trim());
            if (w > 0 && h > 0) {
                videoWidth = w;
                videoHeight = h;
                applyAspect();
            }
        } catch (NumberFormatException ignored) {
        }
    }

    /**
     * 按手机端下发的比例与填充方式缩放画面：
     * 比例可覆盖手机原始宽高比（例如手机竖屏内容按 4:3 显示，画面更宽、黑边更少）；
     * 填充方式决定完整显示（可能留黑边）/ 铺满裁切 / 拉伸铺满。
     * 全屏时默认采用铺满，保持原有全屏观感。
     */
    private void applyAspect() {
        if (textureView == null) {
            return;
        }
        int viewWidth = textureView.getWidth();
        int viewHeight = textureView.getHeight();
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return;
        }
        float videoAspect = videoWidth / (float) videoHeight;
        float targetAspect = displayAspect > 0f ? displayAspect : videoAspect;
        int mode = fillMode;
        if (fullscreen && mode == 0) {
            mode = 1;
        }

        float scaleX;
        float scaleY;
        if (mode == 2) {
            // 拉伸铺满：直接铺满整个画面区域
            scaleX = 1f;
            scaleY = 1f;
        } else {
            // 先把视频映射到目标比例的矩形，再按适应/裁切计算缩放
            float boxWidth = videoWidth;
            float boxHeight = videoHeight;
            if (targetAspect > videoAspect) {
                boxWidth = videoHeight * targetAspect;
            } else if (targetAspect < videoAspect) {
                boxHeight = videoWidth / targetAspect;
            }
            float fitX = viewWidth / boxWidth;
            float fitY = viewHeight / boxHeight;
            float scale = mode == 1 ? Math.max(fitX, fitY) : Math.min(fitX, fitY);
            scaleX = boxWidth * scale / viewWidth;
            scaleY = boxHeight * scale / viewHeight;
        }

        Matrix matrix = new Matrix();
        matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f);
        textureView.setTransform(matrix);
    }

    private void setStatus(String text) {
        if (statusText != null) {
            statusText.setText(text);
        }
    }

    private void showHint(String title, String desc) {
        if (hintTitle == null || hintDesc == null) {
            return;
        }
        View hint = card == null ? null : card.findViewById(R.id.cast_card_hint);
        if (title == null) {
            if (hint != null) {
                hint.setVisibility(View.GONE);
            }
            return;
        }
        if (hint != null) {
            hint.setVisibility(View.VISIBLE);
        }
        hintTitle.setText(title);
        hintDesc.setText(desc);
    }
}
