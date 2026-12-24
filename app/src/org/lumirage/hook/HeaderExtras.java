package org.lumirage.hook;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextClock;
import android.widget.TextView;

import org.lumirage.common.Sys;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

// big clock + date/status chips, google style
final class HeaderExtras {
    private HeaderExtras() {}

    static Object sCtl;
    private static WeakReference<TextClock> sBig = new WeakReference<>(null);
    private static final WeakHashMap<View, Object[]> sSaved = new WeakHashMap<>();
    private static boolean sStyled;

    private static View view(String field) {
        Object v = sCtl != null ? H.get(sCtl, field) : null;
        return v instanceof View ? (View) v : null;
    }

    private static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    private static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static Drawable pill(Context c) {
        GradientDrawable g = new GradientDrawable();
        int base = c.getColor(night(c) ? android.R.color.system_on_surface_dark : android.R.color.system_on_surface_light);
        g.setColor((base & 0x00FFFFFF) | 0x24000000);
        g.setCornerRadius(dp(c, 100));
        return g;
    }

    private static View.OnClickListener original(View v) {
        Object li = H.get(v, "mListenerInfo");
        Object l = li != null ? H.get(li, "mOnClickListener") : null;
        return l instanceof View.OnClickListener ? (View.OnClickListener) l : null;
    }

    private static void style(View v, boolean padH, Context c) {
        if (v == null || sSaved.containsKey(v)) return;
        sSaved.put(v, new Object[] {v.getBackground(), v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(),
                v.getPaddingBottom(), original(v), v.isClickable()});
        sSaved.get(v)[1] = -1;
        final View.OnClickListener orig = original(v);
        v.setOnClickListener(x -> {
            int m = DualShadeHooks.sMode;
            View clock = view("clock"), date = view("date"), icons = view("systemIconsHoverContainer");
            if (m == DualShadeHooks.NOTIF && x == icons) { DualShadeHooks.slideTo(DualShadeHooks.QS); return; }
            if (m == DualShadeHooks.QS && (x == clock || x == date)) { DualShadeHooks.slideTo(DualShadeHooks.NOTIF); return; }
            if (orig != null) orig.onClick(x);
        });
    }

    private static void hookClock(View v) {
        if (v == null || sSaved.containsKey(v)) return;
        sSaved.put(v, new Object[] {null, -1, 0, 0, 0, original(v), v.isClickable()});
        final View.OnClickListener orig = original(v);
        v.setOnClickListener(x -> {
            if (DualShadeHooks.sMode == DualShadeHooks.QS) { DualShadeHooks.slideTo(DualShadeHooks.NOTIF); return; }
            if (orig != null) orig.onClick(x);
        });
    }

    static boolean chipsOn() { return Cfg.bool(org.lumirage.Const.K_HDR_CHIPS, true); }
    static boolean bigClockOn() { return Cfg.bool(org.lumirage.Const.K_BIG_CLOCK, true); }

    static int insetL(Context c) { return chipsOn() ? dp(c, 14) : 0; }
    static int insetR(Context c) { return chipsOn() ? dp(c, 10) : 0; }

    private static final WeakHashMap<View, Integer> sPadR = new WeakHashMap<>();

    // translationX eats 2 signal bars, padding doesnt
    private static void padIcons(View icons, int extra) {
        if (icons == null) return;
        Integer base = sPadR.get(icons);
        if (base == null) { base = icons.getPaddingRight(); sPadR.put(icons, base); }
        int want = base + extra;
        if (icons.getPaddingRight() != want)
            icons.setPadding(icons.getPaddingLeft(), icons.getPaddingTop(), want, icons.getPaddingBottom());
    }

    private static void tx(View v, float x) { if (v != null && v.getTranslationX() != x) v.setTranslationX(x); }

