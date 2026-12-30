/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.models.SpotifyRecentItem
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.spotify.SectionType
import moe.rukamori.archivetune.spotify.SpotifyHomeAction
import moe.rukamori.archivetune.spotify.SpotifyHomeNavigationEvent
import moe.rukamori.archivetune.spotify.SpotifyHomeScreenState
import moe.rukamori.archivetune.spotify.SpotifyHomeViewModel
import moe.rukamori.archivetune.spotify.SpotifyMapper
import moe.rukamori.archivetune.spotify.SpotifyTracksQueue
import moe.rukamori.archivetune.spotify.models.SpotifyTrack
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.carousel.HeroCarousel
import moe.rukamori.archivetune.ui.component.carousel.HeroItem
import moe.rukamori.archivetune.ui.component.carousel.HeroRollEffects
import moe.rukamori.archivetune.ui.component.carousel.HeroRollPhase
import moe.rukamori.archivetune.ui.component.carousel.rememberHeroRollController
import moe.rukamori.archivetune.ui.component.carousel.rememberRollWheelSoundEngine
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.screens.home.DEFAULT_HERO_SCROLL_TRANSITION_DP
import moe.rukamori.archivetune.ui.screens.home.HomeLayoutConfig
import moe.rukamori.archivetune.ui.screens.home.computeHeroBackdropAlpha
import moe.rukamori.archivetune.ui.screens.home.computeHeroBackdropScale
import moe.rukamori.archivetune.ui.screens.home.computeHeroParallaxTranslationY
import moe.rukamori.archivetune.ui.screens.home.computeHeroScrollProgress
import moe.rukamori.archivetune.ui.screens.spotifyhome.HomeStatePane
import moe.rukamori.archivetune.ui.screens.spotifyhome.SpotifyAlbumSectionRow
import moe.rukamori.archivetune.ui.screens.spotifyhome.SpotifyArtistSectionRow
import moe.rukamori.archivetune.ui.screens.spotifyhome.SpotifyPlaylistSectionRow
import moe.rukamori.archivetune.ui.screens.spotifyhome.SpotifyRecentPanel
import moe.rukamori.archivetune.ui.screens.spotifyhome.SpotifyTrackSectionRow
import moe.rukamori.archivetune.ui.screens.spotifyhome.resolveSpotifySectionTitle
import moe.rukamori.archivetune.ui.utils.LocalPlayerIsExpanded
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl

private const val SPOTIFY_HERO_TARGET_COUNT = 12

private sealed interface SpotifyHeroEntry {
    val item: HeroItem

    data class Track(
        override val item: HeroItem,
        val track: SpotifyTrack,
        val queueTracks: List<SpotifyTrack>,
        val queueTitle: String,
    ) : SpotifyHeroEntry

    data class Album(
        override val item: HeroItem,
        val albumId: String,
    ) : SpotifyHeroEntry

    data class Playlist(
        override val item: HeroItem,
        val playlistId: String,
    ) : SpotifyHeroEntry
}

