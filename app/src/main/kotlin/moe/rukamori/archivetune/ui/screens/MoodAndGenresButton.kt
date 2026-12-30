package moe.rukamori.archivetune.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint
import moe.rukamori.archivetune.lowdata.LowDataManager
import moe.rukamori.archivetune.ui.utils.resize
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import kotlin.math.abs

private val MoodJewelPalette: List<Pair<Color, Color>> = listOf(
    Color(0xFF1F3F66) to Color(0xFF132842), // Chill
    Color(0xFF6B4416) to Color(0xFF42290D), // Commute
    Color(0xFF6E3313) to Color(0xFF461E0B), // Energize
    Color(0xFF1A4D3A) to Color(0xFF103024), // Feel good
    Color(0xFF2B3340) to Color(0xFF1B2029), // Focus
    Color(0xFF1B4254) to Color(0xFF102A36), // Gaming
    Color(0xFF61203B) to Color(0xFF3E1225), // Party
    Color(0xFF5E1D27) to Color(0xFF3B1018), // Romance
    Color(0xFF262E3F) to Color(0xFF171D29), // Sad
    Color(0xFF282452) to Color(0xFF181634), // Sleep
    Color(0xFF5A2E1A) to Color(0xFF381C0F), // Workout
)

internal fun resolveMoodJewelGradient(title: String): Pair<Color, Color> {
    val key = title.trim().lowercase()
    return when {
        key.contains("chill") -> MoodJewelPalette[0]
        key.contains("commute") -> MoodJewelPalette[1]
        key.contains("energiz") || key.contains("pump") -> MoodJewelPalette[2]
        key.contains("feel good") || key.contains("happy") -> MoodJewelPalette[3]
        key.contains("focus") || key.contains("study") -> MoodJewelPalette[4]
        key.contains("gaming") || key.contains("game") -> MoodJewelPalette[5]
        key.contains("party") || key.contains("dance") -> MoodJewelPalette[6]
        key.contains("romanc") || key.contains("love") -> MoodJewelPalette[7]
        key.contains("sad") || key.contains("heartbreak") -> MoodJewelPalette[8]
        key.contains("sleep") || key.contains("ambient") -> MoodJewelPalette[9]
        key.contains("workout") || key.contains("gym") || key.contains("fitness") -> MoodJewelPalette[10]
        else -> {
            val hash = abs(key.hashCode())
            MoodJewelPalette[hash % MoodJewelPalette.size]
        }
    }
}

@Composable
fun MoodAndGenresButton(
    title: String,
    stripeColor: Long,
    endpoint: BrowseEndpoint? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    entranceIndex: Int = -1,
    animateEntrance: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val (cardStart, cardEnd) = remember(title, stripeColor) {
        resolveMoodJewelGradient(title)
    }
    val artworkUrl = rememberMoodAndGenresArtworkUrl(endpoint)
    val artworkModel = rememberMoodAndGenresArtworkModel(endpoint = endpoint, artworkUrl = artworkUrl)

    val cardBrush = remember(cardStart, cardEnd) {
        Brush.linearGradient(
            colors = listOf(cardStart, cardEnd),
            start = Offset.Zero,
            end = Offset(620f, 380f),
        )
    }
    val sleevePlaceholderBrush = remember(cardStart, cardEnd) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.16f),
                cardEnd.copy(alpha = 0.72f),
            ),
            start = Offset.Zero,
            end = Offset(240f, 240f),
        )
    }
    val titleScrimBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.22f),
                Color.Transparent,
            ),
        )
    }

    val pressSpring = remember {
        spring<Float>(dampingRatio = 0.65f, stiffness = 450f)
    }
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = pressSpring,
        label = "MoodCardPressScale",
    )
    val artworkTilt by animateFloatAsState(
        targetValue = if (isPressed) 15f else 23f,
        animationSpec = pressSpring,
        label = "MoodCardArtworkTilt",
    )
    val artworkOffsetX by animateDpAsState(
        targetValue = if (isPressed) 8.dp else 12.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 450f),
        label = "MoodCardArtworkOffsetX",
    )
    val artworkOffsetY by animateDpAsState(
        targetValue = if (isPressed) 7.dp else 10.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 450f),
        label = "MoodCardArtworkOffsetY",
    )

    // One-shot staggered entrance cascade across the first 8 visible tiles.
    val density = LocalDensity.current
    val shouldAnimate = animateEntrance && entranceIndex in 0 until 8
    val initialTravelPx = remember(density) { with(density) { 14.dp.toPx() } }
    var hasEntered by remember(title, endpoint) { mutableStateOf(!shouldAnimate) }
    val entranceAlpha = remember(title, endpoint) { Animatable(if (shouldAnimate) 0f else 1f) }
    val entranceOffsetY = remember(title, endpoint) { Animatable(if (shouldAnimate) initialTravelPx else 0f) }

    LaunchedEffect(shouldAnimate, entranceIndex) {
        if (!shouldAnimate || hasEntered) return@LaunchedEffect
        hasEntered = true
        val delayMs = entranceIndex * 24L
        if (delayMs > 0L) delay(delayMs)
        launch {
            entranceAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
        }
        launch {
            entranceOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        }
    }

    Box(
        modifier = modifier
            .height(MoodAndGenresButtonHeight)
            .graphicsLayer {
                alpha = entranceAlpha.value
                translationY = entranceOffsetY.value
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(MoodAndGenresButtonShape)
            .background(cardBrush)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.12f),
                shape = MoodAndGenresButtonShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    runCatching {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }.getOrElse {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onClick()
                },
            ),
    ) {
        // Subtle translucent backing sleeve for physical depth.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = artworkOffsetX - 6.dp, y = artworkOffsetY + 2.dp)
                .size(MoodAndGenresCoverSize - 6.dp)
                .graphicsLayer { rotationZ = 10f }
                .clip(MoodAndGenresCoverShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(
                    width = 0.5.dp,
                    color = Color.White.copy(alpha = 0.10f),
                    shape = MoodAndGenresCoverShape,
                ),
        )

        // Iconic Spotify-style tilted corner-bleed artwork.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = artworkOffsetX, y = artworkOffsetY)
                .size(MoodAndGenresCoverSize)
                .graphicsLayer { rotationZ = artworkTilt }
                .shadow(
                    elevation = 10.dp,
                    shape = MoodAndGenresCoverShape,
                    clip = false,
                )
                .clip(MoodAndGenresCoverShape)
                .background(sleevePlaceholderBrush)
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = 0.20f),
                    shape = MoodAndGenresCoverShape,
                ),
        ) {
            if (artworkModel != null) {
                AsyncImage(
                    model = artworkModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Light left-side legibility scrim behind title.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(titleScrimBrush),
        )

        Text(
            text = title,
            color = Color(0xFFF5F4F2),
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
            letterSpacing = (-0.25).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 14.dp, start = 14.dp, end = 64.dp),
        )
    }
}

