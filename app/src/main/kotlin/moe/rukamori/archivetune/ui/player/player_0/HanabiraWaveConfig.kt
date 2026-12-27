/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.runtime.Immutable

/**
 * Permanently locked-in geometry and motion ratios for [HanabiraWaveSeekBar].
 */
@Immutable
internal data class HanabiraWaveConfig(
    val filledStrokeDp: Float = 6.21f,
    val unfilledStrokeDp: Float = 4.44f,
    val amplitudeDp: Float = 3.52f,
    val wavelengthDp: Float = 27.29f,
    val waveSpeed: Float = 2.29f,
    val pausedAmplitudeRatio: Float = 0.46f,
    val pausedSpeedRatio: Float = 0.35f,
    val playheadRadiusDp: Float = 6.20f,
    val orbitScale: Float = 0.89f,
    val harmonicBlend: Float = 0.00f,
    val glowAlpha: Float = 0.00f,
)
