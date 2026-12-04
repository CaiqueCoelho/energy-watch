package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class NapTest {
    private static final long MIN = 60_000L;
    private Application app;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().putString("day", LocalDate.now().toString()).commit();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private boolean scheduledAt(long at) {
        return shadowOf(app.getSystemService(AlarmManager.class)).getScheduledAlarms().stream().anyMatch(alarm -> alarm.getTriggerAtMs() == at);
    }

    private static int minuteNow() {
        LocalTime time = LocalTime.now();
        return time.getHour() * 60 + time.getMinute();
    }

    @Test
    public void startStoresTheNapAndArmsItsWakeAlarm() {
        long now = System.currentTimeMillis();
        long deadline = now + 40 * MIN;

        assertTrue(Nap.start(app, deadline));

        assertEquals(deadline, prefs.getLong("napDeadline", 0));
        assertTrue(prefs.getLong("napStartedAt", 0) >= now);
        assertEquals(20, prefs.getInt("napLimit", 0));
        assertTrue(scheduledAt(deadline));
        assertEquals(2, shadowOf(app.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
    }

    @Test
    public void shortNightNapGetsTheFullCycleLimit() {
        long now = System.currentTimeMillis();
        prefs.edit().putInt("wakeMinute", Math.floorMod(minuteNow() - 60, 1440)).putInt("targetMinutes", 480)
            .putFloat("sleep", 6f).putLong("wake", now - 60 * MIN).commit();

        Nap.start(app, now + 120 * MIN);

        assertEquals(90, prefs.getInt("napLimit", 0));
    }

    @Test
    public void startRefusesAWakeTimeMoreThanThreeHoursAhead() {
        assertFalse(Nap.start(app, System.currentTimeMillis() + 181 * MIN));

        assertFalse(prefs.contains("napDeadline"));
        assertTrue(shadowOf(app.getSystemService(AlarmManager.class)).getScheduledAlarms().isEmpty());
    }

    @Test
    public void cancelClearsTheNapItsAlarmsAndTheSearch() {
        Nap.start(app, System.currentTimeMillis() + 40 * MIN);

        Nap.cancel(app);

        assertFalse(prefs.contains("napDeadline"));
        assertTrue(shadowOf(app.getSystemService(AlarmManager.class)).getScheduledAlarms().isEmpty());
        assertEquals(SmartAlarmService.class.getName(), shadowOf(app).getNextStoppedService().getComponent().getClassName());
    }

    @Test
    public void secondNapOfTheDayAddsToTodaysSleepAndBoost() {
        long now = System.currentTimeMillis();
        prefs.edit().putInt("napSlept", 18).putLong("napDeadline", now).putLong("napAsleepAt", now - 50 * MIN).commit();

        assertTrue(Nap.finish(app, now));

        assertEquals(68, prefs.getInt("napSlept", 0));
        assertEquals(8, prefs.getInt("napBoost", 0));
    }

    @Test
    public void napWithoutDetectedSleepRingsWithoutBoost() {
        long now = System.currentTimeMillis();
        prefs.edit().putLong("napDeadline", now).commit();

        assertTrue(Nap.finish(app, now));

        assertNotNull(shadowOf(app.getSystemService(NotificationManager.class)).getNotification(Alarm.RING_NOTIFICATION));
        assertEquals(0, prefs.getInt("napBoost", 0));
    }

    @Test
    public void finishIgnoresTheDeadlineOfAnotherNap() {
        long now = System.currentTimeMillis();
        prefs.edit().putLong("napDeadline", now + 10 * MIN).commit();

        assertFalse(Nap.finish(app, now));

        assertEquals(now + 10 * MIN, prefs.getLong("napDeadline", 0));
        assertNull(shadowOf(app.getSystemService(NotificationManager.class)).getNotification(Alarm.RING_NOTIFICATION));
    }
}
