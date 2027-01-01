/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.playlist

import kotlin.math.tanh

/**
 * Pure, Android-free layout and interaction math helpers for playlist detail screens.
 */
object PlaylistUiHelpers {
    const val SWIPE_MAX_DRAG_DP = 108f
    const val SWIPE_COMMIT_THRESHOLD_DP = 72f
    const val SWIPE_REVEAL_MIN_SCALE = 0.85f
    const val SWIPE_REVEAL_MAX_SCALE = 1.0f
    const val ARTWORK_MIN_SCALE = 0.88f
    const val ARTWORK_PARALLAX_FACTOR = 0.28f

    data class HeaderParallaxState(
        val artworkTranslationY: Float,
        val artworkScale: Float,
        val artworkAlpha: Float,
        val topBarScrimAlpha: Float,
        val collapseFraction: Float,
    )

    /**
     * Formats total playlist duration into a compact human-readable label suited for tabular display,
     * e.g. `2h 16m`, `42m`, `45s`, or empty string when non-positive.
     */
    fun formatCompactDuration(totalSeconds: Int): String {
        if (totalSeconds <= 0) return ""
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            minutes > 0 -> "${minutes}m"
            else -> "${seconds}s"
        }
    }

    /**
     * Combines a localized track count string (e.g. `"30 tracks"`) with a compact duration label
     * using a middle dot separator when duration is available.
     */
    fun formatPlaylistMetadata(
        trackCountLabel: String,
        totalSeconds: Int,
    ): String {
        val duration = formatCompactDuration(totalSeconds)
        return if (duration.isNotEmpty() && trackCountLabel.isNotBlank()) {
            "$trackCountLabel · $duration"
        } else if (trackCountLabel.isNotBlank()) {
            trackCountLabel
        } else {
            duration
        }
    }

    /**
     * Selects thumbnails for the playlist artwork card.
     * Returns exactly 4 distinct URLs for a 2x2 collage when at least 4 distinct non-blank URLs exist;
     * otherwise returns a single-element list with the best available cover (or empty list if none).
     */
    fun selectCollageThumbnails(
        thumbnails: List<String?>,
        fallbackThumbnail: String? = null,
    ): List<String> {
        val distinct =
            thumbnails
                .asSequence()
                .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
                .distinct()
                .toList()
        if (distinct.size >= 4) {
            return distinct.take(4)
        }
        val single =
            fallbackThumbnail?.trim()?.takeIf(String::isNotEmpty)
                ?: distinct.firstOrNull()
        return if (single != null) listOf(single) else emptyList()
    }

    /**
     * Computes scroll-linked parallax, artwork scale, fade, and pinned top bar scrim alpha.
     */
    fun computeHeaderParallax(
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        headerHeightPx: Float,
    ): HeaderParallaxState {
        val safeHeaderHeight = headerHeightPx.coerceAtLeast(1f)
        val rawFraction =
            if (firstVisibleItemIndex > 0) {
                1f
            } else {
                (firstVisibleItemScrollOffset.coerceAtLeast(0) / safeHeaderHeight).coerceIn(0f, 1f)
            }
        val scale = 1f - ((1f - ARTWORK_MIN_SCALE) * rawFraction)
        val artworkAlpha = (1f - (rawFraction * 1.15f)).coerceIn(0f, 1f)
        val translationY =
            if (firstVisibleItemIndex > 0) {
                safeHeaderHeight * ARTWORK_PARALLAX_FACTOR
            } else {
                firstVisibleItemScrollOffset.coerceAtLeast(0) * ARTWORK_PARALLAX_FACTOR
            }
        val topBarScrimAlpha = ((rawFraction - 0.35f) / 0.45f).coerceIn(0f, 1f)
        return HeaderParallaxState(
            artworkTranslationY = translationY,
            artworkScale = scale,
            artworkAlpha = artworkAlpha,
            topBarScrimAlpha = topBarScrimAlpha,
            collapseFraction = rawFraction,
        )
    }

    /**
     * Applies smooth elastic damping to rightward swipe drag distance.
     * Leftward drags are clamped cleanly to `0f`.
     */
    fun computeDampedSwipeOffset(
        rawDragPx: Float,
        maxDragPx: Float,
    ): Float {
        if (rawDragPx <= 0f || maxDragPx <= 0f) return 0f
        val normalized = rawDragPx / maxDragPx
        return (tanh(normalized.toDouble()).toFloat() * maxDragPx).coerceIn(0f, maxDragPx)
    }

    /**
     * Returns true when a rightward swipe drag has crossed the commit threshold.
     */
    fun shouldCommitPlayNextSwipe(
        dragPx: Float,
        thresholdPx: Float,
    ): Boolean = thresholdPx > 0f && dragPx >= thresholdPx

    /**
     * Scales the revealed "Play Next" pill gently from `0.85f` to `1.0f` as drag approaches the commit threshold.
     */
    fun computeSwipeRevealScale(
        dragPx: Float,
        thresholdPx: Float,
    ): Float {
        if (thresholdPx <= 0f) return SWIPE_REVEAL_MIN_SCALE
        val progress = (dragPx / thresholdPx).coerceIn(0f, 1f)
        return SWIPE_REVEAL_MIN_SCALE + ((SWIPE_REVEAL_MAX_SCALE - SWIPE_REVEAL_MIN_SCALE) * progress)
    }

    /**
     * Computes entrance alpha and translation for staggered first-load animation (clamped to first 8 rows).
     */
    fun computeStaggerDelayMillis(index: Int): Int = (index.coerceIn(0, 8)) * 32

    /**
     * Determines whether the given playlist matches the currently active playback queue.
     */
    fun isPlaylistActive(
        queueTitle: String?,
        playlistTitle: String,
        activeMediaId: String?,
    ): Boolean {
        if (activeMediaId.isNullOrBlank()) return false
        val normalizedQueue = queueTitle?.trim()?.takeIf(String::isNotEmpty) ?: return false
        val normalizedPlaylist = playlistTitle.trim().takeIf(String::isNotEmpty) ?: return false
        return normalizedQueue.equals(normalizedPlaylist, ignoreCase = true)
    }
}
