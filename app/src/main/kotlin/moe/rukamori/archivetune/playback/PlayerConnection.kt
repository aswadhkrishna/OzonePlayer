/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.C
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import moe.rukamori.archivetune.utils.YTPlayerUtils
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.stateIn
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.constants.PlaybackSource
import moe.rukamori.archivetune.db.entities.codecLabel
import moe.rukamori.archivetune.db.entities.formattedQuality
import moe.rukamori.archivetune.db.entities.sourceBitrateKbps
import moe.rukamori.archivetune.extensions.currentMetadata
import moe.rukamori.archivetune.extensions.getCurrentQueueIndex
import moe.rukamori.archivetune.extensions.getQueueWindows
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.language.AudioLanguage
import moe.rukamori.archivetune.playback.language.LanguageVersionMatch
import moe.rukamori.archivetune.playback.language.SongLanguageMatcher
import moe.rukamori.archivetune.playback.language.SongLanguageRepository
import moe.rukamori.archivetune.playback.language.toMediaMetadata
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.external.isSubsonicMediaIdOrUri
import moe.rukamori.archivetune.playback.MusicService.MusicBinder
import moe.rukamori.archivetune.playback.dsp.PipelineTelemetry
import moe.rukamori.archivetune.playback.dsp.UpgradedStreamOriginStore
import moe.rukamori.archivetune.playback.queue.SongVibe
import moe.rukamori.archivetune.playback.queue.VibeLockMode
import moe.rukamori.archivetune.playback.requestTogetherControl
import moe.rukamori.archivetune.playback.queues.Queue
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.utils.isLocalMediaId
import moe.rukamori.archivetune.utils.reportException
import jakarta.inject.Inject
import kotlin.math.roundToInt


