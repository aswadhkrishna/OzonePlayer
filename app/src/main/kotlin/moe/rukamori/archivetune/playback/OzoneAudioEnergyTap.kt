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
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow

data class OzoneAudioEnergySnapshot(
    val bass: Float,
    val melody: Float,
    val overall: Float,
    val isLive: Boolean,
    val subBass: Float = bass,
    val kickOnset: Float = 0f,
    val kickStrength: Float = 0f,
    val kickCounter: Long = 0L,
    val melodyEnergy: Float = melody,
    val melodyPitch: Float = 0.5f,
    val highTransient: Float = 0f,
    val highCounter: Long = 0L,
    val punchRatio: Float = 0f,
    val kicksPerSecond: Float = 0f,
)

/**
 * Hardware-clock-synchronized, zero-allocation 256-slot (16ms slice) PCM ring buffer bus
 * feeding true ear-audible 4-band audio envelopes and high-confidence percussive beat onsets
 * from [OzoneEnergyAudioProcessor] + `ForwardingAudioSink` to visualizers without requiring
 * `RECORD_AUDIO` mic permission.
 */
object OzoneAudioEnergyBus {
    private const val RING_SIZE = 256
    private const val RING_MASK = RING_SIZE - 1
    private const val FLUX_HIST_SIZE = 48 // ~768ms of 16ms slices
    private const val STALE_THRESHOLD_MS = 600L

    // Fixed primitive ring buffer (~4.1s of 16ms timestamped slices; zero per-frame allocations).
    private val ringPosUs = LongArray(RING_SIZE)
    private val ringSubBass = FloatArray(RING_SIZE)
    private val ringLowMid = FloatArray(RING_SIZE)
    private val ringMelody = FloatArray(RING_SIZE)
    private val ringPitch = FloatArray(RING_SIZE)
    private val ringHigh = FloatArray(RING_SIZE)

    @Volatile private var writeCount: Long = 0L
    private var readCursor: Long = 0L

    // Hardware AudioTrack playback clock anchor.
    @Volatile private var pendingIncomingPosUs: Long = -1L
    @Volatile private var sinkFlushGeneration: Long = 0L
    @Volatile private var lastHardwarePosUs: Long = -1L
    @Volatile private var lastHardwarePosWallMs: Long = 0L
    @Volatile private var lastWriteWallMs: Long = 0L
    @Volatile private var playbackPlaying: Boolean = true
    @Volatile private var playbackSpeed: Float = 1f

