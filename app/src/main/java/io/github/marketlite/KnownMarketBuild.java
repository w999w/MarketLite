package io.github.marketlite;

/** The rules match the store build, independent of the OS version. */
final class KnownMarketBuild {
    private KnownMarketBuild() {}

    static boolean matches(String versionName, long versionCode) {
        return "4.131.s.00".equals(versionName) && versionCode == 40008780L;
    }
}
