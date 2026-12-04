package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorManager;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.SensorEventBuilder;
import org.robolectric.shadows.ShadowSensor;

@RunWith(RobolectricTestRunner.class)
public class SensorHeartFeedTest {
    private Application app;
    private SharedPreferences prefs;
    private Sensor heart;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(app);
        prefs.edit().clear().putString("day", LocalDate.now().toString()).commit();
        heart = ShadowSensor.newInstance(Sensor.TYPE_HEART_RATE);
    }

    private SensorEvent reading(float bpm, int accuracy) {
        return SensorEventBuilder.newBuilder().setSensor(heart).setValues(new float[]{bpm}).setAccuracy(accuracy).build();
    }

    @Test
    public void startListensAndReportsTheSensorActive() {
        shadowOf(app.getSystemService(SensorManager.class)).addSensor(heart);
        SensorHeartFeed feed = new SensorHeartFeed(app);

        feed.start();

        assertTrue(shadowOf(app.getSystemService(SensorManager.class)).hasListener(feed));
        assertTrue(prefs.getBoolean("sensorActive", false));
    }

    @Test
    public void watchWithoutHeartSensorReportsItInactive() {
        prefs.edit().putBoolean("sensorActive", true).commit();

        new SensorHeartFeed(app).start();

        assertFalse(prefs.getBoolean("sensorActive", true));
    }

    @Test
    public void readingsWaitInMemoryUntilFlush() {
        shadowOf(app.getSystemService(SensorManager.class)).addSensor(heart);
        SensorHeartFeed feed = new SensorHeartFeed(app);
        feed.start();

        feed.onSensorChanged(reading(72f, SensorManager.SENSOR_STATUS_ACCURACY_HIGH));
        assertFalse(prefs.contains("bpm"));

        feed.flush();
        assertEquals(72f, prefs.getFloat("bpm", 0), 0);
    }

    @Test
    public void unreliableReadingsAreDropped() {
        shadowOf(app.getSystemService(SensorManager.class)).addSensor(heart);
        SensorHeartFeed feed = new SensorHeartFeed(app);
        feed.start();

        feed.onSensorChanged(reading(72f, SensorManager.SENSOR_STATUS_UNRELIABLE));
        feed.flush();

        assertFalse(prefs.contains("bpm"));
    }

    @Test
    public void stopUnregistersAndSavesWhatIsBuffered() {
        shadowOf(app.getSystemService(SensorManager.class)).addSensor(heart);
        SensorHeartFeed feed = new SensorHeartFeed(app);
        feed.start();
        feed.onSensorChanged(reading(66f, SensorManager.SENSOR_STATUS_ACCURACY_HIGH));

        feed.stop();

        assertFalse(shadowOf(app.getSystemService(SensorManager.class)).hasListener(feed));
        assertEquals(66f, prefs.getFloat("bpm", 0), 0);
    }
}
