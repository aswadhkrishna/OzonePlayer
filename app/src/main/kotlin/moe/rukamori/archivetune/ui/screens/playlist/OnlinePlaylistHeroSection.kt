/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState

@Composable
fun OnlinePlaylistHeroSection(
    playlist: PlaylistItem,
    isBookmarked: Boolean,
    downloadState: HeaderDownloadState,
    gradientColors: List<Color>,
    systemBarsTopPadding: Dp,
    actions: OnlinePlaylistActions,
    modifier: Modifier = Modifier,
    collageThumbnails: List<String> = PlaylistUiHelpers.selectCollageThumbnails(listOf(playlist.thumbnail)),
    metadataDurationSeconds: Int = 0,
    isPlaylistPlaying: Boolean = false,
    entranceVisible: Boolean = true,
    parallaxProvider: () -> PlaylistUiHelpers.HeaderParallaxState = {
        PlaylistUiHelpers.HeaderParallaxState(0f, 1f, 1f, 0f, 0f)
    },
) {
    val metadataText =
        PlaylistUiHelpers.formatPlaylistMetadata(
            trackCountLabel = playlist.songCountText.orEmpty(),
            totalSeconds = metadataDurationSeconds,
        )

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = systemBarsTopPadding + 70.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlaylistArtworkCollageCard(
            thumbnails = collageThumbnails,
            parallaxProvider = parallaxProvider,
            shadowTint = gradientColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 0),
        )

        Spacer(modifier = Modifier.height(20.dp))

        PlaylistHeroMetadata(
            title = playlist.title,
            metadataText = metadataText,
            descriptionText = playlist.description,
            subtitleContent =
                playlist.author?.let { artist ->
                    {
                        Text(
                            text =
                                buildAnnotatedString {
                                    withStyle(
                                        style =
                                            MaterialTheme.typography.titleSmall
                                                .copy(
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                ).toSpanStyle(),
                                    ) {
                                        val artistId = artist.id
                                        if (artistId != null) {
                                            val link =
                                                LinkAnnotation.Clickable(artistId) {
                                                    actions.onArtistClick(artistId)
                                                }
                                            withLink(link) { append(artist.name) }
                                        } else {
                                            append(artist.name)
                                        }
                                    }
                                },
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 28.dp),
                        )
                    }
                },
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 1),
        )

        Spacer(modifier = Modifier.height(20.dp))

        PlaylistHeroActionRow(
            isPlaylistPlaying = isPlaylistPlaying,
            downloadState = downloadState,
            onPlayClick = actions.onPlay,
            onShuffleClick = actions.onShuffle,
            onDownloadClick = actions.onDownload,
            onDownloadLongClick = actions.onDownloadLongClick,
            showPlay = playlist.playEndpoint != null,
            showShuffle = playlist.shuffleEndpoint != null,
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 2),
        )

        Spacer(modifier = Modifier.height(16.dp))
    }
}
