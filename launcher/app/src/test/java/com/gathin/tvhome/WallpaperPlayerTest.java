package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Looper;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

/** A rotating collection, with real pictures. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WallpaperPlayerTest {
    private static final long MINUTE = 60_000;
    private SharedPreferences state;
    private FrameLayout root;

    @Before public void setUp() throws Exception {
        File folder = new File(ThemeFolder.dir(), "wallpapers");
        folder.mkdirs();
        for (String name : new String[]{"1.jpg", "2.jpg", "4.jpg"}) {
            Bitmap picture = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
            try (FileOutputStream out = new FileOutputStream(new File(folder, name))) {
                picture.compress(Bitmap.CompressFormat.JPEG, 60, out);
            }
        }
        Files.write(new File(folder, "3.jpg").toPath(), "no picture".getBytes());
        state = ThemeFolder.context().getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE);
        root = screen();
    }

    /** A view on screen: results posted to one that is not wait until it is. */
    private static FrameLayout screen() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        shadowOf(Looper.getMainLooper()).idle();
        return root;
    }

    private WallpaperPlayer player() {
        return new WallpaperPlayer(ThemeFolder.context(), root, ThemeFolder.config(
                "{\"wallpaper\": true, \"wallpaper_rotation_minutes\": 10, \"wallpaper_order\": \"sequential\"}"));
    }

    private String shown() {
        return state.getString("image", "");
    }

    private ImageView image() {
        return (ImageView) root.getChildAt(0);
    }

    private void waitFor(String name) throws Exception {
        for (int i = 0; i < 300 && !name.equals(shown()); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(name, shown());
    }

    /** The launcher reads the real clock, so time passes by moving the last change back. */
    private void later(long millis) {
        state.edit().putLong("changed", state.getLong("changed", 0) - millis).apply();
    }

    @Test public void changesWhenDueSkipsABrokenPictureAndWraps() throws Exception {
        WallpaperPlayer player = player();
        assertEquals("1.jpg", shown());
        assertNotNull("the first frame already has the picture", image().getDrawable());
        player.start();
        later(5 * MINUTE);
        player.update();
        assertEquals("1.jpg", shown());
        later(5 * MINUTE);
        player.update();
        waitFor("2.jpg");
        later(10 * MINUTE);
        player.update();
        waitFor("4.jpg");   // 3.jpg is no picture
        later(10 * MINUTE);
        player.update();
        waitFor("1.jpg");
        player.close();
    }

    @Test public void aChangeThatIsDueAtTheStartHappensInTheFirstFrame() {
        player().close();
        later(8 * 60 * MINUTE);
        root = screen();
        player().close();
        assertEquals("2.jpg", shown());
    }

    @Test public void aPictureStillFreshIsKeptAtTheStart() {
        player().close();
        later(3 * MINUTE);
        root = screen();
        player().close();
        assertEquals("1.jpg", shown());
    }

    @Test public void theSamePictureComesBackAfterMemoryRanShort() throws Exception {
        WallpaperPlayer player = player();
        player.start();
        player.stop();
        player.releaseForMemoryPressure();
        assertNull(image().getDrawable());
        player.start();
        for (int i = 0; i < 300 && image().getDrawable() == null; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertNotNull(image().getDrawable());
        assertEquals("1.jpg", shown());
        player.close();
    }
}
