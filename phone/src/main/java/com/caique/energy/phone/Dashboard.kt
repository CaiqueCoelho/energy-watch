package com.caique.energy.phone

import android.content.Context
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

enum class Tone { OK, WARN, ERROR, NEUTRAL }

enum class ScoreBand { UNKNOWN, LOW, MID, HIGH }

data class Feedback(val text: String, val tone: Tone)

data class PermissionUi(val text: String, val tone: Tone, val button: String?)

data class HeartUi(val text: String, val button: String?)

data class AlarmUi(val state: Feedback, val toggle: String, val time: String, val early: String, val window: String?)

data class MonitoringUi(val text: String, val tone: Tone, val button: String, val command: WatchCommand)

data class WatchStatus(
    val updatedAt: Long,
    val score: Int = -1,
    val bpm: Float? = null,
    val sample: Long = 0,
    val load: Float = 0f,
    val running: Boolean = false,
    val sensorActive: Boolean = false,
    val autoSleep: Boolean = false,
    val sleep: Float? = null,
    val wake: Long = 0,
    val wakeMinute: Int = 420,
    val targetMinutes: Int = 480,
    val bedMinute: Int = 1380,
    val resting: Float = 65f,
    val scoreLog: List<Pair<Int, Int>> = emptyList(),
    val commandAt: Long = 0,
    val commandResult: String = "",
    val sensorsGranted: Boolean? = null,
    val notificationsGranted: Boolean? = null,
    val forecastMinute: Int = -1,
    val alarmOn: Boolean = false,
    val alarmWindow: Int = 30,
    val alarmNext: Long = 0,
    val restingSource: String = "default",
    val debt: Float = 0f,
    val pauses: List<Int> = emptyList(),
    val sleepSource: String? = null,
    val paused: Boolean = false,
    val napMinute: Int = -1,
    val napLimit: Int = 20,
    val napFull: Boolean = false,
    val napDeadline: Long = 0,
    val napAsleepAt: Long = 0,
    val napEarly: Boolean = true,
    val napReminder: Boolean = false,
    val napBoost: Int = 0,
    val napSlept: Int = 0,
    val factors: List<Int> = emptyList()
) {
    companion object {
        const val PATH = "/energy/status"

        fun parse(map: Map<String, Any?>): WatchStatus? {
            val updatedAt = (map["updatedAt"] as? Number)?.toLong() ?: return null
            fun int(key: String, default: Int) = (map[key] as? Number)?.toInt() ?: default
            fun long(key: String) = (map[key] as? Number)?.toLong() ?: 0L
            fun float(key: String) = (map[key] as? Number)?.toFloat()
            fun bool(key: String) = map[key] as? Boolean ?: false
            return WatchStatus(
                updatedAt = updatedAt,
                score = int("score", -1),
                bpm = float("bpm"),
                sample = long("sample"),
                load = float("load") ?: 0f,
                running = bool("running"),
                sensorActive = bool("sensorActive"),
                autoSleep = bool("autoSleep"),
                sleep = float("sleep"),
                wake = long("wake"),
                wakeMinute = int("wakeMinute", 420),
                targetMinutes = int("targetMinutes", 480),
                bedMinute = int("bedMinute", 1380),
                resting = float("resting") ?: 65f,
                scoreLog = Dashboard.parseScoreLog(map["scoreLog"] as? String ?: ""),
                commandAt = long("commandAt"),
                commandResult = map["commandResult"] as? String ?: "",
                sensorsGranted = map["sensorsGranted"] as? Boolean,
                notificationsGranted = map["notificationsGranted"] as? Boolean,
                forecastMinute = int("forecastMinute", -1),
                alarmOn = bool("alarmOn"),
                alarmWindow = int("alarmWindow", 30),
                alarmNext = long("alarmNext"),
                restingSource = map["restingSource"] as? String ?: "default",
                debt = float("debt") ?: 0f,
                pauses = (map["pauses"] as? String).orEmpty().split(",").filter { it.isNotEmpty() }
                    .map { it.toIntOrNull() ?: return@map null }.let { all -> if (null in all) emptyList() else all.filterNotNull() },
                sleepSource = map["sleepSource"] as? String,
                paused = bool("paused"),
                napMinute = int("napMinute", -1),
                napLimit = int("napLimit", 20),
                napFull = bool("napFull"),
                napDeadline = long("napDeadline"),
                napAsleepAt = long("napAsleepAt"),
                napEarly = map["napEarly"] as? Boolean ?: true,
                napReminder = bool("napReminder"),
                napBoost = int("napBoost", 0),
                napSlept = int("napSlept", 0),
                factors = (map["factors"] as? String).orEmpty().split(",").filter { it.isNotEmpty() }
                    .map { it.toIntOrNull() ?: return@map null }.let { all -> if (null in all || all.size != 8) emptyList() else all.filterNotNull() }
            )
        }
    }
}

