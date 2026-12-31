package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.view.ContextThemeWrapper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAudioManager;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * A system that refuses to open a screen: the app is gone, its activity is not exported or guarded by a permission, the
 * URI may not leave this app, or the firmware itself throws. The key services and the tiles share Home's process, so
 * none of these may get out.
 */
@RunWith(RobolectricTestRunner.class)
public class RefusedStartsTest {
    private static final String APP = "com.example.player";
    private static final RuntimeException[] REFUSALS = {new android.content.ActivityNotFoundException(),
            new SecurityException("not exported"), new android.os.FileUriExposedException("file:///x"),
            new NullPointerException("firmware")};

    private static RuntimeException refusal;
    private static int attempts;

    private static void refuse() {
        attempts++;
        throw refusal;
    }

    /** The launcher's themed context, on such a system. */
    private static Context refusing() {
        return new ContextThemeWrapper(new ContextWrapper(ThemeFolder.context()), R.style.Theme_TvHome) {
            @Override public void startActivity(Intent intent) {
                refuse();
            }
        };
    }

    public static class RefusedHomeKey extends HomeKeyService {
        @Override public void startActivity(Intent intent) {
            refuse();
        }

        boolean press(int keyCode) {
            onKeyEvent(new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0));
            return onKeyEvent(new KeyEvent(0, 10, KeyEvent.ACTION_UP, keyCode, 0));
        }
    }

    public static class RefusedInputKey extends InputKeyService {
        @Override public void startActivity(Intent intent) {
            refuse();
        }

        boolean press(int keyCode) {
            onKeyEvent(new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0));
            return onKeyEvent(new KeyEvent(0, 10, KeyEvent.ACTION_UP, keyCode, 0));
        }
    }

    public static class RefusedInputsRequest extends InputsRequestActivity {
        @Override public void startActivity(Intent intent) {
            refuse();
        }
    }

    public static class RefusedHomeSettings extends HomeSettingsActivity {
        @Override public void startActivity(Intent intent) {
            refuse();
        }
    }

    @After public void unbind() {
        HomeKeyService.running = null;
        HomeKeyService.powerMenuViaSettings = false;
    }

    @Test public void everyRemoteKeyTargetSurvives() {
        ThemeFolder.config("{\"live_tv_package\": \"com.example.tv\"}");
        TestApps.install(APP, Intent.CATEGORY_LAUNCHER);
        for (String target : new String[]{APP, APP + "/.Main", "input:com.example/.In/HW1", "inputs", "action:com.example.GO",
                "guide:com.example.tv", "settings", "wifi", "library", "screensaver"}) {
            for (RuntimeException r : REFUSALS) {
                refusal = r;
                attempts = 0;
                RemoteKeys.launch(refusing(), target);
                assertTrue(target, attempts > 0);
            }
        }
    }

    /** Documented: muting may be refused while Do Not Disturb is on. */
    @Implements(AudioManager.class)
    public static class RefusingAudio extends ShadowAudioManager {
        @Implementation
        protected void adjustStreamVolume(int stream, int direction, int flags) {
            throw new SecurityException("Not allowed to change Do Not Disturb state");
        }
    }

    @org.robolectric.annotation.Config(shadows = RefusingAudio.class)
    @Test public void aRefusedMuteSurvives() {
        RemoteKeys.launch(ThemeFolder.context(), "mute");
    }

    @Test public void theHomeKeyServiceSurvives() {
        RefusedHomeKey service = Robolectric.buildService(RefusedHomeKey.class).get();
        for (RuntimeException r : REFUSALS) {
            refusal = r;
            attempts = 0;
            assertTrue(service.press(KeyEvent.KEYCODE_ALL_APPS));
            assertTrue(service.press(KeyEvent.KEYCODE_SETTINGS));
            assertEquals(2, attempts);
        }
    }

    /** The About page is not exported on every firmware; the system's own power menu stands in for it. */
    @Test public void thePowerMenuSurvivesASettingsPageThatRefuses() {
        HomeKeyService.running = Robolectric.buildService(RefusedHomeKey.class).get();
        HomeKeyService.powerMenuViaSettings = true;
        for (RuntimeException r : REFUSALS) {
            refusal = r;
            int before = org.robolectric.Shadows.shadowOf((AccessibilityService) HomeKeyService.running).getGlobalActionsPerformed().size();
            HomeKeyService.openPowerMenu();
            assertEquals(before + 1, org.robolectric.Shadows.shadowOf((AccessibilityService) HomeKeyService.running)
                    .getGlobalActionsPerformed().size());
        }
    }

    @Test public void theInputKeyServiceSurvives() {
        ThemeFolder.config("{}");
        RefusedInputKey service = Robolectric.buildService(RefusedInputKey.class).get();
        service.onServiceConnected();
        for (RuntimeException r : REFUSALS) {
            refusal = r;
            attempts = 0;
            assertTrue(service.press(KeyEvent.KEYCODE_TV_INPUT));
            assertEquals(1, attempts);
        }
    }

    @Test public void theActivitiesThatOnlyPassOnFinish() {
        ThemeFolder.dir();
        for (RuntimeException r : REFUSALS) {
            refusal = r;
            assertTrue(Robolectric.buildActivity(RefusedInputsRequest.class).create().get().isFinishing());
            assertTrue(Robolectric.buildActivity(RefusedHomeSettings.class).create().get().isFinishing());
        }
    }

    @Test public void theInputsRequestBringsHomeForward() {
        ThemeFolder.dir();
        InputsRequestActivity a = Robolectric.buildActivity(InputsRequestActivity.class).create().get();
        Intent started = org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(new ComponentName(a, MainActivity.class), started.getComponent());
        assertEquals(MainActivity.ACTION_VIEW_INPUTS, started.getAction());
        assertTrue(a.isFinishing());
    }

    // ---- tiles -----------------------------------------------------------------------------------

    private static final AppAdapter.TileListener NOBODY = (AppAdapter.TileListener) java.lang.reflect.Proxy.newProxyInstance(
            RefusedStartsTest.class.getClassLoader(), new Class<?>[]{AppAdapter.TileListener.class}, (proxy, method, args) ->
                    method.getReturnType() == boolean.class ? (Object) false : null);

    /** An installed app whose artwork loads as {@code art} does. */
    private static ResolveInfo app(java.util.function.Supplier<Drawable> art) {
        ResolveInfo app = new ResolveInfo() {
            @Override public Drawable loadIcon(PackageManager pm) {
                return art.get();
            }

            @Override public CharSequence loadLabel(PackageManager pm) {
                return "Player";
            }
        };
        app.activityInfo = new ActivityInfo();
        app.activityInfo.packageName = APP;
        app.activityInfo.name = APP + ".Main";
        app.activityInfo.exported = true;
        app.activityInfo.applicationInfo = new ApplicationInfo();
        app.activityInfo.applicationInfo.packageName = APP;
        return app;
    }

    private static AppAdapter tiles(Context ctx, ResolveInfo app) {
        AppAdapter adapter = new AppAdapter(ctx, NOBODY, 4, ThemeFolder.config("{\"tile_menu\": false, \"uniform_tiles\": true,"
                + " \"dock_apps\": [\"" + APP + "\"]}"));
        adapter.reload(Collections.emptyList(), Collections.singletonList(app));
        return adapter;
    }

    @Test public void aTileThatOpensNeitherItsAppNorItsInfoSurvives() {
        Context ctx = refusing();
        AppAdapter adapter = tiles(ctx, app(() -> ctx.getDrawable(R.drawable.ic_apps)));
        assertEquals(APP, adapter.keyAt(0).split("/")[0]);
        RecyclerView.ViewHolder tile = adapter.onCreateViewHolder(new FrameLayout(ctx), 0);
        adapter.onBindViewHolder(tile, 0);
        View card = tile.itemView.findViewById(R.id.card);
        for (RuntimeException r : REFUSALS) {
            refusal = r;
            attempts = 0;
            assertTrue(card.performLongClick());
            assertTrue(card.performClick());
            assertEquals(2, attempts);
        }
    }

    /** One broken app must not keep every other tile, and Home, from showing. */
    @Test public void anAppWhoseArtworkCannotBeLoadedStillGetsATile() {
        Context ctx = refusing();
        AppAdapter noMemory = tiles(ctx, app(() -> {
            throw new OutOfMemoryError("a 20000x20000 icon");
        }));
        assertEquals(1, noMemory.appCount());
        assertEquals(1, tiles(ctx, app(() -> {
            throw new RuntimeException("broken icon");
        })).appCount());
        assertNotNull(noMemory.keyAt(0));
    }
}
