/*
 * Ozone Player (2026)
 * Live Audio Signal Path Telemetry
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.playback.dsp

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.common.Format
import com.ozone.player.dsp.OzoneRustAudioProcessor
import com.ozone.player.dsp.RustDspStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.playback.processor.AcousticSpaceMode
import moe.rukamori.archivetune.playback.processor.AutoEqAudioProcessor
import moe.rukamori.archivetune.playback.processor.EnhanceAudioProcessor
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor
import moe.rukamori.archivetune.playback.processor.SoftwareGainAudioProcessor
import moe.rukamori.archivetune.playback.processor.SpatialProcessor

data class AudioSourceTelemetry(
    val title: String = "",
    val artist: String = "",
    val codec: String = "PCM",
    val sampleRate: Int = 44100,
    val channelCount: Int = 2,
    val bitDepth: String = "16-bit",
    val bitrateKbps: Int = 0,
    val pcmEncoding: Int = C.ENCODING_PCM_16BIT,
    val providerLabel: String? = null,
)

data class StreamOriginInfo(
    val provider: String,
    val streamUrl: String? = null,
    val bitrateKbps: Int = 0,
    val codecLabel: String? = null,
)

object UpgradedStreamOriginStore {
    private const val FAILED_UPGRADE_TTL_MS = 30 * 60 * 1000L
    private const val MAX_ORIGIN_ENTRIES = 200
    private const val MAX_FAILED_ENTRIES = 300

    private val cache: MutableMap<String, StreamOriginInfo> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, StreamOriginInfo>(MAX_ORIGIN_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StreamOriginInfo>): Boolean =
                size > MAX_ORIGIN_ENTRIES
        },
    )
    private val failedJioSaavnUpgrades: MutableMap<String, Long> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(MAX_FAILED_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>): Boolean =
                size > MAX_FAILED_ENTRIES
        },
    )

    fun put(mediaId: String, info: StreamOriginInfo) {
        if (mediaId.isBlank()) return
        cache[mediaId] = info
    }

    fun get(mediaId: String): StreamOriginInfo? =
        if (mediaId.isBlank()) null else cache[mediaId]

    fun remove(mediaId: String) {
        if (mediaId.isNotBlank()) cache.remove(mediaId)
    }

    fun markJioSaavnUpgradeFailed(mediaId: String) {
        if (mediaId.isBlank()) return
        failedJioSaavnUpgrades[mediaId] = System.currentTimeMillis()
        if (cache[mediaId]?.provider.equals("jiosaavn", ignoreCase = true)) {
            cache.remove(mediaId)
        }
    }

    fun isJioSaavnUpgradeBlocked(mediaId: String): Boolean {
        if (mediaId.isBlank()) return false
        val failedAt = failedJioSaavnUpgrades[mediaId] ?: return false
        if (System.currentTimeMillis() - failedAt < FAILED_UPGRADE_TTL_MS) {
            return true
        }
        failedJioSaavnUpgrades.remove(mediaId)
        return false
    }

    fun clear() {
        cache.clear()
        failedJioSaavnUpgrades.clear()
    }

    fun providerDisplayLabel(provider: String?): String? = when (provider?.lowercase()) {
        "jiosaavn" -> "JioSaavn"
        "youtube" -> "YouTube"
        "local" -> "Local"
        "subsonic" -> "Subsonic"
        "qbdlx", "qobuz", "squid", "kennyy", "arcod" -> "HiFi"
        else -> null
    }
}

data class AudioDspTelemetry(
    val autoEqEnabled: Boolean = false,
    val autoEqModel: String? = null,
    val autoEqFilterCount: Int = 0,
    val graphicEqEnabled: Boolean = false,
    val graphicEqSummary: String? = null,
    val spatialEnabled: Boolean = false,
    val acousticSpaceMode: AcousticSpaceMode = AcousticSpaceMode.CROSSFEED,
    val dualPlayEnabled: Boolean = false,
    val dualPlayEar: String? = null,
    val enhanceEnabled: Boolean = false,
    val enhanceActive: Boolean = false,
    val precisionStageLabel: String = "Direct Passthrough",
    val isFloatStageActive: Boolean = false,
    val isBitExactBypass: Boolean = true,
    val softwareGainDb: Float = 0f,
    val rustDspStatus: RustDspStatus = RustDspStatus.IDLE,
    val rustFallbackReason: String? = null,
    val rustProcessedBuffers: Long = 0L,
    val audioOffloadEnabled: Boolean = false,
)

data class AudioSinkTelemetry(
    val sampleRate: Int = 44100,
    val channelCount: Int = 2,
    val bitDepth: String = "16-bit PCM",
    val deviceName: String = "Phone Speaker",
    val deviceType: String = "Built-in",
    val isUsbDac: Boolean = false,
    val isBluetooth: Boolean = false,
    val isBitPerfect: Boolean = false,
    val mixerModeLabel: String = "Android Shared Mixer",
)

data class SignalPathSnapshot(
    val source: AudioSourceTelemetry = AudioSourceTelemetry(),
    val dsp: AudioDspTelemetry = AudioDspTelemetry(),
    val sink: AudioSinkTelemetry = AudioSinkTelemetry(),
)

object PipelineTelemetry {
    private val _snapshot = MutableStateFlow(SignalPathSnapshot())
    val snapshot: StateFlow<SignalPathSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var lastSourcePcmEncoding: Int = C.ENCODING_PCM_16BIT

    @Volatile
    private var lastSinkInputEncoding: Int = C.ENCODING_PCM_16BIT

    @Volatile
    private var lastBypassActive: Boolean = true

    @Volatile
    private var lastHardwareEncoding: Int = C.ENCODING_PCM_16BIT

    @Volatile
    private var lastHardwareSampleRate: Int = 44100

    @Volatile
    private var lastHardwareBitPerfectVerified: Boolean = false

    @Volatile
    private var lastAudioOffloadEnabled: Boolean = false

    fun updateSource(
        format: Format?,
        title: String = "",
        artist: String = "",
        providerLabel: String? = null,
    ) {
        if (format == null) return

        val mime = format.sampleMimeType ?: ""
        val codec = when {
            mime.contains("flac", ignoreCase = true) -> "FLAC Lossless"
            mime.contains("alac", ignoreCase = true) -> "ALAC Lossless"
            mime.contains("opus", ignoreCase = true) -> "Opus"
            mime.contains("mp4a", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "AAC"
            mime.contains("mpeg", ignoreCase = true) -> "MP3"
            mime.contains("vorbis", ignoreCase = true) -> "Vorbis"
            mime.isNotBlank() -> mime.substringAfterLast("/").uppercase()
            else -> _snapshot.value.source.codec
        }

        val enc = if (format.pcmEncoding != C.ENCODING_INVALID && format.pcmEncoding != 0) {
            format.pcmEncoding
        } else {
            lastSourcePcmEncoding
        }
        val bitDepth = formatEncodingLabel(enc, format.averageBitrate)

        val sr = if (format.sampleRate > 0) format.sampleRate else _snapshot.value.source.sampleRate
        val ch = if (format.channelCount > 0) format.channelCount else _snapshot.value.source.channelCount
        val rawBr = when {
            format.bitrate > 0 -> format.bitrate
            format.peakBitrate > 0 -> format.peakBitrate
            format.averageBitrate > 0 -> format.averageBitrate
            else -> 0
        }
        val kbps = if (rawBr > 2000) rawBr / 1000 else rawBr

        val current = _snapshot.value
        _snapshot.value = current.copy(
            source = AudioSourceTelemetry(
                title = title.ifEmpty { current.source.title },
                artist = artist.ifEmpty { current.source.artist },
                codec = codec,
                sampleRate = sr,
                channelCount = ch,
                bitDepth = bitDepth,
                bitrateKbps = kbps,
                pcmEncoding = enc,
                providerLabel = providerLabel ?: current.source.providerLabel,
            )
        )
    }

    fun updateSourceProvider(providerLabel: String?) {
        if (providerLabel.isNullOrBlank()) return
        val current = _snapshot.value
        if (current.source.providerLabel == providerLabel) return
        _snapshot.value = current.copy(
            source = current.source.copy(providerLabel = providerLabel),
        )
    }

    fun updatePrecisionStage(
        sourceEncoding: Int,
        sinkInputEncoding: Int,
        sampleRate: Int,
        channels: Int,
        isBitExactBypass: Boolean,
    ) {
        lastSourcePcmEncoding = sourceEncoding
        lastSinkInputEncoding = sinkInputEncoding
        lastBypassActive = isBitExactBypass

        val current = _snapshot.value
        val floatActive = sinkInputEncoding == C.ENCODING_PCM_FLOAT
        val stageLabel = when {
            isBitExactBypass && floatActive -> "Bit-Exact Hi-Res Transport"
            isBitExactBypass -> "Bit-Exact Bypass"
            floatActive -> "32-bit Float DSP"
            else -> "16-bit DSP"
        }
        val sourceDepthLabel = formatEncodingLabel(sourceEncoding, current.source.bitrateKbps * 1000)
        _snapshot.value = current.copy(
            source = current.source.copy(
                sampleRate = sampleRate,
                channelCount = channels,
                bitDepth = sourceDepthLabel,
                pcmEncoding = sourceEncoding,
            ),
            dsp = current.dsp.copy(
                precisionStageLabel = stageLabel,
                isFloatStageActive = floatActive,
                isBitExactBypass = isBitExactBypass,
                softwareGainDb = BitPerfectUsbController.softwareGainDb(),
            ),
        )
    }

    fun updateHardwareMixer(
        encoding: Int,
        sampleRate: Int,
        bitPerfectVerified: Boolean,
    ) {
        lastHardwareEncoding = encoding
        lastHardwareSampleRate = sampleRate
        lastHardwareBitPerfectVerified = bitPerfectVerified

        val bpStatus = BitPerfectUsbController.status.value
        val unityGain = SoftwareGainAudioProcessor.sharedGainLinear >= 0.999f
        val verified = bitPerfectVerified &&
            bpStatus is BitPerfectUsbController.Status.Active &&
            lastBypassActive &&
            unityGain
        val mixerLabel = when {
            verified -> "Bit-Perfect USB Mixer (API 34+)"
            bitPerfectVerified && bpStatus is BitPerfectUsbController.Status.Active && !unityGain ->
                String.format(java.util.Locale.US, "USB Mixer (%.1f dB Software Gain)", BitPerfectUsbController.softwareGainDb())
            bpStatus is BitPerfectUsbController.Status.SuspendedForDualPlay -> "Shared Mixer (Dual Play)"
            bpStatus is BitPerfectUsbController.Status.SuspendedForCast -> "Remote Output (Cast / DLNA)"
            bpStatus is BitPerfectUsbController.Status.NoMatch -> "Android Shared Mixer (No DAC Match)"
            else -> "Android Shared Mixer"
        }
        val sinkDepthLabel = BitPerfectUsbController.label(encoding)
        val current = _snapshot.value
        _snapshot.value = current.copy(
            sink = current.sink.copy(
                sampleRate = sampleRate,
                bitDepth = sinkDepthLabel,
                isBitPerfect = verified,
                mixerModeLabel = mixerLabel,
            ),
        )
    }

    fun updateDsp(
        dualPlayActive: Boolean = _snapshot.value.dsp.dualPlayEnabled,
        dualPlayEar: String? = _snapshot.value.dsp.dualPlayEar,
        audioOffloadEnabled: Boolean = lastAudioOffloadEnabled,
    ) {
        lastAudioOffloadEnabled = audioOffloadEnabled
        val autoEq = AutoEqAudioProcessor.instance
        val autoEqProfile = autoEq.profile
        val graphicEqCfg = GraphicEqAudioProcessor.globalConfig
        val enhance = EnhanceAudioProcessor.instance
        val rustDsp = OzoneRustAudioProcessor.instance
        val rustDiag = rustDsp.diagnostics.value
        val rustInFallback =
            !OzoneRustAudioProcessor.isNativeAvailable ||
                rustDiag.status == RustDspStatus.FALLBACK

        val current = _snapshot.value
        val rustDspActive =
            !audioOffloadEnabled &&
                !rustInFallback &&
                !rustDsp.isHardBypassed &&
                (rustDsp.isEqActive || rustDsp.isBalanceActive || rustDsp.isBoostActive)
        val graphicEqActive =
            !audioOffloadEnabled && (
                graphicEqCfg.isEffectivelyActive ||
                    GraphicEqAudioProcessor.isEffectivelyActive ||
                    rustDspActive
                )
        val autoEqActive = !audioOffloadEnabled && autoEq.enabled && autoEqProfile != null
        val spatialActive = !audioOffloadEnabled && SpatialProcessor.globalEnabled
        val enhanceActive = !audioOffloadEnabled && enhance.isEffectivelyActive
        val anyDspActive =
            autoEqActive ||
                graphicEqActive ||
                spatialActive ||
                enhanceActive ||
                dualPlayActive
        val isFloat = !audioOffloadEnabled && (lastSinkInputEncoding == C.ENCODING_PCM_FLOAT || anyDspActive)
        val isBypass = !audioOffloadEnabled && !anyDspActive && lastBypassActive && !dualPlayActive
        val stageLabel = when {
            audioOffloadEnabled -> "Hardware Audio Offload (DSP Bypassed)"
            dualPlayActive -> "Dual Play Isolated (32-bit Float / Split)"
            rustInFallback && anyDspActive ->
                if (isFloat) "32-bit Float DSP (Kotlin Fallback)" else "16-bit DSP (Kotlin Fallback)"
            isBypass && lastSinkInputEncoding == C.ENCODING_PCM_FLOAT -> "Bit-Exact Hi-Res Transport"
            isBypass -> "Bit-Exact Bypass"
            rustDiag.status == RustDspStatus.ACTIVE ->
                if (isFloat) "32-bit Float Rust DSP (${rustDiag.processedBuffers} bufs)"
                else "16-bit Rust DSP (${rustDiag.processedBuffers} bufs)"
            isFloat -> "32-bit Float DSP"
            else -> "16-bit DSP"
        }

        val eqSummary = when {
            audioOffloadEnabled -> null
            graphicEqCfg.systemEffectsPassthrough -> "System Effects Passthrough"
            graphicEqActive -> buildList {
                if (graphicEqCfg.hasBandGain || (!rustInFallback && rustDsp.isEqActive)) add("15-Band EQ")
                if (graphicEqCfg.clarityEnabled) add("Clarity")
                if (kotlin.math.abs(graphicEqCfg.toneBassDb) > 0.01f || kotlin.math.abs(graphicEqCfg.toneTrebleDb) > 0.01f) add("Tone")
                if (kotlin.math.abs(graphicEqCfg.balance) > 0.01f || (!rustInFallback && rustDsp.isBalanceActive)) add("Balance")
                if (!rustInFallback && rustDsp.isBoostActive) add("Boost ${rustDiag.volumeBoostPercent.toInt()}%")
                if (rustInFallback) add("Kotlin Fallback")
                if (isEmpty()) add("15-Band EQ")
            }.joinToString(" + ")
            else -> null
        }

        _snapshot.value = current.copy(
            dsp = AudioDspTelemetry(
                autoEqEnabled = autoEqActive,
                autoEqModel = autoEqProfile?.name,
                autoEqFilterCount = autoEqProfile?.filters?.size ?: 0,
                graphicEqEnabled = graphicEqActive,
                graphicEqSummary = eqSummary,
                spatialEnabled = spatialActive,
                acousticSpaceMode = SpatialProcessor.globalAcousticMode,
                dualPlayEnabled = dualPlayActive,
                dualPlayEar = dualPlayEar,
                enhanceEnabled = !audioOffloadEnabled && enhance.enabled,
                enhanceActive = enhanceActive,
                precisionStageLabel = stageLabel,
                isFloatStageActive = isFloat,
                isBitExactBypass = isBypass,
                softwareGainDb = BitPerfectUsbController.softwareGainDb(),
                rustDspStatus = rustDiag.status,
                rustFallbackReason = rustDiag.fallbackReason,
                rustProcessedBuffers = rustDiag.processedBuffers,
                audioOffloadEnabled = audioOffloadEnabled,
            )
        )
    }

    fun updateSink(
        context: Context,
        sinkSampleRate: Int = lastHardwareSampleRate,
        sinkChannels: Int = _snapshot.value.sink.channelCount,
    ) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var devName = "Phone Speaker"
        var devType = "Built-in"
        var isUsb = false
        var isBt = false

        if (audioManager != null) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val activeDevice = devices.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    d.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_LINE_ANALOG
            } ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

            if (activeDevice != null) {
                devName = activeDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: when (activeDevice.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth Audio Device"
                    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC / Headset"
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headphones"
                    else -> "Phone Speaker"
                }

                devType = when (activeDevice.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (A2DP)"
                    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "3.5mm Headphone Jack"
                    else -> "Built-in Speaker"
                }

                isUsb = activeDevice.type == AudioDeviceInfo.TYPE_USB_DEVICE || activeDevice.type == AudioDeviceInfo.TYPE_USB_HEADSET
                isBt = activeDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
        }

        val bpStatus = BitPerfectUsbController.status.value
        val unityGain = SoftwareGainAudioProcessor.sharedGainLinear >= 0.999f
        val verifiedBitPerfect = isUsb &&
            lastHardwareBitPerfectVerified &&
            bpStatus is BitPerfectUsbController.Status.Active &&
            lastBypassActive &&
            unityGain

        val sinkBitDepth = when {
            bpStatus is BitPerfectUsbController.Status.Active -> bpStatus.formatLabel.ifBlank { BitPerfectUsbController.label(lastHardwareEncoding) }
            lastHardwareEncoding != C.ENCODING_INVALID -> BitPerfectUsbController.label(lastHardwareEncoding)
            else -> "16-bit Dithered (TPDF)"
        }

        val mixerLabel = when {
            verifiedBitPerfect -> "Bit-Perfect USB Mixer (API 34+)"
            isUsb && lastHardwareBitPerfectVerified && bpStatus is BitPerfectUsbController.Status.Active && !unityGain ->
                String.format(java.util.Locale.US, "USB Mixer (%.1f dB Software Gain)", BitPerfectUsbController.softwareGainDb())
            bpStatus is BitPerfectUsbController.Status.SuspendedForDualPlay -> "Shared Mixer (Dual Play)"
            bpStatus is BitPerfectUsbController.Status.SuspendedForCast -> "Remote Output (Cast / DLNA)"
            bpStatus is BitPerfectUsbController.Status.NoMatch -> "Android Shared Mixer (No DAC Match)"
            else -> "Android Shared Mixer"
        }

        val current = _snapshot.value
        _snapshot.value = current.copy(
            sink = AudioSinkTelemetry(
                sampleRate = if (bpStatus is BitPerfectUsbController.Status.Active) bpStatus.sampleRate else sinkSampleRate,
                channelCount = sinkChannels,
                bitDepth = sinkBitDepth,
                deviceName = if (bpStatus is BitPerfectUsbController.Status.Active) bpStatus.deviceName else devName,
                deviceType = devType,
                isUsbDac = isUsb,
                isBluetooth = isBt,
                isBitPerfect = verifiedBitPerfect,
                mixerModeLabel = mixerLabel,
            )
        )
    }

    private fun formatEncodingLabel(encoding: Int, averageBitrate: Int): String = when (encoding) {
        C.ENCODING_PCM_8BIT -> "8-bit PCM"
        C.ENCODING_PCM_24BIT -> "24-bit Hi-Res"
        C.ENCODING_PCM_32BIT -> "32-bit Hi-Res"
        C.ENCODING_PCM_FLOAT -> "32-bit Float"
        C.ENCODING_PCM_16BIT -> if (averageBitrate > 500_000) "16-bit Lossless" else "16-bit"
        else -> "16-bit"
    }
}
