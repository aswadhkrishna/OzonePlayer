/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import moe.rukamori.archivetune.home.trending.TrendingTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForYouRecommendationEngineTest {
    private val engine = ForYouRecommendationEngine()

    private fun candidate(
        id: String,
        title: String,
        artist: String,
        languageHint: String? = null,
        releaseYear: Int? = null,
        sourceRank: Int = 0,
        sourceType: CandidateSourceType = CandidateSourceType.YOUTUBE_CHARTS,
        genres: List<String> = emptyList(),
    ): RecommendationCandidate =
        RecommendationCandidate(
            track = TrendingTrack(
                id = id,
                title = title,
                artist = artist,
                artworkUrl = "https://example.com/$id.jpg",
                languageHint = languageHint,
                releaseYear = releaseYear,
            ),
            sourceType = sourceType,
            sourceRank = sourceRank,
            languageHint = languageHint,
            releaseYear = releaseYear,
            genreOrMoodHints = genres,
        )

    @Test
    fun explicitPreferencesStronglyInfluenceColdStartRanking() {
        val prefs = MusicTastePreferences(
            selectedLanguageCodes = listOf("ml", "en"),
            primaryLanguageCode = "ml",
            moodIds = listOf("romantic"),
            genreIds = listOf("melody"),
            eraIds = listOf("2010s"),
            favouriteArtists = listOf(PreferredArtist(id = "a_ml", name = "Sushin Shyam")),
        )

        val candidates = listOf(
            candidate("c1", "Global Pop Hit", "Unknown Pop", languageHint = "en", sourceRank = 0),
            candidate("c2", "Malare Melody", "Sushin Shyam", languageHint = "ml", releaseYear = 2015, sourceRank = 5, genres = listOf("melody")),
            candidate("c3", "Random Rock", "Rock Band", languageHint = "en", releaseYear = 1995, sourceRank = 1),
        )

        val result = engine.rank(RecommendationEngineInput(candidates = candidates, tastePreferences = prefs))
        assertEquals("c2", result.heroTracks.first().track.id)
        assertTrue(result.heroTracks.first().contributingReasons.any { it.type == RecommendationReasonType.PRIMARY_LANGUAGE })
        assertTrue(result.heroTracks.first().contributingReasons.any { it.type == RecommendationReasonType.FAVOURITE_ARTIST })
        // Discovery outside primary language remains eligible (not hard filtered)
        assertEquals(3, result.heroTracks.size)
    }

    @Test
    fun behaviouralSignalsReplaysAndSkipsAdaptRankingAfterSufficientHistory() {
        val prefs = MusicTastePreferences(
            selectedLanguageCodes = listOf("en"),
            primaryLanguageCode = "en",
        )
        val signals = ListeningSignalsSnapshot(
            trackSignals = mapOf(
                "fav_replay" to TrackListeningSignal(
                    trackId = "fav_replay",
                    artistNames = listOf("Anirudh"),
                    playCount = 12,
                    completedCount = 12,
                    skipCount = 0,
                    totalPlayMs = 2_400_000L,
                ),
                "skipped_track" to TrackListeningSignal(
                    trackId = "skipped_track",
                    artistNames = listOf("English Pop"),
                    playCount = 1,
                    completedCount = 0,
                    skipCount = 4,
                    totalPlayMs = 24_000L,
                ),
                "hist_filler" to TrackListeningSignal(
                    trackId = "hist_filler",
                    artistNames = listOf("Anirudh"),
                    playCount = 15,
                    completedCount = 15,
                    totalPlayMs = 3_000_000L,
                ),
            ),
            artistSignals = mapOf(
                "anirudh" to ArtistListeningSignal(
                    artistKey = "anirudh",
                    displayName = "Anirudh",
                    playCount = 27,
                    completedCount = 27,
                    totalPlayMs = 5_400_000L,
                ),
            ),
        )

        val candidates = listOf(
            candidate("skipped_track", "Skipped Song", "English Pop", languageHint = "en", sourceRank = 0),
            candidate("neutral_en", "Neutral Song", "Other Artist", languageHint = "en", sourceRank = 1),
            candidate("fav_replay", "Naa Ready", "Anirudh", languageHint = "ta", sourceRank = 4),
        )

        val result = engine.rank(
            RecommendationEngineInput(
                candidates = candidates,
                tastePreferences = prefs,
                listeningSignals = signals,
            ),
        )

        assertEquals("fav_replay", result.heroTracks.first().track.id)
        assertEquals("skipped_track", result.heroTracks.last().track.id)
    }

    @Test
    fun deduplicatesIdenticalTracksAndEnforcesDiversityAndTwelveTrackTarget() {
        // 14 tracks with duplicates and 5 tracks from same artist
        val candidates = buildList {
            // Duplicate of same song from two sources
            add(candidate("yt_1", "Kesariya", "Arijit Singh", languageHint = "hi", sourceType = CandidateSourceType.YOUTUBE_CHARTS))
            add(candidate("jiosaavn_1", "Kesariya", "Arijit Singh", languageHint = "hi", sourceType = CandidateSourceType.JIOSAAVN_CHARTS))
            // 5 songs by Artist A
            repeat(5) { idx ->
                add(candidate("a_$idx", "Song A $idx", "Artist A", languageHint = "ml", sourceRank = idx))
            }
            // 10 diverse songs from other artists and languages
            repeat(10) { idx ->
                val lang = if (idx % 2 == 0) "ta" else "en"
                add(candidate("d_$idx", "Track $idx", "Artist ${idx + 10}", languageHint = lang, sourceRank = idx + 2))
            }
        }

        val result = engine.rank(RecommendationEngineInput(candidates = candidates))

        // Exactly 12 unique tracks returned
        assertEquals(12, result.heroTracks.size)
        assertEquals(12, result.heroTracks.map { it.track.id }.toSet().size)

        // Duplicate Kesariya collapsed to 1
        val kesariyaCount = result.heroTracks.count { it.track.title == "Kesariya" }
        assertTrue(kesariyaCount <= 1)

        // Per-artist cap (max 2 in hero) respected
        val artistACount = result.heroTracks.count { it.track.artist == "Artist A" }
        assertTrue("Expected max 2 tracks per artist in hero, got $artistACount", artistACount <= 2)
    }

    @Test
    fun fewerThanTwelveCandidatesReturnsExactCountWithoutDuplicatesOrFabrication() {
        val candidates = listOf(
            candidate("t1", "One", "Artist 1"),
            candidate("t2", "Two", "Artist 2"),
            candidate("t3", "Three", "Artist 3"),
            candidate("t4", "Four", "Artist 4"),
            candidate("t5", "Five", "Artist 5"),
        )
        val result = engine.rank(RecommendationEngineInput(candidates = candidates))
        assertEquals(5, result.heroTracks.size)
        assertEquals(listOf("t1", "t2", "t3", "t4", "t5"), result.heroTracks.map { it.track.id })
    }

    @Test
    fun identicalInputsProduceDeterministicResultsAndFingerprintsIsolateProfiles() {
        val prefsA = MusicTastePreferences(selectedLanguageCodes = listOf("ml"), primaryLanguageCode = "ml")
        val prefsB = MusicTastePreferences(selectedLanguageCodes = listOf("en"), primaryLanguageCode = "en")
        assertNotEquals(prefsA.fingerprint(), prefsB.fingerprint())

        val candidates = (1..16).map { i ->
            candidate("id_$i", "Title $i", "Artist $i", languageHint = if (i % 2 == 0) "ml" else "en", sourceRank = i)
        }
        val input = RecommendationEngineInput(candidates = candidates, tastePreferences = prefsA)
        val firstRun = engine.rank(input).heroTracks.map { it.track.id }
        val secondRun = engine.rank(input).heroTracks.map { it.track.id }
        assertEquals(firstRun, secondRun)
    }

    @Test
    fun eraMatchingOnlyUsesExplicitReleaseYearMetadata() {
        val prefs = MusicTastePreferences(eraIds = listOf("1990s"))
        val withYear = candidate("with_year", "Classic 90s", "Legend", releaseYear = 1996, sourceRank = 1)
        val withoutYear = candidate("no_year", "Unknown Year", "Legend", releaseYear = null, sourceRank = 1)

        val result = engine.rank(
            RecommendationEngineInput(
                candidates = listOf(withoutYear, withYear),
                tastePreferences = prefs,
            ),
        )
        assertEquals("with_year", result.heroTracks.first().track.id)
        assertTrue(result.heroTracks.first().contributingReasons.any { it.type == RecommendationReasonType.ERA })
        assertTrue(result.heroTracks.last().contributingReasons.none { it.type == RecommendationReasonType.ERA })
    }
}
