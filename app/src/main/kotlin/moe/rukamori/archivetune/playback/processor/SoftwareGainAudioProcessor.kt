/*
 * Ozone Player (2026) | Bit-Perfect USB Software Volume Processor
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.processor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Applies perceptual software volume gain when Android 14+ bit-perfect USB DAC
 * mode bypasses the system mixer's volume stage.
 *
 * Strictly zero-op (1.0f passthrough) when Dual Play is active or on non-primary
 * decks so Dual Play retains exclusive control of per-deck gain.
 */
@UnstableApi
class SoftwareGainAudioProcessor(
    private val isPrimaryDeck: Boolean = true,
) : BaseAudioProcessor() {

    companion object {
        @Volatile
        var sharedGainLinear: Float = 1.0f
    }

    private var encoding: Int = C.ENCODING_PCM_16BIT

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || inputAudioFormat.channelCount < 1) {
            return AudioFormat.NOT_SET
        }
        encoding = enc
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val gain = if (!isPrimaryDeck || DualPlayChannelState.mode != ChannelMode.OFF) {
            1.0f
        } else {
            sharedGainLinear
        }

        val out = replaceOutputBuffer(remaining)
        out.order(ByteOrder.nativeOrder())

        if (gain >= 0.999f) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (gain <= 0.00001f) {
            val bytes = ByteArray(remaining)
            inputBuffer.position(inputBuffer.limit())
            out.put(bytes)
            out.flip()
            return
        }

        if (encoding == C.ENCODING_PCM_FLOAT) {
            val count = remaining / 4
            for (i in 0 until count) {
                out.putFloat((inputBuffer.float * gain).coerceIn(-1f, 1f))
            }
        } else {
            val count = remaining / 2
            for (i in 0 until count) {
                val scaled = (inputBuffer.short * gain).roundToInt().coerceIn(-32768, 32767)
                out.putShort(scaled.toShort())
            }
        }
        out.flip()
    }
}
