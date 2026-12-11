package moe.rukamori.archivetune.telemetry

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TelemetryConsentOptInRevocationTest {

    @Test
    fun `first-time opt-in registers then confirms consent then enables locally`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = false)

        val result = fixture.repository.updateConsent(
            consented = true,
            appVersion = "9.9.9",
            appVersionCode = 999,
            androidVersion = "15",
            manufacturer = "Google",
            modelCategory = "pixel",
            screenCategory = "normal",
            cpuArchitecture = "arm64-v8a",
        )

        assertTrue(result is TelemetryApiClient.Result.Success)
        // Registration uses the backend's exact schema, before local consent is enabled.
        coVerify {
            fixture.apiClient.registerInstallation(
                match {
                    it.installation_id == "test-installation-id" &&
                        it.app_version == "9.9.9" &&
                        it.app_version_code == 999 &&
                        it.android_version == "15" &&
                        it.manufacturer == "Google" &&
                        it.model_category == "pixel" &&
                        it.screen_category == "normal" &&
                        it.cpu_architecture == "arm64-v8a" &&
                        it.consent_version == TelemetryConsent.CONSENT_VERSION &&
                        it.consented
                },
            )
        }
        coVerify {
            fixture.apiClient.updateConsent(
                match {
                    it.installation_id == "test-installation-id" &&
                        it.consented &&
                        it.consent_version == TelemetryConsent.CONSENT_VERSION
                },
            )
        }
        coVerifyOrder {
            fixture.apiClient.registerInstallation(any())
            fixture.apiClient.updateConsent(any())
            fixture.consentManager.setEnabled(true)
        }
        // Upload work is scheduled only after local consent is enabled.
        assertEquals(1, fixture.periodicSchedules.size)
        assertEquals(1, fixture.immediateSchedules.size)
        assertEquals(0, fixture.workerCancellations.size)
    }

    @Test
    fun `registration failure keeps local consent off and schedules nothing`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = false)
        val failure = TelemetryApiClient.Result.Failure(503, "server_error")
        coEvery { fixture.apiClient.registerInstallation(any()) } returns failure

        val result = fixture.repository.updateConsent(consented = true)

        assertTrue(result === failure)
        coVerify(exactly = 0) { fixture.apiClient.updateConsent(any()) }
        coVerify(exactly = 0) { fixture.consentManager.setEnabled(true) }
        assertEquals(0, fixture.periodicSchedules.size)
        assertEquals(0, fixture.immediateSchedules.size)
        // No events can be enqueued before consent is enabled.
        assertFalse(fixture.repository.enqueueEvent(testTelemetryEvent()))
        coVerify(exactly = 0) { fixture.queueDao.insert(any()) }
    }

    @Test
    fun `remote consent failure keeps local consent off and schedules nothing`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = false)
        val failure = TelemetryApiClient.Result.Failure(503, "server_error")
        coEvery { fixture.apiClient.updateConsent(any()) } returns failure

        val result = fixture.repository.updateConsent(consented = true)

        assertTrue(result === failure)
        coVerify { fixture.apiClient.registerInstallation(any()) }
        coVerify(exactly = 0) { fixture.consentManager.setEnabled(true) }
        assertEquals(0, fixture.periodicSchedules.size)
        assertEquals(0, fixture.immediateSchedules.size)
    }

    @Test
    fun `revocation disables locally and cancels work before remote revocation`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = true)

        val result = fixture.repository.updateConsent(consented = false)

        assertTrue(result is TelemetryApiClient.Result.Success)
        coVerifyOrder {
            fixture.consentManager.setEnabled(false)
            fixture.queueDao.deleteAll()
            fixture.apiClient.updateConsent(
                match { it.installation_id == "test-installation-id" && !it.consented },
            )
        }
        assertEquals(1, fixture.workerCancellations.size)
        coVerify(exactly = 0) { fixture.identityManager.reset() }
    }

    @Test
    fun `revocation stays fail-closed and preserves identity when remote revocation fails`() = runTest {
        val fixture = TelemetryTestFixture(consentEnabled = true)
        val failure = TelemetryApiClient.Result.NetworkError(IllegalStateException("offline"))
        coEvery { fixture.apiClient.updateConsent(any()) } returns failure

        val result = fixture.repository.updateConsent(consented = false)

        assertTrue(result === failure)
        // Local protection remains active and identity is preserved for a retry.
        coVerify { fixture.consentManager.setEnabled(false) }
        coVerify { fixture.queueDao.deleteAll() }
        assertEquals(1, fixture.workerCancellations.size)
        coVerify(exactly = 0) { fixture.identityManager.reset() }

        // Retry now succeeds remotely without having lost the installation identity.
        coEvery { fixture.apiClient.updateConsent(any()) } returns
            TelemetryApiClient.Result.Success(Unit)
        assertTrue(fixture.repository.updateConsent(false) is TelemetryApiClient.Result.Success)
        coVerify(exactly = 2) { fixture.apiClient.updateConsent(any()) }
    }

    @Test
    fun `revocation during active upload cancels work and the in-flight upload`() = runTest {
        val fixture = TelemetryTestFixture(
            consentEnabled = true,
            pendingEvents = listOf(telemetryEntity()),
        )
        var uploadCancelled = false
        coEvery { fixture.apiClient.submitEvents(any()) } coAnswers {
            try {
                delay(Long.MAX_VALUE)
                TelemetryApiClient.Result.Success(Unit)
            } catch (e: CancellationException) {
                uploadCancelled = true
                throw e
            }
        }

        val upload = async { fixture.repository.uploadPending() }
        runCurrent()
        assertFalse(uploadCancelled)

        fixture.repository.updateConsent(consented = false)

        assertEquals(1, fixture.workerCancellations.size)
        // WorkManager cancellation cancels the worker coroutine; simulate that here.
        upload.cancel()
        runCurrent()
        assertTrue(uploadCancelled)
        assertTrue(upload.isCancelled)
        coVerify { fixture.queueDao.deleteAll() }
        coVerify { fixture.consentManager.setEnabled(false) }
    }

    @Test
    fun `deletion failure preserves identity and queue and can be retried`() = runTest {
        val fixture = TelemetryTestFixture()
        val failure = TelemetryApiClient.Result.Failure(503, "server_error")
        coEvery { fixture.apiClient.deleteInstallation(any()) } returns failure

        assertTrue(fixture.repository.deleteInstallation() === failure)

        // Fail-closed locally, but identity and queue are untouched for retry.
        coVerify { fixture.consentManager.setEnabled(false) }
        assertEquals(1, fixture.workerCancellations.size)
        coVerify(exactly = 0) { fixture.queueDao.deleteAll() }
        coVerify(exactly = 0) { fixture.identityManager.reset() }

        coEvery { fixture.apiClient.deleteInstallation(any()) } returns
            TelemetryApiClient.Result.Success(Unit)
        assertTrue(fixture.repository.deleteInstallation() is TelemetryApiClient.Result.Success)
        coVerify { fixture.queueDao.deleteAll() }
        coVerify { fixture.identityManager.reset() }
    }
}
