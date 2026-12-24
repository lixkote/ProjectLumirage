package org.lumirage.common;

import android.content.ClipData;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.lumirage.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// lg style button combination editor
public final class NavEditorView extends LinearLayout {
    public interface Listener {
        void onLayoutChanged(String layout);
        default void onCompactChanged(boolean compact) {}
    }

    public static final String[] SYSTEM = {"back", "home", "recents"};
    public static final String[] OPTIONAL = {"crop", "notifs"};
    public static final int MAX = 5;

    private final Context mRes;
    private final Listener mListener;
    private final LinearLayout mBar, mTray;
    private final TextView mTrayEmpty;
    private List<String> mOrder = new ArrayList<>();
    private List<String> mSnapshot;
    private String mDragKey;
    private boolean mDragFromTray;

    public NavEditorView(Context host, Context res, String layout, boolean reversedDefault, Listener l) {
        super(host);
        mRes = res;
        mListener = l;
        setOrientation(VERTICAL);
        int pad = dp(16);
        setPadding(pad, dp(8), pad, dp(8));

        mOrder = parse(layout, reversedDefault);

        mBar = new LinearLayout(host);
        mBar.setOrientation(HORIZONTAL);
        mBar.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Sys.containerHighest(host));
        bg.setCornerRadius(dp(28));
        mBar.setBackground(bg);
        mBar.setPadding(dp(8), 0, dp(8), 0);
        addView(mBar, new LayoutParams(-1, dp(72)));
        mBar.setOnDragListener(this::onBarDrag);

        TextView hint = text(host, org.lumirage.common.L.t("Przytrzymaj i przeciągnij przycisk, aby zmienić kolejność. ", "Touch and hold a button, then drag it to change the order. ")
                + org.lumirage.common.L.t("Przeciągnij w dół, aby go usunąć.", "Drag it down to remove it."), 14, Sys.onSurfaceVariant(host));
        LayoutParams hp = new LayoutParams(-1, -2);
        hp.topMargin = dp(12);
        addView(hint, hp);

        TextView tt = text(host, org.lumirage.common.L.t("Dostępne przyciski", "Available buttons"), 14, Sys.primary(host));
        tt.setTypeface(Sys.titleSmallEmph());
        LayoutParams tp = new LayoutParams(-1, -2);
        tp.topMargin = dp(20);
        tp.bottomMargin = dp(8);
        addView(tt, tp);

        FrameLayout trayBox = new FrameLayout(host);
        GradientDrawable tbg = new GradientDrawable();
        tbg.setCornerRadius(dp(20));
        tbg.setStroke(dp(1), Sys.outlineVariant(host));
        tbg.setColor(Color.TRANSPARENT);
        trayBox.setBackground(tbg);
        trayBox.setMinimumHeight(dp(88));
        mTray = new LinearLayout(host);
        mTray.setOrientation(HORIZONTAL);
        mTray.setGravity(Gravity.CENTER);
        trayBox.addView(mTray, new FrameLayout.LayoutParams(-1, -1));
        mTrayEmpty = text(host, org.lumirage.common.L.t("Wszystkie przyciski są na pasku", "All buttons are on the bar"), 14, Sys.onSurfaceVariant(host));
        mTrayEmpty.setGravity(Gravity.CENTER);
        trayBox.addView(mTrayEmpty, new FrameLayout.LayoutParams(-1, -1));
        addView(trayBox, new LayoutParams(-1, dp(96)));
        trayBox.setOnDragListener(this::onTrayDrag);

