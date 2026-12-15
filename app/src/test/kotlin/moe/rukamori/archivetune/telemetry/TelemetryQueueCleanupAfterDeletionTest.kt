package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TelemetryQueueCleanupAfterDeletionTest {

    @Test
    fun `deleting installation clears pending queue and revokes consent`() = runTest {
        val fixture = TelemetryTestFixture()

        fixture.repository.deleteInstallation()

        coVerify {
            fixture.apiClient.deleteInstallation(
                match { it.installation_id == "test-installation-id" && it.confirm },
            )
        }
        coVerify { fixture.queueDao.deleteAllPending() }
        coVerify { fixture.identityManager.reset() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }

    @Test
    fun `consent revocation sends update and clears pending events`() = runTest {
        val fixture = TelemetryTestFixture()

        fixture.repository.updateConsent(false)

        coVerify {
            fixture.apiClient.updateConsent(
                match { it.installation_id == "test-installation-id" && !it.consented },
            )
        }
        coVerify { fixture.queueDao.deleteAllPending() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }
}
