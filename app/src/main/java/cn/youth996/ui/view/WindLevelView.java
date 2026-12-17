package cn.youth996.ui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import cn.youth996.ui.R;

/**
 * Индикатор скорости вентилятора: 7 штрихов — активные яркие, неактивные полупрозрачные.
 */
public class WindLevelView extends View {

    private static final int SEGMENTS = 7;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF segRect = new RectF();
    private final float density;

    private int level = 0;
    private final int activeColor;
    private final int inactiveColor;

    public WindLevelView(Context context) {
        this(context, null);
    }

    public WindLevelView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public WindLevelView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = getResources().getDisplayMetrics().density;
        // Согласован с остальными иконками панели: днём тёмный, ночью белый
        activeColor = context.getResources().getColor(R.color.icon_tint_light, context.getTheme());
        inactiveColor = (activeColor & 0x00FFFFFF) | (0x3C << 24);
        paint.setStyle(Paint.Style.FILL);
    }

    /** Задаёт уровень вентилятора (0–7) */
    public void setLevel(int level) {
        this.level = Math.max(0, Math.min(SEGMENTS, level));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        float gap = 2.5f * density;
        float dashHeight = 2.5f * density;
        float dashWidth = (width - gap * (SEGMENTS - 1)) / SEGMENTS;
        if (dashWidth <= 0) {
            dashWidth = width / SEGMENTS;
            gap = 0;
        }
        float radius = dashHeight / 2f;
        float top = (height - dashHeight) / 2f;

        for (int i = 0; i < SEGMENTS; i++) {
            float left = i * (dashWidth + gap);
            segRect.set(left, top, left + dashWidth, top + dashHeight);
            paint.setColor(i < level ? activeColor : inactiveColor);
            canvas.drawRoundRect(segRect, radius, radius, paint);
        }
    }
}
