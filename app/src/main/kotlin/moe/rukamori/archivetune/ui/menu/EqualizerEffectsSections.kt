/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.menu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.playback.EqCapabilities
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

@Composable
internal fun EqualizerBandsSection(
    @Suppress("UNUSED_PARAMETER") caps: EqCapabilities,
    @Suppress("UNUSED_PARAMETER") bandCount: Int,
    bandLevelsMb: List<Int>,
    minMb: Int,
    maxMb: Int,
    eqEnabled: Boolean,
    passthroughActive: Boolean,
    toneBassDb: Float,
    toneTrebleDb: Float,
    clarityEnabled: Boolean,
    bassBoostStrength: Int,
    onResetBands: () -> Unit,
    onBandLevelsChange: (List<Int>) -> Unit,
    onBandLevelsChangeFinished: () -> Unit,
) {
    var activeBandIndex by remember { mutableStateOf<Int?>(null) }

    EqSection(
        title = "15-Band Precision EQ",
        subtitle = "25 Hz – 16 kHz ISO 2/3-octave filter bank (Double-tap band to zero)",
        trailing = {
            TextButton(
                onClick = onResetBands,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(R.string.reset))
            }
        },
    ) {
        GraphicEqCurveCanvas(
            enabled = eqEnabled,
            passthroughActive = passthroughActive,
            bandLevelsMb = bandLevelsMb,
            toneBassDb = toneBassDb,
            toneTrebleDb = toneTrebleDb,
            clarityEnabled = clarityEnabled,
            bassBoostStrength = bassBoostStrength,
            activeBandIndex = activeBandIndex,
        )

        Spacer(Modifier.height(14.dp))

        GraphicEqBandFaderStrip(
            bandLevelsMb = bandLevelsMb,
            minMb = minMb,
            maxMb = maxMb,
            enabled = eqEnabled && !passthroughActive,
            activeBandIndex = activeBandIndex,
            onActiveBandChange = { activeBandIndex = it },
            onBandLevelsChange = onBandLevelsChange,
            onBandLevelsChangeFinished = onBandLevelsChangeFinished,
        )
    }
}