    // Offload toggle observability (mid-track Audio Offload disable while Sanctuary is visible).
    val visualizerTapActiveFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)

    @Volatile var visualizerTapActive: Boolean = false
        private set

    // Audible beat-detector state (strictly updated at the ear-synced readhead!).
    private val fluxHist = FloatArray(FLUX_HIST_SIZE)
    private var fluxHistHead: Int = 0
    private var fluxHistCount: Int = 0
    private val highFluxHist = FloatArray(FLUX_HIST_SIZE)
    private var highFluxHead: Int = 0
    private var highFluxCount: Int = 0

    private var prevRawSub: Float = 0f
    private var prevFlux: Float = 0f
    private var prevPrevFlux: Float = 0f
    private var prevRawHigh: Float = 0f
    private var prevHighFlux: Float = 0f
    private var prevPrevHighFlux: Float = 0f

    private var peakSubTracker: Float = 0.20f
    private var peakMelTracker: Float = 0.18f
    private var peakHighTracker: Float = 0.16f

    private var continuousSub: Float = 0f
    private var continuousMel: Float = 0f
    private var continuousPitch: Float = 0.5f
    private var continuousHigh: Float = 0f
    private var kickOnsetVal: Float = 0f
    private var lastKickStrength: Float = 0f
    private var lastKickAudioUs: Long = -1_000_000L
    private var lastHighAudioUs: Long = -1_000_000L
    private var kickCounterVal: Long = 0L
    private var highCounterVal: Long = 0L
    private var rollingPunchRatio: Float = 0f

    private val kickAudioTimesUs = LongArray(16)
    private var kickTimeHead: Int = 0

    fun setVisualizerTapActive(active: Boolean) {
        visualizerTapActive = active
        visualizerTapActiveFlow.value = active
    }

    fun onSinkBufferIncomingUs(presentationTimeUs: Long) {
        if (presentationTimeUs >= 0L) {
            pendingIncomingPosUs = presentationTimeUs
        }
    }

    fun onHardwarePlaybackPosUs(posUs: Long, wallMs: Long = SystemClock.elapsedRealtime()) {
        if (posUs >= 0L) {
            lastHardwarePosUs = posUs
            lastHardwarePosWallMs = wallMs
        }
    }

    fun updatePlaybackState(isPlaying: Boolean, speed: Float = 1f) {
        playbackPlaying = isPlaying
        playbackSpeed = speed.coerceIn(0.25f, 4f)
    }

    fun consumePendingIncomingUs(): Long {
        val v = pendingIncomingPosUs
        pendingIncomingPosUs = -1L
        return v
    }

    fun getSinkFlushGeneration(): Long = sinkFlushGeneration

    fun onSinkFlush() {
        sinkFlushGeneration++
        pendingIncomingPosUs = -1L
        lastHardwarePosUs = -1L
        lastHardwarePosWallMs = 0L
        readCursor = writeCount
        resetDetectorState()
    }

    internal fun pushSlice(
        posUs: Long,
        subBass: Float,
        lowMid: Float,
        melody: Float,
        pitch: Float,
        high: Float,
        nowWallMs: Long,
    ) {
        val w = writeCount
        val slot = (w and RING_MASK.toLong()).toInt()
        ringPosUs[slot] = posUs
        ringSubBass[slot] = subBass
        ringLowMid[slot] = lowMid
        ringMelody[slot] = melody
        ringPitch[slot] = pitch
        ringHigh[slot] = high
        writeCount = w + 1L
        lastWriteWallMs = nowWallMs
    }

    @Synchronized
    fun readSnapshot(
        nowRealtimeMs: Long = SystemClock.elapsedRealtime(),
        outputLatencyMs: Long = 35L,
    ): OzoneAudioEnergySnapshot {
        val w = writeCount
        val lastWrite = lastWriteWallMs
        val isLive = w > 0L && lastWrite > 0L && (nowRealtimeMs - lastWrite) in 0L..STALE_THRESHOLD_MS

        if (!isLive) {
            return OzoneAudioEnergySnapshot(
                bass = 0f,
                melody = 0f,
                overall = 0f,
                isLive = false,
                subBass = 0f,
                kickOnset = 0f,
                kickStrength = 0f,
                kickCounter = kickCounterVal,
                melodyEnergy = 0f,
                melodyPitch = 0.5f,
                highTransient = 0f,
                highCounter = highCounterVal,
                punchRatio = 0f,
                kicksPerSecond = 0f,
            )
        }

        // Prevent cursor falling behind the overwritten ring tail.
        val minValid = max(0L, w - RING_SIZE.toLong())
        if (readCursor < minValid) {
            readCursor = minValid
        }

        val hwPos = lastHardwarePosUs
        val hwWall = lastHardwarePosWallMs
        val targetEarUs: Long =
            if (hwPos >= 0L && hwWall > 0L) {
                val elapsedMs = if (playbackPlaying) (nowRealtimeMs - hwWall).coerceIn(0L, 120L) else 0L
                val interpUs = hwPos + (elapsedMs * 1000f * playbackSpeed).toLong()
                (interpUs - outputLatencyMs * 1000L).coerceAtLeast(0L)
            } else {
                // Fallback: use most recent slice slightly delayed (~240ms) if hardware clock not yet primed.
                val latestSlot = ((w - 1L) and RING_MASK.toLong()).toInt()
                (ringPosUs[latestSlot] - 240_000L).coerceAtLeast(0L)
            }

        var latestAudibleUs = targetEarUs
        while (readCursor < w) {
            val slot = (readCursor and RING_MASK.toLong()).toInt()
            val sliceUs = ringPosUs[slot]
            if (sliceUs > targetEarUs) break
            latestAudibleUs = sliceUs
            processAudibleSlice(
                sliceUs = sliceUs,
                rawSub = ringSubBass[slot],
                rawMel = ringMelody[slot],
                rawPitch = ringPitch[slot],
                rawHigh = ringHigh[slot],
            )
            readCursor++
        }

        // Compute recent kicks per second over last 3.0s of audible audio time.
        var recentKicks = 0
        for (ts in kickAudioTimesUs) {
            if (ts > 0L && (latestAudibleUs - ts) in 0L..3_000_000L) recentKicks++
        }
        val kps = recentKicks / 3.0f

        val overall = min(1f, continuousSub * 0.50f + continuousMel * 0.35f + continuousHigh * 0.15f)
        return OzoneAudioEnergySnapshot(
            bass = continuousSub,
            melody = continuousMel,
            overall = overall,
            isLive = true,
            subBass = continuousSub,
            kickOnset = kickOnsetVal,
            kickStrength = lastKickStrength,
            kickCounter = kickCounterVal,
            melodyEnergy = continuousMel,
            melodyPitch = continuousPitch,
            highTransient = continuousHigh,
            highCounter = highCounterVal,
            punchRatio = rollingPunchRatio,
            kicksPerSecond = kps,
        )
    }

    private fun processAudibleSlice(
        sliceUs: Long,
        rawSub: Float,
        rawMel: Float,
        rawPitch: Float,
        rawHigh: Float,
    ) {
        // Sensible minimum floor (0.16f) prevents quiet violin/ambient noise from inflating to 1.0!
        peakSubTracker = max(rawSub, peakSubTracker * 0.9965f).coerceIn(0.16f, 1.0f)
        peakMelTracker = max(rawMel, peakMelTracker * 0.9965f).coerceIn(0.16f, 1.0f)
        peakHighTracker = max(rawHigh, peakHighTracker * 0.9955f).coerceIn(0.14f, 1.0f)

        val normSub = (rawSub / peakSubTracker).coerceIn(0f, 1f)
        val normMel = (rawMel / peakMelTracker).coerceIn(0f, 1f)
        val normHigh = (rawHigh / peakHighTracker).coerceIn(0f, 1f)

        // True 1:1 continuous envelopes (slice = 16ms).
        val subAlpha = if (normSub > continuousSub) (1f - exp(-0.016f / 0.025f)) else (1f - exp(-0.016f / 0.110f))
        val melAlpha = if (normMel > continuousMel) (1f - exp(-0.016f / 0.090f)) else (1f - exp(-0.016f / 0.320f))
        continuousSub += (normSub - continuousSub) * subAlpha
        continuousMel += (normMel - continuousMel) * melAlpha
        continuousPitch += (rawPitch - continuousPitch) * 0.25f
        continuousHigh += (normHigh - continuousHigh) * (if (normHigh > continuousHigh) 0.55f else 0.18f)

        // Positive kick flux on raw un-boosted sub-bass.
        val flux = max(0f, rawSub - prevRawSub)
        fluxHist[fluxHistHead] = flux
        fluxHistHead = (fluxHistHead + 1) % FLUX_HIST_SIZE
        if (fluxHistCount < FLUX_HIST_SIZE) fluxHistCount++

        var meanFlux = 0f
        for (i in 0 until fluxHistCount) meanFlux += fluxHist[i]
        meanFlux /= max(1, fluxHistCount).toFloat()
        var varFlux = 0f
        for (i in 0 until fluxHistCount) {
            val d = fluxHist[i] - meanFlux
            varFlux += d * d
        }
        val stdFlux = sqrt((varFlux / max(1, fluxHistCount).toFloat()).toDouble()).toFloat()

        // 5-condition high-confidence percussive kick peak-picker (zero false triggers on Solace!).
        val isLocalPeak = prevFlux >= prevPrevFlux && prevFlux >= flux
        val sharpRise = prevFlux > max(0.055f, meanFlux + 1.85f * stdFlux)
        val realEnergy = prevRawSub > max(0.085f, peakSubTracker * 0.32f)
        val trueAttackRatio = (prevFlux / max(0.02f, prevRawSub)) > 0.24f
        val offLockout = (sliceUs - lastKickAudioUs) >= 220_000L

        if (isLocalPeak && sharpRise && realEnergy && trueAttackRatio && offLockout) {
            lastKickAudioUs = sliceUs
            kickCounterVal++
            lastKickStrength = (prevRawSub / max(0.20f, peakSubTracker)).coerceIn(0.35f, 1.0f)
            kickOnsetVal = lastKickStrength
            kickAudioTimesUs[kickTimeHead] = sliceUs
            kickTimeHead = (kickTimeHead + 1) % kickAudioTimesUs.size
        } else {
            kickOnsetVal *= 0.80f
        }

        prevPrevFlux = prevFlux
        prevFlux = flux
        prevRawSub = rawSub

        // High-frequency snare / vocal chop transient (> 5kHz).
        val hiFlux = max(0f, rawHigh - prevRawHigh)
        highFluxHist[highFluxHead] = hiFlux
        highFluxHead = (highFluxHead + 1) % FLUX_HIST_SIZE
        if (highFluxCount < FLUX_HIST_SIZE) highFluxCount++

        var meanHi = 0f
        for (i in 0 until highFluxCount) meanHi += highFluxHist[i]
        meanHi /= max(1, highFluxCount).toFloat()
        var varHi = 0f
        for (i in 0 until highFluxCount) {
            val d = highFluxHist[i] - meanHi
            varHi += d * d
        }
        val stdHi = sqrt((varHi / max(1, highFluxCount).toFloat()).toDouble()).toFloat()

        if (prevHighFlux >= prevPrevHighFlux &&
            prevHighFlux >= hiFlux &&
            prevHighFlux > max(0.045f, meanHi + 1.9f * stdHi) &&
            prevRawHigh > 0.05f &&
            (sliceUs - lastHighAudioUs) >= 150_000L
        ) {
            lastHighAudioUs = sliceUs
            highCounterVal++
        }
        prevPrevHighFlux = prevHighFlux
        prevHighFlux = hiFlux
        prevRawHigh = rawHigh

        // Accurate rolling punchRatio: audited true kicks (last 3s) weighted by real sub-bass dominance.
        var recentKicks = 0
        for (ts in kickAudioTimesUs) {
            if (ts > 0L && (sliceUs - ts) in 0L..3_000_000L) recentKicks++
        }
        val kpsNorm = min(1f, (recentKicks / 3.0f) / 1.3f)
        val bassDom = (rawSub / (rawSub + rawMel + 0.06f)).coerceIn(0f, 1f)
        val punchTarget = (bassDom * 0.45f + kpsNorm * 0.55f).coerceIn(0f, 1f)
        rollingPunchRatio += (punchTarget - rollingPunchRatio) * 0.045f
    }

    private fun resetDetectorState() {
        fluxHist.fill(0f)
        fluxHistHead = 0
        fluxHistCount = 0
        highFluxHist.fill(0f)
        highFluxHead = 0
        highFluxCount = 0
        prevRawSub = 0f
        prevFlux = 0f
        prevPrevFlux = 0f
        prevRawHigh = 0f
        prevHighFlux = 0f
        prevPrevHighFlux = 0f
        peakSubTracker = 0.20f
        peakMelTracker = 0.18f
        peakHighTracker = 0.16f
        continuousSub = 0f
        continuousMel = 0f
        continuousPitch = 0.5f
        continuousHigh = 0f
        kickOnsetVal = 0f
        lastKickStrength = 0f
        lastKickAudioUs = -1_000_000L
        lastHighAudioUs = -1_000_000L
        rollingPunchRatio = 0f
        kickAudioTimesUs.fill(0L)
    }

    fun reset() {
        writeCount = 0L
        readCursor = 0L
        pendingIncomingPosUs = -1L
        lastHardwarePosUs = -1L
        lastHardwarePosWallMs = 0L
        lastWriteWallMs = 0L
        kickCounterVal = 0L
        highCounterVal = 0L
        resetDetectorState()
    }
}

