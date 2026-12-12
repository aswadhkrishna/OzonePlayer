package moe.rukamori.archivetune.ui.player.player_0

import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.lyrics.WordTimestamp
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerLiveLyricLineTest {

    private fun line(
        timeMs: Long,
        text: String = "line at $timeMs",
        words: List<WordTimestamp>? = null,
        isInstrumental: Boolean = false,
        durationMs: Long = 0L,
    ) =
        LyricsEntry(
            time = timeMs,
            text = text,
            words = words,
            isInstrumental = isInstrumental,
            durationMs = durationMs,
        )

    // ---- findLiveLyricLineIndex ----

    @Test
    fun hiddenWhenLyricsEmpty() {
        assertEquals(-1, findLiveLyricLineIndex(emptyList(), positionMs = 5_000L))
    }

    @Test
    fun hiddenBeforeFirstLine() {
        val entries = listOf(line(10_000L), line(20_000L))
        // Even with the 250ms lead, 0ms is nowhere near the first line.
        assertEquals(-1, findLiveLyricLineIndex(entries, positionMs = 0L))
        assertEquals(-1, findLiveLyricLineIndex(entries, positionMs = 5_000L))
    }

    @Test
    fun picksCurrentLineAcrossPlayback() {
        val entries = listOf(line(1_000L), line(5_000L), line(9_000L))
        assertEquals(0, findLiveLyricLineIndex(entries, positionMs = 1_500L))
        assertEquals(0, findLiveLyricLineIndex(entries, positionMs = 4_000L))
        assertEquals(1, findLiveLyricLineIndex(entries, positionMs = 6_000L))
        assertEquals(2, findLiveLyricLineIndex(entries, positionMs = 9_500L))
        // Past the last line, the last line stays current.
        assertEquals(2, findLiveLyricLineIndex(entries, positionMs = 60_000L))
    }

    @Test
    fun appliesSyncOffset() {
        val entries = listOf(line(1_000L), line(5_000L), line(9_000L))
        // 4s playback + 1.5s offset = 5.5s adjusted -> second line.
        assertEquals(
            1,
            findLiveLyricLineIndex(entries, positionMs = 4_000L, syncOffsetMs = 1_500),
        )
        assertEquals(
            0,
            findLiveLyricLineIndex(entries, positionMs = 4_000L, syncOffsetMs = -1_500),
        )
    }

    @Test
    fun hiddenDuringInstrumentalOrBlankLine() {
        val entries =
            listOf(
                line(1_000L),
                line(5_000L, isInstrumental = true),
                line(9_000L, text = "  "),
                line(13_000L),
            )
        assertEquals(-1, findLiveLyricLineIndex(entries, positionMs = 6_000L))
        assertEquals(-1, findLiveLyricLineIndex(entries, positionMs = 10_000L))
        assertEquals(3, findLiveLyricLineIndex(entries, positionMs = 14_000L))
        assertEquals(0, findLiveLyricLineIndex(entries, positionMs = 2_000L))
    }

    // ---- liveLyricFillFraction: word timestamps ----

    @Test
    fun wordTimedFillInterpolatesWithinActiveWord() {
        val entry =
            line(
                1_000L,
                text = "hello world",
                words =
                    listOf(
                        WordTimestamp("hello", 1.0, 2.0),
                        WordTimestamp("world", 2.0, 3.0),
                    ),
            )
        // Before the first word.
        assertEquals(0f, liveLyricFillFraction(entry, null, positionMs = 500L), 1e-4f)
        // Halfway through "hello": 2.5 of 10 chars.
        assertEquals(0.25f, liveLyricFillFraction(entry, null, positionMs = 1_500L), 1e-4f)
        // Halfway through "world": 7.5 of 10 chars.
        assertEquals(0.75f, liveLyricFillFraction(entry, null, positionMs = 2_500L), 1e-4f)
        // After the last word.
        assertEquals(1f, liveLyricFillFraction(entry, null, positionMs = 3_500L), 1e-4f)
    }

    @Test
    fun wordTimedFillWeightsByWordLength() {
        val entry =
            line(
                0L,
                text = "a bbbbbbbbb",
                words =
                    listOf(
                        WordTimestamp("a", 0.0, 1.0),
                        WordTimestamp("bbbbbbbbb", 1.0, 3.0),
                    ),
            )
        // At the boundary the short word is done: 1 of 10 chars.
        assertEquals(0.1f, liveLyricFillFraction(entry, null, positionMs = 1_000L), 1e-4f)
        // Halfway through the long word: 1 + 4.5 = 5.5 of 10 chars.
        assertEquals(0.55f, liveLyricFillFraction(entry, null, positionMs = 2_000L), 1e-4f)
    }

    // ---- liveLyricFillFraction: line interpolation fallback ----

    @Test
    fun lineFillInterpolatesAcrossEstimatedDuration() {
        // 4 chars -> maxSing = 800ms floor, so end = 1000 + 800 = 1800.
        val entry = line(1_000L, text = "abcd")
        assertEquals(0f, liveLyricFillFraction(entry, null, positionMs = 1_000L), 1e-4f)
        assertEquals(0.5f, liveLyricFillFraction(entry, null, positionMs = 1_400L), 1e-4f)
        assertEquals(1f, liveLyricFillFraction(entry, null, positionMs = 1_800L), 1e-4f)
        assertEquals(1f, liveLyricFillFraction(entry, null, positionMs = 9_999L), 1e-4f)
    }

    @Test
    fun lineFillUsesNextEntryStartAsCap() {
        // 20 chars -> maxSing = 2400ms; next line at 5000 would end at 3400,
        // but the next-entry cap (5000 - 80) is later, so maxSing wins here.
        val entry = line(1_000L, text = "12345678901234567890")
        assertEquals(0.5f, liveLyricFillFraction(entry, 5_000L, positionMs = 2_200L), 1e-4f)

        // Next line close by: end = min(2000 - 80, 1000 + 2400) = 1920.
        assertEquals(0.5f, liveLyricFillFraction(entry, 2_000L, positionMs = 1_460L), 1e-4f)
        assertEquals(1f, liveLyricFillFraction(entry, 2_000L, positionMs = 1_920L), 1e-4f)
    }

    @Test
    fun lineFillUsesDurationMsWhenNoNextEntry() {
        val entry = line(1_000L, text = "abcd", durationMs = 2_000L)
        assertEquals(0.5f, liveLyricFillFraction(entry, null, positionMs = 2_000L), 1e-4f)
        assertEquals(1f, liveLyricFillFraction(entry, null, positionMs = 3_000L), 1e-4f)
    }

    @Test
    fun lineFillRespectsSyncOffset() {
        val entry = line(1_000L, text = "abcd")
        // 900ms playback + 500ms offset = 1400 adjusted -> halfway.
        assertEquals(
            0.5f,
            liveLyricFillFraction(entry, null, positionMs = 900L, syncOffsetMs = 500),
            1e-4f,
        )
    }
}
