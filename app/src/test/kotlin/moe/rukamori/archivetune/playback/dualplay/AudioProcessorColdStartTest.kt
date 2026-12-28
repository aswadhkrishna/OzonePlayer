/*
 * Ozone Player (2026) | AudioProcessor Cold-Start Lifecycle Regression Tests
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dualplay

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.ozone.player.dsp.OzoneRustAudioProcessor
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import moe.rukamori.archivetune.playback.OzoneEnergyAudioProcessor
import moe.rukamori.archivetune.playback.processor.AcousticSpaceMode
import moe.rukamori.archivetune.playback.processor.SpatialProcessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Verifies the REAL Media3 cold-start lifecycle on all 4 always-active processors:
 *   configure(format) -> returned != NOT_SET && isActive() == true -> flush() -> queueInput(buf)
 *
 * Regression guard against overriding isActive() to check `inputAudioFormat != NOT_SET`,
 * which evaluates false during the initial configure() before flush() commits it.
 */
@OptIn(UnstableApi::class)
class AudioProcessorColdStartTest {

    @Before
    fun setUp() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 1_000L
        DualPlayChannelState.mode = ChannelMode.OFF
        DualPlayChannelState.modeA = EarMode.STEREO
        DualPlayChannelState.modeB = EarMode.STEREO
        SpatialProcessor.globalEnabled = false
        SpatialProcessor.globalAcousticMode = AcousticSpaceMode.CROSSFEED
    }

    @After
    fun tearDown() {
        DualPlayChannelState.mode = ChannelMode.OFF
        DualPlayChannelState.modeA = EarMode.STEREO
        DualPlayChannelState.modeB = EarMode.STEREO
        SpatialProcessor.globalEnabled = false
        SpatialProcessor.globalAcousticMode = AcousticSpaceMode.CROSSFEED
        unmockkStatic(SystemClock::class)
    }

    @Test
    fun `ChannelSplitProcessor activates on cold-start configure and zeroes muted ear on first buffer`() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            DualPlayChannelState.mode = ChannelMode.ACTIVE
            DualPlayChannelState.modeA = EarMode.LEFT_ONLY
            DualPlayChannelState.modeB = EarMode.RIGHT_ONLY

            val procA = ChannelSplitProcessor(ProcessorSide.LEFT)
            val procB = ChannelSplitProcessor(ProcessorSide.RIGHT)
            val fmt = AudioFormat(44100, 2, encoding)

            // Cold-start configure BEFORE flush() must return valid format and isActive == true
            val outFmtA = procA.configure(fmt)
            val outFmtB = procB.configure(fmt)
            assertNotEquals(AudioFormat.NOT_SET, outFmtA)
            assertNotEquals(AudioFormat.NOT_SET, outFmtB)
            assertEquals(fmt, outFmtA)
            assertEquals(fmt, outFmtB)
            assertTrue(procA.isActive)
            assertTrue(procB.isActive)

            procA.flush()
            procB.flush()

            if (encoding == C.ENCODING_PCM_16BIT) {
                val bufA = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
                val bufB = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
                repeat(4) {
                    bufA.putShort(12000); bufA.putShort(6000)
                    bufB.putShort(8000); bufB.putShort(-2000)
                }
                bufA.flip(); bufB.flip()

                procA.queueInput(bufA)
                procB.queueInput(bufB)

                val outA = procA.output.order(ByteOrder.nativeOrder())
                val outB = procB.output.order(ByteOrder.nativeOrder())
                assertEquals(16, outA.remaining())
                assertEquals(16, outB.remaining())
                while (outA.remaining() >= 4) {
                    assertEquals(9000.toShort(), outA.short)
                    assertEquals(0.toShort(), outA.short)
                }
                while (outB.remaining() >= 4) {
                    assertEquals(0.toShort(), outB.short)
                    assertEquals(3000.toShort(), outB.short)
                }
            } else {
                val bufA = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder())
                val bufB = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder())
                repeat(4) {
                    bufA.putFloat(0.6f); bufA.putFloat(0.2f)
                    bufB.putFloat(-0.4f); bufB.putFloat(0.8f)
                }
                bufA.flip(); bufB.flip()

                procA.queueInput(bufA)
                procB.queueInput(bufB)

                val outA = procA.output.order(ByteOrder.nativeOrder())
                val outB = procB.output.order(ByteOrder.nativeOrder())
                assertEquals(32, outA.remaining())
                assertEquals(32, outB.remaining())
                while (outA.remaining() >= 8) {
                    assertEquals(0.4f, outA.float, 1e-5f)
                    assertEquals(0.0f, outA.float, 0.0f)
                }
                while (outB.remaining() >= 8) {
                    assertEquals(0.0f, outB.float, 0.0f)
                    assertEquals(0.2f, outB.float, 1e-5f)
                }
            }
        }
    }

    @Test
    fun `SpatialProcessor activates on cold-start configure and passes Dual Play audio untouched`() {
        val processor = SpatialProcessor()
        val fmt = AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)

        val outFmt = processor.configure(fmt)
        assertNotEquals(AudioFormat.NOT_SET, outFmt)
        assertEquals(fmt, outFmt)
        assertTrue(processor.isActive)

        processor.flush()
        SpatialProcessor.globalEnabled = true
        SpatialProcessor.globalAcousticMode = AcousticSpaceMode.WIDE_STAGE
        DualPlayChannelState.mode = ChannelMode.ACTIVE

        val input = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder())
        repeat(4) { input.putFloat(0.5f); input.putFloat(0.0f) }
        input.flip()

        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.nativeOrder())
        assertEquals(32, out.remaining())
        while (out.remaining() >= 8) {
            assertEquals(0.5f, out.float, 0.0f)
            assertEquals(0.0f, out.float, 0.0f)
        }
    }

    @Test
    fun `OzoneRustAudioProcessor activates on cold-start configure and falls back cleanly on JVM`() {
        val processor = OzoneRustAudioProcessor()
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val fmt = AudioFormat(48000, 2, encoding)
            val outFmt = processor.configure(fmt)
            assertNotEquals(AudioFormat.NOT_SET, outFmt)
            assertEquals(fmt, outFmt)
            assertTrue(processor.isActive)

            processor.flush()

            if (encoding == C.ENCODING_PCM_16BIT) {
                val input = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
                repeat(4) { input.putShort(10000); input.putShort(0) }
                input.flip()
                processor.queueInput(input)
                val out = processor.output.order(ByteOrder.nativeOrder())
                assertEquals(16, out.remaining())
                while (out.remaining() >= 4) {
                    assertEquals(10000.toShort(), out.short)
                    assertEquals(0.toShort(), out.short)
                }
            } else {
                val input = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder())
                repeat(4) { input.putFloat(0.75f); input.putFloat(0.0f) }
                input.flip()
                processor.queueInput(input)
                val out = processor.output.order(ByteOrder.nativeOrder())
                assertEquals(32, out.remaining())
                while (out.remaining() >= 8) {
                    assertEquals(0.75f, out.float, 0.0f)
                    assertEquals(0.0f, out.float, 0.0f)
                }
            }
        }
    }

    @Test
    fun `OzoneEnergyAudioProcessor activates on cold-start configure and preserves samples untouched`() {
        val processor = OzoneEnergyAudioProcessor(sourceId = 42, isActiveSource = { true })
        val fmt = AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)

        val outFmt = processor.configure(fmt)
        assertNotEquals(AudioFormat.NOT_SET, outFmt)
        assertEquals(fmt, outFmt)
        assertTrue(processor.isActive)

        processor.flush()
        DualPlayChannelState.mode = ChannelMode.ACTIVE

        val input = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder())
        repeat(4) { input.putFloat(0.6f); input.putFloat(0.0f) }
        input.flip()

        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.nativeOrder())
        assertEquals(32, out.remaining())
        while (out.remaining() >= 8) {
            assertEquals(0.6f, out.float, 0.0f)
            assertEquals(0.0f, out.float, 0.0f)
        }
    }
}
