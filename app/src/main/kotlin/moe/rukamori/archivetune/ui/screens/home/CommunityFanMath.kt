/*
 * Ozone Player (2026)
 * Pure JVM-testable math & metadata helpers for the "From the community" 5-cover fanned card.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import kotlin.math.abs

internal data class CommunityFanCoverTransform(
    val translationXDp: Float,
    val translationYDp: Float,
    val rotationDeg: Float,
    val scale: Float,
    val alpha: Float,
)

internal data class CommunityEditorialSubtitle(
    val statPill: String?,
    val secondarySubtitle: String?,
)

internal object CommunityFanMath {
    private val statTokenRegex =
        Regex("""\b\d+(?:[.,]\d+)?\s*[KMB]?\s*(?:views?|plays?|songs?|tracks?|listeners?)\b""", RegexOption.IGNORE_CASE)

    /**
     * Computes scroll-linked fan angle, spread, scale, and alpha for a side cover tile
     * so swiping the HorizontalPager smoothly fans/breathes the 5-cover stack.
     */
    fun computeSideCoverTransform(
        pageOffset: Float,
        direction: Float,
        isOuter: Boolean,
        peekProgress: Float,
    ): CommunityFanCoverTransform {
        val absOffset = abs(pageOffset).coerceIn(0f, 1f)
        val rawProgress = (peekProgress * (1f - absOffset * 0.85f)).coerceIn(0f, 1f)
        val stageProgress =
            if (isOuter) ((rawProgress - 0.12f) / 0.88f).coerceIn(0f, 1f) else rawProgress

        // Subtle scroll-linked breathing spread & tilt when swiping between cards
        val swipeSpreadBoost = absOffset * (if (isOuter) 10f else 5f)
        val baseX = if (isOuter) 104f else 60f
        val baseY = if (isOuter) 14f else 6f
        val baseRotation = if (isOuter) 14f else 7.5f
        val swipeTilt = pageOffset * (if (isOuter) 3.5f else 2f)
        val minScale = if (isOuter) 0.72f else 0.82f
        val targetScale = if (isOuter) 0.92f else 0.98f
        val minAlpha = if (isOuter) 0.0f else 0.25f
        val maxAlpha = if (isOuter) 0.94f else 1.0f

        return CommunityFanCoverTransform(
            translationXDp = lerpFloat(0f, direction * (baseX + swipeSpreadBoost), stageProgress),
            translationYDp = lerpFloat(0f, baseY, stageProgress),
            rotationDeg = lerpFloat(0f, direction * baseRotation, stageProgress) + swipeTilt,
            scale = lerpFloat(minScale, targetScale, stageProgress),
            alpha = lerpFloat(minAlpha, maxAlpha, stageProgress),
        )
    }

    /**
     * Splits a raw community card subtitle like "Dabzee • 30K views" into a top-end stat pill
     * ("30K views") and a clean bottom subtitle ("Dabzee").
     */
    fun parseEditorialSubtitle(rawSubtitle: String?): CommunityEditorialSubtitle {
        val cleaned = rawSubtitle?.trim().orEmpty()
        if (cleaned.isEmpty()) {
            return CommunityEditorialSubtitle(statPill = null, secondarySubtitle = null)
        }
        val parts =
            cleaned
                .split("•", "·", "|")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        val statPart = parts.firstOrNull { statTokenRegex.containsMatchIn(it) }
        val remaining =
            if (statPart != null) {
                parts.filterNot { it == statPart }.joinToString(" · ").takeIf { it.isNotBlank() }
            } else {
                cleaned
            }
        return CommunityEditorialSubtitle(
            statPill = statPart,
            secondarySubtitle = remaining,
        )
    }

    private fun lerpFloat(
        start: Float,
        end: Float,
        fraction: Float,
    ): Float = start + (end - start) * fraction
}
