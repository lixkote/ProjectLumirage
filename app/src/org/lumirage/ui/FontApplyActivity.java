package org.lumirage.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;

import org.lumirage.Const;
import org.lumirage.Fonts;
import org.lumirage.Root;
import org.lumirage.Store;

public class FontApplyActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String id = getIntent().getStringExtra("font");
        final Fonts.Font f = Fonts.byId(id == null ? "default" : id);
        if (f.id.equals(Store.get(this, Const.K_FONT, "default"))) { finish(); return; }
        new AlertDialog.Builder(this)
                .setTitle(org.lumirage.common.L.t("Zmienić czcionkę na ", "Change the font to ") + f.label + "?")
                .setMessage(org.lumirage.common.L.t("Czcionka systemowa zmieni się po ponownym uruchomieniu telefonu.", "The system font will change after the phone restarts."))
                .setPositiveButton(org.lumirage.common.L.t("Uruchom ponownie", "Restart"), (d, w) -> apply(f, true))
                .setNeutralButton(org.lumirage.common.L.t("Później", "Later"), (d, w) -> apply(f, false))
                .setNegativeButton(android.R.string.cancel, (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void apply(final Fonts.Font f, final boolean reboot) {
        final boolean apps = Store.bool(this, "font_roboto", true);
        new Thread(() -> {
            int r = Fonts.apply(this, f.id, apps);
            runOnUiThread(() -> {
                if (r == 0) {
                    Store.put(this, Const.K_FONT, f.id, Const.K_FONT_LABEL, f.label);
                    if (reboot) new Thread(Root::reboot).start();
                    finish();
                } else {
                    new AlertDialog.Builder(this).setTitle(org.lumirage.common.L.t("Czcionka", "Font"))
                            .setMessage(r == 1 ? org.lumirage.common.L.t("Zmiana czcionki wymaga roota (Magisk, KernelSU lub APatch).", "Changing the font requires root (Magisk, KernelSU or APatch).")
                                    : org.lumirage.common.L.t("Nie udało się zapisać modułu czcionki.", "Couldn't write the font module."))
                            .setPositiveButton(android.R.string.ok, (d, w) -> finish())
                            .setOnCancelListener(d -> finish()).show();
                }
            });
        }).start();
    }
}
