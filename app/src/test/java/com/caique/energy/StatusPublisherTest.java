package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import com.google.android.gms.wearable.DataMap;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class StatusPublisherTest {
    private Application app;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().commit();
    }

    @Test
    public void statusSnapshotCarriesWhatThePhoneShows() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 3_600_000L).putBoolean("autoSleep", true)
            .putFloat("bpm", 71f).putLong("sample", now - 60_000L).putFloat("load", 4f).putBoolean("running", true)
            .putBoolean("sensorActive", true).putInt("wakeMinute", 420).putInt("targetMinutes", 480).putFloat("resting", 60f)
            .putString("scoreLog", "480:70").putLong("commandAt", 99).putString("commandResult", "ok").commit();

        DataMap status = StatusPublisher.snapshot(app, now);

        assertEquals(now, status.getLong("updatedAt"));
        assertEquals(State.score(app), status.getInt("score"));
        assertEquals(71f, status.getFloat("bpm"), 0);
        assertEquals(now - 60_000L, status.getLong("sample"));
        assertEquals(4f, status.getFloat("load"), 0);
        assertTrue(status.getBoolean("running"));
        assertTrue(status.getBoolean("sensorActive"));
        assertTrue(status.getBoolean("autoSleep"));
        assertEquals(8f, status.getFloat("sleep"), 0);
        assertEquals(now - 3_600_000L, status.getLong("wake"));
        assertEquals(420, status.getInt("wakeMinute"));
        assertEquals(480, status.getInt("targetMinutes"));
        assertEquals(23 * 60 + 15, status.getInt("bedMinute"));
        assertEquals(60f, status.getFloat("resting"), 0);
        assertEquals("480:70", status.getString("scoreLog"));
        assertEquals(99, status.getLong("commandAt"));
        assertEquals("ok", status.getString("commandResult"));
        assertEquals("manual", status.getString("restingSource"));
        assertEquals("phone", status.getString("sleepSource"));
    }

    @Test
    public void statusCarriesTheSuggestedPausesAsMinutesOfTheDay() {
        long now = System.currentTimeMillis();
        java.time.LocalTime time = java.time.LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 405 * 60_000L).putFloat("load", 25f)
            .putString("sleepSource", "watch").putInt("wakeMinute", Math.floorMod(minute - 405, 1440)).putInt("targetMinutes", 480).commit();

        DataMap status = StatusPublisher.snapshot(app, now);

        assertEquals(minute + "," + Math.floorMod(minute + 90, 1440) + "," + Math.floorMod(minute + 180, 1440) + ","
            + Math.floorMod(minute + 270, 1440), status.getString("pauses"));
        assertEquals("watch", status.getString("sleepSource"));
    }

    @Test
    public void statusCarriesForecastDebtAndAlarm() {
        long now = System.currentTimeMillis();
        java.time.LocalTime time = java.time.LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        prefs.edit().putFloat("sleep", 6f).putLong("wake", now - 2 * 3_600_000L)
            .putInt("wakeMinute", Math.floorMod(minute - 120, 1440)).putInt("targetMinutes", 360)
            .putLong("sleepSync", now).putString("sleepHistory", "5,8")
            .putBoolean("alarmOn", true).putInt("alarmWindow", 15).putLong("alarmNext", 1234L).commit();

        DataMap status = StatusPublisher.snapshot(app, now);

        assertEquals(1f, status.getFloat("debt"), 1e-6);
        assertTrue(status.getInt("forecastMinute") >= 0);
        assertTrue(status.getBoolean("alarmOn"));
        assertEquals(15, status.getInt("alarmWindow"));
        assertEquals(1234L, status.getLong("alarmNext"));
    }

    @Test
    public void statusSnapshotLeavesMissingValuesOut() {
        DataMap status = StatusPublisher.snapshot(app, 1000);

        assertEquals(-1, status.getInt("score"));
        assertFalse(status.containsKey("bpm"));
        assertFalse(status.containsKey("sleep"));
        assertEquals(420, status.getInt("wakeMinute"));
        assertEquals(480, status.getInt("targetMinutes"));
        assertEquals(65f, status.getFloat("resting"), 0);
        assertEquals("default", status.getString("restingSource"));
        assertEquals(-1, status.getInt("forecastMinute"));
        assertFalse(status.getBoolean("alarmOn"));
        assertEquals(30, status.getInt("alarmWindow"));
        assertFalse(status.containsKey("alarmNext"));
        assertEquals("", status.getString("pauses"));
        assertFalse(status.containsKey("sleepSource"));
    }

    @Test
    public void publishWithoutPlayServicesDoesNotCrash() {
        StatusPublisher.publish(app);
    }

    @Test
    public void statusSaysWhichWatchPermissionsAreGranted() {
        assertFalse(StatusPublisher.snapshot(app, 1000).getBoolean("sensorsGranted", true));
        assertFalse(StatusPublisher.snapshot(app, 1000).getBoolean("notificationsGranted", true));

        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        assertTrue(StatusPublisher.snapshot(app, 1000).getBoolean("sensorsGranted", false));
        assertFalse(StatusPublisher.snapshot(app, 1000).getBoolean("notificationsGranted", true));

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        assertTrue(StatusPublisher.snapshot(app, 1000).getBoolean("notificationsGranted", false));
    }

    @Test
    public void statusCarriesThePauseAndTheNap() {
        long now = System.currentTimeMillis();
        java.time.LocalTime time = java.time.LocalTime.now();
        int wake = Math.floorMod(time.getHour() * 60 + time.getMinute() - 60, 1440);
        prefs.edit().putBoolean("paused", true).putInt("wakeMinute", wake).putInt("targetMinutes", 480)
            .putLong("napDeadline", now + 1_800_000L).putLong("napAsleepAt", now - 300_000L).putInt("napBoost", 4).putInt("napSlept", 18)
            .putBoolean("napEarly", false).putBoolean("napReminder", true).commit();

        DataMap status = StatusPublisher.snapshot(app, now);

        assertTrue(status.getBoolean("paused"));
        assertEquals(Math.floorMod(wake + 450, 1440), status.getInt("napMinute"));
        assertEquals(20, status.getInt("napLimit"));
        assertFalse(status.getBoolean("napFull"));
        assertEquals(now + 1_800_000L, status.getLong("napDeadline"));
        assertEquals(now - 300_000L, status.getLong("napAsleepAt"));
        assertFalse(status.getBoolean("napEarly"));
        assertTrue(status.getBoolean("napReminder"));
        assertEquals(4, status.getInt("napBoost"));
        assertEquals(18, status.getInt("napSlept"));
    }

    @Test
    public void statusWithoutANapSuggestionSendsMinusOne() {
        java.time.LocalTime time = java.time.LocalTime.now();
        prefs.edit().putInt("wakeMinute", Math.floorMod(time.getHour() * 60 + time.getMinute() - 600, 1440)).commit();

        DataMap status = StatusPublisher.snapshot(app, System.currentTimeMillis());

        assertEquals(-1, status.getInt("napMinute"));
        assertEquals(0L, status.getLong("napDeadline"));
        assertTrue(status.getBoolean("napEarly"));
        assertFalse(status.getBoolean("napReminder"));
        assertFalse(status.getBoolean("paused"));
    }

    @Test
    public void statusCarriesTheScoreFactors() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 3_600_000L).putFloat("load", 4f).commit();

        DataMap status = StatusPublisher.snapshot(app, now);

        String[] parts = status.getString("factors").split(",");
        assertEquals(8, parts.length);
        int total = EnergyModel.BASE;
        for (String part : parts) total += Integer.parseInt(part);
        assertEquals(status.getInt("score"), total);
        assertEquals("40", parts[EnergyModel.SLEEP]);
        assertEquals("-4", parts[EnergyModel.LOAD]);
    }

    @Test
    public void statusWithoutSleepHasNoFactors() {
        assertEquals("", StatusPublisher.snapshot(app, System.currentTimeMillis()).getString("factors"));
    }

}
