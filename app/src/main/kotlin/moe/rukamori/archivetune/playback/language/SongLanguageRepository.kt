/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.language

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.ui.utils.resize
import timber.log.Timber
import java.util.LinkedHashMap

/**
 * Battery- and network-friendly discovery repository for alternate dubbed
 * language versions of the currently playing song.
 *
 * Uses an in-memory bounded LRU cache (80 song IDs) with negative caching so
 * non-dubbed songs are never re-queried within a session, and bidirectional
 * cache seeding so switching `TE -> ML -> TE` is instantaneous (0ms wait).
 */
object SongLanguageRepository {
    private const val TAG = "SongLanguageRepo"
    private const val MAX_CACHE_ENTRIES = 80
    private const val DISCOVERY_TIMEOUT_MS = 4_500L
    private const val MAX_SEARCH_ITEMS_PER_QUERY = 8

    data class CachedLanguageState(
        val currentLanguage: AudioLanguage?,
        val alternates: List<LanguageVersionMatch>,
    )

    private val lock = Any()
    private val cache =
        object : LinkedHashMap<String, CachedLanguageState>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLanguageState>?): Boolean =
                size > MAX_CACHE_ENTRIES
        }

    fun getCached(songId: String?): CachedLanguageState? {
        val key = songId?.trim().orEmpty()
        if (key.isEmpty()) return null
        return synchronized(lock) { cache[key] }
    }

    fun clearCache() {
        synchronized(lock) {
            cache.clear()
        }
    }

    /**
     * Pre-populates the cache for [target] after a language switch so switching
     * back to [origin] or any sibling language requires zero network wait.
     */
    fun seedBidirectionalCache(
        origin: LanguageVersionMatch?,
        target: LanguageVersionMatch,
        siblings: List<LanguageVersionMatch>,
    ) {
        synchronized(lock) {
            val all = buildList {
                if (origin != null) add(origin)
                add(target)
                addAll(siblings)
            }.distinctBy { it.songId }

            val targetAlternates =
                all
                    .filter { it.songId != target.songId && it.language != target.language }
                    .sortedBy { it.language.ordinal }
            cache[target.songId] =
                CachedLanguageState(
                    currentLanguage = target.language,
                    alternates = targetAlternates,
                )

            if (origin != null) {
                val originAlternates =
                    all
                        .filter { it.songId != origin.songId && it.language != origin.language }
                        .sortedBy { it.language.ordinal }
                cache[origin.songId] =
                    CachedLanguageState(
                        currentLanguage = origin.language,
                        alternates = originAlternates,
                    )
            }
        }
    }

    suspend fun discoverVersions(
        songId: String,
        title: String,
        album: String?,
        artists: List<String>,
        durationMs: Long,
        isLocal: Boolean,
        isDualPlayActive: Boolean,
    ): CachedLanguageState {
        val key = songId.trim()
        getCached(key)?.let { return it }

        val origin =
            SongLanguageMatcher.extractTrackContext(
                title = title,
                album = album,
                artists = artists,
                durationMs = durationMs,
                songId = key,
            )

        if (
            !SongLanguageMatcher.shouldLookupLanguages(
                songId = key,
                isLocal = isLocal,
                isDualPlayActive = isDualPlayActive,
                durationMs = durationMs,
                context = origin,
            )
        ) {
            val empty = CachedLanguageState(currentLanguage = origin.currentLanguage, alternates = emptyList())
            synchronized(lock) { cache[key] = empty }
            return empty
        }

        val targetLanguages = SongLanguageMatcher.targetLanguagesFor(origin)
        val candidatesByLanguage: Map<AudioLanguage, List<LanguageCandidate>> =
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(DISCOVERY_TIMEOUT_MS) {
                    supervisorScope {
                        targetLanguages.map { lang ->
                            async {
                                lang to searchCandidatesForLanguage(origin, lang)
                            }
                        }.awaitAll().toMap()
                    }
                }.orEmpty()
            }

        val matches = SongLanguageMatcher.pickBestVersions(origin, candidatesByLanguage)
        val result = CachedLanguageState(currentLanguage = origin.currentLanguage, alternates = matches)
        synchronized(lock) {
            cache[key] = result
        }
        Timber.tag(TAG).d(
            "Discovered %d alternate language version(s) for '%s' (lang=%s)",
            matches.size,
            origin.cleanTitle,
            origin.currentLanguage?.code ?: "unknown",
        )
        return result
    }

    private suspend fun searchCandidatesForLanguage(
        origin: TrackLanguageContext,
        targetLanguage: AudioLanguage,
    ): List<LanguageCandidate> {
        val primaryQuery = SongLanguageMatcher.buildPrimaryQuery(origin, targetLanguage)
        val primaryCandidates = runSongSearch(primaryQuery)
        val hasPrimaryMatch =
            primaryCandidates.any {
                SongLanguageMatcher.scoreCandidate(origin, it, targetLanguage) >= SongLanguageMatcher.MIN_ACCEPTANCE_SCORE
            }
        if (hasPrimaryMatch) return primaryCandidates

        val fallbackQuery = SongLanguageMatcher.buildFallbackMovieQuery(origin, targetLanguage) ?: return primaryCandidates
        val fallbackCandidates = runSongSearch(fallbackQuery)
        return (primaryCandidates + fallbackCandidates).distinctBy { it.songId }
    }

    private suspend fun runSongSearch(query: String): List<LanguageCandidate> {
        if (query.isBlank()) return emptyList()
        return try {
            val result =
                YouTube.search(
                    query = query,
                    filter = YouTube.SearchFilter.FILTER_SONG,
                    useAccountContext = false,
                ).getOrNull() ?: return emptyList()
            result.items
                .filterIsInstance<SongItem>()
                .take(MAX_SEARCH_ITEMS_PER_QUERY)
                .map { item ->
                    LanguageCandidate(
                        songId = item.id,
                        title = item.title,
                        artists = item.artists.map { it.name },
                        album = item.album?.name,
                        durationMs = item.duration?.takeIf { it > 0 }?.let { it * 1000L } ?: 0L,
                        thumbnailUrl = item.thumbnail.resize(540, 540),
                    )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.tag(TAG).w(e, "Language search failed for query='%s'", query)
            emptyList()
        }
    }
}

fun LanguageVersionMatch.toMediaMetadata(): MediaMetadata =
    MediaMetadata(
        id = songId,
        title = title,
        artists = artists.map { MediaMetadata.Artist(id = null, name = it, thumbnailUrl = null) },
        duration = if (durationMs > 0L) (durationMs / 1000L).toInt() else -1,
        thumbnailUrl = thumbnailUrl?.resize(1080, 1080),
        album = album?.takeIf { it.isNotBlank() }?.let { MediaMetadata.Album(id = "", title = it) },
    )
