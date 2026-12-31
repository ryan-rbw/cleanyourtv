package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.util.regex.Pattern;

/** Handles market://launch?id=<package> (Android TV Remote "launch app" by package name), which the
 *  stock launcher normally serves: opens the app's TV launch intent, then the phone launch intent.
 *  Any app can send it any intent, past the manifest's filter too, so anything else just closes it. */
public class AppLaunchActivity extends Activity {
    /** A package name; Android allows no longer one than this. */
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+");
    private static final int MAX_PACKAGE_LENGTH = 223;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String pkg = target(getIntent().getData());
        Intent launch = pkg == null ? null : OpenOnStart.intent(getPackageManager(), pkg);
        if (launch != null) SafeCalls.start(this, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    /** The package a market://launch URI names, or null for any other URI. */
    private static String target(Uri data) {
        // Opaque ones ("market:launch?id=x") have no query to ask for: getQueryParameter throws.
        if (data == null || !data.isHierarchical() || !"market".equals(data.getScheme())
                || !"launch".equals(data.getHost())) return null;
        String pkg = data.getQueryParameter("id");
        return pkg != null && pkg.length() <= MAX_PACKAGE_LENGTH && PACKAGE.matcher(pkg).matches() ? pkg : null;
    }
}
