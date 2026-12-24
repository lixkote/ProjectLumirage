package org.lumirage.ui;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;

import org.lumirage.Const;
import org.lumirage.R;
import org.lumirage.Store;
import org.lumirage.common.IconPack;
import org.lumirage.common.Sys;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class IconPackActivity extends BaseActivity {
    private final List<RadioButton> mPacks = new ArrayList<>();
    private final List<RadioButton> mShapes = new ArrayList<>();

    @Override protected String pageTitle() { return org.lumirage.common.L.t("Paczka ikon", "Icon pack"); }

    @Override
    protected void build() {
        String cur = Store.get(this, Const.K_ICON_PACK, "");
        Ui.Group g = Ui.group(this, content, org.lumirage.common.L.t("Paczka ikon", "Icon pack"));
        add(g, "", org.lumirage.common.L.t("Systemowe", "System"), null, cur.isEmpty());
        PackageManager pm = getPackageManager();
        for (Map.Entry<String, String> e : IconPack.installed(this).entrySet()) {
            Drawable ic = null;
            try { ic = pm.getApplicationIcon(e.getKey()); } catch (Throwable ignored) { }
            add(g, e.getKey(), e.getValue(), ic, e.getKey().equals(cur));
        }
        Ui.row(g, icon(R.drawable.ic_lm_icons, Sys.BLUE), org.lumirage.common.L.t("Pobierz więcej paczek", "Get more icon packs"), org.lumirage.common.L.t("Sklep Play", "Play Store"), v -> {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=icon%20pack&c=apps"));
            try { startActivity(i); } catch (Throwable t) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=icon%20pack&c=apps")));
            }
        });

        String shape = Store.get(this, Const.K_ICON_SHAPE, "crop");
        Ui.Group s = Ui.group(this, content, org.lumirage.common.L.t("Kształt ikon", "Icon shape"));
        mShapes.add(Ui.radioRow(s, org.lumirage.common.L.t("Dopasuj do kształtu", "Fit to shape"),
                org.lumirage.common.L.t("Powiększa ikonę z paczki i przycina ją do kształtu ikon systemu", "Enlarges the pack icon and crops it to the system icon shape"), "crop".equals(shape), null));
        mShapes.add(Ui.radioRow(s, org.lumirage.common.L.t("Oryginalny", "Original"),
                org.lumirage.common.L.t("Ikony dokładnie takie, jak w paczce – bez maski i tła", "Icons exactly as in the pack – no mask or background"), "original".equals(shape), null));
        ((View) mShapes.get(0).getParent()).setOnClickListener(v -> setShape("crop"));
        ((View) mShapes.get(1).getParent()).setOnClickListener(v -> setShape("original"));

        Ui.Group o = Ui.group(this, content, org.lumirage.common.L.t("Aplikacje spoza paczki", "Apps missing from the pack"));
        Ui.switchRow(o, null, org.lumirage.common.L.t("Dopasuj pozostałe ikony", "Theme the other icons"),
                org.lumirage.common.L.t("Nakłada tło, maskę i nakładkę z paczki na ikony, których w niej brakuje", "Applies the pack's background, mask and overlay to icons it doesn't include"),
                Store.bool(this, Const.K_ICON_MASK, true),
                (b, on) -> Store.put(this, Const.K_ICON_MASK, on ? "1" : "0"));
        Ui.footer(this, content, org.lumirage.common.L.t("Ekran główny uruchomi się ponownie i przebuduje ikony po każdej zmianie.", "The home screen restarts and rebuilds its icons after every change."));
    }

    private void add(Ui.Group g, final String pkg, final String label, Drawable icon, boolean on) {
        final RadioButton rb = Ui.radioRow(g, label, null, on, null);
        LinearLayout row = (LinearLayout) rb.getParent();
        if (icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(icon);
            LinearLayout.LayoutParams p = Ui.lp(Ui.dp(this, 40), Ui.dp(this, 40));
            p.leftMargin = Ui.dp(this, 12);
            row.addView(iv, p);
        }
        row.setOnClickListener(v -> {
            for (RadioButton r : mPacks) r.setChecked(r == rb);
            Store.put(this, Const.K_ICON_PACK, pkg, Const.K_ICON_PACK_LABEL, pkg.isEmpty() ? org.lumirage.common.L.t("Systemowe", "System") : label);
        });
        mPacks.add(rb);
    }

    private void setShape(String s) {
        mShapes.get(0).setChecked("crop".equals(s));
        mShapes.get(1).setChecked("original".equals(s));
        Store.put(this, Const.K_ICON_SHAPE, s);
    }
}
