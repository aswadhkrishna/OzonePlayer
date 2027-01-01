/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Unified app-wide visual motion tier:
 * - [FULL]: Full AGSL shaders, live Haze/RenderEffect blur, and continuous ambient loops.
 * - [REDUCED_MOTION]: System `ANIMATOR_DURATION_SCALE == 0` or in-app reduced animations —
 *   strictly settles motion with zero continuous frame loops and instant `snap()` transitions.
 */
enum class VisualPerformanceMode {
    FULL,
    REDUCED_MOTION,
}

val LocalVisualPerformanceMode = staticCompositionLocalOf { VisualPerformanceMode.FULL }
val LocalAnimationsDisabled = compositionLocalOf { false }
val LocalMarqueeEnabled = compositionLocalOf { true }
