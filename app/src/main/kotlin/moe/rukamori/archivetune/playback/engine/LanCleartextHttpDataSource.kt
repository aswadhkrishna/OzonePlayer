/*
 * Ozone Player (2026)
 * Media3 DataSource for LAN cleartext HTTP/1.1 servers (e.g. local http://192.168.x.x Navidrome)
 * without relaxing Android's network_security_config.xml <base-config cleartextTrafficPermitted="false">.
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(UnstableApi::class)

package moe.rukamori.archivetune.playback.engine

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.subsonic.SubsonicClient
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.Locale

class LanCleartextHttpDataSource : BaseDataSource(/* isNetwork = */ true) {
    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = LanCleartextHttpDataSource()
    }

    private var activeSpec: DataSpec? = null
    private var socket: Socket? = null
    private var inputStream: InputStream? = null
    private var currentUri: Uri? = null
    private var currentHeaders: Map<String, List<String>> = emptyMap()
    private var bytesToRead: Long = C.LENGTH_UNSET.toLong()
    private var bytesRead: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        activeSpec = dataSpec
        transferInitializing(dataSpec)

        val uri = dataSpec.uri
        val initialUri = runCatching { URI(uri.toString()) }.getOrElse { err ->
            throw HttpDataSource.HttpDataSourceException(
                "Invalid LAN HTTP URI: ${ExternalSourceRedactor.redactUrl(uri.toString())}",
                IOException(err),
                dataSpec,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN,
            )
        }

        return openInternal(dataSpec, uri, initialUri, redirectsRemaining = 3)
    }

    private fun openInternal(
        dataSpec: DataSpec,
        androidUri: Uri,
        javaUri: URI,
        redirectsRemaining: Int,
    ): Long {
        val scheme = javaUri.scheme?.lowercase(Locale.US)
        val host = javaUri.host.orEmpty()
        if (scheme != "http" || !SubsonicClient.isLanHost(host)) {
            throw HttpDataSource.HttpDataSourceException(
                "Refused cleartext HTTP to non-LAN host: $host",
                dataSpec,
                PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN,
            )
        }

        val port = if (javaUri.port > 0) javaUri.port else 80
        val path = buildString {
            append(javaUri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
            javaUri.rawQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
        }

        val sock = Socket()
        try {
            sock.connect(InetSocketAddress(InetAddress.getByName(host), port), CONNECT_TIMEOUT_MS)
            sock.soTimeout = READ_TIMEOUT_MS

            val req = buildString {
                append("GET ").append(path).append(" HTTP/1.1\r\n")
                append("Host: ").append(host)
                if (javaUri.port > 0) append(':').append(port)
                append("\r\n")
                append("User-Agent: OzonePlayer/1.0\r\n")
                append("Accept-Encoding: identity\r\n")
                if (dataSpec.position > 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) {
                    append("Range: bytes=").append(dataSpec.position).append('-')
                    if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                        append(dataSpec.position + dataSpec.length - 1L)
                    }
                    append("\r\n")
                }
                for ((k, v) in dataSpec.httpRequestHeaders) {
                    if (!k.equals("Host", ignoreCase = true) && !k.equals("Connection", ignoreCase = true)) {
                        append(k).append(": ").append(v).append("\r\n")
                    }
                }
                append("Connection: close\r\n\r\n")
            }

            val out = sock.getOutputStream()
            out.write(req.toByteArray(Charsets.UTF_8))
            out.flush()

            val input = BufferedInputStream(sock.getInputStream(), 16_384)
            val statusLine = readHeaderLine(input)
                ?: throw IOException("Empty HTTP response from $host:$port")
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: throw IOException("Malformed HTTP status line")

            val headers = LinkedHashMap<String, MutableList<String>>()
            while (true) {
                val line = readHeaderLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim()
                    val value = line.substring(colon + 1).trim()
                    headers.getOrPut(key) { mutableListOf() }.add(value)
                }
            }

            if (statusCode in listOf(301, 302, 303, 307, 308) && redirectsRemaining > 0) {
                val location = firstHeaderValue(headers, "Location")
                if (!location.isNullOrBlank()) {
                    runCatching { sock.close() }
                    val nextJavaUri = javaUri.resolve(location)
                    return openInternal(
                        dataSpec = dataSpec,
                        androidUri = androidUri,
                        javaUri = nextJavaUri,
                        redirectsRemaining = redirectsRemaining - 1,
                    )
                }
            }

            if (statusCode < 200 || statusCode >= 300) {
                sock.close()
                throw HttpDataSource.InvalidResponseCodeException(
                    statusCode,
                    statusLine,
                    null,
                    headers,
                    dataSpec,
                    ByteArray(0),
                )
            }

            val contentLengthHeader = firstHeaderValue(headers, "Content-Length")
                ?.toLongOrNull()
                ?.takeIf { it >= 0L }

            val contentRange = firstHeaderValue(headers, "Content-Range")?.let(::parseContentRange)
            val transferEncoding = firstHeaderValue(headers, "Transfer-Encoding").orEmpty()

            val bodyStream: InputStream = if (transferEncoding.contains("chunked", ignoreCase = true)) {
                ChunkedHttpInputStream(input)
            } else {
                input
            }

            // If server returned 200 instead of 206 when a non-zero offset was requested, skip cleanly.
            if (statusCode == 200 && dataSpec.position > 0L) {
                skipFully(bodyStream, dataSpec.position)
            }

            val rangeLength = contentRange?.let { (start, end) ->
                if (end != null && end >= start) (end - start + 1L) else null
            }

            bytesToRead = when {
                dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
                statusCode == 206 && contentLengthHeader != null -> contentLengthHeader
                statusCode == 206 && rangeLength != null -> rangeLength
                contentLengthHeader != null && statusCode == 200 && dataSpec.position > 0L ->
                    (contentLengthHeader - dataSpec.position).coerceAtLeast(0L)
                contentLengthHeader != null -> contentLengthHeader
                else -> C.LENGTH_UNSET.toLong()
            }
            bytesRead = 0L
            socket = sock
            inputStream = bodyStream
            currentUri = androidUri
            currentHeaders = headers
            opened = true
            transferStarted(dataSpec)
            return bytesToRead
        } catch (e: HttpDataSource.HttpDataSourceException) {
            runCatching { sock.close() }
            throw e
        } catch (e: IOException) {
            runCatching { sock.close() }
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN,
            )
        }
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (length == 0) return 0
        val stream = inputStream ?: return C.RESULT_END_OF_INPUT
        if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val remaining = bytesToRead - bytesRead
            if (remaining <= 0L) return C.RESULT_END_OF_INPUT
            val toRead = minOf(length.toLong(), remaining).toInt()
            val read = try {
                stream.read(buffer, offset, toRead)
            } catch (e: IOException) {
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    e,
                    activeSpec ?: DataSpec(Uri.EMPTY),
                    HttpDataSource.HttpDataSourceException.TYPE_READ,
                )
            }
            if (read == -1) {
                if (bytesToRead != C.LENGTH_UNSET.toLong() && bytesRead < bytesToRead) {
                    throw HttpDataSource.HttpDataSourceException.createForIOException(
                        EOFException("Unexpected EOF on LAN stream"),
                        activeSpec ?: DataSpec(Uri.EMPTY),
                        HttpDataSource.HttpDataSourceException.TYPE_READ,
                    )
                }
                return C.RESULT_END_OF_INPUT
            }
            bytesRead += read
            bytesTransferred(read)
            return read
        } else {
            val read = try {
                stream.read(buffer, offset, length)
            } catch (e: IOException) {
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    e,
                    activeSpec ?: DataSpec(Uri.EMPTY),
                    HttpDataSource.HttpDataSourceException.TYPE_READ,
                )
            }
            if (read == -1) return C.RESULT_END_OF_INPUT
            bytesRead += read
            bytesTransferred(read)
            return read
        }
    }

    override fun getUri(): Uri? = currentUri

    override fun getResponseHeaders(): Map<String, List<String>> = currentHeaders

    override fun close() {
        currentUri = null
        currentHeaders = emptyMap()
        try {
            inputStream?.close()
        } catch (_: Throwable) {
        } finally {
            inputStream = null
        }
        try {
            socket?.close()
        } catch (_: Throwable) {
        } finally {
            socket = null
        }
        if (opened) {
            opened = false
            transferEnded()
        }
        activeSpec = null
    }

    private class ChunkedHttpInputStream(
        private val upstream: InputStream,
    ) : InputStream() {
        private var chunkRemaining = 0
        private var eof = false

        override fun read(): Int {
            val single = ByteArray(1)
            val n = read(single, 0, 1)
            return if (n == -1) -1 else single[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (eof) return -1
            if (chunkRemaining == 0) {
                val line = readHeaderLine(upstream)?.substringBefore(';')?.trim() ?: run {
                    eof = true
                    return -1
                }
                val nextSize = line.toIntOrNull(16) ?: run {
                    eof = true
                    return -1
                }
                if (nextSize == 0) {
                    eof = true
                    return -1
                }
                chunkRemaining = nextSize
            }
            val n = upstream.read(b, off, minOf(len, chunkRemaining))
            if (n <= 0) {
                eof = true
                return -1
            }
            chunkRemaining -= n
            if (chunkRemaining == 0) {
                readHeaderLine(upstream) // consume trailing CRLF after chunk
            }
            return n
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 20_000
        private val CONTENT_RANGE_REGEX = Regex("""(?i)^bytes\s+(\d+)-(\d+|\*)/(\d+|\*)$""")

        internal fun firstHeaderValue(
            headers: Map<String, List<String>>,
            name: String,
        ): String? =
            headers.entries
                .firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value
                ?.firstOrNull()

        internal fun parseContentRange(header: String?): Pair<Long, Long?>? {
            val match = header?.trim()?.let(CONTENT_RANGE_REGEX::matchEntire) ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull()
            return start to end
        }

        internal fun readHeaderLine(input: InputStream): String? {
            val out = ByteArrayOutputStream(128)
            var prev = -1
            while (true) {
                val b = input.read()
                if (b == -1) {
                    return if (out.size() == 0) null else out.toByteArray().toString(Charsets.UTF_8).trimEnd('\r')
                }
                if (b == '\n'.code) {
                    val bytes = out.toByteArray()
                    val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                    return String(bytes, 0, len, Charsets.UTF_8)
                }
                out.write(b)
                prev = b
            }
        }

        private fun skipFully(input: InputStream, bytes: Long) {
            var remaining = bytes
            val buf = ByteArray(8192)
            while (remaining > 0L) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n <= 0) break
                remaining -= n
            }
        }
    }
}
