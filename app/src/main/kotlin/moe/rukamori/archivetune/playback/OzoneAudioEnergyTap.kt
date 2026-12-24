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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow

data class OzoneAudioEnergySnapshot(
    val bass: Float,
    val melody: Float,
    val overall: Float,
    val isLive: Boolean,
    val subBass: Float = bass,
    val bassDrive: Float = 0f,
    val bassTransient: Float = 0f,
    val kickOnset: Float = 0f,
    val kickStrength: Float = 0f,
    val kickCounter: Long = 0L,
    val melodyEnergy: Float = melody,
    val melodyPitch: Float = 0.5f,
    val highTransient: Float = 0f,
    val highCounter: Long = 0L,
    val punchRatio: Float = 0f,
    val kicksPerSecond: Float = 0f,
    val rawSubEnergy: Float = 0f,
)

/**
 * Unbreakable single-clock ([SystemClock.elapsedRealtime]) 16ms PCM delay-queue bus.
 * Zero per-buffer heap allocations, zero clock-domain mismatches, zero `RECORD_AUDIO` permission.
 */
object OzoneAudioEnergyBus {
    private const val RING_SIZE = 256
    private const val RING_MASK = RING_SIZE - 1
    private const val LIVE_STALE_MS = 1_200L
    private const val FRESH_PCM_MS = 250L
    private const val SOURCE_STALE_TAKEOVER_MS = 300L
    private const val SINK_TAP_OVERRIDE_MS = 500L
    private const val FRAME_STRIDE = 4
    private const val INV_SHORT_MAX = 1f / 32768f
    private const val INV_24BIT_MAX = 1f / 8_388_608f
    private const val INV_INT_MAX = 1f / 2_147_483_648f
    private const val MAX_INPUT_RMS = 1.25f
    private const val MIN_EVAL_STEP_MS = 8L

    private val ringPlayAtMs = LongArray(RING_SIZE)
    private val ringSub = FloatArray(RING_SIZE)
    private val ringMelody = FloatArray(RING_SIZE)
    private val ringPitch = FloatArray(RING_SIZE)
    private val ringHigh = FloatArray(RING_SIZE)

    @Volatile private var activeSourceId: Int = 0
    @Volatile private var writeCount: Long = 0L
    @Volatile private var ringStartCount: Long = 0L
    @Volatile private var lastWriteWallMs: Long = 0L
    @Volatile private var lastSinkTapWallMs: Long = 0L
    @Volatile private var flushGeneration: Long = 0L
    @Volatile private var playbackPlaying: Boolean = true
    @Volatile private var playbackSpeed: Float = 1f
    private var lastSnapshot: OzoneAudioEnergySnapshot? = null

    // Zero-allocation sink-level PCM analyzer state (solely used when visualizerTapActive == true).
    private var sinkConfiguredEncoding: Int = C.ENCODING_INVALID
    private var sinkConfiguredChannelCount: Int = 0
    private var sinkConfiguredSampleRate: Int = 0
    private var sinkSubLpAlpha: Float = 0.06f
    private var sinkMelHpAlpha: Float = 0.14f
    private var sinkMelLpAlpha: Float = 0.65f
    private var sinkHiLpAlpha: Float = 0.68f
    private var sinkSubLp1: Float = 0f
    private var sinkSubLp2: Float = 0f
    private var sinkMelHp: Float = 0f
    private var sinkMelLp: Float = 0f
    private var sinkHiLp: Float = 0f
    private var sinkPrevMelSample: Float = 0f
    private var sinkSliceTargetFrames: Int = 768
    private var sinkSliceAccumFrames: Int = 0
    private var sinkSubSqSum: Double = 0.0
    private var sinkMelSqSum: Double = 0.0
    private var sinkHiSqSum: Double = 0.0
    private var sinkZeroCrossings: Int = 0
    private var sinkCursorWallMs: Long = 0L
    private var sinkLastSeenFlushGen: Long = 0L

    val visualizerTapActiveFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private val tapRefCount = AtomicInteger(0)

    @Volatile var visualizerTapActive: Boolean = false
        private set

    // Adaptive gain trackers & continuous envelopes (updated cleanly in readSnapshot).
    private var subPeakTracker: Float = 0.14f
    private var melPeakTracker: Float = 0.12f
    private var highPeakTracker: Float = 0.10f

    private var smoothSub: Float = 0f
    private var smoothRawSub: Float = 0f
    private var slowNormSub: Float = 0f
    private var smoothMel: Float = 0f
    private var smoothPitch: Float = 0.5f
    private var smoothHigh: Float = 0f
    private var slowNormHigh: Float = 0f

