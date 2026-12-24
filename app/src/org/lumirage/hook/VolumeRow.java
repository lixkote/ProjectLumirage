package org.lumirage.hook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

// volume slider, sysui has none for qs
final class VolumeRow extends LinearLayout {
    private final Track mTrack;
    private final AudioManager mAudio;
    private final BroadcastReceiver mRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { mTrack.sync(); }
    };

    VolumeRow(Context ctx) {
        super(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        mAudio = ctx.getSystemService(AudioManager.class);
        setOrientation(HORIZONTAL);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        mTrack = new Track(ctx);
        addView(mTrack, new LayoutParams(0, Math.round(48 * d), 1f));
        FrameLayout slot = new FrameLayout(ctx);
        ImageView more = new ImageView(ctx);
        more.setImageDrawable(icon(ctx, "ic_qs_more"));
        int primary = HeaderExtras.primary(ctx);
        more.setImageTintList(android.content.res.ColorStateList.valueOf(HeaderExtras.onPrimary(ctx)));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(primary);
        more.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33000000), bg, null));
        int p = Math.round(6 * d);
        more.setPadding(p, p, p, p);
        more.setContentDescription(org.lumirage.common.L.t("Więcej ustawień głośności", "More volume settings"));
        more.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            QsOverlay.startFromShade(v, new Intent("android.settings.panel.action.VOLUME"));
        });
        slot.addView(more, new FrameLayout.LayoutParams(Math.round(32 * d), Math.round(32 * d), android.view.Gravity.CENTER));
        LayoutParams slp = new LayoutParams(Math.round(48 * d), Math.round(48 * d));
        slp.leftMargin = Math.round(12 * d);
        addView(slot, slp);
    }

    static Drawable icon(Context c, String name) {
        try {
            Context mod = c.createPackageContext(org.lumirage.Const.PKG, Context.CONTEXT_IGNORE_SECURITY);
            int id = mod.getResources().getIdentifier(name, "drawable", org.lumirage.Const.PKG);
            return id != 0 ? mod.getDrawable(id).mutate() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try {
            getContext().registerReceiver(mRx, new IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                    Context.RECEIVER_EXPORTED);
        } catch (Throwable t) { H.log("volume rx", t); }
        mTrack.sync();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        try { getContext().unregisterReceiver(mRx); } catch (Throwable ignored) { }
    }

    @Override protected void onVisibilityChanged(View v, int vis) {
        super.onVisibilityChanged(v, vis);
        if (vis == VISIBLE && mTrack != null) mTrack.sync();
    }

    private final class Track extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();
        private final RectF mR = new RectF();
        private final float mD;
        private float mFrac;
        private int mLast = -1;
        private boolean mDrag;
        private Drawable mUp, mDown, mOff;

        Track(Context c) {
            super(c);
            mD = c.getResources().getDisplayMetrics().density;
            mUp = icon(c, "ic_qs_vol_up");
            mDown = icon(c, "ic_qs_vol_down");
            mOff = icon(c, "ic_qs_vol_off");
            setContentDescription(org.lumirage.common.L.t("Głośność multimediów", "Media volume"));
        }

        int max() { return Math.max(1, mAudio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); }

        void sync() {
            if (mDrag) return;
            int v = mAudio.getStreamVolume(AudioManager.STREAM_MUSIC);
            mLast = v;
            mFrac = v / (float) max();
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float pad = 2 * mD;
            float x = Math.max(0, Math.min(1, (e.getX() - pad) / Math.max(1, getWidth() - 2 * pad)));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    mDrag = true;
                    mHapFrac = -1f;
                    mVel = 0f;
                    mAtLow = mAtHigh = false;
                case MotionEvent.ACTION_MOVE: {
                    haptics(x, e);
                    mFrac = x;
                    int v = Math.round(x * max());
                    if (v != mLast) {
                        mLast = v;
                        mAudio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mDrag = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    sync();
                    return true;
            }
            return super.onTouchEvent(e);
        }

        // same numbers and msdl tokens as the stock a16 volume slider haptics
        private static final float MAX_SCALE = 0.2f, MIN_SCALE = 0f, VEL_BUMP = 0.1f;
        private static final float DELTA_PROGRESS = 0.02f, MAX_VEL = 0.5f, LOWER_BOOK = 0.05f, UPPER_BOOK = 1f;
        private static final float EXPONENT = 1f / 0.89f;
        private static final int LOW_TICKS = 4;
        private float mHapFrac = -1f, mVel;
        private long mHapT, mLastTex;
        private boolean mAtLow, mAtHigh;
        private Object mPlayer, mTexture, mLimit, mAttrs;
        private java.lang.reflect.Constructor<?> mScaleCtor;
        private java.lang.reflect.Method mPlay;
        private android.os.Vibrator mVib;
        private float mTexInterval = 48f;
        private boolean mHapInit;

        private void initHaptics() {
            if (mHapInit) return;
            mHapInit = true;
            ClassLoader cl = VolumeRow.class.getClassLoader();
            try { mVib = getContext().getSystemService(android.os.VibratorManager.class).getDefaultVibrator(); }
            catch (Throwable t) { mVib = getContext().getSystemService(android.os.Vibrator.class); }
            try {
                int[] dur = mVib.getPrimitiveDurations(android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK);
                if (dur != null && dur.length > 0 && dur[0] > 0) mTexInterval = dur[0] * LOW_TICKS;
            } catch (Throwable ignored) { }
            try {
                ClassLoader sui = getContext().getClassLoader();
                Class<?> comp = sui.loadClass("com.google.android.msdl.domain.MSDLPlayer$Companion");
                Object inst = null;
                try { java.lang.reflect.Field f = comp.getDeclaredField("$$INSTANCE"); f.setAccessible(true); inst = f.get(null); } catch (Throwable ignored) { }
                for (java.lang.reflect.Method m : comp.getDeclaredMethods()) {
                    Class<?>[] t = m.getParameterTypes();
                    if (m.getName().equals("createPlayer") && t.length == 2 && t[0] == android.os.Vibrator.class) {
                        m.setAccessible(true);
                        mPlayer = m.invoke(inst, mVib, (java.util.concurrent.Executor) Runnable::run);
                        break;
                    }
                }
                Class<?> tok = sui.loadClass("com.google.android.msdl.data.model.MSDLToken");
                mTexture = tok.getField("DRAG_INDICATOR_CONTINUOUS").get(null);
                mLimit = tok.getField("DRAG_THRESHOLD_INDICATOR_LIMIT").get(null);
                Class<?> dvs = sui.loadClass("com.google.android.msdl.domain.InteractionProperties$DynamicVibrationScale");
                mScaleCtor = dvs.getDeclaredConstructor(float.class, android.os.VibrationAttributes.class);
                mScaleCtor.setAccessible(true);
                Class<?> ip = sui.loadClass("com.google.android.msdl.domain.InteractionProperties");
                mPlay = sui.loadClass("com.google.android.msdl.domain.MSDLPlayer").getMethod("playToken", tok, ip);
                try {
                    java.lang.reflect.Field fa = sui.loadClass("com.android.systemui.haptics.slider.SliderHapticFeedbackProvider")
                            .getDeclaredField("VIBRATION_ATTRIBUTES_PIPELINING");
                    fa.setAccessible(true);
                    mAttrs = fa.get(null);
                } catch (Throwable ignored) { }
                if (mAttrs == null) mAttrs = new android.os.VibrationAttributes.Builder().setUsage(android.os.VibrationAttributes.USAGE_TOUCH).build();
            } catch (Throwable t) {
                H.log("volume haptics (msdl)", t);
                mPlayer = null;
            }
        }

        private float accel(float x) { return x * x; }

        private float texScale(float vel, float progress) {
            float v = accel(Math.min(vel / MAX_VEL, 1f));
            float s = (float) Math.pow(v * VEL_BUMP + accel(progress) * (MAX_SCALE - MIN_SCALE) + MIN_SCALE, EXPONENT);
            return Math.max(0f, Math.min(1f, s));
        }

        private float edgeScale(float vel) {
            float v = accel(Math.min(vel / MAX_VEL, 1f));
            float s = (float) Math.pow((UPPER_BOOK - LOWER_BOOK) * v + LOWER_BOOK, EXPONENT);
            return Math.max(0f, Math.min(1f, s));
        }

        private void play(Object token, float scale, int fallbackPrimitive) {
            try {
                if (mPlayer != null) { mPlay.invoke(mPlayer, token, mScaleCtor.newInstance(scale, mAttrs)); return; }
            } catch (Throwable t) { H.log("volume haptics", t); mPlayer = null; }
            try {
                android.os.VibrationEffect.Composition comp = android.os.VibrationEffect.startComposition();
                int n = fallbackPrimitive == android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK ? LOW_TICKS : 1;
                for (int i = 0; i < n; i++) comp.addPrimitive(fallbackPrimitive, Math.max(0.05f, scale));
                mVib.vibrate(comp.compose(), new android.os.VibrationAttributes.Builder()
                        .setUsage(android.os.VibrationAttributes.USAGE_TOUCH).build());
            } catch (Throwable t) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            }
        }

        private void haptics(float frac, MotionEvent e) {
            initHaptics();
            long now = android.os.SystemClock.elapsedRealtime();
            if (mHapFrac >= 0f) {
                float dt = Math.max(1, now - mHapT) / 1000f;
                float v = Math.abs(frac - mHapFrac) / dt;
                mVel = mVel * 0.6f + v * 0.4f;
            }
            mHapT = now;
            if (frac >= 1f || frac <= 0f) {
                boolean high = frac >= 1f;
                if (high ? !mAtHigh : !mAtLow) {
                    play(mLimit, edgeScale(mVel), android.os.VibrationEffect.Composition.PRIMITIVE_CLICK);
                    if (high) mAtHigh = true; else mAtLow = true;
                }
                mHapFrac = frac;
                return;
            }
            boolean wasAtEnd = mAtHigh || mAtLow;
            mAtHigh = mAtLow = false;
            boolean timeOk = now - mLastTex >= mTexInterval;
            boolean deltaOk = mHapFrac < 0f || Math.abs(frac - mHapFrac) >= DELTA_PROGRESS;
            if (wasAtEnd || (timeOk && deltaOk)) {
                play(mTexture, texScale(mVel, frac), android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK);
                mLastTex = now;
                mHapFrac = frac;
            }
        }

        @Override protected void onDraw(Canvas c) {
            Context x = getContext();
            float in = 2 * mD;
            c.save();
            c.translate(in, 0);
            float w = getWidth() - 2 * in, h = getHeight();
            float th = 40 * mD, top = (h - th) / 2f, bot = top + th;
            // same corners as the brightness slider
            float outer = 12 * mD, inner = 2 * mD, gap = 6 * mD, hw = 4 * mD;
            int primary = HeaderExtras.primary(x);
            int track = QsOverlay.inactiveColor(x);
            float hx = Math.max(hw / 2, Math.min(w - hw / 2, mFrac * w));
            float il = Math.min(w, hx + hw / 2 + gap);
            if (il < w) {
                mPaint.setColor(track);
                rr(il, top, w, bot, inner, outer);
                c.drawPath(mPath, mPaint);
            }
            float ar = hx - hw / 2 - gap;
            if (ar > 0) {
                mPaint.setColor(primary);
                rr(0, top, ar, bot, outer, inner);
                c.drawPath(mPath, mPaint);
            }
            mPaint.setColor(primary);
            mR.set(hx - hw / 2, top - 4 * mD, hx + hw / 2, bot + 4 * mD);
            c.drawRoundRect(mR, hw / 2, hw / 2, mPaint);
            Drawable ic = mLast <= 0 ? mOff : mFrac < 0.5f ? mDown : mUp;
            if (ic != null) {
                int s = Math.round(24 * mD);
                int r = Math.round(w - 12 * mD), l = r - s, t = Math.round((h - s) / 2f);
                boolean onActive = ar > r;
                ic.setTint(onActive ? HeaderExtras.onPrimary(x) : HeaderExtras.onSurface(x));
                ic.setBounds(l, t, r, t + s);
                ic.draw(c);
            }
            c.restore();
        }

        private void rr(float l, float t, float r, float b, float rl, float rr) {
            rl = Math.min(rl, (r - l) / 2); rr = Math.min(rr, (r - l) / 2);
            mR.set(l, t, r, b);
            mPath.reset();
            mPath.addRoundRect(mR, new float[]{rl, rl, rr, rr, rr, rr, rl, rl}, Path.Direction.CW);
        }
    }
}
