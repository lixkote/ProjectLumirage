package org.lumirage.ui;

import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import org.lumirage.Const;
import org.lumirage.Fonts;
import org.lumirage.Root;
import org.lumirage.Store;

import java.util.ArrayList;
import java.util.List;

public class FontActivity extends BaseActivity {
    private final List<RadioButton> mRadios = new ArrayList<>();
    private String mSel;
    private LSwitch mApps;

    @Override protected String pageTitle() { return org.lumirage.common.L.t("Czcionka", "Font"); }

    @Override
    protected void build() {
        mSel = Store.get(this, Const.K_FONT, "default");
        Ui.Group g = Ui.group(this, content, org.lumirage.common.L.t("Czcionka systemowa", "System font"));
        for (final Fonts.Font f : Fonts.ALL) {
            String label = "default".equals(f.id) ? f.label + org.lumirage.common.L.t(" (domyślna)", " (default)") : f.label;
            final RadioButton rb = Ui.radioRow(g, label, org.lumirage.common.L.t("Zażółć gęślą jaźń 0123", "The quick brown fox 0123"), f.id.equals(mSel), null);
            View row = (View) rb.getParent();
            LinearLayout texts = (LinearLayout) ((LinearLayout) row).getChildAt(1);
            ((TextView) texts.getChildAt(1)).setTypeface(Fonts.typeface(this, f));
            ((TextView) texts.getChildAt(1)).setTextSize(16);
            row.setOnClickListener(v -> {
                mSel = f.id;
                for (RadioButton r : mRadios) r.setChecked(r == rb);
            });
            mRadios.add(rb);
        }
        Ui.Group o = Ui.group(this, content, null);
        mApps = Ui.switchRow(o, null, org.lumirage.common.L.t("Również w aplikacjach", "In apps too"),
                org.lumirage.common.L.t("Zastępuje też Roboto, domyślną czcionkę aplikacji", "Also replaces Roboto, the default app font"), Store.bool(this, "font_roboto", true), null);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.END);
        bar.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), 0);
        bar.addView(Ui.button(this, org.lumirage.common.L.t("Zastosuj", "Apply"), true, v -> apply()));
        content.addView(bar, Ui.matchWrap());
        Ui.footer(this, content, org.lumirage.common.L.t("Czcionki Lato i Rubik pochodzą z LineageOS 23.0. Zmiana podmienia Google Sans ", "The Lato and Rubik fonts come from LineageOS 23.0. The change replaces Google Sans ")
                + org.lumirage.common.L.t("Flex bez modyfikowania partycji systemowej (moduł Magisk / KernelSU / APatch) i wymaga ", "Flex without modifying the system partition (Magisk / KernelSU / APatch module) and needs ")
                + org.lumirage.common.L.t("ponownego uruchomienia telefonu.", "a phone restart."));
    }

    private void apply() {
        final String id = mSel;
        final boolean apps = mApps.isChecked();
        toast(org.lumirage.common.L.t("Przygotowuję czcionkę…", "Preparing the font…"));
        new Thread(() -> {
            int r = Fonts.apply(this, id, apps);
            runOnUiThread(() -> {
                if (r == 0) {
                    Store.put(this, Const.K_FONT, id, Const.K_FONT_LABEL, Fonts.byId(id).label, "font_roboto", apps ? "1" : "0");
                    new AlertDialog.Builder(this)
                            .setTitle(org.lumirage.common.L.t("Uruchomić ponownie?", "Restart now?"))
                            .setMessage(org.lumirage.common.L.t("Nowa czcionka zostanie użyta po ponownym uruchomieniu telefonu.", "The new font will be used after the phone restarts."))
                            .setPositiveButton(org.lumirage.common.L.t("Uruchom ponownie", "Restart"), (d, w) -> new Thread(Root::reboot).start())
                            .setNegativeButton(org.lumirage.common.L.t("Później", "Later"), null)
                            .show();
                } else {
                    String msg = r == 1 ? org.lumirage.common.L.t("Zmiana czcionki wymaga roota (Magisk, KernelSU lub APatch).", "Changing the font requires root (Magisk, KernelSU or APatch).")
                            : r == 3 ? org.lumirage.common.L.t("Ta kompilacja nie zawiera Google Sans Flex, więc nie ma czego podmienić.", "This build doesn't include Google Sans Flex, so there is nothing to replace.")
                            : org.lumirage.common.L.t("Nie udało się zapisać modułu czcionki.", "Couldn't write the font module.");
                    new AlertDialog.Builder(this).setTitle(org.lumirage.common.L.t("Czcionka", "Font")).setMessage(msg)
                            .setPositiveButton(android.R.string.ok, null).show();
                }
            });
        }).start();
    }
}
