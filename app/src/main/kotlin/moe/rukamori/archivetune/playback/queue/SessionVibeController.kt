/*
 * Ozone Player (2026) | Smart Infinity Steering Engine
 * Real-Time Like & Fast-Skip Steering, Cooldown & Session Seed (zero rigid mood buckets)
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.queue

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.beastmode.BeastModeManager
import moe.rukamori.archivetune.db.TrackVibeProfileDao
import moe.rukamori.archivetune.models.MediaMetadata
import java.util.ArrayDeque
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.pow

class SessionVibeController(
    private val ioScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val vibeProfileDao: TrackVibeProfileDao? = null,
    private val isSmartVibeEnabledProvider: () -> Boolean = { true },
    private val isBeastModeActiveProvider: () -> Boolean = { BeastModeManager.isBeastModeActive.value },
) {
    interface HostQueueDelegate {
        fun getCurrentMediaItemIndex(): Int
        fun getMediaItemCount(): Int
        fun getMediaItemAt(index: Int): MediaItem
        fun removeMediaItem(index: Int)
        fun isCuratableQueueActive(): Boolean
        fun isAutoAddedMediaId(mediaId: String): Boolean
        fun isListenTogetherGuest(): Boolean
        fun getRepeatMode(): Int
        fun isSuppressAutoPlayback(): Boolean
        fun hasNextPage(): Boolean
        fun triggerPagination()
        fun triggerAutomixRefill()
        fun triggerQueueRefresh() {}
        fun triggerSoftLikeSteer(likedMetadata: MediaMetadata) {}
    }

    companion object {
        private const val WINDOW_SIZE = 5
        private const val DECAY_FACTOR = 0.72f
        private const val POSITIVE_MIN_LISTEN_MS = 90_000L
        private const val POSITIVE_MIN_RATIO = 0.75f
        private const val EARLY_SKIP_MIN_MS = 500L
        private const val EARLY_SKIP_MAX_MS = 25_000L
        private const val ARTIST_BLOCK_SKIP_THRESHOLD = 2
        private const val CONSECUTIVE_SKIP_REFRESH_THRESHOLD = 2
        private const val ARTIST_BOOST_INCREMENT = 18f
        private const val MIN_UPCOMING_REFILL_THRESHOLD = 4
    }

    private data class VibeSignalEvent(
        val mediaId: String,
        val vibe: SongVibe,
        val energyScore: Int,
        val languageTag: LanguageTag?,
        val weight: Float,
    )

    private val lock = Any()
    private val signalWindow = ArrayDeque<VibeSignalEvent>()
    private val positiveHistory = ArrayDeque<MediaMetadata>()
    private val rejectedIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val rejectedKeys: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val pinnedIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val likedAnchorIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val artistSkipCounts = ConcurrentHashMap<String, Int>()
    private val artistBoosts = ConcurrentHashMap<String, Float>()
    private val consecutiveFastSkips = AtomicInteger(0)

    @Volatile
    private var sessionSeedValue: Long = System.nanoTime()

    @Volatile
    private var hostDelegate: HostQueueDelegate? = null

    @Volatile
    private var lastSeedMetadata: MediaMetadata? = null

    val anchorSeedMetadata: MediaMetadata?
        get() = lastSeedMetadata

    private val _lockMode = MutableStateFlow(VibeLockMode.AUTO_SMART)
    val lockMode: StateFlow<VibeLockMode> = _lockMode.asStateFlow()

    private val _detectedSessionVibe = MutableStateFlow<SongVibe?>(null)
    val detectedSessionVibe: StateFlow<SongVibe?> = _detectedSessionVibe.asStateFlow()

    private val _sessionTarget = MutableStateFlow(
        SessionVibeTarget(
            targetVibe = SongVibe.NEUTRAL,
            targetEnergy = 50,
            lockMode = VibeLockMode.AUTO_SMART,
        ),
    )
    val sessionTarget: StateFlow<SessionVibeTarget> = _sessionTarget.asStateFlow()

    val userPinnedMediaIds: Set<String>
        get() = pinnedIds

    val rejectedMediaIds: Set<String>
        get() = synchronized(rejectedIds) { rejectedIds.toSet() }

    val sessionSeed: Long
        get() = sessionSeedValue

    val blockedArtistKeys: Set<String>
        get() = artistSkipCounts.entries
            .filter { it.value >= ARTIST_BLOCK_SKIP_THRESHOLD }
            .mapTo(mutableSetOf()) { it.key }

    fun artistSkipCountsSnapshot(): Map<String, Int> = HashMap(artistSkipCounts)

    fun artistBoostsSnapshot(): Map<String, Float> = HashMap(artistBoosts)

    fun rotateSessionSeed(): Long {
        val next = System.nanoTime()
        sessionSeedValue = next
        return next
    }

    fun attachHostDelegate(delegate: HostQueueDelegate?) {
        this.hostDelegate = delegate
    }

    fun currentSessionTarget(): SessionVibeTarget {
        val isBeast = isBeastModeActiveProvider()
        val smartEnabled = isSmartVibeEnabledProvider()
        val current = _sessionTarget.value
        val effectiveLock =
            if (!smartEnabled && current.lockMode == VibeLockMode.AUTO_SMART && !isBeast) {
                VibeLockMode.OFF
            } else {
                current.lockMode
            }
        return current.copy(
            lockMode = effectiveLock,
            isBeastMode = isBeast,
            rejectedMediaIds = rejectedMediaIds,
        )
    }

    fun pinUserTracks(items: List<MediaItem>) {
        items.forEach { item ->
            val id = item.mediaId.trim()
            if (id.isNotBlank()) pinnedIds.add(id)
        }
    }

    fun isPinned(mediaId: String?): Boolean = !mediaId.isNullOrBlank() && mediaId in pinnedIds

    fun clearSessionPins() {
        pinnedIds.clear()
    }

    fun onUserStartQueue(
        seed: MediaMetadata?,
        clearPins: Boolean = true,
    ) {
        synchronized(lock) {
            if (clearPins) pinnedIds.clear()
            signalWindow.clear()
            rejectedIds.clear()
            rejectedKeys.clear()
            likedAnchorIds.clear()
            artistSkipCounts.clear()
            artistBoosts.clear()
            consecutiveFastSkips.set(0)
            sessionSeedValue = System.nanoTime()
            lastSeedMetadata = seed
            if (seed != null) {
                val resolved = SongVibeMatcher.resolveTrackVibe(seed)
                signalWindow.addFirst(
                    VibeSignalEvent(
                        mediaId = seed.id,
                        vibe = resolved.vibe,
                        energyScore = resolved.energyScore,
                        languageTag = resolved.languageTag,
                        weight = 1.5f,
                    ),
                )
                recordPositiveHistoryLocked(seed)
            }
            recomputeTargetLocked()
        }
    }

    fun onManualTrackAnchor(metadata: MediaMetadata?) {
        if (metadata == null) return
        synchronized(lock) {
            lastSeedMetadata = metadata
            val resolved = SongVibeMatcher.resolveTrackVibe(metadata)
            signalWindow.removeAll { it.mediaId == metadata.id && it.weight > 0f }
            signalWindow.addFirst(
                VibeSignalEvent(
                    mediaId = metadata.id,
                    vibe = resolved.vibe,
                    energyScore = resolved.energyScore,
                    languageTag = resolved.languageTag,
                    weight = 1.5f,
                ),
            )
            trimWindowLocked()
            recomputeTargetLocked()
        }
    }

    fun onTrackLiked(metadata: MediaMetadata?) {
        if (metadata == null) return
        consecutiveFastSkips.set(0)
        val primaryArtist = SmartQueueCurator.normalizePrimaryArtist(metadata.artists.firstOrNull()?.name)
        if (primaryArtist.isNotEmpty()) {
            artistBoosts[primaryArtist] = (artistBoosts[primaryArtist] ?: 0f) + ARTIST_BOOST_INCREMENT
            artistSkipCounts.remove(primaryArtist)
        }
        if (metadata.id.isNotBlank()) {
            likedAnchorIds.add(metadata.id)
        }
        synchronized(lock) {
            recordPositiveHistoryLocked(metadata)
            lastSeedMetadata = metadata
        }
        val delegate = hostDelegate
        if (delegate != null && !delegate.isListenTogetherGuest() && delegate.isCuratableQueueActive()) {
            delegate.triggerSoftLikeSteer(metadata)
        }
    }

    fun onTrackPlayedEnough(
        metadata: MediaMetadata?,
        listenMs: Long,
        durationMs: Long,
    ): Boolean {
        if (metadata == null) return false
        val reachedDuration = listenMs >= POSITIVE_MIN_LISTEN_MS
        val reachedRatio = durationMs > 0L && (listenMs.toFloat() / durationMs.toFloat()) >= POSITIVE_MIN_RATIO
        if (!reachedDuration && !reachedRatio) return false

        consecutiveFastSkips.set(0)
        val primaryArtist = SmartQueueCurator.normalizePrimaryArtist(metadata.artists.firstOrNull()?.name)
        if (primaryArtist.isNotEmpty()) {
            artistBoosts[primaryArtist] = ((artistBoosts[primaryArtist] ?: 0f) + ARTIST_BOOST_INCREMENT * 0.7f)
                .coerceAtMost(ARTIST_BOOST_INCREMENT * 2f)
        }

        synchronized(lock) {
            val resolved = SongVibeMatcher.resolveTrackVibe(metadata)
            signalWindow.addFirst(
                VibeSignalEvent(
                    mediaId = metadata.id,
                    vibe = resolved.vibe,
                    energyScore = resolved.energyScore,
                    languageTag = resolved.languageTag,
                    weight = 2.0f,
                ),
            )
            trimWindowLocked()
            recordPositiveHistoryLocked(metadata)
            recomputeTargetLocked()
        }
        return true
    }

    fun onTrackSkippedEarly(
        metadata: MediaMetadata?,
        listenMs: Long,
        reason: Int,
        purgeOnMain: Boolean = true,
    ): Boolean {
        if (metadata == null) return false
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) return false
        if (listenMs !in EARLY_SKIP_MIN_MS..EARLY_SKIP_MAX_MS) return false

        val primaryArtist = SmartQueueCurator.normalizePrimaryArtist(metadata.artists.firstOrNull()?.name)
        val normKey = SmartQueueCurator.dedupKey(metadata.title, metadata.artists.firstOrNull()?.name)
        val newArtistSkips = if (primaryArtist.isNotEmpty()) {
            val updated = (artistSkipCounts[primaryArtist] ?: 0) + 1
            artistSkipCounts[primaryArtist] = updated
            updated
        } else {
            0
        }

        QueueCooldownStore.record(
            mediaId = metadata.id,
            title = metadata.title,
            artist = metadata.artists.firstOrNull()?.name,
        )

        synchronized(lock) {
            rejectedIds.add(metadata.id)
            if (normKey.isNotEmpty()) rejectedKeys.add(normKey)
            val resolved = SongVibeMatcher.resolveTrackVibe(metadata)
            if (resolved.vibe != SongVibe.NEUTRAL) {
                signalWindow.addFirst(
                    VibeSignalEvent(
                        mediaId = metadata.id,
                        vibe = resolved.vibe,
                        energyScore = resolved.energyScore,
                        languageTag = resolved.languageTag,
                        weight = -2.5f,
                    ),
                )
                trimWindowLocked()
            }
            recomputeTargetLocked()
        }

        val skipStreak = consecutiveFastSkips.incrementAndGet()
        if (purgeOnMain) {
            purgeIncompatibleUpcoming()
            if (skipStreak >= CONSECUTIVE_SKIP_REFRESH_THRESHOLD) {
                consecutiveFastSkips.set(0)
                hostDelegate?.let { delegate ->
                    if (!delegate.isListenTogetherGuest() && delegate.isCuratableQueueActive()) {
                        delegate.triggerQueueRefresh()
                    }
                }
            }
        }
        return true
    }

    fun onAudioProfileRefined(
        profile: TrackVibeProfile,
        currentPlayingMediaId: String?,
        purgeOnMain: Boolean = true,
    ): Boolean {
        SongVibeMatcher.cacheProfile(profile)
        if (vibeProfileDao != null) {
            ioScope.launch {
                runCatching { vibeProfileDao.upsertVibeProfile(profile.toEntity()) }
            }
        }
        if (currentPlayingMediaId != profile.songId || profile.vibeClass == SongVibe.NEUTRAL) {
            return false
        }
        synchronized(lock) {
            val existing = signalWindow.firstOrNull { it.mediaId == profile.songId && it.weight > 0f }
            if (existing != null) signalWindow.remove(existing)
            signalWindow.addFirst(
                VibeSignalEvent(
                    mediaId = profile.songId,
                    vibe = profile.vibeClass,
                    energyScore = profile.energyScore,
                    languageTag = profile.languageTag,
                    weight = existing?.weight ?: 1.5f,
                ),
            )
            trimWindowLocked()
            recomputeTargetLocked()
        }
        if (!purgeOnMain || currentSessionTarget().lockMode == VibeLockMode.OFF) {
            return false
        }
        return purgeIncompatibleUpcoming() > 0
    }

    fun setUserLockMode(
        mode: VibeLockMode,
        purgeOnMain: Boolean = true,
    ) {
        synchronized(lock) {
            _lockMode.value = mode
            recomputeTargetLocked()
        }
        if (purgeOnMain && mode != VibeLockMode.OFF) {
            purgeIncompatibleUpcoming()
        }
    }

    fun selectBestAutomixSeed(fallback: MediaMetadata?): MediaMetadata? {
        val candidates = synchronized(lock) { positiveHistory.toList() }
        val likedCandidate = candidates.firstOrNull { it.id in likedAnchorIds && it.id !in rejectedIds }
        return likedCandidate
            ?: candidates.firstOrNull { it.id !in rejectedIds }
            ?: fallback
    }

    fun purgeIncompatibleUpcoming(): Int {
        val delegate = hostDelegate ?: return 0
        if (delegate.isListenTogetherGuest()) return 0

        val target = currentSessionTarget()
        val currentIndex = delegate.getCurrentMediaItemIndex()
        val count = delegate.getMediaItemCount()
        if (currentIndex < 0 || currentIndex >= count - 1) return 0

        val isCuratableQueue = delegate.isCuratableQueueActive()
        val isManualLock = target.lockMode == VibeLockMode.MELODY_CHILL || target.lockMode == VibeLockMode.PARTY_BEAST
        val isVibePurgeActive = target.lockMode != VibeLockMode.OFF && SongVibeMatcher.isEnabled
        val targetLang = target.dominantLanguage
        val enforceLanguage =
            isVibePurgeActive &&
                !target.mixLanguages &&
                targetLang != null &&
                targetLang != LanguageTag.OTHER
        val blockedArtists = blockedArtistKeys
        val rejected = rejectedMediaIds
        var removedCount = 0

        for (i in (count - 1) downTo (currentIndex + 1)) {
            val item = delegate.getMediaItemAt(i)
            val mediaId = item.mediaId
            if (mediaId in pinnedIds) continue
            if (!isManualLock && !isCuratableQueue && !delegate.isAutoAddedMediaId(mediaId)) continue

            val artistKey = SmartQueueCurator.normalizePrimaryArtist(item.mediaMetadata.artist?.toString())
            val isRejected = mediaId in rejected || (artistKey.isNotEmpty() && artistKey in blockedArtists)
            val resolvedItem = if (isVibePurgeActive) SongVibeMatcher.resolveTrackVibe(item) else null
            val failsVibeGate =
                resolvedItem != null && !SongVibeMatcher.passesHardVibeGate(resolvedItem, target)
            val failsLanguageGate =
                enforceLanguage &&
                    resolvedItem?.languageTag != null &&
                    resolvedItem.languageTag != LanguageTag.OTHER &&
                    resolvedItem.languageTag != targetLang

            if (isRejected || failsVibeGate || failsLanguageGate) {
                delegate.removeMediaItem(i)
                removedCount++
            }
        }

        if (removedCount > 0) {
            val remainingUpcoming = delegate.getMediaItemCount() - 1 - currentIndex
            if (remainingUpcoming <= MIN_UPCOMING_REFILL_THRESHOLD &&
                !delegate.isSuppressAutoPlayback() &&
                delegate.getRepeatMode() == Player.REPEAT_MODE_OFF
            ) {
                if (delegate.hasNextPage()) {
                    delegate.triggerPagination()
                } else {
                    delegate.triggerAutomixRefill()
                }
            }
        }
        return removedCount
    }

    fun resetForTest() {
        synchronized(lock) {
            signalWindow.clear()
            positiveHistory.clear()
            rejectedIds.clear()
            rejectedKeys.clear()
            pinnedIds.clear()
            likedAnchorIds.clear()
            artistSkipCounts.clear()
            artistBoosts.clear()
            consecutiveFastSkips.set(0)
            sessionSeedValue = System.nanoTime()
            lastSeedMetadata = null
            _lockMode.value = VibeLockMode.AUTO_SMART
            recomputeTargetLocked()
        }
    }

    private fun trimWindowLocked() {
        while (signalWindow.size > WINDOW_SIZE) {
            signalWindow.removeLast()
        }
    }

    private fun recordPositiveHistoryLocked(metadata: MediaMetadata) {
        positiveHistory.removeAll { it.id == metadata.id }
        positiveHistory.addFirst(metadata)
        while (positiveHistory.size > 10) {
            positiveHistory.removeLast()
        }
    }

    private fun recomputeTargetLocked() {
        val vibeScores = mutableMapOf<SongVibe, Float>()
        val langScores = mutableMapOf<LanguageTag, Float>()
        var energyWeightedSum = 0f
        var energyWeightTotal = 0f

        signalWindow.forEachIndexed { age, event ->
            val decay = DECAY_FACTOR.pow(age)
            val effectiveWeight = event.weight * decay
            if (event.vibe != SongVibe.NEUTRAL) {
                vibeScores[event.vibe] = (vibeScores[event.vibe] ?: 0f) + effectiveWeight
            }
            if (event.weight > 0f) {
                energyWeightedSum += event.energyScore * effectiveWeight
                energyWeightTotal += effectiveWeight
                val lang = event.languageTag
                if (lang != null && lang != LanguageTag.OTHER) {
                    langScores[lang] = (langScores[lang] ?: 0f) + effectiveWeight
                }
            }
        }

        val bestPositiveEntry = vibeScores.entries
            .filter { it.value > 0f }
            .maxByOrNull { it.value }

        val targetVibe = bestPositiveEntry?.key ?: SongVibe.NEUTRAL
        val targetEnergy =
            if (energyWeightTotal > 0f) {
                (energyWeightedSum / energyWeightTotal).toInt().coerceIn(0, 100)
            } else {
                targetVibe.defaultEnergyScore
            }
        val dominantLanguage = langScores.maxByOrNull { it.value }?.key
        val mixLanguages = langScores.count { it.value >= 1.0f } >= 2

        val lockMode = _lockMode.value
        val target = SessionVibeTarget(
            targetVibe = targetVibe,
            targetEnergy = targetEnergy,
            dominantLanguage = dominantLanguage,
            vibeScores = vibeScores.toMap(),
            lockMode = lockMode,
            rejectedMediaIds = rejectedMediaIds,
            isBeastMode = isBeastModeActiveProvider(),
            mixLanguages = mixLanguages,
        )
        _sessionTarget.value = target
        _detectedSessionVibe.value =
            when (lockMode) {
                VibeLockMode.OFF -> null
                VibeLockMode.PARTY_BEAST -> SongVibe.POWER_DANCE
                VibeLockMode.MELODY_CHILL -> if (targetVibe.isCalmFamily) targetVibe else SongVibe.LOVE_ROMANTIC
                VibeLockMode.AUTO_SMART -> targetVibe.takeIf { it != SongVibe.NEUTRAL }
            }
    }
}
