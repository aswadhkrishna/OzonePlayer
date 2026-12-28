/*
 * ArchiveTune (2026)
 * Â© Rukamori â€” github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.menu.YouTubeAlbumMenu
import moe.rukamori.archivetune.ui.menu.YouTubeArtistMenu
import moe.rukamori.archivetune.ui.menu.YouTubeSongMenu
import moe.rukamori.archivetune.utils.makeTimeString
import kotlin.math.abs

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SuggestedArtistsSection(
    artists: List<ArtistItem>,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) return

    val menuState = LocalMenuState.current
    val haptics = rememberOzoneHaptics()
    val localHaptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    Column(modifier = modifier.fillMaxWidth()) {
        SearchDiscoverySectionHeader(
            title = stringResource(R.string.stats_unique_artists),
        )

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = artists,
                key = { artist -> artist.id },
                contentType = { "trending_artist" },
            ) { artist ->
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
                    label = "SuggestedArtistPressScale",
                )
                val artworkModel = rememberSearchHdArtworkModel(
                    url = artist.thumbnail,
                    sizeDp = 94.dp,
                    targetPx = 544,
                    cacheKeyPrefix = "suggest_artist",
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(94.dp)
                        .graphicsLayer {
                            // Subtle scroll-driven focus scale near center.
                            val layoutInfo = listState.layoutInfo
                            val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == artist.id }
                            val focusBoost = if (itemInfo != null && layoutInfo.viewportSize.width > 0) {
                                val viewportCenter = layoutInfo.viewportStartOffset + layoutInfo.viewportSize.width / 2f
                                val itemCenter = itemInfo.offset + itemInfo.size / 2f
                                val dist = abs(itemCenter - viewportCenter) / (layoutInfo.viewportSize.width * 0.55f)
                                (1.03f - (dist.coerceIn(0f, 1f) * 0.05f))
                            } else {
                                1f
                            }
                            scaleX = pressScale * focusBoost
                            scaleY = pressScale * focusBoost
                        }
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                performSearchLightTick(localHaptic)
                                navController.navigate("artist/${artist.id}")
                            },
                            onLongClick = {
                                haptics.longPress()
                                menuState.show {
                                    YouTubeArtistMenu(
                                        artist = artist,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        )
                        .animateItem(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(94.dp)
                            .shadow(elevation = 8.dp, shape = CircleShape, clip = false)
                            .clip(CircleShape)
                            .background(SearchTokens.SearchSurface)
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.12f),
                                shape = CircleShape,
                            ),
                    ) {
                        if (artworkModel != null) {
                            AsyncImage(
                                model = artworkModel,
                                contentDescription = artist.title,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.person),
                                contentDescription = null,
                                tint = SearchTokens.MutedText.copy(alpha = 0.6f),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = artist.title,
                        color = SearchTokens.PrimaryText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(94.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrendingAlbumsSection(
    albums: List<AlbumItem>,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) return

    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val haptics = rememberOzoneHaptics()
    val localHaptic = LocalHapticFeedback.current
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxWidth()) {
        SearchDiscoverySectionHeader(
            title = stringResource(R.string.top_albums),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = albums,
                key = { album -> album.id },
                contentType = { "trending_album" },
            ) { album ->
                val isActive = mediaMetadata?.album?.id == album.id
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.96f else 1f,
                    animationSpec = spring(dampingRatio = 0.70f, stiffness = 460f),
                    label = "TrendingAlbumPressScale",
                )
                val artworkModel = rememberSearchHdArtworkModel(
                    url = album.thumbnail,
                    sizeDp = 144.dp,
                    targetPx = 544,
                    cacheKeyPrefix = "suggest_album",
                )
                val coverShape = RoundedCornerShape(16.dp)
                val artistSubtitle = remember(album.artists, album.year) {
                    val artistNames = album.artists?.joinToString { it.name }.orEmpty()
                    if (artistNames.isNotBlank()) artistNames else album.year?.toString().orEmpty()
                }

                Column(
                    modifier = Modifier
                        .width(144.dp)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                performSearchLightTick(localHaptic)
                                navController.navigate("album/${album.id}")
                            },
                            onLongClick = {
                                haptics.longPress()
                                menuState.show {
                                    YouTubeAlbumMenu(
                                        albumItem = album,
                                        navController = navController,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        )
                        .animateItem(),
                ) {
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .clip(coverShape)
                            .background(SearchTokens.SearchSurface)
                            .border(
                                width = 1.dp,
                                color = if (isActive) SearchTokens.WarmIvory.copy(alpha = 0.45f) else SearchTokens.SubtleRim,
                                shape = coverShape,
                            ),
                    ) {
                        if (artworkModel != null) {
                            AsyncImage(
                                model = artworkModel,
                                contentDescription = album.title,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.album),
                                contentDescription = null,
                                tint = SearchTokens.MutedText.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .size(36.dp)
                                    .align(Alignment.Center),
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = album.title,
                        color = if (isActive) SearchTokens.WarmIvory else SearchTokens.PrimaryText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(144.dp),
                    )

                    if (artistSubtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = artistSubtitle,
                            color = SearchTokens.MutedText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(144.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SuggestedSongsSection(
    songs: List<SongItem>,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    if (songs.isEmpty()) return

    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val haptics = rememberOzoneHaptics()
    val localHaptic = LocalHapticFeedback.current
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val visibleSongs = remember(songs) { songs.take(8) }

    Column(modifier = modifier.fillMaxWidth()) {
        SearchDiscoverySectionHeader(
            title = "Instant Picks",
            eyebrow = "READY TO PLAY",
        )

        visibleSongs.forEachIndexed { index, song ->
            val isActive = song.id == mediaMetadata?.id
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (isPressed) 0.985f else 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                label = "InstantPickRowScale",
            )
            val artworkModel = rememberSearchHdArtworkModel(
                url = song.thumbnail,
                sizeDp = 48.dp,
                targetPx = 544,
                cacheKeyPrefix = "instant_pick",
            )
            val artistLine = remember(song.artists) {
                song.artists.joinToString { it.name }
            }
            val durationLabel = remember(song.duration) {
                song.duration?.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) }.orEmpty()
            }
            val thumbShape = RoundedCornerShape(10.dp)

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                performSearchLightTick(localHaptic)
                                if (song.id == mediaMetadata?.id) {
                                    playerConnection.player.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                                }
                            },
                            onLongClick = {
                                haptics.longPress()
                                menuState.show {
                                    YouTubeSongMenu(
                                        song = song,
                                        navController = navController,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        )
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(thumbShape)
                            .background(SearchTokens.SearchSurface)
                            .border(
                                width = 1.dp,
                                color = if (isActive) SearchTokens.WarmIvory.copy(alpha = 0.50f) else SearchTokens.SubtleRim,
                                shape = thumbShape,
                            ),
                    ) {
                        if (artworkModel != null) {
                            AsyncImage(
                                model = artworkModel,
                                contentDescription = song.title,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.music_note),
                                contentDescription = null,
                                tint = SearchTokens.MutedText.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .size(20.dp)
                                    .align(Alignment.Center),
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = if (isActive) SearchTokens.WarmIvory else SearchTokens.PrimaryText,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (artistLine.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = artistLine,
                                color = SearchTokens.MutedText,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (durationLabel.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = durationLabel,
                            color = SearchTokens.MutedText.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                        )
                    }

                    YouTubeSongMenuButton(
                        song = song,
                        navController = navController,
                    )
                }

                if (index < visibleSongs.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = SearchTokens.HairlineDivider,
                        modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                    )
                }
            }
        }
    }
}
