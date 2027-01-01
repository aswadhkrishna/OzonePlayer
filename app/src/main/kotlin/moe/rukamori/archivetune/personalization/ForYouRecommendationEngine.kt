/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.home.trending.TrendingTrack
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.playback.queue.SmartQueueCurator
import moe.rukamori.archivetune.playback.queue.SongVibe
import moe.rukamori.archivetune.playback.queue.SongVibeMatcher
import moe.rukamori.archivetune.spotify.matching.TrackMatcher
import java.util.Locale
import kotlin.math.ln
import kotlin.random.Random

enum class RecommendationReasonType {
    MORE_LIKE_THIS,
    FAVOURITE_ARTIST,
    HIGH_AFFINITY_ARTIST,
    PRIMARY_LANGUAGE,
    SELECTED_LANGUAGE,
    MOOD_OR_GENRE,
    ERA,
    REPLAY_OR_LIKED,
    SEARCH_INTEREST,
    DISCOVERY_PICK,
    REGIONAL_TRENDING,
}

data class RecommendationReason(
    val type: RecommendationReasonType,
    val detail: String,
)

enum class CandidateSourceType {
    YOUTUBE_CHARTS,
    YOUTUBE_TASTE_QUERY,
    YOUTUBE_SIMILAR,
    JIOSAAVN_CHARTS,
    JIOSAAVN_TASTE_QUERY,
    APPLE_CHARTS,
    LOCAL_OR_LIBRARY,
}

data class RecommendationCandidate(
    val track: TrendingTrack,
    val sourceType: CandidateSourceType,
    val sourceRank: Int = 0,
    val languageHint: String? = null,
    val releaseYear: Int? = null,
    val genreOrMoodHints: List<String> = emptyList(),
    val isPlayable: Boolean = true,
)

data class ScoredRecommendation(
    val track: TrendingTrack,
    val score: Double,
    val primaryReason: RecommendationReason,
    val contributingReasons: List<RecommendationReason>,
    val detectedLanguageCode: String?,
    val sourceType: CandidateSourceType,
)

data class RecommendationScoringConfig(
    val targetHeroCount: Int = 12,
    val fullHistoryPlaysThreshold: Int = 20,
    val primaryLanguageWeight: Double = 0.95,
    val secondaryLanguageWeight: Double = 0.60,
    val moodGenreWeight: Double = 0.55,
    val eraWeight: Double = 0.35,
    val favouriteArtistWeight: Double = 1.05,
    val behaviouralArtistAffinityWeight: Double = 0.95,
    val completionReplayWeight: Double = 0.55,
    val likedTrackWeight: Double = 0.45,
    val searchInterestWeight: Double = 0.45,
    val moreLikeThisWeight: Double = 0.90,
    val discoveryNoveltyWeight: Double = 0.25,
    val chartPriorWeight: Double = 0.30,
    val trackSkipPenaltyWeight: Double = 0.85,
    val artistSkipPenaltyWeight: Double = 0.45,
    val notInterestedArtistPenalty: Double = 1.40,
    val maxPerArtistInHero: Int = 2,
    val maxPerLanguageInHeroWhenMultiAvailable: Int = 8,
)

data class RecommendationEngineInput(
    val candidates: List<RecommendationCandidate>,
    val tastePreferences: MusicTastePreferences = MusicTastePreferences.EMPTY,
    val listeningSignals: ListeningSignalsSnapshot = ListeningSignalsSnapshot.EMPTY,
    val feedbackState: RecommendationFeedbackState = RecommendationFeedbackState.EMPTY,
    val recentSongs: List<Song> = emptyList(),
    val likedSongs: List<Song> = emptyList(),
    val topArtists: List<Artist> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val blockedArtistIds: Set<String> = emptySet(),
    val blockedArtistNames: Set<String> = emptySet(),
    val hideExplicit: Boolean = false,
    val hideVideo: Boolean = false,
    val regionDisplayName: String = "",
    val refreshSeed: Long = 0L,
    val recentlyShownPenalties: Map<String, Float> = emptyMap(),
)

