package org.lumirage.common;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Segmented extends LinearLayout {
    public interface Listener { void onSelected(int index); }

    private final TextView[] mItems;
    private int mSel = -1;
    private Listener mListener;

    public Segmented(Context c, String[] labels, int selected, Listener l) {
        super(c);
        mListener = l;
        setOrientation(HORIZONTAL);
        mItems = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = new TextView(c);
            t.setText(labels[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(14);
            t.setTypeface(Sys.labelLarge());
            t.setSingleLine(true);
            t.setMinHeight(dp(48));
            t.setPadding(dp(12), 0, dp(12), 0);
            t.setOnClickListener(v -> {
                if (idx == mSel) return;
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                setSelected(idx);
                if (mListener != null) mListener.onSelected(idx);
            });
            LayoutParams lp = new LayoutParams(0, dp(48), 1f);
            if (i > 0) lp.leftMargin = dp(2);
            addView(t, lp);
            mItems[i] = t;
        }
        setSelected(selected);
    }

    public void setSelected(int idx) {
        mSel = idx;
        Context c = getContext();
        int n = mItems.length;
        float full = dp(24), inner = dp(8);
        for (int i = 0; i < n; i++) {
            boolean on = i == idx;
            float l = on || i == 0 ? full : inner, r = on || i == n - 1 ? full : inner;
            GradientDrawable g = new GradientDrawable();
            g.setColor(on ? Sys.primary(c) : Sys.containerHighest(c));
            g.setCornerRadii(new float[] {l, l, r, r, r, r, l, l});
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            mask.setCornerRadii(new float[] {l, l, r, r, r, r, l, l});
            mItems[i].setBackground(new RippleDrawable(ColorStateList.valueOf(
                    (on ? Sys.onPrimary(c) : Sys.onSurface(c)) & 0x1FFFFFFF), g, mask));
            mItems[i].setTextColor(on ? Sys.onPrimary(c) : Sys.onSurface(c));
            mItems[i].setSelected(on);
        }
    }

    public int selected() { return mSel; }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
