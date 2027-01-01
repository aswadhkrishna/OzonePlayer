/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

private val CinemaTileAccents: List<Color> = listOf(
    Color(0xFFD98A6C), // Warm Terracotta
    Color(0xFF9F3E32), // Deep Crimson
    Color(0xFFC98A3E), // Burnished Amber
    Color(0xFF3E6655), // Forest Pine
    Color(0xFF9E5366), // Dusty Rose
    Color(0xFF3C536E), // Midnight Slate
    Color(0xFFAD8244), // Ochre Sand
    Color(0xFF6B4863), // Smoked Plum
    Color(0xFF9B4B34), // Copper Rust
    Color(0xFF4D4945), // Monochrome Vinyl
    Color(0xFF7B5C49), // Aged Leather
    Color(0xFF365056), // Deep Petrol
)

@Composable
internal fun CinematicAlbumWall(
    artworkUrls: List<String>,
    modifier: Modifier = Modifier,
    isMotionPaused: Boolean = false,
    welcomeScrimAlpha: Float = 1f,
) {
    val density = LocalDensity.current
    val tileSizeDp = CinematicWallMath.TILE_SIZE_DP.dp
    val tileSpacingDp = CinematicWallMath.TILE_SPACING_DP.dp
    val tilePitchPx = with(density) { (tileSizeDp + tileSpacingDp).toPx() }

    // Continuous GPU clock driven by withFrameNanos; pauses cleanly when blurred on Step 2+
    // or in CINEMA_LITE / REDUCED_MOTION at a balanced diagonal composition offset.
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val freezeMotion = isMotionPaused || visualMode != moe.rukamori.archivetune.VisualPerformanceMode.FULL
    val elapsedSeconds = remember { mutableFloatStateOf(if (visualMode != moe.rukamori.archivetune.VisualPerformanceMode.FULL) 3.5f else 0f) }
    LaunchedEffect(freezeMotion) {
        if (freezeMotion) return@LaunchedEffect
        val startOffsetSec = elapsedSeconds.floatValue
        val startNanos = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { nowNanos ->
                elapsedSeconds.floatValue = startOffsetSec +
                    ((nowNanos - startNanos).coerceAtLeast(0L)) / 1_000_000_000f
            }
        }
    }

    // Subtle cinematic entrance: pull back 1.32 -> 1.24 and fade 0 -> 1 over 900ms
    val entranceScale = remember { Animatable(CinematicWallMath.WALL_ENTRANCE_SCALE) }
    val entranceAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch {
            entranceScale.animateTo(
                targetValue = CinematicWallMath.WALL_REST_SCALE,
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            )
        }
        launch {
            entranceAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(OnboardingPalette.CanvasObsidian)
            .clipToBounds(),
    ) {
        val tilesPerCycle = remember(maxWidth) {
            val needed = ceil(maxWidth.value / (CinematicWallMath.TILE_SIZE_DP + CinematicWallMath.TILE_SPACING_DP)).toInt() + 3
            maxOf(8, needed)
        }
        val cycleWidthPx = tilesPerCycle * tilePitchPx
        val totalRowWidthDp = (tileSizeDp + tileSpacingDp) * (tilesPerCycle * 3)
        val poolSize = if (artworkUrls.size >= CinematicWallMath.WALL_POOL_SIZE) {
            artworkUrls.size
        } else {
            CinematicWallMath.WALL_POOL_SIZE
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .wrapContentHeight(align = Alignment.CenterVertically, unbounded = true)
                .graphicsLayer {
                    rotationZ = CinematicWallMath.WALL_TILT_DEG
                    val s = entranceScale.value
                    scaleX = s
                    scaleY = s
                    alpha = entranceAlpha.value
                },
            verticalArrangement = Arrangement.spacedBy(tileSpacingDp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CinematicWallMath.rowSpecs.forEach { spec ->
                val speedPxPerSec = with(density) { spec.speedDpPerSec.dp.toPx() }
                val cycleIndices = remember(spec.index, tilesPerCycle, poolSize) {
                    CinematicWallMath.buildRowTileIndices(
                        rowIndex = spec.index,
                        tilesPerCycle = tilesPerCycle,
                        poolSize = poolSize,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(tileSizeDp)
                        .wrapContentWidth(align = Alignment.Start, unbounded = true),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(tileSpacingDp),
                        modifier = Modifier
                            .requiredWidth(totalRowWidthDp)
                            .graphicsLayer {
                                // Shift left by one full cycle so 3 seamless cycles always bleed
                                // generously past both left & right edges even under -7° tilt.
                                translationX = -cycleWidthPx + CinematicWallMath.computeRowOffsetPx(
                                    elapsedSeconds = elapsedSeconds.floatValue,
                                    speedPxPerSec = speedPxPerSec,
                                    direction = spec.direction,
                                    cycleWidthPx = cycleWidthPx,
                                )
                            },
                    ) {
                        // Three identical seamless cycles ensure zero gap at any wrap point or angle
                        repeat(3) {
                            cycleIndices.forEach { poolIdx ->
                                val remoteUrl = if (artworkUrls.isNotEmpty()) {
                                    artworkUrls[poolIdx.mod(artworkUrls.size)]
                                } else {
                                    null
                                }
                                AlbumWallTile(
                                    tileIndex = poolIdx,
                                    remoteUrl = remoteUrl,
                                    modifier = Modifier.size(tileSizeDp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Welcome-only layered scrims smoothly fade out when transitioning into Step 2+ frosted veil
        if (welcomeScrimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = welcomeScrimAlpha.coerceIn(0f, 1f) },
            ) {
                // Scrim 1: Center Radial Focus Halo behind real Ozone app icon
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val haloCenter = Offset(size.width * 0.5f, size.height * 0.43f)
                    val haloRadius = maxOf(size.width, size.height) * 0.62f
                    drawRect(
                        brush = Brush.radialGradient(
                            0.0f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.86f),
                            0.50f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.28f),
                            1.0f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.42f),
                            center = haloCenter,
                            radius = haloRadius,
                        ),
                    )
                }

                // Scrim 2: Feathered top protective gradient over top album rows behind status bar / OZONE bar
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(112.dp)
                        .background(
                            Brush.verticalGradient(
                                0.0f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.78f),
                                0.50f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.36f),
                                1.0f to Color.Transparent,
                            ),
                        ),
                )

                // Scrim 3: Bottom Anchor Scrim for razor-sharp headline & CTA contrast
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.48f to Color.Transparent,
                                0.72f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.84f),
                                1.0f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.98f),
                            ),
                        ),
                )
            }
        }
    }
}

