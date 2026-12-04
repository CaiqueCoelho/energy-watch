package com.caique.energy.phone

import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class SleepSyncTest {
    private val now = Instant.parse("2025-01-02T12:00:00Z")
    private val allPermissions = setOf(SleepSync.sleepPermission, SleepSync.BACKGROUND)

    private class FakeSource(
        var available: Boolean = true,
        var granted: Set<String> = emptySet(),
        val pages: Map<String?, Pair<List<SleepSessionRecord>, String?>> = mapOf(null to (emptyList<SleepSessionRecord>() to null))
    ) : SleepSource {
        val reads = mutableListOf<Triple<Instant, Instant, String?>>()
        override fun available() = available
        override suspend fun grantedPermissions() = granted
        override suspend fun readPage(from: Instant, to: Instant, pageToken: String?): Pair<List<SleepSessionRecord>, String?> {
            reads += Triple(from, to, pageToken)
            return pages.getValue(pageToken)
        }
    }

    private class FakePublisher : WatchPublisher {
        val sent = mutableListOf<SleepPayload>()
        override suspend fun publish(payload: SleepPayload) { sent += payload }
    }

    private fun session(id: String, startHoursAgo: Long, endHoursAgo: Long, stages: List<SleepSessionRecord.Stage> = emptyList()) =
        SleepSessionRecord(
            startTime = now.minus(Duration.ofHours(startHoursAgo)), startZoneOffset = null,
            endTime = now.minus(Duration.ofHours(endHoursAgo)), endZoneOffset = null,
            metadata = Metadata.manualEntryWithId(id), stages = stages
        )

    private fun stage(type: Int, startHoursAgo: Long, endHoursAgo: Long) =
        SleepSessionRecord.Stage(now.minus(Duration.ofHours(startHoursAgo)), now.minus(Duration.ofHours(endHoursAgo)), type)

    @Test
    fun healthConnectUnavailableSendsNothing() = runTest {
        val publisher = FakePublisher()
        val result = SleepSync(FakeSource(available = false), publisher) { now }.sync(false)

        assertEquals(SyncResult.Unavailable, result)
        assertTrue(publisher.sent.isEmpty())
    }

    @Test
    fun missingSleepPermissionTellsWatchToDropAutomaticSleep() = runTest {
        val publisher = FakePublisher()
        val result = SleepSync(FakeSource(granted = emptySet()), publisher) { now }.sync(false)

        assertEquals(SyncResult.NeedsPermission, result)
        assertEquals(listOf(SleepPayload("permission_required", now.toEpochMilli())), publisher.sent)
        assertNull(publisher.sent.single().history)
    }

    @Test
    fun backgroundSyncWithoutBackgroundPermissionSendsNothing() = runTest {
        val source = FakeSource(granted = setOf(SleepSync.sleepPermission))
        val publisher = FakePublisher()

        val result = SleepSync(source, publisher) { now }.sync(true)

        assertEquals(SyncResult.NeedsBackground, result)
        assertTrue(publisher.sent.isEmpty())
        assertTrue(source.reads.isEmpty())
    }

    @Test
    fun foregroundSyncWorksWithoutBackgroundPermission() = runTest {
        val publisher = FakePublisher()
        SleepSync(FakeSource(granted = setOf(SleepSync.sleepPermission)), publisher) { now }.sync(false)

        assertEquals("waiting", publisher.sent.single().status)
    }

    @Test
    fun readsEveryPageOfTheLastSevenDays() = runTest {
        val night = session("night", 10, 2)
        val source = FakeSource(
            granted = allPermissions,
            pages = mapOf(null to (listOf(session("old", 30, 26)) to "p2"), "p2" to (listOf(night) to null))
        )
        val publisher = FakePublisher()

        SleepSync(source, publisher, ZoneOffset.UTC) { now }.sync(true)

        assertEquals(listOf<String?>(null, "p2"), source.reads.map { it.third })
        assertTrue(source.reads.all { it.first == Instant.parse("2024-12-26T00:00:00Z") && it.second == now })
        assertEquals("night", publisher.sent.single().recordId)
    }

    @Test
    fun noQualifyingSessionSendsWaiting() = runTest {
        val source = FakeSource(granted = allPermissions, pages = mapOf(null to (listOf(session("nap", 2, 1)) to null)))
        val publisher = FakePublisher()

        val result = SleepSync(source, publisher, ZoneOffset.UTC) { now }.sync(true)

        val payload = publisher.sent.single()
        assertEquals("waiting", payload.status)
        assertEquals(List(7) { -1f }, payload.history)
        assertNull(payload.hours)
        assertNull(payload.wake)
        assertEquals(SyncResult.Waiting, result)
    }

    @Test
    fun readySessionSendsAsleepHoursAndWakeTime() = runTest {
        val night = session("night", 10, 2, listOf(
            stage(SleepSessionRecord.STAGE_TYPE_LIGHT, 10, 8),
            stage(SleepSessionRecord.STAGE_TYPE_AWAKE, 8, 7),
            stage(SleepSessionRecord.STAGE_TYPE_DEEP, 7, 5),
            stage(SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, 5, 4),
            stage(SleepSessionRecord.STAGE_TYPE_SLEEPING, 4, 2)
        ))
        val publisher = FakePublisher()

        val result = SleepSync(FakeSource(granted = allPermissions, pages = mapOf(null to (listOf(night) to null))), publisher, ZoneOffset.UTC) { now }.sync(true)

        assertEquals(SyncResult.Sent(now, 6f, now.minus(Duration.ofHours(2))), result)
        assertEquals(
            SleepPayload("ready", now.toEpochMilli(), 6f, now.minus(Duration.ofHours(2)).toEpochMilli(), "night",
                listOf(-1f, -1f, -1f, -1f, -1f, -1f, 6f)),
            publisher.sent.single()
        )
    }

    @Test(expected = IllegalStateException::class)
    fun publishFailureIsReportedToTheCaller() = runTest {
        val failing = WatchPublisher { throw IllegalStateException("no watch") }
        SleepSync(FakeSource(granted = allPermissions), failing) { now }.sync(true)
    }

    @Test
    fun nightsNeedSleepPermission() = runTest {
        assertNull(SleepSync(FakeSource(granted = emptySet()), FakePublisher()) { now }.nights(java.time.ZoneOffset.UTC))
        assertNull(SleepSync(FakeSource(available = false), FakePublisher()) { now }.nights(java.time.ZoneOffset.UTC))
    }

    @Test
    fun nightsReadAWeekPlusTheNightBeforeAndSendNothing() = runTest {
        val source = FakeSource(granted = allPermissions, pages = mapOf(null to (listOf(session("night", 10, 2)) to null)))
        val publisher = FakePublisher()

        val nights = SleepSync(source, publisher) { now }.nights(java.time.ZoneOffset.UTC)!!

        assertEquals(7, nights.size)
        assertEquals(8f, nights.last().hours!!, 0.001f)
        assertEquals(Instant.parse("2024-12-26T00:00:00Z"), source.reads.single().first)
        assertEquals(now, source.reads.single().second)
        assertTrue(publisher.sent.isEmpty())
    }
}
