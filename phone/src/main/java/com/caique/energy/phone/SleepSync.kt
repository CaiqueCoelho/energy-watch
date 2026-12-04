package com.caique.energy.phone

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.*
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

interface SleepSource {
    fun available(): Boolean
    suspend fun grantedPermissions(): Set<String>
    suspend fun readPage(from: Instant, to: Instant, pageToken: String?): Pair<List<SleepSessionRecord>, String?>
}

data class SleepPayload(
    val status: String,
    val syncedAt: Long,
    val hours: Float? = null,
    val wake: Long? = null,
    val recordId: String? = null,
    val history: List<Float>? = null
)

sealed interface SyncResult {
    data object Unavailable : SyncResult
    data object NeedsPermission : SyncResult
    data object NeedsBackground : SyncResult
    data object Waiting : SyncResult
    data class Sent(val at: Instant, val hours: Float, val wake: Instant) : SyncResult
}

fun interface WatchPublisher {
    suspend fun publish(payload: SleepPayload)
}

class HealthConnectSleepSource(private val context: Context) : SleepSource {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }
    override fun available() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    override suspend fun grantedPermissions() = client.permissionController.getGrantedPermissions()
    override suspend fun readPage(from: Instant, to: Instant, pageToken: String?): Pair<List<SleepSessionRecord>, String?> {
        val response = client.readRecords(ReadRecordsRequest(
            recordType = SleepSessionRecord::class,
            timeRangeFilter = TimeRangeFilter.between(from, to),
            dataOriginFilter = setOf(DataOrigin(SleepSync.SAMSUNG_HEALTH)),
            pageToken = pageToken
        ))
        return response.records to response.pageToken
    }
}

class DataLayerPublisher(private val context: Context) : WatchPublisher {
    override suspend fun publish(payload: SleepPayload) {
        val request = PutDataMapRequest.create(SleepSync.PATH)
        request.dataMap.putString("status", payload.status)
        request.dataMap.putLong("syncedAt", payload.syncedAt)
        payload.hours?.let { request.dataMap.putFloat("hours", it) }
        payload.wake?.let { request.dataMap.putLong("wake", it) }
        payload.recordId?.let { request.dataMap.putString("recordId", it) }
        payload.history?.let { request.dataMap.putFloatArray("history", it.toFloatArray()) }
        Wearable.getDataClient(context).putDataItem(request.asPutDataRequest().setUrgent()).await()
    }
}

class SleepSync(
    private val source: SleepSource,
    private val publisher: WatchPublisher,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Instant = Instant::now
) {
    constructor(context: Context) : this(HealthConnectSleepSource(context), DataLayerPublisher(context))

    companion object {
        private val syncLock = Mutex()
        const val PATH = "/energy/sleep"
        const val SAMSUNG_HEALTH = "com.sec.android.app.shealth"
        const val BACKGROUND = SleepRules.BACKGROUND
        const val HISTORY_DAYS = 7
        val sleepPermission = HealthPermission.getReadPermission(SleepSessionRecord::class)
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("sleep-sync", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SleepWorker>(30, TimeUnit.MINUTES).build())
        }
        fun backgroundAvailable(context: Context): Boolean = try {
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) false
            else HealthConnectClient.getOrCreate(context).features.getFeatureStatus(
                HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        } catch (e: Exception) { false }
    }

    suspend fun sync(background: Boolean): SyncResult = syncLock.withLock { syncLocked(background) }

    internal suspend fun nights(zone: ZoneId, days: Int = HISTORY_DAYS): List<SleepRules.Night>? {
        if (!source.available() || sleepPermission !in source.grantedPermissions()) return null
        val now = clock()
        return nightsFrom(readWeek(now, zone, days), now, zone, days)
    }

    private suspend fun readWeek(now: Instant, zone: ZoneId, days: Int): List<SleepSessionRecord> =
        readAll(now.atZone(zone).toLocalDate().minusDays(days.toLong()).atStartOfDay(zone).toInstant(), now)

    private fun nightsFrom(records: List<SleepSessionRecord>, now: Instant, zone: ZoneId, days: Int) =
        SleepRules.nightlySleep(records, now.atZone(zone).toLocalDate(), zone, days, { it.startTime }, { it.endTime }, ::awake)

    private suspend fun syncLocked(background: Boolean): SyncResult {
        if (!source.available()) return SyncResult.Unavailable
        val now = clock()
        when (SleepRules.permissionOutcome(source.grantedPermissions(), sleepPermission, background)) {
            SleepRules.PermissionOutcome.INVALIDATE -> {
                publisher.publish(SleepPayload("permission_required", now.toEpochMilli()))
                return SyncResult.NeedsPermission
            }
            SleepRules.PermissionOutcome.SKIP_BACKGROUND -> return SyncResult.NeedsBackground
            SleepRules.PermissionOutcome.OK -> Unit
        }
        val records = readWeek(now, zone, HISTORY_DAYS)
        val latest = SleepRules.latestMainSession(records, now, { it.startTime }, { it.endTime })
        val history = nightsFrom(records, now, zone, HISTORY_DAYS).map { it.hours ?: -1f }
        val payload = payload(latest, now).copy(history = history)
        publisher.publish(payload)
        return if (latest == null) SyncResult.Waiting else SyncResult.Sent(now, payload.hours!!, latest.endTime)
    }

    private suspend fun readAll(from: Instant, to: Instant): List<SleepSessionRecord> {
        val records = mutableListOf<SleepSessionRecord>()
        var token: String? = null
        do {
            val (page, next) = source.readPage(from, to, token)
            records.addAll(page)
            token = next
        } while (token != null)
        return records
    }

    private fun awake(record: SleepSessionRecord) =
        record.stages.filter { it.stage in SleepRules.AWAKE_STAGES }.map { it.startTime to it.endTime }

    private fun payload(record: SleepSessionRecord?, now: Instant): SleepPayload {
        if (record == null) return SleepPayload("waiting", now.toEpochMilli())
        val awake = awake(record)
        return SleepPayload(
            status = "ready",
            syncedAt = now.toEpochMilli(),
            hours = SleepRules.asleepMillis(record.startTime, record.endTime, awake) / 3600000f,
            wake = record.endTime.toEpochMilli(),
            recordId = record.metadata.id
        )
    }
}

class SleepWorker @JvmOverloads constructor(
    context: Context,
    params: WorkerParameters,
    private val runSync: suspend () -> Unit = { SleepSync(context).sync(true) }
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        runSync()
        Result.success()
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
      catch (e: Exception) { Result.retry() }
}
