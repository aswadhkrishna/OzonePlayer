/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class OzoneAudioEnergySnapshot(
    val bass: Float,
    val melody: Float,
    val overall: Float,
    val isLive: Boolean,
    val subBass: Float = bass,
    val kickOnset: Float = 0f,
    val kickCounter: Long = 0L,
    val melodyEnergy: Float = melody,
    val melodyPitch: Float = 0.5f,
    val highTransient: Float = 0f,
    val highCounter: Long = 0L,
    val punchRatio: Float = 0.3f,
)

/**
 * Lightweight, zero-allocation, lock-free singleton bus carrying real-time
 * 4-band PCM energy, kick/hi-hat onset counters, melody pitch curve, and
 * rolling punch ratio from [OzoneEnergyAudioProcessor] to visualizers
 * without requiring `RECORD_AUDIO` mic permission.
 */
object OzoneAudioEnergyBus {
    private const val STALE_THRESHOLD_MS = 400L

    @Volatile var subBassEnergy: Float = 0f
        private set

    @Volatile var kickOnsetEnergy: Float = 0f
        private set

    @Volatile var kickCounter: Long = 0L
        private set

    @Volatile var melodyEnergy: Float = 0f
        private set

    @Volatile var melodyPitch: Float = 0.5f
        private set

    @Volatile var highTransientEnergy: Float = 0f
        private set

    @Volatile var highCounter: Long = 0L
        private set

    @Volatile var punchRatio: Float = 0.28f
        private set

    @Volatile var overallEnergy: Float = 0f
        private set

    @Volatile var lastUpdateRealtimeMs: Long = 0L
        private set

    fun update(
        subBass: Float,
        kickOnset: Float,
        kickCount: Long,
        melody: Float,
        pitch: Float,
        highTransient: Float,
        highCount: Long,
        punch: Float,
        overall: Float,
        nowRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ) {
        subBassEnergy = subBass.coerceIn(0f, 1f)
        kickOnsetEnergy = kickOnset.coerceIn(0f, 1f)
        kickCounter = kickCount
        melodyEnergy = melody.coerceIn(0f, 1f)
        melodyPitch = pitch.coerceIn(0f, 1f)
        highTransientEnergy = highTransient.coerceIn(0f, 1f)
        highCounter = highCount
        punchRatio = punch.coerceIn(0f, 1f)
        overallEnergy = overall.coerceIn(0f, 1f)
        lastUpdateRealtimeMs = nowRealtimeMs
    }

    fun readSnapshot(nowRealtimeMs: Long = SystemClock.elapsedRealtime()): OzoneAudioEnergySnapshot {
        val last = lastUpdateRealtimeMs
        val isLive = last > 0L && (nowRealtimeMs - last) in 0L..STALE_THRESHOLD_MS
        return if (isLive) {
            val sb = subBassEnergy
            val me = melodyEnergy
            OzoneAudioEnergySnapshot(
                bass = sb,
                melody = me,
                overall = overallEnergy,
                isLive = true,
                subBass = sb,
                kickOnset = kickOnsetEnergy,
                kickCounter = kickCounter,
                melodyEnergy = me,
                melodyPitch = melodyPitch,
                highTransient = highTransientEnergy,
                highCounter = highCounter,
                punchRatio = punchRatio,
            )
        } else {
            OzoneAudioEnergySnapshot(
                bass = 0f,
                melody = 0f,
                overall = 0f,
                isLive = false,
                subBass = 0f,
                kickOnset = 0f,
                kickCounter = kickCounter,
                melodyEnergy = 0f,
                melodyPitch = 0.5f,
                highTransient = 0f,
                highCounter = highCounter,
                punchRatio = punchRatio,
            )
        }
    }

    fun reset() {
        subBassEnergy = 0f
        kickOnsetEnergy = 0f
        kickCounter = 0L
        melodyEnergy = 0f
        melodyPitch = 0.5f
        highTransientEnergy = 0f
        highCounter = 0L
        punchRatio = 0.28f
        overallEnergy = 0f
        lastUpdateRealtimeMs = 0L
    }
}

/**
 * Strictly non-destructive pass-through Media3 [BaseAudioProcessor] that taps
 * real-time 4-band PCM features (40–150Hz sub-bass & kick onset, 280Hz–4kHz
 * melody RMS & pitch ZCR, >4.5kHz high transient, and rolling punch ratio)
 * with zero per-buffer heap allocations.
 *
 * Original PCM bytes are forwarded bit-for-bit untouched so EQ, Rust DSP, and
 * Bit-Perfect USB DAC bypass are completely unaffected.
 */
@UnstableApi
class OzoneEnergyAudioProcessor : BaseAudioProcessor() {
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private var channelCount: Int = 2
    private var sampleRate: Int = 48_000

