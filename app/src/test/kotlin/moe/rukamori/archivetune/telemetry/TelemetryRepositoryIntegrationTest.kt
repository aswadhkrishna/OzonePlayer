package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryRepositoryIntegrationTest {

    @Test
    fun `repository queues valid event when consent is enabled`() = runTest {
        val fixture = TelemetryTestFixture()
        val event = testTelemetryEvent()

        assertTrue(fixture.repository.enqueueEvent(event))

        coVerify { fixture.queueDao.insert(match { it.id == event.id }) }
    }

    @Test
    fun `repository rejects event when consent is disabled`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = false)

        assertFalse(fixture.repository.enqueueEvent(testTelemetryEvent()))

        coVerify(exactly = 0) { fixture.queueDao.insert(any()) }
    }

    @Test
    fun `repository rejects invalid event name`() = runTest {
        val fixture = TelemetryTestFixture()
        val event = testTelemetryEvent(eventName = "media_played")

        assertFalse(fixture.repository.enqueueEvent(event))

        coVerify(exactly = 0) { fixture.queueDao.insert(any()) }
    }

    @Test
    fun `repository rejects disallowed metadata`() = runTest {
        val fixture = TelemetryTestFixture()
        val event = testTelemetryEvent(
            metadata = mapOf("source_category" to "local", "track_title" to "private title"),
        )

        assertFalse(fixture.repository.enqueueEvent(event))

        coVerify(exactly = 0) { fixture.queueDao.insert(any()) }
    }
}
