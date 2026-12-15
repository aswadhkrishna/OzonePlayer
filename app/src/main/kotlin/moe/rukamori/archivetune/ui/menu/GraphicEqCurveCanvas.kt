/*
 * Ozone Player (2026) | 15-Band Zero-Allocation EQ Curve & Scrollable Fader Rack
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val CURVE_POINT_COUNT = 80
private const val REF_SAMPLE_RATE = 48000.0
private const val MIN_PLOT_FREQ_HZ = 20.0
private const val MAX_PLOT_FREQ_HZ = 20000.0
private val GRID_OCTAVES_HZ = floatArrayOf(63f, 250f, 1000f, 4000f, 16000f)
private val ZERO_SNAP_THRESHOLD_MB = 38

/**
 * Precomputed logarithmic trig lookup tables for [CURVE_POINT_COUNT] frequency points
 * across 20 Hz..20 kHz, allocated once so 120fps redraws incur zero trig allocations.
 */
private class CurveTrigLookupTable {
    val normX = FloatArray(CURVE_POINT_COUNT)
    val cosW = DoubleArray(CURVE_POINT_COUNT)
    val cos2W = DoubleArray(CURVE_POINT_COUNT)
    val sinW = DoubleArray(CURVE_POINT_COUNT)
    val sin2W = DoubleArray(CURVE_POINT_COUNT)

    init {
        val ratio = MAX_PLOT_FREQ_HZ / MIN_PLOT_FREQ_HZ
        for (i in 0 until CURVE_POINT_COUNT) {
            val t = i.toDouble() / (CURVE_POINT_COUNT - 1)
            normX[i] = t.toFloat()
            val hz = MIN_PLOT_FREQ_HZ * ratio.pow(t)
            val w = 2.0 * PI * hz / REF_SAMPLE_RATE
            cosW[i] = cos(w)
            cos2W[i] = cos(2.0 * w)
            sinW[i] = sin(w)
            sin2W[i] = sin(2.0 * w)
        }
    }
}

private val SharedCurveLookup = CurveTrigLookupTable()

private val BandNormalizedX: FloatArray = FloatArray(GraphicEqAudioProcessor.BAND_COUNT) { idx ->
    val hz = GraphicEqAudioProcessor.BAND_FREQUENCIES_HZ[idx].toDouble()
    ((ln(hz) - ln(MIN_PLOT_FREQ_HZ)) / (ln(MAX_PLOT_FREQ_HZ) - ln(MIN_PLOT_FREQ_HZ))).toFloat()
}

/**
 * Hardware-inspired 15-band logarithmic frequency response visualizer built on [Modifier.drawWithCache]
 * with precomputed lookup tables and pre-allocated [Path] instances.
 */
