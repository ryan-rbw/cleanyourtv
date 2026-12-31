package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowEnvironment;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The folder the theme tools push into, on mounted storage, for the Robolectric tests. */
final class ThemeFolder {
    private ThemeFolder() {
    }

    static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    static File dir() {
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED);
        File dir = new File(Environment.getExternalStorageDirectory(),
                "Android/data/" + context().getPackageName() + "/files");
        dir.mkdirs();
        return dir;
    }

    static File push(String name, String text) {
        File file = new File(dir(), name);
        file.getParentFile().mkdirs();
        try {
            Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return file;
    }

    /** Config.load with this config.json pushed. */
    static Config config(String json) {
        push(Config.FILE_NAME, json);
        return Config.load(context());
    }

    static SharedPreferences choices() {
        return context().getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
    }
}
