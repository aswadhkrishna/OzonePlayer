/*
 * Ozone Player (2026)
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.ui.component.carousel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class RollWheelPcmSynthesizerTest {

    @Test
    fun `generateTickPcm produces bounded non-empty 14ms waveform with zero edge clicks`() {
        val pcm = RollWheelPcmSynthesizer.generateTickPcm(speedRatio = 0.5f)
        val expectedSamples = (RollWheelPcmSynthesizer.SAMPLE_RATE * RollWheelPcmSynthesizer.TICK_DURATION_MS) / 1000

        assertEquals(expectedSamples, pcm.size)
        assertTrue("tick waveform should have non-zero energy", rms(pcm) > 500.0)
        assertTrue("tick should not clip", maxAbs(pcm) <= (Short.MAX_VALUE * 0.30).toInt())
        assertEquals("start sample should be zero-safe", 0, pcm.first().toInt())
        assertEquals("end sample should be zero-safe", 0, pcm.last().toInt())
    }

    @Test
    fun `generateTickPcm modulates waveform frequency with speedRatio`() {
        val slow = RollWheelPcmSynthesizer.generateTickPcm(speedRatio = 0.0f)
        val fast = RollWheelPcmSynthesizer.generateTickPcm(speedRatio = 1.0f)

        assertEquals(slow.size, fast.size)
        assertTrue("fast tick should have more zero crossings than slow tick", zeroCrossings(fast) > zeroCrossings(slow))
    }

    @Test
    fun `tickFrequencyForSpeed maps and clamps speedRatio into 1100Hz to 1550Hz`() {
        assertEquals(1_100f, RollWheelPcmSynthesizer.tickFrequencyForSpeed(-0.5f), 0.01f)
        assertEquals(1_100f, RollWheelPcmSynthesizer.tickFrequencyForSpeed(0.0f), 0.01f)
        assertEquals(1_325f, RollWheelPcmSynthesizer.tickFrequencyForSpeed(0.5f), 0.01f)
        assertEquals(1_550f, RollWheelPcmSynthesizer.tickFrequencyForSpeed(1.0f), 0.01f)
        assertEquals(1_550f, RollWheelPcmSynthesizer.tickFrequencyForSpeed(2.0f), 0.01f)
    }

    @Test
    fun `generateLandingChimePcm produces bounded warm 220ms two-note chime`() {
        val pcm = RollWheelPcmSynthesizer.generateLandingChimePcm()
        val expectedSamples = (RollWheelPcmSynthesizer.SAMPLE_RATE * RollWheelPcmSynthesizer.CHIME_DURATION_MS) / 1000

        assertEquals(expectedSamples, pcm.size)
        assertTrue("chime waveform should have clear energy", rms(pcm) > 500.0)
        assertTrue("chime should stay bounded below clipping", maxAbs(pcm) <= (Short.MAX_VALUE * 0.32).toInt())
        assertEquals("start sample should be zero-safe", 0, pcm.first().toInt())
        assertEquals("end sample should be zero-safe", 0, pcm.last().toInt())

        // Verify the second note (G5 entering at ~45ms) boosts energy compared to just before onset
        val preSecondNoteRms = rms(pcm, start = 1_500, end = 1_900)
        val postSecondNoteRms = rms(pcm, start = 2_050, end = 2_800)
        assertTrue(
            "expected second harmonic chime note boost at 45ms (pre=$preSecondNoteRms, post=$postSecondNoteRms)",
            postSecondNoteRms > preSecondNoteRms,
        )

        // Verify tail decays cleanly well below peak body
        val tailRms = rms(pcm, start = pcm.size - 1_000, end = pcm.size)
        assertTrue("tail should decay smoothly below body RMS", tailRms < postSecondNoteRms * 0.35)
    }

    @Test
    fun `shouldEmitTick enforces 28ms minimum debounce interval`() {
        assertTrue(RollWheelPcmSynthesizer.shouldEmitTick(nowMs = 100L, lastTickMs = -1L))
        assertFalse(RollWheelPcmSynthesizer.shouldEmitTick(nowMs = 110L, lastTickMs = 100L))
        assertFalse(RollWheelPcmSynthesizer.shouldEmitTick(nowMs = 127L, lastTickMs = 100L))
        assertTrue(RollWheelPcmSynthesizer.shouldEmitTick(nowMs = 128L, lastTickMs = 100L))
        assertTrue(RollWheelPcmSynthesizer.shouldEmitTick(nowMs = 200L, lastTickMs = 100L))
    }

    private fun maxAbs(samples: ShortArray): Int =
        samples.maxOfOrNull { abs(it.toInt()) } ?: 0

    private fun rms(samples: ShortArray, start: Int = 0, end: Int = samples.size): Double {
        var sumSq = 0.0
        val count = (end - start).coerceAtLeast(1)
        for (i in start until end) {
            val v = samples[i].toDouble()
            sumSq += v * v
        }
        return sqrt(sumSq / count)
    }

    private fun zeroCrossings(samples: ShortArray): Int {
        var crossings = 0
        for (i in 1 until samples.size) {
            if ((samples[i - 1] < 0 && samples[i] >= 0) || (samples[i - 1] >= 0 && samples[i] < 0)) {
                crossings++
            }
        }
        return crossings
    }
}
