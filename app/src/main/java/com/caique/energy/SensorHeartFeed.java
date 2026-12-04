package com.caique.energy;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import java.util.ArrayList;

final class SensorHeartFeed implements HeartFeed, SensorEventListener {
    static final int MAX_REPORT_LATENCY_US = 5 * 60 * 1_000_000;
    private final Context context;
    private final ArrayList<Readings.Sample> buffer = new ArrayList<>();
    private SensorManager sensors;

    SensorHeartFeed(Context context) { this.context = context; }

    @Override public void start() {
        sensors = context.getSystemService(SensorManager.class);
        Sensor heart = sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE);
        boolean active = heart != null && sensors.registerListener(this, heart, SensorManager.SENSOR_DELAY_NORMAL, MAX_REPORT_LATENCY_US);
        State.prefs(context).edit().putBoolean("sensorActive", active).apply();
    }

    @Override public synchronized void flush() {
        if (buffer.isEmpty()) return;
        ArrayList<Readings.Sample> batch = new ArrayList<>(buffer);
        buffer.clear();
        Readings.add(context, batch);
    }

    @Override public void stop() {
        if (sensors != null) sensors.unregisterListener(this);
        flush();
    }

    @Override public synchronized void onSensorChanged(SensorEvent event) {
        if (event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE || event.values.length == 0) return;
        long now = System.currentTimeMillis();
        long at = now - Math.max(0, (SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000);
        buffer.add(new Readings.Sample(event.values[0], event.timestamp > 0 ? at : now));
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
