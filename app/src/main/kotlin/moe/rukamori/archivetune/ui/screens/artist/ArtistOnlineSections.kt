/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.artist

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import moe.rukamori.archivetune.models.MediaMetadata
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.CONTENT_TYPE_HEADER
import moe.rukamori.archivetune.constants.CONTENT_TYPE_LIST
import moe.rukamori.archivetune.constants.CONTENT_TYPE_SONG
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.pages.ArtistPage
import moe.rukamori.archivetune.innertube.pages.ArtistSectionLayout
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.ui.component.LiquidGlassIconButton
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.component.YouTubeGridItem
import moe.rukamori.archivetune.ui.haptics.OzoneHaptics
import moe.rukamori.archivetune.ui.screens.home.HomeLayoutConfig
import moe.rukamori.archivetune.ui.screens.playlist.PlaylistSongRow
import timber.log.Timber

@Composable
internal fun ArtistSectionHeader(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier =
            modifier
                .fillMaxWidth()
                .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = title,
            style =
                MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
            LiquidGlassIconButton(
                onClick = onClick,
                size = 34.dp,
            ) { tint ->
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_right),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun LazyListScope.artistOnlineSections(
    artistPage: ArtistPage?,
    artistId: String,
    navController: NavController,
    playerConnection: PlayerConnection,
    mediaMetadata: MediaMetadata?,
    isPlaying: Boolean,
    menuState: MenuState,
    haptics: OzoneHaptics,
    coroutineScope: CoroutineScope,
) {
    artistPage?.sections?.fastForEach { section ->
        if (section.items.isNotEmpty()) {
            item(
                key = "youtube_section_header_${section.title}_${section.items.firstOrNull()?.id.orEmpty()}_${section.moreEndpoint?.browseId.orEmpty()}",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                ArtistSectionHeader(
                    title = section.title,
                    onClick =
                        section.moreEndpoint?.let { endpoint ->
                            {
                                val route = buildArtistItemsRoute(artistId, endpoint)
                                val safeRoute =
                                    "artist/${Uri.encode(artistId)}/items?browseId=${Uri.encode(endpoint.browseId)}" +
                                        if (endpoint.params.isNullOrBlank()) "" else "&params=<masked_len_${endpoint.params?.length}>"
                                Timber.tag("ArtistItemsTrace").d(
                                    "HeaderClick: sectionTitle=\"${section.title}\", browseId=${endpoint.browseId}, " +
                                        "paramsPresent=${!endpoint.params.isNullOrEmpty()}, paramsLength=${endpoint.params?.length ?: 0}, " +
                                        "safeRoute=$safeRoute"
                                )
                                navController.navigate(route)
                            }
                        },
                )
            }
        }

        if (section.layout == ArtistSectionLayout.LIST && section.items.all { it is SongItem }) {
            itemsIndexed(
                items = section.items.distinctBy { it.id },
                key = { index, song -> "youtube_song_${song.id}_$index" },
                contentType = { _, _ -> CONTENT_TYPE_SONG },
            ) { _, song ->
                val songItem = song as SongItem
                PlaylistSongRow(
                    title = songItem.title,
                    artist = songItem.artists.joinToString { it.name },
                    thumbnailUrl = songItem.thumbnail,
                    durationSeconds = songItem.duration,
                    isActive = songItem.isActive(mediaMetadata),
                    isPlaying = isPlaying,
                    isSelected = false,
                    isLiked = false,
                    isExplicit = songItem.explicit,
                    onClick = {
                        if (songItem.id == mediaMetadata?.id) {
                            playerConnection.player.togglePlayPause()
                        } else {
                            onYTItemClick(
                                item = songItem,
                                navController = navController,
                                playerConnection = playerConnection,
                            )
                        }
                    },
                    onLongClick = {
                        haptics.longPress()
                        showYTItemMenu(
                            menuState = menuState,
                            item = songItem,
                            navController = navController,
                            coroutineScope = coroutineScope,
                        )
                    },
                    onMenuClick = {
                        showYTItemMenu(
                            menuState = menuState,
                            item = songItem,
                            navController = navController,
                            coroutineScope = coroutineScope,
                        )
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        } else {
            item(
                key = "youtube_section_grid_${section.title}_${section.items.firstOrNull()?.id.orEmpty()}_${section.moreEndpoint?.browseId.orEmpty()}",
                contentType = CONTENT_TYPE_LIST,
            ) {
                BoxWithConstraints {
                    val cardWidth = HomeLayoutConfig.cardWidth(maxWidth)
                    val artistSize = HomeLayoutConfig.artistSize(maxWidth)

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = HomeLayoutConfig.shelfHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(HomeLayoutConfig.shelfSpacing),
                    ) {
                        items(
                            items = section.items.distinctBy { it.id },
                            key = { "youtube_${it.contentKey}" },
                            contentType = { it.contentType },
                        ) { item ->
                            val itemHeight = if (item is ArtistItem) artistSize else cardWidth

                            YouTubeGridItem(
                                item = item,
                                isActive = item.isActive(mediaMetadata),
                                isPlaying = isPlaying,
                                fillMaxWidth = false,
                                thumbnailRatio = 1f,
                                thumbnailHeight = itemHeight,
                                coroutineScope = coroutineScope,
                                modifier =
                                    Modifier
                                        .combinedClickable(
                                            onClick = {
                                                onYTItemClick(
                                                    item = item,
                                                    navController = navController,
                                                    playerConnection = playerConnection,
                                                )
                                            },
                                            onLongClick = {
                                                haptics.longPress()
                                                showYTItemMenu(
                                                    menuState = menuState,
                                                    item = item,
                                                    navController = navController,
                                                    coroutineScope = coroutineScope,
                                                )
                                            },
                                        ).animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }
}

fun buildArtistItemsRoute(
    artistId: String,
    endpoint: BrowseEndpoint,
): String {
    val encodedArtistId = Uri.encode(artistId)
    val encodedBrowseId = Uri.encode(endpoint.browseId)
    val encodedParams =
        endpoint.params
            ?.takeIf { it.isNotBlank() }
            ?.let { Uri.encode(it) }

    return buildString {
        append("artist/")
        append(encodedArtistId)
        append("/items?browseId=")
        append(encodedBrowseId)
        if (encodedParams != null) {
            append("&params=")
            append(encodedParams)
        }
    }
}