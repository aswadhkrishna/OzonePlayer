package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test

class Telemetry429And5xxHandlingTest {

    @Test
    fun `rate limits and server errors retry queued events`() = runTest {
        for (statusCode in listOf(429, 500, 503)) {
            val event = telemetryEntity("event-$statusCode")
            val fixture = TelemetryTestFixture(
                pendingEvents = listOf(event),
                submitResult = TelemetryApiClient.Result.Failure(statusCode, "failure"),
            )

            assertFalse(fixture.repository.uploadPending())
            coVerify { fixture.queueDao.markRetry(listOf(event.id), any()) }
        }
    }

    @Test
    fun `bad request permanently acknowledges event`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.Failure(400, "bad request"),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify { fixture.queueDao.markSynced(listOf(event.id)) }
        coVerify(exactly = 0) { fixture.queueDao.markRetry(any(), any()) }
    }

    @Test
    fun `forbidden event remains pending without retry`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.Failure(403, "forbidden"),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify(exactly = 0) { fixture.queueDao.markSynced(any()) }
        coVerify(exactly = 0) { fixture.queueDao.markRetry(any(), any()) }
    }

    @Test
    fun `not found response retries queued event`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.Failure(404, "not found"),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify { fixture.queueDao.markRetry(listOf(event.id), any()) }
    }

    @Test
    fun `oversized batch retries event individually and discards repeated oversized response`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.Failure(413, "too large"),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify(timeout = 1_000, exactly = 2) {
            fixture.apiClient.submitEvents(match { it.events.size == 1 })
        }
        coVerify(timeout = 1_000) { fixture.queueDao.markSynced(listOf(event.id)) }
    }
}
