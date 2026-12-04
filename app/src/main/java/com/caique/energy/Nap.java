package com.caique.energy;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.time.LocalTime;

final class Nap {
    static final String ACTION_START = "com.caique.energy.NAP_START";
    static final String ACTION_DEADLINE = "com.caique.energy.NAP_DEADLINE";
    static final String EXTRA_NAP = "nap";
    static final String EXTRA_LIMIT = "limit";
    static final String EXTRA_EARLY = "early";
    private static final long MIN = 60_000L;
    private static final long START_DELAY_MS = 1_000L;

    private Nap() {}

    static Rules.NapPlan plan(Context context) {
        SharedPreferences p = State.prefs(context);
        long now = System.currentTimeMillis();
        boolean hasSleep = p.contains("sleep") && !Rules.sleepExpired(now, p.getLong("wake", 0));
        LocalTime time = LocalTime.now();
        return Rules.napPlan(p.getInt("wakeMinute", 420), State.bedMinute(context), hasSleep ? p.getFloat("sleep", 0) : -1f,
            p.getInt("targetMinutes", 480), time.getHour() * 60 + time.getMinute());
    }

    static boolean active(Context context, long now) {
        return State.prefs(context).getLong("napDeadline", 0) > now;
    }

    static boolean start(Context context, long deadline) {
        long now = System.currentTimeMillis();
        if (!Rules.validNapWake(deadline, now)) return false;
        Rules.NapPlan plan = plan(context);
        State.prefs(context).edit().putLong("napDeadline", deadline).putLong("napStartedAt", now)
            .putInt("napLimit", plan == null ? Rules.NAP_SHORT_MINUTES : plan.asleepLimit).remove("napAsleepAt").apply();
        arm(context, deadline, now);
        StatusPublisher.publish(context);
        return true;
    }

    static void rearm(Context context) {
        long deadline = State.prefs(context).getLong("napDeadline", 0);
        long now = System.currentTimeMillis();
        if (deadline > now) arm(context, deadline, now);
        else if (deadline > 0) finish(context, deadline);
    }

    // The search starts from an alarm-clock alarm because Android 12+ lets only that start a health service from the background.
    private static void arm(Context context, long deadline, long now) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent show = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        try {
            alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(deadline, show), trigger(context, ACTION_DEADLINE, deadline));
            alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(now + START_DELAY_MS, show), trigger(context, ACTION_START, deadline));
        } catch (SecurityException notAllowed) {}
    }

    static void search(Context context, long deadline) {
        SharedPreferences p = State.prefs(context);
        if (deadline <= System.currentTimeMillis() || p.getLong("napDeadline", 0) != deadline) return;
        Intent intent = new Intent(context, SmartAlarmService.class).putExtra(Alarm.EXTRA_DEADLINE, deadline).putExtra(EXTRA_NAP, true)
            .putExtra(EXTRA_LIMIT, p.getInt("napLimit", Rules.NAP_SHORT_MINUTES)).putExtra(EXTRA_EARLY, p.getBoolean("napEarly", true));
        try { context.startForegroundService(intent); } catch (RuntimeException blocked) {}
    }

    static void cancel(Context context) {
        disarm(context);
        context.stopService(new Intent(context, SmartAlarmService.class));
        State.prefs(context).edit().remove("napDeadline").remove("napStartedAt").remove("napLimit").remove("napAsleepAt").apply();
        StatusPublisher.publish(context);
    }

    static boolean finish(Context context, long deadline) {
        long asleepAt = State.prefs(context).getLong("napAsleepAt", 0);
        return finish(context, deadline, asleepAt > 0 ? (int) (Math.max(0, System.currentTimeMillis() - asleepAt) / MIN) : 0);
    }

    static synchronized boolean finish(Context context, long deadline, int slept) {
        SharedPreferences p = State.prefs(context);
        if (deadline == 0 || p.getLong("napDeadline", 0) != deadline) return false;
        int total = p.getInt("napSlept", 0) + slept;
        p.edit().putInt("napSlept", total).putInt("napBoost", Rules.napBoost(total))
            .remove("napDeadline").remove("napStartedAt").remove("napLimit").remove("napAsleepAt").commit();
        disarm(context);
        Alarm.showRing(context, "Fim da soneca", slept > 0 ? "Você dormiu " + slept + " min" : "Hora de levantar");
        StatusPublisher.publish(context);
        return true;
    }

    private static void disarm(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        alarms.cancel(trigger(context, ACTION_DEADLINE, 0));
        alarms.cancel(trigger(context, ACTION_START, 0));
    }

    private static PendingIntent trigger(Context context, String action, long deadline) {
        Intent intent = new Intent(context, AlarmReceiver.class).setAction(action).putExtra(Alarm.EXTRA_DEADLINE, deadline);
        int code = ACTION_START.equals(action) ? 7 : 8;
        return PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