enum class Feeling(val label: String, val value: Int) { ENERGY("Com energia", 8), NORMAL("Normal", 0), TIRED("Cansado", -12) }

sealed class WatchCommand(private val action: String) {
    data object Start : WatchCommand("start")
    data object Stop : WatchCommand("stop")
    data object NapStop : WatchCommand("napStop")
    data class Checkin(val feeling: Feeling) : WatchCommand("checkin")
    data class Nap(val wakeAt: Long) : WatchCommand("nap")
    data class Settings(
        val wakeMinute: Int? = null, val targetMinutes: Int? = null, val resting: Float? = null,
        val alarmOn: Boolean? = null, val alarmWindow: Int? = null,
        val napEarly: Boolean? = null, val napReminder: Boolean? = null
    ) : WatchCommand("settings")

    fun fields(): Map<String, Any> = buildMap {
        put("action", action)
        when (val command = this@WatchCommand) {
            is Checkin -> put("checkin", command.feeling.value)
            is Nap -> put("napWake", command.wakeAt)
            is Settings -> {
                command.wakeMinute?.let { put("wakeMinute", it) }
                command.targetMinutes?.let { put("targetMinutes", it) }
                command.resting?.let { put("resting", it) }
                command.alarmOn?.let { put("alarmOn", it) }
                command.alarmWindow?.let { put("alarmWindow", it) }
                command.napEarly?.let { put("napEarly", it) }
                command.napReminder?.let { put("napReminder", it) }
            }
            else -> Unit
        }
    }

    companion object {
        const val PATH = "/energy/command"

        fun wakeTime(hour: Int, minute: Int) = Settings(wakeMinute = hour * 60 + minute)
        fun alarmTime(hour: Int, minute: Int) = Settings(wakeMinute = hour * 60 + minute, alarmOn = true)
        fun alarmOn(on: Boolean) = Settings(alarmOn = on)
        fun alarmEarly(on: Boolean) = Settings(alarmWindow = if (on) DEFAULT_ALARM_WINDOW else EXACT_ALARM)
        fun alarmWindow(window: Int): Settings? = if (window in ALARM_WINDOWS) Settings(alarmWindow = window) else null
        fun sleepGoal(hours: Float): Settings? =
            if (hours.isFinite() && hours in 6f..10f) Settings(targetMinutes = (hours * 60).roundToInt()) else null
        val ALARM_WINDOWS = listOf(15, 30, 45)
        const val EXACT_ALARM = 0
        const val DEFAULT_ALARM_WINDOW = 30
        private const val NAP_MAX_AHEAD_MS = 3 * 3_600_000L
        fun smartAlarm(window: Int?): Settings? = when (window) {
            null -> Settings(alarmOn = false)
            EXACT_ALARM, in ALARM_WINDOWS -> Settings(alarmOn = true, alarmWindow = window)
            else -> null
        }
        fun nap(wakeAt: Long, now: Long): Nap? = if (wakeAt > now && wakeAt - now <= NAP_MAX_AHEAD_MS) Nap(wakeAt) else null
        fun restingHeartRate(bpm: Float): Settings? =
            if (bpm.isFinite() && bpm in 40f..100f) Settings(resting = bpm) else null
    }
}

