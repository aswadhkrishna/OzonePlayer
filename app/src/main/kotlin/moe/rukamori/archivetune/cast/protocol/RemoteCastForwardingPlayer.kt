/*
 * Ozone Player (2026)
 * Media3 ForwardingPlayer proxy that seamlessly routes queue playback between the local/GMS
 * delegate Player and any active pure-Kotlin RemoteMediaTransport (DLNA or FOSS Chromecast).
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(UnstableApi::class)

package moe.rukamori.archivetune.cast.protocol

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.cast.CastMediaItemResolver
import timber.log.Timber
import java.util.concurrent.CopyOnWriteArraySet

class RemoteCastForwardingPlayer(
    private val delegate: Player,
    private val mediaPreparer: AndroidCastMediaPreparer,
    private val mediaItemResolver: CastMediaItemResolver,
) : ForwardingPlayer(delegate) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val listeners = CopyOnWriteArraySet<Player.Listener>()

    @Volatile
    private var activeTransport: RemoteMediaTransport? = null

    @Volatile
    private var remotePlayWhenReady: Boolean = true

    @Volatile
    private var lastReportedIsPlaying: Boolean = false

    @Volatile
    private var lastReportedPlaybackState: Int = Player.STATE_IDLE

    @Volatile
    private var lastLoadedIndex: Int = C.INDEX_UNSET

    @Volatile
    private var lastLoadedMediaId: String? = null

    private var transportCollectorJob: Job? = null
    private var loadJob: Job? = null
    private var pendingDisconnectPositionMs: Long = C.TIME_UNSET

    val isRemoteSessionActive: Boolean
        get() = activeTransport != null

    init {
        delegate.addListener(
            object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    notifyListeners { it.onTimelineChanged(timeline, reason) }
                    if (isRemoteSessionActive && currentMediaItemIndex != lastLoadedIndex) {
                        val idx = currentMediaItemIndex
                        if (idx != C.INDEX_UNSET && idx < mediaItemCount) {
                            loadCurrentDelegateItem(startPosMs = 0L, autoplay = remotePlayWhenReady)
                        }
                    }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (!isRemoteSessionActive) {
                        notifyListeners { it.onMediaItemTransition(mediaItem, reason) }
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (!isRemoteSessionActive) {
                        notifyListeners { it.onPlaybackStateChanged(playbackState) }
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!isRemoteSessionActive) {
                        notifyListeners { it.onPlayWhenReadyChanged(playWhenReady, reason) }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isRemoteSessionActive) {
                        notifyListeners { it.onIsPlayingChanged(isPlaying) }
                    }
                }

                override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                    notifyListeners { it.onPlaybackParametersChanged(playbackParameters) }
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    notifyListeners { it.onRepeatModeChanged(repeatMode) }
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    notifyListeners { it.onShuffleModeEnabledChanged(shuffleModeEnabled) }
                }

                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    notifyListeners { it.onMediaMetadataChanged(mediaMetadata) }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    if (!isRemoteSessionActive) {
                        notifyListeners { it.onTracksChanged(tracks) }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (!isRemoteSessionActive) {
                        notifyListeners { it.onPlayerError(error) }
                    }
                }

                override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                    notifyListeners { it.onAvailableCommandsChanged(getAvailableCommands()) }
                }
            },
        )
    }

    fun attachRemoteTransport(transport: RemoteMediaTransport) {
        runOnMain {
            val prev = activeTransport
            if (prev != null && prev !== transport) {
                transportCollectorJob?.cancel()
                scope.launch { prev.disconnect() }
            }

            val startPos = delegate.currentPosition.coerceAtLeast(0L)
            val shouldPlay = delegate.playWhenReady || delegate.isPlaying
            delegate.playWhenReady = false
            delegate.pause()

            activeTransport = transport
            remotePlayWhenReady = shouldPlay
            lastReportedIsPlaying = false
            lastReportedPlaybackState = Player.STATE_BUFFERING
            lastLoadedIndex = C.INDEX_UNSET
            lastLoadedMediaId = null

            transportCollectorJob?.cancel()
            transportCollectorJob = scope.launch {
                transport.snapshot.collectLatest { snap ->
                    onRemoteSnapshot(transport, snap)
                }
            }

            notifyListeners {
                it.onAvailableCommandsChanged(getAvailableCommands())
                it.onPlaybackStateChanged(Player.STATE_BUFFERING)
                it.onPlayWhenReadyChanged(remotePlayWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                it.onIsPlayingChanged(false)
            }

            if (delegate.mediaItemCount > 0 && delegate.currentMediaItemIndex != C.INDEX_UNSET) {
                loadCurrentDelegateItem(startPosMs = startPos, autoplay = shouldPlay)
            }
        }
    }

    fun detachRemoteTransport(resumePositionLocally: Boolean = true) {
        val currentTransport = activeTransport ?: return
        val lastPos = currentPosition.coerceAtLeast(0L)
        activeTransport = null
        transportCollectorJob?.cancel()
        transportCollectorJob = null
        loadJob?.cancel()
        loadJob = null
        lastLoadedIndex = C.INDEX_UNSET
        lastLoadedMediaId = null

        scope.launch {
            runCatching { currentTransport.disconnect() }
            mediaPreparer.stop()
        }

        runOnMain {
            if (resumePositionLocally && delegate.mediaItemCount > 0 && delegate.currentMediaItemIndex != C.INDEX_UNSET) {
                pendingDisconnectPositionMs = lastPos
                runCatching {
                    delegate.playWhenReady = false
                    delegate.seekTo(delegate.currentMediaItemIndex, lastPos)
                }
                pendingDisconnectPositionMs = C.TIME_UNSET
            }
            notifyListeners {
                it.onAvailableCommandsChanged(getAvailableCommands())
                it.onPlaybackStateChanged(delegate.playbackState)
                it.onPlayWhenReadyChanged(delegate.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                it.onIsPlayingChanged(delegate.isPlaying)
            }
        }
    }

    private fun onRemoteSnapshot(
        transport: RemoteMediaTransport,
        snap: RemoteTransportSnapshot,
    ) {
        if (activeTransport !== transport) return
        if (!snap.connected) return

        if (snap.isEnded) {
            handleRemoteTrackEnded()
            return
        }

        val newState = when {
            snap.isBuffering -> Player.STATE_BUFFERING
            else -> Player.STATE_READY
        }
        val newPlaying = snap.isPlaying

        if (newState != lastReportedPlaybackState) {
            lastReportedPlaybackState = newState
            notifyListeners { it.onPlaybackStateChanged(newState) }
        }
        if (newPlaying != lastReportedIsPlaying) {
            lastReportedIsPlaying = newPlaying
            notifyListeners { it.onIsPlayingChanged(newPlaying) }
        }
    }

    private fun handleRemoteTrackEnded() {
        val nextIndex = delegate.nextMediaItemIndex
        if (nextIndex != C.INDEX_UNSET && nextIndex in 0 until delegate.mediaItemCount) {
            val oldPos = currentPosition
            val oldItem = delegate.currentMediaItem
            val oldIndex = delegate.currentMediaItemIndex
            delegate.playWhenReady = false
            delegate.seekTo(nextIndex, 0L)
            val newItem = delegate.currentMediaItem
            notifyListeners {
                it.onPositionDiscontinuity(
                    Player.PositionInfo(null, oldIndex, oldItem, null, oldIndex, oldPos, oldPos, C.INDEX_UNSET, C.INDEX_UNSET),
                    Player.PositionInfo(null, nextIndex, newItem, null, nextIndex, 0L, 0L, C.INDEX_UNSET, C.INDEX_UNSET),
                    Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
                )
                it.onMediaItemTransition(newItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            }
            loadCurrentDelegateItem(startPosMs = 0L, autoplay = true)
        } else {
            remotePlayWhenReady = false
            lastReportedIsPlaying = false
            lastReportedPlaybackState = Player.STATE_ENDED
            notifyListeners {
                it.onIsPlayingChanged(false)
                it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
                it.onPlaybackStateChanged(Player.STATE_ENDED)
            }
        }
    }

    private fun loadCurrentDelegateItem(
        startPosMs: Long,
        autoplay: Boolean,
    ) {
        val transport = activeTransport ?: return
        val index = delegate.currentMediaItemIndex
        val item = delegate.currentMediaItem ?: return
        lastLoadedIndex = index
        lastLoadedMediaId = item.mediaId

        loadJob?.cancel()
        loadJob = scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                mediaPreparer.prepare(item, mediaItemResolver)
            }
            if (prepared == null || activeTransport !== transport) {
                Timber.tag(TAG).w("Unable to prepare local/stream media URL for %s", item.mediaId)
                return@launch
            }
            val meta = item.mediaMetadata
            val title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: item.mediaId
            val artist = meta.artist?.toString().orEmpty()
            val album = meta.albumTitle?.toString().orEmpty()
            transport.load(
                mediaUrl = prepared.streamUrl,
                mimeType = prepared.mimeType,
                title = title,
                artist = artist,
                album = album,
                artworkUrl = prepared.artworkUrl,
                startPositionMs = startPosMs.coerceAtLeast(0L),
                autoplay = autoplay,
            )
        }
    }

    // ── Player Overrides ──────────────────────────────────────────────────────

    override fun addListener(listener: Player.Listener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)
    }

    override fun getPlaybackState(): Int {
        val transport = activeTransport ?: return delegate.playbackState
        val snap = transport.snapshot.value
        return when {
            snap.isEnded -> Player.STATE_ENDED
            snap.isBuffering -> Player.STATE_BUFFERING
            else -> Player.STATE_READY
        }
    }

    override fun getPlayWhenReady(): Boolean =
        if (isRemoteSessionActive) remotePlayWhenReady else delegate.playWhenReady

    override fun isPlaying(): Boolean {
        val transport = activeTransport ?: return delegate.isPlaying
        return transport.snapshot.value.isPlaying
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        val transport = activeTransport
        if (transport == null) {
            delegate.playWhenReady = playWhenReady
            return
        }
        remotePlayWhenReady = playWhenReady
        notifyListeners {
            it.onPlayWhenReadyChanged(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        }
        scope.launch {
            if (playWhenReady) transport.play() else transport.pause()
        }
    }

    override fun play() {
        setPlayWhenReady(true)
    }

    override fun pause() {
        setPlayWhenReady(false)
    }

    override fun stop() {
        val transport = activeTransport
        if (transport == null) {
            delegate.stop()
            return
        }
        scope.launch {
            transport.stopMedia()
        }
        remotePlayWhenReady = false
        lastReportedIsPlaying = false
        notifyListeners {
            it.onIsPlayingChanged(false)
            it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        }
    }

    override fun prepare() {
        if (!isRemoteSessionActive) {
            delegate.prepare()
        } else if (delegate.currentMediaItemIndex != lastLoadedIndex ||
            delegate.currentMediaItem?.mediaId != lastLoadedMediaId
        ) {
            delegate.prepare()
            delegate.playWhenReady = false
            loadCurrentDelegateItem(startPosMs = 0L, autoplay = remotePlayWhenReady)
        }
    }

    override fun getCurrentPosition(): Long {
        val transport = activeTransport ?: return delegate.currentPosition
        val snap = transport.snapshot.value
        val base = snap.positionMs.coerceAtLeast(0L)
        if (!snap.isPlaying || snap.updatedAtElapsedMs <= 0L) return base
        val elapsed = (SystemClock.elapsedRealtime() - snap.updatedAtElapsedMs).coerceAtLeast(0L)
        val estimated = base + elapsed
        val dur = duration
        return if (dur != C.TIME_UNSET && dur > 0L) estimated.coerceAtMost(dur) else estimated
    }

    override fun getContentPosition(): Long = currentPosition

    override fun getDuration(): Long {
        val transport = activeTransport ?: return delegate.duration
        val remoteDur = transport.snapshot.value.durationMs
        return if (remoteDur != C.TIME_UNSET && remoteDur > 0L) remoteDur else delegate.duration
    }

    override fun getContentDuration(): Long = duration

    override fun getBufferedPosition(): Long =
        if (isRemoteSessionActive) currentPosition else delegate.bufferedPosition

    override fun getContentBufferedPosition(): Long = bufferedPosition

    override fun seekTo(positionMs: Long) {
        val transport = activeTransport
        if (transport == null) {
            delegate.seekTo(positionMs)
            return
        }
        val target = positionMs.coerceAtLeast(0L)
        val oldPos = currentPosition
        val idx = delegate.currentMediaItemIndex
        val item = delegate.currentMediaItem
        notifyListeners {
            it.onPositionDiscontinuity(
                Player.PositionInfo(null, idx, item, null, idx, oldPos, oldPos, C.INDEX_UNSET, C.INDEX_UNSET),
                Player.PositionInfo(null, idx, item, null, idx, target, target, C.INDEX_UNSET, C.INDEX_UNSET),
                Player.DISCONTINUITY_REASON_SEEK,
            )
        }
        scope.launch { transport.seekTo(target) }
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        if (!isRemoteSessionActive) {
            delegate.seekTo(mediaItemIndex, positionMs)
            return
        }
        val currentIdx = delegate.currentMediaItemIndex
        if (mediaItemIndex == currentIdx) {
            seekTo(positionMs)
            return
        }
        val oldPos = currentPosition
        val oldItem = delegate.currentMediaItem
        delegate.playWhenReady = false
        delegate.seekTo(mediaItemIndex, 0L)
        val newItem = delegate.currentMediaItem
        notifyListeners {
            it.onPositionDiscontinuity(
                Player.PositionInfo(null, currentIdx, oldItem, null, currentIdx, oldPos, oldPos, C.INDEX_UNSET, C.INDEX_UNSET),
                Player.PositionInfo(null, mediaItemIndex, newItem, null, mediaItemIndex, positionMs.coerceAtLeast(0L), positionMs.coerceAtLeast(0L), C.INDEX_UNSET, C.INDEX_UNSET),
                Player.DISCONTINUITY_REASON_SEEK,
            )
            it.onMediaItemTransition(newItem, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
        }
        loadCurrentDelegateItem(startPosMs = positionMs.coerceAtLeast(0L), autoplay = true)
    }

    override fun seekToDefaultPosition() {
        if (!isRemoteSessionActive) delegate.seekToDefaultPosition() else seekTo(0L)
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        if (!isRemoteSessionActive) delegate.seekToDefaultPosition(mediaItemIndex) else seekTo(mediaItemIndex, 0L)
    }

    override fun seekBack() {
        if (!isRemoteSessionActive) {
            delegate.seekBack()
        } else {
            seekTo((currentPosition - delegate.seekBackIncrement).coerceAtLeast(0L))
        }
    }

    override fun seekForward() {
        if (!isRemoteSessionActive) {
            delegate.seekForward()
        } else {
            val dur = duration
            val target = currentPosition + delegate.seekForwardIncrement
            seekTo(if (dur != C.TIME_UNSET && dur > 0L) target.coerceAtMost(dur) else target)
        }
    }

    override fun seekToNext() {
        if (!isRemoteSessionActive) {
            delegate.seekToNext()
        } else {
            val next = delegate.nextMediaItemIndex
            if (next != C.INDEX_UNSET) seekTo(next, 0L)
        }
    }

    override fun seekToNextMediaItem() = seekToNext()

    override fun seekToPrevious() {
        if (!isRemoteSessionActive) {
            delegate.seekToPrevious()
        } else {
            if (currentPosition > delegate.maxSeekToPreviousPosition) {
                seekTo(0L)
            } else {
                val prev = delegate.previousMediaItemIndex
                if (prev != C.INDEX_UNSET) seekTo(prev, 0L) else seekTo(0L)
            }
        }
    }

    override fun seekToPreviousMediaItem() = seekToPrevious()

    override fun setMediaItem(mediaItem: MediaItem) {
        delegate.setMediaItem(mediaItem)
        if (isRemoteSessionActive) {
            delegate.playWhenReady = false
            loadCurrentDelegateItem(startPosMs = 0L, autoplay = remotePlayWhenReady)
        }
    }

    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
        delegate.setMediaItem(mediaItem, startPositionMs)
        if (isRemoteSessionActive) {
            delegate.playWhenReady = false
            loadCurrentDelegateItem(startPosMs = startPositionMs, autoplay = remotePlayWhenReady)
        }
    }

    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) {
        delegate.setMediaItem(mediaItem, resetPosition)
        if (isRemoteSessionActive) {
            delegate.playWhenReady = false
            loadCurrentDelegateItem(startPosMs = 0L, autoplay = remotePlayWhenReady)
        }
    }

    override fun setMediaItems(mediaItems: List<MediaItem>) {
        delegate.setMediaItems(mediaItems)
        if (isRemoteSessionActive) {
            delegate.playWhenReady = false
            loadCurrentDelegateItem(startPosMs = 0L, autoplay = remotePlayWhenReady)
        }
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
        delegate.setMediaItems(mediaItems, resetPosition)
        if (isRemoteSessionActive) {
            delegate.playWhenReady = false
            loadCurrentDelegateItem(startPosMs = 0L, autoplay = remotePlayWhenReady)
        }
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        delegate.setMediaItems(mediaItems, startIndex, startPositionMs)
        if (isRemoteSessionActive) {
            delegate.playWhenReady = false
            loadCurrentDelegateItem(startPosMs = startPositionMs, autoplay = remotePlayWhenReady)
        }
    }

    override fun getAvailableCommands(): Player.Commands {
        if (!isRemoteSessionActive) return delegate.availableCommands
        return delegate.availableCommands
            .buildUpon()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
            ).build()
    }

    override fun isCommandAvailable(command: Int): Boolean =
        availableCommands.contains(command)

    private inline fun notifyListeners(crossinline block: (Player.Listener) -> Unit) {
        runOnMain {
            for (listener in listeners) {
                runCatching { block(listener) }
            }
        }
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    companion object {
        private const val TAG = "RemoteCastPlayer"
    }
}
