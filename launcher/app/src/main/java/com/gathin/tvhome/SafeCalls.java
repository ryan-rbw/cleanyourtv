package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.util.Log;

import java.util.Collections;
import java.util.List;

/**
 * Calls out of this app that may be refused. Home, the key services and the exported activities share one process, so
 * an exception from any of them takes Home down, and one at every start keeps it down.
 */
final class SafeCalls {
    private static final String TAG = "TvHome.SafeCalls";

    private SafeCalls() {
    }

    /**
     * Starts an activity; false when the system refuses. More than the two usual exceptions: a file: URI from a theme's
     * launch_actions gives FileUriExposedException, and what a vendor's activity manager throws arrives here as it is.
     */
    static boolean start(Context context, Intent intent) {
        try {
            context.startActivity(intent);
            return true;
        } catch (RuntimeException e) {
            // The target and the kind of refusal, not the message: that can hold the URI.
            Log.w(TAG, "could not start " + (intent.getComponent() != null ? intent.getComponent().flattenToShortString()
                    : intent.getAction() + " in " + intent.getPackage()) + ": " + e.getClass().getSimpleName());
            return false;
        }
    }

    /** Runs a call to a system service that Home can do without. */
    static void run(String what, Runnable call) {
        try {
            call.run();
        } catch (RuntimeException e) {
            Log.w(TAG, what + " failed: " + e.getClass().getSimpleName());
        }
    }

    /** The TV's inputs, or none when there is no input service or it fails. */
    static List<TvInputInfo> inputs(TvInputManager inputs) {
        try {
            List<TvInputInfo> list = inputs == null ? null : inputs.getTvInputList();
            return list == null ? Collections.emptyList() : list;
        } catch (RuntimeException e) {
            Log.w(TAG, "could not list the inputs: " + e.getClass().getSimpleName());
            return Collections.emptyList();
        }
    }
}
