/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl

private val LikedStripSurface = Color(0xFF121318)
private val VaultTileSurface = Color(0xFF101216)
private val LikedRoseWash = Color(0xFFE15B6C)
private val WarmIvoryColor = Color(0xFFF5F3EE)
private val DeepInkColor = Color(0xFF0B0C0E)
private val PrimaryInkColor = Color(0xFFF5F4F2)
private val MutedInkColor = Color(0xFF9A9FA9)

fun LazyListScope.shortcutsSection(
    likedSongsCount: Int,
    likedCoverUrls: List<String> = emptyList(),
    downloadedSongsCount: Int = 0,
    localSongsCount: Int = 0,
    onOpenLiked: () -> Unit,
    onPlayLiked: () -> Unit = onOpenLiked,
    onOpenDownloads: () -> Unit,
    onOpenCache: () -> Unit,
    onOpenLocal: () -> Unit,
) {
    item(key = "shortcuts_grid") {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .staggeredLibraryReveal(index = 0, key = "overview_shortcuts"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LikedSongsSignatureStrip(
                likedSongsCount = likedSongsCount,
                coverUrls = likedCoverUrls,
                onOpen = onOpenLiked,
                onPlay = onPlayLiked,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val offlineSubtitle =
                    if (downloadedSongsCount > 0) {
                        "$downloadedSongsCount saved"
                    } else {
                        stringResource(R.string.downloaded_desc)
                    }
                CompactVaultTile(
                    title = stringResource(R.string.offline_shortcut),
                    subtitle = offlineSubtitle,
                    iconRes = R.drawable.offline,
                    onClick = onOpenDownloads,
                    modifier =
                        Modifier
                            .weight(1f)
                            .staggeredLibraryReveal(index = 1, key = "vault_offline"),
                )

                CompactVaultTile(
                    title = stringResource(R.string.cached),
                    subtitle = "Instant play",
                    iconRes = R.drawable.cached,
                    onClick = onOpenCache,
                    modifier =
                        Modifier
                            .weight(1f)
                            .staggeredLibraryReveal(index = 2, key = "vault_cached"),
                )

                val localSubtitle =
                    if (localSongsCount > 0) {
                        "$localSongsCount saved"
                    } else {
                        stringResource(R.string.on_device)
                    }
                CompactVaultTile(
                    title = "Local",
                    subtitle = localSubtitle,
                    iconRes = R.drawable.snippet_folder,
                    onClick = onOpenLocal,
                    modifier =
                        Modifier
                            .weight(1f)
                            .staggeredLibraryReveal(index = 3, key = "vault_local"),
                )
            }
        }
    }
}

