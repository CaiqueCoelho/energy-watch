package com.caique.energy;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.SharedPreferences;
import androidx.health.services.client.data.UserActivityInfo;
import androidx.test.core.app.ApplicationProvider;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class HeartListenerTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60 * MIN;
    private Application app;
    private SharedPreferences prefs;
    private HeartListener listener;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().putString("day", LocalDate.now().toString()).commit();
        listener = Robolectric.buildService(HeartListener.class).create().get();
    }

    private void asleep(long at) { listener.onUserActivityInfoReceived(UserActivityInfo.createAsleepState(Instant.ofEpochMilli(at))); }
    private void awake(long at) { listener.onUserActivityInfoReceived(UserActivityInfo.createPassiveActivityState(Instant.ofEpochMilli(at))); }

    @Test
    public void batchSavesTheReadingCountsItAndRunsTheChecks() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 2 * HOUR).commit();

        HeartListener.receive(app, Collections.singletonList(new Readings.Sample(72f, now - MIN)));

        assertEquals(72f, prefs.getFloat("bpm", 0), 0);
        assertEquals(now - MIN, prefs.getLong("sample", 0));
        assertEquals(1, prefs.getInt("batches", 0));
        assertTrue(prefs.contains("scoreLog"));
    }

    @Test
    public void emptyBatchIsNotCounted() {
        HeartListener.receive(app, Collections.emptyList());

        assertEquals(0, prefs.getInt("batches", 0));
    }

    @Test
    public void nightDetectedByTheWatchBecomesTodaysSleep() {
        long wake = System.currentTimeMillis() - HOUR;
        asleep(wake - 7 * HOUR);
        awake(wake);

        assertEquals(7f, prefs.getFloat("sleep", 0), 1e-4);
        assertEquals(wake, prefs.getLong("wake", 0));
        assertEquals("watch", prefs.getString("sleepSource", ""));
        assertTrue(prefs.getBoolean("autoSleep", false));
    }

    @Test
    public void watchDoesNotReplacePhoneSleepOfTheSameNight() {
        long wake = System.currentTimeMillis() - HOUR;
        prefs.edit().putFloat("sleep", 6.5f).putLong("wake", wake - 20 * MIN).putBoolean("autoSleep", true)
            .putString("sleepSource", "phone").commit();

        asleep(wake - 7 * HOUR);
        awake(wake);

        assertEquals(6.5f, prefs.getFloat("sleep", 0), 0);
        assertEquals("phone", prefs.getString("sleepSource", ""));
    }

    @Test
    public void napShorterThanNinetyMinutesIsIgnored() {
        long now = System.currentTimeMillis();
        asleep(now - 80 * MIN);
        awake(now);

        assertFalse(prefs.contains("sleep"));
    }

    @Test
    public void lostPermissionMarksTheSensorInactive() {
        prefs.edit().putBoolean("sensorActive", true).commit();

        listener.onPermissionLost();

        assertFalse(prefs.getBoolean("sensorActive", true));
    }

    @Test
    public void lostPermissionAlsoStopsCountingAsRunning() {
        prefs.edit().putBoolean("running", true).commit();

        listener.onPermissionLost();

        assertFalse(prefs.getBoolean("running", true));
    }
}
