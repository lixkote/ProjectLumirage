package org.lumirage.hook;

import android.content.Context;
import android.os.Bundle;

import org.lumirage.Const;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

final class SettingsHooks {
    private SettingsHooks() {}

    private static final String KEY_CAT = "lumirage_extra_buttons";

    static void init(XC_LoadPackage.LoadPackageParam lp) {
        final ClassLoader cl = lp.classLoader;
        Class<?> frag = H.cls("com.android.settings.gestures.ButtonNavigationSettingsFragment", cl);
        if (frag == null) { H.log("ButtonNavigationSettingsFragment not found"); return; }
        XC_MethodHook add = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (!frag.isInstance(p.thisObject)) return;
                try { addSwitch(p.thisObject, cl); } catch (Throwable t) { H.log("settings nav switch", t); }
            }
        };
        // early, otherwise the stock radios flash
        H.hookInherited(frag, "setPreferenceScreen", add);
        H.hookInherited(frag, "onCreatePreferences", add);
        H.hookInherited(frag, "onViewCreated", add);
        H.hookInherited(frag, "onStart", add);
        H.hookInherited(frag, "onResume", add);
    }

    private static final String KEY_EDITOR = "lumirage_nav_editor";
    private static java.lang.ref.WeakReference<android.view.View> sEditor = new java.lang.ref.WeakReference<>(null);
    private static boolean sBindHooked;

    private static void addSwitch(Object fragment, ClassLoader cl) throws Exception {
        Object screen = H.call(fragment, "getPreferenceScreen");
        if (screen == null) return;
        Context c = (Context) H.call(fragment, "getContext");
        if (c == null) return;
        if (!Cfg.loaded()) Cfg.load(c.getApplicationContext());
        Class<?> pref = cl.loadClass("androidx.preference.Preference");
        Class<?> group = cl.loadClass("androidx.preference.PreferenceGroup");
        Class<?> category = cl.loadClass("androidx.preference.PreferenceCategory");
        hookBind(pref);
        Method find = group.getMethod("findPreference", CharSequence.class);

        // it rebinds them so hide every time
        int count = (Integer) group.getMethod("getPreferenceCount").invoke(screen);
        for (int i = 0; i < count; i++) {
            Object p = group.getMethod("getPreference", int.class).invoke(screen, i);
            if (category.isInstance(p) && !KEY_CAT.equals(H.call(p, "getKey"))) H.call(p, "setVisible", false);
        }
        if (find.invoke(screen, KEY_EDITOR) != null) return;

        Object cat = category.getConstructor(Context.class).newInstance(c);
        H.call(cat, "setKey", KEY_CAT);
        H.call(cat, "setTitle", (CharSequence) org.lumirage.common.L.t("Kombinacja przycisków", "Button combination"));
        H.call(cat, "setOrder", -100);
        group.getMethod("addPreference", pref).invoke(screen, cat);

        Object ed = pref.getConstructor(Context.class).newInstance(c);
        H.call(ed, "setKey", KEY_EDITOR);
        H.call(ed, "setPersistent", false);
        H.call(ed, "setSelectable", false);
        H.call(ed, "setLayoutResource", android.R.layout.activity_list_item);
        group.getMethod("addPreference", pref).invoke(cat, ed);
    }

    private static void hookBind(Class<?> pref) {
        if (sBindHooked) return;
        sBindHooked = true;
        H.hookAll(pref, "onBindViewHolder", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (!KEY_EDITOR.equals(H.call(p.thisObject, "getKey"))) return;
                Object iv = H.get(p.args[0], "itemView");
                if (!(iv instanceof android.view.ViewGroup)) return;
                android.view.ViewGroup row = (android.view.ViewGroup) iv;
                android.view.View ed = sEditor.get();
                if (ed != null && ed.getParent() == row) return;
                if (ed != null && ed.getParent() instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) ed.getParent()).removeView(ed);
                }
                if (ed == null || ed.getContext() != row.getContext()) {
                    ed = editor(row.getContext());
                    sEditor = new java.lang.ref.WeakReference<>(ed);
                }
                row.removeAllViews();
                row.setPadding(0, 0, 0, 0);
                if (row instanceof android.widget.LinearLayout) ((android.widget.LinearLayout) row).setOrientation(android.widget.LinearLayout.VERTICAL);
                row.addView(ed, new android.view.ViewGroup.LayoutParams(-1, -2));
            }
        });
    }

    private static android.view.View editor(Context c) {
        Context res = c;
        try { res = c.createPackageContext(Const.PKG, Context.CONTEXT_IGNORE_SECURITY); } catch (Throwable ignored) { }
        boolean reversed = android.provider.Settings.Secure.getInt(c.getContentResolver(), "navigationbar_key_order", 0) == 1;
        String cur = Cfg.str(Const.K_NAV_LAYOUT, "");
        if (cur.isEmpty() && Cfg.bool(Const.K_NAV_CROP, false)) cur = "default+crop";
        org.lumirage.common.NavEditorView ed = new org.lumirage.common.NavEditorView(c, res, cur, reversed,
                new org.lumirage.common.NavEditorView.Listener() {
                    @Override public void onLayoutChanged(String layout) {
                        try { c.getContentResolver().call(Const.CONFIG_URI, "putNavLayout", layout, null); }
                        catch (Throwable t) { H.log("nav layout save", t); }
                    }
                    @Override public void onCompactChanged(boolean on) {
                        Bundle b = new Bundle();
                        b.putString("value", on ? "1" : "0");
                        try { c.getContentResolver().call(Const.CONFIG_URI, "putMisc", Const.K_NAV_COMPACT, b); }
                        catch (Throwable t) { H.log("nav compact save", t); }
                    }
                });
        ed.addCompactRow(Cfg.bool(Const.K_NAV_COMPACT, false));
        return ed;
    }
}