internal fun getCachedMoodAndGenresArtworkUrl(endpoint: BrowseEndpoint?): String? {
    endpoint ?: return null
    val cacheKey = buildMoodAndGenresArtworkCacheKey(endpoint)
    return moodAndGenresArtworkCache[cacheKey]
}

@Composable
private fun rememberMoodAndGenresArtworkUrl(endpoint: BrowseEndpoint?): String? {
    endpoint ?: return null

    val cacheKey = buildMoodAndGenresArtworkCacheKey(endpoint)
    val cachedArtwork = moodAndGenresArtworkCache[cacheKey]
    val artworkUrl by produceState(initialValue = cachedArtwork, key1 = cacheKey) {
        if (!value.isNullOrBlank()) return@produceState

        val resolvedArtwork =
            withContext(Dispatchers.IO) {
                YouTube.browse(endpoint.browseId, endpoint.params).getOrNull()?.thumbnail
            }

        if (!resolvedArtwork.isNullOrBlank()) {
            moodAndGenresArtworkCache[cacheKey] = resolvedArtwork
            value = resolvedArtwork
        }
    }

    return artworkUrl
}

@Composable
private fun rememberMoodAndGenresArtworkModel(
    endpoint: BrowseEndpoint?,
    artworkUrl: String?,
): ImageRequest? {
    if (artworkUrl.isNullOrBlank()) return null

    val context = LocalContext.current
    val isLowData = LowDataManager.isLowDataModeActive.value
    val normalizedUrl = remember(artworkUrl, isLowData) {
        if (isLowData) artworkUrl.resize(150, 150) else artworkUrl.resolveHighResArtworkUrl(targetPx = 544)
    }
    val requestSizePx = with(LocalDensity.current) {
        if (isLowData) 150 else MoodAndGenresArtworkRequestSize.roundToPx().coerceAtMost(544)
    }
    val cacheKey = remember(endpoint, normalizedUrl) {
        endpoint?.let(::buildMoodAndGenresArtworkCacheKey) ?: normalizedUrl
    }

    return remember(context, normalizedUrl, cacheKey, requestSizePx) {
        ImageRequest
            .Builder(context)
            .data(normalizedUrl)
            .memoryCacheKey("mood_and_genres:$cacheKey:$requestSizePx")
            .diskCacheKey("mood_and_genres:$cacheKey")
            .diskCachePolicy(CachePolicy.ENABLED)
            .size(requestSizePx, requestSizePx)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .allowHardware(true)
            .crossfade(true)
            .build()
    }
}

private fun buildMoodAndGenresArtworkCacheKey(endpoint: BrowseEndpoint): String =
    "${endpoint.browseId}:${endpoint.params.orEmpty()}"

private val moodAndGenresArtworkCache = mutableStateMapOf<String, String>()
