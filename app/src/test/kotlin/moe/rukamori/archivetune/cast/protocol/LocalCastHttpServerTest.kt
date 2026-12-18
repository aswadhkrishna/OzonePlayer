/*
 * Ozone Player (2026)
 * Unit tests for zero-dependency LocalCastHttpServer.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

class LocalCastHttpServerTest {
    private val servers = mutableListOf<LocalCastHttpServer>()
    private val tempFiles = mutableListOf<File>()

    @After
    fun tearDown() {
        servers.forEach { it.stop() }
        servers.clear()
        tempFiles.forEach { it.delete() }
        tempFiles.clear()
    }

    private fun startLoopbackServer(): LocalCastHttpServer =
        LocalCastHttpServer(lanAddressProvider = { "127.0.0.1" }).also {
            servers.add(it)
        }

    private fun createTempFlacFile(sizeBytes: Int): Pair<File, ByteArray> {
        val bytes = ByteArray(sizeBytes) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        val file = Files.createTempFile("ozone_cast_test_", ".flac").toFile()
        file.writeBytes(bytes)
        tempFiles.add(file)
        return file to bytes
    }

    @Test
    fun `HEAD returns accurate metadata and DLNA headers with empty body`() {
        val server = startLoopbackServer()
        val (file, _) = createTempFlacFile(40_000)
        val mediaUrl = server.registerMediaFile(file, "audio/flac")
        assertNotNull(mediaUrl)

        val conn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
        }
        try {
            assertEquals(200, conn.responseCode)
            assertEquals("audio/flac", conn.getHeaderField("Content-Type"))
            assertEquals("40000", conn.getHeaderField("Content-Length"))
            assertEquals("bytes", conn.getHeaderField("Accept-Ranges"))
            assertEquals("Streaming", conn.getHeaderField("transferMode.dlna.org"))
            assertEquals(LocalCastHttpServer.DLNA_CONTENT_FEATURES, conn.getHeaderField("contentFeatures.dlna.org"))

            val body = conn.inputStream.readBytes()
            assertEquals(0, body.size)
        } finally {
            conn.disconnect()
        }
    }

    @Test
    fun `GET streams multi-chunk local file accurately`() {
        val server = startLoopbackServer()
        // Larger than 16 KiB stream buffer to exercise chunked streaming loop
        val (file, expected) = createTempFlacFile(72_500)
        val mediaUrl = server.registerMediaFile(file, "audio/flac")!!

        val conn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
        }
        try {
            assertEquals(200, conn.responseCode)
            assertEquals("72500", conn.getHeaderField("Content-Length"))
            val actual = conn.inputStream.readBytes()
            assertArrayEquals(expected, actual)
        } finally {
            conn.disconnect()
        }
    }

    @Test
    fun `Range header serves 206 Partial Content for bounded, open-ended, and suffix ranges`() {
        val server = startLoopbackServer()
        val (file, expected) = createTempFlacFile(10_000)
        val mediaUrl = server.registerMediaFile(file, "audio/mp4")!!

        // 1. Bounded range: bytes=128-383 (256 bytes)
        val boundedConn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=128-383")
        }
        try {
            assertEquals(206, boundedConn.responseCode)
            assertEquals("bytes 128-383/10000", boundedConn.getHeaderField("Content-Range"))
            assertEquals("256", boundedConn.getHeaderField("Content-Length"))
            assertArrayEquals(expected.copyOfRange(128, 384), boundedConn.inputStream.readBytes())
        } finally {
            boundedConn.disconnect()
        }

        // 2. Open-ended range: bytes=9500-
        val openEndConn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=9500-")
        }
        try {
            assertEquals(206, openEndConn.responseCode)
            assertEquals("bytes 9500-9999/10000", openEndConn.getHeaderField("Content-Range"))
            assertEquals("500", openEndConn.getHeaderField("Content-Length"))
            assertArrayEquals(expected.copyOfRange(9500, 10000), openEndConn.inputStream.readBytes())
        } finally {
            openEndConn.disconnect()
        }

        // 3. Suffix range: bytes=-64
        val suffixConn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=-64")
        }
        try {
            assertEquals(206, suffixConn.responseCode)
            assertEquals("bytes 9936-9999/10000", suffixConn.getHeaderField("Content-Range"))
            assertEquals("64", suffixConn.getHeaderField("Content-Length"))
            assertArrayEquals(expected.copyOfRange(9936, 10000), suffixConn.inputStream.readBytes())
        } finally {
            suffixConn.disconnect()
        }
    }

    @Test
    fun `unsatisfiable Range returns 416 with Content-Range star`() {
        val server = startLoopbackServer()
        val (file, _) = createTempFlacFile(1024)
        val mediaUrl = server.registerMediaFile(file, "audio/mpeg")!!

        val conn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=5000-")
        }
        try {
            assertEquals(416, conn.responseCode)
            assertEquals("bytes */1024", conn.getHeaderField("Content-Range"))
        } finally {
            conn.disconnect()
        }
    }

    @Test
    fun `invalid session token is rejected with 403 Forbidden`() {
        val server = startLoopbackServer()
        val (file, _) = createTempFlacFile(512)
        val mediaUrl = server.registerMediaFile(file, "audio/flac")!!
        val validToken = server.sessionToken
        assertTrue(validToken.length >= 32)

        val forgedUrl = mediaUrl.replace(validToken, "0".repeat(validToken.length))
        val forgedConn = (URL(forgedUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
        }
        try {
            assertEquals(403, forgedConn.responseCode)
        } finally {
            forgedConn.disconnect()
        }

        val unknownItemUrl = "http://127.0.0.1:${server.boundPort}/cast/$validToken/media/nonexistent"
        val missingConn = (URL(unknownItemUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
        }
        try {
            assertEquals(404, missingConn.responseCode)
        } finally {
            missingConn.disconnect()
        }
    }

    @Test
    fun `stop clears session token and shuts down listener`() {
        val server = startLoopbackServer()
        val (file, _) = createTempFlacFile(256)
        assertNotNull(server.registerMediaFile(file, "audio/flac"))
        assertTrue(server.isRunning)

        server.stop()
        assertFalse(server.isRunning)
        assertEquals("", server.sessionToken)
    }
}
