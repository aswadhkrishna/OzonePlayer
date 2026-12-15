/*
 * Ozone Player (2026) | Adaptive Vibe Queue Engine v2
 * Shared Curation & Over-Fetch Loop Helper
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.queue

import androidx.media3.common.MediaItem
import moe.rukamori.archivetune.db.TrackVibeProfileDao
import moe.rukamori.archivetune.playback.queues.Queue

internal object VibeQueueCurator {
    const val MAX_EXTRA_OVERFETCH_PAGES = 2
    private const val HEAVY_FILTER_DROP_RATIO = 0.75f
    private const val MIN_USABLE_TRACKS = 3

    @Volatile
    private var artistPriorsWarmed = false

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

    suspend fun warmCacheForItems(
        items: List<MediaItem>,
        vibeProfileDao: TrackVibeProfileDao?,
    ) {
        if (vibeProfileDao == null) return
        if (!artistPriorsWarmed) {
            artistPriorsWarmed = true
            SongVibeMatcher.warmArtistPriors(vibeProfileDao)
        }
        if (items.isNotEmpty()) {
            SongVibeMatcher.warmProfiles(items.map { it.mediaId }, vibeProfileDao)
        }
    }

    suspend fun curateItems(
        candidates: List<MediaItem>,
        existingItems: List<MediaItem>,
        sessionVibeController: SessionVibeController,
        vibeProfileDao: TrackVibeProfileDao?,
    ): CurationResult {
        warmCacheForItems(candidates, vibeProfileDao)
        return SongVibeMatcher.curate(
            candidates = candidates,
            target = sessionVibeController.currentSessionTarget(),
            existingItems = existingItems,
            pinnedMediaIds = sessionVibeController.userPinnedMediaIds,
        )
    }

    /**
     * Curates [initialBatch] (if provided) and/or fetches continuation pages via [fetchNextPage],
     * automatically over-fetching up to [MAX_EXTRA_OVERFETCH_PAGES] additional pages when the
     * Hard Vibe Gate drops >75% of candidates leaving <3 usable tracks.
     *
     * Aborts immediately and returns empty if [isStillValid] becomes false (e.g. playGeneration changed).
     */
    suspend fun fetchCuratedPagesWithOverFetch(
        initialBatch: List<MediaItem>? = null,
        hasNextPage: () -> Boolean,
        fetchNextPage: suspend () -> List<MediaItem>,
        isStillValid: () -> Boolean,
        shouldCurate: Boolean,
        sessionVibeController: SessionVibeController,
        vibeProfileDao: TrackVibeProfileDao?,
        existingItems: List<MediaItem>,
    ): List<MediaItem> {
        val accumulated = mutableListOf<MediaItem>()
        var extraPagesFetched = 0

        if (initialBatch != null) {
            if (!isStillValid()) return emptyList()
            if (initialBatch.isNotEmpty()) {
                if (!shouldCurate) {
                    return initialBatch
                }
                val initialResult = curateItems(
                    candidates = initialBatch,
                    existingItems = existingItems,
                    sessionVibeController = sessionVibeController,
                    vibeProfileDao = vibeProfileDao,
                )
                accumulated.addAll(initialResult.accepted)
                val heavilyFiltered =
                    initialResult.dropRatio > HEAVY_FILTER_DROP_RATIO && accumulated.size < MIN_USABLE_TRACKS
                if (!heavilyFiltered && accumulated.isNotEmpty()) {
                    return accumulated
                }
            }
        }

        // Loop condition: if initialBatch was null, fetch primary page (extraPagesFetched == 0) + up to MAX_EXTRA_OVERFETCH_PAGES extra
        val maxLoopSteps = if (initialBatch == null) 1 + MAX_EXTRA_OVERFETCH_PAGES else MAX_EXTRA_OVERFETCH_PAGES
        var steps = 0

        while (hasNextPage() && steps < maxLoopSteps) {
            if (!isStillValid()) return emptyList()
            val rawBatch = fetchNextPage()
            steps++
            if (initialBatch != null || steps > 1) {
                extraPagesFetched++
            }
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
            )
            accumulated.addAll(result.accepted)

            val heavilyFiltered =
                result.dropRatio > HEAVY_FILTER_DROP_RATIO && accumulated.size < MIN_USABLE_TRACKS
            if (!heavilyFiltered && accumulated.isNotEmpty()) {
                break
            }
            if (extraPagesFetched >= MAX_EXTRA_OVERFETCH_PAGES) {
                break
            }
        }

        return accumulated
    }
}