@Composable
internal fun GraphicEqCurveCanvas(
    enabled: Boolean,
    passthroughActive: Boolean,
    bandLevelsMb: List<Int>,
    toneBassDb: Float,
    toneTrebleDb: Float,
    clarityEnabled: Boolean,
    bassBoostStrength: Int,
    activeBandIndex: Int?,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = if (enabled && !passthroughActive) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val hairlineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val zeroLineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh

    // Evaluate combined biquad cascade magnitude response ONLY when DSP parameters change
    val responseDb = remember(bandLevelsMb, toneBassDb, toneTrebleDb, clarityEnabled, bassBoostStrength, enabled, passthroughActive) {
        val bandsDb = FloatArray(GraphicEqAudioProcessor.BAND_COUNT) { idx ->
            (bandLevelsMb.getOrNull(idx) ?: 0).coerceIn(-1500, 1500) / 100f
        }
        val bassBoostDb = if (bassBoostStrength > 0) {
            (bassBoostStrength / 1000f) * GraphicEqAudioProcessor.MAX_BASS_BOOST_DB
        } else {
            0f
        }
        val cfg = GraphicEqAudioProcessor.Config(
            version = 1L,
            enabled = true,
            systemEffectsPassthrough = false,
            bandsDb = bandsDb,
            toneBassDb = toneBassDb,
            toneTrebleDb = toneTrebleDb,
            clarityEnabled = clarityEnabled,
            bassBoostDb = bassBoostDb,
        )
        val filters = GraphicEqAudioProcessor.buildFilterTemplates(cfg, REF_SAMPLE_RATE.toInt())
        FloatArray(CURVE_POINT_COUNT) { i ->
            var sum = 0f
            for (f in filters) {
                sum += f.responseDb(
                    SharedCurveLookup.cosW[i],
                    SharedCurveLookup.cos2W[i],
                    SharedCurveLookup.sinW[i],
                    SharedCurveLookup.sin2W[i],
                )
            }
            sum.coerceIn(-15f, 15f)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(surfaceColor.copy(alpha = 0.72f))
            .border(1.dp, hairlineColor, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val padY = 10.dp.toPx()
                    val plotH = (h - padY * 2f).coerceAtLeast(1f)
                    val zeroY = padY + plotH * 0.5f

                    fun dbToY(db: Float): Float {
                        val norm = ((15f - db.coerceIn(-15f, 15f)) / 30f)
                        return padY + norm * plotH
                    }

                    val curvePath = Path()
                    val fillPath = Path()
                    val strokeSpec = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )

                    val ptsX = FloatArray(CURVE_POINT_COUNT) { i -> SharedCurveLookup.normX[i] * w }
                    val ptsY = FloatArray(CURVE_POINT_COUNT) { i -> dbToY(responseDb[i]) }

                    curvePath.moveTo(ptsX[0], ptsY[0])
                    fillPath.moveTo(ptsX[0], zeroY)
                    fillPath.lineTo(ptsX[0], ptsY[0])
                    for (i in 1 until CURVE_POINT_COUNT) {
                        val prevX = ptsX[i - 1]
                        val prevY = ptsY[i - 1]
                        val curX = ptsX[i]
                        val curY = ptsY[i]
                        val midX = (prevX + curX) * 0.5f
                        curvePath.cubicTo(midX, prevY, midX, curY, curX, curY)
                        fillPath.cubicTo(midX, prevY, midX, curY, curX, curY)
                    }
                    fillPath.lineTo(ptsX[CURVE_POINT_COUNT - 1], zeroY)
                    fillPath.close()

                    val fillBrush = Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.24f),
                            accentColor.copy(alpha = 0.02f),
                        ),
                        startY = padY,
                        endY = h - padY,
                    )

                    val bandNodeX = FloatArray(GraphicEqAudioProcessor.BAND_COUNT) { idx -> BandNormalizedX[idx] * w }
                    val bandNodeY = FloatArray(GraphicEqAudioProcessor.BAND_COUNT) { idx ->
                        val db = (bandLevelsMb.getOrNull(idx) ?: 0) / 100f
                        dbToY(db)
                    }
                    val octavesX = FloatArray(GRID_OCTAVES_HZ.size) { idx ->
                        val logX = (ln(GRID_OCTAVES_HZ[idx].toDouble()) - ln(MIN_PLOT_FREQ_HZ)) /
                            (ln(MAX_PLOT_FREQ_HZ) - ln(MIN_PLOT_FREQ_HZ))
                        (logX * w).toFloat()
                    }
                    val dbLinesY = floatArrayOf(dbToY(12f), dbToY(6f), zeroY, dbToY(-6f), dbToY(-12f))
                    val strokePx = 1.dp.toPx()
                    val nodeRadius = 3.dp.toPx()
                    val activeNodeRadius = 5.5.dp.toPx()

                    onDrawBehind {
                        for (i in dbLinesY.indices) {
                            val lineY = dbLinesY[i]
                            drawLine(
                                color = if (i == 2) zeroLineColor else hairlineColor,
                                start = Offset(0f, lineY),
                                end = Offset(w, lineY),
                                strokeWidth = strokePx,
                            )
                        }
                        for (ox in octavesX) {
                            drawLine(
                                color = hairlineColor,
                                start = Offset(ox, padY),
                                end = Offset(ox, h - padY),
                                strokeWidth = strokePx,
                            )
                        }
                        drawPath(path = fillPath, brush = fillBrush)
                        drawPath(path = curvePath, color = accentColor, style = strokeSpec)

                        for (i in bandNodeX.indices) {
                            val isActiveBand = activeBandIndex == i
                            val cx = bandNodeX[i]
                            val cy = bandNodeY[i]
                            if (isActiveBand) {
                                drawCircle(
                                    color = accentColor.copy(alpha = 0.24f),
                                    radius = activeNodeRadius * 1.6f,
                                    center = Offset(cx, cy),
                                )
                            }
                            drawCircle(
                                color = if (isActiveBand) Color.White else accentColor,
                                radius = if (isActiveBand) activeNodeRadius else nodeRadius,
                                center = Offset(cx, cy),
                            )
                        }
                    }
                },
        )

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("20 Hz", "63", "250", "1k", "4k", "16k").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        }
    }
}

