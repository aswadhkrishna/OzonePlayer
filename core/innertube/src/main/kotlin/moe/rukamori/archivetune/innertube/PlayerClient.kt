/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.innertube

import io.ktor.client.call.body
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_TRACK_LYRICS
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_TRACK_RELATED
import moe.rukamori.archivetune.innertube.models.MediaInfo
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.Tabs
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import moe.rukamori.archivetune.innertube.models.YouTubeClient
import moe.rukamori.archivetune.innertube.models.YouTubeClient.Companion.WEB
import moe.rukamori.archivetune.innertube.models.YouTubeClient.Companion.WEB_REMIX
import moe.rukamori.archivetune.innertube.models.getContinuation
import moe.rukamori.archivetune.innertube.models.response.BrowseResponse
import moe.rukamori.archivetune.innertube.models.response.GetQueueResponse
import moe.rukamori.archivetune.innertube.models.response.GetTranscriptResponse
import moe.rukamori.archivetune.innertube.models.response.NextResponse
import moe.rukamori.archivetune.innertube.models.response.PlayerResponse
import moe.rukamori.archivetune.innertube.pages.NextPage
import moe.rukamori.archivetune.innertube.pages.NextResult
import moe.rukamori.archivetune.innertube.pages.RelatedPage
import kotlin.random.Random

object PlayerClient {
    const val MAX_GET_QUEUE_SIZE = 1000
    private val VISITOR_DATA_REGEX = Regex("^Cg[t|s]")

    private inline val innerTube: InnerTube get() = YouTube.innerTube

    internal fun currentPlaybackAuthState(): PlaybackAuthState = YouTube.currentPlaybackAuthState()

    internal fun resolvePlayerPoToken(
        client: YouTubeClient,
        explicitPoToken: String?,
        authState: PlaybackAuthState,
    ): String? =
        authState.resolvePlayerPoToken(
            client = client,
            explicitPoToken = explicitPoToken,
        )

    internal fun resolveGvsPoToken(authState: PlaybackAuthState = currentPlaybackAuthState()): String? =
        authState.resolveGvsPoToken()

    internal fun appendGvsPoToken(
        url: String,
        client: YouTubeClient? = null,
        authState: PlaybackAuthState = currentPlaybackAuthState(),
    ): String {
        val token = authState.resolveGvsPoToken(client) ?: return url
        if (url.contains("pot=")) return url

        val separator = if (url.contains("?")) "&" else "?"
        return "$url${separator}pot=$token"
    }

    suspend fun player(
        videoId: String,
        playlistId: String? = null,
        client: YouTubeClient,
        signatureTimestamp: Int? = null,
        poToken: String? = null,
        setLogin: Boolean = true,
        authState: PlaybackAuthState = currentPlaybackAuthState(),
    ): Result<PlayerResponse> =
        runCatching {
            val resolvedPoToken = resolvePlayerPoToken(client, poToken, authState)
            innerTube
                .player(
                    client = client,
                    videoId = videoId,
                    playlistId = playlistId,
                    signatureTimestamp = signatureTimestamp,
                    poToken = resolvedPoToken,
                    setLogin = setLogin,
                    authState = authState,
                ).body<PlayerResponse>()
        }

    suspend fun registerPlayback(
        playlistId: String? = null,
        playbackTracking: String,
        authState: PlaybackAuthState = currentPlaybackAuthState(),
    ) = runCatching {
        val cpn =
            (1..16)
                .map {
                    "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"[
                        Random.Default.nextInt(
                            0,
                            64,
                        ),
                    ]
                }.joinToString("")

        innerTube.registerPlayback(
            url = playbackTracking,
            playlistId = playlistId,
            cpn = cpn,
            authState = authState,
        )
    }

    private fun List<Tabs.Tab>?.tabEndpoint(
        pageType: String,
        legacyIndex: Int,
    ): BrowseEndpoint? =
        this
            ?.firstOrNull { tab ->
                tab.tabRenderer.endpoint
                    ?.browseEndpoint
                    ?.browseEndpointContextSupportedConfigs
                    ?.browseEndpointContextMusicConfig
                    ?.pageType == pageType
            }?.tabRenderer
            ?.endpoint
            ?.browseEndpoint
            ?: this
                ?.getOrNull(legacyIndex)
                ?.tabRenderer
                ?.endpoint
                ?.browseEndpoint

    private fun isSongRadio(endpoint: WatchEndpoint): Boolean =
        endpoint.videoId != null && endpoint.playlistId.let { it == null || it.startsWith("RDAMVM") }

