package moe.rukamori.archivetune.telemetry

import io.mockk.coVerify
import io.mockk.coEvery
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryQueueCleanupAfterDeletionTest {

    @Test
    fun `deleting installation clears pending queue and revokes consent`() = runTest {
        val fixture = TelemetryTestFixture()

        val result = fixture.repository.deleteInstallation()

        assertTrue(result is TelemetryApiClient.Result.Success)
        coVerify {
            fixture.apiClient.deleteInstallation(
                match { it.installation_id == "test-installation-id" && it.confirm },
            )
        }
        coVerify { fixture.queueDao.deleteAll() }
        coVerify { fixture.identityManager.reset() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }

    @Test
    fun `failed server deletion preserves identity and queued data`() = runTest {
        val fixture = TelemetryTestFixture()
        val failure = TelemetryApiClient.Result.Failure(503, "server_error")
        coEvery { fixture.apiClient.deleteInstallation(any()) } returns failure

        assertTrue(fixture.repository.deleteInstallation() === failure)

        coVerify(exactly = 0) { fixture.queueDao.deleteAll() }
        coVerify(exactly = 0) { fixture.identityManager.reset() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }

    @Test
    fun `consent revocation clears pending events before remote update`() = runTest {
        val fixture = TelemetryTestFixture()

        fixture.repository.updateConsent(false)

        coVerify {
            fixture.apiClient.updateConsent(
                match { it.installation_id == "test-installation-id" && !it.consented },
            )
        }
        coVerify { fixture.queueDao.deleteAll() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }

    @Test
    fun `consent revocation fails closed when server update fails`() = runTest {
        val fixture = TelemetryTestFixture()
        val failure = TelemetryApiClient.Result.NetworkError(IllegalStateException("offline"))
        coEvery { fixture.apiClient.updateConsent(any()) } returns failure

        assertTrue(fixture.repository.updateConsent(false) === failure)

        coVerify { fixture.queueDao.deleteAll() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }
}
