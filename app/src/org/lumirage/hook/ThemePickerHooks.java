package org.lumirage.hook;

import android.app.Application;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.lumirage.Const;
import org.lumirage.Fonts;
import org.lumirage.common.HueBar;
import org.lumirage.common.Sys;
import org.lumirage.common.TextDrawable;
import org.lumirage.common.ThemeJson;
import org.lumirage.common.Tones;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

final class ThemePickerHooks {
    private ThemePickerHooks() {}

    private static final String TAG_PREFIX = "lumirage:";
    private static WeakReference<ViewGroup> sClockHost = new WeakReference<>(null);
    private static WeakReference<View> sSizeContent = new WeakReference<>(null);
    private static float sBias = 0.5f, sDy = 0f, sScale = 1f;
    private static boolean sClockOn;

    static void init(XC_LoadPackage.LoadPackageParam lp) {
        ClassLoader cl = lp.classLoader;
        H.hookAll(android.app.Instrumentation.class, "callApplicationOnCreate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                Application app = (Application) p.args[0];
                Cfg.observe(app, ThemePickerHooks::loadClock);
                Cfg.ping(app, Const.PKG_THEMEPICKER);
            }
        });

        // a17 color picker is in there, just flagged off
        Class<?> flags = H.cls("com.android.wallpaper.Flags", cl);
        H.hookAll(flags, "colorPickerUpdateFlag", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) { p.setResult(true); }
        });
        H.hookAll(H.cls("com.android.wallpaper.FeatureFlagsImpl", cl), "colorPickerUpdateFlag", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) { p.setResult(true); }
        });

        // theme service fights with the json setting sysui reads, say no to it while the repo is built
        final ThreadLocal<Boolean> inRepo = new ThreadLocal<>();
        XC_MethodHook denyThemeService = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (Boolean.TRUE.equals(inRepo.get()) && p.args.length > 0
                        && "android.permission.UPDATE_THEME_SETTINGS".equals(p.args[0])) {
                    p.setResult(android.content.pm.PackageManager.PERMISSION_DENIED);
                }
            }
        };
        H.hookAll(H.cls("android.app.ContextImpl", null), "checkSelfPermission", denyThemeService);
        H.hookAll(android.content.ContextWrapper.class, "checkSelfPermission", denyThemeService);
        H.hookAllConstructors(H.cls("com.android.customization.picker.color.data.repository.ColorPickerRepositoryImpl", cl), new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) { inRepo.set(Boolean.TRUE); }
            @Override protected void afterHookedMethod(MethodHookParam p) {
                inRepo.remove();
                try {
                    java.lang.reflect.Field f = p.thisObject.getClass().getDeclaredField("shouldUseThemeService");
                    f.setAccessible(true);
                    if (f.getBoolean(p.thisObject)) {
                        f.setBoolean(p.thisObject, false);
                        H.log("colour picker: theme service off, applying through the overlay setting");
                    }
                } catch (Throwable t) {
                    H.log("colour picker theme service", t);
                }
            }
        });

        // slider color comes without any packages, so only "preset" got saved w/o the color itself
        // and sysui fell back to the wallpaper one
        final Class<?> option = H.cls("com.android.customization.model.color.ColorOption", cl);
        H.hookAllConstructors(H.cls("com.android.customization.model.color.ColorOptionImpl$Companion$buildSimplifiedSeedOption$1", cl), new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    String hex = String.format("%06X", 0xFFFFFF & (Integer) p.args[2]);
                    java.util.Map<String, String> m = new java.util.HashMap<>();
                    m.put(Const.J_PALETTE, hex);
                    if ("preset".equals(p.args[1])) m.put(Const.J_ACCENT, hex);
                    java.lang.reflect.Field f = option.getDeclaredField("mPackagesByCategory");
                    f.setAccessible(true);
                    f.set(p.thisObject, java.util.Collections.unmodifiableMap(m));
                } catch (Throwable t) {
                    H.log("slider color", t);
                }
            }
        });
        H.hookAll("com.android.customization.model.color.ColorCustomizationManager", cl, "applyOverlays", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                H.log("color apply: " + H.call(p.args[0], "getSource") + " " + H.call(p.args[0], "getSerializedPackages"));
            }
        });

        // keep the system neutrals, monet doesnt know about pure black
        H.hookAll(H.cls("com.google.ux.material.libmonet.dynamiccolor.DynamicColor", cl), "getArgb", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    Integer sys = systemSurface(p.thisObject, p.args.length > 0 ? p.args[0] : null);
                    if (sys != null) p.setResult(sys);
                } catch (Throwable ignored) {
                }
            }
        });

        // same thing for the picker itself when nothing is being previewed
        H.hookAll("com.android.wallpaper.picker.customization.ui.viewmodel.ColorUpdateViewModel$Color$colorFlow$1", cl, "invokeSuspend", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    Object scheme = H.get(p.thisObject, "L$0");
                    Context app = app();
                    boolean dark = scheme != null && Boolean.TRUE.equals(H.get(p.thisObject, "Z$0")) ? Boolean.TRUE.equals(H.get(scheme, "isDark"))
                            : app != null && (app.getResources().getConfiguration().uiMode & 0x30) == 0x20;
                    Integer c = dark ? pureBlack(app, H.get(H.get(p.thisObject, "$dynamicColor"), "name")) : null;
                    if (c != null && p.getResult() instanceof Integer) p.setResult(c);
                } catch (Throwable ignored) {
                }
            }
        });

        // that snackbar crashes on los, toast instead
        H.hookAll(H.cls("com.android.wallpaper.customization.ui.binder.ThemePickerCustomizationOptionsBinder$bindClockPreview$1$1$4$1", cl),
                "emit", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args.length < 1 || !(p.args[0] instanceof Integer)) return;
                try {
                    Application app = (Application) H.callStatic(H.cls("android.app.ActivityThread", null), "currentApplication");
                    Resources r = app.getResources();
                    int style = r.getIdentifier((Integer) p.args[0] == 0 ? "clock_style_round" : "clock_style_sharp", "string", app.getPackageName());
                    int msg = r.getIdentifier("clock_style_update_toast", "string", app.getPackageName());
                    if (msg != 0) android.widget.Toast.makeText(app, r.getString(msg, style != 0 ? r.getString(style) : ""), android.widget.Toast.LENGTH_SHORT).show();
                    p.setResult(H.get(H.cls("kotlin.Unit", app.getClassLoader()), "INSTANCE"));
                } catch (Throwable t) {
                    H.log("clock toast", t);
                }
            }
        });

        H.hookAll("com.android.wallpaper.customization.ui.util.ThemePickerCustomizationOptionViewUtil",
                cl, "getOptionEntries", after(p -> {
                    if (!(p.getResult() instanceof List) || p.args.length < 4 || !(p.args[2] instanceof LinearLayout)) return;
                    List<?> in = (List<?>) p.getResult();
                    int after = -1;
                    for (int i = 0; i < in.size(); i++) {
                        Object first = H.call(in.get(i), "getFirst");
                        String n = first != null ? first.toString() : "";
                        if (n.equals("COLORS") || n.equals("COLOR_CONTRAST")) after = i;
                    }
                    if (after < 0) return;
                    View entry = fontEntry((LinearLayout) p.args[2]);
                    if (entry == null) return;
                    Class<?> opt = H.cls("com.android.wallpaper.picker.customization.ui.util.CustomizationOptionUtil$CustomizationOption", cl);
                    Object key = Proxy.newProxyInstance(cl, new Class<?>[]{opt}, (pr, m, a) -> {
                        switch (m.getName()) {
                            case "hashCode": return System.identityHashCode(pr);
                            case "equals": return pr == a[0];
                            case "toString": return "LUMIRAGE_FONT";
                            default: return null;
                        }
                    });
                    Object pair = H.cls("kotlin.Pair", cl).getConstructor(Object.class, Object.class).newInstance(key, entry);
                    List<Object> out = new ArrayList<>(in);
                    out.add(after + 1, pair);
                    p.setResult(out);
                }));

        hookApply(cl);

        // only the qs preview, no jumping between screens
        final Class<?> wps = H.cls("com.android.wallpaper.picker.common.preview.ui.viewmodel.WorkspacePreviewScreen", cl);
        if (wps != null) {
            H.hookAll(wps, "getEntries", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        boolean fromCycle = false;
                        for (StackTraceElement el : new Throwable().getStackTrace()) {
                            if (el.getClassName().contains("workspacePreviewScreen")) { fromCycle = true; break; }
                        }
                        if (!fromCycle || !(p.getResult() instanceof List)) return;
                        List<?> all = (List<?>) p.getResult();
                        List<Object> keep = new ArrayList<>();
                        for (Object o : all) if ("SHADE".equals(String.valueOf(o))) keep.add(o);
                        if (keep.isEmpty() || keep.size() == all.size()) return;
                        Object arr = java.lang.reflect.Array.newInstance(wps, keep.size());
                        for (int i = 0; i < keep.size(); i++) java.lang.reflect.Array.set(arr, i, keep.get(i));
                        Class<?> ek = H.cls("kotlin.enums.EnumEntriesKt", cl);
                        for (java.lang.reflect.Method m : ek.getDeclaredMethods()) {
                            Class<?>[] t = m.getParameterTypes();
                            if (m.getName().equals("enumEntries") && t.length == 1 && t[0].isArray()) {
                                m.setAccessible(true);
                                p.setResult(m.invoke(null, arr));
                                return;
                            }
                        }
                    } catch (Throwable t) {
                        H.log("preview cycle", t);
                    }
                }
            });
        }

        H.hookAll("com.android.customization.picker.icon.ui.binder.AppIconFloatingSheetBinder",
                cl, "bind", after(p -> injectAppIcons((View) p.args[0])));

        H.hookAll("com.android.customization.picker.clock.ui.binder.ClockFloatingSheetBinder",
                cl, "bind", after(p -> injectClockSheet((View) p.args[0])));
        H.hookAll("com.android.wallpaper.customization.ui.binder.ThemePickerCustomizationOptionsBinder",
                cl, "bindClockPreview", after(p -> bindPreview((ViewGroup) p.args[2], (View) p.args[3])));
    }

    interface Body { void run(XC_MethodHook.MethodHookParam p) throws Throwable; }

    private static XC_MethodHook after(final Body b) {
        return new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try { b.run(p); } catch (Throwable t) { H.log("picker", t); }
            }
        };
    }

    private static int id(Context c, String name, String type) {
        return c.getResources().getIdentifier(name, type, c.getPackageName());
    }

    private static int attr(Context c, String name, int fallback) {
        int a = id(c, name, "attr");
        TypedValue tv = new TypedValue();
        if (a != 0 && c.getTheme().resolveAttribute(a, tv, true)) {
            return tv.resourceId != 0 ? c.getColor(tv.resourceId) : tv.data;
        }
        return fallback;
    }

    private static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    private static int dimen(Context c, String name, int fallbackDp) {
        int i = id(c, name, "dimen");
        return i != 0 ? c.getResources().getDimensionPixelSize(i) : dp(c, fallbackDp);
    }

    private static Context module(Context c) {
        try { return c.createPackageContext(Const.PKG, 0); } catch (Throwable t) { return null; }
    }

    private static void open(Context c, String cls) {
        try {
            Intent i = new Intent().setClassName(Const.PKG, Const.PKG + ".ui." + cls);
            i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
            c.startActivity(i);
        } catch (Throwable t) {
            H.log("open " + cls, t);
        }
    }

    private static TextView label(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(12);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(c.getColor(id(c, "system_on_surface", "color") != 0 ? id(c, "system_on_surface", "color")
                : android.R.color.system_on_surface_light));
        return t;
    }

    private static View tile(Context c, ViewGroup parent, Drawable icon, String text, boolean selected,
                             final Runnable onClick) {
        View v = LayoutInflater.from(c).inflate(id(c, "icon_style_option2", "layout"), parent, false);
        ImageView app = v.findViewById(id(c, "app_icon", "id"));
        ImageView fg = v.findViewById(id(c, "foreground", "id"));
        TextView tv = v.findViewById(id(c, "text", "id"));
        if (app != null) app.setImageDrawable(icon);
        if (fg != null) fg.setVisibility(View.GONE);
        if (tv != null) tv.setText(text);
        final View bg = v.findViewById(id(c, "background", "id"));
        if (bg != null) H.call(bg, "setProgress", selected ? 1f : 0f);
        v.setTag(bg);
        View target = v.findViewById(id(c, "option_icon", "id"));
        (target != null ? target : v).setOnClickListener(x -> onClick.run());
        v.setContentDescription(text);
        return v;
    }

    private static void select(LinearLayout row, View chosen) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            Object bg = v.getTag();
            if (bg == null) continue;
            boolean sel = v == chosen;
            Object cur = H.call(bg, "getProgress");
            float from = cur instanceof Float ? (Float) cur : 0f;
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(from, sel ? 1f : 0f);
            a.setDuration(200);
            a.addUpdateListener(an -> H.call(bg, "setProgress", (Float) an.getAnimatedValue()));
            a.start();
            if (sel) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(1).start();
            }
        }
    }

    private static HorizontalScrollView scrollRow(Context c, LinearLayout row) {
        HorizontalScrollView hs = new RowScroll(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        int pad = dimen(c, "floating_sheet_content_horizontal_padding", 20);
        hs.setPadding(pad, 0, pad, 0);
        row.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(row);
        return hs;
    }

    private static LinearLayout.LayoutParams itemLp(Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = dimen(c, "option_item_spacing", 12);
        return p;
    }

    private static void injectAppIcons(View sheet) {
        final Context c = sheet.getContext();
        if (!Cfg.loaded()) Cfg.load(c.getApplicationContext());
        final Context mod = module(c);

        ViewGroup style = sheet.findViewById(id(c, "app_icon_style_container", "id"));
        View styleList = sheet.findViewById(id(c, "icon_style_options", "id"));
        if (style != null && styleList != null && style.findViewWithTag(TAG_PREFIX + "packs") == null) {
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setTag(TAG_PREFIX + "packs");
            ViewGroup.LayoutParams listLp = styleList.getLayoutParams();
            int at = style.indexOfChild(styleList);
            style.removeView(styleList);
            col.addView(styleList, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(c, 20);
            lp.bottomMargin = dp(c, 12);
            col.addView(label(c, org.lumirage.common.L.t("Paczka ikon", "Icon pack")), lp);
            final LinearLayout row = new LinearLayout(c);
            final String cur = Cfg.str(Const.K_ICON_PACK, "");
            Drawable sys = null;
            try { sys = c.getPackageManager().getApplicationIcon(c.getPackageName()); } catch (Throwable ignored) { }
            final View[] holder = new View[1];
            View none = tile(c, row, sys, org.lumirage.common.L.t("Systemowe", "System"), cur.isEmpty(), () -> {
                pend(row, "", org.lumirage.common.L.t("Systemowe", "System"), null, null);
                select(row, holder[0]);
            });
            holder[0] = none;
            none.setTag(0x4c750001, "");
            row.addView(none, itemLp(c));
            for (java.util.Map.Entry<String, String> e : org.lumirage.common.IconPack.installedViaProvider(c).entrySet()) {
                Drawable ic = null;
                try { ic = c.getPackageManager().getApplicationIcon(e.getKey()); } catch (Throwable ignored) { }
                if (ic == null && org.lumirage.common.IconPack.sProviderIcons.get(e.getKey()) != null) {
                    ic = new android.graphics.drawable.BitmapDrawable(c.getResources(),
                            org.lumirage.common.IconPack.sProviderIcons.get(e.getKey()));
                }
                final View[] self = new View[1];
                final String pkg = e.getKey(), name = e.getValue();
                self[0] = tile(c, row, ic, name, pkg.equals(cur), () -> {
                    pend(row, pkg, name, null, null);
                    select(row, self[0]);
                });
                self[0].setTag(0x4c750001, pkg);
                row.addView(self[0], itemLp(c));
            }
            col.addView(scrollRow(c, row), new LinearLayout.LayoutParams(-1, -2));
            addFitOptions(c, col, row);
            ViewGroup contentContainer = sheet.findViewById(id(c, "floating_sheet_content_container", "id"));
            View placeholder = style.findViewById(id(c, "icon_style_option_placeholder", "id"));
            int collapsed = dp(c, 150);
            if (placeholder != null) {
                placeholder.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                if (placeholder.getMeasuredHeight() > 0) collapsed = placeholder.getMeasuredHeight() + dp(c, 4);
            }
            collapsed = Math.max(dp(c, 96), collapsed - dp(c, 16));
            SheetScroll scroll = new SheetScroll(c);
            scroll.collapsed = collapsed;
            scroll.frozen = style;
            scroll.addView(col, new android.widget.FrameLayout.LayoutParams(-1, -2));
            LinearLayout wrap = new LinearLayout(c);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.addView(handle(c, scroll, contentContainer), new LinearLayout.LayoutParams(-1, dp(c, 36)));
            wrap.addView(scroll, new LinearLayout.LayoutParams(-1, collapsed));
            style.addView(wrap, at, new android.widget.FrameLayout.LayoutParams(-1, -2));
            final View fStyle = style;
            style.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                if (fStyle.getVisibility() != View.VISIBLE && scroll.getLayoutParams().height != scroll.collapsed) {
                    setSheetHeight(scroll, null, scroll.collapsed);
                }
            });
            sPackRow = new WeakReference<>(row);
            final LinearLayout fRow = row;
            row.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                if (sPending != null && !fRow.isShown()) {
                    sPending = null;
                    resetPackSelection(fRow);
                }
            });
        }

    }

    private static void putIconPack(Context c, String pkg, String label) {
        Bundle b = new Bundle();
        b.putString(Const.K_ICON_PACK, pkg);
        b.putString(Const.K_ICON_PACK_LABEL, label);
        try { c.getContentResolver().call(Const.CONFIG_URI, "putIconPack", null, b); }
        catch (Throwable t) { H.log("icon pack", t); }
    }

    private static void applyFont(Context c, String id) {
        try {
            Intent i = new Intent().setClassName(Const.PKG, Const.PKG + ".ui.FontApplyActivity");
            i.putExtra("font", id);
            i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
            c.startActivity(i);
        } catch (Throwable t) {
            H.log("font apply", t);
        }
    }

    private static void loadClock() {
        if (sClockDirty) return;
        sClockOn = Cfg.bool(Const.K_CLOCK_ON, false);
        sBias = Cfg.flt(Const.K_CLOCK_BX, 0.5f);
        sDy = Cfg.flt(Const.K_CLOCK_DY, 0f);
        sScale = Cfg.flt(Const.K_CLOCK_SCALE, 1f);
        sDateAlign = Cfg.str(Const.K_DATE_ALIGN, "start");
        applyPreview();
        Runnable r = sClockUiSync;
        if (r != null) r.run();
    }

    private static String sDateAlign = "start";
    private static WeakReference<org.lumirage.common.Segmented> sAlignSeg = new WeakReference<>(null);

    private static int alignIndex(float bias) {
        return bias < 0.005f ? 0 : bias > 0.995f ? 2 : Math.abs(bias - 0.5f) < 0.005f ? 1 : -1;
    }

    private static void saveClock(Context c) {
        Bundle b = new Bundle();
        b.putString(Const.K_CLOCK_ON, sClockOn ? "1" : "0");
        b.putString(Const.K_CLOCK_BX, String.valueOf(sBias));
        b.putString(Const.K_CLOCK_DY, String.valueOf(sDy));
        b.putString(Const.K_CLOCK_SCALE, String.valueOf(sScale));
        b.putString(Const.K_DATE_ALIGN, sDateAlign);
        try { c.getContentResolver().call(Const.CONFIG_URI, "putClock", null, b); }
        catch (Throwable t) { H.log("save clock", t); }
    }

    private static void injectClockSheet(View sheet) {
        final Context c = sheet.getContext();
        final ViewGroup size = sheet.findViewById(id(c, "clock_floating_sheet_size_content", "id"));
        H.log("clock sheet bind: size=" + (size == null ? "null" : size.getClass().getSimpleName()
                + " children=" + size.getChildCount() + " tagged=" + (size.findViewWithTag(TAG_PREFIX + "clock") != null)));
        if (size == null || size.findViewWithTag(TAG_PREFIX + "clock") != null) return;
        sSizeContent = new WeakReference<>(size);
        if (!Cfg.loaded()) Cfg.load(c.getApplicationContext());
        sClockOn = Cfg.bool(Const.K_CLOCK_ON, false);
        sBias = Cfg.flt(Const.K_CLOCK_BX, 0.5f);
        sDy = Cfg.flt(Const.K_CLOCK_DY, 0f);
        sScale = Cfg.flt(Const.K_CLOCK_SCALE, 1f);
        sDateAlign = Cfg.str(Const.K_DATE_ALIGN, "start");
        LayoutInflater inf = LayoutInflater.from(c);
        int rowLayout = id(c, "floating_sheet_clock_size_content", "layout");
        final int hpad = dimen(c, "floating_sheet_content_horizontal_padding", 20);

        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setTag(TAG_PREFIX + "clock");
        block.setId(View.generateViewId());

        View posRow = inf.inflate(rowLayout, block, false);
        posRow.setPadding(0, dp(c, 16), 0, 0);
        TextView pt = posRow.findViewById(id(c, "clock_style_clock_size_title", "id"));
        TextView pd = posRow.findViewById(id(c, "clock_style_clock_size_description", "id"));
        CompoundButton ps = posRow.findViewById(id(c, "clock_style_clock_size_switch", "id"));
        pt.setText(org.lumirage.common.L.t("Własne położenie", "Custom position"));
        pd.setText(org.lumirage.common.L.t("Przeciągnij zegar na podglądzie, aby ustawić go w dowolnym miejscu", "Drag the clock in the preview to place it anywhere"));
        ps.setChecked(sClockOn);
        ps.setOnCheckedChangeListener((b, on) -> {
            if (sSyncingClockUi) return;
            sClockOn = on;
            applyPreview();
            clockChanged(size);
        });
        block.addView(posRow);

        View sizeRow = inf.inflate(rowLayout, block, false);
        sizeRow.setPadding(0, dp(c, 16), 0, 0);
        TextView st = sizeRow.findViewById(id(c, "clock_style_clock_size_title", "id"));
        final TextView sd = sizeRow.findViewById(id(c, "clock_style_clock_size_description", "id"));
        View sw = sizeRow.findViewById(id(c, "clock_style_clock_size_switch", "id"));
        sw.setVisibility(View.GONE);
        st.setText(org.lumirage.common.L.t("Wielkość zegara", "Clock size"));
        sd.setText(Math.round(sScale * 100) + "%");
        block.addView(sizeRow);
        View slider = slider(c, sScale, v -> {
            sScale = v;
            if (!sClockOn) { sClockOn = true; ps.setChecked(true); }
            sd.setText(Math.round(sScale * 100) + "%");
            applyPreview();
        }, () -> clockChanged(size));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.leftMargin = slp.rightMargin = hpad - dp(c, 8);
        block.addView(slider, slp);

        String[] lcr = {org.lumirage.common.L.t("Do lewej", "Left"), org.lumirage.common.L.t("Na środku", "Centre"),
                org.lumirage.common.L.t("Do prawej", "Right")};
        final org.lumirage.common.Segmented clockSeg = new org.lumirage.common.Segmented(c, lcr, alignIndex(sBias), i -> {
            sBias = i == 0 ? 0f : i == 1 ? 0.5f : 1f;
            if (!sClockOn) { sClockOn = true; ps.setChecked(true); }
            applyPreview();
            clockChanged(size);
        });
        sAlignSeg = new WeakReference<>(clockSeg);
        addSegRow(c, inf, rowLayout, block, hpad, org.lumirage.common.L.t("Wyrównanie zegara", "Clock alignment"), clockSeg);
        final org.lumirage.common.Segmented dateSeg = new org.lumirage.common.Segmented(c, lcr,
                "center".equals(sDateAlign) ? 1 : "end".equals(sDateAlign) ? 2 : 0, i -> {
            sDateAlign = i == 0 ? "start" : i == 1 ? "center" : "end";
            if (!sClockOn) { sClockOn = true; ps.setChecked(true); }
            clockChanged(size);
        });
        addSegRow(c, inf, rowLayout, block, hpad, org.lumirage.common.L.t("Data względem zegara", "Date relative to the clock"), dateSeg);

        TextView reset = new TextView(c);
        reset.setText(org.lumirage.common.L.t("Przywróć domyślne położenie", "Restore default position"));
        int sub = id(c, "CustomizationOptionEntrySubtitleTextStyle", "style");
        if (sub != 0) reset.setTextAppearance(sub);
        int prim = id(c, "system_primary", "color");
        reset.setTextColor(prim != 0 ? c.getColor(prim) : Sys.primary(c));
        reset.setBackground(ripple(c));
        reset.setPadding(hpad, dp(c, 12), hpad, dp(c, 4));
        reset.setOnClickListener(v -> {
            sBias = 0.5f; sDy = 0f; sScale = 1f; sDateAlign = "start";
            clockSeg.setSelected(1);
            dateSeg.setSelected(0);
            sd.setText("100%");
            setSliderValue(slider, 1f);
            applyPreview();
            clockChanged(size);
        });
        block.addView(reset);

        int nativeH = 0;
        try {
            int wspec = View.MeasureSpec.makeMeasureSpec(Math.max(1, size.getWidth() > 0 ? size.getWidth()
                    : c.getResources().getDisplayMetrics().widthPixels), View.MeasureSpec.EXACTLY);
            size.measure(wspec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            nativeH = size.getMeasuredHeight();
        } catch (Throwable ignored) { }
        attachBelowDescription(c, size, block);
        wrapClockSheet(c, size, Math.max(dp(c, 140), nativeH + dp(c, 64)));
        H.log("clock sheet: block attached, nativeH=" + nativeH + " parent=" + block.getParent());
        sClockBlock = new WeakReference<>(block);
        sClockUiSync = () -> {
            sSyncingClockUi = true;
            ps.setChecked(sClockOn);
            sd.setText(Math.round(sScale * 100) + "%");
            setSliderValue(slider, sScale);
            clockSeg.setSelected(alignIndex(sBias));
            dateSeg.setSelected("center".equals(sDateAlign) ? 1 : "end".equals(sDateAlign) ? 2 : 0);
            sSyncingClockUi = false;
        };
        block.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (sClockDirty && !block.isShown()) {
                sClockDirty = false;
                loadClock();
                Runnable r = sClockUiSync;
                if (r != null) r.run();
            }
        });
        applyPreview();
    }

    // themepicker remembers the tab height, keep it same as ours
    private static void wrapClockSheet(Context c, final ViewGroup size, int collapsed) {
        if (!(size.getParent() instanceof ViewGroup)) return;
        final ViewGroup frame = (ViewGroup) size.getParent();
        int idx = frame.indexOfChild(size);
        frame.removeView(size);
        final SheetScroll scroll = new SheetScroll(c);
        scroll.collapsed = collapsed;
        scroll.addView(size, new android.widget.FrameLayout.LayoutParams(-1, -2));
        final LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setTag(TAG_PREFIX + "clockwrap");
        wrap.addView(handle(c, scroll, frame), new LinearLayout.LayoutParams(-1, dp(c, 36)));
        wrap.addView(scroll, new LinearLayout.LayoutParams(-1, collapsed));
        frame.addView(wrap, idx, new android.widget.FrameLayout.LayoutParams(-1, -2));
        final ClassLoader cl = size.getClass().getClassLoader();
        wrap.getViewTreeObserver().addOnPreDrawListener(() -> {
            try {
                int v = size.getVisibility();
                if (wrap.getVisibility() != v) wrap.setVisibility(v);
                if (v != View.VISIBLE) {
                    if (scroll.height() != scroll.collapsed) setSheetHeight(scroll, null, scroll.collapsed);
                    return true;
                }
                int want = dp(c, 36) + scroll.height();
                if (scroll.height() == scroll.collapsed) storeSizeHeight(cl, want);
                ViewGroup.LayoutParams flp = frame.getLayoutParams();
                if (flp.height > 0 && scroll.height() != scroll.collapsed && flp.height != want) {
                    flp.height = want;
                    frame.setLayoutParams(flp);
                }
            } catch (Throwable t) {
                H.log("clock sheet sync", t);
            }
            return true;
        });
    }

    private static void storeSizeHeight(ClassLoader cl, int h) throws Exception {
        Class<?> b = cl.loadClass("com.android.customization.picker.clock.ui.binder.ClockFloatingSheetBinder");
        java.lang.reflect.Field f = b.getDeclaredField("_clockFloatingSheetHeights");
        f.setAccessible(true);
        Object flow = f.get(null);
        Object cur = H.call(flow, "getValue");
        if (cur == null) return;
        Object old = H.call(cur, "getClockSizeContentHeight");
        if (old instanceof Integer && (Integer) old == h) return;
        Object nv = cur.getClass().getConstructor(Integer.class, Integer.class, Integer.class, Integer.class)
                .newInstance(H.call(cur, "getClockStyleContentHeight"), H.call(cur, "getClockColorContentHeight"),
                        h, H.call(cur, "getAxisPresetSliderHeight"));
        H.call(flow, "setValue", nv);
    }

    private static void addSegRow(Context c, LayoutInflater inf, int rowLayout, LinearLayout block, int hpad,
                                  String title, View seg) {
        View row = inf.inflate(rowLayout, block, false);
        row.setPadding(0, dp(c, 16), 0, 0);
        TextView t = row.findViewById(id(c, "clock_style_clock_size_title", "id"));
        View d = row.findViewById(id(c, "clock_style_clock_size_description", "id"));
        View sw = row.findViewById(id(c, "clock_style_clock_size_switch", "id"));
        if (t != null) t.setText(title);
        if (d != null) d.setVisibility(View.GONE);
        if (sw != null) sw.setVisibility(View.GONE);
        block.addView(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = hpad;
        lp.topMargin = dp(c, 12);
        block.addView(seg, lp);
    }

    private static boolean sClockDirty, sSyncingClockUi;
    private static WeakReference<View> sClockBlock = new WeakReference<>(null);
    private static Runnable sClockUiSync;

    private static void clockChanged(View anchor) {
        if (sSyncingClockUi) return;
        sClockDirty = true;
        refreshApply(anchor);
    }

    private static boolean clockPendingVisible() {
        View b = sClockBlock.get();
        return sClockDirty && b != null && b.isShown();
    }

    private static void setSliderValue(View slider, float scale) {
        try {
            float v = Math.max(50f, Math.min(160f, Math.round(scale * 20) * 5f));
            slider.getClass().getMethod("setValue", float.class).invoke(slider, v);
        } catch (Throwable ignored) {
        }
    }

    private static void attachBelowDescription(Context c, ViewGroup size, View block) {
        try {
            ClassLoader cl = size.getClass().getClassLoader();
            Class<?> lpCls = cl.loadClass("androidx.constraintlayout.widget.ConstraintLayout$LayoutParams");
            Object lp = lpCls.getConstructor(int.class, int.class).newInstance(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            View desc = size.findViewById(id(c, "clock_style_clock_size_description", "id"));
            lpCls.getField("topToBottom").setInt(lp, desc.getId());
            lpCls.getField("startToStart").setInt(lp, 0);
            lpCls.getField("endToEnd").setInt(lp, 0);
            lpCls.getField("bottomToBottom").setInt(lp, 0);
            Object dlp = desc.getLayoutParams();
            lpCls.getField("bottomToBottom").setInt(dlp, -1);
            lpCls.getField("bottomToTop").setInt(dlp, block.getId());
            desc.setLayoutParams((ViewGroup.LayoutParams) dlp);
            size.addView(block, (ViewGroup.LayoutParams) lp);
        } catch (Throwable t) {
            H.log("clock sheet layout", t);
            size.addView(block);
        }
    }

    interface FloatCb { void on(float v); }

    private static View slider(Context c, float value, final FloatCb onChange, final Runnable onStop) {
        try {
            ClassLoader cl = c.getClassLoader();
            Class<?> sc = cl.loadClass("com.google.android.material.slider.Slider");
            Object s = null;
            int lay = id(c, "floating_sheet_clock_color_content", "layout");
            if (lay != 0) {
                View tmp = LayoutInflater.from(c).inflate(lay, null, false);
                View sl = tmp.findViewById(id(c, "clock_color_slider", "id"));
                if (sl != null) {
                    ((ViewGroup) sl.getParent()).removeView(sl);
                    sl.setContentDescription(org.lumirage.common.L.t("Wielkość zegara", "Clock size"));
                    s = sl;
                }
            }
            if (s == null) s = sc.getConstructor(Context.class).newInstance(c);
            sc.getMethod("setValueFrom", float.class).invoke(s, 50f);
            sc.getMethod("setValueTo", float.class).invoke(s, 160f);
            sc.getMethod("setStepSize", float.class).invoke(s, 5f);
            sc.getMethod("setValue", float.class).invoke(s, Math.max(50f, Math.min(160f, Math.round(value * 20) * 5f)));
            for (Method m : sc.getMethods()) {
                if (m.getParameterTypes().length != 1 || !m.getParameterTypes()[0].isInterface()) continue;
                final Class<?> iface = m.getParameterTypes()[0];
                if (m.getName().equals("addOnChangeListener")) {
                    m.invoke(s, Proxy.newProxyInstance(cl, new Class<?>[] {iface}, (px, method, args) -> {
                        if ("onValueChange".equals(method.getName())) onChange.on(((Float) args[1]) / 100f);
                        return defaultReturn(method, px, args);
                    }));
                } else if (m.getName().equals("addOnSliderTouchListener")) {
                    m.invoke(s, Proxy.newProxyInstance(cl, new Class<?>[] {iface}, (px, method, args) -> {
                        if ("onStopTrackingTouch".equals(method.getName())) onStop.run();
                        return defaultReturn(method, px, args);
                    }));
                }
            }
            return (View) s;
        } catch (Throwable t) {
            H.log("material slider unavailable", t);
            SeekBar sb = new SeekBar(c);
            sb.setMax(110);
            sb.setProgress(Math.round(value * 100) - 50);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean u) { onChange.on((p + 50) / 100f); }
                @Override public void onStartTrackingTouch(SeekBar s) { }
                @Override public void onStopTrackingTouch(SeekBar s) { onStop.run(); }
            });
            return sb;
        }
    }

    private static Object defaultReturn(Method m, Object proxy, Object[] args) {
        switch (m.getName()) {
            case "hashCode": return System.identityHashCode(proxy);
            case "equals": return proxy == args[0];
            case "toString": return "LumirageListener";
            default: return null;
        }
    }

    private static void bindPreview(final ViewGroup host, View delegate) {
        sClockHost = new WeakReference<>(host);
        host.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> applyPreview());
        host.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (sClockHost.get() == host) {
                try { applyPreview(); } catch (Throwable ignored) { }
            }
            return true;
        });
        host.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View p, View child) { host.post(ThemePickerHooks::applyPreview); }
            @Override public void onChildViewRemoved(View p, View child) { }
        });
        View target = delegate != null ? delegate : host;
        target.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0, b0, d0;
            boolean dragging;

            @Override public boolean onTouch(View v, MotionEvent e) {
                View size = sSizeContent.get();
                if (!sClockOn || size == null || !size.isShown()) return false;
                Rect vis = new Rect();
                if (!host.getGlobalVisibleRect(vis) || vis.width() == 0) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getRawX(); y0 = e.getRawY(); b0 = sBias; d0 = sDy;
                        dragging = true;
                        sSnapped = Math.abs(sBias - 0.5f) < 0.001f;
                        guide(host, true, sSnapped);
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (!dragging) return false;
                        View ch = previewClock(host);
                        if (ch == null) return true;
                        float k = host.getWidth() / (float) vis.width();
                        float sc = org.lumirage.common.ClockMath.clamp(sScale, org.lumirage.common.ClockMath.SCALE_MIN,
                                org.lumirage.common.ClockMath.SCALE_MAX);
                        float travel = org.lumirage.common.ClockMath.travel(host.getWidth(), ch.getLeft(), ch.getWidth(),
                                isSmall(host, ch), sc);
                        float raw = clamp(b0 + (e.getRawX() - x0) * k / travel, 0f, 1f);
                        float snapRange = 16 * host.getResources().getDisplayMetrics().density / Math.max(1f, travel);
                        boolean snapped = Math.abs(raw - 0.5f) < snapRange;
                        sBias = snapped ? 0.5f : raw;
                        if (snapped != sSnapped) {
                            sSnapped = snapped;
                            if (snapped) v.performHapticFeedback(android.view.HapticFeedbackConstants.SEGMENT_TICK);
                        }
                        guide(host, true, snapped);
                        org.lumirage.common.Segmented seg = sAlignSeg.get();
                        if (seg != null) seg.setSelected(alignIndex(sBias));
                        sDy = clamp(d0 + (e.getRawY() - y0) * k / org.lumirage.common.ClockMath.screenHeight(host.getWidth()),
                                org.lumirage.common.ClockMath.DY_MIN, org.lumirage.common.ClockMath.DY_MAX);
                        applyPreview();
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) clockChanged(v);
                        dragging = false;
                        guide(host, false, false);
                        return true;
                    default:
                        return true;
                }
            }
        });
        applyPreview();
    }

    private static boolean sSnapped;
    private static android.graphics.drawable.GradientDrawable sGuide;
    private static ViewGroup sGuideHost;

    private static void guide(ViewGroup host, boolean show, boolean snapped) {
        if (sGuide == null || sGuideHost != host) {
            if (sGuide != null && sGuideHost != null) sGuideHost.getOverlay().remove(sGuide);
            sGuide = new android.graphics.drawable.GradientDrawable();
            sGuide.setCornerRadius(dp(host.getContext(), 2));
            sGuideHost = host;
            host.getOverlay().add(sGuide);
        }
        Context c = host.getContext();
        int w = host.getWidth(), h = host.getHeight();
        int half = dp(c, snapped ? 2 : 1);
        sGuide.setBounds(w / 2 - half, dp(c, 8), w / 2 + half, h - dp(c, 8));
        int prim = id(c, "system_primary", "color");
        int col = snapped ? (prim != 0 ? c.getColor(prim) : Sys.primary(c)) : 0x99FFFFFF;
        sGuide.setColor(col);
        sGuide.setAlpha(show ? 255 : 0);
        host.invalidate();
    }

    private static View previewClock(ViewGroup host) {
        View best = null;
        for (int i = 0; i < host.getChildCount(); i++) {
            View ch = host.getChildAt(i);
            if (ch.getVisibility() != View.VISIBLE || ch.getWidth() == 0 || ch.getAlpha() < 0.01f) continue;
            if (best == null || ch.getHeight() > best.getHeight()) best = ch;
        }
        return best;
    }

    private static boolean isSmall(ViewGroup host, View ch) {
        return ch.getHeight() < org.lumirage.common.ClockMath.screenHeight(host.getWidth()) * 0.08f;
    }

    private static void applyPreview() {
        ViewGroup host = sClockHost.get();
        if (host == null) return;
        int w = host.getWidth();
        if (w == 0) return;
        for (int i = 0; i < host.getChildCount(); i++) {
            View ch = host.getChildAt(i);
            if (!sClockOn) {
                if (ch.getTranslationX() != 0) ch.setTranslationX(0);
                if (ch.getTranslationY() != 0) ch.setTranslationY(0);
                if (ch.getScaleX() != 1) ch.setScaleX(1);
                if (ch.getScaleY() != 1) ch.setScaleY(1);
                continue;
            }
            float sc = org.lumirage.common.ClockMath.clamp(sScale, org.lumirage.common.ClockMath.SCALE_MIN,
                    org.lumirage.common.ClockMath.SCALE_MAX);
            float[] t = org.lumirage.common.ClockMath.translation(w, ch.getLeft(), ch.getWidth(), isSmall(host, ch),
                    sBias, sDy, sc);
            if (ch.getPivotX() != 0) ch.setPivotX(0);
            if (ch.getPivotY() != 0) ch.setPivotY(0);
            if (ch.getTranslationX() != t[0]) ch.setTranslationX(t[0]);
            if (ch.getTranslationY() != t[1]) ch.setTranslationY(t[1]);
            if (ch.getScaleX() != sc) ch.setScaleX(sc);
            if (ch.getScaleY() != sc) ch.setScaleY(sc);
        }
    }

    private static final java.util.Set<String> SURFACES = new java.util.HashSet<>(java.util.Arrays.asList(
            "background", "surface", "surface_dim", "surface_bright", "surface_container_lowest",
            "surface_container_low", "surface_container", "surface_container_high", "surface_container_highest"));

    private static Integer systemSurface(Object dynamicColor, Object scheme) {
        Object n = H.get(dynamicColor, "name");
        if (!(n instanceof String) || !SURFACES.contains(n) || scheme == null) return null;
        Object dark = H.get(scheme, "isDark");
        if (!(dark instanceof Boolean)) return null;
        Context app = app();
        Integer black = (Boolean) dark ? pureBlack(app, n) : null;
        if (black != null) return black;
        // getSystem() has no overlays in it
        Resources sys = app != null ? app.getResources() : Resources.getSystem();
        String name = "surface".equals(n) ? "surface" : (String) n;
        int id = sys.getIdentifier("system_" + name + ((Boolean) dark ? "_dark" : "_light"), "color", "android");
        if (id == 0 && "surface".equals(n)) id = sys.getIdentifier("system_background" + ((Boolean) dark ? "_dark" : "_light"), "color", "android");
        return id != 0 ? sys.getColor(id, null) : null;
    }

    private static Context app() {
        return (Context) H.callStatic(H.cls("android.app.ActivityThread", null), "currentApplication");
    }

    private static long sBlackAt;
    private static boolean sBlack;

    private static Integer pureBlack(Context c, Object name) {
        if (c == null || !(name instanceof String)) return null;
        long now = android.os.SystemClock.uptimeMillis();
        if (sBlackAt == 0 || now - sBlackAt > 1000) {
            Object v = H.callStatic(H.cls("lineageos.providers.LineageSettings$Secure", c.getClassLoader()), "getInt",
                    c.getContentResolver(), "berry_black_theme", 0);
            boolean on = Integer.valueOf(1).equals(v);
            if (sBlackAt == 0 || on != sBlack) H.log("picker pure black: " + on);
            sBlack = on;
            sBlackAt = now;
        }
        if (!sBlack) return null;
        switch ((String) name) {
            case "background": case "surface": case "surface_dim": case "surface_container_lowest":
            case "surface_container_low": case "surface_container": return Color.BLACK;
            case "surface_bright": return 0xFF171717; // same as cards in settings
            default: return null;
        }
    }

    private static View fontEntry(LinearLayout container) {
        try {
            final Context c = container.getContext();
            int layout = id(c, "customization_option_entry_app_icons", "layout");
            View e = LayoutInflater.from(c).inflate(layout, container, false);
            e.setTag(TAG_PREFIX + "font_entry");
            TextView title = e.findViewById(id(c, "option_entry_title", "id"));
            TextView desc = e.findViewById(id(c, "option_entry_description", "id"));
            ImageView icon = e.findViewById(id(c, "option_entry_icon", "id"));
            if (title != null) title.setText(org.lumirage.common.L.t("Czcionka", "Font"));
            if (desc != null) desc.setText(Cfg.str(Const.K_FONT_LABEL, org.lumirage.common.L.t("Domyślna", "Default")));
            if (icon != null) {
                Context mod = module(c);
                int fg = title != null ? title.getCurrentTextColor() : Color.WHITE;
                Fonts.Font cur = null;
                for (Fonts.Font f : Fonts.ALL) if (f.id.equals(Cfg.str(Const.K_FONT, "default"))) cur = f;
                android.graphics.Typeface tf = mod != null && cur != null ? Fonts.typeface(mod, cur) : android.graphics.Typeface.DEFAULT;
                icon.setImageDrawable(new TextDrawable("Aa", tf, fg));
            }
            e.setOnClickListener(v -> open(c, "FontActivity"));
            return e;
        } catch (Throwable t) {
            H.log("font entry", t);
            return null;
        }
    }

    private static final class Pending {
        String pkg, label, shape, mask;
    }
    private static Pending sPending;
    private static WeakReference<LinearLayout> sPackRow = new WeakReference<>(null);
    private static Object sNativeApplyState;

    private static void pend(View anchor, String pkg, String label, String shape, String mask) {
        Pending p = sPending != null ? sPending : new Pending();
        if (pkg != null) { p.pkg = pkg; p.label = label; }
        if (shape != null) p.shape = shape;
        if (mask != null) p.mask = mask;
        if (p.pkg != null && p.pkg.equals(Cfg.str(Const.K_ICON_PACK, ""))) { p.pkg = null; p.label = null; }
        if (p.shape != null && p.shape.equals(Cfg.str(Const.K_ICON_SHAPE, "crop"))) p.shape = null;
        if (p.mask != null && p.mask.equals(Cfg.bool(Const.K_ICON_MASK, true) ? "1" : "0")) p.mask = null;
        sPending = p.pkg == null && p.shape == null && p.mask == null ? null : p;
        refreshApply(anchor);
    }

    private static boolean pendingVisible() {
        LinearLayout row = sPackRow.get();
        return (sPending != null && row != null && row.isShown()) || clockPendingVisible();
    }

    private static View findApply(View root) {
        if (root == null) return null;
        if (root.getClass().getName().endsWith(".ApplyButton")) return root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findApply(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    private static Object applyState(ClassLoader cl, String name) {
        Class<?> st = H.cls("com.android.wallpaper.picker.customization.ui.view.ApplyButton$ApplyButtonState", cl);
        return st != null ? H.get(st, name) : null;
    }

    private static void refreshApply(View anchor) {
        View btn = findApply(anchor.getRootView());
        if (btn == null) return;
        Context c = btn.getContext();
        if (pendingVisible()) {
            sInternalState = true;
            try { H.call(btn, "setApplyButtonState", applyState(btn.getClass().getClassLoader(), "APPLY_BUTTON_ENABLED")); }
            finally { sInternalState = false; }
            int prim = id(c, "system_primary", "color"), onPrim = id(c, "system_on_primary", "color");
            if (prim != 0) H.call(btn, "setApplyButtonBackgroundColor", c.getColor(prim));
            if (onPrim != 0) H.call(btn, "setApplyButtonTextColor", c.getColor(onPrim));
        } else if (sNativeApplyState != null) {
            sInternalState = true;
            try { H.call(btn, "setApplyButtonState", sNativeApplyState); }
            finally { sInternalState = false; }
        }
    }

    private static void commitPending(Context c) {
        Pending p = sPending;
        sPending = null;
        if (p == null) return;
        Bundle b = new Bundle();
        if (p.pkg != null) { b.putString(Const.K_ICON_PACK, p.pkg); b.putString(Const.K_ICON_PACK_LABEL, p.label); }
        if (p.shape != null) b.putString(Const.K_ICON_SHAPE, p.shape);
        if (p.mask != null) b.putString(Const.K_ICON_MASK, p.mask);
        try { c.getContentResolver().call(Const.CONFIG_URI, "putIconPack", null, b); }
        catch (Throwable t) { H.log("icon pack", t); }
    }

    private static void resetPackSelection(LinearLayout row) {
        String cur = Cfg.str(Const.K_ICON_PACK, "");
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            Object pkg = v.getTag(0x4c750001);
            Object bg = v.getTag();
            if (bg != null && pkg instanceof String) H.call(bg, "setProgress", cur.equals(pkg) ? 1f : 0f);
        }
    }

    private static void hookApply(ClassLoader cl) {
        Class<?> ab = H.cls("com.android.wallpaper.picker.customization.ui.view.ApplyButton", cl);
        if (ab == null) return;
        H.hookAll(ab, "setApplyButtonState", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (sInternalState) return;
                sNativeApplyState = p.args[0];
                if (pendingVisible() && p.args[0] != null && "APPLY_BUTTON_DISABLED".equals(p.args[0].toString())) {
                    p.args[0] = applyState(cl, "APPLY_BUTTON_ENABLED");
                    ((View) p.thisObject).post(() -> refreshApply((View) p.thisObject));
                }
            }
        });
        H.hookAll(View.class, "performClick", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (!ab.isInstance(p.thisObject) || !pendingVisible()) return;
                View btn = (View) p.thisObject;
                boolean nativeHasChanges = sNativeApplyState != null && "APPLY_BUTTON_ENABLED".equals(sNativeApplyState.toString());
                if (clockPendingVisible()) {
                    sClockDirty = false;
                    saveClock(btn.getContext());
                }
                LinearLayout packRow = sPackRow.get();
                if (sPending != null && packRow != null && packRow.isShown()) commitPending(btn.getContext());
                if (!nativeHasChanges) {
                    p.setResult(true);
                    Context c = btn.getContext();
                    while (c instanceof android.content.ContextWrapper && !(c instanceof android.app.Activity)) {
                        c = ((android.content.ContextWrapper) c).getBaseContext();
                    }
                    if (c instanceof android.app.Activity) {
                        final android.app.Activity act = (android.app.Activity) c;
                        btn.post(() -> {
                            Object d = H.call(act, "getOnBackPressedDispatcher");
                            if (d != null) H.call(d, "onBackPressed"); else act.onBackPressed();
                        });
                    }
                }
            }
        });
    }
    private static boolean sInternalState;

    private static void addFitOptions(final Context c, LinearLayout col, final LinearLayout anchor) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, 20);
        lp.bottomMargin = dp(c, 12);
        col.addView(label(c, org.lumirage.common.L.t("Dopasowanie ikon z paczki", "Icon pack fit")), lp);
        final LinearLayout fit = new LinearLayout(c);
        int fg = c.getColor(id(c, "system_on_surface_variant", "color") != 0 ? id(c, "system_on_surface_variant", "color")
                : android.R.color.system_on_surface_variant_dark);
        String shape = Cfg.str(Const.K_ICON_SHAPE, "crop");
        GradientDrawable sq = new GradientDrawable();
        sq.setColor(fg);
        sq.setCornerRadius(dp(c, 14));
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(fg);
        android.graphics.drawable.InsetDrawable small = new android.graphics.drawable.InsetDrawable(dot, dp(c, 8));
        final View[] a = new View[2];
        a[0] = tile(c, fit, sq, org.lumirage.common.L.t("Dopasuj do kształtu", "Fit to shape"), "crop".equals(shape), () -> { pend(anchor, null, null, "crop", null); select(fit, a[0]); });
        a[1] = tile(c, fit, small, org.lumirage.common.L.t("Oryginalne", "Original"), "original".equals(shape), () -> { pend(anchor, null, null, "original", null); select(fit, a[1]); });
        fit.addView(a[0], itemLp(c));
        fit.addView(a[1], itemLp(c));
        col.addView(scrollRow(c, fit), new LinearLayout.LayoutParams(-1, -2));

        View sw = LayoutInflater.from(c).inflate(id(c, "floating_sheet_clock_size_content", "layout"), col, false);
        TextView t = sw.findViewById(id(c, "clock_style_clock_size_title", "id"));
        TextView d = sw.findViewById(id(c, "clock_style_clock_size_description", "id"));
        CompoundButton toggle = sw.findViewById(id(c, "clock_style_clock_size_switch", "id"));
        t.setText(org.lumirage.common.L.t("Dopasuj ikony spoza paczki", "Theme icons missing from the pack"));
        d.setText(org.lumirage.common.L.t("Aplikacje bez ikony w paczce dostaną jej tło lub maskę", "Apps without a pack icon get its background or mask"));
        toggle.setChecked(Cfg.bool(Const.K_ICON_MASK, true));
        toggle.setOnCheckedChangeListener((b, on) -> pend(anchor, null, null, null, on ? "1" : "0"));
        sw.setPadding(0, dp(c, 8), 0, 0);
        col.addView(sw, new LinearLayout.LayoutParams(-1, -2));
    }

    private static Drawable ripple(Context c) {
        android.util.TypedValue tv = new android.util.TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        try { return c.getDrawable(tv.resourceId); } catch (Throwable t) { return null; }
    }

    // drag expands the sheet first, scrolls after that
    static final class SheetScroll extends android.widget.ScrollView {
        ViewGroup container;
        int collapsed;
        View frozen;
        private final int mSlop;
        private float mDownY, mDownX;
        private boolean mResizing;
        private int mH0;
        private android.view.VelocityTracker mVt;
        private android.animation.ValueAnimator mAnim;

        SheetScroll(Context c) {
            super(c);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setClipToPadding(false);
            mSlop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        int height() { return getLayoutParams().height; }
        float downY() { return mDownY; }

        void begin(float rawY) {
            if (mAnim != null) mAnim.cancel();
            mDownY = rawY;
            mH0 = height();
            if (mVt != null) mVt.recycle();
            mVt = android.view.VelocityTracker.obtain();
        }

        void drag(MotionEvent e) {
            if (mVt != null) mVt.addMovement(e);
            setSheetHeight(this, container, Math.round(mH0 + (mDownY - e.getRawY())));
        }

        void settle(MotionEvent e, boolean toggle) {
            float vel = 0;
            if (mVt != null) { mVt.addMovement(e); mVt.computeCurrentVelocity(1000); vel = mVt.getYVelocity(); mVt.recycle(); mVt = null; }
            int lo = collapsed, hi = expandedHeight(this), cur = height();
            if (toggle) vel = cur > lo ? 1000 : -1000;
            int target = Math.abs(vel) > 500 ? (vel < 0 ? hi : lo) : (cur - lo > (hi - lo) / 2 ? hi : lo);
            animateTo(target);
        }

        void animateTo(int target) {
            if (mAnim != null) mAnim.cancel();
            int cur = height();
            if (cur == target) return;
            mAnim = android.animation.ValueAnimator.ofInt(cur, target);
            mAnim.setDuration(300);
            mAnim.setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f));
            mAnim.addUpdateListener(an -> setSheetHeight(this, container, (Integer) an.getAnimatedValue()));
            mAnim.start();
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mDownX = e.getRawX();
                begin(e.getRawY());
                mResizing = false;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            return super.dispatchTouchEvent(e);
        }

        private boolean wantsResize(MotionEvent e) {
            float dy = e.getRawY() - mDownY, dx = e.getRawX() - mDownX;
            if (Math.abs(dy) < mSlop || Math.abs(dy) < Math.abs(dx)) return false;
            boolean expanded = height() >= expandedHeight(this) - 1;
            if (dy < 0) return !expanded;
            return getScrollY() == 0 && height() > collapsed;
        }

        private void startResize(MotionEvent e) {
            mResizing = true;
            mDownY = e.getRawY();
            mH0 = height();
            if (mVt == null) mVt = android.view.VelocityTracker.obtain();
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !mResizing && wantsResize(e)) {
                startResize(e);
                return true;
            }
            return mResizing || super.onInterceptTouchEvent(e);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (!mResizing && a == MotionEvent.ACTION_MOVE && wantsResize(e)) startResize(e);
            if (mResizing) {
                if (a == MotionEvent.ACTION_MOVE) drag(e);
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { settle(e, false); mResizing = false; }
                return true;
            }
            return super.onTouchEvent(e);
        }
    }

    private static int expandedHeight(SheetScroll scroll) {
        View child = scroll.getChildCount() > 0 ? scroll.getChildAt(0) : null;
        return Math.max(scroll.collapsed, child != null ? child.getHeight() : 0);
    }

    private static void setSheetHeight(SheetScroll scroll, ViewGroup container, int h) {
        ViewGroup.LayoutParams lp = scroll.getLayoutParams();
        int old = lp.height;
        h = Math.max(scroll.collapsed, Math.min(h, expandedHeight(scroll)));
        if (h == old) return;
        int delta = h - old;
        lp.height = h;
        scroll.setLayoutParams(lp);
        View style = scroll.frozen;
        if (style != null) {
            ViewGroup.LayoutParams slp = style.getLayoutParams();
            if (slp.height > 0) { slp.height += delta; style.setLayoutParams(slp); }
        }
        if (container != null) {
            ViewGroup.LayoutParams clp = container.getLayoutParams();
            if (clp.height > 0) { clp.height += delta; container.setLayoutParams(clp); }
        }
    }

    static final class RowScroll extends HorizontalScrollView {
        private float mX, mY;
        private final int mSlop;
        RowScroll(Context c) {
            super(c);
            mSlop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
            setOverScrollMode(OVER_SCROLL_NEVER);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mX = e.getX(); mY = e.getY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(e.getX() - mX), dy = Math.abs(e.getY() - mY);
                    if (dy > mSlop && dy > dx) getParent().requestDisallowInterceptTouchEvent(false);
                    break;
            }
            return super.dispatchTouchEvent(e);
        }
    }

    private static View handle(final Context c, final SheetScroll scroll, final ViewGroup container) {
        scroll.container = container;
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        final View pill = new View(c);
        GradientDrawable g = new GradientDrawable();
        int osv = id(c, "system_on_surface_variant", "color");
        g.setColor(osv != 0 ? c.getColor(osv) : 0xff8a9297);
        g.setCornerRadius(dp(c, 2));
        pill.setBackground(g);
        pill.setAlpha(0.6f);
        f.addView(pill, new android.widget.FrameLayout.LayoutParams(dp(c, 32), dp(c, 4), Gravity.CENTER));
        f.setContentDescription(org.lumirage.common.L.t("Uchwyt arkusza", "Sheet handle"));
        f.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    scroll.begin(e.getRawY());
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    pill.animate().scaleX(1.25f).alpha(1f).setDuration(120).start();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    scroll.drag(e);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    pill.animate().scaleX(1f).alpha(0.6f).setDuration(160).start();
                    scroll.settle(e, e.getActionMasked() == MotionEvent.ACTION_UP
                            && Math.abs(e.getRawY() - scroll.downY()) < dp(c, 6));
                    return true;
            }
            return false;
        });
        return f;
    }

    private static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }

    @SuppressWarnings("unused")
    private static Resources res(Context c) { return c.getResources(); }
}