interface WatchCommander {
    suspend fun send(command: WatchCommand, sentAt: Long)
}

interface WatchStatusFeed {
    fun start(onStatus: (WatchStatus) -> Unit)
    fun stop()
}

object Dashboard {
    fun parseScoreLog(log: String): List<Pair<Int, Int>> = log.split(",").mapNotNull { entry ->
        val parts = entry.split(":")
        if (parts.size != 2) return@mapNotNull null
        val minute = parts[0].toIntOrNull() ?: return@mapNotNull null
        val score = parts[1].toIntOrNull() ?: return@mapNotNull null
        minute to score
    }

    fun freshness(updatedAt: Long?, now: Long): String {
        if (updatedAt == null) return "Sem dados do relógio"
        val minutes = (now - updatedAt).coerceAtLeast(0) / 60_000
        return when {
            minutes < 1 -> "Atualizado agora"
            minutes < 60 -> "Atualizado há $minutes min"
            else -> "Atualizado há ${minutes / 60} h"
        }
    }

    fun hours(value: Float): String {
        val total = (value * 60).roundToInt()
        return String.format(Locale.ROOT, "%dh%02d", total / 60, total % 60)
    }

    fun clock(minuteOfDay: Int): String = String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

    internal fun permission(state: SleepRules.PermissionState): PermissionUi = when (state) {
        SleepRules.PermissionState.ALL ->
            PermissionUi("✓ Permissões concedidas. A sincronização automática está ativa.", Tone.OK, null)
        SleepRules.PermissionState.SLEEP_ONLY ->
            PermissionUi("Leitura de sono autorizada. Falta a leitura em segundo plano para sincronizar sozinho.", Tone.WARN, "Autorizar leitura em segundo plano")
        SleepRules.PermissionState.NO_BACKGROUND ->
            PermissionUi("Este celular não permite ler o sono em segundo plano. Abra o app de manhã ou use a detecção de sono do relógio.", Tone.WARN, null)
        SleepRules.PermissionState.MISSING ->
            PermissionUi("Autorize a leitura de sono do Health Connect.", Tone.ERROR, "Autorizar sono e sincronização automática")
        SleepRules.PermissionState.UNAVAILABLE ->
            PermissionUi("Instale ou atualize o Health Connect no celular.", Tone.ERROR, null)
    }

    private const val FRESH_MS = 15 * 60_000L

    fun heart(status: WatchStatus, now: Long): HeartUi {
        val age = (now - status.sample).coerceAtLeast(0)
        val reading = status.bpm?.let { "♥ ${it.roundToInt()} bpm · há ${age / 60_000} min" }
        return when {
            !status.running -> HeartUi(reading?.let { "$it (monitoramento parado)" } ?: "♥ Sem leitura: o monitoramento está parado", "Medir frequência cardíaca")
            !status.sensorActive -> HeartUi("♥ Sensor cardíaco indisponível no relógio", null)
            reading == null -> HeartUi("♥ Monitoramento ativo, aguardando a primeira leitura", null)
            age > FRESH_MS -> HeartUi("$reading (leitura atrasada)", null)
            else -> HeartUi(reading, null)
        }
    }

    fun watchDetails(status: WatchStatus): List<String> = listOfNotNull(
        "Carga de hoje: ${String.format(Locale.ROOT, "%.1f", status.load)} de 25",
        if (status.running) "Monitoramento ativo" else "Monitoramento parado",
        status.sleep?.let { "Sono: ${hours(it)} (${when { status.sleepSource == "watch" -> "relógio"; status.autoSleep -> "automático"; else -> "manual" }})" } ?: "Sono pendente",
        "Meta de deitar: ${clock(status.bedMinute)}" + if (status.debt >= 0.05f) " (dívida de sono ${hours(status.debt)})" else "",
        when {
            status.forecastMinute >= 0 -> "Cansaço previsto por volta de ${clock(status.forecastMinute)}"
            status.score >= 0 -> "Sem queda forte prevista até deitar"
            else -> null
        },
        when {
            status.pauses.isNotEmpty() -> "Pausas sugeridas: " + status.pauses.joinToString(" · ") { clock(it) }
            status.score >= 0 -> "Sem pausa sugerida até deitar"
            else -> null
        },
        "FC em repouso: ${status.resting.roundToInt()} bpm (${when (status.restingSource) { "learned" -> "aprendida"; "manual" -> "ajustada"; else -> "padrão" }})",
        when {
            !status.alarmOn -> "Despertador desligado"
            status.alarmWindow == WatchCommand.EXACT_ALARM -> "Despertador: ${clock(status.wakeMinute)}, sem antecipar"
            else -> "Despertador: ${clock(Math.floorMod(status.wakeMinute - status.alarmWindow, 1440))}–${clock(status.wakeMinute)}, no sono leve"
        }
    )

