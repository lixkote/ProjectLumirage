package org.lumirage.ui;

import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.lumirage.Const;
import org.lumirage.Store;
import org.lumirage.common.Sys;

public class ClockActivity extends BaseActivity {
    private LSwitch mOn;

    @Override protected String pageTitle() { return org.lumirage.common.L.t("Zegar na ekranie blokady", "Lock screen clock"); }

    @Override
    protected void build() {
        Ui.Group g = Ui.group(this, content, null);
        mOn = Ui.switchRow(g, null, org.lumirage.common.L.t("Własne położenie zegara", "Custom clock position"),
                org.lumirage.common.L.t("Data i pogoda przesuwają się razem z zegarem", "The date and weather move together with the clock"),
                Store.bool(this, Const.K_CLOCK_ON, false), (b, on) -> Store.put(this, Const.K_CLOCK_ON, on ? "1" : "0"));
        Ui.Group al = Ui.group(this, content, org.lumirage.common.L.t("Wyrównanie", "Alignment"));
        float bx = Store.flt(this, Const.K_CLOCK_BX, 0.5f);
        segRow(al, org.lumirage.common.L.t("Zegar", "Clock"),
                bx < 0.03f ? 0 : bx > 0.97f ? 2 : Math.abs(bx - 0.5f) < 0.02f ? 1 : -1, i -> {
                    Store.put(this, Const.K_CLOCK_ON, "1", Const.K_CLOCK_BX, i == 0 ? "0" : i == 1 ? "0.5" : "1");
                    recreate();
                });
        String da = Store.get(this, Const.K_DATE_ALIGN, "start");
        segRow(al, org.lumirage.common.L.t("Data względem zegara", "Date relative to the clock"),
                "center".equals(da) ? 1 : "end".equals(da) ? 2 : 0,
                i -> Store.put(this, Const.K_DATE_ALIGN, i == 0 ? "start" : i == 1 ? "center" : "end"));
        Ui.Group p = Ui.group(this, content, org.lumirage.common.L.t("Położenie i rozmiar", "Position and size"));
        slider(p, org.lumirage.common.L.t("W poziomie", "Horizontal"), Const.K_CLOCK_BX, 0f, 1f, 0.5f, v -> v < 0.03f ? org.lumirage.common.L.t("Do lewej", "Left") : v > 0.97f ? org.lumirage.common.L.t("Do prawej", "Right")
                : Math.abs(v - 0.5f) < 0.02f ? org.lumirage.common.L.t("Na środku", "Centre") : Math.round(v * 100) + "%");
        slider(p, org.lumirage.common.L.t("W pionie", "Vertical"), Const.K_CLOCK_DY, -0.15f, 0.55f, 0f, v -> (v >= 0 ? "+" : "") + Math.round(v * 100) + org.lumirage.common.L.t("% wysokości ekranu", "% of screen height"));
        slider(p, org.lumirage.common.L.t("Rozmiar", "Size"), Const.K_CLOCK_SCALE, 0.5f, 1.6f, 1f, v -> Math.round(v * 100) + "%");
        Ui.row(p, null, org.lumirage.common.L.t("Przywróć domyślne", "Restore defaults"), null, v -> {
            Store.put(this, Const.K_CLOCK_BX, "0.5", Const.K_CLOCK_DY, "0", Const.K_CLOCK_SCALE, "1");
            recreate();
        });
        Ui.footer(this, content, org.lumirage.common.L.t("Zmiany widać od razu na ekranie blokady. Na wyświetlaczu Always-on zegar ", "Changes show up on the lock screen right away. On the always-on display the clock ")
                + org.lumirage.common.L.t("zostaje w domyślnym miejscu, bo system przesuwa go tam, chroniąc ekran przed wypaleniem.", "stays in its default place, because the system moves it there to protect the screen from burn-in."));
    }

    interface Fmt { String f(float v); }

    private void segRow(Ui.Group g, String title, int sel, org.lumirage.common.Segmented.Listener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView t = Ui.text(this, title, 18, Sys.onSurface(this));
        t.setTypeface(Sys.headline());
        r.addView(t);
        org.lumirage.common.Segmented seg = new org.lumirage.common.Segmented(this, new String[] {
                org.lumirage.common.L.t("Do lewej", "Left"), org.lumirage.common.L.t("Na środku", "Centre"),
                org.lumirage.common.L.t("Do prawej", "Right")}, sel, l);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(this, 12);
        r.addView(seg, lp);
        g.add(r);
    }

    private void slider(Ui.Group g, String title, final String key, final float min, final float max, float def, final Fmt fmt) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 8));
        TextView t = Ui.text(this, title, 18, Sys.onSurface(this));
        t.setTypeface(Sys.headline());
        r.addView(t);
        final TextView s = Ui.text(this, "", 14, Sys.onSurfaceVariant(this));
        r.addView(s);
        SeekBar sb = new SeekBar(this);
        sb.setMax(1000);
        float v0 = Store.flt(this, key, def);
        sb.setProgress(Math.round((v0 - min) / (max - min) * 1000));
        s.setText(fmt.f(v0));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean u) {
                float v = min + (max - min) * p / 1000f;
                if (key.equals(Const.K_CLOCK_BX) && Math.abs(v - 0.5f) < 0.02f) v = 0.5f;
                s.setText(fmt.f(v));
                if (u) {
                    if (!mOn.isChecked()) mOn.setChecked(true);
                    Store.put(ClockActivity.this, key, String.valueOf(v));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(this, 8);
        r.addView(sb, lp);
        g.add(r);
    }
}
