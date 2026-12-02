package io.github.marketlite;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/** Controls only this module's launcher alias, never its package or settings activity. */
public final class LauncherIcon {
    // The installed application ID differs from the Java namespace used for the alias.
    private static final ComponentName ALIAS = new ComponentName(
            "io.github.w999w.marketlite", "io.github.marketlite.LauncherAlias");

    private LauncherIcon() {}

    /** Returns the alias state reported by Android, not the launcher's cached icon. */
    public static boolean visible(Context context) {
        PackageManager pm = context.getPackageManager();
        int state = pm.getComponentEnabledSetting(ALIAS);
        switch (state) {
            case PackageManager.COMPONENT_ENABLED_STATE_DEFAULT:
                try {
                    return pm.getActivityInfo(ALIAS, PackageManager.MATCH_DISABLED_COMPONENTS).enabled;
                } catch (PackageManager.NameNotFoundException e) {
                    throw new IllegalStateException("Launcher alias missing: " + ALIAS, e);
                }
            case PackageManager.COMPONENT_ENABLED_STATE_ENABLED:
                return true;
            case PackageManager.COMPONENT_ENABLED_STATE_DISABLED:
            case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER:
            case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED:
                return false;
            default:
                throw new IllegalStateException("Unknown launcher alias state: " + state);
        }
    }

    /** Enable or disable the desktop entry; callers can re-read visible() after this call. */
    public static void setVisible(Context context, boolean show) {
        if (visible(context) == show) return;
        context.getPackageManager().setComponentEnabledSetting(ALIAS,
                show ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
    }
}