    private const val BASE = 55

    fun scoreWhy(status: WatchStatus): List<String> {
        if (status.score < 0 || status.factors.size != 8) return emptyList()
        val awake = Math.max(0L, status.updatedAt - status.wake) / 3_600_000f
        val lines = mutableListOf("$BASE base")
        status.factors.withIndex().filter { it.value != 0 }.sortedByDescending { Math.abs(it.value) }.forEach { (i, value) ->
            val label = when (i) {
                0 -> "sono (${hours(status.sleep ?: 0f)})"
                1 -> "tempo acordado (${hours(awake)})"
                2 -> "esforço (frequência cardíaca)"
                3 -> "você disse: " + if (value > 0) "com energia" else "cansado"
                4 -> if (value < 0) "queda da tarde" else "energia do fim do dia"
                5 -> "dívida de sono"
                6 -> "ajuste pelos seus check-ins"
                else -> "soneca de hoje"
            }
            lines += (if (value > 0) "+" else "") + "$value $label"
        }
        if (BASE + status.factors.sum() != status.score) lines += "(limitado a ${status.score})"
        return lines
    }

    fun monitoring(status: WatchStatus?): MonitoringUi = when {
        status == null -> MonitoringUi("Sem dados do relógio", Tone.NEUTRAL, "Iniciar", WatchCommand.Start)
        status.running -> MonitoringUi("✓ Monitoramento automático ligado", Tone.OK, "Pausar", WatchCommand.Stop)
        status.paused -> MonitoringUi("Pausado por você", Tone.WARN, "Retomar", WatchCommand.Start)
        else -> MonitoringUi("Parado: abra o Energy Watch no relógio", Tone.WARN, "Iniciar", WatchCommand.Start)
    }

    private const val FALL_ASLEEP_MINUTES = 15

    fun napActive(status: WatchStatus?, now: Long) = status != null && status.napDeadline > now

    fun nap(status: WatchStatus?, now: Long, zone: ZoneId): String {
        if (status == null) return "Abra o Energy Watch no relógio para ver a soneca sugerida."
        val lines = mutableListOf<String>()
        if (napActive(status, now)) {
            val end = java.time.Instant.ofEpochMilli(status.napDeadline).atZone(zone)
            val until = "acorda até ${clock(end.hour * 60 + end.minute)}"
            lines += if (status.napAsleepAt > 0) "Dormindo há ${(now - status.napAsleepAt).coerceAtLeast(0) / 60_000} min · $until"
                else "Adormecendo… $until"
        } else if (status.napMinute < 0) {
            lines += "Sem soneca sugerida até deitar"
        } else {
            val inBed = status.napLimit + FALL_ASLEEP_MINUTES
            lines += "Melhor horário: ${clock(status.napMinute)}"
            lines += (if (status.napFull) "Ciclo completo: até " else "Limite: ") + "${status.napLimit} min de sono ($inBed min deitado)"
        }
        if (status.napSlept > 0) lines += "Soneca de hoje: ${status.napSlept} min" + if (status.napBoost > 0) " (+${status.napBoost} na energia)" else ""
        return lines.joinToString("\n")
    }

