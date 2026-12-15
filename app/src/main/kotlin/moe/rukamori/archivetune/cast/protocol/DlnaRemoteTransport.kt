/*
 * Ozone Player (2026)
 * RemoteMediaTransport implementation backed by pure-Kotlin DlnaRendererClient.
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.cast.CastProtocol

class DlnaRemoteTransport(
    private val device: DlnaRendererDevice,
    private val client: DlnaRendererClient = DlnaRendererClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RemoteMediaTransport {
    override val deviceId: String = device.id
    override val deviceName: String = device.name
    override val protocol: CastProtocol = CastProtocol.DLNA

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var pollJob: Job? = null

    @Volatile
    private var hasSeenPlayingOrTransitioning = false

    private val _snapshot = MutableStateFlow(RemoteTransportSnapshot())
    override val snapshot: StateFlow<RemoteTransportSnapshot> = _snapshot.asStateFlow()

    override suspend fun connect(): Boolean = withContext(ioDispatcher) {
        val initialVolume = client.getVolume(device) ?: 1f
        _snapshot.value = RemoteTransportSnapshot(
            connected = true,
            volume = initialVolume,
            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
        startPolling()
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
        hasSeenPlayingOrTransitioning = false
        _snapshot.value = _snapshot.value.copy(
            connected = true,
            isPlaying = false,
            isBuffering = true,
            isEnded = false,
            positionMs = startPositionMs.coerceAtLeast(0L),
            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
        )

        val uriSet = client.setAvTransportUri(
            device = device,
            mediaUrl = mediaUrl,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            mimeType = mimeType,
        )
        if (!uriSet) {
            _snapshot.value = _snapshot.value.copy(isBuffering = false)
            return@withContext false
        }

        var played = true
        if (autoplay) {
            played = client.play(device)
            if (played && startPositionMs > 1_500L) {
                client.seek(device, startPositionMs)
            }
        }
        hasSeenPlayingOrTransitioning = played
        _snapshot.value = _snapshot.value.copy(
            connected = true,
            isPlaying = autoplay && played,
            isBuffering = false,
            isEnded = false,
            positionMs = startPositionMs.coerceAtLeast(0L),
            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
        played
    }

    override suspend fun play(): Boolean = withContext(ioDispatcher) {
        val ok = client.play(device)
        if (ok) {
            hasSeenPlayingOrTransitioning = true
            _snapshot.value = _snapshot.value.copy(
                isPlaying = true,
                isBuffering = false,
                isEnded = false,
                updatedAtElapsedMs = SystemClock.elapsedRealtime(),
            )
        }
        ok
    }

    override suspend fun pause(): Boolean = withContext(ioDispatcher) {
        val ok = client.pause(device)
        if (ok) {
            _snapshot.value = _snapshot.value.copy(
                isPlaying = false,
                isBuffering = false,
                updatedAtElapsedMs = SystemClock.elapsedRealtime(),
            )
        }
        ok
    }

    override suspend fun stopMedia(): Boolean = withContext(ioDispatcher) {
        hasSeenPlayingOrTransitioning = false
        val ok = client.stop(device)
        _snapshot.value = _snapshot.value.copy(
            isPlaying = false,
            isBuffering = false,
            positionMs = 0L,
            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
        ok
    }

    override suspend fun seekTo(positionMs: Long): Boolean = withContext(ioDispatcher) {
        val target = positionMs.coerceAtLeast(0L)
        val ok = client.seek(device, target)
        if (ok) {
            _snapshot.value = _snapshot.value.copy(
                positionMs = target,
                isEnded = false,
                updatedAtElapsedMs = SystemClock.elapsedRealtime(),
            )
        }
        ok
    }

    override suspend fun setVolume(volume: Float): Boolean = withContext(ioDispatcher) {
        val clamped = volume.coerceIn(0f, 1f)
        val ok = client.setVolume(device, clamped)
        if (ok) {
            _snapshot.value = _snapshot.value.copy(volume = clamped)
        }
        ok
    }

    override suspend fun disconnect() {
        pollJob?.cancel()
        pollJob = null
        withContext(ioDispatcher) {
            runCatching { client.stop(device) }
        }
        hasSeenPlayingOrTransitioning = false
        _snapshot.value = RemoteTransportSnapshot(connected = false)
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive && _snapshot.value.connected) {
                delay(POLL_INTERVAL_MS)
                val transport = runCatching { client.getTransportState(device) }.getOrDefault(DlnaTransportState.UNKNOWN)
                val posInfo = runCatching { client.getPositionInfo(device) }.getOrNull()
                val prev = _snapshot.value

                val isPlaying = transport == DlnaTransportState.PLAYING
                val isBuffering = transport == DlnaTransportState.TRANSITIONING
                if (isPlaying || isBuffering) {
                    hasSeenPlayingOrTransitioning = true
                }

                val durationMs = posInfo?.durationMs?.takeIf { it > 0L } ?: prev.durationMs
                val posMs = posInfo?.positionMs ?: prev.positionMs

                val finished = hasSeenPlayingOrTransitioning &&
                    !isPlaying &&
                    !isBuffering &&
                    (transport == DlnaTransportState.STOPPED || transport == DlnaTransportState.NO_MEDIA_PRESENT) &&
                    (durationMs == C.TIME_UNSET || durationMs <= 0L || posMs >= (durationMs - 3_500L).coerceAtLeast(0L) || posMs == 0L)

                if (finished) {
                    hasSeenPlayingOrTransitioning = false
                }

                _snapshot.value = prev.copy(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    isEnded = finished,
                    positionMs = posMs,
                    durationMs = durationMs,
                    updatedAtElapsedMs = SystemClock.elapsedRealtime(),
                )
            }
        }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 1_000L
    }
}
