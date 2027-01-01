/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalDownloadUtil
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.LikeSource
import moe.rukamori.archivetune.constants.MyTopFilter
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.DefaultDialog
import moe.rukamori.archivetune.ui.component.DraggableScrollbar
import moe.rukamori.archivetune.ui.component.EmptyPlaceholder
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.menu.SelectionSongMenu
import moe.rukamori.archivetune.ui.menu.SongMenu
import moe.rukamori.archivetune.ui.theme.PlayerColorExtractor
import moe.rukamori.archivetune.ui.utils.HeaderDownloadItem
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState
import moe.rukamori.archivetune.ui.utils.ItemWrapper
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.ui.utils.headerDownloadState
import moe.rukamori.archivetune.ui.utils.sendAddMissingDownloads
import moe.rukamori.archivetune.ui.utils.sendRemoveDownloads
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.TopPlaylistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: TopPlaylistViewModel = hiltViewModel(),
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
    val maxSize = viewModel.top

    val songs by viewModel.topSongs.collectAsState(null)
    val mutableSongs = remember { mutableStateListOf<Song>() }

    val likeLength = remember(songs) { songs?.fastSumBy { it.song.duration } ?: 0 }

    val wrappedSongs =
        remember(songs) {
            songs?.map { item -> ItemWrapper(item) }?.toMutableStateList() ?: mutableStateListOf()
        }

    var isSearching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(TextFieldValue()) }
    val focusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var entranceVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entranceVisible = true
    }

    LaunchedEffect(isSearching) {
        if (isSearching) {
            focusRequester.requestFocus()
        }
    }

    var selection by remember { mutableStateOf(false) }
    val (disableBlur) = rememberPreference(DisableBlurKey, false)

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    } else if (selection) {
        BackHandler {
            selection = false
        }
    }

    val sortType by viewModel.topPeriod.collectAsState()
    val name = stringResource(R.string.my_top) + " $maxSize"

    val downloadUtil = LocalDownloadUtil.current
    var downloads by remember { mutableStateOf<Map<String, Download>>(emptyMap()) }
    var downloadState by remember { mutableStateOf<HeaderDownloadState>(HeaderDownloadState.None) }

    LaunchedEffect(songs) {
        mutableSongs.apply {
            clear()
            songs?.let { addAll(it) }
        }
        val songIds = songs?.map { it.song.id }.orEmpty()
        if (songIds.isEmpty()) {
            downloads = emptyMap()
            downloadState = HeaderDownloadState.None
            return@LaunchedEffect
        }
        downloadUtil.downloads.collect { currentDownloads ->
            downloads = currentDownloads
            downloadState = headerDownloadState(songIds, currentDownloads)
        }
    }

    var showRemoveDownloadDialog by remember { mutableStateOf(false) }

    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.remove_download_playlist_confirm, name),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = { showRemoveDownloadDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showRemoveDownloadDialog = false
                        sendRemoveDownloads(
                            context = context,
                            songIds = songs.orEmpty().map { it.song.id },
                        )
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    val filteredSongs =
        remember(wrappedSongs, query) {
            if (query.text.isEmpty()) {
                wrappedSongs
            } else {
                wrappedSongs.filter { wrapper ->
                    val song = wrapper.item
                    song.song.title.contains(query.text, true) ||
                        song.artists.any { it.name.contains(query.text, true) }
                }
            }
        }

    val lazyListState = rememberLazyListState()
    var gradientColors by remember { mutableStateOf<List<Color>>(emptyList()) }
    val fallbackColor = MaterialTheme.colorScheme.surface.toArgb()
    val surfaceColor = MaterialTheme.colorScheme.surface

    val collageThumbnails =
        remember(songs) {
            PlaylistUiHelpers.selectCollageThumbnails(songs.orEmpty().take(8).map { it.song.thumbnailUrl })
        }
    val ambientCoverUrl = collageThumbnails.firstOrNull()

    LaunchedEffect(ambientCoverUrl) {
        if (ambientCoverUrl != null) {
            val request =
                ImageRequest
                    .Builder(context)
                    .data(ambientCoverUrl)
                    .size(PlayerColorExtractor.Config.IMAGE_SIZE, PlayerColorExtractor.Config.IMAGE_SIZE)
                    .allowHardware(false)
                    .build()

            val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
            val bitmap = result?.image?.toBitmap()
            if (bitmap != null) {
                val palette =
                    withContext(Dispatchers.Default) {
                        Palette
                            .from(bitmap)
                            .maximumColorCount(PlayerColorExtractor.Config.MAX_COLOR_COUNT)
                            .resizeBitmapArea(PlayerColorExtractor.Config.BITMAP_AREA)
                            .generate()
                    }
                gradientColors =
                    PlayerColorExtractor.extractGradientColors(
                        palette = palette,
                        fallbackColor = fallbackColor,
                    )
            }
        } else {
            gradientColors = emptyList()
        }
    }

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

    val isPlaylistActive =
        remember(queueTitle, name, mediaMetadata?.id) {
            PlaylistUiHelpers.isPlaylistActive(
                queueTitle = queueTitle,
                playlistTitle = name,
                activeMediaId = mediaMetadata?.id,
            )
        }
    val isPlaylistPlaying = isPlaylistActive && isPlaying

    val handlePlayToggle: () -> Unit = {
        val currentSongs = songs
        if (isPlaylistActive) {
            playerConnection.player.togglePlayPause()
        } else if (!currentSongs.isNullOrEmpty()) {
            playerConnection.playQueue(
                ListQueue(
                    title = name,
                    items = currentSongs.map { it.toMediaItem() },
                ),
            )
        }
    }

    val headerItems by remember(songs, isSearching) {
        derivedStateOf {
            val currentSongs = songs
            if (!currentSongs.isNullOrEmpty() && !isSearching) 2 else if (!currentSongs.isNullOrEmpty()) 1 else 0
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
            val current = songs.orEmpty()
            if (current.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    PlaylistOverflowMenuItem(
                        label = addToQueueLabel,
                        iconRes = R.drawable.queue_music,
                        onClick = { playerConnection.addToQueue(current.map { it.toMediaItem() }) },
                    ),
                    PlaylistOverflowMenuItem(
                        label = selectSongsLabel,
                        iconRes = R.drawable.select_all,
                        onClick = { selection = true },
                    ),
                )
            }
        }

    val selectedCount = wrappedSongs.count { it.isSelected }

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
            val currentSongs = songs
            if (currentSongs != null) {
                if (currentSongs.isEmpty()) {
                    item(key = "empty_spacer") {
                        Spacer(modifier = Modifier.height(systemBarsTopPadding + 76.dp))
                    }
                    item {
                        EmptyPlaceholder(
                            icon = R.drawable.music_note,
                            text = stringResource(R.string.playlist_is_empty),
                        )
                    }
                } else {
                    if (isSearching) {
                        item(key = "search_spacer") {
                            Spacer(modifier = Modifier.height(systemBarsTopPadding + 126.dp))
                        }
                    } else {
                        item(key = "header") {
                            val trackCountLabel = pluralStringResource(R.plurals.n_song, currentSongs.size, currentSongs.size)
                            val metadataText = PlaylistUiHelpers.formatPlaylistMetadata(trackCountLabel, likeLength)

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = systemBarsTopPadding + 70.dp),
                            ) {
                                PlaylistArtworkCollageCard(
                                    thumbnails = collageThumbnails,
                                    parallaxProvider = { parallaxState },
                                    shadowTint = gradientColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 0),
                                )

                                Spacer(modifier = Modifier.height(20.dp))

                                PlaylistHeroMetadata(
                                    title = name,
                                    metadataText = metadataText,
                                    modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 1),
                                )

                                Spacer(modifier = Modifier.height(20.dp))

                                PlaylistHeroActionRow(
                                    isPlaylistPlaying = isPlaylistPlaying,
                                    downloadState = downloadState,
                                    onPlayClick = handlePlayToggle,
                                    onShuffleClick = {
                                        playerConnection.playQueue(
                                            ListQueue(
                                                title = name,
                                                items = currentSongs.shuffled().map { it.toMediaItem() },
                                            ),
                                        )
                                    },
                                    onDownloadClick = {
                                        when (downloadState) {
                                            HeaderDownloadState.Completed -> showRemoveDownloadDialog = true
                                            else -> {
                                                sendAddMissingDownloads(
                                                    context = context,
                                                    songs =
                                                        currentSongs.map {
                                                            HeaderDownloadItem(
                                                                id = it.song.id,
                                                                title = it.song.title,
                                                            )
                                                        },
                                                    downloads = downloads,
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 2),
                                )

                                Spacer(modifier = Modifier.height(14.dp))
                            }
                        }
                    }

                    item(key = "sortHeader") {
                        PlaylistUtilityStrip(
                            sortType = sortType,
                            sortOptions = MyTopFilter.entries,
                            sortTypeLabel = { type ->
                                when (type) {
                                    MyTopFilter.ALL_TIME -> R.string.all_time
                                    MyTopFilter.DAY -> R.string.past_24_hours
                                    MyTopFilter.WEEK -> R.string.past_week
                                    MyTopFilter.MONTH -> R.string.past_month
                                    MyTopFilter.YEAR -> R.string.past_year
                                }
                            },
                            onSortTypeChange = { viewModel.topPeriod.value = it },
                        )
                    }

                    itemsIndexed(
                        items = filteredSongs,
                        key = { index, song -> "${song.item.id}_$index" },
                    ) { index, songWrapper ->
                        val songItem = songWrapper.item
                        SwipeToPlayNextContainer(
                            enabled = !selection,
                            onPlayNext = {
                                playerConnection.playNext(songItem.toMediaItem())
                                coroutineScope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.playing_next_song, songItem.song.title),
                                    )
                                }
                            },
                            modifier =
                                Modifier
                                    .animateItem()
                                    .let { base ->
                                        if (index < 8) {
                                            base.playlistStaggeredEntrance(visible = entranceVisible, index = index + 3)
                                        } else {
                                            base
                                        }
                                    },
                        ) {
                            PlaylistSongRow(
                                title = songItem.song.title,
                                artist = songItem.artists.joinToString { it.name },
                                thumbnailUrl = songItem.song.thumbnailUrl,
                                durationSeconds = songItem.song.duration,
                                indexNumber = index + 1,
                                isActive = songItem.song.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                isSelected = songWrapper.isSelected && selection,
                                isLiked = songItem.song.liked,
                                isExplicit = songItem.song.explicit,
                                isDownloaded = downloads[songItem.song.id]?.state == Download.STATE_COMPLETED,
                                onClick = {
                                    if (!selection) {
                                        if (songItem.song.id == mediaMetadata?.id) {
                                            playerConnection.player.togglePlayPause()
                                        } else {
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = name,
                                                    items = currentSongs.map { it.toMediaItem() },
                                                    startIndex = currentSongs.indexOfFirst { it.id == songItem.id }.coerceAtLeast(0),
                                                ),
                                            )
                                        }
                                    } else {
                                        songWrapper.isSelected = !songWrapper.isSelected
                                    }
                                },
                                onLongClick = {
                                    haptics.longPress()
                                    if (!selection) {
                                        selection = true
                                        wrappedSongs.forEach { it.isSelected = false }
                                        songWrapper.isSelected = true
                                    } else {
                                        songWrapper.isSelected = !songWrapper.isSelected
                                    }
                                },
                                onToggleLike = {
                                    val updated = songItem.song.localToggleLike(LikeSource.YTM)
                                    database.query { update(updated) }
                                    playerConnection.service.syncUtils.likeSong(updated, LikeSource.YTM)
                                },
                                onMenuClick = {
                                    menuState.show {
                                        SongMenu(
                                            originalSong = songItem,
                                            navController = navController,
                                            onDismiss = menuState::dismiss,
                                        )
                                    }
                                },
                            )
                        }
                    }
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

        Column(modifier = Modifier.align(Alignment.TopCenter)) {
            PlaylistFloatingTopBar(
                title = name,
                scrimAlpha = if (isSearching) 1f else parallaxState.topBarScrimAlpha,
                showCollapsedTitle = !isSearching && parallaxState.topBarScrimAlpha > 0.35f,
                isPlaying = isPlaylistPlaying,
                isSearching = isSearching,
                selection = selection,
                selectedCountLabel = pluralStringResource(R.plurals.n_song, selectedCount, selectedCount),
                isAllSelected = wrappedSongs.isNotEmpty() && selectedCount == wrappedSongs.size,
                onBackClick = {
                    when {
                        isSearching -> {
                            isSearching = false
                            query = TextFieldValue()
                            focusManager.clearFocus()
                        }

                        selection -> selection = false
                        else -> navController.navigateUp()
                    }
                },
                onBackLongClick = {
                    if (!isSearching && !selection) {
                        navController.backToMain()
                    }
                },
                onSearchToggle = {
                    if (isSearching) {
                        isSearching = false
                        query = TextFieldValue()
                        focusManager.clearFocus()
                    } else {
                        isSearching = true
                    }
                },
                onQuickPlayClick = handlePlayToggle,
                onToggleSelectAll = {
                    val selectAll = selectedCount != wrappedSongs.size
                    wrappedSongs.forEach { it.isSelected = selectAll }
                },
                onSelectionMenuClick = {
                    menuState.show {
                        SelectionSongMenu(
                            songSelection = wrappedSongs.filter { it.isSelected }.map { it.item },
                            onDismiss = menuState::dismiss,
                            clearAction = { selection = false },
                        )
                    }
                },
                overflowMenuItems = overflowMenuItems,
                accentTint = gradientColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
                showQuickPlay = !songs.isNullOrEmpty(),
            )

            PlaylistInlineSearchBar(
                visible = isSearching,
                query = query,
                onQueryChange = { query = it },
                focusRequester = focusRequester,
                onClear = { query = TextFieldValue() },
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
