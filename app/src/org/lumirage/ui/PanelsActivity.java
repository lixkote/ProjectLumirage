package org.lumirage.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;

import org.lumirage.Const;
import org.lumirage.Store;
import org.lumirage.common.Sys;

public class PanelsActivity extends BaseActivity {
    private RadioButton mSep, mComb;
    private Illustration mIll;

    @Override protected String pageTitle() { return org.lumirage.common.L.t("Powiadomienia i Szybkie ustawienia", "Notifications & Quick Settings"); }

    @Override
    protected void build() {
        mIll = new Illustration(this);
        LinearLayout.LayoutParams ip = Ui.lp(-1, Ui.dp(this, 260));
        ip.leftMargin = ip.rightMargin = Ui.dp(this, 16);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Sys.tile(this));
        bg.setCornerRadius(Ui.dp(this, 24));
        mIll.setBackground(bg);
        content.addView(mIll, ip);

        Ui.Group g = Ui.group(this, content, org.lumirage.common.L.t("Panele", "Panels"));
        mSep = Ui.radioRow(g, org.lumirage.common.L.t("Rozdzielone", "Separate"),
                org.lumirage.common.L.t("Przesuń w dół od prawej górnej krawędzi, aby otworzyć Szybkie ustawienia. ", "Swipe down from the top right edge to open Quick Settings. ")
                        + org.lumirage.common.L.t("Przesuń w dół od lewej, aby otworzyć powiadomienia.", "Swipe down from the left to open notifications."), false, v -> choose(true));
        mComb = Ui.radioRow(g, org.lumirage.common.L.t("Połączone (klasyczne)", "Combined (classic)"),
                org.lumirage.common.L.t("Przesuń w dół od góry ekranu, aby otworzyć klasyczny panel, który łączy powiadomienia ", "Swipe down from the top of the screen to open the classic panel that combines notifications ")
                        + org.lumirage.common.L.t("i Szybkie ustawienia.", "and Quick Settings."), false, v -> choose(false));
        Ui.footer(this, content, org.lumirage.common.L.t("Opcję znajdziesz też jako kafelek „Panele” w edycji Szybkich ustawień.", "You can also find this option as the “Panels” tile when editing Quick Settings."));
        refresh();
    }

    private void choose(boolean dual) {
        if (Store.bool(this, Const.K_DUAL_SHADE, false) == dual) return;
        Store.put(this, Const.K_DUAL_SHADE, dual ? "1" : "0");
        Bundle b = new Bundle();
        b.putBoolean("on", dual);
        Store.command(this, Const.CMD_DUAL_SHADE, b);
        refresh();
    }

    private void refresh() {
        boolean dual = Store.bool(this, Const.K_DUAL_SHADE, false);
        mSep.setChecked(dual);
        mComb.setChecked(!dual);
        mIll.setDual(dual);
    }

    static final class Illustration extends View {
        private boolean mDual;
        private float mT;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final android.animation.ValueAnimator mAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);

        Illustration(Context c) {
            super(c);
            mAnim.setDuration(3200);
            mAnim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            mAnim.setInterpolator(new android.view.animation.LinearInterpolator());
            mAnim.addUpdateListener(a -> { mT = (Float) a.getAnimatedValue(); invalidate(); });
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setDual(boolean d) { mDual = d; mAnim.setCurrentPlayTime(0); invalidate(); }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); mAnim.start(); }
        @Override protected void onDetachedFromWindow() { mAnim.cancel(); super.onDetachedFromWindow(); }

        private static float ease(float x) {
            x = Math.max(0f, Math.min(1f, x));
            return x < 0.5f ? 4 * x * x * x : 1 - (float) Math.pow(-2 * x + 2, 3) / 2;
        }

        private float pull(float t) {
            if (t < 0.12f) return 0f;
            if (t < 0.50f) return ease((t - 0.12f) / 0.38f);
            if (t < 0.80f) return 1f;
            return 1f - ease((t - 0.80f) / 0.20f);
        }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float h = getHeight() * 0.82f, w = h * 0.50f, t = (getHeight() - h) / 2f;
            if (mDual) {
                float gap = 28 * d;
                float l1 = getWidth() / 2f - gap / 2f - w, l2 = getWidth() / 2f + gap / 2f;
                float phase = mT < 0.5f ? mT * 2f : (mT - 0.5f) * 2f;
                boolean left = mT < 0.5f;
                phone(c, l1, t, w, h, d, false, left ? pull(phase) : 0f, 0.28f);
                phone(c, l2, t, w, h, d, true, left ? 0f : pull(phase), 0.78f);
                touch(c, left ? l1 : l2, t, w, h, d, left ? 0.28f : 0.78f, phase);
            } else {
                float l = (getWidth() - w) / 2f;
                combined(c, l, t, w, h, d, pull(mT));
                touch(c, l, t, w, h, d, 0.5f, mT);
            }
        }

        private void screen(Canvas c, float l, float t, float w, float h, float d) {
            Context x = getContext();
            p.setStyle(Paint.Style.FILL);
            p.setColor(Sys.containerHighest(x));
            r.set(l, t, l + w, t + h);
            c.drawRoundRect(r, 16 * d, 16 * d, p);
            p.setColor(Sys.bg(x));
            r.set(l + 3 * d, t + 3 * d, l + w - 3 * d, t + h - 3 * d);
            c.drawRoundRect(r, 13 * d, 13 * d, p);
            p.setColor(Sys.onSurfaceVariant(x));
            p.setAlpha(160);
            r.set(l + 10 * d, t + 9 * d, l + 22 * d, t + 12 * d);
            c.drawRoundRect(r, 2 * d, 2 * d, p);
            r.set(l + w - 22 * d, t + 9 * d, l + w - 10 * d, t + 12 * d);
            c.drawRoundRect(r, 2 * d, 2 * d, p);
            p.setAlpha(255);
            p.setColor(Sys.secondaryContainer(x));
            float cy = t + h - 20 * d;
            for (int i = 0; i < 4; i++) c.drawCircle(l + w * (0.2f + i * 0.2f), cy, 5.5f * d, p);
        }

        private void phone(Canvas c, float l, float t, float w, float h, float d, boolean qs, float k, float fx) {
            Context x = getContext();
            screen(c, l, t, w, h, d);
            if (k <= 0f) return;
            int save = c.save();
            r.set(l + 3 * d, t + 3 * d, l + w - 3 * d, t + h - 3 * d);
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, 13 * d, 13 * d, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            float ph = (qs ? 0.62f : 0.56f) * h;
            float top = t + 3 * d - ph * (1f - k);
            p.setColor(Sys.containerHigh(x));
            r.set(l + 3 * d, top - 20 * d, l + w - 3 * d, top + ph);
            c.drawRoundRect(r, 14 * d, 14 * d, p);
            float in = 9 * d, y = top + 18 * d, cw = w - 6 * d - 2 * in;
            if (qs) {
                p.setColor(Sys.primary(x));
                r.set(l + 3 * d + in, y, l + 3 * d + in + cw * 0.6f, y + 8 * d);
                c.drawRoundRect(r, 4 * d, 4 * d, p);
                p.setColor(Sys.secondaryContainer(x));
                r.set(l + 3 * d + in + cw * 0.6f + 2 * d, y, l + 3 * d + in + cw, y + 8 * d);
                c.drawRoundRect(r, 4 * d, 4 * d, p);
                y += 14 * d;
                float tw = (cw - 4 * d) / 2f;
                for (int row = 0; row < 2; row++) {
                    for (int i = 0; i < 2; i++) {
                        p.setColor(row == 0 && i == 0 ? Sys.primary(x) : Sys.secondaryContainer(x));
                        r.set(l + 3 * d + in + i * (tw + 4 * d), y, l + 3 * d + in + i * (tw + 4 * d) + tw, y + 14 * d);
                        c.drawRoundRect(r, 7 * d, 7 * d, p);
                    }
                    y += 18 * d;
                }
                float sw = (cw - 12 * d) / 4f;
                for (int i = 0; i < 4; i++) {
                    p.setColor(i == 1 ? Sys.primary(x) : Sys.secondaryContainer(x));
                    r.set(l + 3 * d + in + i * (sw + 4 * d), y, l + 3 * d + in + i * (sw + 4 * d) + sw, y + 14 * d);
                    c.drawRoundRect(r, 7 * d, 7 * d, p);
                }
            } else {
                for (int i = 0; i < 3; i++) {
                    p.setColor(Sys.containerHighest(x));
                    r.set(l + 3 * d + in, y, l + 3 * d + in + cw, y + 22 * d);
                    c.drawRoundRect(r, (i == 0 ? 10 : 4) * d, (i == 0 ? 10 : 4) * d, p);
                    p.setColor(i == 0 ? Sys.primary(x) : Sys.secondaryContainer(x));
                    c.drawCircle(l + 3 * d + in + 10 * d, y + 11 * d, 5 * d, p);
                    p.setColor(Sys.onSurfaceVariant(x));
                    p.setAlpha(170);
                    r.set(l + 3 * d + in + 20 * d, y + 7 * d, l + 3 * d + in + cw * 0.8f, y + 9.5f * d);
                    c.drawRoundRect(r, d, d, p);
                    r.set(l + 3 * d + in + 20 * d, y + 13 * d, l + 3 * d + in + cw * 0.6f, y + 15.5f * d);
                    c.drawRoundRect(r, d, d, p);
                    p.setAlpha(255);
                    y += 24 * d;
                }
            }
            c.restoreToCount(save);
        }

        private void combined(Canvas c, float l, float t, float w, float h, float d, float k) {
            Context x = getContext();
            screen(c, l, t, w, h, d);
            if (k <= 0f) return;
            int save = c.save();
            r.set(l + 3 * d, t + 3 * d, l + w - 3 * d, t + h - 3 * d);
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, 13 * d, 13 * d, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            float ph = 0.86f * h;
            float top = t + 3 * d - ph * (1f - k);
            p.setColor(Sys.containerHigh(x));
            r.set(l + 3 * d, top - 20 * d, l + w - 3 * d, top + ph);
            c.drawRoundRect(r, 14 * d, 14 * d, p);
            float in = 9 * d, y = top + 18 * d, cw = w - 6 * d - 2 * in, x0 = l + 3 * d + in;
            p.setColor(Sys.primary(x));
            r.set(x0, y, x0 + cw * 0.6f, y + 8 * d);
            c.drawRoundRect(r, 4 * d, 4 * d, p);
            p.setColor(Sys.secondaryContainer(x));
            r.set(x0 + cw * 0.6f + 2 * d, y, x0 + cw, y + 8 * d);
            c.drawRoundRect(r, 4 * d, 4 * d, p);
            y += 14 * d;
            float tw = (cw - 4 * d) / 2f;
            for (int i = 0; i < 2; i++) {
                p.setColor(i == 0 ? Sys.primary(x) : Sys.secondaryContainer(x));
                r.set(x0 + i * (tw + 4 * d), y, x0 + i * (tw + 4 * d) + tw, y + 14 * d);
                c.drawRoundRect(r, 7 * d, 7 * d, p);
            }
            y += 18 * d;
            float sw = (cw - 12 * d) / 4f;
            for (int i = 0; i < 4; i++) {
                p.setColor(i == 2 ? Sys.primary(x) : Sys.secondaryContainer(x));
                r.set(x0 + i * (sw + 4 * d), y, x0 + i * (sw + 4 * d) + sw, y + 14 * d);
                c.drawRoundRect(r, 7 * d, 7 * d, p);
            }
            y += 22 * d;
            for (int i = 0; i < 2; i++) {
                p.setColor(Sys.containerHighest(x));
                r.set(x0, y, x0 + cw, y + 22 * d);
                c.drawRoundRect(r, (i == 0 ? 10 : 4) * d, (i == 0 ? 10 : 4) * d, p);
                p.setColor(i == 0 ? Sys.primary(x) : Sys.secondaryContainer(x));
                c.drawCircle(x0 + 10 * d, y + 11 * d, 5 * d, p);
                p.setColor(Sys.onSurfaceVariant(x));
                p.setAlpha(170);
                r.set(x0 + 20 * d, y + 7 * d, x0 + cw * 0.8f, y + 9.5f * d);
                c.drawRoundRect(r, d, d, p);
                r.set(x0 + 20 * d, y + 13 * d, x0 + cw * 0.6f, y + 15.5f * d);
                c.drawRoundRect(r, d, d, p);
                p.setAlpha(255);
                y += 24 * d;
            }
            c.restoreToCount(save);
        }

        private void touch(Canvas c, float l, float t, float w, float h, float d, float fx, float phase) {
            float a;
            if (phase < 0.06f) a = phase / 0.06f;
            else if (phase < 0.52f) a = 1f;
            else if (phase < 0.62f) a = 1f - (phase - 0.52f) / 0.10f;
            else a = 0f;
            if (a <= 0f) return;
            float k = phase < 0.12f ? 0f : ease((Math.min(phase, 0.5f) - 0.12f) / 0.38f);
            float cx = l + w * fx, cy = t + 14 * d + k * h * 0.42f;
            Context x = getContext();
            p.setColor(Sys.onSurface(x));
            p.setAlpha(Math.round(70 * a));
            c.drawCircle(cx, cy, 13 * d, p);
            p.setAlpha(Math.round(220 * a));
            c.drawCircle(cx, cy, 7 * d, p);
            p.setAlpha(255);
        }
    }
}