    private var lastEvalMs: Long = 0L
    private var lastKickMs: Long = 0L
    private var lastHighMs: Long = 0L
    private var lastKickStrength: Float = 0f
    private var kickCounterVal: Long = 0L
    private var highCounterVal: Long = 0L
    private var rollingPunchRatio: Float = 0f
    private val kickTimesMs = LongArray(16)
    private var kickTimeHead: Int = 0

    fun acquireVisualizerTap() {
        val count = tapRefCount.incrementAndGet()
        if (count > 0 && !visualizerTapActive) {
            visualizerTapActive = true
            visualizerTapActiveFlow.value = true
        }
    }

    fun releaseVisualizerTap() {
        val count = tapRefCount.updateAndGet { cur -> if (cur > 0) cur - 1 else 0 }
        if (count == 0 && visualizerTapActive) {
            visualizerTapActive = false
            visualizerTapActiveFlow.value = false
        }
    }

    fun setVisualizerTapActive(active: Boolean) {
        if (active) acquireVisualizerTap() else releaseVisualizerTap()
    }

    fun updatePlaybackState(isPlaying: Boolean, speed: Float = 1f) {
        playbackPlaying = isPlaying
        playbackSpeed = speed.coerceIn(0.25f, 4f)
    }

    fun getFlushGeneration(): Long = flushGeneration

    fun setActiveSource(sourceId: Int) {
        activeSourceId = sourceId
    }

    fun isActiveSource(sourceId: Int): Boolean =
        activeSourceId == 0 || activeSourceId == sourceId

    /**
     * Self-heals a stale [activeSourceId] (e.g. after deck handoff/cancel or route teardown)
     * so the playing deck's PCM tap can never remain permanently muted.
     */
    fun shouldAcceptSource(sourceId: Int, nowWallMs: Long): Boolean {
        val current = activeSourceId
        if (current == 0 || current == sourceId) return true
        val lastWrite = lastWriteWallMs
        if (lastWrite == 0L || (nowWallMs - lastWrite) > SOURCE_STALE_TAKEOVER_MS) {
            activeSourceId = sourceId
            return true
        }
        return false
    }

    /**
     * Returns true when `PrecisionAudioSink.tapLinearPcm(...)` is actively feeding PCM so
     * `OzoneEnergyAudioProcessor` avoids double-tapping the same audio stream.
     */
    internal fun isSinkTapHandling(nowWallMs: Long): Boolean {
        val lastSink = lastSinkTapWallMs
        return lastSink > 0L && (nowWallMs - lastSink) in 0L..SINK_TAP_OVERRIDE_MS
    }

    /**
     * Returns true when live PCM energy slices are actively flowing into the bus.
     */
    fun hasLivePcm(nowRealtimeMs: Long = SystemClock.elapsedRealtime()): Boolean {
        val w = writeCount
        val start = ringStartCount
        val lastWrite = lastWriteWallMs
        return w > start && lastWrite > 0L && (nowRealtimeMs - lastWrite) in 0L..LIVE_STALE_MS
    }

