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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import moe.rukamori.archivetune.constants.ArtistFilter
import moe.rukamori.archivetune.constants.ArtistSortType
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl

@Composable
fun SpotlightSection(
    topArtist: Artist?,
    totalArtistsCount: Int,
    onOpenTopArtist: () -> Unit,
    onPlayTopArtist: () -> Unit,
    onMenuTopArtist: () -> Unit,
    onFilterToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (topArtist == null) return

    val context = LocalContext.current
    val avatarUrl = remember(topArtist.artist.thumbnailUrl) {
        topArtist.artist.thumbnailUrl?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
    }
    var targetTint by remember(avatarUrl) { mutableStateOf(Color(0xFF21242E)) }

    LaunchedEffect(avatarUrl) {
        val url = avatarUrl ?: return@LaunchedEffect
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
                    ?: return@withContext Color(0xFF21242E)
                val hsl = FloatArray(3)
                ColorUtils.colorToHSL(rgb, hsl)
                if (hsl[1] < 0.08f) return@withContext Color(0xFF21242E)
                hsl[1] = hsl[1].coerceIn(0.28f, 0.50f)
                hsl[2] = hsl[2].coerceIn(0.16f, 0.24f)
                Color(ColorUtils.HSLToColor(hsl))
            }
    }

    val washTint by animateColorAsState(
        targetValue = targetTint,
        animationSpec = tween(420),
        label = "TopArtistWashTint",
    )
    val sleeveShape = RoundedCornerShape(22.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(sleeveShape)
            .background(LibraryTokens.SubtleSurface)
            .drawBehind {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(washTint.copy(alpha = 0.70f), LibraryTokens.SubtleSurface),
                    ),
                )
            }
            .border(1.dp, LibraryTokens.HairlineRim, sleeveShape)
            .libraryPressScale(onClick = onOpenTopArtist)
            .padding(horizontal = 14.dp),
    ) {
        ArtistAvatar(
            name = topArtist.artist.name,
            thumbnailUrl = avatarUrl,
            size = 56.dp,
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "TOP ARTIST",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = LibraryTokens.WarmIvory.copy(alpha = 0.62f),
                maxLines = 1,
            )
            Text(
                text = topArtist.artist.name,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = LibraryTokens.PrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${topArtist.songCount} ${stringResource(if (topArtist.songCount == 1) R.string.song_singular else R.string.songs)}",
                fontSize = 12.sp,
                color = LibraryTokens.MutedText,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(LibraryTokens.WarmIvory)
                .libraryPressScale(onClick = onPlayTopArtist, pressedScale = 0.90f),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.play),
                contentDescription = stringResource(R.string.play_all),
                tint = LibraryTokens.DeepInk,
                modifier = Modifier.size(18.dp),
            )
        }

        IconButton(
            onClick = onMenuTopArtist,
            modifier = Modifier.size(32.dp),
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

@Composable
private fun ArtistAvatar(
    name: String,
    thumbnailUrl: String?,
    size: Dp,
    borderAlpha: Float = 0.12f,
) {
    val monogram = remember(name) {
        name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF1A1D24))
            .border(1.dp, Color.White.copy(alpha = borderAlpha), CircleShape),
    ) {
        if (!thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = monogram,
                fontSize = (size.value * 0.36f).sp,
                fontWeight = FontWeight.SemiBold,
                color = LibraryTokens.WarmIvory.copy(alpha = 0.86f),
            )
        }
    }
}

@Composable
fun SortFilterBar(
    sortType: ArtistSortType,
    sortDescending: Boolean,
    filter: ArtistFilter,
    onSortTypeChange: (ArtistSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    onFilterToggle: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        var showSortMenu by remember { mutableStateOf(false) }
        val currentSortLabel =
            when (sortType) {
                ArtistSortType.CREATE_DATE ->
                    if (sortDescending) stringResource(R.string.newest_first) else stringResource(R.string.oldest_first)
                ArtistSortType.NAME ->
                    if (sortDescending) stringResource(R.string.sort_z_to_a) else stringResource(R.string.sort_a_to_z)
                ArtistSortType.SONG_COUNT ->
                    if (sortDescending) stringResource(R.string.most_tracks) else stringResource(R.string.least_tracks)
                ArtistSortType.PLAY_TIME -> stringResource(R.string.play_time)
            }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                    ArtistSortType.entries.forEach { type ->
                        val label =
                            when (type) {
                                ArtistSortType.CREATE_DATE -> stringResource(R.string.recently_added)
                                ArtistSortType.NAME -> stringResource(R.string.sort_a_to_z)
                                ArtistSortType.SONG_COUNT -> stringResource(R.string.tracks_count_label)
                                ArtistSortType.PLAY_TIME -> stringResource(R.string.play_time)
                            }
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                onSortTypeChange(type)
                                if (type == ArtistSortType.NAME) onSortDescendingChange(false)
                                showSortMenu = false
                            },
                        )
                    }
                }
            }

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

        val isLikedOnly = filter == ArtistFilter.LIKED
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(CircleShape)
                .background(if (isLikedOnly) LibraryTokens.WarmIvory else LibraryTokens.SubtleSurface)
                .border(1.dp, if (isLikedOnly) Color.Transparent else LibraryTokens.SubtleRim, CircleShape)
                .libraryPressScale(onClick = onFilterToggle)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isLikedOnly) stringResource(R.string.subscribed_only) else stringResource(R.string.all_artists_filter),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isLikedOnly) LibraryTokens.DeepInk else LibraryTokens.PrimaryText,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun ArtistGridCard(
    artistWrapper: Artist,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artist = artistWrapper.artist
    val avatarUrl = remember(artist.thumbnailUrl) {
        artist.thumbnailUrl?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .libraryPressScale(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        ArtistAvatar(
            name = artist.name,
            thumbnailUrl = avatarUrl,
            size = 92.dp,
            borderAlpha = 0.12f,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artist.name,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = LibraryTokens.PrimaryText,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun RecentArtistsRow(
    artists: List<Artist>,
    onArtistClick: (Artist) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(artists.take(8), key = { it.id }, contentType = { "recent_artist" }) { artistWrapper ->
            val artist = artistWrapper.artist
            val avatarUrl = remember(artist.thumbnailUrl) {
                artist.thumbnailUrl?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
            }
            Column(
                modifier = Modifier
                    .width(76.dp)
                    .libraryPressScale(onClick = { onArtistClick(artistWrapper) }),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ArtistAvatar(
                    name = artist.name,
                    thumbnailUrl = avatarUrl,
                    size = 64.dp,
                    borderAlpha = 0.12f,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = artist.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = LibraryTokens.PrimaryText,
                )
            }
        }
    }
}
