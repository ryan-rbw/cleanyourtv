package com.gathin.tvhome;

import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** The clock Home shows when left idle: what protects an OLED screen from burning in. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class ClockActivityTest {
    private static ClockActivity clock(String theme) {
        ThemeFolder.config(theme);
        ClockActivity clock = Robolectric.buildActivity(ClockActivity.class, new Intent()).setup().get();
        wait(Duration.ofSeconds(5));
        return clock;
    }

    private static void wait(Duration time) {
        shadowOf(Looper.getMainLooper()).idleFor(time);
    }

    @Test public void theGlowIsOnByDefault() {
        assertTrue(clock("{}").findViewById(R.id.dreamAmbient).getBackground() instanceof GradientDrawable);
    }

    @Test public void withoutTheGlowTheClockIsOnPlainBlack() {
        ClockActivity clock = clock("{\"clock_glow\": false}");
        for (int minute = 0; minute < 3; minute++) {
            android.widget.ImageView ambient = clock.findViewById(R.id.dreamAmbient);
            assertNull(ambient.getBackground());
            assertNull(ambient.getDrawable());
            assertEquals(0xFF000000, ((ColorDrawable) ((View) ambient.getParent()).getBackground()).getColor());
            wait(Duration.ofMinutes(1));
        }
    }

    @Test public void theClockMovesEveryMinuteAndStaysOnScreen() {
        for (String theme : new String[]{"{}", "{\"clock_glow\": false}"}) {
            View content = clock(theme).findViewById(R.id.dreamContent);
            View screen = (View) content.getParent();
            Set<String> places = new HashSet<>();
            for (int minute = 0; minute < 10; minute++) {
                places.add(content.getX() + "," + content.getY());
                assertTrue(content.getX() >= 0 && content.getX() + content.getWidth() <= screen.getWidth());
                assertTrue(content.getY() >= 0 && content.getY() + content.getHeight() <= screen.getHeight());
                wait(Duration.ofMinutes(1));
            }
            assertEquals("a new place every minute", 10, places.size());
        }
    }

    @Test public void aKeyClosesTheClockAndGoesNoFurther() {
        ClockActivity clock = clock("{}");
        assertTrue(clock.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)));
        assertFalse(clock.isFinishing());
        assertTrue(clock.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)));
        assertTrue(clock.isFinishing());
    }

    @Test public void theClockStartsOnACorruptTheme() {
        assertFalse(clock("{\"dock_apps\": [NaN").isFinishing());
    }
}
