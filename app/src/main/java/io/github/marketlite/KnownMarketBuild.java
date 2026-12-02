package io.github.marketlite;

/** Store builds, not OS names, select the profile. All callers share the same routing decision. */
final class KnownMarketBuild {
    static final String PACKAGE = "com.xiaomi.market";

    private KnownMarketBuild() {}

    static boolean isMainProcess(String packageName, String processName) {
        return PACKAGE.equals(packageName) && PACKAGE.equals(processName);
    }

    static boolean matches(String versionName, long versionCode) {
        return "4.131.s.00".equals(versionName) && versionCode == 40008780L;
    }

    static void dispatch(String versionName, long versionCode, Runnable verified, Runnable compatible) {
        if (matches(versionName, versionCode)) verified.run();
        else compatible.run();
    }
}
