package org.lumirage.hook;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import org.lumirage.Const;
import org.lumirage.R;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;

// extra navbar buttons + clear all in recents
final class LauncherExtras {
    private LauncherExtras() {}

    private static WeakReference<TextView> sShot = new WeakReference<>(null);
    private static CharSequence sShotText;
    private static Drawable sShotIcon;

    static void init(ClassLoader cl) {
        hookNavbar(cl);
        hookRecents(cl);
    }

    static void onConfigChanged() {
        android.widget.LinearLayout nav = sNav.get();
        if (nav != null) nav.post(() -> applyNavLayout(true));
        TextView t = sShot.get();
        if (t != null) t.post(() -> applyRecents(t));
    }

    private static Context module(Context c) {
        try { return c.createPackageContext(Const.PKG, Context.CONTEXT_IGNORE_SECURITY); }
        catch (Throwable t) { return null; }
    }

    private static final java.util.Map<String, WeakReference<ImageView>> sExtra = new java.util.HashMap<>();
    private static final java.util.WeakHashMap<View, int[]> sStock = new java.util.WeakHashMap<>();
    private static int[] sStockNav;
    private static WeakReference<android.widget.LinearLayout> sNav = new WeakReference<>(null);
    private static WeakReference<View> sSpace = new WeakReference<>(null);
    private static String sApplied = "";

