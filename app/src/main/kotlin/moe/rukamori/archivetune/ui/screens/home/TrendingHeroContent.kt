/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.home.HomeAction
import moe.rukamori.archivetune.home.trending.TrendingRepository
import moe.rukamori.archivetune.home.trending.TrendingResolutionResult
import moe.rukamori.archivetune.home.trending.TrendingTrack
import moe.rukamori.archivetune.home.trending.TrendingUiState
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.component.carousel.HeroCarousel
import moe.rukamori.archivetune.ui.component.carousel.HeroItem
import moe.rukamori.archivetune.ui.component.carousel.HeroRollEffects
import moe.rukamori.archivetune.ui.component.carousel.HeroRollPhase
import moe.rukamori.archivetune.ui.component.carousel.rememberHeroRollController
import moe.rukamori.archivetune.ui.component.carousel.rememberRollWheelSoundEngine
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.utils.LocalPlayerIsExpanded

private object HeroArtistAvatarMemoryCache {
    private val urls = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val failedLookups = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val NEGATIVE_TTL_MS = 15 * 60 * 1000L

    fun get(key: String): String? = urls[key]
    fun put(key: String, url: String) {
        if (key.isNotBlank() && url.isNotBlank()) urls[key] = url
    }
    fun isNegativelyCached(key: String): Boolean {
        val ts = failedLookups[key] ?: return false
        return System.currentTimeMillis() - ts < NEGATIVE_TTL_MS
    }
    fun markNotFound(key: String) {
        if (key.isNotBlank()) failedLookups[key] = System.currentTimeMillis()
    }
}

private fun extractReasonPrimaryArtist(track: TrendingTrack): String? {
    val cleanedReason = track.reasonLabel
        ?.replace("✨", "")
        ?.trim()
        .orEmpty()
    val rawCandidate = when {
        cleanedReason.startsWith("Because you listen to", ignoreCase = true) ->
            cleanedReason.removePrefix("Because you listen to").trim()
        track.reasonType.equals("HIGH_AFFINITY_ARTIST", ignoreCase = true) && !track.reasonDetail.isNullOrBlank() ->
            track.reasonDetail
        else -> return null
    }
    return rawCandidate
        .split(Regex("""(?i)[,;&/|]|\bfeat(?:uring)?\.?\b|\bft\.?\b"""))
        .firstOrNull()
        ?.trim()
        ?.takeIf { it.isNotBlank() }
}

