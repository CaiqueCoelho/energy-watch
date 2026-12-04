package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import com.google.android.gms.wearable.DataMap;
import java.time.LocalDate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowPendingIntent;

@RunWith(RobolectricTestRunner.class)
public class CommandsTest {
    private Application app;
    private SharedPreferences prefs;
    private FakeRegistrar registrar;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().putString("day", LocalDate.now().toString()).commit();
        registrar = FakeRegistrar.install();
    }

    @After
    public void tearDown() { FakeRegistrar.uninstall(); }

    private static DataMap command(String action, long sentAt) {
        DataMap map = new DataMap();
        map.putString("action", action);
        map.putLong("sentAt", sentAt);
        return map;
    }

    private Notification posted(int id) {
        return shadowOf(app.getSystemService(NotificationManager.class)).getNotification(id);
    }

    @Test
    public void checkinIsStoredLikeTheWatchButton() {
        DataMap map = command("checkin", 100);
        map.putInt("checkin", -12);

        assertEquals("ok", Commands.apply(app, map));

        assertEquals(-12, prefs.getInt("checkin", 0));
        assertTrue(System.currentTimeMillis() - prefs.getLong("checkTime", 0) < 5_000);
        assertEquals(100, prefs.getLong("commandAt", 0));
        assertEquals("ok", prefs.getString("commandResult", ""));
    }

    @Test
    public void settingsChangeOnlyTheFieldsSent() {
        prefs.edit().putInt("wakeMinute", 420).putFloat("resting", 60f).commit();
        DataMap map = command("settings", 100);
        map.putInt("targetMinutes", 450);

        assertEquals("ok", Commands.apply(app, map));

        assertEquals(450, prefs.getInt("targetMinutes", 0));
        assertEquals(420, prefs.getInt("wakeMinute", 0));
        assertEquals(60f, prefs.getFloat("resting", 0), 0);
    }

    @Test
    public void settingsCanSetWakeTimeAndRestingHeartRate() {
        DataMap map = command("settings", 100);
        map.putInt("wakeMinute", 390);
        map.putFloat("resting", 58f);

        Commands.apply(app, map);

        assertEquals(390, prefs.getInt("wakeMinute", 0));
        assertEquals(58f, prefs.getFloat("resting", 0), 0);
    }

    @Test
    public void invalidCommandChangesNothingButIsReported() {
        DataMap map = command("settings", 100);
        map.putInt("targetMinutes", 30);

        assertEquals("invalid", Commands.apply(app, map));

        assertFalse(prefs.contains("targetMinutes"));
        assertEquals(100, prefs.getLong("commandAt", 0));
        assertEquals("invalid", prefs.getString("commandResult", ""));
    }

    @Test
    public void commandNotNewerThanTheLastOneIsIgnored() {
        prefs.edit().putLong("commandAt", 200).commit();
        DataMap map = command("checkin", 200);
        map.putInt("checkin", 8);

        assertNull(Commands.apply(app, map));
        map.putLong("sentAt", 150);
        assertNull(Commands.apply(app, map));

        assertFalse(prefs.contains("checkin"));
        assertEquals(200, prefs.getLong("commandAt", 0));
    }

    @Test
    public void clearedDataDoesNotReplayTheSameCommand() {
        DataMap map = command("checkin", 100);
        map.putInt("checkin", 8);
        Commands.apply(app, map);

        State.clearAll(app);
        Commands.apply(app, map);

        assertFalse(prefs.contains("checkin"));
    }

    @Test
    public void stopStopsTheMonitorService() {
        assertEquals("ok", Commands.apply(app, command("stop", 100)));

        Intent stopped = shadowOf(app).getNextStoppedService();
        assertNotNull(stopped);
        assertEquals(MonitorService.class.getName(), stopped.getComponent().getClassName());
    }

    @Test
    public void stopFromThePhonePausesMonitoring() {
        prefs.edit().putBoolean("running", true).commit();

        Commands.apply(app, command("stop", 100));

        assertTrue(prefs.getBoolean("paused", false));
        assertFalse(prefs.getBoolean("running", true));
        assertEquals(1, registrar.unregisters);
    }

    @Test
    public void startFromThePhoneStartsPassiveMonitoringWithoutATap() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS, Manifest.permission.POST_NOTIFICATIONS);
        prefs.edit().putBoolean("paused", true).commit();

        assertEquals("ok", Commands.apply(app, command("start", 100)));

        assertFalse(prefs.contains("paused"));
        assertTrue(prefs.getBoolean("running", false));
        assertNull(posted(Commands.START_NOTIFICATION));
    }

    @Test
    public void startFromThePhoneAsksForATapWhenOnlyTheSensorFallbackWorks() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS, Manifest.permission.POST_NOTIFICATIONS);
        prefs.edit().putBoolean("passiveSupported", false).commit();

        assertEquals("needs_tap", Commands.apply(app, command("start", 100)));

        Notification notification = posted(Commands.START_NOTIFICATION);
        assertNotNull(notification);
        ShadowPendingIntent pending = shadowOf(notification.contentIntent);
        assertTrue(pending.isActivityIntent());
        Intent open = pending.getSavedIntent();
        assertEquals(MainActivity.class.getName(), open.getComponent().getClassName());
        assertTrue(open.getBooleanExtra(MainActivity.EXTRA_START, false));
        assertEquals("needs_tap", prefs.getString("commandResult", ""));
    }

    @Test
    public void smartAlarmSettingsAreStoredAndScheduled() {
        DataMap map = command("settings", 100);
        map.putBoolean("alarmOn", true);
        map.putInt("alarmWindow", 45);

        assertEquals("ok", Commands.apply(app, map));

        assertTrue(prefs.getBoolean("alarmOn", false));
        assertEquals(45, prefs.getInt("alarmWindow", 0));
        assertTrue(prefs.getLong("alarmNext", 0) > System.currentTimeMillis());
    }

    @Test
    public void switchingTheAlarmOffClearsTheNextAlarm() {
        prefs.edit().putBoolean("alarmOn", true).putLong("alarmNext", 5L).commit();
        DataMap map = command("settings", 100);
        map.putBoolean("alarmOn", false);

        assertEquals("ok", Commands.apply(app, map));

        assertFalse(prefs.getBoolean("alarmOn", true));
        assertFalse(prefs.contains("alarmNext"));
    }

    @Test
    public void alarmWindowOutsideTheChoicesIsRefused() {
        DataMap map = command("settings", 100);
        map.putInt("alarmWindow", 20);

        assertEquals("invalid", Commands.apply(app, map));
        assertFalse(prefs.contains("alarmWindow"));
    }

    @Test
    public void checkinFromThePhoneFeedsTheCheckinLog() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 3_600_000L).commit();
        DataMap map = command("checkin", 100);
        map.putInt("checkin", 8);

        Commands.apply(app, map);

        assertEquals("-12", prefs.getString("checkinLog", ""));
    }

    @Test
    public void napCommandStartsANapUntilTheChosenTime() {
        long wake = System.currentTimeMillis() + 40 * 60_000L;
        DataMap map = command("nap", 100);
        map.putLong("napWake", wake);

        assertEquals("ok", Commands.apply(app, map));

        assertEquals(wake, prefs.getLong("napDeadline", 0));
    }

    @Test
    public void napMoreThanThreeHoursAheadIsRefused() {
        DataMap map = command("nap", 100);
        map.putLong("napWake", System.currentTimeMillis() + 4 * 3_600_000L);

        assertEquals("invalid", Commands.apply(app, map));

        assertFalse(prefs.contains("napDeadline"));
    }

    @Test
    public void napStopCancelsTheNap() {
        prefs.edit().putLong("napDeadline", System.currentTimeMillis() + 1_800_000L).commit();

        assertEquals("ok", Commands.apply(app, command("napStop", 100)));

        assertFalse(prefs.contains("napDeadline"));
    }

    @Test
    public void napSwitchesAreStored() {
        DataMap map = command("settings", 100);
        map.putBoolean("napEarly", false);
        map.putBoolean("napReminder", true);

        assertEquals("ok", Commands.apply(app, map));

        assertFalse(prefs.getBoolean("napEarly", true));
        assertTrue(prefs.getBoolean("napReminder", false));
    }
}
