package moe.rukamori.archivetune.ui.player.player_0

import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.lyrics.WordTimestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricLineChunkerAndTunerTest {

    @Test
    fun chunkLineRespectsNewWordAndCharLimitsWithoutMidWordCuts() {
        val line = "I remember walking underneath the quiet silver moonlight tonight beside the dark blue ocean"
        val chunks = LyricLineChunker.chunkLine(line)

        assertTrue("Expected multiple chunks for long line, got $chunks", chunks.size >= 2)
        // Rejoining chunks reproduces every original word intact (zero mid-word cuts)
        assertEquals(
            line.split(Regex("\\s+")),
            chunks.flatMap { it.split(" ") },
        )
        for (chunk in chunks) {
            val words = chunk.split(" ")
            assertTrue("Chunk '$chunk' exceeded maxWords=7", words.size <= LyricLineChunker.DEFAULT_MAX_WORDS)
            assertTrue("Chunk '$chunk' exceeded maxChars=42", chunk.length <= LyricLineChunker.DEFAULT_MAX_CHARS)
        }
    }

    @Test
    fun chunkLineBalancesSingleWordOrphanUpToFortySixChars() {
        // 41 chars for first 7 words + " echo" = 46 chars total -> merges orphan cleanly
        val line = "alpha bravo charlie delta echoo foxtr go! end!"
        assertTrue("Test line should be <= 46 chars (${line.length})", line.length <= 46)
        val chunks = LyricLineChunker.chunkLine(line)

        assertEquals(1, chunks.size)
        assertEquals(line, chunks.first())
    }

    @Test
    fun lineTimedBuildChunksDistributesWordTimingsProportionally() {
        val line = "walking slowly through the quiet neon midnight avenue with you tonight under the stars"
        val entry = LyricsEntry(time = 1_000L, text = line, durationMs = 7_000L)
        val chunks = LyricLineChunker.buildChunks(entry, nextEntryTimeMs = 8_080L)

        assertTrue("Expected at least 2 chunks, got $chunks", chunks.size >= 2)
        assertEquals(0, chunks.first().startWordIndex)
        assertEquals(line.split(" ").lastIndex, chunks.last().endWordIndexInclusive)

        for (chunk in chunks) {
            assertTrue(chunk.words.isNotEmpty())
            assertEquals(chunk.words.first().startMs, chunk.startMs)
            assertTrue(chunk.endMs >= chunk.words.last().endMs)
            for (i in chunk.words.indices) {
                val w = chunk.words[i]
                assertTrue("Word '${w.text}' endMs should be > startMs", w.endMs > w.startMs)
                if (i > 0) {
                    assertTrue("Words must be monotonic", w.startMs >= chunk.words[i - 1].endMs)
                }
            }
        }

        // Active chunk advances smoothly across the line duration
        assertEquals(0, LyricLineChunker.resolveActiveChunkIndex(chunks, positionMs = 1_100L))
        assertEquals(chunks.lastIndex, LyricLineChunker.resolveActiveChunkIndex(chunks, positionMs = 7_950L))
    }

    @Test
    fun wordTimedBuildChunksPreservesExactWordTimestamps() {
        val words = listOf(
            WordTimestamp("one", 1.0, 1.4),
            WordTimestamp("two", 1.4, 1.8),
            WordTimestamp("three", 1.8, 2.3),
            WordTimestamp("four", 2.3, 2.7),
            WordTimestamp("five", 2.7, 3.1),
            WordTimestamp("six", 3.1, 3.5),
            WordTimestamp("seven", 3.5, 4.0),
            WordTimestamp("eight", 4.0, 4.6),
            WordTimestamp("nine", 4.6, 5.2),
        )
        val entry = LyricsEntry(
            time = 1_000L,
            text = words.joinToString(" ") { it.text },
            words = words,
        )

        val chunks = LyricLineChunker.buildChunks(entry, nextEntryTimeMs = null)
        assertEquals(2, chunks.size)
        assertEquals(0, chunks[0].startWordIndex)
        assertEquals(6, chunks[0].endWordIndexInclusive)
        assertEquals(1_000L, chunks[0].words.first().startMs)
        assertEquals(4_000L, chunks[0].words.last().endMs)
        assertEquals(7, chunks[1].startWordIndex)
        assertEquals(8, chunks[1].endWordIndexInclusive)
        assertEquals(4_000L, chunks[1].words.first().startMs)
        assertEquals(5_200L, chunks[1].words.last().endMs)

        // Word progress interpolation
        val midWord = chunks[0].words[2] // "three": 1800..2300
        assertEquals(0f, LyricLineChunker.computeWordProgress(midWord, 1_700L), 1e-4f)
        assertEquals(0.5f, LyricLineChunker.computeWordProgress(midWord, 2_050L), 1e-4f)
        assertEquals(1f, LyricLineChunker.computeWordProgress(midWord, 2_500L), 1e-4f)

        // Active chunk lookup
        assertEquals(0, LyricLineChunker.resolveActiveChunkIndex(chunks, positionMs = 2_500L))
        assertEquals(1, LyricLineChunker.resolveActiveChunkIndex(chunks, positionMs = 4_200L))
    }

    @Test
    fun hanabiraWaveConfigMatchesLockedInTunedValues() {
        val cfg = HanabiraWaveConfig()
        assertEquals(6.21f, cfg.filledStrokeDp, 1e-4f)
        assertEquals(4.44f, cfg.unfilledStrokeDp, 1e-4f)
        assertEquals(3.52f, cfg.amplitudeDp, 1e-4f)
        assertEquals(27.29f, cfg.wavelengthDp, 1e-4f)
        assertEquals(2.29f, cfg.waveSpeed, 1e-4f)
        assertEquals(0.46f, cfg.pausedAmplitudeRatio, 1e-4f)
        assertEquals(0.35f, cfg.pausedSpeedRatio, 1e-4f)
        assertEquals(6.20f, cfg.playheadRadiusDp, 1e-4f)
        assertEquals(0.89f, cfg.orbitScale, 1e-4f)
        assertEquals(0.00f, cfg.harmonicBlend, 1e-4f)
        assertEquals(0.00f, cfg.glowAlpha, 1e-4f)
    }
}
