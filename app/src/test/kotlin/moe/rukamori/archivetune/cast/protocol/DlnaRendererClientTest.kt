/*
 * Ozone Player (2026)
 * Unit tests for pure-Kotlin DlnaRendererClient SSDP, UPnP device XML, DIDL-Lite, and SOAP parsing.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DlnaRendererClientTest {
    @Test
    fun `buildSsdpSearchPacket produces valid UPnP M-SEARCH payload`() {
        val packet = DlnaRendererClient.buildSsdpSearchPacket(DlnaRendererClient.AV_TRANSPORT_SERVICE, mxSeconds = 2)
        assertTrue(packet.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue(packet.contains("HOST: 239.255.255.250:1900\r\n"))
        assertTrue(packet.contains("MAN: \"ssdp:discover\"\r\n"))
        assertTrue(packet.contains("MX: 2\r\n"))
        assertTrue(packet.contains("ST: urn:schemas-upnp-org:service:AVTransport:1\r\n"))
    }

    @Test
    fun `parseSsdpResponse extracts location, usn, and st case-insensitively`() {
        val raw = (
            "HTTP/1.1 200 OK\r\n" +
                "CACHE-CONTROL: max-age=1800\r\n" +
                "location: http://192.168.1.42:49152/description.xml\r\n" +
                "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n" +
                "USN: uuid:12345678-abcd-ef00::urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
            )
        val parsed = DlnaRendererClient.parseSsdpResponse(raw)
        assertNotNull(parsed)
        assertEquals("http://192.168.1.42:49152/description.xml", parsed!!.location)
        assertEquals("urn:schemas-upnp-org:device:MediaRenderer:1", parsed.st)
        assertTrue(parsed.usn!!.startsWith("uuid:12345678"))

        assertNull(DlnaRendererClient.parseSsdpResponse("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n\r\n"))
        assertNull(DlnaRendererClient.parseSsdpResponse("HTTP/1.1 200 OK\r\nST: foo\r\n\r\n"))
    }

    @Test
    fun `parseDeviceDescriptionXml resolves AVTransport and RenderingControl URLs`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <URLBase>http://192.168.1.42:49152/</URLBase>
              <device>
                <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
                <friendlyName>Living Room Hi-Fi</friendlyName>
                <manufacturer>WiiM</manufacturer>
                <modelName>WiiM Pro Plus</modelName>
                <UDN>uuid:wiim-pro-001</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/rendertransport1</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>upnp/control/rendercontrol1</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()

        val device = DlnaRendererClient.parseDeviceDescriptionXml(xml, "http://192.168.1.42:49152/desc.xml")
        assertNotNull(device)
        assertEquals("dlna:uuid:wiim-pro-001", device!!.id)
        assertEquals("Living Room Hi-Fi", device.name)
        assertEquals("192.168.1.42", device.host)
        assertEquals(49152, device.port)
        assertEquals("http://192.168.1.42:49152/upnp/control/rendertransport1", device.avTransportControlUrl)
        assertEquals("http://192.168.1.42:49152/upnp/control/rendercontrol1", device.renderingControlUrl)
        assertEquals("WiiM", device.manufacturer)
        assertEquals("WiiM Pro Plus", device.modelName)
    }

    @Test
    fun `parsePositionInfoXml, parseTransportStateXml, and parseVolumeXml handle SOAP responses`() {
        val posSoap = """
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
              <s:Body>
                <u:GetPositionInfoResponse xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <Track>1</Track>
                  <TrackDuration>00:04:15</TrackDuration>
                  <TrackURI>http://192.168.1.10:8123/cast/tok/media/1</TrackURI>
                  <RelTime>00:01:32.500</RelTime>
                </u:GetPositionInfoResponse>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val pos = DlnaRendererClient.parsePositionInfoXml(posSoap)
        assertNotNull(pos)
        assertEquals(92_000L, pos!!.positionMs)
        assertEquals(255_000L, pos.durationMs)
        assertEquals("http://192.168.1.10:8123/cast/tok/media/1", pos.trackUri)

        val stateSoap = """
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
              <s:Body>
                <u:GetTransportInfoResponse xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <CurrentTransportState>PLAYING</CurrentTransportState>
                </u:GetTransportInfoResponse>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        assertEquals(DlnaTransportState.PLAYING, DlnaRendererClient.parseTransportStateXml(stateSoap))

        val volSoap = """
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
              <s:Body>
                <u:GetVolumeResponse xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1">
                  <CurrentVolume>64</CurrentVolume>
                </u:GetVolumeResponse>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        assertEquals(0.64f, DlnaRendererClient.parseVolumeXml(volSoap)!!, 0.001f)
        assertEquals("01:02:05", DlnaRendererClient.formatDlnaTime(3_725_000L))
    }

    @Test
    fun `buildDidlLiteMetadata escapes XML characters and includes DLNA protocolInfo`() {
        val didl = DlnaRendererClient.buildDidlLiteMetadata(
            mediaUrl = "http://192.168.1.10:8080/cast/tok/media/1?a=1&b=2",
            title = "Rock & Roll <Live>",
            artist = "AC/DC \"Band\"",
            album = "Live'92",
            artworkUrl = "http://192.168.1.10:8080/cast/tok/artwork/1",
            mimeType = "audio/flac",
        )
        assertTrue(didl.contains("Rock &amp; Roll &lt;Live&gt;"))
        assertTrue(didl.contains("AC/DC &quot;Band&quot;"))
        assertTrue(didl.contains("Live&apos;92"))
        assertTrue(didl.contains("http-get:*:audio/flac:${LocalCastHttpServer.DLNA_CONTENT_FEATURES}"))
        assertTrue(didl.contains("<upnp:albumArtURI>http://192.168.1.10:8080/cast/tok/artwork/1</upnp:albumArtURI>"))
    }

    @Test
    fun `isLanHost strictly permits private LAN and rejects public internet hosts`() {
        assertTrue(DlnaRendererClient.isLanHost("192.168.1.50"))
        assertTrue(DlnaRendererClient.isLanHost("10.0.0.15"))
        assertTrue(DlnaRendererClient.isLanHost("172.16.4.20"))
        assertTrue(DlnaRendererClient.isLanHost("127.0.0.1"))
        assertTrue(DlnaRendererClient.isLanHost("wiim-pro.local"))

        assertFalse(DlnaRendererClient.isLanHost("8.8.8.8"))
        assertFalse(DlnaRendererClient.isLanHost("1.1.1.1"))
    }
}
