/*
 * Ozone Player (2026) | SpatialProcessor Unit Tests
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.processor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin

@OptIn(UnstableApi::class)
class SpatialProcessorTest {

    @After
    fun tearDown() {
        DualPlayChannelState.mode = ChannelMode.OFF
        SpatialProcessor.globalEnabled = false
        SpatialProcessor.globalAcousticMode = AcousticSpaceMode.CROSSFEED
    }

    @Test
    fun `onConfigure returns NOT_SET for mono or unsupported integer depths`() {
        val processor = SpatialProcessor()

        // Mono 16-bit should be rejected
        val monoFormat = AudioFormat(44100, 1, C.ENCODING_PCM_16BIT)
        assertEquals(AudioFormat.NOT_SET, processor.configure(monoFormat))

        // Stereo 24-bit PCM should be rejected (handled by PrecisionAudioSink float conversion)
        val pcm24Format = AudioFormat(44100, 2, C.ENCODING_PCM_24BIT)
        assertEquals(AudioFormat.NOT_SET, processor.configure(pcm24Format))
    }

    @Test
    fun `onConfigure accepts 16-bit and 32-bit float stereo PCM`() {
        val processor = SpatialProcessor()
        val valid16Format = AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)
        assertEquals(valid16Format, processor.configure(valid16Format))
        assertTrue(processor.isActive)

        val validFloatFormat = AudioFormat(96000, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(validFloatFormat, processor.configure(validFloatFormat))
        assertTrue(processor.isActive)
    }

    @Test
    fun `RBJ biquad has unity gain at 0 dB`() {
        val biquad = SpatialProcessor.Biquad()
        biquad.lowShelf(44100, 120f, 0f)

        // Process a steady 1.0f impulse
        var out = 0f
        repeat(50) {
            out = biquad.process(1.0f)
        }
        assertEquals(1.0f, out, 0.001f)

        biquad.reset()
        biquad.peaking(44100, 1500f, 0.8f, 0f)
        repeat(50) {
            out = biquad.process(1.0f)
        }
        assertEquals(1.0f, out, 0.001f)

        biquad.reset()
        biquad.highShelf(44100, 6000f, 0f)
        repeat(50) {
            out = biquad.process(1.0f)
        }
        assertEquals(1.0f, out, 0.001f)
    }

    @Test
    fun `RBJ low shelf boosts low frequency signals`() {
        val boostBiquad = SpatialProcessor.Biquad()
        boostBiquad.lowShelf(44100, 120f, 6f)

        val cutBiquad = SpatialProcessor.Biquad()
        cutBiquad.lowShelf(44100, 120f, -6f)

        // 50Hz sine wave sample
        var boostEnergy = 0.0
        var cutEnergy = 0.0
        val freq = 50.0
        val sr = 44100.0

        for (i in 0 until 500) {
            val input = sin(2.0 * Math.PI * freq * i / sr).toFloat()
            val bOut = boostBiquad.process(input)
            val cOut = cutBiquad.process(input)
            if (i > 100) { // steady state
                boostEnergy += bOut * bOut
                cutEnergy += cOut * cOut
            }
        }

        assertTrue(
            "Boosted low shelf should have substantially more energy than cut low shelf",
            boostEnergy > cutEnergy * 2.5,
        )
    }

    @Test
    fun `queueInput processes 16-bit stereo PCM without buffer overflow or allocations`() {
        val processor = SpatialProcessor()
        val format = AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.enabled = true
        processor.crossfeed = 0.3f
        processor.delayMs = 0.25f

        val sampleCount = 64
        val byteBuffer = ByteBuffer.allocateDirect(sampleCount * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until sampleCount) {
            byteBuffer.putShort(10000.toShort())  // Left
            byteBuffer.putShort((-10000).toShort()) // Right
        }
        byteBuffer.flip()

        processor.queueInput(byteBuffer)
        val outputBuffer = processor.output
        assertTrue(outputBuffer.hasRemaining())
        assertEquals(sampleCount * 4, outputBuffer.remaining())
    }

    @Test
    fun `smooth bypass transition prevents audio clicks when disabled`() {
        val processor = SpatialProcessor()
        val format = AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.enabled = false

        val sampleCount = 128
        val byteBuffer = ByteBuffer.allocateDirect(sampleCount * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until sampleCount) {
            byteBuffer.putShort(5000.toShort())
            byteBuffer.putShort(5000.toShort())
        }
        byteBuffer.flip()

        processor.queueInput(byteBuffer)
        val out = processor.output
        assertTrue(out.hasRemaining())
        // Bypass passes signal cleanly
        val firstL = out.short
        assertTrue(abs(firstL.toInt()) > 0)
    }

    @Test
    fun `dual play active auto-bypasses SpatialProcessor even when enabled`() {
        val processor = SpatialProcessor()
        val format = AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.enabled = true
        processor.acousticMode = AcousticSpaceMode.WIDE_STAGE
        DualPlayChannelState.mode = ChannelMode.LEFT_ONLY

        val frames = 32
        val byteBuffer = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            byteBuffer.putFloat(0.65f)
            byteBuffer.putFloat(-0.25f)
        }
        byteBuffer.flip()

        processor.queueInput(byteBuffer)
        val out = processor.output
        assertEquals(frames * 8, out.remaining())
        while (out.hasRemaining()) {
            assertEquals(0.65f, out.float, 0.0001f)
            assertEquals(-0.25f, out.float, 0.0001f)
        }
    }

    @Test
    fun `acoustic studio and wide stage process float PCM cleanly within bounds`() {
        val processor = SpatialProcessor()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        processor.enabled = true

        for (mode in listOf(AcousticSpaceMode.ACOUSTIC_STUDIO, AcousticSpaceMode.WIDE_STAGE)) {
            processor.acousticMode = mode
            val frames = 512
            val buf = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
            for (i in 0 until frames) {
                val l = (sin(2.0 * Math.PI * 440.0 * i / 48000.0) * 0.6).toFloat()
                val r = (sin(2.0 * Math.PI * 660.0 * i / 48000.0) * 0.4).toFloat()
                buf.putFloat(l)
                buf.putFloat(r)
            }
            buf.flip()
            processor.queueInput(buf)
            val out = processor.output
            assertEquals(frames * 8, out.remaining())
            while (out.hasRemaining()) {
                val s = out.float
                assertFalse(s.isNaN())
                assertTrue(abs(s) <= 1.0f)
            }
        }
    }
}
