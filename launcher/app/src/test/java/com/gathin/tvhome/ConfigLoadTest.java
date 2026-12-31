package com.gathin.tvhome;

import android.content.res.Resources;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Config.load: each config.json key, set alone, reaches its own field and no other. Config is built through one very
 * long positional constructor, where two swapped neighbours of the same type compile; here they do not pass.
 */
@RunWith(RobolectricTestRunner.class)
public class ConfigLoadTest {
    /** key, field: every on/off switch of a theme. */
    private static final String[][] SWITCHES = {
            {"fill_dock", "fillDock"},
            {"coocaa_sources", "coocaaSources"},
            {"animations", "animations"},
            {"advanced_effects", "advancedEffects"},
            {"shamsi_date", "shamsiDate"},
            {"lunar_date", "lunarDate"},
            {"module_cards", "moduleCards"},
            {"reduced_motion", "reducedMotion"},
            {"boot_to_live_tv", "bootToLiveTv"},
            {"open_on_start_choice", "openOnStartChoice"},
            {"open_on_start_on_wake", "openOnStartOnWake"},
            {"dock_title", "dockTitle"},
            {"dock_row", "dockRow"},
            {"top_menu", "topMenu"},
            {"launcher_settings_button", "launcherSettingsButton"},
            {"reorder_button", "reorderButton"},
            {"show_network_pill", "showNetworkPill"},
            {"show_inputs_pill", "showInputsPill"},
            {"icon_only_buttons", "iconOnlyButtons"},
            {"icon_only_inputs", "iconOnlyInputs"},
            {"icon_only_vpn", "iconOnlyVpn"},
            {"back_opens_clock", "backOpensClock"},
            {"glow_snap", "glowSnap"},
            {"settings_key_clear_task", "settingsKeyClearTask"},
            {"power_menu_via_settings", "powerMenuViaSettings"},
            {"library_button", "libraryButton"},
            {"show_library_pill", "showLibraryPill"},
            {"always_show_names", "alwaysShowNames"},
            {"wallpaper_true_color", "wallpaperTrueColor"},
            {"focus_overshoot", "focusOvershoot"},
            {"wallpaper_captions", "wallpaperCaptions"},
            {"tile_menu", "tileMenu"},
            {"show_home_settings_shortcut", "showHomeSettingsShortcut"},
            {"show_stats", "showStats"},
            {"app_library", "appLibrary"},
            {"app_library_selection", "appLibrarySelection"},
            {"library_ok_opens", "libraryOkOpens"},
            {"uniform_tiles", "uniformTiles"},
            {"settings_key_panel", "settingsKeyPanel"},
            {"settings_button_panel", "settingsButtonPanel"},
            {"restore_key_services", "restoreKeyServices"},
            {"handle_view_inputs", "handleViewInputs"},
            {"cinematic_home", "cinematicHome"},
            {"ambient_glow", "ambientGlow"},
            {"app_glow", "appGlow"},
            {"fade_rows", "fadeRows"},
            {"key_filter", "keyFilter"},
            {"gamepad_passthrough", "gamepadPassthrough"},
            {"consume_volume_keys", "consumeVolumeKeys"},
            {"volume_pauses_filter", "volumePausesFilter"},
            {"home_ignore_channel_keys", "homeIgnoreChannelKeys"},
            {"power_on_home", "powerOnHome"},
            {"wait_storage", "waitStorage"},
            {"home_long_press_home", "homeLongPressHome"},
            {"power_on_home_always", "powerOnHomeAlways"},
            {"inputs_connected_only", "inputsConnectedOnly"},
            {"inputs_cec_state_only", "inputsCecStateOnly"},
            {"dock_glass", "dockGlass"},
            {"dock_even_padding", "dockEvenPadding"},
            {"dock_band", "dockBand"},
            {"cinematic_dots", "cinematicDots"},
            {"cinematic_white_focus", "cinematicWhiteFocus"},
            {"wifi_status_color", "wifiStatusColor"},
            {"wifi_status_warnings", "wifiStatusWarnings"},
            {"date_below_clock", "dateBelowClock"},
            {"vpn_pill", "vpnPill"},
            {"show_greeting", "showGreeting"},
            {"header_white", "headerWhite"},
            {"clock_wallpaper", "clockWallpaper"},
            {"clock_glow", "clockGlow"},
            {"single_row", "singleRow"},
            {"dock_band_all", "dockBandAll"},
            {"wallpaper", "wallpaperEnabled"},
    };