    private suspend fun executeNextRequest(
        endpoint: WatchEndpoint,
        continuation: String?,
        followAutomixPreview: Boolean,
        useLogin: Boolean,
        visitorDataOverride: String? = null,
    ): NextResult {
        val isRadioSeed = continuation == null && followAutomixPreview && isSongRadio(endpoint)
        val effectivePlaylistId =
            if (isRadioSeed && endpoint.playlistId == null && endpoint.videoId != null) {
                "RDAMVM${endpoint.videoId}"
            } else {
                endpoint.playlistId
            }
        val effectiveParams =
            if (isRadioSeed && endpoint.params == null) {
                "wAEB"
            } else {
                endpoint.params
            }
        val effectiveConfigs =
            if (continuation == null && endpoint.videoId != null && !isRadioSeed) {
                endpoint.watchEndpointMusicSupportedConfigs
                    ?: WatchEndpoint.WatchEndpointMusicSupportedConfigs(
                        watchEndpointMusicConfig =
                            WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig(
                                musicVideoType = MUSIC_VIDEO_TYPE_ATV,
                                hasPersistentPlaylistPanel = true,
                            ),
                    )
            } else {
                endpoint.watchEndpointMusicSupportedConfigs
            }
        val requestEndpoint =
            if (effectivePlaylistId != endpoint.playlistId || effectiveParams != endpoint.params) {
                endpoint.copy(playlistId = effectivePlaylistId, params = effectiveParams)
            } else {
                endpoint
            }

        val response =
            innerTube
                .next(
                    client = WEB_REMIX,
                    videoId = requestEndpoint.videoId,
                    playlistId = requestEndpoint.playlistId,
                    playlistSetVideoId = requestEndpoint.playlistSetVideoId,
                    index = requestEndpoint.index,
                    params = requestEndpoint.params,
                    continuation = continuation,
                    useLogin = useLogin,
                    visitorDataOverride = visitorDataOverride,
                    enablePersistentPlaylistPanel = true,
                    isAudioOnly = true,
                    tunerSettingValue = "AUTOMIX_SETTING_NORMAL",
                    watchEndpointMusicSupportedConfigs = effectiveConfigs,
                ).body<NextResponse>()
        val tabs =
            response.contents.singleColumnMusicWatchNextResultsRenderer
                ?.tabbedRenderer
                ?.watchNextTabbedResultsRenderer
                ?.tabs
        val playlistPanelRenderer =
            response.continuationContents?.playlistPanelContinuation
                ?: tabs
                    ?.firstOrNull()
                    ?.tabRenderer
                    ?.content
                    ?.musicQueueRenderer
                    ?.content
                    ?.playlistPanelRenderer
                ?: return NextResult(
                    title = null,
                    items = emptyList(),
                    currentIndex = null,
                    lyricsEndpoint = tabs.tabEndpoint(MUSIC_PAGE_TYPE_TRACK_LYRICS, legacyIndex = 1),
                    relatedEndpoint = tabs.tabEndpoint(MUSIC_PAGE_TYPE_TRACK_RELATED, legacyIndex = 2),
                    continuation = null,
                    endpoint = requestEndpoint,
                )
        val title =
            tabs
                ?.firstOrNull()
                ?.tabRenderer
                ?.content
                ?.musicQueueRenderer
                ?.header
                ?.musicQueueHeaderRenderer
                ?.subtitle
                ?.runs
                ?.firstOrNull()
                ?.text
        val items =
            playlistPanelRenderer.contents.mapNotNull { content ->
                val renderer = content.resolvedVideoRenderer() ?: return@mapNotNull null
                if (renderer.unplayableText != null) return@mapNotNull null
                NextPage
                    .fromPlaylistPanelVideoRenderer(renderer)
                    ?.let { it to renderer.selected }
            }
        val songs = items.map { it.first }
        val currentIndex = items.indexOfFirst { it.second }.takeIf { it != -1 }
        val lyricsEndpoint = tabs.tabEndpoint(MUSIC_PAGE_TYPE_TRACK_LYRICS, legacyIndex = 1)
        val relatedEndpoint = tabs.tabEndpoint(MUSIC_PAGE_TYPE_TRACK_RELATED, legacyIndex = 2)

        if (followAutomixPreview && continuation == null) {
            playlistPanelRenderer.contents
                .lastOrNull()
                ?.automixPreviewVideoRenderer
                ?.content
                ?.automixPlaylistVideoRenderer
                ?.navigationEndpoint
                ?.watchPlaylistEndpoint
                ?.let { watchPlaylistEndpoint ->
                    val more =
                        executeNextRequest(
                            endpoint = watchPlaylistEndpoint,
                            continuation = null,
                            followAutomixPreview = false,
                            useLogin = useLogin,
                            visitorDataOverride = visitorDataOverride,
                        )
                    return more.copy(
                        title = title ?: more.title,
                        items = (songs + more.items).distinctBy { it.id },
                        lyricsEndpoint = lyricsEndpoint ?: more.lyricsEndpoint,
                        relatedEndpoint = relatedEndpoint ?: more.relatedEndpoint,
                        currentIndex = currentIndex,
                        endpoint = watchPlaylistEndpoint,
                    )
                }
        }
        return NextResult(
            title = title,
            items = songs.distinctBy { it.id },
            currentIndex = currentIndex,
            lyricsEndpoint = lyricsEndpoint,
            relatedEndpoint = relatedEndpoint,
            continuation = playlistPanelRenderer.continuations?.getContinuation(),
            endpoint = requestEndpoint,
        )
    }

