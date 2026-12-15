/*
 * Ozone Player (2026) | Final TPDF Dither16 Output Quantizer Processor
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.processor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import moe.rukamori.archivetune.playback.dsp.BitPerfectUsbController
import moe.rukamori.archivetune.playback.dsp.Dither16
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Runs at the tail of the AudioProcessor chain (after AutoEq, Enhance, Spatial,
 * DjFilter, ChannelSplit, and SoftwareGain).
 *
 * When the upstream pipeline operates in 32-bit float (`C.ENCODING_PCM_FLOAT`):
 * - If [shouldOutputFloat] is true (user enabled 32-bit float output or a
 *   bit-perfect USB DAC needs >16-bit transport), float samples pass untouched.
 * - Otherwise, quantizes 32-bit float down to 16-bit PCM once at the end via
 *   [Dither16] TPDF + error-feedback noise shaping. Digital silence (`0f`)
 *   produces exact `0` so Dual Play ear isolation remains absolute.
 */
@UnstableApi
class Dither16OutputProcessor(
    private val isPrimaryDeck: Boolean = true,
    private val shouldOutputFloat: () -> Boolean = {
        BitPerfectUsbController.floatOutputWanted ||
            (isPrimaryDeck && BitPerfectUsbController.shouldCarryHiResFloat(BitPerfectUsbController.sourceEncoding))
    },
) : BaseAudioProcessor() {

    private var quantizeTo16Bit: Boolean = false
    private var channels: Int = 2
    private var dither: Dither16 = Dither16(2)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        val ch = inputAudioFormat.channelCount
        val sr = inputAudioFormat.sampleRate
        if (ch < 1 || sr < 8000) return AudioFormat.NOT_SET

        channels = ch
        dither = Dither16(ch)

        return when (enc) {
            C.ENCODING_PCM_16BIT -> {
                quantizeTo16Bit = false
                inputAudioFormat
            }
            C.ENCODING_PCM_FLOAT -> {
                quantizeTo16Bit = !shouldOutputFloat()
                if (quantizeTo16Bit) {
                    AudioFormat(sr, ch, C.ENCODING_PCM_16BIT)
                } else {
                    inputAudioFormat
                }
            }
            else -> AudioFormat.NOT_SET
        }
    }

    override fun onFlush() {
        dither.reset()
    }

    override fun onReset() {
        dither.reset()
        quantizeTo16Bit = false
        channels = 2
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!quantizeTo16Bit) {
            val out = replaceOutputBuffer(remaining)
            out.order(ByteOrder.nativeOrder())
            out.put(inputBuffer)
            out.flip()
            return
        }

        val floatCount = remaining / 4
        if (floatCount == 0) return
        val out = replaceOutputBuffer(floatCount * 2)
        out.order(ByteOrder.nativeOrder())

        val chCount = channels
        var ch = 0
        for (i in 0 until floatCount) {
            if (ch == 0) dither.nextFrame()
            val sample = inputBuffer.float.coerceIn(-1f, 1f)
            out.putShort(dither.encode(sample, ch))
            ch = if (ch + 1 >= chCount) 0 else ch + 1
        }
        out.flip()
    }
}
