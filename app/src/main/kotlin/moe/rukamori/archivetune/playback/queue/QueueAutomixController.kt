/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.queue

import androidx.annotation.OptIn
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AutoLoadMoreKey
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.HideVideoKey
import moe.rukamori.archivetune.db.TrackVibeProfileDao
import moe.rukamori.archivetune.extensions.SilentHandler
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.queues.EmptyQueue
import moe.rukamori.archivetune.playback.queues.Queue
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.playback.queues.filterExplicit
import moe.rukamori.archivetune.playback.queues.filterVideo
import moe.rukamori.archivetune.together.TogetherRole
import moe.rukamori.archivetune.together.TogetherSessionState
import moe.rukamori.archivetune.utils.get
import moe.rukamori.archivetune.utils.isLocalMediaId
import timber.log.Timber
import java.util.Collections

@OptIn(UnstableApi::class)
internal class QueueAutomixController(
    private val scope: CoroutineScope,
    private val delegate: Delegate,
    private val dataStore: DataStore<Preferences>? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val sessionVibeController: SessionVibeController? = null,
    private val vibeProfileDao: TrackVibeProfileDao? = null,
) {
    constructor(
        scope: CoroutineScope,
        dataStore: DataStore<Preferences>,
        delegate: Delegate,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        sessionVibeController: SessionVibeController? = null,
        vibeProfileDao: TrackVibeProfileDao? = null,
    ) : this(scope, delegate, dataStore, ioDispatcher, sessionVibeController, vibeProfileDao)

    interface Delegate : ReadOnlyTimelineDelegate {
        var currentQueue: Queue
        var queueTitle: String?

        fun getActiveQueue(): Queue = currentQueue

        fun getCurrentMetadata(): MediaMetadata?
        fun isCurrentSongLocal(): Boolean
        fun isCurrentPlaybackItemLocal(metadata: MediaMetadata): Boolean

        fun getPlaybackState(): Int
        fun getMediaItemAt(index: Int): MediaItem
        fun addMediaItems(items: List<MediaItem>)
        fun addMediaItems(index: Int, items: List<MediaItem>)
        fun removeMediaItem(index: Int)
        fun removeMediaItems(fromIndex: Int, toIndex: Int)
        fun seekToNext()
        fun play()
        fun setSuppressAutoPlayback(suppress: Boolean)
        fun setInfiniteQueueLoading(isLoading: Boolean)
        fun recordAutoAddedMediaId(mediaId: String)
        fun clearAutoAddedMediaIds()

        fun getTogetherSessionState(): Any?
        fun isTogetherApplyingRemote(): Boolean
        fun showTogetherNotice(message: String, key: String)

        fun getString(resId: Int): String
        fun showToast(resId: Int)

        fun getPlayGeneration(): Long = 0L
        fun getRemainingDurationMs(): Long = Long.MAX_VALUE

        val dataStore: DataStore<Preferences>? get() = null
    }

    private var infiniteQueueJob: Job? = null
    private var refreshJob: Job? = null
    @Volatile
    private var isInfiniteQueueLoading = false
    private val _isRefreshingQueue = MutableStateFlow(false)
    val isRefreshingQueue: StateFlow<Boolean> = _isRefreshingQueue.asStateFlow()
    private val autoAddedMediaIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    private val effectiveDataStore: DataStore<Preferences>?
        get() = dataStore ?: delegate.dataStore

    private fun setInfiniteQueueLoading(loading: Boolean) {
        isInfiniteQueueLoading = loading
        delegate.setInfiniteQueueLoading(loading)
    }

    fun startRadioSeamlessly() {
        val joined = delegate.getTogetherSessionState() as? TogetherSessionState.Joined
        when (
            val decision =
                gateStartRadio(
                    role = joined?.role,
                    allowGuestsToControlPlayback = joined?.roomState?.settings?.allowGuestsToControlPlayback ?: false,
                    isApplyingRemote = delegate.isTogetherApplyingRemote(),
                )
        ) {
            is GuestRadioGateDecision.Denied -> {
                delegate.showTogetherNotice(delegate.getString(R.string.not_allowed), key = decision.noticeKey)
                return
            }

            GuestRadioGateDecision.PassThrough -> Unit
        }
        cancelInfiniteQueueBootstrap()
        delegate.setSuppressAutoPlayback(false)
        val currentMediaMetadata = delegate.getCurrentMetadata() ?: return

        val currentMediaId = currentMediaMetadata.id
        if (delegate.isCurrentSongLocal() || currentMediaId.isLocalMediaId()) {
            return
        }

        val targetQueue = delegate.getActiveQueue()
        val generation = delegate.getPlayGeneration()
        val seedMeta = sessionVibeController?.selectBestAutomixSeed(currentMediaMetadata) ?: currentMediaMetadata
        sessionVibeController?.onManualTrackAnchor(seedMeta)
        scope.launch(
            CoroutineExceptionHandler { _, throwable ->
                Timber.e(throwable, "Failed to start radio seamlessly")
            },
        ) {
            val radioQueue =
                YouTubeQueue(
                    endpoint =
                        WatchEndpoint(
                            videoId = seedMeta.id,
                            playlistId = "RDAMVM${seedMeta.id}",
                            params = "wAEB",
                        ),
                    preloadItem = seedMeta,
                    followAutomixPreview = true,
                    useLogin = false,
                )
            val ds = effectiveDataStore
            val hideExplicit = ds?.get(HideExplicitKey, false) ?: false
            val hideVideo = ds?.get(HideVideoKey, false) ?: false
            val initialStatus =
                withContext(ioDispatcher) {
                    radioQueue
                        .getInitialStatus()
                        .filterExplicit(hideExplicit)
                        .filterVideo(hideVideo)
                }
            if (!isActive || delegate.getPlayGeneration() != generation) return@launch
            if (delegate.getActiveQueue() !== targetQueue) return@launch
            val nowMeta = delegate.getCurrentMetadata()
            if (nowMeta?.id != currentMediaId) return@launch

            if (initialStatus.title != null) {
                delegate.queueTitle = initialStatus.title
            }

            // Pool B: Blend relatedEndpoint peer tracks strictly gated against anchor seed vibe & language
            val rawRelatedItems =
                radioQueue.lastRelatedEndpoint?.let { relEp ->
                    withContext(ioDispatcher) {
                        YouTube.related(relEp).getOrNull()?.songs
                            ?.map { it.toMediaItem() }
                            ?.filterExplicit(hideExplicit)
                            ?.filterVideo(hideVideo)
                            .orEmpty()
                    }
                }.orEmpty()
            val relatedItems =
                VibeQueueCurator.filterPoolBBySeedVibe(
                    relatedItems = rawRelatedItems,
                    seedMetadata = seedMeta,
                    sessionTarget = sessionVibeController?.currentSessionTarget(),
                )

            val rawRadioItems =
                (initialStatus.items + relatedItems).filter { item ->
                    item.mediaId != currentMediaId && item.mediaId != seedMeta.id
                }
            val shouldCurate =
                sessionVibeController != null &&
                    VibeQueueCurator.shouldCurateInitial(radioQueue, sessionVibeController.currentSessionTarget())
            val radioItems =
                if (shouldCurate && sessionVibeController != null) {
                    val existing = buildList {
                        add(currentMediaMetadata.toMediaItem())
                        if (seedMeta.id != currentMediaId) add(seedMeta.toMediaItem())
                    }
                    withContext(ioDispatcher) {
                        VibeQueueCurator.fetchCuratedPagesWithOverFetch(
                            initialBatch = rawRadioItems,
                            hasNextPage = { radioQueue.hasNextPage() },
                            fetchNextPage = {
                                radioQueue
                                    .nextPage()
                                    .filterExplicit(hideExplicit)
                                    .filterVideo(hideVideo)
                            },
                            isStillValid = {
                                isActive &&
                                    delegate.getPlayGeneration() == generation &&
                                    delegate.getActiveQueue() === targetQueue &&
                                    delegate.getCurrentMetadata()?.id == currentMediaId
                            },
                            shouldCurate = true,
                            sessionVibeController = sessionVibeController,
                            vibeProfileDao = vibeProfileDao,
                            existingItems = existing,
                            seedMetadata = seedMeta,
                        )
                    }
                } else {
                    rawRadioItems
                }
            if (!isActive || delegate.getPlayGeneration() != generation) return@launch
            if (delegate.getActiveQueue() !== targetQueue) return@launch
            if (delegate.getCurrentMetadata()?.id != currentMediaId) return@launch

            if (radioItems.isNotEmpty()) {
                val latestIndex = delegate.getCurrentMediaItemIndex()
                val itemCount = delegate.getMediaItemCount()

                if (itemCount > latestIndex + 1) {
                    delegate.removeMediaItems(latestIndex + 1, itemCount)
                }

                delegate.addMediaItems(latestIndex + 1, radioItems)
                radioItems.forEach {
                    autoAddedMediaIds.add(it.mediaId)
                    delegate.recordAutoAddedMediaId(it.mediaId)
                }
            } else {
                withContext(Dispatchers.Main) {
                    delegate.showToast(R.string.no_results_found)
                }
            }

            if (!isActive || delegate.getPlayGeneration() != generation || delegate.getActiveQueue() !== targetQueue) return@launch
            val nowMetaAfterToast = delegate.getCurrentMetadata()
            if (nowMetaAfterToast?.id != currentMediaId) return@launch
            delegate.currentQueue = radioQueue
        }
    }

    fun toggleStartRadio() {
        startRadioSeamlessly()
    }

    fun clearAutomix() {
        autoAddedMediaIds.clear()
        delegate.clearAutoAddedMediaIds()
    }

    fun onInfiniteQueueDisabled() {
        cancelInfiniteQueueBootstrap()
        val currentIndex = delegate.getCurrentMediaItemIndex()
        val idsToRemove = synchronized(autoAddedMediaIds) { autoAddedMediaIds.toSet() }
        if (idsToRemove.isEmpty()) {
            return
        }
        for (i in delegate.getMediaItemCount() - 1 downTo 0) {
            if (i == currentIndex) continue
            val item = delegate.getMediaItemAt(i)
            if (item.mediaId in idsToRemove) {
                delegate.removeMediaItem(i)
            }
        }
        autoAddedMediaIds.clear()
        delegate.clearAutoAddedMediaIds()
        delegate.currentQueue = EmptyQueue
    }

    fun onInfiniteQueueEnabled() {
        val joined = delegate.getTogetherSessionState() as? TogetherSessionState.Joined
        if (joined?.role is TogetherRole.Guest && !delegate.isTogetherApplyingRemote()) return
        if (infiniteQueueJob?.isActive == true) return
        val activeQueue = delegate.getActiveQueue()
        if (activeQueue.isContextQueue) {
            if (!activeQueue.isFullyLoaded || activeQueue.isLoadFailed || activeQueue.isContextLoading || activeQueue.hasPendingContextItems || activeQueue.hasNextPage()) {
                return
            }
            if (delegate.getPlaybackState() != Player.STATE_ENDED) {
                return
            }
        }
        val currentMeta = delegate.getCurrentMetadata() ?: return
        if (delegate.isCurrentPlaybackItemLocal(currentMeta)) return
        if (isInfiniteQueueLoading) return
        setInfiniteQueueLoading(true)

        val targetQueue = delegate.getActiveQueue()
        val generation = delegate.getPlayGeneration()
        val seedMeta = sessionVibeController?.selectBestAutomixSeed(currentMeta) ?: currentMeta
        val job =
            scope.launch(start = CoroutineStart.LAZY, context = SilentHandler) {
                try {
                    val ds = effectiveDataStore
                    val hideExplicit = ds?.get(HideExplicitKey, false) ?: false
                    val hideVideo = ds?.get(HideVideoKey, false) ?: false
                    val radioQueue =
                        YouTubeQueue(
                            endpoint =
                                WatchEndpoint(
                                    videoId = seedMeta.id,
                                    playlistId = "RDAMVM${seedMeta.id}",
                                    params = "wAEB",
                                ),
                            preloadItem = seedMeta,
                            followAutomixPreview = true,
                            useLogin = false,
                        )
                    val status = withContext(ioDispatcher) {
                        radioQueue
                            .getInitialStatus()
                            .filterExplicit(hideExplicit)
                            .filterVideo(hideVideo)
                    }
                    if (!isActive || delegate.getPlayGeneration() != generation) return@launch
                    val rawRelatedItems =
                        radioQueue.lastRelatedEndpoint?.let { relEp ->
                            withContext(ioDispatcher) {
                                YouTube.related(relEp).getOrNull()?.songs
                                    ?.map { it.toMediaItem() }
                                    ?.filterExplicit(hideExplicit)
                                    ?.filterVideo(hideVideo)
                                    .orEmpty()
                            }
                        }.orEmpty()
                    val relatedItems =
                        VibeQueueCurator.filterPoolBBySeedVibe(
                            relatedItems = rawRelatedItems,
                            seedMetadata = seedMeta,
                            sessionTarget = sessionVibeController?.currentSessionTarget(),
                        )
                    if (!isActive || delegate.getPlayGeneration() != generation) return@launch
                    val autoLoadMore = ds?.get(AutoLoadMoreKey, true) ?: true
                    if (!autoLoadMore) return@launch
                    val currentActive = delegate.getActiveQueue()
                    if (currentActive !== targetQueue) return@launch
                    if (currentActive.isContextQueue) {
                        if (!currentActive.isFullyLoaded || currentActive.isLoadFailed || currentActive.isContextLoading || currentActive.hasPendingContextItems || currentActive.hasNextPage()) {
                            return@launch
                        }
                        if (delegate.getPlaybackState() != Player.STATE_ENDED) {
                            return@launch
                        }
                    }

                    val count = delegate.getMediaItemCount()
                    val existingItems = (0 until count).map { delegate.getMediaItemAt(it) }
                    val existingIds = existingItems.mapTo(mutableSetOf()) { it.mediaId }
                    val rawItems = (status.items + relatedItems).filter { it.mediaId !in existingIds }

                    val shouldCurate =
                        sessionVibeController != null &&
                            VibeQueueCurator.shouldCurateInitial(radioQueue, sessionVibeController.currentSessionTarget())
                    val newItems =
                        if (shouldCurate && sessionVibeController != null) {
                            withContext(ioDispatcher) {
                                VibeQueueCurator.fetchCuratedPagesWithOverFetch(
                                    initialBatch = rawItems,
                                    hasNextPage = { radioQueue.hasNextPage() },
                                    fetchNextPage = {
                                        radioQueue
                                            .nextPage()
                                            .filterExplicit(hideExplicit)
                                            .filterVideo(hideVideo)
                                    },
                                    isStillValid = {
                                        isActive &&
                                            delegate.getPlayGeneration() == generation &&
                                            delegate.getActiveQueue() === targetQueue
                                    },
                                    shouldCurate = true,
                                    sessionVibeController = sessionVibeController,
                                    vibeProfileDao = vibeProfileDao,
                                    existingItems = existingItems,
                                    seedMetadata = seedMeta,
                                )
                            }
                        } else {
                            rawItems
                        }
                    if (!isActive || delegate.getPlayGeneration() != generation || delegate.getActiveQueue() !== targetQueue) {
                        return@launch
                    }

                    val wasEndedBeforeMutation = delegate.getPlaybackState() == Player.STATE_ENDED

                    if (newItems.isNotEmpty()) {
                        delegate.addMediaItems(newItems)
                        newItems.forEach {
                            autoAddedMediaIds.add(it.mediaId)
                            delegate.recordAutoAddedMediaId(it.mediaId)
                        }
                    }

                    delegate.currentQueue = radioQueue

                    val shouldResume =
                        if (currentActive.isContextQueue) {
                            wasEndedBeforeMutation
                        } else {
                            delegate.getPlaybackState() == Player.STATE_ENDED ||
                                delegate.getMediaItemCount() == delegate.getCurrentMediaItemIndex() + 1
                        }

                    if (shouldResume) {
                        delegate.seekToNext()
                        delegate.play()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Failed to bootstrap auto-queue")
                } finally {
                    val currentJob = coroutineContext[Job]
                    if (infiniteQueueJob === currentJob) {
                        infiniteQueueJob = null
                        setInfiniteQueueLoading(false)
                    }
                }
            }
        infiniteQueueJob = job
        job.start()
    }

    fun cancelInfiniteQueueBootstrap() {
        infiniteQueueJob?.cancel()
        infiniteQueueJob = null
        setInfiniteQueueLoading(false)
    }

    /**
     * 1-tap Queue Refresh:
     * - Keeps the currently playing song playing with ZERO audio interruption
     * - Preserves all manually pinned tracks ("Play Next" / "Add to Queue")
     * - Records dismissed unpinned upcoming items into the 48h cooldown
     * - Rotates sessionSeed and blends anonymous YouTube.next(useLogin = false) + YouTube.related()
     */
    fun refreshUpcomingQueue(
        seedOverride: MediaMetadata? = null,
        preserveNextWhenEndingSoon: Boolean = false,
    ) {
        val joined = delegate.getTogetherSessionState() as? TogetherSessionState.Joined
        if (joined?.role is TogetherRole.Guest && !delegate.isTogetherApplyingRemote()) return

        val currentMeta = delegate.getCurrentMetadata() ?: return
        val seedMeta = seedOverride ?: currentMeta
        if (delegate.isCurrentPlaybackItemLocal(seedMeta) && seedOverride == null) return

        refreshJob?.cancel()
        val currentIndex = delegate.getCurrentMediaItemIndex()
        val count = delegate.getMediaItemCount()
        val pinnedIds = sessionVibeController?.userPinnedMediaIds.orEmpty()
        val endingSoon = preserveNextWhenEndingSoon && delegate.getRemainingDurationMs() in 1L..12_000L
        val startRemoveIdx = if (endingSoon) currentIndex + 2 else currentIndex + 1

        // Record dismissed unpinned upcoming tracks in 48h cooldown before removing
        val dismissedItems = mutableListOf<MediaItem>()
        for (i in (count - 1) downTo startRemoveIdx) {
            if (i !in 0 until delegate.getMediaItemCount()) continue
            val item = delegate.getMediaItemAt(i)
            if (item.mediaId !in pinnedIds) {
                dismissedItems.add(item)
            }
        }
        if (dismissedItems.isNotEmpty() && !preserveNextWhenEndingSoon) {
            QueueCooldownStore.recordAll(dismissedItems)
        }

        // Rotate session seed for guaranteed fresh exploration order
        sessionVibeController?.rotateSessionSeed()

        val generation = delegate.getPlayGeneration()
        val activeMediaId = currentMeta.id
        _isRefreshingQueue.value = true

        refreshJob = scope.launch(
            CoroutineExceptionHandler { _, throwable ->
                Timber.e(throwable, "Failed to refresh upcoming queue")
            },
        ) {
            try {
                val ds = effectiveDataStore
                val hideExplicit = ds?.get(HideExplicitKey, false) ?: false
                val hideVideo = ds?.get(HideVideoKey, false) ?: false
                val radioQueue = YouTubeQueue(
                    endpoint = WatchEndpoint(videoId = seedMeta.id),
                    preloadItem = seedMeta,
                    followAutomixPreview = true,
                    useLogin = false,
                )

                val initialStatus = withContext(ioDispatcher) {
                    radioQueue.getInitialStatus()
                        .filterExplicit(hideExplicit)
                        .filterVideo(hideVideo)
                }
                if (!isActive || delegate.getPlayGeneration() != generation) return@launch
                if (delegate.getCurrentMetadata()?.id != activeMediaId) return@launch

                val relatedItems = radioQueue.lastRelatedEndpoint?.let { relEp ->
                    withContext(ioDispatcher) {
                        YouTube.related(relEp).getOrNull()?.songs
                            ?.map { it.toMediaItem() }
                            ?.filterExplicit(hideExplicit)
                            ?.filterVideo(hideVideo)
                            .orEmpty()
                    }
                }.orEmpty()
                if (!isActive || delegate.getPlayGeneration() != generation) return@launch
                if (delegate.getCurrentMetadata()?.id != activeMediaId) return@launch

                val rawBlended = (initialStatus.items + relatedItems).filter { item ->
                    item.mediaId != activeMediaId && item.mediaId != seedMeta.id
                }

                // Preserve currently playing track and any manually pinned items
                val keptExisting = mutableListOf<MediaItem>()
                val liveCount = delegate.getMediaItemCount()
                for (i in 0 until liveCount) {
                    val item = delegate.getMediaItemAt(i)
                    if (i <= currentIndex || (endingSoon && i == currentIndex + 1) || item.mediaId in pinnedIds) {
                        keptExisting.add(item)
                    }
                }

                val curated = withContext(ioDispatcher) {
                    SmartQueueCurator.curate(
                        candidates = rawBlended,
                        seedMetadata = seedMeta,
                        existingItems = keptExisting,
                        sessionSeed = sessionVibeController?.sessionSeed ?: System.nanoTime(),
                        blockedIds = sessionVibeController?.rejectedMediaIds.orEmpty(),
                        blockedArtists = sessionVibeController?.blockedArtistKeys.orEmpty(),
                        artistSkipCounts = sessionVibeController?.artistSkipCountsSnapshot().orEmpty(),
                        artistBoosts = sessionVibeController?.artistBoostsSnapshot().orEmpty(),
                    )
                }

                if (!isActive || delegate.getPlayGeneration() != generation) return@launch
                if (delegate.getCurrentMetadata()?.id != activeMediaId) return@launch

                if (curated.isNotEmpty()) {
                    // Remove only unpinned auto-generated items after currentIndex (or +1 if ending soon)
                    val latestIdx = delegate.getCurrentMediaItemIndex()
                    val minIdx = if (endingSoon) latestIdx + 2 else latestIdx + 1
                    for (i in (delegate.getMediaItemCount() - 1) downTo minIdx) {
                        val item = delegate.getMediaItemAt(i)
                        if (item.mediaId !in pinnedIds) {
                            delegate.removeMediaItem(i)
                        }
                    }

                    // Insert fresh batch right after the current track (and any immediately preserved next track)
                    val insertAt = (if (endingSoon) latestIdx + 2 else latestIdx + 1)
                        .coerceIn(0, delegate.getMediaItemCount())
                    delegate.addMediaItems(insertAt, curated)
                    curated.forEach { item ->
                        autoAddedMediaIds.add(item.mediaId)
                        delegate.recordAutoAddedMediaId(item.mediaId)
                    }
                    delegate.currentQueue = radioQueue
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (refreshJob === coroutineContext[Job]) {
                    refreshJob = null
                }
                _isRefreshingQueue.value = false
            }
        }
    }
}
