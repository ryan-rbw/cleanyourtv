package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.TransactionTooLargeException;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** The exported market://launch activity: any app can send it anything, and it runs in Home's process. */
@RunWith(RobolectricTestRunner.class)
public class AppLaunchActivityTest {
    private static final String APP = "com.example.player";

    /** What the activity starts for this intent; it must always be finished afterwards. */
    private static Intent started(Class<? extends AppLaunchActivity> activity, Intent intent) {
        AppLaunchActivity a = Robolectric.buildActivity(activity, intent).create().get();
        assertTrue("finished", a.isFinishing());
        return shadowOf(a).getNextStartedActivity();
    }

    private static Intent started(String uri) {
        return started(AppLaunchActivity.class, new Intent(Intent.ACTION_VIEW, uri == null ? null : Uri.parse(uri)));
    }

    @Test public void opensTheTvEntryFirst() {
        TestApps.install(APP, Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER);
        assertEquals(new ComponentName(APP, APP + ".LEANBACK_LAUNCHER"), started("market://launch?id=" + APP).getComponent());
    }

    @Test public void opensThePhoneEntryOfAnAppWithoutATvOne() {
        TestApps.install(APP, Intent.CATEGORY_LAUNCHER);
        assertEquals(new ComponentName(APP, APP + ".LAUNCHER"), started("market://launch?id=" + APP).getComponent());
        assertEquals(new ComponentName(APP, APP + ".LAUNCHER"), started("market://launch/?id=" + APP).getComponent());
    }

    @Test public void anOpaqueUriOpensNothing() {
        assertNull(started("mailto:x"));
        assertNull(started("market:launch?id=" + APP));
    }

    @Test public void anIntentWithoutAUriOpensNothing() {
        assertNull(started((String) null));
        assertNull(started(AppLaunchActivity.class, new Intent()));
    }

    @Test public void anotherSchemeOrHostOpensNothing() {
        TestApps.install(APP, Intent.CATEGORY_LAUNCHER);
        assertNull(started("https://launch?id=" + APP));
        assertNull(started("market://details?id=" + APP));
        assertNull(started("//launch?id=" + APP));
        assertNull(started("market:///?id=" + APP));
    }

    @Test public void aMissingBlankOrMalformedIdOpensNothing() {
        assertNull(started("market://launch"));
        assertNull(started("market://launch?id"));
        assertNull(started("market://launch?id="));
        assertNull(started("market://launch?id=%20"));
        assertNull(started("market://launch?id=%00%FF%"));
        assertNull(started("market://launch?id=../../x"));
        assertNull(started("market://launch?id=" + APP + "/.Player"));
        assertNull(started("market://launch?id=com.example." + String.join("", Collections.nCopies(100_000, "a"))));
    }

    @Test public void anAppThatIsNotInstalledOpensNothing() {
        assertNull(started("market://launch?id=com.example.absent"));
    }

    public static class Refused extends AppLaunchActivity {
        static RuntimeException refusal;

        @Override public void startActivity(Intent intent) {
            throw refusal;
        }
    }

    @Test public void aRefusedStartFinishesQuietly() {
        TestApps.install(APP, Intent.CATEGORY_LAUNCHER);
        for (RuntimeException refusal : new RuntimeException[]{new android.content.ActivityNotFoundException(),
                new SecurityException("not exported"), new IllegalStateException("firmware"),
                new RuntimeException("system", new TransactionTooLargeException())}) {
            Refused.refusal = refusal;
            assertNull(started(Refused.class, new Intent(Intent.ACTION_VIEW, Uri.parse("market://launch?id=" + APP))));
        }
    }
}
