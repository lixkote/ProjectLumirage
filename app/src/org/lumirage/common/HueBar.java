package org.lumirage.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

public class HueBar extends View {
    public interface Listener { void onHue(float hue, boolean done); }

    private float mHue = 187f;
    private Listener mL;
    private final Paint mBar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();

    public HueBar(Context c) { super(c); }
    public void setListener(Listener l) { mL = l; }
    public void setHue(float h) { mHue = h; invalidate(); }
    public float hue() { return mHue; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        int[] cols = new int[13];
        for (int i = 0; i <= 12; i++) cols[i] = Color.HSVToColor(new float[] {i * 30f, 0.62f, 1f});
        mBar.setShader(new LinearGradient(0, 0, w, 0, cols, null, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float h = getHeight();
        mR.set(0, h * 0.18f, getWidth(), h * 0.82f);
        c.drawRoundRect(mR, h, h, mBar);
        float x = mHue / 360f * getWidth();
        x = Math.max(3 * d, Math.min(getWidth() - 3 * d, x));
        mThumb.setColor(Color.WHITE);
        mThumb.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(x - 3 * d, 0, x + 3 * d, h), 3 * d, 3 * d, mThumb);
        mThumb.setColor(0x55000000);
        mThumb.setStyle(Paint.Style.STROKE);
        mThumb.setStrokeWidth(d);
        c.drawRoundRect(new RectF(x - 3 * d, 0, x + 3 * d, h), 3 * d, 3 * d, mThumb);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);
        mHue = Math.max(0, Math.min(359.9f, e.getX() / getWidth() * 360f));
        invalidate();
        boolean done = e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL;
        if (mL != null) mL.onHue(mHue, done);
        return true;
    }
}
