/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastSumBy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalDownloadUtil
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.PlaylistEditLockKey
import moe.rukamori.archivetune.constants.SwipeToSongKey
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.ui.component.DraggableScrollbar
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.utils.HeaderDownloadItem
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.ui.utils.sendAddMissingDownloads
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LocalPlaylistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: LocalPlaylistViewModel = hiltViewModel(),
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
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val sortType by viewModel.sortType.collectAsStateWithLifecycle()
    val sortDescending by viewModel.sortDescending.collectAsStateWithLifecycle()

    val uiState = rememberLocalPlaylistUiState(playlist, songs, sortType, sortDescending, viewCounts, isRefreshing)
    var locked by rememberPreference(PlaylistEditLockKey, defaultValue = true)
    val swipeToSongEnabled by rememberPreference(SwipeToSongKey, defaultValue = false)
    val (disableBlur) = rememberPreference(DisableBlurKey, false)

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val downloadUtil = LocalDownloadUtil.current
    val dialogState = rememberLocalPlaylistDialogState()
    val searchState = rememberLocalPlaylistSearchState(songs)
    val downloadUiState = rememberLocalPlaylistDownloadUiState()
    var showDownloadSheet by rememberSaveable { mutableStateOf(false) }

    var entranceVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entranceVisible = true
    }

    val editable: Boolean = playlist?.playlist?.isEditable == true
    val playlistName = playlist?.playlist?.name.orEmpty()
    val playlistLength = remember(songs) { songs.fastSumBy { it.song.song.duration } }
    val isPlaylistActive =
        remember(queueTitle, playlistName, mediaMetadata?.id) {
            PlaylistUiHelpers.isPlaylistActive(
                queueTitle = queueTitle,
                playlistTitle = playlistName,
                activeMediaId = mediaMetadata?.id,
            )
        }
    val isPlaylistPlaying = isPlaylistActive && isPlaying

    val pickCoverLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            updateLocalPlaylistCover(context, database, playlist, uri)
        }

    val hasContent = uiState.playlist?.let { it.songCount > 0 || it.playlist.remoteSongCount != 0 } == true
    val headerItems by remember(hasContent, searchState.isSearching) {
        derivedStateOf {
            if (hasContent && !searchState.isSearching) 2 else if (hasContent) 1 else 0
        }
    }
    val lazyListState = rememberLazyListState()
    var dragInfo by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val reorderableState =
        rememberLocalPlaylistReorderableState(
            lazyListState = lazyListState,
            headerItems = headerItems,
            mutableSongs = downloadUiState.mutableSongs,
            dragInfo = dragInfo,
            onDragInfoChange = { dragInfo = it },
        )

    val actions =
        rememberLocalPlaylistActions(
            playlist = playlist,
            songs = songs,
            playlistId = viewModel.playlistId,
            playerConnection = playerConnection,
            mediaMetadataId = mediaMetadata?.id,
            database = database,
            downloadState = downloadUiState.downloadState,
            downloads = downloadUiState.downloads,
            editable = editable,
            context = context,
            coroutineScope = coroutineScope,
            snackbarHostState = snackbarHostState,
            dialogState = dialogState,
            onPickCover = { pickCoverLauncher.launch(arrayOf("image/*")) },
            onStartDownload = {
                downloadUiState.dismissed = false
                startLocalPlaylistDownloads(context, songs, downloadUiState.downloads)
            },
            onSortTypeChange = { viewModel.updateSortPreference(it, sortDescending) },
            onSortDescendingChange = { viewModel.updateSortPreference(sortType, it) },
            onRefresh = viewModel::refresh,
            onLockToggle = { locked = !locked },
            onDownloadLongClick = { showDownloadSheet = true },
        )

    LocalPlaylistEffects(
        searchState = searchState,
        downloadState = downloadUiState,
        songs = songs,
        downloadUtil = downloadUtil,
        isDragging = reorderableState.isAnyItemDragging,
        dragInfo = dragInfo,
        onReorderCommit = actions.onReorderCommit,
        onResetDragInfo = { dragInfo = null },
    )

    val (gradientColors, _) =
        rememberLocalPlaylistGradientState(
            thumbnails = playlist?.thumbnails,
            context = context,
            fallbackColor = MaterialTheme.colorScheme.surface.toArgb(),
            lazyListState = lazyListState,
        )

    val systemBarsTopPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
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

    val collageThumbnails =
        remember(playlist?.thumbnails, playlist?.playlist?.thumbnailUrl, songs) {
            val candidates =
                buildList {
                    playlist?.thumbnails?.let { addAll(it) }
                    songs.take(8).forEach { add(it.song.song.thumbnailUrl) }
                }
            PlaylistUiHelpers.selectCollageThumbnails(
                thumbnails = candidates,
                fallbackThumbnail = playlist?.playlist?.thumbnailUrl,
            )
        }
    val ambientCoverUrl = collageThumbnails.firstOrNull() ?: playlist?.playlist?.thumbnailUrl

    val handlePlayToggle: () -> Unit = {
        if (isPlaylistActive) {
            playerConnection.player.togglePlayPause()
        } else {
            actions.onPlay()
        }
    }

    val editPlaylistLabel = stringResource(R.string.edit_playlist)
    val changeCoverLabel = stringResource(R.string.change_playlist_cover)
    val syncPlaylistLabel = stringResource(R.string.sync_playlist)
    val addToQueueLabel = stringResource(R.string.add_to_queue)
    val selectSongsLabel = stringResource(R.string.select_songs)
    val deletePlaylistLabel = stringResource(R.string.delete_playlist)
    val likedLabel = stringResource(R.string.liked)

    val overflowMenuItems =
        remember(
            editable,
            playlist?.playlist?.browseId,
            playlist?.playlist?.bookmarkedAt,
            songs,
        ) {
            buildList {
                if (editable) {
                    add(
                        PlaylistOverflowMenuItem(
                            label = editPlaylistLabel,
                            iconRes = R.drawable.edit,
                            onClick = actions.onEdit,
                        ),
                    )
                    add(
                        PlaylistOverflowMenuItem(
                            label = changeCoverLabel,
                            iconRes = R.drawable.image,
                            onClick = actions.onPickCover,
                        ),
                    )
                } else {
                    val isBookmarked = playlist?.playlist?.bookmarkedAt != null
                    add(
                        PlaylistOverflowMenuItem(
                            label = likedLabel,
                            iconRes = if (isBookmarked) R.drawable.favorite else R.drawable.favorite_border,
                            onClick = actions.onToggleLike,
                        ),
                    )
                }
                if (playlist?.playlist?.browseId != null) {
                    add(
                        PlaylistOverflowMenuItem(
                            label = syncPlaylistLabel,
                            iconRes = R.drawable.sync,
                            onClick = actions.onSync,
                        ),
                    )
                }
                if (songs.isNotEmpty()) {
                    add(
                        PlaylistOverflowMenuItem(
                            label = addToQueueLabel,
                            iconRes = R.drawable.queue_music,
                            onClick = {
                                playerConnection.addToQueue(songs.map { it.song.toMediaItem() })
                            },
                        ),
                    )
                    add(
                        PlaylistOverflowMenuItem(
                            label = selectSongsLabel,
                            iconRes = R.drawable.select_all,
                            onClick = { searchState.selection = true },
                        ),
                    )
                }
                if (editable) {
                    add(
                        PlaylistOverflowMenuItem(
                            label = deletePlaylistLabel,
                            iconRes = R.drawable.delete,
                            isDestructive = true,
                            onClick = actions.onDelete,
                        ),
                    )
                }
            }
        }

    val baseInsets = LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues()
    val listContentPadding =
        PaddingValues(
            top = 0.dp,
            bottom = baseInsets.calculateBottomPadding() + 28.dp,
        )

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = actions.onRefresh,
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
            uiState.playlist?.let { currentPlaylist ->
                if (currentPlaylist.songCount == 0 && currentPlaylist.playlist.remoteSongCount == 0) {
                    item(key = "empty_spacer") {
                        Spacer(modifier = Modifier.height(systemBarsTopPadding + 76.dp))
                    }
                    localPlaylistEmptyItem()
                } else if (searchState.isSearching) {
                    item(key = "search_spacer") {
                        Spacer(modifier = Modifier.height(systemBarsTopPadding + 126.dp))
                    }
                } else {
                    localPlaylistHeroItem(
                        playlist = currentPlaylist,
                        playlistLength = playlistLength,
                        gradientColors = gradientColors,
                        systemBarsTopPadding = systemBarsTopPadding,
                        downloadState = downloadUiState.downloadState,
                        actions = actions.copy(onPlay = handlePlayToggle),
                        heroSpacerHeight = 0.dp,
                        collapseFractionProvider = { parallaxState.collapseFraction },
                        isPlaylistPlaying = isPlaylistPlaying,
                        entranceVisible = entranceVisible,
                        parallaxProvider = { parallaxState },
                        collageThumbnails = collageThumbnails,
                    )

                    localPlaylistSortHeaderItem(
                        sortType = uiState.sortType,
                        sortDescending = uiState.sortDescending,
                        onSortTypeChange = actions.onSortTypeChange,
                        onSortDescendingChange = actions.onSortDescendingChange,
                        editable = editable,
                        locked = locked,
                        onToggleLock = actions.onLockToggle,
                    )
                }
            }

            localPlaylistSongs(
                searchState = searchState,
                downloadUiState = downloadUiState,
                reorderableState = reorderableState,
                lazyListState = lazyListState,
                mediaMetadataId = mediaMetadata?.id,
                isPlaying = isPlaying,
                uiState = uiState,
                locked = locked,
                editable = editable,
                swipeToSongEnabled = swipeToSongEnabled,
                navController = navController,
                menuState = menuState,
                coroutineScope = coroutineScope,
                database = database,
                snackbarHostState = snackbarHostState,
                context = context,
                playerConnection = playerConnection,
                haptics = haptics,
                onPlayNext = { song ->
                    playerConnection.playNext(song.song.toMediaItem())
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.playing_next_song, song.song.song.title),
                        )
                    }
                },
                entranceVisible = entranceVisible,
            )

            if (!searchState.selection && !searchState.isSearching) {
                item(key = LOCAL_PLAYLIST_KEY_SUGGESTIONS, contentType = CONTENT_TYPE_LOCAL_PLAYLIST_SUGGESTIONS) {
                    PlaylistSuggestionsSection(
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
        }

        DraggableScrollbar(
            modifier =
                Modifier
                    .padding(baseInsets)
                    .align(Alignment.CenterEnd),
            scrollState = lazyListState,
            headerItems = headerItems,
        )

        androidx.compose.foundation.layout.Column(
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            PlaylistFloatingTopBar(
                title = playlistName,
                scrimAlpha = if (searchState.isSearching) 1f else parallaxState.topBarScrimAlpha,
                showCollapsedTitle = !searchState.isSearching && parallaxState.topBarScrimAlpha > 0.35f,
                isPlaying = isPlaylistPlaying,
                isSearching = searchState.isSearching,
                selection = searchState.selection,
                selectedCountLabel =
                    pluralStringResource(
                        R.plurals.n_song,
                        searchState.selectedSongMapIds.size,
                        searchState.selectedSongMapIds.size,
                    ),
                isAllSelected =
                    searchState.filteredSongs.isNotEmpty() &&
                        searchState.selectedSongMapIds.size == searchState.filteredSongs.size,
                onBackClick = {
                    when {
                        searchState.isSearching -> {
                            searchState.isSearching = false
                            searchState.query = TextFieldValue()
                        }

                        searchState.selection -> {
                            searchState.selection = false
                        }

                        else -> {
                            navController.navigateUp()
                        }
                    }
                },
                onBackLongClick = {
                    if (!searchState.isSearching && !searchState.selection) {
                        navController.backToMain()
                    }
                },
                onSearchToggle = {
                    if (searchState.isSearching) {
                        searchState.isSearching = false
                        searchState.query = TextFieldValue()
                    } else {
                        searchState.isSearching = true
                    }
                },
                onQuickPlayClick = handlePlayToggle,
                onToggleSelectAll = {
                    searchState.selectedSongMapIds =
                        if (searchState.selectedSongMapIds.size == searchState.filteredSongs.size) {
                            emptySet()
                        } else {
                            searchState.visibleSongMapIds
                        }
                },
                onSelectionMenuClick = {
                    showLocalPlaylistSelectionMenu(
                        menuState = menuState,
                        selectedPlaylistSongs = searchState.selectedPlaylistSongs,
                        browseId = playlist?.playlist?.browseId,
                        onClearSelection = {
                            searchState.selection = false
                            searchState.selectedSongMapIds = emptySet()
                        },
                    )
                },
                overflowMenuItems = overflowMenuItems,
                accentTint = gradientColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
                showQuickPlay = hasContent,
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

        LocalPlaylistDownloadProgressToolbar(
            downloadUiState = downloadUiState,
            songs = songs,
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
                title = playlist?.playlist?.name.orEmpty(),
                thumbnailUrl = playlist?.thumbnails?.firstOrNull() ?: playlist?.playlist?.thumbnailUrl,
                songs = songs.map { it.toDownloadableSong() }.distinctBy { it.id },
                downloads = downloadUiState.downloads,
                hasMoreSongs = false,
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

    LocalPlaylistDialogsHost(
        dialogState = dialogState,
        playlist = playlist,
        songs = songs,
        editable = editable,
        database = database,
        coroutineScope = viewModel.viewModelScope,
        context = context,
        onDeleteSuccess = { navController.popBackStack() },
    )
}
