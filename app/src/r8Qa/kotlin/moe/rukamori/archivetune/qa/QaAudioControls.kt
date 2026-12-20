/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(UnstableApi::class)

package moe.rukamori.archivetune.qa

import android.app.Application
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.datastore.preferences.core.edit
import androidx.media3.common.util.UnstableApi
import com.ozone.player.dsp.OzoneRustAudioProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.constants.BitPerfectUsbEnabledKey
import moe.rukamori.archivetune.constants.EqualizerEnabledKey
import moe.rukamori.archivetune.constants.EqualizerSelectedProfileIdKey
import moe.rukamori.archivetune.constants.FloatAudioOutputEnabledKey
import moe.rukamori.archivetune.constants.SpatialAudioAcousticModeKey
import moe.rukamori.archivetune.constants.VolumeBoostPercentKey
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import moe.rukamori.archivetune.utils.dataStore

private val audioQaScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal fun registerAudioDspControls(application: Application) {
    val items = listOf(
        QaControlItem.Readout(
            id = "audio.rust_dsp_status",
            category = "Audio & DSP",
            title = "Rust DSP Diagnostics",
            description = "Status, PCM encoding (32-bit float vs fallback), sample rate, buffers",
            value = {
                val d = OzoneRustAudioProcessor.diagnostics.value
                buildString {
                    append("${d.status.name} · ${d.encodingLabel}")
                    if (d.sampleRateHz > 0) append(" · ${d.sampleRateHz} Hz")
                    append(" · bufs=${d.processedBuffers}")
                    append(" · boost=${d.volumeBoostPercent.toInt()}%")
                    d.fallbackReason?.let { append(" · fallback=$it") }
                }
            },
        ),
        QaControlItem.Readout(
            id = "audio.output_route",
            category = "Audio & DSP",
            title = "Active Output Route",
            description = "AudioManager output devices",
            value = { describeOutputDevices(application) },
        ),
        QaControlItem.Readout(
            id = "audio.dualplay_state",
            category = "Audio & DSP",
            title = "Dual Play Routing",
            description = "Channel split state and system mono flag",
            value = {
                "mode=${DualPlayChannelState.mode.name} · A=${DualPlayChannelState.modeA.name} · B=${DualPlayChannelState.modeB.name} · sysMono=${DualPlayChannelState.isSystemMonoAudioEnabled}"
            },
        ),
        QaControlItem.Toggle(
            id = "audio.eq_bypass",
            category = "Audio & DSP",
            title = "15-Band EQ / Rust DSP Bypass",
            description = "Bypass OzoneRustAudioProcessor in real time",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.audio.eq_bypass", false) },
            setValue = { bypass ->
                QaOverrides.setToggle("qa.audio.eq_bypass", bypass)
                OzoneRustAudioProcessor.instance.setBypass(bypass)
                audioQaScope.launch {
                    application.dataStore.edit { it[EqualizerEnabledKey] = !bypass }
                }
                QaEventLog.info("Audio", "EQ/DSP bypass -> $bypass")
            },
        ),
        QaControlItem.Choice(
            id = "audio.eq_preset",
            category = "Audio & DSP",
            title = "EQ Preset Override",
            description = "Writes equalizerSelectedProfileId preference",
            options = listOf("flat", "bass_boost", "vocal", "treble", "studio"),
            getValue = { QaOverrides.getChoice("qa.audio.eq_preset", "flat") },
            setValue = { preset ->
                QaOverrides.setChoice("qa.audio.eq_preset", preset)
                audioQaScope.launch {
                    application.dataStore.edit { it[EqualizerSelectedProfileIdKey] = preset }
                }
                QaEventLog.info("Audio", "EQ preset -> $preset")
            },
        ),
        QaControlItem.Toggle(
            id = "audio.bit_perfect_usb",
            category = "Audio & DSP",
            title = "Bit-Perfect USB DAC",
            description = "Toggles bit_perfect_usb_enabled preference",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.audio.bit_perfect", false) },
            setValue = { enabled ->
                QaOverrides.setToggle("qa.audio.bit_perfect", enabled)
                audioQaScope.launch {
                    application.dataStore.edit { it[BitPerfectUsbEnabledKey] = enabled }
                }
                QaEventLog.info("Audio", "Bit-Perfect USB -> $enabled")
            },
        ),
        QaControlItem.Toggle(
            id = "audio.float_pcm",
            category = "Audio & DSP",
            title = "32-bit Float PCM Output",
            description = "Toggles float_audio_output_enabled preference",
            defaultValue = false,
            getValue = { QaOverrides.getToggle("qa.audio.float_pcm", false) },
            setValue = { enabled ->
                QaOverrides.setToggle("qa.audio.float_pcm", enabled)
                audioQaScope.launch {
                    application.dataStore.edit { it[FloatAudioOutputEnabledKey] = enabled }
                }
                QaEventLog.info("Audio", "32-bit Float PCM -> $enabled")
            },
        ),
        QaControlItem.Slider(
            id = "audio.loudness_maximizer",
            category = "Audio & DSP",
            title = "Loudness Maximizer (Volume Boost)",
            description = "100%–200% Rust Loudness Maximizer gain",
            valueRange = 100f..200f,
            steps = 19,
            format = { "${it.toInt()}%" },
            getValue = { QaOverrides.getSlider("qa.audio.volume_boost", 100f) },
            setValue = { pct ->
                QaOverrides.setSlider("qa.audio.volume_boost", pct)
                OzoneRustAudioProcessor.instance.setVolumeBoostPercent(pct)
                audioQaScope.launch {
                    application.dataStore.edit { it[VolumeBoostPercentKey] = pct }
                }
            },
        ),
        QaControlItem.Choice(
            id = "audio.dualplay_mode",
            category = "Audio & DSP",
            title = "Dual Play Channel Split",
            description = "Sets DualPlayChannelState.mode directly",
            options = listOf(ChannelMode.OFF.name, ChannelMode.ACTIVE.name, ChannelMode.SWAPPED.name),
            getValue = { DualPlayChannelState.mode.name },
            setValue = { name ->
                val next = runCatching { ChannelMode.valueOf(name) }.getOrDefault(ChannelMode.OFF)
                DualPlayChannelState.mode = next
                QaOverrides.bumpRevision()
                QaEventLog.info("Audio", "DualPlay channel mode -> $next")
            },
        ),
        QaControlItem.Choice(
            id = "audio.space3d_mode",
            category = "Audio & DSP",
            title = "Space3D Acoustic Mode",
            description = "Writes spatial_audio_acoustic_mode preference",
            options = listOf("STUDIO", "CONCERT", "CLUB", "INTIMATE", "OFF"),
            getValue = { QaOverrides.getChoice("qa.audio.space3d", "OFF") },
            setValue = { mode ->
                QaOverrides.setChoice("qa.audio.space3d", mode)
                audioQaScope.launch {
                    application.dataStore.edit { it[SpatialAudioAcousticModeKey] = mode }
                }
                QaEventLog.info("Audio", "Space3D mode -> $mode")
            },
        ),
        QaControlItem.Action(
            id = "audio.simulate_buffering",
            category = "Audio & DSP",
            title = "Media3 Simulate Buffering",
            description = "Logs simulated buffering event (TODO: hook into active ExoPlayer)",
            actionLabel = "Sim",
            onClick = {
                QaEventLog.warn("Media3", "Simulated STATE_BUFFERING event")
            },
        ),
        QaControlItem.Action(
            id = "audio.simulate_error",
            category = "Audio & DSP",
            title = "Media3 Simulate Playback Error",
            description = "Logs simulated playback error event (TODO: hook into active ExoPlayer)",
            actionLabel = "Sim",
            onClick = {
                QaEventLog.error("Media3", "Simulated PlaybackException (ERROR_CODE_IO_UNSPECIFIED)")
            },
        ),
        QaControlItem.Probe(
            id = "probe.ozone_dsp_jni",
            category = "Audio & DSP",
            title = "ozone-dsp JNI Load Probe",
            description = "Verifies libozone_dsp.so loads safely without crashing",
            run = {
                val start = System.currentTimeMillis()
                val loaded = runCatching {
                    System.loadLibrary("ozone_dsp")
                    true
                }
                val elapsed = System.currentTimeMillis() - start
                loaded.fold(
                    onSuccess = {
                        QaProbeResult(
                            passed = OzoneRustAudioProcessor.isNativeAvailable,
                            summary = "libozone_dsp loaded; isNativeAvailable=${OzoneRustAudioProcessor.isNativeAvailable}",
                            durationMs = elapsed,
                        )
                    },
                    onFailure = { err ->
                        QaProbeResult(
                            passed = false,
                            summary = "Load failed: ${err.message ?: "UnsatisfiedLinkError"}",
                            durationMs = elapsed,
                        )
                    },
                )
            },
        ),
    )

    QaControlRegistry.registerAll(items)

    audioQaScope.launch {
        runCatching {
            val prefs = application.dataStore.data.first()
            prefs[EqualizerEnabledKey]?.let { QaOverrides.setToggle("qa.audio.eq_bypass", !it) }
            prefs[BitPerfectUsbEnabledKey]?.let { QaOverrides.setToggle("qa.audio.bit_perfect", it) }
            prefs[FloatAudioOutputEnabledKey]?.let { QaOverrides.setToggle("qa.audio.float_pcm", it) }
            prefs[VolumeBoostPercentKey]?.let { QaOverrides.setSlider("qa.audio.volume_boost", it) }
            prefs[EqualizerSelectedProfileIdKey]?.let { QaOverrides.setChoice("qa.audio.eq_preset", it) }
            prefs[SpatialAudioAcousticModeKey]?.let { QaOverrides.setChoice("qa.audio.space3d", it) }
        }
    }
}

private fun describeOutputDevices(context: Context): String {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "unavailable"
    val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    if (devices.isEmpty()) return "none"
    val labels = devices.map { device ->
        when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BT A2DP"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BT SCO"
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE Headset"
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            else -> "Type#${device.type}"
        }
    }.distinct()
    val sr = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "?"
    val fpb = am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "?"
    return "${labels.joinToString(", ")} · ${sr}Hz · ${fpb} fpb"
}
