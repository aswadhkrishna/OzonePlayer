/*
 * Ozone Player (2026)
 * Unit tests for PureChromecastClient CastV2 binary wire framing (`foss` flavor).
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PureChromecastClientTest {
    @Test
    fun `encodeCastMessage and decodeCastMessage roundtrip CastV2 fields accurately`() {
        val payload = """{"type":"LOAD","requestId":42,"autoplay":true,"title":"Ozone Flac Test"}"""
        val encoded = PureChromecastClient.encodeCastMessage(
            sourceId = "sender-0",
            destinationId = "web-1234",
            namespace = "urn:x-cast:com.google.cast.media",
            payloadUtf8 = payload,
        )

        val decoded = PureChromecastClient.decodeCastMessage(encoded)
        assertNotNull(decoded)
        assertEquals("sender-0", decoded!!.sourceId)
        assertEquals("web-1234", decoded.destinationId)
        assertEquals("urn:x-cast:com.google.cast.media", decoded.namespace)
        assertEquals(payload, decoded.payloadUtf8)
    }

    @Test
    fun `decodeCastMessage rejects truncated protobuf frames safely`() {
        val encoded = PureChromecastClient.encodeCastMessage(
            sourceId = "sender-0",
            destinationId = "receiver-0",
            namespace = "urn:x-cast:com.google.cast.tp.heartbeat",
            payloadUtf8 = """{"type":"PING"}""",
        )
        val truncated = encoded.copyOf(encoded.size - 4)
        assertNull(PureChromecastClient.decodeCastMessage(truncated))
    }
}
