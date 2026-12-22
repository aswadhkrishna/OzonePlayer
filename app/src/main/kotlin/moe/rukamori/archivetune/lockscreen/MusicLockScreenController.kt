/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lockscreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.constants.LockScreenLyricsMode
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.MusicLockScreenClockGardenKey
import moe.rukamori.archivetune.constants.MusicLockScreenEnabledKey
import moe.rukamori.archivetune.constants.MusicLockScreenModeKey
import moe.rukamori.archivetune.constants.MusicLockScreenNotificationsKey
import moe.rukamori.archivetune.extensions.toEnum
import moe.rukamori.archivetune.playback.MusicService
import moe.rukamori.archivetune.utils.dataStore

data class MusicLockScreenConfig(
    val enabled: Boolean = false,
    val mode: LockScreenLyricsMode = LockScreenLyricsMode.TYPE_GARDEN,
    val clockGarden: Boolean = true,
    val showNotifications: Boolean = true,
) {
    fun resolvedStyle(activePlayerStyle: LyricsAnimationStyle): LockScreenLyricsMode =
        when (mode) {
            LockScreenLyricsMode.TYPE_GARDEN -> LockScreenLyricsMode.TYPE_GARDEN
            LockScreenLyricsMode.SAKURA_GARDEN -> LockScreenLyricsMode.SAKURA_GARDEN
            LockScreenLyricsMode.SONIC_GLITCH -> LockScreenLyricsMode.SONIC_GLITCH
            LockScreenLyricsMode.BOOK_HIGHLIGHT -> LockScreenLyricsMode.BOOK_HIGHLIGHT
            LockScreenLyricsMode.CONSTELLATION -> LockScreenLyricsMode.CONSTELLATION
            LockScreenLyricsMode.KINETIC_3D -> LockScreenLyricsMode.KINETIC_3D
            LockScreenLyricsMode.POLARITY_CUT -> LockScreenLyricsMode.POLARITY_CUT
            LockScreenLyricsMode.FOLLOW_PLAYER ->
                when (activePlayerStyle) {
                    LyricsAnimationStyle.SAKURA_GARDEN -> LockScreenLyricsMode.SAKURA_GARDEN
                    LyricsAnimationStyle.SONIC_GLITCH -> LockScreenLyricsMode.SONIC_GLITCH
                    LyricsAnimationStyle.BOOK_HIGHLIGHT -> LockScreenLyricsMode.BOOK_HIGHLIGHT
                    LyricsAnimationStyle.CONSTELLATION -> LockScreenLyricsMode.CONSTELLATION
                    LyricsAnimationStyle.KINETIC_3D -> LockScreenLyricsMode.KINETIC_3D
                    LyricsAnimationStyle.POLARITY_CUT -> LockScreenLyricsMode.POLARITY_CUT
                    else -> LockScreenLyricsMode.TYPE_GARDEN
                }
        }
}

interface LockScreenTransportActions {
    fun onPlayPause()
    fun onSkipNext()
    fun onSkipPrevious()
    fun onSeekTo(positionMs: Long)
    fun onToggleLike()
    fun onSyncSnapshot()
}

/**
 * Manages dynamic `ACTION_SCREEN_OFF` / `ACTION_USER_PRESENT` broadcast listening while
 * [MusicLockScreenEnabledKey] is active, launches [OzoneLockScreenActivity] zero-flicker
 * while actively playing audio, and bridges transport controls & grace-period dismissal.
 */
