package org.lumirage.hook;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;

import org.json.JSONObject;
import org.lumirage.Const;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

final class SystemUIHooks {
    private SystemUIHooks() {}

    private static boolean sSafeMode;
    private static Object sClockSection;
    private static ViewGroup sClockRoot;
    private static int sLargeId, sSmallId;

    private static final ThreadLocal<Boolean> sInWallpaperColors = new ThreadLocal<>();

    // sysui resets a fresh color back to the wallpaper one, keep it for 30s
    private static void hookThemeRevert(ClassLoader cl) {
        Class<?> toc = H.cls("com.android.systemui.theme.ThemeOverlayController", cl);
        if (toc == null) return;
        H.hookAll(toc, "handleWallpaperColors", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) { sInWallpaperColors.set(Boolean.TRUE); }
            @Override protected void afterHookedMethod(MethodHookParam p) { sInWallpaperColors.remove(); }
        });
        H.hookAll(android.provider.Settings.Secure.class, "putStringForUser", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (!Boolean.TRUE.equals(sInWallpaperColors.get()) || p.args.length < 3) return;
                if (!"theme_customization_overlay_packages".equals(p.args[1])) return;
                try {
                    android.content.ContentResolver cr = (android.content.ContentResolver) p.args[0];
                    String cur = android.provider.Settings.Secure.getString(cr, "theme_customization_overlay_packages");
                    if (cur == null) return;
                    org.json.JSONObject j = new org.json.JSONObject(cur);
                    long ts = j.optLong("_applied_timestamp", 0);
                    long age = System.currentTimeMillis() - ts;
                    if (ts > 0 && age >= 0 && age < 30_000) {
                        H.log("theme: kept the colour picked " + (age / 1000) + " s ago (SystemUI wanted to reset it to the wallpaper default)");
                        p.setResult(Boolean.TRUE);
                    }
                } catch (Throwable t) {
                    H.log("theme revert guard", t);
                }
            }
        });
    }

    static void init(XC_LoadPackage.LoadPackageParam lp) {
        sSafeMode = crashGuard(lp);
        loadFrozen(lp);
        if (sSafeMode) H.log("SystemUI crash loop detected -> flag overrides disabled for this boot");
        hookFlags(lp.classLoader);
        hookDualShadeResource();
        hookClock(lp.classLoader);
        try { hookThemeRevert(lp.classLoader); } catch (Throwable t) { H.log("theme revert guard", t); }
        DualShadeHooks.init(lp.classLoader, lp.appInfo != null && lp.appInfo.deviceProtectedDataDir != null ? new java.io.File(lp.appInfo.deviceProtectedDataDir) : null);

        H.hookAll(android.app.Instrumentation.class, "callApplicationOnCreate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                Application app = (Application) p.args[0];
                if (!Const.PKG_SYSTEMUI.equals(app.getPackageName())) return;
                registerReceiver(app);
                Cfg.observe(app, () -> {
                    saveFlags();
                    refreshClock();
                    if (!DualShadeHooks.enabled()) DualShadeHooks.setMode(DualShadeHooks.NONE);
                });
                Cfg.ping(app, Const.PKG_SYSTEMUI);
                new Thread(() -> { android.os.SystemClock.sleep(5000); publishFonts(app); }, "lumirage-fonts").start();
                new Thread(() -> { android.os.SystemClock.sleep(90000); reportCaps(app); }, "lumirage-caps").start();
            }
        });
    }

    private static boolean crashGuard(XC_LoadPackage.LoadPackageParam lp) {
        try {
            String dir = lp.appInfo.deviceProtectedDataDir;
            if (dir == null) return false;
            final File f = new File(dir, "lumirage_boot");
            long now = SystemClock.elapsedRealtime();
            int count = 0;
            long last = 0;
            if (f.exists()) {
                byte[] b = new byte[64];
                FileInputStream in = new FileInputStream(f);
                int n = in.read(b);
                in.close();
                String[] parts = new String(b, 0, Math.max(n, 0)).trim().split(" ");
                if (parts.length == 2) {
                    count = Integer.parseInt(parts[0]);
                    last = Long.parseLong(parts[1]);
                }
            }
            if (last > now || now - last > 45000) count = 0;
            count++;
            write(f, count + " " + now);
            new Thread(() -> {
                SystemClock.sleep(60000);
                write(f, "0 " + SystemClock.elapsedRealtime());
            }, "lumirage-guard").start();
            return count >= 4;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void write(File f, String s) {
        try {
            FileOutputStream o = new FileOutputStream(f);
            o.write(s.getBytes());
            o.close();
        } catch (Throwable ignored) { }
    }

    // flags cant change while sysui runs so theyre read from a file at start
    private static final java.util.Properties sFrozen = new java.util.Properties();
    private static File sFlagFile;

    private static void loadFrozen(XC_LoadPackage.LoadPackageParam lp) {
        try {
            sFlagFile = new File(lp.appInfo.deviceProtectedDataDir, "lumirage_flags");
            if (sFlagFile.exists()) {
                FileInputStream in = new FileInputStream(sFlagFile);
                sFrozen.load(in);
                in.close();
            }
            H.log("frozen flag overrides: " + sFrozen);
        } catch (Throwable t) {
            H.log("flags file", t);
        }
    }

    private static void saveFlags() {
        if (sFlagFile == null || !Cfg.loaded()) return;
        java.util.Properties pr = new java.util.Properties();
        boolean dual = Cfg.bool(Const.K_DUAL_SHADE, false);
        for (String[] f : Const.FLAGS) {
            Boolean v = Cfg.flag(f[0]);
            if (v == null && "scene_container".equals(f[0]) && dual) {
                v = Boolean.TRUE;
            }
            if (v != null) pr.setProperty(f[0], v ? "1" : "0");
        }
        if (dual) {
            pr.setProperty("dual_shade", "1");
            pr.setProperty("res:config_useDualShadeSetting", "1");
        }
        try {
            FileOutputStream o = new FileOutputStream(sFlagFile);
            pr.store(o, "Lumirage");
            o.close();
        } catch (Throwable t) {
            H.log("save flags", t);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> sHits =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Boolean override(String flag) {
        sHits.merge(flag, 1, Integer::sum);
        if (sSafeMode) return null;
        String v = sFrozen.getProperty(flag);
        return v == null ? null : "1".equals(v);
    }

    private static void hookFlags(ClassLoader cl) {
        String[] classes = {
            "com.android.systemui.FeatureFlagsImpl",
            "com.android.systemui.Flags",
            "com.android.systemui.CustomFeatureFlags",
        };
        java.util.List<String> all = new java.util.ArrayList<>();
        for (String[] f : Const.FLAGS) all.add(f[0]);
        java.util.Collections.addAll(all, Const.INTERNAL_FLAGS);
        for (final String flag : all) {
            final String method = Const.camel(flag);
            int hooked = 0;
            for (String c : classes) {
                Class<?> k = H.cls(c, cl);
                if (k == null) continue;
                hooked += H.hookAll(k, method, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        Boolean v = override(flag);
                        if (v != null) p.setResult(v);
                    }
                });
            }
            H.log("flag " + flag + " hooks=" + hooked);
        }
    }

    // los 24 ignores dual_shade without this resource
    private static int sUseDualSettingId = -1;

    private static void hookDualShadeResource() {
        if (sSafeMode || !"1".equals(sFrozen.getProperty("res:config_useDualShadeSetting"))) return;
        H.hookAll(android.content.res.Resources.class, "getBoolean", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args.length != 1 || !(p.args[0] instanceof Integer)) return;
                android.content.res.Resources r = (android.content.res.Resources) p.thisObject;
                if (sUseDualSettingId == -1) {
                    sUseDualSettingId = 0;
                    try {
                        sUseDualSettingId = r.getIdentifier("config_useDualShadeSetting", "bool", Const.PKG_SYSTEMUI);
                    } catch (Throwable ignored) { }
                }
                if (sUseDualSettingId != 0 && (Integer) p.args[0] == sUseDualSettingId) p.setResult(Boolean.TRUE);
            }
        });
    }

    private static void registerReceiver(Context ctx) {
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                try { onCommand(c, i); } catch (Throwable t) { H.log("command", t); }
            }
        };
        IntentFilter f = new IntentFilter(Const.ACTION_COMMAND);
        try {
            ctx.registerReceiver(r, f, Const.PERM_COMMAND, new Handler(Looper.getMainLooper()),
                    Context.RECEIVER_EXPORTED);
        } catch (Throwable t) {
            H.log("receiver", t);
        }
    }

    private static void onCommand(Context c, Intent i) throws Exception {
        String cmd = i.getStringExtra(Const.CMD);
        if (cmd == null) return;
        ContentResolver cr = c.getContentResolver();
        H.log("command " + cmd);
        switch (cmd) {
            case Const.CMD_DUAL_SHADE: {
                boolean on = i.getBooleanExtra("on", false);
                Settings.Secure.putInt(cr, "dual_shade", on ? 1 : 0);
                setQuickPulldown(c, 0);
                if (!on) DualShadeHooks.setMode(DualShadeHooks.NONE);
                break;
            }
            case Const.CMD_WINDOW_BLURS:
                Settings.Global.putInt(cr, "disable_window_blurs", i.getBooleanExtra("on", true) ? 0 : 1);
                break;
            case Const.CMD_THEME_PALETTE: {
                JSONObject j = themeJson(cr);
                String source = i.getStringExtra("source");
                String style = i.getStringExtra("style");
                if ("preset".equals(source)) {
                    String hex = String.format("%06X", 0xFFFFFF & i.getIntExtra("color", 0xFF00BCD4));
                    j.put(Const.J_SOURCE, "preset");
                    j.put(Const.J_PALETTE, hex);
                    j.put(Const.J_ACCENT, hex);
                    j.remove(Const.J_INDEX);
                } else {
                    j.put(Const.J_SOURCE, "home_wallpaper");
                    j.remove(Const.J_PALETTE);
                    j.remove(Const.J_ACCENT);
                }
                if (style != null) j.put(Const.J_STYLE, style);
                j.put(Const.J_BOTH, "1");
                putThemeJson(cr, j);
                break;
            }
            case Const.CMD_THEME_FONT: {
                String pkg = i.getStringExtra("pkg");
                JSONObject j = themeJson(cr);
                if (pkg == null || pkg.isEmpty()) j.remove(Const.J_FONT); else j.put(Const.J_FONT, pkg);
                putThemeJson(cr, j);
                setFontOverlay(c, pkg, i.getStringArrayExtra("all"));
                break;
            }
            case Const.CMD_LIST_FONTS:
                new Thread(() -> publishFonts(c.getApplicationContext()), "lumirage-fonts").start();
                break;
            case Const.CMD_PARTIAL_SCREENSHOT:
                partialScreenshot(c);
                break;
            case Const.CMD_RESTART_SYSUI:
                new Handler(Looper.getMainLooper()).postDelayed(
                        () -> Process.killProcess(Process.myPid()), 400);
                break;
            default:
                break;
        }
    }

    private static void partialScreenshot(Context c) {
        try {
            int type = android.view.WindowManager.class.getField("TAKE_SCREENSHOT_SELECTED_REGION").getInt(null);
            int source = 5;
            try {
                source = Class.forName("android.view.WindowManager$ScreenshotSource").getField("SCREENSHOT_OTHER").getInt(null);
            } catch (Throwable ignored) {
            }
            Class<?> builder = Class.forName("com.android.internal.util.ScreenshotRequest$Builder");
            Object req = H.call(builder.getConstructor(int.class, int.class).newInstance(type, source), "build");
            Class<?> helper = Class.forName("com.android.internal.util.ScreenshotHelper");
            Object h = helper.getConstructor(Context.class).newInstance(c);
            for (java.lang.reflect.Method m : helper.getMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if (m.getName().equals("takeScreenshot") && t.length == 3 && t[1] == Handler.class) {
                    m.invoke(h, req, new Handler(Looper.getMainLooper()), null);
                    return;
                }
            }
            H.log("ScreenshotHelper.takeScreenshot not found");
        } catch (Throwable t) {
            H.log("partial screenshot", t);
        }
    }

    private static JSONObject themeJson(ContentResolver cr) {
        String s = Settings.Secure.getString(cr, Const.THEME_JSON);
        try { return s == null || s.isEmpty() ? new JSONObject() : new JSONObject(s); }
        catch (Exception e) { return new JSONObject(); }
    }

    private static void putThemeJson(ContentResolver cr, JSONObject j) throws Exception {
        j.put(Const.J_TS, System.currentTimeMillis());
        Settings.Secure.putString(cr, Const.THEME_JSON, j.toString());
    }

    private static void setFontOverlay(Context c, String pkg, String[] all) {
        try {
            Object om = c.getSystemService(Class.forName("android.content.om.OverlayManager"));
            UserHandle user = Process.myUserHandle();
            if (pkg != null && !pkg.isEmpty()) {
                Method m = om.getClass().getMethod("setEnabledExclusiveInCategory", String.class, UserHandle.class);
                m.invoke(om, pkg, user);
            } else if (all != null) {
                Method m = om.getClass().getMethod("setEnabled", String.class, boolean.class, UserHandle.class);
                for (String p : all) {
                    try { m.invoke(om, p, false, user); } catch (Throwable ignored) { }
                }
            }
        } catch (Throwable t) {
            H.log("font overlay", t);
        }
    }

    // r8 folds most flags in release, report which ones are real
    private static void reportCaps(Context c) {
        try {
            JSONObject o = new JSONObject();
            for (String[] f : Const.FLAGS) o.put(f[0], sHits.containsKey(f[0]) ? 1 : 0);
            c.getContentResolver().call(Const.CONFIG_URI, "caps", o.toString(), null);
            H.log("flag reads: " + sHits);
        } catch (Throwable t) {
            H.log("caps", t);
        }
    }

    private static boolean sceneHookable() {
        return sHits.containsKey("scene_container");
    }

    private static void setQuickPulldown(Context c, int value) {
        // r8 trimmed LineageSettings, call the provider directly
        try {
            android.os.Bundle b = new android.os.Bundle();
            b.putString("value", String.valueOf(value));
            b.putInt("_user", android.os.Process.myUserHandle().hashCode());
            c.getContentResolver().call(android.net.Uri.parse("content://lineagesettings"),
                    "PUT_system", "qs_quick_pulldown", b);
        } catch (Throwable t) {
            H.log("quick pulldown", t);
        }
    }

    private static void publishFonts(Context c) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (org.lumirage.common.FontOverlays.Font f : org.lumirage.common.FontOverlays.list(c)) {
                JSONObject o = new JSONObject();
                o.put("pkg", f.pkg);
                o.put("label", f.label);
                o.put("body", org.lumirage.common.FontOverlays.family(c, f.pkg, false));
                o.put("head", org.lumirage.common.FontOverlays.family(c, f.pkg, true));
                arr.put(o);
            }
            c.getContentResolver().call(Const.CONFIG_URI, "putFonts", arr.toString(), null);
        } catch (Throwable t) {
            H.log("publish fonts", t);
        }
    }

    private static int sDateId, sDateLargeId, sWeatherId, sSliceId;

    // blueprint keeps resetting constraints so move the views before every frame. aod is left alone
    private static void hookClock(ClassLoader cl) {
        Class<?> section = H.cls("com.android.systemui.keyguard.ui.view.layout.sections.ClockSection", cl);
        if (section == null) { H.log("ClockSection not found"); return; }
        H.hookAll(section, "bindData", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.args.length == 0 || !(p.args[0] instanceof ViewGroup)) return;
                final ViewGroup root = (ViewGroup) p.args[0];
                if (root == sClockRoot) return;
                sClockRoot = root;
                resolveClockIds(cl);
                root.getViewTreeObserver().addOnPreDrawListener(() -> {
                    try { placeClock(root); } catch (Throwable t) { H.log("clock", t); }
                    return true;
                });
            }
        });
    }

    private static void resolveClockIds(ClassLoader cl) {
        if (sLargeId == 0) {
            Class<?> ids = H.cls("com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds", cl);
            if (ids != null) {
                Object l = H.get(ids, "LOCKSCREEN_CLOCK_VIEW_LARGE");
                Object s = H.get(ids, "LOCKSCREEN_CLOCK_VIEW_SMALL");
                if (l instanceof Integer) sLargeId = (Integer) l;
                if (s instanceof Integer) sSmallId = (Integer) s;
            }
        }
        if (sClockRoot != null && sDateId == 0) {
            android.content.res.Resources r = sClockRoot.getResources();
            sDateId = r.getIdentifier("date_smartspace_view", "id", Const.PKG_SYSTEMUI);
            sDateLargeId = r.getIdentifier("date_smartspace_view_large", "id", Const.PKG_SYSTEMUI);
            sWeatherId = r.getIdentifier("bc_smartspace_view", "id", Const.PKG_SYSTEMUI);
            sSliceId = r.getIdentifier("keyguard_slice_view", "id", Const.PKG_SYSTEMUI);
        }
    }

    private static boolean sClockApplied;

    private static void reset(View v) {
        if (v == null) return;
        if (v.getTranslationX() != 0) v.setTranslationX(0);
        if (v.getTranslationY() != 0) v.setTranslationY(0);
        if (v.getScaleX() != 1) v.setScaleX(1);
        if (v.getScaleY() != 1) v.setScaleY(1);
    }

    private static void set(View v, float tx, float ty, float sc, float px, float py) {
        if (v.getPivotX() != px) v.setPivotX(px);
        if (v.getPivotY() != py) v.setPivotY(py);
        if (v.getTranslationX() != tx) v.setTranslationX(tx);
        if (v.getTranslationY() != ty) v.setTranslationY(ty);
        if (v.getScaleX() != sc) v.setScaleX(sc);
        if (v.getScaleY() != sc) v.setScaleY(sc);
    }

    private static void placeClock(ViewGroup root) {
        boolean on = Cfg.bool(Const.K_CLOCK_ON, false);
        android.view.Display d = root.getDisplay();
        boolean doze = d != null && d.getState() != android.view.Display.STATE_ON;
        View large = sLargeId != 0 ? root.findViewById(sLargeId) : null;
        View small = sSmallId != 0 ? root.findViewById(sSmallId) : null;
        View date = sDateId != 0 ? root.findViewById(sDateId) : null;
        View dateLarge = sDateLargeId != 0 ? root.findViewById(sDateLargeId) : null;
        View weather = sWeatherId != 0 ? root.findViewById(sWeatherId) : null;
        View slice = sSliceId != 0 ? root.findViewById(sSliceId) : null;
        if (date == null || date.getVisibility() != View.VISIBLE || date.getWidth() == 0) {
            if (slice != null && slice.getVisibility() == View.VISIBLE && slice.getWidth() > 0) date = slice;
        }
        if (!on || doze) {
            if (sClockApplied && !doze) {
                reset(large); reset(small); reset(date); reset(dateLarge); reset(weather); reset(slice);
                for (View m : sMoved) reset(m);
                sMoved.clear();
                sClockApplied = false;
            }
            return;
        }
        sClockApplied = true;
        dumpOnce(root, large, small, date, dateLarge, weather, slice);
        int w = root.getWidth(), h = root.getHeight();
        if (w == 0) return;
        float bias = clamp(Cfg.flt(Const.K_CLOCK_BX, 0.5f), 0f, 1f);
        float dy = clamp(Cfg.flt(Const.K_CLOCK_DY, 0f), -0.2f, 0.6f) * h;
        float sc = clamp(Cfg.flt(Const.K_CLOCK_SCALE, 1f), 0.4f, 2f);

        View clock = null;
        if (large != null && large.isShown() && large.getAlpha() > 0.01f && large.getWidth() > 0) clock = large;
        else if (small != null && small.isShown() && small.getWidth() > 0) clock = small;
        if (clock == null) return;
        View other = clock == large ? small : large;
        reset(other);
        if (clock == large && dateLarge != null && dateLarge.getVisibility() == View.VISIBLE && dateLarge.getWidth() > 0) {
            reset(date);
            date = dateLarge;
        } else {
            reset(dateLarge);
        }

        float cl = absX(clock, root), ct = absY(clock, root);
        float cw = clock.getWidth() * sc;
        float[] t = org.lumirage.common.ClockMath.translation(w, cl, clock.getWidth(), clock == small,
                bias, Cfg.flt(Const.K_CLOCK_DY, 0f), sc);
        dy = t[1];
        set(clock, t[0], dy, sc, 0, 0);
        sCurClock = clock;
        float clockCx = cl + t[0] + cw / 2f;
        float clockBottom = ct + dy + clock.getHeight() * sc;

        float ddy = dy + (sc - 1f) * clock.getHeight();
        float[] cb = contentBounds(clock);
        float clockL = cl + t[0] + cb[0] * sc, clockR = cl + t[0] + cb[1] * sc;
        String align = Cfg.str(Const.K_DATE_ALIGN, "start");
        View dateMover = null;
        if (date != null && date.getVisibility() == View.VISIBLE && date.getWidth() > 0 && !isAncestor(clock, date)) {
            dateMover = follow(date, root, clockL, clockR, align, ddy);
        }
        if (weather != null && weather.getVisibility() == View.VISIBLE && weather.getWidth() > 0 && weather != date
                && !isAncestor(clock, weather) && !isAncestor(weather, date)
                && (dateMover == null || (!isAncestor(dateMover, weather) && dateMover != weather))) {
            follow(weather, root, clockL, clockR, align, ddy);
        }
    }

    private static View follow(View v, ViewGroup root, float clockL, float clockR, String align, float ddy) {
        View mover = v;
        for (android.view.ViewParent p = v.getParent(); p instanceof View && p != root; p = p.getParent()) {
            View pv = (View) p;
            if (isAncestor(pv, sCurClock) || pv == sCurClock) break;
            if (!(pv.getParent() instanceof View)) break;
            mover = pv;
        }
        if (mover != v) reset(v);
        float vx = absX(v, root) - (mover != v ? mover.getTranslationX() : 0f);
        float[] b = contentBounds(v);
        float l = vx + b[0], r = vx + b[1];
        float tx;
        if ("center".equals(align)) tx = (clockL + clockR) / 2f - (l + r) / 2f;
        else if ("end".equals(align)) tx = clockR - r;
        else tx = clockL - l;
        set(mover, tx, ddy, 1, mover.getWidth() / 2f, 0);
        sMoved.add(mover);
        logDate(v, mover, tx, ddy);
        if (sAlignLogged++ < 2) {
            H.log("date align " + align + ": clock=" + (sCurClock != null ? sCurClock.getClass().getName() : "?")
                    + " clockL=" + clockL + " clockR=" + clockR + " date=" + v.getClass().getSimpleName()
                    + " l=" + l + " r=" + r + " tx=" + tx);
        }
        return mover;
    }

    static float[] contentBounds(View v) {
        if (v instanceof android.widget.TextView) {
            android.widget.TextView t = (android.widget.TextView) v;
            android.text.Layout lay = t.getLayout();
            if (lay != null && lay.getLineCount() > 0 && t.length() > 0) {
                float l = Float.MAX_VALUE, r = -Float.MAX_VALUE;
                android.graphics.Rect ink = new android.graphics.Rect();
                CharSequence txt = lay.getText();
                for (int i = 0; i < lay.getLineCount(); i++) {
                    int st = lay.getLineStart(i), en = lay.getLineEnd(i);
                    while (en > st && Character.isWhitespace(txt.charAt(en - 1))) en--;
                    if (en <= st) continue;
                    // ink bounds, otherwise center is a bit off
                    t.getPaint().getTextBounds(txt.toString(), st, en, ink);
                    float x0 = lay.getPrimaryHorizontal(st);
                    boolean rtl = lay.getParagraphDirection(i) == android.text.Layout.DIR_RIGHT_TO_LEFT;
                    if (rtl) x0 = lay.getLineLeft(i);
                    l = Math.min(l, x0 + ink.left);
                    r = Math.max(r, x0 + ink.right);
                }
                if (l >= r) { l = lay.getLineLeft(0); r = lay.getLineRight(0); }
                float off = t.getTotalPaddingLeft() - t.getScrollX();
                return new float[] {off + l, off + r};
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            float l = Float.MAX_VALUE, r = -Float.MAX_VALUE;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c.getVisibility() != View.VISIBLE || c.getWidth() == 0 || c.getAlpha() < 0.01f) continue;
                float[] cb = contentBounds(c);
                float x = c.getLeft() + c.getTranslationX();
                l = Math.min(l, x + cb[0]);
                r = Math.max(r, x + cb[1]);
            }
            if (l < r) return new float[] {Math.max(0, l), Math.min(v.getWidth(), r)};
        }
        return new float[] {0, v.getWidth()};
    }

    private static boolean sDumped;

    private static void dumpOnce(ViewGroup root, View... vs) {
        if (sDumped) return;
        sDumped = true;
        StringBuilder b = new StringBuilder("clock dump root=").append(root.getClass().getName());
        String[] names = {"large", "small", "date", "dateLarge", "weather", "slice"};
        for (int i = 0; i < vs.length; i++) {
            View v = vs[i];
            b.append("\n ").append(names[i]).append(": ");
            if (v == null) { b.append("null"); continue; }
            b.append(v.getClass().getSimpleName()).append(" vis=").append(v.getVisibility()).append(" shown=").append(v.isShown())
                    .append(" ").append(v.getWidth()).append("x").append(v.getHeight()).append(" parents=");
            for (android.view.ViewParent p = v.getParent(); p instanceof View && p != root; p = p.getParent()) {
                View pv = (View) p;
                String id = pv.getId() > 0 ? safeName(pv) : "-";
                b.append(pv.getClass().getSimpleName()).append("(").append(id).append(")>");
            }
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            View c = root.getChildAt(i);
            b.append("\n root[").append(i).append("] ").append(c.getClass().getSimpleName()).append(" ")
                    .append(c.getId() > 0 ? safeName(c) : "-").append(" vis=").append(c.getVisibility());
        }
        H.log(b.toString());
    }

    private static String safeName(View v) {
        try { return v.getResources().getResourceEntryName(v.getId()); } catch (Throwable t) { return String.valueOf(v.getId()); }
    }

    private static View sCurClock;
    private static int sAlignLogged;
    private static final java.util.Set<View> sMoved = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static long sDateLogAt;

    private static void logDate(View v, View mover, float tx, float ty) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - sDateLogAt < 30000) return;
        sDateLogAt = now;
        H.log("clock follow: " + v.getClass().getSimpleName() + " via " + mover.getClass().getName()
                + " tx=" + tx + " ty=" + ty + " vis=" + v.isShown());
    }

    private static float absX(View v, View root) {
        float x = v.getLeft();
        for (android.view.ViewParent p = v.getParent(); p instanceof View && p != root; p = p.getParent()) {
            View pv = (View) p;
            x += pv.getLeft() + pv.getTranslationX() - pv.getScrollX();
        }
        return x;
    }

    private static float absY(View v, View root) {
        float y = v.getTop();
        for (android.view.ViewParent p = v.getParent(); p instanceof View && p != root; p = p.getParent()) {
            View pv = (View) p;
            y += pv.getTop() + pv.getTranslationY() - pv.getScrollY();
        }
        return y;
    }

    private static boolean isAncestor(View maybeParent, View v) {
        if (maybeParent == null || v == null) return false;
        for (android.view.ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) if (p == maybeParent) return true;
        return false;
    }

    private static void refreshClock() {
        ViewGroup root = sClockRoot;
        if (root != null) root.post(root::invalidate);
    }

    private static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }
}