    fun watchPermissions(status: WatchStatus?): Feedback? {
        val sensors = status?.sensorsGranted ?: return null
        val notifications = status.notificationsGranted ?: return null
        if (sensors && notifications) return Feedback("✓ Relógio: sensores e notificações permitidos", Tone.OK)
        val missing = when {
            !sensors && !notifications -> "sensores cardíacos e notificações (sem leitura cardíaca e sem alertas)"
            !sensors -> "sensores cardíacos (sem leitura cardíaca)"
            else -> "notificações (sem alertas)"
        }
        return Feedback("⚠ Relógio: falta permitir $missing. Abra o Energy Watch no relógio e toque em Permitir.", Tone.WARN)
    }

    fun syncing() = Feedback("Sincronizando…", Tone.NEUTRAL)

    fun syncFailed() = Feedback("✕ Falha ao sincronizar. Verifique o Health Connect e tente de novo.", Tone.ERROR)

    fun sync(result: SyncResult, zone: ZoneId): Feedback = when (result) {
        is SyncResult.Sent -> {
            val wake = result.wake.atZone(zone)
            Feedback("✓ Sono enviado ao relógio: ${hours(result.hours)}, acordou às ${clock(wake.hour * 60 + wake.minute)}", Tone.OK)
        }
        SyncResult.Waiting -> Feedback("Nenhuma noite recente no Samsung Health. O relógio foi avisado.", Tone.WARN)
        SyncResult.NeedsPermission -> Feedback("✕ Autorize a leitura de sono para sincronizar.", Tone.ERROR)
        SyncResult.NeedsBackground -> Feedback("Autorize a leitura em segundo plano.", Tone.WARN)
        SyncResult.Unavailable -> Feedback("✕ Instale ou atualize o Health Connect.", Tone.ERROR)
    }

    const val COMMAND_TIMEOUT_MS = 20_000L
    const val COMMAND_FEEDBACK_MS = 4_000L

    fun settled(sentAt: Long?, status: WatchStatus?, timedOut: Boolean, failed: Boolean) =
        sentAt != null && (failed || timedOut || confirmed(sentAt, status))

    fun scoreBand(score: Int?): ScoreBand = when {
        score == null || score < 0 -> ScoreBand.UNKNOWN
        score < 30 -> ScoreBand.LOW
        score < 60 -> ScoreBand.MID
        else -> ScoreBand.HIGH
    }

    fun confirmed(sentAt: Long?, status: WatchStatus?) = sentAt != null && status?.commandAt == sentAt

    fun awaiting(sentAt: Long?, status: WatchStatus?, timedOut: Boolean) = sentAt != null && !confirmed(sentAt, status) && !timedOut

    fun command(sentAt: Long?, status: WatchStatus?, timedOut: Boolean = false): Feedback? {
        if (sentAt == null) return null
        if (!confirmed(sentAt, status)) return if (!timedOut) Feedback("Enviado. Aguardando o relógio…", Tone.NEUTRAL)
            else Feedback("O relógio ainda não respondeu. O comando é aplicado quando ele reconectar.", Tone.WARN)
        status!!
        return when (status.commandResult) {
            "ok" -> Feedback("✓ O relógio confirmou", Tone.OK)
            "needs_tap" -> Feedback("Toque na notificação do relógio para iniciar", Tone.WARN)
            else -> Feedback("✕ O relógio recusou o comando", Tone.ERROR)
        }
    }

    fun optimistic(status: WatchStatus, command: WatchCommand): WatchStatus = when (command) {
        is WatchCommand.Settings -> status.copy(
            wakeMinute = command.wakeMinute ?: status.wakeMinute,
            targetMinutes = command.targetMinutes ?: status.targetMinutes,
            resting = command.resting ?: status.resting,
            alarmOn = command.alarmOn ?: status.alarmOn,
            alarmWindow = command.alarmWindow ?: status.alarmWindow,
            napEarly = command.napEarly ?: status.napEarly,
            napReminder = command.napReminder ?: status.napReminder
        )
        WatchCommand.Start -> status.copy(running = true, paused = false)
        WatchCommand.Stop -> status.copy(running = false, paused = true)
        WatchCommand.NapStop -> status.copy(napDeadline = 0, napAsleepAt = 0)
        is WatchCommand.Nap -> status.copy(napDeadline = command.wakeAt, napAsleepAt = 0)
        is WatchCommand.Checkin -> status
    }

