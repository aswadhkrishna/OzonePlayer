/*
 * Ozone Player (2026) | Dual Play — Channel Split Audio Processor
 * GNU General Public License v3.0
 */
package moe.rukamori.archivetune.playback.dualplay

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs

/**
 * One instance per ExoPlayer audio sink. NEVER share between two sinks.
 *
 * [assignedSide] identifies which Player this processor belongs to:
 *   [ProcessorSide.LEFT]  → Player A: reads [DualPlayChannelState.modeA]
 *   [ProcessorSide.RIGHT] → Player B: reads [DualPlayChannelState.modeB]
 *
 * [EarMode] controls per-processor routing:
 *   LEFT_ONLY  → L = mono-mix, R = 0 (silence)
 *   RIGHT_ONLY → L = 0 (silence), R = mono-mix
 *   STEREO     → passthrough (or duplicate mono to both channels)
 *
 * Always stays active in Media3's AudioProcessingPipeline for supported PCM
 * encodings (16-bit, 24-bit, 32-bit, and 32-bit float) so toggling Dual Play ON
 * mid-playback splits the very next buffer with zero reconfigure bypass.
 *
 * Output format is ALWAYS stereo (2 channels) for supported PCM encodings,
 * guaranteeing clean channel separation even for mono (1-ch) or multichannel (>2-ch) sources.
 *
 * Mode changes are instant and dynamic (no seek/re-prepare needed).
 */
