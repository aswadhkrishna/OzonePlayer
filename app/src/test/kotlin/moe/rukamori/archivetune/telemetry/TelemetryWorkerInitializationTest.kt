package moe.rukamori.archivetune.telemetry

import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.hilt.work.HiltWorkerFactory
import moe.rukamori.archivetune.App
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class TelemetryWorkerInitializationTest {

    private lateinit var application: App

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication() as App
        val configuration = application.workManagerConfiguration
        assertTrue(configuration.workerFactory is HiltWorkerFactory)
        WorkManagerTestInitHelper.initializeTestWorkManager(application, configuration)
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    @Test
    fun `periodic telemetry work is uniquely scheduled with network constraints`() {
        TelemetryWorker.schedulePeriodic(application)
        TelemetryWorker.schedulePeriodic(application)

        val workInfo = WorkManager.getInstance(application)
            .getWorkInfosForUniqueWork(TelemetryWorker.PERIODIC_WORK_NAME)
            .get()
            .single()

        assertNotNull(workInfo.periodicityInfo)
        assertEquals(WorkInfo.State.ENQUEUED, workInfo.state)
        assertTrue(TelemetryWorker.TAG in workInfo.tags)
        assertEquals(NetworkType.CONNECTED, workInfo.constraints.requiredNetworkType)
        assertEquals(
            30L * 60L * 1000L,
            workInfo.periodicityInfo?.repeatIntervalMillis,
        )
    }
}