    fun alarm(status: WatchStatus?): AlarmUi {
        val wake = status?.wakeMinute ?: 420
        val window = status?.alarmWindow ?: WatchCommand.DEFAULT_ALARM_WINDOW
        val early = window != WatchCommand.EXACT_ALARM
        val state = when {
            status == null -> Feedback("Sem dados do relógio", Tone.NEUTRAL)
            !status.alarmOn -> Feedback("Despertador desligado", Tone.NEUTRAL)
            early -> Feedback("⏰ Toca entre ${clock(Math.floorMod(wake - window, 1440))} e ${clock(wake)}, num momento de sono leve", Tone.OK)
            else -> Feedback("⏰ Toca às ${clock(wake)}", Tone.OK)
        }
        return AlarmUi(state, if (status?.alarmOn == true) "Desligar" else "Ligar", "Horário: ${clock(wake)}",
            "Acordar antes no sono leve: " + if (early) "ligado" else "desligado", if (early) "Janela: $window min" else null)
    }

    fun commandFailed() = Feedback("✕ Não foi possível enviar ao relógio", Tone.ERROR)
}

class DataLayerCommander(private val context: Context) : WatchCommander {
    override suspend fun send(command: WatchCommand, sentAt: Long) {
        val request = PutDataMapRequest.create(WatchCommand.PATH)
        request.dataMap.putLong("sentAt", sentAt)
        command.fields().forEach { (key, value) ->
            when (value) {
                is String -> request.dataMap.putString(key, value)
                is Int -> request.dataMap.putInt(key, value)
                is Long -> request.dataMap.putLong(key, value)
                is Float -> request.dataMap.putFloat(key, value)
                is Boolean -> request.dataMap.putBoolean(key, value)
            }
        }
        Wearable.getDataClient(context).putDataItem(request.asPutDataRequest().setUrgent()).await()
    }
}

class DataLayerStatusFeed(context: Context) : WatchStatusFeed {
    private val client = Wearable.getDataClient(context)
    private var listener: DataClient.OnDataChangedListener? = null

    private fun DataMap.toMap(): Map<String, Any?> = keySet().associateWith { get<Any?>(it) }

    override fun start(onStatus: (WatchStatus) -> Unit) {
        stop()
        client.dataItems.addOnSuccessListener { items ->
            try {
                items.filter { it.uri.path == WatchStatus.PATH }
                    .mapNotNull { WatchStatus.parse(DataMapItem.fromDataItem(it).dataMap.toMap()) }
                    .maxByOrNull { it.updatedAt }?.let(onStatus)
            } finally { items.release() }
        }
        val changes = DataClient.OnDataChangedListener { events ->
            events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WatchStatus.PATH }
                .mapNotNull { WatchStatus.parse(DataMapItem.fromDataItem(it.dataItem).dataMap.toMap()) }
                .forEach(onStatus)
        }
        listener = changes
        client.addListener(changes)
    }

    override fun stop() {
        listener?.let { client.removeListener(it) }
        listener = null
    }
}

interface CompanionDeps {
    fun source(context: Context): SleepSource
    fun publisher(context: Context): WatchPublisher
    fun commander(context: Context): WatchCommander
    fun statusFeed(context: Context): WatchStatusFeed
    fun backgroundSupported(context: Context): Boolean
    fun schedule(context: Context)
}

object RealDeps : CompanionDeps {
    override fun source(context: Context) = HealthConnectSleepSource(context)
    override fun publisher(context: Context) = DataLayerPublisher(context)
    override fun commander(context: Context) = DataLayerCommander(context)
    override fun statusFeed(context: Context) = DataLayerStatusFeed(context)
    override fun backgroundSupported(context: Context) = SleepSync.backgroundAvailable(context)
    override fun schedule(context: Context) = SleepSync.schedule(context)
}

object AppDeps {
    @Volatile var current: CompanionDeps = RealDeps
}
