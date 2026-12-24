package org.lumirage.hook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

// qs panel made from the stock compose parts (TileGrid, brightness, footer), los strips googles overlay
final class QsOverlay extends FrameLayout {
    private static File sFailFile;

    static void initFailSafe(File deDir) {
        sFailFile = new File(deDir, "lumirage_qs_overlay");
        // new build = reset the crash counter
        File ver = new File(deDir, "lumirage_qs_overlay_build");
        try {
            String have = ver.exists() ? new String(java.nio.file.Files.readAllBytes(ver.toPath()), StandardCharsets.UTF_8).trim() : "";
            if (!org.lumirage.Const.BUILD.equals(have)) {
                setFailCount(0);
                new File(deDir, "lumirage_qs_overlay_shown").delete();
                try (FileOutputStream o = new FileOutputStream(ver)) { o.write(org.lumirage.Const.BUILD.getBytes(StandardCharsets.UTF_8)); }
            }
        } catch (Throwable ignored) { }
        File marker = new File(deDir, "lumirage_qs_overlay_shown");
        sShownFile = marker;
        if (marker.exists()) {
            marker.delete();
            setFailCount(failCount() + 1);
        }
    }

    private static File sShownFile;

    private static void markShown(boolean on) {
        if (sShownFile == null) return;
        try {
            if (on) new FileOutputStream(sShownFile).close();
            else sShownFile.delete();
        } catch (Throwable ignored) {
        }
    }

    // sysui died 2x with the overlay open, stay on legacy qs
    static boolean disabledByCrashes() {
        return failCount() >= 2;
    }

    static int failCount() {
        try {
            if (sFailFile == null || !sFailFile.exists()) return 0;
            byte[] b = java.nio.file.Files.readAllBytes(sFailFile.toPath());
            return Integer.parseInt(new String(b, StandardCharsets.UTF_8).trim());
        } catch (Throwable t) {
            return 0;
        }
    }

