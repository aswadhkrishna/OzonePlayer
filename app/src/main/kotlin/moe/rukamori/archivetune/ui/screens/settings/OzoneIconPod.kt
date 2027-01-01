/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.ui.component.LocalPreferenceFrostedStyle

/**
 * Duration used for smooth Material You / Now-Playing tonal color transitions.
 */
internal const val SettingsTonalTransitionMs = 450

/**
 * Material 3 Expressive tonal color roles assigned to Settings squircle badges
 * so every icon harmonizes naturally with the active Material You / song theme.
 */
enum class OzoneTonalRole {
    PRIMARY,
    SECONDARY,
    TERTIARY,
}

/**
 * Lightweight icon-glyph micro-animation fired on row or tile press.
 */
enum class OzoneIconGesture {
    PULSE_SCALE,
    ROTATE_TILT,
    NUDGE_UP_LYRICS,
    NUDGE_UP_UPDATE,
    SPRING_POP,
}

/**
 * Resolves and smoothly animates the container fill for a tonal role.
 */
@Composable
internal fun rememberTonalContainerColor(role: OzoneTonalRole): Color {
    val animationsDisabled = LocalAnimationsDisabled.current
    val isFrosted = LocalPreferenceFrostedStyle.current
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val rawTarget =
        when (role) {
            OzoneTonalRole.PRIMARY -> scheme.primaryContainer
            OzoneTonalRole.SECONDARY -> scheme.secondaryContainer
            OzoneTonalRole.TERTIARY -> scheme.tertiaryContainer
        }
    val target =
        if (isFrosted) {
            rawTarget.copy(alpha = if (isDark) 0.64f else 0.78f)
        } else {
            rawTarget
        }
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = SettingsTonalTransitionMs),
        label = "tonalContainerColor",
    )
    return animated
}

/**
 * Resolves and smoothly animates the foreground icon color for a tonal role.
 */
@Composable
internal fun rememberTonalContentColor(role: OzoneTonalRole): Color {
    val animationsDisabled = LocalAnimationsDisabled.current
    val scheme = MaterialTheme.colorScheme
    val target =
        when (role) {
            OzoneTonalRole.PRIMARY -> scheme.onPrimaryContainer
            OzoneTonalRole.SECONDARY -> scheme.onSecondaryContainer
            OzoneTonalRole.TERTIARY -> scheme.onTertiaryContainer
        }
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = SettingsTonalTransitionMs),
        label = "tonalContentColor",
    )
    return animated
}

/**
 * Material 3 Expressive tonal squircle icon badge (44.dp, corner morph 14.dp -> 18.dp).
 * On press, performs a tactile spring pop (0.92f -> 1.06f -> 1.0f) plus subtle glyph gesture.
 */
@Composable
fun OzoneTonalSquircleBadge(
    icon: Painter,
    role: OzoneTonalRole,
    isPressed: Boolean,
    gesture: OzoneIconGesture = OzoneIconGesture.SPRING_POP,
    showUpdateIndicator: Boolean = false,
    size: Dp = 44.dp,
    iconSize: Dp = 21.dp,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val containerColor = rememberTonalContainerColor(role)
    val contentColor = rememberTonalContentColor(role)

    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 18.dp else 14.dp,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.54f, stiffness = 460f)
            },
        label = "squircleCornerMorph",
    )

    val popScale = remember { Animatable(1f) }
    LaunchedEffect(isPressed, animationsDisabled) {
        if (animationsDisabled) {
            popScale.snapTo(1f)
            return@LaunchedEffect
        }
        if (isPressed) {
            popScale.animateTo(
                targetValue = 0.92f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 620f),
            )
        } else if (popScale.value < 0.99f) {
            popScale.animateTo(
                targetValue = 1.06f,
                animationSpec = spring(dampingRatio = 0.46f, stiffness = 560f),
            )
            popScale.animateTo(
                targetValue = 1.0f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
            )
        }
    }

    val glyphRotation by animateFloatAsState(
        targetValue = if (isPressed && gesture == OzoneIconGesture.ROTATE_TILT) 12f else 0f,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.50f, stiffness = 440f)
            },
        label = "glyphRotation",
    )

    val glyphOffsetY by animateDpAsState(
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
        label = "glyphOffsetY",
    )

    val glyphPulseScale by animateFloatAsState(
        targetValue = if (isPressed && gesture == OzoneIconGesture.PULSE_SCALE) 1.10f else 1f,
        animationSpec =
            if (animationsDisabled) {
                snap()
            } else {
                spring(dampingRatio = 0.48f, stiffness = 480f)
            },
        label = "glyphPulseScale",
    )

    val squircleShape = RoundedCornerShape(cornerRadius)
    val isFrosted = LocalPreferenceFrostedStyle.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val hairlineBorderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    val badgeBorderColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = if (animationsDisabled) snap() else tween(durationMillis = SettingsTonalTransitionMs),
        label = "updateDotRing",
    )

    Box(
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    scaleX = popScale.value
                    scaleY = popScale.value
                }
                .clip(squircleShape)
                .background(containerColor)
                .then(
                    if (isFrosted) {
                        Modifier.border(0.5.dp, hairlineBorderColor, squircleShape)
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = contentColor,
            modifier =
                Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = glyphPulseScale
                        scaleY = glyphPulseScale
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
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary)
                        .border(1.5.dp, badgeBorderColor, CircleShape),
            )
        }
    }
}
