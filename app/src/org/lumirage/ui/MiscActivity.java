package org.lumirage.ui;

import android.os.Bundle;

import org.lumirage.Const;
import org.lumirage.Store;

public class MiscActivity extends BaseActivity {
    @Override protected String pageTitle() { return org.lumirage.common.L.t("Drobne usprawnienia", "Small tweaks"); }

    @Override
    protected void build() {
        Ui.Group nav = Ui.group(this, content, org.lumirage.common.L.t("Kombinacja przycisków", "Button combination"));
        boolean reversed = false;
        // hidden key, throws for normal apps
        try {
            reversed = android.provider.Settings.Secure.getInt(getContentResolver(), "navigationbar_key_order", 0) == 1;
        } catch (Throwable ignored) { }
        String cur = Store.get(this, Const.K_NAV_LAYOUT, "");
        if (cur.isEmpty() && Store.bool(this, Const.K_NAV_CROP, false)) cur = "default+crop";
        try {
            org.lumirage.common.NavEditorView ed = new org.lumirage.common.NavEditorView(this, this, cur, reversed,
                    new org.lumirage.common.NavEditorView.Listener() {
                        @Override public void onLayoutChanged(String layout) {
                            try { getContentResolver().call(Const.CONFIG_URI, "putNavLayout", layout, null); }
                            catch (Throwable t) { android.util.Log.w("Lumirage", "putNavLayout", t); }
                        }
                        @Override public void onCompactChanged(boolean on) { put(Const.K_NAV_COMPACT, on); }
                    });
            ed.addCompactRow(Store.bool(this, Const.K_NAV_COMPACT, false));
            nav.add(ed);
        } catch (Throwable t) {
            android.util.Log.e("Lumirage", "nav editor", t);
            Ui.footer(this, content, org.lumirage.common.L.t("Edytor przycisków nie mógł się otworzyć: ", "The button editor could not open: ") + t);
        }

        Ui.Group pn = Ui.group(this, content, org.lumirage.common.L.t("Rozdzielone panele", "Separate panels"));
        Ui.switchRow(pn, null, org.lumirage.common.L.t("Jednolite tło paneli", "Solid panel background"),
                org.lumirage.common.L.t("Pełne ciemne tło zamiast przezroczystego na rozmyciu",
                        "A solid dark background instead of the translucent one over the blur"),
                Store.bool(this, Const.K_PANEL_SOLID, false), (b, on) -> put(Const.K_PANEL_SOLID, on));
        Ui.switchRow(pn, null, org.lumirage.common.L.t("Przyciski w nagłówku", "Header chips"),
                org.lumirage.common.L.t("Data i ikony stanu jako przyciski przełączające panele, jak u Google",
                        "Date and status icons as chips that switch panels, like Google"),
                Store.bool(this, Const.K_HDR_CHIPS, true), (b, on) -> put(Const.K_HDR_CHIPS, on));
        Ui.switchRow(pn, null, org.lumirage.common.L.t("Duży zegar w powiadomieniach", "Big clock in notifications"),
                org.lumirage.common.L.t("Duża godzina po lewej nad powiadomieniami",
                        "Large time on the left above the notifications"),
                Store.bool(this, Const.K_BIG_CLOCK, true), (b, on) -> put(Const.K_BIG_CLOCK, on));

        Ui.Group dr = Ui.group(this, content, org.lumirage.common.L.t("Szuflada aplikacji", "App drawer"));
        Ui.switchRow(dr, null, org.lumirage.common.L.t("Pasek wyszukiwania na dole", "Search bar at the bottom"),
                org.lumirage.common.L.t("Łatwiej dosięgnąć kciukiem; przesuwa się nad klawiaturę",
                        "Easier to reach with your thumb; moves above the keyboard"),
                Store.bool(this, Const.K_DRAWER_SEARCH_BOTTOM, false), (b, on) -> put(Const.K_DRAWER_SEARCH_BOTTOM, on));
        Ui.switchRow(dr, null, org.lumirage.common.L.t("Strony zamiast listy", "Pages instead of a list"),
                org.lumirage.common.L.t("Aplikacje na poziomych stronach, jak w starszym Androidzie",
                        "Apps on horizontal pages, like older Android versions"),
                Store.bool(this, Const.K_DRAWER_PAGED, false), (b, on) -> put(Const.K_DRAWER_PAGED, on));

        Ui.Group rec = Ui.group(this, content, org.lumirage.common.L.t("Ostatnie aplikacje", "Recent apps"));
        Ui.switchRow(rec, null, org.lumirage.common.L.t("„Wyczyść wszystko” zamiast zrzutu ekranu", "“Clear all” instead of Screenshot"),
                org.lumirage.common.L.t("Przycisk pod listą aplikacji zamyka wszystkie naraz", "The button under the app list closes them all at once"), Store.bool(this, Const.K_RECENTS_CLEAR, false),
                (b, on) -> put(Const.K_RECENTS_CLEAR, on));

        Ui.Group med = pn;
        Ui.switchRow(med, null, org.lumirage.common.L.t("Odtwarzacz w szybkich ustawieniach", "Media player in Quick Settings"),
                org.lumirage.common.L.t("Pełny odtwarzacz z paskiem przewijania pod kafelkami",
                        "The full player with the seek bar under the tiles"),
                Store.bool(this, Const.K_MEDIA_NOTIF, true), (b, on) -> put(Const.K_MEDIA_NOTIF, on));

        Ui.footer(this, content, org.lumirage.common.L.t("Kombinację przycisków znajdziesz też w Ustawieniach → System → Nawigacja w systemie → ", "The button combination is also in Settings → System → Navigation mode → ")
                + org.lumirage.common.L.t("Nawigacja przy użyciu przycisków.", "Button navigation."));
    }

    private void put(String key, boolean on) {
        Bundle b = new Bundle();
        b.putString("value", on ? "1" : "0");
        try { getContentResolver().call(Const.CONFIG_URI, "putMisc", key, b); } catch (Throwable ignored) { }
    }
}
