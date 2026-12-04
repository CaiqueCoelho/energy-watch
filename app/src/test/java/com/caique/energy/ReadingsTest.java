package com.caique.energy;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.health.services.client.data.DataPointContainer;
import androidx.health.services.client.data.DataType;
import androidx.health.services.client.data.SampleDataPoint;
import androidx.test.core.app.ApplicationProvider;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ReadingsTest {
    private static final long MIN = 60_000L;
    private Application app;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().putString("day", LocalDate.now().toString()).commit();
    }

    private static Readings.Sample at(float bpm, long time) { return new Readings.Sample(bpm, time); }

    private static long today(int hour, int minute) {
        return LocalDate.now().atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    @Test
    public void batchStoresTheNewestReading() {
        long now = System.currentTimeMillis();

        Readings.add(app, Arrays.asList(at(72f, now - MIN), at(70f, now - 2 * MIN)));

        assertEquals(72f, prefs.getFloat("bpm", 0), 0);
        assertEquals(now - MIN, prefs.getLong("sample", 0));
    }

    @Test
    public void implausibleReadingsAreIgnored() {
        long now = System.currentTimeMillis();

        Readings.add(app, Arrays.asList(at(29f, now), at(221f, now), at(Float.NaN, now)));

        assertFalse(prefs.contains("sample"));
        assertFalse(prefs.contains("bpm"));
    }

    @Test
    public void readingsNotNewerThanTheLastSampleAreIgnored() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("bpm", 60f).putLong("sample", now).commit();

        Readings.add(app, Collections.singletonList(at(90f, now - MIN)));

        assertEquals(60f, prefs.getFloat("bpm", 0), 0);
    }

    @Test
    public void loadCountsElevatedHeartRateForUpToTenMinutesPerGap() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("resting", 65f).putLong("sample", now - 20 * MIN).commit();

        Readings.add(app, Collections.singletonList(at(125f, now)));

        assertEquals(7.5f, prefs.getFloat("load", 0), 1e-4);
    }

    @Test
    public void storedLoadNeverExceeds25() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("load", 24f).putFloat("resting", 65f).putLong("sample", now - 10 * MIN).commit();

        Readings.add(app, Collections.singletonList(at(180f, now)));

        assertEquals(25f, prefs.getFloat("load", 0), 0);
    }

    @Test
    public void lowestReadingOfTheNightIsKeptOnceTheDayStarts() {
        prefs.edit().putInt("wakeMinute", 420).putInt("targetMinutes", 480).commit();

        Readings.add(app, Arrays.asList(at(55f, today(2, 0)), at(52f, today(2, 10)), at(54f, today(2, 20)), at(70f, today(8, 0))));

        assertEquals("52", prefs.getString("restLows", ""));
        assertFalse(prefs.contains("nightLow"));
    }

    @Test
    public void nightLowSurvivesBetweenBatches() {
        prefs.edit().putInt("wakeMinute", 420).putInt("targetMinutes", 480).commit();

        Readings.add(app, Arrays.asList(at(55f, today(2, 0)), at(52f, today(2, 10))));
        Readings.add(app, Arrays.asList(at(54f, today(2, 20)), at(70f, today(8, 0))));

        assertEquals("52", prefs.getString("restLows", ""));
    }

    @Test
    public void nightsWithFewerThanThreeReadingsAreNotKept() {
        prefs.edit().putInt("wakeMinute", 420).putInt("targetMinutes", 480).commit();

        Readings.add(app, Arrays.asList(at(55f, today(2, 0)), at(52f, today(2, 10)), at(70f, today(8, 0))));

        assertEquals("", prefs.getString("restLows", ""));
    }

    @Test
    public void healthServicesPointsBecomeWallClockSamples() {
        SampleDataPoint<Double> point = new SampleDataPoint<>(DataType.HEART_RATE_BPM, 61.0, Duration.ofSeconds(100), new Bundle(), null);
        DataPointContainer container = new DataPointContainer(Collections.singletonList(point));

        List<Readings.Sample> samples = Readings.fromHealthServices(container, Instant.ofEpochMilli(1_000_000L));

        assertEquals(1, samples.size());
        assertEquals(61f, samples.get(0).bpm, 0);
        assertEquals(1_100_000L, samples.get(0).at);
    }
}
