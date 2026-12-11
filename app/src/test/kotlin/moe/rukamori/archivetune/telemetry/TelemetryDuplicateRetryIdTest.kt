package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryDuplicateRetryIdTest {

    @Test
    fun `enqueue preserves event id for database deduplication`() = runTest {
        val fixture = TelemetryTestFixture()
        val event = testTelemetryEvent(id = "stable-event-id")

        assertTrue(fixture.repository.enqueueEvent(event))

        coVerify {
            fixture.queueDao.insert(match { it.id == "stable-event-id" })
        }
    }

    @Test
    fun `retry submits the original event id`() = runTest {
        val event = telemetryEntity("stable-event-id")
        val fixture = TelemetryTestFixture(
            pendingEvents = listOf(event),
            submitResult = TelemetryApiClient.Result.NetworkError(IllegalStateException("offline")),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify {
            fixture.apiClient.submitEvents(match { request ->
                request.events.single().id == "stable-event-id"
            })
        }
        coVerify { fixture.queueDao.markRetry(listOf("stable-event-id"), any()) }
    }
}
