/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.navigation.NavController
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.PlaylistSortType
import moe.rukamori.archivetune.constants.PureBlackKey
import moe.rukamori.archivetune.db.entities.Playlist
import moe.rukamori.archivetune.db.entities.TagEntity
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.PlaylistSource
import moe.rukamori.archivetune.models.playlistSource
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.menu.PlaylistMenu
import moe.rukamori.archivetune.ui.menu.YouTubePlaylistMenu
import moe.rukamori.archivetune.ui.theme.OzoneSegmentPosition
import moe.rukamori.archivetune.ui.theme.PlayerColorExtractor
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
fun ControlRow(
    sortType: PlaylistSortType,
    sortDescending: Boolean,
    isGridView: Boolean,
    locked: Boolean,
    showHidden: Boolean,
    onSortTypeChange: (PlaylistSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    onLockedChange: (Boolean) -> Unit,
    onGridViewChange: (Boolean) -> Unit,
    onShowHiddenChange: (Boolean) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    modifier: Modifier = Modifier,
    filterContent: (@Composable () -> Unit)? = null,
    availableTags: List<TagEntity> = emptyList(),
    selectedTagIds: Set<String> = emptySet(),
    onSelectedTagIdsChange: (Set<String>) -> Unit = {},
    onManageTagsClick: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: compact Sort pill + direction arrow + Tag/Filter icon chip
            var showSortMenu by remember { mutableStateOf(false) }
            var showFilterMenu by remember { mutableStateOf(false) }
            val currentSortLabel =
                when (sortType) {
                    PlaylistSortType.CREATE_DATE -> stringResource(R.string.recently_added)
                    PlaylistSortType.NAME ->
                        if (sortDescending) stringResource(R.string.sort_z_to_a) else stringResource(R.string.sort_a_to_z)
                    PlaylistSortType.SONG_COUNT -> stringResource(R.string.tracks_count_label)
                    PlaylistSortType.LAST_UPDATED -> stringResource(R.string.recently_updated)
                    PlaylistSortType.CUSTOM -> stringResource(R.string.custom_order)
                }

            val showSortDirection = sortType != PlaylistSortType.CUSTOM
            val sortDirectionRotation by animateFloatAsState(
                targetValue = if (sortDescending) 0f else 180f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                label = "PlaylistSortDirectionRotation",
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    Row(
                        modifier =
                            Modifier
                                .height(32.dp)
                                .clip(CircleShape)
                                .background(LibraryTokens.SubtleSurface)
                                .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                                .libraryPressScale(onClick = { showSortMenu = true })
                                .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = currentSortLabel,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = LibraryTokens.PrimaryText,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            painter = painterResource(id = R.drawable.expand_more),
                            contentDescription = null,
                            tint = LibraryTokens.MutedText,
                            modifier = Modifier.size(15.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                    ) {
                        PlaylistSortType.entries.forEach { type ->
                            val label =
                                when (type) {
                                    PlaylistSortType.CREATE_DATE -> stringResource(R.string.recently_added)
                                    PlaylistSortType.NAME -> stringResource(R.string.sort_a_to_z)
                                    PlaylistSortType.SONG_COUNT -> stringResource(R.string.tracks_count_label)
                                    PlaylistSortType.LAST_UPDATED -> stringResource(R.string.recently_updated)
                                    PlaylistSortType.CUSTOM -> stringResource(R.string.custom_order)
                                }
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    onSortTypeChange(type)
                                    if (type == PlaylistSortType.NAME) {
                                        onSortDescendingChange(false)
                                    }
                                    showSortMenu = false
                                },
                            )
                        }
                    }
                }

                if (showSortDirection) {
                    Box(
                        modifier =
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(LibraryTokens.SubtleSurface)
                                .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                                .libraryPressScale(onClick = { onSortDescendingChange(!sortDescending) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.arrow_downward),
                            contentDescription =
                                stringResource(
                                    if (sortDescending) R.string.sort_order_descending else R.string.sort_order_ascending,
                                ),
                            tint = LibraryTokens.PrimaryText,
                            modifier =
                                Modifier
                                    .size(15.dp)
                                    .graphicsLayer { rotationZ = sortDirectionRotation },
                        )
                    }
                }

                // Compact Tag / Filter / Hidden icon chip with active badge dot
                Box {
                    val hasActiveFilter = selectedTagIds.isNotEmpty() || showHidden
                    Box(
                        modifier =
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (hasActiveFilter) LibraryTokens.WarmIvory.copy(alpha = 0.14f) else LibraryTokens.SubtleSurface,
                                )
                                .border(
                                    1.dp,
                                    if (hasActiveFilter) LibraryTokens.WarmIvory.copy(alpha = 0.4f) else LibraryTokens.SubtleRim,
                                    CircleShape,
                                )
                                .libraryPressScale(onClick = { showFilterMenu = true }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.filter_alt),
                            contentDescription = stringResource(R.string.manage_tags),
                            tint = if (hasActiveFilter) LibraryTokens.WarmIvory else LibraryTokens.MutedText,
                            modifier = Modifier.size(15.dp),
                        )
                        if (hasActiveFilter) {
                            Box(
                                modifier =
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(LibraryTokens.WarmIvory),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showFilterMenu,
                        onDismissRequest = { showFilterMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.filter_all)) },
                            onClick = {
                                onSelectedTagIdsChange(emptySet())
                                showFilterMenu = false
                            },
                        )
                        availableTags.forEach { tag ->
                            val isSelected = tag.id in selectedTagIds
                            DropdownMenuItem(
                                text = { Text(if (isSelected) "✓ ${tag.name}" else tag.name) },
                                onClick = {
                                    onSelectedTagIdsChange(
                                        if (isSelected) selectedTagIds - tag.id else selectedTagIds + tag.id,
                                    )
                                    showFilterMenu = false
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (showHidden) {
                                        "✓ ${stringResource(R.string.show_hidden_playlists)}"
                                    } else {
                                        stringResource(R.string.show_hidden_playlists)
                                    },
                                )
                            },
                            onClick = {
                                onShowHiddenChange(!showHidden)
                                showFilterMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.manage_tags)) },
                            onClick = {
                                showFilterMenu = false
                                onManageTagsClick()
                            },
                        )
                    }
                }
            }

            // Right: Lock icon + List/Grid toggle + Warm Ivory "+" circle (34.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (sortType == PlaylistSortType.CUSTOM) {
                    Box(
                        modifier =
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(LibraryTokens.SubtleSurface)
                                .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                                .libraryPressScale(onClick = { onLockedChange(!locked) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(if (locked) R.drawable.lock else R.drawable.lock_open),
                            contentDescription = null,
                            tint = if (locked) LibraryTokens.MutedText else LibraryTokens.WarmIvory,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                Box(
                    modifier =
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(LibraryTokens.SubtleSurface)
                            .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                            .libraryPressScale(onClick = { onGridViewChange(!isGridView) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = if (isGridView) R.drawable.queue_music else R.drawable.album),
                        contentDescription = stringResource(if (isGridView) R.string.list_view else R.string.grid_view),
                        tint = LibraryTokens.PrimaryText,
                        modifier = Modifier.size(15.dp),
                    )
                }

                Box(
                    modifier =
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(LibraryTokens.WarmIvory)
                            .libraryPressScale(onClick = onCreatePlaylistClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.add),
                        contentDescription = stringResource(R.string.create_playlist),
                        tint = LibraryTokens.DeepInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        val playlistTagFilterContent = filterContent
        if (playlistTagFilterContent != null) {
            playlistTagFilterContent()
        }
    }
}

@Composable
fun PlaylistsControlRow(
    sortType: PlaylistSortType,
    sortDescending: Boolean,
    isGridView: Boolean,
    locked: Boolean,
    showHidden: Boolean,
    onSortTypeChange: (PlaylistSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    onLockedChange: (Boolean) -> Unit,
    onGridViewChange: (Boolean) -> Unit,
    onShowHiddenChange: (Boolean) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    modifier: Modifier = Modifier,
    filterContent: (@Composable () -> Unit)? = null,
) = ControlRow(
    sortType = sortType,
    sortDescending = sortDescending,
    isGridView = isGridView,
    locked = locked,
    showHidden = showHidden,
    onSortTypeChange = onSortTypeChange,
    onSortDescendingChange = onSortDescendingChange,
    onLockedChange = onLockedChange,
    onGridViewChange = onGridViewChange,
    onShowHiddenChange = onShowHiddenChange,
    onCreatePlaylistClick = onCreatePlaylistClick,
    modifier = modifier,
    filterContent = filterContent,
)

fun mergeVisiblePlaylistOrder(
    currentOrder: List<Playlist>,
    visibleOrder: List<Playlist>,
): List<Playlist> {
    if (visibleOrder.isEmpty()) return currentOrder

    val visibleIds = visibleOrder.mapTo(HashSet(visibleOrder.size)) { playlist -> playlist.id }
    val reorderedVisible = visibleOrder.iterator()
    return currentOrder.map { playlist ->
        if (playlist.id in visibleIds) {
            reorderedVisible.next()
        } else {
            playlist
        }
    }
}

fun openPlaylist(
    navController: NavController,
    playlist: Playlist,
) {
    if (!playlist.playlist.isEditable && playlist.playlist.browseId?.startsWith("VL") == true && (playlist.songCount == 0 || playlist.playlist.remoteSongCount == 0)) {
        navController.navigate("online_playlist/${playlist.playlist.browseId}")
    } else if (playlist.playlist.spotifyId != null && playlist.songCount == 0) {
        navController.navigate("spotify_playlist/${playlist.playlist.spotifyId}")
    } else {
        navController.navigate("local_playlist/${playlist.id}")
    }
}

@Composable
fun triggerPlaylistMenu(
    playlist: Playlist,
    coroutineScope: CoroutineScope,
    menuState: MenuState,
) {
    if (playlist.playlist.isEditable || playlist.songCount != 0) {
        PlaylistMenu(
            playlist = playlist,
            coroutineScope = coroutineScope,
            onDismiss = menuState::dismiss,
        )
    } else {
        playlist.playlist.browseId?.let { browseId ->
            YouTubePlaylistMenu(
                playlist =
                    PlaylistItem(
                        id = browseId,
                        title = playlist.playlist.name,
                        author = null,
                        songCountText = null,
                        thumbnail = playlist.thumbnails.getOrNull(0) ?: "",
                        playEndpoint =
                            WatchEndpoint(
                                playlistId = browseId,
                                params = playlist.playlist.playEndpointParams,
                            ),
                        shuffleEndpoint =
                            WatchEndpoint(
                                playlistId = browseId,
                                params = playlist.playlist.shuffleEndpointParams,
                            ),
                        radioEndpoint =
                            WatchEndpoint(
                                playlistId = "RDAMPL$browseId",
                                params = playlist.playlist.radioEndpointParams,
                            ),
                        isEditable = false,
                    ),
                coroutineScope = coroutineScope,
                onDismiss = menuState::dismiss,
            )
        }
    }
}

@Composable
fun rememberArtworkGradient(
    thumbnailUrl: String?,
    fallbackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
): List<Color> {
    val context = LocalContext.current
    var colors by remember(thumbnailUrl) { mutableStateOf(listOf(fallbackColor, fallbackColor.copy(alpha = 0.5f))) }

    LaunchedEffect(thumbnailUrl) {
        if (thumbnailUrl == null) return@LaunchedEffect
        val request =
            ImageRequest
                .Builder(context)
                .data(thumbnailUrl)
                .size(PlayerColorExtractor.Config.IMAGE_SIZE, PlayerColorExtractor.Config.IMAGE_SIZE)
                .allowHardware(false)
                .build()

        val result =
            runCatching {
                context.imageLoader.execute(request)
            }.getOrNull()

        if (result != null) {
            val bitmap = result.image?.toBitmap()
            if (bitmap != null) {
                val palette =
                    withContext(Dispatchers.Default) {
                        Palette
                            .from(bitmap)
                            .maximumColorCount(PlayerColorExtractor.Config.MAX_COLOR_COUNT)
                            .resizeBitmapArea(PlayerColorExtractor.Config.BITMAP_AREA)
                            .generate()
                    }

                val extractedColors =
                    PlayerColorExtractor.extractGradientColors(
                        palette = palette,
                        fallbackColor = fallbackColor.toArgb(),
                    )
                if (extractedColors.size >= 2) {
                    colors = extractedColors
                } else if (extractedColors.isNotEmpty()) {
                    colors = listOf(extractedColors[0], extractedColors[0].copy(alpha = 0.5f))
                }
            }
        }
    }
    return colors
}

@Composable
fun rememberArtworkCardColor(
    thumbnailUrl: String?,
    fallbackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
): Color {
    val gradientColors =
        rememberArtworkGradient(
            thumbnailUrl = thumbnailUrl,
            fallbackColor = fallbackColor,
        )
    val surfaceColor = MaterialTheme.colorScheme.surface
    val useDarkTheme = remember(surfaceColor) { ColorUtils.calculateLuminance(surfaceColor.toArgb()) < 0.5 }
    val pureBlack by rememberPreference(PureBlackKey, defaultValue = false)

    return remember(gradientColors, useDarkTheme, pureBlack) {
        val baseColor = gradientColors.firstOrNull() ?: fallbackColor
        val baseArgb = baseColor.toArgb()
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(baseArgb, hsv)
        val hue = hsv[0]

        if (useDarkTheme) {
            // Issue 6/3 fix: increased brightness for visibility in pure black mode
            val s = (hsv[1] * 0.45f).coerceIn(0.06f, 0.20f)
            val v = if (pureBlack) 0.18f else 0.12f
            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, s, v)))
        } else {
            val s = (hsv[1] * 0.30f).coerceIn(0.03f, 0.12f)
            val v = 0.95f
            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, s, v)))
        }
    }
}

