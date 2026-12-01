package io.github.marketlite;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

final class MarketVersion {
    static final String PACKAGE = "com.xiaomi.market";

    static PackageInfo installed(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(PACKAGE, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static long code(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    static boolean matchesLegacy(PackageInfo info) {
        return info != null && "4.131.s.00".equals(info.versionName) && code(info) == 40008780L;
    }
}
