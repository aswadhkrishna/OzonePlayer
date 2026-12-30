/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */
package moe.rukamori.archivetune.playback

import moe.rukamori.archivetune.playback.audio.AudioPolicyConstants

import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.audiodsp.FALL
import moe.rukamori.archivetune.audiodsp.RISE
import com.ozone.player.dsp.OzoneRustAudioProcessor
import com.ozone.player.dsp.RustDspStatus
import com.ozone.player.dsp.RustEqMapper
import moe.rukamori.archivetune.constants.AudioOffload
import moe.rukamori.archivetune.constants.CrossfadeEnabledKey
import moe.rukamori.archivetune.constants.SkipSilenceKey
import moe.rukamori.archivetune.constants.SpatialAudioEnabledKey
import moe.rukamori.archivetune.playback.dsp.BitPerfectUsbController
import moe.rukamori.archivetune.playback.dsp.PipelineTelemetry
import moe.rukamori.archivetune.playback.dsp.PrecisionAudioSink
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor
import timber.log.Timber
import kotlin.math.abs

internal inline fun <T> readAudioEffectValue(
    operation: String,
    block: () -> T,
): T? = runCatching(block).onFailure { error ->
    Timber.tag("MusicService").w(error, "Audio effect query failed: %s", operation)
}.getOrNull()

internal inline fun <T> MusicService.readAudioEffectValue(
    operation: String,
    block: () -> T,
): T? = moe.rukamori.archivetune.playback.readAudioEffectValue(operation, block)

internal fun MusicService.updateEqCapabilitiesFromEffect(eq: Equalizer) {
    val bandCount = readAudioEffectValue("equalizer band count") { eq.numberOfBands.toInt().coerceAtLeast(0) } ?: 0
    val range = readAudioEffectValue("equalizer band range") { eq.bandLevelRange }
    val minMb = range?.getOrNull(0)?.toInt() ?: -1500
    val maxMb = range?.getOrNull(1)?.toInt() ?: 1500
    val center = (0 until bandCount).map { band ->
        (readAudioEffectValue("equalizer center frequency for band $band") { eq.getCenterFreq(band.toShort()) } ?: 0) / 1000
    }
    val presetCount = readAudioEffectValue("equalizer preset count") { eq.numberOfPresets.toInt().coerceAtLeast(0) } ?: 0
    val presets = (0 until presetCount).map { idx ->
        readAudioEffectValue("equalizer preset name for preset $idx") { eq.getPresetName(idx.toShort()).toString() } ?: "Preset ${idx + 1}"
    }
    eqCapabilities.value = EqCapabilities(
        bandCount = bandCount,
        minBandLevelMb = minMb,
        maxBandLevelMb = maxMb,
        centerFreqHz = center,
        systemPresets = presets,
    )
}

internal fun MusicService.releaseAudioEffectInstances() {
    audioEffectsSessionId = null
    try { equalizer?.release() } catch (_: Exception) {}
    try { bassBoost?.release() } catch (_: Exception) {}
    try { virtualizer?.release() } catch (_: Exception) {}
    try { loudnessEnhancer?.release() } catch (_: Exception) {}
    equalizer = null
    bassBoost = null
    virtualizer = null
    loudnessEnhancer = null
}

internal fun MusicService.releaseAudioEffects() {
    audioEffectsInitializationJob?.cancel()
    audioEffectsInitializationJob = null
    releaseAudioEffectInstances()
}

internal fun MusicService.ensureAudioEffects(sessionId: Int) {
    if (sessionId <= 0 || dualPlayEngine.isEnabled) return
    if (audioEffectsSessionId == sessionId) return
    audioEffectsInitializationJob?.cancel()
    audioEffectsInitializationJob = null
    initializeAudioEffects(sessionId)
}

internal fun MusicService.initializeAudioEffects(sessionId: Int): Boolean {
    releaseAudioEffectInstances()
    audioEffectsSessionId = sessionId
    // Android's 5-band Equalizer/BassBoost/Virtualizer are retired in favor of Ozone's
    // 15-band 32-bit float GraphicEqAudioProcessor; expose software capabilities directly
    // while preserving ACTION_OPEN/CLOSE_AUDIO_EFFECT_CONTROL_SESSION for external EQs.
    eqCapabilities.value = EqCapabilities(
        bandCount = GraphicEqAudioProcessor.BAND_COUNT,
        minBandLevelMb = -1200,
        maxBandLevelMb = 1200,
        centerFreqHz = GraphicEqAudioProcessor.BAND_FREQUENCIES_HZ.toList(),
        systemPresets = GraphicEqAudioProcessor.CURATED_PRESETS.map { it.title },
    )
    applyEqSettingsToEffects(desiredEqSettings.value)
    return true
}

