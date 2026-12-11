package moe.rukamori.archivetune.telemetry

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TelemetryDataStorePersistenceIntegrationTest {

    @Test
    fun `consent and installation identity persist and reset across manager instances`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val consentManager = TelemetryConsentManager(context)
        val identityManager = InstallationIdentityManager(context)

        try {
            assertFalse(consentManager.enabled.first())
            consentManager.setEnabled(true)
            assertTrue(TelemetryConsentManager(context).enabled.first())
            consentManager.setEnabled(false)
            assertFalse(TelemetryConsentManager(context).enabled.first())

            identityManager.reset()
            val originalId = identityManager.getOrCreate()
            assertEquals(originalId, InstallationIdentityManager(context).getOrCreate())

            identityManager.reset()
            val regeneratedId = InstallationIdentityManager(context).getOrCreate()
            assertNotEquals(originalId, regeneratedId)
            assertEquals(regeneratedId, identityManager.getOrCreate())
        } finally {
            withContext(NonCancellable) {
                try {
                    consentManager.setEnabled(false)
                } finally {
                    identityManager.reset()
                }
            }
        }
    }
}
