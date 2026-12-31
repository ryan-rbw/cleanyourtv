package com.gathin.tvhome;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.media.tv.TvContract;
import android.os.Looper;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** input_tiles: a TV input as a tile beside the dock apps. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class InputTilesTest {
    private static final String HDMI2 = "com.example.tvinput/.HdmiInputService/HW2";
    private static final String HDMI3 = "com.example.tvinput/.HdmiInputService/HW3";
    private static final String TILES = "\"dock_apps\": [\"com.example.b\", \"com.example.a\"], \"columns\": 4, "
            + "\"input_tiles\": [\"" + HDMI3 + "=PS5\", \"" + HDMI2 + "=PS4\"]";

    private static class Opened implements AppAdapter.TileListener {
        final List<String> inputs = new ArrayList<>();
        @Override public void onTileFocused(int position, View card) { }
        @Override public boolean onTileVerticalKey(int position, int keyCode) { return false; }
        @Override public void onLibraryRequested() { }
        @Override public void onLibraryFocused() { }
        @Override public void onTileLongPress(int position, View card) { }
        @Override public void onLibraryUp() { }
        @Override public void onOpenInput(String inputId) { inputs.add(inputId); }
    }

    private static List<String> labels(AppAdapter adapter) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < adapter.appCount(); i++) out.add(adapter.labelAt(i));
        return out;
    }

    @Test public void entriesNeedBothHalvesAndKeepTheirOrder() {
        assertEquals("{" + HDMI3 + "=PS5, " + HDMI2 + "=PS4}", InputTiles.parse(Arrays.asList(
                " " + HDMI3 + " = PS5 ", "=x", "x", HDMI2 + "=", "", HDMI2 + "=PS4", HDMI3 + "=again")).toString());
        assertEquals(12, InputTiles.parse(new ArrayList<>(numbered(500))).size());
    }

    private static List<String> numbered(int n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add("a/HW" + i + "=x");
        return out;
    }

    @Test public void consolesGetAGamepad() {
        for (String name : new String[]{"PS5", "ps4 Pro", "PlayStation", "Xbox", "Steam Deck"}) assertEquals(name, R.drawable.ic_gamepad, InputTiles.icon(name));
        for (String name : new String[]{"Blu-ray", "Soundbar", "Epson 5"}) assertEquals(name, R.drawable.ic_input, InputTiles.icon(name));
    }

    private static ResolveInfo app(String pkg) {
        ResolveInfo app = new ResolveInfo();
        app.activityInfo = new ActivityInfo();
        app.activityInfo.packageName = pkg;
        app.activityInfo.name = pkg + ".Main";
        app.activityInfo.exported = true;
        app.activityInfo.applicationInfo = new ApplicationInfo();
        app.activityInfo.applicationInfo.packageName = pkg;
        app.activityInfo.nonLocalizedLabel = pkg;
        return app;
    }

    @Test public void tilesFollowTheDockAppsAndOpenTheirInput() {
        com.gathin.tvhome.Config cfg = ThemeFolder.config("{" + TILES + "}");
        Opened opened = new Opened();
        AppAdapter adapter = new AppAdapter(ThemeFolder.context(), opened, 4, cfg);
        List<ResolveInfo> apps = Arrays.asList(app("com.example.c"), app("com.example.a"), app("com.example.b"));
        adapter.reload(Collections.emptyList(), apps);
        List<String> labels = labels(adapter);
        assertEquals(labels.toString(), Arrays.asList("PS5", "PS4"), labels.subList(2, 4));
        assertEquals(5, labels.size());
        assertFalse(adapter.hasEmptySlots());

        // The owner's own order wins, and the tile is found again by its key.
        String key = adapter.keyAt(2);
        adapter.setSavedOrder(Collections.singletonMap(key, 0), 1);
        adapter.reload(Collections.emptyList(), apps);
        assertEquals("PS5", adapter.labelAt(0));
        assertEquals(0, adapter.positionOf(key));

        android.widget.FrameLayout parent = new android.widget.FrameLayout(ThemeFolder.context());
        AppAdapter.Holder holder = (AppAdapter.Holder) adapter.onCreateViewHolder(parent, 0);
        adapter.onBindViewHolder(holder, 0);
        holder.card.performClick();
        assertEquals(Collections.singletonList(HDMI3), opened.inputs);
    }

    @Test public void anInputTileTakesABundledBannerAndKeepsItsIconWithoutOne() {
        com.gathin.tvhome.Config cfg = ThemeFolder.config("{" + TILES + ", \"app_banners\": [\"" + HDMI3 + "=banner_ps5\", \""
                + HDMI2 + "=banner_missing\"]}");
        AppAdapter adapter = new AppAdapter(ThemeFolder.context(), new Opened(), 4, cfg);
        adapter.reload(Collections.emptyList(), Collections.emptyList());
        android.widget.FrameLayout parent = new android.widget.FrameLayout(ThemeFolder.context());
        AppAdapter.Holder holder = (AppAdapter.Holder) adapter.onCreateViewHolder(parent, 0);

        adapter.onBindViewHolder(holder, labels(adapter).indexOf("PS5"));
        assertEquals(View.VISIBLE, holder.banner.getVisibility());
        assertEquals(R.drawable.banner_ps5, shadowOf(holder.banner.getDrawable()).getCreatedFromResId());
        assertEquals("the name is still there to read out", "PS5", holder.name.getText().toString());

        adapter.onBindViewHolder(holder, labels(adapter).indexOf("PS4"));
        assertEquals(View.GONE, holder.banner.getVisibility());
        assertEquals(View.VISIBLE, holder.icon.getVisibility());
    }

    @Test public void homeAsksTheLiveTvAppForTheInput() {
        TestApps.install("com.example.a", Intent.CATEGORY_LEANBACK_LAUNCHER);
        ThemeFolder.config("{" + TILES + ", \"live_tv_package\": \"com.example.tv\"}");
        MainActivity home = Robolectric.buildActivity(MainActivity.class, MainActivityTest.HOME).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        home.onOpenInput(HDMI3);
        Intent sent = shadowOf(home).getNextStartedActivity();
        assertEquals(TvContract.buildChannelUriForPassthroughInput(HDMI3), sent.getData());
        assertEquals("com.example.tv", sent.getPackage());
        assertTrue((sent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }
}
