package org.lumirage.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.animation.PathInterpolator;
import android.widget.CompoundButton;

import org.lumirage.common.Sys;

public class LSwitch extends CompoundButton {
    private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final Path mCheck = new Path();
    private float mPos;
    private ValueAnimator mAnim;

    public LSwitch(Context c) {
        super(c);
        setButtonDrawable(null);
        setBackground(null);
        setClickable(true);
        mPos = isChecked() ? 1 : 0;
    }

    @Override protected void onMeasure(int w, int h) {
        float d = getResources().getDisplayMetrics().density;
        setMeasuredDimension(Math.round(52 * d), Math.round(32 * d));
    }

    @Override public void setChecked(boolean checked) {
        boolean changed = checked != isChecked();
        super.setChecked(checked);
        if (!changed) return;
        if (mAnim != null) mAnim.cancel();
        if (!isAttachedToWindow()) { mPos = checked ? 1 : 0; invalidate(); return; }
        mAnim = ValueAnimator.ofFloat(mPos, checked ? 1 : 0);
        mAnim.setDuration(250);
        mAnim.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        mAnim.addUpdateListener(a -> { mPos = (Float) a.getAnimatedValue(); invalidate(); });
        mAnim.start();
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, aa = a >>> 24;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF, ba = b >>> 24;
        return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
                | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    @Override protected void onDraw(Canvas c) {
        Context x = getContext();
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth(), h = getHeight();
        float t = mPos;
        int primary = Sys.primary(x), onPrimary = Sys.onPrimary(x), outline = Sys.outline(x);
        int trackOff = Sys.containerHighest(x);
        float alpha = isEnabled() ? 1f : 0.38f;

        mP.setStyle(Paint.Style.FILL);
        mP.setColor(mix(trackOff, primary, t));
        mP.setAlpha(Math.round(255 * alpha));
        mR.set(0, 0, w, h);
        c.drawRoundRect(mR, h / 2, h / 2, mP);
        if (t < 1) {
            mP.setStyle(Paint.Style.STROKE);
            mP.setStrokeWidth(2 * d);
            mP.setColor(outline);
            mP.setAlpha(Math.round(255 * alpha * (1 - t)));
            mR.set(d, d, w - d, h - d);
            c.drawRoundRect(mR, h / 2 - d, h / 2 - d, mP);
        }
        float radius = (8 + 4 * t) * d;
        float cx = (16 + 20 * t) * d, cy = h / 2;
        mP.setStyle(Paint.Style.FILL);
        mP.setColor(mix(outline, onPrimary, t));
        mP.setAlpha(Math.round(255 * alpha));
        c.drawCircle(cx, cy, radius, mP);
        if (t > 0.5f) {
            mP.setStyle(Paint.Style.STROKE);
            mP.setStrokeWidth(2 * d);
            mP.setStrokeCap(Paint.Cap.ROUND);
            mP.setStrokeJoin(Paint.Join.ROUND);
            mP.setColor(primary);
            mP.setAlpha(Math.round(255 * alpha * (t - 0.5f) * 2));
            mCheck.reset();
            mCheck.moveTo(cx - 5 * d, cy);
            mCheck.lineTo(cx - 1.5f * d, cy + 3.5f * d);
            mCheck.lineTo(cx + 5 * d, cy - 3.5f * d);
            c.drawPath(mCheck, mP);
        }
    }
}
