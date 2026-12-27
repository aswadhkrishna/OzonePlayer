package moe.rukamori.archivetune.ui.player.player_0

import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.lyrics.WordTimestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricLineChunkerAndTunerTest {

    @Test
    fun chunkLineRespectsWordAndCharLimitsWithoutMidWordCuts() {
        val line = "I remember walking underneath the quiet silver moonlight tonight"
        val chunks = LyricLineChunker.chunkLine(line, maxWords = 5, maxChars = 30)

        assertTrue("Expected multiple chunks for long line", chunks.size >= 2)
        // Rejoining chunks reproduces every original word intact (zero mid-word cuts)
        assertEquals(
            line.split(Regex("\\s+")),
            chunks.flatMap { it.split(" ") },
        )
        for (chunk in chunks) {
            val words = chunk.split(" ")
            assertTrue("Chunk '$chunk' exceeded maxWords=5", words.size <= 5)
            assertTrue("Chunk '$chunk' exceeded maxChars=30", chunk.length <= 30)
        }
    }

    @Test
    fun chunkLineBalancesSingleWordOrphanWhenWithinMergeLimit() {
        val line = "one two three four five six"
        val chunks = LyricLineChunker.chunkLine(line, maxWords = 5, maxChars = 30, orphanMergeMaxChars = 34)

        assertEquals(1, chunks.size)
        assertEquals(line, chunks.first())
    }

    @Test
    fun lineTimedProgressAdvancesSmoothlyAcrossChunks() {
        val line = "walking slowly through the quiet neon midnight avenue with you"
        val entry = LyricsEntry(time = 1_000L, text = line, durationMs = 6_000L)
        val chunks = LyricLineChunker.chunkLine(line, maxWords = 5, maxChars = 30)
        assertTrue("Expected at least 3 chunks, got $chunks", chunks.size >= 3)

        assertEquals(
            chunks.first(),
            LyricLineChunker.resolveActiveChunk(entry, nextEntryTimeMs = 7_080L, positionMs = 1_100L),
        )
        assertEquals(
            chunks[1],
            LyricLineChunker.resolveActiveChunk(entry, nextEntryTimeMs = 7_080L, positionMs = 4_000L),
        )
        assertEquals(
            chunks.last(),
            LyricLineChunker.resolveActiveChunk(entry, nextEntryTimeMs = 7_080L, positionMs = 6_900L),
        )
    }

    @Test
    fun wordTimedProgressSelectsExactChunkContainingActiveWord() {
        val words = listOf(
            WordTimestamp("alpha", 1.0, 1.5),
            WordTimestamp("bravo", 1.5, 2.0),
            WordTimestamp("charlie", 2.0, 2.5),
            WordTimestamp("delta", 2.5, 3.0),
            WordTimestamp("echo", 3.0, 3.5),
            WordTimestamp("foxtrot", 3.5, 4.0),
            WordTimestamp("golf", 4.0, 4.5),
        )
        val entry = LyricsEntry(
            time = 1_000L,
            text = words.joinToString(" ") { it.text },
            words = words,
        )

        val chunks = LyricLineChunker.chunkLine(entry.text, maxWords = 5, maxChars = 30)
        assertTrue("Expected 2 chunks for 7 words", chunks.size == 2)
        assertEquals(
            chunks[0],
            LyricLineChunker.resolveActiveChunk(entry, nextEntryTimeMs = null, positionMs = 2_200L),
        )
        assertEquals(
            chunks[1],
            LyricLineChunker.resolveActiveChunk(entry, nextEntryTimeMs = null, positionMs = 3_800L),
        )
    }

    @Test
    fun buildAgentPromptFormatsAllExactLiveRatiosCleanly() {
        val tuned = HanabiraWaveConfig(
            filledStrokeDp = 5.25f,
            unfilledStrokeDp = 2.75f,
            amplitudeDp = 7.10f,
            wavelengthDp = 34.50f,
            waveSpeed = 1.45f,
            pausedAmplitudeRatio = 0.50f,
            pausedSpeedRatio = 0.30f,
            playheadRadiusDp = 7.80f,
            orbitScale = 1.35f,
            harmonicBlend = 0.28f,
            glowAlpha = 0.42f,
        )

        val prompt = HanabiraDebugStore.buildAgentPrompt(tuned)
        assertTrue(prompt.contains("filledStrokeDp = 5.25f"))
        assertTrue(prompt.contains("unfilledStrokeDp = 2.75f"))
        assertTrue(prompt.contains("amplitudeDp = 7.10f"))
        assertTrue(prompt.contains("wavelengthDp = 34.50f"))
        assertTrue(prompt.contains("waveSpeed = 1.45f"))
        assertTrue(prompt.contains("pausedAmplitudeRatio = 0.50f"))
        assertTrue(prompt.contains("pausedSpeedRatio = 0.30f"))
        assertTrue(prompt.contains("playheadRadiusDp = 7.80f"))
        assertTrue(prompt.contains("orbitScale = 1.35f"))
        assertTrue(prompt.contains("harmonicBlend = 0.28f"))
        assertTrue(prompt.contains("glowAlpha = 0.42f"))
        assertTrue(prompt.contains("HanabiraWaveSeekBar.kt"))
        assertTrue(prompt.contains("HanabiraDebugTunerOverlay"))
    }
}
