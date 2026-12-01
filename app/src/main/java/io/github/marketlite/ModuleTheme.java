package io.github.marketlite;

import android.content.Context;
import android.content.SharedPreferences;

/** Local appearance preferences for the settings app; not part of the module configuration. */
public final class ModuleTheme {
    private ModuleTheme() {}
    private static final String PREFS = "module_ui_appearance";
    private static final String FLAT = "flat", COLOR = "seed";
    private static int cachedSeed = ThemeColors.DEFAULT_SEED;
    private static ThemeColors cachedPalette = new ThemeColors(cachedSeed);

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
    public static boolean flat(Context c) { return prefs(c).getBoolean(FLAT, false); }
    /** Exact seed as selected; only the drawn roles are forced opaque. */
    public static int color(Context c) { return prefs(c).getInt(COLOR, ThemeColors.DEFAULT_SEED); }
    static synchronized ThemeColors palette(Context c) {
        int seed = color(c);
        if (seed != cachedSeed) {
            cachedPalette = new ThemeColors(seed);
            cachedSeed = seed;
        }
        return cachedPalette;
    }
    public static int accent(Context c) { return flat(c) ? palette(c).accent : 0xff394e9c; }
    public static int ink(Context c) { return flat(c) ? palette(c).ink : 0xff172941; }
    public static int muted(Context c) { return flat(c) ? palette(c).muted : 0xff4e627b; }
    public static int onHero(Context c) { return flat(c) ? palette(c).onHero : 0xff172941; }
    public static int onPrimary(Context c) { return flat(c) ? palette(c).onPrimary : 0xffffffff; }
    public static void setFlat(Context c, boolean value) { prefs(c).edit().putBoolean(FLAT, value).apply(); }
    public static void setColor(Context c, int seed) { prefs(c).edit().putInt(COLOR, seed).apply(); }
    public static void reset(Context c) { prefs(c).edit().clear().apply(); }
}
