package com.caique.energy;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.ArrayList;

public class SmartAlarmService extends Service implements SensorEventListener {
    static final int NOTIFICATION = 7;
    private static final long MINUTE = 60_000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Float> movement = new ArrayList<>();
    private final ArrayList<Float> heart = new ArrayList<>();
    private final Runnable tick = this::minute;
    private SensorManager sensors;
    private PowerManager.WakeLock lock;
    private long deadline;
    private long endsAt;
    private long startedAt;
    private boolean nap;
    private int napLimit;
    private boolean napEarly;
    private int napOnset = -1;
    private double moveSum, heartSum;
    private int moveCount, heartCount;
    private float lastMagnitude = Float.NaN;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        long requested = intent == null ? 0 : intent.getLongExtra(Alarm.EXTRA_DEADLINE, 0);
        long now = System.currentTimeMillis();
        if (checkSelfPermission(Manifest.permission.BODY_SENSORS) != PackageManager.PERMISSION_GRANTED || requested <= now) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (sensors != null) return START_NOT_STICKY;
        deadline = requested;
        startedAt = now;
        endsAt = SystemClock.elapsedRealtime() + (deadline - now);
        nap = intent.getBooleanExtra(Nap.EXTRA_NAP, false);
        napLimit = intent.getIntExtra(Nap.EXTRA_LIMIT, Rules.NAP_SHORT_MINUTES);
        napEarly = intent.getBooleanExtra(Nap.EXTRA_EARLY, true);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("smart_alarm", "Despertador inteligente", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION, new Notification.Builder(this, "smart_alarm").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(nap ? "Soneca" : "Despertador inteligente")
            .setContentText(nap ? "Acompanhando o início do sono" : "Procurando um momento de sono leve").build());
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "energy:smart-alarm");
        lock.acquire(deadline - now + MINUTE);
        sensors = getSystemService(SensorManager.class);
        Sensor heartSensor = sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE);
        Sensor motion = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (heartSensor != null) sensors.registerListener(this, heartSensor, SensorManager.SENSOR_DELAY_NORMAL);
        if (motion != null) sensors.registerListener(this, motion, SensorManager.SENSOR_DELAY_NORMAL);
        handler.postDelayed(tick, MINUTE);
        return START_NOT_STICKY;
    }

    void minute() {
        movement.add(moveCount == 0 ? Float.NaN : (float) (moveSum / moveCount));
        heart.add(heartCount == 0 ? Float.NaN : (float) (heartSum / heartCount));
        moveSum = heartSum = 0;
        moveCount = heartCount = 0;
        if (nap ? napMinute() : Rules.lightSleep(toArray(movement), toArray(heart))) {
            if (nap) Nap.finish(this, deadline, movement.size() - napOnset); else Alarm.ring(this, deadline);
            stopSelf();
        } else if (SystemClock.elapsedRealtime() >= endsAt) {
            stopSelf();
        } else {
            handler.postDelayed(tick, MINUTE);
        }
    }

    private boolean napMinute() {
        float[] moves = toArray(movement);
        float[] beats = toArray(heart);
        if (napOnset < 0) napOnset = Rules.napOnset(moves, beats);
        SharedPreferences p = State.prefs(this);
        if (napOnset >= 0 && !p.contains("napAsleepAt")) {
            p.edit().putLong("napAsleepAt", startedAt + napOnset * MINUTE).apply();
            StatusPublisher.publish(this);
        }
        return Rules.napRing(moves, beats, napOnset, napLimit, napEarly);
    }

    private static float[] toArray(ArrayList<Float> values) {
        float[] result = new float[values.size()];
        for (int i = 0; i < result.length; i++) result[i] = values.get(i);
        return result;
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER && event.values.length >= 3) {
            float magnitude = (float) Math.sqrt(event.values[0] * event.values[0] + event.values[1] * event.values[1] + event.values[2] * event.values[2]);
            if (Float.isFinite(lastMagnitude)) { moveSum += Math.abs(magnitude - lastMagnitude); moveCount++; }
            lastMagnitude = magnitude;
        } else if (event.sensor.getType() == Sensor.TYPE_HEART_RATE && event.values.length > 0
            && event.accuracy != SensorManager.SENSOR_STATUS_UNRELIABLE && event.accuracy != SensorManager.SENSOR_STATUS_NO_CONTACT
            && Rules.plausibleBpm(event.values[0])) {
            heartSum += event.values[0];
            heartCount++;
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (sensors != null) sensors.unregisterListener(this);
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }
}
