/*
 * Ozone Player (2026)
 * Awwwards-level editorial 5-cover fanned showcase card for "From the community".
 * Zero hardcoded pure black or neon purple accents; artwork-derived atmospheric depth.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import android.graphics.Bitmap
import android.os.Build
import androidx.collection.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.transformations
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.pages.HomePage
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import kotlin.math.abs

private val CommunityFanCardCornerRadius = 28.dp
private val CommunityFanCardHeight = 258.dp
private val CenterFanCoverSize = 150.dp
private val InnerFanCoverSize = 128.dp
private val OuterFanCoverSize = 108.dp

private val EditorialIvoryTitle = Color(0xFFF8F6F2)
private val EditorialIvoryMuted = Color(0xFFF8F6F2).copy(alpha = 0.76f)
private val EditorialPlayInk = Color(0xFF1A1816)

private val EditorialFallbackSwatches = listOf(
    Color(0xFF3A1822),
    Color(0xFF2B2219),
    Color(0xFF352314),
    Color(0xFF1B2B25),
    Color(0xFF2C2124),
    Color(0xFF331B2E),
    Color(0xFF1F2830),
    Color(0xFF2E2416),
)

private data class EditorialCardPalette(
    val topGlow: Color,
    val deepBase: Color,
    val cardAccent: Color,
)

private data class FanCoverSlots(
    val center: String?,
    val innerLeft: String?,
    val innerRight: String?,
    val outerLeft: String?,
    val outerRight: String?,
)

private object EditorialCardPaletteCache {
    private val cache = LruCache<String, EditorialCardPalette>(64)

    fun get(url: String): EditorialCardPalette? = cache.get(url)

    fun put(url: String, palette: EditorialCardPalette) {
        cache.put(url, palette)
    }
}

private fun buildEditorialPaletteFromRgb(
    rgb: Int,
    fallbackHueColor: Color,
): EditorialCardPalette {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(rgb, hsl)
    if (hsl[1] < 0.08f) {
        val fallbackHsl = FloatArray(3)
        ColorUtils.colorToHSL(fallbackHueColor.toArgb(), fallbackHsl)
        hsl[0] = fallbackHsl[0]
        hsl[1] = fallbackHsl[1]
    }
    val topLightness = hsl[2].coerceIn(0.18f, 0.30f)
    val topGlowHsl = floatArrayOf(
        hsl[0],
        hsl[1].coerceIn(0.36f, 0.62f),
        topLightness,
    )
    val deepBaseHsl = floatArrayOf(
        hsl[0],
        hsl[1].coerceIn(0.30f, 0.54f),
        (topLightness * 0.44f).coerceIn(0.08f, 0.13f),
    )
    val accentHsl = floatArrayOf(
        hsl[0],
        hsl[1].coerceIn(0.46f, 0.70f),
        0.58f,
    )
    return EditorialCardPalette(
        topGlow = Color(ColorUtils.HSLToColor(topGlowHsl)),
        deepBase = Color(ColorUtils.HSLToColor(deepBaseHsl)),
        cardAccent = Color(ColorUtils.HSLToColor(accentHsl)),
    )
}

private fun deterministicEditorialFallback(playlistId: String): EditorialCardPalette {
    val index = (playlistId.hashCode() and 0x7FFFFFFF) % EditorialFallbackSwatches.size
    val baseSwatch = EditorialFallbackSwatches[index]
    return buildEditorialPaletteFromRgb(
        rgb = baseSwatch.toArgb(),
        fallbackHueColor = baseSwatch,
    )
}

private fun extractCenterWeightedAverageRgb(bitmap: Bitmap): Int {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return EditorialFallbackSwatches[0].toArgb()
    val startX = (w * 0.2f).toInt()
    val endX = (w * 0.8f).toInt().coerceAtLeast(startX + 1)
    val startY = (h * 0.2f).toInt()
    val endY = (h * 0.8f).toInt().coerceAtLeast(startY + 1)
    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var count = 0L
    val stepX = ((endX - startX) / 8).coerceAtLeast(1)
    val stepY = ((endY - startY) / 8).coerceAtLeast(1)
    var y = startY
    while (y < endY) {
        var x = startX
        while (x < endX) {
            val pixel = bitmap.getPixel(x, y)
            sumR += android.graphics.Color.red(pixel)
            sumG += android.graphics.Color.green(pixel)
            sumB += android.graphics.Color.blue(pixel)
            count++
            x += stepX
        }
        y += stepY
    }
    if (count == 0L) return EditorialFallbackSwatches[0].toArgb()
    return android.graphics.Color.rgb(
        (sumR / count).toInt(),
        (sumG / count).toInt(),
        (sumB / count).toInt(),
    )
}

@Composable
private fun rememberEditorialCardPalette(
    playlistId: String,
    leadCoverUrl: String?,
): EditorialCardPalette {
    val context = LocalContext.current
    val fallbackPalette = remember(playlistId) { deterministicEditorialFallback(playlistId) }
    val resolvedUrl = remember(leadCoverUrl) {
        leadCoverUrl?.takeIf { it.isNotBlank() }?.resolveHighResArtworkUrl(targetPx = 544)
    }
    var targetPalette by remember(resolvedUrl, fallbackPalette) {
        mutableStateOf(resolvedUrl?.let(EditorialCardPaletteCache::get) ?: fallbackPalette)
    }

    LaunchedEffect(resolvedUrl, fallbackPalette) {
        val url = resolvedUrl ?: return@LaunchedEffect
        EditorialCardPaletteCache.get(url)?.let { cached ->
            targetPalette = cached
            return@LaunchedEffect
        }
        val bitmap =
            runCatching {
                context.imageLoader
                    .execute(
                        ImageRequest
                            .Builder(context)
                            .data(url)
                            .size(64, 64)
                            .precision(Precision.INEXACT)
                            .bitmapConfig(Bitmap.Config.ARGB_8888)
                            .allowHardware(false)
                            .build(),
                    ).image
                    ?.toBitmap()
            }.getOrNull() ?: return@LaunchedEffect

        val extracted =
            withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).maximumColorCount(12).generate()
                val swatchRgb =
                    palette.vibrantSwatch?.rgb
                        ?: palette.darkVibrantSwatch?.rgb
                        ?: palette.lightVibrantSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                        ?: extractCenterWeightedAverageRgb(bitmap)
                buildEditorialPaletteFromRgb(
                    rgb = swatchRgb,
                    fallbackHueColor = fallbackPalette.topGlow,
                )
            }
        EditorialCardPaletteCache.put(url, extracted)
        targetPalette = extracted
    }

    val topGlow by animateColorAsState(
        targetValue = targetPalette.topGlow,
        animationSpec = tween(durationMillis = 450),
        label = "EditorialCardTopGlow",
    )
    val deepBase by animateColorAsState(
        targetValue = targetPalette.deepBase,
        animationSpec = tween(durationMillis = 450),
        label = "EditorialCardDeepBase",
    )
    val cardAccent by animateColorAsState(
        targetValue = targetPalette.cardAccent,
        animationSpec = tween(durationMillis = 450),
        label = "EditorialCardAccent",
    )
    return EditorialCardPalette(
        topGlow = topGlow,
        deepBase = deepBase,
        cardAccent = cardAccent,
    )
}

/**
 * Awwwards-level editorial 5-cover showcase carousel for "From the community".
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
            contentPadding = PaddingValues(horizontal = 18.dp),
            pageSpacing = 12.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val card = cards[page]
            val songs = remember(card.itemIds, songsById) {
                card.itemIds.mapNotNull(songsById::get).take(6)
            }
            val actions = rememberFeaturedCardActions(
                card = card,
                songs = songs,
                mediaContext = mediaContext,
            )

            CommunityKineticFanCard(
                card = card,
                songs = songs,
                isFocused = pagerState.currentPage == page,
                pageOffsetProvider = {
                    ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                },
                actions = actions,
            )
        }

        if (cards.size > 1) {
            Spacer(modifier = Modifier.height(10.dp))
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
    isFocused: Boolean = true,
) {
    val haptics = rememberOzoneHaptics()
    val coverSlots = remember(card.thumbnail, songs) {
        val seenNormalized = mutableSetOf<String>()
        val rawPool = mutableListOf<String>()

        fun addUnique(rawUrl: String?) {
            val trimmed = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return
            val upgraded = trimmed.resolveHighResArtworkUrl(targetPx = 544)
            val dedupKey = upgraded.substringBefore('?')
            if (seenNormalized.add(dedupKey)) {
                rawPool.add(upgraded)
            }
        }

        card.thumbnail
            ?.takeIf { it.isNotBlank() && !it.contains("yt3.") }
            ?.let(::addUnique)
        songs.forEach { song ->
            addUnique(song.thumbnail)
        }
        if (rawPool.isEmpty()) {
            addUnique(card.thumbnail)
        }

        when {
            rawPool.size >= 5 -> FanCoverSlots(
                center = rawPool[0],
                innerLeft = rawPool[1],
                innerRight = rawPool[2],
                outerLeft = rawPool[3],
                outerRight = rawPool[4],
            )
            rawPool.size >= 3 -> FanCoverSlots(
                center = rawPool[0],
                innerLeft = rawPool[1],
                innerRight = rawPool[2],
                outerLeft = null,
                outerRight = null,
            )
            else -> FanCoverSlots(
                center = rawPool.firstOrNull(),
                innerLeft = null,
                innerRight = null,
                outerLeft = null,
                outerRight = null,
            )
        }
    }

    val paletteKey = remember(card.id, card.title) { card.id.ifBlank { card.title } }
    val cardPalette = rememberEditorialCardPalette(
        playlistId = paletteKey,
        leadCoverUrl = coverSlots.center,
    )
    val parsedSubtitle = remember(card.subtitle) {
        CommunityFanMath.parseEditorialSubtitle(card.subtitle)
    }
    val peekProgress by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f),
        label = "CommunityFanPeekProgress",
    )
    val cardShape = RoundedCornerShape(CommunityFanCardCornerRadius)
    val canBlurCanvas = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !coverSlots.center.isNullOrBlank()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CommunityFanCardHeight)
            .graphicsLayer {
                val pageOffset = pageOffsetProvider()
                val absOffset = abs(pageOffset).coerceIn(0f, 1f)
                val cardScale = lerp(1.0f, 0.96f, absOffset)
                scaleX = cardScale
                scaleY = cardScale
                alpha = lerp(1.0f, 0.85f, absOffset)
            }
            .clip(cardShape)
            .background(cardPalette.deepBase)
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
        // 1. Multi-layered atmospheric glass canvas (live blur on API 31+ FULL / cached FastBlurTransformation fallback)
        if (canBlurCanvas && moe.rukamori.archivetune.LocalVisualPerformanceMode.current == moe.rukamori.archivetune.VisualPerformanceMode.FULL) {
            AsyncImage(
                model = coverSlots.center,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = 26.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer { alpha = 0.62f },
            )
        } else if (!coverSlots.center.isNullOrBlank()) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val preBlurRequest = remember(coverSlots.center) {
                coil3.request.ImageRequest.Builder(ctx)
                    .data(coverSlots.center)
                    .size(200)
                    .transformations(moe.rukamori.archivetune.utils.FastBlurTransformation(radius = 16, sampling = 4f))
                    .build()
            }
            AsyncImage(
                model = preBlurRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.56f },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val baseAlpha = if (canBlurCanvas) 0.56f else 1.0f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                cardPalette.topGlow.copy(alpha = baseAlpha),
                                cardPalette.deepBase.copy(alpha = if (canBlurCanvas) 0.72f else 1.0f),
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        ),
                    )
                    // Radial spotlight glow directly behind the center cover
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cardPalette.cardAccent.copy(alpha = 0.34f),
                                cardPalette.topGlow.copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.44f),
                            radius = size.width * 0.58f,
                        ),
                    )
                    // Bottom-up cinematic scrim for razor-sharp typography on any artwork palette
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.42f to cardPalette.deepBase.copy(alpha = 0.12f),
                                0.74f to cardPalette.deepBase.copy(alpha = 0.68f),
                                1.0f to cardPalette.deepBase.copy(alpha = 0.90f),
                            ),
                        ),
                    )
                },
        )

        // 2. Sculptural enlarged 5-cover fanned stack (commands the card's visual center)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(178.dp)
                .align(Alignment.Center)
                .padding(bottom = 14.dp),
        ) {
            val outerShape = RoundedCornerShape(15.dp)
            val innerShape = RoundedCornerShape(17.dp)
            val centerShape = RoundedCornerShape(20.dp)

            if (coverSlots.outerLeft != null) {
                SideFanCoverTile(
                    url = coverSlots.outerLeft,
                    coverSize = OuterFanCoverSize,
                    shape = outerShape,
                    rimAlpha = 0.14f,
                    dimAlpha = 0.28f,
                    elevationDp = 8f,
                    direction = -1f,
                    isOuter = true,
                    peekProgress = peekProgress,
                    pageOffsetProvider = pageOffsetProvider,
                )
            }

            if (coverSlots.outerRight != null) {
                SideFanCoverTile(
                    url = coverSlots.outerRight,
                    coverSize = OuterFanCoverSize,
                    shape = outerShape,
                    rimAlpha = 0.14f,
                    dimAlpha = 0.28f,
                    elevationDp = 8f,
                    direction = 1f,
                    isOuter = true,
                    peekProgress = peekProgress,
                    pageOffsetProvider = pageOffsetProvider,
                )
            }

            if (coverSlots.innerLeft != null) {
                SideFanCoverTile(
                    url = coverSlots.innerLeft,
                    coverSize = InnerFanCoverSize,
                    shape = innerShape,
                    rimAlpha = 0.18f,
                    dimAlpha = 0.12f,
                    elevationDp = 12f,
                    direction = -1f,
                    isOuter = false,
                    peekProgress = peekProgress,
                    pageOffsetProvider = pageOffsetProvider,
                )
            }

            if (coverSlots.innerRight != null) {
                SideFanCoverTile(
                    url = coverSlots.innerRight,
                    coverSize = InnerFanCoverSize,
                    shape = innerShape,
                    rimAlpha = 0.18f,
                    dimAlpha = 0.12f,
                    elevationDp = 12f,
                    direction = 1f,
                    isOuter = false,
                    peekProgress = peekProgress,
                    pageOffsetProvider = pageOffsetProvider,
                )
            }

            FanCoverTile(
                url = coverSlots.center,
                coverSize = CenterFanCoverSize,
                shape = centerShape,
                rimAlpha = 0.28f,
                dimAlpha = 0f,
                elevationDp = 20f,
                modifier = Modifier.graphicsLayer {
                    val pageOffset = pageOffsetProvider()
                    val absOffset = abs(pageOffset).coerceIn(0f, 1f)
                    val progress = (peekProgress * (1f - absOffset * 0.85f)).coerceIn(0f, 1f)
                    translationX = pageOffset * -12.dp.toPx()
                    val centerScale = lerp(0.94f, 1.0f, progress)
                    scaleX = centerScale
                    scaleY = centerScale
                },
            )
        }

        // 3. Compact Top Editorial Bar (no dead buttons)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CommunityMicroGlassPill {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(cardPalette.cardAccent),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "COMMUNITY MIX",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.7.sp,
                    color = EditorialIvoryTitle,
                    maxLines = 1,
                )
            }

            parsedSubtitle.statPill?.let { stat ->
                CommunityMicroGlassPill {
                    Text(
                        text = stat,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EditorialIvoryTitle,
                        maxLines = 1,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }

        // 4. Anchored Editorial Bottom Overlay (snugly integrated below the fan)
        CompositionLocalProvider(LocalMarqueeEnabled provides false) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(start = 18.dp, end = 16.dp, bottom = 15.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = card.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = EditorialIvoryTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    parsedSubtitle.secondarySubtitle?.takeIf(String::isNotBlank)?.let { subtitle ->
                        Text(
                            text = subtitle,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = EditorialIvoryMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                LuminousGlassPlayButton(
                    accentGlow = cardPalette.cardAccent,
                    onClick = actions.onPlay,
                )
            }
        }

        // 5. Crisp 1.dp directional specular outer glass frame
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.White.copy(alpha = 0.04f),
                            Color.White.copy(alpha = 0.12f),
                        ),
                    ),
                    shape = cardShape,
                ),
        )
    }
}

@Composable
private fun CommunityMicroGlassPill(
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.12f), shape)
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = 0.18f),
                shape = shape,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        content = content,
    )
}

@Composable
private fun LuminousGlassPlayButton(
    accentGlow: Color,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 540f),
        label = "community_play_scale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isPressed) 6.dp else 14.dp,
                shape = CircleShape,
                ambientColor = accentGlow.copy(alpha = 0.45f),
                spotColor = accentGlow.copy(alpha = 0.60f),
            )
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f))
            .border(1.dp, Color.White.copy(alpha = 0.32f), CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(EditorialIvoryTitle),
        ) {
            Icon(
                painter = painterResource(R.drawable.play),
                contentDescription = null,
                tint = EditorialPlayInk,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SideFanCoverTile(
    url: String,
    coverSize: Dp,
    shape: RoundedCornerShape,
    rimAlpha: Float,
    dimAlpha: Float,
    elevationDp: Float,
    direction: Float,
    isOuter: Boolean,
    peekProgress: Float,
    pageOffsetProvider: () -> Float,
) {
    FanCoverTile(
        url = url,
        coverSize = coverSize,
        shape = shape,
        rimAlpha = rimAlpha,
        dimAlpha = dimAlpha,
        elevationDp = elevationDp,
        modifier = Modifier.graphicsLayer {
            val t = CommunityFanMath.computeSideCoverTransform(
                pageOffset = pageOffsetProvider(),
                direction = direction,
                isOuter = isOuter,
                peekProgress = peekProgress,
            )
            translationX = t.translationXDp.dp.toPx()
            translationY = t.translationYDp.dp.toPx()
            rotationZ = t.rotationDeg
            scaleX = t.scale
            scaleY = t.scale
            alpha = t.alpha
        },
    )
}

@Composable
private fun FanCoverTile(
    url: String?,
    coverSize: Dp,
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
                ambientColor = Color.Black.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.65f),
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
                .border(0.75.dp, Color.White.copy(alpha = rimAlpha), shape),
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
    val activeWidth = 20.dp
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
                Color.White.copy(alpha = 0.24f),
                EditorialIvoryTitle,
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