@Composable
internal fun EqualizerEffectsSections(
    preampDb: Float,
    toneBassDb: Float,
    toneTrebleDb: Float,
    balance: Float,
    clarityEnabled: Boolean,
    systemEffectsPassthrough: Boolean,
    bassBoostEnabled: Boolean,
    bassBoostStrengthLocal: Int,
    onPreampChange: (Float) -> Unit,
    onPreampFinished: (Float) -> Unit,
    onToneBassChange: (Float) -> Unit,
    onToneBassFinished: (Float) -> Unit,
    onToneTrebleChange: (Float) -> Unit,
    onToneTrebleFinished: (Float) -> Unit,
    onBalanceChange: (Float) -> Unit,
    onBalanceFinished: (Float) -> Unit,
    onClarityChange: (Boolean) -> Unit,
    onSystemEffectsPassthroughChange: (Boolean) -> Unit,
    onBassBoostEnabledChange: (Boolean) -> Unit,
    onBassBoostStrengthChange: (Int) -> Unit,
    onBassBoostFinished: (Int) -> Unit,
) {
    val haptics = rememberOzoneHaptics()

    EqSection(
        title = "Tone, Headroom & Stage",
        subtitle = "32-bit float shelving, stereo balance & clarity contour with automatic peak headroom",
    ) {
        FloatDspSliderCard(
            label = "Preamp Gain",
            value = preampDb,
            valueRange = -12f..12f,
            valueLabel = String.format(Locale.US, "%+.1f dB", snapZero(preampDb)),
            onZeroCross = { haptics.gestureThresholdActivate() },
            onValueChange = { onPreampChange(snapZero(it, 0.35f)) },
            onValueChangeFinished = { onPreampFinished(snapZero(preampDb, 0.35f)) },
        )

        Spacer(Modifier.height(12.dp))

        FloatDspSliderCard(
            label = "Bass Shelf (120 Hz)",
            value = toneBassDb,
            valueRange = -12f..12f,
            valueLabel = String.format(Locale.US, "%+.1f dB", snapZero(toneBassDb)),
            onZeroCross = { haptics.gestureThresholdActivate() },
            onValueChange = { onToneBassChange(snapZero(it, 0.35f)) },
            onValueChangeFinished = { onToneBassFinished(snapZero(toneBassDb, 0.35f)) },
        )

        Spacer(Modifier.height(12.dp))

        FloatDspSliderCard(
            label = "Treble Shelf (8 kHz)",
            value = toneTrebleDb,
            valueRange = -12f..12f,
            valueLabel = String.format(Locale.US, "%+.1f dB", snapZero(toneTrebleDb)),
            onZeroCross = { haptics.gestureThresholdActivate() },
            onValueChange = { onToneTrebleChange(snapZero(it, 0.35f)) },
            onValueChangeFinished = { onToneTrebleFinished(snapZero(toneTrebleDb, 0.35f)) },
        )

        Spacer(Modifier.height(12.dp))

        FloatDspSliderCard(
            label = "Stereo Balance",
            value = balance,
            valueRange = -1f..1f,
            valueLabel = when {
                abs(balance) < 0.03f -> "Center"
                balance < 0f -> "L ${((-balance) * 100).toInt()}%"
                else -> "R ${(balance * 100).toInt()}%"
            },
            enabled = !systemEffectsPassthrough,
            onZeroCross = { haptics.gestureThresholdActivate() },
            onValueChange = { onBalanceChange(snapZero(it, 0.04f)) },
            onValueChangeFinished = { onBalanceFinished(snapZero(balance, 0.04f)) },
        )

        Spacer(Modifier.height(12.dp))

        Surface(
            color = if (clarityEnabled) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Clarity Contour",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "24 Hz sub-rumble filter, mud cut & crisp upper-mid air",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = clarityEnabled,
                    onCheckedChange = {
                        haptics.click()
                        onClarityChange(it)
                    },
                )
            }
        }
    }

    Spacer(Modifier.height(16.dp))

    EqSection(title = stringResource(R.string.eq_bass_boost)) {
        EqToggleSliderRow(
            enabled = bassBoostEnabled,
            onEnabledChange = onBassBoostEnabledChange,
            value = bassBoostStrengthLocal,
            onValueChange = onBassBoostStrengthChange,
            valueRange = 0..1000,
            formatValue = { "${it / 10}%" },
            onValueChangeFinished = { onBassBoostFinished(bassBoostStrengthLocal) },
        )
    }

    Spacer(Modifier.height(16.dp))

    EqSection(
        title = "External Effects Compatibility",
        subtitle = "Route session broadcasts to Wavelet, JamesDSP, or system audio effects",
    ) {
        Surface(
            color = if (systemEffectsPassthrough) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "System Effects Passthrough",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (systemEffectsPassthrough) {
                            "Internal 15-band DSP bypassed; external EQ session active"
                        } else {
                            "Broadcasts open automatically when internal EQ is off"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = systemEffectsPassthrough,
                    onCheckedChange = {
                        haptics.click()
                        onSystemEffectsPassthroughChange(it)
                    },
                )
            }
        }
    }
}

@Composable
private fun FloatDspSliderCard(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    enabled: Boolean = true,
    onZeroCross: () -> Unit,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        abs(value) > 0.03f -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                enabled = enabled,
                onValueChange = { raw ->
                    val snapped = snapZero(raw, if (valueRange.endInclusive <= 2f) 0.04f else 0.35f)
                    if (snapped == 0f && abs(value) > 0.01f) onZeroCross()
                    onValueChange(snapped)
                },
                onValueChangeFinished = onValueChangeFinished,
                valueRange = valueRange,
            )
        }
    }
}

private fun snapZero(value: Float, threshold: Float = 0.05f): Float =
    if (abs(value) <= threshold) 0f else (round(value * 10f) / 10f)
