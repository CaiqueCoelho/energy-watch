package com.caique.energy;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.time.LocalTime;

final class State {
    static final long HISTORY_MAX_AGE_MS = 2 * Rules.DAY_MS;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("energy", Context.MODE_PRIVATE); }
    static void newDay(Context c) {
        SharedPreferences p = prefs(c);
        String today = LocalDate.now().toString();
        if (!today.equals(p.getString("day", ""))) {
            p.edit().putString("day", today)
                .remove("load").remove("checkin").remove("checkTime").remove("lowSince").remove("scoreLog")
                .remove("batches").remove("publishes").remove("sensorMinutes").remove("napBoost").remove("napSlept").apply();
        }
    }
    static void clearAll(Context c) {
        SharedPreferences p = prefs(c);
        long lastSync = p.getLong("sleepSync", 0);
        long lastCommand = p.getLong("commandAt", 0);
        boolean paused = p.getBoolean("paused", false);
        SharedPreferences.Editor edit = p.edit().clear().putLong("sleepSync", lastSync).putLong("commandAt", lastCommand);
        if (paused) edit.putBoolean("paused", true);
        edit.apply();
    }
    static double debt(Context c) {
        SharedPreferences p = prefs(c);
        if (System.currentTimeMillis() - p.getLong("sleepSync", 0) > HISTORY_MAX_AGE_MS) return 0;
        return Rules.sleepDebt(p.getString("sleepHistory", ""), p.getInt("targetMinutes", 480));
    }
    static int bedMinute(Context c) {
        SharedPreferences p = prefs(c);
        return Rules.bedMinute(p.getInt("wakeMinute", 420), p.getInt("targetMinutes", 480), debt(c));
    }
    static float resting(Context c) {
        SharedPreferences p = prefs(c);
        if (p.contains("resting")) return p.getFloat("resting", 65);
        Float learned = Rules.learnedResting(p.getString("restLows", ""));
        return learned == null ? 65 : learned;
    }
    static String restingSource(Context c) {
        SharedPreferences p = prefs(c);
        if (p.contains("resting")) return "manual";
        return Rules.learnedResting(p.getString("restLows", "")) == null ? "default" : "learned";
    }
    static int offset(Context c) {
        return Rules.checkinOffset(prefs(c).getString("checkinLog", ""));
    }
    static int score(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        int check = Rules.activeCheckin(now, p.getLong("checkTime", 0), p.getInt("checkin", 0));
        return estimate(c, now, check, offset(c));
    }
    static void checkin(Context c, int value) {
        newDay(c);
        long now = System.currentTimeMillis();
        int base = estimate(c, now, 0, 0);
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor edit = p.edit().putInt("checkin", value).putLong("checkTime", now);
        if (base >= 0) edit.putString("checkinLog", Rules.appendCheckinError(p.getString("checkinLog", ""), Rules.checkinTarget(value) - base));
        edit.apply();
    }
    static String sleepSource(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("sleep")) return null;
        return p.getString("sleepSource", p.getBoolean("autoSleep", false) ? "phone" : "manual");
    }
    static int[] pauseOffsets(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (!p.contains("sleep") || Rules.sleepExpired(now, p.getLong("wake", 0))) return new int[0];
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        int bed = bedMinute(c);
        if (Rules.inQuietHours(minute, p.getInt("wakeMinute", 420), bed)) return new int[0];
        double awake = Math.max(0, now - p.getLong("wake", now)) / 3600000.0;
        long lastPause = p.getLong("lastPause", 0);
        long since = lastPause == 0 ? Long.MAX_VALUE : Math.max(0, now - lastPause) / 60000;
        return Rules.pausePlan(p.getFloat("sleep", 0), awake, p.getFloat("load", 0), debt(c), offset(c), napBoost(c), minute, bed, since);
    }
    static int[] pauseMinutes(Context c) {
        int[] offsets = pauseOffsets(c);
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        int[] minutes = new int[offsets.length];
        for (int i = 0; i < offsets.length; i++) minutes[i] = Math.floorMod(minute + offsets[i], 1440);
        return minutes;
    }
    static String batteryText(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        long startAt = p.getLong("batteryStartAt", 0);
        int level = Battery.level(c);
        Float drain = startAt == 0 || level < 0 ? null : Rules.drainPerHour(p.getInt("batteryStart", 0), startAt, level, now);
        java.time.ZonedDateTime since = java.time.Instant.ofEpochMilli(startAt).atZone(java.time.ZoneId.systemDefault());
        return Rules.batteryText(drain, since.getHour() * 60 + since.getMinute(), p.getInt("batches", 0),
            p.getInt("publishes", 0), p.getInt("sensorMinutes", 0));
    }
    static int forecastMinute(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (!p.contains("sleep") || Rules.sleepExpired(now, p.getLong("wake", 0))) return -1;
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        int bed = bedMinute(c);
        if (Rules.inQuietHours(minute, p.getInt("wakeMinute", 420), bed)) return -1;
        double awake = Math.max(0, now - p.getLong("wake", now)) / 3600000.0;
        double ahead = EnergyModel.forecastLowHours(p.getFloat("sleep", 0), awake, p.getFloat("load", 0), debt(c), offset(c), napBoost(c),
            Rules.minutesUntilBed(minute, bed) / 60.0);
        return ahead < 0 ? -1 : Math.floorMod(minute + (int) Math.round(ahead * 60), 1440);
    }
    static int[] factors(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (estimate(c, now, 0, 0) < 0) return null;
        int check = Rules.activeCheckin(now, p.getLong("checkTime", 0), p.getInt("checkin", 0));
        return EnergyModel.factors(p.getFloat("sleep", 0), awakeHours(c, now), p.getFloat("load", 0), check, debt(c), offset(c), napBoost(c));
    }
    static double awakeHours(Context c, long now) {
        return Math.max(0, now - prefs(c).getLong("wake", now)) / 3600000.0;
    }
    private static int estimate(Context c, long now, int check, int offset) {
        SharedPreferences p = prefs(c);
        if (!p.contains("sleep") || Rules.sleepExpired(now, p.getLong("wake", 0))) return -1;
        double awake = Math.max(0, now - p.getLong("wake", now)) / 3600000.0;
        float sleep = p.getFloat("sleep", 0);
        float load = p.getFloat("load", 0);
        if (!Float.isFinite(sleep) || !Float.isFinite(load) || !Double.isFinite(awake)) return -1;
        return EnergyModel.estimate(sleep, awake, load, check, debt(c), offset, napBoost(c));
    }
    static int napBoost(Context c) { return prefs(c).getInt("napBoost", 0); }
}
