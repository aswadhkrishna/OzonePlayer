/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

@Immutable
data class HanabiraWaveConfig(
    val filledStrokeDp: Float = 4.6f,
    val unfilledStrokeDp: Float = 3.2f,
    val amplitudeDp: Float = 5.4f,
    val wavelengthDp: Float = 28.0f,
    val waveSpeed: Float = 1.0f,
    val pausedAmplitudeRatio: Float = 0.45f,
    val pausedSpeedRatio: Float = 0.35f,
    val playheadRadiusDp: Float = 6.2f,
    val orbitScale: Float = 1.0f,
    val harmonicBlend: Float = 0.22f,
    val glowAlpha: Float = 0.28f,
)

object HanabiraDebugStore {
    val config: MutableStateFlow<HanabiraWaveConfig> = MutableStateFlow(HanabiraWaveConfig())

    fun update(transform: (HanabiraWaveConfig) -> HanabiraWaveConfig) {
        config.update(transform)
    }

    fun reset() {
        config.value = HanabiraWaveConfig()
    }

    fun buildAgentPrompt(config: HanabiraWaveConfig): String {
        fun fmt(value: Float): String = String.format(Locale.US, "%.2f", value)
        return buildString {
            appendLine("Lock in these tuned HanabiraWaveSeekBar parameters permanently:")
            appendLine()
            appendLine("```kotlin")
            appendLine("HanabiraWaveConfig(")
            appendLine("    filledStrokeDp = ${fmt(config.filledStrokeDp)}f,")
            appendLine("    unfilledStrokeDp = ${fmt(config.unfilledStrokeDp)}f,")
            appendLine("    amplitudeDp = ${fmt(config.amplitudeDp)}f,")
            appendLine("    wavelengthDp = ${fmt(config.wavelengthDp)}f,")
            appendLine("    waveSpeed = ${fmt(config.waveSpeed)}f,")
            appendLine("    pausedAmplitudeRatio = ${fmt(config.pausedAmplitudeRatio)}f,")
            appendLine("    pausedSpeedRatio = ${fmt(config.pausedSpeedRatio)}f,")
            appendLine("    playheadRadiusDp = ${fmt(config.playheadRadiusDp)}f,")
            appendLine("    orbitScale = ${fmt(config.orbitScale)}f,")
            appendLine("    harmonicBlend = ${fmt(config.harmonicBlend)}f,")
            appendLine("    glowAlpha = ${fmt(config.glowAlpha)}f,")
            appendLine(")")
            appendLine("```")
            appendLine()
            append("Please hardcode these exact values into HanabiraWaveSeekBar.kt (and its defaults) and remove HanabiraDebugTunerOverlay from the Now Playing screen.")
        }
    }
}
