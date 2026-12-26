/*
 * Ozone Player (2026) | 15-Band Precision Software DSP Equalizer
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.processor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.ozone.player.dsp.OzoneRustAudioProcessor
import com.ozone.player.dsp.RustDspStatus
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Curated studio-grade EQ presets native to Ozone Player's 15-band ISO graphic EQ.
 */
data class GraphicEqPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val bandsMb: List<Int>,
    val clarity: Boolean = false,
    val toneBassDb: Float = 0f,
    val toneTrebleDb: Float = 0f,
)

/**
 * 15-band ISO software DSP equalizer + preamp headroom + tone/balance/clarity processor.
 *
 * Processes audio in 64-bit internal precision for both 16-bit PCM and 32-bit float streams.
 * Configuration updates publish an immutable [Config] snapshot atomically via [globalConfig];
 * each ExoPlayer audio sink owns an independent [GraphicEqAudioProcessor] instance with its
 * own per-channel biquad filter state, preventing filter contamination across Player A,
 * Crossfade Standby Deck, and Dual Play Player B.
 */
@UnstableApi
class GraphicEqAudioProcessor : BaseAudioProcessor() {

    data class Config(
        val version: Long = 0L,
        val enabled: Boolean = false,
        val systemEffectsPassthrough: Boolean = false,
        val bandsDb: FloatArray = FloatArray(BAND_COUNT),
        val preampDb: Float = 0f,
        val toneBassDb: Float = 0f,
        val toneTrebleDb: Float = 0f,
        val balance: Float = 0f,
        val clarityEnabled: Boolean = false,
        val bassBoostDb: Float = 0f,
    ) {
        val hasBandGain: Boolean = bandsDb.any { abs(it) > 0.01f }

        val isNeutral: Boolean =
            !hasBandGain &&
                abs(preampDb) <= 0.01f &&
                abs(toneBassDb) <= 0.01f &&
                abs(toneTrebleDb) <= 0.01f &&
                abs(balance) <= 0.01f &&
                !clarityEnabled &&
                bassBoostDb <= 0.01f

        val isEffectivelyActive: Boolean =
            enabled && !systemEffectsPassthrough && !isNeutral

        val canBoost: Boolean =
            enabled && !systemEffectsPassthrough && (
                preampDb > 0.01f ||
                    toneBassDb > 0.01f ||
                    toneTrebleDb > 0.01f ||
                    clarityEnabled ||
                    bassBoostDb > 0.01f ||
                    bandsDb.any { it > 0.01f }
                )

        val headroomDb: Float = run {
            var maxBoost = 0f
            for (g in bandsDb) if (g > maxBoost) maxBoost = g
            if (toneBassDb > maxBoost) maxBoost = toneBassDb
            if (toneTrebleDb > maxBoost) maxBoost = toneTrebleDb
            if (bassBoostDb > maxBoost) maxBoost = bassBoostDb
            if (clarityEnabled && CLARITY_HEADROOM_DB > maxBoost) {
                maxBoost = CLARITY_HEADROOM_DB
            }
            maxBoost
        }

        val effectivePreampLinear: Float = dbToLinear(preampDb - headroomDb)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Config) return false
            return version == other.version
        }

        override fun hashCode(): Int = version.hashCode()
    }

    /**
     * Transposed Direct Form II Double Biquad filter with exact RBJ cookbook coefficients.
     */
    class Biquad(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double,
    ) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun reset() {
            z1 = 0.0
            z2 = 0.0
        }

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        /** Evaluates magnitude response squared in dB for precomputed angular trig tuple. */
        fun responseDb(cosW: Double, cos2W: Double, sinW: Double, sin2W: Double): Float {
            val numRe = b0 + b1 * cosW + b2 * cos2W
            val numIm = -(b1 * sinW + b2 * sin2W)
            val denRe = 1.0 + a1 * cosW + a2 * cos2W
            val denIm = -(a1 * sinW + a2 * sin2W)
            val mag2 = ((numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm).coerceAtLeast(1e-24))
                .coerceAtLeast(1e-12)
            return (10.0 * kotlin.math.log10(mag2)).toFloat()
        }

        companion object {
            fun peaking(fs: Double, freq: Double, q: Double, gainDb: Double): Biquad {
                val a = 10.0.pow(gainDb / 40.0)
                val w = 2.0 * PI * freq / fs
                val cw = cos(w)
                val alpha = sin(w) / (2.0 * q)
                val a0 = 1.0 + alpha / a
                return Biquad(
                    b0 = (1.0 + alpha * a) / a0,
                    b1 = (-2.0 * cw) / a0,
                    b2 = (1.0 - alpha * a) / a0,
                    a1 = (-2.0 * cw) / a0,
                    a2 = (1.0 - alpha / a) / a0,
                )
            }

            fun lowShelf(fs: Double, freq: Double, gainDb: Double, q: Double = 0.70710678): Biquad {
                val a = 10.0.pow(gainDb / 40.0)
                val w = 2.0 * PI * freq / fs
                val cw = cos(w)
                val alpha = sin(w) / (2.0 * q)
                val sa = 2.0 * sqrt(a) * alpha
                val a0 = (a + 1.0) + (a - 1.0) * cw + sa
                return Biquad(
                    b0 = a * ((a + 1.0) - (a - 1.0) * cw + sa) / a0,
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cw) / a0,
                    b2 = a * ((a + 1.0) - (a - 1.0) * cw - sa) / a0,
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cw) / a0,
                    a2 = ((a + 1.0) + (a - 1.0) * cw - sa) / a0,
                )
            }

            fun highShelf(fs: Double, freq: Double, gainDb: Double, q: Double = 0.70710678): Biquad {
                val a = 10.0.pow(gainDb / 40.0)
                val w = 2.0 * PI * freq / fs
                val cw = cos(w)
                val alpha = sin(w) / (2.0 * q)
                val sa = 2.0 * sqrt(a) * alpha
                val a0 = (a + 1.0) - (a - 1.0) * cw + sa
                return Biquad(
                    b0 = a * ((a + 1.0) + (a - 1.0) * cw + sa) / a0,
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cw) / a0,
                    b2 = a * ((a + 1.0) + (a - 1.0) * cw - sa) / a0,
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cw) / a0,
                    a2 = ((a + 1.0) - (a - 1.0) * cw - sa) / a0,
                )
            }

            fun highPass(fs: Double, freq: Double, q: Double = 0.70710678): Biquad {
                val w = 2.0 * PI * freq / fs
                val cw = cos(w)
                val alpha = sin(w) / (2.0 * q)
                val a0 = 1.0 + alpha
                return Biquad(
                    b0 = (1.0 + cw) / 2.0 / a0,
                    b1 = -(1.0 + cw) / a0,
                    b2 = (1.0 + cw) / 2.0 / a0,
                    a1 = (-2.0 * cw) / a0,
                    a2 = (1.0 - alpha) / a0,
                )
            }
        }
    }

    private var sampleRate: Int = 44100
    private var channelCount: Int = 2
    private var encoding: Int = C.ENCODING_PCM_16BIT

    // Strictly per-sink state: never shared between Player A, Standby Deck, or Player B
    private var appliedVersion: Long = -1L
    private var channelFilters: Array<Array<Biquad>> = emptyArray()
    private var frameBuffer: FloatArray = FloatArray(2)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        val ch = inputAudioFormat.channelCount
        val sr = inputAudioFormat.sampleRate
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || ch < 1 || sr < 8000) {
            return AudioFormat.NOT_SET
        }
        sampleRate = sr
        channelCount = ch
        encoding = enc
        if (frameBuffer.size < ch) {
            frameBuffer = FloatArray(ch)
        }
        appliedVersion = -1L
        channelFilters = emptyArray()
        return inputAudioFormat
    }

    private fun rebuildFiltersForSink(cfg: Config) {
        val templates = buildFilterTemplates(cfg, sampleRate)
        channelFilters = Array(channelCount) {
            Array(templates.size) { idx ->
                val t = templates[idx]
                Biquad(t.b0, t.b1, t.b2, t.a1, t.a2)
            }
        }
        appliedVersion = cfg.version
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val cfg = globalConfig
        val rustInFallback = isRustInFallback()
        val rawBal = effectiveBalance(cfg)
        val bal = if (rustInFallback || !OzoneRustAudioProcessor.instance.isBalanceActive) rawBal else 0f
        val balanceActive = abs(bal) > 0.005f
        val eqChainActive =
            cfg.enabled && (
                cfg.hasBandGain ||
                    abs(cfg.preampDb) > 0.01f ||
                    abs(cfg.toneBassDb) > 0.01f ||
                    abs(cfg.toneTrebleDb) > 0.01f ||
                    cfg.clarityEnabled ||
                    cfg.bassBoostDb > 0.01f
                )
        val hasActiveProcessing = !cfg.systemEffectsPassthrough && (eqChainActive || balanceActive)
        if (!hasActiveProcessing || channelCount <= 0) {
            passThrough(inputBuffer)
            return
        }

        if (eqChainActive && appliedVersion != cfg.version) {
            rebuildFiltersForSink(cfg)
        }

        val isFloat = encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val bytesPerFrame = channelCount * bytesPerSample
        val frames = remaining / bytesPerFrame
        if (frames == 0) return

        val out = replaceOutputBuffer(remaining)
        out.order(ByteOrder.nativeOrder())

        val preamp = if (eqChainActive) cfg.effectivePreampLinear else 1f
        val leftBalGain = if (channelCount == 2 && bal > 0f) 1f - bal else 1f
        val rightBalGain = if (channelCount == 2 && bal < 0f) 1f + bal else 1f
        val applyLimiter = eqChainActive && cfg.canBoost
        val filters = channelFilters

        for (frame in 0 until frames) {
            for (c in 0 until channelCount) {
                var x = if (isFloat) {
                    inputBuffer.float.toDouble()
                } else {
                    inputBuffer.short / 32768.0
                }
                if (eqChainActive) {
                    x *= preamp
                    val chChain = filters[c]
                    for (i in chChain.indices) {
                        x = chChain[i].process(x)
                    }
                }
                var outSample = x.toFloat()
                if (channelCount == 2) {
                    outSample *= if (c == 0) leftBalGain else rightBalGain
                }
                if (applyLimiter) {
                    outSample = softLimit(outSample)
                }
                frameBuffer[c] = outSample
            }

            for (c in 0 until channelCount) {
                val sample = frameBuffer[c]
                if (isFloat) {
                    out.putFloat(sample)
                } else {
                    val quantized = Math.round(sample * 32767f).coerceIn(-32768, 32767)
                    out.putShort(quantized.toShort())
                }
            }
        }

        while (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }
        out.flip()
    }

    private fun passThrough(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)
        out.order(ByteOrder.nativeOrder())
        if (inputBuffer !== out) {
            out.put(inputBuffer)
        }
        out.flip()
    }

    override fun onFlush() {
        for (ch in channelFilters) {
            for (f in ch) f.reset()
        }
    }

    override fun onReset() {
        channelFilters = emptyArray()
        appliedVersion = -1L
    }

    companion object {
        const val BAND_COUNT = 15
        const val BAND_Q = 1.41421356
        const val CLARITY_HEADROOM_DB = 1.0f
        const val MAX_BASS_BOOST_DB = 12.0f
        private const val KNEE = 0.85f
        const val CEILING = 0.98f

        val BAND_FREQUENCIES_HZ = intArrayOf(
            25, 40, 63, 100, 160, 250, 400, 630,
            1000, 1600, 2500, 4000, 6300, 10000, 16000,
        )

        val CURATED_PRESETS: List<GraphicEqPreset> = listOf(
            GraphicEqPreset(
                id = "studio_ref",
                title = "Studio Reference",
                subtitle = "Subtle air & tight low-end control",
                bandsMb = listOf(50, 100, 50, 0, -50, -50, 0, 0, 50, 50, 100, 150, 200, 200, 150),
            ),
            GraphicEqPreset(
                id = "vocal_clarity",
                title = "Vocal Clarity",
                subtitle = "Crisp midrange presence & articulate vocals",
                bandsMb = listOf(-150, -100, -50, -50, 0, -50, 50, 150, 250, 300, 350, 250, 150, 100, 50),
                clarity = true,
            ),
            GraphicEqPreset(
                id = "warm_acoustic",
                title = "Warm Acoustic",
                subtitle = "Natural body & smooth upper harmonics",
                bandsMb = listOf(100, 200, 250, 200, 100, 50, 0, -50, 0, 50, 100, 100, 50, 0, -50),
            ),
            GraphicEqPreset(
                id = "bass_foundation",
                title = "Bass Foundation",
                subtitle = "Deep sub-bass punch without muddiness",
                bandsMb = listOf(450, 500, 400, 250, 100, -100, -100, 0, 50, 100, 150, 200, 200, 150, 100),
            ),
            GraphicEqPreset(
                id = "treble_air",
                title = "Treble Air",
                subtitle = "Extended detail & open high-frequency sparkle",
                bandsMb = listOf(0, 0, 0, 0, 0, 0, 50, 50, 100, 150, 250, 300, 400, 450, 400),
            ),
        )

        @Volatile
        var globalConfig: Config = Config()
            private set

        @Volatile
        private var versionCounter: Long = 0L

        val instance: GraphicEqAudioProcessor by lazy { GraphicEqAudioProcessor() }

        private fun isRustInFallback(): Boolean =
            !OzoneRustAudioProcessor.isNativeAvailable ||
                OzoneRustAudioProcessor.instance.diagnostics.value.status == RustDspStatus.FALLBACK

        val isEffectivelyActive: Boolean
            get() {
                val cfg = globalConfig
                if (cfg.systemEffectsPassthrough) return false
                val fallbackBalanceActive = isRustInFallback() && abs(effectiveBalance(cfg)) > 0.005f
                return cfg.isEffectivelyActive || fallbackBalanceActive
            }

        /**
         * Forces unity stereo balance (0.0f) while Dual Play channel split is active so pan
         * settings never attenuate one ear ahead of [ChannelSplitProcessor].
         */
        fun effectiveBalance(cfg: Config = globalConfig): Float =
            if (DualPlayChannelState.mode != ChannelMode.OFF) {
                0f
            } else {
                cfg.balance.coerceIn(-1f, 1f)
            }

        @Synchronized
        fun updateConfig(
            enabled: Boolean,
            bandsMb: List<Int>,
            preampDb: Float = 0f,
            toneBassDb: Float = 0f,
            toneTrebleDb: Float = 0f,
            balance: Float = 0f,
            clarityEnabled: Boolean = false,
            bassBoostDb: Float = 0f,
            systemEffectsPassthrough: Boolean = false,
        ) {
            val bandsDb = FloatArray(BAND_COUNT) { idx ->
                (bandsMb.getOrNull(idx) ?: 0).coerceIn(-1500, 1500) / 100f
            }
            versionCounter += 1L
            globalConfig = Config(
                version = versionCounter,
                enabled = enabled,
                systemEffectsPassthrough = systemEffectsPassthrough,
                bandsDb = bandsDb,
                preampDb = preampDb.coerceIn(-12f, 15f),
                toneBassDb = toneBassDb.coerceIn(-12f, 12f),
                toneTrebleDb = toneTrebleDb.coerceIn(-12f, 12f),
                balance = balance.coerceIn(-1f, 1f),
                clarityEnabled = clarityEnabled,
                bassBoostDb = bassBoostDb.coerceIn(0f, MAX_BASS_BOOST_DB),
            )
        }

        fun resetConfig() {
            updateConfig(enabled = false, bandsMb = List(BAND_COUNT) { 0 })
        }

        fun buildFilterTemplates(cfg: Config, sampleRate: Int): List<Biquad> {
            val fs = sampleRate.toDouble().coerceAtLeast(8000.0)
            val nyquistSafe = fs * 0.45
            val stages = ArrayList<Biquad>(20)

            for (i in 0 until BAND_COUNT) {
                val gain = cfg.bandsDb.getOrNull(i) ?: 0f
                val freq = BAND_FREQUENCIES_HZ[i].toDouble()
                if (abs(gain) > 0.01f && freq < nyquistSafe) {
                    stages.add(Biquad.peaking(fs, freq, BAND_Q, gain.toDouble()))
                }
            }
            if (abs(cfg.toneBassDb) > 0.01f) {
                stages.add(Biquad.lowShelf(fs, 120.0, cfg.toneBassDb.toDouble()))
            }
            if (abs(cfg.toneTrebleDb) > 0.01f && 8000.0 < nyquistSafe) {
                stages.add(Biquad.highShelf(fs, 8000.0, cfg.toneTrebleDb.toDouble()))
            }
            if (cfg.bassBoostDb > 0.01f) {
                stages.add(Biquad.lowShelf(fs, 100.0, cfg.bassBoostDb.toDouble()))
            }
            if (cfg.clarityEnabled) {
                stages.add(Biquad.highPass(fs, 24.0))
                stages.add(Biquad.peaking(fs, 72.0, 0.80, 2.4))
                stages.add(Biquad.peaking(fs, 280.0, 1.0, -1.8))
                if (3400.0 < nyquistSafe) stages.add(Biquad.peaking(fs, 3400.0, 0.90, 2.6))
                if (10500.0 < nyquistSafe) stages.add(Biquad.highShelf(fs, 10500.0, 3.2))
            }
            return stages
        }

        /** Interpolates legacy 5-band, 7-band, or arbitrary band arrays onto Ozone's 15 ISO frequencies. */
        fun resampleBandsTo15Mb(
            levelsMb: List<Int>,
            sourceFreqsHz: List<Int> = emptyList(),
        ): List<Int> {
            if (levelsMb.size == BAND_COUNT) return levelsMb
            if (levelsMb.isEmpty()) return List(BAND_COUNT) { 0 }
            if (levelsMb.size == 1) return List(BAND_COUNT) { levelsMb[0].coerceIn(-1500, 1500) }
            val hasValidCustomFreqs =
                sourceFreqsHz.size == levelsMb.size &&
                    sourceFreqsHz.all { it in 10..48_000 } &&
                    sourceFreqsHz.zipWithNext().all { (a, b) -> a < b }
            val sourceFreqs = when {
                hasValidCustomFreqs -> sourceFreqsHz.toIntArray()
                levelsMb.size == 5 -> intArrayOf(60, 230, 910, 3600, 14000)
                levelsMb.size == 7 -> intArrayOf(60, 150, 400, 1000, 2400, 6000, 15000)
                levelsMb.size == 10 -> intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
                else -> return resampleByIndex(levelsMb, BAND_COUNT)
            }
            return BAND_FREQUENCIES_HZ.map { targetHz ->
                val logTarget = ln(targetHz.toDouble())
                when {
                    targetHz <= sourceFreqs.first() -> levelsMb.first().coerceIn(-1500, 1500)
                    targetHz >= sourceFreqs.last() -> levelsMb.last().coerceIn(-1500, 1500)
                    else -> {
                        var hi = 1
                        while (hi < sourceFreqs.size && sourceFreqs[hi] < targetHz) hi++
                        val f0 = sourceFreqs[hi - 1].toDouble()
                        val f1 = sourceFreqs[hi].toDouble()
                        val t = (logTarget - ln(f0)) / (ln(f1) - ln(f0))
                        val g0 = levelsMb[hi - 1]
                        val g1 = levelsMb[hi]
                        (g0 + ((g1 - g0) * t)).toInt().coerceIn(-1500, 1500)
                    }
                }
            }
        }

        private fun resampleByIndex(levelsMb: List<Int>, targetCount: Int): List<Int> {
            val lastIndex = levelsMb.lastIndex.toFloat().coerceAtLeast(1f)
            return List(targetCount) { i ->
                val pos = i.toFloat() * lastIndex / (targetCount - 1).toFloat()
                val lo = kotlin.math.floor(pos).toInt().coerceIn(0, levelsMb.lastIndex)
                val hi = kotlin.math.ceil(pos).toInt().coerceIn(0, levelsMb.lastIndex)
                val t = (pos - lo.toFloat()).coerceIn(0f, 1f)
                (levelsMb[lo] + ((levelsMb[hi] - levelsMb[lo]) * t)).toInt()
            }
        }

        fun dbToLinear(db: Float): Float = 10f.pow(db / 20f)

        fun softLimit(x: Float): Float {
            val a = abs(x)
            if (a <= KNEE) return x
            return sign(x) * (KNEE + (CEILING - KNEE) * tanh(((a - KNEE) / (CEILING - KNEE)).toDouble()).toFloat())
        }
    }
}
