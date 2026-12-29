/*
 * Ozone Player (2026)
 * Reusable Liquid Glass controls shared across Artist and Playlist screens.
 * Zero extra dependencies, zero GMS imports, warm tonal & artwork-adaptive surfaces.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object LiquidGlassDefaults {
    const val PRESSED_SCALE = 0.92f
    val PressSpring =
        spring<Float>(
            dampingRatio = 0.52f,
            stiffness = 540f,
        )

    fun specularRimBrush(
        boosted: Boolean = false,
    ): Brush {
        val topAlpha = if (boosted) 0.38f else 0.28f
        val midAlpha = if (boosted) 0.12f else 0.06f
        val botAlpha = if (boosted) 0.22f else 0.14f
        return Brush.linearGradient(
            colors =
                listOf(
                    Color.White.copy(alpha = topAlpha),
                    Color.White.copy(alpha = midAlpha),
                    Color.White.copy(alpha = botAlpha),
                ),
        )
    }

    fun innerSheenBrush(
        boosted: Boolean = false,
    ): Brush =
        Brush.verticalGradient(
            colors =
                listOf(
                    Color.White.copy(alpha = if (boosted) 0.20f else 0.14f),
                    Color.Transparent,
                ),
        )
}

/**
 * Frosted Liquid Glass circular icon button with top-down inner luminous sheen,
 * crisp `1.dp` directional specular rim, spring press compression (`1.0f -> 0.92f`),
 * glow intensification on press, and crisp haptic feedback.
 */
@Composable
fun LiquidGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    size: Dp = 42.dp,
    overArtwork: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    borderBrush: Brush? = null,
    borderWidth: Dp = 1.dp,
    contentDescription: String? = null,
    content: @Composable BoxScope.(Color) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) LiquidGlassDefaults.PRESSED_SCALE else 1f,
        animationSpec = LiquidGlassDefaults.PressSpring,
        label = "liquid_glass_icon_scale",
    )

    val defaultFill =
        if (overArtwork) {
            Color.White.copy(alpha = 0.11f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.58f)
        }
    val targetFill = containerColor ?: defaultFill
    val animatedFill by animateColorAsState(
        targetValue = if (isPressed && enabled) targetFill.copy(alpha = (targetFill.alpha + 0.08f).coerceAtMost(0.96f)) else targetFill,
        animationSpec = tween(140),
        label = "liquid_glass_icon_fill",
    )
    val resolvedContentColor =
        contentColor ?: if (overArtwork) Color.White else MaterialTheme.colorScheme.onSurface
    val resolvedRim = borderBrush ?: LiquidGlassDefaults.specularRimBrush(boosted = isPressed)
    val shape: Shape = CircleShape

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(color = animatedFill, shape = shape)
                .background(brush = LiquidGlassDefaults.innerSheenBrush(boosted = isPressed), shape = shape)
                .border(width = borderWidth, brush = resolvedRim, shape = shape)
                .let { base ->
                    if (onLongClick != null) {
                        base.combinedClickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick()
                            },
                            onLongClick = onLongClick,
                        )
                    } else {
                        base.clickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick()
                            },
                        )
                    }
                }
                .semantics {
                    role = Role.Button
                    if (contentDescription != null) {
                        this.contentDescription = contentDescription
                    }
                },
    ) {
        content(resolvedContentColor)
    }
}

/**
 * Tactile Liquid Glass pill button with optional adaptive ambient glow and directional rim.
 */
@Composable
fun LiquidGlassPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 50.dp,
    containerColor: Color? = null,
    contentColor: Color? = null,
    ambientGlowColor: Color? = null,
    borderWidth: Dp = 1.dp,
    borderBrush: Brush? = null,
    contentDescription: String? = null,
    content: @Composable RowScope.(Color) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.94f else 1f,
        animationSpec = LiquidGlassDefaults.PressSpring,
        label = "liquid_glass_pill_scale",
    )

    val pillShape = RoundedCornerShape(50)
    val fill = containerColor ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.58f)
    val fg = contentColor ?: MaterialTheme.colorScheme.onSurface
    val rim = borderBrush ?: LiquidGlassDefaults.specularRimBrush(boosted = isPressed)

    val glowModifier =
        if (ambientGlowColor != null && enabled) {
            Modifier.shadow(
                elevation = if (isPressed) 8.dp else 16.dp,
                shape = pillShape,
                ambientColor = ambientGlowColor.copy(alpha = 0.36f),
                spotColor = ambientGlowColor.copy(alpha = 0.48f),
            )
        } else {
            Modifier
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier =
            modifier
                .height(height)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .then(glowModifier)
                .clip(pillShape)
                .background(fill, pillShape)
                .background(LiquidGlassDefaults.innerSheenBrush(boosted = isPressed), pillShape)
                .border(borderWidth, rim, pillShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                )
                .padding(horizontal = 16.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (contentDescription != null) {
                        this.contentDescription = contentDescription
                    }
                },
    ) {
        content(fg)
    }
}

/**
 * Refined micro-frosted stat pill (`height = 28.dp`, `0.75.dp` specular rim) for tabular artist stats.
 */
@Composable
fun LiquidGlassStatPill(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier =
            modifier
                .height(28.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.52f), shape)
                .background(LiquidGlassDefaults.innerSheenBrush(boosted = false), shape)
                .border(0.75.dp, LiquidGlassDefaults.specularRimBrush(boosted = false), shape)
                .padding(horizontal = 10.dp)
                .semantics(mergeDescendants = true) {
                    if (contentDescription != null) {
                        this.contentDescription = contentDescription
                    }
                },
    ) {
        content()
    }
}
