package com.caique.energy;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import com.google.android.gms.wearable.DataMap;

final class Commands {
    static final String PATH = "/energy/command";
    static final int START_NOTIFICATION = 4;

    private Commands() {}

    static synchronized String apply(Context context, DataMap data) {
        SharedPreferences p = State.prefs(context);
        long sentAt = data.getLong("sentAt");
        if (sentAt <= p.getLong("commandAt", 0)) return null;
        String result = run(context, p, data);
        p.edit().putLong("commandAt", sentAt).putString("commandResult", result).apply();
        StatusPublisher.publish(context);
        return result;
    }

    private static Integer intOrNull(DataMap data, String key) { return data.containsKey(key) ? data.getInt(key) : null; }

    private static String run(Context context, SharedPreferences p, DataMap data) {
        String action = data.getString("action");
        Integer checkin = intOrNull(data, "checkin");
        Integer wakeMinute = intOrNull(data, "wakeMinute");
        Integer targetMinutes = intOrNull(data, "targetMinutes");
        Float resting = data.containsKey("resting") ? data.getFloat("resting") : null;
        Boolean alarmOn = data.containsKey("alarmOn") ? data.getBoolean("alarmOn") : null;
        Integer alarmWindow = intOrNull(data, "alarmWindow");
        Long napWake = data.containsKey("napWake") ? data.getLong("napWake") : null;
        Boolean napEarly = data.containsKey("napEarly") ? data.getBoolean("napEarly") : null;
        Boolean napReminder = data.containsKey("napReminder") ? data.getBoolean("napReminder") : null;
        if (!Rules.validCommand(action, checkin, wakeMinute, targetMinutes, resting, alarmOn, alarmWindow,
            napWake, System.currentTimeMillis(), napEarly, napReminder)) return "invalid";
        switch (action) {
            case "nap":
                return Nap.start(context, napWake) ? "ok" : "invalid";
            case "napStop":
                Nap.cancel(context);
                return "ok";
            case "stop":
                Monitoring.pause(context);
                return "ok";
            case "checkin":
                State.checkin(context, checkin);
                return "ok";
            case "settings":
                SharedPreferences.Editor edit = p.edit();
                if (wakeMinute != null) edit.putInt("wakeMinute", wakeMinute);
                if (targetMinutes != null) edit.putInt("targetMinutes", targetMinutes);
                if (resting != null) edit.putFloat("resting", resting);
                if (alarmOn != null) edit.putBoolean("alarmOn", alarmOn);
                if (alarmWindow != null) edit.putInt("alarmWindow", alarmWindow);
                if (napEarly != null) edit.putBoolean("napEarly", napEarly);
                if (napReminder != null) edit.putBoolean("napReminder", napReminder);
                edit.apply();
                if (wakeMinute != null || alarmOn != null || alarmWindow != null) Alarm.schedule(context);
                return "ok";
            default:
                return Monitoring.startFromPhone(context);
        }
    }

    static void askForTap(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("actions", "Ações do celular", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(context, MainActivity.class).putExtra(MainActivity.EXTRA_START, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, START_NOTIFICATION, open,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, "actions").setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Iniciar monitoramento").setContentText("Toque para iniciar o pedido feito no celular")
            .setContentIntent(tap).setAutoCancel(true).build();
        if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
            manager.notify(START_NOTIFICATION, notification);
    }
}
