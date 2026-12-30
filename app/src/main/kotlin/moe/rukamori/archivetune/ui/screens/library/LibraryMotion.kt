/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shared OLED Editorial + Nothing OS Restraint tokens for all Library tabs.
 */
internal object LibraryTokens {
    val OledCanvas = Color(0xFF050608)
    val SubtleSurface = Color(0xFF101216)
    val LikedStripSurface = Color(0xFF121318)
    val LikedRoseWash = Color(0xFFE15B6C)
    val HairlineDivider = Color.White.copy(alpha = 0.06f)
    val HairlineRim = Color.White.copy(alpha = 0.10f)
    val SubtleRim = Color.White.copy(alpha = 0.08f)
    val PrimaryText = Color(0xFFF5F4F2)
    val MutedText = Color(0xFF9A9FA9)
    val WarmIvory = Color(0xFFF5F3EE)
    val DeepInk = Color(0xFF0B0C0E)
}

/**
 * Tactile spring compression + subtle haptic micro-tick for Library surfaces.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.libraryPressScale(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    pressedScale: Float = 0.975f,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "LibraryPressScale",
    )

    val clickModifier =
        if (!enabled) {
            Modifier
        } else if (onLongClick != null) {
            Modifier.combinedClickable(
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
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
        } else {
            Modifier.clickable(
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
            )
        }

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(clickModifier)
}

/**
 * Subtle one-shot entrance fade (0f -> 1f) + upward settle (14.dp -> 0.dp)
 * with 28ms stagger capped at index 6. Runs once per [key] appearance so
 * scrolling down long lists never re-triggers the entrance.
 */
internal fun Modifier.staggeredLibraryReveal(
    index: Int,
    key: Any? = Unit,
): Modifier = composed {
    val density = LocalDensity.current
    val travelPx = remember(density) { with(density) { 14.dp.toPx() } }
    var hasRevealed by remember(key) { mutableStateOf(false) }
    val alphaAnim = remember(key) { Animatable(0f) }
    val offsetAnim = remember(key) { Animatable(travelPx) }

    LaunchedEffect(key) {
        if (hasRevealed) return@LaunchedEffect
        hasRevealed = true
        val delayMs = index.coerceIn(0, 6) * 28L
        if (delayMs > 0L) delay(delayMs)
        launch {
            alphaAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        }
        launch {
            offsetAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            )
        }
    }

    this.graphicsLayer {
        alpha = alphaAnim.value
        translationY = offsetAnim.value
    }
}
