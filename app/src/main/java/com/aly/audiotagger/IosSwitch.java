package com.aly.audiotagger;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** iOS-style switch: 51x31dp track, white knob, accent when on. Mirrors in right-to-left layouts. */
final class IosSwitch extends View {

    interface Listener { void onChanged(boolean on); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean on;
    private float t;   // 0 = off, 1 = on
    private Listener listener;

    IosSwitch(Context c, boolean initial) {
        super(c);
        on = initial;
        t = initial ? 1f : 0f;
        setClickable(true);
    }

    void setListener(Listener l) { listener = l; }

    boolean isOn() { return on; }

    void setOn(boolean v) {
        if (v == on) return;
        on = v;
        animate01();
    }

    private void animate01() {
        ValueAnimator a = ValueAnimator.ofFloat(t, on ? 1f : 0f);
        a.setDuration(160);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                t = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        a.start();
    }

    /**
     * The track is 51x31 like iOS, but the view is a finger tall: a 31dp target is a miss.
     * The track is drawn centred inside it, so the switch looks the same and taps land.
     */
    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(Fmt.dp(getContext(), 51), Math.max(Fmt.dp(getContext(), 48), Fmt.dp(getContext(), 31)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return true;
        if (e.getAction() == MotionEvent.ACTION_UP) {
            on = !on;
            animate01();
            if (listener != null) listener.onChanged(on);
            performClick();
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = Fmt.dp(getContext(), 31);
        float top = (getHeight() - h) / 2f;
        c.save();
        c.translate(0, top);
        int off = Fmt.DARK ? 0xFF39393D : 0xFFE9E9EA;
        int mix = blend(off, Fmt.PRIMARY, t);
        paint.setColor(mix);
        paint.setAlpha(isEnabled() ? 255 : 110);
        rect.set(0, 0, w, h);
        c.drawRoundRect(rect, h / 2f, h / 2f, paint);
        float pad = Fmt.dp(getContext(), 2);
        float d = h - 2 * pad;
        boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float travel = w - 2 * pad - d;
        float pos = Math.round(rtl ? pad + travel * (1f - t) : pad + travel * t);
        paint.setColor(0x33000000);
        c.drawCircle(pos + d / 2f, pad + d / 2f + Fmt.dp(getContext(), 1), d / 2f, paint);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(pos + d / 2f, pad + d / 2f, d / 2f, paint);
        c.restore();
    }

    private static int blend(int a, int b, float f) {
        int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
        int g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
        int bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
