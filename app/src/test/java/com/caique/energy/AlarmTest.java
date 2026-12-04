package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowAlarmManager;

@RunWith(RobolectricTestRunner.class)
public class AlarmTest {
    private static final long MIN = 60_000L;
    private Application app;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().commit();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private List<Long> scheduled() {
        return shadowOf(app.getSystemService(AlarmManager.class)).getScheduledAlarms().stream()
            .map(ShadowAlarmManager.ScheduledAlarm::getTriggerAtMs).sorted().collect(Collectors.toList());
    }

    private int minuteFromNow(int offset) {
        LocalTime time = LocalTime.now();
        return Math.floorMod(time.getHour() * 60 + time.getMinute() + offset, 1440);
    }

    private static long todayAt(int minute) {
        return LocalDate.now().atTime(minute / 60, minute % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private Notification ringing() {
        return shadowOf(app.getSystemService(NotificationManager.class)).getNotification(Alarm.RING_NOTIFICATION);
    }

    @Test
    public void switchedOffSchedulesNothing() {
        prefs.edit().putLong("alarmNext", 5L).commit();

        Alarm.schedule(app);

        assertTrue(scheduled().isEmpty());
        assertFalse(prefs.contains("alarmNext"));
    }

    @Test
    public void switchedOnSetsAlarmClocksAtWindowStartAndWakeTime() {
        int wake = minuteFromNow(120);
        long deadline = todayAt(wake) > System.currentTimeMillis() ? todayAt(wake) : todayAt(wake) + 86_400_000L;
        prefs.edit().putBoolean("alarmOn", true).putInt("wakeMinute", wake).putInt("alarmWindow", 45).commit();

        Alarm.schedule(app);

        assertEquals(List.of(deadline - 45 * MIN, deadline), scheduled());
        assertEquals(deadline, prefs.getLong("alarmNext", 0));
    }

    @Test
    public void windowDefaultsToThirtyMinutes() {
        int wake = minuteFromNow(120);
        long deadline = todayAt(wake) > System.currentTimeMillis() ? todayAt(wake) : todayAt(wake) + 86_400_000L;
        prefs.edit().putBoolean("alarmOn", true).putInt("wakeMinute", wake).commit();

        Alarm.schedule(app);

        assertEquals(List.of(deadline - 30 * MIN, deadline), scheduled());
    }

    @Test
    public void insideTheWindowTheSearchStartsNow() {
        int wake = minuteFromNow(10);
        long deadline = todayAt(wake) > System.currentTimeMillis() ? todayAt(wake) : todayAt(wake) + 86_400_000L;
        prefs.edit().putBoolean("alarmOn", true).putInt("wakeMinute", wake).putInt("alarmWindow", 30).commit();
        long before = System.currentTimeMillis();

        Alarm.schedule(app);

        List<Long> alarms = scheduled();
        assertEquals(deadline, (long) alarms.get(1));
        assertTrue(alarms.get(0) >= before && alarms.get(0) <= System.currentTimeMillis());
    }

    @Test
    public void aWindowThatAlreadyRangMovesToTheNextDay() {
        int wake = minuteFromNow(10);
        long deadline = todayAt(wake) > System.currentTimeMillis() ? todayAt(wake) : todayAt(wake) + 86_400_000L;
        prefs.edit().putBoolean("alarmOn", true).putInt("wakeMinute", wake).putLong("alarmRang", deadline).commit();

        Alarm.schedule(app);

        long next = LocalDate.now().plusDays(todayAt(wake) > System.currentTimeMillis() ? 1 : 2).atTime(wake / 60, wake % 60)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals(next, prefs.getLong("alarmNext", 0));
    }

    @Test
    public void ringShowsAFullScreenAlarmOnlyOncePerWindow() {
        prefs.edit().putBoolean("alarmOn", true).putInt("wakeMinute", minuteFromNow(10)).commit();
        long deadline = System.currentTimeMillis() + 10 * MIN;

        assertTrue(Alarm.ring(app, deadline));
        Notification first = ringing();
        app.getSystemService(NotificationManager.class).cancelAll();
        assertFalse(Alarm.ring(app, deadline));

        assertNotNull(first);
        assertNotNull(first.fullScreenIntent);
        assertEquals(Notification.CATEGORY_ALARM, first.category);
        assertNull(ringing());
        assertEquals(deadline, prefs.getLong("alarmRang", 0));
    }

    @Test
    public void ringSchedulesTheFollowingWindow() {
        int wake = minuteFromNow(10);
        long deadline = todayAt(wake) > System.currentTimeMillis() ? todayAt(wake) : todayAt(wake) + 86_400_000L;
        prefs.edit().putBoolean("alarmOn", true).putInt("wakeMinute", wake).commit();

        Alarm.ring(app, deadline);

        assertEquals(deadline + 86_400_000L, prefs.getLong("alarmNext", 0), 3_600_000L);
        assertNotEquals(deadline, prefs.getLong("alarmNext", 0));
    }
}
