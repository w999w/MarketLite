package io.github.marketlite;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

final class MarketVersion {
    static final String PACKAGE = KnownMarketBuild.PACKAGE;

    static PackageInfo installed(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(PACKAGE, 0);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    static long code(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    static void dispatch(PackageInfo info, Runnable verified, Runnable compatible) {
        KnownMarketBuild.dispatch(info == null ? null : info.versionName,
                info == null ? 0L : code(info), verified, compatible);
    }

    static boolean matchesKnownBuild(PackageInfo info) {
        return info != null && KnownMarketBuild.matches(info.versionName, code(info));
    }
}
