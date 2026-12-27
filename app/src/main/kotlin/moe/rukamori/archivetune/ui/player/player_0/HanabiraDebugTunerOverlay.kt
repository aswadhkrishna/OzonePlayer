/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private val TunerPillBg = Color(0xFF0A0C10).copy(alpha = 0.72f)
private val TunerPanelBg = Color(0xFF0B0D12).copy(alpha = 0.88f)
private val TunerBorderPill = Color.White.copy(alpha = 0.16f)
private val TunerBorderPanel = Color.White.copy(alpha = 0.14f)
private val TunerIvory = Color(0xFFF5F3EE)
private val TunerDarkInk = Color(0xFF0B0C0E)

/**
 * Draggable floating live tuner overlay for [HanabiraWaveSeekBar].
 * Collapses to a subtle "Tune Bar" pill by default and parks over the artwork
 * area when expanded so the live seekbar remains unobstructed below.
 */
@Composable
fun HanabiraDebugTunerOverlay(
    modifier: Modifier = Modifier,
) {
    val config by HanabiraDebugStore.config.collectAsState()
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    var isExpanded by remember { mutableStateOf(false) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var copiedNonce by remember { mutableIntStateOf(0) }
    var showCopied by remember { mutableStateOf(false) }

    LaunchedEffect(copiedNonce) {
        if (copiedNonce == 0) return@LaunchedEffect
        showCopied = true
        delay(1800L)
        showCopied = false
    }

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) },
    ) {
        if (!isExpanded) {
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(CircleShape)
                    .background(TunerPillBg)
                    .border(width = 1.dp, color = TunerBorderPill, shape = CircleShape)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offsetX += dragAmount.x
                            offsetY += dragAmount.y
                        }
                    }
                    .clickable { isExpanded = true }
                    .padding(horizontal = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Tune Bar",
                    style = TextStyle(
                        color = TunerIvory,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        } else {
            val panelShape = RoundedCornerShape(22.dp)
            Column(
                modifier = Modifier
                    .width(306.dp)
                    .heightIn(max = 350.dp)
                    .clip(panelShape)
                    .background(TunerPanelBg)
                    .border(width = 1.dp, color = TunerBorderPanel, shape = panelShape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                // Drag handle header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                offsetX += dragAmount.x
                                offsetY += dragAmount.y
                            }
                        }
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Seekbar Live Tuner",
                        style = TextStyle(
                            color = TunerIvory,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "Reset",
                        style = TextStyle(
                            color = TunerIvory.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                HanabiraDebugStore.reset()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { isExpanded = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Collapse tuner",
                            tint = TunerIvory.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                // Scrollable compact parameter sliders
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TunerSliderRow(
                        label = "Wave Height",
                        valueText = String.format(Locale.US, "%.2f dp", config.amplitudeDp),
                        value = config.amplitudeDp,
                        valueRange = 1.5f..14.0f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(amplitudeDp = v) } },
                    )
                    TunerSliderRow(
                        label = "Wave Length",
                        valueText = String.format(Locale.US, "%.1f dp", config.wavelengthDp),
                        value = config.wavelengthDp,
                        valueRange = 12.0f..72.0f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(wavelengthDp = v) } },
                    )
                    TunerSliderRow(
                        label = "Wave Speed",
                        valueText = String.format(Locale.US, "%.2fx", config.waveSpeed),
                        value = config.waveSpeed,
                        valueRange = 0.15f..3.0f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(waveSpeed = v) } },
                    )
                    TunerSliderRow(
                        label = "Filled Size",
                        valueText = String.format(Locale.US, "%.2f dp", config.filledStrokeDp),
                        value = config.filledStrokeDp,
                        valueRange = 2.0f..8.5f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(filledStrokeDp = v) } },
                    )
                    TunerSliderRow(
                        label = "Track Size",
                        valueText = String.format(Locale.US, "%.2f dp", config.unfilledStrokeDp),
                        value = config.unfilledStrokeDp,
                        valueRange = 1.5f..6.0f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(unfilledStrokeDp = v) } },
                    )
                    TunerSliderRow(
                        label = "Paused Height",
                        valueText = String.format(Locale.US, "%.0f%%", config.pausedAmplitudeRatio * 100f),
                        value = config.pausedAmplitudeRatio,
                        valueRange = 0.0f..1.0f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(pausedAmplitudeRatio = v) } },
                    )
                    TunerSliderRow(
                        label = "Paused Speed",
                        valueText = String.format(Locale.US, "%.0f%%", config.pausedSpeedRatio * 100f),
                        value = config.pausedSpeedRatio,
                        valueRange = 0.0f..1.0f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(pausedSpeedRatio = v) } },
                    )
                    TunerSliderRow(
                        label = "Playhead Size",
                        valueText = String.format(Locale.US, "%.2f dp", config.playheadRadiusDp),
                        value = config.playheadRadiusDp,
                        valueRange = 3.5f..13.0f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(playheadRadiusDp = v) } },
                    )
                    TunerSliderRow(
                        label = "Orbit & Petals",
                        valueText = String.format(Locale.US, "%.2fx", config.orbitScale),
                        value = config.orbitScale,
                        valueRange = 0.4f..2.2f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(orbitScale = v) } },
                    )
                    TunerSliderRow(
                        label = "Silk Organic Flow",
                        valueText = String.format(Locale.US, "%.0f%%", config.harmonicBlend * 100f),
                        value = config.harmonicBlend,
                        valueRange = 0.0f..0.45f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(harmonicBlend = v) } },
                    )
                    TunerSliderRow(
                        label = "Wave Glow",
                        valueText = String.format(Locale.US, "%.0f%%", config.glowAlpha * 100f),
                        value = config.glowAlpha,
                        valueRange = 0.0f..0.60f,
                        onValueChange = { v -> HanabiraDebugStore.update { it.copy(glowAlpha = v) } },
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Sticky Copy Agent Prompt button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(TunerIvory)
                        .clickable {
                            val prompt = HanabiraDebugStore.buildAgentPrompt(config)
                            clipboardManager.setText(AnnotatedString(prompt))
                            runCatching {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }.getOrElse {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            copiedNonce++
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (showCopied) "Copied Prompt ✓" else "Copy Agent Prompt",
                        style = TextStyle(
                            color = TunerDarkInk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TunerSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = TextStyle(
                    color = TunerIvory.copy(alpha = 0.86f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = TextStyle(
                    color = TunerIvory,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = TunerIvory,
                activeTrackColor = TunerIvory,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
        )
    }
}