    static void setFailCount(int n) {
        if (sFailFile == null) return;
        try (FileOutputStream o = new FileOutputStream(sFailFile)) {
            o.write(String.valueOf(n).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    private static Method find(Class<?> c, String name, int argc) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == argc) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        for (Method m : c.getMethods()) {
            if (m.getName().equals(name) && m.getParameterTypes().length == argc) return m;
        }
        throw new IllegalStateException("missing " + c.getName() + "." + name + "/" + argc);
    }

    private static Object staticField(Class<?> c, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    private static Object field(Object o, String name) throws Exception {
        for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(o.getClass().getName() + "." + name);
    }

    interface Body { void render(Object composer, Object[] args) throws Throwable; }

    private Object fn(int arity, Body body) {
        Class<?> itf = mFn[arity];
        InvocationHandler h = (proxy, m, a) -> {
            String n = m.getName();
            if (n.equals("invoke")) {
                Object composer = null;
                if (a != null) for (Object x : a) if (x != null && mComposer.isInstance(x)) composer = x;
                body.render(composer, a);
                return mUnit;
            }
            if (n.equals("hashCode")) return System.identityHashCode(proxy);
            if (n.equals("equals")) return proxy == a[0];
            if (n.equals("toString")) return "Lumirage$Fn" + arity;
            return null;
        };
        return Proxy.newProxyInstance(mCl, new Class<?>[]{itf}, h);
    }

    private Object lambda(int key, Object fn) throws Throwable {
        return mComposableLambdaInstance.invoke(null, key, true, fn);
    }

    private static Object call(Method m, Object recv, Object... a) throws Throwable {
        try {
            return m.invoke(recv, a);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private final ClassLoader mCl;
    private final Class<?>[] mFn = new Class<?>[4];
    private final Class<?> mComposer;
    private final Object mUnit;
    private final Method mComposableLambdaInstance;
    private final Method mPlatformTheme, mQsTheme, mDark;
    private final Method mFooter, mBrightness, mTileGrid;
    private final Method mStl, mRememberStl, mScene;
    private final Method mFillMaxWidth;
    private final Constructor<?> mContainerColors;
    private final Object mModifier, mSceneKey, mEmptyTransitions;
    private Object mFooterVm;
    private final Object mBrightnessVm, mTileVm;
    private final boolean mToolbar;
    private final Object mStarter;
    private LinearLayout mToolbarLeft;
    private View mEditBtn;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();
    private final LinearLayout mColumn;
    private float mBottom;
    private float mRadius;
    private int mPanelColor;
    private int mTop;
    private boolean mShown;
    private final Runnable mHealthy = () -> { markShown(false); setFailCount(0); };

    QsOverlay(Context ctx, ClassLoader cl, Object qsFragment) throws Throwable {
        super(ctx);
        mCl = cl;
        mFn[0] = cl.loadClass("kotlin.jvm.functions.Function0");
        mFn[1] = cl.loadClass("kotlin.jvm.functions.Function1");
        mFn[2] = cl.loadClass("kotlin.jvm.functions.Function2");
        mFn[3] = cl.loadClass("kotlin.jvm.functions.Function3");
        mComposer = cl.loadClass("androidx.compose.runtime.Composer");
        mUnit = staticField(cl.loadClass("kotlin.Unit"), "INSTANCE");

        mComposableLambdaInstance = find(cl.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt"), "composableLambdaInstance", 3);
        mPlatformTheme = find(cl.loadClass("com.android.compose.theme.PlatformThemeKt"), "PlatformTheme", 5);
        mQsTheme = find(cl.loadClass("com.android.systemui.qs.ui.composable.QuickSettingsThemeKt"), "QuickSettingsTheme", 3);
        mDark = find(cl.loadClass("androidx.compose.foundation.DarkThemeKt"), "isSystemInDarkTheme", 1);
        mFooter = find(cl.loadClass("com.android.systemui.qs.footer.ui.compose.FooterActionsKt"), "FooterActions", 4);
        mBrightness = find(cl.loadClass("com.android.systemui.brightness.ui.compose.BrightnessSliderKt"), "BrightnessSliderContainer", 7);
        mTileGrid = find(cl.loadClass("com.android.systemui.qs.panels.ui.compose.TileGridKt"), "TileGrid", 6);
        mStl = find(cl.loadClass("com.android.compose.animation.scene.SceneTransitionLayoutKt"), "SceneTransitionLayout", 10);
        mRememberStl = find(cl.loadClass("com.android.compose.animation.scene.SceneTransitionLayoutStateKt"), "rememberMutableSceneTransitionLayoutState", 8);
        mScene = find(cl.loadClass("com.android.compose.animation.scene.SceneTransitionLayoutScope"), "scene$default", 5);
        mFillMaxWidth = find(cl.loadClass("androidx.compose.foundation.layout.SizeKt"), "fillMaxWidth$default", 4);
        mContainerColors = cl.loadClass("com.android.systemui.brightness.ui.compose.ContainerColors").getDeclaredConstructor(long.class, long.class);
        mContainerColors.setAccessible(true);
        mModifier = staticField(cl.loadClass("androidx.compose.ui.Modifier"), "Companion");
        mSceneKey = staticField(cl.loadClass("com.android.systemui.qs.composefragment.SceneKeys"), "QuickSettings");
        mEmptyTransitions = staticField(cl.loadClass("com.android.compose.animation.scene.SceneTransitions"), "Empty");

        Object vm = field(qsFragment, "viewModel");
        Object container = field(vm, "containerViewModel");
        Object footerVm = field(vm, "footerActionsViewModel");
        Object toolbarVm = footerVm, starter = null;
        try {
            starter = settingsStarter(footerVm);
            toolbarVm = withoutSettings(cl, footerVm);
            H.log("qs toolbar ready (starter=" + (starter != null) + ")");
        } catch (Throwable t) {
            H.log("qs toolbar", t);
            toolbarVm = footerVm;
        }
        mFooterVm = toolbarVm;
        // no tile squishing
        try {
            Object si = field(vm, "squishinessInteractor");
            Class<?> rsf = cl.loadClass("kotlinx.coroutines.flow.ReadonlyStateFlow");
            Object msf = find(cl.loadClass("kotlinx.coroutines.flow.StateFlowKt"), "MutableStateFlow", 1).invoke(null, 1f);
            Object one = null;
            for (Constructor<?> k : rsf.getDeclaredConstructors()) {
                if (k.getParameterTypes().length == 1) { k.setAccessible(true); one = k.newInstance(msf); break; }
            }
            if (one != null) {
                Field f = si.getClass().getDeclaredField("squishiness");
                f.setAccessible(true);
                f.set(si, one);
            }
        } catch (Throwable t) { H.log("qs squishiness", t); }
        mToolbar = toolbarVm != footerVm;
        mStarter = starter;
        mBrightnessVm = field(container, "brightnessSliderViewModel");
        mTileVm = field(container, "tileGridViewModel");
        try { mEditVm = field(container, "editModeViewModel"); } catch (Throwable t) { H.log("qs edit vm", t); }
        mEditMode = findOpt(cl, "com.android.systemui.qs.panels.ui.compose.EditModeKt", "EditMode", 4);
        if (mFooterVm == null || mBrightnessVm == null || mTileVm == null) throw new IllegalStateException("QS view-models not ready");

        mPanelColor = panelColor(ctx);
        sLive = new java.lang.ref.WeakReference<>(this);
        float d = ctx.getResources().getDisplayMetrics().density;
        mRadius = dimen(ctx, "overlay_shade_panel_shape_radius", 32 * d);
        setWillNotDraw(false);
        setClipChildren(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        mColumn = new LinearLayout(ctx);
        mColumn.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * d);
        mColumn.setPadding(pad, 0, pad, pad);
        addView(mColumn, new LayoutParams(-1, -2));
        mColumn.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (mShown && (b - t) != (ob - ot)) post(DualShadeHooks::updateCard);
        });

        View footer = composeView(ctx, 101, (c, a) -> call(mFooter, null, mFooterVm, null, c, 0));
        LinearLayout row = null;
        if (mToolbar) {
            try {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                mToolbarLeft = new LinearLayout(ctx);
                mToolbarLeft.setOrientation(LinearLayout.HORIZONTAL);
                mToolbarLeft.setGravity(android.view.Gravity.CENTER_VERTICAL);
                int inset = dimenPx(ctx, "qs_content_horizontal_padding", 0);
                mToolbarLeft.setPadding(inset, 0, 0, 0);
                mEditBtn = toolButton(ctx, "ic_qs_edit", org.lumirage.common.L.t("Edytuj", "Edit"), v -> startEdit());
                mToolbarLeft.addView(mEditBtn);
                View settings = toolButton(ctx, "ic_qs_settings", org.lumirage.common.L.t("Ustawienia", "Settings"), v -> openSettings(v));
                LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) settings.getLayoutParams();
                slp.leftMargin = Math.round(8 * d);
                mToolbarLeft.addView(settings, slp);
                    row.addView(mToolbarLeft, new LinearLayout.LayoutParams(-2, -1));
                row.addView(footer, new LinearLayout.LayoutParams(0, -1, 1f));
                sLive = new java.lang.ref.WeakReference<>(this);

            } catch (Throwable t) {
                H.log("qs toolbar row", t);
                if (footer.getParent() instanceof ViewGroup) ((ViewGroup) footer.getParent()).removeView(footer);
                mFooterVm = footerVm;
                row = null;
            }
        }
        if (row != null) {
            mColumn.addView(row, new LinearLayout.LayoutParams(-1, Math.round(48 * d)));
            H.log("qs toolbar: edit + settings on the left");
        } else {
            mColumn.addView(footer, new LinearLayout.LayoutParams(-1, Math.round(48 * d)));
        }
        space(ctx, 8 * d);
        mColumn.addView(composeView(ctx, 102, (c, a) -> {
            Object mod = call(mFillMaxWidth, null, mModifier, 0f, 1, null);
            Object colors = mContainerColors.newInstance(0L, composeColor(mPanelColor));
            call(mBrightness, null, mBrightnessVm, mod, colors, null, c, 48, 8);
        }), new LinearLayout.LayoutParams(-1, -2));
        try {
            space(ctx, 8 * d);
            mColumn.addView(new VolumeRow(ctx), new LinearLayout.LayoutParams(-1, -2));
        } catch (Throwable t) { H.log("qs volume", t); }
        space(ctx, 16 * d);
        mColumn.addView(tilesView(ctx), new LinearLayout.LayoutParams(-1, -2));
        mMediaSlot = new android.widget.FrameLayout(ctx);
        mMediaSlot.setClipChildren(false);
        mMediaSlot.setVisibility(GONE);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = Math.round(8 * d);
        mColumn.addView(mMediaSlot, mlp);
    }

    private android.widget.FrameLayout mMediaSlot;

    android.widget.FrameLayout mediaSlot() { return mMediaSlot; }

    private void space(Context ctx, float h) {
        mColumn.addView(new View(ctx), new LinearLayout.LayoutParams(-1, Math.round(h)));
    }

    private View composeView(Context ctx, int key, Body body) throws Throwable {
        Class<?> cv = mCl.loadClass("androidx.compose.ui.platform.ComposeView");
        View v = (View) cv.getConstructor(Context.class).newInstance(ctx);
        Object content = lambda(0x4c75_0000 + key * 4, fn(2, body));
        Object qs = lambda(0x4c75_0001 + key * 4, fn(2, (c, a) -> call(mQsTheme, null, 6, c, content)));
        Object root = lambda(0x4c75_0002 + key * 4, fn(2, (c, a) -> {
            boolean dark = (Boolean) call(mDark, null, c);
            call(mPlatformTheme, null, dark, qs, c, 48, 0);
        }));
        find(cv, "setContent$2", 1).invoke(v, root);
        return v;
    }

    private Object mEditVm;
    private final Method mEditMode;
    private View mEditView;
    private boolean mEditShown;

    private static Method findOpt(ClassLoader cl, String cls, String name, int argc) {
        try { return find(cl.loadClass(cls), name, argc); } catch (Throwable t) { H.log("qs " + name, t); return null; }
    }

    boolean editing() {
        if (mEditVm == null) return false;
        try {
            Object flow = field(mEditVm, "isEditing");
            Object v = flow != null ? find(flow.getClass(), "getValue", 0).invoke(flow) : null;
            return Boolean.TRUE.equals(v);
        } catch (Throwable t) {
            return false;
        }
    }

    private void updateEdit() {
        boolean on = mEditMode != null && editing();
        if (on && mEditView == null) {
            try {
                float d = getResources().getDisplayMetrics().density;
                final Object vm = mEditVm;
                mEditView = composeView(getContext(), 105, (c, a) -> call(mEditMode, null, vm, mModifier, c, 0));
                int pad = Math.round(16 * d);
                mEditView.setPadding(pad, 0, pad, 0);
                LayoutParams lp = new LayoutParams(-1, -1);
                lp.topMargin = mTop;
                addView(mEditView, lp);
            } catch (Throwable t) {
                H.log("qs edit view", t);
                return;
            }
        }
        if (on == mEditShown) return;
        mEditShown = on;
        if (mEditView != null) mEditView.setVisibility(on ? VISIBLE : GONE);
        mColumn.setVisibility(on ? GONE : VISIBLE);
        invalidate();
        post(DualShadeHooks::updateCard);
    }

    static void stopEditing() {
        QsOverlay o = sLive.get();
        Object vm = o != null ? o.mEditVm : null;
        if (vm == null) return;
        sOwnStop = true;
        try { find(vm.getClass(), "stopEditing", 0).invoke(vm); } catch (Throwable t) { H.log("qs stop edit", t); }
        finally { sOwnStop = false; }
    }

    private Object mListenState;
    private Method mStateGet, mStateSet;

    private Object listenFn(boolean always) {
        return Proxy.newProxyInstance(mCl, new Class<?>[]{mFn[0]}, (p, m, a) -> {
            if (m.getName().equals("invoke")) return always || mShown;
            if (m.getName().equals("hashCode")) return System.identityHashCode(p);
            if (m.getName().equals("equals")) return p == a[0];
            return "Lumirage$listening";
        });
    }

    private void setListen(boolean always) {
        try { call(mStateSet, mListenState, listenFn(always)); } catch (Throwable t) { H.log("qs listen", t); }
    }

    private View tilesView(Context ctx) throws Throwable {
        // swap the lambda while hidden, otherwise it jumps to page 1 after opening
        Class<?> ssk = mCl.loadClass("androidx.compose.runtime.SnapshotStateKt");
        mListenState = find(ssk, "mutableStateOf$default", 1).invoke(null, listenFn(false));
        mStateGet = find(mListenState.getClass(), "getValue", 0);
        mStateSet = find(mListenState.getClass(), "setValue", 1);
        Object sceneContent = lambda(0x4c75_1000, fn(3, (c, a) -> {
            Object contentScope = a[0];
            Object mod = call(mFillMaxWidth, null, mModifier, 0f, 1, null);
            Object listen = call(mStateGet, mListenState);
            call(mTileGrid, null, contentScope, mTileVm, mod, listen, c, 384);
        }));
        Object builder = fn(1, (c, a) -> call(mScene, null, a[0], mSceneKey, null, sceneContent, 6));
        Object noop = fn(1, (c, a) -> {});
        return composeView(ctx, 200, (c, a) -> {
            Object state = call(mRememberStl, null, mSceneKey, mEmptyTransitions, null, noop, noop, c, 70, 1660);
            Object mod = call(mFillMaxWidth, null, mModifier, 0f, 1, null);
            call(mStl, null, state, mod, null, null, 0f, "LumirageQuickSettings", builder, c, 12582960, 124);
        });
    }

    private static int dimenPx(Context c, String name, int def) {
        int id = c.getResources().getIdentifier(name, "dimen", c.getPackageName());
        try { return id != 0 ? c.getResources().getDimensionPixelSize(id) : def; } catch (Throwable t) { return def; }
    }

    private static int surfaceEffect1(Context c) {
        try {
            Class<?> k = c.getClassLoader().loadClass("com.android.compose.theme.AndroidColorScheme$Companion");
            Object scheme = find(k, "invoke", 1).invoke(null, c);
            long v = (Long) field(scheme, "surfaceEffect1");
            return (int) (v >>> 32);
        } catch (Throwable t) {
            boolean night = (c.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            return night ? 0x33FFFFFF : 0x80FFFFFF;
        }
    }

    private View toolButton(Context ctx, String icon, String desc, View.OnClickListener click) {
        float d = ctx.getResources().getDisplayMetrics().density;
        android.widget.ImageView b = new android.widget.ImageView(ctx);
        try {
            Context mod = ctx.createPackageContext(org.lumirage.Const.PKG, Context.CONTEXT_IGNORE_SECURITY);
            int id = mod.getResources().getIdentifier(icon, "drawable", org.lumirage.Const.PKG);
            if (id != 0) b.setImageDrawable(mod.getDrawable(id));
        } catch (Throwable t) { H.log("qs toolbar icon", t); }
        boolean night = (ctx.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int fg = ctx.getColor(night ? android.R.color.system_on_surface_dark : android.R.color.system_on_surface_light);
        b.setImageTintList(android.content.res.ColorStateList.valueOf(fg));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(surfaceEffect1(ctx));
        bg.setCornerRadius(20 * d);
        android.graphics.drawable.RippleDrawable rip = new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf((fg & 0x00FFFFFF) | 0x33000000), bg, null);
        b.setBackground(rip);
        int p = Math.round(10 * d);
        b.setPadding(Math.round(12 * d), p, Math.round(12 * d), p);
        b.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        b.setContentDescription(desc);
        b.setOnClickListener(x -> {
            x.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
            click.onClick(x);
        });
        b.setLayoutParams(new LinearLayout.LayoutParams(Math.round(44 * d), Math.round(40 * d)));
        return b;
    }

    static int inactiveColor(Context c) { return surfaceEffect1(c); }

    static void startFromShade(View v, android.content.Intent i) {
        QsOverlay o = sLive.get();
        Object st = o != null ? o.mStarter : null;
        if (st == null && sEditVm != null) { try { st = field(sEditVm, "activityStarter"); } catch (Throwable ignored) { } }
        if (st != null) {
            for (Method m : st.getClass().getMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if (m.getName().equals("startActivity") && t.length == 2 && t[0] == android.content.Intent.class && t[1] == boolean.class) {
                    try { m.invoke(st, i, true); return; } catch (Throwable t2) { H.log("qs start", t2); }
                }
            }
        }
        try {
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            v.getContext().startActivity(i);
            DualShadeHooks.collapseShade();
        } catch (Throwable t) { H.log("qs start fallback", t); }
    }

    private static Object settingsStarter(Object footerVm) {
        try {
            Object power = field(footerVm, "power");
            Object onPower = power != null ? field(power, "onClick") : null;
            Object interactor = onPower != null ? field(onPower, "$footerActionsInteractor") : null;
            return interactor != null ? field(interactor, "activityStarter") : null;
        } catch (Throwable t) {
            H.log("qs toolbar starter", t);
            return null;
        }
    }

    private void openSettings(View v) {
        android.content.Intent i = new android.content.Intent(android.provider.Settings.ACTION_SETTINGS);
        Object st = mStarter;
        if (st == null && sEditVm != null) { try { st = field(sEditVm, "activityStarter"); } catch (Throwable ignored) { } }
        if (st != null) {
            for (Method m : st.getClass().getMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if (m.getName().equals("startActivity") && t.length == 2 && t[0] == android.content.Intent.class && t[1] == boolean.class) {
                    try { m.invoke(st, i, true); return; } catch (Throwable t2) { H.log("qs settings", t2); }
                }
            }
        }
        try {
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            v.getContext().startActivity(i);
            DualShadeHooks.collapseShade();
        } catch (Throwable t) { H.log("qs settings fallback", t); }
    }

    private void startEdit() {
        Object vm = mEditVm;
        if (vm == null) { H.log("qs edit: no EditModeViewModel"); return; }
        try {
            Object flow = field(vm, "_isEditing");
            Method set = null;
            for (Method m : flow.getClass().getMethods()) {
                if (m.getName().equals("setValue") && m.getParameterTypes().length == 1) { set = m; break; }
            }
            if (set != null) set.invoke(flow, Boolean.TRUE);
            else {
                Method up = find(flow.getClass(), "updateState", 2);
                up.invoke(flow, null, Boolean.TRUE);
            }
            updateEdit();
            DualShadeHooks.updateCard();
            postDelayed(() -> H.log("qs edit: editing=" + editing() + " editor=" + (mEditMode != null)
                    + " shown=" + mEditShown), 400);
        } catch (Throwable t) {
            H.log("qs edit", t);
        }
    }

    private static Object withoutSettings(ClassLoader cl, Object vm) throws Throwable {
        // no empty ctor so Unsafe
        Class<?> uc = Class.forName("sun.misc.Unsafe");
        Field tu = uc.getDeclaredField("theUnsafe");
        tu.setAccessible(true);
        Object unsafe = tu.get(null);
        Object copy = uc.getMethod("allocateInstance", Class.class).invoke(unsafe, vm.getClass());
        for (Field f : vm.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            f.set(copy, f.get(vm));
        }
        Method msf = find(cl.loadClass("kotlinx.coroutines.flow.StateFlowKt"), "MutableStateFlow", 1);
        Field sf = vm.getClass().getDeclaredField("settings");
        sf.setAccessible(true);
        sf.set(copy, msf.invoke(null, (Object) null));
        return copy;
    }

    static volatile Object sEditVm;
    private static boolean sSkipEdit, sSkipDecided;
    private static java.lang.ref.WeakReference<QsOverlay> sLive = new java.lang.ref.WeakReference<>(null);

    // hidden stock qs kills edit mode right away, dont let it
    static void hookStopEditing(ClassLoader cl) {
        Class<?> k = H.cls("com.android.systemui.qs.panels.ui.viewmodel.EditModeViewModel", cl);
        if (k == null) return;
        H.hookAll(k, "stopEditing", new de.robv.android.xposed.XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                QsOverlay o = sLive.get();
                if (o == null || !o.mShown || DualShadeHooks.sMode != DualShadeHooks.QS || sOwnStop) return;
                for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
                    String c = e.getClassName();
                    if (c.contains("QSFragmentCompose") || c.contains("inlined$onDispose")) {
                        p.setResult(null);
                        return;
                    }
                }
            }
        });
    }

