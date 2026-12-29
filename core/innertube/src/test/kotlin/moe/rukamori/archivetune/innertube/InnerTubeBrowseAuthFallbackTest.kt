package moe.rukamori.archivetune.innertube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubeBrowseAuthFallbackTest {
    private val innerTube = InnerTube()

    @Test
    fun shouldRetryBrowseAsGuest_onlyRetriesWhenLoginAttemptedAndStatus401() {
        assertTrue(innerTube.shouldRetryBrowseAsGuest(attemptedLogin = true, statusCode = 401))
        assertFalse(innerTube.shouldRetryBrowseAsGuest(attemptedLogin = false, statusCode = 401))
        assertFalse(innerTube.shouldRetryBrowseAsGuest(attemptedLogin = true, statusCode = 403))
        assertFalse(innerTube.shouldRetryBrowseAsGuest(attemptedLogin = true, statusCode = 404))
        assertFalse(innerTube.shouldRetryBrowseAsGuest(attemptedLogin = true, statusCode = 500))
    }
}
