package com.caique.energy;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class StateTest {
    private static final long HOUR = 3_600_000L;
    private Context context;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        prefs = State.prefs(context);
        prefs.edit().clear().commit();
    }

    @Test
    public void newDayResetsDailyValuesButKeepsSleepAndSettings() {
        prefs.edit().putString("day", "2000-01-01").putFloat("load", 12f).putInt("checkin", -12)
            .putLong("checkTime", 5L).putLong("lowSince", 5L).putString("scoreLog", "480:70").putFloat("sleep", 7f).putInt("wakeMinute", 400).commit();

        State.newDay(context);

        assertEquals(LocalDate.now().toString(), prefs.getString("day", ""));
        assertFalse(prefs.contains("load"));
        assertFalse(prefs.contains("checkin"));
        assertFalse(prefs.contains("checkTime"));
        assertFalse(prefs.contains("lowSince"));
        assertFalse(prefs.contains("scoreLog"));
        assertEquals(7f, prefs.getFloat("sleep", 0), 0);
        assertEquals(400, prefs.getInt("wakeMinute", 0));
    }

    @Test
    public void sameDayKeepsDailyValues() {
        prefs.edit().putString("day", LocalDate.now().toString()).putFloat("load", 12f).commit();

        State.newDay(context);

        assertEquals(12f, prefs.getFloat("load", 0), 0);
    }

    @Test
    public void clearAllRemovesEverythingExceptLastSyncAndLastCommand() {
        prefs.edit().putLong("sleepSync", 42L).putLong("commandAt", 43L).putString("scoreLog", "480:70").putFloat("sleep", 7f).putLong("wake", 1L)
            .putBoolean("autoSleep", true).putFloat("resting", 60f).commit();

        State.clearAll(context);

        assertEquals(42L, prefs.getLong("sleepSync", 0));
        assertEquals(43L, prefs.getLong("commandAt", 0));
        assertEquals(2, prefs.getAll().size());
    }

    @Test
    public void scoreIsUnknownWithoutSleep() {
        assertEquals(-1, State.score(context));
    }

    @Test
    public void scoreIsUnknownOnceSleepIsADayOld() {
        prefs.edit().putFloat("sleep", 8f).putLong("wake", System.currentTimeMillis() - 24 * HOUR).commit();
        assertEquals(-1, State.score(context));
    }

    @Test
    public void scoreCombinesSleepAwakeTimeLoadAndRecentCheckin() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 5 * HOUR).putFloat("load", 10f)
            .putInt("checkin", -12).putLong("checkTime", now - HOUR).commit();

        assertEquals(56, State.score(context));
    }

    @Test
    public void scoreIgnoresCheckinOlderThanTwoHours() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - 5 * HOUR)
            .putInt("checkin", -12).putLong("checkTime", now - 3 * HOUR).commit();

        assertEquals(78, State.score(context));
    }

    @Test
    public void scoreSubtractsDebtFromEarlierNightsOfARecentHistory() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - HOUR).putLong("sleepSync", now)
            .putString("sleepHistory", "6,6,6,8").commit();

        assertEquals(83, State.score(context));
    }

    @Test
    public void historyOlderThanTwoDaysIsIgnored() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - HOUR).putLong("sleepSync", now - 49 * HOUR)
            .putString("sleepHistory", "6,6,6,8").commit();

        assertEquals(92, State.score(context));
    }

    @Test
    public void checkinStoresFeelingAndErrorAgainstTheScoreWithoutCheckin() {
        long now = System.currentTimeMillis();
        prefs.edit().putString("day", LocalDate.now().toString()).putFloat("sleep", 8f).putLong("wake", now - HOUR)
            .putInt("checkin", 8).putLong("checkTime", now).commit();

        State.checkin(context, -12);

        assertEquals(-12, prefs.getInt("checkin", 0));
        assertTrue(System.currentTimeMillis() - prefs.getLong("checkTime", 0) < 5_000);
        assertEquals("-57", prefs.getString("checkinLog", ""));
    }

    @Test
    public void checkinWithoutSleepStoresNoError() {
        State.checkin(context, 8);

        assertEquals(8, prefs.getInt("checkin", 0));
        assertFalse(prefs.contains("checkinLog"));
    }

    @Test
    public void scoreAppliesCheckinOffsetOnceThreeCheckinsExist() {
        long now = System.currentTimeMillis();
        prefs.edit().putFloat("sleep", 8f).putLong("wake", now - HOUR).putString("checkinLog", "-20,-20,-20").commit();

        assertEquals(82, State.score(context));
    }

    @Test
    public void restingPrefersManualThenLearnedThenDefault() {
        assertEquals(65f, State.resting(context), 0);
        assertEquals("default", State.restingSource(context));

        prefs.edit().putString("restLows", "52,58,55").commit();
        assertEquals(55f, State.resting(context), 0);
        assertEquals("learned", State.restingSource(context));

        prefs.edit().putFloat("resting", 61f).commit();
        assertEquals(61f, State.resting(context), 0);
        assertEquals("manual", State.restingSource(context));
    }

    @Test
    public void bedMinuteMovesEarlierWithRecentDebt() {
        prefs.edit().putInt("wakeMinute", 420).putInt("targetMinutes", 480).commit();
        assertEquals(23 * 60 + 15, State.bedMinute(context));

        prefs.edit().putLong("sleepSync", System.currentTimeMillis()).putString("sleepHistory", "4,4,8").commit();
        assertEquals(21 * 60 + 45, State.bedMinute(context));
    }

    @Test
    public void forecastGivesFirstTimeTheScoreReachesThirtyBeforeBed() {
        long now = System.currentTimeMillis();
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        prefs.edit().putFloat("sleep", 6f).putLong("wake", now - 2 * HOUR)
            .putInt("wakeMinute", Math.floorMod(minute - 120, 1440)).putInt("targetMinutes", 360).commit();

        assertEquals(Math.floorMod(minute + 915, 1440), State.forecastMinute(context));
    }

    @Test
    public void noForecastWhenBedtimeComesFirst() {
        long now = System.currentTimeMillis();
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        prefs.edit().putFloat("sleep", 6f).putLong("wake", now - 2 * HOUR)
            .putInt("wakeMinute", Math.floorMod(minute - 120, 1440)).putInt("targetMinutes", 600).commit();

        assertEquals(-1, State.forecastMinute(context));
    }

    @Test
    public void noForecastWithoutSleep() {
        assertEquals(-1, State.forecastMinute(context));
    }

    @Test
    public void clearAllKeepsTheUsersPause() {
        prefs.edit().putBoolean("paused", true).putFloat("sleep", 7f).commit();

        State.clearAll(context);

        assertTrue(prefs.getBoolean("paused", false));
        assertFalse(prefs.contains("sleep"));
    }

    @Test
    public void napBoostRaisesTheScore() {
        prefs.edit().putFloat("sleep", 8f).putLong("wake", System.currentTimeMillis() - 2 * HOUR).commit();
        int before = State.score(context);

        prefs.edit().putInt("napBoost", 4).commit();

        assertEquals(before + 4, State.score(context));
    }

    @Test
    public void napBoostAndTodaysNapEndAtMidnight() {
        prefs.edit().putString("day", "2000-01-01").putInt("napBoost", 4).putInt("napSlept", 20).commit();

        State.newDay(context);

        assertFalse(prefs.contains("napBoost"));
        assertFalse(prefs.contains("napSlept"));
    }
}