    /** key, field, lowest and highest value taken. */
    private static final Object[][] NUMBERS = {
            {"columns", "columns", 1, 8},
            {"rows_below_dock", "rowsBelowDock", 0, 3},
            {"lunar_utc_offset", "lunarUtcOffset", -1, 14},
            {"open_on_start_network_wait", "openOnStartNetworkWait", 0, 600},
            {"wifi_label_width", "wifiLabelWidth", 0, 300},
            {"sky_intensity", "skyIntensity", 0, 100},
            {"home_idle_clock_minutes", "homeIdleClockMinutes", 0, 1440},
            {"cinematic_art", "cinematicArt", 0, 100},
            {"cinematic_scrim", "cinematicScrim", 0, 100},
            {"clock_wallpaper_dim", "clockWallpaperDim", 0, 90},
            {"wallpaper_rotation_minutes", "wallpaperRotationMinutes", 0, 1440},
            {"wallpaper_dim", "wallpaperDim", 0, 90},
            {"dock_opacity", "dockOpacity", 30, 100},
    };

    /** key, field, a value that is not the default. */
    private static final String[][] TEXTS = {
            {"live_tv_package", "liveTvPackage", "com.example.tv"},
            {"live_tv_action", "liveTvAction", "com.example.WATCH"},
            {"live_tv_input_id", "liveTvInputId", "com.example.tv/.Input/HW1"},
            {"source_panel_service", "sourcePanelService", "com.example.tv/.Panel"},
            {"source_panel_action", "sourcePanelAction", "com.example.PANEL"},
            {"source_panel_extra", "sourcePanelExtra", "show=1"},
            {"input_action", "inputAction", "com.example.INPUT"},
            {"input_uri_scheme", "inputUriScheme", "live-tv"},
            {"greeting_name", "greetingName", "Robin"},
            {"vpn_app", "vpnApp", "com.example.vpn"},
            {"game_day", "gameDay", "com.example.gameday"},
            {"stock_home_redirect", "stockHomeRedirect", "com.example.stock"},
            {"clock_format", "clockFormat", "24"},
            {"locale", "locale", "vi"},
            {"glow_style", "glowStyle", "horizon"},
            {"glass_style", "glassStyle", "halo"},
            {"wallpaper_order", "wallpaperOrder", "sequential"},
    };

    /** key, field: lists of text. */
    private static final String[][] LISTS = {
            {"dock_apps", "dockApps"},
            {"hidden_apps", "hiddenApps"},
            {"library_apps", "libraryApps"},
            {"library_excluded_apps", "libraryExcludedApps"},
            {"input_sources", "inputSources"},
            {"input_tiles", "inputTiles"},
            {"app_keys", "appKeys"},
            {"top_bar_apps", "topBarApps"},
    };

    /** key, field: lists of "package=value". */
    private static final String[][] MAPS = {
            {"launch_actions", "launchActions"},
            {"app_labels", "appLabels"},
            {"app_banners", "appBanners"},
    };

    /** key, field: lists of keycodes. */
    private static final String[][] KEYCODES = {
            {"settings_key_keycodes", "settingsKeycodes"},
            {"input_key_keycodes", "inputKeycodes"},
    };

    /** Fields the tests below set one by one, as they take more than one key or a file. */
    private static final List<String> ELSEWHERE = Arrays.asList("backgroundColor", "festival", "raceCalendar",
            "wallpaperMoods", "wallpaper", "wallpapers", "overlayApplied");

