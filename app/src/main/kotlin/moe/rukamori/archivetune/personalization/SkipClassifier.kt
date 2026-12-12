/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

/**
 * Pure, deterministic classifier for playback session outcomes.
 *
 * Conservative skip policy:
 * - Only explicit user track-switch transitions ([TRANSITION_USER_TRACK_SWITCH], corresponding
 *   to ExoPlayer's `MEDIA_ITEM_TRANSITION_REASON_SEEK` across items) can qualify as a skip.
 * - Plays shorter than [MIN_OBSERVABLE_PLAY_MS] (1.5s) are ignored as loading/transient artifacts.
 * - Playback errors, audio-focus/pause interruptions, queue replacements, natural endings,
 *   repeats, and sessions with in-track seek events are NEVER counted as skips.
 * - Tracks played >= [MAX_SKIP_ELAPSED_MS] (25s) or >= 25% of known duration are treated as
 *   partial/normal listens rather than skips.
 */
enum class PlaybackSignalOutcome {
    IGNORED,
    COMPLETED,
    PARTIAL_LISTEN,
    SKIPPED,
}

data class PlaybackSessionEvaluationInput(
    val playedMs: Long,
    val durationMs: Long,
    val transitionReason: Int?,
    val hadError: Boolean,
    val hadInTrackSeek: Boolean,
    val wasInterruptedOrPausedOut: Boolean = false,
)

object SkipClassifier {
    const val TRANSITION_AUTO = 1 // Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
    const val TRANSITION_USER_TRACK_SWITCH = 2 // Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
    const val TRANSITION_PLAYLIST_CHANGED = 3 // Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
    const val TRANSITION_REPEAT = 0 // Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT

    const val MIN_OBSERVABLE_PLAY_MS = 1_500L
    const val MAX_SKIP_ELAPSED_MS = 25_000L
    const val MIN_COMPLETION_UNKNOWN_DURATION_MS = 60_000L
    const val MIN_COMPLETION_KNOWN_DURATION_MS = 30_000L
    const val COMPLETION_RATIO = 0.75
    const val SKIP_MAX_RATIO = 0.25

    fun classify(input: PlaybackSessionEvaluationInput): PlaybackSignalOutcome {
        val played = input.playedMs.coerceAtLeast(0L)
        if (played < MIN_OBSERVABLE_PLAY_MS) {
            return PlaybackSignalOutcome.IGNORED
        }

        val duration = input.durationMs
        val isCompleted =
            if (duration > 0L) {
                val threshold = (duration * COMPLETION_RATIO).toLong()
                    .coerceAtLeast(MIN_COMPLETION_KNOWN_DURATION_MS.coerceAtMost(duration))
                played >= threshold
            } else {
                played >= MIN_COMPLETION_UNKNOWN_DURATION_MS
            }

        if (isCompleted) {
            return PlaybackSignalOutcome.COMPLETED
        }

        if (input.hadError || input.hadInTrackSeek || input.wasInterruptedOrPausedOut) {
            return PlaybackSignalOutcome.PARTIAL_LISTEN
        }

        val isExplicitTrackSwitch = input.transitionReason == TRANSITION_USER_TRACK_SWITCH
        if (!isExplicitTrackSwitch) {
            return PlaybackSignalOutcome.PARTIAL_LISTEN
        }

        val skipWindowMs =
            if (duration > 0L) {
                (duration * SKIP_MAX_RATIO).toLong()
                    .coerceIn(5_000L, MAX_SKIP_ELAPSED_MS)
            } else {
                MAX_SKIP_ELAPSED_MS
            }

        return if (played < skipWindowMs) {
            PlaybackSignalOutcome.SKIPPED
        } else {
            PlaybackSignalOutcome.PARTIAL_LISTEN
        }
    }
}
