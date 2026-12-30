/*
 * Ozone Player (2026)
 * Warm tonal Material 3 Wi-Fi Radar Scan & discovered room nodes for Listen Together.
 * Zero hardcoded hex colors, zero neon sci-fi palettes — driven strictly by MaterialTheme.colorScheme.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.together.DiscoveredLanRoom

@Composable
internal fun NearbyLanRadarSection(
    isScanning: Boolean,
    discoveredRooms: List<DiscoveredLanRoom>,
    showEmptyTimeoutHint: Boolean,
    joinDisabled: Boolean,
    onToggleScan: () -> Unit,
    onConnectRoom: (DiscoveredLanRoom) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.together_mode_lan_pill),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            if (isScanning) {
                                stringResource(R.string.together_scanning_for_rooms)
                            } else {
                                "Discover rooms on your Wi-Fi or hotspot"
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Sleek warm tonal radar canvas visible while scanning
            AnimatedVisibility(
                visible = isScanning,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    WarmTonalRadarCanvas(
                        roomCount = discoveredRooms.size,
                        modifier = Modifier.size(168.dp),
                    )
                }
            }

            // Discovered room pills
            AnimatedVisibility(
                visible = discoveredRooms.isNotEmpty(),
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    discoveredRooms.forEach { room ->
                        AnimatedVisibility(
                            visible = true,
                            enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                        ) {
                            DiscoveredLanRoomNode(
                                room = room,
                                enabled = !joinDisabled,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onConnectRoom(room)
                                },
                            )
                        }
                    }
                }
            }

            // Calm 10s no-rooms hint
            AnimatedVisibility(
                visible = isScanning && discoveredRooms.isEmpty() && showEmptyTimeoutHint,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.together_no_rooms_found_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            if (isScanning) {
                FilledTonalButton(
                    onClick = onToggleScan,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.together_stop_scanning),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleScan()
                    },
                    enabled = !joinDisabled,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiFind,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.together_scan_nearby_wifi),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun WarmTonalRadarCanvas(
    roomCount: Int,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val surfaceGlow = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    val isFullMotion =
        moe.rukamori.archivetune.LocalVisualPerformanceMode.current ==
            moe.rukamori.archivetune.VisualPerformanceMode.FULL

    val sweepAngle: Float
    val ripple1: Float
    val ripple2: Float
    val centerPulse: Float
    if (isFullMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "lan_radar")
        sweepAngle = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 2800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "radar_sweep",
        ).value
        ripple1 = infiniteTransition.animateFloat(
            initialValue = 0.14f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "radar_ripple_1",
        ).value
        ripple2 = infiniteTransition.animateFloat(
            initialValue = 0.14f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 2400, delayMillis = 1200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "radar_ripple_2",
        ).value
        centerPulse = infiniteTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.2f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "radar_center_pulse",
        ).value
    } else {
        // Intentional static warm-tonal radar grid at a stylish 45° sweep arc tint.
        sweepAngle = 45f
        ripple1 = 0.52f
        ripple2 = 0.82f
        centerPulse = 1.05f
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f - 4f

            // Soft tonal backing disk
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors = listOf(surfaceGlow, Color.Transparent),
                        center = center,
                        radius = maxRadius,
                    ),
                radius = maxRadius,
                center = center,
            )

            // Delicate 1px concentric grid rings
            listOf(0.33f, 0.66f, 1.0f).forEach { fraction ->
                drawCircle(
                    color = gridColor,
                    radius = maxRadius * fraction,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            // Smooth 360-degree soft radial sweep wedge
            rotate(degrees = sweepAngle, pivot = center) {
                drawArc(
                    brush =
                        Brush.sweepGradient(
                            colorStops =
                                arrayOf(
                                    0.0f to Color.Transparent,
                                    0.72f to Color.Transparent,
                                    0.96f to primary.copy(alpha = 0.24f),
                                    1.0f to primary.copy(alpha = 0.42f),
                                ),
                            center = center,
                        ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = true,
                    topLeft = Offset(center.x - maxRadius, center.y - maxRadius),
                    size = Size(maxRadius * 2f, maxRadius * 2f),
                )
            }

            // Two concentric expanding ripple waves
            listOf(ripple1, ripple2).forEach { progress ->
                val alpha = (1f - progress).coerceIn(0f, 1f) * 0.5f
                drawCircle(
                    color = primary.copy(alpha = alpha),
                    radius = maxRadius * progress,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            // Subtle outer ring ping when rooms are present
            if (roomCount > 0) {
                drawCircle(
                    color = primary.copy(alpha = 0.22f),
                    radius = maxRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            // Center phone pulse dot halo
            drawCircle(
                color = primary.copy(alpha = 0.2f),
                radius = 12.dp.toPx() * centerPulse,
                center = center,
            )
            drawCircle(
                color = primary,
                radius = 6.dp.toPx(),
                center = center,
            )
        }
    }
}

@Composable
private fun DiscoveredLanRoomNode(
    room: DiscoveredLanRoom,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                    )
                    Text(
                        text = room.hostName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text =
                        if (room.currentTrackTitle.isNotBlank()) {
                            stringResource(R.string.together_playing_prefix, room.currentTrackTitle)
                        } else {
                            stringResource(R.string.together_lan_room)
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Text(
                    text = stringResource(R.string.together_connect),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
