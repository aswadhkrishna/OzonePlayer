/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import com.valentinilk.shimmer.shimmer
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.ui.component.DraggableScrollbar
import moe.rukamori.archivetune.ui.component.shimmer.ButtonPlaceholder
import moe.rukamori.archivetune.ui.component.shimmer.ListItemPlaceHolder
import moe.rukamori.archivetune.ui.component.shimmer.ShimmerHost
import moe.rukamori.archivetune.ui.component.shimmer.TextPlaceholder
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState
import moe.rukamori.archivetune.ui.utils.formatCompactCount

fun filterPlaylistSongs(
    songs: List<SongItem>,
    query: String,
): List<Pair<Int, SongItem>> {
    if (query.isEmpty()) {
        return songs.mapIndexed { index, song -> index to song }
    }
    return songs
        .mapIndexed { index, song -> index to song }
        .filter { (_, song) ->
            song.title.contains(query, ignoreCase = true) ||
                song.artists.fastAny { it.name.contains(query, ignoreCase = true) }
        }
}

fun LazyListScope.onlinePlaylistShimmerItem(systemBarsTopPadding: Dp) {
    item(key = ONLINE_PLAYLIST_KEY_SHIMMER, contentType = CONTENT_TYPE_ONLINE_PLAYLIST_SHIMMER) {
        ShimmerHost {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = systemBarsTopPadding + 70.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(210.dp)
                            .shimmer()
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )

                Spacer(modifier = Modifier.height(20.dp))

                TextPlaceholder(
                    height = 28.dp,
                    modifier = Modifier.fillMaxWidth(0.58f).padding(horizontal = 32.dp),
                )

                Spacer(modifier = Modifier.height(8.dp))

                TextPlaceholder(
                    height = 18.dp,
                    modifier = Modifier.fillMaxWidth(0.36f),
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    ButtonPlaceholder(modifier = Modifier.weight(1f).height(48.dp))
                    ButtonPlaceholder(modifier = Modifier.weight(1f).height(48.dp))
                    Box(
                        modifier =
                            Modifier
                                .size(48.dp)
                                .shimmer()
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }

            repeat(6) { ListItemPlaceHolder() }
        }
    }
}

fun LazyListScope.onlinePlaylistHeaderItem(
    playlist: PlaylistItem,
    isBookmarked: Boolean,
    downloadState: HeaderDownloadState,
    gradientColors: List<Color>,
    systemBarsTopPadding: Dp,
    actions: OnlinePlaylistActions,
    collageThumbnails: List<String> = PlaylistUiHelpers.selectCollageThumbnails(listOf(playlist.thumbnail)),
    metadataDurationSeconds: Int = 0,
    isPlaylistPlaying: Boolean = false,
    entranceVisible: Boolean = true,
    parallaxProvider: () -> PlaylistUiHelpers.HeaderParallaxState = {
        PlaylistUiHelpers.HeaderParallaxState(0f, 1f, 1f, 0f, 0f)
    },
) {
    item(key = ONLINE_PLAYLIST_KEY_HEADER, contentType = CONTENT_TYPE_ONLINE_PLAYLIST_HEADER) {
        OnlinePlaylistHeroSection(
            playlist = playlist,
            isBookmarked = isBookmarked,
            downloadState = downloadState,
            gradientColors = gradientColors,
            systemBarsTopPadding = systemBarsTopPadding,
            actions = actions,
            collageThumbnails = collageThumbnails,
            metadataDurationSeconds = metadataDurationSeconds,
            isPlaylistPlaying = isPlaylistPlaying,
            entranceVisible = entranceVisible,
            parallaxProvider = parallaxProvider,
            modifier = Modifier.animateItem(),
        )
    }
}