@Composable
private fun AlbumWallTile(
    tileIndex: Int,
    remoteUrl: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(CinematicWallMath.TILE_CORNER_RADIUS_DP.dp)
    val accent = CinemaTileAccents[tileIndex.mod(CinemaTileAccents.size)]
    val deepTone = remember(accent) { lerp(accent, OnboardingPalette.CanvasObsidian, 0.72f) }
    val midTone = remember(accent) { lerp(accent, OnboardingPalette.CanvasObsidian, 0.34f) }
    val highlightTone = remember(accent) { lerp(accent, OnboardingPalette.WarmIvory, 0.30f) }

    val imageRequest = remember(remoteUrl, context) {
        if (!remoteUrl.isNullOrBlank()) {
            ImageRequest.Builder(context)
                .data(remoteUrl)
                .crossfade(450)
                .build()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(deepTone)
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = 0.10f),
                shape = shape,
            ),
    ) {
        ProceduralMiniCover(
            tileIndex = tileIndex,
            accent = accent,
            midTone = midTone,
            deepTone = deepTone,
            highlightTone = highlightTone,
            modifier = Modifier.fillMaxSize(),
        )

        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ProceduralMiniCover(
    tileIndex: Int,
    accent: Color,
    midTone: Color,
    deepTone: Color,
    highlightTone: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val angle = (tileIndex * 37f + 22f) * (PI / 180.0)
        val orb = Offset(
            x = w * (0.5f + 0.24f * cos(angle).toFloat()),
            y = h * (0.48f + 0.24f * sin(angle).toFloat()),
        )

        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(midTone, deepTone),
                start = Offset(0f, 0f),
                end = Offset(w, h),
            ),
        )

        drawCircle(
            brush = Brush.radialGradient(
                0.0f to highlightTone.copy(alpha = 0.50f),
                0.5f to accent.copy(alpha = 0.24f),
                1.0f to Color.Transparent,
                center = orb,
                radius = w * 0.68f,
            ),
            center = orb,
            radius = w * 0.68f,
        )

        // Subtle minimalist vinyl/editorial motif varying by tileIndex
        val style = tileIndex % 3
        val center = Offset(w * 0.5f, h * 0.5f)
        when (style) {
            0 -> {
                drawCircle(
                    color = OnboardingPalette.WarmIvory.copy(alpha = 0.12f),
                    radius = w * 0.28f,
                    center = center,
                    style = Stroke(width = 0.75.dp.toPx()),
                )
                drawCircle(
                    color = accent.copy(alpha = 0.55f),
                    radius = w * 0.08f,
                    center = center,
                )
            }
            1 -> {
                val inset = w * 0.20f
                drawRoundRect(
                    color = OnboardingPalette.WarmIvory.copy(alpha = 0.14f),
                    topLeft = Offset(inset, inset),
                    size = Size(w - inset * 2f, h - inset * 2f),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    style = Stroke(width = 0.75.dp.toPx()),
                )
            }
            else -> {
                drawLine(
                    color = OnboardingPalette.WarmIvory.copy(alpha = 0.16f),
                    start = Offset(w * 0.22f, h * 0.74f),
                    end = Offset(w * 0.78f, h * 0.26f),
                    strokeWidth = 1.dp.toPx(),
                )
                drawCircle(
                    color = highlightTone.copy(alpha = 0.35f),
                    radius = w * 0.14f,
                    center = Offset(w * 0.62f, h * 0.62f),
                )
            }
        }
    }
}
