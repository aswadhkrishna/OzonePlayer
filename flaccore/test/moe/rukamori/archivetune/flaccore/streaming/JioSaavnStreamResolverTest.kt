/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.flaccore.streaming

import kotlinx.coroutines.test.runTest
import moe.rukamori.archivetune.flaccore.model.TrackQuery
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class JioSaavnStreamResolverTest {

    private val resolver = JioSaavnStreamResolver(OkHttpClient())

    @Before
    fun setUp() {
        JioSaavnQualityCache.clear()
        JioSaavnStreamResolver.clearNegativeCache()
    }

    @Test
    fun decryptMediaUrl_decryptsValidToken() {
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
    fun searchSongs_emptyQueryReturnsEmptyList() = runTest {
        val emptyResults = resolver.searchSongs("")
        assertTrue(emptyResults.isEmpty())
        val blankResults = resolver.searchSongs("   ")
        assertTrue(blankResults.isEmpty())
    }

    @Test
    fun resolveById_emptyIdReturnsNull() = runTest {
        assertNull(resolver.resolveById(""))
        assertNull(resolver.resolveById("   "))
        assertNull(resolver.fetchSongDetails(""))
        assertNull(resolver.fetchSongDetails("   "))
    }

    @Test
    fun pickBestCandidate_rejectsWrongArtistEvenWhenTitleMatches() {
        val wrongArtistCandidate = JioSaavnCandidate(
            id = "wrong_artist",
            title = "Armadham",
            subtitle = "Some Cover Singer",
            album = "Cover Album",
            durationSec = 210,
            artists = listOf("Some Cover Singer"),
            encryptedMediaUrl = "token1",
            imageUrl = null,
            has320Kbps = true,
        )
        val query = TrackQuery(
            title = "Armadham",
            artist = "Sushin Shyam, Pranavam Sasi",
            durationMs = 210_000L,
        )

        assertNull(resolver.pickBestCandidate(listOf(wrongArtistCandidate), query, require320Kbps = true))
    }

    @Test
    fun pickBestCandidate_rejectsDurationMismatchOver4Seconds() {
        val slowedOrShortCandidate = JioSaavnCandidate(
            id = "dur_mismatch",
            title = "Illuminati",
            subtitle = "Sushin Shyam, Dabzee",
            album = "Aavesham",
            durationSec = 198,
            artists = listOf("Sushin Shyam", "Dabzee"),
            encryptedMediaUrl = "token1",
            imageUrl = null,
            has320Kbps = true,
        )
        val query = TrackQuery(
            title = "Illuminati",
            artist = "Sushin Shyam, Dabzee",
            durationMs = 190_000L,
        )

        assertNull(resolver.pickBestCandidate(listOf(slowedOrShortCandidate), query, require320Kbps = true))
    }

    @Test
    fun pickBestCandidate_rejects320FalseWhenUpgradingTo320Kbps() {
        val no320Candidate = JioSaavnCandidate(
            id = "no_320",
            title = "Kuthanthram",
            subtitle = "Sushin Shyam",
            album = "Manjummel Boys",
            durationSec = 180,
            artists = listOf("Sushin Shyam"),
            encryptedMediaUrl = "token1",
            imageUrl = null,
            has320Kbps = false,
        )
        val query = TrackQuery(
            title = "Kuthanthram",
            artist = "Sushin Shyam",
            durationMs = 180_000L,
        )

        assertNull(resolver.pickBestCandidate(listOf(no320Candidate), query, require320Kbps = true))
    }

    @Test
    fun parseSearchResponse_parses320KbpsFlagAndStripsYouTubeNoiseOnMatch() {
        val jsonSample = """
            {
              "results": [
                {
                  "id": "trk_320_false",
                  "title": "Illuminati",
                  "subtitle": "Sushin Shyam, Dabzee",
                  "more_info": {
                    "duration": "190",
                    "320kbps": "false",
                    "encrypted_media_url": "encFalse"
                  }
                },
                {
                  "id": "trk_320_true",
                  "title": "Illuminati",
                  "subtitle": "Sushin Shyam, Dabzee - Aavesham",
                  "language": "malayalam",
                  "more_info": {
                    "duration": "192",
                    "320kbps": "true",
                    "encrypted_media_url": "encTrue",
                    "artistMap": {
                      "primary_artists": [{ "name": "Sushin Shyam" }, { "name": "Dabzee" }]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val candidates = resolver.parseSearchResponse(jsonSample)
        assertEquals(2, candidates.size)
        assertFalse(candidates[0].has320Kbps)
        assertTrue(candidates[1].has320Kbps)
        assertEquals("malayalam", candidates[1].language)

        val noisyQuery = TrackQuery(
            title = "Illuminati | Aavesham | Fahadh Faasil - Official Audio (From \"Aavesham\")",
            artist = "Sushin Shyam - Topic, DabzeeVEVO",
            durationMs = 190_000L,
        )

        val best = resolver.pickBestCandidate(candidates, noisyQuery, require320Kbps = true)
        assertNotNull(best)
        assertEquals("trk_320_true", best?.id)
    }

    @Test
    fun pickBestCandidate_rejectsVariantMismatchSlowedVsOriginal() {
        val slowedCandidate = JioSaavnCandidate(
            id = "slowed_1",
            title = "Illuminati (Slowed + Reverb)",
            subtitle = "Sushin Shyam, Dabzee",
            album = "Aavesham",
            durationSec = 190,
            artists = listOf("Sushin Shyam", "Dabzee"),
            encryptedMediaUrl = "encSlowed",
            imageUrl = null,
            has320Kbps = true,
        )
        val query = TrackQuery(
            title = "Illuminati",
            artist = "Sushin Shyam, Dabzee",
            durationMs = 190_000L,
        )

        assertNull(resolver.pickBestCandidate(listOf(slowedCandidate), query, require320Kbps = true))
    }

    @Test
    fun resolve_fallsThroughToSecondTermWhenFirstTermHasOnlyNonMatchingHits() = runTest {
        val seenQueries = mutableListOf<String>()
        val validToken = "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyEiobTeK5J0VjLPSx8qZFoyTWpplsSzgQJaPdf6syCa8ZKCjH1RLLlRw7tS9a8Gtq"
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val q = chain.request().url.queryParameter("q").orEmpty()
                seenQueries.add(q)
                val bodyJson = if (q.contains("rafeeq", ignoreCase = true)) {
                    """
                    {
                      "results": [
                        {
                          "id": "bad_hit",
                          "title": "Kanninima Neele",
                          "subtitle": "Unrelated Singer",
                          "more_info": {
                            "duration": "240",
                            "320kbps": "false",
                            "encrypted_media_url": "$validToken",
                            "artistMap": { "primary_artists": [{ "name": "Unrelated Singer" }] }
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                } else {
                    """
                    {
                      "results": [
                        {
                          "id": "good_hit",
                          "title": "Kanninima Neele",
                          "subtitle": "Gopi Sunder, Vineeth Sreenivasan",
                          "more_info": {
                            "duration": "242",
                            "320kbps": "true",
                            "encrypted_media_url": "$validToken",
                            "artistMap": {
                              "primary_artists": [
                                { "name": "Gopi Sunder" },
                                { "name": "Vineeth Sreenivasan" }
                              ]
                            }
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val mockResolver = JioSaavnStreamResolver(mockClient)
        val query = TrackQuery(
            title = "Kanninima Neele",
            artist = "Rafeeq Ahamed, Gopi Sundar",
            durationMs = 240_000L,
        )

        val stream = mockResolver.resolve(query, 320)
        assertNotNull(stream)
        assertEquals(320, stream?.bitrateKbps)
        assertEquals("https://aac.saavncdn.com/535/01c78b530edbbeff6f744cb2cc3e1c41_320.mp4", stream?.url)
        assertEquals(2, seenQueries.size)
        assertTrue(seenQueries[0].contains("rafeeq", ignoreCase = true))
        assertEquals("Kanninima Neele", seenQueries[1])
    }

    @Test
    fun pickBestCandidate_supportsIndianTransliterationDistanceOneWhileRejectingUnrelated() {
        val candidateGopiSunder = JioSaavnCandidate(
            id = "gopi_1",
            title = "Kanninima Neele",
            subtitle = "Gopi Sunder",
            album = "Oru Indian Pranayakadha",
            durationSec = 240,
            artists = listOf("Gopi Sunder"),
            encryptedMediaUrl = "enc1",
            imageUrl = null,
            has320Kbps = true,
        )
        val queryGopiSundar = TrackQuery(
            title = "Kanninima Neele",
            artist = "Gopi Sundar",
            durationMs = 240_000L,
        )
        assertNotNull(resolver.pickBestCandidate(listOf(candidateGopiSunder), queryGopiSundar, require320Kbps = true))

        val unrelatedArtistCandidate = JioSaavnCandidate(
            id = "rel_1",
            title = "Kanninima Neele",
            subtitle = "Anirudh",
            album = "Other",
            durationSec = 240,
            artists = listOf("Anirudh"),
            encryptedMediaUrl = "enc2",
            imageUrl = null,
            has320Kbps = true,
        )
        val queryRahman = TrackQuery(
            title = "Kanninima Neele",
            artist = "Rahman",
            durationMs = 240_000L,
        )
        assertNull(resolver.pickBestCandidate(listOf(unrelatedArtistCandidate), queryRahman, require320Kbps = true))
    }

    @Test
    fun pickBestCandidate_acceptsMaamaduraActorFirstCreditsAndOmvDurationGap() {
        val query = TrackQuery(
            title = "Maamadura (From \"Jigarthanda DoubleX\")",
            artist = "Santhosh Narayanan, Dhee",
            durationMs = 194_000L,
        )

        val terms = resolver.buildSearchTerms(query)
        assertEquals("Maamadura Jigarthanda DoubleX", terms.first())
        assertTrue(terms.any { it == "Maamadura Santhosh Narayanan" })
        assertTrue(terms.any { it == "Maamadura" })

        val maamaduraCandidate = JioSaavnCandidate(
            id = "FLyJmr6P",
            title = "Maamadura",
            subtitle = "Raghava Lawrence, S.J. Suryah, Vivek, Rahul Sipligunj, Santhosh Narayanan",
            album = "Jigarthanda DoubleX (Original Motion Picture Soundtrack)",
            durationSec = 187,
            artists = listOf(
                "Raghava Lawrence",
                "S.J. Suryah",
                "Vivek",
                "Rahul Sipligunj",
                "Santhosh Narayanan",
            ),
            encryptedMediaUrl = "encMaamadura",
            imageUrl = null,
            has320Kbps = true,
        )

        val best = resolver.pickBestCandidate(listOf(maamaduraCandidate), query, require320Kbps = true)
        assertNotNull(best)
        assertEquals("FLyJmr6P", best?.id)
    }

    @Test
    fun pickBestCandidate_rejectsMaamaduraShorterThan35SecondOmvLimit() {
        val query = TrackQuery(
            title = "Maamadura (From \"Jigarthanda DoubleX\")",
            artist = "Santhosh Narayanan, Dhee",
            durationMs = 194_000L,
        )
        val tooShortCandidate = JioSaavnCandidate(
            id = "FLyShort",
            title = "Maamadura",
            subtitle = "Raghava Lawrence, Santhosh Narayanan",
            album = "Jigarthanda DoubleX (Original Motion Picture Soundtrack)",
            durationSec = 150,
            artists = listOf("Raghava Lawrence", "Santhosh Narayanan"),
            encryptedMediaUrl = "encShort",
            imageUrl = null,
            has320Kbps = true,
        )

        assertNull(resolver.pickBestCandidate(listOf(tooShortCandidate), query, require320Kbps = true))
    }

    @Test
    fun parseSearchResponse_includesMusicAndSingersFromArtistMap() {
        val jsonSample = """
            {
              "results": [
                {
                  "id": "FLyJmr6P",
                  "title": "Maamadura",
                  "subtitle": "Raghava Lawrence, S.J. Suryah - Jigarthanda DoubleX",
                  "more_info": {
                    "album": "Jigarthanda DoubleX (Original Motion Picture Soundtrack)",
                    "duration": "187",
                    "320kbps": "true",
                    "encrypted_media_url": "encMaamadura",
                    "artistMap": {
                      "primary_artists": [{ "name": "Raghava Lawrence" }, { "name": "S.J. Suryah" }],
                      "music": [{ "name": "Santhosh Narayanan" }],
                      "singers": [{ "name": "Dhee" }, { "name": "Rahul Sipligunj" }]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val candidates = resolver.parseSearchResponse(jsonSample)
        assertEquals(1, candidates.size)
        val artists = candidates[0].artists
        assertTrue(artists.contains("Raghava Lawrence"))
        assertTrue(artists.contains("Santhosh Narayanan"))
        assertTrue(artists.contains("Dhee"))
        assertTrue(artists.contains("Rahul Sipligunj"))
    }

    @Test
    fun badassMalayalam_includesLanguageInQuery_rejectsHindi_acceptsMalayalam() {
        val query = TrackQuery(
            title = "Badass (From \"Leo (Malayalam)\")",
            artist = "Anirudh Ravichander, Sri Krishna, Sai Charan",
            durationMs = 230_000L,
        )

        val terms = resolver.buildSearchTerms(query)
        assertTrue("Expected primary query to include 'malayalam', got $terms", terms.first().contains("malayalam", ignoreCase = true))
        assertTrue("Expected primary query to include 'Leo', got $terms", terms.first().contains("Leo", ignoreCase = true))
        assertTrue("Expected fallback query with 'Badass malayalam', got $terms", terms.any { it.equals("Badass malayalam", ignoreCase = true) })

        val hindiCandidate = JioSaavnCandidate(
            id = "badass_hi",
            title = "Badass",
            subtitle = "Anirudh Ravichander - Leo (Hindi)",
            album = "Leo (Hindi)",
            durationSec = 230,
            artists = listOf("Anirudh Ravichander"),
            encryptedMediaUrl = "encHindi",
            imageUrl = null,
            has320Kbps = true,
            language = "hindi",
        )
        val malayalamCandidate = JioSaavnCandidate(
            id = "badass_ml",
            title = "Badass",
            subtitle = "Anirudh Ravichander - Leo (Malayalam)",
            album = "Leo (Malayalam)",
            durationSec = 230,
            artists = listOf("Anirudh Ravichander"),
            encryptedMediaUrl = "encMalayalam",
            imageUrl = null,
            has320Kbps = true,
            language = "malayalam",
        )

        // Hindi candidate alone MUST be hard rejected so playback stays on YT Malayalam audio.
        assertNull(resolver.pickBestCandidate(listOf(hindiCandidate), query, require320Kbps = true))

        // When both Hindi and Malayalam exist, Malayalam MUST win.
        val picked = resolver.pickBestCandidate(listOf(hindiCandidate, malayalamCandidate), query, require320Kbps = true)
        assertNotNull(picked)
        assertEquals("badass_ml", picked?.id)
    }

    @Test
    fun untaggedOrigin_rejectsExplicitlyTaggedDubbedCandidate() {
        val query = TrackQuery(
            title = "Badass (From \"Leo\")",
            artist = "Anirudh Ravichander",
            durationMs = 230_000L,
        )
        val hindiDub = JioSaavnCandidate(
            id = "badass_hi_dub",
            title = "Badass",
            subtitle = "Anirudh Ravichander - Leo (Hindi)",
            album = "Leo (Hindi)",
            durationSec = 230,
            artists = listOf("Anirudh Ravichander"),
            encryptedMediaUrl = "encHindi",
            imageUrl = null,
            has320Kbps = true,
            language = "hindi",
        )
        assertNull(resolver.pickBestCandidate(listOf(hindiDub), query, require320Kbps = true))
    }
}
