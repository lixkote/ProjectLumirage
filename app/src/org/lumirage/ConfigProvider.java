package org.lumirage;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

import java.util.Map;

// device protected storage so sysui can read it before unlock
public class ConfigProvider extends ContentProvider {
    public static SharedPreferences prefs(Context ctx) {
        Context de = ctx.createDeviceProtectedStorageContext();
        return de.getSharedPreferences("lumirage", Context.MODE_PRIVATE);
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context ctx = getContext();
        if (ctx == null) return null;
        SharedPreferences p = prefs(ctx);
        if ("getAll".equals(method)) {
            Bundle b = new Bundle();
            for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                b.putString(e.getKey(), String.valueOf(e.getValue()));
            }
            return b;
        }
        if ("caps".equals(method) && arg != null && isSystemCaller(ctx, Const.PKG_SYSTEMUI)) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(arg);
                SharedPreferences.Editor e = p.edit();
                java.util.Iterator<String> it = o.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    e.putString(Const.K_CAP + k, o.getInt(k) > 0 ? "1" : "0");
                }
                e.commit();
            } catch (Exception ignored) { }
            return null;
        }
        if ("putClock".equals(method) && extras != null
                && (isSystemCaller(ctx, Const.PKG_THEMEPICKER) || Binder.getCallingUid() == Process.myUid())) {
            SharedPreferences.Editor e = p.edit();
            for (String k : new String[] {Const.K_CLOCK_ON, Const.K_CLOCK_BX, Const.K_CLOCK_DY, Const.K_CLOCK_SCALE, Const.K_DATE_ALIGN}) {
                if (extras.containsKey(k)) e.putString(k, extras.getString(k));
            }
            e.commit();
            ctx.getContentResolver().notifyChange(Const.CONFIG_URI, null);
            return null;
        }
        if ("putIconPack".equals(method) && extras != null
                && (isSystemCaller(ctx, Const.PKG_THEMEPICKER) || Binder.getCallingUid() == Process.myUid())) {
            android.content.SharedPreferences.Editor ed = p.edit();
            if (extras.containsKey(Const.K_ICON_PACK)) {
                ed.putString(Const.K_ICON_PACK, extras.getString(Const.K_ICON_PACK, ""))
                        .putString(Const.K_ICON_PACK_LABEL, extras.getString(Const.K_ICON_PACK_LABEL, org.lumirage.common.L.t("Systemowe", "System")));
            }
            String shape = extras.getString(Const.K_ICON_SHAPE);
            if ("crop".equals(shape) || "original".equals(shape)) ed.putString(Const.K_ICON_SHAPE, shape);
            String mask = extras.getString(Const.K_ICON_MASK);
            if ("1".equals(mask) || "0".equals(mask)) ed.putString(Const.K_ICON_MASK, mask);
            ed.commit();
            ctx.getContentResolver().notifyChange(Const.CONFIG_URI, null);
            return null;
        }
        if ("putMisc".equals(method) && arg != null && extras != null
                && (isSystemCaller(ctx, Const.PKG_SETTINGS) || isSystemCaller(ctx, Const.PKG_SYSTEMUI)
                    || isSystemCaller(ctx, Const.PKG_LAUNCHER) || Binder.getCallingUid() == Process.myUid())) {
            for (String k : Const.MISC_KEYS) {
                if (k.equals(arg)) {
                    String v = "1".equals(extras.getString("value")) ? "1" : "0";
                    p.edit().putString(k, v).commit();
                    ctx.getContentResolver().notifyChange(Const.CONFIG_URI, null);
                }
            }
            return null;
        }
        if ("putNavLayout".equals(method) && arg != null
                && (isSystemCaller(ctx, Const.PKG_SETTINGS) || Binder.getCallingUid() == Process.myUid())) {
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (String k : arg.split(",")) {
                k = k.trim();
                if (!k.matches("back|home|recents|crop|notifs") || sb.indexOf(k) >= 0 || n >= 5) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(k);
                n++;
            }
            p.edit().putString(Const.K_NAV_LAYOUT, sb.toString()).putString(Const.K_NAV_CROP, "0").commit();
            ctx.getContentResolver().notifyChange(Const.CONFIG_URI, null);
            return null;
        }
        if ("partialScreenshot".equals(method)
                && (isSystemCaller(ctx, Const.PKG_LAUNCHER) || Binder.getCallingUid() == Process.myUid())) {
            Store.command(ctx, Const.CMD_PARTIAL_SCREENSHOT, null);
            return null;
        }
        if ("iconPacks".equals(method)
                && (isSystemCaller(ctx, Const.PKG_LAUNCHER) || isSystemCaller(ctx, Const.PKG_THEMEPICKER)
                    || Binder.getCallingUid() == Process.myUid())) {
            Bundle out = new Bundle();
            java.util.ArrayList<String> pk = new java.util.ArrayList<>(), lb = new java.util.ArrayList<>();
            java.util.ArrayList<android.graphics.Bitmap> ic = new java.util.ArrayList<>();
            int sz = Math.round(48 * ctx.getResources().getDisplayMetrics().density);
            for (java.util.Map.Entry<String, String> e : org.lumirage.common.IconPack.installed(ctx).entrySet()) {
                pk.add(e.getKey());
                lb.add(e.getValue());
                android.graphics.Bitmap bm = null;
                try {
                    android.graphics.drawable.Drawable d = ctx.getPackageManager().getApplicationIcon(e.getKey());
                    bm = android.graphics.Bitmap.createBitmap(sz, sz, android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas cv = new android.graphics.Canvas(bm);
                    d.setBounds(0, 0, sz, sz);
                    d.draw(cv);
                } catch (Throwable ignored) {
                }
                ic.add(bm);
            }
            out.putStringArrayList("pkgs", pk);
            out.putStringArrayList("labels", lb);
            out.putParcelableArrayList("icons", ic);
            return out;
        }
        if ("putFonts".equals(method) && arg != null) {
            if (isSystemCaller(ctx, Const.PKG_SYSTEMUI)) {
                p.edit().putString(Const.K_FONTS, arg).commit();
                ctx.getContentResolver().notifyChange(Const.CONFIG_URI, null);
            }
            return null;
        }
        if ("ping".equals(method) && arg != null) {
            String key;
            switch (arg) {
                case Const.PKG_SYSTEMUI: key = Const.K_PING_SYSUI; break;
                case Const.PKG_LAUNCHER: key = Const.K_PING_LAUNCHER; break;
                case Const.PKG_THEMEPICKER: key = Const.K_PING_PICKER; break;
                default: return null;
            }
            if (Binder.getCallingUid() < Process.FIRST_APPLICATION_UID
                    || isSystemCaller(ctx, arg)) {
                p.edit().putString(key, String.valueOf(System.currentTimeMillis())).apply();
            }
        }
        return null;
    }

    private static boolean isSystemCaller(Context ctx, String pkg) {
        try {
            int uid = ctx.getPackageManager().getPackageUid(pkg, 0);
            return uid == Binder.getCallingUid();
        } catch (Exception e) {
            return false;
        }
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
