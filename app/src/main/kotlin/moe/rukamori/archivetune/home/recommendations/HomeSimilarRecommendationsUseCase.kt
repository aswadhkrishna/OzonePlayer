/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.home.recommendations

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.aicontentfilter.FilterAiContentUseCase
import moe.rukamori.archivetune.aicontentfilter.LoadAiContentFilterPolicyUseCase
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.HideVideoKey
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.extensions.filterBlockedArtists
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.filterExplicit
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.models.SimilarRecommendation
import moe.rukamori.archivetune.personalization.HomeImpressionStore
import moe.rukamori.archivetune.playback.queue.SmartQueueCurator
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import javax.inject.Inject
import kotlin.random.Random

class HomeSimilarRecommendationsUseCase
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val database: MusicDatabase,
        private val loadAiContentFilterPolicy: LoadAiContentFilterPolicyUseCase,
        private val filterAiContent: FilterAiContentUseCase,
    ) {
        suspend operator fun invoke(
            refreshSeed: Long = HomeImpressionStore.currentRefreshSeed(),
        ): List<SimilarRecommendation> =
            withContext(Dispatchers.IO) {
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideo = context.dataStore.get(HideVideoKey, false)
                val blockedArtistIds = database.getBlockedArtistIds().toSet()
                val aiContentFilterPolicy = loadAiContentFilterPolicy()
                val fromTimeStamp = System.currentTimeMillis() - 86400000L * 14L
                val epoch = HomeImpressionStore.currentRefreshEpoch()
                val rng = Random(refreshSeed)
                val penalties = HomeImpressionStore.penaltiesSnapshot()
                val surfacedIds = mutableListOf<String>()

                var topArtists =
                    database
                        .mostPlayedArtists(fromTimeStamp, limit = 25)
                        .first()
                        .filter { it.artist.blockedAt == null && it.artist.isYouTubeArtist }
                if (topArtists.size < 6) {
                    topArtists =
                        (
                            topArtists +
                                database
                                    .mostPlayedArtists(0L, limit = 25)
                                    .first()
                                    .filter { it.artist.blockedAt == null && it.artist.isYouTubeArtist }
                            ).distinctBy { it.id }
                }

                val selectedArtists = rotateSubset(topArtists, count = 3, epoch = epoch, rng = rng)

                val artistRecommendations =
                    selectedArtists
                        .mapNotNull { artistSeed ->
                            val items = mutableListOf<YTItem>()
                            YouTube.artist(artistSeed.id).onSuccess { page ->
                                items +=
                                    page.sections
                                        .getOrNull(page.sections.size - 2)
                                        ?.items
                                        .orEmpty()
                                items +=
                                    page.sections
                                        .lastOrNull()
                                        ?.items
                                        .orEmpty()
                            }
                            val filtered =
                                deduplicateAndRankItems(
                                    items = filterAiContent(
                                        items
                                            .filterExplicit(hideExplicit)
                                            .filterVideo(hideVideo)
                                            .filterBlockedArtists(blockedArtistIds),
                                        aiContentFilterPolicy,
                                    ),
                                    penalties = penalties,
                                    rng = rng,
                                )
                            if (filtered.isEmpty()) return@mapNotNull null
                            filtered.forEach { if (it is SongItem) surfacedIds += it.id }
                            SimilarRecommendation(
                                title = artistSeed,
                                items = filtered,
                            )
                        }

                var topSongs =
                    database
                        .mostPlayedSongs(fromTimeStamp, limit = 25)
                        .first()
                        .filter { !it.song.isLocal }
                if (topSongs.size < 6) {
                    topSongs =
                        (
                            topSongs +
                                database
                                    .mostPlayedSongs(0L, limit = 25)
                                    .first()
                                    .filter { !it.song.isLocal }
                            ).distinctBy { it.id }
                }

                val selectedSongs = rotateSubset(topSongs, count = 2, epoch = epoch + 1, rng = rng)

                val songRecommendations =
                    selectedSongs
                        .mapNotNull { song ->
                            val endpoint =
                                YouTube.next(
                                    endpoint = WatchEndpoint(videoId = song.id),
                                    followAutomixPreview = false,
                                    useLogin = false,
                                ).getOrNull()?.relatedEndpoint
                                    ?: return@mapNotNull null
                            val page = YouTube.related(endpoint).getOrNull() ?: return@mapNotNull null
                            val pooled =
                                page.songs.shuffled(rng).take(10) +
                                    page.albums.shuffled(rng).take(4) +
                                    page.artists.shuffled(rng).take(4) +
                                    page.playlists.shuffled(rng).take(4)
                            val filtered =
                                deduplicateAndRankItems(
                                    items = filterAiContent(
                                        pooled
                                            .filterExplicit(hideExplicit)
                                            .filterVideo(hideVideo)
                                            .filterBlockedArtists(blockedArtistIds),
                                        aiContentFilterPolicy,
                                    ),
                                    penalties = penalties,
                                    rng = rng,
                                )
                            if (filtered.isEmpty()) return@mapNotNull null
                            filtered.forEach { if (it is SongItem) surfacedIds += it.id }
                            SimilarRecommendation(
                                title = song,
                                items = filtered,
                            )
                        }

                if (surfacedIds.isNotEmpty()) {
                    HomeImpressionStore.recordShown(surfacedIds)
                }

                (artistRecommendations + songRecommendations).shuffled(rng)
            }

        private fun <T> rotateSubset(
            pool: List<T>,
            count: Int,
            epoch: Int,
            rng: Random,
        ): List<T> {
            if (pool.size <= count) return pool.shuffled(rng)
            val stride = count.coerceAtLeast(1)
            val start = ((epoch.coerceAtLeast(0) * stride) % pool.size)
            val rotated = buildList(pool.size) {
                for (i in pool.indices) {
                    add(pool[(start + i) % pool.size])
                }
            }
            return rotated.take((count * 2).coerceAtMost(rotated.size)).shuffled(rng).take(count)
        }

        private fun deduplicateAndRankItems(
            items: List<YTItem>,
            penalties: Map<String, Float>,
            rng: Random,
        ): List<YTItem> {
            val seenIds = mutableSetOf<String>()
            val seenKeys = mutableSetOf<String>()
            val deduped = items.filter { item ->
                if (!seenIds.add(item.id)) return@filter false
                if (item is SongItem) {
                    val key = SmartQueueCurator.dedupKey(item.title, item.artists.firstOrNull()?.name)
                    if (key.isNotEmpty() && !seenKeys.add(key)) return@filter false
                }
                true
            }
            return deduped.sortedByDescending { item ->
                val cooldown = penalties[item.id] ?: 0f
                val jitter = (rng.nextFloat() * 2f - 1f) * 8f
                cooldown + jitter
            }
        }
    }
