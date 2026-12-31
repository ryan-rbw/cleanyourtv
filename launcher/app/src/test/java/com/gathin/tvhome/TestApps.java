package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;

import org.robolectric.shadows.ShadowPackageManager;

import static org.robolectric.Shadows.shadowOf;

/** Other apps on the TV, for the Robolectric tests. */
final class TestApps {
    private TestApps() {
    }

    /** Installs pkg with one launchable activity per category, named after it: pkg.LAUNCHER, pkg.LEANBACK_LAUNCHER. */
    static void install(String pkg, String... categories) {
        ShadowPackageManager pm = shadowOf(ThemeFolder.context().getPackageManager());
        for (String category : categories) {
            ComponentName name = new ComponentName(pkg, pkg + "." + category.substring(category.lastIndexOf('.') + 1));
            pm.addActivityIfNotPresent(name);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(category);
            pm.addIntentFilterForActivity(name, filter);
        }
    }
}
