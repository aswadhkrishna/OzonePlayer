package com.ozone.player.dsp

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.ozone.player.dsp.rust.ChannelMode
import com.ozone.player.dsp.rust.EqBandConfig
import com.ozone.player.dsp.rust.OzoneDspEngine
import com.ozone.player.dsp.rust.Space3dMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.playback.dualplay.ChannelMode as DualPlayChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import timber.log.Timber
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

enum class RustDspStatus {
    IDLE,
    ACTIVE,
    BYPASSED,
    FALLBACK,
}

@Immutable
data class RustDspDiagnostics(
    val status: RustDspStatus = RustDspStatus.IDLE,
    val encodingLabel: String = "Idle",
    val sampleRateHz: Int = 0,
    val processedBuffers: Long = 0L,
    val volumeBoostPercent: Float = 100f,
    val fallbackReason: String? = null,
)

/**
 * Crash-safe, battery-aware Media3 [BaseAudioProcessor] backed by the Rust `ozone_dsp` engine.
 *
 * Each ExoPlayer [androidx.media3.exoplayer.audio.AudioSink] owns its own [OzoneRustAudioProcessor]
 * instance (and native [OzoneDspEngine]), while EQ/preamp/channel/visualizer state is shared
 * across instances via the companion object so UI controls and lifecycle hooks apply uniformly.
 */