    /** Config's fields by name, in a form that compares by value. */
    private static Map<String, Object> values(Config config) {
        Map<String, Object> out = new TreeMap<>();
        try {
            for (Field f : Config.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                f.setAccessible(true);
                Object v = f.get(config);
                if (v instanceof int[]) v = Arrays.toString((int[]) v);
                if (v instanceof Festival) v = ((Festival) v).name;
                out.put(f.getName(), v);
            }
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
        return out;
    }

    private static Map<String, Object> plain() {
        return values(ThemeFolder.config("{}"));
    }

    private static Map<String, Object> with(String key, Object value) {
        try {
            return values(ThemeFolder.config(new JSONObject().put(key, value).toString()));
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    /** The fields that differ, with their new values. */
    private static Map<String, Object> changes(Map<String, Object> before, Map<String, Object> after) {
        Map<String, Object> out = new TreeMap<>();
        for (String name : before.keySet()) {
            if (!String.valueOf(before.get(name)).equals(String.valueOf(after.get(name)))) out.put(name, after.get(name));
        }
        return out;
    }

    private static void assertOnly(String key, String field, Object expected, Map<String, Object> changes) {
        assertEquals(key, Collections.singletonMap(field, expected), changes);
    }

    private static void assertIgnored(String key, Object value) {
        assertEquals(key + " = " + value, Collections.emptyMap(), changes(plain(), with(key, value)));
    }

    @Test public void everyFieldIsCovered() {
        Set<String> covered = new TreeSet<>(ELSEWHERE);
        for (String[][] table : new String[][][]{SWITCHES, TEXTS, LISTS, MAPS, KEYCODES}) {
            for (String[] row : table) covered.add(row[1]);
        }
        for (Object[] row : NUMBERS) covered.add((String) row[1]);
        assertEquals("add a new Config field to the table of its type", plain().keySet(), covered);
    }

    @Test public void eachSwitchReachesItsOwnField() {
        Map<String, Object> plain = plain();
        for (String[] row : SWITCHES) {
            boolean flipped = !(Boolean) plain.get(row[1]);
            assertOnly(row[0], row[1], flipped, changes(plain, with(row[0], flipped)));
        }
    }

    @Test public void eachSwitchStartsFromItsOwnDefault() {
        Resources res = ThemeFolder.context().getResources();
        Map<String, Object> plain = plain();
        for (String[] row : SWITCHES) {
            int id = res.getIdentifier(row[0], "bool", ThemeFolder.context().getPackageName());
            // The wallpaper switch belongs to themes alone, so config.xml has none and it starts on.
            assertEquals(row[0], id == 0 ? true : res.getBoolean(id), plain.get(row[1]));
            assertTrue(row[0], id != 0 || row[0].equals("wallpaper"));
        }
    }

    @Test public void aSwitchOfTheWrongTypeIsIgnored() {
        for (String[] row : SWITCHES) {
            for (Object wrong : new Object[]{"true", "false", 0, 1, JSONObject.NULL, new JSONArray()}) assertIgnored(row[0], wrong);
        }
    }

    @Test public void eachNumberReachesItsOwnFieldUpToItsLimits() {
        Map<String, Object> plain = plain();
        for (Object[] row : NUMBERS) {
            String key = (String) row[0], field = (String) row[1];
            int min = (Integer) row[2], max = (Integer) row[3];
            for (int value : new int[]{min, max}) {
                Map<String, Object> changes = changes(plain, with(key, value));
                if (plain.get(field).equals(value)) assertEquals(key, Collections.emptyMap(), changes);
                else assertOnly(key, field, value, changes);
            }
            assertIgnored(key, min - 1);
            assertIgnored(key, max + 1);
        }
    }

    @Test public void aNumberOfTheWrongTypeIsIgnored() {
        for (Object[] row : NUMBERS) {
            for (Object wrong : new Object[]{"3", true, JSONObject.NULL, new JSONObject()}) assertIgnored((String) row[0], wrong);
        }
    }

    @Test public void eachTextReachesItsOwnField() {
        Map<String, Object> plain = plain();
        for (String[] row : TEXTS) {
            assertOnly(row[0], row[1], row[2], changes(plain, with(row[0], "  " + row[2] + " ")));
            for (Object wrong : new Object[]{7, true, JSONObject.NULL, new JSONArray().put(row[2])}) assertIgnored(row[0], wrong);
        }
    }

    @Test public void unknownNamesOfAStyleOrOrderKeepTheDefault() {
        assertIgnored("glow_style", "plaid");
        assertIgnored("glass_style", "plaid");
        assertIgnored("wallpaper_order", "plaid");
    }

    @Test public void eachListReachesItsOwnField() {
        Map<String, Object> plain = plain();
        for (String[] row : LISTS) {
            // Entries that are not text are left out one by one.
            Map<String, Object> changes = changes(plain, with(row[0], new JSONArray().put("com.a").put(5).put(" ").put(" com.b ")));
            List<String> expected = Arrays.asList("com.a", "com.b");
            // An app in the top bar leaves the grid.
            if (row[0].equals("top_bar_apps")) assertTrue(((List<?>) changes.remove("hiddenApps")).containsAll(expected));
            assertOnly(row[0], row[1], expected, changes);
            for (Object wrong : new Object[]{"com.a", 5, false, new JSONObject()}) assertIgnored(row[0], wrong);
        }
    }

    @Test public void eachMapReachesItsOwnField() {
        Map<String, Object> plain = plain();
        for (String[] row : MAPS) {
            assertOnly(row[0], row[1], Collections.singletonMap("com.a", "x=y"),
                    changes(plain, with(row[0], new JSONArray().put("com.a=x=y").put("none").put("=z").put("com.b="))));
            assertIgnored(row[0], "com.a=x");
        }
    }

    @Test public void eachKeycodeListReachesItsOwnField() {
        Map<String, Object> plain = plain();
        for (String[] row : KEYCODES) {
            assertOnly(row[0], row[1], "[83, 4001]", changes(plain, with(row[0], new JSONArray().put(83).put(4001))));
            // One bad code refuses the whole list.
            for (Object wrong : new Object[]{0, -4, "83", JSONObject.NULL}) assertIgnored(row[0], new JSONArray().put(83).put(wrong));
            assertIgnored(row[0], 83);
        }
    }

    @Test public void theBackgroundIsAnOpaqueColour() {
        assertOnly("background_color", "backgroundColor", 0xFF102030, changes(plain(), with("background_color", "#102030")));
        assertOnly("background_color", "backgroundColor", 0xFF102030, changes(plain(), with("background_color", "#00102030")));
        for (Object wrong : new Object[]{"", "#", "#12", "no colour", 5}) assertIgnored("background_color", wrong);
    }

    @Test public void theFestivalTakesItsFourKeys() {
        Festival festival = ThemeFolder.config("{\"festival\": \"Diwali\", \"festival_until\": \"2026-11-10\","
                + " \"greeting\": \"Hello\", \"accent_color\": \"#102030\"}").festival;
        assertEquals("diwali", festival.name);
        assertEquals("2026-11-10", festival.until.toString());
        assertEquals("Hello", festival.greeting);
        assertEquals(0xFF102030, festival.accent);
        assertEquals("christmas", ThemeFolder.config("{\"seasonal_skin\": \"christmas\"}").festival.name);
        assertSame(Festival.NONE, ThemeFolder.config("{\"festival\": \"diwali\", \"festival_until\": \"soon\"}").festival);
        assertSame(Festival.NONE, ThemeFolder.config("{\"festival\": 5}").festival);
    }

    @Test public void theRaceCalendarKeepsWhatParses() {
        List<RaceWeekend.Race> races = ThemeFolder.config("{\"race_calendar\": [5, {\"name\": \"No sessions\"},"
                + "{\"round\": 18, \"name\": \"United States Grand Prix\", \"place\": \"Austin\", \"sessions\": [null,"
                + "{\"name\": \"RACE\", \"start\": \"2026-10-25T19:00:00Z\"}, {\"name\": \"FP1\", \"start\": \"Friday\"},"
                + "{\"name\": \" \", \"start\": \"2026-10-23T17:30:00Z\"}]}]}").raceCalendar;
        assertEquals(1, races.size());
        assertEquals(18, races.get(0).round);
        assertEquals("United States Grand Prix", races.get(0).name);
        assertEquals("Austin", races.get(0).place);
        assertEquals(1, races.get(0).sessions.size());
        assertEquals("2026-10-25T19:00:00Z", races.get(0).sessions.get(0).start.toString());
        assertTrue(ThemeFolder.config("{\"race_calendar\": {}}").raceCalendar.isEmpty());
    }

    @Test public void wallpaperMoodsKeepPictureNamesOnly() {
        String mood = WallpaperMood.ALL[0];
        assertEquals(Collections.singletonMap(mood, Collections.singleton("lake.jpg")),
                ThemeFolder.config("{\"wallpaper_moods\": {\"" + mood + "\": [\"lake.jpg\", \"../x.jpg\", 5], \"other\": [\"a.jpg\"]}}")
                        .wallpaperMoods);
        assertIgnored("wallpaper_moods", "lake.jpg");
    }

    @Test public void theWallpaperIsTheThemesPicture() {
        File single = ThemeFolder.push("wallpaper.jpg", "picture");
        assertEquals(single, ThemeFolder.config("{}").wallpaper);
        assertEquals(Collections.singletonList(single), ThemeFolder.config("{}").wallpapers);
        Config off = ThemeFolder.config("{\"wallpaper\": false}");
        assertNull(off.wallpaper);
        assertTrue(off.wallpapers.isEmpty());
        assertFalse(off.wallpaperEnabled);
        File one = ThemeFolder.push("wallpapers/1.jpg", "picture"), two = ThemeFolder.push("wallpapers/2.png", "picture");
        assertEquals(Collections.singletonList(single), ThemeFolder.config("{}").wallpapers);
        assertEquals(Arrays.asList(one, two), ThemeFolder.config("{\"wallpaper_rotation_minutes\": 5}").wallpapers);
    }

    @Test public void aSingleRowNeedsTheDockRow() {
        assertTrue(ThemeFolder.config("{\"single_row\": true, \"dock_row\": true}").singleRow);
        assertFalse(ThemeFolder.config("{\"single_row\": true, \"dock_row\": false}").singleRow);
    }

    @Test public void withoutAThemeTheBuiltInValuesHold() {
        ThemeFolder.dir();
        Config none = Config.load(ThemeFolder.context());
        assertFalse(none.overlayApplied);
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("overlayApplied", true);
        assertEquals(expected, changes(values(none), plain()));
    }

    @Test public void theCopyStandsInUntilStorageIsMounted() {
        assertEquals(5, ThemeFolder.config("\uFEFF{\"columns\": 5}").columns);
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageState(android.os.Environment.MEDIA_UNMOUNTED);
        assertEquals(5, Config.load(ThemeFolder.context()).columns);
        assertTrue(new File(ThemeFolder.dir(), Config.FILE_NAME).delete());   // dir() mounts it again
        assertFalse(Config.load(ThemeFolder.context()).overlayApplied);
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageState(android.os.Environment.MEDIA_UNMOUNTED);
        assertFalse(Config.load(ThemeFolder.context()).overlayApplied);
    }

    @Test public void aChoiceMadeOnTheTvHoldsUntilTheNextThemePush() {
        ThemeFolder.config("{\"columns\": 5}");
        ThemeFolder.choices().edit().putInt("columns", 6).commit();
        assertEquals(6, Config.load(ThemeFolder.context()).columns);
        assertEquals(7, ThemeFolder.config("{\"columns\": 7, \"animations\": true}").columns);
    }
}