private fun buildSpotifyHeroEntries(state: SpotifyHomeScreenState.Success): List<SpotifyHeroEntry> {
    val artistAvatars =
        buildMap {
            state.frequentArtists.forEach { artist ->
                val url =
                    artist.images.maxByOrNull { it.width ?: 0 }?.url
                        ?: artist.images.firstOrNull()?.url
                if (!url.isNullOrBlank()) {
                    put(artist.id, url)
                    put(artist.name.lowercase(), url)
                }
            }
        }

    val seenIds = mutableSetOf<String>()
    val entries = mutableListOf<SpotifyHeroEntry>()

    // 1. Primary source: Spotify track sections (Top Tracks / personalized tracks)
    state.sections
        .filter { it.type == SectionType.TRACKS && it.tracks.isNotEmpty() }
        .forEach { section ->
            section.tracks.forEach { track ->
                if (entries.size >= SPOTIFY_HERO_TARGET_COUNT) return entries
                if (!seenIds.add("track_${track.id}")) return@forEach
                val primaryArtist = track.artists.firstOrNull()
                val avatarUrl =
                    primaryArtist?.let {
                        artistAvatars[it.id] ?: artistAvatars[it.name.lowercase()]
                    }
                val thumbUrl =
                    SpotifyMapper.getTrackThumbnail(track)
                        ?.takeIf(String::isNotBlank)
                        ?.resolveHighResArtworkUrl(targetPx = 1080)
                val reason =
                    when {
                        avatarUrl != null && !primaryArtist?.name.isNullOrBlank() ->
                            "Because you listen to ${primaryArtist?.name}"
                        section.title == "spotify_top_tracks" -> "Top on Spotify"
                        else -> "For You"
                    }
                entries +=
                    SpotifyHeroEntry.Track(
                        item =
                            HeroItem(
                                id = track.id,
                                title = track.name,
                                artist = track.artists.joinToString { it.name },
                                thumbnailUrl = thumbUrl,
                                reasonLabel = reason,
                                reasonArtistAvatarUrl = avatarUrl,
                                reasonArtistName = if (avatarUrl != null) primaryArtist?.name else null,
                            ),
                        track = track,
                        queueTracks = section.tracks,
                        queueTitle = section.title,
                    )
            }
        }

    if (entries.isNotEmpty()) return entries

    // 2. Fallback: Recent Spotify albums/playlists when track sections are not yet loaded
    state.recentItems.forEach { recent ->
        if (entries.size >= SPOTIFY_HERO_TARGET_COUNT) return entries
        val thumbUrl =
            recent.thumbnailUrl
                ?.takeIf(String::isNotBlank)
                ?.resolveHighResArtworkUrl(targetPx = 1080)
        when (recent) {
            is SpotifyRecentItem.Album -> {
                if (seenIds.add("album_${recent.id}")) {
                    entries +=
                        SpotifyHeroEntry.Album(
                            item =
                                HeroItem(
                                    id = recent.id,
                                    title = recent.title,
                                    artist = recent.subtitle,
                                    thumbnailUrl = thumbUrl,
                                    reasonLabel = "Recently played",
                                ),
                            albumId = recent.id,
                        )
                }
            }
            is SpotifyRecentItem.Playlist -> {
                if (seenIds.add("playlist_${recent.id}")) {
                    entries +=
                        SpotifyHeroEntry.Playlist(
                            item =
                                HeroItem(
                                    id = recent.id,
                                    title = recent.title,
                                    artist = recent.subtitle,
                                    thumbnailUrl = thumbUrl,
                                    reasonLabel = "Recently played",
                                ),
                            playlistId = recent.id,
                        )
                }
            }
        }
    }

    if (entries.isNotEmpty()) return entries

    // 3. Final fallback: New Releases / album sections
    state.sections
        .filter { it.type == SectionType.ALBUMS && it.albums.isNotEmpty() }
        .forEach { section ->
            section.albums.forEach { album ->
                if (entries.size >= SPOTIFY_HERO_TARGET_COUNT) return entries
                if (!seenIds.add("album_${album.id}")) return@forEach
                val thumbUrl =
                    (album.images.maxByOrNull { it.width ?: 0 }?.url ?: album.images.firstOrNull()?.url)
                        ?.takeIf(String::isNotBlank)
                        ?.resolveHighResArtworkUrl(targetPx = 1080)
                entries +=
                    SpotifyHeroEntry.Album(
                        item =
                            HeroItem(
                                id = album.id,
                                title = album.name,
                                artist = album.artists.joinToString { it.name },
                                thumbnailUrl = thumbUrl,
                                reasonLabel = "New Release",
                            ),
                        albumId = album.id,
                    )
            }
        }

    return entries
}

