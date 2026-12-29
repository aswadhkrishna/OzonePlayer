package moe.rukamori.archivetune.viewmodels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

class SearchDiscoveryErrorTest {
    @Test
    fun isHttpUnauthorizedError_detects401AndUnauthenticatedMessages() {
        val raw401 =
            RuntimeException(
                "Client request(POST https://music.youtube.com/youtubei/v1/browse?prettyPrint=false) invalid: 401. " +
                    "Text: \"{\\\"error\\\":{\\\"code\\\":401,\\\"status\\\":\\\"UNAUTHENTICATED\\\"}}\"",
            )
        assertTrue(isHttpUnauthorizedError(raw401))
        assertTrue(isHttpUnauthorizedError(IllegalStateException("wrapper", raw401)))
        assertTrue(isHttpUnauthorizedError(RuntimeException("UNAUTHENTICATED")))
        assertFalse(isHttpUnauthorizedError(IOException("Connection reset")))
        assertFalse(isHttpUnauthorizedError(RuntimeException("Timeout waiting for response")))
    }

    @Test
    fun formatSearchDiscoveryError_hidesRawJsonFor401() {
        val raw401 =
            RuntimeException(
                "Client request(POST https://music.youtube.com/youtubei/v1/browse?prettyPrint=false) invalid: 401. " +
                    "Text: \"{\\\"error\\\":{\\\"code\\\":401,\\\"message\\\":\\\"Request had invalid authentication credentials.\\\"}}\"",
            )
        val formatted = formatSearchDiscoveryError(raw401)
        assertEquals("Couldn't load Explore right now", formatted.title)
        assertEquals("Session expired — sign in again or retry", formatted.details)
        assertFalse(formatted.details.orEmpty().contains("{"))
        assertFalse(formatted.details.orEmpty().contains("POST"))
    }

    @Test
    fun formatSearchDiscoveryError_handlesNetworkAndGenericErrors() {
        val ioFormatted = formatSearchDiscoveryError(UnknownHostException("music.youtube.com"))
        assertEquals("Couldn't load Explore right now", ioFormatted.title)
        assertEquals("Check your internet connection and retry", ioFormatted.details)

        val genericFormatted = formatSearchDiscoveryError(RuntimeException("Internal boom {\"debug\":true}"))
        assertEquals("Couldn't load Explore right now", genericFormatted.title)
        assertNull(genericFormatted.details)
    }
}
