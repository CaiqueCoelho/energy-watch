package com.caique.energy;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.health.services.client.data.DataPointContainer;
import androidx.health.services.client.data.DataType;
import androidx.health.services.client.data.SampleDataPoint;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class Readings {
    static final int MIN_NIGHT_READINGS = 3;

    static final class Sample {
        final float bpm;
        final long at;
        Sample(float bpm, long at) { this.bpm = bpm; this.at = at; }
    }

    private Readings() {}

    static List<Sample> fromHealthServices(DataPointContainer data, Instant boot) {
        ArrayList<Sample> samples = new ArrayList<>();
        for (SampleDataPoint<Double> point : data.getData(DataType.HEART_RATE_BPM))
            samples.add(new Sample(point.getValue().floatValue(), point.getTimeInstant(boot).toEpochMilli()));
        return samples;
    }

    static synchronized void add(Context context, List<Sample> batch) {
        if (batch.isEmpty()) return;
        State.newDay(context);
        SharedPreferences p = State.prefs(context);
        ArrayList<Sample> sorted = new ArrayList<>(batch);
        sorted.sort(Comparator.comparingLong(s -> s.at));
        long last = p.getLong("sample", 0);
        float load = p.getFloat("load", 0);
        float resting = State.resting(context);
        int wake = p.getInt("wakeMinute", 420);
        int bed = State.bedMinute(context);
        float nightLow = p.getFloat("nightLow", Float.NaN);
        int nightCount = p.getInt("nightCount", 0);
        String lows = p.getString("restLows", "");
        Float bpm = null;
        ZoneId zone = ZoneId.systemDefault();
        for (Sample sample : sorted) {
            if (!Rules.plausibleBpm(sample.bpm) || sample.at <= last) continue;
            double minutes = last == 0 ? 0 : (sample.at - last) / 60000.0;
            load += (float) EnergyModel.load(sample.bpm, resting, minutes);
            last = sample.at;
            bpm = sample.bpm;
            ZonedDateTime time = Instant.ofEpochMilli(sample.at).atZone(zone);
            if (Rules.inQuietHours(time.getHour() * 60 + time.getMinute(), wake, bed)) {
                nightLow = nightCount == 0 ? sample.bpm : Math.min(nightLow, sample.bpm);
                nightCount++;
            } else if (nightCount > 0) {
                if (nightCount >= MIN_NIGHT_READINGS) lows = Rules.appendNightLow(lows, nightLow);
                nightCount = 0;
            }
        }
        if (bpm == null) return;
        SharedPreferences.Editor edit = p.edit().putFloat("bpm", bpm).putLong("sample", last)
            .putFloat("load", Math.min(25, load)).putString("restLows", lows).putInt("nightCount", nightCount);
        if (nightCount > 0) edit.putFloat("nightLow", nightLow); else edit.remove("nightLow");
        edit.apply();
    }
}
