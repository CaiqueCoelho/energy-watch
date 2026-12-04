package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;

@RunWith(RobolectricTestRunner.class)
public class MonitorServiceTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60 * MIN;
    private Application app;
    private SharedPreferences prefs;

    static final class FakeFeed implements HeartFeed {
        int starts, flushes, stops;
        @Override public void start() { starts++; }
        @Override public void flush() { flushes++; }
        @Override public void stop() { stops++; }
    }

    private FakeFeed feed;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().putString("day", LocalDate.now().toString()).commit();
        feed = new FakeFeed();
        HeartFeed.Provider.factory = context -> feed;
    }

    @After
    public void tearDown() { HeartFeed.Provider.factory = SensorHeartFeed::new; }

    private void grantAll() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS, Manifest.permission.POST_NOTIFICATIONS);
    }

    private ServiceController<MonitorService> start() {
        ServiceController<MonitorService> controller = Robolectric.buildService(MonitorService.class).create().startCommand(0, 1);
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private Notification posted(int id) {
        return shadowOf(app.getSystemService(NotificationManager.class)).getNotification(id);
    }

    private void seedLowEnergy(long lowSince) {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 0f).putLong("wake", now - 20 * HOUR)
            .putFloat("bpm", 70f).putLong("sample", now).putLong("lowSince", lowSince).commit();
    }

    private void setScheduleRelativeToNow(int wakeOffsetMinutes, int targetMinutes) {
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        prefs.edit().putInt("wakeMinute", Math.floorMod(minute + wakeOffsetMinutes, 1440)).putInt("targetMinutes", targetMinutes).commit();
    }

    @Test
    public void startRunsInForegroundAndStartsTheHeartFeedOnce() {
        grantAll();
        ServiceController<MonitorService> controller = start();
        controller.startCommand(0, 2);

        assertNotNull(shadowOf(controller.get()).getLastForegroundNotification());
        assertEquals(1, feed.starts);
        assertTrue(prefs.getBoolean("running", false));
    }

    @Test
    public void startWithoutSensorPermissionStopsWithoutStartingTheFeed() {
        ServiceController<MonitorService> controller = start();

        assertTrue(shadowOf(controller.get()).isStoppedBySelf());
        assertEquals(0, feed.starts);
        assertFalse(prefs.getBoolean("running", false));
    }

    @Test
    public void destroyStopsTheFeedAndMarksStopped() {
        grantAll();
        ServiceController<MonitorService> controller = start();
        prefs.edit().putBoolean("sensorActive", true).commit();

        controller.destroy();

        assertEquals(1, feed.stops);
        assertFalse(prefs.getBoolean("running", true));
        assertFalse(prefs.getBoolean("sensorActive", true));
    }

    @Test
    public void everyMinuteCheckSavesBufferedReadingsFirst() {
        grantAll();
        start();
        assertEquals(1, feed.flushes);

        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(1));

        assertEquals(2, feed.flushes);
    }

    @Test
    public void lowEnergyAlertAfterTenMinutesOutsideQuietHours() {
        grantAll();
        setScheduleRelativeToNow(-60, 360);
        seedLowEnergy(System.currentTimeMillis() - 11 * MIN);

        start();

        assertNotNull(posted(2));
        assertTrue(prefs.getLong("lastAlert", 0) > 0);
    }

    @Test
    public void lowEnergyAlertWaitsForTenMinutes() {
        grantAll();
        setScheduleRelativeToNow(-60, 360);
        seedLowEnergy(System.currentTimeMillis() - 5 * MIN);

        start();

        assertNull(posted(2));
    }

    @Test
    public void lowEnergyAlertIsSilentInQuietHours() {
        grantAll();
        setScheduleRelativeToNow(60, 360);
        seedLowEnergy(System.currentTimeMillis() - 11 * MIN);

        start();

        assertNull(posted(2));
    }

    @Test
    public void staleHeartRateClearsLowTracking() {
        grantAll();
        setScheduleRelativeToNow(-60, 360);
        seedLowEnergy(System.currentTimeMillis() - 11 * MIN);
        prefs.edit().putLong("sample", System.currentTimeMillis() - 16 * MIN).commit();

        start();

        assertNull(posted(2));
        assertFalse(prefs.contains("lowSince"));
    }

    @Test
    public void bedtimeReminderWithinThirtyMinutes() {
        grantAll();
        setScheduleRelativeToNow(15 + 465, 480);

        start();

        assertNotNull(posted(3));
    }

    @Test
    public void noBedtimeReminderHoursBeforeBed() {
        grantAll();
        setScheduleRelativeToNow(120 + 480, 480);

        start();

        assertNull(posted(3));
    }

    @Test
    public void evaluationLogsTodaysScore() {
        grantAll();
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 2 * HOUR).commit();

        start();

        LocalTime time = LocalTime.now();
        String[] entry = prefs.getString("scoreLog", "").split(":");
        assertEquals(2, entry.length);
        assertTrue(Math.abs(time.getHour() * 60 + time.getMinute() - Integer.parseInt(entry[0])) <= 1);
        assertEquals(State.score(app), Integer.parseInt(entry[1]));
    }

    @Test
    public void evaluationWithoutSleepLogsNothing() {
        grantAll();

        start();

        assertFalse(prefs.contains("scoreLog"));
    }

    @Test
    public void androidRestartsTheSensorServiceAfterKillingIt() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        MonitorService service = Robolectric.buildService(MonitorService.class).create().get();

        assertEquals(android.app.Service.START_STICKY, service.onStartCommand(null, 0, 1));
    }

    @Test
    public void stickyRestartStopsAtOnceWhenTheUserPaused() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        prefs.edit().putBoolean("paused", true).commit();
        MonitorService service = Robolectric.buildService(MonitorService.class).create().get();

        assertEquals(android.app.Service.START_NOT_STICKY, service.onStartCommand(null, 0, 1));
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void monitoringNotificationHasAPauseAction() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        MonitorService service = Robolectric.buildService(MonitorService.class).create().startCommand(0, 1).get();

        Notification notification = shadowOf(service).getLastForegroundNotification();

        assertEquals("Pausar", notification.actions[0].title.toString());
        assertEquals(MonitorService.ACTION_PAUSE, shadowOf(notification.actions[0].actionIntent).getSavedIntent().getAction());
    }
}