@Composable
private fun LikedSongsSignatureStrip(
    likedSongsCount: Int,
    coverUrls: List<String>,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val haptics = rememberOzoneHaptics()
    val stripInteraction = remember { MutableInteractionSource() }
    val isStripPressed by stripInteraction.collectIsPressedAsState()
    val stripScale by animateFloatAsState(
        targetValue = if (isStripPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "LikedStripScale",
    )

    val playInteraction = remember { MutableInteractionSource() }
    val isPlayPressed by playInteraction.collectIsPressedAsState()
    val playScale by animateFloatAsState(
        targetValue = if (isPlayPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "LikedStripPlayScale",
    )

    val stripShape = RoundedCornerShape(22.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(76.dp)
                .graphicsLayer {
                    scaleX = stripScale
                    scaleY = stripScale
                }
                .clip(stripShape)
                .background(LikedStripSurface)
                .drawBehind {
                    drawRect(
                        brush =
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        LikedRoseWash.copy(alpha = 0.16f),
                                        Color.Transparent,
                                    ),
                                center = Offset(size.width * 0.12f, size.height * 0.5f),
                                radius = size.width * 0.55f,
                            ),
                    )
                }
                .border(1.dp, Color.White.copy(alpha = 0.10f), stripShape)
                .clickable(
                    interactionSource = stripInteraction,
                    indication = null,
                    onClick = {
                        haptics.click()
                        onOpen()
                    },
                )
                .padding(horizontal = 16.dp),
    ) {
        LikedCoverMiniStack(coverUrls = coverUrls, isPressed = isStripPressed)

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = stringResource(R.string.liked_songs),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInkColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$likedSongsCount ${stringResource(R.string.tracks_label)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MutedInkColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = playScale
                        scaleY = playScale
                    }
                    .clip(CircleShape)
                    .background(WarmIvoryColor)
                    .clickable(
                        interactionSource = playInteraction,
                        indication = null,
                        onClick = {
                            haptics.click()
                            onPlay()
                        },
                    ),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.play),
                contentDescription = stringResource(R.string.play),
                tint = DeepInkColor,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun LikedCoverMiniStack(
    coverUrls: List<String>,
    isPressed: Boolean,
) {
    val visibleUrls = remember(coverUrls) { coverUrls.take(3) }
    if (visibleUrls.isEmpty()) {
        val badgeShape = RoundedCornerShape(12.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(40.dp)
                    .clip(badgeShape)
                    .background(LikedRoseWash.copy(alpha = 0.16f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), badgeShape),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.favorite),
                contentDescription = null,
                tint = LikedRoseWash,
                modifier = Modifier.size(18.dp),
            )
        }
        return
    }

    val tileSize = 34.dp
    val fanSpread by animateFloatAsState(
        targetValue = if (isPressed) 1.38f else 1.0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "LikedCoverFanSpread",
    )
    val baseAngles = remember { floatArrayOf(-7f, 0f, 7f) }
    val tileShape = RoundedCornerShape(9.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.width(64.dp).height(44.dp),
    ) {
        visibleUrls.forEachIndexed { idx, rawUrl ->
            val slot = when (visibleUrls.size) {
                1 -> 1
                2 -> if (idx == 0) 0 else 2
                else -> idx
            }
            val targetAngle = baseAngles[slot] * fanSpread
            val offsetDp = (slot - 1) * 11f * fanSpread
            val modelUrl = remember(rawUrl) { rawUrl.resolveHighResArtworkUrl(targetPx = 256) }
            Box(
                modifier =
                    Modifier
                        .offset(x = offsetDp.dp)
                        .graphicsLayer {
                            rotationZ = targetAngle
                        }
                        .size(tileSize)
                        .clip(tileShape)
                        .background(LikedStripSurface)
                        .border(1.5.dp, LikedStripSurface, tileShape)
                        .padding(1.dp)
                        .clip(tileShape)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), tileShape),
            ) {
                AsyncImage(
                    model = modelUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun CompactVaultTile(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(18.dp)

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .heightIn(min = 82.dp)
                .clip(tileShape)
                .background(VaultTileSurface)
                .border(1.dp, LibraryTokens.SubtleRim, tileShape)
                .libraryPressScale(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = WarmIvoryColor.copy(alpha = 0.88f),
            modifier = Modifier.size(18.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInkColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MutedInkColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

fun LazyListScope.recentlyPlayedSection(
    recentSongs: List<Song>,
    onPlayRecent: (Song) -> Unit,
) {
    if (recentSongs.isNotEmpty()) {
        item(key = "recently_played") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredLibraryReveal(index = 2, key = "overview_recent"),
            ) {
                Text(
                    text = stringResource(R.string.recently_played),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    color = PrimaryInkColor,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(
                        items = recentSongs,
                        key = { _, song -> song.id },
                    ) { idx, song ->
                        RecentlyPlayedCoverCard(
                            song = song,
                            onClick = { onPlayRecent(song) },
                            modifier = Modifier.staggeredLibraryReveal(index = idx, key = "recent_${song.id}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentlyPlayedCoverCard(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val coverShape = RoundedCornerShape(16.dp)
    val artworkUrl = remember(song.song.thumbnailUrl) {
        song.song.thumbnailUrl?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
    }

    Column(
        modifier =
            modifier
                .width(124.dp)
                .libraryPressScale(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(124.dp)
                    .clip(coverShape)
                    .background(Color(0xFF14161C))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), coverShape),
        ) {
            if (artworkUrl != null) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.music_note),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = song.song.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = PrimaryInkColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = song.artists.joinToString(", ") { it.name },
            fontSize = 12.sp,
            color = MutedInkColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
