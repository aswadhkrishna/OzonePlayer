/*
 * Ozone Player (2026)
 * Pure-Kotlin SSDP + UPnP/DLNA MediaRenderer (AVTransport & RenderingControl) client.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

data class DlnaRendererDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val locationUrl: String,
    val avTransportControlUrl: String,
    val renderingControlUrl: String?,
    val manufacturer: String? = null,
    val modelName: String? = null,
)

data class DlnaPositionInfo(
    val positionMs: Long,
    val durationMs: Long,
    val trackUri: String?,
)

enum class DlnaTransportState {
    PLAYING,
    PAUSED_PLAYBACK,
    STOPPED,
    TRANSITIONING,
    NO_MEDIA_PRESENT,
    UNKNOWN,
}

internal data class SsdpAnnouncement(
    val location: String,
    val usn: String?,
    val st: String?,
)

class DlnaRendererClient(
    private val localLanAddressProvider: () -> String? = { LocalCastHttpServer.defaultWifiLanIpv4Address() },
) {
    /**
     * Discovers UPnP/DLNA MediaRenderers on the active LAN via SSDP M-SEARCH multicast.
     * Caller should hold `WifiManager.MulticastLock` while discovery is active.
     */
    fun discoverRenderers(
        timeoutMs: Int = 2_200,
    ): List<DlnaRendererDevice> {
        val bindIp = localLanAddressProvider()
        val bindAddr = bindIp?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }
        val announcements = LinkedHashMap<String, SsdpAnnouncement>()

        val socket = if (bindAddr != null) {
            DatagramSocket(InetSocketAddress(bindAddr, 0))
        } else {
            DatagramSocket()
        }

        socket.use { udp ->
            udp.soTimeout = 350
            udp.broadcast = true
            val multicastGroup = InetAddress.getByName(SSDP_MULTICAST_HOST)

            for (st in SSDP_SEARCH_TARGETS) {
                val query = buildSsdpSearchPacket(st, mxSeconds = 2).toByteArray(Charsets.US_ASCII)
                val packet = DatagramPacket(query, query.size, multicastGroup, SSDP_MULTICAST_PORT)
                runCatching { udp.send(packet) }
            }

            val deadlineMs = System.currentTimeMillis() + timeoutMs
            val recvBuf = ByteArray(4096)
            while (System.currentTimeMillis() < deadlineMs && !Thread.currentThread().isInterrupted) {
                val packet = DatagramPacket(recvBuf, recvBuf.size)
                try {
                    udp.receive(packet)
                    val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    val parsed = parseSsdpResponse(text)
                    if (parsed != null && isLanHttpUrl(parsed.location)) {
                        announcements.putIfAbsent(parsed.location, parsed)
                    }
                } catch (_: SocketTimeoutException) {
                    // Continue until overall timeout expires
                } catch (_: Throwable) {
                    break
                }
            }
        }

        val devices = ArrayList<DlnaRendererDevice>()
        val seenIds = HashSet<String>()
        for (announcement in announcements.values) {
            val xml = fetchLanText(announcement.location) ?: continue
            val device = parseDeviceDescriptionXml(xml, announcement.location) ?: continue
            if (seenIds.add(device.id)) {
                devices.add(device)
            }
        }
        return devices
    }

    fun setAvTransportUri(
        device: DlnaRendererDevice,
        mediaUrl: String,
        title: String,
        artist: String = "",
        album: String = "",
        artworkUrl: String? = null,
        mimeType: String = "audio/mpeg",
    ): Boolean {
        val didl = buildDidlLiteMetadata(
            mediaUrl = mediaUrl,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            mimeType = mimeType,
        )
        val body = buildSoapEnvelope(
            serviceType = AV_TRANSPORT_SERVICE,
            action = "SetAVTransportURI",
            innerXml = """
                <InstanceID>0</InstanceID>
                <CurrentURI>${escapeXml(mediaUrl)}</CurrentURI>
                <CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>
            """.trimIndent(),
        )
        val response = postSoap(device.avTransportControlUrl, AV_TRANSPORT_SERVICE, "SetAVTransportURI", body)
        return response != null && response.statusCode in 200..299
    }

    fun play(device: DlnaRendererDevice): Boolean {
        val body = buildSoapEnvelope(
            serviceType = AV_TRANSPORT_SERVICE,
            action = "Play",
            innerXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
        )
        val response = postSoap(device.avTransportControlUrl, AV_TRANSPORT_SERVICE, "Play", body)
        return response != null && response.statusCode in 200..299
    }

    fun pause(device: DlnaRendererDevice): Boolean {
        val body = buildSoapEnvelope(
            serviceType = AV_TRANSPORT_SERVICE,
            action = "Pause",
            innerXml = "<InstanceID>0</InstanceID>",
        )
        val response = postSoap(device.avTransportControlUrl, AV_TRANSPORT_SERVICE, "Pause", body)
        return response != null && response.statusCode in 200..299
    }

    fun stop(device: DlnaRendererDevice): Boolean {
        val body = buildSoapEnvelope(
            serviceType = AV_TRANSPORT_SERVICE,
            action = "Stop",
            innerXml = "<InstanceID>0</InstanceID>",
        )
        val response = postSoap(device.avTransportControlUrl, AV_TRANSPORT_SERVICE, "Stop", body)
        return response != null && response.statusCode in 200..299
    }

    fun seek(device: DlnaRendererDevice, positionMs: Long): Boolean {
        val target = formatDlnaTime(positionMs)
        val body = buildSoapEnvelope(
            serviceType = AV_TRANSPORT_SERVICE,
            action = "Seek",
            innerXml = "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target>",
        )
        val response = postSoap(device.avTransportControlUrl, AV_TRANSPORT_SERVICE, "Seek", body)
        return response != null && response.statusCode in 200..299
    }

    fun getPositionInfo(device: DlnaRendererDevice): DlnaPositionInfo? {
        val body = buildSoapEnvelope(
            serviceType = AV_TRANSPORT_SERVICE,
            action = "GetPositionInfo",
            innerXml = "<InstanceID>0</InstanceID>",
        )
        val response = postSoap(device.avTransportControlUrl, AV_TRANSPORT_SERVICE, "GetPositionInfo", body)
            ?.takeIf { it.statusCode in 200..299 }
            ?: return null
        return parsePositionInfoXml(response.body)
    }

    fun getTransportState(device: DlnaRendererDevice): DlnaTransportState {
        val body = buildSoapEnvelope(
            serviceType = AV_TRANSPORT_SERVICE,
            action = "GetTransportInfo",
            innerXml = "<InstanceID>0</InstanceID>",
        )
        val response = postSoap(device.avTransportControlUrl, AV_TRANSPORT_SERVICE, "GetTransportInfo", body)
            ?.takeIf { it.statusCode in 200..299 }
            ?: return DlnaTransportState.UNKNOWN
        return parseTransportStateXml(response.body)
    }

    fun setVolume(device: DlnaRendererDevice, volume: Float): Boolean {
        val controlUrl = device.renderingControlUrl ?: return false
        val desired = (volume.coerceIn(0f, 1f) * 100f).roundToInt().coerceIn(0, 100)
        val body = buildSoapEnvelope(
            serviceType = RENDERING_CONTROL_SERVICE,
            action = "SetVolume",
            innerXml = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$desired</DesiredVolume>",
        )
        val response = postSoap(controlUrl, RENDERING_CONTROL_SERVICE, "SetVolume", body)
        return response != null && response.statusCode in 200..299
    }

    fun getVolume(device: DlnaRendererDevice): Float? {
        val controlUrl = device.renderingControlUrl ?: return null
        val body = buildSoapEnvelope(
            serviceType = RENDERING_CONTROL_SERVICE,
            action = "GetVolume",
            innerXml = "<InstanceID>0</InstanceID><Channel>Master</Channel>",
        )
        val response = postSoap(controlUrl, RENDERING_CONTROL_SERVICE, "GetVolume", body)
            ?.takeIf { it.statusCode in 200..299 }
            ?: return null
        return parseVolumeXml(response.body)
    }

    private fun fetchLanText(url: String): String? {
        val resp = lanHttpExchange(url = url, method = "GET") ?: return null
        return if (resp.statusCode in 200..299) resp.body else null
    }

    private fun postSoap(
        controlUrl: String,
        serviceType: String,
        action: String,
        soapEnvelope: String,
    ): LanHttpResponse? =
        lanHttpExchange(
            url = controlUrl,
            method = "POST",
            headers = mapOf(
                "Content-Type" to "text/xml; charset=\"utf-8\"",
                "SOAPACTION" to "\"$serviceType#$action\"",
            ),
            bodyBytes = soapEnvelope.toByteArray(Charsets.UTF_8),
        )

    private data class LanHttpResponse(
        val statusCode: Int,
        val body: String,
    )

    /**
     * Direct socket HTTP/1.1 client strictly restricted to LAN/link-local/loopback hosts.
     * Avoids relaxing `network_security_config.xml` `<base-config cleartextTrafficPermitted="false">`
     * while reliably communicating with UPnP/DLNA renderers on private LAN IPv4 addresses.
     */
    private fun lanHttpExchange(
        url: String,
        method: String,
        headers: Map<String, String> = emptyMap(),
        bodyBytes: ByteArray? = null,
    ): LanHttpResponse? = runCatching {
        val uri = URI(url)
        if (!uri.scheme.equals("http", ignoreCase = true)) return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 80
        if (!isLanHost(host)) return null

        val path = buildString {
            append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
            uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
        }

        Socket().use { socket ->
            socket.connect(InetSocketAddress(InetAddress.getByName(host), port), HTTP_CONNECT_TIMEOUT_MS)
            socket.soTimeout = HTTP_READ_TIMEOUT_MS

            val req = StringBuilder(256)
            req.append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
            req.append("Host: ").append(host).append(':').append(port).append("\r\n")
            req.append("User-Agent: OzonePlayer DLNA/1.0\r\n")
            req.append("Connection: close\r\n")
            for ((k, v) in headers) {
                req.append(k).append(": ").append(v).append("\r\n")
            }
            if (bodyBytes != null) {
                req.append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            }
            req.append("\r\n")

            val out = socket.getOutputStream()
            out.write(req.toString().toByteArray(Charsets.UTF_8))
            if (bodyBytes != null) {
                out.write(bodyBytes)
            }
            out.flush()

            val input = BufferedInputStream(socket.getInputStream(), 8192)
            val statusLine = readLine(input) ?: return null
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: return null
            val respHeaders = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    respHeaders[line.substring(0, colon).trim().lowercase(Locale.US)] =
                        line.substring(colon + 1).trim()
                }
            }

            val bodyStream = ByteArrayOutputStream()
            val transferEncoding = respHeaders["transfer-encoding"]?.lowercase(Locale.US)
            if (transferEncoding?.contains("chunked") == true) {
                readChunkedBody(input, bodyStream)
            } else {
                val len = respHeaders["content-length"]?.toIntOrNull()
                if (len != null && len >= 0) {
                    val buf = ByteArray(minOf(len, 8192))
                    var rem = len
                    while (rem > 0) {
                        val read = input.read(buf, 0, minOf(buf.size, rem))
                        if (read <= 0) break
                        bodyStream.write(buf, 0, read)
                        rem -= read
                    }
                } else {
                    val buf = ByteArray(4096)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        bodyStream.write(buf, 0, read)
                    }
                }
            }

            LanHttpResponse(
                statusCode = statusCode,
                body = bodyStream.toString(Charsets.UTF_8.name()),
            )
        }
    }.getOrNull()

    private fun readChunkedBody(input: InputStream, out: ByteArrayOutputStream) {
        while (true) {
            val sizeLine = readLine(input)?.substringBefore(';')?.trim() ?: break
            val chunkSize = sizeLine.toIntOrNull(16) ?: break
            if (chunkSize <= 0) break
            var rem = chunkSize
            val buf = ByteArray(minOf(chunkSize, 4096))
            while (rem > 0) {
                val read = input.read(buf, 0, minOf(buf.size, rem))
                if (read <= 0) break
                out.write(buf, 0, read)
                rem -= read
            }
            readLine(input) // trailing CRLF after chunk
        }
    }

    private fun readLine(input: InputStream): String? {
        val bytes = ByteArrayOutputStream(128)
        while (bytes.size() < 16_384) {
            val b = input.read()
            if (b == -1) {
                return if (bytes.size() == 0) null else bytes.toString(Charsets.ISO_8859_1.name())
            }
            if (b == '\n'.code) {
                val raw = bytes.toByteArray()
                val len = if (raw.isNotEmpty() && raw[raw.size - 1] == '\r'.code.toByte()) raw.size - 1 else raw.size
                return String(raw, 0, len, Charsets.ISO_8859_1)
            }
            bytes.write(b)
        }
        return bytes.toString(Charsets.ISO_8859_1.name())
    }

    companion object {
        const val SSDP_MULTICAST_HOST = "239.255.255.250"
        const val SSDP_MULTICAST_PORT = 1900
        const val AV_TRANSPORT_SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"
        const val RENDERING_CONTROL_SERVICE = "urn:schemas-upnp-org:service:RenderingControl:1"
        private const val HTTP_CONNECT_TIMEOUT_MS = 3_000
        private const val HTTP_READ_TIMEOUT_MS = 5_000

        private val SSDP_SEARCH_TARGETS = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            AV_TRANSPORT_SERVICE,
        )

        internal fun buildSsdpSearchPacket(st: String, mxSeconds: Int = 2): String =
            "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: $SSDP_MULTICAST_HOST:$SSDP_MULTICAST_PORT\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: $mxSeconds\r\n" +
                "ST: $st\r\n" +
                "USER-AGENT: OzonePlayer/1.0 UPnP/1.1\r\n\r\n"

        internal fun parseSsdpResponse(raw: String): SsdpAnnouncement? {
            val lines = raw.split("\r\n", "\n")
            if (lines.isEmpty()) return null
            val firstLine = lines.first().trim()
            if (!firstLine.startsWith("HTTP/1.", ignoreCase = true) &&
                !firstLine.startsWith("NOTIFY ", ignoreCase = true)
            ) {
                return null
            }

            var location: String? = null
            var usn: String? = null
            var st: String? = null
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val key = line.substring(0, colon).trim().lowercase(Locale.US)
                val value = line.substring(colon + 1).trim()
                when (key) {
                    "location" -> location = value
                    "usn" -> usn = value
                    "st", "nt" -> st = value
                }
            }
            val nonNullLocation = location?.takeIf { it.isNotBlank() } ?: return null
            return SsdpAnnouncement(
                location = nonNullLocation,
                usn = usn,
                st = st,
            )
        }

        internal fun parseDeviceDescriptionXml(xml: String, locationUrl: String): DlnaRendererDevice? {
            val doc = parseXmlDocument(xml) ?: return null
            val locationUri = runCatching { URI(locationUrl) }.getOrNull() ?: return null
            val host = locationUri.host ?: return null
            val port = if (locationUri.port > 0) locationUri.port else 80

            val urlBaseText = firstTagText(doc.documentElement, "URLBase")?.takeIf { it.isNotBlank() }
            val baseUri = runCatching { URI(urlBaseText ?: locationUrl) }.getOrNull() ?: locationUri

            val deviceNodes = doc.getElementsByTagName("device")
            var chosenDevice: Element? = null
            var avTransportUrl: String? = null
            var renderingControlUrl: String? = null

            for (i in 0 until deviceNodes.length) {
                val devEl = deviceNodes.item(i) as? Element ?: continue
                val services = devEl.getElementsByTagName("service")
                var avUrl: String? = null
                var rcUrl: String? = null
                for (s in 0 until services.length) {
                    val srv = services.item(s) as? Element ?: continue
                    val serviceType = firstTagText(srv, "serviceType").orEmpty()
                    val controlPath = firstTagText(srv, "controlURL").orEmpty()
                    if (controlPath.isBlank()) continue
                    if (serviceType.contains("AVTransport", ignoreCase = true) && avUrl == null) {
                        avUrl = resolveControlUrl(baseUri, controlPath)
                    } else if (serviceType.contains("RenderingControl", ignoreCase = true) && rcUrl == null) {
                        rcUrl = resolveControlUrl(baseUri, controlPath)
                    }
                }
                if (avUrl != null) {
                    chosenDevice = devEl
                    avTransportUrl = avUrl
                    renderingControlUrl = rcUrl
                    break
                }
            }

            val dev = chosenDevice ?: return null
            val avControl = avTransportUrl ?: return null
            val udn = firstTagText(dev, "UDN")?.takeIf { it.isNotBlank() } ?: locationUrl
            val friendlyName = firstTagText(dev, "friendlyName")?.takeIf { it.isNotBlank() } ?: host
            val manufacturer = firstTagText(dev, "manufacturer")?.takeIf { it.isNotBlank() }
            val modelName = firstTagText(dev, "modelName")?.takeIf { it.isNotBlank() }

            return DlnaRendererDevice(
                id = "dlna:$udn",
                name = friendlyName,
                host = host,
                port = port,
                locationUrl = locationUrl,
                avTransportControlUrl = avControl,
                renderingControlUrl = renderingControlUrl,
                manufacturer = manufacturer,
                modelName = modelName,
            )
        }

        internal fun parsePositionInfoXml(xml: String): DlnaPositionInfo? {
            val doc = parseXmlDocument(xml) ?: return null
            val root = doc.documentElement
            val relTime = firstTagText(root, "RelTime")
            val duration = firstTagText(root, "TrackDuration")
            val trackUri = firstTagText(root, "TrackURI")?.takeIf { it.isNotBlank() }
            if (relTime == null && duration == null) return null
            return DlnaPositionInfo(
                positionMs = parseDlnaTimeMs(relTime),
                durationMs = parseDlnaTimeMs(duration),
                trackUri = trackUri,
            )
        }

        internal fun parseTransportStateXml(xml: String): DlnaTransportState {
            val doc = parseXmlDocument(xml) ?: return DlnaTransportState.UNKNOWN
            val rawState = firstTagText(doc.documentElement, "CurrentTransportState")?.trim()?.uppercase(Locale.US)
                ?: return DlnaTransportState.UNKNOWN
            return when (rawState) {
                "PLAYING" -> DlnaTransportState.PLAYING
                "PAUSED_PLAYBACK" -> DlnaTransportState.PAUSED_PLAYBACK
                "STOPPED" -> DlnaTransportState.STOPPED
                "TRANSITIONING" -> DlnaTransportState.TRANSITIONING
                "NO_MEDIA_PRESENT" -> DlnaTransportState.NO_MEDIA_PRESENT
                else -> DlnaTransportState.UNKNOWN
            }
        }

        internal fun parseVolumeXml(xml: String): Float? {
            val doc = parseXmlDocument(xml) ?: return null
            val rawVol = firstTagText(doc.documentElement, "CurrentVolume")?.trim()?.toIntOrNull() ?: return null
            return (rawVol / 100f).coerceIn(0f, 1f)
        }

        internal fun buildDidlLiteMetadata(
            mediaUrl: String,
            title: String,
            artist: String = "",
            album: String = "",
            artworkUrl: String? = null,
            mimeType: String = "audio/mpeg",
        ): String {
            val safeTitle = escapeXml(title.ifBlank { "Ozone Track" })
            val safeArtist = escapeXml(artist)
            val safeAlbum = escapeXml(album)
            val safeUrl = escapeXml(mediaUrl)
            val safeMime = escapeXml(mimeType.ifBlank { "audio/mpeg" })
            val artTag = artworkUrl?.takeIf { it.isNotBlank() }?.let {
                "<upnp:albumArtURI>${escapeXml(it)}</upnp:albumArtURI>"
            }.orEmpty()
            val artistTag = if (safeArtist.isNotEmpty()) "<upnp:artist>$safeArtist</upnp:artist>" else ""
            val albumTag = if (safeAlbum.isNotEmpty()) "<upnp:album>$safeAlbum</upnp:album>" else ""
            val protocolInfo = "http-get:*:$safeMime:${LocalCastHttpServer.DLNA_CONTENT_FEATURES}"

            return """
                <DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
                  <item id="0" parentID="-1" restricted="1">
                    <dc:title>$safeTitle</dc:title>
                    $artistTag
                    $albumTag
                    $artTag
                    <upnp:class>object.item.audioItem.musicTrack</upnp:class>
                    <res protocolInfo="$protocolInfo">$safeUrl</res>
                  </item>
                </DIDL-Lite>
            """.trimIndent()
        }

        internal fun formatDlnaTime(positionMs: Long): String {
            val totalSeconds = (positionMs.coerceAtLeast(0L) / 1000L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        }

        internal fun parseDlnaTimeMs(text: String?): Long {
            if (text.isNullOrBlank()) return 0L
            val clean = text.trim().substringBefore('.')
            val parts = clean.split(':')
            if (parts.size != 3) return 0L
            val h = parts[0].toLongOrNull() ?: return 0L
            val m = parts[1].toLongOrNull() ?: return 0L
            val s = parts[2].toLongOrNull() ?: return 0L
            return ((h * 3600L) + (m * 60L) + s).coerceAtLeast(0L) * 1000L
        }

        internal fun isLanHost(host: String): Boolean {
            if (host.equals("localhost", ignoreCase = true) || host.endsWith(".local", ignoreCase = true)) {
                return true
            }
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            return addr is Inet4Address &&
                (addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isLoopbackAddress)
        }

        private fun isLanHttpUrl(url: String): Boolean =
            runCatching {
                val uri = URI(url)
                uri.scheme.equals("http", ignoreCase = true) && uri.host?.let(::isLanHost) == true
            }.getOrDefault(false)

        private fun buildSoapEnvelope(
            serviceType: String,
            action: String,
            innerXml: String,
        ): String =
            """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:$action xmlns:u="$serviceType">
      $innerXml
    </u:$action>
  </s:Body>
</s:Envelope>"""

        private fun resolveControlUrl(baseUri: URI, controlPath: String): String {
            return runCatching {
                baseUri.resolve(controlPath.trim()).toString()
            }.getOrDefault(controlPath)
        }

        private fun parseXmlDocument(xml: String): org.w3c.dom.Document? =
            runCatching {
                val factory = DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                    runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                    runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                }
                factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
            }.getOrNull()

        private fun firstTagText(element: Element, localName: String): String? {
            val byLocal = element.getElementsByTagNameNS("*", localName)
            if (byLocal.length > 0) {
                return extractText(byLocal.item(0))
            }
            val byName = element.getElementsByTagName(localName)
            if (byName.length > 0) {
                return extractText(byName.item(0))
            }
            return null
        }

        private fun extractText(node: Node?): String? =
            node?.textContent?.trim()

        private fun escapeXml(input: String): String {
            val sb = StringBuilder(input.length)
            for (c in input) {
                when (c) {
                    '&' -> sb.append("&amp;")
                    '<' -> sb.append("&lt;")
                    '>' -> sb.append("&gt;")
                    '"' -> sb.append("&quot;")
                    '\'' -> sb.append("&apos;")
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }
    }
}
