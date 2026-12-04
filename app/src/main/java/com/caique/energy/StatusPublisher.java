package com.caique.energy;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.content.SharedPreferences;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;

final class StatusPublisher {
    static final String PATH = "/energy/status";

    private StatusPublisher() {}

    static DataMap snapshot(Context context, long now) {
        SharedPreferences p = State.prefs(context);
        DataMap map = new DataMap();
        int wakeMinute = p.getInt("wakeMinute", 420);
        int targetMinutes = p.getInt("targetMinutes", 480);
        map.putLong("updatedAt", now);
        map.putInt("score", State.score(context));
        if (p.contains("sample")) {
            map.putFloat("bpm", p.getFloat("bpm", 0));
            map.putLong("sample", p.getLong("sample", 0));
        }
        map.putFloat("load", p.getFloat("load", 0));
        map.putBoolean("running", p.getBoolean("running", false));
        map.putBoolean("paused", p.getBoolean("paused", false));
        map.putBoolean("sensorActive", p.getBoolean("sensorActive", false));
        map.putBoolean("autoSleep", p.getBoolean("autoSleep", false));
        if (p.contains("sleep")) {
            map.putFloat("sleep", p.getFloat("sleep", 0));
            map.putLong("wake", p.getLong("wake", 0));
        }
        map.putInt("wakeMinute", wakeMinute);
        map.putInt("targetMinutes", targetMinutes);
        map.putInt("bedMinute", State.bedMinute(context));
        map.putFloat("resting", State.resting(context));
        map.putString("restingSource", State.restingSource(context));
        map.putFloat("debt", (float) State.debt(context));
        map.putInt("forecastMinute", State.forecastMinute(context));
        map.putBoolean("alarmOn", p.getBoolean("alarmOn", false));
        map.putInt("alarmWindow", p.getInt("alarmWindow", Alarm.DEFAULT_WINDOW));
        if (p.contains("alarmNext")) map.putLong("alarmNext", p.getLong("alarmNext", 0));
        Rules.NapPlan nap = Nap.plan(context);
        map.putInt("napMinute", nap == null ? -1 : nap.startMinute);
        map.putInt("napLimit", nap == null ? Rules.NAP_SHORT_MINUTES : nap.asleepLimit);
        map.putBoolean("napFull", nap != null && nap.fullCycle);
        map.putLong("napDeadline", p.getLong("napDeadline", 0));
        map.putLong("napAsleepAt", p.getLong("napAsleepAt", 0));
        map.putBoolean("napEarly", p.getBoolean("napEarly", true));
        map.putBoolean("napReminder", p.getBoolean("napReminder", false));
        map.putInt("napBoost", p.getInt("napBoost", 0));
        map.putInt("napSlept", p.getInt("napSlept", 0));
        map.putString("scoreLog", p.getString("scoreLog", ""));
        int[] factors = State.factors(context);
        map.putString("factors", factors == null ? "" : csv(factors));
        map.putString("pauses", csv(State.pauseMinutes(context)));
        String source = State.sleepSource(context);
        if (source != null) map.putString("sleepSource", source);
        map.putLong("commandAt", p.getLong("commandAt", 0));
        map.putString("commandResult", p.getString("commandResult", ""));
        map.putBoolean("sensorsGranted", granted(context, Manifest.permission.BODY_SENSORS));
        map.putBoolean("notificationsGranted", Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS));
        return map;
    }

    private static String csv(int[] values) {
        StringBuilder text = new StringBuilder();
        for (int value : values) text.append(text.length() > 0 ? "," : "").append(value);
        return text.toString();
    }

    static String key(Context context) {
        SharedPreferences p = State.prefs(context);
        return p.getBoolean("running", false) + "|" + p.getBoolean("sensorActive", false) + "|" + p.getFloat("sleep", -1)
            + "|" + p.getLong("wake", 0) + "|" + State.pauseOffsets(context).length + "|" + p.getLong("napDeadline", 0)
            + "|" + (Nap.plan(context) != null);
    }

    private static boolean granted(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    static void publish(Context context) { publish(context, true); }

    static void publish(Context context, boolean urgent) {
        SharedPreferences p = State.prefs(context);
        long now = System.currentTimeMillis();
        DataMap snapshot = snapshot(context, now);
        p.edit().putInt("publishes", p.getInt("publishes", 0) + 1).putInt("publishedScore", snapshot.getInt("score"))
            .putLong("publishedAt", now).putString("publishedKey", key(context)).apply();
        try {
            PutDataMapRequest request = PutDataMapRequest.create(PATH);
            request.getDataMap().putAll(snapshot);
            com.google.android.gms.wearable.PutDataRequest put = request.asPutDataRequest();
            Wearable.getDataClient(context).putDataItem(urgent ? put.setUrgent() : put);
        } catch (RuntimeException unavailable) {}
    }
}