    // Strided 1-pole filter coefficients (zero allocations).
    private var subLpAlpha: Float = 0.055f
    private var melLpAlpha: Float = 0.65f
    private var melHpAlpha: Float = 0.14f
    private var hiHpAlpha: Float = 0.62f

    // Filter states.
    private var subLpState: Float = 0f
    private var melLpState: Float = 0f
    private var melHpState: Float = 0f
    private var hiLpState: Float = 0f
    private var prevMelSample: Float = 0f

    // Adaptive gain & onset detector states.
    private var subPeakTracker: Float = 0.14f
    private var melodyPeakTracker: Float = 0.12f
    private var highPeakTracker: Float = 0.09f

    private var fastBassEma: Float = 0.04f
    private var slowBassEma: Float = 0.04f
    private var highAvg120ms: Float = 0.04f
    private var kickOnsetState: Float = 0f
    private var highTransientState: Float = 0f
    private var rollingPunchRatio: Float = 0.28f
    private var lastKickRealtimeMs: Long = 0L
    private var lastHighRealtimeMs: Long = 0L
    private var kickCount: Long = 0L
    private var highCount: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || inputAudioFormat.channelCount < 1) {
            return AudioFormat.NOT_SET
        }
        encoding = enc
        channelCount = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)

        val effRate = (sampleRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
        subLpAlpha = onePoleAlpha(150f, effRate).coerceIn(0.015f, 0.35f)
        melHpAlpha = onePoleAlpha(280f, effRate).coerceIn(0.04f, 0.55f)
        melLpAlpha = onePoleAlpha(4_000f, effRate).coerceIn(0.25f, 0.92f)
        hiHpAlpha = onePoleAlpha(4_500f, effRate).coerceIn(0.30f, 0.95f)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val startPos = inputBuffer.position()
        val endPos = inputBuffer.limit()
        val origOrder = inputBuffer.order()
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameBytes = bytesPerSample * channelCount

        if (frameBytes > 0 && remaining >= frameBytes) {
            inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
            val totalFrames = remaining / frameBytes
            val strideBytes = frameBytes * FRAME_STRIDE
            var byteOffset = startPos

            var subSqSum = 0.0
            var melSqSum = 0.0
            var hiSqSum = 0.0
            var zeroCrossings = 0
            var sampledCount = 0

            var sLp = subLpState
            var mHp = melHpState
            var mLp = melLpState
            var hLp = hiLpState
            var prevMel = prevMelSample

            val aSub = subLpAlpha
            val aMelHp = melHpAlpha
            val aMelLp = melLpAlpha
            val aHi = hiHpAlpha

            var f = 0
            while (f < totalFrames && byteOffset + bytesPerSample <= endPos) {
                val rawMono: Float
                if (encoding == C.ENCODING_PCM_FLOAT) {
                    val left = inputBuffer.getFloat(byteOffset)
                    rawMono =
                        if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= endPos) {
                            (left + inputBuffer.getFloat(byteOffset + bytesPerSample)) * 0.5f
                        } else {
                            left
                        }
                } else {
                    val left = inputBuffer.getShort(byteOffset).toFloat() * INV_SHORT_MAX
                    rawMono =
                        if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= endPos) {
                            val right = inputBuffer.getShort(byteOffset + bytesPerSample).toFloat() * INV_SHORT_MAX
                            (left + right) * 0.5f
                        } else {
                            left
                        }
                }

                // 1) Sub-bass low-pass (40–150Hz)
                sLp += aSub * (rawMono - sLp)
                subSqSum += (sLp * sLp).toDouble()

                // 2) Melody band-pass (280Hz–4kHz) + zero-crossing pitch brightness estimator
                mHp += aMelHp * (rawMono - mHp)
                val melHigh = rawMono - mHp
                mLp += aMelLp * (melHigh - mLp)
                melSqSum += (mLp * mLp).toDouble()
                if ((prevMel < 0f && mLp >= 0f) || (prevMel >= 0f && mLp < 0f)) {
                    zeroCrossings++
                }
                prevMel = mLp

                // 3) High-frequency transient band (> 4.5kHz)
                hLp += aHi * (rawMono - hLp)
                val hi = rawMono - hLp
                hiSqSum += (hi * hi).toDouble()

                sampledCount++
                f += FRAME_STRIDE
                byteOffset += strideBytes
            }

            subLpState = sLp
            melHpState = mHp
            melLpState = mLp
            hiLpState = hLp
            prevMelSample = prevMel

            if (sampledCount > 0) {
                val nowMs = SystemClock.elapsedRealtime()
                val bufDurMs = (totalFrames.toFloat() * 1000f / sampleRate.toFloat()).coerceIn(4f, 120f)

                val subRms = sqrt(subSqSum / sampledCount.toDouble()).toFloat()
                val melRms = sqrt(melSqSum / sampledCount.toDouble()).toFloat()
                val hiRms = sqrt(hiSqSum / sampledCount.toDouble()).toFloat()

                // Adaptive peak normalization so quiet violin & loud phonk both stay expressive.
                subPeakTracker = max(subRms, subPeakTracker * 0.9965f).coerceIn(0.042f, 1.0f)
                melodyPeakTracker = max(melRms, melodyPeakTracker * 0.9965f).coerceIn(0.038f, 1.0f)
                highPeakTracker = max(hiRms, highPeakTracker * 0.9955f).coerceIn(0.028f, 1.0f)

                val normSub = (subRms / subPeakTracker).coerceIn(0f, 1f)
                val normMel = (melRms / melodyPeakTracker).coerceIn(0f, 1f)
                val normHi = (hiRms / highPeakTracker).coerceIn(0f, 1f)

                // Zero-crossing rate mapped to 0..1 melody pitch curve (~250Hz..3200Hz).
                val effRate = (sampleRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
                val estHz = (zeroCrossings.toFloat() * 0.5f) * (effRate / sampledCount.toFloat())
                val normPitch = ((estHz - 250f) / 2_950f).coerceIn(0f, 1f)

                // Spectral-flux / fast-vs-medium EMA kick detector (works on loud brickwalled Phonk & pop!).
                val fastAlpha = (bufDurMs / 15f).coerceIn(0.25f, 0.88f)
                val slowAlpha = (bufDurMs / 140f).coerceIn(0.05f, 0.35f)
                fastBassEma += fastAlpha * (normSub - fastBassEma)
                val prevSlow = slowBassEma
                slowBassEma += slowAlpha * (normSub - slowBassEma)
                val bassFlux = fastBassEma - prevSlow
                val kickThreshold = max(0.045f, prevSlow * 0.18f)
                val kickFired = fastBassEma > 0.16f && bassFlux > kickThreshold && (nowMs - lastKickRealtimeMs) >= 105L
                if (kickFired) {
                    kickOnsetState = 1.0f
                    kickCount++
                    lastKickRealtimeMs = nowMs
                } else {
                    kickOnsetState *= 0.84f
                }

                // High-frequency transient detector (> 4.5kHz) for hi-hats / snares / vocal chops.
                val avgHiAlpha = (bufDurMs / 120f).coerceIn(0.08f, 0.55f)
                val hiFired = normHi > (highAvg120ms * 1.48f + 0.05f) && (nowMs - lastHighRealtimeMs) >= 85L
                highAvg120ms += avgHiAlpha * (normHi - highAvg120ms)
                if (hiFired) {
                    highTransientState = 1.0f
                    highCount++
                    lastHighRealtimeMs = nowMs
                } else {
                    highTransientState *= 0.78f
                }

                // Slow rolling ~3.5s punch ratio (high on Phonk/heavy kicks, low on ambient/violin).
                val punchInstant =
                    (
                        (if (kickFired) 1.0f else normSub * 0.65f) * 0.62f +
                            (if (hiFired) 0.9f else normHi * 0.55f) * 0.38f
                    ).coerceIn(0f, 1f)
                val punchAlpha = (bufDurMs / 3_500f).coerceIn(0.002f, 0.04f)
                rollingPunchRatio += punchAlpha * (punchInstant - rollingPunchRatio)

                val overall = min(1f, normSub * 0.50f + normMel * 0.34f + normHi * 0.16f)

                OzoneAudioEnergyBus.update(
                    subBass = normSub,
                    kickOnset = kickOnsetState,
                    kickCount = kickCount,
                    melody = normMel,
                    pitch = normPitch,
                    highTransient = highTransientState,
                    highCount = highCount,
                    punch = rollingPunchRatio,
                    overall = overall,
                    nowRealtimeMs = nowMs,
                )
            }
            inputBuffer.order(origOrder)
        }

        // Strict bit-for-bit pass-through: restore exact input position and copy untouched.
        inputBuffer.position(startPos)
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    override fun onFlush() {
        subLpState = 0f
        melLpState = 0f
        melHpState = 0f
        hiLpState = 0f
        prevMelSample = 0f
        kickOnsetState = 0f
        highTransientState = 0f
    }

    override fun onReset() {
        onFlush()
        subPeakTracker = 0.14f
        melodyPeakTracker = 0.12f
        highPeakTracker = 0.09f
        fastBassEma = 0.04f
        slowBassEma = 0.04f
        highAvg120ms = 0.04f
        rollingPunchRatio = 0.28f
        lastKickRealtimeMs = 0L
        lastHighRealtimeMs = 0L
        kickCount = 0L
        highCount = 0L
        OzoneAudioEnergyBus.reset()
    }

    private companion object {
        const val FRAME_STRIDE = 4
        const val INV_SHORT_MAX = 1f / 32768f

        fun onePoleAlpha(cutoffHz: Float, effectiveSampleRate: Float): Float {
            val omega = (2.0 * PI * cutoffHz / effectiveSampleRate.toDouble()).toFloat()
            return omega / (1f + omega)
        }
    }
}
