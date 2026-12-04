package com.caique.energy;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.*;

public class MonitorService extends Service {
    static final String ACTION_PAUSE = "com.caique.energy.PAUSE";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private HeartFeed feed;
    private final Runnable tick = new Runnable() {
        public void run() {
            feed.flush();
            SharedPreferences p = State.prefs(MonitorService.this);
            if (p.getBoolean("sensorActive", false)) p.edit().putInt("sensorMinutes", p.getInt("sensorMinutes", 0) + 1).apply();
            Checks.run(MonitorService.this);
            handler.postDelayed(this, 60000);
        }
    };
    private Notification notification(String channel, String title, String message) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent pause = PendingIntent.getBroadcast(this, 9, new Intent(this, AlarmReceiver.class).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, channel).setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title).setContentText(message).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "Pausar", pause).build()).build();
    }
    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class)
            .createNotificationChannel(new NotificationChannel("monitor", "Monitoramento", NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (checkSelfPermission(Manifest.permission.BODY_SENSORS) != PackageManager.PERMISSION_GRANTED
            || State.prefs(this).getBoolean("paused", false)) { stopSelf(); return START_NOT_STICKY; }
        startForeground(1, notification("monitor", "Energy Watch ativo", "Monitoramento automático ligado"));
        if (feed == null) {
            feed = HeartFeed.Provider.factory.create(this);
            feed.start();
            handler.post(tick);
        }
        State.prefs(this).edit().putBoolean("running", true).apply();
        StatusPublisher.publish(this);
        return START_STICKY;
    }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (feed != null) feed.stop();
        State.prefs(this).edit().putBoolean("running", false).putBoolean("sensorActive", false).apply();
        StatusPublisher.publish(this);
        super.onDestroy();
    }
}
