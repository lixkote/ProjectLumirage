package org.lumirage.hook;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageItemInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import org.lumirage.Const;
import org.lumirage.common.IconPack;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

final class LauncherHooks {
    private LauncherHooks() {}

    private static volatile IconPack sPack;
    private static volatile boolean sPackLoaded;
    private static String sStartPack, sStartMask;

    static void init(XC_LoadPackage.LoadPackageParam lp) {
        ClassLoader cl = lp.classLoader;

        H.hookAll(android.app.Instrumentation.class, "callApplicationOnCreate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                final Application app = (Application) p.args[0];
                if (!Cfg.loaded()) Cfg.load(app);
                sStartPack = Cfg.str(Const.K_ICON_PACK, "");
                sStartMask = Cfg.str(Const.K_ICON_MASK, "1") + Cfg.str(Const.K_ICON_SHAPE, "crop");
                Cfg.observe(app, () -> {
                    LauncherExtras.onConfigChanged();
                    DrawerHooks.refresh();
                    String now = Cfg.str(Const.K_ICON_PACK, "");
                    String mask = Cfg.str(Const.K_ICON_MASK, "1") + Cfg.str(Const.K_ICON_SHAPE, "crop");
                    if (!now.equals(sStartPack) || !mask.equals(sStartMask)) {
                        H.log("icon pack changed -> restarting launcher");
                        new Handler(Looper.getMainLooper()).postDelayed(
                                () -> Process.killProcess(Process.myPid()), 600);
                    }
                });
                Cfg.ping(app, Const.PKG_LAUNCHER);
            }
        });

        try { LauncherExtras.init(cl); } catch (Throwable t) { H.log("launcher extras", t); }
        try { DrawerHooks.init(cl); } catch (Throwable t) { H.log("drawer hooks", t); }

        Class<?> ip = H.cls("com.android.launcher3.icons.IconProvider", cl);
        if (ip != null) {
            XC_MethodHook icon = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    try { onIcon(p); } catch (Throwable t) { H.log("icon", t); }
                }
            };
            int n = H.hookAll(ip, "getIcon", icon);
            n += H.hookAll(ip, "loadPackageIcon", icon);
            H.log("IconProvider hooks=" + n);
            H.hookAll(ip, "getStateForApp", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Object r = p.getResult();
                    if (r instanceof String) p.setResult(r + " lumi:" + stateSuffix());
                    else if (r != null) {
                        Object n = withExtra(r, "lumi:" + stateSuffix());
                        if (n != null) p.setResult(n);
                    }
                }
            });
            H.hookAll(ip, "updateSystemState", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Object s = H.get(p.thisObject, "mSystemState");
                    if (s instanceof String) {
                        if (!((String) s).contains("lumi:")) {
                            H.set(p.thisObject, "mSystemState", s + ",lumi:" + stateSuffix());
                        }
                    } else if (s != null && !String.valueOf(s).contains("lumi:")) {
                        Object n = withExtra(s, "lumi:" + stateSuffix());
                        if (n != null) H.set(p.thisObject, "mSystemState", n);
                    }
                }
            });
        } else {
            H.log("IconProvider not found");
        }

        // original = no shrink and no white plate
        final Class<?> factory = H.cls("com.android.launcher3.icons.BaseIconFactory", cl);
        final Class<?> options = H.cls("com.android.launcher3.icons.BaseIconFactory$IconOptions", cl);
        if (factory != null && options != null) {
            H.hookAll(factory, "createBadgedIconBitmap", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args.length == 0 || !(p.args[0] instanceof IconPack.Raw)) return;
                    try {
                        if (p.args.length >= 2) {
                            Object o = p.args[1];
                            if (o == null) { o = options.newInstance(); p.args[1] = o; }
                            H.set(o, "wrapNonAdaptiveIcon", false);
                        } else {
                            Object o = options.newInstance();
                            H.set(o, "wrapNonAdaptiveIcon", false);
                            Method m = factory.getMethod("createBadgedIconBitmap",
                                    android.graphics.drawable.Drawable.class, options);
                            p.setResult(m.invoke(p.thisObject, p.args[0], o));
                        }
                    } catch (Throwable t) {
                        H.log("raw icon", t);
                    }
                }
            });
        }

        H.hookAll("com.android.launcher3.settings.SettingsActivity$LauncherSettingsFragment", cl,
                "onCreatePreferences", new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        try { addPreference(p.thisObject); } catch (Throwable t) { H.log("settings pref", t); }
                    }
                });
    }

    private static Object withExtra(Object state, String extra) {
        try {
            Method m = state.getClass().getMethod("withAdditionalValues", String[].class);
            return m.invoke(state, (Object) new String[] {extra});
        } catch (Throwable t) {
            return null;
        }
    }

    private static String stateSuffix() {
        Cfg.ensure();
        return Cfg.str(Const.K_ICON_PACK, "") + "/" + Cfg.str(Const.K_ICON_MASK, "1") + "/"
                + Cfg.str(Const.K_ICON_SHAPE, "crop");
    }

    private static IconPack pack(Context ctx) {
        if (!sPackLoaded) {
            synchronized (LauncherHooks.class) {
                if (!sPackLoaded) {
                    if (!Cfg.loaded()) Cfg.load(ctx);
                    sPack = IconPack.load(ctx, Cfg.str(Const.K_ICON_PACK, ""));
                    sPackLoaded = Cfg.loaded();
                    if (sPack != null) H.log("icon pack " + sPack.pkg + " items=" + sPack.size());
                }
            }
        }
        return sPack;
    }

    private static void onIcon(XC_MethodHook.MethodHookParam p) {
        Object ctxObj = H.get(p.thisObject, "mContext");
        Context ctx = ctxObj instanceof Context ? (Context) ctxObj : H.app();
        if (ctx == null) return;
        IconPack pack = pack(ctx);
        if (pack == null) return;
        Object res = p.getResult();
        if (IconPack.isOurs(res)) return;
        String mode = Cfg.str(Const.K_ICON_SHAPE, "crop");

        Object info = p.args.length > 0 ? p.args[0] : null;
        int dpi = ctx.getResources().getConfiguration().densityDpi;
        for (Object a : p.args) if (a instanceof Integer && (Integer) a > 0) dpi = (Integer) a;

        ComponentName cn = null;
        String pkg = null;
        if (info instanceof ComponentInfo) {
            ComponentInfo ci = (ComponentInfo) info;
            cn = new ComponentName(ci.packageName, ci.name);
            pkg = ci.packageName;
        } else if (info instanceof PackageItemInfo) {
            pkg = ((PackageItemInfo) info).packageName;
            if (info instanceof ApplicationInfo) {
                Intent li = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) cn = li.getComponent();
            }
        }
        if (pkg == null) return;
        Drawable d = pack.get(cn, pkg, dpi);
        if (d != null) {
            p.setResult(IconPack.shape(d, mode));
        } else if (res instanceof Drawable && Cfg.bool(Const.K_ICON_MASK, true)) {
            Drawable c = pack.compose((Drawable) res, cn != null ? cn.flattenToString() : pkg, dpi);
            if (c != null) p.setResult(IconPack.shape(c, mode));
        }
    }

    private static void addPreference(Object fragment) throws Exception {
        Object screen = H.call(fragment, "getPreferenceScreen");
        Object ctxObj = H.call(fragment, "getContext");
        if (screen == null || !(ctxObj instanceof Context)) return;
        Context ctx = (Context) ctxObj;
        ClassLoader cl = screen.getClass().getClassLoader();
        Class<?> prefCls = cl.loadClass("androidx.preference.Preference");
        Object pref = prefCls.getConstructor(Context.class).newInstance(ctx);
        prefCls.getMethod("setKey", String.class).invoke(pref, "lumirage_icon_pack");
        prefCls.getMethod("setTitle", CharSequence.class).invoke(pref, org.lumirage.common.L.t("Paczka ikon", "Icon pack"));
        prefCls.getMethod("setSummary", CharSequence.class).invoke(pref,
                Cfg.str(Const.K_ICON_PACK_LABEL, org.lumirage.common.L.t("Systemowe", "System")));
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("lumirage://iconpack")).setPackage(Const.PKG);
        i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        prefCls.getMethod("setIntent", Intent.class).invoke(pref, i);
        try { prefCls.getMethod("setOrder", int.class).invoke(pref, 1); } catch (Throwable ignored) { }
        try { prefCls.getMethod("setIconSpaceReserved", boolean.class).invoke(pref, false); } catch (Throwable ignored) { }
        Method add = null;
        for (Class<?> k = screen.getClass(); k != null && add == null; k = k.getSuperclass()) {
            try { add = k.getDeclaredMethod("addPreference", prefCls); } catch (NoSuchMethodException ignored) { }
        }
        if (add != null) {
            add.setAccessible(true);
            add.invoke(screen, pref);
        }
    }
}
