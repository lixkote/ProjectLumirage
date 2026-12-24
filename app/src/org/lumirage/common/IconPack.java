package org.lumirage.common;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class IconPack {
    public static final String[] ACTIONS = {
        "org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme",
        "com.fede.launcher.THEME_ICONPACK", "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME",
        "app.lawnchair.icons.THEMED_ICON", "ch.deletescape.lawnchair.ICONPACK", "com.dlto.atom.launcher.THEME",
        "com.vivid.launcher.theme", "com.mobint.hololauncher.THEME", "home.solo.launcher.free.THEMES",
        "com.zeroteam.zerolauncher.theme", "com.lge.launcher2.THEME", "com.sonymobile.home.ICON_PACK",
        "com.android.launcher3.ICON_PACK", "net.oneplus.launcher.icons.ACTION_PICK_ICON",
    };

    public static final String[] CATEGORIES = {
        "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME", "com.fede.launcher.THEME_ICONPACK",
    };

    public static Map<String, String> installedViaProvider(Context c) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            android.os.Bundle b = c.getContentResolver().call(org.lumirage.Const.CONFIG_URI, "iconPacks", null, null);
            if (b != null) {
                java.util.ArrayList<String> pk = b.getStringArrayList("pkgs"), lb = b.getStringArrayList("labels");
                java.util.ArrayList<android.graphics.Bitmap> ic = b.getParcelableArrayList("icons");
                for (int i = 0; pk != null && i < pk.size(); i++) {
                    out.put(pk.get(i), lb != null && i < lb.size() ? lb.get(i) : pk.get(i));
                    if (ic != null && i < ic.size() && ic.get(i) != null) sProviderIcons.put(pk.get(i), ic.get(i));
                }
            }
        } catch (Throwable ignored) {
        }
        if (out.isEmpty()) out = installed(c);
        return out;
    }

    public static final Map<String, android.graphics.Bitmap> sProviderIcons = new HashMap<>();

    public final String pkg;
    private final Resources mRes;
    private final Map<String, String> mComponents = new HashMap<>();
    private final Map<String, String> mPackages = new HashMap<>();
    private final List<String> mBacks = new ArrayList<>();
    private String mMask, mUpon;
    private float mScale = 1f;
    private final Map<String, Integer> mIdCache = new HashMap<>();

    public static final class Composed extends BitmapDrawable {
        Composed(Resources r, Bitmap b) { super(r, b); }
    }

    // launcher clones icons with this, never null
    abstract static class State extends Drawable.ConstantState {
        @Override public int getChangingConfigurations() { return 0; }
    }

    static Drawable copy(Drawable d) {
        if (d == null) return null;
        Drawable.ConstantState cs = d.getConstantState();
        Drawable c = cs != null ? cs.newDrawable() : null;
        return c != null ? c.mutate() : d;
    }

    public static final class Shaped extends android.graphics.drawable.AdaptiveIconDrawable {
        Shaped(Drawable bg, Drawable fg) { super(bg, fg); }
        @Override public ConstantState getConstantState() {
            final Drawable bg = getBackground(), fg = getForeground();
            return new State() { @Override public Drawable newDrawable() { return new Shaped(copy(bg), copy(fg)); } };
        }
    }

    public static final class Raw extends android.graphics.drawable.DrawableWrapper {
        Raw(Drawable d) { super(d); }
        @Override public ConstantState getConstantState() {
            final Drawable inner = getDrawable();
            return new State() { @Override public Drawable newDrawable() { return new Raw(copy(inner)); } };
        }
    }

    public static boolean isOurs(Object d) {
        return d instanceof Shaped || d instanceof Raw || d instanceof Composed;
    }

    public static Drawable shape(Drawable d, String mode) {
        if (d == null || isOurs(d) && !(d instanceof Composed)) return d;
        if ("original".equals(mode)) return new Raw(d);
        float extra = android.graphics.drawable.AdaptiveIconDrawable.getExtraInsetFraction();
        float fit = extra / (1 + 2 * extra);
        float inset = fit - 0.07f;
        int bg = edgeColor(d);
        return new Shaped(new android.graphics.drawable.ColorDrawable(bg),
                new android.graphics.drawable.InsetDrawable(d, inset, inset, inset, inset));
    }

    private static int edgeColor(Drawable d) {
        try {
            Bitmap b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Rect old = new Rect(d.getBounds());
            d.setBounds(0, 0, 48, 48);
            d.draw(c);
            d.setBounds(old);
            int[] probes = {b.getPixel(24, 7), b.getPixel(7, 24), b.getPixel(40, 24), b.getPixel(24, 40)};
            for (int p : probes) if ((p >>> 24) > 200) return p | 0xFF000000;
            return 0xFFFFFFFF;
        } catch (Throwable t) {
            return 0xFFFFFFFF;
        }
    }

    private IconPack(String pkg, Resources res) { this.pkg = pkg; mRes = res; }

    public static Map<String, String> installed(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, String> out = new LinkedHashMap<>();
        for (String a : ACTIONS) {
            List<ResolveInfo> l = pm.queryIntentActivities(new Intent(a), PackageManager.GET_META_DATA);
            for (ResolveInfo ri : l) {
                String p = ri.activityInfo.packageName;
                if (!out.containsKey(p)) out.put(p, String.valueOf(ri.loadLabel(pm)));
            }
        }
        for (String cat : CATEGORIES) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(i, 0)) {
                String p = ri.activityInfo.packageName;
                if (!out.containsKey(p)) out.put(p, String.valueOf(ri.loadLabel(pm)));
            }
        }
        return out;
    }

    public static IconPack load(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        try {
            Context pc = ctx.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY);
            IconPack ip = new IconPack(pkg, pc.getResources());
            ip.parse(pc);
            return ip;
        } catch (Throwable t) {
            return null;
        }
    }

    public int size() { return mComponents.size(); }
    public boolean canCompose() { return !mBacks.isEmpty() || mMask != null || mUpon != null; }

    private void parse(Context pc) throws Exception {
        XmlPullParser xp = null;
        InputStream in = null;
        int id = mRes.getIdentifier("appfilter", "xml", pkg);
        if (id != 0) {
            xp = mRes.getXml(id);
        } else {
            in = pc.getAssets().open("appfilter.xml");
            xp = Xml.newPullParser();
            xp.setInput(in, "utf-8");
        }
        try {
            int ev;
            while ((ev = xp.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev != XmlPullParser.START_TAG) continue;
                String tag = xp.getName();
                if ("item".equals(tag)) {
                    String comp = xp.getAttributeValue(null, "component");
                    String dr = xp.getAttributeValue(null, "drawable");
                    if (comp == null || dr == null) continue;
                    String key = normalize(comp);
                    if (key == null) continue;
                    mComponents.put(key, dr);
                    String p = key.substring(0, key.indexOf('/'));
                    if (!mPackages.containsKey(p)) mPackages.put(p, dr);
                } else if ("iconback".equals(tag)) {
                    for (int i = 0; i < xp.getAttributeCount(); i++) {
                        if (xp.getAttributeName(i).startsWith("img")) mBacks.add(xp.getAttributeValue(i));
                    }
                } else if ("iconmask".equals(tag)) {
                    mMask = xp.getAttributeValue(null, "img1");
                } else if ("iconupon".equals(tag)) {
                    mUpon = xp.getAttributeValue(null, "img1");
                } else if ("scale".equals(tag)) {
                    try { mScale = Float.parseFloat(xp.getAttributeValue(null, "factor")); } catch (Exception ignored) { }
                }
            }
        } finally {
            if (in != null) in.close();
        }
    }

    private static String normalize(String comp) {
        int a = comp.indexOf('{'), b = comp.lastIndexOf('}');
        String s = (a >= 0 && b > a) ? comp.substring(a + 1, b) : comp;
        int slash = s.indexOf('/');
        if (slash <= 0 || slash == s.length() - 1) return null;
        String p = s.substring(0, slash), c = s.substring(slash + 1);
        if (c.startsWith(".")) c = p + c;
        return p + "/" + c;
    }

    private Drawable drawable(String name, int dpi) {
        if (name == null) return null;
        Integer id = mIdCache.get(name);
        if (id == null) {
            id = mRes.getIdentifier(name, "drawable", pkg);
            if (id == 0) id = mRes.getIdentifier(name, "mipmap", pkg);
            mIdCache.put(name, id);
        }
        if (id == 0) return null;
        try { return mRes.getDrawableForDensity(id, dpi, null); } catch (Throwable t) { return null; }
    }

    public Drawable get(ComponentName cn, String packageName, int dpi) {
        String name = null;
        if (cn != null) name = mComponents.get(cn.getPackageName() + "/" + cn.getClassName());
        if (name == null && packageName != null) name = mPackages.get(packageName);
        return drawable(name, dpi);
    }

    public Drawable compose(Drawable orig, String key, int dpi) {
        if (orig == null || orig instanceof Composed || !canCompose()) return null;
        int size = Math.max(96, Math.round(48 * dpi / 160f * 2));
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        int inner = Math.round(size * mScale);
        int off = (size - inner) / 2;
        orig.setBounds(off, off, off + inner, off + inner);
        orig.draw(c);
        Rect full = new Rect(0, 0, size, size);
        Drawable mask = drawable(mMask, dpi);
        if (mask != null) {
            Bitmap mb = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            mask.setBounds(full);
            mask.draw(new Canvas(mb));
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            c.drawBitmap(mb, 0, 0, p);
        }
        if (!mBacks.isEmpty()) {
            Drawable back = drawable(mBacks.get(Math.abs(key.hashCode()) % mBacks.size()), dpi);
            if (back != null) {
                Bitmap bb = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                back.setBounds(full);
                back.draw(new Canvas(bb));
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OVER));
                c.drawBitmap(bb, 0, 0, p);
            }
        }
        Drawable upon = drawable(mUpon, dpi);
        if (upon != null) {
            upon.setBounds(full);
            upon.draw(c);
        }
        return new Composed(mRes, bmp);
    }
}
