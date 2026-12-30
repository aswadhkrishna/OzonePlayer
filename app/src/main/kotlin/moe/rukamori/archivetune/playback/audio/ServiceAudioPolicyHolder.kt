/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:Suppress("DEPRECATION")
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.rukamori.archivetune.playback.audio

import android.content.Context
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Handler
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.ozone.player.dsp.OzoneRustAudioProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import moe.rukamori.archivetune.constants.EqualizerBalanceKey
import moe.rukamori.archivetune.constants.EqualizerBandLevelsMbKey
import moe.rukamori.archivetune.constants.EqualizerClarityKey
import moe.rukamori.archivetune.constants.EqualizerEnabledKey
import moe.rukamori.archivetune.constants.EqualizerOutputGainEnabledKey
import moe.rukamori.archivetune.constants.EqualizerOutputGainMbKey
import moe.rukamori.archivetune.constants.EqualizerPreampDbKey
import moe.rukamori.archivetune.constants.EqualizerSelectedProfileIdKey
import moe.rukamori.archivetune.constants.EqualizerToneBassDbKey
import moe.rukamori.archivetune.constants.EqualizerToneTrebleDbKey
import moe.rukamori.archivetune.constants.VolumeBoostPercentKey
import moe.rukamori.archivetune.playback.EqCapabilities
import moe.rukamori.archivetune.playback.EqSettings
import moe.rukamori.archivetune.playback.EqualizerJson
import moe.rukamori.archivetune.playback.MusicService
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor
import moe.rukamori.archivetune.playback.readAudioEffectValue
import java.util.concurrent.ConcurrentHashMap

