package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryConsentEnforcementTest {

    @Test
    fun `events are rejected when consent is disabled`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = false)

        assertFalse(fixture.repository.enqueueEvent(testTelemetryEvent()))

        coVerify(exactly = 0) { fixture.queueDao.insert(any()) }
    }

    @Test
    fun `events are queued when consent is enabled`() = runTest {
        val fixture = TelemetryTestFixture()
        val event = testTelemetryEvent()

        assertTrue(fixture.repository.enqueueEvent(event))

        coVerify {
            fixture.queueDao.insert(match { it.id == event.id && it.eventName == event.eventName })
        }
    }

    @Test
    fun `upload clears queued events if consent is disabled`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = false, pendingEvents = listOf(telemetryEntity()))

        assertFalse(fixture.repository.uploadPending())

        coVerify { fixture.queueDao.deleteAllPending() }
        coVerify(exactly = 0) { fixture.apiClient.submitEvents(any()) }
    }
}
