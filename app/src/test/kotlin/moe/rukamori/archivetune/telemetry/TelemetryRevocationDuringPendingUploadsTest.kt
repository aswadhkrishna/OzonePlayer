package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test

class TelemetryRevocationDuringPendingUploadsTest {

    @Test
    fun `consent revocation clears pending events`() = runTest {
        val fixture = TelemetryTestFixture()

        fixture.repository.updateConsent(false)

        coVerify { fixture.queueDao.deleteAllPending() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }

    @Test
    fun `upload after revocation does not submit events`() = runTest {
        val fixture = TelemetryTestFixture(
            consentEnabled = false,
            pendingEvents = listOf(telemetryEntity()),
        )

        assertFalse(fixture.repository.uploadPending())

        coVerify { fixture.queueDao.deleteAllPending() }
        coVerify(exactly = 0) { fixture.apiClient.submitEvents(any()) }
    }
}