@Composable
fun PlaylistListCard(
    playlist: Playlist,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    position: OzoneSegmentPosition = OzoneSegmentPosition.Single,
    showDivider: Boolean = true,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
) {
    val hiddenAlpha = if (playlist.playlist.isHidden) 0.45f else 1f
    val coverShape = RoundedCornerShape(12.dp)
    val coverUrl = remember(playlist.thumbnails) {
        playlist.thumbnails.firstOrNull()?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = hiddenAlpha },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .libraryPressScale(onClick = onClick)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(coverShape)
                        .background(LibraryTokens.SubtleSurface)
                        .border(1.dp, LibraryTokens.HairlineRim, coverShape),
            ) {
                if (coverUrl != null) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(id = R.drawable.queue_music),
                        contentDescription = null,
                        tint = LibraryTokens.MutedText.copy(alpha = 0.6f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = playlist.playlist.name,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LibraryTokens.PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val source = playlist.playlist.playlistSource()
                val sourceLabel =
                    when (source) {
                        PlaylistSource.SPOTIFY -> " · Spotify"
                        PlaylistSource.YOUTUBE -> " · YouTube"
                        PlaylistSource.PERSONAL -> ""
                    }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${playlist.songCount} ${stringResource(R.string.tracks_label)}$sourceLabel",
                        fontSize = 12.5.sp,
                        color = LibraryTokens.MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    if (playlist.playlist.isHidden) {
                        Icon(
                            painter = painterResource(id = R.drawable.visibility_off),
                            contentDescription = stringResource(R.string.hide_playlist),
                            modifier = Modifier.size(12.dp),
                            tint = LibraryTokens.MutedText.copy(alpha = 0.6f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Quiet frosted play circle
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .libraryPressScale(onClick = onPlay, pressedScale = 0.90f),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.play),
                    contentDescription = stringResource(R.string.play),
                    tint = LibraryTokens.WarmIvory,
                    modifier = Modifier.size(16.dp),
                )
            }

            IconButton(
                onClick = onMenuClick,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.more_vert),
                    contentDescription = stringResource(R.string.options_label),
                    tint = LibraryTokens.MutedText,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (showDragHandle) {
                Box(
                    modifier = dragHandleModifier.size(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.drag_handle),
                        contentDescription = null,
                        tint = LibraryTokens.MutedText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = Color.White.copy(alpha = 0.05f),
                modifier = Modifier.padding(start = 86.dp, end = 16.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistGridCard(
    playlist: Playlist,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hiddenAlpha = if (playlist.playlist.isHidden) 0.45f else 1f
    val coverShape = RoundedCornerShape(16.dp)
    val coverUrl = remember(playlist.thumbnails) {
        playlist.thumbnails.firstOrNull()?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = hiddenAlpha }
                .libraryPressScale(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(coverShape)
                    .background(LibraryTokens.SubtleSurface)
                    .border(1.dp, LibraryTokens.HairlineRim, coverShape),
        ) {
            if (coverUrl != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.queue_music),
                    contentDescription = null,
                    tint = LibraryTokens.MutedText.copy(alpha = 0.6f),
                    modifier = Modifier.size(36.dp),
                )
            }

            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(LibraryTokens.WarmIvory)
                        .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.play),
                    contentDescription = stringResource(R.string.play),
                    tint = LibraryTokens.DeepInk,
                    modifier = Modifier.size(16.dp),
                )
            }

            if (playlist.playlist.isHidden) {
                Icon(
                    painter = painterResource(id = R.drawable.visibility_off),
                    contentDescription = stringResource(R.string.hide_playlist),
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(16.dp),
                    tint = LibraryTokens.PrimaryText.copy(alpha = 0.7f),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = playlist.playlist.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = LibraryTokens.PrimaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${playlist.songCount} ${stringResource(R.string.tracks_label)}",
            fontSize = 12.sp,
            color = LibraryTokens.MutedText,
            maxLines = 1,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}
