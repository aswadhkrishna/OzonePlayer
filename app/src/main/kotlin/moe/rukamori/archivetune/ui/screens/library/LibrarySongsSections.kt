/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.SongFilter
import moe.rukamori.archivetune.constants.SongSortType
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.ui.component.ItemThumbnail
import moe.rukamori.archivetune.ui.component.LibraryEmptyState
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import moe.rukamori.archivetune.utils.makeTimeString

@Composable
fun SongsFilterRow(
    filter: SongFilter,
    sortType: SongSortType,
    sortDescending: Boolean,
    onFilterChange: (SongFilter) -> Unit,
    onSortTypeChange: (SongSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "song_filter_liked") {
            SongSubFilterChip(
                label = stringResource(R.string.filter_liked),
                selected = filter == SongFilter.LIKED,
                onClick = { onFilterChange(SongFilter.LIKED) },
            )
        }
        item(key = "song_filter_downloaded") {
            SongSubFilterChip(
                label = stringResource(R.string.filter_downloaded),
                selected = filter == SongFilter.DOWNLOADED,
                onClick = { onFilterChange(SongFilter.DOWNLOADED) },
            )
        }
        item(key = "song_filter_all") {
            SongSubFilterChip(
                label = stringResource(R.string.all_songs),
                selected = filter == SongFilter.LIBRARY,
                onClick = { onFilterChange(SongFilter.LIBRARY) },
            )
        }
        item(key = "song_sort_menu") {
            var showSortMenu by remember { mutableStateOf(false) }
            val currentSortLabel = when (sortType) {
                SongSortType.CREATE_DATE ->
                    if (sortDescending) stringResource(R.string.newest_first) else stringResource(R.string.oldest_first)
                SongSortType.NAME ->
                    if (sortDescending) stringResource(R.string.sort_z_to_a) else stringResource(R.string.sort_a_to_z)
                SongSortType.ARTIST -> stringResource(R.string.sort_artist)
                SongSortType.PLAY_TIME -> stringResource(R.string.most_played_sort)
            }

            Box {
                Row(
                    modifier = Modifier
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
                    SongSortType.entries.forEach { type ->
                        val label = when (type) {
                            SongSortType.CREATE_DATE -> stringResource(R.string.recently_added)
                            SongSortType.NAME -> stringResource(R.string.sort_a_to_z)
                            SongSortType.ARTIST -> stringResource(R.string.sort_artist)
                            SongSortType.PLAY_TIME -> stringResource(R.string.most_played_sort)
                        }
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                onSortTypeChange(type)
                                if (type == SongSortType.NAME) onSortDescendingChange(false)
                                showSortMenu = false
                            },
                        )
                    }
                }
            }
        }
        item(key = "song_sort_direction") {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(LibraryTokens.SubtleSurface)
                    .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                    .libraryPressScale(onClick = { onSortDescendingChange(!sortDescending) }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        id = if (sortDescending) R.drawable.arrow_downward else R.drawable.arrow_upward,
                    ),
                    contentDescription = stringResource(
                        if (sortDescending) R.string.sort_descending else R.string.sort_ascending,
                    ),
                    tint = LibraryTokens.PrimaryText,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
fun SongsFilterRow(
    filter: SongFilter,
    sortType: SongSortType,
    sortDescending: Boolean,
    actions: LibrarySongsActions,
    modifier: Modifier = Modifier,
) = SongsFilterRow(
    filter = filter,
    sortType = sortType,
    sortDescending = sortDescending,
    onFilterChange = actions.onFilter,
    onSortTypeChange = actions.onSortType,
    onSortDescendingChange = actions.onSortDescending,
    modifier = modifier,
)

@Composable
fun SongsSpotlightCard(
    songCount: Int,
    totalDurationText: String,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverUrls: List<String> = emptyList(),
) {
    val context = LocalContext.current
    val leadUrl = remember(coverUrls) {
        coverUrls.firstOrNull()?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 256)
    }
    var targetTint by remember(leadUrl) { mutableStateOf(Color(0xFF1F2330)) }

    LaunchedEffect(leadUrl) {
        val url = leadUrl ?: return@LaunchedEffect
        val bitmap =
            runCatching {
                context.imageLoader
                    .execute(
                        ImageRequest.Builder(context)
                            .data(url)
                            .size(64, 64)
                            .precision(Precision.INEXACT)
                            .bitmapConfig(Bitmap.Config.ARGB_8888)
                            .allowHardware(false)
                            .build(),
                    ).image?.toBitmap()
            }.getOrNull() ?: return@LaunchedEffect

        targetTint =
            withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).maximumColorCount(8).generate()
                val rgb = palette.vibrantSwatch?.rgb
                    ?: palette.darkVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: return@withContext Color(0xFF1F2330)
                val hsl = FloatArray(3)
                ColorUtils.colorToHSL(rgb, hsl)
                if (hsl[1] < 0.08f) return@withContext Color(0xFF1F2330)
                hsl[1] = hsl[1].coerceIn(0.28f, 0.50f)
                hsl[2] = hsl[2].coerceIn(0.14f, 0.22f)
                Color(ColorUtils.HSLToColor(hsl))
            }
    }

    val ambientTint by animateColorAsState(
        targetValue = targetTint,
        animationSpec = tween(420),
        label = "SongsCollectionTint",
    )
    val sleeveShape = RoundedCornerShape(20.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(74.dp)
            .clip(sleeveShape)
            .background(LibraryTokens.SubtleSurface)
            .drawBehind {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(ambientTint.copy(alpha = 0.65f), LibraryTokens.SubtleSurface),
                    ),
                )
            }
            .border(1.dp, LibraryTokens.HairlineRim, sleeveShape)
            .padding(horizontal = 14.dp),
    ) {
        // 3-cover mini-stack
        val visibleCovers = remember(coverUrls) { coverUrls.take(3) }
        if (visibleCovers.isEmpty()) {
            val badgeShape = RoundedCornerShape(10.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(badgeShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, LibraryTokens.HairlineRim, badgeShape),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.music_note),
                    contentDescription = null,
                    tint = LibraryTokens.WarmIvory,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            val tileSize = 32.dp
            val step = 12.dp
            val stackWidth = tileSize + step * (visibleCovers.size - 1)
            val tileShape = RoundedCornerShape(8.dp)
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.width(stackWidth).height(tileSize),
            ) {
                visibleCovers.forEachIndexed { idx, rawUrl ->
                    val rev = visibleCovers.lastIndex - idx
                    val model = remember(rawUrl) { rawUrl.resolveHighResArtworkUrl(targetPx = 256) }
                    AsyncImage(
                        model = model,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .offset(x = step * rev)
                            .size(tileSize)
                            .clip(tileShape)
                            .border(1.dp, LibraryTokens.SubtleSurface, tileShape),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.your_collection),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = LibraryTokens.PrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val songsCountText = "$songCount ${stringResource(if (songCount == 1) R.string.song_singular else R.string.songs)}"
            Text(
                text = if (totalDurationText.isNotEmpty()) "$songsCountText · $totalDurationText" else songsCountText,
                fontSize = 12.sp,
                color = LibraryTokens.MutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .height(34.dp)
                .clip(CircleShape)
                .background(LibraryTokens.WarmIvory)
                .libraryPressScale(onClick = onPlayClick, pressedScale = 0.92f)
                .padding(horizontal = 14.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.play),
                contentDescription = null,
                tint = LibraryTokens.DeepInk,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.play),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = LibraryTokens.DeepInk,
            )
        }
    }
}

