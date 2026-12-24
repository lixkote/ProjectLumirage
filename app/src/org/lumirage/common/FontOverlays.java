package org.lumirage.common;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.Process;
import android.os.UserHandle;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public final class FontOverlays {
    private FontOverlays() {}
    public static final String CATEGORY = "android.theme.customization.font";

    public static final class Font {
        public final String pkg;
        public final String label;
        public Font(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    public static List<Font> list(Context c) {
        List<Font> out = new ArrayList<>();
        try {
            Object om = c.getSystemService(Class.forName("android.content.om.OverlayManager"));
            Method m = om.getClass().getMethod("getOverlayInfosForTarget", String.class, UserHandle.class);
            List<?> infos = (List<?>) m.invoke(om, "android", Process.myUserHandle());
            for (Object oi : infos) {
                String cat = (String) oi.getClass().getMethod("getCategory").invoke(oi);
                if (CATEGORY.equals(cat)) {
                    String pkg = (String) oi.getClass().getMethod("getPackageName").invoke(oi);
                    out.add(new Font(pkg, label(c, pkg)));
                }
            }
            if (!out.isEmpty()) return out;
        } catch (Throwable ignored) { }
        try {
            PackageManager pm = c.getPackageManager();
            Field fCat = PackageInfo.class.getField("overlayCategory");
            Field fTarget = PackageInfo.class.getField("overlayTarget");
            for (PackageInfo pi : pm.getInstalledPackages(0)) {
                Object cat = fCat.get(pi);
                if (CATEGORY.equals(cat) && "android".equals(fTarget.get(pi))) {
                    out.add(new Font(pi.packageName, label(c, pi.packageName)));
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            CharSequence l = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (l != null && !l.toString().equals(pkg)) return l.toString();
        } catch (Throwable ignored) { }
        String s = pkg.substring(pkg.lastIndexOf('.') + 1).replace('_', ' ');
        return s.isEmpty() ? pkg : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String family(Context c, String pkg, boolean headline) {
        try {
            Resources r = c.getPackageManager().getResourcesForApplication(pkg);
            String name = headline ? "config_headlineFontFamily" : "config_bodyFontFamily";
            int id = r.getIdentifier(name, "string", pkg);
            if (id == 0) id = r.getIdentifier("config_bodyFontFamily", "string", pkg);
            return id != 0 ? r.getString(id) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static Typeface typeface(Context c, String pkg, boolean headline) {
        if (pkg == null) return Typeface.create("sans-serif", Typeface.NORMAL);
        try {
            Resources r = c.getPackageManager().getResourcesForApplication(pkg);
            String name = headline ? "config_headlineFontFamily" : "config_bodyFontFamily";
            int id = r.getIdentifier(name, "string", pkg);
            if (id == 0) id = r.getIdentifier("config_bodyFontFamily", "string", pkg);
            if (id != 0) return Typeface.create(r.getString(id), Typeface.NORMAL);
        } catch (Throwable ignored) { }
        return Typeface.DEFAULT;
    }
}
