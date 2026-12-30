/*
 * Ozone Player (2026)
 * Universal Seed-to-Infinity Queue (Spotify, JioSaavn, Subsonic, Local & YouTube single taps)
 * Plays ONLY the tapped song immediately with its native stream URI, then blends anonymous
 * YouTube Music next() + related() recommendations seamlessly.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.queues

import androidx.media3.common.MediaItem
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.queue.SmartQueueCurator
import moe.rukamori.archivetune.playback.queue.VibeQueueCurator
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class SeededInfinityQueue(
    private val initialItem: MediaItem,
    override val preloadItem: MediaMetadata? = null,
    private val title: String? = null,
    private val seedVideoIdHint: String? = null,
) : Queue {
    private var resolvedSeedVideoId: String? = seedVideoIdHint?.takeIf(::isLikelyYouTubeId)
    private var watchEndpoint: WatchEndpoint? = resolvedSeedVideoId?.let { WatchEndpoint(videoId = it) }
    private var continuation: String? = null
    private var relatedEndpoint: BrowseEndpoint? = null
    private var hasFetchedInitialPool = false
    private var hasFetchedRelatedPool = false

    override val isVibeCuratable: Boolean = true

    override suspend fun getInitialStatus(): Queue.Status =
        Queue.Status(
            title = title,
            items = listOf(initialItem),
            mediaItemIndex = 0,
        )

    override fun hasNextPage(): Boolean =
        !hasFetchedInitialPool || continuation != null || (!hasFetchedRelatedPool && relatedEndpoint != null)

    override suspend fun nextPage(): List<MediaItem> =
        withContext(IO) {
            val seedVideoId = ensureResolvedSeedVideoId() ?: run {
                hasFetchedInitialPool = true
                return@withContext emptyList()
            }

            val blended = mutableListOf<MediaItem>()

            // Pool A: Anonymous song-pure YouTube.next(useLogin = false)
            if (!hasFetchedInitialPool || continuation != null) {
                val ep = watchEndpoint ?: WatchEndpoint(videoId = seedVideoId)
                val nextResult = YouTube.next(
                    endpoint = ep,
                    continuation = continuation,
                    followAutomixPreview = !hasFetchedInitialPool,
                    useLogin = false,
                ).getOrNull()
                hasFetchedInitialPool = true
                if (nextResult != null) {
                    watchEndpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    if (nextResult.relatedEndpoint != null) {
                        relatedEndpoint = nextResult.relatedEndpoint
                    }
                    nextResult.items.forEach { song ->
                        if (song.id != seedVideoId && song.id != initialItem.mediaId) {
                            blended.add(song.toMediaItem())
                        }
                    }
                }
            }

            // Pool B: Blend relatedEndpoint peer tracks strictly gated against anchor seed vibe & language
            val relEp = relatedEndpoint
            if (!hasFetchedRelatedPool && relEp != null) {
                hasFetchedRelatedPool = true
                val relatedSongs = YouTube.related(relEp).getOrNull()?.songs.orEmpty()
                val relatedItems = relatedSongs
                    .filter { it.id != seedVideoId && it.id != initialItem.mediaId }
                    .map { it.toMediaItem() }
                val gatedRelated = VibeQueueCurator.filterPoolBBySeedVibe(
                    relatedItems = relatedItems,
                    seedMetadata = preloadItem ?: initialItem.metadata,
                )
                blended.addAll(gatedRelated)
            }

            blended
        }

    private suspend fun ensureResolvedSeedVideoId(): String? {
        resolvedSeedVideoId?.let { return it }

        val meta = initialItem.metadata ?: preloadItem
        val songTitle = (meta?.title ?: initialItem.mediaMetadata.title?.toString()).orEmpty().trim()
        val primaryArtist = (
            meta?.artists?.firstOrNull()?.name
                ?: initialItem.mediaMetadata.artist?.toString()
            ).orEmpty().trim()
        val targetDurationSec = meta?.duration ?: -1

        val cacheKey = "${SmartQueueCurator.normalizeTitleForDedup(songTitle)}::${SmartQueueCurator.normalizePrimaryArtist(primaryArtist)}"
        if (cacheKey.isNotBlank()) {
            resolvedSeedCache[cacheKey]?.let { cached ->
                resolvedSeedVideoId = cached
                watchEndpoint = WatchEndpoint(videoId = cached)
                return cached
            }
        }

        val query = listOf(songTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null

        val songs = YouTube.search(query, YouTube.SearchFilter.FILTER_SONG, useAccountContext = false)
            .getOrNull()
            ?.items
            ?.filterIsInstance<SongItem>()
            .orEmpty()
        if (songs.isEmpty()) return null

        val targetNormTitle = SmartQueueCurator.normalizeTitleForDedup(songTitle)
        val targetNormArtist = SmartQueueCurator.normalizePrimaryArtist(primaryArtist)

        val best = songs.maxByOrNull { candidate ->
            var score = 0f
            val candTitle = SmartQueueCurator.normalizeTitleForDedup(candidate.title)
            val candArtist = SmartQueueCurator.normalizePrimaryArtist(candidate.artists.firstOrNull()?.name)
            if (candTitle == targetNormTitle) score += 50f
            else if (targetNormTitle.isNotEmpty() && (candTitle.contains(targetNormTitle) || targetNormTitle.contains(candTitle))) score += 28f
            if (targetNormArtist.isNotEmpty() && candArtist == targetNormArtist) score += 32f
            else if (targetNormArtist.isNotEmpty() && (candArtist.contains(targetNormArtist) || targetNormArtist.contains(candArtist))) score += 16f
            val candDur = candidate.duration ?: -1
            if (targetDurationSec > 0 && candDur > 0) {
                val diff = abs(candDur - targetDurationSec)
                score += (20f - diff.coerceAtMost(20)).coerceAtLeast(0f)
            }
            score
        } ?: return null

        resolvedSeedVideoId = best.id
        watchEndpoint = WatchEndpoint(videoId = best.id)
        if (cacheKey.isNotBlank()) {
            resolvedSeedCache[cacheKey] = best.id
        }
        return best.id
    }

    companion object {
        private val resolvedSeedCache = ConcurrentHashMap<String, String>()
        private val YOUTUBE_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

        private fun isLikelyYouTubeId(id: String): Boolean = YOUTUBE_ID_REGEX.matches(id)

        fun fromMetadata(
            metadata: MediaMetadata,
            title: String? = null,
            seedVideoIdHint: String? = metadata.id.takeIf(::isLikelyYouTubeId),
        ): SeededInfinityQueue =
            SeededInfinityQueue(
                initialItem = metadata.toMediaItem(),
                preloadItem = metadata,
                title = title,
                seedVideoIdHint = seedVideoIdHint,
            )
    }
}
