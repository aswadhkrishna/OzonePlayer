/*
 * Ozone Player (2026)
 * JVM Unit Tests for LanCleartextHttpDataSource:
 * - Range: bytes=X- seeking with 206 Partial Content & Content-Range
 * - Transfer-Encoding: chunked de-chunking (transcoded streams)
 * - Refusal of non-LAN cleartext HTTP hosts
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(UnstableApi::class)

package moe.rukamori.archivetune.playback.engine

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class LanCleartextHttpDataSourceTest {
    private fun mockUri(url: String): Uri =
        mockk(relaxed = true) {
            every { this@mockk.toString() } returns url
        }

    @Test
    fun `range seek sends Range header and reads 206 Partial Content with Content-Range`() {
        val fullPayload = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toByteArray(Charsets.US_ASCII)
        val capturedRangeHeader = AtomicReference<String?>()

        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val serverThread = thread(isDaemon = true) {
                server.accept().use { client ->
                    val input = client.getInputStream().bufferedReader()
                    while (true) {
                        val line = input.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Range:", ignoreCase = true)) {
                            capturedRangeHeader.set(line.substringAfter(':').trim())
                        }
                    }
                    val start = 10
                    val slice = fullPayload.copyOfRange(start, fullPayload.size)
                    val headers = buildString {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Type: audio/flac\r\n")
                        append("Content-Range: bytes $start-${fullPayload.size - 1}/${fullPayload.size}\r\n")
                        // Omit Content-Length to exercise Content-Range length calculation fallback as well
                        append("Connection: close\r\n\r\n")
                    }
                    val out = client.getOutputStream()
                    out.write(headers.toByteArray(Charsets.US_ASCII))
                    out.write(slice)
                    out.flush()
                }
            }

            val dataSource = LanCleartextHttpDataSource()
            try {
                val spec = DataSpec.Builder()
                    .setUri(mockUri("http://127.0.0.1:${server.localPort}/rest/stream.view?id=42&format=raw"))
                    .setPosition(10L)
                    .setLength(C.LENGTH_UNSET.toLong())
                    .build()

                val length = dataSource.open(spec)
                assertEquals(26L, length)
                assertEquals("bytes=10-", capturedRangeHeader.get())

                val received = readAll(dataSource)
                assertArrayEquals(fullPayload.copyOfRange(10, fullPayload.size), received)
                assertNotNull(LanCleartextHttpDataSource.parseContentRange("bytes 10-35/36"))
            } finally {
                dataSource.close()
                serverThread.join(2_000)
            }
        }
    }

    @Test
    fun `chunked transfer encoding de-chunks transcode stream cleanly`() {
        val part1 = "OZONE_".toByteArray(Charsets.US_ASCII)
        val part2 = "TRANSCODED_OPUS_".toByteArray(Charsets.US_ASCII)
        val part3 = "STREAM".toByteArray(Charsets.US_ASCII)
        val expected = part1 + part2 + part3

        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val serverThread = thread(isDaemon = true) {
                server.accept().use { client ->
                    val input = client.getInputStream().bufferedReader()
                    while (true) {
                        val line = input.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val out = client.getOutputStream()
                    val header = "HTTP/1.1 200 OK\r\nContent-Type: audio/opus\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    // Include chunk extension on first chunk to test RFC 9112 parsing
                    out.write("${part1.size.toString(16)};ext=1\r\n".toByteArray(Charsets.US_ASCII))
                    out.write(part1)
                    out.write("\r\n".toByteArray(Charsets.US_ASCII))
                    out.write("${part2.size.toString(16)}\r\n".toByteArray(Charsets.US_ASCII))
                    out.write(part2)
                    out.write("\r\n".toByteArray(Charsets.US_ASCII))
                    out.write("${part3.size.toString(16)}\r\n".toByteArray(Charsets.US_ASCII))
                    out.write(part3)
                    out.write("\r\n0\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    out.flush()
                }
            }

            val dataSource = LanCleartextHttpDataSource()
            try {
                val spec = DataSpec.Builder()
                    .setUri(mockUri("http://127.0.0.1:${server.localPort}/rest/stream.view?id=99&format=opus&maxBitRate=192"))
                    .build()

                val length = dataSource.open(spec)
                assertEquals(C.LENGTH_UNSET.toLong(), length)

                // Exercise zero-length read first to ensure it never poisons chunked state
                val zeroBuf = ByteArray(8)
                assertEquals(0, dataSource.read(zeroBuf, 0, 0))

                val received = readAll(dataSource)
                assertArrayEquals(expected, received)
            } finally {
                dataSource.close()
                serverThread.join(2_000)
            }
        }
    }

    @Test
    fun `refuses non-LAN cleartext HTTP host`() {
        val dataSource = LanCleartextHttpDataSource()
        val spec = DataSpec.Builder()
            .setUri(mockUri("http://music.example.com/rest/stream.view?id=1"))
            .build()
        try {
            dataSource.open(spec)
            fail("Expected cleartext refusal for public HTTP host")
        } catch (ex: HttpDataSource.HttpDataSourceException) {
            assertEquals(PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED, ex.errorCode)
            assertTrue(ex.message.orEmpty().contains("non-LAN"))
        } finally {
            dataSource.close()
        }
    }

    private fun readAll(dataSource: LanCleartextHttpDataSource): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(7) // intentionally small buffer across chunk boundaries
        while (true) {
            val n = dataSource.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            if (n > 0) out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
