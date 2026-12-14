/*
 * Ozone Player (2026)
 * Zero-dependency HTTP/1.1 + DLNA local media server for Chromecast & UPnP renderers.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URI
import java.net.URL
import moe.rukamori.archivetune.external.subsonic.SubsonicClient
import moe.rukamori.archivetune.playback.engine.LanCleartextHttpDataSource
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, zero-dependency `java.net.ServerSocket` HTTP/1.1 server supporting:
 * - `GET` & `HEAD`
 * - `Range: bytes=...` (`206 Partial Content` & `416 Range Not Satisfiable`)
 * - Accurate `Content-Length` & `Content-Type`
 * - DLNA streaming headers (`transferMode.dlna.org`, `contentFeatures.dlna.org`)
 * - Fixed 16 KiB buffer streaming (never buffers full FLACs in RAM)
 * - Active Wi-Fi LAN IPv4 binding & per-session random URL path token
 */
class LocalCastHttpServer(
    private val lanAddressProvider: () -> String? = { defaultWifiLanIpv4Address() },
    private val onLogWarn: (String, Throwable?) -> Unit = { _, _ -> },
) {
    fun interface ResourceOpener {
        fun open(rangeHeader: String?, isHead: Boolean): OpenedResource?
    }

    data class OpenedResource(
        val statusCode: Int,
        val statusMessage: String,
        val mimeType: String,
        val contentLength: Long?,
        val contentRange: String? = null,
        val input: InputStream? = null,
        val onClose: () -> Unit = {},
    ) : AutoCloseable {
        override fun close() {
            try {
                input?.close()
            } catch (_: Throwable) {
            }
            try {
                onClose()
            } catch (_: Throwable) {
            }
        }
    }

    private sealed interface ParsedRange {
        data class Valid(val start: Long, val end: Long?) : ParsedRange
        data object Unsatisfiable : ParsedRange
    }

    private val lock = Any()
    private val secureRandom = SecureRandom()
    private val mediaHandlers = ConcurrentHashMap<String, ResourceOpener>()
    private val artworkHandlers = ConcurrentHashMap<String, ResourceOpener>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var workerPool: ExecutorService? = null

    @Volatile
    var sessionToken: String = ""
        private set

    @Volatile
    var boundHost: String? = null
        private set

    @Volatile
    var boundPort: Int = 0
        private set

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true && sessionToken.isNotEmpty()

    /**
     * Ensures the server is started on the active Wi-Fi LAN IPv4 address with a fresh
     * random per-session token. Returns `"host:port"` or null if no LAN IPv4 is available.
     */
    fun ensureStarted(): Pair<String, Int>? {
        synchronized(lock) {
            if (isRunning) {
                val h = boundHost
                val p = boundPort
                if (h != null && p > 0) return h to p
            }

            val host = lanAddressProvider()?.takeIf { it.isNotBlank() } ?: return null
            val token = generateSessionToken()
            val bindInet = InetAddress.getByName(host)
            val socket = try {
                ServerSocket(0, 64, bindInet).apply {
                    reuseAddress = true
                }
            } catch (t: Throwable) {
                onLogWarn("Unable to bind LocalCastHttpServer to $host", t)
                return null
            }

            val threadCounter = AtomicInteger(0)
            val pool = Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "OzoneCastHttp-${threadCounter.incrementAndGet()}").apply {
                    isDaemon = true
                }
            }

            sessionToken = token
            boundHost = host
            boundPort = socket.localPort
            serverSocket = socket
            workerPool = pool

            val acceptor = Thread({
                acceptLoop(socket)
            }, "OzoneCastHttp-Accept").apply {
                isDaemon = true
                start()
            }
            acceptThread = acceptor

            return host to socket.localPort
        }
    }

    fun registerMediaFile(file: File, mimeType: String): String? {
        if (!file.isFile) return null
        return registerMediaOpener { rangeHeader, isHead ->
            openFileResource(file, mimeType, rangeHeader, isHead)
        }
    }

    fun registerMediaBytes(bytes: ByteArray, mimeType: String): String? {
        return registerMediaOpener { rangeHeader, isHead ->
            openByteArrayResource(bytes, mimeType, rangeHeader, isHead)
        }
    }

    fun registerMediaOpener(opener: ResourceOpener): String? {
        val (host, port) = ensureStarted() ?: return null
        val itemId = UUID.randomUUID().toString().replace("-", "")
        mediaHandlers[itemId] = opener
        return "http://$host:$port/cast/$sessionToken/media/$itemId"
    }

    fun registerArtworkFile(file: File, mimeType: String = DEFAULT_IMAGE_MIME_TYPE): String? {
        if (!file.isFile) return null
        return registerArtworkOpener { rangeHeader, isHead ->
            openFileResource(file, mimeType, rangeHeader, isHead)
        }
    }

    fun registerArtworkOpener(opener: ResourceOpener): String? {
        val (host, port) = ensureStarted() ?: return null
        val artId = UUID.randomUUID().toString().replace("-", "")
        artworkHandlers[artId] = opener
        return "http://$host:$port/cast/$sessionToken/artwork/$artId"
    }

    fun clearRegistrations() {
        mediaHandlers.clear()
        artworkHandlers.clear()
    }

    fun stop() {
        synchronized(lock) {
            mediaHandlers.clear()
            artworkHandlers.clear()
            sessionToken = ""
            boundHost = null
            boundPort = 0

            val sock = serverSocket
            serverSocket = null
            if (sock != null) {
                try {
                    sock.close()
                } catch (_: Throwable) {
                }
            }

            acceptThread?.interrupt()
            acceptThread = null

            workerPool?.shutdownNow()
            workerPool = null
        }
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed && !Thread.currentThread().isInterrupted) {
            val client = try {
                socket.accept()
            } catch (_: SocketException) {
                break
            } catch (t: Throwable) {
                if (!socket.isClosed) {
                    onLogWarn("LocalCastHttpServer accept error", t)
                }
                break
            }
            val pool = workerPool
            if (pool == null || pool.isShutdown) {
                runCatching { client.close() }
                break
            }
            pool.execute {
                handleClient(client)
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.use { socket ->
            runCatching {
                socket.soTimeout = SOCKET_READ_TIMEOUT_MS
                socket.tcpNoDelay = true

                val input = BufferedInputStream(socket.getInputStream(), 8192)
                val output = BufferedOutputStream(socket.getOutputStream(), STREAM_BUFFER_BYTES)

                val requestLine = readLineCrLf(input) ?: return
                val parts = requestLine.split(' ').filter { it.isNotBlank() }
                if (parts.size < 2) {
                    writeSimpleResponse(output, 400, "Bad Request")
                    return
                }

                val method = parts[0].uppercase(Locale.US)
                val rawTarget = parts[1].substringBefore('?')

                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLineCrLf(input) ?: break
                    if (line.isEmpty()) break
                    val colonIdx = line.indexOf(':')
                    if (colonIdx > 0) {
                        val name = line.substring(0, colonIdx).trim().lowercase(Locale.US)
                        val value = line.substring(colonIdx + 1).trim()
                        headers[name] = value
                    }
                }

                if (method != "GET" && method != "HEAD") {
                    writeSimpleResponse(
                        output = output,
                        code = 405,
                        reason = "Method Not Allowed",
                        extraHeaders = mapOf("Allow" to "GET, HEAD"),
                    )
                    return
                }

                val activeToken = sessionToken
                if (activeToken.isEmpty() || rawTarget.contains("..")) {
                    writeSimpleResponse(output, 403, "Forbidden")
                    return
                }

                val segments = rawTarget.trimStart('/').split('/')
                if (segments.size != 4 || segments[0] != "cast") {
                    writeSimpleResponse(output, 403, "Forbidden")
                    return
                }
                if (!constantTimeEquals(segments[1], activeToken)) {
                    writeSimpleResponse(output, 403, "Forbidden")
                    return
                }

                val kind = segments[2]
                val itemId = segments[3]
                val opener = when (kind) {
                    "media" -> mediaHandlers[itemId]
                    "artwork" -> artworkHandlers[itemId]
                    else -> null
                }
                if (opener == null) {
                    writeSimpleResponse(output, 404, "Not Found")
                    return
                }

                val isHead = method == "HEAD"
                val rangeHeader = headers["range"]
                val resource = opener.open(rangeHeader, isHead)
                if (resource == null) {
                    writeSimpleResponse(output, 404, "Not Found")
                    return
                }

                resource.use { res ->
                    writeResourceResponse(output, res, isHead)
                }
            }
        }
    }

    private fun writeResourceResponse(
        output: OutputStream,
        resource: OpenedResource,
        isHead: Boolean,
    ) {
        val headerBuilder = StringBuilder(256)
        headerBuilder.append("HTTP/1.1 ")
            .append(resource.statusCode)
            .append(' ')
            .append(resource.statusMessage)
            .append("\r\n")
        headerBuilder.append("Content-Type: ").append(resource.mimeType).append("\r\n")
        headerBuilder.append("Accept-Ranges: bytes\r\n")
        if (resource.contentLength != null) {
            headerBuilder.append("Content-Length: ").append(resource.contentLength).append("\r\n")
        }
        if (resource.contentRange != null) {
            headerBuilder.append("Content-Range: ").append(resource.contentRange).append("\r\n")
        }
        headerBuilder.append("transferMode.dlna.org: Streaming\r\n")
        headerBuilder.append("contentFeatures.dlna.org: ").append(DLNA_CONTENT_FEATURES).append("\r\n")
        headerBuilder.append("Cache-Control: no-store\r\n")
        headerBuilder.append("Connection: close\r\n\r\n")

        output.write(headerBuilder.toString().toByteArray(Charsets.US_ASCII))
        if (isHead || resource.statusCode == 416 || resource.input == null) {
            output.flush()
            return
        }

        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        val inputStream = resource.input
        while (true) {
            val read = inputStream.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    private fun writeSimpleResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val sb = StringBuilder(128)
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        sb.append("Content-Length: 0\r\n")
        for ((k, v) in extraHeaders) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        output.write(sb.toString().toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    private fun readLineCrLf(input: InputStream): String? {
        val bytes = ArrayList<Byte>(128)
        while (bytes.size < MAX_HEADER_LINE_BYTES) {
            val b = input.read()
            if (b == -1) {
                return if (bytes.isEmpty()) null else String(bytes.toByteArray(), Charsets.ISO_8859_1)
            }
            if (b == '\n'.code) {
                val size = bytes.size
                if (size > 0 && bytes[size - 1] == '\r'.code.toByte()) {
                    bytes.removeAt(size - 1)
                }
                return String(bytes.toByteArray(), Charsets.ISO_8859_1)
            }
            bytes.add(b.toByte())
        }
        return String(bytes.toByteArray(), Charsets.ISO_8859_1)
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        val sb = StringBuilder(32)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    companion object {
        const val DEFAULT_AUDIO_MIME_TYPE = "audio/mp4"
        const val DEFAULT_IMAGE_MIME_TYPE = "image/jpeg"
        const val DLNA_CONTENT_FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        private const val STREAM_BUFFER_BYTES = 16 * 1024
        private const val SOCKET_READ_TIMEOUT_MS = 30_000
        private const val MAX_HEADER_LINE_BYTES = 8192
        private const val REMOTE_CONNECT_TIMEOUT_MS = 15_000
        private const val REMOTE_READ_TIMEOUT_MS = 45_000
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private val HEX_CHARS = "0123456789abcdef".toCharArray()

        private val DISALLOWED_IFACE_PREFIXES = listOf(
            "lo", "rmnet", "ccmni", "pdp", "wwan", "v4-", "tun", "tap", "ppp", "dummy", "sit", "ip6tnl",
        )

        fun openFileResource(
            file: File,
            mimeType: String,
            rangeHeader: String?,
            isHead: Boolean,
        ): OpenedResource? {
            if (!file.isFile) return null
            val totalLength = file.length()
            val range = parseRange(rangeHeader, totalLength)
            if (range == ParsedRange.Unsatisfiable) {
                return OpenedResource(
                    statusCode = 416,
                    statusMessage = "Range Not Satisfiable",
                    mimeType = mimeType,
                    contentLength = 0L,
                    contentRange = "bytes */$totalLength",
                )
            }
            val valid = range as? ParsedRange.Valid
            val start = valid?.start ?: 0L
            val end = valid?.end ?: (totalLength - 1L).coerceAtLeast(-1L)
            val contentLength = if (end >= start) end - start + 1L else 0L
            val stream = if (isHead || contentLength == 0L) {
                null
            } else {
                val fis = file.inputStream()
                try {
                    skipFully(fis, start)
                    BoundedInputStream(fis, contentLength)
                } catch (t: Throwable) {
                    runCatching { fis.close() }
                    throw t
                }
            }
            return OpenedResource(
                statusCode = if (valid == null) 200 else 206,
                statusMessage = if (valid == null) "OK" else "Partial Content",
                mimeType = mimeType,
                contentLength = contentLength,
                contentRange = valid?.let { "bytes $start-$end/$totalLength" },
                input = stream,
            )
        }

        fun openByteArrayResource(
            data: ByteArray,
            mimeType: String,
            rangeHeader: String?,
            isHead: Boolean,
        ): OpenedResource {
            val totalLength = data.size.toLong()
            val range = parseRange(rangeHeader, totalLength)
            if (range == ParsedRange.Unsatisfiable) {
                return OpenedResource(
                    statusCode = 416,
                    statusMessage = "Range Not Satisfiable",
                    mimeType = mimeType,
                    contentLength = 0L,
                    contentRange = "bytes */$totalLength",
                )
            }
            val valid = range as? ParsedRange.Valid
            val start = valid?.start ?: 0L
            val end = valid?.end ?: (totalLength - 1L).coerceAtLeast(-1L)
            val contentLength = if (end >= start) end - start + 1L else 0L
            val stream = if (isHead || contentLength == 0L) {
                null
            } else {
                ByteArrayInputStream(data, start.toInt(), contentLength.toInt())
            }
            return OpenedResource(
                statusCode = if (valid == null) 200 else 206,
                statusMessage = if (valid == null) "OK" else "Partial Content",
                mimeType = mimeType,
                contentLength = contentLength,
                contentRange = valid?.let { "bytes $start-$end/$totalLength" },
                input = stream,
            )
        }

        fun openStreamWithLength(
            inputProvider: () -> InputStream?,
            totalLength: Long?,
            mimeType: String,
            rangeHeader: String?,
            isHead: Boolean,
        ): OpenedResource? {
            val range = parseRange(rangeHeader, totalLength)
            if (range == ParsedRange.Unsatisfiable) {
                return OpenedResource(
                    statusCode = 416,
                    statusMessage = "Range Not Satisfiable",
                    mimeType = mimeType,
                    contentLength = 0L,
                    contentRange = totalLength?.let { "bytes */$it" },
                )
            }
            val valid = range as? ParsedRange.Valid
            val start = valid?.start ?: 0L
            val end = valid?.end ?: totalLength?.minus(1L)
            val contentLength = end?.let { (it - start + 1L).coerceAtLeast(0L) } ?: totalLength
            val stream = if (isHead) {
                null
            } else {
                val raw = inputProvider() ?: return null
                skipFully(raw, start)
                BoundedInputStream(raw, if (valid != null && end != null) contentLength else null)
            }
            return OpenedResource(
                statusCode = if (valid == null) 200 else 206,
                statusMessage = if (valid == null) "OK" else "Partial Content",
                mimeType = mimeType,
                contentLength = contentLength,
                contentRange = if (valid != null && end != null && totalLength != null) {
                    "bytes $start-$end/$totalLength"
                } else {
                    null
                },
                input = stream,
            )
        }

        fun openRemoteHttpResource(
            remoteUrl: String,
            fallbackMimeType: String,
            rangeHeader: String?,
            isHead: Boolean,
        ): OpenedResource? {
            if (SubsonicClient.isLanHttpUrl(remoteUrl)) {
                return openLanHttpResource(remoteUrl, fallbackMimeType, rangeHeader, isHead)
            }
            val method = if (isHead) "HEAD" else "GET"
            var connection = openHttpConnection(remoteUrl, method, rangeHeader)
            return runCatching {
                var responseCode = connection.responseCode
                if (isHead && (responseCode == 405 || responseCode == 501)) {
                    connection.disconnect()
                    connection = openHttpConnection(remoteUrl, "GET", rangeHeader)
                    responseCode = connection.responseCode
                }
                if (responseCode == HTTP_RANGE_NOT_SATISFIABLE) {
                    val cr = connection.getHeaderField("Content-Range")
                    connection.disconnect()
                    return@runCatching OpenedResource(
                        statusCode = 416,
                        statusMessage = "Range Not Satisfiable",
                        mimeType = fallbackMimeType,
                        contentLength = 0L,
                        contentRange = cr,
                    )
                }
                if (responseCode >= HttpURLConnection.HTTP_BAD_REQUEST) {
                    connection.disconnect()
                    return@runCatching null
                }
                val contentLength = connection.getHeaderFieldLong("Content-Length", -1L).takeIf { it >= 0L }
                val mime = connection.contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }
                    ?: fallbackMimeType
                val contentRange = connection.getHeaderField("Content-Range")
                if (isHead) {
                    connection.disconnect()
                    OpenedResource(
                        statusCode = if (responseCode == HttpURLConnection.HTTP_PARTIAL) 206 else 200,
                        statusMessage = if (responseCode == HttpURLConnection.HTTP_PARTIAL) "Partial Content" else "OK",
                        mimeType = mime,
                        contentLength = contentLength,
                        contentRange = contentRange,
                        input = null,
                    )
                } else {
                    OpenedResource(
                        statusCode = if (responseCode == HttpURLConnection.HTTP_PARTIAL) 206 else 200,
                        statusMessage = if (responseCode == HttpURLConnection.HTTP_PARTIAL) "Partial Content" else "OK",
                        mimeType = mime,
                        contentLength = contentLength,
                        contentRange = contentRange,
                        input = connection.inputStream,
                        onClose = connection::disconnect,
                    )
                }
            }.getOrElse {
                connection.disconnect()
                null
            }
        }

        private fun openLanHttpResource(
            remoteUrl: String,
            fallbackMimeType: String,
            rangeHeader: String?,
            isHead: Boolean,
        ): OpenedResource? {
            val uri = runCatching { URI(remoteUrl) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            val port = if (uri.port > 0) uri.port else 80
            val path = buildString {
                append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
                uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
            }
            val socket = Socket()
            return runCatching {
                socket.connect(InetSocketAddress(InetAddress.getByName(host), port), REMOTE_CONNECT_TIMEOUT_MS)
                socket.soTimeout = REMOTE_READ_TIMEOUT_MS
                val method = if (isHead) "HEAD" else "GET"
                val req = buildString {
                    append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                    append("Host: ").append(host)
                    if (uri.port > 0) append(':').append(port)
                    append("\r\n")
                    append("User-Agent: OzonePlayer Cast/1.0\r\n")
                    append("Accept-Encoding: identity\r\n")
                    rangeHeader?.let { append("Range: ").append(it).append("\r\n") }
                    append("Connection: close\r\n\r\n")
                }
                val out = socket.getOutputStream()
                out.write(req.toByteArray(Charsets.UTF_8))
                out.flush()

                val input = BufferedInputStream(socket.getInputStream(), 16_384)
                val statusLine = LanCleartextHttpDataSource.readHeaderLine(input) ?: run {
                    socket.close()
                    return@runCatching null
                }
                val responseCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: run {
                    socket.close()
                    return@runCatching null
                }
                if (isHead && (responseCode == 405 || responseCode == 501)) {
                    socket.close()
                    return@runCatching openLanHttpResource(remoteUrl, fallbackMimeType, rangeHeader, isHead = false)
                }
                val headers = HashMap<String, String>()
                while (true) {
                    val line = LanCleartextHttpDataSource.readHeaderLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase(Locale.US)] =
                            line.substring(colon + 1).trim()
                    }
                }
                if (responseCode == HTTP_RANGE_NOT_SATISFIABLE) {
                    socket.close()
                    return@runCatching OpenedResource(
                        statusCode = 416,
                        statusMessage = "Range Not Satisfiable",
                        mimeType = fallbackMimeType,
                        contentLength = 0L,
                        contentRange = headers["content-range"],
                    )
                }
                if (responseCode >= HttpURLConnection.HTTP_BAD_REQUEST) {
                    socket.close()
                    return@runCatching null
                }
                val contentLength = headers["content-length"]?.toLongOrNull()?.takeIf { it >= 0L }
                val mime = headers["content-type"]?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }
                    ?: fallbackMimeType
                val contentRange = headers["content-range"]
                if (isHead) {
                    socket.close()
                    OpenedResource(
                        statusCode = if (responseCode == HttpURLConnection.HTTP_PARTIAL) 206 else 200,
                        statusMessage = if (responseCode == HttpURLConnection.HTTP_PARTIAL) "Partial Content" else "OK",
                        mimeType = mime,
                        contentLength = contentLength,
                        contentRange = contentRange,
                        input = null,
                    )
                } else {
                    OpenedResource(
                        statusCode = if (responseCode == HttpURLConnection.HTTP_PARTIAL) 206 else 200,
                        statusMessage = if (responseCode == HttpURLConnection.HTTP_PARTIAL) "Partial Content" else "OK",
                        mimeType = mime,
                        contentLength = contentLength,
                        contentRange = contentRange,
                        input = input,
                        onClose = { runCatching { socket.close() } },
                    )
                }
            }.getOrElse {
                runCatching { socket.close() }
                null
            }
        }

        private fun openHttpConnection(
            remoteUrl: String,
            method: String,
            rangeHeader: String?,
        ): HttpURLConnection =
            (URL(remoteUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = REMOTE_CONNECT_TIMEOUT_MS
                readTimeout = REMOTE_READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "OzonePlayer Cast/1.0")
                rangeHeader?.let { setRequestProperty("Range", it) }
            }

        private fun parseRange(
            header: String?,
            length: Long?,
        ): ParsedRange? {
            if (header.isNullOrBlank()) return null
            val trimmed = header.trim()
            if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
            val rangeSpec = trimmed.substring(6).substringBefore(',').trim()
            val dashIndex = rangeSpec.indexOf('-')
            if (dashIndex < 0) return ParsedRange.Unsatisfiable
            val startText = rangeSpec.substring(0, dashIndex).trim()
            val endText = rangeSpec.substring(dashIndex + 1).trim()

            val start: Long
            val end: Long?
            if (startText.isEmpty()) {
                val suffixLength = endText.toLongOrNull()?.takeIf { it > 0L } ?: return ParsedRange.Unsatisfiable
                val knownLength = length ?: return null
                if (knownLength <= 0L) return ParsedRange.Unsatisfiable
                start = max(0L, knownLength - suffixLength)
                end = knownLength - 1L
            } else {
                start = startText.toLongOrNull()?.takeIf { it >= 0L } ?: return ParsedRange.Unsatisfiable
                end = if (endText.isEmpty()) {
                    length?.minus(1L)
                } else {
                    val requestedEnd = endText.toLongOrNull() ?: return ParsedRange.Unsatisfiable
                    length?.let { min(requestedEnd, it - 1L) } ?: requestedEnd
                }
            }

            if (length != null && start >= length) return ParsedRange.Unsatisfiable
            if (end != null && end < start) return ParsedRange.Unsatisfiable
            return ParsedRange.Valid(start, end)
        }

        fun defaultWifiLanIpv4Address(): String? {
            val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }
                .getOrDefault(emptyList())
            val candidates = interfaces
                .asSequence()
                .filter { iface ->
                    runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false) &&
                        DISALLOWED_IFACE_PREFIXES.none { prefix ->
                            iface.name.lowercase(Locale.US).startsWith(prefix)
                        }
                }
                .flatMap { iface ->
                    val priority = when {
                        iface.name.startsWith("wlan", ignoreCase = true) ||
                            iface.name.startsWith("wifi", ignoreCase = true) -> 0
                        iface.name.startsWith("eth", ignoreCase = true) -> 1
                        iface.name.startsWith("ap", ignoreCase = true) -> 2
                        else -> 3
                    }
                    iface.inetAddresses.toList().asSequence().map { priority to it }
                }
                .mapNotNull { (priority, addr) ->
                    val v4 = addr as? Inet4Address ?: return@mapNotNull null
                    if (v4.isLoopbackAddress || v4.isLinkLocalAddress || !v4.isSiteLocalAddress) return@mapNotNull null
                    priority to (v4.hostAddress ?: return@mapNotNull null)
                }
                .sortedBy { it.first }
                .toList()
            return candidates.firstOrNull()?.second
        }

        private fun skipFully(input: InputStream, bytes: Long) {
            var remaining = bytes
            while (remaining > 0L) {
                val skipped = input.skip(remaining)
                if (skipped <= 0L) {
                    if (input.read() == -1) return
                    remaining--
                } else {
                    remaining -= skipped
                }
            }
        }
    }

    private class BoundedInputStream(
        private val source: InputStream,
        private var remaining: Long?,
    ) : InputStream() {
        override fun read(): Int {
            val rem = remaining ?: return source.read()
            if (rem <= 0L) return -1
            val value = source.read()
            if (value >= 0) remaining = rem - 1L
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val rem = remaining ?: return source.read(b, off, len)
            if (rem <= 0L) return -1
            val toRead = min(len.toLong(), rem).toInt()
            val count = source.read(b, off, toRead)
            if (count > 0) remaining = rem - count
            return count
        }

        override fun close() {
            source.close()
        }
    }
}
