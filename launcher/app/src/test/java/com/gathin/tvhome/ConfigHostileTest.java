package com.gathin.tvhome;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.time.Instant;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** A corrupt or hostile config.json (another app can write it on Android 10) never stops Home from starting. */
@RunWith(RobolectricTestRunner.class)
public class ConfigHostileTest {
    private static String repeat(String text, int times) {
        return String.join("", Collections.nCopies(times, text));
    }

    private static void assertIgnored(String json) {
        Config config = ThemeFolder.config(json);
        assertFalse(config.overlayApplied);
        assertEquals(ThemeFolder.context().getResources().getInteger(R.integer.columns), config.columns);
    }

    @Test public void unreadableJsonIsIgnored() {
        assertIgnored("");
        assertIgnored("{\"columns\": 5");
        assertIgnored("[1, 2]");
        assertIgnored("null");
        assertIgnored("\u0000\uFFFD\u0001");
    }

    @Test public void aFileOver64KbIsIgnored() {
        assertIgnored("{\"columns\": 5}" + repeat(" ", 64 * 1024));
    }

    @Test public void aFileOf64KbIsRead() {
        String json = "{\"columns\": 5}";
        assertEquals(5, ThemeFolder.config(json + repeat(" ", 64 * 1024 - json.length())).columns);
    }

    @Test public void aFolderInPlaceOfTheFileIsIgnored() {
        assertTrue(new File(ThemeFolder.dir(), Config.FILE_NAME).mkdirs());
        assertFalse(Config.load(ThemeFolder.context()).overlayApplied);
    }

    /** The JSON parser calls itself for each level, and running out of stack is an Error, not an Exception. */
    @Test public void nestingDeepEnoughToExhaustTheStackIsIgnored() {
        assertIgnored("{\"x\": " + repeat("[", 60_000));
        assertIgnored("{\"x\": " + repeat("[", 30_000) + repeat("]", 30_000) + "}");
    }

    /** JSON has no infinity: the parser refuses it in an object, but takes NaN in a list and cannot write it back. */
    @Test public void numbersThatCannotBeWrittenBackDoNotStopHome() {
        assertIgnored("{\"columns\": 5, \"sky_intensity\": 1e999}");
        assertEquals(6, ThemeFolder.config("{\"columns\": 6, \"other\": [NaN]}").columns);
        assertEquals(7, ThemeFolder.config("{\"columns\": 7, \"dock_apps\": [1e999, \"a.b\"]}").columns);
    }

    /** 4294967301 is 5 in the low 32 bits. */
    @Test public void numbersTooBigForAnIntAreOutOfRange() {
        int columns = ThemeFolder.context().getResources().getInteger(R.integer.columns);
        assertEquals(columns, ThemeFolder.config("{\"columns\": 4294967301}").columns);
        assertEquals(0, ThemeFolder.config("{\"input_key_keycodes\": [4294967301]}").inputKeycodes.length);
    }

    private static RaceWeekend.State raceNow(String start) {
        return RaceWeekend.at(ThemeFolder.config("{\"race_calendar\": [{\"name\": \"GP\", \"sessions\": "
                + "[{\"name\": \"RACE\", \"start\": \"" + start + "\"}]}]}").raceCalendar, Instant.now());
    }

    /** Instant.parse takes them, and the panel's "twelve hours before" then has no instant to stand for it. */
    @Test public void sessionsAtTheEndsOfTimeAreLeftOut() {
        assertNull(raceNow(Instant.MIN.toString()));
        assertNull(raceNow(Instant.MAX.toString()));
        assertTrue(raceNow(Instant.now().toString()) != null);
    }

    /** 64 KB holds one installed app thousands of times, and each one would be a button laid out at every start. */
    @Test public void aTopBarAppListedAgainIsOneButton() {
        assertEquals(java.util.Arrays.asList("com.a", "com.b"), ThemeFolder.config("{\"top_bar_apps\": [\"com.a\", \"com.b\""
                + repeat(", \"com.a\"", 4_000) + "]}").topBarApps);
    }

    @Test public void anOverlongLocaleKeepsTheTvsLanguage() {
        assertNull(LauncherLocale.parse("en" + repeat("-a", 20_000)));
    }
}
