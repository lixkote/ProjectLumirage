package org.lumirage.common;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

public class TextDrawable extends Drawable {
    private final String mText;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TextDrawable(String text, Typeface tf, int color) {
        mText = text;
        mPaint.setTypeface(tf);
        mPaint.setColor(color);
        mPaint.setTextAlign(Paint.Align.CENTER);
    }

    @Override public void draw(Canvas c) {
        float h = getBounds().height();
        mPaint.setTextSize(h * 0.62f);
        Paint.FontMetrics fm = mPaint.getFontMetrics();
        float y = getBounds().centerY() - (fm.ascent + fm.descent) / 2f;
        c.drawText(mText, getBounds().centerX(), y, mPaint);
    }

    @Override public void setTint(int c) { mPaint.setColor(c); invalidateSelf(); }
    @Override public void setAlpha(int a) { mPaint.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { mPaint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
