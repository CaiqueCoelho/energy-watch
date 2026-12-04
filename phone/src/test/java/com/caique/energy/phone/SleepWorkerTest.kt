package com.caique.energy.phone

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class SleepWorkerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun worker(runSync: suspend () -> Unit): SleepWorker =
        TestListenableWorkerBuilder<SleepWorker>(context).setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                SleepWorker(appContext, workerParameters, runSync)
        }).build()

    @Test
    fun successfulSyncSucceeds() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), worker {}.doWork())
    }

    @Test
    fun failedSyncIsRetried() = runBlocking {
        assertEquals(ListenableWorker.Result.retry(), worker { throw IllegalStateException("offline") }.doWork())
    }

    @Test
    fun workManagerCanCreateTheWorker() {
        assertNotNull(SleepWorker::class.java.getConstructor(Context::class.java, WorkerParameters::class.java))
    }

    @Test
    fun scheduleEnqueuesOneThirtyMinutePeriodicSync() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)

        SleepSync.schedule(context)
        SleepSync.schedule(context)

        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork("sleep-sync").get()
        assertEquals(1, work.size)
        assertEquals(WorkInfo.State.ENQUEUED, work.single().state)
        assertEquals(TimeUnit.MINUTES.toMillis(30), work.single().periodicityInfo?.repeatIntervalMillis)
    }
}
