/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SkipClassifierAndSignalsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun conservativeSkipRuleRequiresExplicitTrackSwitchAndShortElapsedTime() {
        val skipped = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 6_000L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_USER_TRACK_SWITCH,
                hadError = false,
                hadInTrackSeek = false,
                wasInterruptedOrPausedOut = false,
            ),
        )
        assertEquals(PlaybackSignalOutcome.SKIPPED, skipped)

        // Sub-500ms transient loading state is ignored
        val transient = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 300L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_USER_TRACK_SWITCH,
                hadError = false,
                hadInTrackSeek = false,
            ),
        )
        assertEquals(PlaybackSignalOutcome.IGNORED, transient)

        // Plays at or above MIN_OBSERVABLE_PLAY_MS (500ms) are evaluated normally
        val shortSkip = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 800L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_USER_TRACK_SWITCH,
                hadError = false,
                hadInTrackSeek = false,
            ),
        )
        assertEquals(PlaybackSignalOutcome.SKIPPED, shortSkip)

        // Listening 45s before switching is a partial listen, not a skip
        val partial = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 45_000L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_USER_TRACK_SWITCH,
                hadError = false,
                hadInTrackSeek = false,
            ),
        )
        assertEquals(PlaybackSignalOutcome.PARTIAL_LISTEN, partial)

        // Listening >= 75% is completed
        val completed = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 160_000L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_AUTO,
                hadError = false,
                hadInTrackSeek = false,
            ),
        )
        assertEquals(PlaybackSignalOutcome.COMPLETED, completed)
    }

    @Test
    fun interruptionsErrorsSeeksAndQueueTransitionsAreNeverCountedAsSkips() {
        val seekEvent = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 5_000L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_USER_TRACK_SWITCH,
                hadError = false,
                hadInTrackSeek = true,
            ),
        )
        assertEquals(PlaybackSignalOutcome.PARTIAL_LISTEN, seekEvent)

        val playbackError = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 5_000L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_USER_TRACK_SWITCH,
                hadError = true,
                hadInTrackSeek = false,
            ),
        )
        assertEquals(PlaybackSignalOutcome.PARTIAL_LISTEN, playbackError)

        val interruption = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 5_000L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_USER_TRACK_SWITCH,
                hadError = false,
                hadInTrackSeek = false,
                wasInterruptedOrPausedOut = true,
            ),
        )
        assertEquals(PlaybackSignalOutcome.PARTIAL_LISTEN, interruption)

        val queueTransition = SkipClassifier.classify(
            PlaybackSessionEvaluationInput(
                playedMs = 5_000L,
                durationMs = 200_000L,
                transitionReason = SkipClassifier.TRANSITION_PLAYLIST_CHANGED,
                hadError = false,
                hadInTrackSeek = false,
            ),
        )
        assertEquals(PlaybackSignalOutcome.PARTIAL_LISTEN, queueTransition)
    }

    @Test
    fun listeningSignalsStorePreventsDoubleCountingAndTracksAffinities() = runTest {
        val file = tempFolder.newFile("signals.json")
        var now = 10_000L
        val store = ListeningSignalsStore(file) { now }

        val completeInput = PlaybackSessionEvaluationInput(
            playedMs = 180_000L,
            durationMs = 200_000L,
            transitionReason = SkipClassifier.TRANSITION_AUTO,
            hadError = false,
            hadInTrackSeek = false,
        )

        // Same session token recorded twice must only count once
        store.recordSessionOutcome(101L, "song_1", listOf("Sushin Shyam"), completeInput)
        store.recordSessionOutcome(101L, "song_1", listOf("Sushin Shyam"), completeInput)

        // Replay under new session token increments count
        now += 200_000L
        store.recordSessionOutcome(102L, "song_1", listOf("Sushin Shyam"), completeInput)

        val snapshot = store.getSnapshot()
        val trackSignal = snapshot.trackSignals["song_1"]!!
        assertEquals(2, trackSignal.playCount)
        assertEquals(2, trackSignal.completedCount)
        assertEquals(0, trackSignal.skipCount)
        assertEquals(360_000L, trackSignal.totalPlayMs)

        val artistSignal = snapshot.artistSignals["sushin shyam"]!!
        assertEquals(2, artistSignal.completedCount)
        assertEquals(360_000L, artistSignal.totalPlayMs)

        // Clear signals resets without touching external stores
        store.clearSignals()
        assertEquals(0, store.getSnapshot().totalCompletedPlays)
    }
}
