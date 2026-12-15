/*
 * Ozone Player (2026) | On-Device Acoustic Vibe Audio Processor
 * Zero-allocation transparent Media3 BaseAudioProcessor tap
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.processor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.playback.queue.LanguageTag
import moe.rukamori.archivetune.playback.queue.SongVibe
import moe.rukamori.archivetune.playback.queue.TrackVibeProfile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

internal data class AcousticFeatures(
    val vibeClass: SongVibe,
    val energyScore: Int,
    val tempoBpm: Float?,
    val dynamicRangeScore: Float,
    val onsetDensityPerSec: Float,
)

internal object AcousticVibeAnalyzer {
    fun analyzeEnvelope(
        rms: FloatArray,
        peak: FloatArray,
        hfRms: FloatArray,
        frameCount: Int,
        envelopeHz: Int = 50,
        metadataHint: SongVibe = SongVibe.NEUTRAL,
    ): AcousticFeatures {
        val count = frameCount.coerceAtMost(minOf(rms.size, peak.size, hfRms.size))
        if (count < envelopeHz * 4) {
            return AcousticFeatures(
                vibeClass = metadataHint,
                energyScore = metadataHint.defaultEnergyScore,
                tempoBpm = null,
                dynamicRangeScore = 8f,
                onsetDensityPerSec = 1f,
            )
        }

        var sumRms = 0.0
        var activeCount = 0
        var crestSumDb = 0.0
        val dbValues = FloatArray(count)

        for (i in 0 until count) {
            val r = rms[i]
            val p = peak[i]
            sumRms += r
            val db = 20f * log10(max(r, 1e-5f))
            dbValues[i] = db
            if (r > 0.004f) {
                activeCount++
                val crest = 20.0 * log10((max(p, r) / max(r, 1e-5f)).toDouble())
                crestSumDb += crest
            }
        }

        val meanRms = (sumRms / count).toFloat()
        val rmsDb = 20f * log10(max(meanRms, 1e-5f))
        val crestFactorDb = if (activeCount > 0) (crestSumDb / activeCount).toFloat() else 12f

        dbValues.sort()
        val p20Db = dbValues[(count * 0.20f).toInt().coerceIn(0, count - 1)]
        val p90Db = dbValues[(count * 0.90f).toInt().coerceIn(0, count - 1)]
        val dynamicRangeDb = (p90Db - p20Db).coerceAtLeast(0f)

        // Half-wave rectified onset flux combining amplitude and high-frequency delta energy
        val flux = FloatArray(count)
        var fluxSum = 0.0
        for (i in 1 until count) {
            val ampDelta = max(0f, rms[i] - rms[i - 1])
            val hfDelta = max(0f, hfRms[i] - hfRms[i - 1])
            val f = ampDelta + 0.85f * hfDelta
            flux[i] = f
            fluxSum += f
        }
        val meanFlux = (fluxSum / count).toFloat()
        var fluxVarSum = 0.0
        for (i in 1 until count) {
            val d = flux[i] - meanFlux
            fluxVarSum += d * d
        }
        val stdFlux = sqrt((fluxVarSum / count).toDouble()).toFloat()
        val onsetThreshold = max(0.008f, meanFlux + 1.35f * stdFlux)

        // Peak picking with 120ms refractory period (6 frames at 50 Hz)
        val refractoryFrames = (envelopeHz * 0.12f).toInt().coerceAtLeast(1)
        var onsetCount = 0
        var lastOnsetFrame = -refractoryFrames
        for (i in 1 until count - 1) {
            val cur = flux[i]
            if (cur >= onsetThreshold &&
                cur >= flux[i - 1] &&
                cur > flux[i + 1] &&
                i - lastOnsetFrame >= refractoryFrames
            ) {
                onsetCount++
                lastOnsetFrame = i
            }
        }
        val windowSec = count.toFloat() / envelopeHz.toFloat()
        val onsetsPerSec = onsetCount / windowSec

        // Coarse tempo estimation via flux autocorrelation (60..176 BPM)
        val tempoBpm = estimateTempoBpm(flux, count, envelopeHz)

        // Energy score 0..100
        val loudnessNorm = ((rmsDb + 30f) / 24f).coerceIn(0f, 1f)
        val onsetNorm = (onsetsPerSec / 4.8f).coerceIn(0f, 1f)
        val compressionNorm = (1f - ((crestFactorDb - 5.5f) / 13f).coerceIn(0f, 1f))
        val tempoBonus =
            when {
                tempoBpm == null -> 0f
                tempoBpm > 118f -> 8f
                tempoBpm >= 95f -> 3f
                else -> -5f
            }

        val rawEnergy = (loudnessNorm * 44f) + (onsetNorm * 38f) + (compressionNorm * 16f) + tempoBonus
        val energyScore = rawEnergy.toInt().coerceIn(0, 100)

        val resolvedVibe = classifyVibe(
            energyScore = energyScore,
            onsetsPerSec = onsetsPerSec,
            crestFactorDb = crestFactorDb,
            dynamicRangeDb = dynamicRangeDb,
            tempoBpm = tempoBpm,
            metadataHint = metadataHint,
        )

        return AcousticFeatures(
            vibeClass = resolvedVibe,
            energyScore = energyScore,
            tempoBpm = tempoBpm,
            dynamicRangeScore = (crestFactorDb * 0.6f + dynamicRangeDb * 0.4f).coerceIn(0f, 30f),
            onsetDensityPerSec = onsetsPerSec,
        )
    }

    private fun estimateTempoBpm(
        flux: FloatArray,
        count: Int,
        envelopeHz: Int,
    ): Float? {
        var mean = 0.0
        for (i in 0 until count) mean += flux[i]
        mean /= count

        var variance = 0.0
        for (i in 0 until count) {
            val d = flux[i] - mean
            variance += d * d
        }
        if (variance < 1e-6) return null

        val minLag = (envelopeHz * 60 / 176).coerceAtLeast(10)
        val maxLag = (envelopeHz * 60 / 60).coerceAtMost(count / 2)
        if (minLag >= maxLag) return null

        var bestLag = -1
        var bestScore = 0.0
        for (lag in minLag..maxLag) {
            var corr = 0.0
            val n = count - lag
            for (i in 0 until n) {
                corr += (flux[i] - mean) * (flux[i + lag] - mean)
            }
            val normalized = corr / (n * variance / count)
            val bpm = (60.0 * envelopeHz) / lag
            val logDist = ln(bpm / 112.0)
            val octavePrior = exp(-(logDist * logDist) / (2.0 * 0.45 * 0.45))
            val weighted = normalized * octavePrior
            if (weighted > bestScore) {
                bestScore = weighted
                bestLag = lag
            }
        }
        if (bestLag <= 0 || bestScore <= 0.08) return null
        return ((60f * envelopeHz) / bestLag).coerceIn(60f, 176f)
    }

    private fun classifyVibe(
        energyScore: Int,
        onsetsPerSec: Float,
        crestFactorDb: Float,
        dynamicRangeDb: Float,
        tempoBpm: Float?,
        metadataHint: SongVibe,
    ): SongVibe {
        val highTempo = (tempoBpm ?: 100f) > 118f
        val lowTempo = (tempoBpm ?: 100f) < 95f

        if (energyScore >= 72 || (onsetsPerSec >= 3.1f && energyScore >= 60)) {
            return SongVibe.POWER_DANCE
        }
        if (energyScore <= 34 && onsetsPerSec <= 1.35f) {
            return when (metadataHint) {
                SongVibe.EMOTIONAL_SAD -> SongVibe.EMOTIONAL_SAD
                SongVibe.DEVOTIONAL_CLASSICAL -> SongVibe.DEVOTIONAL_CLASSICAL
                SongVibe.LOVE_ROMANTIC -> if (dynamicRangeDb >= 7.5f) SongVibe.LOVE_ROMANTIC else SongVibe.CHILL_LOFI
                else -> SongVibe.CHILL_LOFI
            }
        }
        if (energyScore in 56..71 && (onsetsPerSec >= 1.9f || highTempo)) {
            return if (metadataHint == SongVibe.POWER_DANCE && onsetsPerSec >= 2.4f) {
                SongVibe.POWER_DANCE
            } else {
                SongVibe.UPBEAT_GROOVE
            }
        }

        // Calm/melody band (35..55, or low onset density < 1.9/s)
        if (metadataHint.isCalmFamily) {
            return metadataHint
        }
        if (onsetsPerSec < 1.7f && (crestFactorDb >= 9.5f || lowTempo || dynamicRangeDb >= 8.0f)) {
            return SongVibe.LOVE_ROMANTIC
        }
        if (metadataHint == SongVibe.POWER_DANCE && energyScore >= 52) {
            return SongVibe.UPBEAT_GROOVE
        }
        return if (energyScore >= 58) SongVibe.UPBEAT_GROOVE else SongVibe.LOVE_ROMANTIC
    }
}

@UnstableApi
class AcousticVibeAudioProcessor(
    private val scope: CoroutineScope,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onProfileComputed: (mediaId: String, profile: TrackVibeProfile) -> Unit,
) : BaseAudioProcessor() {

    companion object {
        private const val ENVELOPE_HZ = 50
        private const val WINDOW_SECONDS = 14
        private const val WINDOW_FRAMES = ENVELOPE_HZ * WINDOW_SECONDS // 700 frames (~8.4 KB)
        private const val LONG_TRACK_SKIP_INTRO_SEC = 20.0
        private const val SHORT_TRACK_SKIP_INTRO_SEC = 5.0
    }

    @Volatile
    var isEnabled: Boolean = true

    @Volatile
    var isBatterySaverActive: Boolean = false

    @Volatile
    private var activeMediaId: String? = null

    @Volatile
    private var capturedMediaId: String? = null

    @Volatile
    private var captureNeededForTrack: Boolean = false

    @Volatile
    private var trackDurationSec: Int = 0

    @Volatile
    private var metadataHint: SongVibe = SongVibe.NEUTRAL

    @Volatile
    private var languageHint: LanguageTag? = null

    @Volatile
    private var skipRemainingSec: Double = LONG_TRACK_SKIP_INTRO_SEC

    @Volatile
    private var skipThresholdSampleFrames: Long = 0L

    @Volatile
    private var processedSampleFrames: Long = 0L

    @Volatile
    private var analysisInFlight: Boolean = false

    // Audio-format state (audio thread only after onConfigure)
    private var sampleRate: Int = 44100
    private var channelCount: Int = 2
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private var hopSampleFrames: Int = 882

    // Pre-allocated envelope accumulation state (zero per-frame heap allocation)
    private val rmsWindow = FloatArray(WINDOW_FRAMES)
    private val peakWindow = FloatArray(WINDOW_FRAMES)
    private val hfRmsWindow = FloatArray(WINDOW_FRAMES)
    private val snapshotRms = FloatArray(WINDOW_FRAMES)
    private val snapshotPeak = FloatArray(WINDOW_FRAMES)
    private val snapshotHfRms = FloatArray(WINDOW_FRAMES)

    private var currentHopCount: Int = 0
    private var hopSumSq: Double = 0.0
    private var hopHfSumSq: Double = 0.0
    private var hopPeak: Float = 0f
    private var prevMonoSample: Float = 0f
    private var collectedEnvelopeFrames: Int = 0

    fun onTrackChanged(
        mediaId: String?,
        durationSec: Int,
        initialPositionMs: Long,
        metadataHint: SongVibe,
        languageHint: LanguageTag?,
        alreadyHighConfidence: Boolean,
        batterySaverActive: Boolean,
    ) {
        this.isBatterySaverActive = batterySaverActive
        val cleanId = mediaId?.trim()?.takeIf { it.isNotEmpty() }
        this.activeMediaId = cleanId
        this.trackDurationSec = durationSec
        this.metadataHint = metadataHint
        this.languageHint = languageHint

        if (cleanId == null || alreadyHighConfidence) {
            this.captureNeededForTrack = false
            resetAccumulators()
            return
        }

        val skipSec = if (durationSec in 1..59) SHORT_TRACK_SKIP_INTRO_SEC else LONG_TRACK_SKIP_INTRO_SEC
        val initialSec = (initialPositionMs.coerceAtLeast(0L) / 1000.0)
        val remainingSkipSec = (skipSec - initialSec).coerceAtLeast(0.0)
        this.skipRemainingSec = remainingSkipSec
        this.skipThresholdSampleFrames = (remainingSkipSec * sampleRate).toLong()
        this.processedSampleFrames = 0L
        this.captureNeededForTrack = cleanId != capturedMediaId
        resetAccumulators()
    }

    fun onSeek(positionMs: Long) {
        val cleanId = activeMediaId ?: return
        if (cleanId == capturedMediaId) return
        val skipSec = if (trackDurationSec in 1..59) SHORT_TRACK_SKIP_INTRO_SEC else LONG_TRACK_SKIP_INTRO_SEC
        val posSec = positionMs.coerceAtLeast(0L) / 1000.0
        val remainingSkipSec = (skipSec - posSec).coerceAtLeast(0.0)
        skipRemainingSec = remainingSkipSec
        processedSampleFrames = 0L
        skipThresholdSampleFrames = (remainingSkipSec * sampleRate).toLong()
        resetAccumulators()
    }

    private fun resetAccumulators() {
        currentHopCount = 0
        hopSumSq = 0.0
        hopHfSumSq = 0.0
        hopPeak = 0f
        prevMonoSample = 0f
        collectedEnvelopeFrames = 0
    }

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
        hopSampleFrames = (sr / ENVELOPE_HZ).coerceAtLeast(64)

        skipThresholdSampleFrames = (skipRemainingSec * sr).toLong()
        resetAccumulators()
        return inputAudioFormat
    }

    override fun onFlush() {
        resetAccumulators()
    }

    override fun onReset() {
        resetAccumulators()
        activeMediaId = null
        capturedMediaId = null
        captureNeededForTrack = false
        analysisInFlight = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val mediaId = activeMediaId
        val shouldTap =
            isEnabled &&
                !isBatterySaverActive &&
                captureNeededForTrack &&
                !analysisInFlight &&
                mediaId != null &&
                mediaId != capturedMediaId

        if (shouldTap && mediaId != null) {
            tapBuffer(inputBuffer, remaining, mediaId)
        }

        // Transparent pass-through: output matches input bit-for-bit with zero latency
        val outputBuffer = replaceOutputBuffer(remaining)
        outputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.put(inputBuffer)
        outputBuffer.flip()
    }

    private fun tapBuffer(
        inputBuffer: ByteBuffer,
        remainingBytes: Int,
        mediaId: String,
    ) {
        val startPos = inputBuffer.position()
        val channels = channelCount
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = channels * bytesPerSample
        val totalFrames = remainingBytes / bytesPerFrame
        if (totalFrames <= 0) return

        val invChannels = 1f / channels.toFloat()
        var frameOffset = 0

        if (processedSampleFrames < skipThresholdSampleFrames) {
            val framesToSkip = minOf(
                totalFrames.toLong(),
                skipThresholdSampleFrames - processedSampleFrames,
            ).toInt()
            processedSampleFrames += framesToSkip
            frameOffset = framesToSkip
            if (frameOffset >= totalFrames) return
        }

        val isFloat = encoding == C.ENCODING_PCM_FLOAT
        for (f in frameOffset until totalFrames) {
            processedSampleFrames++
            var byteIdx = startPos + f * bytesPerFrame
            var mono = 0f
            for (ch in 0 until channels) {
                val sample =
                    if (isFloat) {
                        inputBuffer.getFloat(byteIdx)
                    } else {
                        inputBuffer.getShort(byteIdx) * (1f / 32768f)
                    }
                mono += sample
                byteIdx += bytesPerSample
            }
            mono *= invChannels

            val absMono = abs(mono)
            if (absMono > hopPeak) hopPeak = absMono
            hopSumSq += (mono * mono).toDouble()
            val hfDiff = mono - prevMonoSample
            hopHfSumSq += (hfDiff * hfDiff).toDouble()
            prevMonoSample = mono

            currentHopCount++
            if (currentHopCount >= hopSampleFrames) {
                val idx = collectedEnvelopeFrames
                if (idx < WINDOW_FRAMES) {
                    val invN = 1.0 / currentHopCount
                    rmsWindow[idx] = sqrt(hopSumSq * invN).toFloat()
                    hfRmsWindow[idx] = sqrt(hopHfSumSq * invN).toFloat()
                    peakWindow[idx] = hopPeak
                    collectedEnvelopeFrames = idx + 1
                }
                currentHopCount = 0
                hopSumSq = 0.0
                hopHfSumSq = 0.0
                hopPeak = 0f

                if (collectedEnvelopeFrames >= WINDOW_FRAMES) {
                    dispatchWindowAnalysis(mediaId)
                    break
                }
            }
        }
    }

    private fun dispatchWindowAnalysis(mediaId: String) {
        System.arraycopy(rmsWindow, 0, snapshotRms, 0, WINDOW_FRAMES)
        System.arraycopy(peakWindow, 0, snapshotPeak, 0, WINDOW_FRAMES)
        System.arraycopy(hfRmsWindow, 0, snapshotHfRms, 0, WINDOW_FRAMES)

        captureNeededForTrack = false
        capturedMediaId = mediaId
        analysisInFlight = true
        val hint = metadataHint
        val lang = languageHint

        scope.launch(computeDispatcher) {
            try {
                val features = AcousticVibeAnalyzer.analyzeEnvelope(
                    rms = snapshotRms,
                    peak = snapshotPeak,
                    hfRms = snapshotHfRms,
                    frameCount = WINDOW_FRAMES,
                    envelopeHz = ENVELOPE_HZ,
                    metadataHint = hint,
                )
                val profile = TrackVibeProfile(
                    songId = mediaId,
                    vibeClass = features.vibeClass,
                    energyScore = features.energyScore,
                    tempoBpm = features.tempoBpm,
                    dynamicRangeScore = features.dynamicRangeScore,
                    languageTag = lang,
                    sourceConfidence = 0.90f,
                    updatedAt = System.currentTimeMillis(),
                )
                onProfileComputed(mediaId, profile)
            } finally {
                analysisInFlight = false
            }
        }
    }
}