    /**
     * Zero-allocation linear PCM tap invoked directly from `PrecisionAudioSink.handleBuffer(...)`.
     *
     * Guarantees 100% bit-exact pass-through: saves & restores buffer position, limit, and byte
     * order strictly before returning, reading only via absolute index accessors.
     */
    fun tapLinearPcm(
        buffer: ByteBuffer,
        encoding: Int,
        sampleRate: Int,
        channelCount: Int,
        sinkId: Int,
    ) {
        if (!visualizerTapActive || channelCount < 1 || sampleRate <= 0) return
        val remaining = buffer.remaining()
        if (remaining <= 0) return

        val bytesPerSample =
            when (encoding) {
                C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
                C.ENCODING_PCM_24BIT -> 3
                C.ENCODING_PCM_16BIT -> 2
                C.ENCODING_PCM_8BIT -> 1
                else -> return
            }
        val frameBytes = bytesPerSample * channelCount
        if (frameBytes <= 0 || remaining < frameBytes) return

        val nowMs = SystemClock.elapsedRealtime()
        val prevActive = activeSourceId
        if (!shouldAcceptSource(sinkId, nowMs)) return
        val deckSwitched = prevActive != 0 && prevActive != sinkId

        val origPos = buffer.position()
        val origLimit = buffer.limit()
        val origOrder = buffer.order()
        try {
            val safeRate = sampleRate.coerceAtLeast(8_000)
            if (deckSwitched ||
                encoding != sinkConfiguredEncoding ||
                channelCount != sinkConfiguredChannelCount ||
                safeRate != sinkConfiguredSampleRate
            ) {
                sinkConfiguredEncoding = encoding
                sinkConfiguredChannelCount = channelCount
                sinkConfiguredSampleRate = safeRate
                sinkSliceTargetFrames = (safeRate * 0.016).toInt().coerceAtLeast(128)
                val effRate = (safeRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
                sinkSubLpAlpha = calcOnePoleAlpha(140f, effRate).coerceIn(0.015f, 0.35f)
                sinkMelHpAlpha = calcOnePoleAlpha(280f, effRate).coerceIn(0.04f, 0.55f)
                sinkMelLpAlpha = calcOnePoleAlpha(3_800f, effRate).coerceIn(0.25f, 0.92f)
                sinkHiLpAlpha = calcOnePoleAlpha(4_800f, effRate).coerceIn(0.32f, 0.95f)
                clearSinkAccumulator()
                sinkCursorWallMs = nowMs
            }

            val curFlushGen = flushGeneration
            if (curFlushGen != sinkLastSeenFlushGen) {
                sinkLastSeenFlushGen = curFlushGen
                clearSinkAccumulator()
                sinkCursorWallMs = nowMs
            } else if (sinkCursorWallMs == 0L || sinkCursorWallMs < nowMs - 60L || sinkCursorWallMs > nowMs + 450L) {
                sinkCursorWallMs = nowMs
            }

            lastSinkTapWallMs = nowMs
            buffer.order(ByteOrder.LITTLE_ENDIAN)

            val totalFrames = remaining / frameBytes
            val strideBytes = frameBytes * FRAME_STRIDE
            var byteOffset = origPos

            var s1 = sinkSubLp1
            var s2 = sinkSubLp2
            var mh = sinkMelHp
            var ml = sinkMelLp
            var hl = sinkHiLp
            var prevMel = sinkPrevMelSample

            val aSub = sinkSubLpAlpha
            val aMelHp = sinkMelHpAlpha
            val aMelLp = sinkMelLpAlpha
            val aHi = sinkHiLpAlpha

            var f = 0
            while (f < totalFrames && byteOffset + bytesPerSample <= origLimit) {
                val rawMono: Float =
                    when (encoding) {
                        C.ENCODING_PCM_FLOAT -> {
                            val left = buffer.getFloat(byteOffset)
                            val m =
                                if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= origLimit) {
                                    (left + buffer.getFloat(byteOffset + bytesPerSample)) * 0.5f
                                } else {
                                    left
                                }
                            if (m.isFinite()) m else 0f
                        }
                        C.ENCODING_PCM_32BIT -> {
                            val left = buffer.getInt(byteOffset).toFloat() * INV_INT_MAX
                            if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= origLimit) {
                                val right = buffer.getInt(byteOffset + bytesPerSample).toFloat() * INV_INT_MAX
                                (left + right) * 0.5f
                            } else {
                                left
                            }
                        }
                        C.ENCODING_PCM_24BIT -> {
                            val left = readPcm24Abs(buffer, byteOffset)
                            if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= origLimit) {
                                val right = readPcm24Abs(buffer, byteOffset + bytesPerSample)
                                (left + right) * 0.5f
                            } else {
                                left
                            }
                        }
                        C.ENCODING_PCM_8BIT -> {
                            val left = ((buffer.get(byteOffset).toInt() and 0xFF) - 128) / 128f
                            if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= origLimit) {
                                val right = ((buffer.get(byteOffset + bytesPerSample).toInt() and 0xFF) - 128) / 128f
                                (left + right) * 0.5f
                            } else {
                                left
                            }
                        }
                        else -> {
                            val left = buffer.getShort(byteOffset).toFloat() * INV_SHORT_MAX
                            if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= origLimit) {
                                val right = buffer.getShort(byteOffset + bytesPerSample).toFloat() * INV_SHORT_MAX
                                (left + right) * 0.5f
                            } else {
                                left
                            }
                        }
                    }

                // 2-stage low-pass (<140Hz) for clean sub-bass kick isolation.
                s1 += aSub * (rawMono - s1)
                s2 += aSub * (s1 - s2)
                // Band-pass (280-3800Hz) for melody & zero-crossing pitch.
                mh += aMelHp * (rawMono - mh)
                val melHigh = rawMono - mh
                ml += aMelLp * (melHigh - ml)
                // High-pass (>4800Hz) for hi-hats / snares / vocal chops.
                hl += aHi * (rawMono - hl)
                val hi = rawMono - hl

                sinkSubSqSum += (s2 * s2).toDouble()
                sinkMelSqSum += (ml * ml).toDouble()
                sinkHiSqSum += (hi * hi).toDouble()
                if ((prevMel < 0f && ml >= 0f) || (prevMel >= 0f && ml < 0f)) {
                    sinkZeroCrossings++
                }
                prevMel = ml

                sinkSliceAccumFrames += FRAME_STRIDE
                if (sinkSliceAccumFrames >= sinkSliceTargetFrames) {
                    val samplesInSlice = max(1, sinkSliceAccumFrames / FRAME_STRIDE).toDouble()
                    val subRms = sqrt(sinkSubSqSum / samplesInSlice).toFloat().let { if (it.isFinite()) it else 0f }
                    val melRms = sqrt(sinkMelSqSum / samplesInSlice).toFloat().let { if (it.isFinite()) it else 0f }
                    val hiRms = sqrt(sinkHiSqSum / samplesInSlice).toFloat().let { if (it.isFinite()) it else 0f }

                    val effRate = (safeRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
                    val estHz = (sinkZeroCrossings.toFloat() * 0.5f) * (effRate / samplesInSlice.toFloat())
                    val normPitch = ((estHz - 280f) / 3_200f).coerceIn(0f, 1f)

                    pushSlice(
                        playAtMs = sinkCursorWallMs,
                        subBass = subRms,
                        melody = melRms,
                        pitch = normPitch,
                        high = hiRms,
                        nowWallMs = nowMs,
                    )
                    sinkCursorWallMs += 16L
                    sinkSliceAccumFrames = 0
                    sinkSubSqSum = 0.0
                    sinkMelSqSum = 0.0
                    sinkHiSqSum = 0.0
                    sinkZeroCrossings = 0
                }

                f += FRAME_STRIDE
                byteOffset += strideBytes
            }

            sinkSubLp1 = s1
            sinkSubLp2 = s2
            sinkMelHp = mh
            sinkMelLp = ml
            sinkHiLp = hl
            sinkPrevMelSample = prevMel
        } finally {
            buffer.order(origOrder)
            buffer.position(origPos)
            buffer.limit(origLimit)
        }
    }

    private fun clearSinkAccumulator() {
        sinkSubLp1 = 0f
        sinkSubLp2 = 0f
        sinkMelHp = 0f
        sinkMelLp = 0f
        sinkHiLp = 0f
        sinkPrevMelSample = 0f
        sinkSliceAccumFrames = 0
        sinkSubSqSum = 0.0
        sinkMelSqSum = 0.0
        sinkHiSqSum = 0.0
        sinkZeroCrossings = 0
    }

    private fun readPcm24Abs(buf: ByteBuffer, offset: Int): Float {
        val v =
            (buf.get(offset).toInt() and 0xFF) or
                ((buf.get(offset + 1).toInt() and 0xFF) shl 8) or
                (buf.get(offset + 2).toInt() shl 16)
        return v.toFloat() * INV_24BIT_MAX
    }

    private fun calcOnePoleAlpha(cutoffHz: Float, effectiveSampleRate: Float): Float {
        val omega = (2.0 * PI * cutoffHz / effectiveSampleRate.toDouble()).toFloat()
        return omega / (1f + omega)
    }

    fun onFlush() {
        flushGeneration++
        // Keep writeCount & kick/high counters strictly monotonic across route changes;
        // advance ringStartCount so readers never see stale pre-flush timestamps.
        ringStartCount = writeCount
        lastEvalMs = 0L
        lastSnapshot = null
    }

    fun onPlaybackResumed() {
        lastEvalMs = 0L
        if (lastWriteWallMs > 0L && (SystemClock.elapsedRealtime() - lastWriteWallMs) > LIVE_STALE_MS) {
            ringStartCount = writeCount
            flushGeneration++
        }
    }

    internal fun pushSlice(
        playAtMs: Long,
        subBass: Float,
        melody: Float,
        pitch: Float,
        high: Float,
        nowWallMs: Long,
    ) {
        val w = writeCount
        val slot = (w and RING_MASK.toLong()).toInt()
        ringPlayAtMs[slot] = playAtMs
        ringSub[slot] = subBass
        ringMelody[slot] = melody
        ringPitch[slot] = pitch
        ringHigh[slot] = high
        writeCount = w + 1L
        lastWriteWallMs = nowWallMs
    }

    @Synchronized
    fun readSnapshot(
        nowRealtimeMs: Long = SystemClock.elapsedRealtime(),
        isBluetoothOutput: Boolean = false,
    ): OzoneAudioEnergySnapshot {
        val w = writeCount
        val start = ringStartCount
        val lastWrite = lastWriteWallMs
        val isLive = w > start && lastWrite > 0L && (nowRealtimeMs - lastWrite) in 0L..LIVE_STALE_MS

        if (!isLive) {
            lastSnapshot = null
            return OzoneAudioEnergySnapshot(
                bass = 0f,
                melody = 0f,
                overall = 0f,
                isLive = false,
                subBass = 0f,
                bassDrive = 0f,
                bassTransient = 0f,
                kickOnset = 0f,
                kickStrength = 0f,
                kickCounter = kickCounterVal,
                melodyEnergy = 0f,
                melodyPitch = 0.5f,
                highTransient = 0f,
                highCounter = highCounterVal,
                punchRatio = 0f,
                kicksPerSecond = 0f,
                rawSubEnergy = 0f,
            )
        }

        // Return the same coherent frame snapshot to concurrent consumers (e.g. artwork + lyrics)
        // so they never double-advance the filter or fight over output latency delayMs.
        val cached = lastSnapshot
        if (cached != null && lastEvalMs > 0L && (nowRealtimeMs - lastEvalMs) in 0L until MIN_EVAL_STEP_MS) {
            return cached
        }

        val delayMs = if (isBluetoothOutput) 340L else 220L
        val targetMs = nowRealtimeMs - delayMs
        val validCount = (w - start).coerceAtLeast(0L)
        val available = min(validCount, RING_SIZE.toLong()).toInt()
        val oldestIndex = max(start, w - available.toLong())

        // Search backwards for newest slot <= targetMs; anti-stall guarantee picks oldest valid slot.
        var chosenIndex = oldestIndex
        var idx = w - 1L
        while (idx >= oldestIndex) {
            val slot = (idx and RING_MASK.toLong()).toInt()
            if (ringPlayAtMs[slot] <= targetMs) {
                chosenIndex = idx
                break
            }
            idx--
        }

        val slot = (chosenIndex and RING_MASK.toLong()).toInt()
        // Clamp instantaneous RMS to prevent Bluetooth connect/disconnect pops from spiking adaptive peaks.
        val rawSub = ringSub[slot].coerceIn(0f, MAX_INPUT_RMS)
        val rawMel = ringMelody[slot].coerceIn(0f, MAX_INPUT_RMS)
        val rawPitch = ringPitch[slot].coerceIn(0f, 1f)
        val rawHigh = ringHigh[slot].coerceIn(0f, MAX_INPUT_RMS)

        val dtSec =
            if (lastEvalMs > 0L) ((nowRealtimeMs - lastEvalMs).coerceIn(1L, 80L)) / 1000f
            else 0.016f
        lastEvalMs = nowRealtimeMs

        // Un-normalized smoothed absolute sub-bass energy (<140Hz) for calm vs heavy-beat gating.
        smoothRawSub += (rawSub - smoothRawSub) * (1f - exp(-dtSec / 0.180f))

        // Adaptive peak tracker with floor 0.032f (works cleanly on BOTH Solace and Phonk!).
        val peakDecay = exp(-dtSec / 2.4f)
        subPeakTracker = max(rawSub, subPeakTracker * peakDecay).coerceIn(0.032f, 1.0f)
        melPeakTracker = max(rawMel, melPeakTracker * peakDecay).coerceIn(0.032f, 1.0f)
        highPeakTracker = max(rawHigh, highPeakTracker * peakDecay).coerceIn(0.028f, 1.0f)

        val normSub = (rawSub / subPeakTracker).coerceIn(0f, 1f)
        val normMel = (rawMel / melPeakTracker).coerceIn(0f, 1f)
        val normHigh = (rawHigh / highPeakTracker).coerceIn(0f, 1f)

        // Direct 1:1 envelopes.
        val subTau = if (normSub > smoothSub) 0.020f else 0.105f
        val melTau = if (normMel > smoothMel) 0.055f else 0.220f
        smoothSub += (normSub - smoothSub) * (1f - exp(-dtSec / subTau))
        slowNormSub += (normSub - slowNormSub) * (1f - exp(-dtSec / 0.210f))
        smoothMel += (normMel - smoothMel) * (1f - exp(-dtSec / melTau))
        smoothPitch += (rawPitch - smoothPitch) * (1f - exp(-dtSec / 0.090f))
        smoothHigh += (normHigh - smoothHigh) * (1f - exp(-dtSec / (if (normHigh > smoothHigh) 0.018f else 0.090f)))
        slowNormHigh += (normHigh - slowNormHigh) * (1f - exp(-dtSec / 0.140f))

        // Non-linear direct 1:1 bass drive (compresses quiet hum to ~0.04, shoots real hits to 0.80..1.0!).
        val bassDrive = smoothSub.pow(2.2f).coerceIn(0f, 1f)
        val bassTransient = ((normSub - slowNormSub) * 3.2f).coerceIn(0f, 1f)
        val highTransient = ((normHigh - slowNormHigh) * 3.4f).coerceIn(0f, 1f)

        val freshPcmArriving = (nowRealtimeMs - lastWrite) in 0L..FRESH_PCM_MS
        if (playbackPlaying || freshPcmArriving) {
            if (bassTransient > 0.26f && smoothSub > 0.32f && (nowRealtimeMs - lastKickMs) >= 185L) {
                lastKickMs = nowRealtimeMs
                kickCounterVal++
                lastKickStrength = smoothSub.coerceIn(0.45f, 1f)
                kickTimesMs[kickTimeHead] = nowRealtimeMs
                kickTimeHead = (kickTimeHead + 1) % kickTimesMs.size
            }

            if (highTransient > 0.34f && normHigh > 0.26f && (nowRealtimeMs - lastHighMs) >= 130L) {
                lastHighMs = nowRealtimeMs
                highCounterVal++
            }
        }

        var recentKicks = 0
        for (ts in kickTimesMs) {
            if (ts > 0L && (nowRealtimeMs - ts) in 0L..3_000L) recentKicks++
        }
        val kps = recentKicks / 3.0f
        val kickCadence = min(1f, kps / 1.07f) // ~3.2 kicks in 3s -> 1.0
        val bassDominance = (normSub / (normSub + normMel + 0.06f)).coerceIn(0f, 1f)
        val punchTarget = (kickCadence * 0.52f + bassDominance * 0.48f).coerceIn(0f, 1f)
        rollingPunchRatio += (punchTarget - rollingPunchRatio) * (1f - exp(-dtSec / 1.8f))

        val overall = min(1f, smoothSub * 0.50f + smoothMel * 0.35f + smoothHigh * 0.15f)
        val snapshot =
            OzoneAudioEnergySnapshot(
                bass = smoothSub,
                melody = smoothMel,
                overall = overall,
                isLive = true,
                subBass = smoothSub,
                bassDrive = bassDrive,
                bassTransient = bassTransient,
                kickOnset = bassTransient,
                kickStrength = lastKickStrength,
                kickCounter = kickCounterVal,
                melodyEnergy = smoothMel,
                melodyPitch = smoothPitch,
                highTransient = highTransient,
                highCounter = highCounterVal,
                punchRatio = rollingPunchRatio,
                kicksPerSecond = kps,
                rawSubEnergy = smoothRawSub,
            )
        lastSnapshot = snapshot
        return snapshot
    }

    fun reset() {
        flushGeneration++
        ringStartCount = writeCount
        lastEvalMs = 0L
        lastSnapshot = null
        lastKickMs = 0L
        lastHighMs = 0L
        lastKickStrength = 0f
        subPeakTracker = 0.14f
        melPeakTracker = 0.12f
        highPeakTracker = 0.10f
        smoothSub = 0f
        smoothRawSub = 0f
        slowNormSub = 0f
        smoothMel = 0f
        smoothPitch = 0.5f
        smoothHigh = 0f
        slowNormHigh = 0f
        rollingPunchRatio = 0f
        kickTimesMs.fill(0L)
    }
}

