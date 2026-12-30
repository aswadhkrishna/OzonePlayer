/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import kotlin.math.abs

internal const val DEFAULT_HERO_SCROLL_TRANSITION_DP = 140f
internal const val HERO_PARALLAX_FACTOR = 0.28f
internal const val HERO_HEADER_FADE_MULTIPLIER = 1.4f
internal const val HERO_HEADER_INTERACTION_MIN_ALPHA = 0.1f
internal const val HERO_DIVIDER_THRESHOLD = 0.65f
internal const val HERO_DIVIDER_MAX_ALPHA = 0.10f
internal const val HERO_BACKDROP_MIN_SCALE = 0.97f
internal const val HERO_BACKDROP_MIN_ALPHA = 0.35f

/**
 * Pure Kotlin cubic-bezier solver matching Compose's FastOutSlowInEasing (0.4, 0.0, 0.2, 1.0)
 * so scroll math stays 100% JVM unit-testable with zero Android framework dependencies.
 */
internal fun fastOutSlowIn(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    if (x == 0f || x == 1f) return x

    val x1 = 0.4f
    val y1 = 0.0f
    val x2 = 0.2f
    val y2 = 1.0f

    var lo = 0f
    var hi = 1f
    var u = x
    repeat(12) {
        val inv = 1f - u
        val bezX = 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
        if (abs(bezX - x) < 1e-4f) {
            return bezierCoordinate(u, y1, y2)
        }
        if (bezX < x) lo = u else hi = u
        u = (lo + hi) * 0.5f
    }
    return bezierCoordinate(u, y1, y2)
}

private fun bezierCoordinate(u: Float, p1: Float, p2: Float): Float {
    val inv = 1f - u
    return (3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u).coerceIn(0f, 1f)
}

internal fun computeHeroScrollProgress(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    transitionDistancePx: Float,
    applyEasing: Boolean = true,
): Float {
    if (firstVisibleItemIndex > 0) return 1f
    if (transitionDistancePx <= 0f) return 0f
    val raw = (firstVisibleItemScrollOffset.coerceAtLeast(0).toFloat() / transitionDistancePx)
        .coerceIn(0f, 1f)
    return if (applyEasing) fastOutSlowIn(raw) else raw
}

internal fun computeHeroParallaxTranslationY(
    scrollOffsetPx: Float,
    heroHeightPx: Float,
    factor: Float = HERO_PARALLAX_FACTOR,
): Float {
    val maxOffset = heroHeightPx.coerceAtLeast(0f)
    return scrollOffsetPx.coerceIn(0f, maxOffset) * factor
}

internal fun computeHeroBackdropScale(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return 1f - (1f - HERO_BACKDROP_MIN_SCALE) * p
}

internal fun computeHeroBackdropAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return 1f - (1f - HERO_BACKDROP_MIN_ALPHA) * p
}

internal fun computeTopBarDividerAlpha(
    progress: Float,
    threshold: Float = HERO_DIVIDER_THRESHOLD,
    maxAlpha: Float = HERO_DIVIDER_MAX_ALPHA,
): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= threshold || threshold >= 1f) return 0f
    return ((p - threshold) / (1f - threshold)).coerceIn(0f, 1f) * maxAlpha
}

internal fun computeHomeHeaderAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return (1f - p * HERO_HEADER_FADE_MULTIPLIER).coerceIn(0f, 1f)
}

internal fun computeHomeHeaderInteractionEnabled(alpha: Float): Boolean =
    alpha > HERO_HEADER_INTERACTION_MIN_ALPHA