    private static boolean sOwnStop;

    private static File dualFile() {
        return sFailFile != null ? new File(sFailFile.getParentFile(), "lumirage_dual_enabled") : null;
    }

    private static boolean cachedDual() {
        File f = dualFile();
        return f != null && f.exists();
    }

    private static void writeDual(boolean on) {
        File f = dualFile();
        if (f == null) return;
        try {
            if (on) { if (!f.exists()) f.createNewFile(); } else if (f.exists()) f.delete();
        } catch (Throwable ignored) { }
    }

    static void hookEditButton(ClassLoader cl) {
        try { hookStopEditing(cl); } catch (Throwable t) { H.log("qs stop-edit hook", t); }
        Class<?> k = H.cls("com.android.systemui.qs.panels.ui.compose.toolbar.EditModeButtonKt", cl);
        if (k == null) return;
        H.hookAll(k, "EditModeButton", new de.robv.android.xposed.XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args.length < 4) return;
                if (p.args[0] != null && sEditVm != p.args[0]) {
                    sEditVm = p.args[0];
                    QsOverlay o = sLive.get();
                }
                if (!sSkipDecided) {
                    sSkipDecided = true;
                    Cfg.ensure();
                    // config isnt there yet right after boot
                    sSkipEdit = Cfg.loaded() ? DualShadeHooks.enabled() : cachedDual();
                    writeDual(Cfg.loaded() ? DualShadeHooks.enabled() : sSkipEdit);
                }
                if (sSkipEdit) p.setResult(null);
            }
        });
    }

    private static int sPanelColor, sPanelUi = -1;
    private static long sPanelAt;

    static int panelColor(Context c) {
        int ui = c.getResources().getConfiguration().uiMode;
        long now = android.os.SystemClock.uptimeMillis();
        boolean solid = Cfg.bool(org.lumirage.Const.K_PANEL_SOLID, false);
        if (ui == sPanelUi && solid == sPanelSolid && now - sPanelAt < 2000) return sPanelColor;
        sPanelSolid = solid;
        sPanelColor = panelColor0(c);
        sPanelUi = ui;
        sPanelAt = now;
        return sPanelColor;
    }

    private static boolean sPanelSolid;

    static int panelFill(Context c) {
        return Cfg.bool(org.lumirage.Const.K_PANEL_SOLID, false) ? panelColor(c) : 0;
    }

    static boolean solid() { return Cfg.bool(org.lumirage.Const.K_PANEL_SOLID, false); }

    private static int panelColor0(Context c) {
        boolean night = (c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (Cfg.bool(org.lumirage.Const.K_PANEL_SOLID, false)) {
            return c.getColor(night ? android.R.color.system_surface_container_dark
                    : android.R.color.system_surface_container_light);
        }
        try {
            Class<?> sc = Class.forName("com.android.systemui.shade.ui.ShadeColors", false, c.getClassLoader());
            java.lang.reflect.Method m = sc.getDeclaredMethod("shadePanel", Context.class, boolean.class);
            m.setAccessible(true);
            return (Integer) m.invoke(null, c, blurs(c));
        } catch (Throwable t) {
            int base = c.getColor(night ? android.R.color.system_surface_container_dark
                    : android.R.color.system_surface_container_light);
            return (base & 0x00FFFFFF) | ((blurs(c) ? 0x99 : 0xFF) << 24);
        }
    }

    static boolean blurs(Context c) {
        try {
            android.view.WindowManager wm = c.getSystemService(android.view.WindowManager.class);
            return wm != null && wm.isCrossWindowBlurEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    static long composeColor(int argb) {
        return ((long) argb & 0xffffffffL) << 32;
    }

    static float dimen(Context c, String name, float def) {
        int id = c.getResources().getIdentifier(name, "dimen", c.getPackageName());
        if (id == 0) return def;
        try { return c.getResources().getDimension(id); } catch (Throwable t) { return def; }
    }

    void setContentTop(int top) {
        if (top == mTop) return;
        mTop = top;
        LayoutParams lp = (LayoutParams) mColumn.getLayoutParams();
        lp.topMargin = top;
        mColumn.setLayoutParams(lp);
        if (mEditView != null) {
            LayoutParams el = (LayoutParams) mEditView.getLayoutParams();
            el.topMargin = top;
            mEditView.setLayoutParams(el);
        }
    }

    int naturalBottom() {
        if (mEditShown && getHeight() > 0) return getHeight();
        return mTop + mColumn.getMeasuredHeight();
    }

    void setReveal(float bottom, float alpha) {
        updateEdit();
        int natural = naturalBottom();
        float offset = Math.min(0f, bottom - natural);
        if (mBottom != natural) { mBottom = natural; invalidate(); }
        if (getClipBounds() != null) setClipBounds(null);
        if (getTranslationY() != offset) setTranslationY(offset);
        mColumn.setAlpha(alpha);
        mColumn.setTranslationY(0f);
    }

    float slideOffset() { return getTranslationY(); }

    void show(boolean on) {
        int want = on ? VISIBLE : GONE;
        if (getVisibility() != want) setVisibility(want);
        if (on != mShown) {
            mShown = on;
            removeCallbacks(mHealthy);
            if (on) {
                mPanelColor = panelColor(getContext());
                markShown(true);
                postDelayed(mHealthy, 3000);
                setListen(false);
            } else {
                markShown(false);
                postDelayed(() -> { if (!mShown) setListen(true); }, 60);
                postDelayed(() -> { if (!mShown) setListen(false); }, 400);
            }
        }
    }

    // compose wants the back dispatcher owner in the tree
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try {
            Class<?> vtlo = mCl.loadClass("androidx.lifecycle.ViewTreeLifecycleOwner");
            Object owner = find(vtlo, "get", 1).invoke(null, this);
            Object lifecycle = owner != null ? find(owner.getClass(), "getLifecycle", 0).invoke(owner) : null;
            Class<?> init = mCl.loadClass("com.android.systemui.InitOnBackPressedDispatcherOwnerKt");
            find(init, "initOnBackPressedDispatcherOwner$default", 2).invoke(null, this, lifecycle);
        } catch (Throwable t) {
            H.log("QS overlay back dispatcher", t);
        }
    }

    void dispose() {
        try {
            Class<?> cv = mCl.loadClass("androidx.compose.ui.platform.AbstractComposeView");
            for (int i = 0; i < mColumn.getChildCount(); i++) {
                View v = mColumn.getChildAt(i);
                if (cv.isInstance(v)) find(cv, "disposeComposition", 0).invoke(v);
            }
        } catch (Throwable ignored) {
        }
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    @Override protected void onDraw(Canvas c) {
        int fill = panelFill(getContext());
        if (fill == 0) return;
        mPaint.setColor(fill);
        float r = Math.min(mRadius, Math.max(0f, mBottom) / 2f);
        mRect.set(0, -r, getWidth(), Math.max(0f, mBottom));
        mPath.reset();
        mPath.addRoundRect(mRect, new float[]{0, 0, 0, 0, r, r, r, r}, Path.Direction.CW);
        c.drawPath(mPath, mPaint);
    }

    @SuppressWarnings("unused")
    private static ViewGroup parentOf(View v) { return (ViewGroup) v.getParent(); }
}
