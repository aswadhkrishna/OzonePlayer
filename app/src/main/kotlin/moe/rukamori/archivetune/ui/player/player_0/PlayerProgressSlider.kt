package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import moe.rukamori.archivetune.constants.SliderStyle
import moe.rukamori.archivetune.constants.SliderStyleKey
import moe.rukamori.archivetune.utils.rememberEnumPreference

@Composable
internal fun PlayerProgressSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeStarted: () -> Unit,
    onValueChangeFinished: () -> Unit,
    accentColor: Color,
    progressFractionProvider: () -> Float,
    markerMs: Long?,
    durationMs: Long,
    maxRange: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trackSeedKey: String = "",
) {
    val (sliderStyle) = rememberEnumPreference(SliderStyleKey, defaultValue = SliderStyle.Standard)
    var isPressed by remember { mutableStateOf(false) }
    var isDragged by remember { mutableStateOf(false) }
    val isInteracting = isPressed || isDragged

    val isWaveform = sliderStyle == SliderStyle.Waveform
    val isStardust = sliderStyle == SliderStyle.Stardust
    val trackHeight by animateDpAsState(
        targetValue = when {
            isWaveform -> if (isInteracting) 28.dp else 22.dp
            isStardust -> if (isInteracting) 6.dp else 3.5.dp
            else -> if (isInteracting) 7.dp else 4.dp
        },
        animationSpec = tween(durationMillis = 250),
        label = "PlayerProgressSliderTrackHeight",
    )

    val stardustPhase = if (isStardust) {
        val infiniteTransition = rememberInfiniteTransition(label = "StardustSeekbarPhase")
        val phase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "StardustSeekbarProgress",
        )
        phase
    } else {
        0f
    }

    val waveformBars =
        remember(trackSeedKey) {
            val seed = trackSeedKey.hashCode()
            FloatArray(44) { idx ->
                val t = idx / 43f
                val env = sin(t * PI).toFloat().coerceIn(0.25f, 1f)
                val h1 = abs(sin((idx * 0.73f) + (seed and 0xFF) * 0.1f))
                val h2 = abs(sin((idx * 1.47f) + ((seed shr 8) and 0xFF) * 0.08f))
                (0.28f + 0.72f * (h1 * 0.6f + h2 * 0.4f) * env).coerceIn(0.22f, 1f)
            }
        }

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeStarted by rememberUpdatedState(onValueChangeStarted)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val currentValueRange by rememberUpdatedState(valueRange)

    val rangeSpan = valueRange.endInclusive - valueRange.start
    val currentFraction = if (rangeSpan > 0f) {
        ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
    } else {
        0f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(PlayerSeekBarDefaults.TouchTargetHeight)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(currentFraction, 0f..1f)
            }
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isPressed = true
                                    val released = tryAwaitRelease()
                                    isPressed = false
                                    if (released) {
                                        currentOnValueChangeFinished()
                                    }
                                },
                                onTap = { offset ->
                                    currentOnValueChangeStarted()
                                    val range = currentValueRange
                                    val span = range.endInclusive - range.start
                                    val fraction = if (size.width > 0) (offset.x / size.width.toFloat()).coerceIn(0f, 1f) else 0f
                                    val newValue = if (span > 0f) (range.start + fraction * span).coerceIn(range) else range.start
                                    currentOnValueChange(newValue)
                                    currentOnValueChangeFinished()
                                },
                            )
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isPressed = false
                                    isDragged = true
                                    currentOnValueChangeStarted()
                                    val range = currentValueRange
                                    val span = range.endInclusive - range.start
                                    val fraction = if (size.width > 0) (offset.x / size.width.toFloat()).coerceIn(0f, 1f) else 0f
                                    val newValue = if (span > 0f) (range.start + fraction * span).coerceIn(range) else range.start
                                    currentOnValueChange(newValue)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val range = currentValueRange
                                    val span = range.endInclusive - range.start
                                    val fraction = if (size.width > 0) (change.position.x / size.width.toFloat()).coerceIn(0f, 1f) else 0f
                                    val newValue = if (span > 0f) (range.start + fraction * span).coerceIn(range) else range.start
                                    currentOnValueChange(newValue)
                                },
                                onDragEnd = {
                                    isDragged = false
                                    currentOnValueChangeFinished()
                                },
                                onDragCancel = {
                                    isDragged = false
                                    currentOnValueChangeFinished()
                                },
                            )
                        }
                } else Modifier
            ),
    ) {
        val trackHeightPx = trackHeight.toPx()
        val top = (size.height - trackHeightPx) / 2f
        val fraction = progressFractionProvider()

        if (isWaveform) {
            val barCount = waveformBars.size
            val slotW = size.width / barCount
            val barW = (slotW * 0.56f).coerceAtLeast(2.dp.toPx())
            val radius = barW / 2f
            val centerY = size.height / 2f

            for (i in 0 until barCount) {
                val barFraction = (i + 0.5f) / barCount
                val h = (trackHeightPx * waveformBars[i]).coerceAtLeast(3.dp.toPx())
                val x = i * slotW + (slotW - barW) / 2f
                val y = centerY - h / 2f
                val isPlayed = barFraction <= fraction
                val isMarkerZone =
                    markerMs != null && durationMs > 0L && barFraction >= (markerMs / maxRange).coerceIn(0f, 1f)
                val barColor =
                    when {
                        isPlayed -> if (isInteracting) accentColor else Color.White
                        isMarkerZone -> accentColor.copy(alpha = 0.42f)
                        else -> Color.White.copy(alpha = 0.24f)
                    }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }

            if (isInteracting) {
                val thumbX = (size.width * fraction).coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
                drawCircle(
                    color = accentColor.copy(alpha = 0.35f),
                    radius = 10.dp.toPx(),
                    center = Offset(thumbX, centerY),
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.5.dp.toPx(),
                    center = Offset(thumbX, centerY),
                )
            }
        } else if (isStardust) {
            val centerY = size.height / 2f
            val corner = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(0f, top),
                size = Size(size.width, trackHeightPx),
                cornerRadius = corner,
            )

            // Subtle twinkling starlight specks along the unplayed rail
            for (i in 0 until 14) {
                val starX = ((i * 0.073f + 0.03f) % 1f) * size.width
                val twinkle = (0.25f + 0.75f * abs(sin((stardustPhase * 2f * PI + i * 1.37).toFloat())))
                val offsetY = sin((i * 2.13f).toDouble()).toFloat() * 4.5.dp.toPx()
                drawCircle(
                    color = Color.White.copy(alpha = twinkle * 0.38f),
                    radius = (0.9f + (i % 3) * 0.35f).dp.toPx(),
                    center = Offset(starX, centerY + offsetY),
                )
            }

            if (markerMs != null && durationMs > 0L) {
                val markerFraction = (markerMs / maxRange).coerceIn(0f, 1f)
                if (markerFraction < 1f) {
                    val startX = size.width * markerFraction
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.4f),
                        topLeft = Offset(startX, top),
                        size = Size(size.width - startX, trackHeightPx),
                        cornerRadius = corner,
                    )
                }
            }

            val fillWidth = (size.width * fraction).coerceAtLeast(0f)
            if (fillWidth > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.55f),
                            accentColor.copy(alpha = 0.92f),
                            Color.White,
                        ),
                        startX = 0f,
                        endX = fillWidth,
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(fillWidth, trackHeightPx),
                    cornerRadius = corner,
                )
            }

            val headX = (size.width * fraction).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx())
            val glowRadius = if (isInteracting) 13.dp.toPx() else 9.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.55f),
                        accentColor.copy(alpha = 0.32f),
                        Color.Transparent,
                    ),
                    center = Offset(headX, centerY),
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = Offset(headX, centerY),
            )

            // Trailing drifting stardust particles near playhead
            for (p in 0 until 7) {
                val cycle = (stardustPhase + p * 0.143f) % 1f
                val dx = -cycle * 28.dp.toPx()
                val dy = sin((cycle * 2f * PI + p * 1.9).toDouble()).toFloat() * 7.dp.toPx() * (0.4f + cycle * 0.6f)
                val alpha = (1f - cycle) * if (isInteracting) 0.95f else 0.72f
                val px = (headX + dx).coerceIn(0f, size.width)
                drawCircle(
                    color = if (p % 2 == 0) Color.White.copy(alpha = alpha) else accentColor.copy(alpha = alpha),
                    radius = ((1f - cycle * 0.55f) * 1.9f).dp.toPx(),
                    center = Offset(px, centerY + dy),
                )
            }

            drawCircle(
                color = Color.White,
                radius = if (isInteracting) 4.8.dp.toPx() else 3.2.dp.toPx(),
                center = Offset(headX, centerY),
            )
        } else {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.2f),
                topLeft = Offset(0f, top),
                size = Size(size.width, trackHeightPx),
                cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f),
            )

            if (markerMs != null && durationMs > 0L) {
                val markerFraction = (markerMs / maxRange).coerceIn(0f, 1f)
                if (markerFraction < 1f) {
                    val startX = size.width * markerFraction
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.45f),
                        topLeft = Offset(startX, top),
                        size = Size(size.width - startX, trackHeightPx),
                        cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f),
                    )
                }
            }

            val fillWidth = size.width * fraction
            drawRoundRect(
                color = if (isInteracting) accentColor else Color.White,
                topLeft = Offset(0f, top),
                size = Size(fillWidth, trackHeightPx),
                cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f),
            )
        }
    }
}