@Composable
fun SongsSpotlightCard(
    uiState: LibrarySongsUiState,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverUrls: List<String> = emptyList(),
) = SongsSpotlightCard(
    songCount = uiState.count,
    totalDurationText = uiState.totalDurationText,
    onPlayClick = onPlayClick,
    modifier = modifier,
    coverUrls = coverUrls,
)

@Composable
fun SongsEmptySection(
    filter: SongFilter,
    modifier: Modifier = Modifier,
) {
    val filterNameRes = when (filter) {
        SongFilter.LIKED -> R.string.filter_liked
        SongFilter.DOWNLOADED -> R.string.filter_downloaded
        SongFilter.LIBRARY -> R.string.all_songs
    }
    LibraryEmptyState(
        iconRes = when (filter) {
            SongFilter.LIKED -> R.drawable.favorite
            SongFilter.DOWNLOADED -> R.drawable.offline
            SongFilter.LIBRARY -> R.drawable.music_note
        },
        title = stringResource(R.string.no_results_found),
        subtitle = stringResource(filterNameRes),
        modifier = modifier.padding(horizontal = 16.dp, vertical = 24.dp),
    )
}

@Composable
fun LazyItemScope.SongRow(
    song: Song,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateItem(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isActive) {
                        Modifier.background(LibraryTokens.WarmIvory.copy(alpha = 0.06f))
                    } else {
                        Modifier
                    },
                )
                .libraryPressScale(
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ItemThumbnail(
                thumbnailUrl = song.song.thumbnailUrl,
                isActive = isActive,
                isPlaying = isPlaying,
                shape = RoundedCornerShape(10.dp),
                placeholderIconRes = R.drawable.music_note,
                modifier = Modifier.size(50.dp),
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.song.title,
                    fontSize = 15.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isActive) LibraryTokens.WarmIvory else LibraryTokens.PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = song.artists.joinToString(", ") { it.name },
                    fontSize = 12.5.sp,
                    color = LibraryTokens.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isActive && isPlaying) {
                    Icon(
                        painter = painterResource(id = R.drawable.graphic_eq),
                        contentDescription = stringResource(R.string.playing_desc),
                        tint = LibraryTokens.WarmIvory,
                        modifier = Modifier.size(16.dp),
                    )
                }

                // Plain right-aligned tabular monospace duration on open OLED canvas (no pill box!)
                Text(
                    text = makeTimeString(song.song.duration * 1000L),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (isActive) {
                        LibraryTokens.WarmIvory.copy(alpha = 0.85f)
                    } else {
                        LibraryTokens.MutedText.copy(alpha = 0.75f)
                    },
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(start = 6.dp, end = 2.dp),
                )

                IconButton(
                    onClick = onMenuClick,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.more_vert),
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
                modifier = Modifier.padding(start = 78.dp, end = 16.dp),
            )
        }
    }
}

@Composable
fun SongSubFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bgColor = if (selected) LibraryTokens.WarmIvory else LibraryTokens.SubtleSurface
    val borderColor = if (selected) Color.Transparent else LibraryTokens.SubtleRim
    val textColor = if (selected) LibraryTokens.DeepInk else LibraryTokens.PrimaryText

    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .libraryPressScale(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}
