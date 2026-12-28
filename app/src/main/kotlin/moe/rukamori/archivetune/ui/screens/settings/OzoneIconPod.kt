/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled

/**
 * Restrained dark-OLED palette shared across the flagship Settings hub.
 */
object OzoneSettingsPalette {
    val CanvasBg = Color(0xFF050608)
    val CardSurface = Color(0xFF0E1015)
    val CardSurfaceFocused = Color(0xFF141720)
    val CardRim = Color.White.copy(alpha = 0.08f)
    val CardRimFocused = Color(0xFFF5F3EE).copy(alpha = 0.36f)
    val RowDivider = Color.White.copy(alpha = 0.06f)
    val RowPressHighlight = Color.White.copy(alpha = 0.05f)
    val TextPrimary = Color(0xFFF5F4F2)
    val TextSecondary = Color(0xFF9A9FA9)
    val EyebrowText = Color(0xFFF5F4F2).copy(alpha = 0.45f)
    val IvoryAccent = Color(0xFFF5F3EE)
    val PodTop = Color(0xFF1E222A)
    val PodBottom = Color(0xFF101218)
    val BadgeFill = Color(0xFFF5F3EE).copy(alpha = 0.12f)
    val BadgeRim = Color.White.copy(alpha = 0.14f)
    val StatusActive = Color(0xFF6EE7B7)
    val StatusBypassed = Color(0xFFE2B47A)
    val StatusFallback = Color(0xFFF08B8B)
    val StatusIdle = Color(0xFFB8BEC8)
    val UpdateDot = Color(0xFFE2B47A)
}

/**
 * Consistent muted accent assigned per Settings section so icons inside
 * the same grouped card always read as one cohesive audiophile family.
 */
enum class OzoneIconPodCategory(val tint: Color) {
    ACCOUNT(Color(0xFFD6C3A5)),     // Warm Champagne
    APPEARANCE(Color(0xFFE2B47A)),  // Soft Ink-Amber
    PLAYER(Color(0xFF7CC4D8)),      // Acoustic Mist
    NETWORK(Color(0xFF6BA8B8)),     // Muted Slate-Teal
    ABOUT(Color(0xFFB8BEC8)),       // Quiet Brushed Silver
}

/**
 * Lightweight icon-glyph micro-animation fired on row press.
 */
enum class OzoneIconGesture {
    PULSE_SCALE,
    ROTATE_TILT,
    NUDGE_UP_LYRICS,
    NUDGE_UP_UPDATE,
    SPRING_POP,
}

private val PodShape = RoundedCornerShape(12.dp)
private val EmblemShape = RoundedCornerShape(14.dp)

/**
 * Custom Ozone-branded "Machined Squircle" icon pod rendered purely with
 * Compose Brush & Canvas (zero external assets, zero Material pastel blobs).
 */
@Composable
fun OzoneIconPod(
    icon: Painter,
    category: OzoneIconPodCategory,
    isPressed: Boolean,
    gesture: OzoneIconGesture = OzoneIconGesture.SPRING_POP,
    showUpdateIndicator: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val categoryTint = category.tint

    val podScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.48f, stiffness = 460f)
            },
        label = "ozonePodScale",
    )

    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.52f, stiffness = 480f)
            },
        label = "ozonePodPressProgress",
    )

    val glyphScale by animateFloatAsState(
        targetValue =
            when {
                !isPressed -> 1f
                gesture == OzoneIconGesture.PULSE_SCALE -> 1.14f
                gesture == OzoneIconGesture.SPRING_POP -> 1.08f
                else -> 1f
            },
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.46f, stiffness = 460f)
            },
        label = "ozoneGlyphScale",
    )

    val glyphRotation by animateFloatAsState(
        targetValue = if (isPressed && gesture == OzoneIconGesture.ROTATE_TILT) 14f else 0f,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.50f, stiffness = 440f)
            },
        label = "ozoneGlyphRotation",
    )

    val glyphOffsetY: Dp by animateDpAsState(
        targetValue =
            when {
                !isPressed -> 0.dp
                gesture == OzoneIconGesture.NUDGE_UP_LYRICS -> (-2).dp
                gesture == OzoneIconGesture.NUDGE_UP_UPDATE -> (-2.5).dp
                else -> 0.dp
            },
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.50f, stiffness = 460f)
            },
        label = "ozoneGlyphOffsetY",
    )

    val rimBrush =
        remember(categoryTint, pressProgress) {
            val topAlpha = (0.20f + 0.18f * pressProgress).coerceIn(0f, 1f)
            val midAlpha = (0.14f + 0.16f * pressProgress).coerceIn(0f, 1f)
            val endAlpha = (0.04f + 0.08f * pressProgress).coerceIn(0f, 1f)
            Brush.linearGradient(
                colors =
                    listOf(
                        Color.White.copy(alpha = topAlpha),
                        categoryTint.copy(alpha = midAlpha),
                        Color.White.copy(alpha = endAlpha),
                    ),
            )
        }

    val glyphTint =
        remember(categoryTint, pressProgress) {
            val base = OzoneSettingsPalette.IvoryAccent
            val alpha = (0.92f + 0.08f * pressProgress).coerceIn(0f, 1f)
            val mix = (0.14f * pressProgress).coerceIn(0f, 1f)
            Color(
                red = base.red + (categoryTint.red - base.red) * mix,
                green = base.green + (categoryTint.green - base.green) * mix,
                blue = base.blue + (categoryTint.blue - base.blue) * mix,
                alpha = alpha,
            )
        }

    Box(
        modifier =
            modifier
                .size(38.dp)
                .graphicsLayer {
                    scaleX = podScale
                    scaleY = podScale
                }
                .clip(PodShape)
                .drawWithCache {
                    val baseGradient =
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    OzoneSettingsPalette.PodTop,
                                    OzoneSettingsPalette.PodBottom,
                                ),
                        )
                    val glowRadius = size.minDimension * 0.92f
                    val glowCenter = Offset(size.width * 0.5f, size.height * 1.02f)
                    val glowBrush =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    categoryTint.copy(alpha = 0.22f),
                                    Color.Transparent,
                                ),
                            center = glowCenter,
                            radius = glowRadius,
                        )
                    val pipColor = categoryTint.copy(alpha = 0.65f)
                    val pipRadius = 1.dp.toPx()
                    val pipOffset = Offset(size.width - 5.5.dp.toPx(), 5.5.dp.toPx())
                    onDrawBehind {
                        drawRect(brush = baseGradient)
                        drawRect(brush = glowBrush)
                        if (!showUpdateIndicator) {
                            drawCircle(
                                color = pipColor,
                                radius = pipRadius,
                                center = pipOffset,
                            )
                        }
                    }
                }
                .border(
                    width = 1.dp,
                    brush = rimBrush,
                    shape = PodShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = glyphTint,
            modifier =
                Modifier
                    .size(19.dp)
                    .graphicsLayer {
                        scaleX = glyphScale
                        scaleY = glyphScale
                        rotationZ = glyphRotation
                        translationY = glyphOffsetY.toPx()
                    },
        )

        if (showUpdateIndicator) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-4).dp, y = 4.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(OzoneSettingsPalette.UpdateDot)
                        .border(0.75.dp, OzoneSettingsPalette.PodBottom, CircleShape),
            )
        }
    }
}