@Composable
internal fun TrendingHeroContent(
    trendingState: TrendingUiState?,
    mediaMetadata: MediaMetadata?,
    isPlaying: Boolean,
    navController: NavController,
    playerConnection: PlayerConnection,
    menuState: MenuState,
    trendingRepository: TrendingRepository?,
    inMemoryArtistAvatars: Map<String, String> = emptyMap(),
    scrollProgressProvider: () -> Float = { 0f },
    scrollOffsetPxProvider: () -> Float = { 0f },
    onAction: (HomeAction) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = rememberOzoneHaptics()
    val animationsDisabled = LocalAnimationsDisabled.current
    val isPlayerExpanded = LocalPlayerIsExpanded.current
    val scope = rememberCoroutineScope()

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isLifecycleResumed = event.targetState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    var isSectionInViewport by remember { mutableStateOf(true) }

    val isCarouselActive = isLifecycleResumed && !isPlayerExpanded && isSectionInViewport

    // Separate trending source: uses dedicated heroTracks (YouTube Music charts + JioSaavn personalized),
    // falling back to current trending tracks. Never reads from Quick picks.
    val tracks = trendingState?.heroTracks?.takeIf { it.isNotEmpty() } ?: trendingState?.currentTracks.orEmpty()
    val resolvedArtistAvatars = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(tracks, inMemoryArtistAvatars) {
        if (tracks.isEmpty()) return@LaunchedEffect
        val queries = tracks.mapNotNull { track ->
            val primaryArtist = extractReasonPrimaryArtist(track) ?: return@mapNotNull null
            val key = primaryArtist.lowercase()
            val ytArtistId = track.youtubeSongItem?.artists?.firstOrNull()?.id
            Triple(key, primaryArtist, ytArtistId)
        }.distinctBy { it.first }

        if (queries.isEmpty()) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            for ((key, primaryArtist, ytArtistId) in queries) {
                if (resolvedArtistAvatars.containsKey(key)) continue

                val cached = HeroArtistAvatarMemoryCache.get(key)
                    ?: ytArtistId?.let { HeroArtistAvatarMemoryCache.get(it) }
                if (!cached.isNullOrBlank()) {
                    withContext(Dispatchers.Main) { resolvedArtistAvatars[key] = cached }
                    continue
                }

                val inMemory = inMemoryArtistAvatars[key]
                    ?: ytArtistId?.let { inMemoryArtistAvatars[it] }
                if (!inMemory.isNullOrBlank()) {
                    HeroArtistAvatarMemoryCache.put(key, inMemory)
                    withContext(Dispatchers.Main) { resolvedArtistAvatars[key] = inMemory }
                    continue
                }

                val dbUrl = runCatching {
                    val byId = ytArtistId?.let { playerConnection.database.getArtistById(it)?.thumbnailUrl }
                    byId?.takeIf { it.isNotBlank() }
                        ?: playerConnection.database.artistByName(primaryArtist)?.thumbnailUrl
                }.getOrNull()
                if (!dbUrl.isNullOrBlank()) {
                    HeroArtistAvatarMemoryCache.put(key, dbUrl)
                    withContext(Dispatchers.Main) { resolvedArtistAvatars[key] = dbUrl }
                    continue
                }

                if (HeroArtistAvatarMemoryCache.isNegativelyCached(key)) continue

                val remoteUrl = try {
                    YouTube.search(primaryArtist, YouTube.SearchFilter.FILTER_ARTIST)
                        .getOrNull()
                        ?.items
                        ?.filterIsInstance<ArtistItem>()
                        ?.firstOrNull()
                        ?.thumbnail
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }

                if (!remoteUrl.isNullOrBlank()) {
                    HeroArtistAvatarMemoryCache.put(key, remoteUrl)
                    withContext(Dispatchers.Main) { resolvedArtistAvatars[key] = remoteUrl }
                } else {
                    HeroArtistAvatarMemoryCache.markNotFound(key)
                }
            }
        }
    }

    val heroItems = remember(tracks, inMemoryArtistAvatars, resolvedArtistAvatars.toMap()) {
        tracks.map { track ->
            val reasonArtist = extractReasonPrimaryArtist(track)
            val reasonKey = reasonArtist?.lowercase()
            val ytArtistId = track.youtubeSongItem?.artists?.firstOrNull()?.id
            val avatarUrl = reasonKey?.let { key ->
                resolvedArtistAvatars[key]
                    ?: inMemoryArtistAvatars[key]
                    ?: ytArtistId?.let { inMemoryArtistAvatars[it] }
                    ?: HeroArtistAvatarMemoryCache.get(key)
            }
            HeroItem(
                id = track.id,
                title = track.title,
                artist = track.artist,
                thumbnailUrl = track.artworkUrl,
                reasonLabel = track.reasonLabel,
                reasonArtistAvatarUrl = avatarUrl,
                reasonArtistName = reasonArtist,
            )
        }
    }

    val trackMap = remember(tracks) { tracks.associateBy { it.id } }
    var actionTargetTrack by remember { mutableStateOf<TrendingTrack?>(null) }

    val soundEngine = rememberRollWheelSoundEngine()
    val rollController = rememberHeroRollController(soundEngine = soundEngine)

    HeroRollEffects(
        controller = rollController,
        items = heroItems,
        isCarouselActive = isCarouselActive,
        animationsDisabled = animationsDisabled,
        soundEngine = soundEngine,
    )

    fun playTrack(id: String, toggleIfCurrent: Boolean = true) {
        if (id == mediaMetadata?.id) {
            if (toggleIfCurrent) {
                playerConnection.player.togglePlayPause()
            } else if (!playerConnection.player.playWhenReady) {
                playerConnection.player.play()
            }
            return
        }

        val track = trackMap[id]
        if (track != null) {
            if (track.isLocal) {
                scope.launch {
                    val song = withContext(Dispatchers.IO) {
                        playerConnection.database.song(track.id).first()
                    }
                    if (song != null) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = track.title,
                                items = listOf(song.toMediaItem()),
                            ),
                        )
                    }
                }
            } else if (track.youtubeSongItem != null) {
                playerConnection.playQueue(YouTubeQueue.radio(track.youtubeSongItem.toMediaMetadata()))
            } else if (trendingRepository != null) {
                scope.launch {
                    when (val res = trendingRepository.resolver.resolveTrack(track)) {
                        is TrendingResolutionResult.Success -> {
                            playerConnection.playQueue(YouTubeQueue.radio(res.songItem.toMediaMetadata()))
                        }
                        TrendingResolutionResult.NotFound -> {
                            val fallbackSongItem = moe.rukamori.archivetune.innertube.models.SongItem(
                                id = track.id,
                                title = track.title,
                                artists = listOf(Artist(name = track.artist, id = null)),
                                thumbnail = track.artworkUrl ?: "",
                                duration = track.durationSeconds ?: 0,
                                endpoint = moe.rukamori.archivetune.innertube.models.WatchEndpoint(videoId = track.id),
                            )
                            playerConnection.playQueue(YouTubeQueue.radio(fallbackSongItem.toMediaMetadata()))
                        }
                    }
                }
            }
        }
    }

    val currentPlayTrack by rememberUpdatedState(::playTrack)

    LaunchedEffect(rollController) {
        var lastHandledToken = rollController.state.completionToken
        snapshotFlow { rollController.state.completionToken }
            .collect { token ->
                if (token > lastHandledToken) {
                    lastHandledToken = token
                    val winner = rollController.state.result
                    if (rollController.state.phase == HeroRollPhase.Landed && winner != null) {
                        currentPlayTrack(winner.id, false)
                    }
                }
            }
    }

    fun showTrackMenu(id: String) {
        val track = trackMap[id] ?: return
        haptics.longPress()
        actionTargetTrack = track
    }

    actionTargetTrack?.let { selected ->
        RecommendationActionsDialog(
            track = selected,
            navController = navController,
            menuState = menuState,
            onAction = onAction,
            onDismiss = { actionTargetTrack = null },
        )
    }

    if (heroItems.isEmpty()) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInWindow()
                val visible = bounds.bottom > 0 && bounds.top < screenHeightPx
                if (isSectionInViewport != visible) {
                    isSectionInViewport = visible
                }
            },
    ) {
        val heroHeight = HomeLayoutConfig.heroCarouselHeight(maxWidth)
        val heroHeightPx = with(density) { heroHeight.toPx() }

        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clipToBounds(),
        ) {
            HeroCarousel(
                items = heroItems,
                rollCandidates = heroItems,
                rollState = rollController.state,
                mediaMetadata = mediaMetadata,
                isPlaying = isPlaying,
                isCarouselActive = isCarouselActive,
                onTrackClick = ::playTrack,
                onTrackLongClick = ::showTrackMenu,
                onRoll = { rollController.roll(isCarouselActive, animationsDisabled) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
                    .graphicsLayer {
                        if (!animationsDisabled) {
                            val p = scrollProgressProvider().coerceIn(0f, 1f)
                            val offset = scrollOffsetPxProvider()
                            translationY = computeHeroParallaxTranslationY(offset, heroHeightPx)
                            val s = computeHeroBackdropScale(p)
                            scaleX = s
                            scaleY = s
                            alpha = computeHeroBackdropAlpha(p)
                        } else {
                            translationY = 0f
                            scaleX = 1f
                            scaleY = 1f
                            alpha = 1f
                        }
                    },
            )
        }
    }
}