@Composable
private fun SpotifyHeroSection(
    entries: List<SpotifyHeroEntry>,
    mediaMetadata: MediaMetadata?,
    isPlaying: Boolean,
    navController: NavController,
    playerConnection: PlayerConnection,
    scrollProgressProvider: () -> Float,
    scrollOffsetPxProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return

    val haptics = rememberOzoneHaptics()
    val animationsDisabled = LocalAnimationsDisabled.current
    val isPlayerExpanded = LocalPlayerIsExpanded.current

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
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

    val heroItems = remember(entries) { entries.map { it.item } }
    val entryMap = remember(entries) { entries.associateBy { it.item.id } }

    val soundEngine = rememberRollWheelSoundEngine()
    val rollController = rememberHeroRollController(soundEngine = soundEngine)

    HeroRollEffects(
        controller = rollController,
        items = heroItems,
        isCarouselActive = isCarouselActive,
        animationsDisabled = animationsDisabled,
        soundEngine = soundEngine,
    )

    fun handleEntryClick(id: String, toggleIfCurrent: Boolean = true) {
        val entry = entryMap[id] ?: return
        when (entry) {
            is SpotifyHeroEntry.Track -> {
                if (id == mediaMetadata?.id) {
                    if (toggleIfCurrent) {
                        playerConnection.player.togglePlayPause()
                    } else if (!playerConnection.player.playWhenReady) {
                        playerConnection.player.play()
                    }
                    return
                }
                val startIndex = entry.queueTracks.indexOfFirst { it.id == entry.track.id }.coerceAtLeast(0)
                playerConnection.playQueue(
                    SpotifyTracksQueue(
                        title = entry.queueTitle,
                        initialTracks = entry.queueTracks,
                        startIndex = startIndex,
                        totalCount = entry.queueTracks.size,
                        hasCustomOrder = true,
                    ),
                )
            }
            is SpotifyHeroEntry.Album -> navController.navigate("spotify_album/${entry.albumId}")
            is SpotifyHeroEntry.Playlist -> navController.navigate("spotify_playlist/${entry.playlistId}")
        }
    }

    val currentHandleClick by rememberUpdatedState(::handleEntryClick)

    LaunchedEffect(rollController) {
        var lastHandledToken = rollController.state.completionToken
        snapshotFlow { rollController.state.completionToken }
            .collect { token ->
                if (token > lastHandledToken) {
                    lastHandledToken = token
                    val winner = rollController.state.result
                    if (rollController.state.phase == HeroRollPhase.Landed && winner != null) {
                        currentHandleClick(winner.id, false)
                    }
                }
            }
    }

    BoxWithConstraints(
        modifier =
            modifier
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

        Box(
            modifier =
                Modifier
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
                onTrackClick = { id -> handleEntryClick(id, toggleIfCurrent = true) },
                onTrackLongClick = { haptics.longPress() },
                onRoll = { rollController.roll(isCarouselActive, animationsDisabled) },
                modifier =
                    Modifier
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun SpotifyHomeScreen(
    navController: NavController,
    headerScrollConnection: NestedScrollConnection? = null,
    onHeroScrollProgressChanged: (progress: Float, hasHero: Boolean, scrollOffsetPx: Float) -> Unit = { _, _, _ -> },
    viewModel: SpotifyHomeViewModel = hiltViewModel(),
    onSwitchToYoutube: () -> Unit = {},
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.navigationEvents.collect { event ->
            when (event) {
                is SpotifyHomeNavigationEvent.OpenArtist -> navController.navigate("artist/${event.id}")
            }
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .then(
                    if (headerScrollConnection != null) {
                        Modifier.nestedScroll(headerScrollConnection)
                    } else {
                        Modifier
                    },
                ),
    ) {
        when (val state = screenState) {
            SpotifyHomeScreenState.Loading -> {
                LaunchedEffect(Unit) { onHeroScrollProgressChanged(1f, false, 0f) }
                HomeStatePane(
                    iconResId = null,
                    messageResId = null,
                    showLoadingIndicator = true,
                )
            }
            SpotifyHomeScreenState.Empty -> {
                LaunchedEffect(Unit) { onHeroScrollProgressChanged(1f, false, 0f) }
                HomeStatePane(
                    iconResId = R.drawable.music_note,
                    messageResId = R.string.no_results_found,
                    actionResId = R.string.retry,
                    onAction = { viewModel.onAction(SpotifyHomeAction.Refresh) },
                )
            }
            is SpotifyHomeScreenState.Error -> {
                LaunchedEffect(Unit) { onHeroScrollProgressChanged(1f, false, 0f) }
                if (state.notAuthenticated == true) {
                    HomeStatePane(
                        iconResId = R.drawable.ic_about,
                        messageResId = R.string.spotify_not_connected,
                        actionResId = R.string.home_switch_to_yt,
                        onAction = onSwitchToYoutube,
                    )
                } else {
                    HomeStatePane(
                        iconResId = R.drawable.ic_about,
                        messageResId = state.messageResId,
                        actionResId = R.string.retry,
                        onAction = { viewModel.onAction(SpotifyHomeAction.Refresh) },
                    )
                }
            }
            is SpotifyHomeScreenState.Success -> {
                val lazyListState = rememberLazyListState()
                val heroEntries = remember(state) { buildSpotifyHeroEntries(state) }
                val hasHero = heroEntries.isNotEmpty()
                val density = LocalDensity.current
                val layoutDirection = LocalLayoutDirection.current
                val insetsPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()

                val heroTransitionPx =
                    remember(density) {
                        with(density) { DEFAULT_HERO_SCROLL_TRANSITION_DP.dp.toPx() }
                    }
                val heroScrollOffsetPx by remember(lazyListState, heroTransitionPx, hasHero) {
                    derivedStateOf {
                        if (!hasHero) {
                            heroTransitionPx
                        } else if (lazyListState.firstVisibleItemIndex > 0) {
                            heroTransitionPx.coerceAtLeast(10000f)
                        } else {
                            lazyListState.firstVisibleItemScrollOffset.toFloat().coerceAtLeast(0f)
                        }
                    }
                }
                val heroScrollProgress by remember(lazyListState, heroTransitionPx, hasHero) {
                    derivedStateOf {
                        if (!hasHero) {
                            1f
                        } else {
                            computeHeroScrollProgress(
                                firstVisibleItemIndex = lazyListState.firstVisibleItemIndex,
                                firstVisibleItemScrollOffset = lazyListState.firstVisibleItemScrollOffset,
                                transitionDistancePx = heroTransitionPx,
                            )
                        }
                    }
                }

                LaunchedEffect(hasHero, lazyListState, heroTransitionPx) {
                    snapshotFlow { heroScrollProgress to heroScrollOffsetPx }.collect { (progress, offsetPx) ->
                        onHeroScrollProgressChanged(progress, hasHero, offsetPx)
                    }
                }

                ExpressivePullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.onAction(SpotifyHomeAction.Refresh) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = lazyListState,
                        contentPadding =
                            PaddingValues(
                                start = insetsPadding.calculateStartPadding(layoutDirection),
                                top = if (hasHero) 0.dp else insetsPadding.calculateTopPadding() + 6.dp,
                                end = insetsPadding.calculateEndPadding(layoutDirection),
                                bottom = insetsPadding.calculateBottomPadding(),
                            ),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (hasHero) {
                            item(
                                key = "spotify_hero_carousel",
                                contentType = "trending_hero",
                            ) {
                                SpotifyHeroSection(
                                    entries = heroEntries,
                                    mediaMetadata = mediaMetadata,
                                    isPlaying = isPlaying,
                                    navController = navController,
                                    playerConnection = playerConnection,
                                    scrollProgressProvider = { heroScrollProgress },
                                    scrollOffsetPxProvider = { heroScrollOffsetPx },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }

                        item(key = "spotify_recent_panel", contentType = "recent_panel") {
                            SpotifyRecentPanel(
                                recentItems = state.recentItems,
                                frequentArtists = state.frequentArtists,
                                onPlaylistClick = { playlist -> navController.navigate("spotify_playlist/${playlist.id}") },
                                onAlbumClick = { album -> navController.navigate("spotify_album/${album.id}") },
                                onArtistClick = { artist -> viewModel.onAction(SpotifyHomeAction.ArtistClick(artist)) },
                                modifier = Modifier.animateItem(),
                            )
                        }

                        state.sections.forEachIndexed { index, section ->
                            item(
                                key = "spotify_section_title_${section.title}_$index",
                                contentType = "section_header",
                            ) {
                                HomeSectionHeader(
                                    title = resolveSpotifySectionTitle(section),
                                    modifier = Modifier.animateItem(),
                                )
                            }

                            item(
                                key = "spotify_section_content_${section.title}_$index",
                                contentType = "section_content",
                            ) {
                                when (section.type) {
                                    SectionType.TRACKS -> {
                                        SpotifyTrackSectionRow(
                                            tracks = section.tracks,
                                            horizontalItemWidth = 240.dp,
                                            onTrackClick = { track ->
                                                playerConnection.playQueue(
                                                    SpotifyTracksQueue(
                                                        title = section.title,
                                                        initialTracks = section.tracks,
                                                        startIndex = section.tracks.indexOf(track),
                                                        totalCount = section.tracks.size,
                                                        hasCustomOrder = true,
                                                    ),
                                                )
                                            },
                                            modifier = Modifier.animateItem(),
                                        )
                                    }
                                    SectionType.ARTISTS -> {
                                        SpotifyArtistSectionRow(
                                            artists = section.artists,
                                            onArtistClick = { artist -> viewModel.onAction(SpotifyHomeAction.ArtistClick(artist)) },
                                            modifier = Modifier.animateItem(),
                                        )
                                    }
                                    SectionType.ALBUMS -> {
                                        SpotifyAlbumSectionRow(
                                            albums = section.albums,
                                            onAlbumClick = { album -> navController.navigate("spotify_album/${album.id}") },
                                            modifier = Modifier.animateItem(),
                                        )
                                    }
                                    SectionType.PLAYLISTS -> {
                                        SpotifyPlaylistSectionRow(
                                            playlists = section.playlists,
                                            onPlaylistClick = { playlist ->
                                                navController.navigate("spotify_playlist/${playlist.id}")
                                            },
                                            modifier = Modifier.animateItem(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
