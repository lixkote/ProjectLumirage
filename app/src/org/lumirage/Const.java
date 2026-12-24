package org.lumirage;

import android.net.Uri;

public final class Const {
    private Const() {}

    public static final String PKG = "org.lumirage";
    public static final String AUTHORITY = "org.lumirage.config";
    public static final Uri CONFIG_URI = Uri.parse("content://" + AUTHORITY);
    public static final String PERM_COMMAND = "org.lumirage.permission.COMMAND";
    public static final String ACTION_COMMAND = "org.lumirage.action.COMMAND";

    public static final String PKG_SYSTEMUI = "com.android.systemui";
    public static final String PKG_THEMEPICKER = "com.android.wallpaper";
    public static final String PKG_LAUNCHER = "com.android.launcher3";
    public static final String PKG_SETTINGS = "com.android.settings";

    public static final String K_DUAL_SHADE = "dual_shade";
    public static final String K_FLAG = "flag:";
    public static final String K_CLOCK_ON = "clock_on";
    // 0..1, 0.5 = center
    public static final String K_CLOCK_BX = "clock_bias_x";
    // part of the screen height
    public static final String K_CLOCK_DY = "clock_dy";
    public static final String K_CLOCK_SCALE = "clock_scale";
    public static final String K_DATE_ALIGN = "date_align";
    public static final String K_ICON_PACK = "icon_pack";
    public static final String K_ICON_PACK_LABEL = "icon_pack_label";
    public static final String K_ICON_MASK = "icon_pack_mask";
    public static final String K_FONT = "font_pkg";
    public static final String K_FONT_LABEL = "font_label";
    public static final String K_PAL_SOURCE = "pal_source";
    public static final String K_PAL_COLOR = "pal_color";
    public static final String K_PAL_STYLE = "pal_style";
    public static final String K_FONTS = "fonts_json";
    public static final String K_CAP = "cap:";
    public static final String K_CAP_SCENE = "cap:scene_container";
    public static final String K_ICON_SHAPE = "icon_pack_shape";
    public static final String K_NAV_CROP = "nav_crop_button";
    public static final String K_RECENTS_CLEAR = "recents_clear_all";
    public static final String K_MEDIA_NOTIF = "media_in_notifs";
    // like "recents,home,back,crop", empty = stock
    public static final String K_NAV_LAYOUT = "nav_layout";
    public static final String K_NAV_COMPACT = "nav_compact";
    public static final String K_DRAWER_SEARCH_BOTTOM = "drawer_search_bottom";
    public static final String K_DRAWER_PAGED = "drawer_paged";
    public static final String K_PANEL_SOLID = "panel_solid";
    // bump every release, resets the qs crash counter
    public static final String BUILD = "1.0.2";
    public static final String K_HDR_CHIPS = "hdr_chips";
    public static final String K_BIG_CLOCK = "hdr_big_clock";
    public static final String[] MISC_KEYS = {K_NAV_CROP, K_RECENTS_CLEAR, K_MEDIA_NOTIF, K_NAV_COMPACT,
            K_DRAWER_SEARCH_BOTTOM, K_DRAWER_PAGED, K_PANEL_SOLID, K_HDR_CHIPS, K_BIG_CLOCK};
    public static final String K_PING_SYSUI = "ping_systemui";
    public static final String K_PING_LAUNCHER = "ping_launcher";
    public static final String K_PING_PICKER = "ping_themepicker";

    public static final String CMD = "cmd";
    public static final String CMD_DUAL_SHADE = "dual_shade";
    public static final String CMD_THEME_PALETTE = "theme_palette";
    public static final String CMD_THEME_FONT = "theme_font";
    public static final String CMD_WINDOW_BLURS = "window_blurs";
    public static final String CMD_RESTART_SYSUI = "restart";
    public static final String CMD_LIST_FONTS = "list_fonts";
    public static final String CMD_QUICK_PULLDOWN = "quick_pulldown";
    public static final String CMD_PARTIAL_SCREENSHOT = "partial_screenshot";

    public static final String THEME_JSON = "theme_customization_overlay_packages";
    public static final String J_SOURCE = "android.theme.customization.color_source";
    public static final String J_PALETTE = "android.theme.customization.system_palette";
    public static final String J_ACCENT = "android.theme.customization.accent_color";
    public static final String J_STYLE = "android.theme.customization.theme_style";
    public static final String J_BOTH = "android.theme.customization.color_both";
    public static final String J_INDEX = "android.theme.customization.color_index";
    public static final String J_FONT = "android.theme.customization.font";
    public static final String J_TS = "_applied_timestamp";

    public static final String[] INTERNAL_FLAGS = {"dual_shade"};

    public static boolean flagAvailable(String flag) {
        if (android.os.Build.VERSION.SDK_INT >= 37) {
            return !flag.equals("qs_material_expressive_tiles") && !flag.equals("spatial_model_app_pushback");
        }
        return true;
    }

    public static final String[][] FLAGS = {
        {"scene_container", org.lumirage.common.L.t("Flexiglass (nowy shade)", "Flexiglass (new shade)"),
         org.lumirage.common.L.t("Nowy silnik powiadomień i QS z Androida 17. Wymagany do rozdzielonych paneli.", "The new Android 17 notifications and QS engine. Required for separate panels.")},
        {"qs_material_expressive_tiles", org.lumirage.common.L.t("Kafelki Material Expressive", "Material Expressive tiles"),
         org.lumirage.common.L.t("Wyłącz, aby wrócić do klasycznych pigułek z Androida 15.", "Turn off to go back to the classic Android 15 pills.")},
        {"notification_shade_blur", org.lumirage.common.L.t("Rozmycie panelu", "Panel blur"),
         org.lumirage.common.L.t("Blur pod powiadomieniami i Szybkimi ustawieniami.", "Blur behind notifications and Quick Settings.")},
        {"spatial_model_app_pushback", org.lumirage.common.L.t("Odpychanie aplikacji", "App pushback"),
         org.lumirage.common.L.t("Efekt cofania/zmniejszania aplikacji przy otwieraniu panelu.", "Apps shrink back when the panel opens.")},
        {"bouncer_ui_revamp", org.lumirage.common.L.t("Nowy ekran PIN/hasła", "New PIN/password screen"),
         org.lumirage.common.L.t("Odświeżony bouncer z rozmyciem.", "The refreshed bouncer with blur.")},
        {"glanceable_hub_blurred_background", org.lumirage.common.L.t("Rozmyte tło Huba", "Blurred Hub background"),
         org.lumirage.common.L.t("Rozmycie tła w trybie widżetów na ekranie blokady.", "Background blur in the lock screen widget mode.")},
    };

    public static String camel(String flag) {
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char c : flag.toCharArray()) {
            if (c == '_') { up = true; continue; }
            sb.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return sb.toString();
    }
}