data class ForYouRecommendationBundle(
    val heroTracks: List<ScoredRecommendation>,
    val favouriteArtistTracks: List<ScoredRecommendation>,
    val discoverTracks: List<ScoredRecommendation>,
    val allRankedTracks: List<ScoredRecommendation>,
)

/**
 * Pure, deterministic local-first recommendation engine for Ozone's For You feed.
 *
 * Scoring properties:
 * - Deterministic for identical inputs (no `shuffled()` or wall-clock drift inside ranking).
 * - Cold-start preferences strongly guide ranking when history is sparse, then gradually
 *   adapt weight toward observed behavioural history (completions, replays, playtime, skips).
 * - Language, mood, genre, and release era are soft preference signals (never hard filters).
 * - Unknown/missing metadata is treated as neutral (`0.0`), and release era is evaluated
 *   strictly against explicit `releaseYear` metadata when present.
 * - Enforces canonical track deduplication, playability filtering, and artist/language diversity.
 */
class ForYouRecommendationEngine(
    private val config: RecommendationScoringConfig = RecommendationScoringConfig(),
) {
    private val trackMatcher = TrackMatcher()

    fun rank(input: RecommendationEngineInput): ForYouRecommendationBundle {
        val eligible = filterAndDeduplicate(input)
        if (eligible.isEmpty()) {
            return ForYouRecommendationBundle(
                heroTracks = emptyList(),
                favouriteArtistTracks = emptyList(),
                discoverTracks = emptyList(),
                allRankedTracks = emptyList(),
            )
        }

        val normPrefs = input.tastePreferences.normalized()
        val signalMaturity = computeBehaviouralMaturity(input)
        val explicitScale = 1.0 - 0.50 * signalMaturity
        val behaviouralScale = 0.35 + 0.85 * signalMaturity

        val favouriteArtistIds = normPrefs.favouriteArtists.map { it.id.trim() }.toSet()
        val favouriteArtistNames = normPrefs.favouriteArtists.map { canonical(it.name) }.filter { it.isNotEmpty() }.toSet()

        val topLibraryArtistWeights = buildTopLibraryArtistWeights(input)
        val recentArtistSet = input.recentSongs
            .flatMap { it.artists }
            .map { canonical(it.name) }
            .filter { it.isNotEmpty() }
            .toSet()

        val likedTrackIds = input.likedSongs.map { it.id }.toSet()
        val likedCanonicalKeys = input.likedSongs.map { canonicalTrackKey(it.song.title, it.artists.joinToString(", ") { a -> a.name }) }.toSet()
        val cleanQueries = input.searchQueries.map { it.trim().lowercase(Locale.ROOT) }.filter { it.length >= 2 }.distinct()
        val moreLikeThisArtists = input.feedbackState.moreLikeThisSeeds
            .map { canonical(it.artistName) to it }
            .filter { it.first.isNotEmpty() }

        val selectedMoods = normPrefs.moodIds.mapNotNull { MusicMoodOption.fromId(it) }
        val selectedGenres = normPrefs.genreIds.mapNotNull { MusicGenreOption.fromId(it) }
        val selectedEras = normPrefs.eraIds
            .mapNotNull { MusicEraOption.fromId(it) }
            .filter { it != MusicEraOption.NO_PREFERENCE }

        val maxChartRank = eligible.maxOfOrNull { it.sourceRank }?.coerceAtLeast(1) ?: 1

        val scored = eligible.map { candidate ->
            scoreCandidate(
                candidate = candidate,
                normPrefs = normPrefs,
                explicitScale = explicitScale,
                behaviouralScale = behaviouralScale,
                favouriteArtistIds = favouriteArtistIds,
                favouriteArtistNames = favouriteArtistNames,
                topLibraryArtistWeights = topLibraryArtistWeights,
                recentArtistSet = recentArtistSet,
                likedTrackIds = likedTrackIds,
                likedCanonicalKeys = likedCanonicalKeys,
                cleanQueries = cleanQueries,
                moreLikeThisArtists = moreLikeThisArtists,
                selectedMoods = selectedMoods,
                selectedGenres = selectedGenres,
                selectedEras = selectedEras,
                maxChartRank = maxChartRank,
                input = input,
            )
        }.sortedWith(
            compareByDescending<ScoredRecommendation> { it.score }
                .thenBy { it.track.id },
        )

        val hero = selectDiverseHero(scored, config.targetHeroCount)
        val heroIds = hero.mapTo(mutableSetOf()) { it.track.id }

        val favouriteArtistShelf = scored.filter { rec ->
            rec.track.id !in heroIds &&
                (
                    rec.contributingReasons.any {
                        it.type == RecommendationReasonType.FAVOURITE_ARTIST ||
                            it.type == RecommendationReasonType.HIGH_AFFINITY_ARTIST
                    }
                    )
        }.take(12)

        val usedIds = heroIds + favouriteArtistShelf.map { it.track.id }
        val discoverPool = scored.filter { rec ->
            val signal = input.listeningSignals.trackSignals[rec.track.id]
            val isUnplayed = (signal?.playCount ?: 0) == 0 && rec.track.id !in likedTrackIds
            rec.track.id !in usedIds && isUnplayed
        }
        val discoverShelf = selectDiverseDiscover(discoverPool, targetCount = 12)

        return ForYouRecommendationBundle(
            heroTracks = hero,
            favouriteArtistTracks = favouriteArtistShelf,
            discoverTracks = discoverShelf,
            allRankedTracks = scored,
        )
    }

    private fun computeBehaviouralMaturity(input: RecommendationEngineInput): Double {
        val threshold = config.fullHistoryPlaysThreshold.coerceAtLeast(1).toDouble()
        val signalScore = input.listeningSignals.totalCompletedPlays.toDouble() / threshold
        val roomFallbackScore =
            if (input.listeningSignals.totalCompletedPlays == 0) {
                (input.recentSongs.size / 30.0).coerceAtMost(0.70)
            } else {
                0.0
            }
        return maxOf(signalScore, roomFallbackScore).coerceIn(0.0, 1.0)
    }

    private fun buildTopLibraryArtistWeights(input: RecommendationEngineInput): Map<String, Double> {
        if (input.topArtists.isEmpty()) return emptyMap()
        val total = input.topArtists.size.coerceAtLeast(1)
        val map = mutableMapOf<String, Double>()
        input.topArtists.forEachIndexed { index, artist ->
            val key = canonical(artist.artist.name)
            if (key.isNotEmpty()) {
                val rankWeight = (1.0 - (index.toDouble() / total) * 0.70).coerceIn(0.25, 1.0)
                map[key] = maxOf(map[key] ?: 0.0, rankWeight)
            }
        }
        return map
    }

    private fun filterAndDeduplicate(input: RecommendationEngineInput): List<RecommendationCandidate> {
        val blockedNames = input.blockedArtistNames.map { canonical(it) }.filter { it.isNotEmpty() }.toSet()
        val notInterestedIds = input.feedbackState.notInterestedTrackIds

        val valid = input.candidates.filter { candidate ->
            val track = candidate.track
            if (!candidate.isPlayable) return@filter false
            if (track.id.isBlank() || track.title.isBlank()) return@filter false
            if (track.id in notInterestedIds) return@filter false
            if (input.hideExplicit && track.explicit) return@filter false
            if (input.hideVideo && isMusicVideo(track.youtubeSongItem)) return@filter false

            val artistIds = track.youtubeSongItem?.artists?.mapNotNull { it.id }.orEmpty()
            if (artistIds.any { it in input.blockedArtistIds }) return@filter false
            val normArtist = canonical(track.artist)
            if (normArtist.isNotEmpty() && normArtist in blockedNames) return@filter false

            true
        }

        val byId = LinkedHashMap<String, RecommendationCandidate>()
        for (candidate in valid) {
            val existing = byId[candidate.track.id]
            if (existing == null || candidatePriority(candidate) > candidatePriority(existing)) {
                byId[candidate.track.id] = candidate
            }
        }

        val byCanonical = LinkedHashMap<String, RecommendationCandidate>()
        for (candidate in byId.values) {
            val key = canonicalTrackKey(candidate.track.title, candidate.track.artist)
            val existing = byCanonical[key]
            if (existing == null || candidatePriority(candidate) > candidatePriority(existing)) {
                byCanonical[key] = candidate
            }
        }

        return byCanonical.values.toList()
    }

    private fun candidatePriority(candidate: RecommendationCandidate): Int {
        var score = 0
        if (candidate.track.youtubeSongItem != null) score += 4
        if (candidate.track.isJioSaavn && !candidate.track.encryptedMediaUrl.isNullOrBlank()) score += 3
        if (!candidate.track.artworkUrl.isNullOrBlank()) score += 2
        if (candidate.releaseYear != null) score += 1
        if (candidate.languageHint != null) score += 1
        return score
    }

    private fun scoreCandidate(
        candidate: RecommendationCandidate,
        normPrefs: MusicTastePreferences,
        explicitScale: Double,
        behaviouralScale: Double,
        favouriteArtistIds: Set<String>,
        favouriteArtistNames: Set<String>,
        topLibraryArtistWeights: Map<String, Double>,
        recentArtistSet: Set<String>,
        likedTrackIds: Set<String>,
        likedCanonicalKeys: Set<String>,
        cleanQueries: List<String>,
        moreLikeThisArtists: List<Pair<String, FeedbackSeed>>,
        selectedMoods: List<MusicMoodOption>,
        selectedGenres: List<MusicGenreOption>,
        selectedEras: List<MusicEraOption>,
        maxChartRank: Int,
        input: RecommendationEngineInput,
    ): ScoredRecommendation {
        val track = candidate.track
        val trackTitleLower = track.title.lowercase(Locale.ROOT)
        val trackArtistLower = track.artist.lowercase(Locale.ROOT)
        val combinedText = "$trackTitleLower $trackArtistLower ${candidate.genreOrMoodHints.joinToString(" ").lowercase(Locale.ROOT)}"
        val normArtist = canonical(track.artist)
        val artistIds = track.youtubeSongItem?.artists?.mapNotNull { it.id }.orEmpty()
        val trackKey = canonicalTrackKey(track.title, track.artist)

        val reasons = mutableListOf<Pair<Double, RecommendationReason>>()
        var score = 0.0

        // 1. Language soft preference
        val detectedLang = detectTrackLanguage(candidate)
        if (detectedLang != null && detectedLang in normPrefs.selectedLanguageCodes) {
            val isPrimary = detectedLang == normPrefs.primaryLanguageCode
            val contribution =
                if (isPrimary) {
                    explicitScale * config.primaryLanguageWeight
                } else {
                    0.65 * explicitScale * config.secondaryLanguageWeight
                }
            score += contribution
            reasons += contribution to RecommendationReason(
                type = if (isPrimary) RecommendationReasonType.PRIMARY_LANGUAGE else RecommendationReasonType.SELECTED_LANGUAGE,
                detail = MusicLanguageCatalog.displayNameFor(detectedLang),
            )
        }

        // 2. Mood & Genre soft preference (reuses SongVibeMatcher + safe keyword tokens; neutral on missing metadata)
        if (selectedMoods.isNotEmpty() || selectedGenres.isNotEmpty()) {
            val detectedVibe = SongVibeMatcher.detectVibe(track.title, track.artist)
            var matchedLabel: String? = null
            var matchStrength = 0.0

            for (mood in selectedMoods) {
                val vibeHit = mood.mappedVibe != null && detectedVibe == mood.mappedVibe && detectedVibe != SongVibe.NEUTRAL
                val tokenHit = mood.keywordTokens.any { combinedText.contains(it) }
                if (vibeHit || tokenHit) {
                    val s = if (vibeHit && tokenHit) 1.0 else 0.75
                    if (s > matchStrength) {
                        matchStrength = s
                        matchedLabel = mood.id.replaceFirstChar { it.uppercase(Locale.ROOT) }
                    }
                }
            }
            for (genre in selectedGenres) {
                val tokenHit = genre.keywordTokens.any { combinedText.contains(it) }
                if (tokenHit) {
                    if (0.85 > matchStrength) {
                        matchStrength = 0.85
                        matchedLabel = genre.id.replace('_', ' ').replaceFirstChar { it.uppercase(Locale.ROOT) }
                    }
                }
            }
            if (matchStrength > 0.0 && matchedLabel != null) {
                val contribution = matchStrength * explicitScale * config.moodGenreWeight
                score += contribution
                reasons += contribution to RecommendationReason(
                    type = RecommendationReasonType.MOOD_OR_GENRE,
                    detail = matchedLabel,
                )
            }
        }

        // 3. Era soft preference (ONLY evaluated when reliable releaseYear metadata exists)
        val year = candidate.releaseYear
        if (year != null && year > 0 && selectedEras.isNotEmpty()) {
            val matchedEra = selectedEras.firstOrNull { it.matchesYear(year) }
            if (matchedEra != null) {
                val contribution = explicitScale * config.eraWeight
                score += contribution
                reasons += contribution to RecommendationReason(
                    type = RecommendationReasonType.ERA,
                    detail = matchedEra.id,
                )
            }
        }

        // 4. Explicit favourite artist preference
        val isFavouriteArtist =
            artistIds.any { it in favouriteArtistIds } ||
                (normArtist.isNotEmpty() && favouriteArtistNames.any { fav -> normArtist.contains(fav) || fav.contains(normArtist) })
        if (isFavouriteArtist) {
            val contribution = explicitScale * config.favouriteArtistWeight
            score += contribution
            reasons += contribution to RecommendationReason(
                type = RecommendationReasonType.FAVOURITE_ARTIST,
                detail = track.artist,
            )
        }

        // 5. Behavioural artist affinity (listening time/count from ListeningSignalsStore + Room top artists)
        val signalArtist = findMatchingArtistSignal(track.artist, input.listeningSignals)
        val signalArtistStrength =
            if (signalArtist != null && signalArtist.totalPlayMs > 0L) {
                val playMinutes = signalArtist.totalPlayMs / 60_000.0
                (ln(1.0 + playMinutes) / ln(61.0)).coerceIn(0.0, 1.0)
            } else {
                0.0
            }
        val libraryArtistStrength =
            if (normArtist.isNotEmpty()) {
                topLibraryArtistWeights.entries
                    .firstOrNull { (k, _) -> normArtist.contains(k) || k.contains(normArtist) }
                    ?.value ?: 0.0
            } else {
                0.0
            }
        val recentArtistStrength =
            if (normArtist.isNotEmpty() && recentArtistSet.any { r -> normArtist.contains(r) || r.contains(normArtist) }) {
                0.55
            } else {
                0.0
            }
        val combinedArtistAffinity = maxOf(signalArtistStrength, libraryArtistStrength, recentArtistStrength)
        if (combinedArtistAffinity > 0.0) {
            val contribution = combinedArtistAffinity * behaviouralScale * config.behaviouralArtistAffinityWeight
            score += contribution
            reasons += contribution to RecommendationReason(
                type = RecommendationReasonType.HIGH_AFFINITY_ARTIST,
                detail = track.artist,
            )
        }

        // 6. Track completions, replays & liked tracks
        val trackSignal = input.listeningSignals.trackSignals[track.id]
        if (trackSignal != null && trackSignal.completedCount > 0) {
            val replayNorm = (ln(1.0 + trackSignal.completedCount) / ln(6.0)).coerceIn(0.25, 1.0)
            val contribution = replayNorm * behaviouralScale * config.completionReplayWeight
            score += contribution
            reasons += contribution to RecommendationReason(
                type = RecommendationReasonType.REPLAY_OR_LIKED,
                detail = track.title,
            )
        }
        val isLiked = track.id in likedTrackIds || trackKey in likedCanonicalKeys
        if (isLiked) {
            val contribution = behaviouralScale * config.likedTrackWeight
            score += contribution
            reasons += contribution to RecommendationReason(
                type = RecommendationReasonType.REPLAY_OR_LIKED,
                detail = track.title,
            )
        }

        // 7. Search interests
        val queryMatch = cleanQueries.firstOrNull { q ->
            trackArtistLower.contains(q) || trackTitleLower.contains(q)
        }
        if (queryMatch != null) {
            val contribution = behaviouralScale * config.searchInterestWeight
            score += contribution
            reasons += contribution to RecommendationReason(
                type = RecommendationReasonType.SEARCH_INTEREST,
                detail = queryMatch,
            )
        }

        // 8. "More like this" interactive seed boost
        val matchingSeed = moreLikeThisArtists.firstOrNull { (seedArtist, _) ->
            normArtist.isNotEmpty() && (normArtist.contains(seedArtist) || seedArtist.contains(normArtist))
        }?.second
        if (matchingSeed != null) {
            val contribution = config.moreLikeThisWeight
            score += contribution
            reasons += contribution to RecommendationReason(
                type = RecommendationReasonType.MORE_LIKE_THIS,
                detail = matchingSeed.title,
            )
        }

        // 9. Discovery novelty nudge (balances familiarity with fresh picks)
        if ((trackSignal?.playCount ?: 0) == 0 && !isLiked && input.listeningSignals.totalCompletedPlays >= 3) {
            val contribution = config.discoveryNoveltyWeight
            score += contribution
            reasons += contribution to RecommendationReason(
                type = RecommendationReasonType.DISCOVERY_PICK,
                detail = track.artist,
            )
        }

        // 10. Trending / chart prior
        val rankPrior = (1.0 - (candidate.sourceRank.toDouble() / maxChartRank.coerceAtLeast(1)) * 0.45)
            .coerceIn(0.30, 1.0)
        val chartContribution = rankPrior * config.chartPriorWeight
        score += chartContribution

        // 11. Conservative skip penalties & Not-Interested suppression
        if (trackSignal != null && trackSignal.skipCount > 0) {
            val skipRatio = trackSignal.skipCount.toDouble() / (trackSignal.completedCount + trackSignal.skipCount + 1.0)
            score -= skipRatio * behaviouralScale * config.trackSkipPenaltyWeight
        }
        if (signalArtist != null && signalArtist.skipCount >= 2 && signalArtist.skipCount > signalArtist.completedCount) {
            val artistSkipRatio = signalArtist.skipCount.toDouble() / (signalArtist.completedCount + signalArtist.skipCount + 1.0)
            score -= artistSkipRatio * behaviouralScale * config.artistSkipPenaltyWeight
        }
        if (normArtist.isNotEmpty() && input.feedbackState.notInterestedArtistKeys.any { ni ->
                normArtist.contains(ni) || ni.contains(normArtist)
            }
        ) {
            score -= config.notInterestedArtistPenalty
        }

        // 12. Refresh diversity jitter & impression cooldown demotion (0.0 when refreshSeed == 0L)
        if (input.refreshSeed != 0L) {
            val impressionPenalty = input.recentlyShownPenalties[track.id] ?: 0f
            if (impressionPenalty < 0f) {
                score += impressionPenalty * 0.12
            }
            val jitterRaw = (Random(input.refreshSeed xor track.id.hashCode().toLong()).nextDouble() * 2.0 - 1.0) * 7.5
            score += jitterRaw * 0.07
        }

        val sortedReasons = reasons
            .filter { it.first > 0.05 }
            .sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.type }

        val primaryReason =
            sortedReasons.firstOrNull()
                ?: RecommendationReason(
                    type = RecommendationReasonType.REGIONAL_TRENDING,
                    detail = input.regionDisplayName.ifBlank { "Global" },
                )

        return ScoredRecommendation(
            track = track,
            score = score,
            primaryReason = primaryReason,
            contributingReasons = sortedReasons.ifEmpty { listOf(primaryReason) },
            detectedLanguageCode = detectedLang,
            sourceType = candidate.sourceType,
        )
    }

    private fun selectDiverseHero(
        sorted: List<ScoredRecommendation>,
        targetCount: Int,
    ): List<ScoredRecommendation> {
        if (sorted.size <= targetCount) return sorted

        val selected = mutableListOf<ScoredRecommendation>()
        val selectedIds = mutableSetOf<String>()
        val artistCounts = mutableMapOf<String, Int>()
        val languageCounts = mutableMapOf<String, Int>()
        val distinctLanguagesAvailable = sorted.mapNotNull { it.detectedLanguageCode }.distinct().size
        val enforceLanguageCap = distinctLanguagesAvailable > 1

        // Pass 1: respect both per-artist and multi-language caps
        for (rec in sorted) {
            if (selected.size >= targetCount) break
            val artistKey = primaryArtistKey(rec.track.artist)
            val langKey = rec.detectedLanguageCode ?: "unknown"
            val artistOk = (artistCounts[artistKey] ?: 0) < config.maxPerArtistInHero
            val langOk = !enforceLanguageCap || (languageCounts[langKey] ?: 0) < config.maxPerLanguageInHeroWhenMultiAvailable

            if (artistOk && langOk && selectedIds.add(rec.track.id)) {
                selected.add(rec)
                artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
                languageCounts[langKey] = (languageCounts[langKey] ?: 0) + 1
            }
        }

        // Pass 2: relax language cap while still capping per-artist
        if (selected.size < targetCount) {
            for (rec in sorted) {
                if (selected.size >= targetCount) break
                val artistKey = primaryArtistKey(rec.track.artist)
                if ((artistCounts[artistKey] ?: 0) < config.maxPerArtistInHero && selectedIds.add(rec.track.id)) {
                    selected.add(rec)
                    artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
                }
            }
        }

        // Pass 3: fill remaining slots up to targetCount from unique valid tracks if needed
        if (selected.size < targetCount) {
            for (rec in sorted) {
                if (selected.size >= targetCount) break
                if (selectedIds.add(rec.track.id)) {
                    selected.add(rec)
                }
            }
        }

        return selected
    }

    private fun detectTrackLanguage(candidate: RecommendationCandidate): String? {
        candidate.languageHint?.let { hint ->
            MusicLanguageCatalog.normalizeCode(hint)?.let { return it }
        }
        val text = "${candidate.track.title} ${candidate.track.artist}"
        for (option in MusicLanguageCatalog.options) {
            val range = option.scriptRange ?: continue
            if (text.any { it in range }) return option.code
        }
        val lower = text.lowercase(Locale.ROOT)
        for (option in MusicLanguageCatalog.options) {
            if (option.artistAndTitleHints.any { lower.contains(it) }) {
                return option.code
            }
        }
        return null
    }

    private fun findMatchingArtistSignal(
        artistText: String,
        snapshot: ListeningSignalsSnapshot,
    ): ArtistListeningSignal? {
        val norm = artistText.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return null
        snapshot.artistSignals[norm]?.let { return it }
        return snapshot.artistSignals.entries.firstOrNull { (key, _) ->
            norm.contains(key) || key.contains(norm)
        }?.value
    }

    private fun selectDiverseDiscover(
        sorted: List<ScoredRecommendation>,
        targetCount: Int,
    ): List<ScoredRecommendation> {
        if (sorted.size <= targetCount) return sorted
        val selected = mutableListOf<ScoredRecommendation>()
        val selectedIds = mutableSetOf<String>()
        val artistCounts = mutableMapOf<String, Int>()
        for (rec in sorted) {
            if (selected.size >= targetCount) break
            val artistKey = primaryArtistKey(rec.track.artist)
            if ((artistCounts[artistKey] ?: 0) < config.maxPerArtistInHero && selectedIds.add(rec.track.id)) {
                selected.add(rec)
                artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
            }
        }
        if (selected.size < targetCount) {
            for (rec in sorted) {
                if (selected.size >= targetCount) break
                if (selectedIds.add(rec.track.id)) {
                    selected.add(rec)
                }
            }
        }
        return selected
    }

    private fun primaryArtistKey(artistText: String): String {
        val first = artistText.split(",", "&", "feat.", "ft.", ";").firstOrNull().orEmpty()
        return canonical(first).ifBlank { canonical(artistText) }
    }

    private fun canonical(text: String): String =
        text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun canonicalTrackKey(title: String, artist: String): String {
        val smartKey = SmartQueueCurator.dedupKey(title, artist)
        if (smartKey.isNotBlank()) return smartKey
        val cleanTitle = trackMatcher.canonicalTitle(title).ifBlank { canonical(title) }
        val cleanArtist = trackMatcher.canonicalArtist(artist).ifBlank { canonical(artist) }
        return "${cleanTitle}__$cleanArtist"
    }

    private fun isMusicVideo(song: SongItem?): Boolean {
        val type = song?.endpoint?.watchEndpointMusicSupportedConfigs?.watchEndpointMusicConfig?.musicVideoType
        return type == "MUSIC_VIDEO_TYPE_OMV" || type == "MUSIC_VIDEO_TYPE_UGC"
    }
}
