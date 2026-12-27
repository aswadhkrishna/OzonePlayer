/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.pages.HomePage
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics

private val CommunityFanCardCornerRadius = 26.dp
private val CommunityFanCardHeight = 282.dp
private val CommunityFanStageHeight = 188.dp
private val CenterFanCoverSize = 134.dp
private val SideFanCoverSize = 106.dp

/**
 * Concept 2 — "Kinetic Folding Fan" carousel for "From the community" showcase cards.
 */
@Composable
internal fun CommunityKineticFanSection(
    section: HomePage.Section,
    mediaContext: HomeFeedMediaContext,
    modifier: Modifier = Modifier,
) {
    val cards = section.featuredCards
    if (cards.isEmpty()) return

    val songsById = remember(section.items) {
        section.items.filterIsInstance<SongItem>().associateBy(SongItem::id)
    }
    val pagerState = rememberPagerState(pageCount = { cards.size })

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 24.dp),
            pageSpacing = 14.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val card = cards[page]
            val songs = remember(card.itemIds, songsById) {
                card.itemIds.mapNotNull(songsById::get).take(3)
            }
            val actions = rememberFeaturedCardActions(
                card = card,
                songs = songs,
                mediaContext = mediaContext,
            )

            CommunityKineticFanCard(
                card = card,
                songs = songs,
                pageOffsetProvider = {
                    ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                },
                actions = actions,
            )
        }

        if (cards.size > 1) {
            Spacer(modifier = Modifier.height(12.dp))
            LiquidMorphingPagerIndicator(
                pageCount = cards.size,
                pagerState = pagerState,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CommunityKineticFanCard(
    card: HomePage.Section.FeaturedCard,
    songs: List<SongItem>,
    pageOffsetProvider: () -> Float,
    actions: FeaturedCardActions,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberOzoneHaptics()
    val coverUrls = remember(card.thumbnail, songs) {
        val rawPool = buildList {
            card.thumbnail
                ?.takeIf { it.isNotBlank() && !it.contains("yt3.") }
                ?.let(::add)
            songs.mapNotNull { it.thumbnail?.takeIf(String::isNotBlank) }.forEach { thumb ->
                if (!contains(thumb)) add(thumb)
            }
            if (isEmpty()) {
                card.thumbnail?.takeIf(String::isNotBlank)?.let(::add)
            }
        }
        val center = rawPool.getOrNull(0)
        val left = rawPool.getOrNull(1) ?: center
        val right = rawPool.getOrNull(2) ?: rawPool.getOrNull(1) ?: center
        Triple(left, center, right)
    }

    val centerTint by rememberMutedArtworkTint(coverUrls.second)
    val cardShape = RoundedCornerShape(CommunityFanCardCornerRadius)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CommunityFanCardHeight)
            .graphicsLayer {
                val pageOffset = pageOffsetProvider()
                val absOffset = abs(pageOffset)
                val cardScale = lerp(1.0f, 0.96f, absOffset)
                scaleX = cardScale
                scaleY = cardScale
                alpha = lerp(1.0f, 0.80f, absOffset)
            }
            .clip(cardShape)
            .background(EditorialOledSurface)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            centerTint.copy(alpha = 0.28f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.14f),
                        radius = size.width * 0.85f,
                    ),
                )
            }
            .border(1.dp, Color.White.copy(alpha = 0.10f), cardShape)
            .combinedClickable(
                onClick = {
                    haptics.click()
                    actions.onOpen()
                },
                onLongClick = {
                    haptics.longPress()
                    actions.onMore()
                },
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CommunityFanStageHeight)
                    .padding(top = 14.dp),
            ) {
                val sideShape = RoundedCornerShape(18.dp)
                val centerShape = RoundedCornerShape(20.dp)

                FanCoverTile(
                    url = coverUrls.first,
                    coverSize = SideFanCoverSize,
                    shape = sideShape,
                    rimAlpha = 0.12f,
                    dimAlpha = 0.22f,
                    elevationDp = 8f,
                    modifier = Modifier.graphicsLayer {
                        val pageOffset = pageOffsetProvider()
                        val spread = (1f - abs(pageOffset).coerceIn(0f, 1f))
                        val easedSpread = spread * spread * (3f - 2f * spread)
                        rotationZ = lerp(-2.5f, -12.5f, easedSpread) + (pageOffset * 4f)
                        translationX = lerp(-16.dp.toPx(), -66.dp.toPx(), easedSpread)
                        translationY = lerp(8.dp.toPx(), 12.dp.toPx(), easedSpread)
                        val sideScale = lerp(0.84f, 0.96f, easedSpread)
                        scaleX = sideScale
                        scaleY = sideScale
                    },
                )

                FanCoverTile(
                    url = coverUrls.third,
                    coverSize = SideFanCoverSize,
                    shape = sideShape,
                    rimAlpha = 0.12f,
                    dimAlpha = 0.22f,
                    elevationDp = 8f,
                    modifier = Modifier.graphicsLayer {
                        val pageOffset = pageOffsetProvider()
                        val spread = (1f - abs(pageOffset).coerceIn(0f, 1f))
                        val easedSpread = spread * spread * (3f - 2f * spread)
                        rotationZ = lerp(2.5f, 12.5f, easedSpread) + (pageOffset * 4f)
                        translationX = lerp(16.dp.toPx(), 66.dp.toPx(), easedSpread)
                        translationY = lerp(8.dp.toPx(), 12.dp.toPx(), easedSpread)
                        val sideScale = lerp(0.84f, 0.96f, easedSpread)
                        scaleX = sideScale
                        scaleY = sideScale
                    },
                )

                FanCoverTile(
                    url = coverUrls.second,
                    coverSize = CenterFanCoverSize,
                    shape = centerShape,
                    rimAlpha = 0.18f,
                    dimAlpha = 0f,
                    elevationDp = 16f,
                    modifier = Modifier.graphicsLayer {
                        val pageOffset = pageOffsetProvider()
                        val spread = (1f - abs(pageOffset).coerceIn(0f, 1f))
                        val easedSpread = spread * spread * (3f - 2f * spread)
                        translationX = pageOffset * -10.dp.toPx()
                        translationY = lerp(4.dp.toPx(), 0f, easedSpread)
                        val centerScale = lerp(0.92f, 1.0f, easedSpread)
                        scaleX = centerScale
                        scaleY = centerScale
                    },
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = card.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        color = EditorialPrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    card.subtitle?.takeIf(String::isNotBlank)?.let { subtitle ->
                        Text(
                            text = subtitle,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = EditorialSecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                WarmIvoryPlayButton(
                    buttonSize = 46.dp,
                    iconSize = 22.dp,
                    onClick = actions.onPlay,
                )
            }
        }
    }
}