class ServiceAudioPolicyHolder(
    private val context: Context,
    private val scope: CoroutineScope,
    private val ioScope: CoroutineScope,
    private val dataStore: DataStore<Preferences>,
    private val onAudioOutputDeviceChanged: () -> Unit,
    private val ensureAudioEffects: (Int) -> Unit,
    var desiredEqSettings: MutableStateFlow<EqSettings> =
        MutableStateFlow(
            EqSettings(
                enabled = false,
                bandLevelsMb = emptyList(),
                outputGainEnabled = false,
                outputGainMb = 0,
                bassBoostEnabled = false,
                bassBoostStrength = 0,
                virtualizerEnabled = false,
                virtualizerStrength = 0,
            ),
        ),
) {
    lateinit var audioManager: AudioManager
    var audioFocusRequest: AudioFocusRequest? = null
    var lastAudioFocusState: Int = AudioManager.AUDIOFOCUS_NONE
    var wasPlayingBeforeAudioFocusLoss: Boolean = false
    var hasAudioFocus: Boolean = false

    val audioFocusVolumeFactor = MutableStateFlow(1f)
    var audioRouteRecoveryJob: Job? = null
    var audiblePlaybackRecoveryJob: Job? = null
    var lastAudioOutputDeviceSignature: String? = null
    var lastAudioRouteRecoveryRealtimeMs: Long = 0L

    private fun isExternalAudioSink(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return true
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET) return true
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES) return true
        if (type == AudioDeviceInfo.TYPE_USB_HEADSET) return true
        if (type == AudioDeviceInfo.TYPE_USB_DEVICE) return true
        if (type == AudioDeviceInfo.TYPE_LINE_ANALOG) return true
        if (type == AudioDeviceInfo.TYPE_LINE_DIGITAL) return true
        if (type == AudioDeviceInfo.TYPE_HDMI) return true
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            if (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) return true
        }
        return false
    }

    private fun isWiredHeadsetOrHeadphone(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET

    val audioDeviceCallback =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
                val wiredHeadsetAdded = addedDevices.any { it.isSink && isWiredHeadsetOrHeadphone(it.type) }
                if (wiredHeadsetAdded && OzoneRustAudioProcessor.instance.isBoostActive) {
                    OzoneRustAudioProcessor.instance.setVolumeBoostPercent(100f)
                    ioScope.launch {
                        dataStore.edit { prefs ->
                            prefs[VolumeBoostPercentKey] = 100f
                        }
                    }
                }
                val externalSink = addedDevices.firstOrNull { it.isSink && isExternalAudioSink(it.type) }
                if (externalSink != null) {
                    val name = externalSink.productName?.toString().takeIf { !it.isNullOrBlank() } ?: "External Audio"
                    moe.rukamori.archivetune.beastmode.BeastModeManager.onDeviceConnected(name, externalSink.type)
                }
                if (addedDevices.any { it.isSink }) {
                    moe.rukamori.archivetune.playback.OzoneAudioEnergyBus.onFlush()
                    onAudioOutputDeviceChanged()
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
                if (removedDevices.any { it.isSink }) {
                    moe.rukamori.archivetune.playback.OzoneAudioEnergyBus.onFlush()
                    onAudioOutputDeviceChanged()
                }
            }
        }

    var pauseOnDeviceMuteEnabled: Boolean = false
    var deviceMutePlaybackRecoveryVolumePercent: Int = 0
    var wasAutoPausedByDeviceMute: Boolean = false
    var muteRecoveryObserver: ContentObserver? = null
    var bitPerfectVolumeObserver: ContentObserver? = null
    var lastDeviceMutePlaybackNoticeAtElapsedMs: Long = 0L

    var playerVolume = MutableStateFlow(1f)
    var effectiveVolumeRampJob: Job? = null

    val normalizeFactor = MutableStateFlow(1f)
    val audioNormalizationFactorCache: ConcurrentHashMap<String, Float>
        get() = moe.rukamori.archivetune.playback.audioNormalizationFactorCache
    var audioNormalizationEnabled: Boolean = true
    val maxSafeGainFactor: Float = AudioPolicyConstants.MAX_AUDIO_NORMALIZATION_FACTOR

    var isAudioEffectSessionOpened: Boolean = false
    var openedAudioSessionId: Int? = null
    val eqCapabilities =
        MutableStateFlow<EqCapabilities?>(
            EqCapabilities(
                bandCount = GraphicEqAudioProcessor.BAND_COUNT,
                minBandLevelMb = -1200,
                maxBandLevelMb = 1200,
                centerFreqHz = GraphicEqAudioProcessor.BAND_FREQUENCIES_HZ.toList(),
                systemPresets = GraphicEqAudioProcessor.CURATED_PRESETS.map { it.title },
            ),
        )

    var audioEffectsSessionId: Int? = null
    var audioEffectsInitializationJob: Job? = null
    var equalizer: Equalizer? = null
    var bassBoost: BassBoost? = null
    var virtualizer: Virtualizer? = null
    var loudnessEnhancer: LoudnessEnhancer? = null

    fun hasAudioFocusForPlayback(): Boolean = hasAudioFocus

    fun setupAudioFocusRequest(onAudioFocusChange: (Int) -> Unit) {
        audioFocusRequest = AudioManager.AUDIOFOCUS_GAIN.let { _ ->
            android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                ).setOnAudioFocusChangeListener { focusChange -> onAudioFocusChange(focusChange) }
                .setAcceptsDelayedFocusGain(true).build()
        }
    }

    fun registerAudioDeviceCallback(mainLooper: Looper, currentDeviceSignature: String?) {
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(mainLooper))
        lastAudioOutputDeviceSignature = currentDeviceSignature
    }

    fun unregisterAudioDeviceCallback() {
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
    }

    fun cancelAudioRouteRecovery() {
        audioRouteRecoveryJob?.cancel()
    }

    fun cancelEffectiveVolumeRamp() {
        effectiveVolumeRampJob?.cancel()
        effectiveVolumeRampJob = null
    }

    fun decodeBandLevelsMb(raw: String?): List<Int> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { EqualizerJson.json.decodeFromString<List<Int>>(raw) }.getOrNull() ?: emptyList()
    }

    fun encodeBandLevelsMb(levelsMb: List<Int>): String =
        runCatching {
            EqualizerJson.json.encodeToString(levelsMb)
        }.getOrNull().orEmpty()

    fun applyEqFlatPreset() {
        ioScope.launch {
            val encoded = encodeBandLevelsMb(List(GraphicEqAudioProcessor.BAND_COUNT) { 0 })
            dataStore.edit { prefs ->
                prefs[EqualizerEnabledKey] = true
                prefs[EqualizerBandLevelsMbKey] = encoded
                prefs[EqualizerPreampDbKey] = 0f
                prefs[EqualizerToneBassDbKey] = 0f
                prefs[EqualizerToneTrebleDbKey] = 0f
                prefs[EqualizerBalanceKey] = 0f
                prefs[EqualizerClarityKey] = false
                prefs[EqualizerOutputGainEnabledKey] = false
                prefs[EqualizerOutputGainMbKey] = 0
                prefs[EqualizerSelectedProfileIdKey] = "flat"
            }
        }
    }

    fun applyGraphicEqPreset(presetId: String) {
        val preset = GraphicEqAudioProcessor.CURATED_PRESETS.firstOrNull { it.id == presetId } ?: return
        ioScope.launch {
            val encoded = encodeBandLevelsMb(preset.bandsMb)
            dataStore.edit { prefs ->
                prefs[EqualizerEnabledKey] = true
                prefs[EqualizerBandLevelsMbKey] = encoded
                prefs[EqualizerClarityKey] = preset.clarity
                prefs[EqualizerToneBassDbKey] = preset.toneBassDb
                prefs[EqualizerToneTrebleDbKey] = preset.toneTrebleDb
                prefs[EqualizerSelectedProfileIdKey] = "preset:${preset.id}"
            }
        }
    }

    fun applySystemEqPreset(presetIndex: Int, @Suppress("UNUSED_PARAMETER") localPlayerAudioSessionId: () -> Int) {
        val preset = GraphicEqAudioProcessor.CURATED_PRESETS.getOrNull(presetIndex) ?: return
        applyGraphicEqPreset(preset.id)
    }
}
