package com.falisk.deepseekcompanion.ui;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

public class Material3SwitchView extends View {
    public interface OnCheckedChangeListener {
        void onCheckedChanged(Material3SwitchView view, boolean isChecked);
    }

    private boolean checked = false;
    private boolean pressed = false;
    private float progress = 0f;
    private float pressProgress = 0f;

    private int trackOnColor = 0xFFD0BCFF;
    private int trackOffColor = 0xFF36343B;
    private int thumbOnColor = 0xFF381E72;
    private int thumbOffColor = 0xFF938F99;
    private int outlineOffColor = 0xFF938F99;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final ArgbEvaluator argb = new ArgbEvaluator();
    private ValueAnimator anim;
    private OnCheckedChangeListener listener;

    public Material3SwitchView(Context ctx) { super(ctx); }
    public Material3SwitchView(Context ctx, AttributeSet attrs) { super(ctx, attrs); }

    public void setColors(int trackOn, int trackOff, int thumbOn, int thumbOff, int outlineOff) {
        this.trackOnColor = trackOn;
        this.trackOffColor = trackOff;
        this.thumbOnColor = thumbOn;
        this.thumbOffColor = thumbOff;
        this.outlineOffColor = outlineOff;
        invalidate();
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener l) {
        this.listener = l;
    }

    public boolean isChecked() { return checked; }

    public void setChecked(boolean value, boolean animate) {
        if (this.checked == value && !animate) {
            progress = value ? 1f : 0f;
            invalidate();
            return;
        }
        this.checked = value;
        if (!animate) {
            progress = value ? 1f : 0f;
            invalidate();
            return;
        }
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(progress, value ? 1f : 0f);
        anim.setDuration(220);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        anim.addUpdateListener(a -> {
            progress = (Float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                pressed = true;
                pressProgress = 1f;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                pressed = false;
                pressProgress = 0f;
                setChecked(!checked, true);
                if (listener != null) listener.onCheckedChanged(this, checked);
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = false;
                pressProgress = 0f;
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth();
        float h = getHeight();
        float cy = h / 2f;
        float trackH = 32f * d;
        float trackW = 52f * d;
        float left = (w - trackW) / 2f;
        float top = (h - trackH) / 2f;
        trackRect.set(left, top, left + trackW, top + trackH);

        int tCol = (Integer) argb.evaluate(progress, trackOffColor, trackOnColor);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(tCol);
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, paint);

        if (progress < 0.99f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * d);
            int strokeAlpha = (int) (255 * (1f - progress));
            paint.setColor((outlineOffColor & 0x00FFFFFF) | (strokeAlpha << 24));
            canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, paint);
        }

        float rOff = 8f * d;
        float rOn = 12f * d;
        float r = rOff + (rOn - rOff) * progress + (1.5f * d * pressProgress);

        float startX = left + 16f * d;
        float endX = left + trackW - 16f * d;
        float cx = startX + (endX - startX) * progress;

        paint.setStyle(Paint.Style.FILL);
        int thCol = (Integer) argb.evaluate(progress, thumbOffColor, thumbOnColor);
        paint.setColor(thCol);
        canvas.drawCircle(cx, cy, r, paint);
    }
}
