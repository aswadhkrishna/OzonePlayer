/*
 * Ozone Player (2026) | Smart Queue Curator Bridge
 * Replaces rigid mood-bucket filtering with SmartQueueCurator (dedup, <60s filter,
 * asymmetric Phonk guard, 48h cooldown, seeded jitter & live skip/like steering).
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.queue

import androidx.media3.common.MediaItem
import moe.rukamori.archivetune.db.TrackVibeProfileDao
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.queues.Queue

internal object VibeQueueCurator {
    const val MAX_EXTRA_OVERFETCH_PAGES = 2
    private const val MIN_USABLE_TRACKS = 3

    fun shouldCurateInitial(
        queue: Queue,
        target: SessionVibeTarget,
    ): Boolean {
        if (target.lockMode == VibeLockMode.OFF) return false
        if (target.lockMode == VibeLockMode.MELODY_CHILL || target.lockMode == VibeLockMode.PARTY_BEAST) {
            return true
        }
        return queue.isVibeCuratable
    }

    fun shouldCurateNextPage(
        queue: Queue,
        target: SessionVibeTarget,
    ): Boolean {
        if (target.lockMode == VibeLockMode.OFF) return false
        if (target.lockMode == VibeLockMode.MELODY_CHILL || target.lockMode == VibeLockMode.PARTY_BEAST) {
            return true
        }
        return queue.isNextPageVibeCuratable()
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun warmCacheForItems(
        items: List<MediaItem>,
        vibeProfileDao: TrackVibeProfileDao?,
    ) {
        // No heavy mood-profile DB reads required for lightweight SmartQueueCurator
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun curateItems(
        candidates: List<MediaItem>,
        existingItems: List<MediaItem>,
        sessionVibeController: SessionVibeController,
        vibeProfileDao: TrackVibeProfileDao?,
        seedMetadata: MediaMetadata? = null,
    ): CurationResult {
        val target = sessionVibeController.currentSessionTarget()
        val effectiveSeed = seedMetadata ?: existingItems.lastOrNull()?.metadata

        val accepted =
            if (target.lockMode == VibeLockMode.MELODY_CHILL || target.lockMode == VibeLockMode.PARTY_BEAST) {
                SongVibeMatcher.curate(
                    candidates = candidates,
                    target = target,
                    existingItems = existingItems,
                    pinnedMediaIds = sessionVibeController.userPinnedMediaIds,
                ).accepted
            } else {
                SmartQueueCurator.curate(
                    candidates = candidates,
                    seedMetadata = effectiveSeed,
                    existingItems = existingItems,
                    sessionSeed = sessionVibeController.sessionSeed,
                    blockedIds = sessionVibeController.rejectedMediaIds,
                    blockedArtists = sessionVibeController.blockedArtistKeys,
                    artistSkipCounts = sessionVibeController.artistSkipCountsSnapshot(),
                    artistBoosts = sessionVibeController.artistBoostsSnapshot(),
                )
            }

        return CurationResult(
            accepted = accepted,
            droppedCount = (candidates.size - accepted.size).coerceAtLeast(0),
            totalInput = candidates.size,
        )
    }

    suspend fun fetchCuratedPagesWithOverFetch(
        initialBatch: List<MediaItem>? = null,
        hasNextPage: () -> Boolean,
        fetchNextPage: suspend () -> List<MediaItem>,
        isStillValid: () -> Boolean,
        shouldCurate: Boolean,
        sessionVibeController: SessionVibeController,
        vibeProfileDao: TrackVibeProfileDao?,
        existingItems: List<MediaItem>,
        seedMetadata: MediaMetadata? = null,
    ): List<MediaItem> {
        val accumulated = mutableListOf<MediaItem>()
        var extraPagesFetched = 0

        if (initialBatch != null) {
            if (!isStillValid()) return emptyList()
            if (initialBatch.isNotEmpty()) {
                if (!shouldCurate) return initialBatch
                val initialResult = curateItems(
                    candidates = initialBatch,
                    existingItems = existingItems,
                    sessionVibeController = sessionVibeController,
                    vibeProfileDao = vibeProfileDao,
                    seedMetadata = seedMetadata,
                )
                accumulated.addAll(initialResult.accepted)
                if (accumulated.size >= MIN_USABLE_TRACKS) {
                    return accumulated
                }
            }
        }

        val maxLoopSteps = if (initialBatch == null) 1 + MAX_EXTRA_OVERFETCH_PAGES else MAX_EXTRA_OVERFETCH_PAGES
        var steps = 0

        while (hasNextPage() && steps < maxLoopSteps) {
            if (!isStillValid()) return emptyList()
            val rawBatch = fetchNextPage()
            steps++
            if (initialBatch != null || steps > 1) extraPagesFetched++
            if (!isStillValid()) return emptyList()
            if (rawBatch.isEmpty()) continue

            if (!shouldCurate) {
                accumulated.addAll(rawBatch)
                break
            }

            val result = curateItems(
                candidates = rawBatch,
                existingItems = existingItems + accumulated,
                sessionVibeController = sessionVibeController,
                vibeProfileDao = vibeProfileDao,
                seedMetadata = seedMetadata,
            )
            accumulated.addAll(result.accepted)

            if (accumulated.size >= MIN_USABLE_TRACKS || extraPagesFetched >= MAX_EXTRA_OVERFETCH_PAGES) {
                break
            }
        }

        return accumulated
    }
}