import moe.rukamori.archivetune.playback.dualplay.DualPlayEngine

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerConnection(
    context: Context,
    binder: MusicBinder,
    val database: MusicDatabase,
    val scope: CoroutineScope,
) : Player.Listener {
    private val appContext = context.applicationContext
    val service = binder.service
    val player = service.player
    val localPlayer = service.localPlayer

    /** Dual Play engine — safe to access from UI; null before first access is fine (lazy). */
    val dualPlayEngine: DualPlayEngine get() = service.dualPlayEngine

    val playbackState = MutableStateFlow(player.playbackState)
    private val playWhenReady = MutableStateFlow(player.playWhenReady)
    val playbackParameters = MutableStateFlow(player.playbackParameters)
    val isPlaying =
        combine(playbackState, playWhenReady) { playbackState, playWhenReady ->
            playWhenReady && playbackState != STATE_ENDED
        }.stateIn(
            scope,
            SharingStarted.Lazily,
            player.playWhenReady && player.playbackState != STATE_ENDED,
        )
    val mediaMetadata = service.currentMediaMetadata
    val currentSong =
        mediaMetadata.flatMapLatest { metadata ->
            if (metadata == null) {
                kotlinx.coroutines.flow.flowOf(null)
            } else {
                val cleanSpotifyId = (metadata.spotifyTrackId ?: metadata.id)
                    .removePrefix("spotify:track:")
                    .removePrefix("spotify:")
                    .takeIf { it.isNotBlank() }
                database.songByMetadata(
                    songId = metadata.id,
                    spotifyId = cleanSpotifyId,
                    isrc = metadata.isrc?.takeIf { it.isNotBlank() },
                )
            }
        }
    val currentLyrics =
        mediaMetadata.flatMapLatest { mediaMetadata ->
            database.lyrics(mediaMetadata?.id)
        }
    val currentPlaybackSource = service.currentPlaybackSourceFlow
    val currentFormat =
        combine(
            mediaMetadata,
            service.currentPlaybackSourceFlow,
            service.actualPlaybackSources,
        ) { metadata, selectedSource, actualSources ->
            val id = metadata?.id
            if (id == null) {
                null
            } else {
                val effective = actualSources[id] ?: selectedSource
                id to effective
            }
        }.distinctUntilChanged().flatMapLatest { target ->
            if (target == null) kotlinx.coroutines.flow.flowOf(null)
            else database.formatForSource(target.first, target.second)
        }

    val queueTitle = MutableStateFlow<String?>(null)
    val queueWindows = MutableStateFlow<List<Timeline.Window>>(emptyList())
    val currentMediaItemIndex = MutableStateFlow(-1)
    val currentWindowIndex = MutableStateFlow(-1)

    val shuffleModeEnabled = MutableStateFlow(false)
    val repeatMode = MutableStateFlow(REPEAT_MODE_OFF)

    val canSkipPrevious = MutableStateFlow(true)
    val canSkipNext = MutableStateFlow(true)

    val aodModeEnabled = MutableStateFlow(false)
    val audioFormat = MutableStateFlow<String?>(null)
    val measuredBitrateKbps = MutableStateFlow<Int?>(null)

    val error = MutableStateFlow<PlaybackException?>(null)
    val waitingForNetworkConnection = service.waitingForNetworkConnection
    val queueRestoreCompleted = service.queueRestoreCompleted

    val vibeLockMode: StateFlow<VibeLockMode>
        get() = service.sessionVibeController.lockMode
    val detectedSessionVibe: StateFlow<SongVibe?>
        get() = service.sessionVibeController.detectedSessionVibe
    val isRefreshingQueue: StateFlow<Boolean>
        get() = service.isRefreshingQueue

    fun setVibeLockMode(mode: VibeLockMode) {
        service.setVibeLockMode(mode)
    }

    fun refreshUpcomingQueue() {
        service.refreshUpcomingQueue()
    }

    init {
        player.addListener(this)

        playbackState.value = player.playbackState
        playWhenReady.value = player.playWhenReady
        playbackParameters.value = player.playbackParameters
        queueTitle.value = service.queueTitle
        queueWindows.value = player.getQueueWindows()
        currentWindowIndex.value = player.getCurrentQueueIndex()
        currentMediaItemIndex.value = player.currentMediaItemIndex
        shuffleModeEnabled.value = player.shuffleModeEnabled
        repeatMode.value = player.repeatMode
        if (player.mediaItemCount > 0 && service.currentMediaMetadata.value == null) {
            service.currentMediaMetadata.value = player.currentMetadata
        }
    }

    private var playRequestGeneration = 0L

    fun beginPlayQueueRequest(): Long {
        return synchronized(this) {
            ++playRequestGeneration
        }
    }

    fun playQueue(queue: Queue, userInitiated: Boolean = true) {
        synchronized(this) {
            // ── Dual Play intercept ───────────────────────────────────────────
            // Only user-initiated taps from the in-app UI trigger intercept.
            // External intents, deep links, and background playback triggers pass userInitiated = false.
            if (userInitiated && service.dualPlayEngine.interceptQueue(queue)) return@synchronized

            playRequestGeneration++
            if (moe.rukamori.archivetune.BuildConfig.DEBUG) {
                val mediaId = queue.preloadItem?.id
                    ?: (queue as? moe.rukamori.archivetune.playback.queues.LocalAlbumRadio)?.let { it.albumWithSongs.songs.getOrNull(it.startIndex)?.id }
                    ?: (queue as? moe.rukamori.archivetune.playback.queues.YouTubeQueue)?.endpoint?.videoId
                    ?: PlaybackTiming.lastClickMediaId
                val id = if (mediaId != null && mediaId == PlaybackTiming.lastClickMediaId && PlaybackTiming.lastClickAttemptId > 0L) {
                    PlaybackTiming.lastClickAttemptId
                } else if (mediaId != null) {
                    PlaybackTiming.getAttemptId(mediaId)
                } else {
                    PlaybackTiming.markClick(null)
                }
                PlaybackTiming.log("COMMAND_DISPATCHED", attemptId = id, mediaId = mediaId, extra = "queue=${queue.javaClass.simpleName}")
            }
            service.playQueue(queue)
        }
    }

    fun playQueueIfCurrent(queue: Queue, generation: Long, userInitiated: Boolean = true): Boolean {
        synchronized(this) {
            if (generation != playRequestGeneration) return false
            if (userInitiated && service.dualPlayEngine.interceptQueue(queue)) return true
            playRequestGeneration++
            if (moe.rukamori.archivetune.BuildConfig.DEBUG) {
                val mediaId = queue.preloadItem?.id
                    ?: (queue as? moe.rukamori.archivetune.playback.queues.LocalAlbumRadio)?.let { it.albumWithSongs.songs.getOrNull(it.startIndex)?.id }
                    ?: (queue as? moe.rukamori.archivetune.playback.queues.YouTubeQueue)?.endpoint?.videoId
                    ?: PlaybackTiming.lastClickMediaId
                val id = if (mediaId != null && mediaId == PlaybackTiming.lastClickMediaId && PlaybackTiming.lastClickAttemptId > 0L) {
                    PlaybackTiming.lastClickAttemptId
                } else if (mediaId != null) {
                    PlaybackTiming.getAttemptId(mediaId)
                } else {
                    PlaybackTiming.markClick(null)
                }
                PlaybackTiming.log("COMMAND_DISPATCHED", attemptId = id, mediaId = mediaId, extra = "queue=${queue.javaClass.simpleName} gated")
            }
            service.playQueue(queue)
            return true
        }
    }

    fun startRadioSeamlessly() {
        synchronized(this) {
            playRequestGeneration++
            service.startRadioSeamlessly()
        }
    }

    fun playNext(item: MediaItem) = playNext(listOf(item))

    fun playNext(items: List<MediaItem>) {
        service.playNext(items)
    }

    fun addToQueue(item: MediaItem) = addToQueue(listOf(item))

    fun addToQueue(items: List<MediaItem>) {
        service.addToQueue(items)
    }

    fun clearQueue() {
        synchronized(this) {
            playRequestGeneration++
            service.clearQueue()
        }
    }

    fun playFromVoiceSearch(query: String) {
        synchronized(this) {
            playRequestGeneration++
            service.playFromVoiceSearch(query)
        }
    }

    fun toggleLike() {
        service.toggleLike()
    }

    /**
     * Replaces ONLY the currently playing queue item with [targetItem] (preserving
     * previous and upcoming queue items), seeks to the safe clamped current timestamp,
     * preserves play/pause state, and pre-seeds the bidirectional language cache so
     * switching back is instantaneous.
     */
    fun switchSongLanguage(
        targetItem: LanguageVersionMatch,
        originLanguage: AudioLanguage?,
        siblings: List<LanguageVersionMatch>,
    ): Boolean {
        if (service.dualPlayEngine.isEnabled) return false
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex !in 0 until player.mediaItemCount) return false

        val originMeta = service.currentMediaMetadata.value ?: player.currentMetadata
        val currentPosMs = runCatching { player.currentPosition }.getOrDefault(0L)
        val wasPlaying = player.playWhenReady
        val targetDurationMs =
            if (targetItem.durationMs > 0L) targetItem.durationMs
            else originMeta?.duration?.takeIf { it > 0 }?.let { it * 1000L } ?: 0L
        val safeResumeMs =
            SongLanguageMatcher.computeSafeResumePositionMs(
                currentPositionMs = currentPosMs,
                targetDurationMs = targetDurationMs,
            )

        val originEntry: LanguageVersionMatch? =
            if (originMeta != null && originMeta.id.isNotBlank() && originLanguage != null) {
                LanguageVersionMatch(
                    language = originLanguage,
                    songId = originMeta.id,
                    title = originMeta.title,
                    artists = originMeta.artists.map { it.name },
                    album = originMeta.album?.title,
                    durationMs =
                        player.duration.takeIf { it > 0L }
                            ?: originMeta.duration.takeIf { it > 0 }?.let { it * 1000L }
                            ?: 0L,
                    thumbnailUrl = originMeta.thumbnailUrl,
                    score = 100,
                )
            } else {
                null
            }

        SongLanguageRepository.seedBidirectionalCache(
            origin = originEntry,
            target = targetItem,
            siblings = siblings,
        )

        val newMetadata: MediaMetadata = targetItem.toMediaMetadata()
        val newMediaItem: MediaItem = newMetadata.toMediaItem()

        // Record language hints BEFORE replacing the media item or updating metadata so
        // LyricsDelegate / MusicServiceLifecycle immediately see the target language.
        moe.rukamori.archivetune.lyrics.SongLanguageHintRegistry.put(
            newMetadata.id,
            targetItem.language.label.lowercase(java.util.Locale.ROOT),
        )
        if (originMeta != null && originMeta.id.isNotBlank() && originLanguage != null) {
            moe.rukamori.archivetune.lyrics.SongLanguageHintRegistry.put(
                originMeta.id,
                originLanguage.label.lowercase(java.util.Locale.ROOT),
            )
        }

        player.replaceMediaItem(currentIndex, newMediaItem)
        player.seekTo(currentIndex, safeResumeMs)
        player.prepare()
        player.playWhenReady = wasPlaying

        service.currentMediaMetadata.value = newMetadata
        currentMediaItemIndex.value = player.currentMediaItemIndex
        currentWindowIndex.value = player.getCurrentQueueIndex()
        queueWindows.value = player.getQueueWindows()
        updateCanSkipPreviousAndNext()
        return true
    }

    fun seekToNext() {
        val state = service.togetherSessionState.value as? moe.rukamori.archivetune.together.TogetherSessionState.Joined
        if (state?.role is moe.rukamori.archivetune.together.TogetherRole.Guest) {
            service.requestTogetherControl(moe.rukamori.archivetune.together.ControlAction.SkipNext)
            return
        }
        player.seekToNext()
        player.prepare()
        player.playWhenReady = true
    }

    fun seekToPrevious() {
        val state = service.togetherSessionState.value as? moe.rukamori.archivetune.together.TogetherSessionState.Joined
        if (state?.role is moe.rukamori.archivetune.together.TogetherRole.Guest) {
            service.requestTogetherControl(moe.rukamori.archivetune.together.ControlAction.SkipPrevious)
            return
        }
        player.seekToPrevious()
        player.prepare()
        player.playWhenReady = true
    }

    override fun onPlaybackStateChanged(state: Int) {
        playbackState.value = state
        error.value = player.playerError
        if (state == Player.STATE_READY && measuredBitrateKbps.value == null) {
            refreshMeasuredBitrate()
        }
    }

    override fun onPlayWhenReadyChanged(
        newPlayWhenReady: Boolean,
        reason: Int,
    ) {
        playWhenReady.value = newPlayWhenReady
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        this.playbackParameters.value = playbackParameters
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        measuredBitrateKbps.value = null
        moe.rukamori.archivetune.playback.processor.EnhanceAudioProcessor.currentStreamBitrateKbps = 0
        audioFormat.value = null
        currentMediaItemIndex.value = player.currentMediaItemIndex
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onTimelineChanged(
        timeline: Timeline,
        reason: Int,
    ) {
        queueWindows.value = player.getQueueWindows()
        queueTitle.value = service.queueTitle
        currentMediaItemIndex.value = player.currentMediaItemIndex
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onShuffleModeEnabledChanged(enabled: Boolean) {
        shuffleModeEnabled.value = enabled
        queueWindows.value = player.getQueueWindows()
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onRepeatModeChanged(mode: Int) {
        repeatMode.value = mode
        updateCanSkipPreviousAndNext()
    }

    override fun onPlayerErrorChanged(playbackError: PlaybackException?) {
        if (playbackError != null) {
            val currentItem = player.currentMediaItem
            val currentPos = runCatching { player.currentPosition }.getOrDefault(0L)
            val isJioSaavn = JioSaavnPlaybackFallback.isJioSaavnTrack(currentItem, playbackError)
            if (isJioSaavn &&
                JioSaavnPlaybackFallback.isPrePlaybackSourceError(playbackError, currentPos)
            ) {
                val handled = JioSaavnPlaybackFallback.tryFallback(player, database, scope)
                if (handled) {
                    timber.log.Timber.tag("PlayerConnection").i("JioSaavn early source error automatically retrying next lower quality; suppressing error UI")
                    return
                }

                // If JioSaavn CDN fallback exhausted, seamlessly resolve via YouTube without error dialog
                var title = currentItem?.mediaMetadata?.title?.toString()
                var artist = currentItem?.mediaMetadata?.artist?.toString().orEmpty()
                val mediaId = currentItem?.mediaId.orEmpty()
                timber.log.Timber.tag("PlayerConnection").i("JioSaavn CDN failed; falling back to YouTube for '$title $artist'")
                scope.launch(Dispatchers.IO) {
                    if (title.isNullOrBlank() && mediaId.isNotBlank()) {
                        val dbSong = database.song(mediaId).firstOrNull()
                        title = dbSong?.title
                        artist = dbSong?.artists?.joinToString(", ") { it.name }.orEmpty()
                    }
                    if (!title.isNullOrBlank()) {
                        val query = "$title $artist".trim()
                        val match = runCatching {
                            YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                                ?.items?.filterIsInstance<moe.rukamori.archivetune.innertube.models.SongItem>()?.firstOrNull()
                                ?: YouTube.search(query, YouTube.SearchFilter.FILTER_VIDEO).getOrNull()
                                    ?.items?.filterIsInstance<moe.rukamori.archivetune.innertube.models.SongItem>()?.firstOrNull()
                                ?: YouTube.search(query, null).getOrNull()
                                    ?.items?.filterIsInstance<moe.rukamori.archivetune.innertube.models.SongItem>()?.firstOrNull()
                        }.getOrNull()
                        if (match != null) {
                            withContext(Dispatchers.Main) {
                                playQueue(
                                    YouTubeQueue(
                                        endpoint = match.endpoint ?: WatchEndpoint(videoId = match.id),
                                        preloadItem = match.toMediaMetadata(),
                                    ),
                                )
                            }
                            return@launch
                        }
                    }
                    withContext(Dispatchers.Main) {
                        if (player.hasNextMediaItem()) {
                            player.seekToNextMediaItem()
                            player.prepare()
                            player.play()
                        } else {
                            dismissPlaybackError()
                        }
                    }
                }
                return
            }

            reportException(playbackError)
            if (moe.rukamori.archivetune.BuildConfig.DEBUG) {
                var isLogin = false
                var t: Throwable? = playbackError
                while (t != null) {
                    if (t is YTPlayerUtils.LoginRequiredForPlaybackException) {
                        isLogin = true
                        break
                    }
                    t = t.cause
                }
                if (isLogin) {
                    PlaybackTiming.log(
                        "LOGIN_REQUIRED_MEDIA3_HANDLER",
                        mediaId = player.currentMediaItem?.mediaId,
                        extra = "code=${playbackError.errorCode}",
                    )
                }
            }
        }
        error.value = playbackError
    }

    fun dismissPlaybackError() {
        error.value = null
    }

    override fun onTracksChanged(tracks: Tracks) {
        var foundBitrate = -1
        var foundSampleRate = -1
        var foundMimeType = "UNKNOWN"

        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                val format = group.getTrackFormat(0)
                foundMimeType = format.sampleMimeType?.substringAfter("audio/")?.uppercase() ?: "UNKNOWN"

                var bitrate = format.bitrate
                if (bitrate <= 0) bitrate = format.peakBitrate
                if (bitrate <= 0) bitrate = format.averageBitrate

                foundBitrate = bitrate
                foundSampleRate = format.sampleRate
                val meta = mediaMetadata.value
                PipelineTelemetry.updateSource(
                    format = format,
                    title = meta?.title.orEmpty(),
                    artist = meta?.artists?.joinToString { it.name }.orEmpty(),
                    providerLabel = resolveSourceProviderLabel(meta?.id ?: player.currentMediaItem?.mediaId),
                )
                break
            }
        }

        if (foundMimeType != "UNKNOWN") {
            if (foundBitrate > 0) {
                val kbps = if (foundBitrate > 2000) (foundBitrate / 1000.0).roundToInt() else foundBitrate
                moe.rukamori.archivetune.playback.processor.EnhanceAudioProcessor.currentStreamBitrateKbps = kbps
            }
            updateFormatInfo(foundMimeType, foundBitrate, foundSampleRate)
        }
    }

    private fun refreshMeasuredBitrate() {
        val tracks = player.currentTracks
        var foundBitrate = -1
        var foundSampleRate = -1
        var foundMimeType = "UNKNOWN"

        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                val format = group.getTrackFormat(0)
                foundMimeType = format.sampleMimeType?.substringAfter("audio/")?.uppercase() ?: "UNKNOWN"

                var bitrate = format.bitrate
                if (bitrate <= 0) bitrate = format.peakBitrate
                if (bitrate <= 0) bitrate = format.averageBitrate

                foundBitrate = bitrate
                foundSampleRate = format.sampleRate
                val meta = mediaMetadata.value
                PipelineTelemetry.updateSource(
                    format = format,
                    title = meta?.title.orEmpty(),
                    artist = meta?.artists?.joinToString { it.name }.orEmpty(),
                    providerLabel = resolveSourceProviderLabel(meta?.id ?: player.currentMediaItem?.mediaId),
                )
                break
            }
        }

        if (foundMimeType != "UNKNOWN") {
            if (foundBitrate > 0) {
                val kbps = if (foundBitrate > 2000) (foundBitrate / 1000.0).roundToInt() else foundBitrate
                moe.rukamori.archivetune.playback.processor.EnhanceAudioProcessor.currentStreamBitrateKbps = kbps
            }
            updateFormatInfo(foundMimeType, foundBitrate, foundSampleRate)
        }
    }

    private fun updateFormatInfo(
        foundMimeType: String,
        foundBitrate: Int,
        foundSampleRate: Int,
    ) {
        val isLossless = foundMimeType.contains("FLAC", true) || foundMimeType.contains("ALAC", true)

        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val mediaId = mediaMetadata.value?.id ?: return@launch
            val source = service.actualPlaybackSources.value[mediaId] ?: service.currentPlaybackSource
            val formatEntity = database.getFormatForSource(mediaId, source)

            if (mediaMetadata.value?.id != mediaId) return@launch
            PipelineTelemetry.updateSourceProvider(resolveSourceProviderLabel(mediaId, source, formatEntity))

            if (isLossless) {
                measuredBitrateKbps.value = null
                if (formatEntity != null) {
                    audioFormat.value = "${formatEntity.codecLabel()} | ${formatEntity.formattedQuality()}"
                } else if (foundSampleRate > 0) {
                    val khz = (foundSampleRate / 100.0).roundToInt() / 10.0
                    audioFormat.value = "$foundMimeType | $khz kHz"
                } else {
                    audioFormat.value = foundMimeType
                }
            } else {
                val measuredKbps = when {
                    foundBitrate > 0 -> {
                        if (foundBitrate > 2000) (foundBitrate / 1000.0).roundToInt() else foundBitrate
                    }
                    else -> {
                        val durationSec = mediaMetadata.value?.duration?.takeIf { it > 0 }?.toLong()
                            ?: withContext(Dispatchers.Main) {
                                runCatching { player.duration }.getOrNull()
                            }?.takeIf { it > 0 }?.let { it / 1000L }

                        val targetKey = runCatching { service.resolveTargetDataKey(mediaId, source) }.getOrNull()
                        val contentLength = targetKey?.let { key ->
                            service.contentLengthCache[key]?.takeIf { it > 0L }
                                ?: runCatching {
                                    service.playerCache.getContentMetadata(key).get(androidx.media3.datasource.cache.ContentMetadata.KEY_CONTENT_LENGTH, -1L)
                                }.getOrNull()?.takeIf { it > 0L }
                                ?: runCatching {
                                    service.downloadCache.getContentMetadata(key).get(androidx.media3.datasource.cache.ContentMetadata.KEY_CONTENT_LENGTH, -1L)
                                }.getOrNull()?.takeIf { it > 0L }
                        } ?: formatEntity?.contentLength?.takeIf { it > 0L }

                        if (contentLength != null && contentLength > 0L && durationSec != null && durationSec > 0L) {
                            val bps = (contentLength * 8.0) / durationSec
                            (bps / 1000.0).roundToInt().takeIf { it > 0 }
                        } else null
                    }
                }

                measuredBitrateKbps.value = measuredKbps
                val effKbps = measuredKbps ?: (foundBitrate.takeIf { it > 0 }?.let { if (it > 2000) (it / 1000.0).roundToInt() else it } ?: formatEntity?.sourceBitrateKbps() ?: 0)
                if (effKbps > 0) {
                    moe.rukamori.archivetune.playback.processor.EnhanceAudioProcessor.currentStreamBitrateKbps = effKbps
                }

                if (measuredKbps != null && measuredKbps > 0) {
                    audioFormat.value = "$foundMimeType | ~$measuredKbps kbps"
                } else {
                    audioFormat.value = foundMimeType
                }
            }
        }
    }

    private fun resolveSourceProviderLabel(
        mediaId: String?,
        sourceOverride: PlaybackSource? = null,
        formatEntity: moe.rukamori.archivetune.db.entities.FormatEntity? = null,
    ): String {
        val id = mediaId.orEmpty()
        val storedOrigin = UpgradedStreamOriginStore.get(id)?.provider
        UpgradedStreamOriginStore.providerDisplayLabel(storedOrigin)?.let { return it }

        if (id.startsWith("jiosaavn_")) return "JioSaavn"
        if (isSubsonicMediaIdOrUri(id)) return "Subsonic"
        if (id.isLocalMediaId()) return "Local"

        val source = sourceOverride ?: service.actualPlaybackSources.value[id] ?: service.currentPlaybackSource
        if (source == PlaybackSource.FLAC) {
            return if (formatEntity?.playbackUrl?.contains("saavncdn.com", ignoreCase = true) == true ||
                formatEntity?.mimeType.equals("audio/mp4", ignoreCase = true)
            ) {
                "JioSaavn"
            } else {
                "HiFi"
            }
        }
        return "YouTube"
    }

    private fun updateCanSkipPreviousAndNext() {
        if (!player.currentTimeline.isEmpty) {
            val window =
                player.currentTimeline.getWindow(player.currentMediaItemIndex, Timeline.Window())
            canSkipPrevious.value = player.isCommandAvailable(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) ||
                !window.isLive ||
                player.isCommandAvailable(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            canSkipNext.value = window.isLive &&
                window.isDynamic ||
                player.isCommandAvailable(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        } else {
            canSkipPrevious.value = false
            canSkipNext.value = false
        }
    }

    fun dispose() {
        player.removeListener(this)
    }
}
