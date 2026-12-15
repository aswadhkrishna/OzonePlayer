package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetrySuccessfulAcknowledgementTest {

    @Test
    fun `successful upload marks events as synced`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(pendingEvents = listOf(event))

        assertTrue(fixture.repository.uploadPending())

        coVerify { fixture.queueDao.markSynced(listOf(event.id)) }
    }

    @Test
    fun `conflict response is not an acknowledgement and retries event`() = runTest {
        // The backend events endpoint accepts duplicates as success; it never
        // signals acceptance with 409, so a 409 must not mark events synced.
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.Failure(409, "conflict"),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify { fixture.queueDao.markRetry(listOf(event.id), any()) }
        coVerify(exactly = 0) { fixture.queueDao.markSynced(any()) }
    }
}
