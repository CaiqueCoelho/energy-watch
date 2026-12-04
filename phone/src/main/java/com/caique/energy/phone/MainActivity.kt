package com.caique.energy.phone

import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val deps get() = AppDeps.current
    private val source by lazy { deps.source(this) }
    private val sleepSync by lazy { SleepSync(source, deps.publisher(this)) }
    private val commander by lazy { deps.commander(this) }
    private val feed by lazy { deps.statusFeed(this) }
    private val prefs by lazy { getSharedPreferences("companion", MODE_PRIVATE) }

    private lateinit var permissionText: TextView
    private lateinit var authorize: Button
    private lateinit var watchPermissions: TextView
    private lateinit var watchScore: TextView
    private lateinit var watchHeart: TextView
    private lateinit var heartStart: Button
    private lateinit var watchDetails: TextView
    private lateinit var watchWhy: TextView
    private lateinit var watchFresh: TextView
    private lateinit var scoreChart: ScoreChartView
    private lateinit var sleepChart: SleepChartView
    private lateinit var sleepAverage: TextView
    private lateinit var syncButton: Button
    private lateinit var syncProgress: ProgressBar
    private lateinit var syncStatus: TextView
    private lateinit var lastSync: TextView
    private lateinit var commandStatus: TextView
    private lateinit var monitorStatus: TextView
    private lateinit var monitorButton: Button
    private lateinit var napChart: NapChartView
    private lateinit var napText: TextView
    private lateinit var napStart: Button
    private lateinit var napCancel: Button
    private lateinit var napEarly: Button
    private lateinit var napReminder: Button
    private lateinit var alarmStatus: TextView
    private lateinit var alarmToggle: Button
    private lateinit var alarmTime: Button
    private lateinit var alarmEarly: Button
    private lateinit var alarmWindow: Button
    private lateinit var commandBar: LinearLayout
    private lateinit var commandProgress: ProgressBar

    private var status: WatchStatus? = null
    private var nights: List<SleepRules.Night>? = null
    private var syncing = false
    private var pendingCommand: Long? = null
    private var pendingAction: WatchCommand? = null
    private var pendingButton: View? = null
    private var pressed: View? = null
    private var timedOut = false
    private val commandTimeout = Runnable { timedOut = true; renderWatch() }
    private var lastSentAt = 0L
    private var commandFailed = false
    private var localFeedback: Feedback? = null
    private var hideScheduledFor: Long? = null
    private val hideCommand = Runnable {
        hideScheduledFor = null
        if (localFeedback != null) localFeedback = null
        else {
            pendingButton?.isEnabled = true
            pendingCommand = null
            pendingAction = null
            pendingButton = null
            timedOut = false
            commandFailed = false
        }
        renderWatch()
    }
    private val pages = linkedMapOf<String, View>()
    private val tabs = linkedMapOf<String, TextView>()
    private lateinit var pageScroll: ScrollView
    private lateinit var watchRing: ScoreRingView

    private val permissions = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        deps.schedule(this)
    }

    override fun onResume() {
        super.onResume()
        feed.start { status = it; renderWatch() }
        refresh()
    }

    override fun onPause() {
        feed.stop()
        super.onPause()
    }

    private fun refresh() {
        lifecycleScope.launch {
            refreshPermissions()
            runSync()
            loadHistory()
        }
    }

    private suspend fun refreshPermissions() {
        val available = source.available()
        val granted = try { if (available) source.grantedPermissions() else emptySet() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { emptySet() }
        val ui = Dashboard.permission(SleepRules.permissionState(available, granted, SleepSync.sleepPermission, deps.backgroundSupported(this)))
        show(permissionText, Feedback(ui.text, ui.tone))
        authorize.visibility = if (ui.button == null) View.GONE else View.VISIBLE
        ui.button?.let { authorize.text = it }
    }

    private fun requestPermissions() {
        val requested = mutableSetOf(SleepSync.sleepPermission)
        if (deps.backgroundSupported(this)) requested.add(SleepSync.BACKGROUND)
        permissions.launch(requested)
    }

    private suspend fun runSync() {
        if (syncing) return
        syncing = true
        syncButton.isEnabled = false
        syncProgress.visibility = View.VISIBLE
        show(syncStatus, Dashboard.syncing())
        val feedback = try {
            val result = sleepSync.sync(false)
            if (result is SyncResult.Sent) prefs.edit().putLong("lastSync", result.at.toEpochMilli()).apply()
            Dashboard.sync(result, ZoneId.systemDefault())
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { Dashboard.syncFailed() }
          finally {
            syncing = false
            syncButton.isEnabled = true
            syncProgress.visibility = View.GONE
          }
        show(syncStatus, feedback)
        renderLastSync()
    }

    private suspend fun loadHistory() {
        nights = try { sleepSync.nights(ZoneId.systemDefault()) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { null }
        renderSleep()
    }

    private fun send(command: WatchCommand) {
        val sentAt = max(System.currentTimeMillis(), lastSentAt + 1)
        lastSentAt = sentAt
        pendingButton?.isEnabled = true
        pendingCommand = sentAt
        pendingAction = command
        pendingButton = pressed
        commandFailed = false
        timedOut = false
        localFeedback = null
        hideScheduledFor = null
        commandBar.removeCallbacks(hideCommand)
        commandBar.removeCallbacks(commandTimeout)
        commandBar.postDelayed(commandTimeout, Dashboard.COMMAND_TIMEOUT_MS)
        renderWatch()
        lifecycleScope.launch {
            try { commander.send(command, sentAt) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (pendingCommand == sentAt) commandFailed = true }
            renderWatch()
        }
    }

    private fun awaiting() = !commandFailed && Dashboard.awaiting(pendingCommand, status, timedOut)

    private fun shown(): WatchStatus? {
        val current = status ?: return null
        val action = pendingAction ?: return current
        return if (awaiting()) Dashboard.optimistic(current, action) else current
    }

    private fun renderWatch() {
        val current = shown()
        val now = System.currentTimeMillis()
        watchScore.text = current?.score?.takeIf { it >= 0 }?.toString() ?: "—"
        watchScore.setTextColor(Palette.band(Dashboard.scoreBand(current?.score)))
        watchRing.score = current?.score ?: -1
        val heart = current?.let { Dashboard.heart(it, now) }
        watchHeart.visibility = if (heart == null) View.GONE else View.VISIBLE
        watchHeart.text = heart?.text ?: ""
        heartStart.visibility = if (heart?.button == null) View.GONE else View.VISIBLE
        heart?.button?.let { heartStart.text = it }
        watchDetails.text = current?.let { Dashboard.watchDetails(it).joinToString("\n") }
            ?: "Abra o Energy Watch no relógio para enviar os dados."
        val why = current?.let { Dashboard.scoreWhy(it) }.orEmpty()
        watchWhy.visibility = if (why.isEmpty()) View.GONE else View.VISIBLE
        watchWhy.text = if (why.isEmpty()) "" else "Por que ${current?.score}?\n" + why.joinToString("\n")
        watchFresh.text = Dashboard.freshness(current?.updatedAt, now)
        scoreChart.points = current?.scoreLog ?: emptyList()
        val permissionsFeedback = Dashboard.watchPermissions(current)
        watchPermissions.visibility = if (permissionsFeedback == null) View.GONE else View.VISIBLE
        permissionsFeedback?.let { show(watchPermissions, it) }
        renderMonitoring()
        renderNap(now)
        renderAlarm()
        renderSleep()
        renderCommand()
    }

    private fun renderMonitoring() {
        val ui = Dashboard.monitoring(shown())
        show(monitorStatus, Feedback(ui.text, ui.tone))
        monitorButton.text = ui.button
    }

    private fun renderNap(now: Long) {
        val current = shown()
        val zone = ZoneId.systemDefault()
        napText.text = Dashboard.nap(current, now, zone)
        val active = Dashboard.napActive(current, now)
        napStart.visibility = if (active) View.GONE else View.VISIBLE
        napCancel.visibility = if (active) View.VISIBLE else View.GONE
        napEarly.text = "Acordar antes: " + if (current?.napEarly != false) "ligado" else "desligado"
        napReminder.text = "Lembrete: " + if (current?.napReminder == true) "ligado" else "desligado"
        fun minuteOf(at: Long) = Instant.ofEpochMilli(at).atZone(zone).let { it.hour * 60 + it.minute }
        napChart.show(current?.wakeMinute ?: 420, current?.bedMinute ?: 1395, minuteOf(now),
            current?.napMinute ?: -1, (current?.napLimit ?: 20) + 15,
            if (active) minuteOf(now) else -1, if (active) minuteOf(current!!.napDeadline) else -1)
    }

    private fun pickNapWake() {
        val wake = java.time.LocalTime.now().plusMinutes(((status?.napLimit ?: 20) + 15).toLong())
        TimePickerDialog(this, { _, h, m ->
            val chosen = java.time.LocalDate.now().atTime(h, m).atZone(ZoneId.systemDefault())
            val now = System.currentTimeMillis()
            val at = chosen.toInstant().toEpochMilli().let { if (it > now) it else chosen.plusDays(1).toInstant().toEpochMilli() }
            val command = WatchCommand.nap(at, now)
            if (command == null) flash(Feedback("✕ Escolha um horário nas próximas 3 horas", Tone.ERROR))
            else send(command)
        }, wake.hour, wake.minute, true).show()
    }

    private fun renderSleep() {
        val list = nights
        sleepChart.nights = list ?: emptyList()
        val goal = (status?.targetMinutes ?: 480) / 60f
        sleepChart.goalHours = goal
        sleepAverage.text = when {
            list == null -> "Autorize a leitura de sono para ver o histórico."
            else -> SleepRules.averageHours(list)?.let { "Média: ${Dashboard.hours(it)} · meta ${Dashboard.hours(goal)}" }
                ?: "Sem noites registradas nos últimos 7 dias."
        }
    }

    private fun renderLastSync() {
        val at = prefs.getLong("lastSync", 0)
        lastSync.text = if (at == 0L) "Nenhuma sincronização com sono ainda" else {
            val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
            "Última sincronização: ${Dashboard.clock(time.hour * 60 + time.minute)}"
        }
    }

    private fun renderAlarm() {
        val ui = Dashboard.alarm(shown())
        show(alarmStatus, ui.state)
        alarmToggle.text = ui.toggle
        alarmTime.text = ui.time
        alarmEarly.text = ui.early
        alarmWindow.visibility = if (ui.window == null) View.GONE else View.VISIBLE
        ui.window?.let { alarmWindow.text = it }
    }

    private fun flash(feedback: Feedback) {
        localFeedback = feedback
        hideScheduledFor = null
        renderCommand()
    }

    private fun renderCommand() {
        val waiting = awaiting()
        val local = localFeedback
        val feedback = local ?: if (commandFailed) Dashboard.commandFailed() else Dashboard.command(pendingCommand, status, timedOut)
        commandBar.visibility = if (feedback == null) View.GONE else View.VISIBLE
        commandProgress.visibility = if (waiting && local == null) View.VISIBLE else View.GONE
        pendingButton?.isEnabled = !waiting
        feedback?.let { show(commandStatus, it) }
        val key = if (local != null) LOCAL_FEEDBACK else pendingCommand
        val done = local != null || Dashboard.settled(pendingCommand, status, timedOut, commandFailed)
        if (key != null && done && hideScheduledFor != key) {
            hideScheduledFor = key
            commandBar.removeCallbacks(hideCommand)
            commandBar.postDelayed(hideCommand, Dashboard.COMMAND_FEEDBACK_MS)
        }
    }

    private fun show(view: TextView, feedback: Feedback) {
        val (fg, bg) = when (feedback.tone) {
            Tone.OK -> Palette.GOOD to Color.rgb(20, 50, 34)
            Tone.WARN -> Palette.WARM to Color.rgb(58, 42, 14)
            Tone.ERROR -> Color.rgb(255, 138, 128) to Color.rgb(66, 24, 24)
            Tone.NEUTRAL -> Color.rgb(200, 212, 224) to Palette.RAISED
        }
        view.text = feedback.text
        view.setTextColor(fg)
        view.background = rounded(bg, 12)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun text(size: Float, color: Int = Palette.TEXT, bold: Boolean = false, tag: String? = null) = TextView(this).apply {
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        this.tag = tag
    }

    private fun pill(tag: String) = text(14f, tag = tag).apply { setPadding(dp(12), dp(10), dp(12), dp(10)) }

    private fun button(title: String, tag: String? = null, action: () -> Unit) = Button(this).apply {
        text = title
        this.tag = tag
        isAllCaps = false
        textSize = 14f
        setTextColor(Palette.TEXT)
        background = rounded(Palette.RAISED, 22)
        minHeight = dp(48)
        stateListAnimator = null
        setOnClickListener { pressed = it; action() }
    }

    private fun primary(title: String, tag: String? = null, action: () -> Unit) =
        button(title, tag, action).apply { background = rounded(Palette.ACCENT, 22); setTextColor(Color.WHITE) }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        views.forEachIndexed { i, view ->
            addView(view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(8) })
        }
    }

    private fun page(name: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        tag = "page_$name"
        pages[name] = this
    }

    private fun select(name: String) {
        pages.forEach { (key, page) -> page.visibility = if (key == name) View.VISIBLE else View.GONE }
        tabs.forEach { (key, tab) ->
            tab.isSelected = key == name
            tab.setTextColor(if (key == name) Palette.ACCENT else Palette.MUTED)
            tab.background = if (key == name) rounded(Palette.RAISED, 16) else null
        }
        pageScroll.scrollTo(0, 0)
    }

    private fun tab(name: String, icon: String, label: String) = text(12f, Palette.MUTED, tag = "tab_$name").apply {
        text = "$icon\n$label"
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(8))
        setOnClickListener { select(name) }
        tabs[name] = this
    }

    private fun LinearLayout.card(title: String, build: LinearLayout.() -> Unit) {
        val card = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Palette.CARD, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(text(16f, bold = true).apply { text = title }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
            build()
        }
        addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
    }

    private fun LinearLayout.add(view: View, height: Int = WRAP_CONTENT, top: Int = 0) =
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { topMargin = dp(top) })

    private fun buildUi(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(22f, bold = true).apply { text = "Energy Watch" })
            addView(text(13f, Palette.MUTED).apply { text = "Companion do relógio" })
        }
        val today = page("today")
        val sleep = page("sleep")
        val nap = page("nap")
        val settings = page("settings")

        today.card("Relógio agora") {
            val scoreRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val dial = FrameLayout(this@MainActivity).apply {
                    watchRing = ScoreRingView(this@MainActivity).apply { tag = "watch_ring" }
                    addView(watchRing, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                    watchScore = text(34f, bold = true, tag = "watch_score").apply { text = "—"; gravity = Gravity.CENTER }
                    addView(watchScore, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                }
                addView(dial, LinearLayout.LayoutParams(dp(112), dp(112)))
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), 0, 0, 0)
                    addView(text(16f, bold = true).apply { text = "Energia estimada" })
                    addView(text(13f, Palette.MUTED).apply { text = "de 0 a 100" })
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            add(scoreRow)
            watchWhy = text(13f, Palette.MUTED, tag = "watch_why").apply { setLineSpacing(0f, 1.2f); visibility = View.GONE }
            add(watchWhy, top = 8)
            watchHeart = text(15f, bold = true, tag = "watch_heart")
            add(watchHeart, top = 8)
            heartStart = primary("Medir frequência cardíaca", "heart_start") { send(WatchCommand.Start) }.apply { visibility = View.GONE }
            add(heartStart, top = 8)
            watchDetails = text(14f, tag = "watch_details").apply { setLineSpacing(0f, 1.25f) }
            add(watchDetails, top = 8)
            watchFresh = text(12f, Palette.MUTED, tag = "watch_fresh")
            add(watchFresh, top = 8)
        }
        today.card("Como você está?") {
            add(row(*Feeling.entries.map { feeling ->
                button(feeling.label, "checkin_${feeling.name.lowercase()}") { send(WatchCommand.Checkin(feeling)) }
            }.toTypedArray()))
        }
        today.card("Energia hoje") {
            scoreChart = ScoreChartView(this@MainActivity).apply { tag = "score_chart" }
            add(scoreChart, dp(150))
        }

        sleep.card("Sono nos últimos 7 dias") {
            sleepChart = SleepChartView(this@MainActivity).apply { tag = "sleep_chart" }
            add(sleepChart, dp(160))
            sleepAverage = text(13f, Palette.MUTED, tag = "sleep_avg")
            add(sleepAverage, top = 8)
        }
        sleep.card("Sincronização") {
            syncProgress = ProgressBar(this@MainActivity).apply { isIndeterminate = true; visibility = View.GONE }
            syncButton = primary("Sincronizar agora", "sync") { lifecycleScope.launch { runSync(); loadHistory() } }
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(syncButton, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(syncProgress, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(12) })
            })
            syncStatus = pill("sync_status")
            add(syncStatus, top = 8)
            lastSync = text(12f, Palette.MUTED, tag = "last_sync")
            add(lastSync, top = 6)
        }

        nap.card("Soneca") {
            napChart = NapChartView(this@MainActivity).apply { tag = "nap_chart" }
            add(napChart, dp(110))
            napText = text(14f, tag = "nap").apply { setLineSpacing(0f, 1.25f) }
            add(napText, top = 8)
            napStart = primary("Iniciar soneca no relógio", "nap_start") { pickNapWake() }
            add(napStart, top = 8)
            napCancel = button("Cancelar soneca", "nap_cancel") { send(WatchCommand.NapStop) }.apply { visibility = View.GONE }
            add(napCancel, top = 8)
            napEarly = button("", "nap_early") { send(WatchCommand.Settings(napEarly = !(shown()?.napEarly ?: true))) }
            napReminder = button("", "nap_reminder") { send(WatchCommand.Settings(napReminder = !(shown()?.napReminder ?: false))) }
            add(row(napEarly, napReminder), top = 8)
            add(text(12f, Palette.MUTED).apply {
                text = "O relógio acompanha o início do sono pelo movimento do pulso e pela frequência cardíaca. Com \"Acordar antes\" ligado, ele toca ao atingir o limite de sono ou num momento de sono leve, nunca depois do horário escolhido."
            }, top = 8)
        }
        nap.card("Despertador") {
            alarmStatus = pill("alarm_status")
            add(alarmStatus)
            alarmToggle = button("Ligar", "alarm_toggle") { send(WatchCommand.alarmOn(shown()?.alarmOn != true)) }
            alarmTime = button("Horário", "alarm_time") { pickAlarmTime() }
            add(row(alarmTime, alarmToggle), top = 8)
            alarmEarly = button("", "alarm_early") {
                send(WatchCommand.alarmEarly((shown()?.alarmWindow ?: WatchCommand.DEFAULT_ALARM_WINDOW) == WatchCommand.EXACT_ALARM))
            }
            add(alarmEarly, top = 8)
            alarmWindow = button("", "alarm_window") { pickAlarmWindow() }
            add(alarmWindow, top = 8)
            add(text(12f, Palette.MUTED).apply {
                text = "O relógio toca no horário escolhido. Com \"Acordar antes\" ligado, ele acompanha o movimento e a frequência cardíaca na janela antes do horário e toca num momento de sono leve, nunca depois do horário. Esse horário também é o seu horário de acordar nas estimativas."
            }, top = 8)
        }

        settings.card("Permissões") {
            permissionText = pill("permission_text")
            add(permissionText)
            authorize = primary("Autorizar sono e sincronização automática", "authorize") {
                if (!source.available()) show(permissionText, Dashboard.permission(SleepRules.PermissionState.UNAVAILABLE).let { Feedback(it.text, it.tone) })
                else requestPermissions()
            }
            add(authorize, top = 8)
            watchPermissions = pill("watch_permissions").apply { visibility = View.GONE }
            add(watchPermissions, top = 8)
        }
        settings.card("Monitoramento") {
            monitorStatus = pill("monitor_status")
            add(monitorStatus)
            monitorButton = primary("Iniciar", "monitor") { send(Dashboard.monitoring(status).command) }
            add(monitorButton, top = 8)
        }
        settings.card("Ajustes") {
            add(row(
                button("Meta de sono", "goal") {
                    number("Meta de sono em horas (6–10)", "%.1f".format((status?.targetMinutes ?: 480) / 60f), 6f, 10f) { WatchCommand.sleepGoal(it) }
                },
                button("FC repouso", "resting") {
                    number("FC em repouso (40–100)", (status?.resting ?: 65f).roundToInt().toString(), 40f, 100f) { WatchCommand.restingHeartRate(it) }
                }
            ))
            add(button("Privacidade", "privacy") { startActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) }, top = 8)
        }
        settings.add(text(12f, Palette.MUTED).apply {
            text = "No Samsung Health, permita compartilhar sono com o Health Connect. Instale também Energy Watch no relógio. Ambos precisam da mesma assinatura. A sincronização automática é periódica e depende da permissão de leitura em segundo plano. Se indisponível, abra este app para sincronizar. Estimativas experimentais, sem diagnóstico."
        }, top = 4)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            pages.values.forEach { addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        }
        pageScroll = ScrollView(this).apply { addView(content) }
        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Palette.CARD)
            listOf(tab("today", "⚡", "Hoje"), tab("sleep", "🌙", "Sono"), tab("nap", "😴", "Soneca"), tab("settings", "⚙", "Ajustes"))
                .forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(4); marginEnd = dp(4) }) }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.BACKGROUND)
            addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(pageScroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            commandProgress = ProgressBar(this@MainActivity).apply { isIndeterminate = true; tag = "command_progress"; visibility = View.GONE }
            commandStatus = pill("command_status")
            commandBar = LinearLayout(this@MainActivity).apply {
                tag = "command_bar"
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                visibility = View.GONE
                addView(commandStatus, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(commandProgress, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(12) })
            }
            addView(commandBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(tabBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            header.setPadding(dp(20) + bars.left, bars.top + dp(16), dp(20) + bars.right, dp(12))
            content.setPadding(dp(16) + bars.left, dp(4), dp(16) + bars.right, dp(16))
            commandBar.setPadding(dp(16) + bars.left, dp(8), dp(16) + bars.right, dp(8))
            tabBar.setPadding(dp(8) + bars.left, dp(6), dp(8) + bars.right, dp(6) + bars.bottom)
            insets
        }
        header.setPadding(dp(20), dp(40), dp(20), dp(12))
        content.setPadding(dp(16), dp(4), dp(16), dp(16))
        commandBar.setPadding(dp(16), dp(8), dp(16), dp(8))
        tabBar.setPadding(dp(8), dp(6), dp(8), dp(6))
        select("today")
        renderWatch()
        renderLastSync()
        return root
    }

    private fun pickAlarmWindow() {
        AlertDialog.Builder(this).setTitle("Acordar até quanto tempo antes")
            .setItems(WatchCommand.ALARM_WINDOWS.map { "Janela de $it min" }.toTypedArray()) { _, which ->
                WatchCommand.alarmWindow(WatchCommand.ALARM_WINDOWS[which])?.let(::send)
            }.show()
    }

    private fun pickAlarmTime() {
        val minute = shown()?.wakeMinute ?: 420
        TimePickerDialog(this, { _, h, m -> send(WatchCommand.alarmTime(h, m)) }, minute / 60, minute % 60, true).show()
    }

    private fun number(title: String, initial: String, min: Float, max: Float, command: (Float) -> WatchCommand?) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(initial)
        }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("Enviar", null).setNegativeButton("Cancelar", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val built = input.text.toString().replace(',', '.').toFloatOrNull()?.let(command)
                if (built == null) input.error = "Informe um valor de ${min.roundToInt()} a ${max.roundToInt()}"
                else { send(built); dialog.dismiss() }
            }
        }
        dialog.show()
    }
}

private const val LOCAL_FEEDBACK = -1L

class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            setBackgroundColor(Palette.BACKGROUND)
            setTextColor(Palette.TEXT)
            setLineSpacing(0f, 1.25f)
            setPadding(32, 48, 32, 32)
            text = "Privacidade\n\nEnergy Watch lê apenas sono do Samsung Health, via Health Connect, para estimar energia. Envia duração e horário de despertar ao seu relógio pareado pelo Wear OS. O relógio devolve ao celular a estimativa, a frequência cardíaca recente e os ajustes, também apenas pelo Wear OS. Sem servidor próprio, publicidade ou analytics. Os registros originais permanecem no Health Connect. Revogue a permissão em Health Connect para interromper a leitura. Use Apagar dados no relógio para limpar os dados locais. Para impedir novos envios, revogue a permissão e desinstale o companion. Estimativas experimentais, sem diagnóstico."
        })
    }
}
