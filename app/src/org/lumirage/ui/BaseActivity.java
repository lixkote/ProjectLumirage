package org.lumirage.ui;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.lumirage.R;
import org.lumirage.common.Sys;

public abstract class BaseActivity extends Activity {
    protected LinearLayout content;
    private TextView mBigTitle, mBarTitle;
    private LinearLayout mBar;

    protected abstract String pageTitle();
    protected boolean showBack() { return true; }
    protected abstract void build();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getActionBar() != null) getActionBar().hide();
        Window w = getWindow();
        final int bg = Sys.bg(this);
        w.getDecorView().setBackgroundColor(bg);
        w.setStatusBarColor(0);
        w.setNavigationBarColor(0);
        if (!Sys.night(this)) {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);
        final ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sv.addView(content, new ViewGroup.LayoutParams(-1, -2));
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        mBar = new LinearLayout(this);
        mBar.setGravity(Gravity.CENTER_VERTICAL);
        mBar.setBackgroundColor(bg);
        if (showBack()) mBar.addView(backButton(), new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 64)));
        mBarTitle = Ui.text(this, pageTitle(), 22, Sys.onSurface(this));
        mBarTitle.setTypeface(Sys.titleLargeEmph());
        mBarTitle.setSingleLine(true);
        mBarTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mBarTitle.setAlpha(0f);
        mBarTitle.setPadding(showBack() ? 0 : Ui.dp(this, 24), 0, Ui.dp(this, 24), 0);
        mBar.addView(mBarTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(mBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        setContentView(root);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            mBar.setPadding(i.left, i.top, i.right, 0);
            content.setPadding(i.left, i.top + Ui.dp(this, 64), i.right, i.bottom + Ui.dp(this, 32));
            return WindowInsets.CONSUMED;
        });

        mBigTitle = Ui.text(this, pageTitle(), 36, Sys.onSurface(this));
        mBigTitle.setTypeface(Sys.displaySmallEmph());
        mBigTitle.setPadding(Ui.dp(this, 24), Ui.dp(this, 48), Ui.dp(this, 24), Ui.dp(this, 32));
        content.addView(mBigTitle, Ui.matchWrap());

        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            float limit = mBigTitle.getBottom() - Ui.dp(this, 32);
            float f = limit <= 0 ? 0 : Math.max(0, Math.min(1, (y - limit * 0.55f) / (limit * 0.45f)));
            mBarTitle.setAlpha(f);
            mBigTitle.setAlpha(1 - f);
            mBar.setElevation(y > 0 ? Ui.dp(this, 0) : 0);
        });
        build();
    }

    private View backButton() {
        ImageView back = new ImageView(this);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Sys.containerHighest(this));
        circle.setSize(Ui.dp(this, 40), Ui.dp(this, 40));
        Drawable arrow = getDrawable(R.drawable.ic_lm_back_expressive).mutate();
        arrow.setTint(Sys.onSurfaceVariant(this));
        LayerDrawable ld = new LayerDrawable(new Drawable[] {circle, arrow});
        int in = Ui.dp(this, 12);
        ld.setLayerInset(1, in, in, in, in);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        back.setImageDrawable(new RippleDrawable(android.content.res.ColorStateList.valueOf(
                Sys.onSurface(this) & 0x1FFFFFFF), ld, mask));
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        back.setContentDescription(org.lumirage.common.L.t("Wstecz", "Back"));
        back.setOnClickListener(v -> finish());
        return back;
    }

    protected void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    protected Drawable icon(int res, int tone) { return Ui.homepageIcon(this, res, tone); }
}
