package com.caique.energy;

import com.google.android.gms.wearable.*;

public class SleepReceiver extends WearableListenerService {
    @Override public void onDataChanged(DataEventBuffer events) {
        for (DataEvent event : events) {
            if (event.getType() != DataEvent.TYPE_CHANGED) continue;
            String path = event.getDataItem().getUri().getPath();
            DataMap data = DataMapItem.fromDataItem(event.getDataItem()).getDataMap();
            if ("/energy/sleep".equals(path)) { apply(this, data); StatusPublisher.publish(this); }
            else if (Commands.PATH.equals(path)) Commands.apply(this, data);
        }
    }
    static synchronized void apply(android.content.Context context, DataMap data) {
        android.content.SharedPreferences p = State.prefs(context);
        long synced = data.getLong("syncedAt");
        if (synced <= p.getLong("sleepSync", 0)) return;
        android.content.SharedPreferences.Editor edit = p.edit().putLong("sleepSync", synced)
            .putString("sleepStatus", data.getString("status", "waiting"));
        String status = data.getString("status", "waiting");
        float[] history = data.getFloatArray("history");
        if (history != null) edit.putString("sleepHistory", historyCsv(history));
        else if ("permission_required".equals(status)) edit.remove("sleepHistory");
        long wake = data.getLong("wake");
        float hours = data.getFloat("hours");
        switch (Rules.decideSleep(data.getString("status"), hours, wake, System.currentTimeMillis(), p.getLong("manualAt", 0),
            p.getBoolean("autoSleep", false), State.sleepSource(context), p.getLong("wake", 0))) {
            case APPLY: edit.putFloat("sleep", hours).putLong("wake", wake).putBoolean("autoSleep", true).putString("sleepSource", "phone"); break;
            case CLEAR: edit.remove("sleep").remove("wake").remove("sleepSource").putBoolean("autoSleep", false); break;
            case KEEP: break;
        }
        edit.apply();
    }
    static String historyCsv(float[] nights) {
        StringBuilder csv = new StringBuilder();
        for (float night : nights) {
            if (csv.length() > 0) csv.append(',');
            csv.append(Float.isFinite(night) && night >= 0 ? Rules.number(night) : "-1");
        }
        return csv.toString();
    }
}
