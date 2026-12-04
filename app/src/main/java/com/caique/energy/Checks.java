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
import android.os.SystemClock;
import java.time.LocalTime;

final class Checks {
    static final int LOW_NOTIFICATION = 2;
    static final int BED_NOTIFICATION = 3;
    static final int PAUSE_NOTIFICATION = 6;
    static final int NAP_NOTIFICATION = 8;
    static final String ACTION = "com.caique.energy.CHECK";
    private static final long PAUSE_GAP_MS = Rules.PAUSE_GAP_MINUTES * 60_000L;

    private Checks() {}

    static synchronized void run(Context context) {
        State.newDay(context);
        SharedPreferences p = State.prefs(context);
        long now = System.currentTimeMillis();
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        int bed = State.bedMinute(context);
        boolean quiet = Rules.inQuietHours(minute, p.getInt("wakeMinute", 420), bed);
        int score = State.score(context);
        trackBattery(context, p, now);
        String log = p.getString("scoreLog", "");
        String nextLog = Rules.appendScoreLog(log, minute, score);
        if (!nextLog.equals(log)) p.edit().putString("scoreLog", nextLog).apply();
        boolean low = Rules.isLow(score, now, p.getLong("sample", 0));
        if (!low) p.edit().remove("lowSince").apply();
        else if (!p.contains("lowSince")) p.edit().putLong("lowSince", now).apply();
        else if (Rules.shouldSendLowAlert(now, p.getLong("lowSince", now), p.getLong("lastAlert", 0), quiet)
            && now - p.getLong("lastPause", 0) >= PAUSE_GAP_MS) {
            alert(context, LOW_NOTIFICATION, "Reserva estimada baixa", "Como você se sente? Considere uma pausa de 5 minutos.");
            p.edit().putLong("lastAlert", now).putLong("lastPause", now).apply();
        }
        int[] pauses = State.pauseOffsets(context);
        if (pauses.length > 0 && pauses[0] == 0) {
            alert(context, PAUSE_NOTIFICATION, "Hora de uma pausa", Rules.pauseText(Rules.minutesUntilBed(minute, bed)));
            p.edit().putLong("lastPause", now).apply();
        }
        Rules.NapPlan nap = Nap.plan(context);
        if (Rules.shouldSendNapReminder(minute, nap, now, p.getLong("lastNapReminder", 0), p.getBoolean("napReminder", false), Nap.active(context, now))) {
            alert(context, NAP_NOTIFICATION, "Boa hora para uma soneca", "Até " + nap.asleepLimit + " min de sono. Abra o Energy Watch para começar.");
            p.edit().putLong("lastNapReminder", now).apply();
        }
        if (Rules.shouldSendBedAlert(Rules.minutesUntilBed(minute, bed), now, p.getLong("lastBedAlert", 0))) {
            alert(context, BED_NOTIFICATION, "Hora de desacelerar", "Sua meta de sono começa em até 30 minutos.");
            p.edit().putLong("lastBedAlert", now).apply();
        }
        if (Rules.shouldPublishStatus(p.getInt("publishedScore", -1), score, p.getLong("publishedAt", 0), now,
            !StatusPublisher.key(context).equals(p.getString("publishedKey", ""))))
            StatusPublisher.publish(context, false);
    }

    static void schedule(Context context) {
        context.getSystemService(AlarmManager.class).setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES, AlarmManager.INTERVAL_FIFTEEN_MINUTES, trigger(context));
    }

    static void cancel(Context context) { context.getSystemService(AlarmManager.class).cancel(trigger(context)); }

    private static PendingIntent trigger(Context context) {
        return PendingIntent.getBroadcast(context, 3, new Intent(context, AlarmReceiver.class).setAction(ACTION),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void trackBattery(Context context, SharedPreferences p, long now) {
        int level = Battery.level(context);
        if (level < 0) return;
        if (!p.contains("batteryStartAt") || level > p.getInt("batteryStart", 0) || Battery.charging(context))
            p.edit().putInt("batteryStart", level).putLong("batteryStartAt", now).apply();
    }

    private static void alert(Context context, int id, String title, String body) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel("alerts", "Pausas e sono", NotificationManager.IMPORTANCE_DEFAULT);
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        manager.notify(id, new Notification.Builder(context, "alerts").setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title).setContentText(body).setContentIntent(open).setAutoCancel(true).build());
    }
}