@Composable
private fun FanCoverTile(
    url: String?,
    coverSize: androidx.compose.ui.unit.Dp,
    shape: RoundedCornerShape,
    rimAlpha: Float,
    dimAlpha: Float,
    elevationDp: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(coverSize)
            .shadow(
                elevation = elevationDp.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = Color.Black.copy(alpha = 0.75f),
            )
            .clip(shape)
            .background(Color(0xFF1A1D24)),
    ) {
        if (!url.isNullOrBlank()) {
            HdDiscoveryArtwork(
                url = url,
                sizeDp = coverSize,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.queue_music),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.40f),
                modifier = Modifier.size(coverSize * 0.34f),
            )
        }
        if (dimAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dimAlpha)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(1.dp, Color.White.copy(alpha = rimAlpha), shape),
        )
    }
}

@Composable
private fun LiquidMorphingPagerIndicator(
    pageCount: Int,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    val visibleCount = pageCount.coerceAtMost(8)
    val baseSize = 6.dp
    val activeWidth = 22.dp
    val gap = 6.dp
    val totalMaxWidth = activeWidth + (baseSize * (visibleCount - 1)) + (gap * (visibleCount - 1))

    Canvas(
        modifier = modifier
            .width(totalMaxWidth)
            .height(baseSize),
    ) {
        val basePx = baseSize.toPx()
        val activePx = activeWidth.toPx()
        val gapPx = gap.toPx()
        val mappedPagePos =
            if (pageCount <= visibleCount) {
                pagerState.currentPage + pagerState.currentPageOffsetFraction
            } else {
                val fraction = (pagerState.currentPage + pagerState.currentPageOffsetFraction) / (pageCount - 1).coerceAtLeast(1)
                fraction * (visibleCount - 1)
            }

        val widths = FloatArray(visibleCount) { idx ->
            val weight = (1f - abs(mappedPagePos - idx)).coerceIn(0f, 1f)
            lerp(basePx, activePx, weight)
        }
        val contentWidth = widths.sum() + gapPx * (visibleCount - 1)
        var cursorX = (size.width - contentWidth) * 0.5f

        for (i in 0 until visibleCount) {
            val weight = (1f - abs(mappedPagePos - i)).coerceIn(0f, 1f)
            val w = widths[i]
            val dotColor = lerpColor(
                Color.White.copy(alpha = 0.22f),
                WarmIvorySurface,
                weight,
            )
            drawRoundRect(
                color = dotColor,
                topLeft = Offset(cursorX, 0f),
                size = Size(w, basePx),
                cornerRadius = CornerRadius(basePx * 0.5f, basePx * 0.5f),
            )
            cursorX += w + gapPx
        }
    }
}
