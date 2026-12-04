package com.caique.energy;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        long deadline = intent.getLongExtra(Alarm.EXTRA_DEADLINE, 0);
        if (Alarm.ACTION_WINDOW.equals(action)) {
            boolean sensors = context.checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED;
            if (sensors && deadline > System.currentTimeMillis() && State.prefs(context).getLong("alarmRang", 0) != deadline)
                context.startForegroundService(new Intent(context, SmartAlarmService.class).putExtra(Alarm.EXTRA_DEADLINE, deadline));
        } else if (Checks.ACTION.equals(action)) {
            SharedPreferences p = State.prefs(context);
            if (Rules.shouldRestartMonitoring(p.getBoolean("running", false), p.getBoolean("paused", false),
                context.checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED, p.getBoolean("passiveSupported", true)))
                Monitoring.ensure(context);
            if (p.getBoolean("running", false)) Checks.run(context);
        } else if (Alarm.ACTION_DEADLINE.equals(action)) {
            context.stopService(new Intent(context, SmartAlarmService.class));
            Alarm.ring(context, deadline);
        } else if (Nap.ACTION_START.equals(action)) {
            if (context.checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED) Nap.search(context, deadline);
        } else if (Nap.ACTION_DEADLINE.equals(action)) {
            context.stopService(new Intent(context, SmartAlarmService.class));
            Nap.finish(context, deadline);
        } else if (MonitorService.ACTION_PAUSE.equals(action)) {
            Monitoring.pause(context);
        } else {
            Alarm.schedule(context);
            Nap.rearm(context);
            Monitoring.ensure(context);
        }
    }
}
