/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.pages.ChartsPage
import moe.rukamori.archivetune.innertube.pages.MoodAndGenres
import moe.rukamori.archivetune.personalization.HomeImpressionStore
import moe.rukamori.archivetune.playback.queue.SmartQueueCurator
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

data class SearchDiscoveryData(
    val moodAndGenres: List<MoodAndGenres.Item>,
    val newReleaseAlbums: List<AlbumItem>,
    val chartSections: List<ChartsPage.ChartSection>,
    val suggestedSongs: List<SongItem>,
    val searchedAlbums: List<AlbumItem>,
    val suggestedArtists: List<ArtistItem>,
)

@Singleton
class SearchDiscoveryRepository
    @Inject
    constructor(
        private val database: MusicDatabase,
    ) {
        suspend fun loadDiscovery(
            refreshSeed: Long = HomeImpressionStore.currentRefreshSeed(),
        ): Result<SearchDiscoveryData> =
            withContext(Dispatchers.IO) {
                val startTime = System.currentTimeMillis()
                try {
                    coroutineScope {
                        val explorePageDeferred = async {
                            try {
                                YouTube.explore().getOrThrow()
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                Timber.e(e, "SearchDiscoveryRepository: YouTube.explore() failed: ${e.message}")
                                throw e
                            }
                        }
                        val chartsPageDeferred = async {
                            try {
                                YouTube.getChartsPage().getOrNull() ?: ChartsPage(emptyList(), null)
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                Timber.w(e, "SearchDiscoveryRepository: YouTube.getChartsPage() failed, fallback to empty: ${e.message}")
                                ChartsPage(emptyList(), null)
                            }
                        }
                        val suggestedSongsDeferred = async {
                            try {
                                loadSuggestedSongs(refreshSeed)
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                Timber.w(e, "SearchDiscoveryRepository: loadSuggestedSongs failed: ${e.message}")
                                emptyList()
                            }
                        }
                        val searchedAlbumsDeferred =
                            async {
                                try {
                                    searchItems<AlbumItem>(
                                        query = TopAlbumsQuery,
                                        filter = YouTube.SearchFilter.FILTER_ALBUM,
                                    )
                                } catch (e: Throwable) {
                                    if (e is CancellationException) throw e
                                    Timber.w(e, "SearchDiscoveryRepository: searchItems TopAlbums failed: ${e.message}")
                                    emptyList()
                                }
                            }
                        val suggestedArtistsDeferred = async {
                            try {
                                loadSuggestedArtists(refreshSeed)
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                Timber.w(e, "SearchDiscoveryRepository: loadSuggestedArtists failed: ${e.message}")
                                emptyList()
                            }
                        }

                        val explorePage = explorePageDeferred.await()
                        val chartsPage = chartsPageDeferred.await()
                        val duration = System.currentTimeMillis() - startTime
                        Timber.d("SearchDiscoveryRepository: loadDiscovery completed in ${duration}ms, moods count: ${explorePage.moodAndGenres.size}")

                        Result.success(
                            SearchDiscoveryData(
                                moodAndGenres = explorePage.moodAndGenres,
                                newReleaseAlbums = explorePage.newReleaseAlbums,
                                chartSections = chartsPage.sections,
                                suggestedSongs = suggestedSongsDeferred.await(),
                                searchedAlbums = searchedAlbumsDeferred.await(),
                                suggestedArtists = suggestedArtistsDeferred.await(),
                            ),
                        )
                    }
                } catch (throwable: Throwable) {
                    if (throwable is CancellationException) throw throwable
                    Timber.e(throwable, "SearchDiscoveryRepository: loadDiscovery failed with fatal exception: ${throwable.message}")
                    Result.failure(throwable)
                }
            }

        private suspend inline fun <reified T> searchItems(
            query: String,
            filter: YouTube.SearchFilter,
        ): List<T> =
            try {
                YouTube
                    .search(
                        query = query,
                        filter = filter,
                        useAccountContext = false,
                    ).getOrThrow()
                    .items
                    .filterIsInstance<T>()
            } catch (throwable: Throwable) {
                if (throwable is CancellationException) throw throwable
                emptyList()
            }

        private suspend fun loadSuggestedSongs(refreshSeed: Long): List<SongItem> =
            coroutineScope {
                val mostPlayed =
                    database
                        .mostPlayedSongs(
                            fromTimeStamp = AllHistoryTimestamp,
                            limit = MaxHistoryLookupItems,
                        ).first()
                        .filterNot { song -> song.song.isLocal }
                val recent =
                    database
                        .recentSongs(limit = MaxHistoryLookupItems)
                        .first()
                        .filterNot { song -> song.song.isLocal }
                val seedPool = (mostPlayed + recent).distinctBy { it.id }.take(MaxHistoryLookupItems)
                if (seedPool.isEmpty()) return@coroutineScope emptyList()

                val rng = Random(refreshSeed)
                val penalties = HomeImpressionStore.penaltiesSnapshot()
                val seedSongs = seedPool.shuffled(rng).take(MaxSuggestionSeedItems)
                val seedSongIds = seedPool.mapTo(HashSet()) { song -> song.id }

                val rawCandidates =
                    seedSongs
                        .map { song ->
                            async {
                                loadRelatedSongs(song)
                                    .ifEmpty { searchRelatedSongs(song) }
                            }
                        }.awaitAll()
                        .flatten()
                        .filterNot { song -> song.id in seedSongIds }

                val seenIds = mutableSetOf<String>()
                val seenKeys = mutableSetOf<String>()
                val curated =
                    rawCandidates
                        .filter { song ->
                            if (!seenIds.add(song.id)) return@filter false
                            val key = SmartQueueCurator.dedupKey(song.title, song.artists.firstOrNull()?.name)
                            key.isEmpty() || seenKeys.add(key)
                        }.mapIndexed { idx, song ->
                            val base = (rawCandidates.size - idx).toFloat() * 0.1f
                            val cooldown = penalties[song.id] ?: 0f
                            val jitter = (rng.nextFloat() * 2f - 1f) * 8f
                            song to (base + cooldown + jitter)
                        }.sortedByDescending { it.second }
                        .take(MaxSuggestedItems)
                        .map { it.first }

                if (curated.isNotEmpty()) {
                    HomeImpressionStore.recordShown(curated.map { it.id })
                }
                curated
            }

        private suspend fun loadRelatedSongs(song: Song): List<SongItem> =
            try {
                val nextResult =
                    YouTube
                        .next(
                            endpoint =
                                WatchEndpoint(
                                    videoId = song.id,
                                    playlistId = "RDAMVM${song.id}",
                                    params = "wAEB",
                                ),
                            followAutomixPreview = true,
                            useLogin = false,
                        ).getOrThrow()
                val relatedSongs =
                    nextResult
                        .relatedEndpoint
                        ?.let { endpoint -> YouTube.related(endpoint).getOrNull()?.songs }
                        .orEmpty()
                (relatedSongs + nextResult.items).distinctBy { item -> item.id }
            } catch (throwable: Throwable) {
                if (throwable is CancellationException) throw throwable
                emptyList()
            }

        private suspend fun searchRelatedSongs(song: Song): List<SongItem> =
            searchItems(
                query =
                    buildString {
                        append(song.title)
                        song.artists
                            .firstOrNull()
                            ?.name
                            ?.takeIf(String::isNotBlank)
                            ?.let { artistName ->
                                append(' ')
                                append(artistName)
                            }
                    },
                filter = YouTube.SearchFilter.FILTER_SONG,
            )

        private suspend fun loadSuggestedArtists(refreshSeed: Long): List<ArtistItem> =
            coroutineScope {
                val seedPool =
                    database
                        .mostPlayedArtists(
                            fromTimeStamp = AllHistoryTimestamp,
                            limit = MaxHistoryLookupItems,
                        ).first()
                        .filter { artist -> artist.artist.isYouTubeArtist }
                val rng = Random(refreshSeed xor 0x415254L)
                val seedArtists = seedPool.shuffled(rng).take(MaxSuggestionSeedItems)
                val seedArtistIds = seedPool.mapTo(HashSet()) { artist -> artist.id }

                seedArtists
                    .map { artist ->
                        async {
                            loadRelatedArtists(artist)
                                .ifEmpty { searchRelatedArtists(artist) }
                        }
                    }.awaitAll()
                    .flatten()
                    .filterNot { artist -> artist.id in seedArtistIds }
                    .distinctBy { artist -> artist.id }
                    .shuffled(rng)
                    .take(MaxSuggestedItems)
            }

        private suspend fun loadRelatedArtists(artist: Artist): List<ArtistItem> =
            try {
                YouTube
                    .artist(artist.id)
                    .getOrThrow()
                    .sections
                    .flatMap { section -> section.items }
                    .filterIsInstance<ArtistItem>()
            } catch (throwable: Throwable) {
                if (throwable is CancellationException) throw throwable
                emptyList()
            }

        private suspend fun searchRelatedArtists(artist: Artist): List<ArtistItem> =
            searchItems(
                query = artist.title,
                filter = YouTube.SearchFilter.FILTER_ARTIST,
            )

        private companion object {
            const val AllHistoryTimestamp = 0L
            const val MaxHistoryLookupItems = 25
            const val MaxSuggestionSeedItems = 6
            const val MaxSuggestedItems = 12
            const val TopAlbumsQuery = "top albums"
        }
    }
