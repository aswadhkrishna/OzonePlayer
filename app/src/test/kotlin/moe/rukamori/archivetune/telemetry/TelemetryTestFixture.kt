package moe.rukamori.archivetune.telemetry

import android.content.Context
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.flowOf

internal class TelemetryTestFixture(
    consentEnabled: Boolean = true,
    pendingEvents: List<TelemetryEventEntity> = emptyList(),
    submitResult: TelemetryApiClient.Result<Any> = TelemetryApiClient.Result.Success(Unit),
) {
    val context = mockk<Context>(relaxed = true)
    val apiClient = mockk<TelemetryApiClient>()
    val consentManager = mockk<TelemetryConsentManager>()
    val identityManager = mockk<InstallationIdentityManager>()
    val queueDao = mockk<TelemetryQueueDao>()
    val workerCancellations = CopyOnWriteArrayList<Context>()
    val periodicSchedules = CopyOnWriteArrayList<Context>()
    val immediateSchedules = CopyOnWriteArrayList<Context>()
    val repository = TelemetryRepository(
        context,
        apiClient,
        consentManager,
        identityManager,
        queueDao,
        workerCanceller = { workerCancellations.add(it) },
        periodicScheduler = { periodicSchedules.add(it) },
        immediateScheduler = { immediateSchedules.add(it) },
    )

    init {
        every { consentManager.enabled } returns flowOf(consentEnabled)
        coEvery { identityManager.getOrCreate() } returns "test-installation-id"
        coEvery { identityManager.reset() } just Runs
        coEvery { consentManager.setEnabled(any()) } just Runs
        coEvery { apiClient.submitEvents(any()) } returns submitResult
        coEvery { apiClient.updateConsent(any()) } returns TelemetryApiClient.Result.Success(Unit)
        coEvery { apiClient.deleteInstallation(any()) } returns TelemetryApiClient.Result.Success(Unit)
        coEvery { apiClient.registerInstallation(any()) } returns TelemetryApiClient.Result.Success(Unit)
        coEvery { queueDao.countPending() } returns pendingEvents.count { !it.synced }
        coEvery { queueDao.countTotal() } returns pendingEvents.size
        coEvery { queueDao.getPendingEvents(any()) } returns pendingEvents.filter { !it.synced }
        coEvery { queueDao.getOldestPending() } returns pendingEvents.firstOrNull { !it.synced }
        coEvery { queueDao.insert(any()) } returns 1L
        coEvery { queueDao.markSynced(any()) } returns 1
        coEvery { queueDao.markRetry(any(), any()) } returns 1
        coEvery { queueDao.deleteAllPending() } returns 0
        coEvery { queueDao.deleteAll() } returns pendingEvents.size
        coEvery { queueDao.deleteById(any()) } returns 1
        coEvery { queueDao.deleteOldSynced(any()) } returns 0
        coEvery { queueDao.deleteExhaustedRetries(any()) } returns 0
        coEvery { queueDao.deleteOldEvents(any()) } returns 0
    }
}

internal fun telemetryEntity(
    id: String = "test-event-id",
    synced: Boolean = false,
) = TelemetryEventEntity(
    id = id,
    eventName = "lyrics_opened",
    eventVersion = 1,
    appVersion = "1.3.0",
    appVersionCode = 1_030_000,
    metadataJson = null,
    synced = synced,
)

internal fun testTelemetryEvent(
    id: String = "test-event-id",
    eventName: String = "lyrics_opened",
    metadata: Map<String, String> = emptyMap(),
) = TelemetryEvent(
    id = id,
    eventName = eventName,
    appVersion = "1.3.0",
    appVersionCode = 1_030_000,
    metadata = metadata,
)
