/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.queues

import androidx.media3.common.MediaItem
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.MediaMetadata

class YouTubeQueue(
    internal var endpoint: WatchEndpoint,
    override val preloadItem: MediaMetadata? = null,
    internal val followAutomixPreview: Boolean = false,
    private val expandToFullQueueWhenAutoLoadMoreDisabled: Boolean = false,
    internal val useLogin: Boolean = !followAutomixPreview,
) : Queue {
    private var continuation: String? = null
    internal var lastRelatedEndpoint: BrowseEndpoint? = null
    private val seenIds = LinkedHashSet<String>()

    override val isVibeCuratable: Boolean
        get() = !expandToFullQueueWhenAutoLoadMoreDisabled || followAutomixPreview

    override suspend fun getInitialStatus(): Queue.Status {
        val nextResult =
            withContext(IO) {
                YouTube
                    .next(
                        endpoint = endpoint,
                        continuation = continuation,
                        followAutomixPreview = followAutomixPreview,
                        useLogin = useLogin,
                    ).getOrThrow()
            }
        endpoint = nextResult.endpoint
        continuation = nextResult.continuation
        lastRelatedEndpoint = nextResult.relatedEndpoint
        val distinctItems = nextResult.items.distinctBy { it.id }
        seenIds.clear()
        distinctItems.forEach { seenIds.add(it.id) }
        val mappedItems = distinctItems.map { it.toMediaItem() }
        return Queue.Status(
            title = nextResult.title,
            items = mappedItems,
            mediaItemIndex = nextResult.currentIndex ?: 0,
        )
    }

    override fun hasNextPage(): Boolean = continuation != null

    override fun shouldExpandToFullQueueWhenAutoLoadMoreDisabled(): Boolean = expandToFullQueueWhenAutoLoadMoreDisabled

    override suspend fun nextPage(): List<MediaItem> {
        val nextResult =
            withContext(IO) {
                YouTube
                    .next(
                        endpoint = endpoint,
                        continuation = continuation,
                        followAutomixPreview = followAutomixPreview,
                        useLogin = useLogin,
                    ).getOrThrow()
            }
        endpoint = nextResult.endpoint
        continuation = nextResult.continuation
        if (nextResult.relatedEndpoint != null) {
            lastRelatedEndpoint = nextResult.relatedEndpoint
        }
        val freshItems =
            nextResult.items
                .distinctBy { it.id }
                .filter { seenIds.add(it.id) }
        // Keep recent-ID history bounded (Metrolist pattern: 500-song ring buffer).
        while (seenIds.size > MAX_SEEN_IDS) {
            val iterator = seenIds.iterator()
            if (!iterator.hasNext()) break
            iterator.next()
            iterator.remove()
        }
        return freshItems.map { it.toMediaItem() }
    }

    companion object {
        private const val MAX_SEEN_IDS = 500

        fun playlist(
            endpoint: WatchEndpoint,
            preloadItem: MediaMetadata? = null,
        ) = YouTubeQueue(
            endpoint = endpoint,
            preloadItem = preloadItem,
            expandToFullQueueWhenAutoLoadMoreDisabled = true,
            useLogin = true,
        )

        fun radio(song: MediaMetadata) =
            YouTubeQueue(
                endpoint =
                    WatchEndpoint(
                        videoId = song.id,
                        playlistId = "RDAMVM${song.id}",
                        params = "wAEB",
                    ),
                preloadItem = song,
                followAutomixPreview = true,
                useLogin = false,
            )
    }
}