/**
 * Animated 5-bar symmetrical Warm Ivory waveform emblem for the Ozone Hero Identity Card.
 * Driven via [withFrameNanos] and read strictly in Canvas draw phase; pauses automatically
 * when the host lifecycle leaves RESUMED or animations are disabled.
 */
@Composable
fun OzoneWaveformEmblem(
    isEngineActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, _ ->
                isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isEngineActive, isResumed, animationsDisabled) {
        if (animationsDisabled || !isResumed) return@LaunchedEffect
        var lastNanos = 0L
        val speedRadPerSec = if (isEngineActive) 4.4f else 1.45f
        while (true) {
            withFrameNanos { nowNanos ->
                if (lastNanos != 0L) {
                    val deltaSec = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val next = (phaseState.floatValue + deltaSec * speedRadPerSec) % (2f * PI.toFloat())
                    phaseState.floatValue = next
                }
                lastNanos = nowNanos
            }
        }
    }

    val barBaseFractions = remember { floatArrayOf(0.28f, 0.56f, 0.84f, 0.56f, 0.28f) }
    val barPhaseOffsets = remember { floatArrayOf(0f, 1.05f, 2.1f, 3.15f, 4.2f) }
    val emblemAccent = OzoneIconPodCategory.PLAYER.tint

    Box(
        modifier =
            modifier
                .size(44.dp)
                .clip(EmblemShape)
                .drawWithCache {
                    val baseBrush =
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    OzoneSettingsPalette.PodTop,
                                    OzoneSettingsPalette.PodBottom,
                                ),
                        )
                    val glowBrush =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    emblemAccent.copy(alpha = if (isEngineActive) 0.24f else 0.14f),
                                    Color.Transparent,
                                ),
                            center = Offset(size.width * 0.5f, size.height * 0.92f),
                            radius = size.minDimension * 0.95f,
                        )
                    onDrawBehind {
                        drawRect(brush = baseBrush)
                        drawRect(brush = glowBrush)
                    }
                }
                .border(
                    width = 1.dp,
                    brush =
                        Brush.linearGradient(
                            colors =
                                listOf(
                                    Color.White.copy(alpha = 0.22f),
                                    emblemAccent.copy(alpha = if (isEngineActive) 0.30f else 0.16f),
                                    Color.White.copy(alpha = 0.05f),
                                ),
                        ),
                    shape = EmblemShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val phase = phaseState.floatValue
            val barCount = barBaseFractions.size
            val barWidth = 2.6.dp.toPx()
            val gap = 3.2.dp.toPx()
            val totalWidth = barCount * barWidth + (barCount - 1) * gap
            val startX = (size.width - totalWidth) / 2f
            val maxBarHeight = size.height * 0.56f
            val minBarHeight = 4.dp.toPx()
            val centerY = size.height / 2f
            val amp = if (animationsDisabled) 0f else if (isEngineActive) 0.28f else 0.10f
            val barColor = OzoneSettingsPalette.IvoryAccent.copy(alpha = if (isEngineActive) 0.98f else 0.90f)
            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)

            for (i in 0 until barCount) {
                val wave = sin((phase + barPhaseOffsets[i]).toDouble()).toFloat()
                val fraction = (barBaseFractions[i] + wave * amp).coerceIn(0.18f, 1.0f)
                val height = (maxBarHeight * fraction).coerceAtLeast(minBarHeight)
                val left = startX + i * (barWidth + gap)
                val top = centerY - height / 2f
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, height),
                    cornerRadius = radius,
                )
            }
        }
    }
}
