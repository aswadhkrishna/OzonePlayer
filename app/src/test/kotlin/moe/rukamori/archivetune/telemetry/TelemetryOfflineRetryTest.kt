package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test

class TelemetryOfflineRetryTest {

    @Test
    fun `network error increments retry for queued event`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.NetworkError(IllegalStateException("offline")),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify { fixture.queueDao.markRetry(listOf(event.id), any()) }
    }

    @Test
    fun `pending event remains available for a later attempt`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.NetworkError(IllegalStateException("offline")),
        )

        fixture.repository.uploadPending()

        coVerify { fixture.queueDao.getPendingEvents(any()) }
        coVerify(exactly = 0) { fixture.queueDao.markSynced(any()) }
    }
}
