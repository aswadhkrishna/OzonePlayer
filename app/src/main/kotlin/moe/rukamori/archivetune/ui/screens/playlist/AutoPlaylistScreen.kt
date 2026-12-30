/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastSumBy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AutoPlaylistSongSortDescendingKey
import moe.rukamori.archivetune.constants.AutoPlaylistSongSortType
import moe.rukamori.archivetune.constants.AutoPlaylistSongSortTypeKey
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.LikeSource
import moe.rukamori.archivetune.constants.YtmSyncKey
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.menu.SelectionSongMenu
import moe.rukamori.archivetune.ui.screens.playlist.auto.AutoPlaylistHeader
import moe.rukamori.archivetune.ui.screens.playlist.auto.AutoPlaylistRemoveDownloadDialog
import moe.rukamori.archivetune.ui.screens.playlist.auto.autoPlaylistEmptyState
import moe.rukamori.archivetune.ui.screens.playlist.auto.autoPlaylistRuleCards
import moe.rukamori.archivetune.ui.screens.playlist.auto.autoPlaylistTrackRows
import moe.rukamori.archivetune.ui.screens.playlist.auto.playlistScrollbar
import moe.rukamori.archivetune.ui.screens.playlist.auto.rememberAutoPlaylistDownloadState
import moe.rukamori.archivetune.ui.screens.playlist.auto.rememberAutoPlaylistGradientColors
import moe.rukamori.archivetune.ui.screens.playlist.auto.rememberAutoPlaylistSearchState
import moe.rukamori.archivetune.ui.utils.HeaderDownloadItem
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.ui.utils.sendAddMissingDownloads
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.AutoPlaylistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: AutoPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val haptics = rememberOzoneHaptics()
    val focusManager = LocalFocusManager.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val queueTitle by playerConnection.queueTitle.collectAsStateWithLifecycle()
    val playlist =
        if (viewModel.playlist == "liked") stringResource(R.string.liked) else stringResource(R.string.offline)

    val songs by viewModel.likedSongs.collectAsStateWithLifecycle()

    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val (disableBlur) = rememberPreference(DisableBlurKey, false)

    val likeLength = remember(songs) { songs.fastSumBy { it.song.duration } }

    val playlistId = viewModel.playlist
    val playlistType =
        when (playlistId) {
            "liked" -> PlaylistType.LIKE
            "downloaded" -> PlaylistType.DOWNLOAD
            else -> PlaylistType.OTHER
        }

    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            AutoPlaylistSongSortTypeKey,
            AutoPlaylistSongSortType.CREATE_DATE,
        )
    val (sortDescending, onSortDescendingChange) = rememberPreference(AutoPlaylistSongSortDescendingKey, true)

    val searchState = rememberAutoPlaylistSearchState(songs)
    val downloadUiState = rememberAutoPlaylistDownloadState(songs)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var entranceVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entranceVisible = true
    }

    LaunchedEffect(ytmSync, playlistType) {
        if (ytmSync && playlistType == PlaylistType.LIKE) {
            viewModel.syncLikedSongs()
        }
    }

    if (downloadUiState.showRemoveDownloadDialog) {
        AutoPlaylistRemoveDownloadDialog(
            playlist = playlist,
            songs = songs,
            onDismiss = { downloadUiState.showRemoveDownloadDialog = false },
            context = context,
        )
    }

    val mediaItems =
        remember(searchState.filteredSongs) {
            searchState.filteredSongs.map { it.item.toMediaItem() }
        }

    val onSongClick =
        remember(mediaItems, searchState.filteredSongs, playlist, playerConnection) {
            { songId: String ->
                val index = searchState.filteredSongs.indexOfFirst { it.item.id == songId }
                if (index != -1) {
                    playerConnection.playQueue(
                        ListQueue(
                            title = playlist,
                            items = mediaItems,
                            startIndex = index,
                        ),
                    )
                }
            }
        }

    val isPlaylistActive =
        remember(queueTitle, playlist, mediaMetadata?.id) {
            PlaylistUiHelpers.isPlaylistActive(
                queueTitle = queueTitle,
                playlistTitle = playlist,
                activeMediaId = mediaMetadata?.id,
            )
        }
    val isPlaylistPlaying = isPlaylistActive && isPlaying

    val handlePlayToggle: () -> Unit = {
        if (isPlaylistActive) {
            playerConnection.player.togglePlayPause()
        } else if (songs.isNotEmpty()) {
            playerConnection.playQueue(
                ListQueue(
                    title = playlist,
                    items = songs.map { it.toMediaItem() },
                ),
            )
        }
    }

    val lazyListState = rememberLazyListState()
    val gradientColors = rememberAutoPlaylistGradientColors(songs)
    val surfaceColor = MaterialTheme.colorScheme.surface

    val collageThumbnails =
        remember(songs) {
            PlaylistUiHelpers.selectCollageThumbnails(songs.take(8).map { it.song.thumbnailUrl })
        }
    val ambientCoverUrl = collageThumbnails.firstOrNull()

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

    val headerItems by remember(songs.size, searchState.isSearching) {
        derivedStateOf {
            if (songs.isNotEmpty() && !searchState.isSearching) 2 else if (songs.isNotEmpty()) 1 else 0
        }
    }

    val systemBarsTopPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
    val baseInsets = LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues()
    val listContentPadding =
        PaddingValues(
            top = 0.dp,
            bottom = baseInsets.calculateBottomPadding() + 28.dp,
        )

    val addToQueueLabel = stringResource(R.string.add_to_queue)
    val selectSongsLabel = stringResource(R.string.select_songs)
    val overflowMenuItems =
        remember(songs) {
            if (songs.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    PlaylistOverflowMenuItem(
                        label = addToQueueLabel,
                        iconRes = R.drawable.queue_music,
                        onClick = { playerConnection.addToQueue(songs.map { it.toMediaItem() }) },
                    ),
                    PlaylistOverflowMenuItem(
                        label = selectSongsLabel,
                        iconRes = R.drawable.select_all,
                        onClick = { searchState.selection = true },
                    ),
                )
            }
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(surfaceColor),
    ) {
        PlaylistAmbientBackdrop(
            coverUrl = ambientCoverUrl,
            gradientColors = gradientColors,
            parallaxProvider = { parallaxState },
            disableBlur = disableBlur,
            surfaceColor = surfaceColor,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        LazyColumn(
            state = lazyListState,
            contentPadding = listContentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            if (searchState.isSearching) {
                item(key = "search_spacer") {
                    Spacer(modifier = Modifier.height(systemBarsTopPadding + 126.dp))
                }
            } else {
                item(
                    key = "header",
                    contentType = CONTENT_TYPE_HEADER,
                ) {
                    AutoPlaylistHeader(
                        playlist = playlist,
                        songs = songs,
                        downloadState = downloadUiState.downloadState,
                        globalProgress = (downloadUiState.globalDownloadState as? HeaderDownloadState.Partial)?.progress,
                        onDownloadToggle = {
                            sendAddMissingDownloads(
                                context = context,
                                songs =
                                    songs.map {
                                        HeaderDownloadItem(
                                            id = it.song.id,
                                            title = it.song.title,
                                        )
                                    },
                                downloads = downloadUiState.downloads,
                            )
                        },
                        onRemoveConfirm = {
                            downloadUiState.showRemoveDownloadDialog = true
                        },
                        onProgressNavigate = {
                            navController.navigate("auto_playlist/downloaded?tab=progress")
                        },
                        playerConnection = playerConnection,
                        systemBarsTopPadding = systemBarsTopPadding,
                        likeLength = likeLength,
                        isPlaylistPlaying = isPlaylistPlaying,
                        onPlayClick = handlePlayToggle,
                        entranceVisible = entranceVisible,
                        parallaxProvider = { parallaxState },
                        collageThumbnails = collageThumbnails,
                    )
                }
            }

            if (songs.isEmpty()) {
                autoPlaylistEmptyState()
            } else {
                autoPlaylistRuleCards(
                    sortType = sortType,
                    sortDescending = sortDescending,
                    onSortTypeChange = onSortTypeChange,
                    onSortDescendingChange = onSortDescendingChange,
                )

                autoPlaylistTrackRows(
                    filteredSongs = searchState.filteredSongs,
                    wrappedSongs = searchState.wrappedSongs,
                    mediaMetadata = mediaMetadata,
                    isPlaying = isPlaying,
                    selection = searchState.selection,
                    selectedCount = searchState.selectedCount,
                    onSelectionChange = { searchState.selection = it },
                    playerConnection = playerConnection,
                    navController = navController,
                    menuState = menuState,
                    haptics = haptics,
                    downloads = downloadUiState.downloads,
                    onSongClick = onSongClick,
                    onToggleLike = { song ->
                        val updated = song.song.localToggleLike(LikeSource.YTM)
                        database.query { update(updated) }
                        playerConnection.service.syncUtils.likeSong(updated, LikeSource.YTM)
                    },
                    onPlayNext = { song ->
                        playerConnection.playNext(song.toMediaItem())
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.playing_next_song, song.song.title),
                            )
                        }
                    },
                    entranceVisible = entranceVisible,
                )
            }
        }

        playlistScrollbar(
            scrollState = lazyListState,
            headerItems = headerItems,
        )

        Column(modifier = Modifier.align(Alignment.TopCenter)) {
            PlaylistFloatingTopBar(
                title = playlist,
                scrimAlpha = if (searchState.isSearching) 1f else parallaxState.topBarScrimAlpha,
                showCollapsedTitle = !searchState.isSearching && parallaxState.topBarScrimAlpha > 0.35f,
                isPlaying = isPlaylistPlaying,
                isSearching = searchState.isSearching,
                selection = searchState.selection,
                selectedCountLabel =
                    pluralStringResource(
                        R.plurals.n_song,
                        searchState.selectedCount,
                        searchState.selectedCount,
                    ),
                isAllSelected =
                    searchState.wrappedSongs.isNotEmpty() &&
                        searchState.selectedCount == searchState.wrappedSongs.size,
                onBackClick = {
                    when {
                        searchState.isSearching -> searchState.closeSearch(focusManager)
                        searchState.selection -> searchState.clearSelection()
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
                        searchState.closeSearch(focusManager)
                    } else {
                        searchState.openSearch()
                    }
                },
                onQuickPlayClick = handlePlayToggle,
                onToggleSelectAll = searchState::toggleSelectAll,
                onSelectionMenuClick = {
                    menuState.show {
                        SelectionSongMenu(
                            songSelection =
                                searchState.wrappedSongs
                                    .filter { it.isSelected }
                                    .map { it.item },
                            onDismiss = menuState::dismiss,
                            clearAction = searchState::clearSelection,
                        )
                    }
                },
                overflowMenuItems = overflowMenuItems,
                accentTint = gradientColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
                showQuickPlay = songs.isNotEmpty(),
            )

            PlaylistInlineSearchBar(
                visible = searchState.isSearching,
                query = searchState.query,
                onQueryChange = { searchState.query = it },
                focusRequester = searchState.focusRequester,
                onClear = { searchState.query = TextFieldValue() },
                modifier = Modifier.background(surfaceColor.copy(alpha = 0.94f)),
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime))
                    .align(Alignment.BottomCenter),
        )
    }
}
