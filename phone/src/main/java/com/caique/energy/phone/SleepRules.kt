package com.caique.energy.phone

import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal object SleepRules {
    const val BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    val MIN_SESSION: Duration = Duration.ofMinutes(90)
    val MAX_AGE: Duration = Duration.ofHours(24)
    val AWAKE_STAGES = setOf(
        SleepSessionRecord.STAGE_TYPE_AWAKE,
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED
    )

    enum class PermissionOutcome { OK, INVALIDATE, SKIP_BACKGROUND }
    enum class PermissionState { UNAVAILABLE, MISSING, SLEEP_ONLY, NO_BACKGROUND, ALL }

    data class Night(val date: LocalDate, val hours: Float?)

    fun permissionState(available: Boolean, granted: Set<String>, sleepPermission: String, backgroundSupported: Boolean): PermissionState =
        when {
            !available -> PermissionState.UNAVAILABLE
            sleepPermission !in granted -> PermissionState.MISSING
            !backgroundSupported -> PermissionState.NO_BACKGROUND
            BACKGROUND !in granted -> PermissionState.SLEEP_ONLY
            else -> PermissionState.ALL
        }

    fun <T> nightlySleep(
        sessions: List<T>, today: LocalDate, zone: ZoneId, days: Int,
        start: (T) -> Instant, end: (T) -> Instant, awake: (T) -> List<Pair<Instant, Instant>>
    ): List<Night> {
        val byDate = sessions.filter { Duration.between(start(it), end(it)) >= MIN_SESSION }
            .groupBy { end(it).atZone(zone).toLocalDate() }
        return (days - 1 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            val main = byDate[date]?.maxByOrNull { Duration.between(start(it), end(it)) }
            Night(date, main?.let { asleepMillis(start(it), end(it), awake(it)) / 3_600_000f })
        }
    }

    fun averageHours(nights: List<Night>): Float? =
        nights.mapNotNull { it.hours }.takeIf { it.isNotEmpty() }?.average()?.toFloat()

    fun permissionOutcome(granted: Set<String>, sleepPermission: String, background: Boolean): PermissionOutcome =
        when {
            sleepPermission !in granted -> PermissionOutcome.INVALIDATE
            background && BACKGROUND !in granted -> PermissionOutcome.SKIP_BACKGROUND
            else -> PermissionOutcome.OK
        }

    fun <T> latestMainSession(sessions: List<T>, now: Instant, start: (T) -> Instant, end: (T) -> Instant): T? =
        sessions.filter {
            !end(it).isAfter(now) && end(it).isAfter(now.minus(MAX_AGE)) &&
                Duration.between(start(it), end(it)) >= MIN_SESSION
        }.maxByOrNull(end)

    fun asleepMillis(start: Instant, end: Instant, awake: List<Pair<Instant, Instant>>): Long {
        val total = Duration.between(start, end).toMillis()
        var awakeMillis = 0L
        var coveredUntil = start
        awake.map { maxOf(it.first, start) to minOf(it.second, end) }
            .filter { it.first < it.second }
            .sortedBy { it.first }
            .forEach { (from, to) ->
                val effectiveFrom = maxOf(from, coveredUntil)
                if (to > effectiveFrom) {
                    awakeMillis += Duration.between(effectiveFrom, to).toMillis()
                    coveredUntil = to
                }
            }
        return (total - awakeMillis).coerceIn(0L, total)
    }
}
