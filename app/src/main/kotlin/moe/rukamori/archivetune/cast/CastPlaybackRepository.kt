/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.StateFlow

fun interface CastMediaItemResolver {
    fun resolveForCast(mediaItem: MediaItem): MediaItem
}

interface CastPlaybackRepository {
    val screenState: StateFlow<CastScreenState>
    val routesState: StateFlow<CastRoutePickerScreenState>
    val isCastingActive: Boolean

    fun createPlayer(
        context: Context,
        localPlayer: ExoPlayer,
        mediaItemResolver: CastMediaItemResolver,
    ): Player

    fun setCastLifecycleHooks(
        onSessionStarting: () -> Unit,
        onSessionEnded: () -> Unit,
    )

    fun startDiscovery()

    fun stopDiscovery()

    fun selectRoute(routeId: String): Boolean

    fun disconnect()

    fun setVolume(volume: Float)
}