/**
 * Horizontally scrollable 15-band ISO graphic equalizer fader rack (25 Hz - 16 kHz).
 * Each column owns a generous 54.dp width, zero-snap detent at 0.0 dB with Ozone haptics,
 * and double-tap-to-zero convenience.
 */
@Composable
internal fun GraphicEqBandFaderStrip(
    bandLevelsMb: List<Int>,
    minMb: Int,
    maxMb: Int,
    enabled: Boolean,
    activeBandIndex: Int?,
    onActiveBandChange: (Int?) -> Unit,
    onBandLevelsChange: (List<Int>) -> Unit,
    onBandLevelsChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberOzoneHaptics()
    val currentLevels by rememberUpdatedState(bandLevelsMb)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        GraphicEqAudioProcessor.BAND_FREQUENCIES_HZ.forEachIndexed { index, hz ->
            val currentVal = (bandLevelsMb.getOrNull(index) ?: 0).coerceIn(minMb, maxMb)
            BandFaderColumn(
                freqLabel = formatHz(hz),
                valueMb = currentVal,
                minMb = minMb,
                maxMb = maxMb,
                enabled = enabled,
                isDragging = activeBandIndex == index,
                onDragStateChange = { dragging ->
                    onActiveBandChange(if (dragging) index else null)
                },
                onZeroCrossingDetent = {
                    haptics.gestureThresholdActivate()
                },
                onDoubleTapReset = {
                    haptics.click()
                    val updated = currentLevels.toMutableList().apply {
                        while (size < GraphicEqAudioProcessor.BAND_COUNT) add(0)
                        set(index, 0)
                    }
                    onBandLevelsChange(updated)
                    onBandLevelsChangeFinished()
                },
                onValueChange = { newMb ->
                    val updated = currentLevels.toMutableList().apply {
                        while (size < GraphicEqAudioProcessor.BAND_COUNT) add(0)
                        set(index, newMb)
                    }
                    onBandLevelsChange(updated)
                },
                onValueChangeFinished = onBandLevelsChangeFinished,
            )
        }
    }
}

