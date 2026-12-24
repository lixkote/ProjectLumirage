package org.lumirage.ui;

import android.content.Intent;
import android.widget.TextView;

import org.lumirage.Const;
import org.lumirage.R;
import org.lumirage.Store;
import org.lumirage.common.Sys;

public class MainActivity extends BaseActivity {
    private TextView mPanels, mQs, mFont, mIcons, mStatus, mClock;

    @Override protected String pageTitle() { return "Project Lumirage"; }
    @Override protected boolean showBack() { return false; }

    @Override
    protected void build() {
        TextView intro = Ui.text(this, org.lumirage.common.L.t("Rozświetl zakamarki swojego LineageOS. Opcje, które Google schował, ", "Light up every corner of your LineageOS. Options Google hid ")
                + org.lumirage.common.L.t("a Lineage po drodze zgubił, wracają dokładnie tam, gdzie powinny być.", "and Lineage lost along the way are back exactly where they belong."), 16, Sys.onSurfaceVariant(this));
        intro.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 24), Ui.dp(this, 8));
        intro.setLineSpacing(0, 1.2f);
        content.addView(intro, Ui.matchWrap());

        Ui.Group g1 = Ui.group(this, content, org.lumirage.common.L.t("Panel", "Panel"));
        mPanels = Ui.row(g1, icon(R.drawable.ic_lm_panels, Sys.PINK), org.lumirage.common.L.t("Powiadomienia i Szybkie ustawienia", "Notifications & Quick Settings"), "",
                v -> go(PanelsActivity.class));
        mQs = Ui.row(g1, icon(R.drawable.ic_lm_tune, Sys.ORANGE), org.lumirage.common.L.t("Drobne usprawnienia", "Small tweaks"), "",
                v -> go(MiscActivity.class));

        Ui.Group g2 = Ui.group(this, content, org.lumirage.common.L.t("Personalizacja", "Personalization"));
        mClock = Ui.row(g2, icon(R.drawable.ic_lm_clock, Sys.CYAN), org.lumirage.common.L.t("Zegar na ekranie blokady", "Lock screen clock"), "",
                v -> go(ClockActivity.class));
        mFont = Ui.row(g2, icon(R.drawable.ic_lm_font, Sys.PURPLE), org.lumirage.common.L.t("Czcionka", "Font"), "", v -> go(FontActivity.class));
        mIcons = Ui.row(g2, icon(R.drawable.ic_lm_icons, Sys.BLUE), org.lumirage.common.L.t("Paczka ikon", "Icon pack"), "", v -> go(IconPackActivity.class));

        Ui.Group g3 = Ui.group(this, content, "System");
        Ui.row(g3, icon(R.drawable.ic_lm_restart, Sys.GREY), org.lumirage.common.L.t("Uruchom ponownie interfejs", "Restart system UI"),
                org.lumirage.common.L.t("Restart SystemUI – stosuje zmiany flag", "Restarts SystemUI – applies flag changes"), v -> {
                    Store.command(this, Const.CMD_RESTART_SYSUI, null);
                    toast(org.lumirage.common.L.t("Restartuję SystemUI…", "Restarting SystemUI…"));
                });
        mStatus = Ui.row(g3, icon(R.drawable.ic_lm_about, Sys.GREY), org.lumirage.common.L.t("Stan modułu", "Module status"), "", null);
    }

    private void openWallpaperStyle() {
        Intent i = new Intent(Intent.ACTION_SET_WALLPAPER).setPackage(Const.PKG_THEMEPICKER);
        try { startActivity(i); } catch (Throwable t) {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), org.lumirage.common.L.t("Tapeta i styl", "Wallpaper & style")));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean sys = Store.hookAlive(this, Const.K_PING_SYSUI);
        boolean la = Store.hookAlive(this, Const.K_PING_LAUNCHER);
        boolean tp = Store.hookAlive(this, Const.K_PING_PICKER);
        StringBuilder sb = new StringBuilder();
        if (sys && la && tp) sb.append(org.lumirage.common.L.t("Aktywny w SystemUI, Trebuchecie i Tapecie i stylu", "Active in SystemUI, Trebuchet and Wallpaper & style"));
        else {
            sb.append(org.lumirage.common.L.t("Aktywny w: ", "Active in: "));
            String sep = "";
            if (sys) { sb.append("SystemUI"); sep = ", "; }
            if (la) { sb.append(sep).append("Trebuchet"); sep = ", "; }
            if (tp) { sb.append(sep).append(org.lumirage.common.L.t("Tapeta i styl", "Wallpaper & style")); sep = ", "; }
            if (sep.isEmpty()) sb.setLength(0);
            if (sb.length() == 0) sb.append(org.lumirage.common.L.t("Nieaktywny – włącz moduł w LSPosed i uruchom ponownie telefon", "Inactive – enable the module in LSPosed and restart the phone"));
        }
        mStatus.setText(sb);
        boolean dual = Store.bool(this, Const.K_DUAL_SHADE, false);
        mPanels.setText(dual ? org.lumirage.common.L.t("Rozdzielone", "Separate") : org.lumirage.common.L.t("Połączone (klasyczne)", "Combined (classic)"));
        int on = 0;
        for (String k : Const.MISC_KEYS) if (Store.bool(this, k, Const.K_MEDIA_NOTIF.equals(k))) on++;
        mQs.setText(org.lumirage.common.L.t("Pasek nawigacji, ostatnie aplikacje, multimedia", "Navigation bar, recent apps, media") + (on > 0 ? org.lumirage.common.L.t(" · włączone: ", " · enabled: ") + on : ""));
        mFont.setText(Store.get(this, Const.K_FONT_LABEL, "Google Sans Flex"));
        mIcons.setText(Store.get(this, Const.K_ICON_PACK_LABEL, org.lumirage.common.L.t("Systemowe", "System")));
        mClock.setText(Store.bool(this, Const.K_CLOCK_ON, false) ? org.lumirage.common.L.t("Własne położenie", "Custom position") : org.lumirage.common.L.t("Domyślne położenie", "Default position"));
    }

    private void go(Class<?> c) { startActivity(new Intent(this, c)); }
}
