package org.lumirage.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.graphics.Path;
import android.graphics.Matrix;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import org.lumirage.common.Sys;

public final class Ui {
    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    public static LinearLayout.LayoutParams matchWrap() { return lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }

    public static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Sys.body());
        return t;
    }

    public static final class Group {
        final LinearLayout box;
        final Context c;
        Group(Context c, LinearLayout box) { this.c = c; this.box = box; }

        public View add(View row) {
            LinearLayout.LayoutParams p = matchWrap();
            if (box.getChildCount() > 0) p.topMargin = dp(c, 2);
            box.addView(row, p);
            restyle();
            return row;
        }

        void restyle() {
            int n = box.getChildCount();
            float big = dp(c, 20), small = dp(c, 4);
            for (int i = 0; i < n; i++) {
                View v = box.getChildAt(i);
                float top = i == 0 ? big : small, bot = i == n - 1 ? big : small;
                GradientDrawable g = new GradientDrawable();
                g.setColor(Sys.tile(c));
                g.setCornerRadii(new float[] {top, top, top, top, bot, bot, bot, bot});
                GradientDrawable mask = new GradientDrawable();
                mask.setColor(0xFFFFFFFF);
                mask.setCornerRadii(new float[] {top, top, top, top, bot, bot, bot, bot});
                v.setBackground(new RippleDrawable(ColorStateList.valueOf(Sys.onSurface(c) & 0x1FFFFFFF), g, mask));
            }
        }
    }

    public static Group group(Context c, LinearLayout parent, String title) {
        if (title != null) {
            TextView t = text(c, title, 14, Sys.primary(c));
            t.setTypeface(Sys.titleSmallEmph());
            t.setPadding(dp(c, 24), dp(c, 24), dp(c, 24), dp(c, 12));
            parent.addView(t, matchWrap());
        }
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams p = matchWrap();
        p.leftMargin = dp(c, 16);
        p.rightMargin = dp(c, 16);
        if (title == null) p.topMargin = dp(c, 16);
        parent.addView(box, p);
        return new Group(c, box);
    }

    public static Drawable homepageIcon(Context c, int res, int tone) {
        int size = dp(c, 40);
        Path mask = new AdaptiveIconDrawable(new ColorDrawable(0), new ColorDrawable(0)).getIconMask();
        Path scaled = new Path(mask);
        Matrix m = new Matrix();
        m.setScale(size / 100f, size / 100f);
        scaled.transform(m);
        ShapeDrawable bg = new ShapeDrawable(new PathShape(scaled, size, size));
        bg.getPaint().setColor(Sys.iconBg(c, tone));
        bg.setIntrinsicWidth(size);
        bg.setIntrinsicHeight(size);
        Drawable fg = c.getDrawable(res).mutate();
        fg.setTint(Sys.iconFg(tone));
        LayerDrawable ld = new LayerDrawable(new Drawable[] {bg, fg});
        int inset = dp(c, 8);
        ld.setLayerInset(1, inset, inset, inset, inset);
        return ld;
    }

    private static LinearLayout rowBase(Context c, Drawable icon) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, 72));
        r.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        if (icon != null) {
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(icon);
            LinearLayout.LayoutParams p = lp(dp(c, 40), dp(c, 40));
            p.rightMargin = dp(c, 16);
            r.addView(iv, p);
        }
        return r;
    }

    private static LinearLayout texts(Context c, LinearLayout r, String title, String summary, TextView[] out) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView ti = text(c, title, 16, Sys.onSurface(c));
        ti.setTypeface(Sys.titleMedium());
        ti.setLineSpacing(0, 1.15f);
        t.addView(ti);
        TextView su = text(c, summary == null ? "" : summary, 14, Sys.onSurfaceVariant(c));
        su.setTypeface(Sys.bodyMedium());
        su.setLineSpacing(0, 1.1f);
        su.setVisibility(summary == null ? View.GONE : View.VISIBLE);
        t.addView(su);
        if (out != null) { out[0] = ti; out[1] = su; }
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return t;
    }

    public static TextView row(Group g, Drawable icon, String title, String summary, View.OnClickListener l) {
        Context c = g.c;
        LinearLayout r = rowBase(c, icon);
        TextView[] tv = new TextView[2];
        texts(c, r, title, summary, tv);
        if (l != null) r.setOnClickListener(l);
        g.add(r);
        return tv[1];
    }

    public static LSwitch switchRow(Group g, Drawable icon, String title, String summary, boolean on,
                                    CompoundButton.OnCheckedChangeListener l) {
        Context c = g.c;
        LinearLayout r = rowBase(c, icon);
        texts(c, r, title, summary, null);
        final LSwitch s = new LSwitch(c);
        s.setChecked(on);
        s.setOnCheckedChangeListener(l);
        LinearLayout.LayoutParams p = lp(-2, -2);
        p.leftMargin = dp(c, 16);
        r.addView(s, p);
        r.setOnClickListener(v -> s.toggle());
        g.add(r);
        return s;
    }

    public static RadioButton radioRow(Group g, String title, String summary, boolean on, View.OnClickListener l) {
        Context c = g.c;
        LinearLayout r = rowBase(c, null);
        RadioButton rb = new RadioButton(c);
        rb.setChecked(on);
        rb.setClickable(false);
        rb.setButtonTintList(ColorStateList.valueOf(Sys.primary(c)));
        LinearLayout.LayoutParams p = lp(-2, -2);
        p.rightMargin = dp(c, 12);
        r.addView(rb, 0, p);
        texts(c, r, title, summary, null);
        r.setOnClickListener(v -> { if (l != null) l.onClick(v); });
        g.add(r);
        return rb;
    }

    public static void footer(Context c, LinearLayout parent, CharSequence s) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(c, 24), dp(c, 20), dp(c, 24), dp(c, 12));
        ImageView iv = new ImageView(c);
        Drawable d = c.getDrawable(org.lumirage.R.drawable.ic_lm_info).mutate();
        d.setTint(Sys.onSurfaceVariant(c));
        iv.setImageDrawable(d);
        r.addView(iv, lp(dp(c, 24), dp(c, 24)));
        TextView t = text(c, s, 14, Sys.onSurfaceVariant(c));
        t.setTypeface(Sys.bodyMedium());
        t.setPadding(0, dp(c, 16), 0, 0);
        t.setLineSpacing(0, 1.15f);
        r.addView(t);
        parent.addView(r, matchWrap());
    }

    public static TextView button(Context c, String s, boolean filled, View.OnClickListener l) {
        TextView b = text(c, s, 14, filled ? Sys.onPrimary(c) : Sys.onSecondaryContainer(c));
        b.setTypeface(Sys.labelLarge());
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 24), dp(c, 12), dp(c, 24), dp(c, 12));
        b.setMinHeight(dp(c, 48));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(filled ? Sys.primary(c) : Sys.secondaryContainer(c));
        bg.setCornerRadius(dp(c, 100));
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(c, 100));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, mask));
        b.setOnClickListener(l);
        return b;
    }
}
