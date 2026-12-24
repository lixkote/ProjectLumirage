package org.lumirage;

import android.content.Context;
import android.graphics.Typeface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// no lato/rubik in 23.2, swap google sans flex with a magisk module
public final class Fonts {
    private Fonts() {}

    public static final String MODULE = "/data/adb/modules/lumirage_fonts";

    public static final class Font {
        public final String id, label, preview;
        Font(String id, String label, String preview) { this.id = id; this.label = label; this.preview = preview; }
    }

    public static final Font[] ALL = {
        new Font("default", "Google Sans Flex", null),
        new Font("lato", "Lato", "fonts/Lato-Regular.ttf"),
        new Font("rubik", "Rubik", "fonts/Rubik-VF.ttf"),
    };

    public static Font byId(String id) {
        for (Font f : ALL) if (f.id.equals(id)) return f;
        return ALL[0];
    }

    public static Typeface typeface(Context c, Font f) {
        if (f.preview == null) {
            Typeface t = Typeface.create("google-sans-flex", Typeface.NORMAL);
            return t != null ? t : Typeface.DEFAULT;
        }
        try {
            return Typeface.createFromAsset(c.getAssets(), f.preview);
        } catch (Throwable t) {
            return Typeface.DEFAULT;
        }
    }

    private static File extract(Context c) throws Exception {
        File dir = new File(c.getFilesDir(), "fonts");
        dir.mkdirs();
        for (String name : c.getAssets().list("fonts")) {
            File out = new File(dir, name);
            if (out.exists()) continue;
            try (InputStream in = c.getAssets().open("fonts/" + name);
                 OutputStream o = new FileOutputStream(out)) {
                byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
        }
        return dir;
    }

    static String fileFor(String id, int weight, boolean italic) {
        if ("rubik".equals(id)) return italic ? "Rubik-Italic-VF.ttf" : "Rubik-VF.ttf";
        String w = weight >= 700 ? "Bold" : weight >= 500 ? "Medium" : "Regular";
        if (italic) return "Lato-" + (w.equals("Regular") ? "Italic" : w + "Italic") + ".ttf";
        return "Lato-" + w + ".ttf";
    }

    static String patchCustomization(String xml, String id) {
        Pattern p = Pattern.compile("<font([^>]*)>\\s*GoogleSansFlex-Regular\\.ttf(.*?)</font>", Pattern.DOTALL);
        Matcher m = p.matcher(xml);
        StringBuffer sb = new StringBuffer();
        Pattern wp = Pattern.compile("weight=\"(\\d+)\"");
        while (m.find()) {
            String attrs = m.group(1);
            Matcher wm = wp.matcher(attrs);
            int weight = wm.find() ? Integer.parseInt(wm.group(1)) : 400;
            boolean italic = attrs.contains("italic");
            String file = fileFor(id, weight, italic);
            // lato has no axes
            String axes = "rubik".equals(id) ? "<axis tag=\"wght\" stylevalue=\"" + weight + "\"/>" : "";
            m.appendReplacement(sb, Matcher.quoteReplacement("<font" + attrs + ">" + file + axes + "</font>"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    // 0 ok, 1 no root, 3 no google sans flex, 4 other
    public static int apply(Context c, String id, boolean alsoRoboto) {
        try {
            String reset = "rm -rf " + MODULE + " /data/adb/modules_update/lumirage_fonts";
            if ("default".equals(id)) {
                return Root.run(reset) == 0 ? 0 : 1;
            }
            String probe = Root.out("for d in /product/fonts /system/product/fonts /system/fonts /system_ext/fonts; do "
                    + "[ -f $d/GoogleSansFlex-Regular.ttf ] && echo $d && break; done; echo ---; "
                    + "cat /product/etc/fonts_customization.xml 2>/dev/null");
            if (probe == null) return 1;
            int sep = probe.indexOf("---");
            String gsfDir = probe.substring(0, Math.max(0, sep)).trim();
            String cust = sep >= 0 ? probe.substring(sep + 3).trim() : "";
            if (gsfDir.isEmpty()) return 3;
            String rel = gsfDir.startsWith("/product") || gsfDir.startsWith("/system/product") ? "system/product/fonts"
                    : gsfDir.startsWith("/system_ext") ? "system/system_ext/fonts" : "system/fonts";

            File src = extract(c);
            File custOut = new File(c.getFilesDir(), "fonts_customization.xml");
            boolean patch = cust.contains("GoogleSansFlex-Regular.ttf");
            if (patch) {
                try (OutputStream o = new FileOutputStream(custOut)) {
                    o.write(patchCustomization(cust, id).getBytes("UTF-8"));
                }
            }
            String main = "rubik".equals(id) ? "Rubik-VF.ttf" : "Lato-Regular.ttf";
            String files = "rubik".equals(id) ? "Rubik-VF.ttf Rubik-Italic-VF.ttf"
                    : "Lato-Regular.ttf Lato-Italic.ttf Lato-Medium.ttf Lato-MediumItalic.ttf Lato-Bold.ttf Lato-BoldItalic.ttf";
            StringBuilder s = new StringBuilder();
            s.append(reset).append('\n');
            s.append("M=").append(MODULE).append('\n');
            s.append("S=").append(src.getAbsolutePath()).append('\n');
            s.append("mkdir -p $M/").append(rel).append('\n');
            s.append("for f in ").append(files).append("; do cp $S/$f $M/").append(rel).append("/; done\n");
            s.append("cp $S/").append(main).append(" $M/").append(rel).append("/GoogleSansFlex-Regular.ttf\n");
            if (patch) {
                s.append("mkdir -p $M/system/product/etc && cp ").append(custOut.getAbsolutePath())
                        .append(" $M/system/product/etc/fonts_customization.xml\n");
            }
            if (alsoRoboto) {
                s.append("[ -f /system/fonts/Roboto-Regular.ttf ] && mkdir -p $M/system/fonts && cp $S/")
                        .append(main).append(" $M/system/fonts/Roboto-Regular.ttf\n");
            }
            s.append("printf 'id=lumirage_fonts\\nname=Lumirage – czcionka systemowa\\nversion=").append(id)
                    .append("\\nversionCode=1\\nauthor=lixkote\\ndescription=Podmienia Google Sans Flex na ")
                    .append(byId(id).label).append(" (fonts z LineageOS 23.0)\\n' > $M/module.prop\n");
            s.append("chmod -R 755 $M; find $M -type f -exec chmod 644 {} \\;\n");
            s.append("chcon -R u:object_r:system_file:s0 $M/system 2>/dev/null\n");
            s.append("test -f $M/").append(rel).append("/GoogleSansFlex-Regular.ttf\n");
            return Root.run(s.toString()) == 0 ? 0 : 4;
        } catch (Throwable t) {
            return 4;
        }
    }
}
