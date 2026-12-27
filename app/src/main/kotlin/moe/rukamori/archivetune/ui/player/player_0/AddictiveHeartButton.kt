/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val HeartLikedRose = Color(0xFFFF4D6D)
private val HeartSparkBlush = Color(0xFFFFE5EC)
private const val HEART_SPARK_COUNT = 7
private const val HEART_TAP_DEBOUNCE_MS = 450L

/**
 * Tactile 120fps Like button with spring overshoot pop, micro-tilt,
 * unclipped expanding halo ring, radial micro-sparks burst, and crisp haptics.
 *
 * The celebration burst fires strictly on an actual user tap transitioning
 * from unliked -> liked (never on initial composition or track switch).
 */
@Composable
fun AddictiveHeartButton(
    isLiked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 30.dp,
    trackKey: String = "",
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    val burstProgress = remember { Animatable(0f) }
    val heartScale = remember { Animatable(1f) }
    val heartRotation = remember { Animatable(0f) }
    val sparkPath = remember { Path() }

    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var likeBurstNonce by remember { mutableIntStateOf(0) }
    var unlikePulseNonce by remember { mutableIntStateOf(0) }
    var pendingTrackReset by remember(trackKey) { mutableStateOf(true) }

    // Reset transient burst state cleanly on track switch without replaying animation.
    LaunchedEffect(trackKey) {
        if (pendingTrackReset) {
            burstProgress.snapTo(0f)
            heartScale.snapTo(1f)
            heartRotation.snapTo(0f)
            pendingTrackReset = false
        }
    }

    LaunchedEffect(likeBurstNonce) {
        if (likeBurstNonce == 0) return@LaunchedEffect
        burstProgress.snapTo(0f)
        launch {
            burstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            )
        }
        launch {
            heartScale.snapTo(1f)
            heartScale.animateTo(0.72f, animationSpec = tween(durationMillis = 55, easing = FastOutSlowInEasing))
            heartScale.animateTo(1.34f, animationSpec = tween(durationMillis = 105, easing = FastOutSlowInEasing))
            heartScale.animateTo(1f, animationSpec = spring(dampingRatio = 0.42f, stiffness = 480f))
        }
        launch {
            heartRotation.snapTo(0f)
            heartRotation.animateTo(-12f, animationSpec = tween(durationMillis = 55, easing = FastOutSlowInEasing))
            heartRotation.animateTo(6f, animationSpec = tween(durationMillis = 115, easing = FastOutSlowInEasing))
            heartRotation.animateTo(0f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f))
        }
    }

    LaunchedEffect(unlikePulseNonce) {
        if (unlikePulseNonce == 0) return@LaunchedEffect
        burstProgress.snapTo(0f)
        heartRotation.snapTo(0f)
        heartScale.snapTo(1f)
        heartScale.animateTo(0.80f, animationSpec = tween(durationMillis = 70, easing = FastOutSlowInEasing))
        heartScale.animateTo(1f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 550f))
    }

    val heartColor by animateColorAsState(
        targetValue = if (isLiked) HeartLikedRose else Color.White.copy(alpha = if (enabled) 0.78f else 0.38f),
        animationSpec = tween(durationMillis = 260),
        label = "AddictiveHeartColor",
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                    ) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapTimeMs > HEART_TAP_DEBOUNCE_MS) {
                            lastTapTimeMs = now
                            if (!isLiked) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                likeBurstNonce++
                            } else {
                                runCatching {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }.getOrElse {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                unlikePulseNonce++
                            }
                            onToggle()
                        }
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Unclipped burst layer so halo ring (26.dp) and sparks (28.dp) radiate freely beyond 48.dp bounds.
        Canvas(modifier = Modifier.size(48.dp)) {
            val t = burstProgress.value
            if (t <= 0f || t >= 1f) return@Canvas

            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val ringRadiusPx = (8f + 18f * t).dp.toPx()
            val ringStrokePx = (2.2f - 1.8f * t).coerceAtLeast(0.4f).dp.toPx()
            val ringAlpha = (0.72f * (1f - t)).coerceIn(0f, 1f)

            drawCircle(
                color = HeartLikedRose.copy(alpha = ringAlpha),
                radius = ringRadiusPx,
                center = center,
                style = Stroke(width = ringStrokePx),
            )

            val sparkFade = (1f - t * t).coerceIn(0f, 1f)
            val sparkScale = (1f - t * 0.72f).coerceIn(0.1f, 1f)
            val travelRadiusPx = (10f + 18f * t).dp.toPx()

            for (i in 0 until HEART_SPARK_COUNT) {
                val angleDeg = i * (360f / HEART_SPARK_COUNT) - 18f
                val angleRad = angleDeg * (PI / 180.0)
                val sx = center.x + (cos(angleRad) * travelRadiusPx).toFloat()
                val sy = center.y + (sin(angleRad) * travelRadiusPx).toFloat()
                val isEven = i % 2 == 0
                val baseRadiusPx = (if (isEven) 2.6f else 1.7f).dp.toPx() * sparkScale
                val sparkColor = (if (isEven) HeartLikedRose else HeartSparkBlush).copy(alpha = sparkFade)

                if (isEven) {
                    sparkPath.reset()
                    sparkPath.moveTo(0f, -baseRadiusPx * 1.25f)
                    sparkPath.lineTo(baseRadiusPx * 0.85f, 0f)
                    sparkPath.lineTo(0f, baseRadiusPx * 1.25f)
                    sparkPath.lineTo(-baseRadiusPx * 0.85f, 0f)
                    sparkPath.close()
                    withTransform({
                        translate(left = sx, top = sy)
                        rotate(degrees = angleDeg + 90f, pivot = Offset.Zero)
                    }) {
                        drawPath(path = sparkPath, color = sparkColor)
                    }
                } else {
                    drawCircle(
                        color = sparkColor,
                        radius = baseRadiusPx,
                        center = Offset(sx, sy),
                    )
                }
            }
        }

        Icon(
            painter = painterResource(
                id = if (isLiked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline,
            ),
            contentDescription = null,
            tint = heartColor,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = heartScale.value
                    scaleY = heartScale.value
                    rotationZ = heartRotation.value
                },
        )
    }
}
