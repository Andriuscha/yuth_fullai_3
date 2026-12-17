package cn.youth996.ui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.Nullable;

import cn.youth996.ui.R;

public class BatteryView extends View {
    
    private Paint borderPaint;
    private Paint fillPaint;
    private Paint textPaint;
    private RectF batteryRect;
    
    /** -1 означает, что данные пока не поступили от автомобиля */
    private int batteryLevel = -1;
    private int range = -1;
    private static final int BORDER_WIDTH = 3;
    
    public BatteryView(Context context) {
        super(context);
        init();
    }
    
    public BatteryView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }
    
    public BatteryView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }
    
    private void init() {
        // Выбор цвета по теме DayNight: днём тёмный для читаемости на светлом фоне, ночью белый
        int foregroundColor = getContext().getResources()
            .getColor(R.color.statusbar_text, getContext().getTheme());
        int fillColor = getContext().getResources()
            .getColor(R.color.accent_green_light, getContext().getTheme());

        borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(BORDER_WIDTH);
        borderPaint.setColor(foregroundColor);

        fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(fillColor);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(foregroundColor);
        textPaint.setTextSize(28);

        batteryRect = new RectF();
    }
    
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        
        int width = getWidth();
        int height = getHeight();
        
        int batteryWidth = 60;
        int batteryHeight = 30;
        int tipWidth = 4;
        int tipHeight = 10;
        
        int batteryLeft = 0;
        int batteryTop = (height - batteryHeight) / 2;
        
        float fillPercent = batteryLevel < 0 ? 0f : batteryLevel / 100f;
        int fillWidth = (int) ((batteryWidth - BORDER_WIDTH * 2) * fillPercent);
        
        batteryRect.set(batteryLeft, batteryTop, batteryLeft + batteryWidth, batteryTop + batteryHeight);
        canvas.drawRoundRect(batteryRect, 4, 4, borderPaint);
        
        if (fillWidth > 0) {
            RectF fillRect = new RectF(
                batteryLeft + BORDER_WIDTH,
                batteryTop + BORDER_WIDTH,
                batteryLeft + BORDER_WIDTH + fillWidth,
                batteryTop + batteryHeight - BORDER_WIDTH
            );
            canvas.drawRoundRect(fillRect, 2, 2, fillPaint);
        }
        
        int tipLeft = batteryLeft + batteryWidth;
        int tipTop = batteryTop + (batteryHeight - tipHeight) / 2;
        RectF tipRect = new RectF(tipLeft, tipTop, tipLeft + tipWidth, tipTop + tipHeight);
        canvas.drawRoundRect(tipRect, 2, 2, borderPaint);
        
        textPaint.setTextSize(28);
        String rangeText = range < 0 ? "--km" : range + "km";
        float textX = batteryLeft + batteryWidth + tipWidth + 10;
        float textY = height / 2 + textPaint.getTextSize() / 3;
        canvas.drawText(rangeText, textX, textY, textPaint);
        
        String percentText = batteryLevel < 0 ? "--%" : batteryLevel + "%";
        float percentTextSize = 18;
        textPaint.setTextSize(percentTextSize);
        float percentX = batteryLeft + (batteryWidth - textPaint.measureText(percentText)) / 2;
        float percentY = batteryTop + (batteryHeight + percentTextSize) / 2 - 2;
        canvas.drawText(percentText, percentX, percentY, textPaint);
    }
    
    public void setBatteryLevel(int level) {
        this.batteryLevel = level < 0 ? -1 : Math.max(0, Math.min(100, level));
        invalidate();
    }
    
    public int getBatteryLevel() {
        return batteryLevel;
    }
    
    public void setRange(int range) {
        this.range = range < 0 ? -1 : Math.max(0, range);
        invalidate();
    }
    
    public int getRange() {
        return range;
    }
}
