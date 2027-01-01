/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.entities.Playlist
import moe.rukamori.archivetune.ui.component.HeaderType
import moe.rukamori.archivetune.ui.component.OzoneMorphingHeader
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.theme.LocalOzoneColors
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState

@Composable
internal fun MetadataChip(
    icon: Int,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .ozoneGlassCard(
                    shape = RoundedCornerShape(SettingsDimensions.LibraryCardRadius),
                    backgroundColor = LocalOzoneColors.current.glassBackground,
                )
                .clip(RoundedCornerShape(SettingsDimensions.LibraryCardRadius))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LocalPlaylistMeshGradient(
    disableBlur: Boolean,
    gradientColors: List<Color>,
    gradientAlpha: Float,
    surfaceColor: Color,
    modifier: Modifier = Modifier,
) {
    if (!disableBlur && gradientColors.isNotEmpty() && gradientAlpha > 0f) {
        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .fillMaxSize(0.55f)
                    .zIndex(-1f)
                    .drawBehind {
                        val width = size.width
                        val height = size.height

                        if (gradientColors.size >= 3) {
                            val c0 = gradientColors[0]
                            val c1 = gradientColors[1]
                            val c2 = gradientColors[2]
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                c0.copy(alpha = gradientAlpha * 0.72f),
                                                c0.copy(alpha = gradientAlpha * 0.36f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(width * 0.5f, height * 0.16f),
                                        radius = width * 0.85f,
                                    ),
                            )
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                c1.copy(alpha = gradientAlpha * 0.48f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(width * 0.12f, height * 0.38f),
                                        radius = width * 0.62f,
                                    ),
                            )
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                c2.copy(alpha = gradientAlpha * 0.44f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(width * 0.88f, height * 0.34f),
                                        radius = width * 0.55f,
                                    ),
                            )
                        } else if (gradientColors.isNotEmpty()) {
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                gradientColors[0].copy(alpha = gradientAlpha * 0.68f),
                                                gradientColors[0].copy(alpha = gradientAlpha * 0.32f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(width * 0.5f, height * 0.22f),
                                        radius = width * 0.85f,
                                    ),
                            )
                        }

                        drawRect(
                            brush =
                                Brush.verticalGradient(
                                    colors =
                                        listOf(
                                            Color.Transparent,
                                            surfaceColor.copy(alpha = gradientAlpha * 0.25f),
                                            surfaceColor.copy(alpha = gradientAlpha * 0.65f),
                                            surfaceColor,
                                        ),
                                    startY = height * 0.35f,
                                    endY = height,
                                ),
                        )
                    },
        )
    }
}

@Composable
fun PlaylistCoverCollage(
    thumbnails: List<String>,
    modifier: Modifier = Modifier,
) {
    val selected = PlaylistUiHelpers.selectCollageThumbnails(thumbnails)
    if (selected.size == 1) {
        AsyncImage(
            model = selected[0],
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = modifier.fillMaxSize(),
        )
    } else if (selected.size >= 4) {
        Column(modifier = modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AsyncImage(
                    model = selected[0],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                AsyncImage(
                    model = selected[1],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AsyncImage(
                    model = selected[2],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                AsyncImage(
                    model = selected[3],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    } else {
        Box(
            modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.queue_music),
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PlaylistMorphingHeader(
    thumbnails: List<String>,
    collapseFraction: Float,
    modifier: Modifier = Modifier,
) {
    OzoneMorphingHeader(
        collapseFraction = collapseFraction,
        type = HeaderType.PLAYLIST,
        modifier = modifier,
    ) {
        PlaylistCoverCollage(
            thumbnails = thumbnails,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun LocalPlaylistHeroSection(
    playlist: Playlist,
    playlistLength: Int,
    gradientColors: List<Color>,
    systemBarsTopPadding: Dp,
    downloadState: HeaderDownloadState,
    actions: LocalPlaylistActions,
    heroSpacerHeight: Dp,
    collapseFractionProvider: () -> Float,
    modifier: Modifier = Modifier,
    isPlaylistPlaying: Boolean = false,
    entranceVisible: Boolean = true,
    parallaxProvider: () -> PlaylistUiHelpers.HeaderParallaxState = {
        val fraction = collapseFractionProvider()
        PlaylistUiHelpers.HeaderParallaxState(
            artworkTranslationY = 0f,
            artworkScale = 1f - ((1f - PlaylistUiHelpers.ARTWORK_MIN_SCALE) * fraction),
            artworkAlpha = (1f - fraction * 1.15f).coerceIn(0f, 1f),
            topBarScrimAlpha = fraction,
            collapseFraction = fraction,
        )
    },
    collageThumbnails: List<String> = PlaylistUiHelpers.selectCollageThumbnails(playlist.thumbnails, playlist.playlist.thumbnailUrl),
) {
    val editable = playlist.playlist.isEditable
    val remoteSongCount = playlist.playlist.remoteSongCount
    val songCount =
        if (playlist.songCount == 0 && remoteSongCount != null) {
            remoteSongCount
        } else {
            playlist.songCount
        }
    val trackCountLabel = pluralStringResource(R.plurals.n_song, songCount, songCount)
    val metadataText = PlaylistUiHelpers.formatPlaylistMetadata(trackCountLabel, playlistLength)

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
            onEditCoverClick = if (editable) actions.onPickCover else null,
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 0),
        )

        Spacer(modifier = Modifier.height(20.dp))

        PlaylistHeroMetadata(
            title = playlist.playlist.name,
            metadataText = metadataText,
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
            modifier = Modifier.playlistStaggeredEntrance(visible = entranceVisible, index = 2),
        )

        Spacer(modifier = Modifier.height(14.dp))
    }
}

fun LazyListScope.localPlaylistHeroItem(
    playlist: Playlist,
    playlistLength: Int,
    gradientColors: List<Color>,
    systemBarsTopPadding: Dp,
    downloadState: HeaderDownloadState,
    actions: LocalPlaylistActions,
    heroSpacerHeight: Dp,
    collapseFractionProvider: () -> Float,
    isPlaylistPlaying: Boolean = false,
    entranceVisible: Boolean = true,
    parallaxProvider: () -> PlaylistUiHelpers.HeaderParallaxState = {
        val fraction = collapseFractionProvider()
        PlaylistUiHelpers.HeaderParallaxState(
            artworkTranslationY = 0f,
            artworkScale = 1f - ((1f - PlaylistUiHelpers.ARTWORK_MIN_SCALE) * fraction),
            artworkAlpha = (1f - fraction * 1.15f).coerceIn(0f, 1f),
            topBarScrimAlpha = fraction,
            collapseFraction = fraction,
        )
    },
    collageThumbnails: List<String> = PlaylistUiHelpers.selectCollageThumbnails(playlist.thumbnails, playlist.playlist.thumbnailUrl),
) {
    item(key = LOCAL_PLAYLIST_KEY_HEADER, contentType = CONTENT_TYPE_LOCAL_PLAYLIST_HEADER) {
        LocalPlaylistHeroSection(
            playlist = playlist,
            playlistLength = playlistLength,
            gradientColors = gradientColors,
            systemBarsTopPadding = systemBarsTopPadding,
            downloadState = downloadState,
            actions = actions,
            heroSpacerHeight = heroSpacerHeight,
            collapseFractionProvider = collapseFractionProvider,
            isPlaylistPlaying = isPlaylistPlaying,
            entranceVisible = entranceVisible,
            parallaxProvider = parallaxProvider,
            collageThumbnails = collageThumbnails,
        )
    }
}
