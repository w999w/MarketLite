package io.github.marketlite;

/** Opaque sRGB roles for the settings UI. No Android runtime is needed to derive or test them. */
final class ThemeColors {
    static final int DEFAULT_SEED = 0xff23c699;
    private static final int WHITE = 0xffffffff;
    final int background, surface, hero, secondary, selection, border;
    final int accent, primaryPressed, ink, muted, onPrimary, onHero;

    ThemeColors(int seed) {
        int rgb = seed | 0xff000000;
        // A little neutral ink keeps even a pure white seed's surfaces distinguishable.
        int tint = mix(rgb, 0xff252c34, .22);
        surface = WHITE;
        background = mix(0xfff7f7f7, tint, .025);
        hero = rgb;
        // Mid-tone seeds can contrast with neither ordinary ink nor white: black is
        // the guaranteed fallback whenever white fails the 4.5:1 threshold.
        double light = luminance(hero) + .05;
        int graphite = 0xff17202c;
        onHero = light >= 4.5 * (luminance(graphite) + .05) ? graphite
                : 1.05 >= 4.5 * light ? WHITE : 0xff000000;
        secondary = mix(WHITE, tint, .13);
        selection = mix(WHITE, tint, .20);
        // Cover all light surfaces, even for near-white seeds. Hero has its own foreground.
        int darkest = luminance(selection) < luminance(background) ? selection : background;
        accent = legible(rgb, darkest);
        ink = legible(mix(0xff17202c, rgb, .06), darkest);
        muted = legible(mix(0xff58606c, rgb, .12), darkest);
        border = accent;
        onPrimary = WHITE;
        primaryPressed = luminance(accent) < .025 ? mix(accent, WHITE, .12) : mix(accent, 0xff000000, .20);
    }

    /** Preserve an already legible hue; otherwise darken only as far as needed. */
    private static int legible(int color, int light) {
        double limit = (luminance(light) + .05) / 4.5 - .05;
        if (luminance(color) <= limit) return color;
        // With one operand black, each channel increases monotonically with this scale.
        int lo = 0, hi = 255;
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (luminance(mix(0xff000000, color, mid / 255.0)) <= limit) lo = mid;
            else hi = mid;
        }
        return mix(0xff000000, color, lo / 255.0);
    }

    private static int mix(int a, int b, double t) {
        return 0xff000000 | (channel(a >>> 16, b >>> 16, t) << 16)
                | (channel(a >>> 8, b >>> 8, t) << 8) | channel(a, b, t);
    }
    private static int channel(int a, int b, double t) {
        a &= 255;
        b &= 255;
        return (int) Math.round(a + (b - a) * t);
    }
    private static double linear(int channel) {
        double s = (channel & 255) / 255.0;
        return s <= .04045 ? s / 12.92 : Math.pow((s + .055) / 1.055, 2.4);
    }
    private static double luminance(int color) {
        return .2126 * linear(color >>> 16) + .7152 * linear(color >>> 8) + .0722 * linear(color);
    }
}
