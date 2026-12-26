/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.resolvers

import kotlinx.coroutines.test.runTest
import moe.rukamori.archivetune.constants.AudioQuality
import moe.rukamori.archivetune.flaccore.model.TrackQuery
import moe.rukamori.archivetune.flaccore.streaming.FlacStreamRegistry
import moe.rukamori.archivetune.flaccore.streaming.FlacStreamUrl
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnCandidate
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnDecryptor
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnQualityCache
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnQualityTier
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnStreamResolver
import moe.rukamori.archivetune.innertube.models.ResponseContext
import moe.rukamori.archivetune.innertube.models.response.PlayerResponse
import moe.rukamori.archivetune.playback.dsp.StreamOriginInfo
import moe.rukamori.archivetune.playback.dsp.UpgradedStreamOriginStore
import moe.rukamori.archivetune.utils.resolver.PlaybackFormatSelector
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JioSaavnPlaybackResolutionTest {

    private val resolver = JioSaavnStreamResolver(OkHttpClient())

    @Test
    fun decryptMediaUrl_decryptsValidToken() {
        // Real JioSaavn encrypted media token
        val encryptedToken = "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyEiobTeK5J0VjLPSx8qZFoyTWpplsSzgQJaPdf6syCa8ZKCjH1RLLlRw7tS9a8Gtq"
        val decrypted = JioSaavnDecryptor.decryptMediaUrl(encryptedToken)

        assertNotNull(decrypted)
        assertEquals("https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_96.mp4", decrypted)
    }

    @Test
    fun decryptMediaUrl_returnsNullForInvalidToken() {
        assertNull(JioSaavnDecryptor.decryptMediaUrl(""))
        assertNull(JioSaavnDecryptor.decryptMediaUrl("not-valid-base64-or-des"))
    }

    @Test
    fun to320KbpsUrl_upgradesTo320() {
        val raw96 = "https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_96.mp4"
        val upgraded320 = JioSaavnDecryptor.to320KbpsUrl(raw96)
        assertEquals("https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_320.mp4", upgraded320)

        val raw160 = "https://aac.saavncdn.com/123/sample_160.mp4"
        assertEquals("https://aac.saavncdn.com/123/sample_320.mp4", JioSaavnDecryptor.to320KbpsUrl(raw160))

        val rawM4a = "https://aac.saavncdn.com/999/song_96.m4a"
        assertEquals("https://aac.saavncdn.com/999/song_320.m4a", JioSaavnDecryptor.to320KbpsUrl(rawM4a))
    }

    @Test
    fun fallbackSequence_progresses320To160ToOriginal() {
        val raw = "https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_96.mp4"
        val sequence = JioSaavnDecryptor.buildFallbackSequence(raw)

        assertEquals(3, sequence.size)
        assertEquals(JioSaavnQualityTier.KBPS_320, sequence[0].first)
        assertEquals("https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_320.mp4", sequence[0].second)

        assertEquals(JioSaavnQualityTier.KBPS_160, sequence[1].first)
        assertEquals("https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_160.mp4", sequence[1].second)

        assertEquals(JioSaavnQualityTier.ORIGINAL, sequence[2].first)
        assertEquals("https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_96.mp4", sequence[2].second)

        // Step progression
        val step1 = JioSaavnDecryptor.getNextFallback(sequence[0].second, raw)
        assertNotNull(step1)
        assertEquals(JioSaavnQualityTier.KBPS_160, step1?.first)

        val step2 = JioSaavnDecryptor.getNextFallback(step1!!.second, raw)
        assertNotNull(step2)
        assertEquals(JioSaavnQualityTier.ORIGINAL, step2?.first)

        val step3 = JioSaavnDecryptor.getNextFallback(step2!!.second, raw)
        assertNull(step3)
    }

    @Test
    fun qualityCache_storesAndProvidesWorkingTier() {
        val key = "jiosaavn_test123"
        val raw = "https://aac.saavncdn.com/535/test_96.mp4"

        JioSaavnQualityCache.clear()
        assertEquals(JioSaavnQualityTier.KBPS_320, JioSaavnQualityCache.getWorkingTier(key))

        JioSaavnQualityCache.storeRawUrl(key, raw)
        JioSaavnQualityCache.recordWorkingTier(key, JioSaavnQualityTier.KBPS_160)

        assertEquals(JioSaavnQualityTier.KBPS_160, JioSaavnQualityCache.getWorkingTier(key))
        assertEquals(raw, JioSaavnQualityCache.getRawUrl(key))
    }

    @Test
    fun parseSearchResponse_extractsCandidatesCorrectly() {
        val jsonSample = """
            {
              "total": 2,
              "start": 0,
              "results": [
                {
                  "id": "trk_001",
                  "title": "Samajavaragamana (Malayalam)",
                  "subtitle": "Vijay Yesudas, Thaman S - Ala Vaikunthapurramuloo (Malayalam)",
                  "image": "https://c.saavncdn.com/535/sample-150x150.jpg",
                  "more_info": {
                    "album": "Ala Vaikunthapurramuloo (Malayalam)",
                    "duration": "215",
                    "encrypted_media_url": "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyEiobTeK5J0VjLPSx8qZFoyTWpplsSzgQJaPdf6syCa8ZKCjH1RLLlRw7tS9a8Gtq",
                    "artistMap": {
                      "primary_artists": [
                        { "name": "Vijay Yesudas" }
                      ],
                      "artists": [
                        { "name": "Vijay Yesudas" },
                        { "name": "Thaman S" }
                      ]
                    }
                  }
                },
                {
                  "id": "trk_002",
                  "title": "Samajavaragamana",
                  "subtitle": "Sid Sriram, Thaman S - Ala Vaikunthapurramuloo",
                  "image": "https://c.saavncdn.com/535/telugu-150x150.jpg",
                  "more_info": {
                    "album": "Ala Vaikunthapurramuloo",
                    "duration": "220",
                    "encrypted_media_url": "dummyEncryptedUrl2",
                    "artistMap": {
                      "primary_artists": [
                        { "name": "Sid Sriram" }
                      ],
                      "artists": [
                        { "name": "Sid Sriram" },
                        { "name": "Thaman S" }
                      ]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val candidates = resolver.parseSearchResponse(jsonSample)
        assertEquals(2, candidates.size)

        val first = candidates[0]
        assertEquals("trk_001", first.id)
        assertEquals("Samajavaragamana (Malayalam)", first.title)
        assertEquals(215L, first.durationSec)
        assertTrue(first.artists.contains("Vijay Yesudas"))
        assertEquals("ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyEiobTeK5J0VjLPSx8qZFoyTWpplsSzgQJaPdf6syCa8ZKCjH1RLLlRw7tS9a8Gtq", first.encryptedMediaUrl)
    }

    @Test
    fun pickBestCandidate_picksExactMatchArtistAndTitle() {
        val candidateMalayalam = JioSaavnCandidate(
            id = "1",
            title = "Samajavaragamana Malayalam",
            subtitle = "Vijay Yesudas, Thaman S",
            album = "Ala Vaikunthapurramuloo",
            durationSec = 215,
            artists = listOf("Vijay Yesudas", "Thaman S"),
            encryptedMediaUrl = "token1",
            imageUrl = null,
        )
        val candidateTelugu = JioSaavnCandidate(
            id = "2",
            title = "Samajavaragamana",
            subtitle = "Sid Sriram, Thaman S",
            album = "Ala Vaikunthapurramuloo",
            durationSec = 220,
            artists = listOf("Sid Sriram", "Thaman S"),
            encryptedMediaUrl = "token2",
            imageUrl = null,
        )

        val queryMalayalam = TrackQuery(
            title = "Samajavaragamana (Malayalam)",
            artist = "Vijay Yesudas, Thaman S",
            durationMs = 215_000L,
        )

        val bestMalayalam = resolver.pickBestCandidate(listOf(candidateMalayalam, candidateTelugu), queryMalayalam)
        assertNotNull(bestMalayalam)
        assertEquals("1", bestMalayalam?.id)
        assertTrue(bestMalayalam?.artists?.contains("Vijay Yesudas") == true)

        val queryTelugu = TrackQuery(
            title = "Samajavaragamana",
            artist = "Sid Sriram, Thaman S",
            durationMs = 220_000L,
        )

        val bestTelugu = resolver.pickBestCandidate(listOf(candidateMalayalam, candidateTelugu), queryTelugu)
        assertNotNull(bestTelugu)
        assertEquals("2", bestTelugu?.id)
        assertTrue(bestTelugu?.artists?.contains("Sid Sriram") == true)
    }

    @Test
    fun pickBestCandidate_rejectsUnrelatedCandidate() {
        val unrelatedCandidate = JioSaavnCandidate(
            id = "99",
            title = "Shape of You",
            subtitle = "Ed Sheeran",
            album = "Divide",
            durationSec = 233,
            artists = listOf("Ed Sheeran"),
            encryptedMediaUrl = "token99",
            imageUrl = null,
        )

        val query = TrackQuery(
            title = "Kuthanthram",
            artist = "Sushin Shyam",
            durationMs = 180_000L,
        )

        val best = resolver.pickBestCandidate(listOf(unrelatedCandidate), query)
        assertNull(best)
    }

    @Test
    fun buildSearchTerms_stripsNoiseAndCreatesSearchVariations() {
        val query = TrackQuery(
            title = "Illuminati (From \"Aavesham\") [Official Music Video]",
            artist = "Sushin Shyam, Dabzee",
            durationMs = 190_000L,
        )

        val terms = resolver.buildSearchTerms(query)
        assertTrue(terms.isNotEmpty())
        assertTrue(terms.any { it.contains("Illuminati") && it.contains("Sushin Shyam") })
    }

    @Test
    fun flacStreamRegistry_prioritizesJioSaavnWhenAvailable() = runTest {
        val jioSaavnResult = FlacStreamUrl(
            url = "https://aac.saavncdn.com/320/stream.mp4",
            expiresAtMs = 0L,
            codec = "aac",
            bitrateKbps = 320,
            origin = "jiosaavn",
        )
        val qbdlxResult = FlacStreamUrl(
            url = "https://qbdlx.stream/flac.flac",
            expiresAtMs = 0L,
            codec = "flac",
            bitrateKbps = 1411,
            origin = "qbdlx",
        )

        val registry = FlacStreamRegistry(
            jiosaavn = { _, _ -> jioSaavnResult },
            qbdlx = { _, _ -> qbdlxResult },
        )

        val query = TrackQuery(title = "Kuthanthram", artist = "Sushin Shyam", durationMs = 180000)
        val resolved = registry.resolve(query, 27)

        assertNotNull(resolved)
        assertEquals("jiosaavn", resolved?.origin)
        assertEquals(320, resolved?.bitrateKbps)
        assertEquals("https://aac.saavncdn.com/320/stream.mp4", resolved?.url)
    }

    @Test
    fun flacStreamRegistry_fallsBackToQbdlxWhenJioSaavnReturnsNull() = runTest {
        val qbdlxResult = FlacStreamUrl(
            url = "https://qbdlx.stream/flac.flac",
            expiresAtMs = 0L,
            codec = "flac",
            bitrateKbps = 1411,
            origin = "qbdlx",
        )

        val registry = FlacStreamRegistry(
            jiosaavn = { _, _ -> null },
            qbdlx = { _, _ -> qbdlxResult },
        )

        val query = TrackQuery(title = "Random Track", artist = "Random Artist", durationMs = 180000)
        val resolved = registry.resolve(query, 27)

        assertNotNull(resolved)
        assertEquals("qbdlx", resolved?.origin)
        assertEquals(1411, resolved?.bitrateKbps)
    }

    @Test
    fun playbackFormatSelector_prefersItag251OpusOver140AacOnMeteredHighAndAuto() {
        val itag250 = PlayerResponse.StreamingData.Format(
            itag = 250,
            url = "https://example.com/250",
            mimeType = "audio/webm; codecs=\"opus\"",
            bitrate = 72_000,
            width = null,
            height = null,
            contentLength = 1_500_000L,
            quality = "tiny",
            fps = null,
            qualityLabel = null,
            averageBitrate = 70_000,
            audioQuality = "AUDIO_QUALITY_LOW",
            approxDurationMs = "200000",
            audioSampleRate = 48_000,
            audioChannels = 2,
            loudnessDb = -2.0,
            lastModified = null,
            signatureCipher = null,
            cipher = null,
        )
        val itag140 = PlayerResponse.StreamingData.Format(
            itag = 140,
            url = "https://example.com/140",
            mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
            bitrate = 132_000,
            width = null,
            height = null,
            contentLength = 3_200_000L,
            quality = "tiny",
            fps = null,
            qualityLabel = null,
            averageBitrate = 128_000,
            audioQuality = "AUDIO_QUALITY_MEDIUM",
            approxDurationMs = "200000",
            audioSampleRate = 44_100,
            audioChannels = 2,
            loudnessDb = -2.0,
            lastModified = null,
            signatureCipher = null,
            cipher = null,
        )
        val itag251 = PlayerResponse.StreamingData.Format(
            itag = 251,
            url = null,
            mimeType = "audio/webm; codecs=\"opus\"",
            bitrate = 172_000,
            width = null,
            height = null,
            contentLength = 3_700_000L,
            quality = "tiny",
            fps = null,
            qualityLabel = null,
            averageBitrate = 148_000,
            audioQuality = "AUDIO_QUALITY_MEDIUM",
            approxDurationMs = "200000",
            audioSampleRate = 48_000,
            audioChannels = 2,
            loudnessDb = -2.0,
            lastModified = null,
            signatureCipher = "s=mockCipher&sp=sig&url=https://example.com/251",
            cipher = null,
        )

        val response = PlayerResponse(
            responseContext = ResponseContext(visitorData = null, serviceTrackingParams = null),
            playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
            playerConfig = null,
            streamingData = PlayerResponse.StreamingData(
                formats = null,
                adaptiveFormats = listOf(itag250, itag140, itag251),
            ),
            videoDetails = null,
            playbackTracking = null,
        )

        val meteredAuto = PlaybackFormatSelector.selectAudioFormatCandidates(
            playerResponse = response,
            audioQuality = AudioQuality.AUTO,
            networkMetered = true,
        )
        assertEquals(251, meteredAuto.firstOrNull()?.itag)

        val highQuality = PlaybackFormatSelector.selectAudioFormatCandidates(
            playerResponse = response,
            audioQuality = AudioQuality.HIGH,
            networkMetered = true,
        )
        assertEquals(251, highQuality.firstOrNull()?.itag)
    }

    @Test
    fun upgradedStreamOriginStore_tracksOriginAndBlocksFailedUpgrades() {
        UpgradedStreamOriginStore.clear()
        val mediaId = "yt_track_01"
        UpgradedStreamOriginStore.put(
            mediaId,
            StreamOriginInfo(
                provider = "jiosaavn",
                streamUrl = "https://aac.saavncdn.com/535/track_320.mp4",
                bitrateKbps = 320,
                codecLabel = "mp4a.40.2",
            ),
        )
        assertEquals("JioSaavn", UpgradedStreamOriginStore.providerDisplayLabel(UpgradedStreamOriginStore.get(mediaId)?.provider))
        assertFalse(UpgradedStreamOriginStore.isJioSaavnUpgradeBlocked(mediaId))

        UpgradedStreamOriginStore.markJioSaavnUpgradeFailed(mediaId)
        assertTrue(UpgradedStreamOriginStore.isJioSaavnUpgradeBlocked(mediaId))
        assertNull(UpgradedStreamOriginStore.get(mediaId))
    }
}
