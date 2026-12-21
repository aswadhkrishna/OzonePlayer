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
)

/**
 * Lightweight, zero-allocation, thread-safe singleton bus carrying real-time
 * PCM audio energy from [OzoneEnergyAudioProcessor] to visualizers such as
 * `LiquidInkSanctuaryView` without requiring `RECORD_AUDIO` mic permission.
 */
object OzoneAudioEnergyBus {
    private const val STALE_THRESHOLD_MS = 400L

    @Volatile
    var bassEnergy: Float = 0f
        private set

    @Volatile
    var melodyEnergy: Float = 0f
        private set

    @Volatile
    var overallEnergy: Float = 0f
        private set

    @Volatile
    var lastUpdateRealtimeMs: Long = 0L
        private set

    fun update(
        bass: Float,
        melody: Float,
        overall: Float,
        nowRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ) {
        bassEnergy = bass.coerceIn(0f, 1f)
        melodyEnergy = melody.coerceIn(0f, 1f)
        overallEnergy = overall.coerceIn(0f, 1f)
        lastUpdateRealtimeMs = nowRealtimeMs
    }

    fun readSnapshot(nowRealtimeMs: Long = SystemClock.elapsedRealtime()): OzoneAudioEnergySnapshot {
        val last = lastUpdateRealtimeMs
        val isLive = last > 0L && (nowRealtimeMs - last) in 0L..STALE_THRESHOLD_MS
        return if (isLive) {
            OzoneAudioEnergySnapshot(
                bass = bassEnergy,
                melody = melodyEnergy,
                overall = overallEnergy,
                isLive = true,
            )
        } else {
            OzoneAudioEnergySnapshot(
                bass = 0f,
                melody = 0f,
                overall = 0f,
                isLive = false,
            )
        }
    }

    fun reset() {
        bassEnergy = 0f
        melodyEnergy = 0f
        overallEnergy = 0f
        lastUpdateRealtimeMs = 0L
    }
}

/**
 * Strictly non-destructive pass-through Media3 [BaseAudioProcessor] that taps
 * live PCM bass (< ~180Hz) and melody/high energy with `< 0.05%` CPU cost and
 * zero heap allocations per buffer.
 *
 * Original PCM bytes are forwarded bit-for-bit untouched so EQ, Rust DSP, and
 * audio quality are completely unaffected.
 */
@UnstableApi
class OzoneEnergyAudioProcessor : BaseAudioProcessor() {
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private var channelCount: Int = 2
    private var sampleRate: Int = 48_000
    private var lpAlpha: Float = 0.06f

    // 1-pole IIR low-pass state + slow automatic gain tracker (zero heap allocs).
    private var lowPassState: Float = 0f
    private var bassPeakTracker: Float = 0.14f
    private var melodyPeakTracker: Float = 0.12f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || inputAudioFormat.channelCount < 1) {
            return AudioFormat.NOT_SET
        }
        encoding = enc
        channelCount = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)

        // Effective strided sample rate (we inspect 1 in every 4 frames).
        val effectiveRate = sampleRate / FRAME_STRIDE.toFloat()
        val cutoffHz = 180f
        val omega = (2.0 * PI * cutoffHz / effectiveRate.toDouble()).toFloat()
        lpAlpha = (omega / (1f + omega)).coerceIn(0.02f, 0.35f)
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
            var bassSqSum = 0.0
            var melodySqSum = 0.0
            var sampledCount = 0

            var lp = lowPassState
            val alpha = lpAlpha
            val strideBytes = frameBytes * FRAME_STRIDE
            var byteOffset = startPos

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

                // 1-pole low-pass split: bass (< ~180Hz) vs mid/high melody.
                lp += alpha * (rawMono - lp)
                val high = rawMono - lp
                bassSqSum += (lp * lp).toDouble()
                melodySqSum += (high * high).toDouble()
                sampledCount++

                f += FRAME_STRIDE
                byteOffset += strideBytes
            }
            lowPassState = lp

            if (sampledCount > 0) {
                val bassRms = sqrt(bassSqSum / sampledCount.toDouble()).toFloat()
                val melodyRms = sqrt(melodySqSum / sampledCount.toDouble()).toFloat()

                // Slow-decaying automatic gain tracker keeps quiet ambient & loud phonk expressive.
                bassPeakTracker = max(bassRms, bassPeakTracker * 0.996f).coerceIn(0.045f, 1.0f)
                melodyPeakTracker = max(melodyRms, melodyPeakTracker * 0.996f).coerceIn(0.04f, 1.0f)

                val normBass = (bassRms / bassPeakTracker).coerceIn(0f, 1f)
                val normMelody = (melodyRms / melodyPeakTracker).coerceIn(0f, 1f)
                val overall = min(1f, normBass * 0.58f + normMelody * 0.42f)

                OzoneAudioEnergyBus.update(
                    bass = normBass,
                    melody = normMelody,
                    overall = overall,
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
        lowPassState = 0f
    }

    override fun onReset() {
        lowPassState = 0f
        bassPeakTracker = 0.14f
        melodyPeakTracker = 0.12f
        OzoneAudioEnergyBus.reset()
    }

    private companion object {
        const val FRAME_STRIDE = 4
        const val INV_SHORT_MAX = 1f / 32768f
    }
}
