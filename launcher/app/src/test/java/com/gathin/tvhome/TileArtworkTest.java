package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Looper;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** Tile pictures are loaded once, those Home opens on first, and come back at once after memory ran short. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class TileArtworkTest {
    private static final int DOCK = 4;
    private static final AppAdapter.TileListener NOBODY = (AppAdapter.TileListener) java.lang.reflect.Proxy.newProxyInstance(
            TileArtworkTest.class.getClassLoader(), new Class<?>[]{AppAdapter.TileListener.class}, (proxy, method, args) ->
                    method.getReturnType() == boolean.class ? (Object) false : null);

    /** An installed app that counts how often its icon is loaded, and on which thread last. */
    private static final class App extends ResolveInfo {
        final AtomicInteger loads = new AtomicInteger();
        volatile Thread by;

        App(int number) {
            String pkg = String.format(java.util.Locale.ROOT, "com.example.app%02d", number);
            activityInfo = new ActivityInfo();
            activityInfo.packageName = pkg;
            activityInfo.name = pkg + ".Main";
            activityInfo.exported = true;
            activityInfo.applicationInfo = new ApplicationInfo();
            activityInfo.applicationInfo.packageName = pkg;
            activityInfo.applicationInfo.sourceDir = "/data/app/" + pkg + "-1/base.apk";
        }

        @Override public Drawable loadIcon(PackageManager pm) {
            by = Thread.currentThread();
            loads.incrementAndGet();
            return new ColorDrawable(0xFF3366CC);
        }

        @Override public CharSequence loadLabel(PackageManager pm) {
            return activityInfo.packageName;
        }
    }

    private final List<App> apps = new ArrayList<>();
    private AppAdapter adapter;

    private void show(int count) {
        for (int i = 0; i < count; i++) apps.add(new App(i));
        adapter = new AppAdapter(ThemeFolder.context(), NOBODY, DOCK,
                ThemeFolder.config("{\"uniform_tiles\": true, \"dock_apps\": [\"com.example.app00\"]}"));
        reload();
    }

    private void reload() {
        adapter.reload(Collections.emptyList(), new ArrayList<>(apps));
    }

    /** Lets the loader finish and its results reach the tiles. */
    private void settle() throws Exception {
        for (int i = 0; i < 200; i++) {
            shadowOf(Looper.getMainLooper()).idle();
            boolean all = true;
            for (int p = 0; p < adapter.appCount(); p++) all &= !adapter.waitsForArt(p);
            if (all) return;
            Thread.sleep(10);
        }
        throw new AssertionError("artwork never arrived");
    }

    private int loads() {
        int sum = 0;
        for (App app : apps) sum += app.loads.get();
        return sum;
    }

    @Test public void theFirstRowsAreReadyAndTheRestFollowInTheBackground() throws Exception {
        show(20);
        for (int i = 0; i < 2 * DOCK; i++) {
            assertTrue("tile " + i, !adapter.waitsForArt(i));
            assertSame(Looper.getMainLooper().getThread(), apps.get(i).by);
        }
        assertTrue(adapter.waitsForArt(2 * DOCK));
        settle();
        assertEquals(20, loads());
        assertEquals("Artwork", apps.get(19).by.getName());
        assertNotNull(adapter.artworkAt(19));
    }

    @Test public void aRebuildLoadsOnlyAnUpdatedApp() throws Exception {
        show(20);
        settle();
        reload();
        settle();
        assertEquals(20, loads());
        apps.get(3).activityInfo.applicationInfo.sourceDir = "/data/app/com.example.app03-2/base.apk";
        reload();
        settle();
        assertEquals(21, loads());
        assertEquals(2, apps.get(3).loads.get());
    }

    @Test public void theFocusedTileDoesNotWait() throws Exception {
        show(20);
        int before = apps.get(19).loads.get();   // 1 when the loader was faster than this line
        assertNotNull(adapter.artworkAt(19));
        assertTrue(!adapter.waitsForArt(19));
        int once = apps.get(19).loads.get();
        assertTrue(once - before <= 1);
        assertTrue(adapter.ambientColorAt(19) != 0);
        assertNotNull(adapter.artworkAt(19));
        assertEquals("one load for all that one focus asks for", once, apps.get(19).loads.get());
        settle();
    }

    @Test public void aRebuildDropsWhatWasLoadedForTheLastOne() throws Exception {
        show(20);
        App gone = apps.get(8);
        apps.subList(1, 20).clear();
        reload();
        for (int i = 0; i < 100 && gone.loads.get() == 0; i++) Thread.sleep(5);   // that row may be loading already
        Thread.sleep(50);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singleton("com.example.app00/.Main"), adapter.artworkKept());
        assertEquals("com.example.app00", adapter.labelAt(0));
        for (int i = 1; i < adapter.appCount(); i++) assertEquals("", adapter.labelAt(i));
    }

    @Test public void theDockComesBackAtOnceAfterMemoryRanShort() throws Exception {
        show(20);
        settle();
        adapter.clear();
        assertEquals(0, adapter.appCount());
        reload();
        for (int i = 0; i < DOCK; i++) assertEquals(1, apps.get(i).loads.get());
        settle();
        assertEquals(20 + 20 - DOCK, loads());
    }

    /** uniform_tiles: a module card keeps its banner, the same app as an ordinary tile gets its icon. */
    @Test public void aCardDoesNotGetTheIconItsAppHadAsATile() throws Exception {
        show(4);
        settle();
        assertEquals(1, apps.get(1).loads.get());
        String pkg = apps.get(1).activityInfo.packageName;
        Cards.Card card = new Cards.Card(pkg, new android.content.ComponentName(pkg, pkg + ".Main"), "Card", "App", null, 0,
                "", Cards.State.SHOWN);
        adapter.reload(Collections.singletonList(card), new ArrayList<>(apps));
        settle();
        assertEquals("loaded for the card", 2, apps.get(1).loads.get());
        reload();
        settle();
        assertEquals("and again for the tile", 3, apps.get(1).loads.get());
    }

    // ---- Home ------------------------------------------------------------------------------------

    private static RecyclerView grid(MainActivity home) {
        return home.findViewById(R.id.grid);
    }

    @Test public void homeGetsItsTilesBackAfterMemoryRanShort() {
        // A tile that needs no other app: the inputs are always there.
        ThemeFolder.config("{\"input_tiles\": [\"a/.S/HW1=PS5\", \"a/.S/HW2=PS4\"], \"columns\": 4, \"fill_dock\": false}");
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, MainActivityTest.HOME).setup();
        MainActivity home = controller.get();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        int tiles = grid(home).getAdapter().getItemCount();
        assertTrue(tiles >= 2);

        home.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND);
        assertNotNull("never while Home is on screen", grid(home).getAdapter());

        controller.pause().stop();
        home.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND);
        assertNull(grid(home).getAdapter());

        controller.restart().start().resume().visible();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertNotNull(grid(home).getAdapter());
        assertEquals(tiles, grid(home).getAdapter().getItemCount());
        // Where the focus lands needs a real remote-driven window: tests/emulator/rehearsal.py checks it.
        controller.pause().stop().destroy();
    }

    @Test public void onlyAppsWithATileOrSomethingToOpenRebuildHome() {
        ThemeFolder.config("{\"input_tiles\": [\"a/.S/HW1=PS5\"]}");
        MainActivity home = Robolectric.buildActivity(MainActivity.class, MainActivityTest.HOME).setup().get();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        AtomicInteger rebuilds = new AtomicInteger();
        grid(home).getAdapter().registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override public void onChanged() {
                rebuilds.incrementAndGet();
            }
        });
        for (int i = 0; i < 3; i++) changed(home, "com.example.service");
        assertEquals(0, rebuilds.get());

        TestApps.install("com.example.player", Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (int i = 0; i < 3; i++) {
            home.sendBroadcast(new Intent(Intent.ACTION_PACKAGE_CHANGED, Uri.parse("package:com.example.player")));
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals("one rebuild for a burst", 1, rebuilds.get());
    }

    private static void changed(Context context, String pkg) {
        context.sendBroadcast(new Intent(Intent.ACTION_PACKAGE_CHANGED, Uri.parse("package:" + pkg)));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }
}
