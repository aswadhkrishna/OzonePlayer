/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem

/**
 * Fetches curated, official square album artwork via unauthenticated YouTube Music album search
 * (`FILTER_ALBUM`), strictly rejecting YouTube video thumbnails (`ytimg.com`) and spam/clickbait.
 */
internal object CuratedWallArtworkProvider {
    private const val FETCH_TIMEOUT_MS = 5_000L
    private const val ALBUMS_PER_ARTIST = 5
    private const val MAX_ARTWORKS = 45

    private val curatedQueries: List<String> = listOf(
        "The Weeknd",
        "Daft Punk",
        "Tame Impala",
        "A. R. Rahman",
        "Sushin Shyam",
        "Billie Eilish",
        "Frank Ocean",
        "Lana Del Rey",
        "Cigarettes After Sex",
        "Arctic Monkeys",
    )

    suspend fun fetchCleanAlbumCovers(): List<String> =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                try {
                    val artistBuckets = coroutineScope {
                        curatedQueries.map { query ->
                            async { fetchAlbumsForQuery(query) }
                        }.awaitAll()
                    }
                    interleaveAndFilter(artistBuckets)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    emptyList()
                }
            } ?: emptyList()
        }

    private suspend fun fetchAlbumsForQuery(query: String): List<RawAlbumArtCandidate> =
        try {
            val result = YouTube.search(
                query = query,
                filter = YouTube.SearchFilter.FILTER_ALBUM,
                useAccountContext = false,
            ).getOrNull() ?: return emptyList()

            result.items
                .filterIsInstance<AlbumItem>()
                .take(ALBUMS_PER_ARTIST * 2)
                .map { album ->
                    RawAlbumArtCandidate(
                        title = album.title,
                        artist = album.artists?.joinToString(", ") { it.name }.orEmpty(),
                        thumbnailUrl = album.thumbnail,
                    )
                }
                .filter { WallArtworkFilter.isAllowedHost(it.thumbnailUrl) && !WallArtworkFilter.isBlockedByKeyword(it.title, it.artist) }
                .take(ALBUMS_PER_ARTIST)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }

    /**
     * Interleaves albums round-robin across artists so neighboring tiles on the wall
     * always showcase varied visual palettes instead of clumping one discography together.
     */
    private fun interleaveAndFilter(buckets: List<List<RawAlbumArtCandidate>>): List<String> {
        val maxLen = buckets.maxOfOrNull { it.size } ?: 0
        val interleaved = mutableListOf<RawAlbumArtCandidate>()
        for (i in 0 until maxLen) {
            for (bucket in buckets) {
                bucket.getOrNull(i)?.let { interleaved.add(it) }
            }
        }
        return WallArtworkFilter.filterAndNormalize(
            candidates = interleaved,
            targetCount = MAX_ARTWORKS,
        )
    }
}
