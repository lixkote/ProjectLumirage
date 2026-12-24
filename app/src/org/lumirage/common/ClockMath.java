package org.lumirage.common;

// same math for the lock screen and the preview
public final class ClockMath {
    private ClockMath() {}

    public static final float DY_MIN = -0.2f, DY_MAX = 0.6f, SCALE_MIN = 0.4f, SCALE_MAX = 2f;

    public static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }

    public static float screenHeight(float w) {
        android.util.DisplayMetrics m = android.content.res.Resources.getSystem().getDisplayMetrics();
        float ratio = m.widthPixels > 0 ? Math.max(m.heightPixels, m.widthPixels) / (float) Math.min(m.heightPixels, m.widthPixels) : 2f;
        return w * ratio;
    }

    public static float margin(float w, float left, float cw, boolean small) {
        return small ? left : Math.max(0, Math.min(left, w - (left + cw)));
    }

    public static float travel(float w, float left, float cw, boolean small, float scale) {
        float m = margin(w, left, cw, small);
        return Math.max(1f, w - 2 * m - cw * scale);
    }

    public static float[] translation(float w, float left, float cw, boolean small, float bias, float dy, float scale) {
        float m = margin(w, left, cw, small);
        float targetLeft = m + clamp(bias, 0, 1) * Math.max(0, w - 2 * m - cw * scale);
        return new float[]{targetLeft - left, clamp(dy, DY_MIN, DY_MAX) * screenHeight(w)};
    }
}
