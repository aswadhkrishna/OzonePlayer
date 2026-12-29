/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val AUTO_DRIFT_INTERVAL_MS = 4_200L
private const val AUTO_DRIFT_ANIM_MS = 750
private const val MANUAL_TOUCH_PAUSE_MS = 6_000L
private const val RIPPLE_CYCLE_MS = 4_800
private const val ARC_DROP_UNIT_DP = 26f

@Composable
internal fun AmbientVinylBackdrop(
    activeAccent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = OnboardingPalette.CanvasObsidian)
        val center = Offset(size.width * 0.5f, size.height * 0.40f)
        val radius = maxOf(size.width, size.height) * 0.72f
        drawRect(
            brush = Brush.radialGradient(
                0.0f to activeAccent.copy(alpha = 0.28f),
                0.45f to activeAccent.copy(alpha = 0.08f),
                1.0f to OnboardingPalette.CanvasObsidian,
                center = center,
                radius = radius,
            ),
        )
    }
}

@Composable
internal fun AcousticRippleRings(
    activeAccent: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "acousticRipples")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = RIPPLE_CYCLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripplePhase",
    )

    Canvas(modifier = modifier) {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val maxRadius = min(size.width, size.height) * 0.5f
        val ringCount = 3
        val strokePx = 0.75.dp.toPx()

        for (i in 0 until ringCount) {
            val localPhase = (phase + i.toFloat() / ringCount.toFloat()) % 1f
            val radius = maxRadius * (0.48f + 0.52f * localPhase)
            // Soft breathing wave between 0.04f and 0.12f alpha
            val breath = sin(localPhase * PI).toFloat().coerceIn(0f, 1f)
            val alpha = 0.04f + 0.08f * breath
            drawCircle(
                color = activeAccent.copy(alpha = alpha),
                radius = radius,
                center = center,
                style = Stroke(width = strokePx),
            )
        }
    }
}

