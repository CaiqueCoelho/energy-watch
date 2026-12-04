package com.caique.energy;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import com.google.android.gms.wearable.DataMap;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class SleepReceiverTest {
    private static final long HOUR = 3_600_000L;
    private Context context;
    private SharedPreferences prefs;
    private long now;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(context);
        prefs.edit().clear().commit();
        now = System.currentTimeMillis();
    }

    private static DataMap ready(long syncedAt, float hours, long wake) {
        DataMap map = new DataMap();
        map.putString("status", "ready");
        map.putLong("syncedAt", syncedAt);
        map.putFloat("hours", hours);
        map.putLong("wake", wake);
        return map;
    }

    private static DataMap status(String status, long syncedAt) {
        DataMap map = new DataMap();
        map.putString("status", status);
        map.putLong("syncedAt", syncedAt);
        return map;
    }

    @Test
    public void readySleepIsStoredAsAutomatic() {
        SleepReceiver.apply(context, ready(100, 7.5f, now - HOUR));

        assertEquals(7.5f, prefs.getFloat("sleep", 0), 0);
        assertEquals(now - HOUR, prefs.getLong("wake", 0));
        assertTrue(prefs.getBoolean("autoSleep", false));
        assertEquals(100, prefs.getLong("sleepSync", 0));
        assertEquals("ready", prefs.getString("sleepStatus", ""));
        assertEquals("phone", prefs.getString("sleepSource", ""));
    }

    @Test
    public void waitingKeepsSleepDetectedByTheWatch() {
        prefs.edit().putFloat("sleep", 7f).putLong("wake", now - HOUR).putBoolean("autoSleep", true)
            .putString("sleepSource", "watch").commit();

        SleepReceiver.apply(context, status("waiting", 100));

        assertEquals(7f, prefs.getFloat("sleep", 0), 0);
        assertEquals("watch", prefs.getString("sleepSource", ""));
    }

    @Test
    public void phoneSleepReplacesWatchSleepOfTheSameNight() {
        prefs.edit().putFloat("sleep", 7f).putLong("wake", now - HOUR).putBoolean("autoSleep", true)
            .putString("sleepSource", "watch").commit();

        SleepReceiver.apply(context, ready(100, 6.5f, now - HOUR - 15 * 60_000L));

        assertEquals(6.5f, prefs.getFloat("sleep", 0), 0);
        assertEquals("phone", prefs.getString("sleepSource", ""));
    }

    @Test
    public void syncNotNewerThanLastOneIsIgnored() {
        prefs.edit().putLong("sleepSync", 200).putFloat("sleep", 6f).commit();

        SleepReceiver.apply(context, ready(200, 9f, now - HOUR));
        SleepReceiver.apply(context, ready(150, 9f, now - HOUR));

        assertEquals(6f, prefs.getFloat("sleep", 0), 0);
        assertEquals(200, prefs.getLong("sleepSync", 0));
    }

    @Test
    public void manualEntryAfterWakeIsNotOverwritten() {
        prefs.edit().putFloat("sleep", 6f).putLong("wake", now - 2 * HOUR).putLong("manualAt", now - 30 * 60_000L).commit();

        SleepReceiver.apply(context, ready(100, 8f, now - HOUR));

        assertEquals(6f, prefs.getFloat("sleep", 0), 0);
        assertFalse(prefs.getBoolean("autoSleep", false));
        assertEquals(100, prefs.getLong("sleepSync", 0));
    }

    @Test
    public void waitingClearsAutomaticSleep() {
        SleepReceiver.apply(context, ready(100, 7.5f, now - HOUR));

        SleepReceiver.apply(context, status("waiting", 101));

        assertFalse(prefs.contains("sleep"));
        assertFalse(prefs.contains("wake"));
        assertFalse(prefs.getBoolean("autoSleep", true));
        assertEquals("waiting", prefs.getString("sleepStatus", ""));
    }

    @Test
    public void permissionRequiredKeepsManualSleep() {
        prefs.edit().putFloat("sleep", 6f).putLong("wake", now - HOUR).putBoolean("autoSleep", false).commit();

        SleepReceiver.apply(context, status("permission_required", 100));

        assertEquals(6f, prefs.getFloat("sleep", 0), 0);
    }

    @Test
    public void clearedDataIsNotRestoredFromTheSameSync() {
        DataMap item = ready(100, 7.5f, now - HOUR);
        SleepReceiver.apply(context, item);

        State.clearAll(context);
        SleepReceiver.apply(context, item);

        assertFalse(prefs.contains("sleep"));
    }

    @Test
    public void historyIsStoredWithMissingNightsAsMinusOne() {
        DataMap map = ready(100, 7.5f, now - HOUR);
        map.putFloatArray("history", new float[]{6f, -1f, 7.25f, 8f, 5.5f, 7f, 7.5f});

        SleepReceiver.apply(context, map);

        assertEquals("6,-1,7.25,8,5.5,7,7.5", prefs.getString("sleepHistory", ""));
    }

    @Test
    public void historyAlsoArrivesWithWaiting() {
        DataMap map = status("waiting", 100);
        map.putFloatArray("history", new float[]{6f, 7f, -1f});

        SleepReceiver.apply(context, map);

        assertEquals("6,7,-1", prefs.getString("sleepHistory", ""));
    }

    @Test
    public void revokedPermissionDropsTheHistory() {
        prefs.edit().putString("sleepHistory", "6,7,8").commit();

        SleepReceiver.apply(context, status("permission_required", 100));

        assertFalse(prefs.contains("sleepHistory"));
    }
}
