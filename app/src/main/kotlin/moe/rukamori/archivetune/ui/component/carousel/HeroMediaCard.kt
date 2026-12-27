/*
 * Ozone Player (2026)
 * Adapted from Mochy Music (GPL-3.0)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.carousel

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.lowdata.LowDataManager
import moe.rukamori.archivetune.ui.utils.resize
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HeroMediaCard(
    item: HeroItem,
    pageOffset: () -> Float,
    wipeCurve: () -> Float,
    isThisPlaying: Boolean,
    edgeBlur: Boolean,
    onPrimaryClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isLowData = LowDataManager.isLowDataModeActive.value
    val heroArtworkUrl = remember(item.thumbnailUrl, isLowData) {
        item.thumbnailUrl?.let { raw ->
            if (isLowData) raw.resize(544, 544) else raw.resolveHighResArtworkUrl(targetPx = 1080)
        }
    }
    var activeHeroUrl by remember(heroArtworkUrl) { mutableStateOf(heroArtworkUrl) }
    val imageRequest = remember(activeHeroUrl, isLowData, context) {
        ImageRequest.Builder(context)
            .data(activeHeroUrl)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .allowHardware(true)
            .apply {
                if (isLowData) size(544, 544) else size(1080, 1080)
            }
            .crossfade(true)
            .build()
    }
    val surfaceColor = MaterialTheme.colorScheme.surface

    HeroPageWipe(
        pageOffset = pageOffset,
        curve = wipeCurve,
        blur = edgeBlur,
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(
                onClick = onPrimaryClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .heroPageMediaDrift(pageOffset),
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                filterQuality = FilterQuality.High,
                onError = {
                    if (activeHeroUrl?.contains("hq720.jpg", ignoreCase = true) == true) {
                        activeHeroUrl = activeHeroUrl?.replace("hq720.jpg", "hqdefault.jpg", ignoreCase = true)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            HeroScrims(surfaceColor = surfaceColor)
        }

        Box(
            modifier = Modifier
                .matchParentSize()
                .heroPageTextDrift(pageOffset),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                val cleanedReason = remember(item.reasonLabel) {
                    item.reasonLabel
                        ?.replace("✨", "")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                }
                val isArtistAffinity = !isThisPlaying && (
                    !item.reasonArtistName.isNullOrBlank() ||
                        cleanedReason?.startsWith("Because you listen to", ignoreCase = true) == true
                    )

                if (isArtistAffinity) {
                    val artistName = remember(item.reasonArtistName, cleanedReason, item.artist) {
                        item.reasonArtistName
                            ?.takeIf { it.isNotBlank() }
                            ?: cleanedReason
                                ?.removePrefix("Because you listen to")
                                ?.trim()
                                ?.split(Regex("""(?i)[,;&/|]|\bfeat(?:uring)?\.?\b|\bft\.?\b"""))
                                ?.firstOrNull()
                                ?.trim()
                                ?.takeIf { it.isNotBlank() }
                            ?: item.artist.split(",").firstOrNull()?.trim().orEmpty()
                    }
                    val hasAvatar = !item.reasonArtistAvatarUrl.isNullOrBlank()
                    val resolvedAvatarUrl = remember(item.reasonArtistAvatarUrl, isLowData) {
                        item.reasonArtistAvatarUrl?.let { raw ->
                            if (isLowData) raw.resize(150, 150) else raw.resolveHighResArtworkUrl(targetPx = 544)
                        }
                    }
                    val avatarRequest = remember(resolvedAvatarUrl, isLowData, context) {
                        if (hasAvatar && !resolvedAvatarUrl.isNullOrBlank()) {
                            ImageRequest.Builder(context)
                                .data(resolvedAvatarUrl)
                                .size(if (isLowData) 128 else 256, if (isLowData) 128 else 256)
                                .precision(Precision.INEXACT)
                                .bitmapConfig(Bitmap.Config.ARGB_8888)
                                .allowHardware(true)
                                .crossfade(true)
                                .build()
                        } else {
                            null
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF060709).copy(alpha = 0.50f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        Text(
                            text = "Because you listen to",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFF5F3EE).copy(alpha = 0.90f),
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        if (avatarRequest != null) {
                            AsyncImage(
                                model = avatarRequest,
                                contentDescription = artistName,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.32f), CircleShape),
                            )
                        } else {
                            val initial = artistName.firstOrNull()?.uppercaseChar()?.toString() ?: "♪"
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f)),
                            ) {
                                Text(
                                    text = initial,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF5F3EE),
                                )
                            }
                        }
                    }
                } else {
                    val pillText = if (isThisPlaying) {
                        stringResource(R.string.now_playing)
                    } else {
                        cleanedReason ?: stringResource(R.string.for_you)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF060709).copy(alpha = 0.50f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = pillText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFF5F3EE).copy(alpha = 0.90f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Text(
                    text = item.title,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HeroCarouselTokens.ArtOverlayTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                )

                Text(
                    text = item.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = HeroCarouselTokens.ArtOverlayTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 14.dp),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(HeroCarouselTokens.ArtOverlayButtonSurface)
                        .combinedClickable(onClick = onPrimaryClick, onLongClick = onLongClick)
                        .padding(horizontal = 20.dp),
                ) {
                    Icon(
                        painter = painterResource(if (isThisPlaying) R.drawable.pause else R.drawable.play),
                        contentDescription = null,
                        tint = HeroCarouselTokens.ArtOverlayButtonContent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isThisPlaying) {
                            stringResource(R.string.widget_pause)
                        } else {
                            stringResource(R.string.play)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = HeroCarouselTokens.ArtOverlayButtonContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.HeroScrims(surfaceColor: Color) {
    val isDark = surfaceColor.luminance() < 0.5f
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val topScrimColor = Color(0xFF060709)
                val bottomMidColor = if (isDark) surfaceColor.copy(alpha = 0.68f) else Color(0xFF060709).copy(alpha = 0.68f)
                val scrim = Brush.verticalGradient(
                    0.0f to topScrimColor.copy(alpha = 0.50f),
                    0.09f to topScrimColor.copy(alpha = 0.16f),
                    HeroCarouselTokens.ScrimTopEnd to Color.Transparent,
                    HeroCarouselTokens.ScrimBottomStart to Color.Transparent,
                    0.78f to bottomMidColor,
                    HeroCarouselTokens.ScrimBottomEnd to surfaceColor,
                    startY = 0f,
                    endY = size.height,
                )
                onDrawBehind { drawRect(scrim) }
            },
    )
}
