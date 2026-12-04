package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import android.app.AlarmManager;
import org.robolectric.shadows.ShadowAlarmManager;
import java.time.LocalDate;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class MonitoringTest {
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

    private void grantSensors() { shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS); }

    private List<ShadowAlarmManager.ScheduledAlarm> checks() {
        return shadowOf(app.getSystemService(AlarmManager.class)).getScheduledAlarms();
    }

    @Test
    public void ensureStartsPassiveMonitoringWithoutAForegroundService() throws Exception {
        grantSensors();

        Monitoring.ensure(app);

        assertEquals(1, registrar.registers);
        assertTrue(prefs.getBoolean("running", false));
        assertTrue(prefs.getBoolean("sensorActive", false));
        assertNull(shadowOf(app).getNextStartedService());
        assertEquals(1, checks().size());
        assertEquals(AlarmManager.INTERVAL_FIFTEEN_MINUTES, checks().get(0).getIntervalMs());
        assertEquals(Checks.ACTION, shadowOf(checks().get(0).operation).getSavedIntent().getAction());
    }

    @Test
    public void ensureDoesNothingWhileTheUserHasPaused() {
        grantSensors();
        prefs.edit().putBoolean("paused", true).commit();

        Monitoring.ensure(app);

        assertEquals(0, registrar.registers);
        assertFalse(prefs.getBoolean("running", false));
    }

    @Test
    public void ensureNeedsTheSensorPermission() {
        Monitoring.ensure(app);

        assertEquals(0, registrar.registers);
    }

    @Test
    public void pauseUnregistersStopsTheFallbackAndRemembersIt() throws Exception {
        grantSensors();
        Monitoring.ensure(app);

        Monitoring.pause(app);

        assertEquals(1, registrar.unregisters);
        assertTrue(prefs.getBoolean("paused", false));
        assertFalse(prefs.getBoolean("running", true));
        assertFalse(prefs.getBoolean("sensorActive", true));
        assertEquals(MonitorService.class.getName(), shadowOf(app).getNextStoppedService().getComponent().getClassName());
        assertTrue(checks().isEmpty());
    }

    @Test
    public void resumeClearsThePauseAndStartsAgain() {
        grantSensors();
        prefs.edit().putBoolean("paused", true).commit();

        Monitoring.resume(app);

        assertFalse(prefs.contains("paused"));
        assertEquals(1, registrar.registers);
        assertTrue(prefs.getBoolean("running", false));
    }

    @Test
    public void withoutPassiveHeartRateTheForegroundStartUsesTheSensorService() {
        grantSensors();
        registrar.supported = false;

        Monitoring.ensure(app);

        Intent started = shadowOf(app).getNextStartedService();
        assertEquals(MonitorService.class.getName(), started.getComponent().getClassName());
        assertFalse(prefs.getBoolean("passiveSupported", true));
    }

    @Test
    public void startingMonitoringRestartsTheBatteryMeasurement() {
        grantSensors();
        prefs.edit().putInt("batteryStart", 90).putLong("batteryStartAt", 5L).commit();

        Monitoring.ensure(app);

        assertFalse(prefs.contains("batteryStartAt"));
    }

    @Test
    public void backgroundStartWithoutPassiveHeartRateTriesTheSensorServiceFirst() {
        grantSensors();
        registrar.supported = false;

        Monitoring.ensure(app);

        Intent started = shadowOf(app).getNextStartedService();
        assertEquals(MonitorService.class.getName(), started.getComponent().getClassName());
        assertNull(shadowOf(app.getSystemService(android.app.NotificationManager.class)).getNotification(Commands.START_NOTIFICATION));
    }

    @Test
    public void quarterHourCheckIsKeptEvenWhenPassiveRegistrationFails() {
        grantSensors();
        registrar.supported = false;

        Monitoring.ensure(app);

        assertEquals(1, checks().size());
        assertEquals(Checks.ACTION, shadowOf(checks().get(0).operation).getSavedIntent().getAction());
    }
}
