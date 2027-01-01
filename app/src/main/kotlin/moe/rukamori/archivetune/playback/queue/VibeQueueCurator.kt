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
        val effectiveSeed =
            seedMetadata
                ?: sessionVibeController.anchorSeedMetadata
                ?: existingItems.firstOrNull()?.metadata

        val accepted =
            when (target.lockMode) {
                VibeLockMode.OFF -> candidates
                VibeLockMode.MELODY_CHILL, VibeLockMode.PARTY_BEAST -> {
                    SongVibeMatcher.curate(
                        candidates = candidates,
                        target = target,
                        existingItems = existingItems,
                        pinnedMediaIds = sessionVibeController.userPinnedMediaIds,
                    ).accepted
                }
                VibeLockMode.AUTO_SMART -> {
                    // 1. Hygiene & live steering first (dedup, <60s filter, skip blocks, 48h cooldown, Phonk guard).
                    val hygieneFiltered = SmartQueueCurator.curate(
                        candidates = candidates,
                        seedMetadata = effectiveSeed,
                        existingItems = existingItems,
                        sessionSeed = sessionVibeController.sessionSeed,
                        blockedIds = sessionVibeController.rejectedMediaIds,
                        blockedArtists = sessionVibeController.blockedArtistKeys,
                        artistSkipCounts = sessionVibeController.artistSkipCountsSnapshot(),
                        artistBoosts = sessionVibeController.artistBoostsSnapshot(),
                    )

                    // 2. Apply anchor-seed vibe & language curation on top of hygiene-filtered pool.
                    val anchorTarget =
                        if (target.targetVibe == SongVibe.NEUTRAL && effectiveSeed != null) {
                            val resolvedSeed = SongVibeMatcher.resolveTrackVibe(effectiveSeed)
                            target.copy(
                                targetVibe = resolvedSeed.vibe,
                                targetEnergy = resolvedSeed.energyScore,
                                dominantLanguage = target.dominantLanguage ?: resolvedSeed.languageTag,
                            )
                        } else {
                            target
                        }

                    val vibeCurated = SongVibeMatcher.curate(
                        candidates = hygieneFiltered,
                        target = anchorTarget,
                        existingItems = existingItems,
                        pinnedMediaIds = sessionVibeController.userPinnedMediaIds,
                        enabled = true,
                    ).accepted

                    if (vibeCurated.isNotEmpty() || hygieneFiltered.isEmpty()) {
                        vibeCurated
                    } else {
                        // Safe fallback floor: relax energy tolerance first while still respecting
                        // language/vibe compatibility so rare tracks never starve to 0 items.
                        val effectiveVibe = SongVibeMatcher.effectiveTargetVibe(anchorTarget)
                        val targetLang = anchorTarget.dominantLanguage
                        val relaxed = hygieneFiltered
                            .map { item ->
                                val resolved = SongVibeMatcher.resolveTrackVibe(item)
                                val langMatch =
                                    targetLang == null ||
                                        targetLang == LanguageTag.OTHER ||
                                        anchorTarget.mixLanguages ||
                                        resolved.languageTag == null ||
                                        resolved.languageTag == LanguageTag.OTHER ||
                                        resolved.languageTag == targetLang
                                val vibeCompat =
                                    if (effectiveVibe == SongVibe.NEUTRAL) 50
                                    else SongVibeMatcher.getCompatibilityScore(resolved.vibe, effectiveVibe)
                                Triple(item, langMatch, vibeCompat)
                            }
                            .filter { (_, langMatch, vibeCompat) -> langMatch && vibeCompat >= 35 }
                            .sortedByDescending { (_, _, vibeCompat) -> vibeCompat }
                            .map { (item, _, _) -> item }

                        if (relaxed.isNotEmpty()) {
                            relaxed
                        } else {
                            // Absolute last resort: return hygiene-filtered candidates ordered by vibe+language fit.
                            hygieneFiltered.sortedByDescending { item ->
                                val resolved = SongVibeMatcher.resolveTrackVibe(item)
                                val vibeScore =
                                    if (effectiveVibe == SongVibe.NEUTRAL) 50
                                    else SongVibeMatcher.getCompatibilityScore(resolved.vibe, effectiveVibe)
                                val langBonus =
                                    if (targetLang != null && resolved.languageTag == targetLang) 20 else 0
                                vibeScore + langBonus
                            }
                        }
                    }
                }
            }

        return CurationResult(
            accepted = accepted,
            droppedCount = (candidates.size - accepted.size).coerceAtLeast(0),
            rawCount = candidates.size,
        )
    }

    /**
     * Strictly gates secondary Pool B (`YouTube.related`) candidates against the anchor
     * seed track's vibe and language so related recommendations cannot inject clashing songs.
     */
    fun filterPoolBBySeedVibe(
        relatedItems: List<MediaItem>,
        seedMetadata: MediaMetadata?,
        sessionTarget: SessionVibeTarget? = null,
    ): List<MediaItem> {
        if (relatedItems.isEmpty() || seedMetadata == null) return relatedItems
        val seedResolved = SongVibeMatcher.resolveTrackVibe(seedMetadata)
        val effectiveTarget =
            sessionTarget?.takeIf { it.targetVibe != SongVibe.NEUTRAL }
                ?: SessionVibeTarget(
                    targetVibe = seedResolved.vibe,
                    targetEnergy = seedResolved.energyScore,
                    dominantLanguage = seedResolved.languageTag,
                    lockMode = VibeLockMode.AUTO_SMART,
                )
        if (effectiveTarget.lockMode == VibeLockMode.OFF) return relatedItems
        val targetLang = effectiveTarget.dominantLanguage
        val enforceLang =
            !effectiveTarget.mixLanguages &&
                targetLang != null &&
                targetLang != LanguageTag.OTHER

        return relatedItems.filter { item ->
            val resolved = SongVibeMatcher.resolveTrackVibe(item)
            if (!SongVibeMatcher.passesHardVibeGate(resolved, effectiveTarget)) return@filter false
            if (enforceLang &&
                resolved.languageTag != null &&
                resolved.languageTag != LanguageTag.OTHER &&
                resolved.languageTag != targetLang
            ) {
                return@filter false
            }
            true
        }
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
