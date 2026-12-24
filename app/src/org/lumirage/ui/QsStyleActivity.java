package org.lumirage.ui;

import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.RadioButton;

import org.lumirage.Const;
import org.lumirage.R;
import org.lumirage.Root;
import org.lumirage.Store;
import org.lumirage.common.Sys;

import java.util.ArrayList;
import java.util.List;

public class QsStyleActivity extends BaseActivity {
    private final List<Runnable> mRefresh = new ArrayList<>();

    @Override protected String pageTitle() { return "Wygląd Szybkich ustawień"; }

    @Override
    protected void build() {
        Ui.Group s = Ui.group(this, content, "Styl");
        final RadioButton a16 = Ui.radioRow(s, "Android 16", "Material 3 Expressive – domyślny wygląd LineageOS",
                false, null);
        final RadioButton a15 = Ui.radioRow(s, "Android 15", "Klasyczne pigułki, bez rozmycia i bez odsuwania aplikacji",
                false, null);
        ((android.view.View) a16.getParent()).setOnClickListener(v -> { preset(false); refreshAll(); });
        ((android.view.View) a15.getParent()).setOnClickListener(v -> { preset(true); refreshAll(); });
        mRefresh.add(() -> {
            boolean classic = "0".equals(Store.get(this, Const.K_FLAG + "notification_shade_blur", null));
            a15.setChecked(classic);
            a16.setChecked(!classic);
        });

        Ui.Group g = Ui.group(this, content, "Szczegóły");
        for (String[] f : Const.FLAGS) {
            if (!Const.flagAvailable(f[0]) || "scene_container".equals(f[0])) continue;
            final String flag = f[0];
            final boolean baked = "0".equals(Store.get(this, Const.K_CAP + flag, null));
            final LSwitch sw = Ui.switchRow(g, null, f[1],
                    baked ? "Wbudowane na stałe w tej kompilacji LineageOS" : f[2], true, null);
            if (baked) {
                sw.setEnabled(false);
                ((android.view.View) sw.getParent()).setEnabled(false);
                ((android.view.View) sw.getParent()).setAlpha(0.6f);
            }
            sw.setOnCheckedChangeListener((b, on) -> Store.put(this, Const.K_FLAG + flag, on ? null : "0"));
            mRefresh.add(() -> {
                sw.setOnCheckedChangeListener(null);
                sw.setChecked(!"0".equals(Store.get(this, Const.K_FLAG + flag, null)));
                sw.setOnCheckedChangeListener((b, on) -> Store.put(this, Const.K_FLAG + flag, on ? null : "0"));
            });
        }

        Ui.Group w = Ui.group(this, content, "Cały system");
        int disabled = 0;
        try { disabled = Settings.Global.getInt(getContentResolver(), "disable_window_blurs", 0); } catch (Throwable ignored) { }
        Ui.switchRow(w, null, "Rozmycie okien", "Blur w oknach dialogowych i ekranie ostatnich aplikacji",
                disabled == 0, (b, on) -> {
                    Bundle x = new Bundle();
                    x.putBoolean("on", on);
                    Store.command(this, Const.CMD_WINDOW_BLURS, x);
                });
        Ui.row(w, icon(R.drawable.ic_lm_restart, Sys.GREY), "Zastosuj zmiany",
                "Uruchamia ponownie interfejs systemu", v -> {
                    persist();
                    Store.command(this, Const.CMD_RESTART_SYSUI, null);
                });
        Ui.footer(this, content, android.os.Build.VERSION.SDK_INT >= 37
                ? "W Androidzie 17 kafelki Material Expressive są na stałe częścią systemu, dlatego styl "
                        + "Androida 15 wyłącza tu tylko rozmycie i nowy ekran blokady PIN."
                : "Zmiany stylu są stosowane po ponownym uruchomieniu interfejsu. Jeśli masz roota, "
                        + "Lumirage zapisze je też trwale w systemie flag.");
        refreshAll();
    }

    private void preset(boolean classic) {
        String v = classic ? "0" : null;
        Bundle x = new Bundle();
        x.putBoolean("on", !classic);
        Store.command(this, Const.CMD_WINDOW_BLURS, x);
        Store.put(this, Const.K_FLAG + "qs_material_expressive_tiles", v,
                Const.K_FLAG + "notification_shade_blur", v,
                Const.K_FLAG + "spatial_model_app_pushback", v,
                Const.K_FLAG + "bouncer_ui_revamp", v,
                Const.K_FLAG + "glanceable_hub_blurred_background", v);
    }

    private void refreshAll() { for (Runnable r : mRefresh) r.run(); }

    private void persist() {
        StringBuilder sb = new StringBuilder();
        for (String[] f : Const.FLAGS) {
            if (!Const.flagAvailable(f[0]) || "scene_container".equals(f[0])) continue;
            String v = Store.get(this, Const.K_FLAG + f[0], null);
            sb.append(Root.flagScript(f[0], v == null ? null : "1".equals(v))).append('\n');
        }
        new Thread(() -> Root.run(sb.toString())).start();
    }
}
