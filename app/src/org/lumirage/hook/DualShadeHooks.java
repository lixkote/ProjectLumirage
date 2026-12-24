package org.lumirage.hook;

import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import org.lumirage.Const;

import java.lang.ref.WeakReference;

import de.robv.android.xposed.XC_MethodHook;

// android 17 split panels on top of the old shade, release los has the flexiglass one compiled out
final class DualShadeHooks {
    private DualShadeHooks() {}

    static final int NONE = 0, NOTIF = 1, QS = 2;
    static volatile int sMode = NONE;
    private static WeakReference<Object> sNpvc = new WeakReference<>(null);
    private static WeakReference<Object> sQsc = new WeakReference<>(null);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean sCollapsing;
    private static WeakReference<Object> sScrim = new WeakReference<>(null);
    private static WeakReference<Card> sCard = new WeakReference<>(null);
    private static WeakReference<QsOverlay> sOverlay = new WeakReference<>(null);
    private static boolean sOverlayBroken;
    private static ClassLoader sCl;

    static QsOverlay overlay(ViewGroup panel, Object qsc) {
        if (sOverlayBroken || QsOverlay.disabledByCrashes()) return null;
        QsOverlay o = sOverlay.get();
        if (o != null && o.getParent() == panel) return o;
        Object qs = H.get(qsc, "mQs");
        if (qs == null || !qs.getClass().getName().endsWith("QSFragmentCompose")) {
            diag("QS overlay: mQs=" + (qs == null ? "null" : qs.getClass().getName()));
            return null;
        }
        QsOverlay created = null;
        try {
            o = created = new QsOverlay(panel.getContext(), sCl, qs);
            o.setVisibility(View.GONE);
            panel.addView(o, 0, new ViewGroup.LayoutParams(-1, -1));
            sOverlay = new WeakReference<>(o);
            H.log("QS overlay port attached");
            return o;
        } catch (Throwable t) {
            sOverlayBroken = true;
            if (created != null) created.dispose();
            H.log("QS overlay port unavailable, using legacy QS", t);
            android.util.Log.e("Lumirage", "QS overlay port", t);
            return null;
        }
    }

    static float sPanelBottom;
    private static long sDiagAt;

    private static Object sMhm, sKmc;

    static boolean mediaInNotifs() {
        return enabled() && sMode == QS && active() && Cfg.bool(Const.K_MEDIA_NOTIF, true);
    }

    static void refreshMedia() {
        Object m = sMhm;
        try {
            if (m != null) H.call(m, "updateDesiredLocation", true, true);
        } catch (Throwable t) {
            H.log("media refresh", t);
        }
    }

