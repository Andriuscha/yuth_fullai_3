package cn.youth996.ui.manager;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import cn.youth996.ui.R;

/**
 * Менеджер плавающего окна AutoNavi
 * Показывает статичное превью карты в ImageView; по нажатию открывает приложение навигатора
 */
public class PipWindowManager {
    private static final String TAG = "PipWindowManager";

    private Activity activity;
    private WindowManager windowManager;
    private FrameLayout floatingView;
    private ImageView previewImage;
    private TextView hintText;

    private boolean isFloatingWindowVisible = false;
    private int screenWidth;
    private int screenHeight;
    private boolean isPortrait = true;

    // Позиция и размер плавающего окна
    private int floatingWidth = 400;
    private int floatingHeight = 300;
    private int floatingX = 20;
    private int floatingY = 100;

    private OnPipWindowListener listener;

    public interface OnPipWindowListener {
        void onPipWindowCreated();
        void onPipWindowRemoved();
        void onNavigationRequested();
    }

    public PipWindowManager(Activity activity) {
        this.activity = activity;
        this.windowManager = (WindowManager) activity.getSystemService(Context.WINDOW_SERVICE);
        
        updateScreenMetrics();
    }

    /**
     * Обновление размеров экрана
     */
    private void updateScreenMetrics() {
        DisplayMetrics metrics = new DisplayMetrics();
        activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        screenWidth = metrics.widthPixels;
        screenHeight = metrics.heightPixels;
        
        // Коррекция размера окна в зависимости от ориентации экрана
        isPortrait = screenHeight > screenWidth;
        if (isPortrait) {
            floatingWidth = Math.min(400, screenWidth - 40);
            floatingHeight = (int) (floatingWidth * 0.75);
            floatingX = 20;
            floatingY = 100;
        } else {
            floatingWidth = (int) (screenWidth * 0.25);
            floatingHeight = (int) (screenHeight * 0.4);
            floatingX = 20;
            floatingY = (screenHeight - floatingHeight) / 2;
        }
        
        Log.d(TAG, "Экран: " + screenWidth + "x" + screenHeight + ", ориентация: " + (isPortrait ? "портретная" : "альбомная"));
        Log.d(TAG, "Размер окна: " + floatingWidth + "x" + floatingHeight);
    }

    public void setOnPipWindowListener(OnPipWindowListener listener) {
        this.listener = listener;
    }

    /**
     * Создать плавающее окно
     */
    public void createFloatingWindow() {
        if (activity == null || activity.isFinishing()) {
            Log.w(TAG, "Activity завершена, невозможно создать окно");
            return;
        }

        if (floatingView != null) {
            Log.d(TAG, "Плавающее окно уже существует");
            return;
        }

        try {
            activity.runOnUiThread(() -> {
                try {
                    // Создание плавающего окна из файла разметки
                    LayoutInflater inflater = LayoutInflater.from(activity);
                    floatingView = (FrameLayout) inflater.inflate(
                            R.layout.layout_pip_float_window, 
                            null,
                            false
                    );

                    previewImage = floatingView.findViewById(R.id.img_pip_preview);
                    hintText = floatingView.findViewById(R.id.text_pip_hint);

                    floatingView.setOnClickListener(v -> {
                        Log.d(TAG, "Нажатие по плавающему окну");
                        if (listener != null) {
                            listener.onNavigationRequested();
                        }
                    });

                    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                            floatingWidth,
                            floatingHeight,
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                            android.graphics.PixelFormat.TRANSLUCENT
                    );

                    params.gravity = Gravity.TOP | Gravity.START;
                    params.x = floatingX;
                    params.y = floatingY;

                    windowManager.addView(floatingView, params);
                    isFloatingWindowVisible = true;
                    Log.d(TAG, "Плавающее окно создано");

                    if (listener != null) {
                        listener.onPipWindowCreated();
                    }

                } catch (Exception e) {
                    Log.e(TAG, "Ошибка создания плавающего окна: " + e.getMessage());
                    e.printStackTrace();
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Ошибка создания плавающего окна: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Показать плавающее окно
     */
    public void showFloatingWindow() {
        if (floatingView != null && !isFloatingWindowVisible) {
            try {
                floatingView.setVisibility(View.VISIBLE);
                isFloatingWindowVisible = true;
                Log.d(TAG, "Плавающее окно показано");
            } catch (Exception e) {
                Log.e(TAG, "Ошибка показа окна: " + e.getMessage());
            }
        } else if (floatingView == null) {
            createFloatingWindow();
        }
    }

    public void hideFloatingWindow() {
        if (floatingView != null && isFloatingWindowVisible) {
            try {
                floatingView.setVisibility(View.GONE);
                isFloatingWindowVisible = false;
                Log.d(TAG, "Плавающее окно скрыто");
            } catch (Exception e) {
                Log.e(TAG, "Ошибка скрытия окна: " + e.getMessage());
            }
        }
    }

    public void removeFloatingWindow() {
        if (activity == null || activity.isFinishing()) {
            return;
        }

        try {
            activity.runOnUiThread(() -> {
                if (floatingView != null) {
                    try {
                        windowManager.removeView(floatingView);
                        floatingView = null;
                        previewImage = null;
                        hintText = null;
                        isFloatingWindowVisible = false;
                        Log.d(TAG, "Плавающее окно удалено");

                        if (listener != null) {
                            listener.onPipWindowRemoved();
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Ошибка удаления окна: " + e.getMessage());
                    }
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Ошибка удаления окна: " + e.getMessage());
        }
    }

    public void updatePositionForOrientation() {
        updateScreenMetrics();
        
        if (floatingView != null) {
            try {
                WindowManager.LayoutParams params = (WindowManager.LayoutParams) floatingView.getLayoutParams();
                params.width = floatingWidth;
                params.height = floatingHeight;
                params.x = floatingX;
                params.y = floatingY;
                windowManager.updateViewLayout(floatingView, params);
                Log.d(TAG, "Позиция окна обновлена: " + floatingX + ", " + floatingY + " размер: " + floatingWidth + "x" + floatingHeight);
            } catch (Exception e) {
                Log.e(TAG, "Ошибка обновления позиции окна: " + e.getMessage());
            }
        }
    }

    /**
     * Видимо ли плавающее окно
     */
    public boolean isVisible() {
        return isFloatingWindowVisible && floatingView != null;
    }

    /**
     * Создано ли плавающее окно
     */
    public boolean isCreated() {
        return floatingView != null;
    }

    /**
     * Освобождение ресурсов
     */
    public void release() {
        removeFloatingWindow();
        activity = null;
    }
}
