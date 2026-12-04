package com.caique.energy.phone

import androidx.health.connect.client.records.SleepSessionRecord
import com.caique.energy.phone.SleepRules.PermissionOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class SleepRulesTest {
    private data class Session(val start: Instant, val end: Instant)

    private val now = Instant.parse("2025-01-02T12:00:00Z")
    private val sleepPermission = "android.permission.health.READ_SLEEP"

    private fun latest(vararg sessions: Session) =
        SleepRules.latestMainSession(sessions.toList(), now, { it.start }, { it.end })

    private fun hoursAgo(h: Long) = now.minus(Duration.ofHours(h))
    private fun at(time: String) = Instant.parse("2025-01-02T$time:00Z")

    @Test
    fun sleepHoursWithoutStagesIsSessionDuration() {
        assertEquals(8 * 3_600_000L, SleepRules.asleepMillis(Instant.parse("2025-01-01T23:00:00Z"), at("07:00"), emptyList()))
    }

    @Test
    fun awakeStageIsSubtracted() {
        val asleep = SleepRules.asleepMillis(Instant.parse("2025-01-01T23:00:00Z"), at("07:00"), listOf(at("02:00") to at("03:00")))
        assertEquals(7 * 3_600_000L, asleep)
    }

    @Test
    fun overlappingAwakeStagesAreCountedOnce() {
        val asleep = SleepRules.asleepMillis(at("00:00"), at("08:00"), listOf(at("02:00") to at("04:00"), at("03:00") to at("05:00")))
        assertEquals(5 * 3_600_000L, asleep)
    }

    @Test
    fun awakeStagesOutsideTheSessionAreClipped() {
        val asleep = SleepRules.asleepMillis(at("00:00"), at("08:00"), listOf(Instant.parse("2025-01-01T23:00:00Z") to at("01:00"), at("07:30") to at("09:00")))
        assertEquals((6 * 60 + 30) * 60_000L, asleep)
    }

    @Test
    fun awakeCoveringWholeSessionGivesZero() {
        assertEquals(0L, SleepRules.asleepMillis(at("00:00"), at("02:00"), listOf(at("00:00") to at("02:00"), at("00:00") to at("02:00"))))
    }

    @Test
    fun awakeStageTypesIncludeAwakeInBedButNotSleeping() {
        assertTrue(SleepSessionRecord.STAGE_TYPE_AWAKE in SleepRules.AWAKE_STAGES)
        assertTrue(SleepSessionRecord.STAGE_TYPE_OUT_OF_BED in SleepRules.AWAKE_STAGES)
        assertTrue(SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED in SleepRules.AWAKE_STAGES)
        assertFalse(SleepSessionRecord.STAGE_TYPE_SLEEPING in SleepRules.AWAKE_STAGES)
        assertFalse(SleepSessionRecord.STAGE_TYPE_LIGHT in SleepRules.AWAKE_STAGES)
    }

    @Test
    fun shortNapsAreExcluded() {
        assertNull(latest(Session(now.minus(Duration.ofMinutes(89)), now)))
    }

    @Test
    fun ninetyMinuteSessionIsIncluded() {
        val session = Session(now.minus(Duration.ofMinutes(90)), now)
        assertEquals(session, latest(session))
    }

    @Test
    fun sessionsEndingTwentyFourHoursAgoOrMoreAreExcluded() {
        assertNull(latest(Session(hoursAgo(32), hoursAgo(24))))
        assertNull(latest(Session(hoursAgo(34), hoursAgo(25))))
    }

    @Test
    fun sessionStillInProgressIsExcluded() {
        assertNull(latest(Session(hoursAgo(2), now.plusSeconds(60))))
    }

    @Test
    fun latestCompletedSubstantialSessionWins() {
        val older = Session(hoursAgo(20), hoursAgo(12))
        val newer = Session(hoursAgo(10), hoursAgo(3))
        val nap = Session(hoursAgo(2), hoursAgo(1))
        assertEquals(newer, latest(older, nap, newer))
    }

    @Test
    fun missingSleepPermissionInvalidates() {
        assertEquals(PermissionOutcome.INVALIDATE, SleepRules.permissionOutcome(emptySet(), sleepPermission, false))
        assertEquals(PermissionOutcome.INVALIDATE, SleepRules.permissionOutcome(setOf(SleepRules.BACKGROUND), sleepPermission, true))
    }

    @Test
    fun backgroundSyncWithoutBackgroundPermissionKeepsWatchData() {
        assertEquals(PermissionOutcome.SKIP_BACKGROUND, SleepRules.permissionOutcome(setOf(sleepPermission), sleepPermission, true))
    }

    @Test
    fun foregroundSyncIgnoresBackgroundPermission() {
        assertEquals(PermissionOutcome.OK, SleepRules.permissionOutcome(setOf(sleepPermission), sleepPermission, false))
        assertEquals(PermissionOutcome.OK, SleepRules.permissionOutcome(setOf(sleepPermission, SleepRules.BACKGROUND), sleepPermission, true))
    }

    private val background = SleepRules.BACKGROUND

    @Test
    fun permissionStateWithoutHealthConnectIsUnavailable() {
        assertEquals(SleepRules.PermissionState.UNAVAILABLE,
            SleepRules.permissionState(false, setOf(sleepPermission, background), sleepPermission, true))
    }

    @Test
    fun permissionStateWithoutSleepIsMissing() {
        assertEquals(SleepRules.PermissionState.MISSING, SleepRules.permissionState(true, emptySet(), sleepPermission, true))
        assertEquals(SleepRules.PermissionState.MISSING, SleepRules.permissionState(true, setOf(background), sleepPermission, true))
    }

    @Test
    fun permissionStateWithSleepButNoBackgroundIsSleepOnly() {
        assertEquals(SleepRules.PermissionState.SLEEP_ONLY, SleepRules.permissionState(true, setOf(sleepPermission), sleepPermission, true))
    }

    @Test
    fun permissionStateIsAllWhenEverythingAvailableIsGranted() {
        assertEquals(SleepRules.PermissionState.ALL,
            SleepRules.permissionState(true, setOf(sleepPermission, background), sleepPermission, true))
    }

    @Test
    fun permissionStateSaysWhenThePhoneCannotReadInTheBackground() {
        assertEquals(SleepRules.PermissionState.NO_BACKGROUND, SleepRules.permissionState(true, setOf(sleepPermission), sleepPermission, false))
    }

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2025-01-07")
    private data class Night(val start: Instant, val end: Instant, val awake: List<Pair<Instant, Instant>> = emptyList())
    private fun night(wakeDate: String, bed: String, wake: String, bedDay: String = wakeDate) =
        Night(Instant.parse("${bedDay}T$bed:00Z"), Instant.parse("${wakeDate}T$wake:00Z"))
    private fun nightly(vararg nights: Night) =
        SleepRules.nightlySleep(nights.toList(), today, zone, 7, { it.start }, { it.end }, { it.awake })

    @Test
    fun nightlySleepListsSevenDatesOldestFirst() {
        val result = nightly()
        assertEquals((6L downTo 0L).map { today.minusDays(it) }, result.map { it.date })
        assertTrue(result.all { it.hours == null })
    }

    @Test
    fun nightlySleepPutsEachSessionOnItsWakeDate() {
        val result = nightly(night("2025-01-07", "23:00", "07:00", "2025-01-06"), night("2025-01-05", "00:00", "06:30"))
        assertEquals(8f, result.last().hours!!, 0.001f)
        assertEquals(6.5f, result.single { it.date == LocalDate.parse("2025-01-05") }.hours!!, 0.001f)
        assertNull(result.single { it.date == LocalDate.parse("2025-01-06") }.hours)
    }

    @Test
    fun nightlySleepIgnoresNapsAndKeepsTheLongestSession() {
        val result = nightly(
            night("2025-01-07", "13:00", "14:00"),
            night("2025-01-07", "01:00", "05:00"),
            night("2025-01-07", "22:00", "06:00", "2025-01-06")
        )
        assertEquals(8f, result.last().hours!!, 0.001f)
        assertNull(nightly(night("2025-01-07", "13:00", "14:00")).last().hours)
    }

    @Test
    fun nightlySleepSubtractsAwakeStages() {
        val n = night("2025-01-07", "23:00", "07:00", "2025-01-06")
        val withAwake = n.copy(awake = listOf(Instant.parse("2025-01-07T02:00:00Z") to Instant.parse("2025-01-07T03:30:00Z")))
        assertEquals(6.5f, nightly(withAwake).last().hours!!, 0.001f)
    }

    @Test
    fun nightlySleepUsesTheLocalWakeDate() {
        val sp = java.time.ZoneId.of("America/Sao_Paulo")
        val n = Night(Instant.parse("2025-01-07T21:00:00Z"), Instant.parse("2025-01-08T02:30:00Z"))
        val result = SleepRules.nightlySleep(listOf(n), today, sp, 7, { it.start }, { it.end }, { it.awake })
        assertEquals(5.5f, result.last().hours!!, 0.001f)
    }

    @Test
    fun averageCountsOnlyNightsWithData() {
        val nights = listOf(SleepRules.Night(today, 8f), SleepRules.Night(today.minusDays(1), null), SleepRules.Night(today.minusDays(2), 6f))
        assertEquals(7f, SleepRules.averageHours(nights)!!, 0.001f)
        assertNull(SleepRules.averageHours(listOf(SleepRules.Night(today, null))))
    }
}