@Composable
internal fun SpatialVinylArc(
    slots: List<VinylArcSlot>,
    activeAccent: Color,
    onActiveIndexChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = OnboardingPalette.AmbientAccents
    val deckCount = slots.size.coerceAtLeast(1)
    val initialVirtualPage = remember(deckCount) {
        val mid = Int.MAX_VALUE / 2
        val base = mid - (mid % deckCount)
        base + (4.coerceAtMost(deckCount - 1))
    }
    val pagerState = rememberPagerState(
        initialPage = initialVirtualPage,
        pageCount = { Int.MAX_VALUE },
    )
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val displayDensity = density.density
    val arcDropUnitPx = with(density) { ARC_DROP_UNIT_DP.dp.toPx() }
    val supportsRenderBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var lastUserTouchMs by remember { mutableLongStateOf(0L) }
    var wasDragging by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) {
                wasDragging = true
                lastUserTouchMs = SystemClock.uptimeMillis()
            } else if (wasDragging) {
                wasDragging = false
                lastUserTouchMs = SystemClock.uptimeMillis()
            }
        }
    }

    // Notify parent active accent index & emit tactile snap haptic on user flicks
    LaunchedEffect(pagerState, deckCount) {
        onActiveIndexChanged(pagerState.currentPage.mod(deckCount))
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { page ->
                onActiveIndexChanged(page.mod(deckCount))
                val isRecentTouch = (SystemClock.uptimeMillis() - lastUserTouchMs) < 900L
                if (pagerState.isScrollInProgress || isRecentTouch) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
    }

    // Calm auto-drift pausing 6s after any manual interaction
    LaunchedEffect(pagerState, deckCount) {
        while (true) {
            delay(AUTO_DRIFT_INTERVAL_MS)
            if (pagerState.isScrollInProgress) continue
            val elapsedSinceTouch = SystemClock.uptimeMillis() - lastUserTouchMs
            if (lastUserTouchMs > 0L && elapsedSinceTouch < MANUAL_TOUCH_PAUSE_MS) {
                delay((MANUAL_TOUCH_PAUSE_MS - elapsedSinceTouch).coerceAtLeast(250L))
                continue
            }
            if (!pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(
                    page = pagerState.currentPage + 1,
                    animationSpec = tween(
                        durationMillis = AUTO_DRIFT_ANIM_MS,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val centerCardSize = (maxWidth * 0.56f).coerceIn(204.dp, 218.dp)
        val horizontalPadding = ((maxWidth - centerCardSize) / 2f).coerceAtLeast(72.dp)
        val arcContainerHeight = centerCardSize + 68.dp

        AcousticRippleRings(
            activeAccent = activeAccent,
            modifier = Modifier.size(centerCardSize + 150.dp),
        )

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            pageSpacing = 4.dp,
            beyondViewportPageCount = 2,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(arcContainerHeight),
        ) { virtualPage ->
            val slotIndex = virtualPage.mod(deckCount)
            val slot = slots[slotIndex]
            val cardAccent = accents[slotIndex.mod(accents.size)]
            val pageOffset = (pagerState.currentPage - virtualPage) + pagerState.currentPageOffsetFraction
            // Invert sign so right neighbor is positive (+1f) and left neighbor is negative (-1f)
            val signedOffset = -pageOffset
            val transform = SpatialArcMath.computeTransform(signedOffset)

            VinylArcCard(
                slotIndex = slotIndex,
                accentColor = cardAccent,
                remoteArtworkUrl = slot.remoteArtworkUrl,
                modifier = Modifier
                    .size(centerCardSize)
                    .graphicsLayer {
                        cameraDistance = 14f * displayDensity
                        scaleX = transform.scale
                        scaleY = transform.scale
                        rotationY = transform.rotationYDeg
                        translationY = transform.verticalArcDropFraction * arcDropUnitPx
                        alpha = transform.alpha
                    }
                    .then(
                        if (supportsRenderBlur && transform.blurRadiusDp > 0.05f) {
                            Modifier.blur(transform.blurRadiusDp.dp)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

@Composable
private fun VinylArcCard(
    slotIndex: Int,
    accentColor: Color,
    remoteArtworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(26.dp)
    val context = LocalContext.current
    val deepTone = remember(accentColor) {
        lerp(accentColor, OnboardingPalette.CanvasObsidian, 0.72f)
    }
    val midTone = remember(accentColor) {
        lerp(accentColor, OnboardingPalette.CanvasObsidian, 0.36f)
    }
    val highlightTone = remember(accentColor) {
        lerp(accentColor, OnboardingPalette.WarmIvory, 0.32f)
    }
    val imageRequest = remember(remoteArtworkUrl, context) {
        if (!remoteArtworkUrl.isNullOrBlank()) {
            ImageRequest.Builder(context)
                .data(remoteArtworkUrl)
                .crossfade(450)
                .build()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = 18.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.42f),
                spotColor = accentColor.copy(alpha = 0.36f),
            )
            .clip(shape)
            .background(deepTone)
            .border(width = 1.dp, brush = OnboardingPalette.SpecularGlassRim, shape = shape),
    ) {
        // Frame 0 procedural editorial vinyl cover (100% offline-ready, zero APK bloat)
        ProceduralVinylCover(
            slotIndex = slotIndex,
            accentColor = accentColor,
            midTone = midTone,
            deepTone = deepTone,
            highlightTone = highlightTone,
            modifier = Modifier.fillMaxSize(),
        )

        // Live unauthenticated public chart artwork crossfades smoothly over the procedural canvas
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Refined top-edge vinyl sheen overlay for cohesive gallery lighting
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.14f),
                        0.18f to Color.White.copy(alpha = 0.03f),
                        0.45f to Color.Transparent,
                        1.0f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.24f),
                    ),
                ),
        )
    }
}

@Composable
private fun ProceduralVinylCover(
    slotIndex: Int,
    accentColor: Color,
    midTone: Color,
    deepTone: Color,
    highlightTone: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val angle = (slotIndex * 40f + 18f) * (PI / 180.0)
        val orbCenter = Offset(
            x = w * (0.5f + 0.22f * cos(angle).toFloat()),
            y = h * (0.44f + 0.18f * sin(angle).toFloat()),
        )

        // Layered editorial base wash
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(midTone, deepTone),
                start = Offset(0f, 0f),
                end = Offset(w, h),
            ),
        )

        // Soft tonal light orb unique per card index
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to highlightTone.copy(alpha = 0.56f),
                0.42f to accentColor.copy(alpha = 0.30f),
                1.0f to Color.Transparent,
                center = orbCenter,
                radius = w * 0.62f,
            ),
            center = orbCenter,
            radius = w * 0.62f,
        )

        // Concentric vinyl groove arcs
        val grooveCenter = Offset(w * 0.5f, h * 0.52f)
        val grooveStroke = 0.75.dp.toPx()
        for (i in 1..6) {
            val r = w * (0.14f + i * 0.072f)
            drawCircle(
                color = OnboardingPalette.WarmIvory.copy(alpha = if (i % 2 == 0) 0.09f else 0.045f),
                radius = r,
                center = grooveCenter,
                style = Stroke(width = grooveStroke),
            )
        }

        // Minimal vinyl spindle label ring
        drawCircle(
            color = OnboardingPalette.CanvasObsidian.copy(alpha = 0.55f),
            radius = w * 0.105f,
            center = grooveCenter,
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.75f),
            radius = w * 0.036f,
            center = grooveCenter,
        )

        // Delicate editorial inner frame
        val inset = 14.dp.toPx()
        drawRoundRect(
            color = OnboardingPalette.WarmIvory.copy(alpha = 0.10f),
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2f, h - inset * 2f),
            cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
            style = Stroke(width = 0.75.dp.toPx()),
        )
    }
}
