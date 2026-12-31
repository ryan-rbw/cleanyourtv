package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.Looper;
import android.os.Parcel;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowConnectivityManager;

import java.time.Duration;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** Home starts, and stays up, whatever the theme, the firmware or another app does to it. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class MainActivityTest {
    static final Intent HOME = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Home on screen, then away and destroyed again. */
    private static void startAndLeave(Intent intent) {
        startAndLeave(MainActivity.class, intent);
    }

    private static void startAndLeave(Class<? extends MainActivity> type, Intent intent) {
        ActivityController<? extends MainActivity> home = Robolectric.buildActivity(type, intent).setup();
        idle();
        assertFalse(home.get().isFinishing());
        home.pause().stop().destroy();
    }

    private static String repeat(String text, int times) {
        return String.join("", Collections.nCopies(times, text));
    }

    @Test public void startsWithoutATheme() {
        ThemeFolder.dir();
        startAndLeave(HOME);
    }

    @Test public void startsOnCorruptThemes() {
        for (String json : new String[]{"", "{", "[]", "\u0000", "{\"x\": " + repeat("[", 60_000), "{\"dock_apps\": [NaN]}",
                "{\"columns\": 5}" + repeat(" ", 70_000)}) {
            ThemeFolder.push(com.gathin.tvhome.Config.FILE_NAME, json);
            startAndLeave(HOME);
        }
    }

    @Test public void startsInLanguagesThatDoNotExist() {
        java.util.Locale before = java.util.Locale.getDefault();
        try {
            for (String tag : new String[]{"zz", "qqq-Qaaa-ZZ", "ar-EG-u-nu-bogus", "en-u-ca-bogus-hc-h99", "en-x-private"}) {
                ThemeFolder.config("{\"home_idle_clock_minutes\": 5, \"lunar_date\": true, \"shamsi_date\": true, \"locale\": \"" + tag + "\"}");
                startAndLeave(HOME);
            }
        } finally {
            java.util.Locale.setDefault(before);
        }
    }

    /** Every value of the right type and as hostile as it can be, on Android's own parsers. */
    @Test public void startsOnAHostileTheme() {
        String junk = "\\u202E\\u0000/.:=;%";
        StringBuilder json = new StringBuilder("{\"single_row\": true, \"cinematic_home\": true, \"top_menu\": false");
        for (String key : new String[]{"live_tv_package", "live_tv_action", "live_tv_input_id", "source_panel_service",
                "source_panel_action", "source_panel_extra", "input_action", "input_uri_scheme", "greeting_name", "vpn_app",
                "game_day", "stock_home_redirect", "clock_format", "locale", "glow_style", "glass_style", "wallpaper_order",
                "festival", "greeting", "accent_color", "background_color"}) {
            json.append(", \"").append(key).append("\": \"").append(junk).append('"');
        }
        for (String key : new String[]{"dock_apps", "hidden_apps", "library_apps", "library_excluded_apps", "input_sources",
                "app_keys", "top_bar_apps", "launch_actions", "app_labels", "app_banners", "input_tiles"}) {
            json.append(", \"").append(key).append("\": [\"").append(junk).append("\", \"=\", \"scan:\", \"a=b\", \"/\"]");
        }
        json.append(", \"race_calendar\": [{\"sessions\": [{\"name\": \"RACE\", \"start\": \"")
                .append(java.time.Instant.MAX).append("\"}, {\"name\": \"x\", \"start\": \"")
                .append(java.time.Instant.now()).append("\"}]}]}");
        assertTrue(ThemeFolder.config(json.toString()).overlayApplied);
        startAndLeave(HOME);
    }

    /** What another app can put in an intent: a Parcelable of a class this app does not have. */
    private static Intent withForeignParcelable() {
        Parcel map = Parcel.obtain();
        map.writeInt(1);
        map.writeString(LauncherSettingsActivity.EXTRA_REORDER);
        map.writeInt(4);   // Parcel.VAL_PARCELABLE
        int lengthAt = map.dataPosition();
        if (android.os.Build.VERSION.SDK_INT >= 33) map.writeInt(0);   // the value's length, from Android 13
        int valueAt = map.dataPosition();
        map.writeString("com.example.Missing");
        int end = map.dataPosition();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            map.setDataPosition(lengthAt);
            map.writeInt(end - valueAt);
            map.setDataPosition(end);
        }
        Parcel parcel = Parcel.obtain();
        parcel.writeInt(map.dataSize());
        parcel.writeInt(0x4C444E42);   // BaseBundle.BUNDLE_MAGIC
        parcel.appendFrom(map, 0, map.dataSize());
        parcel.setDataPosition(0);
        Bundle extras = new Bundle();
        extras.readFromParcel(parcel);
        return new Intent(HOME).putExtras(new Bundle()).replaceExtras(extras);
    }

    @Test public void extrasThatCannotBeReadDoNotStopHome() {
        ThemeFolder.dir();
        ActivityController<MainActivity> home = Robolectric.buildActivity(MainActivity.class, withForeignParcelable()).setup();
        home.windowFocusChanged(true);
        idle();
        home.newIntent(withForeignParcelable());
        home.recreate();
        idle();
        assertFalse(home.get().isFinishing());
    }

    /** A network service that refuses, as Android does over its limit of callbacks per app. */
    @Implements(ConnectivityManager.class)
    public static class RefusingConnectivity extends ShadowConnectivityManager {
        @Implementation
        protected void registerDefaultNetworkCallback(ConnectivityManager.NetworkCallback callback) {
            throw new SecurityException("Package android does not belong to 10057");
        }

        @Implementation
        protected void registerNetworkCallback(NetworkRequest request, ConnectivityManager.NetworkCallback callback) {
            throw new RuntimeException("too many requests");
        }

        @Implementation
        protected void unregisterNetworkCallback(ConnectivityManager.NetworkCallback callback) {
            throw new IllegalArgumentException("NetworkCallback was not registered");
        }

        @Implementation
        protected Network[] getAllNetworks() {
            return new Network[0];
        }
    }

    @Config(shadows = RefusingConnectivity.class)
    @Test public void aNetworkServiceThatRefusesDoesNotStopHome() {
        ThemeFolder.dir();
        startAndLeave(HOME);
    }

    /** An input service that fails, as on firmware that has the class but not the service behind it. */
    @Implements(android.media.tv.TvInputManager.class)
    public static class FailingInputs {
        static int asked;

        @Implementation
        protected java.util.List<android.media.tv.TvInputInfo> getTvInputList() {
            asked++;
            throw new NullPointerException("firmware");
        }

        @Implementation
        protected void registerCallback(android.media.tv.TvInputManager.TvInputCallback callback, android.os.Handler handler) {
        }

        @Implementation
        protected void unregisterCallback(android.media.tv.TvInputManager.TvInputCallback callback) {
        }
    }

    /** Robolectric has no input service of its own, so this Home brings one. */
    public static class HomeWithInputs extends MainActivity {
        private final android.media.tv.TvInputManager inputs =
                org.robolectric.shadow.api.Shadow.newInstanceOf(android.media.tv.TvInputManager.class);

        @Override public Object getSystemService(String name) {
            return TV_INPUT_SERVICE.equals(name) ? inputs : super.getSystemService(name);
        }
    }

    @Config(shadows = FailingInputs.class)
    @Test public void anInputServiceThatFailsDoesNotStopHome() {
        ThemeFolder.dir();
        FailingInputs.asked = 0;
        startAndLeave(HomeWithInputs.class, HOME);
        assertTrue("the service was asked", FailingInputs.asked > 0);
    }

    /** Home on a system that refuses every start of another screen. */
    public static class RefusedHome extends MainActivity {
        static RuntimeException refusal;

        @Override public void startActivity(Intent intent) {
            throw refusal;
        }
    }

    /** "view:file:" in launch_actions: Android throws for a file URI, which is neither of the two usual refusals. */
    @Test public void aTopBarAppThatCannotOpenDoesNotStopHome() {
        String app = "com.example.player";
        TestApps.install(app, Intent.CATEGORY_LAUNCHER);
        ThemeFolder.config("{\"top_bar_apps\": [\"" + app + "\"]}");
        RefusedHome.refusal = new android.os.FileUriExposedException("file:///x exposed beyond app");
        RefusedHome home = Robolectric.buildActivity(RefusedHome.class, HOME).setup().get();
        idle();
        android.view.ViewGroup bar = home.findViewById(R.id.topButtons);
        int pressed = 0;
        for (int i = 0; i < bar.getChildCount(); i++) {
            View button = bar.getChildAt(i);
            if (button.getId() == R.id.btnSettings || button.getId() == R.id.btnInputs || button.getId() == R.id.btnWifi
                    || button.getId() == R.id.btnVpn || button.getId() == R.id.btnReorder || button.getId() == R.id.btnLibraryTop) continue;
            button.performClick();
            pressed++;
        }
        assertEquals(1, pressed);
        home.findViewById(R.id.btnSettings).performClick();
    }

    // ---- the idle clock --------------------------------------------------------------------------

    private static Intent afterMinutes(MainActivity home, int minutes) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(minutes));
        return shadowOf(home).getNextStartedActivity();
    }

    @Test public void homeLeftIdleStartsTheClock() {
        ThemeFolder.config("{\"home_idle_clock_minutes\": 5}");
        MainActivity home = Robolectric.buildActivity(MainActivity.class, HOME).setup().get();
        assertNull(afterMinutes(home, 4));
        assertEquals(new ComponentName(home, ClockActivity.class), afterMinutes(home, 2).getComponent());
    }

    @Test public void aKeyStartsTheIdleTimeAgain() {
        ThemeFolder.config("{\"home_idle_clock_minutes\": 5}");
        MainActivity home = Robolectric.buildActivity(MainActivity.class, HOME).setup().get();
        assertNull(afterMinutes(home, 4));
        home.onUserInteraction();
        assertNull(afterMinutes(home, 4));
        assertEquals(new ComponentName(home, ClockActivity.class), afterMinutes(home, 2).getComponent());
    }

    @Test public void theClockStaysAwayWhenOffOrWhenHomeIsNotInFront() {
        ThemeFolder.config("{\"home_idle_clock_minutes\": 0}");
        assertNull(afterMinutes(Robolectric.buildActivity(MainActivity.class, HOME).setup().get(), 1500));
        ThemeFolder.config("{\"home_idle_clock_minutes\": 5}");
        assertNull(afterMinutes(Robolectric.buildActivity(MainActivity.class, HOME).setup().pause().get(), 10));
    }

    @Test public void aRefusedIdleClockDoesNotStopHome() {
        ThemeFolder.config("{\"home_idle_clock_minutes\": 5, \"back_opens_clock\": true}");
        RefusedHome.refusal = new IllegalStateException("firmware");
        RefusedHome home = Robolectric.buildActivity(RefusedHome.class, HOME).setup().get();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(6));
        home.onBackPressed();
    }
}
