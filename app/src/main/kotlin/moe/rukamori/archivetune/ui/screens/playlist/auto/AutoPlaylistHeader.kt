/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist.auto

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastSumBy
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.screens.playlist.PlaylistArtworkCollageCard
import moe.rukamori.archivetune.ui.screens.playlist.PlaylistHeroActionRow
import moe.rukamori.archivetune.ui.screens.playlist.PlaylistHeroMetadata
import moe.rukamori.archivetune.ui.screens.playlist.PlaylistUiHelpers
import moe.rukamori.archivetune.ui.screens.playlist.playlistStaggeredEntrance
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState

@Composable
internal fun AutoPlaylistHeader(
    playlist: String,
    songs: List<Song>,
    downloadState: HeaderDownloadState,
    globalProgress: Float?,
    onDownloadToggle: () -> Unit,
    onRemoveConfirm: () -> Unit,
    onProgressNavigate: () -> Unit,
    playerConnection: PlayerConnection,
    modifier: Modifier = Modifier,
    systemBarsTopPadding: Dp = WindowInsets.systemBars.asPaddingValues().calculateTopPadding(),
    likeLength: Int = songs.fastSumBy { it.song.duration },
    isPlaylistPlaying: Boolean = false,
    onPlayClick: (() -> Unit)? = null,
    entranceVisible: Boolean = true,
    parallaxProvider: () -> PlaylistUiHelpers.HeaderParallaxState = {
        PlaylistUiHelpers.HeaderParallaxState(0f, 1f, 1f, 0f, 0f)
    },
    collageThumbnails: List<String> =
        remember(songs) {
            PlaylistUiHelpers.selectCollageThumbnails(songs.take(8).map { it.song.thumbnailUrl })
        },
) {
    val trackCountLabel = pluralStringResource(R.plurals.n_song, songs.size, songs.size)
    val metadataText = PlaylistUiHelpers.formatPlaylistMetadata(trackCountLabel, likeLength)
    val resolvedDownloadState =
        if (globalProgress != null && globalProgress > 0f && downloadState is HeaderDownloadState.Partial) {
            HeaderDownloadState.Partial(globalProgress)
        } else {
            downloadState
        }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = systemBarsTopPadding + 70.dp),
    ) {
        PlaylistArtworkCollageCard(
            thumbnails = collageThumbnails,
            parallaxProvider = parallaxProvider,
            shadowTint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 0),
        )

        Spacer(modifier = Modifier.height(20.dp))

        PlaylistHeroMetadata(
            title = playlist,
            metadataText = metadataText,
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 1),
        )

        Spacer(modifier = Modifier.height(20.dp))

        PlaylistHeroActionRow(
            isPlaylistPlaying = isPlaylistPlaying,
            downloadState = resolvedDownloadState,
            onPlayClick = {
                if (onPlayClick != null) {
                    onPlayClick()
                } else {
                    playerConnection.playQueue(
                        ListQueue(
                            title = playlist,
                            items = songs.map { it.toMediaItem() },
                        ),
                    )
                }
            },
            onShuffleClick = {
                playerConnection.playQueue(
                    ListQueue(
                        title = playlist,
                        items = songs.shuffled().map { it.toMediaItem() },
                    ),
                )
            },
            onDownloadClick = {
                if (globalProgress != null && globalProgress > 0f && downloadState is HeaderDownloadState.Partial) {
                    onProgressNavigate()
                } else {
                    when (downloadState) {
                        HeaderDownloadState.Completed -> onRemoveConfirm()
                        else -> onDownloadToggle()
                    }
                }
            },
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 2),
        )

        Spacer(modifier = Modifier.height(14.dp))
    }
}
