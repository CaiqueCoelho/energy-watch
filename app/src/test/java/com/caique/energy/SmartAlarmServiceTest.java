package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorManager;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;
import java.time.Duration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.SensorEventBuilder;
import org.robolectric.shadows.ShadowSensor;

@RunWith(RobolectricTestRunner.class)
public class SmartAlarmServiceTest {
    private static final long MIN = 60_000L;
    private Application app;
    private Sensor heart;
    private Sensor motion;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        State.prefs(app).edit().clear().commit();
        heart = ShadowSensor.newInstance(Sensor.TYPE_HEART_RATE);
        motion = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER);
        shadowOf(app.getSystemService(SensorManager.class)).addSensor(heart);
        shadowOf(app.getSystemService(SensorManager.class)).addSensor(motion);
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private ServiceController<SmartAlarmService> start(long deadline) {
        Intent intent = new Intent(app, SmartAlarmService.class).putExtra(Alarm.EXTRA_DEADLINE, deadline);
        return Robolectric.buildService(SmartAlarmService.class, intent).create().startCommand(0, 1);
    }

    private SensorEvent acceleration(float z) {
        return SensorEventBuilder.newBuilder().setSensor(motion).setValues(new float[]{0f, 0f, z}).setAccuracy(SensorManager.SENSOR_STATUS_ACCURACY_HIGH).build();
    }

    private SensorEvent bpm(float value) {
        return SensorEventBuilder.newBuilder().setSensor(heart).setValues(new float[]{value}).setAccuracy(SensorManager.SENSOR_STATUS_ACCURACY_HIGH).build();
    }

    private void stillMinute(SmartAlarmService service) {
        service.onSensorChanged(acceleration(9.80f));
        service.onSensorChanged(acceleration(9.81f));
        service.onSensorChanged(bpm(55f));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1));
    }

    private boolean rang() {
        return shadowOf(app.getSystemService(NotificationManager.class)).getNotification(Alarm.RING_NOTIFICATION) != null;
    }

    @Test
    public void listensToHeartAndMotionDuringTheWindow() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        SmartAlarmService service = start(System.currentTimeMillis() + 30 * MIN).get();

        assertTrue(shadowOf(app.getSystemService(SensorManager.class)).hasListener(service, heart));
        assertTrue(shadowOf(app.getSystemService(SensorManager.class)).hasListener(service, motion));
        assertNotNull(shadowOf(service).getLastForegroundNotification());
    }

    @Test
    public void ringsWhenMovementRisesAfterThreeStillMinutes() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        long deadline = System.currentTimeMillis() + 30 * MIN;
        SmartAlarmService service = start(deadline).get();
        stillMinute(service);
        stillMinute(service);
        stillMinute(service);
        assertFalse(rang());

        service.onSensorChanged(acceleration(9.8f));
        service.onSensorChanged(acceleration(10.4f));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1));

        assertTrue(rang());
        assertEquals(deadline, State.prefs(app).getLong("alarmRang", 0));
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void destroyReleasesTheSensors() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        ServiceController<SmartAlarmService> controller = start(System.currentTimeMillis() + 30 * MIN);

        controller.destroy();

        assertFalse(shadowOf(app.getSystemService(SensorManager.class)).hasListener(controller.get()));
    }

    @Test
    public void ringsWhenHeartRateRisesFiveAboveTheStillMinutes() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        SmartAlarmService service = start(System.currentTimeMillis() + 30 * MIN).get();
        stillMinute(service);
        stillMinute(service);
        stillMinute(service);

        service.onSensorChanged(acceleration(9.80f));
        service.onSensorChanged(acceleration(9.81f));
        service.onSensorChanged(bpm(60f));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1));

        assertTrue(rang());
    }

    @Test
    public void withoutAnySignalItWaitsForTheDeadline() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        SmartAlarmService service = start(System.currentTimeMillis() + 30 * MIN).get();

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10));

        assertFalse(rang());
        assertFalse(shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void stopsWithoutRingingOnceTheDeadlinePasses() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        SmartAlarmService service = start(System.currentTimeMillis() + 2 * MIN).get();

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(3));

        assertFalse(rang());
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void withoutSensorPermissionItStopsAtOnce() {
        SmartAlarmService service = start(System.currentTimeMillis() + 30 * MIN).get();

        assertTrue(shadowOf(service).isStoppedBySelf());
        assertFalse(shadowOf(app.getSystemService(SensorManager.class)).hasListener(service));
    }

    private ServiceController<SmartAlarmService> startNap(long deadline, int limit, boolean early) {
        State.prefs(app).edit().putLong("napDeadline", deadline).commit();
        Intent intent = new Intent(app, SmartAlarmService.class).putExtra(Alarm.EXTRA_DEADLINE, deadline)
            .putExtra(Nap.EXTRA_NAP, true).putExtra(Nap.EXTRA_LIMIT, limit).putExtra(Nap.EXTRA_EARLY, early);
        return Robolectric.buildService(SmartAlarmService.class, intent).create().startCommand(0, 1);
    }

    @Test
    public void napRecordsWhenSleepStartsAfterFiveStillMinutes() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        long started = System.currentTimeMillis();
        SmartAlarmService service = startNap(started + 60 * MIN, 20, true).get();
        for (int i = 0; i < 4; i++) stillMinute(service);
        assertFalse(State.prefs(app).contains("napAsleepAt"));

        stillMinute(service);

        assertTrue(Math.abs(State.prefs(app).getLong("napAsleepAt", 0) - started) < 5_000);
    }

    @Test
    public void napRingsOnceTheSleepLimitIsReached() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        SmartAlarmService service = startNap(System.currentTimeMillis() + 60 * MIN, 20, true).get();
        for (int i = 0; i < 19; i++) stillMinute(service);
        assertFalse(rang());

        stillMinute(service);

        assertTrue(rang());
        assertEquals(4, State.prefs(app).getInt("napBoost", 0));
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void napWithEarlyWakeOffWaitsForTheChosenTime() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS);
        SmartAlarmService service = startNap(System.currentTimeMillis() + 60 * MIN, 20, false).get();
        for (int i = 0; i < 30; i++) stillMinute(service);

        assertFalse(rang());
        assertTrue(State.prefs(app).contains("napAsleepAt"));
    }

    @Test
    public void smartAlarmNotificationDoesNotShareTheIdOfThePauseAlert() {
        assertNotEquals(Checks.PAUSE_NOTIFICATION, SmartAlarmService.NOTIFICATION);
    }
}