@UnstableApi
class ChannelSplitProcessor(
    private val assignedSide: ProcessorSide,
) : BaseAudioProcessor() {

    private var encoding = C.ENCODING_PCM_16BIT
    private var inputChannels = 2
    private var sampleRateHz = 0
    private var lastLoggedMode: EarMode? = null
    private var lastRmsLogTime = 0L
    private var lastAuditLogTimeMs = 0L
    private var hasLoggedAudit = false
    private var sumSqLeft = 0.0
    private var sumSqRight = 0.0
    private var sampleCount = 0L

    // ── BaseAudioProcessor ────────────────────────────────────────────────────

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        val ch = inputAudioFormat.channelCount
        val sr = inputAudioFormat.sampleRate

        // Support any channel count >= 1 across 16-bit, 24-bit, 32-bit, and float PCM.
        // Preserves native encoding (bit-exact passthrough when Dual Play is OFF) while
        // always outputting 2-channel stereo so channel isolation cannot be bypassed.
        val supported = (
            enc == C.ENCODING_PCM_16BIT ||
                enc == C.ENCODING_PCM_FLOAT ||
                enc == C.ENCODING_PCM_24BIT ||
                enc == C.ENCODING_PCM_32BIT
            ) && ch >= 1 && sr > 0
        val currentMode = resolveEarMode()

        return if (supported) {
            encoding = enc
            inputChannels = ch
            sampleRateHz = sr
            DualPlayChannelState.unsupportedFormatDescription = null
            val encName = encodingLabel(enc)
            Timber.tag(TAG).i(
                "ChannelSplitProcessor[%s]: onConfigure configured: encoding=%s ($enc), inputChannels=%d -> outputChannels=2, sampleRate=%d, mode=%s",
                assignedSide, encName, ch, sr, currentMode,
            )
            AudioFormat(sr, 2, enc)
        } else {
            val desc = "encoding=$enc channelCount=$ch sampleRate=$sr (assignedSide=$assignedSide, mode=$currentMode)"
            Timber.tag(TAG).w(
                "ChannelSplitProcessor[%s]: unsupported format %s — bypassed",
                assignedSide, desc,
            )
            DualPlayChannelState.unsupportedFormatDescription = desc
            AudioFormat.NOT_SET
        }
    }

    // Keep processor registered in DefaultAudioSink's activeAudioProcessors for any valid
    // configured format so mid-playback Dual Play toggles never silently bypass splitting.
    override fun isActive(): Boolean = inputAudioFormat != AudioFormat.NOT_SET

    override fun onFlush() {
        val currentMode = resolveEarMode()
        sumSqLeft = 0.0
        sumSqRight = 0.0
        sampleCount = 0L
        hasLoggedAudit = false
        Timber.tag(TAG).d("ChannelSplitProcessor[%s]: onFlush called, activeMode=%s", assignedSide, currentMode)
    }

    override fun onReset() {
        sumSqLeft = 0.0
        sumSqRight = 0.0
        sampleCount = 0L
        lastAuditLogTimeMs = 0L
        hasLoggedAudit = false
        lastLoggedMode = null
        inputChannels = 2
        sampleRateHz = 0
        encoding = C.ENCODING_PCM_16BIT
        Timber.tag(TAG).d("ChannelSplitProcessor[%s]: onReset called", assignedSide)
    }

    override fun queueInput(input: ByteBuffer) {
        val n = input.remaining()
        if (n == 0) return

        val masterMode = DualPlayChannelState.mode
        val earMode = resolveEarMode(masterMode)

        if (earMode != lastLoggedMode) {
            lastLoggedMode = earMode
            Timber.tag(TAG).i(
                "ChannelSplitProcessor[%s]: earMode changed to %s (encoding=%d, inputChannels=%d)",
                assignedSide, earMode, encoding, inputChannels,
            )
        }

        val out = when (encoding) {
            C.ENCODING_PCM_16BIT -> processShort(input, earMode)
            C.ENCODING_PCM_FLOAT -> processFloat(input, earMode)
            C.ENCODING_PCM_24BIT -> processPcm24(input, earMode)
            C.ENCODING_PCM_32BIT -> processPcm32(input, earMode)
            else -> passThrough(input)
        }

        if (masterMode != ChannelMode.OFF && out != null) {
            maybeLogAudit(out, earMode)
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun resolveEarMode(masterMode: ChannelMode = DualPlayChannelState.mode): EarMode {
        if (masterMode == ChannelMode.OFF) return EarMode.STEREO
        val base = when (assignedSide) {
            ProcessorSide.LEFT -> DualPlayChannelState.modeA
            ProcessorSide.RIGHT -> DualPlayChannelState.modeB
        }
        return if (masterMode == ChannelMode.SWAPPED) {
            when (base) {
                EarMode.LEFT_ONLY -> EarMode.RIGHT_ONLY
                EarMode.RIGHT_ONLY -> EarMode.LEFT_ONLY
                EarMode.STEREO -> EarMode.STEREO
            }
        } else {
            base
        }
    }

    private fun passThrough(input: ByteBuffer): ByteBuffer? {
        val n = input.remaining()
        if (n == 0) return null
        val out = replaceOutputBuffer(n)
        out.order(ByteOrder.nativeOrder())
        if (input !== out) out.put(input)
        out.flip()
        return out
    }

    /**
     * Process 16-bit PCM input of [inputChannels] channels and output 2-channel stereo.
     * Muted channel is guaranteed absolute digital silence (0).
     */
    private fun processShort(input: ByteBuffer, earMode: EarMode): ByteBuffer? {
        val bytesPerFrame = inputChannels * 2
        val frames = input.remaining() / bytesPerFrame
        if (frames == 0) return null

        // Fast-path: stereo input and STEREO earMode -> direct copy
        if (inputChannels == 2 && earMode == EarMode.STEREO) {
            return passThrough(input)
        }

        val out = replaceOutputBuffer(frames * 4)
        out.order(ByteOrder.nativeOrder())
        val isDebug = moe.rukamori.archivetune.BuildConfig.DEBUG
        val origOrder = input.order()
        input.order(ByteOrder.nativeOrder())
        try {
            when (inputChannels) {
                1 -> {
                    for (i in 0 until frames) {
                        val sample = input.short
                        val outL: Short
                        val outR: Short
                        when (earMode) {
                            EarMode.LEFT_ONLY -> { outL = sample; outR = 0 }
                            EarMode.RIGHT_ONLY -> { outL = 0; outR = sample }
                            EarMode.STEREO -> { outL = sample; outR = sample }
                        }
                        out.putShort(outL)
                        out.putShort(outR)

                        if (isDebug) {
                            accumulateRms(outL.toDouble() / 32768.0, outR.toDouble() / 32768.0)
                        }
                    }
                }
                2 -> {
                    for (i in 0 until frames) {
                        val l = input.short
                        val r = input.short
                        val outL: Short
                        val outR: Short
                        when (earMode) {
                            EarMode.LEFT_ONLY -> {
                                val mono = ((l.toInt() + r.toInt()) / 2).toShort()
                                outL = mono
                                outR = 0
                            }
                            EarMode.RIGHT_ONLY -> {
                                val mono = ((l.toInt() + r.toInt()) / 2).toShort()
                                outL = 0
                                outR = mono
                            }
                            EarMode.STEREO -> {
                                outL = l
                                outR = r
                            }
                        }
                        out.putShort(outL)
                        out.putShort(outR)

                        if (isDebug) {
                            accumulateRms(outL.toDouble() / 32768.0, outR.toDouble() / 32768.0)
                        }
                    }
                }
                else -> {
                    for (i in 0 until frames) {
                        var sum = 0
                        for (ch in 0 until inputChannels) {
                            sum += input.short.toInt()
                        }
                        val mono = (sum / inputChannels).coerceIn(-32768, 32767).toShort()
                        val outL: Short
                        val outR: Short
                        when (earMode) {
                            EarMode.LEFT_ONLY -> { outL = mono; outR = 0 }
                            EarMode.RIGHT_ONLY -> { outL = 0; outR = mono }
                            EarMode.STEREO -> { outL = mono; outR = mono }
                        }
                        out.putShort(outL)
                        out.putShort(outR)

                        if (isDebug) {
                            accumulateRms(outL.toDouble() / 32768.0, outR.toDouble() / 32768.0)
                        }
                    }
                }
            }
        } finally {
            input.order(origOrder)
        }
        out.flip()

        if (isDebug) {
            maybeLogRms("PCM_16BIT", earMode)
        }
        return out
    }

    /**
     * Process 32-bit float PCM input of [inputChannels] channels and output 2-channel stereo.
     * Muted channel is guaranteed absolute digital silence (0.0f).
     */
    private fun processFloat(input: ByteBuffer, earMode: EarMode): ByteBuffer? {
        val bytesPerFrame = inputChannels * 4
        val frames = input.remaining() / bytesPerFrame
        if (frames == 0) return null

        // Fast-path: stereo input and STEREO earMode -> direct copy
        if (inputChannels == 2 && earMode == EarMode.STEREO) {
            return passThrough(input)
        }

        val out = replaceOutputBuffer(frames * 8)
        out.order(ByteOrder.nativeOrder())
        val isDebug = moe.rukamori.archivetune.BuildConfig.DEBUG
        val origOrder = input.order()
        input.order(ByteOrder.nativeOrder())
        try {
            when (inputChannels) {
                1 -> {
                    for (i in 0 until frames) {
                        val sample = input.float
                        val outL: Float
                        val outR: Float
                        when (earMode) {
                            EarMode.LEFT_ONLY -> { outL = sample; outR = 0f }
                            EarMode.RIGHT_ONLY -> { outL = 0f; outR = sample }
                            EarMode.STEREO -> { outL = sample; outR = sample }
                        }
                        out.putFloat(outL)
                        out.putFloat(outR)

                        if (isDebug) {
                            accumulateRms(outL.toDouble(), outR.toDouble())
                        }
                    }
                }
                2 -> {
                    for (i in 0 until frames) {
                        val l = input.float
                        val r = input.float
                        val outL: Float
                        val outR: Float
                        when (earMode) {
                            EarMode.LEFT_ONLY -> {
                                val mono = (l + r) * 0.5f
                                outL = mono
                                outR = 0f
                            }
                            EarMode.RIGHT_ONLY -> {
                                val mono = (l + r) * 0.5f
                                outL = 0f
                                outR = mono
                            }
                            EarMode.STEREO -> {
                                outL = l
                                outR = r
                            }
                        }
                        out.putFloat(outL)
                        out.putFloat(outR)

                        if (isDebug) {
                            accumulateRms(outL.toDouble(), outR.toDouble())
                        }
                    }
                }
                else -> {
                    for (i in 0 until frames) {
                        var sum = 0f
                        for (ch in 0 until inputChannels) {
                            sum += input.float
                        }
                        val mono = (sum / inputChannels).coerceIn(-1f, 1f)
                        val outL: Float
                        val outR: Float
                        when (earMode) {
                            EarMode.LEFT_ONLY -> { outL = mono; outR = 0f }
                            EarMode.RIGHT_ONLY -> { outL = 0f; outR = mono }
                            EarMode.STEREO -> { outL = mono; outR = mono }
                        }
                        out.putFloat(outL)
                        out.putFloat(outR)

                        if (isDebug) {
                            accumulateRms(outL.toDouble(), outR.toDouble())
                        }
                    }
                }
            }
        } finally {
            input.order(origOrder)
        }
        out.flip()

        if (isDebug) {
            maybeLogRms("PCM_FLOAT", earMode)
        }
        return out
    }

    /**
     * Process 24-bit packed little-endian PCM input and output 2-channel stereo 24-bit PCM.
     * Muted channel is guaranteed absolute digital silence (0x00, 0x00, 0x00).
     */
    private fun processPcm24(input: ByteBuffer, earMode: EarMode): ByteBuffer? {
        val bytesPerFrame = inputChannels * 3
        val frames = input.remaining() / bytesPerFrame
        if (frames == 0) return null

        if (inputChannels == 2 && earMode == EarMode.STEREO) {
            return passThrough(input)
        }

        val out = replaceOutputBuffer(frames * 6)
        out.order(ByteOrder.nativeOrder())
        val isDebug = moe.rukamori.archivetune.BuildConfig.DEBUG

        when (inputChannels) {
            1 -> {
                for (i in 0 until frames) {
                    val sample = readPcm24(input)
                    val outL: Int
                    val outR: Int
                    when (earMode) {
                        EarMode.LEFT_ONLY -> { outL = sample; outR = 0 }
                        EarMode.RIGHT_ONLY -> { outL = 0; outR = sample }
                        EarMode.STEREO -> { outL = sample; outR = sample }
                    }
                    writePcm24(out, outL)
                    writePcm24(out, outR)
                    if (isDebug) {
                        accumulateRms(outL.toDouble() / PCM_24BIT_SCALE, outR.toDouble() / PCM_24BIT_SCALE)
                    }
                }
            }
            2 -> {
                for (i in 0 until frames) {
                    val l = readPcm24(input)
                    val r = readPcm24(input)
                    val outL: Int
                    val outR: Int
                    when (earMode) {
                        EarMode.LEFT_ONLY -> {
                            outL = ((l.toLong() + r.toLong()) / 2L).toInt()
                            outR = 0
                        }
                        EarMode.RIGHT_ONLY -> {
                            outL = 0
                            outR = ((l.toLong() + r.toLong()) / 2L).toInt()
                        }
                        EarMode.STEREO -> {
                            outL = l
                            outR = r
                        }
                    }
                    writePcm24(out, outL)
                    writePcm24(out, outR)
                    if (isDebug) {
                        accumulateRms(outL.toDouble() / PCM_24BIT_SCALE, outR.toDouble() / PCM_24BIT_SCALE)
                    }
                }
            }
            else -> {
                for (i in 0 until frames) {
                    var sum = 0L
                    for (ch in 0 until inputChannels) {
                        sum += readPcm24(input).toLong()
                    }
                    val mono = (sum / inputChannels.toLong()).coerceIn(-8_388_608L, 8_388_607L).toInt()
                    val outL: Int
                    val outR: Int
                    when (earMode) {
                        EarMode.LEFT_ONLY -> { outL = mono; outR = 0 }
                        EarMode.RIGHT_ONLY -> { outL = 0; outR = mono }
                        EarMode.STEREO -> { outL = mono; outR = mono }
                    }
                    writePcm24(out, outL)
                    writePcm24(out, outR)
                    if (isDebug) {
                        accumulateRms(outL.toDouble() / PCM_24BIT_SCALE, outR.toDouble() / PCM_24BIT_SCALE)
                    }
                }
            }
        }
        out.flip()

        if (isDebug) {
            maybeLogRms("PCM_24BIT", earMode)
        }
        return out
    }

    /**
     * Process 32-bit integer PCM input and output 2-channel stereo 32-bit integer PCM.
     * Muted channel is guaranteed absolute digital silence (0).
     */
    private fun processPcm32(input: ByteBuffer, earMode: EarMode): ByteBuffer? {
        val bytesPerFrame = inputChannels * 4
        val frames = input.remaining() / bytesPerFrame
        if (frames == 0) return null

        if (inputChannels == 2 && earMode == EarMode.STEREO) {
            return passThrough(input)
        }

        val out = replaceOutputBuffer(frames * 8)
        out.order(ByteOrder.nativeOrder())
        val isDebug = moe.rukamori.archivetune.BuildConfig.DEBUG
        val origOrder = input.order()
        input.order(ByteOrder.nativeOrder())
        try {
            when (inputChannels) {
                1 -> {
                    for (i in 0 until frames) {
                        val sample = input.int
                        val outL: Int
                        val outR: Int
                        when (earMode) {
                            EarMode.LEFT_ONLY -> { outL = sample; outR = 0 }
                            EarMode.RIGHT_ONLY -> { outL = 0; outR = sample }
                            EarMode.STEREO -> { outL = sample; outR = sample }
                        }
                        out.putInt(outL)
                        out.putInt(outR)
                        if (isDebug) {
                            accumulateRms(outL.toDouble() / PCM_32BIT_SCALE, outR.toDouble() / PCM_32BIT_SCALE)
                        }
                    }
                }
                2 -> {
                    for (i in 0 until frames) {
                        val l = input.int
                        val r = input.int
                        val outL: Int
                        val outR: Int
                        when (earMode) {
                            EarMode.LEFT_ONLY -> {
                                outL = ((l.toLong() + r.toLong()) / 2L).toInt()
                                outR = 0
                            }
                            EarMode.RIGHT_ONLY -> {
                                outL = 0
                                outR = ((l.toLong() + r.toLong()) / 2L).toInt()
                            }
                            EarMode.STEREO -> {
                                outL = l
                                outR = r
                            }
                        }
                        out.putInt(outL)
                        out.putInt(outR)
                        if (isDebug) {
                            accumulateRms(outL.toDouble() / PCM_32BIT_SCALE, outR.toDouble() / PCM_32BIT_SCALE)
                        }
                    }
                }
                else -> {
                    for (i in 0 until frames) {
                        var sum = 0L
                        for (ch in 0 until inputChannels) {
                            sum += input.int.toLong()
                        }
                        val mono = (sum / inputChannels.toLong()).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                        val outL: Int
                        val outR: Int
                        when (earMode) {
                            EarMode.LEFT_ONLY -> { outL = mono; outR = 0 }
                            EarMode.RIGHT_ONLY -> { outL = 0; outR = mono }
                            EarMode.STEREO -> { outL = mono; outR = mono }
                        }
                        out.putInt(outL)
                        out.putInt(outR)
                        if (isDebug) {
                            accumulateRms(outL.toDouble() / PCM_32BIT_SCALE, outR.toDouble() / PCM_32BIT_SCALE)
                        }
                    }
                }
            }
        } finally {
            input.order(origOrder)
        }
        out.flip()

        if (isDebug) {
            maybeLogRms("PCM_32BIT", earMode)
        }
        return out
    }

    private fun readPcm24(buf: ByteBuffer): Int {
        val b0 = buf.get().toInt() and 0xFF
        val b1 = buf.get().toInt() and 0xFF
        val b2 = buf.get().toInt()
        return b0 or (b1 shl 8) or (b2 shl 16)
    }

    private fun readPcm24Abs(buf: ByteBuffer, offset: Int): Int {
        val b0 = buf.get(offset).toInt() and 0xFF
        val b1 = buf.get(offset + 1).toInt() and 0xFF
        val b2 = buf.get(offset + 2).toInt()
        return b0 or (b1 shl 8) or (b2 shl 16)
    }

    private fun writePcm24(buf: ByteBuffer, value: Int) {
        buf.put((value and 0xFF).toByte())
        buf.put(((value shr 8) and 0xFF).toByte())
        buf.put(((value shr 16) and 0xFF).toByte())
    }

    /**
     * Zero-allocation release-safe isolation telemetry (throttled to once every 3s while active).
     * Scans the post-split stereo output buffer via absolute indices so buffer position is untouched.
     */
    private fun maybeLogAudit(out: ByteBuffer, effectiveMode: EarMode) {
        val nowMs = System.nanoTime() / 1_000_000L
        if (hasLoggedAudit && (nowMs - lastAuditLogTimeMs) < AUDIT_LOG_INTERVAL_MS) return
        hasLoggedAudit = true
        lastAuditLogTimeMs = nowMs

        val start = out.position()
        val end = out.limit()
        var peakL = 0f
        var peakR = 0f
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                var off = start
                while (off + 4 <= end) {
                    val l = abs(out.getShort(off).toInt() / 32768f)
                    val r = abs(out.getShort(off + 2).toInt() / 32768f)
                    if (l > peakL) peakL = l
                    if (r > peakR) peakR = r
                    off += 4
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                var off = start
                while (off + 8 <= end) {
                    val l = abs(out.getFloat(off))
                    val r = abs(out.getFloat(off + 4))
                    if (l.isFinite() && l > peakL) peakL = l
                    if (r.isFinite() && r > peakR) peakR = r
                    off += 8
                }
            }
            C.ENCODING_PCM_24BIT -> {
                var off = start
                while (off + 6 <= end) {
                    val l = abs((readPcm24Abs(out, off).toDouble() / PCM_24BIT_SCALE).toFloat())
                    val r = abs((readPcm24Abs(out, off + 3).toDouble() / PCM_24BIT_SCALE).toFloat())
                    if (l > peakL) peakL = l
                    if (r > peakR) peakR = r
                    off += 6
                }
            }
            C.ENCODING_PCM_32BIT -> {
                var off = start
                while (off + 8 <= end) {
                    val l = abs((out.getInt(off).toDouble() / PCM_32BIT_SCALE).toFloat())
                    val r = abs((out.getInt(off + 4).toDouble() / PCM_32BIT_SCALE).toFloat())
                    if (l > peakL) peakL = l
                    if (r > peakR) peakR = r
                    off += 8
                }
            }
        }

        val deckTag = if (assignedSide == ProcessorSide.LEFT) "A" else "B"
        val peakLStr = String.format(Locale.US, "%.6f", peakL)
        val peakRStr = String.format(Locale.US, "%.6f", peakR)
        safeLogAudit(
            "deck=$deckTag mode=$effectiveMode fmt=$encoding ch=$inputChannels sr=$sampleRateHz peakL=$peakLStr peakR=$peakRStr",
        )
    }

    private fun encodingLabel(enc: Int): String = when (enc) {
        C.ENCODING_PCM_16BIT -> "PCM_16BIT"
        C.ENCODING_PCM_FLOAT -> "PCM_FLOAT"
        C.ENCODING_PCM_24BIT -> "PCM_24BIT"
        C.ENCODING_PCM_32BIT -> "PCM_32BIT"
        else -> "UNKNOWN($enc)"
    }

    private fun safeLogAudit(message: String) {
        try {
            Log.i(AUDIT_TAG, message)
        } catch (_: RuntimeException) {
            // Ignored in pure JVM unit tests where android.util.Log is not mocked.
        }
    }

    private fun accumulateRms(normL: Double, normR: Double) {
        sumSqLeft += normL * normL
        sumSqRight += normR * normR
        sampleCount++
    }

    private fun maybeLogRms(encName: String, mode: EarMode) {
        val now = System.nanoTime() / 1_000_000L
        if (now - lastRmsLogTime >= 1000L && sampleCount > 0L) {
            val lRms = kotlin.math.sqrt(sumSqLeft / sampleCount)
            val rRms = kotlin.math.sqrt(sumSqRight / sampleCount)
            Timber.tag(TAG).d(
                "RMS_MEASURE[%s]: mode=%s, encoding=%s, L_RMS=%.6f, R_RMS=%.6f (frames=%d)",
                assignedSide, mode, encName, lRms, rRms, sampleCount,
            )
            sumSqLeft = 0.0
            sumSqRight = 0.0
            sampleCount = 0L
            lastRmsLogTime = now
        }
    }

    companion object {
        private const val TAG = "ChannelSplitProcessor"
        internal const val AUDIT_TAG = "DualPlayAudit"
        private const val AUDIT_LOG_INTERVAL_MS = 3_000L
        private const val PCM_24BIT_SCALE = 8_388_608.0
        private const val PCM_32BIT_SCALE = 2_147_483_648.0
    }
}