    suspend fun next(
        endpoint: WatchEndpoint,
        continuation: String? = null,
        followAutomixPreview: Boolean = true,
        useLogin: Boolean = true,
    ): Result<NextResult> =
        try {
            val hasLogin = useLogin && !currentPlaybackAuthState().cookie.isNullOrBlank()
            val primary =
                runCatching {
                    executeNextRequest(
                        endpoint = endpoint,
                        continuation = continuation,
                        followAutomixPreview = followAutomixPreview,
                        useLogin = hasLogin,
                    )
                }
            primary.exceptionOrNull()?.let { if (it is CancellationException) throw it }

            val primaryResult = primary.getOrNull()
            val seedId = endpoint.videoId
            val primaryHasMore =
                primaryResult != null &&
                    (primaryResult.continuation != null || primaryResult.items.any { it.id != seedId })

            // Fallback ladder (InterTune + Metrolist pattern): if signed-in /next fails or returns
            // only the seed song for a song radio, retry as guest with a fresh visitorData and RDAMVM.
            val shouldFallback =
                continuation == null &&
                    isSongRadio(endpoint) &&
                    seedId != null &&
                    !primaryHasMore &&
                    (hasLogin || primaryResult == null || endpoint.playlistId == null)

            if (shouldFallback) {
                val freshVisitor = visitorData().getOrNull()
                val radioEndpoint =
                    endpoint.copy(
                        playlistId = endpoint.playlistId ?: "RDAMVM$seedId",
                        params = endpoint.params ?: "wAEB",
                    )
                val fallback =
                    runCatching {
                        executeNextRequest(
                            endpoint = radioEndpoint,
                            continuation = null,
                            followAutomixPreview = true,
                            useLogin = false,
                            visitorDataOverride = freshVisitor,
                        )
                    }
                fallback.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                val fallbackResult = fallback.getOrNull()
                when {
                    fallbackResult != null && fallbackResult.items.any { it.id != seedId } -> {
                        val merged =
                            if (primaryResult != null && fallbackResult.items.none { it.id == seedId }) {
                                val seedItem = primaryResult.items.firstOrNull { it.id == seedId }
                                if (seedItem != null) {
                                    fallbackResult.copy(items = (listOf(seedItem) + fallbackResult.items).distinctBy { it.id })
                                } else {
                                    fallbackResult
                                }
                            } else {
                                fallbackResult
                            }
                        Result.success(merged)
                    }
                    primaryResult != null -> Result.success(primaryResult)
                    fallbackResult != null -> Result.success(fallbackResult)
                    else -> primary
                }
            } else {
                primary
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }

    suspend fun lyrics(endpoint: BrowseEndpoint): Result<String?> =
        runCatching {
            val response = innerTube.browse(WEB_REMIX, endpoint.browseId, endpoint.params).body<BrowseResponse>()
            response.contents
                ?.sectionListRenderer
                ?.contents
                ?.firstOrNull()
                ?.musicDescriptionShelfRenderer
                ?.description
                ?.runs
                ?.firstOrNull()
                ?.text
        }

    suspend fun related(endpoint: BrowseEndpoint): Result<RelatedPage> =
        runCatching {
            val response = innerTube.browse(WEB_REMIX, endpoint.browseId).body<BrowseResponse>()
            val songs = mutableListOf<SongItem>()
            val otherPerformances = mutableListOf<SongItem>()
            val albums = mutableListOf<AlbumItem>()
            val artists = mutableListOf<ArtistItem>()
            val playlists = mutableListOf<PlaylistItem>()
            // The 2nd+ song-row carousel shelf is "Other performances" (alternate versions/covers of
            // the same seed song). Keep it separate so recommendations never mix in duplicates.
            var songShelvesSeen = 0
            response.contents?.sectionListRenderer?.contents?.forEach { sectionContent ->
                val shelfContents = sectionContent.musicCarouselShelfRenderer?.contents
                val targetSongs =
                    if (shelfContents?.any { it.musicResponsiveListItemRenderer != null } == true) {
                        if (songShelvesSeen++ == 0) songs else otherPerformances
                    } else {
                        songs
                    }
                shelfContents?.forEach { content ->
                    when (
                        val item =
                            content.musicResponsiveListItemRenderer?.let(RelatedPage.Companion::fromMusicResponsiveListItemRenderer)
                                ?: content.musicTwoRowItemRenderer?.let(RelatedPage.Companion::fromMusicTwoRowItemRenderer)
                    ) {
                        is SongItem -> {
                            if (content.musicResponsiveListItemRenderer
                                    ?.overlay
                                    ?.musicItemThumbnailOverlayRenderer
                                    ?.content
                                    ?.musicPlayButtonRenderer
                                    ?.playNavigationEndpoint
                                    ?.watchEndpoint
                                    ?.watchEndpointMusicSupportedConfigs
                                    ?.watchEndpointMusicConfig
                                    ?.musicVideoType == MUSIC_VIDEO_TYPE_ATV
                            ) {
                                targetSongs.add(item)
                            }
                        }

                        is AlbumItem -> {
                            albums.add(item)
                        }

                        is ArtistItem -> {
                            artists.add(item)
                        }

                        is PlaylistItem -> {
                            playlists.add(item)
                        }

                        null -> {}
                    }
                }
            }
            RelatedPage(
                songs = songs.distinctBy { it.id },
                albums = albums.distinctBy { it.id },
                artists = artists.distinctBy { it.id },
                playlists = playlists.distinctBy { it.id },
                otherPerformances = otherPerformances.distinctBy { it.id },
            )
        }

    suspend fun queue(
        videoIds: List<String>? = null,
        playlistId: String? = null,
    ): Result<List<SongItem>> =
        runCatching {
            if (videoIds != null) {
                assert(videoIds.size <= MAX_GET_QUEUE_SIZE) // Max video limit
            }
            innerTube
                .getQueue(WEB_REMIX, videoIds, playlistId)
                .body<GetQueueResponse>()
                .queueDatas
                .mapNotNull {
                    it.content.playlistPanelVideoRenderer?.let { renderer ->
                        NextPage.fromPlaylistPanelVideoRenderer(renderer)
                    }
                }
        }

    suspend fun transcript(videoId: String): Result<String> =
        runCatching {
            val response = innerTube.getTranscript(WEB, videoId).body<GetTranscriptResponse>()
            response.actions
                ?.firstOrNull()
                ?.updateEngagementPanelAction
                ?.content
                ?.transcriptRenderer
                ?.body
                ?.transcriptBodyRenderer
                ?.cueGroups
                ?.joinToString(
                    separator = "\n",
                ) { group ->
                    val time =
                        group.transcriptCueGroupRenderer.cues[0]
                            .transcriptCueRenderer.startOffsetMs
                    val text =
                        group.transcriptCueGroupRenderer.cues[0]
                            .transcriptCueRenderer.cue.simpleText
                            .trim('♪')
                            .trim(' ')
                    "[%02d:%02d.%03d]$text".format(time / 60000, (time / 1000) % 60, time % 1000)
                }!!
        }

    suspend fun visitorData(): Result<String> =
        runCatching {
            Json
                .parseToJsonElement(innerTube.getSwJsData().bodyAsText().substring(5))
                .jsonArray[0]
                .jsonArray[2]
                .jsonArray
                .first {
                    (it as? JsonPrimitive)?.contentOrNull?.let { candidate ->
                        VISITOR_DATA_REGEX.containsMatchIn(candidate)
                    } ?: false
                }.jsonPrimitive.content
        }

    suspend fun getMediaInfo(videoId: String): Result<MediaInfo> =
        runCatching {
            return innerTube.getMediaInfo(videoId)
        }
}
