/*
 * Ozone Player (2026) | Bit-Perfect USB & Precision Audio Sink Wiring
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback

import android.database.ContentObserver
import android.os.Handler
import android.provider.Settings
import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.constants.BitPerfectUsbEnabledKey
import moe.rukamori.archivetune.constants.FloatAudioOutputEnabledKey
import moe.rukamori.archivetune.playback.dsp.BitPerfectUsbController
import moe.rukamori.archivetune.playback.dsp.PipelineTelemetry
import moe.rukamori.archivetune.playback.processor.SoftwareGainAudioProcessor
import moe.rukamori.archivetune.utils.dataStore

internal fun MusicService.initBitPerfectUsbPipeline() {
    BitPerfectUsbController.init(audioManager)
    updateBitPerfectSoftwareGain()

    var initialPrefEmission = true
    ioScope.launch {
        combine(
            dataStore.data.map { it[BitPerfectUsbEnabledKey] ?: false }.distinctUntilChanged(),
            dataStore.data.map { it[FloatAudioOutputEnabledKey] ?: false }.distinctUntilChanged(),
        ) { bitPerfectEnabled, floatEnabled ->
            bitPerfectEnabled to floatEnabled
        }.distinctUntilChanged().collect { (bitPerfectEnabled, floatEnabled) ->
            val wasFirst = initialPrefEmission
            initialPrefEmission = false

            BitPerfectUsbController.setWanted(bitPerfectEnabled)
            BitPerfectUsbController.floatOutputWanted = floatEnabled
            updateBitPerfectSoftwareGain()

            withContext(Dispatchers.Main) {
                applyEqSettingsToEffects(desiredEqSettings.value)
                if (bitPerfectEnabled) {
                    registerBitPerfectVolumeObserver()
                } else {
                    unregisterBitPerfectVolumeObserver()
                }
                if (!wasFirst && !dualPlayEngine.isEnabled) {
                    reconfigurePrimaryAudioTrackForModeSwitch()
                }
                PipelineTelemetry.updateDsp(
                    dualPlayActive = dualPlayEngine.isEnabled,
                    dualPlayEar = if (dualPlayEngine.isEnabled) "Deck A (Left)" else null,
                )
                PipelineTelemetry.updateSink(this@initBitPerfectUsbPipeline)
            }
        }
    }

    scope.launch {
        BitPerfectUsbController.status.collect {
            updateBitPerfectSoftwareGain()
            applyEqSettingsToEffects(desiredEqSettings.value)
            PipelineTelemetry.updateDsp(
                dualPlayActive = dualPlayEngine.isEnabled,
                dualPlayEar = if (dualPlayEngine.isEnabled) "Deck A (Left)" else null,
            )
            PipelineTelemetry.updateSink(this@initBitPerfectUsbPipeline)
        }
    }
}

internal fun MusicService.updateBitPerfectSoftwareGain() {
    if (dualPlayEngine.isEnabled ||
        BitPerfectUsbController.suspendedForDualPlay ||
        BitPerfectUsbController.suspendedForCast
    ) {
        SoftwareGainAudioProcessor.sharedGainLinear = 1.0f
        return
    }
    SoftwareGainAudioProcessor.sharedGainLinear = BitPerfectUsbController.softwareGainLinear(audioManager)
}

internal fun MusicService.registerBitPerfectVolumeObserver() {
    if (bitPerfectVolumeObserver != null) return
    val observer = object : ContentObserver(Handler(mainLooper)) {
        override fun onChange(selfChange: Boolean) {
            updateBitPerfectSoftwareGain()
            PipelineTelemetry.updateDsp(
                dualPlayActive = dualPlayEngine.isEnabled,
                dualPlayEar = if (dualPlayEngine.isEnabled) "Deck A (Left)" else null,
            )
        }
    }
    runCatching {
        contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        bitPerfectVolumeObserver = observer
    }
}

internal fun MusicService.unregisterBitPerfectVolumeObserver() {
    val observer = bitPerfectVolumeObserver ?: return
    runCatching { contentResolver.unregisterContentObserver(observer) }
    bitPerfectVolumeObserver = null
}

/**
 * Forces ExoPlayer to tear down and recreate Player A's underlying [android.media.AudioTrack]
 * so Android 14+ bit-perfect mixer attribute changes or Dual Play transitions take effect
 * on already-open tracks instead of lingering on the previous mixer route.
 */
internal fun MusicService.reconfigurePrimaryAudioTrackForModeSwitch() {
    if (!isPlayerInitialized()) return
    val primary = if (isControllerInitialized) {
        (activeDeck.player as? androidx.media3.exoplayer.ExoPlayer) ?: localPlayer
    } else {
        localPlayer
    }
    val state = primary.playbackState
    if (state == Player.STATE_IDLE || state == Player.STATE_ENDED) return
    val idx = primary.currentMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return
    val pos = primary.currentPosition.coerceAtLeast(0L)
    val wasPlaying = primary.playWhenReady
    primary.playWhenReady = false
    primary.stop()
    primary.prepare()
    primary.seekTo(idx, pos)
    primary.playWhenReady = wasPlaying
}
