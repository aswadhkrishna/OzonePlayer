/*
 * Ozone Player (2026)
 * RemoteMediaTransport adapter for PureChromecastClient (foss flavor).
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import android.os.SystemClock
import androidx.media3.common.C
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.cast.CastProtocol

class PureChromecastTransport(
    private val device: ChromecastDevice,
    private val client: PureChromecastClient = PureChromecastClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RemoteMediaTransport {
    override val deviceId: String = device.id
    override val deviceName: String = device.name
    override val protocol: CastProtocol = CastProtocol.CHROMECAST

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var collectJob: Job? = null
    private var pollJob: Job? = null

    @Volatile
    private var lastIdleDispatchedForLoad = false

    private val _snapshot = MutableStateFlow(RemoteTransportSnapshot())
    override val snapshot: StateFlow<RemoteTransportSnapshot> = _snapshot.asStateFlow()

    override suspend fun connect(): Boolean = withContext(ioDispatcher) {
        val ok = client.connect(device)
        if (!ok) return@withContext false

        collectJob?.cancel()
        collectJob = scope.launch {
            client.playbackState.collectLatest { st ->
                val isPlaying = st.playerState == "PLAYING"
                val isBuffering = st.playerState == "BUFFERING"
                if (isPlaying || isBuffering) {
                    lastIdleDispatchedForLoad = false
                }
                val isFinished = st.playerState == "IDLE" &&
                    st.idleReason == "FINISHED" &&
                    !lastIdleDispatchedForLoad
                if (isFinished) {
                    lastIdleDispatchedForLoad = true
                }
                _snapshot.value = RemoteTransportSnapshot(
                    connected = st.isConnected,
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    isEnded = isFinished,
                    positionMs = st.currentTimeMs,
                    durationMs = if (st.durationMs > 0L) st.durationMs else C.TIME_UNSET,
                    volume = st.volume,
                    updatedAtElapsedMs = SystemClock.elapsedRealtime(),
                )
            }
        }

        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive && _snapshot.value.connected) {
                delay(STATUS_POLL_INTERVAL_MS)
                val snap = _snapshot.value
                if (snap.isPlaying || snap.isBuffering) {
                    client.requestMediaStatus()
                }
            }
        }

        _snapshot.value = RemoteTransportSnapshot(
            connected = true,
            volume = client.playbackState.value.volume,
            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
        true
    }

    override suspend fun load(
        mediaUrl: String,
        mimeType: String,
        title: String,
        artist: String,
        album: String,
        artworkUrl: String?,
        startPositionMs: Long,
        autoplay: Boolean,
    ): Boolean = withContext(ioDispatcher) {
        lastIdleDispatchedForLoad = false
        _snapshot.value = _snapshot.value.copy(
            isBuffering = true,
            isEnded = false,
            positionMs = startPositionMs.coerceAtLeast(0L),
            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
        client.load(
            mediaUrl = mediaUrl,
            mimeType = mimeType,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            startPositionMs = startPositionMs,
            autoplay = autoplay,
        )
    }

    override suspend fun play(): Boolean = withContext(ioDispatcher) {
        client.play()
    }

    override suspend fun pause(): Boolean = withContext(ioDispatcher) {
        client.pause()
    }

    override suspend fun stopMedia(): Boolean = withContext(ioDispatcher) {
        client.stop()
    }

    override suspend fun seekTo(positionMs: Long): Boolean = withContext(ioDispatcher) {
        val ok = client.seek(positionMs)
        if (ok) {
            _snapshot.value = _snapshot.value.copy(
                positionMs = positionMs.coerceAtLeast(0L),
                isEnded = false,
                updatedAtElapsedMs = SystemClock.elapsedRealtime(),
            )
        }
        ok
    }

    override suspend fun setVolume(volume: Float): Boolean = withContext(ioDispatcher) {
        val clamped = volume.coerceIn(0f, 1f)
        val ok = client.setVolume(clamped)
        if (ok) {
            _snapshot.value = _snapshot.value.copy(volume = clamped)
        }
        ok
    }

    override suspend fun disconnect() {
        pollJob?.cancel()
        pollJob = null
        collectJob?.cancel()
        collectJob = null
        withContext(ioDispatcher) {
            client.disconnect()
        }
        _snapshot.value = RemoteTransportSnapshot(connected = false)
    }

    companion object {
        private const val STATUS_POLL_INTERVAL_MS = 2_000L
    }
}