    private static void hookNavbar(ClassLoader cl) {
        Class<?> ctl = H.cls("com.android.launcher3.taskbar.NavbarButtonsViewController", cl);
        if (ctl == null) { H.log("NavbarButtonsViewController not found"); return; }
        H.hookAll(ctl, "setupController", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try { createExtras(p.thisObject); } catch (Throwable t) { H.log("nav extra buttons", t); }
            }
        });
        // always white
        H.hookAll(ctl, "applyButtonColors", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                Object white = H.get(p.thisObject, "mLightIconColorOnWorkspace");
                p.args[0] = white instanceof Integer ? (Integer) white : 0xFFFFFFFF;
            }
        });
        XC_MethodHook relayout = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try { captureLayout(p.thisObject); } catch (Throwable t) { H.log("nav layout", t); }
            }
        };
        for (String n : new String[]{"PhonePortraitNavLayoutter", "PhoneLandscapeNavLayoutter", "PhoneSeascapeNavLayoutter"}) {
            Class<?> l = H.cls("com.android.launcher3.taskbar.navbutton." + n, cl);
            if (l != null) H.hookAll(l, "layoutButtons", relayout);
        }
    }

    private static ImageView extra(String key) {
        WeakReference<ImageView> r = sExtra.get(key);
        return r != null ? r.get() : null;
    }

    private static void createExtras(Object controller) throws Exception {
        Object navObj = H.get(controller, "mNavButtonContainer");
        Object ctx = H.get(controller, "mContext");
        if (!(navObj instanceof ViewGroup) || !(ctx instanceof Context)) return;
        Context c = (Context) ctx;
        int layout = c.getResources().getIdentifier("taskbar_nav_button", "layout", c.getPackageName());
        Method add = null;
        for (Method m : controller.getClass().getDeclaredMethods()) {
            Class<?>[] t = m.getParameterTypes();
            if (m.getName().equals("addButton") && t.length == 3 && t[0] == ViewGroup.class
                    && t[1] == int.class && t[2] == int.class) { add = m; break; }
        }
        if (add == null) { H.log("addButton(ViewGroup,int,int) not found"); return; }
        add.setAccessible(true);
        Context mod = module(c);
        // addButton puts it in mAllButtons so colors work
        ImageView crop = (ImageView) add.invoke(controller, navObj, View.generateViewId(), layout);
        if (mod != null) crop.setImageDrawable(mod.getDrawable(R.drawable.ic_nav_crop));
        crop.setContentDescription(org.lumirage.common.L.t("Wycinek ekranu", "Screen crop"));
        crop.setOnClickListener(v -> partialScreenshot(v.getContext()));
        ImageView notif = (ImageView) add.invoke(controller, navObj, View.generateViewId(), layout);
        if (mod != null) notif.setImageDrawable(mod.getDrawable(R.drawable.ic_nav_notifs));
        notif.setContentDescription(org.lumirage.common.L.t("Powiadomienia", "Notifications"));
        notif.setOnClickListener(v -> toggleNotifications(v.getContext()));
        for (ImageView b : new ImageView[]{crop, notif}) {
            b.setOnTouchListener((v, e) -> {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY,
                            android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                }
                return false;
            });
            b.setVisibility(View.GONE);
        }
        sExtra.put("crop", new WeakReference<>(crop));
        sExtra.put("notifs", new WeakReference<>(notif));
        ((ViewGroup) navObj).getViewTreeObserver().addOnPreDrawListener(() -> {
            applyNavLayout(false);
            return true;
        });
    }

    private static void captureLayout(Object layoutter) {
        Object navObj = H.get(layoutter, "navButtonContainer");
        if (!(navObj instanceof android.widget.LinearLayout)) return;
        android.widget.LinearLayout nav = (android.widget.LinearLayout) navObj;
        sNav = new WeakReference<>(nav);
        Object sp = H.get(layoutter, "space");
        if (sp instanceof View) sSpace = new WeakReference<>((View) sp);
        for (String k : new String[]{"crop", "notifs"}) {
            ImageView b = extra(k);
            if (b != null && b.getParent() != nav) {
                if (b.getParent() instanceof ViewGroup) ((ViewGroup) b.getParent()).removeView(b);
                b.setVisibility(View.GONE);
                nav.addView(b, new android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }
        sStock.clear();
        for (int i = 0; i < nav.getChildCount(); i++) {
            View c = nav.getChildAt(i);
            if (isExtra(c)) continue;
            ViewGroup.LayoutParams lp = c.getLayoutParams();
            if (lp instanceof android.widget.LinearLayout.LayoutParams) {
                android.widget.LinearLayout.LayoutParams l = (android.widget.LinearLayout.LayoutParams) lp;
                sStock.put(c, new int[]{l.width, l.height, l.getMarginStart(), l.getMarginEnd(), l.topMargin, l.bottomMargin, i});
            }
        }
        ViewGroup.LayoutParams nlp = nav.getLayoutParams();
        if (nlp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) nlp;
            sStockNav = new int[]{m.width, m.height, m.getMarginStart(), m.getMarginEnd(), m.topMargin, m.bottomMargin};
        }
        sApplied = "";
        applyNavLayout(true);
    }

    private static boolean isExtra(View v) {
        return v == extra("crop") || v == extra("notifs");
    }

    static String navLayout() {
        String l = Cfg.str(Const.K_NAV_LAYOUT, "");
        if (l.isEmpty() && Cfg.bool(Const.K_NAV_CROP, false)) l = "default+crop";
        return l;
    }

    private static View byKey(android.widget.LinearLayout nav, String key) {
        switch (key) {
            case "crop": return extra("crop");
            case "notifs": return extra("notifs");
            default:
                String id = key.equals("recents") ? "recent_apps" : key;
                int rid = nav.getResources().getIdentifier(id, "id", nav.getContext().getPackageName());
                return rid != 0 ? nav.findViewById(rid) : null;
        }
    }

    private static void applyNavLayout(boolean force) {
        android.widget.LinearLayout nav = sNav.get();
        if (nav == null) return;
        String layout = navLayout();
        View rec = byKey(nav, "recents");
        boolean normal = rec == null || (rec.getVisibility() == View.VISIBLE && rec.getAlpha() > 0.01f);
        boolean compact = Cfg.bool(Const.K_NAV_COMPACT, false);
        String state = layout + "|" + normal + "|" + compact;
        if (!force && state.equals(sApplied)) return;
        sApplied = state;
        boolean custom = !layout.isEmpty() && normal;
        View space = sSpace.get();
        if (space != null) space.setClickable(!custom);
        if (!custom) {
            for (String k : new String[]{"crop", "notifs"}) { ImageView b = extra(k); if (b != null) b.setVisibility(View.GONE); }
            restoreStock(nav);
            return;
        }
        java.util.List<String> keys = new java.util.ArrayList<>();
        if (layout.startsWith("default")) {
            for (int i = 0; i < nav.getChildCount(); i++) {
                View c = nav.getChildAt(i);
                if (isExtra(c)) continue;
                for (String k : new String[]{"back", "home", "recents"}) if (byKey(nav, k) == c) keys.add(k);
            }
            if (layout.contains("+crop")) keys.add("crop");
        } else {
            for (String k : layout.split(",")) if (!k.trim().isEmpty()) keys.add(k.trim());
        }
        java.util.List<View> order = new java.util.ArrayList<>();
        for (String k : keys) { View v = byKey(nav, k); if (v != null && !order.contains(v)) order.add(v); }
        for (String k : new String[]{"back", "home", "recents"}) {
            View v = byKey(nav, k);
            if (v != null && !order.contains(v)) order.add(v);
        }
        for (String k : new String[]{"crop", "notifs"}) {
            ImageView b = extra(k);
            if (b != null) b.setVisibility(order.contains(b) ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < order.size(); i++) {
            View v = order.get(i);
            if (nav.indexOfChild(v) != i) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                nav.removeView(v);
                nav.addView(v, Math.min(i, nav.getChildCount()), lp);
            }
        }
        boolean vertical = nav.getOrientation() == android.widget.LinearLayout.VERTICAL;
        ViewGroup.LayoutParams nlp = nav.getLayoutParams();
        if (sStockNav != null && nlp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) nlp;
            float shrink = compact ? 1f : 0.35f;
            if (vertical) {
                m.topMargin = Math.round(sStockNav[4] * shrink);
                m.bottomMargin = Math.round(sStockNav[5] * shrink);
                if (sStockNav[1] > 0) m.height = sStockNav[1] + (sStockNav[4] + sStockNav[5]) - m.topMargin - m.bottomMargin;
            } else {
                m.setMarginStart(Math.round(sStockNav[2] * shrink));
                m.setMarginEnd(Math.round(sStockNav[3] * shrink));
                if (sStockNav[0] > 0) m.width = sStockNav[0] + (sStockNav[2] + sStockNav[3]) - m.getMarginStart() - m.getMarginEnd();
            }
            nav.setLayoutParams(m);
        }
        for (int i = 0; i < nav.getChildCount(); i++) {
            View c = nav.getChildAt(i);
            if (!(c.getLayoutParams() instanceof android.widget.LinearLayout.LayoutParams)) continue;
            android.widget.LinearLayout.LayoutParams l = (android.widget.LinearLayout.LayoutParams) c.getLayoutParams();
            if (vertical) { l.height = 0; l.width = ViewGroup.LayoutParams.MATCH_PARENT; l.topMargin = l.bottomMargin = 0; }
            else { l.width = 0; l.height = ViewGroup.LayoutParams.MATCH_PARENT; l.setMarginStart(0); l.setMarginEnd(0); }
            l.weight = 1f;
            c.setLayoutParams(l);
        }
        nav.requestLayout();
    }

    private static void restoreStock(android.widget.LinearLayout nav) {
        java.util.List<View> stock = new java.util.ArrayList<>(sStock.keySet());
        stock.sort((x, y) -> sStock.get(x)[6] - sStock.get(y)[6]);
        for (int i = 0; i < stock.size(); i++) {
            View v = stock.get(i);
            int[] st = sStock.get(v);
            if (nav.indexOfChild(v) != i && v.getParent() == nav) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                nav.removeView(v);
                nav.addView(v, Math.min(i, nav.getChildCount()), lp);
            }
            if (v.getLayoutParams() instanceof android.widget.LinearLayout.LayoutParams) {
                android.widget.LinearLayout.LayoutParams l = (android.widget.LinearLayout.LayoutParams) v.getLayoutParams();
                l.width = st[0]; l.height = st[1]; l.setMarginStart(st[2]); l.setMarginEnd(st[3]);
                l.topMargin = st[4]; l.bottomMargin = st[5]; l.weight = 0f;
                v.setLayoutParams(l);
            }
        }
        ViewGroup.LayoutParams nlp = nav.getLayoutParams();
        if (sStockNav != null && nlp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) nlp;
            m.width = sStockNav[0]; m.height = sStockNav[1]; m.setMarginStart(sStockNav[2]); m.setMarginEnd(sStockNav[3]);
            m.topMargin = sStockNav[4]; m.bottomMargin = sStockNav[5];
            nav.setLayoutParams(m);
        }
    }

    static void toggleNotifications(Context c) {
        try {
            Class<?> proxy = c.getClassLoader().loadClass("com.android.quickstep.SystemUiProxy");
            Object sys = H.call(proxy.getField("INSTANCE").get(null), "get", c);
            if (sys != null) H.call(sys, "toggleNotificationPanel");
        } catch (Throwable t) {
            H.log("toggle notifications", t);
        }
    }

    static void partialScreenshot(Context c) {
        try {
            int type = android.view.WindowManager.class.getField("TAKE_SCREENSHOT_SELECTED_REGION").getInt(null);
            int source = 5;
            try {
                source = Class.forName("android.view.WindowManager$ScreenshotSource")
                        .getField("SCREENSHOT_OTHER").getInt(null);
            } catch (Throwable ignored) {
            }
            Class<?> builder = Class.forName("com.android.internal.util.ScreenshotRequest$Builder");
            Object req = H.call(builder.getConstructor(int.class, int.class).newInstance(type, source), "build");
            Class<?> proxy = c.getClassLoader().loadClass("com.android.quickstep.SystemUiProxy");
            Object holder = proxy.getField("INSTANCE").get(null);
            Object sys = H.call(holder, "get", c);
            for (Method m : sys.getClass().getMethods()) {
                if (m.getName().equals("takeScreenshot") && m.getParameterTypes().length == 1) {
                    m.invoke(sys, req);
                    return;
                }
            }
            throw new IllegalStateException("takeScreenshot missing");
        } catch (Throwable t) {
            H.log("partial screenshot via SystemUiProxy failed, relaying", t);
            try { c.getContentResolver().call(Const.CONFIG_URI, "partialScreenshot", null, null); }
            catch (Throwable t2) { H.log("partial screenshot relay", t2); }
        }
    }

    private static void hookRecents(ClassLoader cl) {
        Class<?> v = H.cls("com.android.quickstep.views.OverviewActionsView", cl);
        if (v == null) { H.log("OverviewActionsView not found"); return; }
        H.hookAll(v, "onFinishInflate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                View root = (View) p.thisObject;
                int id = root.getResources().getIdentifier("action_screenshot", "id", root.getContext().getPackageName());
                View b = id != 0 ? root.findViewById(id) : null;
                if (b instanceof TextView) {
                    sShot = new WeakReference<>((TextView) b);
                    applyRecents((TextView) b);
                }
            }
        });
        H.hookAll(v, "onClick", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (!Cfg.bool(Const.K_RECENTS_CLEAR, false) || !(p.args[0] instanceof View)) return;
                View clicked = (View) p.args[0];
                if (clicked != sShot.get()) return;
                p.setResult(null);
                View clear = findByClass(clicked.getRootView(), "ClearAllButton");
                if (clear != null) clear.performClick();
                else H.log("ClearAllButton not found");
            }
        });
    }

    private static void applyRecents(TextView b) {
        if (sShotText == null) {
            sShotText = b.getText();
            Drawable[] d = b.getCompoundDrawablesRelative();
            sShotIcon = d[0];
        }
        if (Cfg.bool(Const.K_RECENTS_CLEAR, false)) {
            Context c = b.getContext();
            int s = c.getResources().getIdentifier("recents_clear_all", "string", c.getPackageName());
            b.setText(s != 0 ? c.getText(s) : org.lumirage.common.L.t("Wyczyść wszystko", "Clear all"));
            Context mod = module(c);
            Drawable icon = mod != null ? mod.getDrawable(R.drawable.ic_lm_clear_all) : null;
            if (icon != null && sShotIcon != null) {
                icon.setBounds(sShotIcon.getBounds().isEmpty()
                        ? new android.graphics.Rect(0, 0, icon.getIntrinsicWidth(), icon.getIntrinsicHeight())
                        : sShotIcon.getBounds());
            }
            if (icon != null) icon.setTintList(b.getTextColors());
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
        } else {
            b.setText(sShotText);
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(sShotIcon, null, null, null);
        }
    }

    private static View findByClass(View v, String simpleName) {
        if (v.getClass().getSimpleName().equals(simpleName)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findByClass(g.getChildAt(i), simpleName);
                if (r != null) return r;
            }
        }
        return null;
    }

    @SuppressWarnings("unused")
    private static boolean isButton(View v) { return v instanceof Button; }
}
