package com.caique.energy;

import static org.junit.Assert.*;

import com.caique.energy.Rules.SleepAction;
import org.junit.Test;

public class RulesTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long MIN = 60_000L;
    private static final long HOUR = 60 * MIN;

    @Test
    public void bedtimeFitsWholeNinetyMinuteCyclesPlusFifteenMinutesToFallAsleep() {
        assertEquals(23 * 60 + 15, Rules.bedMinute(7 * 60, 8 * 60, 0));
        assertEquals(23 * 60 + 15, Rules.bedMinute(7 * 60, 7 * 60 + 30, 0));
        assertEquals(21 * 60 + 45, Rules.bedMinute(7 * 60, 9 * 60, 0));
    }

    @Test
    public void bedtimeNeverPlansFewerThanFourCycles() {
        assertEquals(23 * 60 + 45, Rules.bedMinute(6 * 60, 6 * 60, 0));
    }

    @Test
    public void bedtimeWrapsAcrossMidnight() {
        assertEquals(1 * 60 + 15, Rules.bedMinute(9 * 60, 8 * 60, 0));
    }

    @Test
    public void sleepDebtMovesBedtimeEarlierByAtMostOneHourOfNeed() {
        assertEquals(21 * 60 + 45, Rules.bedMinute(7 * 60, 8 * 60, 4));
        assertEquals(21 * 60 + 45, Rules.bedMinute(7 * 60, 8 * 60, 30));
    }

    @Test
    public void sleepDebtSumsShortfallOfEarlierNightsAndSkipsLastNight() {
        assertEquals(6, Rules.sleepDebt("6,8.5,-1,7,5,8,2", 480), 1e-6);
    }

    @Test
    public void sleepDebtIsZeroWithoutHistoryOrWhenMalformed() {
        assertEquals(0, Rules.sleepDebt("", 480), 1e-6);
        assertEquals(0, Rules.sleepDebt(null, 480), 1e-6);
        assertEquals(0, Rules.sleepDebt("6,abc,5", 480), 1e-6);
    }

    @Test
    public void learnedRestingIsMedianOfNightlyLowsOnceThreeNightsExist() {
        assertNull(Rules.learnedResting("52,55"));
        assertEquals(55f, Rules.learnedResting("52,58,55"), 1e-6);
        assertEquals(53.5f, Rules.learnedResting("52,58,55,50"), 1e-6);
    }

    @Test
    public void learnedRestingStaysInsideTheSettingRange() {
        assertEquals(40f, Rules.learnedResting("35,36,37"), 1e-6);
        assertNull(Rules.learnedResting("52,x,55,56"));
    }

    @Test
    public void nightlyLowsKeepTheLastSeven() {
        assertEquals("50", Rules.appendNightLow("", 50f));
        assertEquals("2,3,4,5,6,7,8", Rules.appendNightLow("1,2,3,4,5,6,7", 8f));
        assertEquals("51.5", Rules.appendNightLow(null, 51.5f));
    }

    @Test
    public void checkinTargetsMatchTheFeeling() {
        assertEquals(80, Rules.checkinTarget(8));
        assertEquals(60, Rules.checkinTarget(0));
        assertEquals(35, Rules.checkinTarget(-12));
    }

    @Test
    public void checkinOffsetIsHalfTheMeanErrorAfterThreeCheckins() {
        assertEquals(0, Rules.checkinOffset("10,10"));
        assertEquals(5, Rules.checkinOffset("10,10,10"));
        assertEquals(-4, Rules.checkinOffset("-10,-5,-9"));
    }

    @Test
    public void checkinOffsetIsCappedAtTenPoints() {
        assertEquals(10, Rules.checkinOffset("40,40,40"));
        assertEquals(-10, Rules.checkinOffset("-40,-40,-40"));
        assertEquals(0, Rules.checkinOffset("1,x,3,4"));
    }

    @Test
    public void checkinLogKeepsTheLastTen() {
        assertEquals("5", Rules.appendCheckinError(null, 5));
        assertEquals("2,3,4,5,6,7,8,9,10,11", Rules.appendCheckinError("1,2,3,4,5,6,7,8,9,10", 11));
    }

    @Test
    public void nextWakeIsTodayBeforeWakeTimeAndTomorrowAfter() {
        java.time.ZoneId zone = java.time.ZoneId.of("America/Sao_Paulo");
        long sixAm = java.time.ZonedDateTime.of(2026, 11, 24, 6, 0, 0, 0, zone).toInstant().toEpochMilli();
        long sevenToday = java.time.ZonedDateTime.of(2026, 11, 24, 7, 0, 0, 0, zone).toInstant().toEpochMilli();
        long sevenTomorrow = java.time.ZonedDateTime.of(2026, 11, 25, 7, 0, 0, 0, zone).toInstant().toEpochMilli();

        assertEquals(sevenToday, Rules.nextWake(sixAm, zone, 7 * 60));
        assertEquals(sevenTomorrow, Rules.nextWake(sevenToday, zone, 7 * 60));
    }

    @Test
    public void lightSleepNeedsThreeMinutesOfBaselineFirst() {
        assertFalse(Rules.lightSleep(new float[]{0.01f, 0.01f, 0.9f}, new float[]{55, 55, 70}));
    }

    @Test
    public void lightSleepOnMovementTwiceTheBaselineAndAboveTheFloor() {
        assertTrue(Rules.lightSleep(new float[]{0.02f, 0.03f, 0.02f, 0.15f}, new float[]{55, 55, 55, 55}));
        assertFalse(Rules.lightSleep(new float[]{0.02f, 0.03f, 0.02f, 0.14f}, new float[]{55, 55, 55, 55}));
        assertFalse(Rules.lightSleep(new float[]{0.2f, 0.2f, 0.2f, 0.3f}, new float[]{55, 55, 55, 55}));
    }

    @Test
    public void lightSleepOnHeartRateFiveAboveTheBaseline() {
        assertTrue(Rules.lightSleep(new float[]{0.01f, 0.01f, 0.01f, 0.01f}, new float[]{54, 56, 55, 60}));
        assertFalse(Rules.lightSleep(new float[]{0.01f, 0.01f, 0.01f, 0.01f}, new float[]{54, 56, 55, 59}));
    }

    @Test
    public void lightSleepIsFalseWithoutAnySignal() {
        float nan = Float.NaN;
        assertFalse(Rules.lightSleep(new float[]{nan, nan, nan, nan}, new float[]{nan, nan, nan, nan}));
        assertFalse(Rules.lightSleep(new float[]{0, 0, 0, 0}, new float[]{nan, nan, nan, nan}));
    }

    @Test
    public void quietHoursCoverBedUntilWakeAcrossMidnight() {
        int wake = 7 * 60, bed = 23 * 60;
        assertTrue(Rules.inQuietHours(23 * 60, wake, bed));
        assertTrue(Rules.inQuietHours(3 * 60, wake, bed));
        assertTrue(Rules.inQuietHours(7 * 60 - 1, wake, bed));
        assertFalse(Rules.inQuietHours(7 * 60, wake, bed));
        assertFalse(Rules.inQuietHours(12 * 60, wake, bed));
        assertFalse(Rules.inQuietHours(23 * 60 - 1, wake, bed));
    }

    @Test
    public void quietHoursWhenBedtimeIsAfterMidnight() {
        int wake = 9 * 60, bed = 1 * 60;
        assertFalse(Rules.inQuietHours(23 * 60, wake, bed));
        assertTrue(Rules.inQuietHours(2 * 60, wake, bed));
        assertFalse(Rules.inQuietHours(9 * 60, wake, bed));
    }

    @Test
    public void minutesUntilBedWrapsAroundMidnight() {
        assertEquals(30, Rules.minutesUntilBed(22 * 60 + 30, 23 * 60));
        assertEquals(60, Rules.minutesUntilBed(23 * 60 + 30, 30));
        assertEquals(0, Rules.minutesUntilBed(23 * 60, 23 * 60));
    }

    @Test
    public void lowNeedsScoreAtOrBelow30AndFreshHeartRate() {
        assertTrue(Rules.isLow(30, NOW, NOW - MIN));
        assertFalse(Rules.isLow(31, NOW, NOW - MIN));
        assertFalse(Rules.isLow(-1, NOW, NOW - MIN));
        assertFalse(Rules.isLow(10, NOW, NOW - 16 * MIN));
        assertTrue(Rules.isLow(10, NOW, NOW - 15 * MIN));
        assertFalse(Rules.isLow(10, NOW, 0));
    }

    @Test
    public void lowAlertNeedsTenSustainedMinutes() {
        assertFalse(Rules.shouldSendLowAlert(NOW, NOW - 10 * MIN + 1, 0, false));
        assertTrue(Rules.shouldSendLowAlert(NOW, NOW - 10 * MIN, 0, false));
    }

    @Test
    public void lowAlertHasTwoHourCooldown() {
        long lowSince = NOW - HOUR;
        assertFalse(Rules.shouldSendLowAlert(NOW, lowSince, NOW - 2 * HOUR + 1, false));
        assertTrue(Rules.shouldSendLowAlert(NOW, lowSince, NOW - 2 * HOUR, false));
    }

    @Test
    public void lowAlertIsSilencedInQuietHours() {
        assertFalse(Rules.shouldSendLowAlert(NOW, NOW - HOUR, 0, true));
    }

    @Test
    public void bedAlertFiresOnlyWithinThirtyMinutesBeforeBed() {
        assertFalse(Rules.shouldSendBedAlert(0, NOW, 0));
        assertTrue(Rules.shouldSendBedAlert(1, NOW, 0));
        assertTrue(Rules.shouldSendBedAlert(30, NOW, 0));
        assertFalse(Rules.shouldSendBedAlert(31, NOW, 0));
    }

    @Test
    public void bedAlertHasTwelveHourCooldown() {
        assertFalse(Rules.shouldSendBedAlert(10, NOW, NOW - 12 * HOUR + 1));
        assertTrue(Rules.shouldSendBedAlert(10, NOW, NOW - 12 * HOUR));
    }

    @Test
    public void checkinCountsForTwoHoursOnly() {
        assertEquals(-12, Rules.activeCheckin(NOW, NOW - 2 * HOUR + 1, -12));
        assertEquals(0, Rules.activeCheckin(NOW, NOW - 2 * HOUR, -12));
        assertEquals(0, Rules.activeCheckin(NOW, 0, 8));
    }

    @Test
    public void sleepExpiresTwentyFourHoursAfterWake() {
        assertFalse(Rules.sleepExpired(NOW, NOW - 24 * HOUR + 1));
        assertTrue(Rules.sleepExpired(NOW, NOW - 24 * HOUR));
    }

    @Test
    public void readySleepAppliesWhenNewerThanManualEntry() {
        assertEquals(SleepAction.APPLY, Rules.decideSleep("ready", 7.5f, NOW - HOUR, NOW, 0, false));
    }

    @Test
    public void manualEntryAfterWakeKeepsPriority() {
        assertEquals(SleepAction.KEEP, Rules.decideSleep("ready", 7.5f, NOW - 2 * HOUR, NOW, NOW - HOUR, false));
    }

    @Test
    public void newerSessionReplacesOlderManualEntry() {
        assertEquals(SleepAction.APPLY, Rules.decideSleep("ready", 7.5f, NOW - HOUR, NOW, NOW - 2 * HOUR, false));
    }

    @Test
    public void notReadyClearsOnlyAutomaticSleep() {
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("waiting", 0, 0, NOW, 0, true));
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("permission_required", 0, 0, NOW, 0, true));
        assertEquals(SleepAction.KEEP, Rules.decideSleep("waiting", 0, 0, NOW, 0, false));
    }

    @Test
    public void invalidReadyPayloadsAreRejected() {
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("ready", 0f, NOW - HOUR, NOW, 0, true));
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("ready", 24.5f, NOW - HOUR, NOW, 0, true));
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("ready", Float.NaN, NOW - HOUR, NOW, 0, true));
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("ready", 7f, NOW + MIN, NOW, 0, true));
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("ready", 7f, NOW - 24 * HOUR, NOW, 0, true));
        assertEquals(SleepAction.CLEAR, Rules.decideSleep(null, 7f, NOW - HOUR, NOW, 0, true));
    }

    @Test
    public void scoreLogStartsWithFirstValidScore() {
        assertEquals("480:72", Rules.appendScoreLog("", 480, 72));
        assertEquals("480:72", Rules.appendScoreLog(null, 480, 72));
    }

    @Test
    public void scoreLogSkipsUnknownScore() {
        assertEquals("480:72", Rules.appendScoreLog("480:72", 600, -1));
    }

    @Test
    public void scoreLogKeepsOneEntryPerFifteenMinutes() {
        assertEquals("480:72", Rules.appendScoreLog("480:72", 494, 70));
        assertEquals("480:72,495:70", Rules.appendScoreLog("480:72", 495, 70));
    }

    @Test
    public void scoreLogIgnoresClockGoingBackwards() {
        assertEquals("480:72", Rules.appendScoreLog("480:72", 400, 70));
    }

    @Test
    public void scoreLogRestartsWhenStoredValueIsMalformed() {
        assertEquals("480:72", Rules.appendScoreLog("garbage", 480, 72));
    }

    @Test
    public void scoreLogKeepsTheLatest96Entries() {
        String log = "";
        for (int i = 0; i < 100; i++) log = Rules.appendScoreLog(log, i * 15, 50);
        String[] entries = log.split(",");
        assertEquals(96, entries.length);
        assertEquals("60:50", entries[0]);
        assertEquals((99 * 15) + ":50", entries[95]);
    }

    @Test
    public void startAndStopCommandsAreAlwaysValid() {
        assertTrue(Rules.validCommand("start", null, null, null, null));
        assertTrue(Rules.validCommand("stop", null, null, null, null));
    }

    @Test
    public void checkinCommandAcceptsOnlyTheWatchOptions() {
        assertTrue(Rules.validCommand("checkin", 8, null, null, null));
        assertTrue(Rules.validCommand("checkin", 0, null, null, null));
        assertTrue(Rules.validCommand("checkin", -12, null, null, null));
        assertFalse(Rules.validCommand("checkin", 5, null, null, null));
        assertFalse(Rules.validCommand("checkin", null, null, null, null));
    }

    @Test
    public void settingsCommandUsesTheWatchDialogRanges() {
        assertTrue(Rules.validCommand("settings", null, 0, null, null));
        assertTrue(Rules.validCommand("settings", null, 1439, 360, 40f));
        assertTrue(Rules.validCommand("settings", null, null, 600, 100f));
        assertFalse(Rules.validCommand("settings", null, 1440, null, null));
        assertFalse(Rules.validCommand("settings", null, -1, null, null));
        assertFalse(Rules.validCommand("settings", null, null, 359, null));
        assertFalse(Rules.validCommand("settings", null, null, 601, null));
        assertFalse(Rules.validCommand("settings", null, null, null, 39f));
        assertFalse(Rules.validCommand("settings", null, null, null, Float.NaN));
        assertFalse(Rules.validCommand("settings", null, null, null, null));
    }

    @Test
    public void settingsCommandAcceptsAlarmSwitchAndWindowsOf15_30_45() {
        assertTrue(Rules.validCommand("settings", null, null, null, null, true, null));
        assertTrue(Rules.validCommand("settings", null, null, null, null, false, 15));
        assertTrue(Rules.validCommand("settings", null, null, null, null, null, 30));
        assertTrue(Rules.validCommand("settings", null, null, null, null, null, 45));
        assertFalse(Rules.validCommand("settings", null, null, null, null, null, 20));
        assertFalse(Rules.validCommand("settings", null, null, null, null, null, null));
    }

    @Test
    public void unknownCommandIsInvalid() {
        assertFalse(Rules.validCommand("reboot", null, null, null, null));
        assertFalse(Rules.validCommand(null, null, null, null, null));
    }

    @Test
    public void permissionTextWhenEverythingIsAllowed() {
        assertEquals("✓ Sensores e notificações permitidos", Rules.permissionText(true, true, true));
        assertEquals("✓ Sensores permitidos", Rules.permissionText(true, false, false));
    }

    @Test
    public void permissionTextListsWhatIsMissingAndWhatStopsWorking() {
        assertEquals("⚠ Falta permitir sensores cardíacos: sem leitura cardíaca", Rules.permissionText(false, true, true));
        assertEquals("⚠ Falta permitir notificações: sem alertas", Rules.permissionText(true, false, true));
        assertEquals("⚠ Falta permitir sensores cardíacos e notificações: sem leitura cardíaca e sem alertas", Rules.permissionText(false, false, true));
        assertEquals("⚠ Falta permitir sensores cardíacos: sem leitura cardíaca", Rules.permissionText(false, false, false));
    }

    @Test
    public void permissionsAreMissingOnlyWhenARequiredOneIsDenied() {
        assertFalse(Rules.permissionsMissing(true, true, true));
        assertFalse(Rules.permissionsMissing(true, false, false));
        assertTrue(Rules.permissionsMissing(false, true, true));
        assertTrue(Rules.permissionsMissing(true, false, true));
    }

    private static final long NO_PAUSE = Long.MAX_VALUE;

    @Test
    public void pausesStartFifteenMinutesBeforeTheEstimateReachesFiftyThenEveryNinetyMinutes() {
        assertArrayEquals(new int[]{135, 225, 315, 405}, Rules.pausePlan(8, 3, 25, 0, 0, 600, 1395, NO_PAUSE));
    }

    @Test
    public void pauseIsDueNowWhenTheEstimateIsAlreadyAtFifty() {
        assertArrayEquals(new int[]{0, 90, 180, 270}, Rules.pausePlan(8, 6.75, 25, 0, 0, 600, 1395, NO_PAUSE));
    }

    @Test
    public void recentPauseOrLowAlertDelaysTheNextPause() {
        assertArrayEquals(new int[]{60, 150, 240, 330}, Rules.pausePlan(8, 6.75, 25, 0, 0, 600, 1395, 30));
    }

    @Test
    public void noPauseInTheLastThirtyMinutesBeforeBedtime() {
        assertArrayEquals(new int[]{135}, Rules.pausePlan(8, 3, 25, 0, 0, 600, 800, NO_PAUSE));
        assertArrayEquals(new int[0], Rules.pausePlan(8, 6.75, 25, 0, 0, 600, 620, NO_PAUSE));
    }

    @Test
    public void noPauseWhenTheEstimateStaysAboveFiftyUntilBedtime() {
        assertArrayEquals(new int[0], Rules.pausePlan(8, 3, 0, 0, 0, 600, 1200, NO_PAUSE));
    }

    @Test
    public void pauseTextSuggestsCoffeeOnlyFarFromBedtime() {
        assertEquals("Pausa de 5 minutos: um café ou água e uma volta curta.", Rules.pauseText(600));
        assertEquals("Pausa de 5 minutos: água e uma volta curta. Café agora pode atrapalhar o sono.", Rules.pauseText(480));
    }

    @Test
    public void statusIsSentOnRealChangesOrEveryThirtyMinutes() {
        assertTrue(Rules.shouldPublishStatus(70, 70, NOW - 5 * MIN, NOW, true));
        assertTrue(Rules.shouldPublishStatus(70, 67, NOW - 5 * MIN, NOW, false));
        assertTrue(Rules.shouldPublishStatus(70, 73, NOW - 5 * MIN, NOW, false));
        assertTrue(Rules.shouldPublishStatus(70, 70, NOW - 30 * MIN, NOW, false));
        assertFalse(Rules.shouldPublishStatus(70, 68, NOW - 29 * MIN, NOW, false));
    }

    @Test
    public void drainIsBatteryPercentPerHourAfterThirtyMinutes() {
        assertEquals(1.5f, Rules.drainPerHour(90, NOW - 2 * HOUR, 87, NOW), 1e-6);
        assertNull(Rules.drainPerHour(90, NOW - 29 * MIN, 89, NOW));
        assertNull(Rules.drainPerHour(80, NOW - 2 * HOUR, 85, NOW));
    }

    @Test
    public void batteryTextShowsDrainAndWhatTheAppDid() {
        assertEquals("Bateria do relógio: -1,5%/h desde 08:10 (relógio inteiro)\nHoje: 38 lotes de FC, 9 envios ao celular",
            Rules.batteryText(1.5f, 490, 38, 9, 0));
        assertEquals("Bateria do relógio: medindo, aguarde 30 min\nHoje: 0 lotes de FC, 1 envios ao celular, sensor ligado 12 min",
            Rules.batteryText(null, 490, 0, 1, 12));
    }

    @Test
    public void watchNightAddsUpAsleepTimeAcrossAShortWakeUp() {
        Rules.WatchNight night = Rules.WatchNight.NONE;
        long start = NOW - 8 * HOUR;
        night = Rules.watchSleepEvent(night, true, start);
        night = Rules.watchSleepEvent(night, false, start + 4 * HOUR);
        night = Rules.watchSleepEvent(night, true, start + 4 * HOUR + 20 * MIN);
        night = Rules.watchSleepEvent(night, false, start + 8 * HOUR);

        assertEquals(start, night.start);
        assertEquals(7 * HOUR + 40 * MIN, night.asleepMs);
        assertEquals(start + 8 * HOUR, night.wokeAt);
        assertEquals(0, night.asleepAt);
    }

    @Test
    public void watchNightStartsOverAfterThirtyMinutesAwake() {
        Rules.WatchNight night = Rules.watchSleepEvent(Rules.WatchNight.NONE, true, NOW - 6 * HOUR);
        night = Rules.watchSleepEvent(night, false, NOW - 5 * HOUR);
        night = Rules.watchSleepEvent(night, true, NOW - 5 * HOUR + 31 * MIN);

        assertEquals(NOW - 5 * HOUR + 31 * MIN, night.start);
        assertEquals(0, night.asleepMs);
    }

    @Test
    public void repeatedAsleepOrAwakeEventsChangeNothing() {
        Rules.WatchNight asleep = Rules.watchSleepEvent(Rules.WatchNight.NONE, true, NOW - 2 * HOUR);
        assertSame(asleep, Rules.watchSleepEvent(asleep, true, NOW - HOUR));
        assertSame(Rules.WatchNight.NONE, Rules.watchSleepEvent(Rules.WatchNight.NONE, false, NOW));
    }

    @Test
    public void watchSleepNeedsNinetyMinutesAndARecentWake() {
        assertFalse(Rules.decideWatchSleep(89 * MIN, NOW - HOUR, NOW, 0, false, null, 0));
        assertTrue(Rules.decideWatchSleep(90 * MIN, NOW - HOUR, NOW, 0, false, null, 0));
        assertFalse(Rules.decideWatchSleep(7 * HOUR, NOW - 24 * HOUR, NOW, 0, false, null, 0));
    }

    @Test
    public void watchSleepNeverBeatsPhoneSleepOfTheSameNightOrANewerManualEntry() {
        assertFalse(Rules.decideWatchSleep(7 * HOUR, NOW - HOUR, NOW, 0, true, "phone", NOW - 2 * HOUR));
        assertFalse(Rules.decideWatchSleep(7 * HOUR, NOW - HOUR, NOW, NOW - 30 * MIN, true, "manual", NOW - 2 * HOUR));
    }

    @Test
    public void watchSleepReplacesOlderOrWatchSleep() {
        assertTrue(Rules.decideWatchSleep(7 * HOUR, NOW - HOUR, NOW, 0, true, "phone", NOW - 20 * HOUR));
        assertTrue(Rules.decideWatchSleep(7 * HOUR, NOW - HOUR, NOW, 0, true, "watch", NOW - 2 * HOUR));
        assertTrue(Rules.decideWatchSleep(7 * HOUR, NOW - HOUR, NOW, NOW - 20 * HOUR, true, "manual", NOW - 22 * HOUR));
    }

    @Test
    public void phoneWithoutANightKeepsWatchDetectedSleep() {
        assertEquals(SleepAction.KEEP, Rules.decideSleep("waiting", 0, 0, NOW, 0, true, "watch", NOW - HOUR));
        assertEquals(SleepAction.KEEP, Rules.decideSleep("permission_required", 0, 0, NOW, 0, true, "watch", NOW - HOUR));
        assertEquals(SleepAction.CLEAR, Rules.decideSleep("waiting", 0, 0, NOW, 0, true, "phone", NOW - HOUR));
    }

    @Test
    public void phoneSleepReplacesWatchSleepOfTheSameNightButNotANewerOne() {
        assertEquals(SleepAction.APPLY, Rules.decideSleep("ready", 7f, NOW - 2 * HOUR, NOW, 0, true, "watch", NOW - HOUR));
        assertEquals(SleepAction.KEEP, Rules.decideSleep("ready", 7f, NOW - 23 * HOUR, NOW, 0, true, "watch", NOW - HOUR));
    }

    @Test
    public void permissionTextCoversBackgroundSensorsAndActivity() {
        assertEquals("✓ Sensores e notificações permitidos", Rules.permissionText(true, true, true, true, true));
        assertEquals("⚠ Falta permitir sensores em segundo plano: sem leitura com o app fechado",
            Rules.permissionText(true, true, true, false, true));
        assertEquals("⚠ Falta permitir atividade física: sem detecção de sono no relógio",
            Rules.permissionText(true, true, true, true, false));
        assertEquals("⚠ Falta permitir sensores cardíacos: sem leitura cardíaca",
            Rules.permissionText(false, true, true, false, true));
        assertEquals("⚠ Falta permitir sensores em segundo plano, atividade física e notificações: sem leitura com o app fechado, sem detecção de sono no relógio e sem alertas",
            Rules.permissionText(true, false, true, false, false));
    }

    @Test
    public void missingBackgroundSensorsOrActivityCountsAsMissing() {
        assertFalse(Rules.permissionsMissing(true, true, true, true, true));
        assertTrue(Rules.permissionsMissing(true, true, true, false, true));
        assertTrue(Rules.permissionsMissing(true, true, true, true, false));
    }

    @Test
    public void watchExplainsWhySleepIsMissing() {
        assertEquals("Sono pendente: permita a leitura no celular", Rules.sleepWaitingText("permission_required"));
        assertEquals("Sono pendente: o celular ainda não tem a noite", Rules.sleepWaitingText("waiting"));
        assertEquals("Aguardando sono / registre manualmente", Rules.sleepWaitingText(null));
        assertEquals("Aguardando sono / registre manualmente", Rules.sleepWaitingText("ready"));
    }

    @Test
    public void monitoringRestartsOnlyWhenStoppedWithoutTheUserPausingIt() {
        assertTrue(Rules.shouldRestartMonitoring(false, false, true, true));
        assertFalse(Rules.shouldRestartMonitoring(true, false, true, true));
        assertFalse(Rules.shouldRestartMonitoring(false, true, true, true));
        assertFalse(Rules.shouldRestartMonitoring(false, false, false, true));
        assertFalse(Rules.shouldRestartMonitoring(false, false, true, false));
    }

    @Test
    public void napIsSuggestedSevenAndAHalfHoursAfterWakingAsATwentyMinuteNap() {
        Rules.NapPlan plan = Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 10 * 60);
        assertEquals(14 * 60 + 30, plan.startMinute);
        assertEquals(20, plan.asleepLimit);
        assertFalse(plan.fullCycle);
        assertEquals(35, plan.inBedMinutes());
    }

    @Test
    public void shortNightGetsAFullNinetyMinuteCycle() {
        Rules.NapPlan plan = Rules.napPlan(7 * 60, 23 * 60 + 15, 6f, 480, 10 * 60);
        assertEquals(90, plan.asleepLimit);
        assertTrue(plan.fullCycle);
        assertEquals(105, plan.inBedMinutes());
    }

    @Test
    public void fullCycleTooCloseToBedtimeFallsBackToAShortNap() {
        Rules.NapPlan plan = Rules.napPlan(7 * 60, 22 * 60 + 45, 6f, 480, 10 * 60);
        assertEquals(20, plan.asleepLimit);
        assertFalse(plan.fullCycle);
    }

    @Test
    public void noNapWhenEvenAShortOneEndsLessThanSevenHoursBeforeBed() {
        assertNull(Rules.napPlan(7 * 60, 21 * 60 + 30, 7.5f, 480, 10 * 60));
    }

    @Test
    public void napSuggestionLastsTwoHoursAfterItsStartThenDisappears() {
        assertNotNull(Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 16 * 60 + 30));
        assertNull(Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 16 * 60 + 31));
        assertNull(Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 3 * 60));
    }

    @Test
    public void unknownLastNightGetsAShortNap() {
        assertEquals(20, Rules.napPlan(7 * 60, 23 * 60 + 15, -1f, 480, 10 * 60).asleepLimit);
    }

    @Test
    public void napPlanWrapsAcrossMidnightForLateWakers() {
        Rules.NapPlan plan = Rules.napPlan(22 * 60, 13 * 60 + 45, 7.5f, 480, 23 * 60);
        assertEquals(5 * 60 + 30, plan.startMinute);
    }

    private static float[] repeat(float value, int count) {
        float[] values = new float[count];
        java.util.Arrays.fill(values, value);
        return values;
    }

    @Test
    public void napOnsetIsTheFirstOfFiveStillMinutes() {
        float[] movement = {0.5f, 0.5f, 0.02f, 0.02f, 0.02f, 0.02f, 0.02f};
        assertEquals(2, Rules.napOnset(movement, repeat(60, 7)));
    }

    @Test
    public void fourStillMinutesAreNotYetSleep() {
        float[] movement = {0.5f, 0.02f, 0.02f, 0.02f, 0.02f};
        assertEquals(-1, Rules.napOnset(movement, repeat(60, 5)));
    }

    @Test
    public void raisedHeartRateOrMissingMovementBreaksTheStillRun() {
        float[] heart = {60, 60, 60, 68, 60, 60, 60, 60, 60};
        assertEquals(4, Rules.napOnset(repeat(0.02f, 9), heart));
        float[] movement = {0.02f, 0.02f, Float.NaN, 0.02f, 0.02f, 0.02f, 0.02f, 0.02f};
        assertEquals(3, Rules.napOnset(movement, repeat(60, 8)));
    }

    @Test
    public void napOnsetWorksWithoutHeartReadings() {
        assertEquals(0, Rules.napOnset(repeat(0.02f, 5), repeat(Float.NaN, 5)));
    }

    @Test
    public void shortNapRingsOnceTheSleepLimitIsReached() {
        assertFalse(Rules.napRing(repeat(0.02f, 21), repeat(60, 21), 2, 20, true));
        assertTrue(Rules.napRing(repeat(0.02f, 22), repeat(60, 22), 2, 20, true));
    }

    @Test
    public void shortNapRingsEarlierOnLightSleepAfterTenMinutes() {
        float[] movement = repeat(0.02f, 12);
        movement[11] = 0.3f;
        assertTrue(Rules.napRing(movement, repeat(60, 12), 0, 20, true));
        float[] early = repeat(0.02f, 8);
        early[7] = 0.3f;
        assertFalse(Rules.napRing(early, repeat(60, 8), 0, 20, true));
    }

    @Test
    public void napNeverRingsBeforeSleepStartsOrWithEarlyWakeOff() {
        assertFalse(Rules.napRing(repeat(0.5f, 40), repeat(60, 40), -1, 20, true));
        assertFalse(Rules.napRing(repeat(0.02f, 40), repeat(60, 40), 0, 20, false));
    }

    @Test
    public void fullCycleRingsOnLightSleepOnlyFromSeventyFiveMinutesAsleep() {
        float[] at60 = repeat(0.02f, 60);
        at60[59] = 0.3f;
        assertFalse(Rules.napRing(at60, repeat(60, 60), 0, 90, true));
        float[] at80 = repeat(0.02f, 80);
        at80[79] = 0.3f;
        assertTrue(Rules.napRing(at80, repeat(60, 80), 0, 90, true));
    }

    @Test
    public void fullCycleRingsFifteenMinutesAfterTheLimitWithoutLightSleep() {
        assertFalse(Rules.napRing(repeat(0.02f, 104), repeat(60, 104), 0, 90, true));
        assertTrue(Rules.napRing(repeat(0.02f, 105), repeat(60, 105), 0, 90, true));
    }

    @Test
    public void napBoostIsFourFromTenMinutesAndEightFromAnHour() {
        assertEquals(0, Rules.napBoost(9));
        assertEquals(4, Rules.napBoost(10));
        assertEquals(4, Rules.napBoost(59));
        assertEquals(8, Rules.napBoost(60));
        assertEquals(8, Rules.napBoost(90));
    }

    @Test
    public void napReminderFiresInTheThirtyMinutesAfterTheSuggestedStart() {
        Rules.NapPlan plan = Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 10 * 60);
        assertTrue(Rules.shouldSendNapReminder(14 * 60 + 30, plan, NOW, 0, true, false));
        assertTrue(Rules.shouldSendNapReminder(14 * 60 + 59, plan, NOW, 0, true, false));
        assertFalse(Rules.shouldSendNapReminder(15 * 60, plan, NOW, 0, true, false));
        assertFalse(Rules.shouldSendNapReminder(14 * 60 + 29, plan, NOW, 0, true, false));
    }

    @Test
    public void napReminderNeedsTheSwitchNoNapRunningAndNoReminderInTwelveHours() {
        Rules.NapPlan plan = Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 10 * 60);
        assertFalse(Rules.shouldSendNapReminder(14 * 60 + 30, plan, NOW, 0, false, false));
        assertFalse(Rules.shouldSendNapReminder(14 * 60 + 30, plan, NOW, 0, true, true));
        assertFalse(Rules.shouldSendNapReminder(14 * 60 + 30, null, NOW, 0, true, false));
        assertFalse(Rules.shouldSendNapReminder(14 * 60 + 30, plan, NOW, NOW - 11 * HOUR, true, false));
    }

    @Test
    public void napCommandNeedsAWakeTimeWithinThreeHours() {
        assertTrue(Rules.validCommand("nap", null, null, null, null, null, null, NOW + 30 * MIN, NOW, null, null));
        assertTrue(Rules.validCommand("nap", null, null, null, null, null, null, NOW + 3 * HOUR, NOW, null, null));
        assertFalse(Rules.validCommand("nap", null, null, null, null, null, null, NOW + 3 * HOUR + MIN, NOW, null, null));
        assertFalse(Rules.validCommand("nap", null, null, null, null, null, null, NOW, NOW, null, null));
        assertFalse(Rules.validCommand("nap", null, null, null, null, null, null, null, NOW, null, null));
        assertTrue(Rules.validCommand("napStop", null, null, null, null, null, null, null, NOW, null, null));
    }

    @Test
    public void napSwitchesAreValidSettings() {
        assertTrue(Rules.validCommand("settings", null, null, null, null, null, null, null, NOW, false, null));
        assertTrue(Rules.validCommand("settings", null, null, null, null, null, null, null, NOW, null, true));
        assertFalse(Rules.validCommand("settings", null, null, null, null, null, null, null, NOW, null, null));
    }

    @Test
    public void alarmWindowZeroMeansRingingAtTheExactTime() {
        assertTrue(Rules.validAlarmWindow(0));
        assertFalse(Rules.validAlarmWindow(20));
        assertEquals("Despertador desligado", Rules.alarmText(false, 7 * 60, 30));
        assertEquals("Despertador: 06:30–07:00", Rules.alarmText(true, 7 * 60, 30));
        assertEquals("Despertador: 07:00, sem antecipar", Rules.alarmText(true, 7 * 60, 0));
    }

    @Test
    public void napTextShowsTheSuggestionOrTheNapInProgress() {
        Rules.NapPlan shortNap = Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 10 * 60);
        Rules.NapPlan fullNap = Rules.napPlan(7 * 60, 23 * 60 + 15, 6f, 480, 10 * 60);
        assertEquals("Soneca sugerida: 14:30\nAté 20 min de sono (35 min deitado)", Rules.napText(shortNap, false, -1, 0, 0, 0));
        assertEquals("Soneca sugerida: 14:30\nCiclo completo: até 90 min de sono (105 min deitado)", Rules.napText(fullNap, false, -1, 0, 0, 0));
        assertEquals("Sem soneca sugerida até deitar", Rules.napText(null, false, -1, 0, 0, 0));
        assertEquals("Soneca: adormecendo…\nAcorda até 14:50", Rules.napText(shortNap, true, -1, 14 * 60 + 50, 0, 0));
        assertEquals("Soneca: dormindo há 12 min\nAcorda até 14:50", Rules.napText(shortNap, true, 12, 14 * 60 + 50, 0, 0));
    }

    @Test
    public void napTextAddsTodaysNapAndItsBoost() {
        assertEquals("Sem soneca sugerida até deitar\nSoneca de hoje: 18 min (+4 na energia)", Rules.napText(null, false, -1, 0, 18, 4));
        assertEquals("Sem soneca sugerida até deitar\nSoneca de hoje: 5 min", Rules.napText(null, false, -1, 0, 5, 0));
    }

    @Test
    public void napDialShowsTheSuggestionOrSomethingUsefulWithoutOne() {
        Rules.NapPlan shortNap = Rules.napPlan(7 * 60, 23 * 60 + 15, 7.5f, 480, 10 * 60);
        assertArrayEquals(new String[]{"14:30", "soneca · 20 min"}, Rules.napDialText(shortNap, 7 * 60, 23 * 60, 10 * 60, 18));
        assertArrayEquals(new String[]{"18 min", "soneca de hoje"}, Rules.napDialText(null, 7 * 60, 23 * 60, 17 * 60, 18));
        assertArrayEquals(new String[]{"5h20", "até deitar"}, Rules.napDialText(null, 7 * 60, 23 * 60, 17 * 60 + 40, 0));
        assertArrayEquals(new String[]{"45 min", "até deitar"}, Rules.napDialText(null, 7 * 60, 23 * 60, 22 * 60 + 15, 0));
        assertArrayEquals(new String[]{"2h00", "até deitar"}, Rules.napDialText(null, 8 * 60, 60, 23 * 60, 0));
        assertArrayEquals(new String[]{"07:00", "acordar"}, Rules.napDialText(null, 7 * 60, 23 * 60, 23 * 60 + 30, 0));
        assertArrayEquals(new String[]{"07:00", "acordar"}, Rules.napDialText(null, 7 * 60, 23 * 60, 3 * 60, 0));
    }

    @Test
    public void napBoostDelaysThePausePlan() {
        assertArrayEquals(new int[]{210, 300, 390, 480}, Rules.pausePlan(8, 3, 25, 0, 0, 8, 600, 1395, NO_PAUSE));
    }

    @Test
    public void scoreWhyListsTheFactorsByImpact() {
        assertEquals("Por que 68?\n55 base\n+38 sono (7h30)\n-19 tempo acordado (6h00)\n-6 queda da tarde\n-4 esforço (frequência cardíaca)\n+4 soneca de hoje",
            Rules.scoreWhy(68, new int[]{38, -19, -4, 0, -6, 0, 0, 4}, 7.5f, 6.0));
        assertEquals("Por que 20?\n55 base\n-25 esforço (frequência cardíaca)\n-12 você disse: cansado\n-12 dívida de sono\n+10 sono (2h00)\n+3 energia do fim do dia\n+2 ajuste pelos seus check-ins\n-1 tempo acordado (0h20)",
            Rules.scoreWhy(20, new int[]{10, -1, -25, -12, 3, -12, 2, 0}, 2f, 1 / 3.0));
        assertEquals("Por que 100?\n55 base\n+50 sono (10h00)\n+8 você disse: com energia\n(limitado a 100)",
            Rules.scoreWhy(100, new int[]{50, 0, 0, 8, 0, 0, 0, 0}, 10f, 0));
        assertEquals("Por que 5?\n55 base\n-48 tempo acordado (15h00)\n-12 você disse: cansado\n(limitado a 5)",
            Rules.scoreWhy(5, new int[]{0, -48, 0, -12, 0, 0, 0, 0}, 0f, 15));
        assertEquals("", Rules.scoreWhy(-1, null, 0f, 0));
    }

    @Test
    public void scoreBandFollowsTheLowAlertThresholdAndSixty() {
        assertEquals(Rules.ScoreBand.UNKNOWN, Rules.scoreBand(-1));
        assertEquals(Rules.ScoreBand.LOW, Rules.scoreBand(0));
        assertEquals(Rules.ScoreBand.LOW, Rules.scoreBand(29));
        assertEquals(Rules.ScoreBand.MID, Rules.scoreBand(30));
        assertEquals(Rules.ScoreBand.MID, Rules.scoreBand(59));
        assertEquals(Rules.ScoreBand.HIGH, Rules.scoreBand(60));
        assertEquals(Rules.ScoreBand.HIGH, Rules.scoreBand(100));
    }

    @Test
    public void checkinOptionsMatchThePhoneContract() {
        assertArrayEquals(new String[]{"Com energia", "Normal", "Cansado"}, Rules.CHECKIN_LABELS);
        assertArrayEquals(new int[]{8, 0, -12}, Rules.CHECKIN_VALUES);
    }
}
