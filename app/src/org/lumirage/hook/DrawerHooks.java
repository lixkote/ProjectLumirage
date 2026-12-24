package org.lumirage.hook;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import org.lumirage.Const;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;

final class DrawerHooks {
    private DrawerHooks() {}

    private static WeakReference<ViewGroup> sContainer = new WeakReference<>(null);
    // one per drawer! a shared one = rebuild every frame = lag
    private static final java.util.Map<ViewGroup, AppPager> sPagers = new java.util.WeakHashMap<>();
    private static final java.util.Set<View> sShifted =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static boolean sWasShown;

    static void init(ClassLoader cl) {
        Class<?> c = H.cls("com.android.launcher3.allapps.ActivityAllAppsContainerView", cl);
        if (c == null) { H.log("drawer: container class not found"); return; }
        H.hookAll(c, "onFinishInflate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try { attach((ViewGroup) p.thisObject); } catch (Throwable t) { H.log("drawer attach", t); }
            }
        });
        H.hookAll(H.cls("com.android.launcher3.allapps.FloatingHeaderView", cl), "applyVerticalMove", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                ViewGroup c0 = sContainer.get();
                if (c0 != null && sShift != 0) {
                    try { searchBar(c0); } catch (Throwable t) { H.log("drawer clip", t); }
                }
            }
        });
        H.hookAll(c, "getHeaderBottom", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.getResult() instanceof Integer && sShift != 0 && p.thisObject == sContainer.get()) {
                    p.setResult((Integer) p.getResult() - sShift);
                }
            }
        });
    }

    static void refresh() {
        ViewGroup c = sContainer.get();
        if (c != null) c.post(() -> { sync(c); c.invalidate(); });
    }

    private static void attach(final ViewGroup container) {
        sContainer = new WeakReference<>(container);
        container.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                try { sync(container); } catch (Throwable t) { H.log("drawer sync", t); }
                return true;
            }
        });
        View bar = H.get(container, "mSearchContainer") instanceof View ? (View) H.get(container, "mSearchContainer") : null;
        if (bar != null) {
            bar.setWindowInsetsAnimationCallback(new android.view.WindowInsetsAnimation.Callback(
                    android.view.WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                @Override public WindowInsets onProgress(WindowInsets in, List<android.view.WindowInsetsAnimation> a) {
                    sIme = in.getInsets(WindowInsets.Type.ime()).bottom;
                    try { placeBar(container); } catch (Throwable ignored) { }
                    return in;
                }
                @Override public void onEnd(android.view.WindowInsetsAnimation a) {
                    sIme = -1;
                    container.invalidate();
                }
            });
        }
    }

    private static int sShift;
    private static int sIme = -1;

    static void sync(ViewGroup container) {
        searchBar(container);
        pager(container);
    }

    private static final java.util.Map<View, int[]> sPad = new java.util.WeakHashMap<>();
    private static WeakReference<Band> sBand = new WeakReference<>(null);

    private static View field(Object o, String name) {
        Object v = H.get(o, name);
        return v instanceof View ? (View) v : null;
    }

    private static int relTop(View v, View container) {
        int t = 0;
        for (View x = v; x != null && x != container; x = x.getParent() instanceof View ? (View) x.getParent() : null) t += x.getTop();
        return t;
    }

    private static final java.util.Map<View, long[]> sPadRate = new java.util.WeakHashMap<>();

    // launcher resets the padding, we set it again and so on... give up for 10s
    private static boolean fighting(View v) {
        long now = android.os.SystemClock.uptimeMillis();
        long[] r = sPadRate.get(v);
        if (r == null) { r = new long[] {now, 0, 0}; sPadRate.put(v, r); }
        if (now < r[2]) return true;
        if (now - r[0] > 1000) { r[0] = now; r[1] = 0; }
        if (++r[1] > 20) {
            r[2] = now + 10_000;
            r[1] = 0;
            H.log("drawer: padding fight on " + v.getClass().getSimpleName() + ", pausing adjustments");
            return true;
        }
        return false;
    }

    private static void pad(View v, int dTop, int dBottom) {
        int t = v.getPaddingTop(), b = v.getPaddingBottom();
        int[] st = sPad.get(v);
        if (st == null || t != st[2] || b != st[3]) { st = new int[] {t, b, t, b}; sPad.put(v, st); }
        int nt = Math.max(0, st[0] + dTop), nb = Math.max(0, st[1] + dBottom);
        if ((nt != t || nb != b) && fighting(v)) return;
        if (nt != t || nb != b) {
            boolean atTop = !v.canScrollVertically(-1);
            v.setPadding(v.getPaddingLeft(), nt, v.getPaddingRight(), nb);
            if (atTop && nt != t) {
                v.post(() -> H.call(v, "scrollToPosition", 0));
            }
        }
        st[2] = nt; st[3] = nb;
    }

    static final class Band extends View {
        private final android.graphics.Paint mP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float edge = -1; int color;
        Band(android.content.Context c) { super(c); setWillNotDraw(false); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        void set(float e, int c) { if (e != edge || c != color) { edge = e; color = c; invalidate(); } }
        @Override protected void onDraw(android.graphics.Canvas c) {
            if (edge < 0) return;
            float r = 24 * getResources().getDisplayMetrics().density;
            mP.setColor(color);
            c.drawRoundRect(0, edge, getWidth(), getHeight() + r, r, r, mP);
        }
    }

    private static void searchBar(ViewGroup container) {
        View bar = field(container, "mSearchContainer");
        boolean on = Cfg.bool(Const.K_DRAWER_SEARCH_BOTTOM, false) && bar != null && bar.getParent() == container
                && bar.getHeight() > 0;
        float d = container.getResources().getDisplayMetrics().density;
        View header = field(container, "mHeader");
        View handleArea = field(container, "mBottomSheetHandleArea");
        View bg = field(container, "mBottomSheetBackground");
        Object ah = H.get(container, "mAH");
        List<View> lists = new ArrayList<>();
        if (ah instanceof List) {
            for (Object h : (List<?>) ah) {
                View rv = h != null ? field(h, "mRecyclerView") : null;
                if (rv != null && !lists.contains(rv)) lists.add(rv);
            }
        }
        View srv = field(container, "mSearchRecyclerView");
        if (srv != null && !lists.contains(srv)) lists.add(srv);

        int shift = 0;
        if (on) shift = header != null && header.getTop() > bar.getTop() ? header.getTop() - bar.getTop() : bar.getHeight();
        sShift = shift;
        sWasBottom = on;
        if (on) placeBar(container); else if (bar != null && bar.getTranslationY() != 0) bar.setTranslationY(0);
        float barTop = on ? bar.getTop() + bar.getTranslationY() : 0;

        if (header != null) {
            float ty = on ? -shift : 0;
            if (header.getTranslationY() != ty) header.setTranslationY(ty);
        }
        for (View rv : lists) {
            if (!on) {
                pad(rv, 0, 0);
                if (sShifted.remove(rv)) rv.setTranslationY(0);
                if (sClips.remove(rv) != null && header != null) H.call(header, "applyVerticalMove");
                continue;
            }
            if (rv == srv) {
                // launcher pads this one for the keyboard, only clip it
                clip(rv, container, barTop - BAND_ABOVE * d);
                continue;
            }
            int top = relTop(rv, container);
            int[] st = sPad.get(rv);
            int baseTop = st != null && rv.getPaddingTop() == st[2] ? st[0] : rv.getPaddingTop();
            int want = (handleArea != null && handleArea.getHeight() > 0 ? handleArea.getBottom() : bar.getTop())
                    + Math.round(12 * d);
            int up = Math.max(0, top + baseTop - want);
            int fromPad = Math.min(up, baseTop);
            int move = up - fromPad;
            float ty = -move;
            if (rv.getTranslationY() != ty) rv.setTranslationY(ty);
            sShifted.add(rv);
            int baseBottom = st != null && rv.getPaddingBottom() == st[3] ? st[1] : rv.getPaddingBottom();
            int bottom = top - move + rv.getHeight();
            int need = Math.round(bottom - (barTop - BAND_ABOVE * d));
            pad(rv, -fromPad, Math.max(0, need - baseBottom));
            clip(rv, container, barTop - BAND_ABOVE * d);
        }
        Band band = sBand.get();
        if (on) {
            if (band == null || band.getParent() != container) {
                band = new Band(container.getContext());
                container.addView(band, container.indexOfChild(bar), new ViewGroup.LayoutParams(-1, -1));
                sBand = new WeakReference<>(band);
            }
            Object col = H.get(container, "mHeaderProtectionColor");
            int color = col instanceof Integer ? (Integer) col : 0xFF202124;
            band.set(barTop - BAND_ABOVE * d - band.getTop(), color | 0xFF000000);
            if (band.getVisibility() != View.VISIBLE) band.setVisibility(View.VISIBLE);
        } else if (band != null && band.getVisibility() != View.GONE) {
            band.setVisibility(View.GONE);
        }
    }

    private static final java.util.Map<View, android.graphics.Rect> sClips = new java.util.WeakHashMap<>();

    // header clips at the old search bar place and cuts the first row
    private static void clip(View rv, ViewGroup container, float dockTop) {
        int top = Math.max(0, rv.getPaddingTop() - Math.round(4 * container.getResources().getDisplayMetrics().density));
        float rvTop = relTop(rv, container) + rv.getTranslationY();
        int bottom = Math.max(top, Math.round(dockTop - rvTop));
        android.graphics.Rect cur = rv.getClipBounds();
        if (cur != null && cur.top == top && cur.bottom == bottom && cur.right >= rv.getWidth()) return;
        android.graphics.Rect r = sClips.get(rv);
        if (r == null) { r = new android.graphics.Rect(); sClips.put(rv, r); }
        r.set(0, top, Integer.MAX_VALUE, bottom);
        rv.setClipBounds(r);
    }

    private static boolean sWasBottom;
    private static final int BAND_ABOVE = 12;

    private static void placeBar(ViewGroup container) {
        if (!sWasBottom) return;
        View bar = (View) H.get(container, "mSearchContainer");
        if (bar == null) return;
        WindowInsets wi = container.getRootWindowInsets();
        int nav = 0, ime = 0;
        if (wi != null) {
            nav = wi.getInsets(WindowInsets.Type.navigationBars()).bottom;
            ime = wi.getInsets(WindowInsets.Type.ime()).bottom;
        }
        if (sIme >= 0) ime = sIme;
        float d = container.getResources().getDisplayMetrics().density;
        int[] loc = new int[2];
        container.getLocationInWindow(loc);
        int screenBottom = container.getRootView().getHeight();
        float containerBottomInWindow = loc[1] - container.getTranslationY() + container.getHeight();
        float extra = Math.max(0, containerBottomInWindow - screenBottom);
        float target = container.getHeight() - extra - Math.max(nav, ime) - 12 * d;
        float ty = target - bar.getBottom();
        if (Math.abs(bar.getTranslationY() - ty) > 0.5f) bar.setTranslationY(ty);
    }

    private static void pager(ViewGroup container) {
        Object ah = H.get(container, "mAH");
        Object main = ah instanceof List && !((List<?>) ah).isEmpty() ? ((List<?>) ah).get(0) : null;
        View rv = main != null && H.get(main, "mRecyclerView") instanceof View ? (View) H.get(main, "mRecyclerView") : null;
        AppPager pager = sPagers.get(container);
        boolean on = Cfg.bool(Const.K_DRAWER_PAGED, false) && rv != null && rv.getParent() instanceof ViewGroup
                && !rv.getParent().getClass().getName().contains("PagedView");
        View scroller = H.get(container, "mFastScroller") instanceof View ? (View) H.get(container, "mFastScroller") : null;
        if (!on) {
            if (pager != null) {
                if (pager.getParent() instanceof ViewGroup) ((ViewGroup) pager.getParent()).removeView(pager);
                sPagers.remove(container);
                if (rv != null) rv.setAlpha(1f);
                if (scroller != null) scroller.setAlpha(1f);
            }
            return;
        }
        ViewGroup parent = (ViewGroup) rv.getParent();
        if (pager == null || pager.getParent() != parent) {
            if (pager != null && pager.getParent() instanceof ViewGroup) ((ViewGroup) pager.getParent()).removeView(pager);
            pager = new AppPager(container.getContext());
            parent.addView(pager, parent.indexOfChild(rv) + 1, copyLp(rv.getLayoutParams()));
            sPagers.put(container, pager);
        }
        if (pager.getPaddingTop() != rv.getPaddingTop() || pager.getPaddingLeft() != rv.getPaddingLeft()
                || pager.getPaddingRight() != rv.getPaddingRight() || pager.getPaddingBottom() != rv.getPaddingBottom()) {
            pager.setPadding(rv.getPaddingLeft(), rv.getPaddingTop(), rv.getPaddingRight(), rv.getPaddingBottom());
        }
        if (pager.getTranslationY() != rv.getTranslationY()) pager.setTranslationY(rv.getTranslationY());
        boolean searching = Boolean.TRUE.equals(H.call(container, "isSearching"));
        int vis = searching || rv.getVisibility() != View.VISIBLE ? View.INVISIBLE : View.VISIBLE;
        if (pager.getVisibility() != vis) pager.setVisibility(vis);
        if (rv.getAlpha() != 0f) rv.setAlpha(0f);
        if (scroller != null && scroller.getAlpha() != 0f) scroller.setAlpha(0f);

        Object list = H.get(main, "mAppsList");
        Object apps = list != null ? H.get(list, "mApps") : null;
        if (apps instanceof List) {
            List<?> l = (List<?>) apps;
            int sig = l.size();
            for (Object o : l) sig = sig * 31 + System.identityHashCode(o);
            long now = android.os.SystemClock.uptimeMillis();
            // max 2 rebuilds a sec
            if (sig != pager.appsSig && (l.size() != pager.appsCount || now - pager.builtAt > 500)) {
                pager.appsSig = sig;
                pager.appsCount = l.size();
                pager.builtAt = now;
                rebuild(container, pager, rv, new ArrayList<>(l));
            }
        }
        boolean shown = container.isShown() && container.getAlpha() > 0.01f;
        if (!shown && sWasShown) pager.resetPage();
        sWasShown = shown;
    }

    private static void rebuild(ViewGroup container, AppPager pager, View rv, List<Object> apps) {
        Object ctx = H.get(container, "mActivityContext");
        Object dp = ctx != null ? H.call(ctx, "getDeviceProfile") : null;
        int cols = 0, cellH = 0;
        int rows = 0;
        if (dp != null) {
            Object inv = H.get(dp, "inv");
            Object c = inv != null ? H.get(inv, "numColumns") : null;
            Object r = inv != null ? H.get(inv, "numRows") : null;
            if (c instanceof Integer) cols = (Integer) c;
            if (r instanceof Integer) rows = (Integer) r;
            if (cols <= 0 && H.get(dp, "numShownAllAppsColumns") instanceof Integer) cols = (Integer) H.get(dp, "numShownAllAppsColumns");
            Object prof = H.call(dp, "getAllAppsProfile");
            Object ch = prof != null ? H.call(prof, "getCellHeightPx") : null;
            if (ch instanceof Integer) cellH = (Integer) ch;
        }
        pager.setGrid(cols, rows, cellH);
        Object adapter = H.call(rv, "getAdapter");
        final View.OnClickListener click = adapter != null && H.get(adapter, "mOnIconClickListener") instanceof View.OnClickListener
                ? (View.OnClickListener) H.get(adapter, "mOnIconClickListener") : null;
        final View.OnLongClickListener longClick = adapter != null && H.get(adapter, "mOnIconLongClickListener") instanceof View.OnLongClickListener
                ? (View.OnLongClickListener) H.get(adapter, "mOnIconLongClickListener") : null;
        int layout = container.getResources().getIdentifier("all_apps_icon", "layout", container.getContext().getPackageName());
        if (layout == 0) { H.log("drawer: all_apps_icon layout missing"); return; }
        pager.setApps(apps, layout, (v, app) -> {
            H.call(v, "applyFromApplicationInfo", app);
            H.call(v, "setLongPressTimeoutFactor", 1f);
            if (click != null) v.setOnClickListener(click);
            if (longClick != null) v.setOnLongClickListener(longClick);
        });
        if (pager.getChildCount() > 0 && pager.getChildAt(0) instanceof android.widget.TextView) {
            pager.dotColor = ((android.widget.TextView) pager.getChildAt(0)).getCurrentTextColor();
        }
        H.log("drawer pages: " + apps.size() + " apps, grid " + cols + "x" + rows);
    }

    private static ViewGroup.LayoutParams copyLp(ViewGroup.LayoutParams lp) {
        if (lp instanceof RelativeLayout.LayoutParams) return new RelativeLayout.LayoutParams((RelativeLayout.LayoutParams) lp);
        if (lp instanceof FrameLayout.LayoutParams) return new FrameLayout.LayoutParams((FrameLayout.LayoutParams) lp);
        if (lp instanceof ViewGroup.MarginLayoutParams) return new ViewGroup.MarginLayoutParams((ViewGroup.MarginLayoutParams) lp);
        return new ViewGroup.LayoutParams(lp);
    }
}
