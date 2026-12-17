package cn.youth996.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

import cn.youth996.ui.R;

/**
 * Угловое View плавающей карты
 * 
 * Наследуется от ConstraintLayout, поддерживает 9-точечное позиционирование
 * 
 * Функции:
 * 1. Фон и передний план окна карты
 * 2. Маркеры настройки по 9 точкам
 * 3. Перетаскивание
 * 
 * @author Andriuscha & AI
 */
public class FloatAmapCorner extends ConstraintLayout {

    /** Фоновый слой */
    private ImageView bgImageView;
    
    /** Передний слой */
    private ImageView fgImageView;
    
    /** Маркеры 9 точек */
    private ImageView leftUpView;
    private ImageView rightUpView;
    private ImageView leftDownView;
    private ImageView rightDownView;
    private ImageView middleUpView;
    private ImageView middleDownView;
    private ImageView leftMiddleView;
    private ImageView rightMiddleView;
    
    /** Интерфейс обратного вызова */
    private OnCornerDragListener cornerDragListener;

    /**
     * Интерфейс колбэка перетаскивания:
     */
    public interface OnCornerDragListener {
        /**
         * вызывается по окончании перетаскивания
         * @param x новая координата X
         * @param y новая координата Y
         * @param width новая ширина
         * @param height новая высота
         */
        void onDragEnd(int x, int y, int width, int height);
    }

    public FloatAmapCorner(@NonNull Context context) {
        super(context);
        init(context);
    }

    public FloatAmapCorner(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public FloatAmapCorner(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    /**
     * Инициализация View
     */
    private void init(Context context) {
        // Загрузка разметки
        LayoutInflater.from(context).inflate(R.layout.layout_float_amap_corner, this, true);
        
        // Инициализация ссылок на View
        initViews();
        
        // Назначение обработчиков
        setupClickListeners();
    }

    /**
     * Инициализация ссылок на View
     */
    private void initViews() {
        bgImageView = findViewById(R.id.bg);
        fgImageView = findViewById(R.id.fg);
        leftUpView = findViewById(R.id.leftUp);
        rightUpView = findViewById(R.id.rightUp);
        leftDownView = findViewById(R.id.leftDown);
        rightDownView = findViewById(R.id.rightDown);
        middleUpView = findViewById(R.id.middleUp);
        middleDownView = findViewById(R.id.middleDown);
        leftMiddleView = findViewById(R.id.leftMiddle);
        rightMiddleView = findViewById(R.id.rightMiddle);
    }

    /**
     * Назначение обработчиков нажатия
     */
    private void setupClickListeners() {
        // Настройка кликов и перетаскивания маркеров 9 точек
        setupCornerView(leftUpView, CornerPosition.LEFT_UP);
        setupCornerView(rightUpView, CornerPosition.RIGHT_UP);
        setupCornerView(leftDownView, CornerPosition.LEFT_DOWN);
        setupCornerView(rightDownView, CornerPosition.RIGHT_DOWN);
        setupCornerView(middleUpView, CornerPosition.MIDDLE_UP);
        setupCornerView(middleDownView, CornerPosition.MIDDLE_DOWN);
        setupCornerView(leftMiddleView, CornerPosition.LEFT_MIDDLE);
        setupCornerView(rightMiddleView, CornerPosition.RIGHT_MIDDLE);
    }

    /**
     * Настройка перетаскивания углового View
     */
    private void setupCornerView(ImageView view, CornerPosition position) {
        if (view == null) return;
        
        view.setOnTouchListener((v, event) -> {
            if (cornerDragListener != null) {
                // Точка расширения для логики перетаскивания
                // Уведомление о начале перетаскивания
            }
            return false;
        });
    }

    /**
     * Установка колбэка перетаскивания
     */
    public void setOnCornerDragListener(OnCornerDragListener listener) {
        this.cornerDragListener = listener;
    }

    /**
     * Установка фонового изображения
     */
    public void setBackgroundImage(int resId) {
        if (bgImageView != null) {
            bgImageView.setImageResource(resId);
        }
    }

    /**
     * Установка изображения переднего плана
     */
    public void setForegroundImage(int resId) {
        if (fgImageView != null) {
            fgImageView.setImageResource(resId);
        }
    }

    /**
     * Возвращает фоновый View
     */
    public ImageView getBgImageView() {
        return bgImageView;
    }

    /**
     * Возвращает View переднего плана
     */
    public ImageView getFgImageView() {
        return fgImageView;
    }

    /**
     * Показать маркеры настройки
     */
    public void showControlPoints() {
        setControlPointsVisibility(View.VISIBLE);
    }

    /**
     * Скрыть маркеры настройки
     */
    public void hideControlPoints() {
        setControlPointsVisibility(View.GONE);
    }

    /**
     * Задаёт видимость маркеров настройки
     */
    private void setControlPointsVisibility(int visibility) {
        if (leftUpView != null) leftUpView.setVisibility(visibility);
        if (rightUpView != null) rightUpView.setVisibility(visibility);
        if (leftDownView != null) leftDownView.setVisibility(visibility);
        if (rightDownView != null) rightDownView.setVisibility(visibility);
        if (middleUpView != null) middleUpView.setVisibility(visibility);
        if (middleDownView != null) middleDownView.setVisibility(visibility);
        if (leftMiddleView != null) leftMiddleView.setVisibility(visibility);
        if (rightMiddleView != null) rightMiddleView.setVisibility(visibility);
    }

    /**
     * Перечисление угловых позиций
     */
    private enum CornerPosition {
        LEFT_UP,
        RIGHT_UP,
        LEFT_DOWN,
        RIGHT_DOWN,
        MIDDLE_UP,
        MIDDLE_DOWN,
        LEFT_MIDDLE,
        RIGHT_MIDDLE
    }
}