class MusicLockScreenController(
    private val service: MusicService,
    private val scope: CoroutineScope,
    private val ioScope: CoroutineScope,
    private val transportActions: LockScreenTransportActions,
) {
    private var prefsJob: Job? = null
    private var pauseGraceJob: Job? = null
    private var receiverRegistered = false
    @Volatile
    private var attached = false

    private val screenReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                if (!attached) return
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> handleScreenOff()
                    Intent.ACTION_USER_PRESENT -> {
                        pauseGraceJob?.cancel()
                        emitDismiss()
                    }
                }
            }
        }

    fun attach() {
        if (attached) return
        attached = true
        setActiveTransport(transportActions)

        prefsJob?.cancel()
        prefsJob =
            ioScope.launch {
                service.dataStore.data
                    .map { prefs ->
                        MusicLockScreenConfig(
                            enabled = prefs[MusicLockScreenEnabledKey] ?: false,
                            mode =
                                prefs[MusicLockScreenModeKey]?.toEnum(LockScreenLyricsMode.TYPE_GARDEN)
                                    ?: LockScreenLyricsMode.TYPE_GARDEN,
                            clockGarden = prefs[MusicLockScreenClockGardenKey] ?: true,
                            showNotifications = prefs[MusicLockScreenNotificationsKey] ?: true,
                        )
                    }
                    .distinctUntilChanged()
                    .collect { nextConfig ->
                        updateConfig(nextConfig)
                        scope.launch {
                            if (attached && nextConfig.enabled) {
                                registerScreenReceiver()
                            } else {
                                unregisterScreenReceiver()
                            }
                        }
                    }
            }
    }

    fun detach() {
        attached = false
        pauseGraceJob?.cancel()
        pauseGraceJob = null
        prefsJob?.cancel()
        prefsJob = null
        unregisterScreenReceiver()
        clearActiveTransport(transportActions)
    }

    fun onPlaybackStateChanged(isPlaying: Boolean) {
        if (!attached) return
        if (isPlaying) {
            pauseGraceJob?.cancel()
            pauseGraceJob = null
        } else if (isUiVisible.value && config.value.enabled) {
            pauseGraceJob?.cancel()
            pauseGraceJob =
                scope.launch {
                    delay(PAUSE_DISMISS_GRACE_MS)
                    if (!isActivelyPlaying()) {
                        emitDismiss()
                    }
                }
        }
    }

    private fun handleScreenOff() {
        if (!config.value.enabled) return
        if (!isActivelyPlaying()) return
        if (!Settings.canDrawOverlays(service)) return

        pauseGraceJob?.cancel()
        pauseGraceJob = null
        transportActions.onSyncSnapshot()
        launchLockScreenActivity(previewMode = false)
    }

    private fun isActivelyPlaying(): Boolean =
        runCatching {
            service.playerInitialized.value && service.player.isPlaying
        }.getOrDefault(false)

    private fun launchLockScreenActivity(previewMode: Boolean) {
        runCatching {
            val intent =
                Intent(service, OzoneLockScreenActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION,
                    )
                    putExtra(OzoneLockScreenActivity.EXTRA_PREVIEW_MODE, previewMode)
                }
            service.startActivity(intent)
        }
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered || !attached) return
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
        runCatching {
            ContextCompat.registerReceiver(
                service,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    private fun unregisterScreenReceiver() {
        if (!receiverRegistered) return
        runCatching { service.unregisterReceiver(screenReceiver) }
        receiverRegistered = false
    }

    companion object {
        private const val PAUSE_DISMISS_GRACE_MS = 3000L

        private val _config = MutableStateFlow(MusicLockScreenConfig())
        val config: StateFlow<MusicLockScreenConfig> = _config.asStateFlow()

        private val _dismissSignal = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 4)
        val dismissSignal: SharedFlow<Unit> = _dismissSignal.asSharedFlow()

        private val _isUiVisible = MutableStateFlow(false)
        val isUiVisible: StateFlow<Boolean> = _isUiVisible.asStateFlow()

        @Volatile
        private var activeTransport: LockScreenTransportActions? = null

        private fun setActiveTransport(actions: LockScreenTransportActions) {
            activeTransport = actions
        }

        private fun clearActiveTransport(actions: LockScreenTransportActions) {
            if (activeTransport === actions) {
                activeTransport = null
            }
        }

        private fun updateConfig(next: MusicLockScreenConfig) {
            _config.value = next
        }

        private fun emitDismiss() {
            _dismissSignal.tryEmit(Unit)
        }

        fun notifyUiVisibility(visible: Boolean) {
            _isUiVisible.value = visible
        }

        fun requestSyncSnapshot() {
            activeTransport?.onSyncSnapshot()
        }

        fun triggerPlayPause() {
            activeTransport?.onPlayPause()
        }

        fun triggerSkipNext() {
            activeTransport?.onSkipNext()
        }

        fun triggerSkipPrevious() {
            activeTransport?.onSkipPrevious()
        }

        fun triggerSeekTo(positionMs: Long) {
            activeTransport?.onSeekTo(positionMs)
        }

        fun triggerToggleLike() {
            activeTransport?.onToggleLike()
        }
    }
}
