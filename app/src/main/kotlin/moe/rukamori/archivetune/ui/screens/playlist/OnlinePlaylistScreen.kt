/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalDownloadUtil
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.LikeSource
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.menu.SelectionMediaMetadataMenu
import moe.rukamori.archivetune.ui.utils.HeaderDownloadItem
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.ui.utils.sendAddMissingDownloads
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.OnlinePlaylistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlinePlaylistScreen(
    navController: NavController,
    viewModel: OnlinePlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val haptics = rememberOzoneHaptics()
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val queueTitle by playerConnection.queueTitle.collectAsStateWithLifecycle()

    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val songs by viewModel.playlistSongs.collectAsStateWithLifecycle()
    val viewCounts by viewModel.viewCounts.collectAsStateWithLifecycle()
    val dbPlaylist by viewModel.dbPlaylist.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isLoadingMore.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val downloadUtil = LocalDownloadUtil.current

    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
    val (disableBlur) = rememberPreference(DisableBlurKey, false)

    val systemBarsTopPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val searchState = rememberOnlinePlaylistSearchState(songs)
    val downloadUiState = rememberOnlinePlaylistDownloadUiState()
    var showDownloadSheet by rememberSaveable { mutableStateOf(false) }

    var entranceVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entranceVisible = true
    }

    val (gradientColors, _) =
        rememberOnlinePlaylistGradientState(
            thumbnailUrl = playlist?.thumbnail,
            context = context,
            fallbackColor = MaterialTheme.colorScheme.surface.toArgb(),
            lazyListState = lazyListState,
        )

    OnlinePlaylistEffects(
        searchState = searchState,
        downloadUiState = downloadUiState,
        songs = songs,
        downloadUtil = downloadUtil,
        lazyListState = lazyListState,
        onLoadMore = viewModel::loadMoreSongs,
    )

    val uiState =
        rememberOnlinePlaylistUiState(
            playlist = playlist,
            songs = songs,
            viewCounts = viewCounts,
            isLoading = isLoading,
            isRefreshing = isRefreshing,
            isLoadingMore = isLoadingMore,
            error = error,
            dbPlaylist = dbPlaylist,
            hasContinuation = viewModel.continuation != null,
        )

    val actions =
        rememberOnlinePlaylistActions(
            playlist = playlist,
            songs = songs,
            dbPlaylist = dbPlaylist,
            downloadUiState = downloadUiState,
            searchState = searchState,
            mediaMetadataId = mediaMetadata?.id,
            playerConnection = playerConnection,
            database = database,
            coroutineScope = coroutineScope,
            snackbarHostState = snackbarHostState,
            navController = navController,
            menuState = menuState,
            context = context,
            haptics = haptics,
            onRetry = viewModel::retry,
            onLoadMore = viewModel::loadMoreSongs,
            onDownloadLongClick = { showDownloadSheet = true },
        )

    val playlistTitle = uiState.playlist?.title.orEmpty()
    val isPlaylistActive =
        remember(queueTitle, playlistTitle, mediaMetadata?.id) {
            PlaylistUiHelpers.isPlaylistActive(
                queueTitle = queueTitle,
                playlistTitle = playlistTitle,
                activeMediaId = mediaMetadata?.id,
            )
        }
    val isPlaylistPlaying = isPlaylistActive && isPlaying
    val totalDurationSeconds = remember(songs) { songs.sumOf { (it.duration ?: 0).coerceAtLeast(0) } }

    val collageThumbnails =
        remember(playlist?.thumbnail, songs) {
            val candidates =
                buildList {
                    playlist?.thumbnail?.let { add(it) }
                    songs.take(8).forEach { add(it.thumbnail) }
                }
            PlaylistUiHelpers.selectCollageThumbnails(
                thumbnails = candidates,
                fallbackThumbnail = playlist?.thumbnail,
            )
        }
    val ambientCoverUrl = playlist?.thumbnail ?: collageThumbnails.firstOrNull()

    val density = LocalDensity.current
    val headerHeightPx = remember(density) { with(density) { 360.dp.toPx() } }
    val parallaxState by remember(headerHeightPx) {
        derivedStateOf {
            PlaylistUiHelpers.computeHeaderParallax(
                firstVisibleItemIndex = lazyListState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = lazyListState.firstVisibleItemScrollOffset,
                headerHeightPx = headerHeightPx,
            )
        }
    }

    val headerItems by remember(uiState.isLoading, uiState.playlist, searchState.isSearching) {
        derivedStateOf {
            val current = uiState.playlist
            if (!uiState.isLoading && current != null && !searchState.isSearching) 1 else 0
        }
    }

    val handlePlayToggle: () -> Unit = {
        if (isPlaylistActive) {
            playerConnection.player.togglePlayPause()
        } else {
            actions.onPlay()
        }
    }

    val baseInsets = LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues()
    val listContentPadding =
        PaddingValues(
            top = 0.dp,
            bottom = baseInsets.calculateBottomPadding() + 28.dp,
        )

    ExpressivePullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = viewModel::refresh,
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
    ) {
        PlaylistAmbientBackdrop(
            coverUrl = ambientCoverUrl,
            gradientColors = gradientColors,
            parallaxProvider = { parallaxState },
            disableBlur = disableBlur,
            surfaceColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        LazyColumn(
            state = lazyListState,
            contentPadding = listContentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            if (uiState.isLoading) {
                onlinePlaylistShimmerItem(systemBarsTopPadding = systemBarsTopPadding)
            } else if (uiState.playlist != null) {
                if (searchState.isSearching) {
                    item(key = "search_spacer") {
                        Spacer(modifier = Modifier.height(systemBarsTopPadding + 126.dp))
                    }
                } else {
                    onlinePlaylistHeaderItem(
                        playlist = uiState.playlist,
                        isBookmarked = uiState.isBookmarked,
                        downloadState = downloadUiState.downloadState,
                        gradientColors = gradientColors,
                        systemBarsTopPadding = systemBarsTopPadding,
                        actions = actions.copy(onPlay = handlePlayToggle),
                        collageThumbnails = collageThumbnails,
                        metadataDurationSeconds = totalDurationSeconds,
                        isPlaylistPlaying = isPlaylistPlaying,
                        entranceVisible = entranceVisible,
                        parallaxProvider = { parallaxState },
                    )
                }

                if (uiState.songs.isEmpty() && !uiState.isLoading && uiState.error == null) {
                    onlinePlaylistEmptyItem()
                }

                onlinePlaylistSongItems(
                    wrappedSongs = searchState.wrappedSongs,
                    viewCounts = uiState.viewCounts,
                    activeMediaId = mediaMetadata?.id,
                    isPlaying = isPlaying,
                    selection = searchState.selection,
                    hideExplicit = hideExplicit,
                    actions = actions,
                    downloads = downloadUiState.downloads,
                    onPlayNext = { songItem ->
                        playerConnection.playNext(songItem.toMediaItem())
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.playing_next_song, songItem.title),
                            )
                        }
                    },
                    entranceVisible = entranceVisible,
                )

                if (uiState.hasContinuation && uiState.songs.isNotEmpty() && uiState.isLoadingMore) {
                    onlinePlaylistLoadingMoreItem()
                }
            } else {
                item(key = "error_spacer") {
                    Spacer(modifier = Modifier.height(systemBarsTopPadding + 76.dp))
                }
                onlinePlaylistErrorItem(
                    error = uiState.error,
                    onRetry = actions.onRetry,
                )
            }
        }

        OnlinePlaylistScrollbar(
            scrollState = lazyListState,
            headerItems = headerItems,
            modifier =
                Modifier
                    .padding(baseInsets)
                    .align(Alignment.CenterEnd),
        )

        Column(modifier = Modifier.align(Alignment.TopCenter)) {
            PlaylistFloatingTopBar(
                title = playlistTitle,
                scrimAlpha = if (searchState.isSearching) 1f else parallaxState.topBarScrimAlpha,
                showCollapsedTitle = !searchState.isSearching && parallaxState.topBarScrimAlpha > 0.35f,
                isPlaying = isPlaylistPlaying,
                isSearching = searchState.isSearching,
                selection = searchState.selection,
                selectedCountLabel =
                    pluralStringResource(
                        R.plurals.n_song,
                        searchState.selectedSongsCount,
                        searchState.selectedSongsCount,
                    ),
                isAllSelected =
                    searchState.wrappedSongs.isNotEmpty() &&
                        searchState.selectedSongsCount == searchState.wrappedSongs.size,
                onBackClick = {
                    when {
                        searchState.isSearching -> searchState.closeSearch()
                        searchState.selection -> searchState.selection = false
                        else -> navController.navigateUp()
                    }
                },
                onBackLongClick = {
                    if (!searchState.isSearching && !searchState.selection) {
                        navController.backToMain()
                    }
                },
                onSearchToggle = {
                    if (searchState.isSearching) {
                        searchState.closeSearch()
                    } else {
                        searchState.isSearching = true
                    }
                },
                onQuickPlayClick = handlePlayToggle,
                onToggleSelectAll = { searchState.toggleSelectAll() },
                onSelectionMenuClick = {
                    menuState.show {
                        SelectionMediaMetadataMenu(
                            songSelection =
                                searchState.wrappedSongs
                                    .filter { it.isSelected }
                                    .mapNotNull {
                                        it.item.second
                                            .toMediaItem()
                                            .metadata
                                    },
                            onDismiss = menuState::dismiss,
                            clearAction = { searchState.selection = false },
                            currentItems = emptyList(),
                            likeSourceHint =
                                if (uiState.playlist?.id?.startsWith("spotify:") == true) {
                                    LikeSource.SPOTIFY
                                } else {
                                    null
                                },
                        )
                    }
                },
                overflowMenuItems = emptyList(),
                onCustomOverflowClick = if (uiState.playlist != null) actions.onMenu else null,
                accentTint = gradientColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
                showQuickPlay = uiState.playlist?.playEndpoint != null,
            )

            PlaylistInlineSearchBar(
                visible = searchState.isSearching,
                query = searchState.query,
                onQueryChange = { searchState.query = it },
                focusRequester = searchState.focusRequester,
                onClear = { searchState.query = TextFieldValue() },
                modifier = Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
            )
        }

        OnlinePlaylistDownloadProgressToolbar(
            downloadUiState = downloadUiState,
            songs = uiState.songs,
            context = context,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues())
                    .padding(bottom = 16.dp),
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime))
                    .align(Alignment.BottomCenter),
        )

        if (showDownloadSheet && playlist != null) {
            PlaylistDownloadSheet(
                title = playlist?.title.orEmpty(),
                thumbnailUrl = playlist?.thumbnail,
                songs = songs.map { it.toDownloadableSong() }.distinctBy { it.id },
                downloads = downloadUiState.downloads,
                hasMoreSongs = viewModel.continuation != null,
                onLoadMore = viewModel::loadMoreSongs,
                onDismiss = { showDownloadSheet = false },
                accentColor = gradientColors.firstOrNull(),
                onStartDownload = { selectedList ->
                    downloadUiState.dismissed = false
                    sendAddMissingDownloads(
                        context = context,
                        songs = selectedList.map { HeaderDownloadItem(id = it.id, title = it.title) }.distinctBy { it.id },
                        downloads = downloadUiState.downloads,
                    )
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.playlist_download_started, selectedList.size),
                        )
                    }
                },
            )
        }
    }
}