    // the real player gets stolen from the lock screen host, its the only one w/ seekbar
    private static void hookMedia(ClassLoader cl) {
        Class<?> mhm = H.cls("com.android.systemui.media.controls.ui.controller.MediaHierarchyManager", cl);
        Class<?> kmc = H.cls("com.android.systemui.media.controls.ui.controller.KeyguardMediaController", cl);
        if (mhm == null || kmc == null) { H.log("media classes not found"); return; }
        H.hookAll(mhm, "calculateLocation", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                sMhm = p.thisObject;
                if (mediaInNotifs()) p.setResult(2);
            }
        });
        H.hookAll(mhm, "shouldAnimateTransition", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) { if (active()) p.setResult(false); }
        });
        H.hookAll(mhm, "isCurrentlyInGuidedTransformation", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) { if (active()) p.setResult(false); }
        });
        H.hookAllConstructors(mhm, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) { sMhm = p.thisObject; }
        });
        H.hookAllConstructors(kmc, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) { sKmc = p.thisObject; }
        });
        H.hookAll(kmc, "attachSinglePaneContainer", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                sKmc = p.thisObject;
                View hv = mediaHostView();
                if (hv != null && hv.getParent() == sMediaBox.get()) ((ViewGroup) hv.getParent()).removeView(hv);
            }
        });
    }

    private static WeakReference<android.widget.FrameLayout> sMediaBox = new WeakReference<>(null);

    private static View mediaHostView() {
        Object k = sKmc;
        Object host = k != null ? H.get(k, "mediaHost") : null;
        Object hv = host != null ? H.get(host, "hostView") : null;
        return hv instanceof View ? (View) hv : null;
    }

    private static float placeMedia(ViewGroup panel, ViewGroup slot) {
        if (!mediaInNotifs() || slot == null) { restoreMedia(); return 0; }
        View hv = mediaHostView();
        if (hv == null) return 0;
        android.widget.FrameLayout box = sMediaBox.get();
        if (box != slot) { sMediaBox = new WeakReference<>((android.widget.FrameLayout) slot); box = (android.widget.FrameLayout) slot; }
        if (hv.getParent() != box) {
            if (hv.getParent() instanceof ViewGroup) ((ViewGroup) hv.getParent()).removeView(hv);
            box.addView(hv, new android.widget.FrameLayout.LayoutParams(-1, -2));
            panel.post(DualShadeHooks::refreshMedia);
        }
        if (box.getVisibility() != View.VISIBLE) box.setVisibility(View.VISIBLE);
        // lockscreen rules hide the player while unlocked (clickable but not drawn), force it
        if (hv instanceof ViewGroup && ((ViewGroup) hv).getChildCount() > 0) {
            View mf = ((ViewGroup) hv).getChildAt(0);
            if (mf.getAlpha() != 1f) mf.setAlpha(1f);
            if (mf.getVisibility() != View.VISIBLE) mf.setVisibility(View.VISIBLE);
            if (mf.getClipBounds() != null) mf.setClipBounds(null);
            if (hv.getAlpha() != 1f) hv.setAlpha(1f);
            if (hv.getClipBounds() != null) hv.setClipBounds(null);
            if (hv.getWidth() > 0 && hv.getHeight() > 0 && (mf.getLeft() != 0 || mf.getTop() != 0
                    || mf.getWidth() != hv.getWidth() || mf.getHeight() != hv.getHeight())) {
                if (sMediaFixLog++ < 3) H.log("media fix: frame " + mf.getLeft() + "," + mf.getTop() + " "
                        + mf.getWidth() + "x" + mf.getHeight() + " host " + hv.getWidth() + "x" + hv.getHeight());
                mf.setLeftTopRightBottom(0, 0, hv.getWidth(), hv.getHeight());
            }
            Object mcc = sMhm != null ? H.get(sMhm, "mediaCarouselController") : null;
            Object car = mcc != null ? H.get(mcc, "mediaCarousel") : null;
            if (car instanceof View) {
                View cv = (View) car;
                if (cv.getVisibility() != View.VISIBLE) cv.setVisibility(View.VISIBLE);
                if (cv.getAlpha() < 1f) cv.setAlpha(1f);
            }
            if (mf.getTranslationX() != 0f) mf.setTranslationX(0f);
            if (mf.getTranslationY() != 0f) mf.setTranslationY(0f);
            if (!sMediaDumped && mf.getHeight() > 0) { sMediaDumped = true; dumpMedia(mf, 0, new StringBuilder("media tree:")); }
        }
        if (!(hv instanceof ViewGroup) || ((ViewGroup) hv).getChildCount() == 0) {
            // carousel is still in another host, pull it here
            long now = android.os.SystemClock.uptimeMillis();
            if (now - sMediaPull > 250) {
                sMediaPull = now;
                panel.post(() -> {
                    refreshMedia();
                    Object m = sMhm;
                    if (m != null) H.call(m, "updateHostAttachment");
                });
            }
            return 0;
        }
        float h = hv.getVisibility() == View.VISIBLE ? hv.getHeight() : 0;
        return h > 0 ? h : 0;
    }

    private static boolean sMediaDumped;
    private static int sMediaFixLog;
    private static long sMediaPull;
    private static final int[] sLoc = new int[2];

    private static void dumpMedia(View v, int depth, StringBuilder b) {
        b.append("\n");
        for (int i = 0; i < depth; i++) b.append("  ");
        b.append(v.getClass().getSimpleName()).append(" a=").append(v.getAlpha()).append(" vis=").append(v.getVisibility())
                .append(" ").append(v.getLeft()).append(",").append(v.getTop()).append(" ").append(v.getWidth()).append("x")
                .append(v.getHeight()).append(" tx=").append(v.getTranslationX()).append(" ty=").append(v.getTranslationY())
                .append(" clip=").append(v.getClipBounds());
        if (v instanceof ViewGroup && depth < 4) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount() && i < 24; i++) dumpMedia(g.getChildAt(i), depth + 1, b);
        }
        if (depth == 0) H.log(b.toString());
    }

    static void restoreMedia() {
        android.widget.FrameLayout box = sMediaBox.get();
        View hv = mediaHostView();
        if (box != null && hv != null && hv.getParent() == box) {
            box.removeView(hv);
            try { H.call(sKmc, "reattachHostView"); } catch (Throwable t) { H.log("media restore", t); }
            refreshMedia();
        }
        if (box != null && box.getVisibility() != View.GONE) box.setVisibility(View.GONE);
    }

    private static float sDownX, sDownY;
    private static boolean sSwipeCandidate, sSwiped;
    private static float sSlop;
    private static android.view.VelocityTracker sVt;

    private static View panelView() {
        Object n = sNpvc.get();
        Object v = n != null ? H.get(n, "mView") : null;
        return v instanceof View ? (View) v : null;
    }

    private static void hookSwipe(ClassLoader cl) {
        Class<?> w = H.cls("com.android.systemui.shade.NotificationShadeWindowView", cl);
        if (w == null) return;
        H.hookAll(w, "dispatchTouchEvent", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (!(p.args[0] instanceof MotionEvent) || !enabled() || sMode == NONE) return;
                MotionEvent e = (MotionEvent) p.args[0];
                float d = ((View) p.thisObject).getResources().getDisplayMetrics().density;
                if (HeaderExtras.onTouch(e, 10 * d)) return;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: {
                        Object n = sNpvc.get();
                        Object ef = n != null ? H.get(n, "mExpandedFraction") : null;
                        boolean open = ef instanceof Float && (Float) ef > 0.99f;
                        sSwipeCandidate = open && e.getY() > sPanelBottom + 8 * d;
                        sSwiped = false;
                        sDownX = e.getX();
                        sDownY = e.getY();
                        if (sVt != null) sVt.recycle();
                        sVt = android.view.VelocityTracker.obtain();
                        sVt.addMovement(e);
                        break;
                    }
                    case MotionEvent.ACTION_MOVE: {
                        if (sVt != null) sVt.addMovement(e);
                        if (sSwiped) {
                            View panel = panelView();
                            float dx = e.getX() - sDownX;
                            if (panel != null) {
                                setSlide(panel, dx - Math.signum(dx) * sSlop,
                                        1f - Math.min(0.6f, Math.abs(dx) / Math.max(1f, panel.getWidth())));
                            }
                            p.setResult(true);
                            return;
                        }
                        if (!sSwipeCandidate) return;
                        float dx = Math.abs(e.getX() - sDownX), dy = Math.abs(e.getY() - sDownY);
                        if (dx > 24 * d && dx > 2 * dy) {
                            sSwiped = true;
                            sSwipeGuard = true;
                            guardWatchdog();
                            sSlop = 24 * d;
                            MotionEvent c = MotionEvent.obtain(e);
                            c.setAction(MotionEvent.ACTION_CANCEL);
                            c.setLocation(sDownX, sDownY);
                            try { de.robv.android.xposed.XposedBridge.invokeOriginalMethod(p.method, p.thisObject, new Object[]{c}); }
                            catch (Throwable ignored) { }
                            c.recycle();
                            p.setResult(true);
                        } else if (dy > 24 * d) {
                            sSwipeCandidate = false;
                        }
                        break;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        if (sSwiped) {
                            float vx = 0;
                            if (sVt != null) { sVt.addMovement(e); sVt.computeCurrentVelocity(1000); vx = sVt.getXVelocity(); }
                            float dx = e.getX() - sDownX;
                            View panel = panelView();
                            boolean commit = e.getActionMasked() == MotionEvent.ACTION_UP && panel != null
                                    && (Math.abs(dx) > panel.getWidth() * 0.25f || (Math.abs(vx) > 1200 * d / 2 && Math.signum(vx) == Math.signum(dx)));
                            if (panel == null) releaseGuard();
                            slideFinish(panel, commit, dx < 0 ? -1 : 1);
                            p.setResult(true);
                        }
                        sSwiped = false;
                        sSwipeCandidate = false;
                        break;
                    }
                }
            }
        });
    }

    private static final android.view.animation.Interpolator EMPHASIZED =
            new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f);

    private static android.animation.ValueAnimator sSlideAnim;

    // on a16 nssl lives outside the panel view so move it too
    static void setSlide(View panel, float tx, float alpha) {
        panel.setTranslationX(tx);
        panel.setAlpha(alpha);
        View nssl = stackView();
        if (nssl != null && !isDescendant(nssl, panel)) {
            nssl.setTranslationX(tx);
            nssl.setAlpha(alpha);
        }
    }

    private static View stackView() {
        Object q = sQsc.get();
        Object ctl = q != null ? H.get(q, "mNotificationStackScrollLayoutController") : null;
        Object v = ctl != null ? H.get(ctl, "mView") : null;
        return v instanceof View ? (View) v : null;
    }

    private static boolean isDescendant(View v, View parent) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    private static void animateSlide(final View panel, float toX, float toA, long dur,
                                     android.animation.TimeInterpolator interp, final Runnable end) {
        if (sSlideAnim != null) sSlideAnim.cancel();
        final float fx = panel.getTranslationX(), fa = panel.getAlpha();
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(dur);
        va.setInterpolator(interp);
        va.addUpdateListener(an -> {
            float f = (Float) an.getAnimatedValue();
            setSlide(panel, fx + (toX - fx) * f, fa + (toA - fa) * f);
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) { if (!cancelled && end != null) end.run(); }
        });
        sSlideAnim = va;
        va.start();
    }

    private static void slideFinish(final View panel, boolean commit, final int dir) {
        if (panel == null) return;
        if (!commit) {
            animateSlide(panel, 0f, 1f, 140, EMPHASIZED, DualShadeHooks::releaseGuard);
            return;
        }
        final float w = panel.getWidth();
        animateSlide(panel, dir * w * 0.3f, 0f, 70, new android.view.animation.AccelerateInterpolator(), () -> {
            switchPanel();
            setSlide(panel, -dir * w * 0.3f, 0f);
            whenSettled(panel, () -> animateSlide(panel, 0f, 1f, 150, EMPHASIZED, DualShadeHooks::releaseGuard));
        });
    }

    private static void whenSettled(final View panel, final Runnable r) {
        final long start = android.os.SystemClock.uptimeMillis();
        final float[] last = {Float.NaN, Float.NaN};
        final int[] stable = {0};
        panel.postOnAnimation(new Runnable() {
            @Override public void run() {
                try { updateCard(); } catch (Throwable ignored) { }
                Object q = sQsc.get();
                Object ctl = q != null ? H.get(q, "mNotificationStackScrollLayoutController") : null;
                View nssl = ctl != null && H.get(ctl, "mView") instanceof View ? (View) H.get(ctl, "mView") : null;
                float st = nssl != null ? stackTop(nssl) : 0;
                float a = sPanelBottom, b = nssl != null ? nssl.getTranslationY() + nssl.getTop()
                        + (st < Float.MAX_VALUE ? st : 0) : 0;
                if (Math.abs(a - last[0]) < 1f && Math.abs(b - last[1]) < 1f) stable[0]++; else stable[0] = 0;
                last[0] = a; last[1] = b;
                if (stable[0] >= 2 || android.os.SystemClock.uptimeMillis() - start > 220) r.run();
                else panel.postOnAnimation(this);
            }
        });
    }

    static volatile boolean sSwipeGuard;

    private static void releaseGuard() {
        MAIN.postDelayed(() -> { if (!sSwiped) sSwipeGuard = false; }, 350);
    }

    // cancelled slide never released the guard, next open got stuck half way
    private static void guardWatchdog() {
        MAIN.postDelayed(() -> {
            boolean animating = sSlideAnim != null && sSlideAnim.isRunning();
            if (sSwipeGuard && !animating && !sSwiped) sSwipeGuard = false;
            else if (sSwipeGuard) guardWatchdog();
        }, 900);
    }

    static void switchPanel() {
        Object q = sQsc.get(), n = sNpvc.get();
        if (q == null || n == null) return;
        try {
            if (sMode == QS) {
                setMode(NOTIF);
                // without this notifs cover the whole screen after switching back
                H.call(q, "setExpandImmediate", false);
                H.call(n, "setShowShelfOnly", false);
                H.call(q, "closeQs");
                H.call(n, "requestScrollerTopPaddingUpdate");
            } else {
                setMode(QS);
                H.call(n, "expandToQs");
            }
            apply();
        } catch (Throwable t) {
            H.log("switch panel", t);
        }
    }

    static void diag(String msg) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - sDiagAt < 5000) return;
        sDiagAt = now;
        H.log(msg);
    }

    static boolean overlayActive() {
        QsOverlay o = sOverlay.get();
        return o != null && o.getParent() != null && !sOverlayBroken && !QsOverlay.disabledByCrashes()
                && sMode == QS && active();
    }

    static boolean sOpened;
    static long sDownAt;
    static boolean sDownQsSide;

    static boolean unlockedShade() {
        Object q = sQsc.get();
        Object bar = q != null ? H.get(q, "mBarState") : null;
        return !(bar instanceof Integer) || (Integer) bar == 0;
    }

    static void recordDown(MotionEvent e, View ref) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        float w = ref != null && ref.getWidth() > 0 ? ref.getWidth()
                : android.content.res.Resources.getSystem().getDisplayMetrics().widthPixels;
        boolean rtl = ref != null && ref.isLayoutRtl();
        sDownQsSide = rtl ? e.getRawX() < w / 2f : e.getRawX() > w / 2f;
        sDownAt = android.os.SystemClock.uptimeMillis();
    }

    static boolean active() {
        if (!enabled() || sMode == NONE) return false;
        Object q = sQsc.get();
        Object bar = q != null ? H.get(q, "mBarState") : null;
        return bar instanceof Integer && (Integer) bar == 0;
    }

    static final class Card extends View {
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF mRect = new android.graphics.RectF();
        private float mBottom;
        Card(android.content.Context c) {
            super(c);
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void setBottomEdge(float b) {
            if (b != mBottom) { mBottom = b; invalidate(); invalidateOutline(); }
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            android.content.Context x = getContext();
            int fill = QsOverlay.panelFill(x);
            if (fill == 0) return;
            mPaint.setColor(fill);
            float r = QsOverlay.dimen(x, "overlay_shade_panel_shape_radius", 32 * x.getResources().getDisplayMetrics().density);
            float b = Math.max(mBottom, 0);
            r = Math.min(r, b / 2f);
            mRect.set(0, -r, getWidth(), b);
            c.drawRoundRect(mRect, r, r, mPaint);
        }
    }

    static void updateCard() {
        Object n = sNpvc.get();
        Object q = sQsc.get();
        if (n == null || q == null) return;
        Object panelObj = H.get(n, "mView");
        if (!(panelObj instanceof ViewGroup)) return;
        ViewGroup panel = (ViewGroup) panelObj;
        Card card = sCard.get();
        if (card == null || card.getParent() != panel) {
            card = new Card(panel.getContext());
            panel.addView(card, 0, new ViewGroup.LayoutParams(-1, -1));
            sCard = new WeakReference<>(card);
            final Card fc = card;
            panel.getViewTreeObserver().addOnPreDrawListener(() -> {
                if (fc.getParent() != null && sMode == NOTIF && active() && !sInPreDraw) {
                    sInPreDraw = true;
                    try { updateCard(); } catch (Throwable ignored) { } finally { sInPreDraw = false; }
                }
                return true;
            });
        }
        QsOverlay ov = sMode == QS && active() ? overlay(panel, q) : sOverlay.get();
        if (ov != null && (sOverlayBroken || QsOverlay.disabledByCrashes())) { ov.show(false); ov = null; }
        if (!active()) {
            releaseNssl();
            restoreMedia();
            try { HeaderExtras.reset(); } catch (Throwable ignored) { }
            if (card.getVisibility() != View.GONE) card.setVisibility(View.GONE);
            if (ov != null) ov.show(false);
            return;
        }
        float d = panel.getResources().getDisplayMetrics().density;
        if (sMode == QS && ov != null) {
            if (card.getVisibility() != View.GONE) card.setVisibility(View.GONE);
            ov.setContentTop(compactTop());
            Object eh = H.get(n, "mExpandedHeight");
            Object ef = H.get(n, "mExpandedFraction");
            float expanded = eh instanceof Float ? (Float) eh : panel.getHeight();
            float frac = ef instanceof Float ? (Float) ef : 1f;
            sFrac = Math.max(0f, Math.min(1f, frac));
            ov.show(true);
            try { placeMedia(panel, ov.mediaSlot()); } catch (Throwable t) { H.log("media qs", t); }
            // old shade caps the height and qs w/ media is taller, so compare with what fully open had
            boolean full = Boolean.TRUE.equals(H.call(n, "isFullyExpanded"));
            boolean tracking = Boolean.TRUE.equals(H.call(n, "isTracking"));
            if (full && !tracking && expanded > 0) sFullQ = expanded;
            float prog = full && !tracking ? 1f : sFullQ > 0 ? Math.min(1f, expanded / sFullQ) : sFrac;
            float natural = ov.naturalBottom();
            float bottom = natural * prog;
            float a = Math.min(1f, Math.max(0f, (frac - 0.15f) / 0.6f));
            ov.setReveal(bottom, a);
            sPanelBottom = ov.naturalBottom() + ov.slideOffset();
            headerFollow(panel, ov.slideOffset(), a);
            return;
        }
        if (ov != null) ov.show(false);
        if (sMode == QS) {
            if (card.getVisibility() != View.GONE) card.setVisibility(View.GONE);
            diag("QS without overlay: broken=" + sOverlayBroken + " crashes=" + QsOverlay.failCount());
            return;
        }
        Object ctl = H.get(q, "mNotificationStackScrollLayoutController");
        View nssl = ctl != null && H.get(ctl, "mView") instanceof View ? (View) H.get(ctl, "mView") : null;
        Object ef = H.get(n, "mExpandedFraction");
        float frac = ef instanceof Float ? (Float) ef : 1f;
        if (frac > 0.995f) frac = 1f;
        frac = Math.max(0f, Math.min(1f, frac));
        // legacy fraction never gets to 1, same thing here
        Object ehObj = H.get(n, "mExpandedHeight");
        float eh = ehObj instanceof Float ? (Float) ehObj : 0f;
        boolean full = Boolean.TRUE.equals(H.call(n, "isFullyExpanded"));
        boolean tracking = Boolean.TRUE.equals(H.call(n, "isTracking"));
        if (full && !tracking && eh > 0) sFullH = eh;
        if (sFullH > 0 && eh > 0) frac = Math.min(1f, eh / sFullH);
        else if (full) frac = 1f;
        sFrac = frac;
        float target = compactTop();
        try {
            float hb = HeaderExtras.apply((ViewGroup) panel, NOTIF, 0f, 1f);
            if (hb > 0) target = hb;
        } catch (Throwable t) { H.log("header extras", t); }
        // pin to stackY. pinning the first row = disco
        Object amb = nssl != null ? H.get(nssl, "mAmbientState") : null;
        Object sy = amb != null ? H.get(amb, "mStackY") : null;
        Object scr = amb != null ? H.get(amb, "mScrollY") : null;
        float stackY = sy instanceof Float ? (Float) sy : 0f;
        int scroll = scr instanceof Integer ? (Integer) scr : 0;
        boolean idle = full && !tracking;
        if (nssl != null && (idle || sContent <= 0)) {
            float sb = stackBottom(nssl);
            if (sb > 0) sContent = Math.max(0f, sb + scroll - stackY);
        }
        float content = sContent;
        float guess = Math.min(target + content + 16 * d, panel.getHeight() - 24 * d);
        float offset0 = -(1f - frac) * guess;
        float media = 0f;
        float rows = target + (media > 0 ? media + 8 * d : 0);
        float natural = Math.min(rows + content + 16 * d, panel.getHeight() - 24 * d);
        sAvail = Math.max(0f, panel.getHeight() - 24 * d - rows - 16 * d);
        // panel alpha paints everything black
        Object pa = H.get(panel, "mCurrentPanelAlpha");
        if (pa instanceof Integer && (Integer) pa != 255) { H.set(panel, "mCurrentPanelAlpha", 255); panel.invalidate(); }
        float offset = -(1f - frac) * natural;
        if (nssl != null && amb != null) {
            float ty = rows + offset - nssl.getTop() - stackY;
            if (Math.abs(nssl.getTranslationY() - ty) > 0.5f) nssl.setTranslationY(ty);
            sOwnNssl = true;
            // nssl draws crap above the first row
            int top = Math.round(stackY - 4 * d);
            int bot = Math.round(natural + offset - nssl.getTop() - ty);
            if (sClip.top != top || sClip.bottom != bot || sClip.right != nssl.getWidth() || nssl.getClipBounds() == null) {
                sClip.set(0, top, nssl.getWidth(), Math.max(top, bot));
                nssl.setClipBounds(sClip);
            }
        }
        card.setBottomEdge(natural);
        if (card.getTranslationY() != offset) card.setTranslationY(offset);
        sPanelBottom = natural + offset;
        if (card.getAlpha() != 1f) card.setAlpha(1f);
        headerFollow(panel, offset, Math.min(1f, frac * 1.6f));
        if (card.getVisibility() != View.VISIBLE) card.setVisibility(View.VISIBLE);
    }

    private static boolean sOwnNssl;
    private static float sFullH, sContent, sFullQ;
    static volatile float sAvail = -1;
    static volatile float sFrac;
    static float behindAlpha() {
        Object sc = sScrim.get();
        Object st = sc != null ? H.get(sc, "mState") : null;
        Object a = st != null ? H.get(st, "mBehindAlpha") : null;
        if (a instanceof Float && (Float) a > 0f) return (Float) a;
        a = sc != null ? H.call(sc, "getDefaultScrimAlpha") : null;
        return a instanceof Float && (Float) a > 0f ? (Float) a : 0.6f;
    }

    private static float sStockNotifA = -1f, sCompA;
    private static int sStockNotifTint, sCompTint;

    static float shadeAlpha() {
        if (!QsOverlay.solid() && sCompA > 0f) return sCompA;
        return behindAlpha();
    }

    private static void composite(float ab, int cb) {
        float an = sStockNotifA >= 0f ? sStockNotifA : 0f;
        int cn = sStockNotifA >= 0f ? sStockNotifTint : cb;
        float a = 1f - (1f - ab) * (1f - an);
        if (a <= 0.01f || a + 0.005f < sCompA) return;
        float wb = ab * (1f - an);
        int r = Math.round((android.graphics.Color.red(cn) * an + android.graphics.Color.red(cb) * wb) / a);
        int g = Math.round((android.graphics.Color.green(cn) * an + android.graphics.Color.green(cb) * wb) / a);
        int b = Math.round((android.graphics.Color.blue(cn) * an + android.graphics.Color.blue(cb) * wb) / a);
        sCompA = Math.min(1f, a);
        sCompTint = android.graphics.Color.rgb(Math.min(255, r), Math.min(255, g), Math.min(255, b));
    }

    static void resetComposite() { sCompA = 0f; sStockNotifA = -1f; }

    static Integer scrimMainColor() {
        Object sc = sScrim.get();
        Object sv = sc != null ? H.get(sc, "mScrimBehind") : null;
        Object colors = sv != null ? H.get(sv, "mColors") : null;
        Object c = colors != null ? H.call(colors, "getMainColor") : null;
        return c instanceof Integer ? (Integer) c : null;
    }
    private static final android.graphics.Rect sClip = new android.graphics.Rect();

    static void releaseNssl() {
        if (!sOwnNssl) return;
        sOwnNssl = false;
        try {
            Object q0 = sQsc.get();
            Object ctl = q0 != null ? H.get(q0, "mNotificationStackScrollLayoutController") : null;
            Object v0 = ctl != null ? H.get(ctl, "mView") : null;
            if (v0 instanceof View) { ((View) v0).setTranslationY(0f); ((View) v0).setClipBounds(null); }
        } catch (Throwable ignored) { }
    }

    private static boolean sInPreDraw;

    static float stackTop(View nssl) {
        if (!(nssl instanceof ViewGroup)) return Float.MAX_VALUE;
        ViewGroup g = (ViewGroup) nssl;
        float min = Float.MAX_VALUE;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE || c.getHeight() == 0) continue;
            if (c.getClass().getName().contains("Shelf")) continue;
            min = Math.min(min, c.getY());
        }
        return min;
    }

    static float stackBottom(View nssl) {
        if (!(nssl instanceof ViewGroup)) return 0;
        ViewGroup g = (ViewGroup) nssl;
        float max = 0;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE || c.getAlpha() < 0.01f) continue;
            String cn = c.getClass().getName();
            if (cn.contains("Shelf")) continue;
            // other helper views sit way below and blow up the background
            if (!cn.contains("ExpandableNotificationRow") && !cn.contains("FooterView")
                    && !cn.contains("SectionHeaderView") && !cn.contains("EmptyShadeView")) continue;
            if (c.getY() > g.getHeight()) continue;
            Object ah = H.call(c, "getActualHeight");
            float h = ah instanceof Integer && (Integer) ah > 0 ? (Integer) ah : c.getHeight();
            if (h <= 0) continue;
            max = Math.max(max, c.getY() + h);
        }
        return max;
    }

    private static WeakReference<View> sHeader = new WeakReference<>(null);

    static void headerFollow(ViewGroup panel, float offset, float alpha) {
        View h = sHeader.get();
        if (h == null) {
            int id = panel.getResources().getIdentifier("split_shade_status_bar", "id", Const.PKG_SYSTEMUI);
            h = id != 0 ? panel.findViewById(id) : null;
            if (h == null) return;
            sHeader = new WeakReference<>(h);
        }
        float ty = offset + HeaderExtras.shift(h.getContext());
        if (h.getTranslationY() != ty) h.setTranslationY(ty);
        if (h.getAlpha() != alpha) h.setAlpha(alpha);
        if (h.getVisibility() != View.VISIBLE) h.setVisibility(View.VISIBLE);
        Object prog = H.call(h, "getProgress");
        float want = 0f;
        if (!(prog instanceof Float) || (Float) prog != want) H.call(h, "setProgress", want);
        try { HeaderExtras.apply(panel, sMode, offset, alpha); } catch (Throwable t) { H.log("header extras", t); }
    }

    static void collapseShade() {
        final Object n = sNpvc.get();
        if (n == null) return;
        MAIN.post(() -> {
            try {
                for (java.lang.reflect.Method m : n.getClass().getDeclaredMethods()) {
                    Class<?>[] t = m.getParameterTypes();
                    if (m.getName().equals("collapse") && t.length == 2 && t[0] == boolean.class && t[1] == float.class) {
                        m.setAccessible(true);
                        m.invoke(n, false, 1.0f);
                        break;
                    }
                }
            } catch (Throwable t) { H.log("collapse", t); }
        });
    }

    static void slideTo(int target) {
        if (sMode == target || sMode == NONE) return;
        View panel = panelView();
        if (panel == null) return;
        sSwipeGuard = true;
        guardWatchdog();
        slideFinish(panel, true, target == QS ? -1 : 1);
    }

    static void headerReset() {
        View pv = panelView();
        if (sSlideAnim != null) sSlideAnim.cancel();
        if (pv != null) { pv.animate().cancel(); setSlide(pv, 0f, 1f); }
        View h = sHeader.get();
        if (h != null) {
            h.setAlpha(0f);
            h.setTranslationY(0);
            final View fh = h;
            fh.postDelayed(() -> { if (sMode == NONE) fh.setAlpha(1f); }, 400);
        }
        Card c = sCard.get();
        if (c != null) c.setTranslationY(0);
        sSwipeGuard = false;
        resetComposite();
        try { HeaderExtras.reset(); } catch (Throwable t) { H.log("header reset", t); }
    }

    static boolean enabled() {
        return Cfg.bool(Const.K_DUAL_SHADE, false);
    }

    static void init(ClassLoader cl, java.io.File deDir) {
        Class<?> qsc = H.cls("com.android.systemui.shade.QuickSettingsControllerImpl", cl);
        Class<?> npvc = H.cls("com.android.systemui.shade.NotificationPanelViewController", cl);
        if (qsc == null || npvc == null) { H.log("dual shade: legacy shade classes not found"); return; }
        sCl = cl;
        if (deDir != null) QsOverlay.initFailSafe(deDir);

        H.hookAll(npvc, "setExpandedHeightInternal", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                sNpvc = new WeakReference<>(p.thisObject);
                boolean collapsed = Boolean.TRUE.equals(H.call(p.thisObject, "isFullyCollapsed"));
                if (collapsed) {
                    if (sOpened && sMode != NONE) setMode(NONE);
                    sOpened = false;
                    apply();
                    return;
                }
                sOpened = true;
                if (sMode == NONE && enabled() && unlockedShade()) {
                    long age = android.os.SystemClock.uptimeMillis() - sDownAt;
                    setMode(age < 1500 && sDownQsSide ? QS : NOTIF);
                    return;
                }
                apply();
            }
        });

        H.hookAll(qsc, "isOpenQsEvent", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                sQsc = new WeakReference<>(p.thisObject);
                if (!enabled() || !(p.args[0] instanceof MotionEvent)) return;
                MotionEvent e = (MotionEvent) p.args[0];
                Object bar = H.get(p.thisObject, "mBarState");
                if (!(bar instanceof Integer) || (Integer) bar != 0) return;
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2) {
                    setMode(QS);
                    p.setResult(true);
                    return;
                }
                if (a != MotionEvent.ACTION_DOWN) { p.setResult(false); return; }
                View ref = qsView(p.thisObject);
                float w = ref != null && ref.getWidth() > 0 ? ref.getWidth()
                        : android.content.res.Resources.getSystem().getDisplayMetrics().widthPixels;
                boolean rtl = ref != null && ref.isLayoutRtl();
                boolean qsSide = rtl ? e.getX() < w / 2f : e.getX() > w / 2f;
                setMode(qsSide ? QS : NOTIF);
                p.setResult(qsSide);
            }
        });

        try { hookMedia(cl); } catch (Throwable t) { H.log("media hooks", t); }
        Class<?> sbv = H.cls("com.android.systemui.statusbar.phone.PhoneStatusBarView", cl);
        if (sbv != null) {
            XC_MethodHook down = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args.length > 0 && p.args[0] instanceof MotionEvent) recordDown((MotionEvent) p.args[0], (View) p.thisObject);
                }
            };
            H.hookAll(sbv, "onTouchEvent", down);
            H.hookAll(sbv, "onInterceptTouchEvent", down);
        }
        try { hookSwipe(cl); } catch (Throwable t) { H.log("swipe hooks", t); }
        try { QsOverlay.hookEditButton(cl); } catch (Throwable t) { H.log("edit button hook", t); }

        Class<?> hdr = H.cls("com.android.systemui.shade.ShadeHeaderController", cl);
        if (hdr != null) {
            H.hookAllConstructors(hdr, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) { HeaderExtras.sCtl = p.thisObject; }
            });
            H.hookAll(hdr, "updatePosition", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    HeaderExtras.sCtl = p.thisObject;
                    if (!active()) return;
                    H.set(p.thisObject, "qsExpandedFraction", 0f);
                    H.set(p.thisObject, "visible", true);
                }
            });
            H.hookAll(hdr, "updateVisibility$1", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (!active()) return;
                    Object mh = H.get(p.thisObject, "header");
                    if (mh instanceof View && ((View) mh).getVisibility() != View.VISIBLE) ((View) mh).setVisibility(View.VISIBLE);
                }
            });
        }

        H.hookAll(qsc, "isExpansionEnabled", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                sQsc = new WeakReference<>(p.thisObject);
                if (sMode == NOTIF && enabled()) p.setResult(false);
            }
        });

        H.hookAll(qsc, "updateMinHeight", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                sQsc = new WeakReference<>(p.thisObject);
                if (sMode != NOTIF || !enabled()) return;
                int top = compactTop();
                Object old = H.get(p.thisObject, "mMinExpansionHeight");
                H.set(p.thisObject, "mMinExpansionHeight", top);
                Object exp = H.get(p.thisObject, "mExpansionHeight");
                if (exp instanceof Float && old instanceof Integer && ((Float) exp) <= (Integer) old) {
                    H.set(p.thisObject, "mExpansionHeight", (float) top);
                }
            }
        });

        XC_MethodHook reapply = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                sQsc = new WeakReference<>(p.thisObject);
                apply();
            }
        };
        H.hookAll(qsc, "updateQsState", reapply);
        H.hookAll(qsc, "updateExpansion", reapply);

        H.hookAll(qsc, "setExpanded", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                sQsc = new WeakReference<>(p.thisObject);
                if (sMode != QS || !enabled() || Boolean.TRUE.equals(p.args[0]) || sCollapsing) return;
                if (sSwipeGuard) { p.setResult(null); return; }
                if (!Boolean.TRUE.equals(H.call(p.thisObject, "getExpanded"))) return;
                final Object n = sNpvc.get();
                if (n == null || Boolean.TRUE.equals(H.call(n, "isFullyCollapsed"))) return;
                sCollapsing = true;
                MAIN.post(() -> {
                    try {
                        for (java.lang.reflect.Method m : n.getClass().getDeclaredMethods()) {
                            Class<?>[] t = m.getParameterTypes();
                            if (m.getName().equals("collapse") && t.length == 2 && t[0] == boolean.class && t[1] == float.class) {
                                m.setAccessible(true);
                                m.invoke(n, false, 1.0f);
                                break;
                            }
                        }
                    } catch (Throwable t) {
                        H.log("dual shade collapse", t);
                    } finally {
                        sCollapsing = false;
                    }
                });
            }
        });

        H.hookAll(npvc, "fling", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (!sSwipeGuard || !enabled()) return;
                for (int i = 0; i < p.args.length; i++) {
                    if (p.args[i] instanceof Boolean && p.method.toString().contains("float,float,boolean")) {
                        p.args[i] = Boolean.TRUE;
                        break;
                    }
                }
            }
        });
        H.hookAll(qsc, "flingQs", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (sSwipeGuard && enabled() && sMode == QS && p.args.length > 1
                        && Integer.valueOf(1).equals(p.args[1])) p.setResult(null);
            }
        });
        H.hookAll(npvc, "collapse", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (sSwipeGuard && enabled() && !sCollapsing) p.setResult(null);
            }
        });

        H.hookAll(npvc, "expandToNotifications", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                sNpvc = new WeakReference<>(p.thisObject);
                if (enabled()) {
                    setMode(NOTIF);
                    H.call(p.thisObject, "setShowShelfOnly", false);
                }
            }
        });
        H.hookAll(npvc, "expandToQs", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                sNpvc = new WeakReference<>(p.thisObject);
                if (enabled()) setMode(QS);
            }
        });
        H.hookAll("com.android.systemui.statusbar.phone.ScrimController", cl, "updateScrims", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                sScrim = new WeakReference<>(p.thisObject);
                if (!active()) return;
                Object behind = H.get(p.thisObject, "mScrimBehind");
                Object notif = H.get(p.thisObject, "mNotificationsScrim");
                Object a = H.get(p.thisObject, "mBehindAlpha");
                if (behind != null) H.call(behind, "setViewAlpha", shadeAlpha() * sFrac);
                if (notif != null) H.call(notif, "setViewAlpha", 0f);
            }
        });
        // stock behind + notif scrims merged into one, looks like the combined shade then
        H.hookAll("com.android.systemui.statusbar.phone.ScrimController", cl, "updateScrimColor", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args.length < 3 || !(p.args[1] instanceof Float) || !(p.args[2] instanceof Integer)) return;
                if (!active()) return;
                Object sc = p.thisObject;
                Object v = p.args[0];
                float a = (Float) p.args[1];
                int tint = (Integer) p.args[2];
                if (v == H.get(sc, "mNotificationsScrim")) {
                    sStockNotifA = a; sStockNotifTint = tint;
                    p.args[1] = 0f;
                } else if (v == H.get(sc, "mScrimBehind")) {
                    if (QsOverlay.solid()) { p.args[1] = behindAlpha() * sFrac; return; }
                    composite(a, tint);
                    if (sCompA > 0f) { p.args[1] = sCompA * sFrac; p.args[2] = sCompTint; }
                }
            }
        });
        // otherwise swipe up scrolls the rows instead of closing
        Class<?> nsslCls = H.cls("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout", cl);
        if (nsslCls != null) {
            XC_MethodHook range = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (sMode != NOTIF || !active() || sAvail < 0 || sContent <= 0) return;
                    p.setResult(Math.max(0, Math.round(sContent - sAvail)));
                }
            };
            H.hookAll(nsslCls, "getScrollRange", range);
            H.hookAll(nsslCls, "getScrollRange$1", range);
        }
        Class<?> sv = H.cls("com.android.systemui.scrim.ScrimView", cl);
        if (sv != null) {
            H.hookAll(sv, "setViewAlpha", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    Object sc = sScrim.get();
                    if (sc == null || !active()) return;
                    if (p.thisObject == H.get(sc, "mNotificationsScrim")) p.args[0] = 0f;
                    else if (p.thisObject == H.get(sc, "mScrimBehind")) p.args[0] = shadeAlpha() * sFrac;
                }
            });
        }
        H.hookAll(qsc, "setExpansionHeight", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) { updateCard(); }
        });
        H.log("dual shade re-implementation ready");
    }

    private static View qsView(Object qsc) {
        Object qs = H.get(qsc, "mQs");
        Object v = qs != null ? H.call(qs, "getView") : null;
        if (v instanceof View) return (View) v;
        Object f = H.get(qsc, "mQsFrame");
        return f instanceof View ? (View) f : null;
    }

    private static int compactTop() {
        android.content.res.Resources r = android.content.res.Resources.getSystem();
        int id = r.getIdentifier("status_bar_height", "dimen", "android");
        int sb = id != 0 ? r.getDimensionPixelSize(id) : Math.round(24 * r.getDisplayMetrics().density);
        return sb + Math.round(16 * r.getDisplayMetrics().density);
    }

    private static int notifTop() {
        Object n = sNpvc.get();
        Object panel = n != null ? H.get(n, "mView") : null;
        if (panel instanceof View) {
            View v = (View) panel;
            int id = v.getResources().getIdentifier("split_shade_status_bar", "id", Const.PKG_SYSTEMUI);
            View header = id != 0 ? v.findViewById(id) : null;
            if (header != null && header.getHeight() > 0) {
                return header.getBottom() + Math.round(8 * v.getResources().getDisplayMetrics().density);
            }
        }
        return Math.round(96 * android.content.res.Resources.getSystem().getDisplayMetrics().density);
    }

    static void setMode(int m) {
        if (sMode == m) return;
        sMode = m;
        if (m != NOTIF) releaseNssl();
        if (m != QS) { restoreMedia(); try { QsOverlay.stopEditing(); } catch (Throwable ignored) { } }
        MAIN.post(DualShadeHooks::refreshMedia);
        if (m == NONE) headerReset();
        else H.log("dual shade mode " + (m == QS ? "QS" : "NOTIF") + " overlay=" + (sOverlay.get() != null)
                + " broken=" + sOverlayBroken + " crashes=" + QsOverlay.failCount());
        Object q = sQsc.get();
        if (q != null) {
            H.call(q, "updateMinHeight");
            H.call(q, "updateQsState");
        }
        Object n = sNpvc.get();
        if (n != null) H.call(n, "requestScrollerTopPaddingUpdate");
        apply();
        Object sc = sScrim.get();
        if (sc == null && n != null) {
            sc = H.get(n, "mScrimController");
            if (sc != null) sScrim = new WeakReference<>(sc);
        }
        if (sc != null) H.call(sc, "updateScrims");
    }

    static void apply() {
        try { updateCard(); } catch (Throwable t) { H.log("card", t); }
        boolean on = enabled();
        Object q = sQsc.get();
        View qsFrame = q != null && H.get(q, "mQsFrame") instanceof View ? (View) H.get(q, "mQsFrame") : null;
        Object nsslCtl = q != null ? H.get(q, "mNotificationStackScrollLayoutController") : null;
        View nssl = nsslCtl != null && H.get(nsslCtl, "mView") instanceof View ? (View) H.get(nsslCtl, "mView") : null;
        int m = on ? sMode : NONE;
        if (qsFrame != null) {
            int want = m == NOTIF || (m == QS && overlayActive()) ? View.INVISIBLE : View.VISIBLE;
            if (qsFrame.getVisibility() != want) qsFrame.setVisibility(want);
        }
        if (nssl != null) {
            int want = m == QS ? View.INVISIBLE : View.VISIBLE;
            if (nssl.getVisibility() != want) nssl.setVisibility(want);
        }
    }

    @SuppressWarnings("unused")
    private static ViewGroup parent(View v) { return (ViewGroup) v.getParent(); }
}
