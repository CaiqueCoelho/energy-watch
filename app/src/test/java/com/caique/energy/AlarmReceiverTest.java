package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class AlarmReceiverTest {
    private Application app;
    private SharedPreferences prefs;
    private FakeRegistrar registrar;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().commit();
        registrar = FakeRegistrar.install();
    }

    @After
    public void tearDown() { FakeRegistrar.uninstall(); }

    @Test
    public void quarterHourCheckRunsWhileMonitoring() {
        prefs.edit().putBoolean("running", true).putFloat("sleep", 8f).putLong("wake", System.currentTimeMillis() - 7_200_000L).commit();

        receive(Checks.ACTION, 0);

        assertTrue(prefs.contains("scoreLog"));
    }

    @Test
    public void quarterHourCheckDoesNothingWhenMonitoringIsOff() {
        prefs.edit().putFloat("sleep", 8f).putLong("wake", System.currentTimeMillis() - 7_200_000L).commit();

        receive(Checks.ACTION, 0);

        assertFalse(prefs.contains("scoreLog"));
    }

    @Test
    public void bootStartsMonitoringAgain() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);

        receive(Intent.ACTION_BOOT_COMPLETED, 0);

        assertEquals(1, registrar.registers);
        assertTrue(prefs.getBoolean("running", false));
    }

    @Test
    public void bootLeavesMonitoringPausedWhenTheUserPausedIt() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        prefs.edit().putBoolean("paused", true).commit();

        receive(Intent.ACTION_BOOT_COMPLETED, 0);

        assertEquals(0, registrar.registers);
    }

    private void receive(String action, long deadline) {
        new AlarmReceiver().onReceive(app, new Intent(action).putExtra(Alarm.EXTRA_DEADLINE, deadline));
    }

    @Test
    public void windowStartsTheSmartAlarmWithItsDeadline() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        long deadline = System.currentTimeMillis() + 1_800_000L;

        receive(Alarm.ACTION_WINDOW, deadline);

        Intent started = shadowOf(app).getNextStartedService();
        assertEquals(SmartAlarmService.class.getName(), started.getComponent().getClassName());
        assertEquals(deadline, started.getLongExtra(Alarm.EXTRA_DEADLINE, 0));
    }

    @Test
    public void windowWithoutSensorPermissionLeavesItToTheDeadline() {
        receive(Alarm.ACTION_WINDOW, System.currentTimeMillis() + 1_800_000L);

        assertNull(shadowOf(app).getNextStartedService());
    }

    @Test
    public void windowThatAlreadyRangStartsNothing() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        long deadline = System.currentTimeMillis() + 1_800_000L;
        prefs.edit().putLong("alarmRang", deadline).commit();

        receive(Alarm.ACTION_WINDOW, deadline);

        assertNull(shadowOf(app).getNextStartedService());
    }

    @Test
    public void deadlineStopsTheSearchAndRings() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        long deadline = System.currentTimeMillis();

        receive(Alarm.ACTION_DEADLINE, deadline);

        assertEquals(SmartAlarmService.class.getName(), shadowOf(app).getNextStoppedService().getComponent().getClassName());
        assertNotNull(shadowOf(app.getSystemService(NotificationManager.class)).getNotification(Alarm.RING_NOTIFICATION));
        assertEquals(deadline, prefs.getLong("alarmRang", 0));
    }

    @Test
    public void bootSchedulesTheAlarmAgain() {
        prefs.edit().putBoolean("alarmOn", true).putInt("wakeMinute", 420).commit();

        receive(Intent.ACTION_BOOT_COMPLETED, 0);

        assertTrue(prefs.getLong("alarmNext", 0) > System.currentTimeMillis());
    }

    @Test
    public void quarterHourCheckRestartsMonitoringThatStoppedWithoutAPause() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);

        receive(Checks.ACTION, 0);

        assertEquals(1, registrar.registers);
        assertTrue(prefs.getBoolean("running", false));
    }

    @Test
    public void quarterHourCheckLeavesPausedMonitoringAlone() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        prefs.edit().putBoolean("paused", true).commit();

        receive(Checks.ACTION, 0);

        assertEquals(0, registrar.registers);
        assertFalse(prefs.getBoolean("running", false));
    }

    @Test
    public void pauseActionFromTheNotificationPausesMonitoring() {
        receive(MonitorService.ACTION_PAUSE, 0);

        assertTrue(prefs.getBoolean("paused", false));
    }

    @Test
    public void napStartLaunchesTheNapSearchWithItsSettings() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        long deadline = System.currentTimeMillis() + 1_800_000L;
        prefs.edit().putLong("napDeadline", deadline).putInt("napLimit", 90).putBoolean("napEarly", false).commit();

        receive(Nap.ACTION_START, deadline);

        Intent started = shadowOf(app).getNextStartedService();
        assertEquals(SmartAlarmService.class.getName(), started.getComponent().getClassName());
        assertTrue(started.getBooleanExtra(Nap.EXTRA_NAP, false));
        assertEquals(deadline, started.getLongExtra(Alarm.EXTRA_DEADLINE, 0));
        assertEquals(90, started.getIntExtra(Nap.EXTRA_LIMIT, 0));
        assertFalse(started.getBooleanExtra(Nap.EXTRA_EARLY, true));
    }

    @Test
    public void napStartForACancelledNapStartsNothing() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);

        receive(Nap.ACTION_START, System.currentTimeMillis() + 1_800_000L);

        assertNull(shadowOf(app).getNextStartedService());
    }

    @Test
    public void napDeadlineStopsTheSearchRingsAndCountsTheSleep() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        long now = System.currentTimeMillis();
        prefs.edit().putLong("napDeadline", now).putLong("napAsleepAt", now - 25 * 60_000L).commit();

        receive(Nap.ACTION_DEADLINE, now);

        assertEquals(SmartAlarmService.class.getName(), shadowOf(app).getNextStoppedService().getComponent().getClassName());
        assertNotNull(shadowOf(app.getSystemService(NotificationManager.class)).getNotification(Alarm.RING_NOTIFICATION));
        assertEquals(25, prefs.getInt("napSlept", 0));
        assertEquals(4, prefs.getInt("napBoost", 0));
        assertFalse(prefs.contains("napDeadline"));
    }

    @Test
    public void bootArmsAPendingNapAgain() {
        long deadline = System.currentTimeMillis() + 1_800_000L;
        prefs.edit().putLong("napDeadline", deadline).commit();

        receive(Intent.ACTION_BOOT_COMPLETED, 0);

        assertTrue(shadowOf(app.getSystemService(android.app.AlarmManager.class)).getScheduledAlarms().stream()
            .anyMatch(alarm -> alarm.getTriggerAtMs() == deadline));
    }
}
