package com.caique.energy;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

final class Monitoring {
    private Monitoring() {}

    static void ensure(Context context) {
        if (State.prefs(context).getBoolean("paused", false) || !sensorsGranted(context)) return;
        Checks.schedule(context);
        enable(context);
    }

    static void resume(Context context) {
        State.prefs(context).edit().remove("paused").apply();
        ensure(context);
    }

    static String startFromPhone(Context context) {
        SharedPreferences p = State.prefs(context);
        p.edit().remove("paused").apply();
        boolean sensors = sensorsGranted(context);
        if (sensors && p.getBoolean("passiveSupported", true)) {
            enable(context);
            return "ok";
        }
        if (sensors && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            try {
                context.startForegroundService(new Intent(context, MonitorService.class));
                return "ok";
            } catch (RuntimeException blocked) {}
        }
        Commands.askForTap(context);
        return "needs_tap";
    }

    static void pause(Context context) {
        PassiveRegistrar.Provider.registrar.unregister(context);
        context.stopService(new Intent(context, MonitorService.class));
        State.prefs(context).edit().putBoolean("paused", true).putBoolean("running", false).putBoolean("sensorActive", false).apply();
        Checks.cancel(context);
        StatusPublisher.publish(context);
    }

    private static void enable(Context context) {
        PassiveRegistrar.Provider.registrar.register(context, registered -> {
            if (registered) passiveStarted(context);
            else fallback(context);
        });
    }

    private static void passiveStarted(Context context) {
        SharedPreferences p = State.prefs(context);
        boolean wasRunning = p.getBoolean("running", false);
        SharedPreferences.Editor edit = p.edit().putBoolean("running", true).putBoolean("sensorActive", true).putBoolean("passiveSupported", true);
        if (!wasRunning) edit.remove("batteryStartAt");
        edit.apply();
        Checks.schedule(context);
        if (!wasRunning) StatusPublisher.publish(context);
    }

    private static void fallback(Context context) {
        State.prefs(context).edit().putBoolean("passiveSupported", false).remove("batteryStartAt").apply();
        try {
            context.startForegroundService(new Intent(context, MonitorService.class));
        } catch (RuntimeException blockedInBackground) {
            Commands.askForTap(context);
        }
    }

    private static boolean sensorsGranted(Context context) {
        return context.checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED;
    }
}
