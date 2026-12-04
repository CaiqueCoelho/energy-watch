package com.caique.energy;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.time.ZoneId;

final class Alarm {
    static final String ACTION_WINDOW = "com.caique.energy.ALARM_WINDOW";
    static final String ACTION_DEADLINE = "com.caique.energy.ALARM_DEADLINE";
    static final String EXTRA_DEADLINE = "deadline";
    static final int RING_NOTIFICATION = 5;
    static final int DEFAULT_WINDOW = 30;
    private static final long MIN = 60_000L;

    private Alarm() {}

    static void schedule(Context context) {
        SharedPreferences p = State.prefs(context);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (!p.getBoolean("alarmOn", false)) {
            alarms.cancel(trigger(context, ACTION_WINDOW, 0));
            alarms.cancel(trigger(context, ACTION_DEADLINE, 0));
            p.edit().remove("alarmNext").apply();
            return;
        }
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        int wakeMinute = p.getInt("wakeMinute", 420);
        long deadline = Rules.nextWake(now, zone, wakeMinute);
        if (deadline == p.getLong("alarmRang", 0)) deadline = Rules.nextWake(deadline, zone, wakeMinute);
        long start = Math.max(now, deadline - p.getInt("alarmWindow", DEFAULT_WINDOW) * MIN);
        PendingIntent show = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        try {
            alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(deadline, show), trigger(context, ACTION_DEADLINE, deadline));
            if (start < deadline) alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(start, show), trigger(context, ACTION_WINDOW, deadline));
            else alarms.cancel(trigger(context, ACTION_WINDOW, 0));
        } catch (SecurityException notAllowed) {
            p.edit().remove("alarmNext").apply();
            return;
        }
        p.edit().putLong("alarmNext", deadline).apply();
    }

    static synchronized boolean ring(Context context, long deadline) {
        SharedPreferences p = State.prefs(context);
        if (p.getLong("alarmRang", 0) == deadline) return false;
        p.edit().putLong("alarmRang", deadline).commit();
        showRing(context, "Bom dia", "Hora de acordar");
        schedule(context);
        return true;
    }

    static void showRing(Context context, String title, String text) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("wake", "Despertador", NotificationManager.IMPORTANCE_HIGH));
        Intent open = new Intent(context, WakeActivity.class).putExtra(WakeActivity.EXTRA_TITLE, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent full = PendingIntent.getActivity(context, RING_NOTIFICATION, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, "wake").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title).setContentText(text).setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(full, true).setContentIntent(full).setOngoing(true).build();
        if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
            manager.notify(RING_NOTIFICATION, notification);
        else
            context.getSystemService(Vibrator.class).vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400, 800, 400, 800, 400, 800}, -1));
    }

    private static PendingIntent trigger(Context context, String action, long deadline) {
        Intent intent = new Intent(context, AlarmReceiver.class).setAction(action).putExtra(EXTRA_DEADLINE, deadline);
        int code = ACTION_WINDOW.equals(action) ? 1 : 2;
        return PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
