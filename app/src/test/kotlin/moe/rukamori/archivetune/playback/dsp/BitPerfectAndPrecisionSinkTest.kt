/*
 * Ozone Player (2026) | Bit-Perfect USB & Precision Sink Unit Tests
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import moe.rukamori.archivetune.playback.processor.Dither16OutputProcessor
import moe.rukamori.archivetune.playback.processor.SoftwareGainAudioProcessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(UnstableApi::class)
class BitPerfectAndPrecisionSinkTest {

    @After
    fun tearDown() {
        DualPlayChannelState.mode = ChannelMode.OFF
        SoftwareGainAudioProcessor.sharedGainLinear = 1.0f
        BitPerfectUsbController.resumeFromDualPlay()
        BitPerfectUsbController.setWanted(false)
        BitPerfectUsbController.floatOutputWanted = false
    }

    @Test
    fun `24-bit integer to 32-bit float and back via PcmWords is bit-exact`() {
        val samples24 = intArrayOf(-8_388_608, -1_234_567, -1, 0, 1, 1_234_567, 8_388_607, 4_194_304)
        val raw24 = ByteBuffer.allocateDirect(samples24.size * 3).order(ByteOrder.LITTLE_ENDIAN)
        for (v in samples24) {
            raw24.put((v and 0xFF).toByte())
            raw24.put(((v shr 8) and 0xFF).toByte())
            raw24.put(((v shr 16) and 0xFF).toByte())
        }
        raw24.flip()

        val floats = ByteBuffer.allocateDirect(samples24.size * 4).order(ByteOrder.nativeOrder())
        PrecisionAudioSink.decodeToFloat(raw24, samples24.size, C.ENCODING_PCM_24BIT, floats)
        floats.flip()

        val packedBack = ByteBuffer.allocateDirect(samples24.size * 3).order(ByteOrder.LITTLE_ENDIAN)
        PcmWords.rewrite(floats, C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_24BIT, 2, packedBack)

        for (expected in samples24) {
            val b0 = packedBack.get().toInt() and 0xFF
            val b1 = packedBack.get().toInt() and 0xFF
            val b2 = packedBack.get().toInt()
            val actual = b0 or (b1 shl 8) or (b2 shl 16)
            assertEquals(expected, actual)
        }
    }

    @Test
    fun `Dither16OutputProcessor preserves digital silence as exact zero`() {
        val processor = Dither16OutputProcessor(
            isPrimaryDeck = true,
            shouldOutputFloat = { false },
        )
        val outFormat = processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_16BIT, outFormat.encoding)
        processor.flush()

        val input = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
        // Left active, Right digital silence (0f) as produced by ChannelSplitProcessor
        input.putFloat(0.5f); input.putFloat(0f)
        input.putFloat(-0.25f); input.putFloat(0f)
        input.flip()

        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.nativeOrder())
        output.getShort() // L
        assertEquals(0.toShort(), output.getShort()) // R must be exact 0
        output.getShort() // L
        assertEquals(0.toShort(), output.getShort()) // R must be exact 0
    }

    @Test
    fun `Dither16OutputProcessor passes float untouched when float output requested`() {
        val processor = Dither16OutputProcessor(
            isPrimaryDeck = true,
            shouldOutputFloat = { true },
        )
        val outFormat = processor.configure(AudioFormat(96000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, outFormat.encoding)
    }

    @Test
    fun `SoftwareGainAudioProcessor zeroes gain ownership when Dual Play is active`() {
        DualPlayChannelState.mode = ChannelMode.ACTIVE
        SoftwareGainAudioProcessor.sharedGainLinear = 0.25f

        val processor = SoftwareGainAudioProcessor(isPrimaryDeck = true)
        processor.configure(AudioFormat(44100, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()

        val input = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        input.putFloat(0.8f)
        input.putFloat(-0.6f)
        input.flip()

        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.nativeOrder())
        assertEquals(0.8f, out.getFloat(), 1e-5f)
        assertEquals(-0.6f, out.getFloat(), 1e-5f)
    }

    @Test
    fun `BitPerfectUsbController suspends cleanly for Dual Play and zeroes software gain`() {
        BitPerfectUsbController.setWanted(true)
        BitPerfectUsbController.suspendForDualPlay()
        assertFalse(BitPerfectUsbController.isActive)
        assertTrue(BitPerfectUsbController.suspendedForDualPlay)
        assertEquals(0f, BitPerfectUsbController.softwareGainDb(), 1e-6f)
        assertEquals(1.0f, BitPerfectUsbController.softwareGainLinear(), 1e-6f)
    }
}
