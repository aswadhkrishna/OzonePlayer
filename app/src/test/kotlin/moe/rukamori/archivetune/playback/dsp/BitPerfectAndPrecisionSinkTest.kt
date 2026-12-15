/*
 * Ozone Player (2026) | Bit-Perfect USB & Precision Sink Unit Tests
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import io.mockk.mockk
import io.mockk.verify
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.ChannelSplitProcessor
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import moe.rukamori.archivetune.playback.dualplay.EarMode
import moe.rukamori.archivetune.playback.dualplay.ProcessorSide
import moe.rukamori.archivetune.playback.processor.Dither16OutputProcessor
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor
import moe.rukamori.archivetune.playback.processor.SoftwareGainAudioProcessor
import moe.rukamori.archivetune.playback.processor.SpatialProcessor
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
        GraphicEqAudioProcessor.resetConfig()
        SpatialProcessor.globalEnabled = false
        BitPerfectUsbController.resumeFromDualPlay()
        BitPerfectUsbController.resumeFromCast()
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

    @Test
    fun `ChannelSplitProcessor isolates Left and Right channels under 32-bit float PCM`() {
        DualPlayChannelState.mode = ChannelMode.ACTIVE
        DualPlayChannelState.modeA = EarMode.LEFT_ONLY
        DualPlayChannelState.modeB = EarMode.RIGHT_ONLY

        val leftProc = ChannelSplitProcessor(ProcessorSide.LEFT)
        val rightProc = ChannelSplitProcessor(ProcessorSide.RIGHT)
        val floatFmt = AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(floatFmt, leftProc.configure(floatFmt))
        assertEquals(floatFmt, rightProc.configure(floatFmt))
        leftProc.flush()
        rightProc.flush()

        val inL = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        inL.putFloat(0.6f); inL.putFloat(0.2f)
        inL.flip()
        leftProc.queueInput(inL)
        val outL = leftProc.output.order(ByteOrder.nativeOrder())
        assertEquals(0.4f, outL.getFloat(), 1e-5f) // (0.6 + 0.2) * 0.5
        assertEquals(0.0f, outL.getFloat(), 0.0f) // Right ear strictly 0.0f

        val inR = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        inR.putFloat(0.6f); inR.putFloat(0.2f)
        inR.flip()
        rightProc.queueInput(inR)
        val outR = rightProc.output.order(ByteOrder.nativeOrder())
        assertEquals(0.0f, outR.getFloat(), 0.0f) // Left ear strictly 0.0f
        assertEquals(0.4f, outR.getFloat(), 1e-5f)
    }

    @Test
    fun `PrecisionAudioSink exits zero-copy bypass when EQ or Spatial turns on and reconfigures`() {
        val delegate = mockk<AudioSink>(relaxed = true)
        var telemetryBypass = false
        val sink = PrecisionAudioSink(
            delegate = delegate,
            isPrimaryDeck = true,
            isBypassEligible = {
                !GraphicEqAudioProcessor.isEffectivelyActive && !SpatialProcessor.globalEnabled
            },
            shouldAcceptFloatDecoder = { false },
            onConfiguredTelemetry = { _, _, _, _, isBypass ->
                telemetryBypass = isBypass
            },
        )

        val pcm16Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setSampleRate(48000)
            .setChannelCount(2)
            .build()

        // 1. Track starts with EQ & Spatial disabled -> enters zero-copy bypass
        sink.configure(pcm16Format, 0, null)
        assertTrue(PrecisionAudioSink.primaryBypassActive)
        assertTrue(telemetryBypass)

        // 2. User enables 15-band EQ mid-track -> reconfigure exits bypass to 32-bit float
        GraphicEqAudioProcessor.updateConfig(
            enabled = true,
            bandsMb = MutableList(GraphicEqAudioProcessor.BAND_COUNT) { 0 }.apply { set(2, 400) },
        )
        sink.configure(pcm16Format, 0, null)
        assertFalse(PrecisionAudioSink.primaryBypassActive)
        assertFalse(telemetryBypass)

        val configuredFormats = mutableListOf<Format>()
        verify(exactly = 2) { delegate.configure(capture(configuredFormats), any(), any()) }
        assertEquals(C.ENCODING_PCM_16BIT, configuredFormats[0].pcmEncoding)
        assertEquals(C.ENCODING_PCM_FLOAT, configuredFormats[1].pcmEncoding)

        // 3. Reset EQ, re-enter bypass, then enable Spatial mid-track -> exits bypass again
        GraphicEqAudioProcessor.resetConfig()
        sink.configure(pcm16Format, 0, null)
        assertTrue(PrecisionAudioSink.primaryBypassActive)

        SpatialProcessor.globalEnabled = true
        sink.configure(pcm16Format, 0, null)
        assertFalse(PrecisionAudioSink.primaryBypassActive)
        assertFalse(telemetryBypass)
        sink.reset()
    }

    @Test
    fun `BitPerfectUsbController suspends cleanly for Cast and resumes afterwards`() {
        BitPerfectUsbController.setWanted(true)
        BitPerfectUsbController.suspendForCast()
        assertFalse(BitPerfectUsbController.isActive)
        assertTrue(BitPerfectUsbController.suspendedForCast)
        assertEquals(BitPerfectUsbController.Status.SuspendedForCast, BitPerfectUsbController.status.value)
        assertEquals(0f, BitPerfectUsbController.softwareGainDb(), 1e-6f)
        assertEquals(1.0f, BitPerfectUsbController.softwareGainLinear(), 1e-6f)

        BitPerfectUsbController.resumeFromCast()
        assertFalse(BitPerfectUsbController.suspendedForCast)
    }
}