fun LazyListScope.onlinePlaylistEmptyItem() {
    item(key = ONLINE_PLAYLIST_KEY_EMPTY, contentType = CONTENT_TYPE_ONLINE_PLAYLIST_EMPTY) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.empty_playlist),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.empty_playlist_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun LazyListScope.onlinePlaylistSongItems(
    wrappedSongs: List<WrappedSongItem>,
    viewCounts: Map<String, Int>,
    activeMediaId: String?,
    isPlaying: Boolean,
    selection: Boolean,
    hideExplicit: Boolean,
    actions: OnlinePlaylistActions,
    downloads: Map<String, Download> = emptyMap(),
    onPlayNext: ((SongItem) -> Unit)? = null,
    entranceVisible: Boolean = true,
) {
    itemsIndexed(
        items = wrappedSongs,
        key = { _, song -> onlinePlaylistSongKey(song) },
        contentType = { _, _ -> CONTENT_TYPE_ONLINE_PLAYLIST_SONG },
    ) { index, song ->
        OnlinePlaylistSongRow(
            song = song,
            index = index,
            viewCounts = viewCounts,
            activeMediaId = activeMediaId,
            isPlaying = isPlaying,
            selection = selection,
            hideExplicit = hideExplicit,
            actions = actions,
            isDownloaded = downloads[song.item.second.id]?.state == Download.STATE_COMPLETED,
            onPlayNext = onPlayNext,
            entranceVisible = entranceVisible,
        )
    }
}

@Composable
fun LazyItemScope.OnlinePlaylistSongRow(
    song: WrappedSongItem,
    viewCounts: Map<String, Int>,
    activeMediaId: String?,
    isPlaying: Boolean,
    selection: Boolean,
    hideExplicit: Boolean,
    actions: OnlinePlaylistActions,
    modifier: Modifier = Modifier,
    index: Int = 0,
    isDownloaded: Boolean = false,
    onPlayNext: ((SongItem) -> Unit)? = null,
    entranceVisible: Boolean = true,
) {
    val database = LocalDatabase.current
    val songItem = song.item.second
    val isFavorite by remember(songItem.id) {
        database.song(songItem.id).map { it?.song?.liked == true }
    }.collectAsStateWithLifecycle(initialValue = false)

    val viewCountText =
        viewCounts[songItem.id]?.let { count ->
            formatCompactCount(count.toLong())
        }
    val artistLine =
        songItem.artists.joinToString { it.name }.let { artists ->
            if (!viewCountText.isNullOrBlank()) "$artists · $viewCountText" else artists
        }
    val enabled = !hideExplicit || !songItem.explicit

    SwipeToPlayNextContainer(
        enabled = enabled && !selection && onPlayNext != null,
        onPlayNext = { onPlayNext?.invoke(songItem) },
        modifier =
            modifier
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
            title = songItem.title,
            artist = artistLine,
            thumbnailUrl = songItem.thumbnail,
            durationSeconds = songItem.duration,
            isActive = activeMediaId == songItem.id,
            isPlaying = isPlaying,
            isSelected = song.isSelected && selection,
            isLiked = isFavorite,
            isExplicit = songItem.explicit,
            isDownloaded = isDownloaded,
            onClick = { if (enabled) actions.onSongClick(song) },
            onLongClick = { if (enabled) actions.onSongLongClick(song) },
            onToggleLike = { actions.onSongToggleLike(songItem) },
            onMenuClick = { actions.onSongMenu(songItem) },
        )
    }
}

fun LazyListScope.onlinePlaylistLoadingMoreItem() {
    item(key = ONLINE_PLAYLIST_KEY_LOADING_MORE, contentType = CONTENT_TYPE_ONLINE_PLAYLIST_LOADING_MORE) {
        ShimmerHost { repeat(2) { ListItemPlaceHolder() } }
    }
}

fun LazyListScope.onlinePlaylistErrorItem(
    error: String?,
    onRetry: () -> Unit,
) {
    val isPrivatePlaylist = error?.contains("PLAYLIST_PRIVATE") == true
    item(key = ONLINE_PLAYLIST_KEY_ERROR, contentType = CONTENT_TYPE_ONLINE_PLAYLIST_ERROR) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isPrivatePlaylist) {
                Image(
                    painter = painterResource(R.drawable.anime_blank),
                    contentDescription = null,
                    modifier = Modifier.size(120.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.playlist_private_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.playlist_private_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text =
                        if (error != null) {
                            stringResource(R.string.error_unknown)
                        } else {
                            stringResource(R.string.playlist_not_found)
                        },
                    style = MaterialTheme.typography.titleLarge,
                    color =
                        if (error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text =
                        if (error != null) {
                            error
                        } else {
                            stringResource(R.string.playlist_not_found_desc)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (error != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }
    }
}

@Composable
fun OnlinePlaylistScrollbar(
    scrollState: LazyListState,
    headerItems: Int,
    modifier: Modifier = Modifier,
) {
    DraggableScrollbar(
        modifier = modifier,
        scrollState = scrollState,
        headerItems = headerItems,
    )
}
