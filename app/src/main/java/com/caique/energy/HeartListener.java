package com.caique.energy;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import androidx.health.services.client.PassiveListenerService;
import androidx.health.services.client.data.DataPointContainer;
import androidx.health.services.client.data.UserActivityInfo;
import androidx.health.services.client.data.UserActivityState;
import java.time.Instant;
import java.util.List;

public class HeartListener extends PassiveListenerService {
    @Override public void onNewDataPointsReceived(DataPointContainer data) {
        Instant boot = Instant.ofEpochMilli(System.currentTimeMillis() - SystemClock.elapsedRealtime());
        receive(this, Readings.fromHealthServices(data, boot));
    }

    @Override public void onUserActivityInfoReceived(UserActivityInfo info) {
        activity(this, UserActivityState.USER_ACTIVITY_ASLEEP.equals(info.getUserActivityState()), info.getStateChangeTime().toEpochMilli());
    }

    @Override public void onPermissionLost() {
        State.prefs(this).edit().putBoolean("sensorActive", false).putBoolean("running", false).apply();
        StatusPublisher.publish(this);
    }

    static void receive(Context context, List<Readings.Sample> batch) {
        if (!batch.isEmpty()) {
            Readings.add(context, batch);
            SharedPreferences p = State.prefs(context);
            p.edit().putInt("batches", p.getInt("batches", 0) + 1).apply();
        }
        Checks.run(context);
    }

    static synchronized void activity(Context context, boolean asleep, long at) {
        SharedPreferences p = State.prefs(context);
        Rules.WatchNight night = new Rules.WatchNight(p.getLong("watchNightStart", 0), p.getLong("watchAsleepMs", 0),
            p.getLong("watchAsleepAt", 0), p.getLong("watchWokeAt", 0));
        Rules.WatchNight next = Rules.watchSleepEvent(night, asleep, at);
        if (next == night) return;
        SharedPreferences.Editor edit = p.edit().putLong("watchNightStart", next.start).putLong("watchAsleepMs", next.asleepMs)
            .putLong("watchAsleepAt", next.asleepAt).putLong("watchWokeAt", next.wokeAt);
        boolean apply = !asleep && Rules.decideWatchSleep(next.asleepMs, next.wokeAt, System.currentTimeMillis(),
            p.getLong("manualAt", 0), p.contains("sleep"), State.sleepSource(context), p.getLong("wake", 0));
        if (apply) edit.putFloat("sleep", next.asleepMs / 3_600_000f).putLong("wake", next.wokeAt)
            .putBoolean("autoSleep", true).putString("sleepSource", "watch");
        edit.apply();
        if (apply) StatusPublisher.publish(context);
    }
}
