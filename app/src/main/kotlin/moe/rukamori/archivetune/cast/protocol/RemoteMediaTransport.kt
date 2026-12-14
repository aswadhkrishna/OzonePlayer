/*
 * Ozone Player (2026)
 * Common remote transport contract for DLNA/UPnP and Pure-Kotlin CastV2 playback.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import androidx.media3.common.C
import kotlinx.coroutines.flow.StateFlow
import moe.rukamori.archivetune.cast.CastProtocol

data class RemoteTransportSnapshot(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = C.TIME_UNSET,
    val volume: Float = 1f,
    val updatedAtElapsedMs: Long = 0L,
)

interface RemoteMediaTransport {
    val deviceId: String
    val deviceName: String
    val protocol: CastProtocol
    val snapshot: StateFlow<RemoteTransportSnapshot>

    suspend fun connect(): Boolean

    suspend fun load(
        mediaUrl: String,
        mimeType: String,
        title: String,
        artist: String,
        album: String,
        artworkUrl: String?,
        startPositionMs: Long,
        autoplay: Boolean,
    ): Boolean

    suspend fun play(): Boolean

    suspend fun pause(): Boolean

    suspend fun stopMedia(): Boolean

    suspend fun seekTo(positionMs: Long): Boolean

    suspend fun setVolume(volume: Float): Boolean

    suspend fun disconnect()
}