        TextView reset = text(host, org.lumirage.common.L.t("Przywróć domyślne", "Restore defaults"), 14, Sys.primary(host));
        reset.setTypeface(Sys.labelLarge());
        reset.setPadding(0, dp(16), 0, dp(4));
        reset.setOnClickListener(v -> {
            mOrder = parse("", reversedDefault);
            render();
            if (mListener != null) mListener.onLayoutChanged("");
        });
        addView(reset, new LayoutParams(-2, -2));
        render();
    }

    private static List<String> parse(String layout, boolean reversed) {
        List<String> out = new ArrayList<>();
        if (layout != null && !layout.isEmpty() && !layout.startsWith("default")) {
            for (String k : layout.split(",")) if (!k.trim().isEmpty() && !out.contains(k.trim())) out.add(k.trim());
        }
        for (String s : SYSTEM) if (!out.contains(s)) out.clear();
        if (out.isEmpty()) {
            out.addAll(reversed ? Arrays.asList("recents", "home", "back") : Arrays.asList(SYSTEM));
            if (layout != null && layout.contains("+crop")) out.add("crop");
        }
        return out;
    }

    private String serialize() {
        return String.join(",", mOrder);
    }

    private void render() {
        mBar.removeAllViews();
        for (String k : mOrder) {
            ImageView iv = icon(k, 26);
            iv.setAlpha(k.equals(mDragKey) ? 0.25f : 1f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            mBar.addView(iv, lp);
            iv.setOnLongClickListener(v -> startDrag(v, k, false));
            iv.setContentDescription(label(k));
        }
        mTray.removeAllViews();
        int shown = 0;
        for (String k : OPTIONAL) {
            if (mOrder.contains(k)) continue;
            shown++;
            LinearLayout chip = new LinearLayout(getContext());
            chip.setOrientation(VERTICAL);
            chip.setGravity(Gravity.CENTER);
            ImageView iv = icon(k, 26);
            chip.addView(iv, new LinearLayout.LayoutParams(dp(48), dp(40)));
            TextView t = text(getContext(), label(k), 12, Sys.onSurfaceVariant(getContext()));
            t.setGravity(Gravity.CENTER);
            chip.addView(t, new LinearLayout.LayoutParams(-2, -2));
            chip.setOnLongClickListener(v -> startDrag(v, k, true));
            chip.setOnClickListener(v -> {
                if (mOrder.size() >= MAX) return;
                mOrder.add(k);
                commit();
            });
            chip.setContentDescription(org.lumirage.common.L.t("Dodaj: ", "Add: ") + label(k));
            mTray.addView(chip, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        mTrayEmpty.setVisibility(shown == 0 ? VISIBLE : GONE);
    }

    private ImageView icon(String k, int dp) {
        ImageView iv = new ImageView(getContext());
        Drawable d = null;
        try { d = mRes.getDrawable(iconRes(k)).mutate(); } catch (Throwable ignored) { }
        if (d != null) d.setTint(Sys.onSurface(getContext()));
        iv.setImageDrawable(d);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int p = dp(Math.max(0, 48 - dp) / 2);
        iv.setPadding(p, p, p, p);
        return iv;
    }

    private static int iconRes(String k) {
        switch (k) {
            case "back": return R.drawable.ic_nav_back;
            case "home": return R.drawable.ic_nav_home;
            case "recents": return R.drawable.ic_nav_recents;
            case "crop": return R.drawable.ic_nav_crop;
            default: return R.drawable.ic_nav_notifs;
        }
    }

    public static String label(String k) {
        switch (k) {
            case "back": return org.lumirage.common.L.t("Wstecz", "Back");
            case "home": return org.lumirage.common.L.t("Ekran główny", "Home");
            case "recents": return org.lumirage.common.L.t("Ostatnie", "Recents");
            case "crop": return org.lumirage.common.L.t("Wycinek ekranu", "Screen crop");
            default: return org.lumirage.common.L.t("Powiadomienia", "Notifications");
        }
    }

    private boolean startDrag(View v, String key, boolean fromTray) {
        mSnapshot = new ArrayList<>(mOrder);
        mDragKey = key;
        mDragFromTray = fromTray;
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        v.startDragAndDrop(ClipData.newPlainText("lumirage-nav", key), new View.DragShadowBuilder(v), key, 0);
        render();
        return true;
    }

    private int slotAt(float x) {
        int n = Math.max(1, mOrder.size());
        float w = (mBar.getWidth() - mBar.getPaddingLeft() - mBar.getPaddingRight()) / (float) n;
        int i = (int) ((x - mBar.getPaddingLeft()) / Math.max(1f, w));
        return Math.max(0, Math.min(n - 1, i));
    }

    private boolean onBarDrag(View v, DragEvent e) {
        if (mDragKey == null) return false;
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return true;
            case DragEvent.ACTION_DRAG_ENTERED:
                if (!mOrder.contains(mDragKey)) {
                    if (mOrder.size() >= MAX) return true;
                    mOrder.add(slotAt(e.getX()), mDragKey);
                    render();
                }
                return true;
            case DragEvent.ACTION_DRAG_LOCATION: {
                int to = slotAt(e.getX());
                int from = mOrder.indexOf(mDragKey);
                if (from >= 0 && from != to) {
                    mOrder.remove(from);
                    mOrder.add(to, mDragKey);
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    render();
                }
                return true;
            }
            case DragEvent.ACTION_DRAG_EXITED:
                if (mDragFromTray) { mOrder.remove(mDragKey); render(); }
                return true;
            case DragEvent.ACTION_DROP:
                if (!mOrder.contains(mDragKey)) return false;
                endDrag(true);
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                if (mDragKey != null) endDrag(e.getResult());
                return true;
        }
        return true;
    }

    private boolean onTrayDrag(View v, DragEvent e) {
        if (mDragKey == null) return false;
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return true;
            case DragEvent.ACTION_DROP:
                if (Arrays.asList(SYSTEM).contains(mDragKey)) return false;
                mOrder.remove(mDragKey);
                endDrag(true);
                return true;
        }
        return true;
    }

    private void endDrag(boolean ok) {
        if (!ok && mSnapshot != null) mOrder = mSnapshot;
        mDragKey = null;
        mSnapshot = null;
        commit();
    }

    private void commit() {
        render();
        if (mListener != null) mListener.onLayoutChanged(serialize());
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static TextView text(Context c, String s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Sys.bodyMedium());
        return t;
    }

    public void addCompactRow(boolean on) {
        Context c = getContext();
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(4));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(VERTICAL);
        TextView t = text(c, org.lumirage.common.L.t("Ściśnięty układ", "Compact layout"), 16, Sys.onSurface(c));
        t.setTypeface(Sys.bodyLarge());
        texts.addView(t);
        texts.addView(text(c, org.lumirage.common.L.t("Standardowe odstępy jak w zwykłym pasku zamiast szerokich slotów", "Standard spacing like the regular bar instead of wide slots"), 14,
                Sys.onSurfaceVariant(c)));
        row.addView(texts, new LayoutParams(0, -2, 1f));
        final org.lumirage.ui.LSwitch sw = new org.lumirage.ui.LSwitch(c);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> { if (mListener != null) mListener.onCompactChanged(v); });
        LayoutParams sp = new LayoutParams(-2, -2);
        sp.leftMargin = dp(16);
        row.addView(sw, sp);
        row.setOnClickListener(v -> sw.toggle());
        addView(row, getChildCount() - 1, new LayoutParams(-1, -2));
    }

    @SuppressWarnings("unused")
    private static ViewGroup.LayoutParams wrap() { return new ViewGroup.LayoutParams(-2, -2); }
}
