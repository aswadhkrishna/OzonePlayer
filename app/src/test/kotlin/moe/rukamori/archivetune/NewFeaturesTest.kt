/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune

import moe.rukamori.archivetune.audiodsp.TrackAnalysisResult
import moe.rukamori.archivetune.audiodsp.TransitionTier
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.playback.autoeq.AutoEqFilterType
import moe.rukamori.archivetune.playback.autoeq.AutoEqParser
import moe.rukamori.archivetune.ui.component.lyrics.cleanSignatureTrackTitle
import moe.rukamori.archivetune.ui.player.player_0.buildAutoMixStudioSnapshot
import moe.rukamori.archivetune.ui.player.player_0.findLyricAwareOutroCueMs
import moe.rukamori.archivetune.ui.player.player_0.findMiniLyricsLineText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesTest {
    @Test
    fun cleanSignatureTrackTitle_stripsFeaturedAndRemasterTags() {
        assertEquals("Blinding Lights", cleanSignatureTrackTitle("Blinding Lights (Official Audio)"))
        assertEquals("Starboy", cleanSignatureTrackTitle("Starboy feat. Daft Punk"))
        assertEquals("Midnight City", cleanSignatureTrackTitle("Midnight City - Remastered"))
    }

    @Test
    fun findMiniLyricsLineText_returnsActiveSyncedLine() {
        val entries =
            listOf(
                LyricsEntry(time = 1_000L, text = "First line"),
                LyricsEntry(time = 5_000L, text = "Second line"),
                LyricsEntry(time = 10_000L, text = "Third line"),
            )
        assertEquals("Second line", findMiniLyricsLineText(entries, positionMs = 6_200L))
        assertEquals("Third line", findMiniLyricsLineText(entries, positionMs = 9_900L, syncOffsetMs = 200))
    }

    @Test
    fun autoEqParser_parsesParametricFiltersAndPreamp() {
        val raw =
            """
            Preamp: -4.2 dB
            Filter 1: ON PK Fc 105 Hz Gain -3.5 dB Q 0.71
            Filter 2: ON LSC Fc 80 Hz Gain 2.0 dB Q 0.70
            """.trimIndent()
        val profile = AutoEqParser.parseParametric(raw, name = "Custom Curve", source = "manual")
        assertEquals(-4.2f, profile.preampDb, 0.01f)
        assertEquals(2, profile.filters.size)
        assertEquals(AutoEqFilterType.PEAK, profile.filters[0].type)
        assertEquals(105.0f, profile.filters[0].freqHz, 0.01f)
        assertEquals(AutoEqFilterType.LOW_SHELF, profile.filters[1].type)
    }

    @Test
    fun findLyricAwareOutroCueMs_estimatesTailFromSyncedLrc() {
        val lrc =
            """
            [00:10.00]Opening verse
            [02:45.00]Final chorus line
            """.trimIndent()
        val cueMs = findLyricAwareOutroCueMs(lrc, durationMs = 180_000L)
        assertNotNull(cueMs)
        assertEquals(168_000L, cueMs)
        assertNull(findLyricAwareOutroCueMs("", durationMs = 180_000L))
    }

    @Test
    fun buildAutoMixStudioSnapshot_computesSmartBeatmatchPlan() {
        val outAnalysis = TrackAnalysisResult(bpm = 124.0, mixInTime = 4.0, mixOutTime = 172.0, contentEndTime = 180.0, firstBeat = 0.2)
        val inAnalysis = TrackAnalysisResult(bpm = 126.0, mixInTime = 2.0, mixOutTime = 175.0, contentEndTime = 180.0, firstBeat = 0.1)
        val snapshot =
            buildAutoMixStudioSnapshot(
                outgoingTitle = "Track A",
                outgoingArtist = "Artist A",
                outgoingCoverUrl = null,
                outgoingDurationMs = 180_000L,
                outgoingAnalysis = outAnalysis,
                incomingTitle = "Track B",
                incomingArtist = "Artist B",
                incomingCoverUrl = null,
                incomingDurationMs = 180_000L,
                incomingAnalysis = inAnalysis,
                preferredDurationMs = 8_000L,
                rawLyrics = "[02:40.00]Outro line",
            )
        assertNotNull(snapshot.plan)
        assertEquals(TransitionTier.SMART_BEATMATCH, snapshot.plan?.tier)
        assertTrue(snapshot.plan?.enableBassSwap == true)
        assertEquals(163_000L, snapshot.lyricOutroCueMs)
    }
}