    static float apply(ViewGroup panel, int mode, float offset, float alpha) {
        if (sCtl == null) return -1;
        Context c = panel.getContext();
        View clock = view("clock"), date = view("date"), icons = view("systemIconsHoverContainer");
        boolean chips = chipsOn();
        if (!sStyled) {
            style(date, false, c);
            style(icons, false, c);
            hookClock(clock);
            sStyled = true;
        }
        int inL = insetL(c), inR = insetR(c);
        TextClock big = sBig.get();
        boolean notifBig = mode == DualShadeHooks.NOTIF && bigClockOn();
        if (!notifBig) {
            tx(date, inL);
            tx(clock, inL);
            if (clock != null && clock.getAlpha() != alpha) clock.setAlpha(alpha);
            if (big != null && big.getVisibility() != View.GONE) big.setVisibility(View.GONE);
        } else if (clock != null) {
            if (clock.getAlpha() != 0f) clock.setAlpha(0f);
            tx(clock, inL);
            float t = (date != null && date.getLeft() > clock.getLeft() ? clock.getLeft() - date.getLeft() : 0) + inL;
            tx(date, t);
        }
        tx(icons, 0);
        padIcons(icons, inR);
        if (chips) chips(panel, mode, clock, date, icons, offset, alpha);
        else hideChips(clock, date, icons, c);
        if (!notifBig) return mode == DualShadeHooks.NOTIF ? 0 : -1;
        if (big == null || big.getParent() != panel) {
            if (big != null && big.getParent() instanceof ViewGroup) ((ViewGroup) big.getParent()).removeView(big);
            big = new TextClock(c);
            big.setFormat24Hour("HH:mm");
            big.setFormat12Hour("h:mm");
            big.setTextSize(TypedValue.COMPLEX_UNIT_SP, 60);
            big.setTypeface(Sys.font("variable-display-large", "sans-serif"));
            big.setIncludeFontPadding(false);
            big.setGravity(Gravity.START);
            big.setClickable(false);
            panel.addView(big, Math.min(1, panel.getChildCount()), new FrameLayout.LayoutParams(-2, -2));
            sBig = new WeakReference<>(big);
        }
        int fg = primary(c);
        if (big.getCurrentTextColor() != fg) big.setTextColor(fg);
        if (big.getVisibility() != View.VISIBLE) big.setVisibility(View.VISIBLE);
        View header = clock != null && clock.getParent() instanceof View ? (View) clock.getParent() : null;
        float left = (header != null ? header.getLeft() : 0) + (clock != null ? clock.getLeft() : dp(c, 16)) + inL - dp(c, 4);
        float top = statusBarHeight() + shift(c) + dp(c, 18);
        if (big.getTranslationX() != left) big.setTranslationX(left);
        float ty = top + offset;
        if (big.getTranslationY() != ty) big.setTranslationY(ty);
        if (big.getAlpha() != alpha) big.setAlpha(alpha);
        int h = big.getHeight() > 0 ? big.getHeight() : dp(c, 64);
        return top + h + dp(c, 12);
    }

    private static void hideChips(View clock, View date, View icons, Context c) {
        View cl = sLeft.get(), cr = sRight.get();
        if (cl != null && cl.getVisibility() != View.GONE) cl.setVisibility(View.GONE);
        if (cr != null && cr.getVisibility() != View.GONE) cr.setVisibility(View.GONE);
        int fg = plainFg(c);
        tint(clock, fg);
        tint(date, fg);
        iconColors(icons, 0);
    }

    static int plainFg(Context c) {
        return night(c) ? c.getColor(android.R.color.system_on_surface_dark) : 0xFF000000;
    }

    private static WeakReference<View> sLeft = new WeakReference<>(null), sRight = new WeakReference<>(null);

