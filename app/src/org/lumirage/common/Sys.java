package org.lumirage.common;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Typeface;

public final class Sys {
    private Sys() {}

    public static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int col(Context c, int light, int dark) {
        return c.getColor(night(c) ? dark : light);
    }

    public static int bg(Context c) {
        return col(c, android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark);
    }

    public static int tile(Context c) {
        return col(c, android.R.color.system_surface_bright_light, android.R.color.system_surface_bright_dark);
    }

    public static int containerHighest(Context c) {
        return col(c, android.R.color.system_surface_container_highest_light, android.R.color.system_surface_container_highest_dark);
    }

    public static int outline(Context c) {
        return col(c, android.R.color.system_outline_light, android.R.color.system_outline_dark);
    }

    public static Typeface font(String family, String fallback) {
        Typeface t = Typeface.create(family, Typeface.NORMAL);
        Typeface def = Typeface.create(fallback, Typeface.NORMAL);
        return t == null || t.equals(Typeface.DEFAULT) ? def : t;
    }
    public static Typeface displaySmallEmph() { return font("variable-display-small-emphasized", "sans-serif"); }
    public static Typeface titleLargeEmph() { return font("variable-title-large-emphasized", "sans-serif-medium"); }
    public static Typeface titleMedium() { return font("variable-title-medium", "sans-serif-medium"); }
    public static Typeface titleSmallEmph() { return font("variable-title-small-emphasized", "sans-serif-medium"); }
    public static Typeface bodyLarge() { return font("variable-body-large", "sans-serif"); }
    public static Typeface bodyMedium() { return font("variable-body-medium", "sans-serif"); }
    public static Typeface labelLarge() { return font("variable-label-large", "sans-serif-medium"); }

    public static int sheet(Context c) {
        return col(c, android.R.color.system_surface_container_low_light, android.R.color.system_surface_container_low_dark);
    }

    public static int onSurface(Context c) {
        return col(c, android.R.color.system_on_surface_light, android.R.color.system_on_surface_dark);
    }

    public static int onSurfaceVariant(Context c) {
        return col(c, android.R.color.system_on_surface_variant_light, android.R.color.system_on_surface_variant_dark);
    }

    public static int primary(Context c) {
        return col(c, android.R.color.system_primary_light, android.R.color.system_primary_dark);
    }

    public static int onPrimary(Context c) {
        return col(c, android.R.color.system_on_primary_light, android.R.color.system_on_primary_dark);
    }

    public static int primaryContainer(Context c) {
        return col(c, android.R.color.system_primary_container_light, android.R.color.system_primary_container_dark);
    }

    public static int onPrimaryContainer(Context c) {
        return col(c, android.R.color.system_on_primary_container_light, android.R.color.system_on_primary_container_dark);
    }

    public static int secondaryContainer(Context c) {
        return col(c, android.R.color.system_secondary_container_light, android.R.color.system_secondary_container_dark);
    }

    public static int onSecondaryContainer(Context c) {
        return col(c, android.R.color.system_on_secondary_container_light, android.R.color.system_on_secondary_container_dark);
    }

    public static int outlineVariant(Context c) {
        return col(c, android.R.color.system_outline_variant_light, android.R.color.system_outline_variant_dark);
    }

    public static int containerHigh(Context c) {
        return col(c, android.R.color.system_surface_container_high_light, android.R.color.system_surface_container_high_dark);
    }

    public static final int PINK = 0, ORANGE = 1, PURPLE = 2, BLUE = 3, GREY = 4, CYAN = 5, GREEN = 6;
    private static final int[][] TONES = {
        {0xFF7C293F, 0xFFFFD9DE, 0xFFFFB2BF},
        {0xFF723600, 0xFFFFDCC6, 0xFFFFB786},
        {0xFF682E76, 0xFFFDD6FF, 0xFFF3AEFF},
        {0xFF0D448E, 0xFFD8E2FF, 0xFFADC7FF},
        {0xFF3F484A, 0xFFDBE4E6, 0xFFBFC8CA},
        {0xFF004E59, 0xFF9EEFFF, 0xFF51D7EE},
        {0xFF005320, 0xFFA3F6AB, 0xFF87D991},
    };

    public static int iconFg(int tone) { return TONES[tone][0]; }
    public static int iconBg(Context c, int tone) { return TONES[tone][night(c) ? 2 : 1]; }

    private static String sysString(String name, String def) {
        try {
            Resources r = Resources.getSystem();
            int id = r.getIdentifier(name, "string", "android");
            String s = id != 0 ? r.getString(id) : null;
            return s == null || s.isEmpty() ? def : s;
        } catch (Throwable t) {
            return def;
        }
    }

    public static Typeface headline() {
        return Typeface.create(sysString("config_headlineFontFamily", "sans-serif"), Typeface.NORMAL);
    }

    public static Typeface headlineMedium() {
        return Typeface.create(sysString("config_headlineFontFamilyMedium", "sans-serif-medium"), Typeface.NORMAL);
    }

    public static Typeface body() {
        return Typeface.create(sysString("config_bodyFontFamily", "sans-serif"), Typeface.NORMAL);
    }
}
