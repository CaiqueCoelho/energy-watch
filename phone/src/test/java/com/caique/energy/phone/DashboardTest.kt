package com.caique.energy.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class DashboardTest {
    private val full = mapOf<String, Any?>(
        "updatedAt" to 1_000L, "score" to 64, "bpm" to 71f, "sample" to 900L, "load" to 4.5f,
        "running" to true, "sensorActive" to true, "autoSleep" to true, "sleep" to 7.5f, "wake" to 500L,
        "wakeMinute" to 420, "targetMinutes" to 480, "bedMinute" to 1380, "resting" to 60f,
        "scoreLog" to "480:70,495:66", "commandAt" to 42L, "commandResult" to "ok",
        "sensorsGranted" to true, "notificationsGranted" to false,
        "forecastMinute" to 870, "alarmOn" to true, "alarmWindow" to 45, "alarmNext" to 777L,
        "restingSource" to "learned", "debt" to 2.5f, "pauses" to "825,915", "sleepSource" to "watch"
    )

    @Test
    fun watchStatusIsParsedFromTheDataLayerItem() {
        val status = WatchStatus.parse(full)!!
        assertEquals(1_000L, status.updatedAt)
        assertEquals(64, status.score)
        assertEquals(71f, status.bpm!!, 0f)
        assertEquals(900L, status.sample)
        assertEquals(4.5f, status.load, 0f)
        assertTrue(status.running)
        assertTrue(status.autoSleep)
        assertEquals(7.5f, status.sleep!!, 0f)
        assertEquals(1380, status.bedMinute)
        assertEquals(480, status.targetMinutes)
        assertEquals(listOf(480 to 70, 495 to 66), status.scoreLog)
        assertEquals(42L, status.commandAt)
        assertEquals("ok", status.commandResult)
        assertEquals(true, status.sensorsGranted)
        assertEquals(false, status.notificationsGranted)
        assertEquals(870, status.forecastMinute)
        assertTrue(status.alarmOn)
        assertEquals(45, status.alarmWindow)
        assertEquals(777L, status.alarmNext)
        assertEquals("learned", status.restingSource)
        assertEquals(2.5f, status.debt, 0f)
        assertEquals(listOf(825, 915), status.pauses)
        assertEquals("watch", status.sleepSource)
    }

    @Test
    fun missingOrBrokenPausesParseAsNone() {
        assertEquals(emptyList<Int>(), WatchStatus.parse(mapOf("updatedAt" to 1L))!!.pauses)
        assertEquals(emptyList<Int>(), WatchStatus.parse(mapOf("updatedAt" to 1L, "pauses" to ""))!!.pauses)
        assertEquals(emptyList<Int>(), WatchStatus.parse(mapOf("updatedAt" to 1L, "pauses" to "12,x"))!!.pauses)
    }

    @Test
    fun suggestedPausesAreListedWithTheWatchDetails() {
        val lines = Dashboard.watchDetails(WatchStatus(updatedAt = now, score = 55, pauses = listOf(825, 915, 1005)))
        assertTrue(lines.contains("Pausas sugeridas: 13:45 · 15:15 · 16:45"))
    }

    @Test
    fun sleepDetectedByTheWatchIsLabelled() {
        val lines = Dashboard.watchDetails(WatchStatus(updatedAt = now, autoSleep = true, sleep = 7f, sleepSource = "watch"))
        assertEquals("Sono: 7h00 (relógio)", lines[2])
    }

    @Test
    fun phoneWithoutBackgroundReadsSaysSyncIsNotAutomatic() {
        val ui = Dashboard.permission(SleepRules.PermissionState.NO_BACKGROUND)
        assertEquals("Este celular não permite ler o sono em segundo plano. Abra o app de manhã ou use a detecção de sono do relógio.", ui.text)
        assertEquals(Tone.WARN, ui.tone)
        assertNull(ui.button)
    }

    @Test
    fun watchStatusWithoutTimestampIsIgnored() {
        assertNull(WatchStatus.parse(full - "updatedAt"))
    }

    @Test
    fun watchStatusToleratesMissingOptionalValues() {
        val status = WatchStatus.parse(mapOf("updatedAt" to 5L))!!
        assertEquals(-1, status.score)
        assertNull(status.bpm)
        assertNull(status.sleep)
        assertEquals(480, status.targetMinutes)
        assertTrue(status.scoreLog.isEmpty())
        assertNull(status.sensorsGranted)
        assertNull(status.notificationsGranted)
        assertEquals(-1, status.forecastMinute)
        assertEquals(false, status.alarmOn)
        assertEquals(30, status.alarmWindow)
        assertEquals("default", status.restingSource)
        assertEquals(0f, status.debt, 0f)
    }

    @Test
    fun scoreLogSkipsMalformedEntries() {
        assertEquals(listOf(480 to 70, 510 to 60), Dashboard.parseScoreLog("480:70,x:1,500,510:60"))
        assertTrue(Dashboard.parseScoreLog("").isEmpty())
    }

    @Test
    fun freshnessSaysHowOldTheWatchDataIs() {
        assertEquals("Sem dados do relógio", Dashboard.freshness(null, 10_000))
        assertEquals("Atualizado agora", Dashboard.freshness(10_000, 40_000))
        assertEquals("Atualizado há 5 min", Dashboard.freshness(0, 5 * 60_000))
        assertEquals("Atualizado há 2 h", Dashboard.freshness(0, 2 * 3_600_000 + 60_000))
    }

    @Test
    fun hoursAndClockAreFormattedForPeople() {
        assertEquals("7h30", Dashboard.hours(7.5f))
        assertEquals("8h00", Dashboard.hours(8f))
        assertEquals("06:05", Dashboard.clock(365))
    }

    @Test
    fun allPermissionsShowOkAndNoButton() {
        val ui = Dashboard.permission(SleepRules.PermissionState.ALL)
        assertEquals(Tone.OK, ui.tone)
        assertTrue(ui.text.startsWith("✓"))
        assertNull(ui.button)
    }

    @Test
    fun missingPermissionsOfferTheRightButton() {
        assertEquals("Autorizar sono e sincronização automática", Dashboard.permission(SleepRules.PermissionState.MISSING).button)
        assertEquals("Autorizar leitura em segundo plano", Dashboard.permission(SleepRules.PermissionState.SLEEP_ONLY).button)
        assertEquals(Tone.WARN, Dashboard.permission(SleepRules.PermissionState.SLEEP_ONLY).tone)
        assertNull(Dashboard.permission(SleepRules.PermissionState.UNAVAILABLE).button)
        assertEquals(Tone.ERROR, Dashboard.permission(SleepRules.PermissionState.UNAVAILABLE).tone)
    }

    @Test
    fun syncFeedbackForEachResult() {
        val sent = Dashboard.sync(SyncResult.Sent(Instant.parse("2025-01-02T12:00:00Z"), 7.5f, Instant.parse("2025-01-02T06:45:00Z")), ZoneOffset.UTC)
        assertEquals(Feedback("✓ Sono enviado ao relógio: 7h30, acordou às 06:45", Tone.OK), sent)
        assertEquals(Tone.WARN, Dashboard.sync(SyncResult.Waiting, ZoneOffset.UTC).tone)
        assertEquals(Tone.ERROR, Dashboard.sync(SyncResult.NeedsPermission, ZoneOffset.UTC).tone)
        assertEquals(Tone.ERROR, Dashboard.sync(SyncResult.Unavailable, ZoneOffset.UTC).tone)
        assertEquals(Tone.ERROR, Dashboard.syncFailed().tone)
        assertEquals(Feedback("Sincronizando…", Tone.NEUTRAL), Dashboard.syncing())
    }

    @Test
    fun commandFeedbackWaitsForTheWatchToConfirm() {
        val status = WatchStatus.parse(full)!!
        assertNull(Dashboard.command(null, status))
        assertEquals(Feedback("Enviado. Aguardando o relógio…", Tone.NEUTRAL), Dashboard.command(50L, status))
        assertEquals(Feedback("Enviado. Aguardando o relógio…", Tone.NEUTRAL), Dashboard.command(50L, null))
        assertEquals(Tone.OK, Dashboard.command(42L, status)!!.tone)
        assertEquals(Tone.WARN, Dashboard.command(42L, status.copy(commandResult = "needs_tap"))!!.tone)
        assertEquals(Tone.ERROR, Dashboard.command(42L, status.copy(commandResult = "invalid"))!!.tone)
    }

    @Test
    fun commandsCarryTheWatchContractFields() {
        assertEquals(mapOf("action" to "start"), WatchCommand.Start.fields())
        assertEquals(mapOf("action" to "stop"), WatchCommand.Stop.fields())
        assertEquals(mapOf("action" to "checkin", "checkin" to -12), WatchCommand.Checkin(Feeling.TIRED).fields())
        assertEquals(mapOf("action" to "settings", "targetMinutes" to 450), WatchCommand.sleepGoal(7.5f)!!.fields())
        assertEquals(mapOf("action" to "settings", "wakeMinute" to 390), WatchCommand.wakeTime(6, 30).fields())
        assertEquals(mapOf("action" to "settings", "resting" to 58f), WatchCommand.restingHeartRate(58f)!!.fields())
    }

    @Test
    fun settingsOutsideTheWatchRangesAreNotSent() {
        assertNull(WatchCommand.sleepGoal(5.9f))
        assertNull(WatchCommand.sleepGoal(10.1f))
        assertNull(WatchCommand.restingHeartRate(39f))
        assertNull(WatchCommand.restingHeartRate(Float.NaN))
    }

    private val min = 60_000L
    private val now = 100 * min

    @Test
    fun stoppedWatchWithoutReadingOffersToMeasure() {
        val heart = Dashboard.heart(WatchStatus(updatedAt = now, running = false), now)
        assertEquals("♥ Sem leitura: o monitoramento está parado", heart.text)
        assertEquals("Medir frequência cardíaca", heart.button)
    }

    @Test
    fun stoppedWatchKeepsShowingTheLastReadingAndOffersToMeasure() {
        val heart = Dashboard.heart(WatchStatus(updatedAt = now, running = false, bpm = 71f, sample = now - 40 * min), now)
        assertEquals("♥ 71 bpm · há 40 min (monitoramento parado)", heart.text)
        assertEquals("Medir frequência cardíaca", heart.button)
    }

    @Test
    fun runningWatchWaitingForTheFirstReadingHasNoButton() {
        val heart = Dashboard.heart(WatchStatus(updatedAt = now, running = true, sensorActive = true), now)
        assertEquals("♥ Monitoramento ativo, aguardando a primeira leitura", heart.text)
        assertNull(heart.button)
    }

    @Test
    fun runningWatchWithoutSensorSaysSo() {
        val heart = Dashboard.heart(WatchStatus(updatedAt = now, running = true, sensorActive = false), now)
        assertEquals("♥ Sensor cardíaco indisponível no relógio", heart.text)
        assertNull(heart.button)
    }

    @Test
    fun freshReadingIsShownPlainly() {
        val heart = Dashboard.heart(WatchStatus(updatedAt = now, running = true, sensorActive = true, bpm = 71.4f, sample = now - 2 * min), now)
        assertEquals("♥ 71 bpm · há 2 min", heart.text)
        assertNull(heart.button)
    }

    @Test
    fun readingOlderThanFifteenMinutesWhileRunningIsFlaggedLate() {
        val heart = Dashboard.heart(WatchStatus(updatedAt = now, running = true, sensorActive = true, bpm = 71f, sample = now - 16 * min), now)
        assertEquals("♥ 71 bpm · há 16 min (leitura atrasada)", heart.text)
        assertNull(heart.button)
    }

    @Test
    fun batchedReadingUpToFifteenMinutesOldIsNotLate() {
        val heart = Dashboard.heart(WatchStatus(updatedAt = now, running = true, sensorActive = true, bpm = 71f, sample = now - 15 * min), now)
        assertEquals("♥ 71 bpm · há 15 min", heart.text)
    }

    @Test
    fun watchDetailsShowForecastDebtRestingAndAlarm() {
        val status = WatchStatus(updatedAt = now, score = 64, load = 4.5f, running = true, autoSleep = true, sleep = 7.5f,
            bedMinute = 1305, debt = 3f, resting = 55f, restingSource = "learned", forecastMinute = 870,
            alarmOn = true, alarmWindow = 30, wakeMinute = 420)
        assertEquals(listOf(
            "Carga de hoje: 4.5 de 25",
            "Monitoramento ativo",
            "Sono: 7h30 (automático)",
            "Meta de deitar: 21:45 (dívida de sono 3h00)",
            "Cansaço previsto por volta de 14:30",
            "Sem pausa sugerida até deitar",
            "FC em repouso: 55 bpm (aprendida)",
            "Despertador: 06:30–07:00, no sono leve"
        ), Dashboard.watchDetails(status))
    }

    @Test
    fun watchDetailsWithoutForecastOrAlarm() {
        val status = WatchStatus(updatedAt = now, score = 80, resting = 61f, restingSource = "manual", bedMinute = 1395)
        assertEquals(listOf(
            "Carga de hoje: 0.0 de 25",
            "Monitoramento parado",
            "Sono pendente",
            "Meta de deitar: 23:15",
            "Sem queda forte prevista até deitar",
            "Sem pausa sugerida até deitar",
            "FC em repouso: 61 bpm (ajustada)",
            "Despertador desligado"
        ), Dashboard.watchDetails(status))
    }

    @Test
    fun watchDetailsSkipTheForecastWhenTheScoreIsUnknown() {
        val lines = Dashboard.watchDetails(WatchStatus(updatedAt = now))
        assertEquals("FC em repouso: 65 bpm (padrão)", lines[4])
        assertEquals(6, lines.size)
    }

    @Test
    fun smartAlarmCommandCarriesSwitchAndWindow() {
        assertEquals(mapOf("action" to "settings", "alarmOn" to true, "alarmWindow" to 30), WatchCommand.smartAlarm(30)!!.fields())
        assertEquals(mapOf("action" to "settings", "alarmOn" to false), WatchCommand.smartAlarm(null)!!.fields())
        assertNull(WatchCommand.smartAlarm(20))
    }

    @Test
    fun watchPermissionsAreUnknownUntilTheWatchReportsThem() {
        assertNull(Dashboard.watchPermissions(null))
        assertNull(Dashboard.watchPermissions(WatchStatus(updatedAt = now)))
    }

    @Test
    fun watchPermissionsAllGranted() {
        assertEquals(Feedback("✓ Relógio: sensores e notificações permitidos", Tone.OK),
            Dashboard.watchPermissions(WatchStatus(updatedAt = now, sensorsGranted = true, notificationsGranted = true)))
    }

    @Test
    fun watchPermissionsMissingSayWhatAndWhereToFixIt() {
        val fix = "Abra o Energy Watch no relógio e toque em Permitir."
        assertEquals(Feedback("⚠ Relógio: falta permitir sensores cardíacos (sem leitura cardíaca). $fix", Tone.WARN),
            Dashboard.watchPermissions(WatchStatus(updatedAt = now, sensorsGranted = false, notificationsGranted = true)))
        assertEquals(Feedback("⚠ Relógio: falta permitir notificações (sem alertas). $fix", Tone.WARN),
            Dashboard.watchPermissions(WatchStatus(updatedAt = now, sensorsGranted = true, notificationsGranted = false)))
        assertEquals(Feedback("⚠ Relógio: falta permitir sensores cardíacos e notificações (sem leitura cardíaca e sem alertas). $fix", Tone.WARN),
            Dashboard.watchPermissions(WatchStatus(updatedAt = now, sensorsGranted = false, notificationsGranted = false)))
    }

    @Test
    fun pauseAndNapAreParsedFromTheWatchStatus() {
        val status = WatchStatus.parse(full + mapOf(
            "paused" to true, "napMinute" to 870, "napLimit" to 90, "napFull" to true, "napDeadline" to 5_000L,
            "napAsleepAt" to 4_000L, "napEarly" to false, "napReminder" to true, "napBoost" to 4, "napSlept" to 18
        ))!!
        assertTrue(status.paused)
        assertEquals(870, status.napMinute)
        assertEquals(90, status.napLimit)
        assertTrue(status.napFull)
        assertEquals(5_000L, status.napDeadline)
        assertEquals(4_000L, status.napAsleepAt)
        assertEquals(false, status.napEarly)
        assertEquals(true, status.napReminder)
        assertEquals(4, status.napBoost)
        assertEquals(18, status.napSlept)
    }

    @Test
    fun olderWatchesWithoutNapFieldsParseAsNoSuggestion() {
        val status = WatchStatus.parse(full)!!
        assertEquals(false, status.paused)
        assertEquals(-1, status.napMinute)
        assertEquals(0L, status.napDeadline)
        assertEquals(true, status.napEarly)
        assertEquals(false, status.napReminder)
    }

    @Test
    fun monitoringCardOffersPauseWhileRunning() {
        assertEquals(MonitoringUi("✓ Monitoramento automático ligado", Tone.OK, "Pausar", WatchCommand.Stop),
            Dashboard.monitoring(WatchStatus(updatedAt = now, running = true)))
    }

    @Test
    fun monitoringCardOffersResumeWhenTheUserPaused() {
        assertEquals(MonitoringUi("Pausado por você", Tone.WARN, "Retomar", WatchCommand.Start),
            Dashboard.monitoring(WatchStatus(updatedAt = now, paused = true)))
    }

    @Test
    fun monitoringCardSaysWhenItStoppedWithoutAPause() {
        assertEquals(MonitoringUi("Parado: abra o Energy Watch no relógio", Tone.WARN, "Iniciar", WatchCommand.Start),
            Dashboard.monitoring(WatchStatus(updatedAt = now)))
        assertEquals(MonitoringUi("Sem dados do relógio", Tone.NEUTRAL, "Iniciar", WatchCommand.Start),
            Dashboard.monitoring(null))
    }

    @Test
    fun napCardShowsTheBestTimeAndTheSleepLimit() {
        val status = WatchStatus(updatedAt = now, napMinute = 870, napLimit = 20)
        assertEquals("Melhor horário: 14:30\nLimite: 20 min de sono (35 min deitado)", Dashboard.nap(status, now, ZoneOffset.UTC))
        val full = WatchStatus(updatedAt = now, napMinute = 870, napLimit = 90, napFull = true)
        assertEquals("Melhor horário: 14:30\nCiclo completo: até 90 min de sono (105 min deitado)", Dashboard.nap(full, now, ZoneOffset.UTC))
    }

    @Test
    fun napCardWithoutASuggestion() {
        assertEquals("Sem soneca sugerida até deitar", Dashboard.nap(WatchStatus(updatedAt = now), now, ZoneOffset.UTC))
        assertEquals("Abra o Energy Watch no relógio para ver a soneca sugerida.", Dashboard.nap(null, now, ZoneOffset.UTC))
    }

    @Test
    fun napCardFollowsANapInProgress() {
        val at = Instant.parse("2026-11-30T14:40:00Z").toEpochMilli()
        val deadline = Instant.parse("2026-11-30T15:05:00Z").toEpochMilli()
        assertEquals("Adormecendo… acorda até 15:05", Dashboard.nap(WatchStatus(updatedAt = at, napDeadline = deadline), at, ZoneOffset.UTC))
        assertEquals("Dormindo há 12 min · acorda até 15:05",
            Dashboard.nap(WatchStatus(updatedAt = at, napDeadline = deadline, napAsleepAt = at - 12 * 60_000L), at, ZoneOffset.UTC))
    }

    @Test
    fun napCardAddsTodaysNapAndBoost() {
        assertEquals("Sem soneca sugerida até deitar\nSoneca de hoje: 18 min (+4 na energia)",
            Dashboard.nap(WatchStatus(updatedAt = now, napSlept = 18, napBoost = 4), now, ZoneOffset.UTC))
    }

    @Test
    fun napCommandsCarryTheWakeTimeAndTheSwitches() {
        assertEquals(mapOf("action" to "nap", "napWake" to now + 40 * 60_000L), WatchCommand.nap(now + 40 * 60_000L, now)!!.fields())
        assertNull(WatchCommand.nap(now, now))
        assertNull(WatchCommand.nap(now + 3 * 3_600_000L + 60_000L, now))
        assertEquals(mapOf("action" to "napStop"), WatchCommand.NapStop.fields())
        assertEquals(mapOf("action" to "settings", "napEarly" to false), WatchCommand.Settings(napEarly = false).fields())
        assertEquals(mapOf("action" to "settings", "napReminder" to true), WatchCommand.Settings(napReminder = true).fields())
    }

    @Test
    fun alarmCanRingAtTheExactTime() {
        assertEquals(mapOf("action" to "settings", "alarmOn" to true, "alarmWindow" to 0), WatchCommand.smartAlarm(0)!!.fields())
        val status = WatchStatus(updatedAt = now, alarmOn = true, alarmWindow = 0, wakeMinute = 420)
        assertEquals("Despertador: 07:00, sem antecipar", Dashboard.watchDetails(status).last())
    }

    @Test
    fun scoreWhyListsTheWatchFactorsByImpact() {
        val now = 1_700_000_000_000L
        val status = WatchStatus.parse(mapOf("updatedAt" to now, "score" to 68, "sleep" to 7.5f, "wake" to now - 6 * 3_600_000L,
            "factors" to "38,-19,-4,0,-6,0,0,4"))!!
        assertEquals(listOf(38, -19, -4, 0, -6, 0, 0, 4), status.factors)
        assertEquals(listOf("55 base", "+38 sono (7h30)", "-19 tempo acordado (6h00)", "-6 queda da tarde",
            "-4 esforço (frequência cardíaca)", "+4 soneca de hoje"), Dashboard.scoreWhy(status))
        val clamped = WatchStatus(updatedAt = now, score = 5, sleep = 0f, wake = now - 15 * 3_600_000L, factors = listOf(0, -48, 0, -12, 0, 0, 0, 0))
        assertEquals(listOf("55 base", "-48 tempo acordado (15h00)", "-12 você disse: cansado", "(limitado a 5)"), Dashboard.scoreWhy(clamped))
        assertEquals(listOf("55 base", "-12 dívida de sono", "+8 você disse: com energia", "+3 energia do fim do dia", "+2 ajuste pelos seus check-ins"),
            Dashboard.scoreWhy(WatchStatus(updatedAt = now, score = 56, sleep = 0f, wake = now, factors = listOf(0, 0, 0, 8, 3, -12, 2, 0))))
    }

    @Test
    fun scoreWhyIsEmptyWithoutFactors() {
        assertEquals(emptyList<String>(), Dashboard.scoreWhy(WatchStatus(updatedAt = 1L, score = -1)))
        assertEquals(emptyList<String>(), WatchStatus.parse(mapOf("updatedAt" to 1L, "factors" to ""))!!.factors)
        assertEquals(emptyList<String>(), Dashboard.scoreWhy(WatchStatus.parse(mapOf("updatedAt" to 1L, "score" to 60, "factors" to "1,x"))!!))
    }

    @Test
    fun commandStopsWaitingOnceItTimesOut() {
        assertEquals(Feedback("Enviado. Aguardando o relógio…", Tone.NEUTRAL), Dashboard.command(1_000L, null, timedOut = false))
        assertEquals(Feedback("O relógio ainda não respondeu. O comando é aplicado quando ele reconectar.", Tone.WARN),
            Dashboard.command(1_000L, null, timedOut = true))
        assertEquals(Tone.OK, Dashboard.command(1_000L, WatchStatus(updatedAt = 2_000L, commandAt = 1_000L, commandResult = "ok"), timedOut = true)!!.tone)
        assertTrue(Dashboard.awaiting(1_000L, null, false))
        assertFalse(Dashboard.awaiting(1_000L, null, true))
        assertFalse(Dashboard.awaiting(1_000L, WatchStatus(updatedAt = 2_000L, commandAt = 1_000L), false))
        assertFalse(Dashboard.awaiting(null, null, false))
    }

    @Test
    fun pendingCommandsShowTheirEffectRightAway() {
        val status = WatchStatus(updatedAt = 1L, napEarly = true, napReminder = false, alarmOn = false, alarmWindow = 30, wakeMinute = 420, running = true)
        assertEquals(false, Dashboard.optimistic(status, WatchCommand.Settings(napEarly = false)).napEarly)
        assertEquals(true, Dashboard.optimistic(status, WatchCommand.Settings(napReminder = true)).napReminder)
        val alarm = Dashboard.optimistic(status, WatchCommand.alarmTime(6, 15))
        assertEquals(375, alarm.wakeMinute)
        assertTrue(alarm.alarmOn)
        assertEquals(0, Dashboard.optimistic(status, WatchCommand.alarmEarly(false)).alarmWindow)
        Dashboard.optimistic(status, WatchCommand.Stop).let { assertFalse(it.running); assertTrue(it.paused) }
        Dashboard.optimistic(status.copy(running = false, paused = true), WatchCommand.Start).let { assertTrue(it.running); assertFalse(it.paused) }
        assertEquals(0L, Dashboard.optimistic(status.copy(napDeadline = 9L, napAsleepAt = 5L), WatchCommand.NapStop).napDeadline)
        assertEquals(99L, Dashboard.optimistic(status, WatchCommand.Nap(99L)).napDeadline)
        assertEquals(status, Dashboard.optimistic(status, WatchCommand.Checkin(Feeling.TIRED)))
    }

    @Test
    fun alarmCommandsKeepTheWindowRules() {
        assertEquals(WatchCommand.Settings(wakeMinute = 375, alarmOn = true), WatchCommand.alarmTime(6, 15))
        assertEquals(WatchCommand.Settings(alarmWindow = 30), WatchCommand.alarmEarly(true))
        assertEquals(WatchCommand.Settings(alarmWindow = 0), WatchCommand.alarmEarly(false))
        assertEquals(WatchCommand.Settings(alarmOn = false), WatchCommand.alarmOn(false))
    }

    @Test
    fun alarmCardDescribesTheWatchAlarm() {
        val on = WatchStatus(updatedAt = 1L, alarmOn = true, alarmWindow = 30, wakeMinute = 420)
        assertEquals(AlarmUi(Feedback("⏰ Toca entre 06:30 e 07:00, num momento de sono leve", Tone.OK), "Desligar", "Horário: 07:00",
            "Acordar antes no sono leve: ligado", "Janela: 30 min"), Dashboard.alarm(on))
        assertEquals(AlarmUi(Feedback("⏰ Toca às 07:00", Tone.OK), "Desligar", "Horário: 07:00",
            "Acordar antes no sono leve: desligado", null), Dashboard.alarm(on.copy(alarmWindow = 0)))
        assertEquals(AlarmUi(Feedback("Despertador desligado", Tone.NEUTRAL), "Ligar", "Horário: 07:00",
            "Acordar antes no sono leve: ligado", "Janela: 30 min"), Dashboard.alarm(on.copy(alarmOn = false)))
        assertEquals("Ligar", Dashboard.alarm(null).toggle)
        assertEquals(Feedback("Sem dados do relógio", Tone.NEUTRAL), Dashboard.alarm(null).state)
    }

    @Test
    fun scoreBandMatchesTheWatch() {
        assertEquals(ScoreBand.UNKNOWN, Dashboard.scoreBand(null))
        assertEquals(ScoreBand.UNKNOWN, Dashboard.scoreBand(-1))
        assertEquals(ScoreBand.LOW, Dashboard.scoreBand(29))
        assertEquals(ScoreBand.MID, Dashboard.scoreBand(30))
        assertEquals(ScoreBand.MID, Dashboard.scoreBand(59))
        assertEquals(ScoreBand.HIGH, Dashboard.scoreBand(60))
    }

    @Test
    fun commandFeedbackSettlesOnceTheOutcomeIsKnown() {
        val confirmed = WatchStatus(updatedAt = 1L, commandAt = 42L, commandResult = "ok")
        assertFalse(Dashboard.settled(null, null, timedOut = false, failed = false))
        assertFalse(Dashboard.settled(42L, null, timedOut = false, failed = false))
        assertTrue(Dashboard.settled(42L, confirmed, timedOut = false, failed = false))
        assertTrue(Dashboard.settled(42L, null, timedOut = true, failed = false))
        assertTrue(Dashboard.settled(42L, null, timedOut = false, failed = true))
    }
}
