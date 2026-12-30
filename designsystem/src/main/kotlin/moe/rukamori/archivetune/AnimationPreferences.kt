/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Unified app-wide visual performance tier:
 * - [FULL]: Full AGSL shaders, live Haze/RenderEffect blur, and continuous ambient loops.
 * - [CINEMA_LITE]: Battery Saver / low-RAM / in-app reduced animations — skips heavy live GPU
 *   loops & live blurs while preserving lush cached pre-blurred depth, crisp active-word
 *   karaoke highlights, and tactile ~140ms transitions.
 * - [REDUCED_MOTION]: System `ANIMATOR_DURATION_SCALE == 0` — strictly settles all motion with
 *   zero continuous frame loops and instant `snap()` transitions.
 */
enum class VisualPerformanceMode {
    FULL,
    CINEMA_LITE,
    REDUCED_MOTION,
}

val LocalVisualPerformanceMode = staticCompositionLocalOf { VisualPerformanceMode.FULL }
val LocalAnimationsDisabled = compositionLocalOf { false }
val LocalMarqueeEnabled = compositionLocalOf { true }
