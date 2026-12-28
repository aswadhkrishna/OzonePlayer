/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class VoiceAndSongSearchTest {

    @Test
    fun voiceSearchLocale_fromTag_mapsSupportedLocalesAndDefaultsToIndianEnglish() {
        assertEquals(VoiceSearchLocale.EN_IN, VoiceSearchLocale.fromTag("en-IN"))
        assertEquals(VoiceSearchLocale.EN_IN, VoiceSearchLocale.fromTag("en-in"))
        assertEquals(VoiceSearchLocale.ML_IN, VoiceSearchLocale.fromTag("ml-IN"))
        assertEquals(VoiceSearchLocale.EN_US, VoiceSearchLocale.fromTag("en-US"))
        assertEquals(VoiceSearchLocale.EN_IN, VoiceSearchLocale.fromTag(null))
        assertEquals(VoiceSearchLocale.EN_IN, VoiceSearchLocale.fromTag(""))
        assertEquals(VoiceSearchLocale.EN_IN, VoiceSearchLocale.fromTag("xx-ZZ"))
    }

    @Test
    fun normalizeSpeechRmsDb_clampsExpectedBoundsAndHandlesNonFinite() {
        assertEquals(0f, VoiceRmsNormalizer.normalizeSpeechRmsDb(-5f), 0.0001f)
        assertEquals(0f, VoiceRmsNormalizer.normalizeSpeechRmsDb(-2f), 0.0001f)
        assertEquals(0.5f, VoiceRmsNormalizer.normalizeSpeechRmsDb(4f), 0.0001f)
        assertEquals(1f, VoiceRmsNormalizer.normalizeSpeechRmsDb(10f), 0.0001f)
        assertEquals(1f, VoiceRmsNormalizer.normalizeSpeechRmsDb(25f), 0.0001f)
        assertEquals(0f, VoiceRmsNormalizer.normalizeSpeechRmsDb(Float.NaN), 0.0001f)
        assertEquals(0f, VoiceRmsNormalizer.normalizeSpeechRmsDb(Float.POSITIVE_INFINITY), 0.0001f)
    }

    @Test
    fun normalizePcm16Rms_silenceIsZeroAndLoudSignalIsHigh() {
        val silence = ShortArray(256)
        assertEquals(0f, VoiceRmsNormalizer.normalizePcm16Rms(silence), 0.0001f)

        val empty = ShortArray(0)
        assertEquals(0f, VoiceRmsNormalizer.normalizePcm16Rms(empty), 0.0001f)

        val loud = ShortArray(256) { if (it % 2 == 0) 20_000 else -20_000 }
        val loudLevel = VoiceRmsNormalizer.normalizePcm16Rms(loud)
        assertTrue("Expected loud signal > 0.85f, got $loudLevel", loudLevel > 0.85f)
        assertTrue("Expected loud signal <= 1.0f, got $loudLevel", loudLevel <= 1.0f)

        val soft = ShortArray(256) { if (it % 2 == 0) 500 else -500 }
        val softLevel = VoiceRmsNormalizer.normalizePcm16Rms(soft)
        assertTrue("Expected soft signal between 0 and loud, got $softLevel", softLevel in 0.01f..loudLevel)
    }

    @Test
    fun smoothAmplitude_attacksFasterThanItReleases() {
        val rising = VoiceRmsNormalizer.smoothAmplitude(previous = 0.0f, target = 1.0f)
        val falling = VoiceRmsNormalizer.smoothAmplitude(previous = 1.0f, target = 0.0f)

        assertEquals(0.42f, rising, 0.0001f)
        assertEquals(0.86f, falling, 0.0001f)
        assertTrue(rising > (1f - falling))
    }

    @Test
    fun formatElapsedTimer_formatsMmSsCorrectly() {
        assertEquals("00:00", VoiceRmsNormalizer.formatElapsedTimer(-3))
        assertEquals("00:04", VoiceRmsNormalizer.formatElapsedTimer(4))
        assertEquals("01:09", VoiceRmsNormalizer.formatElapsedTimer(69))
    }

    @Test
    fun mapSongRecognitionFailure_categorizesNoMatchNetworkAndGeneric() {
        val noMatch = mapSongRecognitionFailure(Exception("No match returned (404)"))
        assertTrue(noMatch is SongRecognitionState.NoMatch)

        val offline = mapSongRecognitionFailure(Exception("Unknown host exception"))
        assertTrue(offline is SongRecognitionState.Error)
        assertTrue((offline as SongRecognitionState.Error).message.contains("connection", ignoreCase = true))

        val generic = mapSongRecognitionFailure(Exception("Unexpected failure"))
        assertTrue(generic is SongRecognitionState.Error)
    }

    @Test
    fun songMatchResult_searchQueryCombinesTitleAndArtistTrimmed() {
        val match = SongMatchResult(title = "Rifle Club", artist = "Rex Vijayan", album = "Rifle Club OST")
        assertEquals("Rifle Club Rex Vijayan", match.searchQuery)
    }

    @Test
    fun acousticWaveformMath_entranceStaggerRadiatesOutwardFromCenter() {
        assertEquals(0f, AcousticWaveformMath.barEntranceDelayMs(3), 0.0001f)
        assertEquals(26f, AcousticWaveformMath.barEntranceDelayMs(2), 0.0001f)
        assertEquals(26f, AcousticWaveformMath.barEntranceDelayMs(4), 0.0001f)
        assertEquals(52f, AcousticWaveformMath.barEntranceDelayMs(1), 0.0001f)
        assertEquals(52f, AcousticWaveformMath.barEntranceDelayMs(5), 0.0001f)
        assertEquals(78f, AcousticWaveformMath.barEntranceDelayMs(0), 0.0001f)
        assertEquals(78f, AcousticWaveformMath.barEntranceDelayMs(6), 0.0001f)
        assertEquals(0f, AcousticWaveformMath.barEntranceScale(elapsedMs = 10f, index = 0), 0.0001f)
        assertTrue(AcousticWaveformMath.barEntranceScale(elapsedMs = 450f, index = 3) in 0.95f..1.05f)
    }

    @Test
    fun acousticWaveformMath_morphSweepAndErrorShakeAndRippleStayBounded() {
        val morphMid = AcousticWaveformMath.morphSweepFactor(elapsedMs = 143f, index = 3)
        assertTrue("Expected morph dip < 0.6f, got $morphMid", morphMid < 0.6f)
        assertEquals(1f, AcousticWaveformMath.morphSweepFactor(elapsedMs = -1f, index = 3), 0.0001f)

        assertEquals(0f, AcousticWaveformMath.errorShakeOffsetDp(0f), 0.0001f)
        assertTrue(AcousticWaveformMath.errorShakeOffsetDp(68f) < -4f)
        assertTrue(AcousticWaveformMath.errorShakeOffsetDp(153f) > 4f)
        assertEquals(0f, AcousticWaveformMath.errorShakeOffsetDp(340f), 0.0001f)

        assertEquals(-1f, AcousticWaveformMath.matchRippleProgress(-1f), 0.0001f)
        assertTrue(AcousticWaveformMath.matchRippleProgress(260f) in 0.5f..0.99f)
        assertEquals(-1f, AcousticWaveformMath.matchRippleProgress(600f), 0.0001f)

        assertEquals(1f, AcousticWaveformMath.auraScaleForAmplitude(0f, 0f), 0.0001f)
        assertEquals(1.28f, AcousticWaveformMath.auraScaleForAmplitude(1f, 0f), 0.0001f)
    }
}