internal inline fun <T> MusicService.createAudioEffect(
    name: String,
    sessionId: Int,
    factory: () -> T,
): T? = runCatching(factory).onFailure { error ->
    Timber.tag(PlaybackConstants.TAG).w(error, "%s initialization failed for audio session %d", name, sessionId)
}.getOrNull()

internal fun MusicService.applyEqSettingsToEffects(settings: EqSettings) {
    val resampledBands = GraphicEqAudioProcessor.resampleBandsTo15Mb(settings.bandLevelsMb)
    val effectivePreampDb = when {
        kotlin.math.abs(settings.preampDb) > 0.01f -> settings.preampDb
        settings.outputGainEnabled -> settings.outputGainMb / 100f
        else -> 0f
    }
    val bassBoostDb =
        if (settings.bassBoostEnabled && settings.bassBoostStrength > 0) {
            (settings.bassBoostStrength / 1000f) * GraphicEqAudioProcessor.MAX_BASS_BOOST_DB
        } else {
            0f
        }

    val isDualPlayActive = dualPlayEngine.isEnabled || DualPlayChannelState.mode != ChannelMode.OFF
    val isBitPerfectActive = BitPerfectUsbController.wanted || BitPerfectUsbController.isActive
    val rustDsp = OzoneRustAudioProcessor.instance
    val hardBypass = isBitPerfectActive || settings.systemEffectsPassthrough
    val effectiveBalance = if (isDualPlayActive) 0f else settings.balance
    rustDsp.setHardBypass(hardBypass)
    rustDsp.setVolumeBoostPercent(settings.volumeBoostPercent)
    rustDsp.setBalance(effectiveBalance)
    rustDsp.updateEq(
        bands = RustEqMapper.mapBands(resampledBands, eqEnabled = settings.enabled),
        preampDb = effectivePreampDb,
        bypass = !settings.enabled,
    )

    val rustInFallback =
        !OzoneRustAudioProcessor.isNativeAvailable ||
            rustDsp.diagnostics.value.status == RustDspStatus.FALLBACK

    GraphicEqAudioProcessor.updateConfig(
        enabled = settings.enabled,
        bandsMb = if (rustInFallback) resampledBands else List(GraphicEqAudioProcessor.BAND_COUNT) { 0 },
        preampDb = if (rustInFallback) effectivePreampDb else 0f,
        toneBassDb = settings.toneBassDb,
        toneTrebleDb = settings.toneTrebleDb,
        balance = if (rustInFallback) effectiveBalance else 0f,
        clarityEnabled = settings.clarityEnabled,
        bassBoostDb = bassBoostDb,
        systemEffectsPassthrough = settings.systemEffectsPassthrough,
    )

    val anyDspActive =
        (!hardBypass && rustDsp.needsProcessing) ||
            GraphicEqAudioProcessor.isEffectivelyActive
    if (anyDspActive) {
        updateAudioOffload(false)
        if (PrecisionAudioSink.primaryBypassActive && !dualPlayEngine.isEnabled) {
            reconfigurePrimaryAudioTrackForModeSwitch()
        }
        PipelineTelemetry.updateDsp(
            dualPlayActive = dualPlayEngine.isEnabled,
            dualPlayEar = if (dualPlayEngine.isEnabled) "Deck A (Left) + Deck B (Right)" else null,
            audioOffloadEnabled = false,
        )
    } else {
        scope.launch {
            val prefs = runCatching { dataStore.data.first() }.getOrNull()
            val effectiveOffload =
                if (prefs != null) {
                    (prefs[AudioOffload] ?: false) &&
                        !(prefs[CrossfadeEnabledKey] ?: false) &&
                        !(prefs[SkipSilenceKey] ?: false) &&
                        !(prefs[SpatialAudioEnabledKey] ?: false) &&
                        !OzoneAudioEnergyBus.visualizerTapActiveFlow.value
                } else {
                    false
                }
            withContext(Dispatchers.Main) {
                updateAudioOffload(effectiveOffload)
                if (!dualPlayEngine.isEnabled &&
                    BitPerfectUsbController.wanted &&
                    !PrecisionAudioSink.primaryBypassActive
                ) {
                    reconfigurePrimaryAudioTrackForModeSwitch()
                }
                PipelineTelemetry.updateDsp(
                    dualPlayActive = dualPlayEngine.isEnabled,
                    dualPlayEar = if (dualPlayEngine.isEnabled) "Deck A (Left) + Deck B (Right)" else null,
                    audioOffloadEnabled = effectiveOffload,
                )
            }
        }
    }
    reconcileAudioEffectSession()
}

