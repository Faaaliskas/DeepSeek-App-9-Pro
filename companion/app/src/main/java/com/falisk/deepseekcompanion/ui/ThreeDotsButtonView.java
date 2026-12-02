package com.falisk.deepseekcompanion.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

public class ThreeDotsButtonView extends View {
    private int bgColor = 0xFF332D41;
    private int dotColor = 0xFFEADDFF;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ThreeDotsButtonView(Context ctx) { super(ctx); }
    public ThreeDotsButtonView(Context ctx, AttributeSet attrs) { super(ctx, attrs); }

    public void setColors(int bg, int fg) {
        this.bgColor = bg;
        this.dotColor = fg;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(cx, cy);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(bgColor);
        canvas.drawCircle(cx, cy, radius, paint);

        paint.setColor(dotColor);
        float dotR = 2.1f * d;
        float gap = 5.8f * d;
        canvas.drawCircle(cx, cy - gap, dotR, paint);
        canvas.drawCircle(cx, cy, dotR, paint);
        canvas.drawCircle(cx, cy + gap, dotR, paint);
    }
}