@Composable
private fun BandFaderColumn(
    freqLabel: String,
    valueMb: Int,
    minMb: Int,
    maxMb: Int,
    enabled: Boolean,
    isDragging: Boolean,
    onDragStateChange: (Boolean) -> Unit,
    onZeroCrossingDetent: () -> Unit,
    onDoubleTapReset: () -> Unit,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val dbValue = valueMb / 100f
    val normalized = ((valueMb - minMb).toFloat() / (maxMb - minMb).coerceAtLeast(1)).coerceIn(0f, 1f)
    val zeroNorm = ((0 - minMb).toFloat() / (maxMb - minMb).coerceAtLeast(1)).coerceIn(0f, 1f)

    val primary = MaterialTheme.colorScheme.primary
    val activeAccent = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        valueMb < 0 -> MaterialTheme.colorScheme.tertiary
        valueMb > 0 -> primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    var trackHeightPx by remember { mutableIntStateOf(1) }
    val latestValue by rememberUpdatedState(valueMb)
    val density = androidx.compose.ui.platform.LocalDensity.current.density

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
                else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
            )
            .border(
                width = 1.dp,
                color = if (isDragging) activeAccent.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                shape = RoundedCornerShape(16.dp),
            )
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Text(
            text = formatShortDb(dbValue),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = if (valueMb != 0) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (valueMb == 0) MaterialTheme.colorScheme.onSurfaceVariant else activeAccent,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(8.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
                .pointerInput(minMb, maxMb) {
                    detectTapGestures(
                        onDoubleTap = { onDoubleTapReset() },
                        onTap = { tapOffset ->
                            val usableH = (trackHeightPx - 16).coerceAtLeast(1)
                            val fracFromBottom = (1f - ((tapOffset.y - 8f) / usableH)).coerceIn(0f, 1f)
                            val rawMb = (minMb + fracFromBottom * (maxMb - minMb)).roundToInt()
                            val snapped = if (abs(rawMb) <= ZERO_SNAP_THRESHOLD_MB) 0 else rawMb.coerceIn(minMb, maxMb)
                            if (snapped == 0 && latestValue != 0) onZeroCrossingDetent()
                            onValueChange(snapped)
                            onValueChangeFinished()
                        },
                    )
                }
                .pointerInput(minMb, maxMb) {
                    var dragFraction = normalized
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            onDragStateChange(true)
                            val usableH = (trackHeightPx - 16).coerceAtLeast(1)
                            dragFraction = (1f - ((startOffset.y - 8f) / usableH)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onDragStateChange(false)
                            onValueChangeFinished()
                        },
                        onDragCancel = {
                            onDragStateChange(false)
                            onValueChangeFinished()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val usableH = (trackHeightPx - 16).coerceAtLeast(1)
                            dragFraction = (dragFraction - dragAmount / usableH).coerceIn(0f, 1f)
                            val rawMb = (minMb + dragFraction * (maxMb - minMb)).roundToInt()
                            val snapped = if (abs(rawMb) <= ZERO_SNAP_THRESHOLD_MB) {
                                0
                            } else {
                                rawMb.coerceIn(minMb, maxMb)
                            }
                            if (snapped == 0 && latestValue != 0) {
                                onZeroCrossingDetent()
                            }
                            if (snapped != latestValue) {
                                onValueChange(snapped)
                            }
                        },
                    )
                },
        ) {
            // Vertical rail
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
            )

            // Center 0 dB hairline detent notch
            Box(
                modifier = Modifier
                    .width(16.dp)
                    .height(1.5.dp)
                    .offset {
                        val usableH = (trackHeightPx - 16).coerceAtLeast(1)
                        val zeroY = ((1f - zeroNorm) * usableH) - (usableH * 0.5f)
                        IntOffset(0, zeroY.roundToInt())
                    }
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)),
            )

            // Active gain fill bar from 0 dB center to thumb
            if (valueMb != 0) {
                val fillFraction = abs(normalized - zeroNorm).coerceIn(0f, 1f)
                val barTopFrac = 1f - maxOf(normalized, zeroNorm)
                val barBotFrac = 1f - minOf(normalized, zeroNorm)
                val midBarFrac = (barTopFrac + barBotFrac) * 0.5f - 0.5f
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height((((trackHeightPx - 16) * fillFraction) / density).dp.coerceAtLeast(2.dp))
                        .offset {
                            val usableH = (trackHeightPx - 16).coerceAtLeast(1)
                            IntOffset(0, (midBarFrac * usableH).roundToInt())
                        }
                        .clip(CircleShape)
                        .background(activeAccent),
                )
            }

            // Hardware fader cap thumb
            Box(
                modifier = Modifier
                    .offset {
                        val usableH = (trackHeightPx - 16).coerceAtLeast(1)
                        val offsetY = ((1f - normalized) - 0.5f) * usableH
                        IntOffset(0, offsetY.roundToInt())
                    }
                    .width(24.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (valueMb == 0) MaterialTheme.colorScheme.surfaceContainerHighest else activeAccent)
                    .border(
                        width = 1.dp,
                        color = if (isDragging) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(7.dp),
                    ),
            )
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = freqLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
            ),
            color = if (isDragging) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

private fun formatShortDb(db: Float): String {
    val snapped = ((db * 10f).roundToInt() / 10f)
    return when {
        abs(snapped) < 0.05f -> "0.0"
        snapped > 0f -> String.format(java.util.Locale.US, "+%.1f", snapped)
        else -> String.format(java.util.Locale.US, "%.1f", snapped)
    }
}