internal fun MusicService.ensureSoftwareDspActiveForLivePreview() {
    val rustDsp = OzoneRustAudioProcessor.instance
    val anyDspActive =
        (!rustDsp.isHardBypassed && rustDsp.needsProcessing) ||
            GraphicEqAudioProcessor.isEffectivelyActive
    if (anyDspActive) {
        updateAudioOffload(false)
        if (PrecisionAudioSink.primaryBypassActive && !dualPlayEngine.isEnabled) {
            reconfigurePrimaryAudioTrackForModeSwitch()
        }
        PipelineTelemetry.updateDsp(
            dualPlayActive = dualPlayEngine.isEnabled,
            dualPlayEar = if (dualPlayEngine.isEnabled) "Deck A (Left) + Deck B (Right)" else null,
            audioOffloadEnabled = false,
        )
    } else {
        PipelineTelemetry.updateDsp(
            dualPlayActive = dualPlayEngine.isEnabled,
            dualPlayEar = if (dualPlayEngine.isEnabled) "Deck A (Left) + Deck B (Right)" else null,
        )
    }
}

internal fun MusicService.shouldKeepAudioEffectSessionOpen(): Boolean {
    if (dualPlayEngine.isEnabled) return false
    val eq = desiredEqSettings.value
    val externalEffectsWanted = !eq.enabled || eq.systemEffectsPassthrough
    if (!externalEffectsWanted) return false
    val playbackState = localPlayer.playbackState
    return playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY
}

internal fun MusicService.reconcileAudioEffectSession() {
    if (!shouldKeepAudioEffectSessionOpen() || dualPlayEngine.isEnabled) {
        closeAudioEffectSession()
        return
    }
    val sessionId = localPlayer.audioSessionId
    if (sessionId > 0) rebindAudioEffectSession(sessionId)
}

internal fun MusicService.openAudioEffectSession() {
    if (isAudioEffectSessionOpened || dualPlayEngine.isEnabled) return
    val sessionId = localPlayer.audioSessionId
    if (sessionId <= 0) return
    isAudioEffectSessionOpened = true
    openedAudioSessionId = sessionId
    ensureAudioEffects(sessionId)
    sendOpenAudioEffectSessionBroadcast(sessionId)
}

internal fun MusicService.closeAudioEffectSession() {
    if (!isAudioEffectSessionOpened) return
    isAudioEffectSessionOpened = false
    val sessionId = openedAudioSessionId ?: localPlayer.audioSessionId
    openedAudioSessionId = null
    releaseAudioEffects()
    if (sessionId <= 0) return
    sendCloseAudioEffectSessionBroadcast(sessionId)
}

internal fun MusicService.rebindAudioEffectSession(newSessionId: Int) {
    if (newSessionId <= 0 || !shouldKeepAudioEffectSessionOpen() || dualPlayEngine.isEnabled) return
    val oldSessionId = openedAudioSessionId
    if (!isAudioEffectSessionOpened) {
        openAudioEffectSession()
        return
    }
    if (oldSessionId == newSessionId) {
        ensureAudioEffects(newSessionId)
        return
    }
    if (oldSessionId != null && oldSessionId > 0) sendCloseAudioEffectSessionBroadcast(oldSessionId)
    openedAudioSessionId = newSessionId
    ensureAudioEffects(newSessionId)
    sendOpenAudioEffectSessionBroadcast(newSessionId)
}

internal fun MusicService.sendOpenAudioEffectSessionBroadcast(sessionId: Int) {
    sendBroadcast(
        android.content.Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        },
    )
}

