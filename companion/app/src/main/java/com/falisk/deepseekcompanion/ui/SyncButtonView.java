package com.falisk.deepseekcompanion.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class SyncButtonView extends View {
    private int bgColor = 0xFF332D41;
    private int iconColor = 0xFFEADDFF;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();
    private final Path arrowPath = new Path();

    public SyncButtonView(Context ctx) { super(ctx); init(); }
    public SyncButtonView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(); }

    private void init() {
        bgPaint.setStyle(Paint.Style.FILL);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arrowPaint.setStyle(Paint.Style.FILL);
    }

    public void setColors(int bg, int fg) {
        this.bgColor = bg;
        this.iconColor = fg;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(cx, cy);

        bgPaint.setColor(bgColor);
        canvas.drawCircle(cx, cy, radius, bgPaint);

        float r = 8.5f * d;
        arcRect.set(cx - r, cy - r, cx + r, cy + r);
        arcPaint.setColor(iconColor);
        arcPaint.setStrokeWidth(2.2f * d);
        arrowPaint.setColor(iconColor);

        canvas.drawArc(arcRect, -145f, 115f, false, arcPaint);
        canvas.drawArc(arcRect, 35f, 115f, false, arcPaint);

        drawArrow(canvas, cx, cy, r, -30f, d, true);
        drawArrow(canvas, cx, cy, r, 150f, d, true);
    }

    private void drawArrow(Canvas canvas, float cx, float cy, float r, float deg, float d, boolean cw) {
        double rad = Math.toRadians(deg);
        float tipX = (float) (cx + r * Math.cos(rad));
        float tipY = (float) (cy + r * Math.sin(rad));
        float size = 3.8f * d;

        canvas.save();
        canvas.translate(tipX, tipY);
        canvas.rotate(deg + (cw ? 90f : -90f));
        arrowPath.reset();
        arrowPath.moveTo(size * 0.9f, 0f);
        arrowPath.lineTo(-size * 0.6f, -size * 0.7f);
        arrowPath.lineTo(-size * 0.6f, size * 0.7f);
        arrowPath.close();
        canvas.drawPath(arrowPath, arrowPaint);
        canvas.restore();
    }
}
