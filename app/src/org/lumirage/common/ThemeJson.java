package org.lumirage.common;

import android.content.ContentResolver;
import android.provider.Settings;

import org.json.JSONObject;

public final class ThemeJson {
    private ThemeJson() {}
    public static final String KEY = "theme_customization_overlay_packages";

    public static JSONObject read(ContentResolver cr) {
        try {
            String s = Settings.Secure.getString(cr, KEY);
            return s == null || s.isEmpty() ? new JSONObject() : new JSONObject(s);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static boolean write(ContentResolver cr, JSONObject j) {
        try {
            j.put("_applied_timestamp", System.currentTimeMillis());
            return Settings.Secure.putString(cr, KEY, j.toString());
        } catch (Throwable t) {
            return false;
        }
    }

    public static String style(ContentResolver cr) {
        return read(cr).optString("android.theme.customization.theme_style", "TONAL_SPOT");
    }

    public static int presetColor(ContentResolver cr) {
        JSONObject j = read(cr);
        if (!"preset".equals(j.optString("android.theme.customization.color_source"))) return 0;
        String hex = j.optString("android.theme.customization.system_palette", "");
        try {
            return 0xFF000000 | Integer.parseInt(hex.replace("#", ""), 16);
        } catch (Exception e) {
            return 0;
        }
    }

    public static boolean setStyle(ContentResolver cr, String style) {
        JSONObject j = read(cr);
        try {
            j.put("android.theme.customization.theme_style", style);
            return write(cr, j);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean setCustomColor(ContentResolver cr, int color) {
        JSONObject j = read(cr);
        try {
            String hex = String.format("%06X", 0xFFFFFF & color);
            j.put("android.theme.customization.color_source", "preset");
            j.put("android.theme.customization.system_palette", hex);
            j.put("android.theme.customization.accent_color", hex);
            j.put("android.theme.customization.color_both", "1");
            j.remove("android.theme.customization.color_index");
            if (!j.has("android.theme.customization.theme_style")) j.put("android.theme.customization.theme_style", "TONAL_SPOT");
            return write(cr, j);
        } catch (Exception e) {
            return false;
        }
    }
}