    private static View chip(ViewGroup panel, WeakReference<View> ref, boolean left) {
        View v = ref.get();
        if (v == null || v.getParent() != panel) {
            if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            v = new View(panel.getContext());
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(panel.getContext(), 100));
            v.setBackground(g);
            v.setClickable(false);
            v.setFocusable(false);
            v.setContentDescription(left ? "Notifications" : "Quick Settings");
            panel.addView(v, Math.min(1, panel.getChildCount()), new FrameLayout.LayoutParams(1, 1));
            if (left) sLeft = new WeakReference<>(v); else sRight = new WeakReference<>(v);
        }
        return v;
    }

    private static void place(View chip, float l, float t, float r, float b, boolean lit, float alpha) {
        int w = Math.max(1, Math.round(r - l)), h = Math.max(1, Math.round(b - t));
        ViewGroup.LayoutParams lp = chip.getLayoutParams();
        if (lp.width != w || lp.height != h) { lp.width = w; lp.height = h; chip.setLayoutParams(lp); }
        if (chip.getTranslationX() != l) chip.setTranslationX(l);
        if (chip.getTranslationY() != t) chip.setTranslationY(t);
        if (chip.getAlpha() != alpha) chip.setAlpha(alpha);
        if (chip.getVisibility() != View.VISIBLE) chip.setVisibility(View.VISIBLE);
        Context c = chip.getContext();
        // same as an enabled qs tile
        int col = lit ? primary(c) : (onSurface(c) & 0x00FFFFFF) | 0x1F000000;
        Object tag = chip.getTag();
        if (!(tag instanceof Integer) || (Integer) tag != col) {
            ((GradientDrawable) chip.getBackground()).setColor(col);
            chip.setTag(col);
        }
    }

    static int shift(Context c) { return dp(c, 6); }

    private static int sysColor(Context c, String name, int fallback) {
        int id = c.getResources().getIdentifier(name, "color", "android");
        try { return id != 0 ? c.getColor(id) : c.getColor(fallback); } catch (Throwable t) { return c.getColor(fallback); }
    }

    static int primary(Context c) {
        boolean n = night(c);
        return sysColor(c, n ? "system_primary_dark" : "system_primary_light",
                n ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
    }

    static int onPrimary(Context c) {
        boolean n = night(c);
        return sysColor(c, n ? "system_on_primary_dark" : "system_on_primary_light",
                n ? android.R.color.system_accent1_800 : android.R.color.system_accent1_0);
    }

    static int onSurface(Context c) {
        return c.getColor(night(c) ? android.R.color.system_on_surface_dark : android.R.color.system_on_surface_light);
    }

    private static final java.util.WeakHashMap<View, Integer> sTinted = new java.util.WeakHashMap<>();

    private static void tint(View v, int color) {
        if (v == null) return;
        Integer cur = sTinted.get(v);
        if (color == 0) {
            if (cur == null) return;
            sTinted.remove(v);
            v.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }
        if (cur != null && cur == color) return;
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColorFilter(new android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN));
        v.setLayerType(View.LAYER_TYPE_HARDWARE, p);
        sTinted.put(v, color);
    }

    private static void tintDeep(View v, int color) {
        if (v == null) return;
        if (v instanceof ViewGroup && !(v instanceof android.widget.TextView)) {
            if (sTinted.containsKey(v)) tint(v, 0);
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tintDeep(g.getChildAt(i), color);
        } else {
            tint(v, color);
        }
    }

    private static void unclip(View v) {
        if (v == null) return;
        if (v.getClipToOutline()) v.setClipToOutline(false);
        if (v.getClipBounds() != null) v.setClipBounds(null);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            if (g.getClipChildren()) g.setClipChildren(false);
            if (g.getClipToPadding()) g.setClipToPadding(false);
            for (int i = 0; i < g.getChildCount(); i++) unclip(g.getChildAt(i));
        }
    }

    private static int sIconFg;

    // wifi/signal go through TintedIconManager, battery is compose so it gets a filter
    private static void iconColors(View icons, int fg) {
        if (icons == null) return;
        unclip(icons);
        Object im = sCtl != null ? H.get(sCtl, "iconManager") : null;
        if (im != null && sIconFg != fg) {
            Context c = icons.getContext();
            int f, b;
            if (fg == 0) {
                f = sysuiColor(c, "shade_header_text_color", 0xFFFFFFFF);
                b = sysuiColor(c, "shade_header_text_color_bg", 0x4DFFFFFF);
            } else {
                f = fg;
                b = (fg & 0x00FFFFFF) | 0x4D000000;
            }
            H.call(im, "setTint", f, b);
            sIconFg = fg;
        }
        int id = icons.getResources().getIdentifier("battery_meter_composable_view", "id", icons.getContext().getPackageName());
        View bat = id != 0 ? icons.findViewById(id) : null;
        if (bat != null) tint(bat, fg);
    }

    private static int sysuiColor(Context c, String name, int def) {
        int id = c.getResources().getIdentifier(name, "color", c.getPackageName());
        try { return id != 0 ? c.getColor(id) : def; } catch (Throwable t) { return def; }
    }

    private static final float[] sP = new float[2];
    private static final int[] sA = new int[2];

    // dont use window locations here, theyre a frame late
    private static boolean pos(View v, View panel) {
        float x = 0, y = 0;
        View cur = v;
        while (cur != null && cur != panel) {
            x += cur.getLeft() + cur.getTranslationX() - (cur == v ? 0 : cur.getScrollX());
            y += cur.getTop() + cur.getTranslationY() - (cur == v ? 0 : cur.getScrollY());
            android.view.ViewParent pp = cur.getParent();
            cur = pp instanceof View ? (View) pp : null;
        }
        if (cur != panel) return false;
        sP[0] = x; sP[1] = y;
        return true;
    }

    private static float[] textSpan(View v) {
        float l = sP[0], r = sP[0] + v.getWidth();
        if (v instanceof android.widget.TextView) {
            android.widget.TextView t = (android.widget.TextView) v;
            CharSequence s = t.getText();
            if (s != null && s.length() > 0) {
                float tw = t.getPaint().measureText(s, 0, s.length());
                int g = t.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK;
                float inner = v.getWidth() - t.getTotalPaddingLeft() - t.getTotalPaddingRight();
                float start = sP[0] + t.getTotalPaddingLeft();
                if (g == Gravity.RIGHT || g == Gravity.END) start += Math.max(0, inner - tw);
                else if (g == Gravity.CENTER_HORIZONTAL) start += Math.max(0, (inner - tw) / 2f);
                l = start; r = start + Math.min(tw, inner > 0 ? inner : tw);
            }
        }
        return new float[] {l, r};
    }

    private static void chips(ViewGroup panel, int mode, View clock, View date, View icons, float offset, float alpha) {
        if (clock == null || date == null) return;
        Context c = panel.getContext();
        float padH = dp(c, 10), hh = dp(c, 13), edge = dp(c, 16);
        boolean notif = mode == DualShadeHooks.NOTIF;
        int fg = onPrimary(c);
        if (!pos(date, panel)) return;
        float cy = sP[1] + date.getHeight() / 2f;
        float[] ds = textSpan(date);
        float l = ds[0], r = ds[1];
        if (!notif && pos(clock, panel)) l = Math.min(l, textSpan(clock)[0]);
        l = Math.max(edge, l - padH);
        r = Math.min(panel.getWidth() - edge, r + padH);
        place(chip(panel, sLeft, true), l, cy - hh, r, cy + hh, notif, alpha);
        int plain = plainFg(c);
        tint(date, notif ? fg : plain);
        tint(clock, plain);
        View right = sRight.get();
        if (icons != null && icons.getWidth() > 0 && pos(icons, panel)) {
            float contentR = sP[0] + icons.getWidth() - icons.getPaddingRight() + (sPadR.containsKey(icons) ? sPadR.get(icons) : 0);
            float il = Math.max(edge, sP[0] - dp(c, 8)), ir = Math.min(panel.getWidth() - edge, contentR + dp(c, 8));
            float icy = sP[1] + icons.getHeight() / 2f;
            place(chip(panel, sRight, false), il, icy - hh, ir, icy + hh, !notif, alpha);
            iconColors(icons, notif ? 0 : fg);
        } else if (right != null && right.getVisibility() != View.GONE) {
            right.setVisibility(View.GONE);
        }
    }

    private static int sTap;
    private static float sTapX, sTapY;

    private static int hit(float rx, float ry) {
        View[] vs = {sLeft.get(), sRight.get()};
        for (int i = 0; i < 2; i++) {
            View v = vs[i];
            if (v == null || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.5f) continue;
            v.getLocationOnScreen(sA);
            if (rx >= sA[0] && rx <= sA[0] + v.getWidth() && ry >= sA[1] - v.getHeight() / 3 && ry <= sA[1] + v.getHeight() * 4 / 3) return i + 1;
        }
        return 0;
    }

    static boolean onTouch(android.view.MotionEvent e, float slop) {
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                sTap = hit(e.getRawX(), e.getRawY());
                sTapX = e.getRawX(); sTapY = e.getRawY();
                return false;
            case android.view.MotionEvent.ACTION_MOVE:
                if (sTap != 0 && (Math.abs(e.getRawX() - sTapX) > slop || Math.abs(e.getRawY() - sTapY) > slop)) sTap = 0;
                return false;
            case android.view.MotionEvent.ACTION_UP: {
                int t = sTap;
                sTap = 0;
                if (t == 0 || hit(e.getRawX(), e.getRawY()) != t) return false;
                e.setAction(android.view.MotionEvent.ACTION_CANCEL);
                View v = t == 1 ? sLeft.get() : sRight.get();
                if (v != null) v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                DualShadeHooks.slideTo(t == 1 ? DualShadeHooks.NOTIF : DualShadeHooks.QS);
                return true;
            }
            case android.view.MotionEvent.ACTION_CANCEL:
                sTap = 0;
                return false;
        }
        return false;
    }

    static int statusBarHeight() {
        android.content.res.Resources r = android.content.res.Resources.getSystem();
        int id = r.getIdentifier("status_bar_height", "dimen", "android");
        return id != 0 ? r.getDimensionPixelSize(id) : Math.round(24 * r.getDisplayMetrics().density);
    }

    static void reset() {
        TextClock big = sBig.get();
        if (big != null && big.getVisibility() != View.GONE) big.setVisibility(View.GONE);
        View cl = sLeft.get(), cr = sRight.get();
        if (cl != null && cl.getVisibility() != View.GONE) cl.setVisibility(View.GONE);
        if (cr != null && cr.getVisibility() != View.GONE) cr.setVisibility(View.GONE);
        for (View v : new java.util.ArrayList<>(sTinted.keySet())) tint(v, 0);
        View ic = view("systemIconsHoverContainer");
        if (ic != null && sIconFg != 0) iconColors(ic, 0);
        if (!sStyled) return;
        sStyled = false;
        View date = view("date"), clock = view("clock"), icons = view("systemIconsHoverContainer");
        if (date != null) date.setTranslationX(0f);
        if (clock != null) clock.setTranslationX(0f);
        if (icons != null) icons.setTranslationX(0f);
        if (icons != null) padIcons(icons, 0);
        if (clock != null) clock.setAlpha(1f);
        for (java.util.Map.Entry<View, Object[]> e : sSaved.entrySet()) {
            View v = e.getKey();
            Object[] s = e.getValue();
            if ((Integer) s[1] >= 0) {
                v.setBackground((Drawable) s[0]);
                v.setPadding((Integer) s[1], (Integer) s[2], (Integer) s[3], (Integer) s[4]);
            }
            v.setOnClickListener((View.OnClickListener) s[5]);
            v.setClickable((Boolean) s[6]);
        }
        sSaved.clear();
    }
}