internal fun MusicService.sendCloseAudioEffectSessionBroadcast(sessionId: Int) {
    sendBroadcast(
        android.content.Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        },
    )
}

internal fun MusicService.currentEffectivePlayerVolume(): Float = calculateEffectivePlayerVolume(playerVolume.value, normalizeFactor.value, audioFocusVolumeFactor.value)

internal fun MusicService.currentEffectivePlayerVolumeForMediaId(mediaId: String): Float {
    val targetNormalizeFactor = if (audioNormalizationEnabled) audioNormalizationFactorCache[mediaId] ?: 1f else 1f
    return calculateEffectivePlayerVolume(playerVolume.value, targetNormalizeFactor, audioFocusVolumeFactor.value)
}

internal fun MusicService.updateEffectiveVolume(finalVolume: Float) {
    if (!isPlayerInitialized() || !shouldRampEffectiveVolume(finalVolume)) {
        applyEffectiveVolumeImmediately(finalVolume)
        return
    }
    val startVolume = player.volume.takeIf { it.isFinite() }?.coerceIn(0f, maxSafeGainFactor) ?: finalVolume
    val targetVolume = finalVolume.coerceIn(0f, maxSafeGainFactor)
    if (abs(targetVolume - startVolume) <= AudioPolicyConstants.EFFECTIVE_VOLUME_RAMP_MIN_DELTA) {
        applyEffectiveVolumeImmediately(targetVolume)
        return
    }
    effectiveVolumeRampJob?.cancel()
    effectiveVolumeRampJob = scope.launch {
        val durationMs = if (targetVolume > startVolume) AudioPolicyConstants.EFFECTIVE_VOLUME_RAMP_UP_MS else AudioPolicyConstants.EFFECTIVE_VOLUME_RAMP_DOWN_MS
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        while (isActive) {
            val elapsedMs = android.os.SystemClock.elapsedRealtime() - startedAtMs
            val progress = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val easedProgress = progress * progress * (3f - (2f * progress))
            val interpolatedVolume = startVolume + ((targetVolume - startVolume) * easedProgress)
            renderEffectiveVolume(interpolatedVolume)
            if (progress >= 1f) break
            delay(AudioPolicyConstants.EFFECTIVE_VOLUME_RAMP_FRAME_MS)
        }
        renderEffectiveVolume(targetVolume)
        effectiveVolumeRampJob = null
    }
}

internal fun MusicService.shouldRampEffectiveVolume(finalVolume: Float): Boolean {
    if (isCrossfading || crossfadeHandoffInProgress) return false
    if (!shouldKeepPlaybackAudible()) return false
    if (!finalVolume.isFinite()) return false
    if (player.volume <= AudioPolicyConstants.STUCK_MUTED_VOLUME_EPSILON) return false
    return true
}

internal fun MusicService.applyEffectiveVolumeImmediately(finalVolume: Float = currentEffectivePlayerVolume()) {
    effectiveVolumeRampJob?.cancel()
    effectiveVolumeRampJob = null
    renderEffectiveVolume(finalVolume)
}

internal fun MusicService.renderEffectiveVolume(finalVolume: Float = currentEffectivePlayerVolume()) {
    crossfadeBaseVolume = finalVolume
    val incomingPlayer = secondaryCrossfadePlayer
    if (isCrossfading && incomingPlayer != null) {
        val incomingBaseVolume = secondaryCrossfadeTarget?.let { currentEffectivePlayerVolumeForMediaId(it.mediaId) } ?: finalVolume
        crossfadeIncomingBaseVolume = incomingBaseVolume
        applyCrossfadeVolumes(crossfadeProgress, finalVolume, incomingBaseVolume, localPlayer, incomingPlayer)
        return
    }
    if (isPlayerInitialized()) player.volume = finalVolume
    incomingPlayer?.volume = 0f
}

internal fun MusicService.applyCrossfadeVolumes(progress: Float, outgoingBaseVolume: Float, incomingBaseVolume: Float, outgoingPlayer: ExoPlayer, incomingPlayer: ExoPlayer) {
    outgoingPlayer.volume = (outgoingBaseVolume * FALL(progress)).coerceIn(0f, maxSafeGainFactor)
    incomingPlayer.volume = (incomingBaseVolume * RISE(progress)).coerceIn(0f, maxSafeGainFactor)
}
