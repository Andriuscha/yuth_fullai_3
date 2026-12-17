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
 * Менеджер карточки трансляции экрана смартфона
 *
 * Отображает карточку в центральной колонке 3-колонного макета:
 * в шапке — статус соединения, в теле — TextureView с потоком экрана ({@link CastReceiverManager} через MediaCodec).
 */
public final class CastDisplayManager {

    private static final String TAG = "CastDisplayManager";

    /** Минимальные ширина/высота при изменении размера перетаскиванием (dp) */
    private static final int MIN_WIDTH_DP = 220;
    private static final int MIN_HEIGHT_DP = 160;

    /** Обратный вызов закрытия карточки (нажатие пользователем на крестик) */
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
    /** Целевое соотношение сторон от телефона (0 = исходное пропорционально видео) */
    private float displayAspect;
    /** 0=поместиться целиком, 1=заполнить с обрезкой, 2=растянуть */
    private int fillMode;
    /** Позиция и размеры карточки вне полноэкранного режима для восстановления */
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
     * Привязка к рабочему столу и контейнеру карточек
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
     * Показ карточки трансляции в заданном прямоугольнике и запуск сервиса приёма
     */
    public void show(int x, int y, int w, int h) {
        if (host == null || layer == null) {
            Log.w(TAG, "Контейнер карточки трансляции не привязан");
            return;
        }
        // Если пользователь менял размер перетаскиванием — используем сохранённый (с ограничением по контейнеру)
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
        // Если пользователь перемещал карточку — используем сохранённую позицию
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
            // Поглощаем касания области карточки, чтобы не проваливались на нижележащую карточку навигации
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
            // Поглощаем касания и на области видео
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
     * Размещает карточку: на весь контейнер в полноэкранном режиме или в прямоугольнике 3-й колонки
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
     * Переключение полноэкранного режима: скрывает шапку и статус-бар, оставляя видео и кнопку выхода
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
     * Перемещение карточки за заголовок с запоминанием позиции при отпускании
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
     * Изменение размера за правый нижний маркер с запоминанием при отпускании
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
     * Скрытие карточки и остановка сервиса приёма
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
     * Извлекает разрешение видео (например, 1280x720) из строки статуса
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
     * Масштабирует изображение согласно пропорциям и режиму заполнения с телефона:
     * пропорции могут переопределять исходные (например, портретный экран в 4:3);
     * режим заполнения задаёт: целиком / обрезка / растягивание.
     * В полноэкранном режиме по умолчанию используется заполнение с обрезкой.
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
            // Растягивание: заполняем всю область без сохранения пропорций
            scaleX = 1f;
            scaleY = 1f;
        } else {
            // Сначала проецируем видео в целевой прямоугольник, затем масштабируем по режиму заполнения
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
