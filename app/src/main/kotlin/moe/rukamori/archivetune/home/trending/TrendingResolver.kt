/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.home.trending

import androidx.collection.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnCandidate
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnStreamResolver
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.spotify.matching.TrackMatcher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface TrendingResolutionResult {
    data class Success(val songItem: SongItem) : TrendingResolutionResult
    data object NotFound : TrendingResolutionResult
}

/**
 * Resolves original single/movie soundtrack artwork for JioSaavn tracks whose
 * current thumbnail is a generic or duplicated compilation album cover.
 */
class OriginalArtworkResolver(
    baseClient: OkHttpClient = OkHttpClient(),
) {
    private val matcher = TrackMatcher()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val cache = LruCache<String, String>(CACHE_MAX_SIZE)
    private val negativeCache = LruCache<String, Long>(CACHE_MAX_SIZE)
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val semaphore = Semaphore(MAX_CONCURRENCY)

    private val fastClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    private val jioSaavnSearchResolver = JioSaavnStreamResolver(fastClient)

    fun getCachedArtwork(trackId: String): String? =
        cache.get(cacheKeyFor(trackId))

    fun applyCachedArtworks(tracks: List<TrendingTrack>): List<TrendingTrack> {
        if (tracks.isEmpty()) return tracks
        return tracks.map { track ->
            if (!track.isJioSaavn) return@map track
            val resolved = getCachedArtwork(track.id) ?: return@map track
            track.copy(artworkUrl = resolved)
        }
    }

    /**
     * Identifies JioSaavn tracks whose thumbnail needs original artwork replacement:
     * 1) Duplicate normalized thumbnailUrl shared by 2+ distinct tracks in the list.
     * 2) Album or subtitle metadata containing compilation indicators.
     * 3) Blank/missing thumbnailUrl.
     */
    fun findFlaggedTracks(tracks: List<TrendingTrack>): List<TrendingTrack> {
        val jioTracks = tracks.filter { it.isJioSaavn || it.id.startsWith(JIOSAAVN_ID_PREFIX) }
        if (jioTracks.isEmpty()) return emptyList()

        val distinctTracksByNormUrl = mutableMapOf<String, MutableSet<String>>()
        for (track in jioTracks) {
            val normUrl = normalizeArtworkKey(track.artworkUrl) ?: continue
            distinctTracksByNormUrl.getOrPut(normUrl) { mutableSetOf() }.add(cacheKeyFor(track.id))
        }

        return jioTracks.filter { track ->
            val normUrl = normalizeArtworkKey(track.artworkUrl)
            val isDuplicateArt = normUrl == null || (distinctTracksByNormUrl[normUrl]?.size ?: 0) >= 2
            val isCompilation = isCompilationText(track.album) || isCompilationText(track.artist)
            isDuplicateArt || isCompilation
        }
    }

    suspend fun resolveFlaggedArtworks(
        tracks: List<TrendingTrack>,
        onResolved: suspend (trackId: String, artworkUrl: String) -> Unit,
    ) {
        val flagged = findFlaggedTracks(tracks)
        if (flagged.isEmpty()) return

        supervisorScope {
            flagged.map { track ->
                async(Dispatchers.IO) {
                    val resolved = resolveOriginalArtwork(track)
                    if (!resolved.isNullOrBlank()) {
                        onResolved(track.id, resolved)
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun resolveOriginalArtwork(track: TrendingTrack): String? =
        withContext(Dispatchers.IO) {
            val key = cacheKeyFor(track.id)
            cache.get(key)?.let { return@withContext it }

            val negTimestamp = negativeCache.get(key)
            if (negTimestamp != null && System.currentTimeMillis() - negTimestamp < NEGATIVE_TTL_MS) {
                return@withContext null
            }

            val existingFlight = inFlight[key]
            if (existingFlight != null) {
                return@withContext existingFlight.await()
            }

            val deferred = CompletableDeferred<String?>()
            val raced = inFlight.putIfAbsent(key, deferred)
            if (raced != null) {
                return@withContext raced.await()
            }

            try {
                val resolved = semaphore.withPermit {
                    cache.get(key) ?: lookupOriginalArtwork(track)
                }
                if (!resolved.isNullOrBlank()) {
                    cache.put(key, resolved)
                    negativeCache.remove(key)
                } else {
                    negativeCache.put(key, System.currentTimeMillis())
                }
                deferred.complete(resolved)
                resolved
            } catch (e: CancellationException) {
                deferred.cancel(e)
                throw e
            } catch (_: Exception) {
                deferred.complete(null)
                null
            } finally {
                inFlight.remove(key, deferred)
            }
        }

    private suspend fun lookupOriginalArtwork(track: TrendingTrack): String? {
        val cleanTitle = cleanTrackTitle(track.title)
        if (cleanTitle.isBlank()) return null
        val primaryArtist = extractPrimaryArtist(track.artist)
        val flaggedNormUrl = normalizeArtworkKey(track.artworkUrl)

        return withTimeoutOrNull(LOOKUP_TIMEOUT_MS) {
            queryItunesOriginalArtwork(
                cleanTitle = cleanTitle,
                primaryArtist = primaryArtist,
                rawArtist = track.artist,
            ) ?: queryJioSaavnOriginalArtwork(
                cleanTitle = cleanTitle,
                primaryArtist = primaryArtist,
                rawArtist = track.artist,
                flaggedNormUrl = flaggedNormUrl,
            )
        }
    }

    internal fun queryItunesOriginalArtwork(
        cleanTitle: String,
        primaryArtist: String,
        rawArtist: String,
    ): String? {
        val term = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (term.isBlank()) return null

        val url = ITUNES_SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("term", term)
            .addQueryParameter("entity", "song")
            .addQueryParameter("country", "IN")
            .addQueryParameter("limit", "5")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()

        return runCatching {
            fastClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                parseBestItunesArtwork(
                    jsonString = body,
                    cleanTitle = cleanTitle,
                    rawArtist = rawArtist,
                )
            }
        }.getOrNull()
    }

    internal fun parseBestItunesArtwork(
        jsonString: String,
        cleanTitle: String,
        rawArtist: String,
    ): String? {
        if (jsonString.isBlank()) return null
        val root = runCatching { json.parseToJsonElement(jsonString) as? JsonObject }.getOrNull() ?: return null
        val results = root["results"] as? JsonArray ?: return null

        var bestUrl: String? = null
        var bestScore = Double.NEGATIVE_INFINITY

        for (element in results) {
            val item = element as? JsonObject ?: continue
            val trackName = item["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val artistName = item["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val collectionName = item["collectionName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val artwork100 = item["artworkUrl100"]?.jsonPrimitive?.contentOrNull.orEmpty()

            if (artwork100.isBlank() || isCompilationText(collectionName)) continue

            val score = scoreTrackAndArtistMatch(
                targetTitle = cleanTitle,
                targetArtistRaw = rawArtist,
                candidateTitle = trackName,
                candidateArtist = artistName,
            ) ?: continue

            if (score > bestScore) {
                bestScore = score
                bestUrl = upgradeItunesArtworkUrl(artwork100)
            }
        }
        return bestUrl
    }

    private suspend fun queryJioSaavnOriginalArtwork(
        cleanTitle: String,
        primaryArtist: String,
        rawArtist: String,
        flaggedNormUrl: String?,
    ): String? {
        val searchQuery = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (searchQuery.isBlank()) return null

        val candidates = runCatching {
            jioSaavnSearchResolver.searchSongs(searchQuery, limit = JIOSAAVN_SEARCH_LIMIT)
        }.getOrDefault(emptyList())

        return pickBestJioSaavnOriginalArtwork(
            candidates = candidates,
            cleanTitle = cleanTitle,
            rawArtist = rawArtist,
            flaggedNormUrl = flaggedNormUrl,
        )
    }

    internal fun pickBestJioSaavnOriginalArtwork(
        candidates: List<JioSaavnCandidate>,
        cleanTitle: String,
        rawArtist: String,
        flaggedNormUrl: String?,
    ): String? {
        var bestUrl: String? = null
        var bestScore = Double.NEGATIVE_INFINITY

        for (candidate in candidates) {
            val rawImage = candidate.imageUrl?.takeIf { it.isNotBlank() } ?: continue
            val normCandidateUrl = normalizeArtworkKey(rawImage)
            if (normCandidateUrl != null && normCandidateUrl == flaggedNormUrl) continue
            if (isCompilationText(candidate.album) || isCompilationText(candidate.subtitle)) continue

            val candidateArtist = candidate.artists
                .takeIf { it.isNotEmpty() }
                ?.joinToString(", ")
                ?: candidate.subtitle.orEmpty().substringBefore(" - ")

            val score = scoreTrackAndArtistMatch(
                targetTitle = cleanTitle,
                targetArtistRaw = rawArtist,
                candidateTitle = candidate.title,
                candidateArtist = candidateArtist,
            ) ?: continue

            if (score > bestScore) {
                bestScore = score
                bestUrl = upgradeJioSaavnArtworkUrl(rawImage)
            }
        }
        return bestUrl
    }

    private fun scoreTrackAndArtistMatch(
        targetTitle: String,
        targetArtistRaw: String,
        candidateTitle: String,
        candidateArtist: String,
    ): Double? {
        val normTargetTitle = cleanTrackTitle(targetTitle).lowercase(Locale.ROOT)
        val normCandTitle = cleanTrackTitle(candidateTitle).lowercase(Locale.ROOT)
        if (normTargetTitle.isBlank() || normCandTitle.isBlank()) return null

        val titleSim = when {
            normTargetTitle == normCandTitle -> 1.0
            normTargetTitle.length >= 4 && normCandTitle.length >= 4 &&
                (normCandTitle.contains(normTargetTitle) || normTargetTitle.contains(normCandTitle)) -> 0.90
            else -> matcher.jaroWinklerSimilarity(
                matcher.canonicalTitle(normTargetTitle),
                matcher.canonicalTitle(normCandTitle),
            )
        }
        if (titleSim < MIN_TITLE_SIMILARITY) return null

        val targetArtists = extractArtistTokens(targetArtistRaw)
        var artistScore = 0.0
        if (targetArtists.isNotEmpty()) {
            val candArtists = extractArtistTokens(candidateArtist)
            if (candArtists.isEmpty()) return null

            val bestArtistSim = targetArtists.maxOf { target ->
                candArtists.maxOf { cand ->
                    when {
                        target == cand -> 1.0
                        target.length >= 4 && cand.length >= 4 &&
                            (cand.contains(target) || target.contains(cand)) -> 0.92
                        else -> matcher.jaroWinklerSimilarity(target, cand)
                    }
                }
            }
            if (bestArtistSim < MIN_ARTIST_SIMILARITY) return null
            artistScore = bestArtistSim
        }

        return (titleSim * 0.65) + (artistScore * 0.35)
    }

    internal fun isCompilationText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val normalized = text
            .lowercase(Locale.ROOT)
            .replace('-', ' ')
            .replace('_', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return COMPILATION_INDICATORS.any { indicator -> normalized.contains(indicator) }
    }

    internal fun normalizeArtworkKey(url: String?): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val pathOnly = trimmed.substringBefore('?')
        return pathOnly
            .replace(JIOSAAVN_SIZE_REGEX, "{size}")
            .lowercase(Locale.ROOT)
    }

    internal fun cleanTrackTitle(rawTitle: String): String {
        return rawTitle
            .replace(PIPE_SUFFIX_REGEX, "")
            .replace(FROM_DASH_SUFFIX_REGEX, "")
            .replace(FROM_PARENS_REGEX, "")
            .replace(OFFICIAL_SUFFIX_REGEX, "")
            .replace(FEAT_PARENS_REGEX, "")
            .replace(NON_WORD_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    internal fun extractPrimaryArtist(rawArtist: String): String {
        return extractArtistTokens(rawArtist).firstOrNull().orEmpty()
    }

    private fun extractArtistTokens(rawArtist: String): List<String> {
        if (rawArtist.isBlank()) return emptyList()
        val artistPart = rawArtist.substringBefore(" - ").trim()
        return artistPart
            .split(ARTIST_SPLIT_REGEX)
            .map { token ->
                token
                    .replace(NON_WORD_REGEX, " ")
                    .replace(MULTI_SPACE_REGEX, " ")
                    .trim()
                    .lowercase(Locale.ROOT)
            }
            .filter { it.isNotBlank() && it != "unknown artist" }
            .distinct()
    }

    private fun cacheKeyFor(trackId: String): String =
        trackId.removePrefix(JIOSAAVN_ID_PREFIX).ifBlank { trackId }

    private fun upgradeItunesArtworkUrl(url: String): String {
        val upgraded = url.replace("100x100bb", "600x600bb", ignoreCase = true)
        return if (upgraded != url) {
            upgraded
        } else {
            url.replace(APPLE_DIM_REGEX, "600x600bb")
        }
    }

    private fun upgradeJioSaavnArtworkUrl(url: String): String {
        return url
            .replace("_150x150", "_500x500")
            .replace("_50x50", "_500x500")
            .replace(JIOSAAVN_SIZE_REGEX, "500x500")
    }

    companion object {
        private const val CACHE_MAX_SIZE = 300
        private const val MAX_CONCURRENCY = 4
        private const val LOOKUP_TIMEOUT_MS = 3_000L
        private const val NEGATIVE_TTL_MS = 15 * 60 * 1000L
        private const val JIOSAAVN_SEARCH_LIMIT = 8
        private const val MIN_TITLE_SIMILARITY = 0.75
        private const val MIN_ARTIST_SIMILARITY = 0.72
        private const val JIOSAAVN_ID_PREFIX = "jiosaavn_"
        private const val ITUNES_SEARCH_URL = "https://itunes.apple.com/search"
        private const val USER_AGENT = "OzonePlayer/1.0"

        private val COMPILATION_INDICATORS = listOf(
            "top trending",
            "love songs",
            "best of",
            "evergreen",
            "superhits",
            "super hits",
            "non stop",
            "jukebox",
            "party hits",
            "hits of",
            "collection",
            "playlist",
            "special",
            "back to back",
        )

        private val JIOSAAVN_SIZE_REGEX = Regex("(?<![0-9])(50x50|150x150|250x250|500x500)(?![0-9])")
        private val APPLE_DIM_REGEX = Regex("""\d+x\d+bb""", RegexOption.IGNORE_CASE)
        private val PIPE_SUFFIX_REGEX = Regex("""\|.*$""")
        private val FROM_DASH_SUFFIX_REGEX = Regex("""(?i)\s*-\s*from\s+.*$""")
        private val FROM_PARENS_REGEX = Regex("""(?i)\((?:from|original\s+motion\s+picture)[^)]*\)|\[(?:from|original\s+motion\s+picture)[^]]*\]""")
        private val OFFICIAL_SUFFIX_REGEX = Regex("""(?i)\s*-\s*(?:official|lyrical|lyric|full\s*song).*$|\((?:official|lyrical|audio|video)[^)]*\)|\[(?:official|lyrical|audio|video)[^]]*\]""")
        private val FEAT_PARENS_REGEX = Regex("""(?i)\((?:feat|ft|featuring)[^)]*\)|\[(?:feat|ft|featuring)[^]]*\]""")
        private val ARTIST_SPLIT_REGEX = Regex("""(?i)[,;&/|]|\s+\bx\b\s+|\bfeat(?:uring)?\.?\b|\bft\.?\b""")
        private val NON_WORD_REGEX = Regex("""[^\p{L}\p{Nd}\s]""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")
    }
}

class TrendingResolver(
    private val matchCache: TrendingMatchCache,
    val originalArtworkResolver: OriginalArtworkResolver = OriginalArtworkResolver(),
) {
    private val matcher = TrackMatcher()

    private companion object {
        const val RESOLVE_TIMEOUT_MS = 8000L
        const val MIN_MATCH_SCORE = 0.75
    }

    suspend fun resolveTrack(track: TrendingTrack): TrendingResolutionResult =
        withContext(Dispatchers.IO) {
            if (!track.isApple && !track.isJioSaavn) {
                val songItem = track.youtubeSongItem ?: SongItem(
                    id = track.id,
                    title = track.title,
                    artists = listOf(moe.rukamori.archivetune.innertube.models.Artist(name = track.artist, id = null)),
                    thumbnail = track.artworkUrl ?: "",
                    explicit = track.explicit,
                    duration = track.durationSeconds,
                    endpoint = moe.rukamori.archivetune.innertube.models.WatchEndpoint(videoId = track.id),
                )
                return@withContext TrendingResolutionResult.Success(songItem)
            }
            resolveAppleTrack(track)
        }

    suspend fun resolveAppleTrack(track: TrendingTrack): TrendingResolutionResult =
        withContext(Dispatchers.IO) {
            val cached = matchCache.get(track.artist, track.title)
            when (cached) {
                is MatchCacheResult.Hit -> {
                    // Try to resolve the song metadata from YouTube if needed, or create song item
                    val songItem = SongItem(
                        id = cached.videoId,
                        title = track.title,
                        artists = listOf(moe.rukamori.archivetune.innertube.models.Artist(name = track.artist, id = null)),
                        thumbnail = track.artworkUrl ?: "",
                        explicit = track.explicit,
                        endpoint = moe.rukamori.archivetune.innertube.models.WatchEndpoint(videoId = cached.videoId),
                    )
                    return@withContext TrendingResolutionResult.Success(songItem)
                }

                is MatchCacheResult.Negative -> {
                    return@withContext TrendingResolutionResult.NotFound
                }

                is MatchCacheResult.Miss -> {
                    // Proceed to network search
                }
            }

            val result =
                withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                    runCatching {
                        val query = "${track.title} ${track.artist}"
                        val searchResult =
                            YouTube.search(
                                query = query,
                                filter = YouTube.SearchFilter.FILTER_SONG,
                            ).getOrNull()

                        val candidates =
                            searchResult?.items
                                ?.filterIsInstance<SongItem>()
                                ?.distinctBy { it.id }
                                .orEmpty()

                        if (candidates.isEmpty()) return@runCatching null

                        val normTargetTitle = matcher.canonicalTitle(track.title)
                        val normTargetArtist = matcher.canonicalArtist(track.artist)

                        val scored =
                            candidates.mapNotNull { candidate ->
                                val candTitle = matcher.canonicalTitle(candidate.title)
                                val candArtist = matcher.canonicalArtist(candidate.artists.joinToString(", ") { it.name })

                                val titleSim = matcher.jaroWinklerSimilarity(normTargetTitle, candTitle)
                                val artistSim = matcher.jaroWinklerSimilarity(normTargetArtist, candArtist)

                                val artistMatch =
                                    artistSim >= 0.70 ||
                                        candArtist.contains(normTargetArtist) ||
                                        normTargetArtist.contains(candArtist) ||
                                        candidate.artists.any { a ->
                                            val normA = matcher.canonicalArtist(a.name)
                                            normA.isNotEmpty() && (normTargetArtist.contains(normA) || normA.contains(normTargetArtist) || matcher.jaroWinklerSimilarity(normTargetArtist, normA) >= 0.75)
                                        }

                                if (titleSim >= 0.75 && artistMatch) {
                                    val score = titleSim * 0.6 + (if (artistSim >= 0.80) artistSim else 0.80) * 0.4
                                    Pair(candidate, score)
                                } else {
                                    null
                                }
                            }

                        scored.maxByOrNull { it.second }?.takeIf { it.second >= MIN_MATCH_SCORE }?.first
                    }.getOrNull()
                }

            if (result != null) {
                matchCache.putPositive(track.artist, track.title, result.id)
                TrendingResolutionResult.Success(result)
            } else {
                matchCache.putNegative(track.artist, track.title)
                TrendingResolutionResult.NotFound
            }
        }
}
