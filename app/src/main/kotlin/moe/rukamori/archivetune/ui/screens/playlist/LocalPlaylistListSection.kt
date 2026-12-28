/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.PlaylistSongSortType
import moe.rukamori.archivetune.db.entities.PlaylistSong
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.ui.component.EmptyPlaceholder
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.menu.SongMenu
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState

@Composable
fun LocalPlaylistSortHeader(
    sortType: PlaylistSongSortType,
    sortDescending: Boolean,
    onSortTypeChange: (PlaylistSongSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    editable: Boolean,
    locked: Boolean,
    onToggleLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlaylistUtilityStrip(
        sortType = sortType,
        sortOptions = PlaylistSongSortType.entries,
        sortTypeLabel = { type ->
            when (type) {
                PlaylistSongSortType.CUSTOM -> R.string.sort_by_custom
                PlaylistSongSortType.CREATE_DATE -> R.string.sort_by_create_date
                PlaylistSongSortType.NAME -> R.string.sort_by_name
                PlaylistSongSortType.ARTIST -> R.string.sort_by_artist
                PlaylistSongSortType.PLAY_TIME -> R.string.sort_by_play_time
            }
        },
        onSortTypeChange = onSortTypeChange,
        showDescendingToggle = sortType != PlaylistSongSortType.CUSTOM,
        sortDescending = sortDescending,
        onSortDescendingChange = onSortDescendingChange,
        showEditOrderToggle = editable && sortType == PlaylistSongSortType.CUSTOM,
        isEditOrderActive = !locked,
        onToggleEditOrder = onToggleLock,
        modifier = modifier,
    )
}

fun LazyListScope.localPlaylistSortHeaderItem(
    sortType: PlaylistSongSortType,
    sortDescending: Boolean,
    onSortTypeChange: (PlaylistSongSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    editable: Boolean,
    locked: Boolean,
    onToggleLock: () -> Unit,
) {
    item(key = LOCAL_PLAYLIST_KEY_SORT_HEADER, contentType = CONTENT_TYPE_LOCAL_PLAYLIST_SORT_HEADER) {
        LocalPlaylistSortHeader(
            sortType = sortType,
            sortDescending = sortDescending,
            onSortTypeChange = onSortTypeChange,
            onSortDescendingChange = onSortDescendingChange,
            editable = editable,
            locked = locked,
            onToggleLock = onToggleLock,
        )
    }
}

fun LazyListScope.localPlaylistEmptyItem() {
    item(key = LOCAL_PLAYLIST_KEY_EMPTY, contentType = CONTENT_TYPE_LOCAL_PLAYLIST_EMPTY) {
        EmptyPlaceholder(
            icon = R.drawable.music_note,
            text = stringResource(R.string.playlist_is_empty),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LazyItemScope.LocalPlaylistSongItem(
    song: PlaylistSong,
    index: Int,
    reorderableState: ReorderableLazyListState,
    isScrollInProgress: Boolean,
    isActive: Boolean,
    isPlaying: Boolean,
    viewCountText: String?,
    isSelected: Boolean,
    selection: Boolean,
    showDragHandle: Boolean,
    canSwipeDismiss: Boolean,
    navController: NavController,
    menuState: MenuState,
    playlistBrowseId: String?,
    onDelete: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleLike: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    isDownloaded: Boolean = false,
    entranceVisible: Boolean = true,
) {
    ReorderableItem(
        state = reorderableState,
        key = "${song.map.id}_$index",
        modifier =
            modifier.graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            },
    ) {
        val swipeEnabled = onPlayNext != null && !showDragHandle && !selection
        val artistLine =
            song.song.artists.joinToString { it.name }.let { artists ->
                if (!viewCountText.isNullOrBlank()) "$artists · $viewCountText" else artists
            }

        SwipeToPlayNextContainer(
            enabled = swipeEnabled,
            onPlayNext = { onPlayNext?.invoke() },
            modifier =
                if (index < 8) {
                    Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = index + 3)
                } else {
                    Modifier
                },
        ) {
            PlaylistSongRow(
                title = song.song.song.title,
                artist = artistLine,
                thumbnailUrl = song.song.song.thumbnailUrl,
                durationSeconds = song.song.song.duration,
                isActive = isActive,
                isPlaying = isPlaying,
                isSelected = isSelected,
                isLiked = song.song.song.liked,
                isExplicit = song.song.song.explicit,
                isDownloaded = isDownloaded,
                onClick = onClick,
                onLongClick = onLongClick,
                onToggleLike = onToggleLike,
                onMenuClick = {
                    menuState.show {
                        SongMenu(
                            originalSong = song.song,
                            playlistSong = if (!selection) song else null,
                            playlistBrowseId = playlistBrowseId,
                            navController = navController,
                            onDismiss = menuState::dismiss,
                        )
                    }
                },
                showDragHandle = showDragHandle,
                dragHandleContent = {
                    IconButton(
                        onClick = {},
                        onLongClick = {},
                        modifier =
                            Modifier
                                .size(36.dp)
                                .draggableHandle()
                                .graphicsLayer { alpha = 0.99f },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.drag_handle),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
        }
    }
}

fun LazyListScope.localPlaylistSongs(
    songs: List<PlaylistSong>,
    reorderableState: ReorderableLazyListState,
    lazyListState: LazyListState,
    selection: Boolean,
    selectedSongMapIds: Set<Int>,
    mediaMetadataId: String?,
    isPlaying: Boolean,
    viewCounts: Map<String, Int>,
    sortType: PlaylistSongSortType,
    locked: Boolean,
    isSearching: Boolean,
    editable: Boolean,
    swipeToSongEnabled: Boolean,
    navController: NavController,
    menuState: MenuState,
    playlistBrowseId: String?,
    onDeleteSong: (PlaylistSong) -> Unit,
    onSongClick: (index: Int, song: PlaylistSong) -> Unit,
    onSongLongClick: (PlaylistSong) -> Unit,
    onToggleLike: ((Song) -> Unit)? = null,
    onPlayNext: ((PlaylistSong) -> Unit)? = null,
    downloads: Map<String, Download> = emptyMap(),
    entranceVisible: Boolean = true,
) {
    itemsIndexed(
        items = songs,
        key = { index, song -> "${song.map.id}_$index" },
        contentType = { _, _ -> CONTENT_TYPE_LOCAL_PLAYLIST_SONG },
    ) { index, song ->
        LocalPlaylistSongItem(
            song = song,
            index = index,
            reorderableState = reorderableState,
            isScrollInProgress = lazyListState.isScrollInProgress,
            isActive = song.song.id == mediaMetadataId,
            isPlaying = isPlaying,
            viewCountText = viewCounts[song.song.id]?.let { count -> moe.rukamori.archivetune.ui.utils.formatCompactCount(count.toLong()) },
            isSelected = if (selection) song.map.id in selectedSongMapIds else false,
            selection = selection,
            showDragHandle = sortType == PlaylistSongSortType.CUSTOM && !locked && !selection && !isSearching && editable,
            canSwipeDismiss = false,
            navController = navController,
            menuState = menuState,
            playlistBrowseId = playlistBrowseId,
            onDelete = { onDeleteSong(song) },
            onClick = { onSongClick(index, song) },
            onLongClick = { onSongLongClick(song) },
            onToggleLike = onToggleLike?.let { toggle -> { toggle(song.song) } },
            onPlayNext = onPlayNext?.let { action -> { action(song) } },
            isDownloaded = downloads[song.song.id]?.state == Download.STATE_COMPLETED,
            entranceVisible = entranceVisible,
        )
    }
}