/**
 * Strictly non-destructive pass-through Media3 [BaseAudioProcessor] slicing PCM into 16ms
 * wall-clock-timestamped energy frames pushed into [OzoneAudioEnergyBus] with zero allocations.
 */
@UnstableApi
class OzoneEnergyAudioProcessor(
    private val sourceId: Int = 0,
    private val isActiveSource: () -> Boolean = { true },
) : BaseAudioProcessor() {
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private var channelCount: Int = 2
    private var sampleRate: Int = 48_000

    private var subLpAlpha: Float = 0.06f
    private var melHpAlpha: Float = 0.14f
    private var melLpAlpha: Float = 0.65f
    private var hiLpAlpha: Float = 0.68f

    private var subLp1: Float = 0f
    private var subLp2: Float = 0f
    private var melHp: Float = 0f
    private var melLp: Float = 0f
    private var hiLp: Float = 0f
    private var prevMelSample: Float = 0f

    private var sliceTargetFrames: Int = 768
    private var sliceAccumFrames: Int = 0
    private var subSqSum: Double = 0.0
    private var melSqSum: Double = 0.0
    private var hiSqSum: Double = 0.0
    private var zeroCrossings: Int = 0
    private var cursorWallMs: Long = 0L
    private var lastSeenFlushGen: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        val supported =
            enc == C.ENCODING_PCM_16BIT ||
                enc == C.ENCODING_PCM_FLOAT ||
                enc == C.ENCODING_PCM_24BIT ||
                enc == C.ENCODING_PCM_32BIT
        if (!supported || inputAudioFormat.channelCount < 1) {
            return AudioFormat.NOT_SET
        }
        encoding = enc
        channelCount = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)

        sliceTargetFrames = (sampleRate * 0.016).toInt().coerceAtLeast(128)
        val effRate = (sampleRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
        subLpAlpha = onePoleAlpha(140f, effRate).coerceIn(0.015f, 0.35f)
        melHpAlpha = onePoleAlpha(280f, effRate).coerceIn(0.04f, 0.55f)
        melLpAlpha = onePoleAlpha(3_800f, effRate).coerceIn(0.25f, 0.92f)
        hiLpAlpha = onePoleAlpha(4_800f, effRate).coerceIn(0.32f, 0.95f)
        // Reset filter & slice states cleanly on 44.1kHz <-> 48kHz Bluetooth re-configure.
        clearAccumulator()
        cursorWallMs = 0L
        return inputAudioFormat
    }

    override fun isActive(): Boolean = inputAudioFormat != AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val startPos = inputBuffer.position()
        val endPos = inputBuffer.limit()
        val origOrder = inputBuffer.order()
        val bytesPerSample =
            when (encoding) {
                C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
                C.ENCODING_PCM_24BIT -> 3
                else -> 2
            }
        val frameBytes = bytesPerSample * channelCount

        val nowMs = SystemClock.elapsedRealtime()
        val sinkHandling = OzoneAudioEnergyBus.isSinkTapHandling(nowMs)
        val acceptSource =
            if (sinkHandling) {
                false
            } else if (sourceId != 0) {
                OzoneAudioEnergyBus.shouldAcceptSource(sourceId, nowMs)
            } else {
                isActiveSource()
            }

        if (acceptSource && frameBytes > 0 && remaining >= frameBytes) {
            val curFlushGen = OzoneAudioEnergyBus.getFlushGeneration()
            if (curFlushGen != lastSeenFlushGen) {
                lastSeenFlushGen = curFlushGen
                clearAccumulator()
                cursorWallMs = nowMs
            } else if (cursorWallMs == 0L || cursorWallMs < nowMs - 60L || cursorWallMs > nowMs + 450L) {
                cursorWallMs = nowMs
            }

            inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
            val totalFrames = remaining / frameBytes
            val strideBytes = frameBytes * FRAME_STRIDE
            var byteOffset = startPos

            var s1 = subLp1
            var s2 = subLp2
            var mh = melHp
            var ml = melLp
            var hl = hiLp
            var prevMel = prevMelSample

            val aSub = subLpAlpha
            val aMelHp = melHpAlpha
            val aMelLp = melLpAlpha
            val aHi = hiLpAlpha

            var f = 0
            while (f < totalFrames && byteOffset + bytesPerSample <= endPos) {
                val rawMono: Float =
                    when (encoding) {
                        C.ENCODING_PCM_FLOAT -> {
                            val left = inputBuffer.getFloat(byteOffset)
                            val m =
                                if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= endPos) {
                                    (left + inputBuffer.getFloat(byteOffset + bytesPerSample)) * 0.5f
                                } else {
                                    left
                                }
                            if (m.isFinite()) m else 0f
                        }
                        C.ENCODING_PCM_32BIT -> {
                            val left = inputBuffer.getInt(byteOffset).toFloat() * INV_INT_MAX
                            if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= endPos) {
                                val right = inputBuffer.getInt(byteOffset + bytesPerSample).toFloat() * INV_INT_MAX
                                (left + right) * 0.5f
                            } else {
                                left
                            }
                        }
                        C.ENCODING_PCM_24BIT -> {
                            val left = readPcm24Sample(inputBuffer, byteOffset)
                            if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= endPos) {
                                val right = readPcm24Sample(inputBuffer, byteOffset + bytesPerSample)
                                (left + right) * 0.5f
                            } else {
                                left
                            }
                        }
                        else -> {
                            val left = inputBuffer.getShort(byteOffset).toFloat() * INV_SHORT_MAX
                            if (channelCount >= 2 && byteOffset + bytesPerSample * 2 <= endPos) {
                                val right = inputBuffer.getShort(byteOffset + bytesPerSample).toFloat() * INV_SHORT_MAX
                                (left + right) * 0.5f
                            } else {
                                left
                            }
                        }
                    }

                // 2-stage low-pass (<140Hz) for clean sub-bass kick isolation.
                s1 += aSub * (rawMono - s1)
                s2 += aSub * (s1 - s2)
                // Band-pass (280–3800Hz) for melody & zero-crossing pitch.
                mh += aMelHp * (rawMono - mh)
                val melHigh = rawMono - mh
                ml += aMelLp * (melHigh - ml)
                // High-pass (>4800Hz) for hi-hats / snares / vocal chops.
                hl += aHi * (rawMono - hl)
                val hi = rawMono - hl

                subSqSum += (s2 * s2).toDouble()
                melSqSum += (ml * ml).toDouble()
                hiSqSum += (hi * hi).toDouble()
                if ((prevMel < 0f && ml >= 0f) || (prevMel >= 0f && ml < 0f)) {
                    zeroCrossings++
                }
                prevMel = ml

                sliceAccumFrames += FRAME_STRIDE
                if (sliceAccumFrames >= sliceTargetFrames) {
                    val samplesInSlice = max(1, sliceAccumFrames / FRAME_STRIDE).toDouble()
                    val subRms = sqrt(subSqSum / samplesInSlice).toFloat().let { if (it.isFinite()) it else 0f }
                    val melRms = sqrt(melSqSum / samplesInSlice).toFloat().let { if (it.isFinite()) it else 0f }
                    val hiRms = sqrt(hiSqSum / samplesInSlice).toFloat().let { if (it.isFinite()) it else 0f }

                    val effRate = (sampleRate / FRAME_STRIDE.toFloat()).coerceAtLeast(2_000f)
                    val estHz = (zeroCrossings.toFloat() * 0.5f) * (effRate / samplesInSlice.toFloat())
                    val normPitch = ((estHz - 280f) / 3_200f).coerceIn(0f, 1f)

                    OzoneAudioEnergyBus.pushSlice(
                        playAtMs = cursorWallMs,
                        subBass = subRms,
                        melody = melRms,
                        pitch = normPitch,
                        high = hiRms,
                        nowWallMs = nowMs,
                    )
                    cursorWallMs += 16L
                    sliceAccumFrames = 0
                    subSqSum = 0.0
                    melSqSum = 0.0
                    hiSqSum = 0.0
                    zeroCrossings = 0
                }

                f += FRAME_STRIDE
                byteOffset += strideBytes
            }

            subLp1 = s1
            subLp2 = s2
            melHp = mh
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
        melHp = 0f
        melLp = 0f
        hiLp = 0f
        prevMelSample = 0f
        sliceAccumFrames = 0
        subSqSum = 0.0
        melSqSum = 0.0
        hiSqSum = 0.0
        zeroCrossings = 0
    }

    override fun onFlush() {
        clearAccumulator()
        cursorWallMs = 0L
        if (isActiveSource()) {
            OzoneAudioEnergyBus.onFlush()
        }
    }

    override fun onReset() {
        clearAccumulator()
        cursorWallMs = 0L
        if (isActiveSource()) {
            OzoneAudioEnergyBus.reset()
        }
    }

    private companion object {
        const val FRAME_STRIDE = 4
        const val INV_SHORT_MAX = 1f / 32768f
        const val INV_24BIT_MAX = 1f / 8_388_608f
        const val INV_INT_MAX = 1f / 2_147_483_648f

        fun readPcm24Sample(buf: ByteBuffer, offset: Int): Float {
            val v =
                (buf.get(offset).toInt() and 0xFF) or
                    ((buf.get(offset + 1).toInt() and 0xFF) shl 8) or
                    (buf.get(offset + 2).toInt() shl 16)
            return v.toFloat() * INV_24BIT_MAX
        }

        fun onePoleAlpha(cutoffHz: Float, effectiveSampleRate: Float): Float {
            val omega = (2.0 * PI * cutoffHz / effectiveSampleRate.toDouble()).toFloat()
            return omega / (1f + omega)
        }
    }
}
