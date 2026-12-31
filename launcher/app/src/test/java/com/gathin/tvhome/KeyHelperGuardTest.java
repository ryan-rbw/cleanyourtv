package com.gathin.tvhome;

import android.Manifest;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Looper;
import android.os.PowerManager;
import android.os.UserManager;
import android.provider.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** GuardConfig, GuardRevival and ServiceRepair: what puts the key helpers back on Android's list, and what never does. */
@RunWith(RobolectricTestRunner.class)
public class KeyHelperGuardTest {
    private static final String OTHER = "com.example.reader/.Speak";
    private static final String HOME_KEY = "com.gathin.tvhome/.HomeKeyService";
    private static final String INPUT_KEY = "com.gathin.tvhome/.InputKeyService";
    private final Application app = RuntimeEnvironment.getApplication();

    @Before public void setUp() {
        HomeKeyService.running = null;
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(true);
        screen(true);
        list(OTHER);
    }

    @After public void screenBackOn() {
        // A guard still waiting for the screen would wait on in the next test: its receiver is static.
        screen(true);
        send(new Intent(Intent.ACTION_SCREEN_ON));
    }

    private void screen(boolean on) {
        shadowOf(app.getSystemService(PowerManager.class)).turnScreenOn(on);
    }

    private void send(Intent intent) {
        app.sendBroadcast(intent);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void list(String value) {
        Settings.Secure.putString(app.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, value);
        Settings.Secure.putInt(app.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
    }

    private String list() {
        return Settings.Secure.getString(app.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    }

    private boolean on() {
        return Settings.Secure.getInt(app.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1;
    }

    // ---- who may call ----------------------------------------------------------------------------

    @Test public void onlyTheSystemOrTheAdbShellMayCall() throws Exception {
        PackageManager pm = app.getPackageManager();
        ActivityInfo config = pm.getReceiverInfo(new ComponentName(app, GuardConfig.class), 0);
        assertEquals(Manifest.permission.WRITE_SECURE_SETTINGS, config.permission);
        Object[][] services = {{GuardRevival.class, "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"},
                {HomeKeyService.class, "android.permission.BIND_ACCESSIBILITY_SERVICE"},
                {InputKeyService.class, "android.permission.BIND_ACCESSIBILITY_SERVICE"},
                {ClockDream.class, "android.permission.BIND_DREAM_SERVICE"}};
        for (Object[] row : services) {
            ServiceInfo info = pm.getServiceInfo(new ComponentName(app, (Class<?>) row[0]), 0);
            assertEquals(row[1], info.permission);
        }
    }

    // ---- GuardConfig -----------------------------------------------------------------------------

    /** The broadcast as `am broadcast` sends it, ordered; the result it prints. */
    private String guard(Object off) {
        Intent intent = new Intent(GuardKeep.ACTION).setComponent(new ComponentName(app, GuardConfig.class));
        if (off instanceof Boolean) intent.putExtra("guard_off_in_standby", (boolean) (Boolean) off);
        else if (off != null) intent.putExtra("guard_off_in_standby", off.toString());
        String[] result = new String[1];
        app.sendOrderedBroadcast(intent, null, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent reply) {
                result[0] = getResultData();
            }
        }, null, 0, null, null);
        shadowOf(Looper.getMainLooper()).idle();
        return result[0];
    }

    @Test public void optingInPutsTheHomeHelperOnTheListBesideTheOthers() {
        assertEquals("guard_off_in_standby=true", guard(true));
        assertTrue(GuardKeep.offInStandby(app));
        assertEquals(OTHER + ":" + HOME_KEY, list());
        assertTrue(on());
        guard(true);
        assertEquals("not twice", OTHER + ":" + HOME_KEY, list());
    }

    @Test public void optingOutLeavesTheListAlone() {
        guard(true);
        list(OTHER);
        guard(false);
        assertFalse(GuardKeep.offInStandby(app));
        assertEquals(OTHER, list());
        assertFalse(on());
    }

    @Test public void aBroadcastWithoutTheExtraOnlyReports() {
        assertEquals("guard_off_in_standby=false", guard(null));
        assertFalse(GuardKeep.offInStandby(app));
        assertEquals(OTHER, list());
        guard("true");
        assertFalse("not a boolean", GuardKeep.offInStandby(app));
    }

    @Test public void withoutThePermissionNothingIsWritten() {
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        guard(true);
        assertEquals(OTHER, list());
        assertFalse(on());
    }

    // ---- GuardRevival ----------------------------------------------------------------------------

    @Test public void theRevivalPutsTheHelperBackOnlyWhenOptedIn() {
        GuardRevival revival = Robolectric.buildService(GuardRevival.class).create().get();
        revival.onListenerConnected();
        assertEquals(OTHER, list());
        GuardKeep.setOffInStandby(app, true);
        revival.onListenerConnected();
        assertEquals(OTHER + ":" + HOME_KEY, list());
    }

    @Test public void theRevivalWaitsForTheUnlock() {
        GuardKeep.setOffInStandby(app, true);
        shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(false);
        GuardRevival revival = Robolectric.buildService(GuardRevival.class).create().get();
        revival.onListenerConnected();
        revival.onListenerConnected();
        assertEquals(OTHER, list());
        shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(true);
        send(new Intent(Intent.ACTION_USER_UNLOCKED));
        assertEquals(OTHER + ":" + HOME_KEY, list());
    }

    @Test public void aRevivalStoppedWhileWaitingLeavesNothingBehind() {
        shadowOf(app.getSystemService(UserManager.class)).setUserUnlocked(false);
        int before = shadowOf(app).getRegisteredReceivers().size();
        org.robolectric.android.controller.ServiceController<GuardRevival> revival =
                Robolectric.buildService(GuardRevival.class).create();
        revival.get().onListenerConnected();
        assertEquals(before + 1, shadowOf(app).getRegisteredReceivers().size());
        revival.destroy();
        assertEquals(before, shadowOf(app).getRegisteredReceivers().size());
    }

    @Test public void withTheScreenOffTheHelperComesBackWhenItTurnsOn() {
        GuardKeep.setOffInStandby(app, true);
        screen(false);
        Robolectric.buildService(GuardRevival.class).create().get().onListenerConnected();
        assertEquals(OTHER, list());
        screen(true);
        send(new Intent(Intent.ACTION_SCREEN_ON));
        assertEquals(OTHER + ":" + HOME_KEY, list());
    }

    // ---- ServiceRepair ---------------------------------------------------------------------------

    /** Runs the repair to its end, on this thread's clock; the lists it wrote on the way. */
    private List<String> restore() throws InterruptedException {
        List<String> written = new ArrayList<>();
        ServiceRepair.restore(app);
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if (!t.getName().equals("ServiceRepair")) continue;
            while (t.isAlive()) {
                if (written.isEmpty() || !written.get(written.size() - 1).equals(list())) written.add(list());
                t.join(5);
            }
        }
        return written;
    }

    @Test public void aRecordedHelperIsAddedRemovedAndAddedAgain() throws Exception {
        ServiceRepair.connected(app, HomeKeyService.class);
        List<String> written = restore();
        assertEquals(OTHER + ":" + HOME_KEY, list());
        assertTrue(on());
        // Android forgets that the helper crashed only when it sees it leave the list.
        assertTrue(String.valueOf(written), written.lastIndexOf(OTHER) > written.indexOf(OTHER + ":" + HOME_KEY));
    }

    @Test public void bothHelpersComeBackToAnEmptyList() throws Exception {
        list(null);
        ServiceRepair.connected(app, HomeKeyService.class);
        ServiceRepair.connected(app, InputKeyService.class);
        restore();
        assertTrue(list(), list().equals(HOME_KEY + ":" + INPUT_KEY) || list().equals(INPUT_KEY + ":" + HOME_KEY));
    }

    @Test public void aHelperTheUserTurnedOffStaysOff() throws Exception {
        ServiceRepair.connected(app, HomeKeyService.class);
        ServiceRepair.disconnected(app, HomeKeyService.class);
        restore();
        assertEquals(OTHER, list());
        assertFalse(on());
    }

    @Test public void aCompleteListThatIsOnIsLeftAlone() throws Exception {
        ServiceRepair.connected(app, HomeKeyService.class);
        list(HOME_KEY + ":" + OTHER);
        Settings.Secure.putInt(app.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        restore();
        assertEquals(HOME_KEY + ":" + OTHER, list());
    }

    @Test public void aMalformedListDoesNotStopTheRepair() throws Exception {
        list(":junk::/:" + OTHER);
        ServiceRepair.connected(app, HomeKeyService.class);
        restore();
        assertEquals(OTHER + ":" + HOME_KEY, list());
    }

    @Test public void theRepairWithoutThePermissionDoesNothing() throws Exception {
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        ServiceRepair.connected(app, HomeKeyService.class);
        restore();
        assertEquals(OTHER, list());
    }
}