@UnstableApi
class OzoneRustAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val TAG = "OzoneRustAudioProcessor"
        private const val SPECTRUM_BAND_COUNT = 16
        private const val DIAGNOSTICS_THROTTLE_MS = 500L

        val instance: OzoneRustAudioProcessor by lazy { OzoneRustAudioProcessor() }

        @Volatile
        var isNativeAvailable: Boolean = true
            private set

        @Volatile
        private var hasLoggedNativeFailure: Boolean = false

        @Volatile
        private var sharedBypass: Boolean = false

        @Volatile
        private var sharedHardBypass: Boolean = false

        @Volatile
        private var sharedVolumeBoostPercent: Float = 100f

        @Volatile
        private var sharedFftEnabled: Boolean = false

        @Volatile
        private var sharedPreampDb: Float = 0f

        @Volatile
        private var sharedBalance: Float = 0f

        @Volatile
        private var sharedChannelMode: ChannelMode = ChannelMode.STEREO

        @Volatile
        private var sharedSpace3dMode: Space3dMode = Space3dMode.OFF

        @Volatile
        private var sharedSpace3dStrength: Float = 0.75f

        @Volatile
        private var sharedEqBands: List<EqBandConfig> = emptyList()

        @Volatile
        private var configVersion: Long = 0L

        private val processedBufferCount = AtomicLong(0L)

        @Volatile
        private var lastDiagnosticsEmitMs: Long = 0L

        private val emptySpectrum: List<Float> = List(SPECTRUM_BAND_COUNT) { 0f }
        private val _spectrum = MutableStateFlow(emptySpectrum)
        val spectrum: StateFlow<List<Float>> = _spectrum.asStateFlow()

        private val _diagnostics = MutableStateFlow(RustDspDiagnostics())
        val diagnostics: StateFlow<RustDspDiagnostics> = _diagnostics.asStateFlow()

        private fun encodingLabelFor(encoding: Int): String = when (encoding) {
            C.ENCODING_PCM_FLOAT -> "32-bit Float"
            C.ENCODING_PCM_16BIT -> "16-bit PCM"
            else -> "Idle"
        }

        private fun markNativeFailed(t: Throwable) {
            isNativeAvailable = false
            val reason = "${t::class.simpleName}: ${t.message}"
            val current = _diagnostics.value
            _diagnostics.value = current.copy(
                status = RustDspStatus.FALLBACK,
                processedBuffers = processedBufferCount.get(),
                fallbackReason = reason,
            )
            if (!hasLoggedNativeFailure) {
                hasLoggedNativeFailure = true
                Timber.tag(TAG).e(t, "Rust DSP native engine unavailable; falling back to pass-through")
            }
        }
    }

    private var engine: OzoneDspEngine? = null
    private var appliedConfigVersion: Long = -1L
    private var scratchBytes: ByteArray = ByteArray(0)
    private var configuredEncoding: Int = C.ENCODING_INVALID
    private var configuredSampleRateHz: Int = 0

    val spectrum: StateFlow<List<Float>>
        get() = Companion.spectrum

    val diagnostics: StateFlow<RustDspDiagnostics>
        get() = Companion.diagnostics

    val isBoostActive: Boolean
        get() = sharedVolumeBoostPercent > 100.5f

    val isEqActive: Boolean
        get() =
            !sharedBypass && (
                abs(sharedPreampDb) > 0.01f ||
                    sharedEqBands.any { it.enabled && abs(it.gainDb) >= 0.01f }
                )

    val isHardBypassed: Boolean
        get() = sharedHardBypass

    val isSpace3dActive: Boolean
        get() = sharedSpace3dMode == Space3dMode.ATMOS_DYNAMIC

    val isBalanceActive: Boolean
        get() = abs(sharedBalance) > 0.005f

    val needsProcessing: Boolean
        get() =
            !sharedHardBypass && (
                isEqActive ||
                    isBoostActive ||
                    isSpace3dActive ||
                    isBalanceActive ||
                    sharedChannelMode != ChannelMode.STEREO ||
                    sharedFftEnabled
                )

    fun updateEq(
        bands: List<EqBandConfig>,
        preampDb: Float = sharedPreampDb,
        bypass: Boolean = sharedBypass,
    ) {
        val nextBands = bands.toList()
        val quantizedPreamp = RustEqMapper.quantizeDb(preampDb)
        if (nextBands == sharedEqBands &&
            abs(quantizedPreamp - sharedPreampDb) < 0.05f &&
            bypass == sharedBypass
        ) {
            return
        }
        sharedEqBands = nextBands
        sharedPreampDb = quantizedPreamp
        sharedBypass = bypass
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setBypass(bypass: Boolean) {
        if (bypass == sharedBypass) return
        sharedBypass = bypass
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setHardBypass(hardBypass: Boolean) {
        if (hardBypass == sharedHardBypass) return
        sharedHardBypass = hardBypass
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setVolumeBoostPercent(percent: Float) {
        val quantized = percent.coerceIn(100f, 200f).roundToInt().toFloat()
        if (quantized == sharedVolumeBoostPercent) return
        sharedVolumeBoostPercent = quantized
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setPreampDb(db: Float) {
        sharedPreampDb = db
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        val snapped = if (abs(clamped) < 0.005f) 0f else clamped
        if (abs(snapped - sharedBalance) < 0.001f && (snapped == 0f) == (sharedBalance == 0f)) {
            return
        }
        sharedBalance = snapped
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setChannelMode(mode: ChannelMode) {
        sharedChannelMode = mode
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setSpace3dMode(mode: Space3dMode, strength: Float = sharedSpace3dStrength) {
        val clampedStrength = strength.coerceIn(0f, 1f)
        if (mode == sharedSpace3dMode && abs(clampedStrength - sharedSpace3dStrength) < 0.005f) {
            return
        }
        sharedSpace3dMode = mode
        sharedSpace3dStrength = clampedStrength
        configVersion++
        syncConfigToEngine()
        emitConfiguredStateIfReady()
    }

    fun setVisualizerActive(active: Boolean) {
        sharedFftEnabled = active
        configVersion++
        if (!active) {
            _spectrum.value = emptySpectrum
        }
        val currentEngine = engine
        if (currentEngine != null && isNativeAvailable) {
            runCatching {
                currentEngine.setFftEnabled(active)
            }.onFailure { t ->
                markNativeFailed(t)
                engine = null
                return
            }
        }
        emitConfiguredStateIfReady()
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        val channels = inputAudioFormat.channelCount
        val sampleRate = inputAudioFormat.sampleRate

        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }

        if (channels !in 1..2 || sampleRate < 8000) {
            return AudioFormat.NOT_SET
        }

        runCatching { engine?.close() }
        engine = null
        appliedConfigVersion = -1L
        configuredEncoding = encoding
        configuredSampleRateHz = sampleRate

        if (isNativeAvailable) {
            runCatching {
                OzoneDspEngine(sampleRate.toUInt(), channels.toUInt())
            }.onSuccess { created ->
                engine = created
                syncConfigToEngine()
            }.onFailure { t ->
                markNativeFailed(t)
                engine = null
            }
        }

        emitConfiguredStateIfReady()
        return inputAudioFormat
    }

    // Keep processor active for any valid PCM format so toggling Rust DSP / Atmos Dynamic
    // ON or OFF mid-track takes effect on the very next audio frame without sink skip.
    override fun isActive(): Boolean = inputAudioFormat != AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val dsp = engine
        if (!isNativeAvailable || dsp == null || !needsProcessing) {
            if (isNativeAvailable && dsp != null && _diagnostics.value.status != RustDspStatus.BYPASSED) {
                emitDiagnostics(RustDspStatus.BYPASSED, fallbackReason = null)
            }
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (appliedConfigVersion != configVersion) {
            syncConfigToEngine()
        }

        if (scratchBytes.size != remaining) {
            scratchBytes = ByteArray(remaining)
        }
        inputBuffer.get(scratchBytes)

        val processed = runCatching {
            val outputBytes = when (configuredEncoding) {
                C.ENCODING_PCM_FLOAT -> dsp.processPcmF32(scratchBytes)
                else -> dsp.processPcm16(scratchBytes)
            }
            if (sharedFftEnabled) {
                val bands = dsp.getSpectrumBands()
                if (bands.size == SPECTRUM_BAND_COUNT) {
                    _spectrum.value = bands
                }
            }
            val count = processedBufferCount.incrementAndGet()
            val now = SystemClock.elapsedRealtime()
            if (_diagnostics.value.status != RustDspStatus.ACTIVE ||
                now - lastDiagnosticsEmitMs >= DIAGNOSTICS_THROTTLE_MS
            ) {
                lastDiagnosticsEmitMs = now
                _diagnostics.value = RustDspDiagnostics(
                    status = RustDspStatus.ACTIVE,
                    encodingLabel = encodingLabelFor(configuredEncoding),
                    sampleRateHz = configuredSampleRateHz,
                    processedBuffers = count,
                    volumeBoostPercent = sharedVolumeBoostPercent,
                    fallbackReason = null,
                )
            }
            outputBytes
        }.getOrElse { t ->
            markNativeFailed(t)
            runCatching { dsp.close() }
            engine = null
            scratchBytes
        }

        val out = replaceOutputBuffer(processed.size)
        out.put(processed)
        out.flip()
    }

    override fun onFlush() {
        val dsp = engine ?: return
        if (!isNativeAvailable) return
        runCatching {
            dsp.reset()
        }.onFailure { t ->
            markNativeFailed(t)
            engine = null
        }
    }

    override fun onReset() {
        runCatching { engine?.close() }
        engine = null
        appliedConfigVersion = -1L
        scratchBytes = ByteArray(0)
        configuredEncoding = C.ENCODING_INVALID
        configuredSampleRateHz = 0
        _diagnostics.value = if (isNativeAvailable) {
            RustDspDiagnostics(
                status = RustDspStatus.IDLE,
                encodingLabel = "Idle",
                sampleRateHz = 0,
                processedBuffers = processedBufferCount.get(),
                volumeBoostPercent = sharedVolumeBoostPercent,
                fallbackReason = null,
            )
        } else {
            _diagnostics.value.copy(
                status = RustDspStatus.FALLBACK,
                encodingLabel = "Idle",
                sampleRateHz = 0,
                processedBuffers = processedBufferCount.get(),
                volumeBoostPercent = sharedVolumeBoostPercent,
            )
        }
    }

    private fun emitConfiguredStateIfReady() {
        if (configuredEncoding == C.ENCODING_INVALID) return
        if (!isNativeAvailable) {
            _diagnostics.value = _diagnostics.value.copy(
                status = RustDspStatus.FALLBACK,
                encodingLabel = encodingLabelFor(configuredEncoding),
                sampleRateHz = configuredSampleRateHz,
                processedBuffers = processedBufferCount.get(),
                volumeBoostPercent = sharedVolumeBoostPercent,
            )
            return
        }
        if (engine != null) {
            val targetStatus = if (needsProcessing) RustDspStatus.ACTIVE else RustDspStatus.BYPASSED
            emitDiagnostics(targetStatus, fallbackReason = null)
        }
    }

    private fun emitDiagnostics(status: RustDspStatus, fallbackReason: String?) {
        lastDiagnosticsEmitMs = SystemClock.elapsedRealtime()
        _diagnostics.value = RustDspDiagnostics(
            status = status,
            encodingLabel = encodingLabelFor(configuredEncoding),
            sampleRateHz = configuredSampleRateHz,
            processedBuffers = processedBufferCount.get(),
            volumeBoostPercent = sharedVolumeBoostPercent,
            fallbackReason = fallbackReason,
        )
    }

    private fun syncConfigToEngine() {
        val dsp = engine ?: return
        if (!isNativeAvailable) return
        val targetVersion = configVersion
        runCatching {
            val effectiveBalance =
                if (sharedHardBypass || DualPlayChannelState.mode != DualPlayChannelMode.OFF) {
                    0f
                } else {
                    sharedBalance
                }
            dsp.setBypass(!needsProcessing)
            dsp.setPreampDb(if (sharedBypass) 0f else sharedPreampDb)
            dsp.setBalance(effectiveBalance)
            dsp.setChannelMode(sharedChannelMode)
            dsp.setSpace3dMode(sharedSpace3dMode, sharedSpace3dStrength)
            dsp.setEqBands(if (sharedBypass) emptyList() else sharedEqBands)
            dsp.setVolumeBoostPercent(sharedVolumeBoostPercent)
            dsp.setFftEnabled(sharedFftEnabled)
            appliedConfigVersion = targetVersion
        }.onFailure { t ->
            markNativeFailed(t)
            runCatching { dsp.close() }
            engine = null
        }
    }
}
