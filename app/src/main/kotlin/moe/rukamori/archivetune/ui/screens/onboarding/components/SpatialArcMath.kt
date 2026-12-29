/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

import kotlin.math.abs

/**
 * Pure Kotlin 3D perspective & arc transform math for the Onboarding Spatial Vinyl Arc.
 * Zero Android framework dependencies so every formula is directly JVM unit-testable.
 */
internal data class SpatialArcTransform(
    val scale: Float,
    val rotationYDeg: Float,
    val verticalArcDropFraction: Float,
    val alpha: Float,
    val blurRadiusDp: Float,
)

internal object SpatialArcMath {
    const val MAX_OFFSET = 2f
    const val MIN_SCALE = 0.78f
    const val MAX_ROTATION_Y_DEG = 34f
    const val ROTATION_FACTOR_DEG = -18f
    const val MAX_ARC_DROP_FRACTION = 2.25f
    const val MIN_ALPHA = 0.48f
    const val ALPHA_RANGE = 1.2f
    const val BLUR_DEAD_ZONE = 0.15f
    const val BLUR_SLOPE = 2.6f
    const val MAX_BLUR_DP = 3.5f

    fun computeTransform(pageOffset: Float): SpatialArcTransform {
        val absOffset = abs(pageOffset).coerceIn(0f, MAX_OFFSET)
        val scale = lerp(1.0f, MIN_SCALE, absOffset.coerceAtMost(1f))
        val rotationYDeg = (pageOffset * ROTATION_FACTOR_DEG)
            .coerceIn(-MAX_ROTATION_Y_DEG, MAX_ROTATION_Y_DEG)
        val verticalArcDropFraction = (absOffset * absOffset)
            .coerceAtMost(MAX_ARC_DROP_FRACTION)
        val alpha = lerp(1.0f, MIN_ALPHA, (absOffset / ALPHA_RANGE).coerceIn(0f, 1f))
        val blurRadiusDp = if (absOffset > BLUR_DEAD_ZONE) {
            ((absOffset - BLUR_DEAD_ZONE) * BLUR_SLOPE).coerceAtMost(MAX_BLUR_DP)
        } else {
            0f
        }
        return SpatialArcTransform(
            scale = scale,
            rotationYDeg = rotationYDeg,
            verticalArcDropFraction = verticalArcDropFraction,
            alpha = alpha,
            blurRadiusDp = blurRadiusDp,
        )
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction
}

internal data class VinylArcSlot(
    val index: Int,
    val remoteArtworkUrl: String? = null,
)

/**
 * Merges live unauthenticated trending artwork URLs onto a fixed-size editorial vinyl deck.
 * Always guarantees exactly [deckSize] valid slots so offline launches look intentional.
 */
internal object VinylArcArtworkMerger {
    const val DECK_SIZE = 9

    fun isValidArtworkUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        return trimmed.isNotEmpty() &&
            (trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true))
    }

    fun merge(
        remoteUrls: List<String?>,
        deckSize: Int = DECK_SIZE,
    ): List<VinylArcSlot> {
        val safeSize = deckSize.coerceAtLeast(0)
        val validUnique = remoteUrls
            .asSequence()
            .mapNotNull { raw -> raw?.trim()?.takeIf { isValidArtworkUrl(it) } }
            .distinct()
            .take(safeSize)
            .toList()

        return List(safeSize) { index ->
            VinylArcSlot(
                index = index,
                remoteArtworkUrl = validUnique.getOrNull(index),
            )
        }
    }
}
