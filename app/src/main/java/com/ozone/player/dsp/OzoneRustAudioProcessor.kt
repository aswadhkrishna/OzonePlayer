package com.ozone.player.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.ozone.player.dsp.rust.ChannelMode
import com.ozone.player.dsp.rust.EqBandConfig
import com.ozone.player.dsp.rust.OzoneDspEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.nio.ByteBuffer
import kotlin.math.abs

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

        val instance: OzoneRustAudioProcessor by lazy { OzoneRustAudioProcessor() }

        @Volatile
        var isNativeAvailable: Boolean = true
            private set

        @Volatile
        private var hasLoggedNativeFailure: Boolean = false

        @Volatile
        private var sharedBypass: Boolean = false

        @Volatile
        private var sharedFftEnabled: Boolean = false

        @Volatile
        private var sharedPreampDb: Float = 0f

        @Volatile
        private var sharedChannelMode: ChannelMode = ChannelMode.STEREO

        @Volatile
        private var sharedEqBands: List<EqBandConfig> = emptyList()

        @Volatile
        private var configVersion: Long = 0L

        private val emptySpectrum: List<Float> = List(SPECTRUM_BAND_COUNT) { 0f }
        private val _spectrum = MutableStateFlow(emptySpectrum)
        val spectrum: StateFlow<List<Float>> = _spectrum.asStateFlow()

        private fun markNativeFailed(t: Throwable) {
            isNativeAvailable = false
            if (!hasLoggedNativeFailure) {
                hasLoggedNativeFailure = true
                Timber.tag(TAG).e(t, "Rust DSP native engine unavailable; falling back to pass-through")
            }
        }
    }

    private var engine: OzoneDspEngine? = null
    private var appliedConfigVersion: Long = -1L
    private var scratchBytes: ByteArray = ByteArray(0)

    val spectrum: StateFlow<List<Float>>
        get() = Companion.spectrum

    val needsProcessing: Boolean
        get() {
            if (sharedFftEnabled) return true
            if (sharedBypass) return false
            if (abs(sharedPreampDb) > 0.01f) return true
            if (sharedChannelMode != ChannelMode.STEREO) return true
            return sharedEqBands.any { it.enabled && abs(it.gainDb) >= 0.01f }
        }

    fun updateEq(
        bands: List<EqBandConfig>,
        preampDb: Float = sharedPreampDb,
        bypass: Boolean = sharedBypass,
    ) {
        sharedEqBands = bands.toList()
        sharedPreampDb = preampDb
        sharedBypass = bypass
        configVersion++
        syncConfigToEngine()
    }

    fun setBypass(bypass: Boolean) {
        sharedBypass = bypass
        configVersion++
        syncConfigToEngine()
    }

    fun setPreampDb(db: Float) {
        sharedPreampDb = db
        configVersion++
        syncConfigToEngine()
    }

    fun setChannelMode(mode: ChannelMode) {
        sharedChannelMode = mode
        configVersion++
        syncConfigToEngine()
    }

    fun setVisualizerActive(active: Boolean) {
        sharedFftEnabled = active
        configVersion++
        if (!active) {
            _spectrum.value = emptySpectrum
        }
        val currentEngine = engine ?: return
        if (!isNativeAvailable) return
        runCatching {
            currentEngine.setFftEnabled(active)
        }.onFailure { t ->
            markNativeFailed(t)
            engine = null
        }
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        val channels = inputAudioFormat.channelCount
        val sampleRate = inputAudioFormat.sampleRate

        if (encoding != C.ENCODING_PCM_16BIT || channels !in 1..2 || sampleRate < 8000) {
            return AudioFormat.NOT_SET
        }

        runCatching { engine?.close() }
        engine = null
        appliedConfigVersion = -1L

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

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val dsp = engine
        if (!isNativeAvailable || dsp == null || !needsProcessing) {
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
            val outputBytes = dsp.processPcm16(scratchBytes)
            if (sharedFftEnabled) {
                val bands = dsp.getSpectrumBands()
                if (bands.size == SPECTRUM_BAND_COUNT) {
                    _spectrum.value = bands
                }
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
    }

    private fun syncConfigToEngine() {
        val dsp = engine ?: return
        if (!isNativeAvailable) return
        val targetVersion = configVersion
        runCatching {
            dsp.setBypass(sharedBypass)
            dsp.setPreampDb(sharedPreampDb)
            dsp.setChannelMode(sharedChannelMode)
            dsp.setEqBands(sharedEqBands)
            dsp.setFftEnabled(sharedFftEnabled)
            appliedConfigVersion = targetVersion
        }.onFailure { t ->
            markNativeFailed(t)
            runCatching { dsp.close() }
            engine = null
        }
    }
}
