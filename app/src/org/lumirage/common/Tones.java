package org.lumirage.common;

import android.graphics.Color;

public final class Tones {
    public final int bg, surface, container, onContainer, accent, onAccent, secondary, tertiary;

    private Tones(int bg, int surface, int container, int onContainer, int accent, int onAccent,
                  int secondary, int tertiary) {
        this.bg = bg; this.surface = surface; this.container = container; this.onContainer = onContainer;
        this.accent = accent; this.onAccent = onAccent; this.secondary = secondary; this.tertiary = tertiary;
    }

    public static Tones of(int seed, String style) {
        float[] hsv = new float[3];
        Color.colorToHSV(seed, hsv);
        float h = hsv[0];
        float chroma, neutral, hue2 = h, hue3 = (h + 60) % 360;
        switch (style) {
            case "SPRITZ": chroma = 0.10f; neutral = 0.04f; break;
            case "VIBRANT": chroma = 0.95f; neutral = 0.25f; hue2 = (h + 15) % 360; break;
            case "EXPRESSIVE": chroma = 0.60f; neutral = 0.18f; h = (h + 240) % 360; hue2 = (h + 30) % 360; hue3 = (h + 120) % 360; break;
            case "RAINBOW": chroma = 0.55f; neutral = 0.0f; break;
            case "FRUIT_SALAD": chroma = 0.65f; neutral = 0.15f; h = (h + 310) % 360; hue2 = (h + 50) % 360; break;
            case "MONOCHROMATIC": chroma = 0f; neutral = 0f; break;
            default: chroma = 0.38f; neutral = 0.08f; break;
        }
        return new Tones(
                hsl(h, neutral, 0.07f),
                hsl(h, neutral, 0.13f),
                hsl(h, chroma * 0.55f, 0.24f),
                hsl(h, chroma * 0.5f, 0.88f),
                hsl(h, chroma, 0.78f),
                hsl(h, chroma, 0.16f),
                hsl(hue2, chroma * 0.45f, 0.70f),
                hsl(hue3, chroma * 0.6f, 0.75f));
    }

    public static int hsl(float h, float s, float l) {
        s = Math.max(0, Math.min(1, s));
        float c = (1 - Math.abs(2 * l - 1)) * s;
        float x = c * (1 - Math.abs((h / 60f) % 2 - 1));
        float m = l - c / 2;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return Color.rgb(Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255));
    }
}
