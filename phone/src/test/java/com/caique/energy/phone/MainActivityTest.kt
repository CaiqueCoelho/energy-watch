package com.caique.energy.phone

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    private class FakeSource(var granted: Set<String>, var gate: CompletableDeferred<Unit>? = null) : SleepSource {
        var records: List<SleepSessionRecord> = emptyList()
        override fun available() = true
        override suspend fun grantedPermissions() = granted
        override suspend fun readPage(from: Instant, to: Instant, pageToken: String?): Pair<List<SleepSessionRecord>, String?> {
            gate?.await()
            return records to null
        }
    }

    private class FakeCommander : WatchCommander {
        val sent = mutableListOf<Pair<WatchCommand, Long>>()
        var fail = false
        override suspend fun send(command: WatchCommand, sentAt: Long) {
            if (fail) throw IllegalStateException("no watch")
            sent += command to sentAt
        }
    }

    private class FakeFeed : WatchStatusFeed {
        var listener: ((WatchStatus) -> Unit)? = null
        override fun start(onStatus: (WatchStatus) -> Unit) { listener = onStatus }
        override fun stop() { listener = null }
    }

    private val source = FakeSource(setOf(SleepSync.sleepPermission, SleepSync.BACKGROUND))
    private val commander = FakeCommander()
    private val feed = FakeFeed()
    private var backgroundSupported = true

    @Before
    fun setUp() {
        AppDeps.current = object : CompanionDeps {
            override fun source(context: Context) = source
            override fun publisher(context: Context) = WatchPublisher { }
            override fun commander(context: Context) = commander
            override fun statusFeed(context: Context) = feed
            override fun backgroundSupported(context: Context) = backgroundSupported
            override fun schedule(context: Context) {}
        }
    }

    @After
    fun tearDown() { AppDeps.current = RealDeps }

    private fun launch(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        return activity
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun MainActivity.text(tag: String) = window.decorView.findViewWithTag<TextView>(tag).text.toString()
    private fun MainActivity.view(tag: String) = window.decorView.findViewWithTag<View>(tag)

    @Test
    fun allPermissionsShowOkAndHideTheAuthorizeButton() {
        val activity = launch()

        assertTrue(activity.text("permission_text").startsWith("✓"))
        assertEquals(View.GONE, activity.view("authorize").visibility)
    }

    @Test
    fun sleepOnlyPermissionOffersBackgroundAccess() {
        source.granted = setOf(SleepSync.sleepPermission)
        val activity = launch()

        assertEquals(View.VISIBLE, activity.view("authorize").visibility)
        assertEquals("Autorizar leitura em segundo plano", activity.text("authorize"))
    }

    @Test
    fun missingPermissionShowsTheAuthorizeButton() {
        source.granted = emptySet()
        val activity = launch()

        assertEquals(View.VISIBLE, activity.view("authorize").visibility)
        assertFalse(activity.text("permission_text").startsWith("✓"))
    }

    @Test
    fun syncButtonShowsProgressThenSuccess() {
        val now = Instant.now()
        source.records = listOf(SleepSessionRecord(
            startTime = now.minus(Duration.ofHours(10)), startZoneOffset = null,
            endTime = now.minus(Duration.ofHours(2)), endZoneOffset = null,
            metadata = Metadata.manualEntryWithId("night")
        ))
        source.gate = CompletableDeferred()
        val activity = launch()

        assertEquals("Sincronizando…", activity.text("sync_status"))
        assertFalse((activity.view("sync") as Button).isEnabled)

        source.gate!!.complete(Unit)
        idle()

        assertTrue(activity.text("sync_status").startsWith("✓ Sono enviado ao relógio: 8h00"))
        assertTrue((activity.view("sync") as Button).isEnabled)
        assertTrue(activity.text("last_sync").startsWith("Última sincronização"))
    }

    @Test
    fun syncWithoutRecentSleepWarns() {
        val activity = launch()

        assertEquals(Dashboard.sync(SyncResult.Waiting, java.time.ZoneId.systemDefault()).text, activity.text("sync_status"))
    }

    @Test
    fun watchStatusFillsTheDashboard() {
        val activity = launch()

        feed.listener!!(WatchStatus.parse(mapOf("updatedAt" to System.currentTimeMillis(), "score" to 64, "bpm" to 71f,
            "sample" to System.currentTimeMillis(), "running" to true, "sensorActive" to true, "bedMinute" to 1380))!!)
        idle()

        assertEquals("64", activity.text("watch_score"))
        assertTrue(activity.text("watch_heart").contains("71 bpm"))
        assertTrue(activity.text("watch_details").contains("23:00"))
    }

    @Test
    fun watchStatusExplainsTheScore() {
        val activity = launch()
        val now = System.currentTimeMillis()

        feed.listener!!(WatchStatus.parse(mapOf("updatedAt" to now, "score" to 92, "sleep" to 8f, "wake" to now - 3_600_000L,
            "factors" to "40,-3,0,0,0,0,0,0"))!!)
        idle()

        assertEquals("Por que 92?\n55 base\n+40 sono (8h00)\n-3 tempo acordado (1h00)", activity.text("watch_why"))
        assertEquals(View.VISIBLE, activity.view("watch_why").visibility)
    }

    @Test
    fun scoreExplanationIsHiddenWithoutFactors() {
        val activity = launch()

        feed.listener!!(WatchStatus.parse(mapOf("updatedAt" to System.currentTimeMillis(), "score" to -1))!!)
        idle()

        assertEquals(View.GONE, activity.view("watch_why").visibility)
    }

    @Test
    fun checkinIsSentAndConfirmedByTheWatch() {
        val activity = launch()

        activity.view("checkin_tired").performClick()
        idle()

        val (command, sentAt) = commander.sent.single()
        assertEquals(WatchCommand.Checkin(Feeling.TIRED), command)
        assertEquals("Enviado. Aguardando o relógio…", activity.text("command_status"))

        feed.listener!!(WatchStatus.parse(mapOf("updatedAt" to System.currentTimeMillis(), "commandAt" to sentAt, "commandResult" to "ok"))!!)
        idle()

        assertEquals("✓ O relógio confirmou", activity.text("command_status"))
    }

    @Test
    fun runningMonitoringCanBePausedFromThePhone() {
        val activity = launch()

        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), running = true))
        idle()
        assertEquals("✓ Monitoramento automático ligado", activity.text("monitor_status"))
        assertEquals("Pausar", activity.text("monitor"))
        activity.view("monitor").performClick()
        idle()

        assertEquals(WatchCommand.Stop, commander.sent.single().first)
    }

    @Test
    fun pausedMonitoringCanBeResumedFromThePhone() {
        val activity = launch()

        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), paused = true))
        idle()
        assertEquals("Pausado por você", activity.text("monitor_status"))
        activity.view("monitor").performClick()
        idle()

        assertEquals(WatchCommand.Start, commander.sent.single().first)
    }

    @Test
    fun measureButtonShowsWhenMonitoringIsStoppedAndStartsIt() {
        val activity = launch()
        assertEquals(View.GONE, activity.view("heart_start").visibility)

        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), running = false))
        idle()

        assertEquals(View.VISIBLE, activity.view("heart_start").visibility)
        assertEquals("♥ Sem leitura: o monitoramento está parado", activity.text("watch_heart"))
        activity.view("heart_start").performClick()
        idle()
        assertEquals(WatchCommand.Start, commander.sent.single().first)
    }

    @Test
    fun measureButtonIsHiddenWhileMonitoring() {
        val activity = launch()
        val now = System.currentTimeMillis()

        feed.listener!!(WatchStatus(updatedAt = now, running = true, sensorActive = true, bpm = 70f, sample = now))
        idle()

        assertEquals(View.GONE, activity.view("heart_start").visibility)
        assertEquals("♥ 70 bpm · há 0 min", activity.text("watch_heart"))
    }

    @Test
    fun watchPermissionsAppearInThePermissionsCard() {
        val activity = launch()
        assertEquals(View.GONE, activity.view("watch_permissions").visibility)

        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), sensorsGranted = false, notificationsGranted = true))
        idle()

        assertEquals(View.VISIBLE, activity.view("watch_permissions").visibility)
        assertTrue(activity.text("watch_permissions").startsWith("⚠ Relógio: falta permitir sensores cardíacos"))

        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), sensorsGranted = true, notificationsGranted = true))
        idle()

        assertEquals("✓ Relógio: sensores e notificações permitidos", activity.text("watch_permissions"))
    }



    @Test
    fun watchForecastAndAlarmAppearInTheDetails() {
        val activity = launch()

        feed.listener!!(WatchStatus.parse(mapOf("updatedAt" to System.currentTimeMillis(), "score" to 64,
            "forecastMinute" to 870, "alarmOn" to true, "alarmWindow" to 15, "wakeMinute" to 420))!!)
        idle()

        assertTrue(activity.text("watch_details").contains("Cansaço previsto por volta de 14:30"))
        assertTrue(activity.text("watch_details").contains("Despertador: 06:45–07:00, no sono leve"))
    }

    @Test
    fun napCardShowsTheWatchSuggestion() {
        val activity = launch()

        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napMinute = 870, napLimit = 20, wakeMinute = 420, bedMinute = 1395))
        idle()

        assertEquals("Melhor horário: 14:30\nLimite: 20 min de sono (35 min deitado)", activity.text("nap"))
        assertEquals(View.VISIBLE, activity.view("nap_start").visibility)
        assertEquals(View.GONE, activity.view("nap_cancel").visibility)
    }

    @Test
    fun napStartSendsTheChosenWakeTime() {
        val activity = launch()
        val wake = java.time.LocalTime.now().plusMinutes(40)

        activity.view("nap_start").performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.TimePickerDialog
        dialog.updateTime(wake.hour, wake.minute)
        dialog.getButton(android.app.Dialog.BUTTON_POSITIVE).performClick()
        idle()

        val sent = commander.sent.single().first as WatchCommand.Nap
        val expected = java.time.LocalDate.now().atTime(wake.hour, wake.minute).atZone(java.time.ZoneId.systemDefault())
        val chosen = if (expected.toInstant().toEpochMilli() > System.currentTimeMillis()) expected else expected.plusDays(1)
        assertEquals(chosen.toInstant().toEpochMilli(), sent.wakeAt)
    }

    @Test
    fun napInProgressCanBeCancelledFromThePhone() {
        val activity = launch()
        val now = System.currentTimeMillis()

        feed.listener!!(WatchStatus(updatedAt = now, napDeadline = now + 30 * 60_000L))
        idle()
        assertEquals(View.GONE, activity.view("nap_start").visibility)
        activity.view("nap_cancel").performClick()
        idle()

        assertEquals(WatchCommand.NapStop, commander.sent.single().first)
    }

    @Test
    fun napSwitchesAreSentToTheWatch() {
        val activity = launch()

        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napEarly = true, napReminder = false))
        idle()
        assertEquals("Acordar antes: ligado", activity.text("nap_early"))
        assertEquals("Lembrete: desligado", activity.text("nap_reminder"))
        activity.view("nap_early").performClick()
        idle()
        activity.view("nap_reminder").performClick()
        idle()

        assertEquals(listOf(WatchCommand.Settings(napEarly = false), WatchCommand.Settings(napReminder = true)), commander.sent.map { it.first })
    }


    @Test
    fun switchFlipsRightAwayAndWaitsForTheWatch() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napEarly = true))
        idle()

        activity.view("nap_early").performClick()
        idle()

        assertEquals("Acordar antes: desligado", activity.text("nap_early"))
        assertFalse(activity.view("nap_early").isEnabled)
        assertEquals(View.VISIBLE, activity.view("command_progress").visibility)
        assertEquals("Enviado. Aguardando o relógio…", activity.text("command_status"))

        val sentAt = commander.sent.single().second
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napEarly = false, commandAt = sentAt, commandResult = "ok"))
        idle()

        assertEquals("Acordar antes: desligado", activity.text("nap_early"))
        assertTrue(activity.view("nap_early").isEnabled)
        assertEquals(View.GONE, activity.view("command_progress").visibility)
        assertEquals("✓ O relógio confirmou", activity.text("command_status"))
    }

    @Test
    fun olderWatchStatusDoesNotUndoAPendingSwitch() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napReminder = false))
        idle()

        activity.view("nap_reminder").performClick()
        idle()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napReminder = false))
        idle()

        assertEquals("Lembrete: ligado", activity.text("nap_reminder"))
    }

    @Test
    fun failedSendRevertsTheSwitchAndSaysSo() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napEarly = true))
        idle()
        commander.fail = true

        activity.view("nap_early").performClick()
        idle()

        assertEquals("Acordar antes: ligado", activity.text("nap_early"))
        assertTrue(activity.view("nap_early").isEnabled)
        assertEquals(View.GONE, activity.view("command_progress").visibility)
        assertEquals("✕ Não foi possível enviar ao relógio", activity.text("command_status"))
    }

    @Test
    fun silentWatchStopsTheSpinnerAfterTwentySeconds() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), napEarly = true))
        idle()

        activity.view("nap_early").performClick()
        idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(21))

        assertEquals("Acordar antes: ligado", activity.text("nap_early"))
        assertTrue(activity.view("nap_early").isEnabled)
        assertEquals(View.GONE, activity.view("command_progress").visibility)
        assertEquals("O relógio ainda não respondeu. O comando é aplicado quando ele reconectar.", activity.text("command_status"))
    }

    @Test
    fun alarmCardShowsTheWatchAlarmAndItsControls() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), alarmOn = true, alarmWindow = 30, wakeMinute = 420))
        idle()

        assertEquals("⏰ Toca entre 06:30 e 07:00, num momento de sono leve", activity.text("alarm_status"))
        assertEquals("Desligar", activity.text("alarm_toggle"))
        assertEquals("Horário: 07:00", activity.text("alarm_time"))
        assertEquals("Acordar antes no sono leve: ligado", activity.text("alarm_early"))
        assertEquals("Janela: 30 min", activity.text("alarm_window"))
        assertEquals(View.VISIBLE, activity.view("alarm_window").visibility)
    }

    @Test
    fun alarmTimeIsSentAndTurnsTheAlarmOn() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), alarmOn = false, wakeMinute = 420))
        idle()

        activity.view("alarm_time").performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.TimePickerDialog
        dialog.updateTime(6, 15)
        dialog.getButton(android.app.Dialog.BUTTON_POSITIVE).performClick()
        idle()

        assertEquals(WatchCommand.Settings(wakeMinute = 375, alarmOn = true), commander.sent.single().first)
        assertEquals("Horário: 06:15", activity.text("alarm_time"))
        assertEquals("Desligar", activity.text("alarm_toggle"))
    }

    @Test
    fun alarmCanBeTurnedOffAndEarlyWakeSwitched() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), alarmOn = true, alarmWindow = 30, wakeMinute = 420))
        idle()

        activity.view("alarm_early").performClick()
        idle()
        assertEquals("Acordar antes no sono leve: desligado", activity.text("alarm_early"))
        assertEquals(View.GONE, activity.view("alarm_window").visibility)
        assertEquals("⏰ Toca às 07:00", activity.text("alarm_status"))
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), alarmOn = true, alarmWindow = 0, wakeMinute = 420,
            commandAt = commander.sent.last().second, commandResult = "ok"))
        idle()

        activity.view("alarm_toggle").performClick()
        idle()

        assertEquals(listOf(WatchCommand.Settings(alarmWindow = 0), WatchCommand.Settings(alarmOn = false)), commander.sent.map { it.first })
        assertEquals("Despertador desligado", activity.text("alarm_status"))
        assertEquals("Ligar", activity.text("alarm_toggle"))
    }

    @Test
    fun alarmWindowIsChosenFromTheList() {
        val activity = launch()
        feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), alarmOn = true, alarmWindow = 30, wakeMinute = 420))
        idle()

        activity.view("alarm_window").performClick()
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().listView.performItemClick(null, 0, 0)
        idle()

        assertEquals(WatchCommand.Settings(alarmWindow = 15), commander.sent.single().first)
        assertEquals("Janela: 15 min", activity.text("alarm_window"))
    }

    @Test
    fun confirmedFeedbackHidesItselfAfterAFewSeconds() {
        val activity = launch()
        activity.view("checkin_tired").performClick()
        idle()
        val sentAt = commander.sent.single().second
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Dashboard.COMMAND_FEEDBACK_MS + 1000))
        assertEquals(View.VISIBLE, activity.view("command_bar").visibility)

        feed.listener!!(WatchStatus.parse(mapOf("updatedAt" to System.currentTimeMillis(), "commandAt" to sentAt, "commandResult" to "ok"))!!)
        idle()
        assertEquals(View.VISIBLE, activity.view("command_bar").visibility)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Dashboard.COMMAND_FEEDBACK_MS))

        assertEquals(View.GONE, activity.view("command_bar").visibility)
    }

    @Test
    fun timedOutAndFailedFeedbackAlsoHide() {
        val activity = launch()
        activity.view("checkin_normal").performClick()
        idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Dashboard.COMMAND_TIMEOUT_MS + Dashboard.COMMAND_FEEDBACK_MS + 1000))
        assertEquals(View.GONE, activity.view("command_bar").visibility)

        commander.fail = true
        activity.view("checkin_tired").performClick()
        idle()
        assertEquals("✕ Não foi possível enviar ao relógio", activity.text("command_status"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Dashboard.COMMAND_FEEDBACK_MS + 100))

        assertEquals(View.GONE, activity.view("command_bar").visibility)
    }

    @Test
    fun invalidNapTimeShowsAnErrorThatHides() {
        val activity = launch()
        val tooLate = java.time.LocalTime.now().plusHours(5)

        activity.view("nap_start").performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.TimePickerDialog
        dialog.updateTime(tooLate.hour, tooLate.minute)
        dialog.getButton(android.app.Dialog.BUTTON_POSITIVE).performClick()
        idle()

        assertEquals(View.VISIBLE, activity.view("command_bar").visibility)
        assertEquals("✕ Escolha um horário nas próximas 3 horas", activity.text("command_status"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Dashboard.COMMAND_FEEDBACK_MS + 100))
        assertEquals(View.GONE, activity.view("command_bar").visibility)
    }

    @Test
    fun tabsSwitchPages() {
        val activity = launch()
        assertEquals(View.VISIBLE, activity.view("page_today").visibility)

        activity.view("tab_sleep").performClick()

        assertEquals(View.VISIBLE, activity.view("page_sleep").visibility)
        assertEquals(View.GONE, activity.view("page_today").visibility)
        assertTrue(activity.view("tab_sleep").isSelected)
        assertFalse(activity.view("tab_today").isSelected)
    }
}
