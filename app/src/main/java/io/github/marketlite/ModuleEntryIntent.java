package io.github.marketlite;

import android.content.ComponentName;
import android.content.Intent;

/** Shared public settings route. This intent can only navigate; it cannot change preferences. */
final class ModuleEntryIntent {
    static final String CATEGORY = "de.robv.android.xposed.category.MODULE_SETTINGS";
    private static final String EXTRA = "io.github.marketlite.OPEN_SETTINGS";
    private ModuleEntryIntent() {}
    static Intent settings() {
        return new Intent(Intent.ACTION_MAIN).addCategory(CATEGORY)
                .setComponent(new ComponentName("io.github.w999w.marketlite", "io.github.marketlite.MainActivity"))
                .putExtra(EXTRA, true);
    }
    static boolean isSettings(Intent i) {
        return i != null && Intent.ACTION_MAIN.equals(i.getAction()) && i.hasCategory(CATEGORY);
    }
}
