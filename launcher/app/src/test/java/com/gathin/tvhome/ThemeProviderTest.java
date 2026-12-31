package com.gathin.tvhome;

import android.Manifest;
import android.content.ContentResolver;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** The provider tools/theme.sh writes a theme through, as `content write` and `content delete` use it. */
@RunWith(RobolectricTestRunner.class)
public class ThemeProviderTest {
    private static final String AUTHORITY = "com.gathin.tvhome.theme";
    private ContentResolver resolver;
    private File dir;

    @Before public void setUp() {
        dir = ThemeFolder.dir();
        Robolectric.buildContentProvider(ThemeProvider.class).create(AUTHORITY);
        resolver = ThemeFolder.context().getContentResolver();
    }

    private static Uri uri(String path) {
        return Uri.parse("content://" + AUTHORITY + "/" + path);
    }

    private void write(String path, String text) throws Exception {
        try (OutputStream out = resolver.openOutputStream(uri(path), "w")) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private String read(String path) throws Exception {
        try (InputStream in = resolver.openInputStream(uri(path))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int b; (b = in.read()) >= 0; ) out.write(b);
            return out.toString("UTF-8");
        }
    }

    @Test public void onlyHoldersOfWriteSecureSettingsMayCall() throws Exception {
        PackageManager pm = ThemeFolder.context().getPackageManager();
        ProviderInfo info = pm.resolveContentProvider(AUTHORITY, 0);
        assertEquals(ThemeProvider.class.getName(), info.name);
        assertEquals(Manifest.permission.WRITE_SECURE_SETTINGS, info.readPermission);
        assertEquals(Manifest.permission.WRITE_SECURE_SETTINGS, info.writePermission);
        assertFalse(info.grantUriPermissions);
    }

    @Test public void aWrittenThemeIsTheOneHomeLoads() throws Exception {
        write("config.json", "{\"columns\": 6}");
        assertEquals("{\"columns\": 6}", read("config.json"));
        assertEquals(6, Config.load(ThemeFolder.context()).columns);
    }

    /** A shorter theme over a longer one must not keep the old one's tail. */
    @Test public void writingReplacesTheWholeFile() throws Exception {
        write("config.json", "{\"columns\": 6, \"animations\": false}");
        write("config.json", "{\"columns\": 5}");
        assertEquals("{\"columns\": 5}", read("config.json"));
    }

    @Test public void aCollectionPictureMakesItsFolder() throws Exception {
        write("wallpapers/dusk.jpg", "picture");
        assertTrue(new File(dir, "wallpapers/dusk.jpg").isFile());
    }

    @Test public void otherPathsAreRefused() {
        for (String path : new String[]{"", "other.json", "..%2Fconfig.json", "wallpapers/..%2F..%2Fx.jpg", "wallpapers/x.sh",
                "wallpapers/a/b.jpg", "config.json/x"}) {
            assertThrows(path, FileNotFoundException.class, () -> write(path, "x"));
            assertThrows(path, FileNotFoundException.class, () -> read(path));
            assertEquals(path, 0, resolver.delete(uri(path), null, null));
        }
    }

    @Test public void deletingRemovesOneFileOrTheCollection() throws Exception {
        write("config.json", "{}");
        write("wallpapers/1.jpg", "x");
        write("wallpapers/2.png", "x");
        write("wallpapers/captions.txt", "1.jpg\tOne");
        assertEquals(1, resolver.delete(uri("config.json"), null, null));
        assertEquals(0, resolver.delete(uri("config.json"), null, null));
        assertFalse(Config.load(ThemeFolder.context()).overlayApplied);
        assertEquals(2, resolver.delete(uri("wallpapers"), null, null));
        assertTrue(new File(dir, "wallpapers/captions.txt").isFile());
    }
}
