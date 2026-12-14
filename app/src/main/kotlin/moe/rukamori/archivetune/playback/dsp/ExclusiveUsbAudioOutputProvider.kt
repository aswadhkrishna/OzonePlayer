/*
 * Ozone Player (2026) | Exclusive USB Audio Output Provider
 * Adapted for OzonePlayer from OpenTune's ExclusiveUsbOutputProvider
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToLong

/**
 * Intercepts Media3's [AudioOutput] creation right before the underlying Android
 * [android.media.AudioTrack] opens so [BitPerfectUsbController] can negotiate a
 * bit-perfect USB DAC mixer format matching the track's sample rate and depth.
 *
 * When the DAC selects 24-bit or 32-bit integer PCM while the pipeline carries
 * 32-bit float (or 16-bit), [ConvertingAudioOutput] packs each word losslessly
 * via [PcmWords].
 */
@OptIn(UnstableApi::class)
class ExclusiveUsbAudioOutputProvider(
    delegate: AudioOutputProvider,
) : ForwardingAudioOutputProvider(delegate) {

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val carrier = config.encoding
        if (
            config.isOffload ||
            config.isTunneling ||
            carrier !in CARRIERS ||
            !BitPerfectUsbController.wanted ||
            BitPerfectUsbController.suspendedForDualPlay
        ) {
            PipelineTelemetry.updateHardwareMixer(
                encoding = carrier,
                sampleRate = config.sampleRate,
                bitPerfectVerified = false,
            )
            return super.getAudioOutput(config)
        }

        val channels = Integer.bitCount(config.channelMask)
        val target = BitPerfectUsbController.prepare(config.sampleRate, channels)
        if (target == null) {
            PipelineTelemetry.updateHardwareMixer(
                encoding = carrier,
                sampleRate = config.sampleRate,
                bitPerfectVerified = false,
            )
            return super.getAudioOutput(config)
        }

        PipelineTelemetry.updateHardwareMixer(
            encoding = target,
            sampleRate = config.sampleRate,
            bitPerfectVerified = true,
        )

        if (target == carrier) {
            return super.getAudioOutput(config)
        }

        val opened = config.buildUpon()
            .setEncoding(target)
            .setBufferSize((config.bufferSize.toLong() * bytes(target) / bytes(carrier)).toInt())
            .build()
        return ConvertingAudioOutput(super.getAudioOutput(opened), carrier, target, channels)
    }

    companion object {
        private val CARRIERS = setOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)

        internal fun bytes(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
    }
}

@OptIn(UnstableApi::class)
internal class ConvertingAudioOutput(
    private val delegate: AudioOutput,
    private val carrier: Int,
    private val target: Int,
    private val channels: Int,
) : ForwardingAudioOutput(delegate) {

    private var pending: ByteBuffer? = null
    private var scratch: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.LITTLE_ENDIAN)

    override fun write(
        buffer: ByteBuffer,
        encodedAccessUnitCount: Int,
        presentationTimeUs: Long,
    ): Boolean {
        pending?.let { p ->
            delegate.write(p, encodedAccessUnitCount, presentationTimeUs)
            if (p.hasRemaining()) return false
            pending = null
        }
        if (!buffer.hasRemaining()) return true
        val made = convert(buffer)
        delegate.write(made, encodedAccessUnitCount, presentationTimeUs)
        if (made.hasRemaining()) {
            pending = made
            return false
        }
        return true
    }

    override fun flush() {
        pending = null
        super.flush()
    }

    override fun release() {
        pending = null
        super.release()
    }

    private fun convert(input: ByteBuffer): ByteBuffer {
        val needed = PcmWords.size(input.remaining(), carrier, target, channels)
        if (scratch.capacity() < needed) {
            scratch = ByteBuffer.allocateDirect(needed).order(ByteOrder.LITTLE_ENDIAN)
        }
        val dst = scratch.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        dst.clear()
        return PcmWords.rewrite(input, carrier, target, channels, dst)
    }
}

/**
 * Lossless integer/float PCM word packer: 16-bit expands into 24/32-bit by
 * zero-padding LSBs, and IEEE-754 32-bit float (24-bit mantissa) recovers
 * original 24-bit integer values bit-for-bit.
 */
internal object PcmWords {

    fun size(inputBytes: Int, carrier: Int, target: Int, channels: Int): Int {
        val inFrameBytes = ExclusiveUsbAudioOutputProvider.bytes(carrier) * channels
        if (inFrameBytes <= 0) return 0
        return (inputBytes / inFrameBytes) * channels * ExclusiveUsbAudioOutputProvider.bytes(target)
    }

    fun rewrite(
        input: ByteBuffer,
        carrier: Int,
        target: Int,
        channels: Int,
        into: ByteBuffer,
    ): ByteBuffer {
        val src = input.order(ByteOrder.nativeOrder())
        val out = into.order(ByteOrder.LITTLE_ENDIAN)
        val inFrameBytes = ExclusiveUsbAudioOutputProvider.bytes(carrier) * channels
        if (inFrameBytes <= 0) {
            out.flip()
            return out
        }
        val samples = (src.remaining() / inFrameBytes) * channels
        repeat(samples) {
            if (carrier == C.ENCODING_PCM_16BIT) {
                val s = src.getShort().toInt()
                when (target) {
                    C.ENCODING_PCM_24BIT -> put24(out, s shl 8)
                    C.ENCODING_PCM_32BIT -> out.putInt(s shl 16)
                    else -> out.putFloat(s / 32768f)
                }
            } else {
                val f = src.getFloat()
                when (target) {
                    C.ENCODING_PCM_24BIT ->
                        put24(out, (f * 8_388_608.0).roundToLong().coerceIn(-8_388_608L, 8_388_607L).toInt())
                    C.ENCODING_PCM_32BIT ->
                        out.putInt((f * 2_147_483_648.0).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt())
                    else ->
                        out.putShort((f * 32_768.0).roundToLong().coerceIn(-32_768L, 32_767L).toInt().toShort())
                }
            }
        }
        input.position(input.limit())
        out.flip()
        return out
    }

    private fun put24(out: ByteBuffer, v: Int) {
        out.put(v.toByte())
        out.put((v shr 8).toByte())
        out.put((v shr 16).toByte())
    }
}
