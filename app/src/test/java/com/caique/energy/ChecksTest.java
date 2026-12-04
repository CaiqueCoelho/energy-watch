package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ChecksTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60 * MIN;
    private Application app;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().putString("day", LocalDate.now().toString()).commit();
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS, Manifest.permission.POST_NOTIFICATIONS);
    }

    private Notification posted(int id) {
        return shadowOf(app.getSystemService(NotificationManager.class)).getNotification(id);
    }

    private static int minuteNow() {
        LocalTime time = LocalTime.now();
        return time.getHour() * 60 + time.getMinute();
    }

    private void seedTiringDay() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 405 * MIN).putFloat("load", 25f)
            .putInt("wakeMinute", Math.floorMod(minuteNow() - 405, 1440)).putInt("targetMinutes", 480).commit();
    }

    @Test
    public void pauseIsSuggestedWhenTheEstimateReachesFifty() {
        seedTiringDay();

        Checks.run(app);

        Notification pause = posted(Checks.PAUSE_NOTIFICATION);
        assertNotNull(pause);
        assertEquals("Hora de uma pausa", pause.extras.getString(Notification.EXTRA_TITLE));
        assertEquals("Pausa de 5 minutos: um café ou água e uma volta curta.",
            pause.extras.getString(Notification.EXTRA_TEXT));
        assertTrue(System.currentTimeMillis() - prefs.getLong("lastPause", 0) < 5_000);
    }

    @Test
    public void noPauseWithinNinetyMinutesOfTheLastOne() {
        seedTiringDay();
        prefs.edit().putLong("lastPause", System.currentTimeMillis() - 30 * MIN).commit();

        Checks.run(app);

        assertNull(posted(Checks.PAUSE_NOTIFICATION));
    }

    @Test
    public void noPauseInQuietHours() {
        seedTiringDay();
        prefs.edit().putInt("wakeMinute", Math.floorMod(minuteNow() + 60, 1440)).putInt("targetMinutes", 360).commit();

        Checks.run(app);

        assertNull(posted(Checks.PAUSE_NOTIFICATION));
    }

    @Test
    public void lowAlertWaitsWhenAPauseWasJustSuggestedAndCountsAsAPause() {
        long now = System.currentTimeMillis();
        prefs.edit().putInt("wakeMinute", Math.floorMod(minuteNow() - 60, 1440)).putInt("targetMinutes", 360)
            .putFloat("sleep", 0f).putLong("wake", now - 20 * HOUR).putFloat("bpm", 70f).putLong("sample", now)
            .putLong("lowSince", now - 11 * MIN).putLong("lastPause", now - 30 * MIN).commit();

        Checks.run(app);
        assertNull(posted(2));

        prefs.edit().putLong("lastPause", now - 91 * MIN).commit();
        Checks.run(app);
        assertNotNull(posted(2));
        assertTrue(System.currentTimeMillis() - prefs.getLong("lastPause", 0) < 5_000);
        assertNull(posted(Checks.PAUSE_NOTIFICATION));
    }

    @Test
    public void statusIsNotResentWithoutAChange() {
        seedTiringDay();
        prefs.edit().putLong("lastPause", System.currentTimeMillis()).commit();
        Checks.run(app);
        int sent = prefs.getInt("publishes", 0);

        Checks.run(app);

        assertEquals(sent, prefs.getInt("publishes", 0));
    }

    @Test
    public void statusIsResentAfterThirtyMinutes() {
        seedTiringDay();
        prefs.edit().putLong("lastPause", System.currentTimeMillis()).commit();
        Checks.run(app);
        int sent = prefs.getInt("publishes", 0);
        prefs.edit().putLong("publishedAt", System.currentTimeMillis() - 31 * MIN).commit();

        Checks.run(app);

        assertEquals(sent + 1, prefs.getInt("publishes", 0));
    }

    @Test
    public void batteryBaselineStartsAtTheCurrentLevelAndRestartsAfterCharging() {
        app.sendStickyBroadcast(new Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, 80).putExtra(BatteryManager.EXTRA_SCALE, 100));

        Checks.run(app);
        assertEquals(80, prefs.getInt("batteryStart", 0));
        long started = prefs.getLong("batteryStartAt", 0);
        assertTrue(System.currentTimeMillis() - started < 5_000);

        prefs.edit().putInt("batteryStart", 70).putLong("batteryStartAt", 5L).commit();
        Checks.run(app);
        assertEquals(80, prefs.getInt("batteryStart", 0));
        assertTrue(prefs.getLong("batteryStartAt", 0) > 5L);

        prefs.edit().putInt("batteryStart", 90).putLong("batteryStartAt", 5L).commit();
        Checks.run(app);
        assertEquals(90, prefs.getInt("batteryStart", 0));
        assertEquals(5L, prefs.getLong("batteryStartAt", 0));
    }

    @Test
    public void newDayResetsTheActivityCounters() {
        prefs.edit().putString("day", "2000-01-01").putInt("batches", 9).putInt("publishes", 4).putInt("sensorMinutes", 3).commit();

        State.newDay(app);

        assertFalse(prefs.contains("batches"));
        assertFalse(prefs.contains("publishes"));
        assertFalse(prefs.contains("sensorMinutes"));
    }

    @Test
    public void napReminderIsSentAtTheSuggestedTimeWhenSwitchedOn() {
        prefs.edit().putInt("wakeMinute", Math.floorMod(minuteNow() - 450, 1440)).putInt("targetMinutes", 480)
            .putBoolean("napReminder", true).commit();

        Checks.run(app);

        Notification reminder = posted(Checks.NAP_NOTIFICATION);
        assertEquals("Boa hora para uma soneca", reminder.extras.getString(Notification.EXTRA_TITLE));
        assertTrue(prefs.getLong("lastNapReminder", 0) > 0);
    }

    @Test
    public void napReminderIsOffByDefault() {
        prefs.edit().putInt("wakeMinute", Math.floorMod(minuteNow() - 450, 1440)).putInt("targetMinutes", 480).commit();

        Checks.run(app);

        assertNull(posted(Checks.NAP_NOTIFICATION));
    }
}
