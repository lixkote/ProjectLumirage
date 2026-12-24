package org.lumirage.hook;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import org.lumirage.Const;

import java.util.concurrent.CopyOnWriteArrayList;

public final class Cfg {
    private Cfg() {}

    private static volatile Bundle sData;
    private static volatile boolean sObserving;
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static Handler sBg;

    public static synchronized boolean load(Context ctx) {
        if (ctx == null) return false;
        try {
            Bundle b = ctx.getContentResolver().call(Const.CONFIG_URI, "getAll", null, null);
            if (b != null) { sData = b; return true; }
        } catch (Throwable t) {
            H.log("config not reachable yet: " + t.getMessage());
        }
        return false;
    }

    public static boolean loaded() { return sData != null; }

    public static void ensure() {
        if (sData == null) load(H.app());
    }

    public static void observe(final Context ctx, Runnable onChange) {
        if (onChange != null) LISTENERS.add(onChange);
        if (sObserving || ctx == null) return;
        sObserving = true;
        HandlerThread ht = new HandlerThread("lumirage-cfg");
        ht.start();
        sBg = new Handler(ht.getLooper());
        final Handler main = new Handler(Looper.getMainLooper());
        sBg.post(() -> {
            if (sData == null) load(ctx);
            try {
                ctx.getContentResolver().registerContentObserver(Const.CONFIG_URI, true,
                        new ContentObserver(sBg) {
                            @Override public void onChange(boolean self) {
                                load(ctx);
                                main.post(() -> { for (Runnable r : LISTENERS) safe(r); });
                            }
                        });
            } catch (Throwable t) {
                H.log("observer failed: " + t.getMessage());
                sObserving = false;
            }
            main.post(() -> { for (Runnable r : LISTENERS) safe(r); });
        });
    }

    public static void ping(final Context ctx, final String who) {
        Handler h = sBg != null ? sBg : new Handler(Looper.getMainLooper());
        h.postDelayed(() -> {
            try { ctx.getContentResolver().call(Const.CONFIG_URI, "ping", who, null); }
            catch (Throwable ignored) { }
        }, 3000);
    }

    private static void safe(Runnable r) {
        try { r.run(); } catch (Throwable t) { H.log("listener", t); }
    }

    public static String str(String k, String def) {
        Bundle b = sData;
        if (b == null) return def;
        String v = b.getString(k);
        return v == null ? def : v;
    }

    public static boolean bool(String k, boolean def) {
        String v = str(k, null);
        return v == null ? def : "1".equals(v);
    }

    public static Boolean flag(String name) {
        String v = str(Const.K_FLAG + name, null);
        return v == null ? null : "1".equals(v);
    }

    public static float flt(String k, float def) {
        try { return Float.parseFloat(str(k, String.valueOf(def))); } catch (Exception e) { return def; }
    }
}
