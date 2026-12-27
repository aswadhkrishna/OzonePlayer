/*
 * Ozone Player (2026)
 * Adapted from Mochy Music (GPL-3.0)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.carousel

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import coil3.request.crossfade
import moe.rukamori.archivetune.R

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
    val imageRequest = remember(item.thumbnailUrl, context) {
        ImageRequest.Builder(context)
            .data(item.thumbnailUrl)
            .crossfade(true)
            .build()
    }
    val cardShape = RoundedCornerShape(24.dp)

    HeroPageWipe(
        pageOffset = pageOffset,
        curve = wipeCurve,
        blur = edgeBlur,
        modifier = modifier
            .padding(horizontal = 16.dp)
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, Color.White.copy(alpha = 0.10f), cardShape)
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
                modifier = Modifier.fillMaxSize(),
            )

            HeroScrims()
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
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            ) {
                val cleanedReason = remember(item.reasonLabel) {
                    item.reasonLabel
                        ?.replace("✨", "")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!isThisPlaying) {
                        Icon(
                            painter = painterResource(R.drawable.auto_awesome),
                            contentDescription = null,
                            tint = HeroCarouselTokens.ArtOverlayTextSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = when {
                            isThisPlaying -> stringResource(R.string.now_playing)
                            cleanedReason != null -> cleanedReason
                            else -> stringResource(R.string.for_you)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = HeroCarouselTokens.ArtOverlayTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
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
private fun BoxScope.HeroScrims() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val scrim = Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.52f to Color.Transparent,
                    0.74f to Color(0xFF060709).copy(alpha = 0.62f),
                    1.0f to Color(0xFF060709).copy(alpha = 0.92f),
                    startY = 0f,
                    endY = size.height,
                )
                onDrawBehind { drawRect(scrim) }
            },
    )
}
