/*
 * Ozone Player (2026)
 * JVM Unit Tests for Phase 4 Stage A Subsonic / OpenSubsonic / Navidrome client,
 * salted MD5 auth, stream URL building, JSON parsing, LAN detection, and credential redaction.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.external.subsonic

import moe.rukamori.archivetune.external.ExternalServerConfig
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.ExternalStreamFormat
import moe.rukamori.archivetune.external.buildSubsonicMediaId
import moe.rukamori.archivetune.external.extractSubsonicTrackId
import moe.rukamori.archivetune.external.isSubsonicMediaIdOrUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubsonicClientTest {
    private val client = SubsonicClient()

    @Test
    fun `salted MD5 token matches Subsonic specification vector and never emits plaintext password`() {
        // Subsonic API documentation test vector: password = "sesame", salt = "c19b2d"
        val token = SubsonicClient.computeSaltedToken("sesame", "c19b2d")
        assertEquals("26719a1196d2a940705a59634eb18eab", token)

        val creds = SubsonicCredentials(
            serverUrl = "https://music.example.com/rest/",
            username = "alice",
            password = "sesame",
            salt = "c19b2d",
        )
        val url = client.buildRestUrl(creds, "ping.view")
        assertTrue(url.startsWith("https://music.example.com/rest/ping.view?"))
        assertTrue(url.contains("u=alice"))
        assertTrue(url.contains("t=26719a1196d2a940705a59634eb18eab"))
        assertTrue(url.contains("s=c19b2d"))
        assertTrue(url.contains("v=1.16.1"))
        assertTrue(url.contains("f=json"))
        assertFalse("Must never use plaintext password parameter", url.contains("&p=") || url.contains("?p="))
        assertFalse("Must never leak raw password in URL", url.contains("sesame"))
    }

    @Test
    fun `buildStreamUrl supports lossless raw and bitrate-capped transcode`() {
        val creds = SubsonicCredentials(
            serverUrl = "http://192.168.1.50:4533",
            username = "aswadh",
            password = "secret",
            salt = "abc123",
        )

        val rawUrl = client.buildStreamUrl(creds, trackId = "tr_42", format = ExternalStreamFormat.RAW)
        assertTrue(rawUrl.startsWith("http://192.168.1.50:4533/rest/stream.view?"))
        assertTrue(rawUrl.contains("id=tr_42"))
        assertTrue(rawUrl.contains("format=raw"))
        assertFalse(rawUrl.contains("maxBitRate="))
        assertFalse("stream.view URL should not include f=json", rawUrl.contains("f=json"))

        val mp3Url = client.buildStreamUrl(creds, trackId = "tr_42", format = ExternalStreamFormat.MP3_320)
        assertTrue(mp3Url.contains("format=mp3"))
        assertTrue(mp3Url.contains("maxBitRate=320"))
    }

    @Test
    fun `parsePingResponse handles OpenSubsonic Navidrome ok and error payloads`() {
        val okJson = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "type": "navidrome",
                "serverVersion": "0.54.3",
                "openSubsonic": true
              }
            }
        """.trimIndent()
        val ok = SubsonicClient.parsePingResponse(okJson, latencyMs = 19L)
        assertTrue(ok.ok)
        assertEquals(19L, ok.latencyMs)
        assertEquals("1.16.1", ok.apiVersion)
        assertEquals("navidrome", ok.serverType)
        assertEquals("0.54.3", ok.serverVersion)
        assertTrue(ok.openSubsonic)

        val failJson = """
            {
              "subsonic-response": {
                "status": "failed",
                "version": "1.16.1",
                "error": {
                  "code": 40,
                  "message": "Wrong username or password"
                }
              }
            }
        """.trimIndent()
        val fail = SubsonicClient.parsePingResponse(failJson, latencyMs = 12L)
        assertFalse(fail.ok)
        assertEquals("Wrong username or password", fail.errorMessage)
    }

    @Test
    fun `parseAlbumList2Response and parseAlbumResponse parse albums and lossless track metadata`() {
        val albumListJson = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "albumList2": {
                  "album": [
                    {
                      "id": "alb_1",
                      "name": "Random Access Memories",
                      "artist": "Daft Punk",
                      "artistId": "art_1",
                      "year": 2013,
                      "songCount": 13,
                      "duration": 4464,
                      "coverArt": "al-alb_1"
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val albums = SubsonicClient.parseAlbumList2Response(albumListJson) { id -> "https://cdn/$id" }
        assertEquals(1, albums.size)
        assertEquals("alb_1", albums[0].id)
        assertEquals("Random Access Memories", albums[0].title)
        assertEquals("Daft Punk", albums[0].artist)
        assertEquals(2013, albums[0].year)
        assertEquals("https://cdn/al-alb_1", albums[0].coverArtUrl)

        val albumJson = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "album": {
                  "id": "alb_1",
                  "name": "Random Access Memories",
                  "artist": "Daft Punk",
                  "song": [
                    {
                      "id": "song_99",
                      "title": "Giorgio by Moroder",
                      "artist": "Daft Punk",
                      "album": "Random Access Memories",
                      "albumId": "alb_1",
                      "duration": 544,
                      "track": 3,
                      "suffix": "flac",
                      "contentType": "audio/flac",
                      "bitRate": 2840,
                      "samplingRate": 88200,
                      "bitDepth": 24,
                      "channelCount": 2,
                      "coverArt": "al-alb_1"
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val (album, tracks) = SubsonicClient.parseAlbumResponse(albumJson)
        assertEquals("Random Access Memories", album?.title)
        assertEquals(1, tracks.size)
        val track = tracks[0]
        assertEquals("song_99", track.id)
        assertEquals("subsonic://track/song_99", track.mediaId)
        assertEquals("flac", track.suffix)
        assertEquals(88200, track.sampleRateHz)
        assertEquals(24, track.bitDepth)
        assertEquals(2840, track.bitRateKbps)
    }

    @Test
    fun `parseSearch3Response parses songs albums and artists`() {
        val searchJson = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "searchResult3": {
                  "artist": [{"id": "art_7", "name": "Nujabes", "albumCount": 6}],
                  "album": [{"id": "alb_7", "name": "Modal Soul", "artist": "Nujabes", "songCount": 14}],
                  "song": [
                    {
                      "id": "trk_7",
                      "title": "Feather",
                      "artist": "Nujabes",
                      "album": "Modal Soul",
                      "duration": 176,
                      "suffix": "flac"
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val results = SubsonicClient.parseSearch3Response(searchJson)
        assertEquals(1, results.artists.size)
        assertEquals("Nujabes", results.artists[0].name)
        assertEquals(1, results.albums.size)
        assertEquals("Modal Soul", results.albums[0].title)
        assertEquals(1, results.tracks.size)
        assertEquals("Feather", results.tracks[0].title)
    }

    @Test
    fun `credential redactor masks auth params in URLs, exceptions, and toString`() {
        val rawUrl = "https://music.example.com/rest/stream.view?id=42&u=alice&t=deadbeef1234&s=salt99&v=1.16.1"
        val redacted = ExternalSourceRedactor.redactUrl(rawUrl)
        assertFalse(redacted.contains("alice"))
        assertFalse(redacted.contains("deadbeef1234"))
        assertFalse(redacted.contains("salt99"))
        assertTrue(redacted.contains("t=[REDACTED]"))
        assertTrue(redacted.contains("s=[REDACTED]"))
        assertTrue(redacted.contains("u=[REDACTED]"))
        assertTrue(redacted.contains("id=42"))

        val ex = IllegalStateException("Failed GET $rawUrl")
        val redactedMsg = ExternalSourceRedactor.redactThrowable(ex)
        assertFalse(redactedMsg.contains("deadbeef1234"))
        assertFalse(redactedMsg.contains("salt99"))

        val creds = SubsonicCredentials("https://music.example.com?t=abc&s=xyz", "alice", "supersecret")
        assertFalse(creds.toString().contains("supersecret"))
        assertFalse(creds.toString().contains("abc"))

        val config = ExternalServerConfig(
            displayName = "Home",
            serverUrl = "https://music.example.com?t=secret1",
            username = "alice",
        )
        assertFalse(config.toString().contains("secret1"))
    }

    @Test
    fun `mediaId URI helpers and LAN host detection behave accurately`() {
        val mediaId = buildSubsonicMediaId("nav_track/123")
        assertTrue(isSubsonicMediaIdOrUri(mediaId))
        assertEquals("nav_track/123", extractSubsonicTrackId(mediaId))
        assertNull(extractSubsonicTrackId("https://example.com/song.mp3"))
        assertFalse(isSubsonicMediaIdOrUri("jiosaavn_abc"))

        assertTrue(SubsonicClient.isLanHttpUrl("http://192.168.1.50:4533"))
        assertTrue(SubsonicClient.isLanHttpUrl("http://10.0.0.12:4533"))
        assertTrue(SubsonicClient.isLanHttpUrl("http://172.16.5.4:4533"))
        assertTrue(SubsonicClient.isLanHttpUrl("http://nas.local:4533"))
        assertFalse(SubsonicClient.isInsecurePublicHttpUrl("http://192.168.1.50:4533"))
        assertTrue(SubsonicClient.isInsecurePublicHttpUrl("http://music.example.com:4533"))
        assertFalse(SubsonicClient.isInsecurePublicHttpUrl("https://music.example.com"))
    }

    @Test
    fun `stableCoverArtCacheKey ignores volatile salt and token params and detects auth params`() {
        val url1 = "https://music.example.com/rest/getCoverArt.view?id=al-42&size=512&u=alice&t=aaaa1111&s=salt1&v=1.16.1&c=OzonePlayer"
        val url2 = "https://music.example.com/rest/getCoverArt.view?id=al-42&size=512&u=alice&t=bbbb2222&s=salt2&v=1.16.1&c=OzonePlayer"

        val key1 = ExternalSourceRedactor.stableCoverArtCacheKey(url1)
        val key2 = ExternalSourceRedactor.stableCoverArtCacheKey(url2)
        assertEquals("subsonic_cover:https://music.example.com/rest/getCoverArt.view?id=al-42&size=512", key1)
        assertEquals(key1, key2)
        assertTrue(ExternalSourceRedactor.containsSubsonicAuthParams(url1))
        assertFalse(ExternalSourceRedactor.containsSubsonicAuthParams("https://i.ytimg.com/vi/abc/hqdefault.jpg"))
        assertNull(ExternalSourceRedactor.stableCoverArtCacheKey("https://i.ytimg.com/vi/abc/hqdefault.jpg"))
    }
}
