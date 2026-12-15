/*
 * Ozone Player (2026) | GraphicEqAudioProcessor Unit Tests
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.processor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import moe.rukamori.archivetune.playback.dualplay.ChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import moe.rukamori.archivetune.ui.menu.decodeProfilesPayload
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@OptIn(UnstableApi::class)
class GraphicEqAudioProcessorTest {

    @After
    fun tearDown() {
        DualPlayChannelState.mode = ChannelMode.OFF
        GraphicEqAudioProcessor.resetConfig()
    }

    @Test
    fun `onConfigure accepts 16-bit and 32-bit float PCM and rejects unsupported encodings`() {
        val processor = GraphicEqAudioProcessor()
        val fmt16 = AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        val fmtFloat = AudioFormat(96000, 2, C.ENCODING_PCM_FLOAT)
        val fmt24 = AudioFormat(48000, 2, C.ENCODING_PCM_24BIT)

        assertEquals(fmt16, processor.configure(fmt16))
        assertTrue(processor.isActive)

        assertEquals(fmtFloat, processor.configure(fmtFloat))
        assertTrue(processor.isActive)

        assertEquals(AudioFormat.NOT_SET, processor.configure(fmt24))
    }

    @Test
    fun `15-band EQ shapes 16-bit and 32-bit float audio cleanly`() {
        val processor16 = GraphicEqAudioProcessor()
        val processorFloat = GraphicEqAudioProcessor()
        processor16.configure(AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        processorFloat.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))

        val neutralBands = List(GraphicEqAudioProcessor.BAND_COUNT) { 0 }
        val boostBands = MutableList(GraphicEqAudioProcessor.BAND_COUNT) { 0 }.apply {
            // Boost 63 Hz band (index 2) and attenuate high mids
            set(2, 900) // +9.0 dB
        }

        // First measure neutral passthrough energy at 63 Hz
        GraphicEqAudioProcessor.updateConfig(enabled = false, bandsMb = neutralBands)
        val neutralFloatOut = feedSineFloat(processorFloat, 48000, 63.0, 1024, amplitude = 0.25f)
        val neutralFloatEnergy = rmsEnergy(neutralFloatOut)

        // Now enable +9 dB @ 63 Hz with 0 dB preamp headroom compensation vs flat bypass comparison:
        // Use -9 dB notch vs +9 dB peak ratio to stay independent of automatic positive headroom scaling
        val cutBands = MutableList(GraphicEqAudioProcessor.BAND_COUNT) { 0 }.apply { set(2, -900) }

        GraphicEqAudioProcessor.updateConfig(enabled = true, bandsMb = boostBands)
        val boost16Energy = rmsEnergyShort(feedSine16(processor16, 48000, 63.0, 1024, amplitude = 8000))
        val boostFloatEnergy = rmsEnergy(feedSineFloat(processorFloat, 48000, 63.0, 1024, amplitude = 0.25f))

        GraphicEqAudioProcessor.updateConfig(enabled = true, bandsMb = cutBands)
        val cut16Energy = rmsEnergyShort(feedSine16(processor16, 48000, 63.0, 1024, amplitude = 8000))
        val cutFloatEnergy = rmsEnergy(feedSineFloat(processorFloat, 48000, 63.0, 1024, amplitude = 0.25f))

        assertTrue("Neutral float sine must carry expected power", neutralFloatEnergy > 0.01)
        assertTrue("Boosted 63Hz 16-bit energy ($boost16Energy) must exceed cut energy ($cut16Energy)", boost16Energy > cut16Energy * 2.0)
        assertTrue("Boosted 63Hz float energy ($boostFloatEnergy) must exceed cut energy ($cutFloatEnergy)", boostFloatEnergy > cutFloatEnergy * 2.0)
    }

    @Test
    fun `preamp headroom and tanh soft limiter cap peaks below ceiling`() {
        val processor = GraphicEqAudioProcessor()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))

        val bands = List(GraphicEqAudioProcessor.BAND_COUNT) { 600 }
        GraphicEqAudioProcessor.updateConfig(
            enabled = true,
            bandsMb = bands,
            preampDb = 12f, // extreme overdrive
            bassBoostDb = 6f,
            clarityEnabled = true,
        )
        assertTrue(GraphicEqAudioProcessor.globalConfig.canBoost)
        assertTrue(GraphicEqAudioProcessor.globalConfig.headroomDb >= 6f)

        val out = feedSineFloat(processor, 48000, 100.0, 512, amplitude = 0.95f)
        for (sample in out) {
            assertFalse("Sample must never be NaN", sample.isNaN())
            assertTrue(
                "Soft limiter must cap sample ($sample) within +/- ${GraphicEqAudioProcessor.CEILING}",
                abs(sample) <= GraphicEqAudioProcessor.CEILING + 0.001f,
            )
        }
    }

    @Test
    fun `two sinks maintain isolated per-sink biquad state across different sample rates`() {
        val sinkA = GraphicEqAudioProcessor()
        val sinkB = GraphicEqAudioProcessor()

        sinkA.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        sinkB.configure(AudioFormat(44100, 2, C.ENCODING_PCM_FLOAT))

        val boostBands = MutableList(GraphicEqAudioProcessor.BAND_COUNT) { 0 }.apply {
            set(8, 600) // 1 kHz +6 dB
        }
        GraphicEqAudioProcessor.updateConfig(enabled = true, bandsMb = boostBands)

        // Feed sinkA cleanly while resetting/flushing sinkB multiple times
        val outABefore = feedSineFloat(sinkA, 48000, 1000.0, 256, amplitude = 0.25f)
        sinkB.flush()
        sinkB.reset()
        sinkB.configure(AudioFormat(44100, 2, C.ENCODING_PCM_FLOAT))
        val outB = feedSineFloat(sinkB, 44100, 1000.0, 256, amplitude = 0.25f)

        // Both sinks produce clean, non-zero finite audio without state corruption
        assertTrue(rmsEnergy(outABefore) > 0.005)
        assertTrue(rmsEnergy(outB) > 0.005)
        for (sample in outABefore) assertFalse(sample.isNaN())
        for (sample in outB) assertFalse(sample.isNaN())
    }

    @Test
    fun `systemEffectsPassthrough bypasses DSP and balance isolates channel`() {
        val processor = GraphicEqAudioProcessor()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))

        GraphicEqAudioProcessor.updateConfig(
            enabled = true,
            bandsMb = List(GraphicEqAudioProcessor.BAND_COUNT) { 600 },
            balance = 1.0f, // Full right
            systemEffectsPassthrough = false,
        )

        val inBuf = ByteBuffer.allocateDirect(64 * 8).order(ByteOrder.nativeOrder())
        repeat(64) {
            inBuf.putFloat(0.5f)
            inBuf.putFloat(0.5f)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBal = processor.output
        while (outBal.hasRemaining()) {
            val l = outBal.float
            val r = outBal.float
            assertEquals(0f, l, 0.001f)
            assertTrue(r > 0.05f)
        }

        // Now verify System Effects Passthrough returns untouched input samples
        GraphicEqAudioProcessor.updateConfig(
            enabled = true,
            bandsMb = List(GraphicEqAudioProcessor.BAND_COUNT) { 1000 },
            balance = 1.0f,
            systemEffectsPassthrough = true,
        )
        assertFalse(GraphicEqAudioProcessor.isEffectivelyActive)

        inBuf.clear()
        repeat(64) {
            inBuf.putFloat(0.4f)
            inBuf.putFloat(-0.4f)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outPassthrough = processor.output
        while (outPassthrough.hasRemaining()) {
            assertEquals(0.4f, outPassthrough.float, 0.0001f)
            assertEquals(-0.4f, outPassthrough.float, 0.0001f)
        }
    }

    @Test
    fun `dual play active forces unity stereo balance regardless of pan setting`() {
        val processor = GraphicEqAudioProcessor()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))

        DualPlayChannelState.mode = ChannelMode.ACTIVE
        GraphicEqAudioProcessor.updateConfig(
            enabled = true,
            bandsMb = List(GraphicEqAudioProcessor.BAND_COUNT) { 0 },
            balance = 1.0f, // Full right pan must be ignored during Dual Play
        )
        assertEquals(0f, GraphicEqAudioProcessor.effectiveBalance(), 0.0001f)

        val inBuf = ByteBuffer.allocateDirect(32 * 8).order(ByteOrder.nativeOrder())
        repeat(32) {
            inBuf.putFloat(0.5f)
            inBuf.putFloat(0.5f)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outActive = processor.output
        while (outActive.hasRemaining()) {
            val l = outActive.float
            val r = outActive.float
            assertEquals(0.5f, l, 0.0001f)
            assertEquals(0.5f, r, 0.0001f)
        }

        // Also check SWAPPED mode with full-left pan and active EQ band boost
        DualPlayChannelState.mode = ChannelMode.SWAPPED
        GraphicEqAudioProcessor.updateConfig(
            enabled = true,
            bandsMb = MutableList(GraphicEqAudioProcessor.BAND_COUNT) { 0 }.apply { set(8, 300) },
            balance = -1.0f,
        )
        assertEquals(0f, GraphicEqAudioProcessor.effectiveBalance(), 0.0001f)

        inBuf.clear()
        repeat(32) {
            inBuf.putFloat(0.35f)
            inBuf.putFloat(0.35f)
        }
        inBuf.flip()
        processor.queueInput(inBuf)
        val outSwapped = processor.output
        while (outSwapped.hasRemaining()) {
            val l = outSwapped.float
            val r = outSwapped.float
            assertEquals("Left and right gains must remain symmetric during Dual Play", l, r, 0.0001f)
            assertTrue("Symmetrical audio must not be muted", l > 0.1f)
        }
    }

    @Test
    fun `legacy 5-band saved custom EQ profile migrates cleanly to 15-band ISO array`() {
        val legacyJson = """
            {
              "profiles": [
                {
                  "id": "legacy-5-band",
                  "name": "Legacy V-Shape",
                  "bandCenterFreqHz": [60, 230, 910, 3600, 14000],
                  "bandLevelsMb": [600, 100, -200, 300, 500],
                  "preampDb": 1.5,
                  "bassBoostStrength": 400
                },
                {
                  "id": "legacy-5-band-no-freqs",
                  "name": "Legacy Minimal",
                  "bandLevelsMb": [300, 0, 0, 0, -300]
                },
                {
                  "id": "legacy-empty-bands",
                  "name": "Empty Bands",
                  "bandCenterFreqHz": [0, 0, 0, 0, 0],
                  "bandLevelsMb": []
                }
              ]
            }
        """.trimIndent()

        val payload = decodeProfilesPayload(legacyJson)
        assertEquals(3, payload.profiles.size)

        val vShape = payload.profiles[0]
        assertEquals(GraphicEqAudioProcessor.BAND_COUNT, vShape.bandLevelsMb.size)
        assertEquals(GraphicEqAudioProcessor.BAND_FREQUENCIES_HZ.toList(), vShape.bandCenterFreqHz)
        assertEquals(1.5f, vShape.preampDb, 0.001f)
        assertEquals(400, vShape.bassBoostStrength)
        // Below 60 Hz clamps to 600 mB; at 1000 Hz (near 910 Hz) stays negative; at 16 kHz clamps to 500 mB
        assertEquals(600, vShape.bandLevelsMb[0])
        assertTrue(vShape.bandLevelsMb[8] < 0)
        assertEquals(500, vShape.bandLevelsMb[14])

        val minimal = payload.profiles[1]
        assertEquals(GraphicEqAudioProcessor.BAND_COUNT, minimal.bandLevelsMb.size)
        assertEquals(300, minimal.bandLevelsMb[0])
        assertEquals(-300, minimal.bandLevelsMb[14])

        val emptyBands = payload.profiles[2]
        assertEquals(GraphicEqAudioProcessor.BAND_COUNT, emptyBands.bandLevelsMb.size)
        assertTrue(emptyBands.bandLevelsMb.all { it == 0 })

        // Verify 1-band and invalid custom frequency arrays never throw
        val singleBand = GraphicEqAudioProcessor.resampleBandsTo15Mb(listOf(250), listOf(0))
        assertEquals(GraphicEqAudioProcessor.BAND_COUNT, singleBand.size)
        assertTrue(singleBand.all { it == 250 })
    }

    private fun feedSineFloat(
        processor: GraphicEqAudioProcessor,
        sampleRate: Int,
        freqHz: Double,
        frames: Int,
        amplitude: Float,
    ): FloatArray {
        val buf = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toFloat()
            buf.putFloat(s)
            buf.putFloat(s)
        }
        buf.flip()
        processor.queueInput(buf)
        val out = processor.output
        val result = FloatArray(out.remaining() / 4)
        var idx = 0
        while (out.hasRemaining()) {
            result[idx++] = out.float
        }
        return result
    }

    private fun feedSine16(
        processor: GraphicEqAudioProcessor,
        sampleRate: Int,
        freqHz: Double,
        frames: Int,
        amplitude: Int,
    ): ShortArray {
        val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toInt().toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        buf.flip()
        processor.queueInput(buf)
        val out = processor.output
        val result = ShortArray(out.remaining() / 2)
        var idx = 0
        while (out.hasRemaining()) {
            result[idx++] = out.short
        }
        return result
    }

    private fun rmsEnergy(samples: FloatArray): Double {
        if (samples.isEmpty()) return 0.0
        var sum = 0.0
        val start = samples.size / 4 // skip transient
        for (i in start until samples.size) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        return sum / (samples.size - start).coerceAtLeast(1)
    }

    private fun rmsEnergyShort(samples: ShortArray): Double {
        if (samples.isEmpty()) return 0.0
        var sum = 0.0
        val start = samples.size / 4
        for (i in start until samples.size) {
            val v = samples[i] / 32768.0
            sum += v * v
        }
        return sum / (samples.size - start).coerceAtLeast(1)
    }
}
