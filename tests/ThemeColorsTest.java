package io.github.marketlite;

import java.util.Locale;

/** Standalone (no Android, JUnit, or -ea). Check the final 8-bit colours, not a pre-rounding target. */
public final class ThemeColorsTest {
    private static int seeds;
    private static double minimum = 21.0;

    private static double linear(int s) {
        double n = (s & 255) / 255.0;
        return n <= .04045 ? n / 12.92 : Math.pow((n + .055) / 1.055, 2.4);
    }
    private static double luminance(int c) {
        return .2126 * linear(c >> 16) + .7152 * linear(c >> 8) + .0722 * linear(c);
    }
    private static void contrast(int seed, int fg, int bg) {
        double x = luminance(fg), y = luminance(bg);
        double ratio = (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
        if (ratio < 4.5 || (fg >>> 24) != 255 || (bg >>> 24) != 255) {
            throw new AssertionError(String.format(Locale.ROOT, "seed=%08x fg=%08x bg=%08x contrast=%.8f", seed, fg, bg, ratio));
        }
        minimum = Math.min(minimum, ratio);
    }
    private static void check(int seed) {
        ThemeColors p = new ThemeColors(seed);
        for (int bg : new int[]{p.background, p.surface, p.secondary, p.selection}) {
            contrast(seed, p.ink, bg);
            contrast(seed, p.muted, bg);
            contrast(seed, p.accent, bg);
            contrast(seed, p.border, bg);
        }
        contrast(seed, p.onHero, p.hero);
        contrast(seed, p.onPrimary, p.accent);
        contrast(seed, p.onPrimary, p.primaryPressed);
        if (p.hero != (seed | 0xff000000) || p.surface != 0xffffffff || p.primaryPressed == p.accent) {
            throw new AssertionError("Unexpected surface or button state for " + Integer.toHexString(seed));
        }
        seeds++;
    }
    public static void testExtremeSeeds() {
        for (int seed : new int[]{0xff000000, 0xffffffff, 0xffff0000, 0xff00ff00, 0xff0000ff,
                0xffffff00, 0xff00ffff, 0xffff00ff, 0xff808080, 0xff757575, 0xff767676,
                0xff777777, 0x00ffffff, 0x40000000, 0x7fffff00, ThemeColors.DEFAULT_SEED}) check(seed);
        for (int gray = 0; gray <= 255; gray++) check(0xff000000 | gray * 0x010101);
    }
    public static void testColorGrid() {
        for (int r = 0; r < 256; r += 17) for (int g = 0; g < 256; g += 17)
            for (int b = 0; b < 256; b += 17) check(0xff000000 | (r << 16) | (g << 8) | b);
    }
    public static void main(String[] args) {
        testExtremeSeeds();
        testColorGrid();
        System.out.printf(Locale.ROOT, "ThemeColors: %d seeds passed; minimum contrast %.8f:1%n", seeds, minimum);
    }
}