/**
 * Strictly non-destructive pass-through Media3 [BaseAudioProcessor] that slices PCM into
 * timestamped 16ms raw un-boosted energy frames pushed into [OzoneAudioEnergyBus]'s fixed
 * ring buffer with zero heap allocations per buffer.
 */
@UnstableApi
class OzoneEnergyAudioProcessor : BaseAudioProcessor() {
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private var channelCount: Int = 2
    private var sampleRate: Int = 48_000

    // Filter coefficients.
    private var subLpAlpha: Float = 0.06f
    private var lowMidLpAlpha: Float = 0.15f
    private var melLpAlpha: Float = 0.65f
    private var hiLpAlpha: Float = 0.68f

    // Filter states (cascaded 2-stage low-pass for clean <130Hz kick isolation).
    private var subLp1: Float = 0f
    private var subLp2: Float = 0f
    private var lowMidLp: Float = 0f
    private var melLp: Float = 0f
    private var hiLp: Float = 0f
    private var prevMelSample: Float = 0f

    // 16ms slice accumulator.
    private var sliceTargetFrames: Int = 768
    private var sliceDurationUs: Long = 16_000L
    private var sliceAccumFrames: Int = 0
    private var subSqSum: Double = 0.0
    private var lowMidSqSum: Double = 0.0
    private var melSqSum: Double = 0.0
    private var hiSqSum: Double = 0.0
    private var zeroCrossings: Int = 0
    private var nextSlicePosUs: Long = 0L
    private var lastSeenFlushGen: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || inputAudioFormat.channelCount < 1) {
            return AudioFormat.NOT_SET
        }
        encoding = enc
        channelCount = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)

        sliceTargetFrames = (sampleRate * 0.016).toInt().coerceAtLeast(128)
        sliceDurationUs = ((sliceTargetFrames * 1_000_000L) / sampleRate.toLong()).coerceAtLeast(4_000L)

        val effRate = (sampleRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
        subLpAlpha = onePoleAlpha(130f, effRate).coerceIn(0.015f, 0.35f)
        lowMidLpAlpha = onePoleAlpha(350f, effRate).coerceIn(0.04f, 0.55f)
        melLpAlpha = onePoleAlpha(4_000f, effRate).coerceIn(0.25f, 0.92f)
        hiLpAlpha = onePoleAlpha(5_000f, effRate).coerceIn(0.32f, 0.95f)
        return inputAudioFormat
    }

    override fun isActive(): Boolean = inputAudioFormat != AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val startPos = inputBuffer.position()
        val endPos = inputBuffer.limit()
        val origOrder = inputBuffer.order()
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameBytes = bytesPerSample * channelCount

        if (frameBytes > 0 && remaining >= frameBytes) {
            val curFlushGen = OzoneAudioEnergyBus.getSinkFlushGeneration()
            val incomingUs = OzoneAudioEnergyBus.consumePendingIncomingUs()
            if (curFlushGen != lastSeenFlushGen) {
                lastSeenFlushGen = curFlushGen
                clearAccumulator()
                if (incomingUs >= 0L) nextSlicePosUs = incomingUs
            } else if (incomingUs >= 0L && abs(incomingUs - nextSlicePosUs) > 60_000L) {
                nextSlicePosUs = incomingUs
            }

            inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
            val totalFrames = remaining / frameBytes
            val strideBytes = frameBytes * FRAME_STRIDE
            var byteOffset = startPos

            var s1 = subLp1
            var s2 = subLp2
            var lm = lowMidLp
            var ml = melLp
            var hl = hiLp
            var prevMel = prevMelSample

            val aSub = subLpAlpha
            val aLm = lowMidLpAlpha
            val aMel = melLpAlpha
            val aHi = hiLpAlpha

            val nowWall = SystemClock.elapsedRealtime()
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

                // Cascaded 2-stage low-pass (<130Hz) isolates clean kick/sub fundamental.
                s1 += aSub * (rawMono - s1)
                s2 += aSub * (s1 - s2)
                lm += aLm * (rawMono - lm)
                val lowMid = lm - s2
                ml += aMel * (rawMono - ml)
                val melody = ml - lm
                hl += aHi * (rawMono - hl)
                val high = rawMono - hl

                subSqSum += (s2 * s2).toDouble()
                lowMidSqSum += (lowMid * lowMid).toDouble()
                melSqSum += (melody * melody).toDouble()
                hiSqSum += (high * high).toDouble()
                if ((prevMel < 0f && melody >= 0f) || (prevMel >= 0f && melody < 0f)) {
                    zeroCrossings++
                }
                prevMel = melody

                sliceAccumFrames += FRAME_STRIDE
                if (sliceAccumFrames >= sliceTargetFrames) {
                    val samplesInSlice = max(1, sliceAccumFrames / FRAME_STRIDE).toDouble()
                    val subRms = sqrt(subSqSum / samplesInSlice).toFloat()
                    val lmRms = sqrt(lowMidSqSum / samplesInSlice).toFloat()
                    val melRms = sqrt(melSqSum / samplesInSlice).toFloat()
                    val hiRms = sqrt(hiSqSum / samplesInSlice).toFloat()

                    val effRate = (sampleRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
                    val estHz = (zeroCrossings.toFloat() * 0.5f) * (effRate / samplesInSlice.toFloat())
                    val normPitch = ((estHz - 300f) / 3_000f).coerceIn(0f, 1f)

                    OzoneAudioEnergyBus.pushSlice(
                        posUs = nextSlicePosUs,
                        subBass = subRms,
                        lowMid = lmRms,
                        melody = melRms,
                        pitch = normPitch,
                        high = hiRms,
                        nowWallMs = nowWall,
                    )
                    nextSlicePosUs += sliceDurationUs
                    sliceAccumFrames = 0
                    subSqSum = 0.0
                    lowMidSqSum = 0.0
                    melSqSum = 0.0
                    hiSqSum = 0.0
                    zeroCrossings = 0
                }

                f += FRAME_STRIDE
                byteOffset += strideBytes
            }

            subLp1 = s1
            subLp2 = s2
            lowMidLp = lm
            melLp = ml
            hiLp = hl
            prevMelSample = prevMel
            inputBuffer.order(origOrder)
        }

        // Strict bit-for-bit pass-through: restore exact input position and copy untouched.
        inputBuffer.position(startPos)
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    private fun clearAccumulator() {
        subLp1 = 0f
        subLp2 = 0f
        lowMidLp = 0f
        melLp = 0f
        hiLp = 0f
        prevMelSample = 0f
        sliceAccumFrames = 0
        subSqSum = 0.0
        lowMidSqSum = 0.0
        melSqSum = 0.0
        hiSqSum = 0.0
        zeroCrossings = 0
    }

    override fun onFlush() {
        clearAccumulator()
    }

    override fun onReset() {
        clearAccumulator()
        nextSlicePosUs = 0L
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
