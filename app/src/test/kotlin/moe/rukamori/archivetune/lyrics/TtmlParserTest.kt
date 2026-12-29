/*
 * Ozone Player (2026)
 * Unit tests for TTML millisecond timestamp parsing, word-level span syncing, and body duration validation
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.lyrics

import moe.rukamori.archivetune.betterlyrics.TTMLParser
import moe.rukamori.archivetune.betterlyrics.TtmlTimingMode
import moe.rukamori.archivetune.ui.player.player_0.LyricLineChunker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class TtmlParserTest {
    private val tamilWordTtml =
        """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><body dur="187000ms"><div><p begin="19984ms" end="22388ms" ttm:agent="v1" itunes:key="L1"><span begin="19984ms" end="21203ms">மாமதுர</span> <span begin="21203ms" end="22388ms">அன்னக்கொடி</span></p></div></body></tt>"""
    private val singleSpanTtml =
        """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><body dur="187000ms"><div><p begin="780ms" end="4350ms" ttm:agent="v1" itunes:key="L1"><span begin="780ms" end="4350ms">Single down, stars ignite</span></p></div></body></tt>"""

    @Test
    fun `parseTimeMs parses millisecond offset timestamps without multiplying by 1000`() {
        assertEquals(19984L, TTMLParser.parseTimeMs("19984ms"))
        assertEquals(19984L, TTMLParser.parseTimeMs("19984.5ms"))
        assertEquals(0L, TTMLParser.parseTimeMs("0ms"))
        assertEquals(187000L, TTMLParser.parseTimeMs("187000ms"))
        assertEquals(500L, TTMLParser.parseTimeMs("+500ms"))
        assertEquals(-500L, TTMLParser.parseTimeMs("-500ms"))
        assertEquals(19984L, LrcParser.parseTimeMs("19984ms"))
        assertEquals(19984L, LrcParser.parseTimeMs("19984.5ms"))
        assertEquals(0L, LrcParser.parseTimeMs("0ms"))
        assertEquals(187000L, LrcParser.parseTimeMs("187000ms"))
    }

    @Test
    fun `parseTimeMs parses seconds minutes hours clock and bare numeric formats`() {
        assertEquals(19984L, TTMLParser.parseTimeMs("19.984s"))
        assertEquals(90000L, TTMLParser.parseTimeMs("1.5m"))
        assertEquals(3600000L, TTMLParser.parseTimeMs("1h"))
        assertEquals(19984L, TTMLParser.parseTimeMs("00:19.984"))
        assertEquals(19984L, TTMLParser.parseTimeMs("00:19,984"))
        assertEquals(19500L, TTMLParser.parseTimeMs("00:19.5"))
        assertEquals(19500L, TTMLParser.parseTimeMs("00:19.50"))
        assertEquals(3723450L, TTMLParser.parseTimeMs("01:02:03.450"))
        assertEquals(19984L, TTMLParser.parseTimeMs("19.984"))
        assertEquals(19984L, LrcParser.parseTimeMs("19.984s"))
        assertEquals(19984L, LrcParser.parseTimeMs("00:19.984"))
        assertEquals(3723450L, LrcParser.parseTimeMs("01:02:03.450"))
    }

    @Test
    fun `parseDocument parses Tamil word-level millisecond TTML and preserves inter-span space`() {
        val doc = TTMLParser.parseDocument(tamilWordTtml).getOrThrow()
        assertEquals(TtmlTimingMode.WORD, doc.timingMode)
        assertEquals(187000L, doc.bodyDurationMs)
        assertEquals(187000L, TTMLParser.extractBodyDurationMs(tamilWordTtml))
        assertEquals(1, doc.lines.size)

        val line = doc.lines[0]
        assertEquals(19984L, line.timing.startMs)
        assertEquals(22388L, line.timing.endMs)
        assertEquals("மாமதுர அன்னக்கொடி", line.text)
        assertEquals("v1", line.agent?.id)

        val segments = line.main.segments
        assertEquals(2, segments.size)
        assertEquals("மாமதுர ", segments[0].text)
        assertEquals(19984L, segments[0].timing?.startMs)
        assertEquals(21203L, segments[0].timing?.endMs)
        assertEquals("அன்னக்கொடி", segments[1].text)
        assertEquals(21203L, segments[1].timing?.startMs)
        assertEquals(22388L, segments[1].timing?.endMs)
    }

    @Test
    fun `LrcParser recognizes and parses millisecond word-level Tamil TTML accurately`() {
        assertTrue(LrcParser.isTtml(tamilWordTtml))
        assertTrue(LrcParser.hasWordSyncedLyrics(tamilWordTtml))
        assertEquals(LyricsSyncType.WORD, LrcParser.resolveSyncType(tamilWordTtml, "BetterLyrics"))
        assertEquals(LyricsSyncType.WORD, LrcParser.resolveSyncType(tamilWordTtml, "LastWave Originals"))

        val entries = LrcParser.parseTtml(tamilWordTtml, durationSeconds = 187)
        assertEquals(1, entries.size)
        val entry = entries[0]
        assertEquals(19984L, entry.time)
        assertEquals(2404L, entry.durationMs)
        assertEquals("மாமதுர அன்னக்கொடி", entry.text)

        val words = entry.words.orEmpty()
        assertEquals(2, words.size)
        assertEquals("மாமதுர ", words[0].text)
        assertEquals(19984L, (words[0].startTime * 1000.0).roundToLong())
        assertEquals(21203L, (words[0].endTime * 1000.0).roundToLong())
        assertEquals("அன்னக்கொடி", words[1].text)
        assertEquals(21203L, (words[1].startTime * 1000.0).roundToLong())
        assertEquals(22388L, (words[1].endTime * 1000.0).roundToLong())
    }

    @Test
    fun `lyricOffset shifts both line and word segment timings consistently in parseDocument and parseTTML`() {
        val withOffset =
            """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><head><metadata><itunes:meta name="lyricOffset" content="500ms"/></metadata></head><body dur="187000ms"><div><p begin="19984ms" end="22388ms"><span begin="19984ms" end="21203ms">மாமதுர</span> <span begin="21203ms" end="22388ms">அன்னக்கொடி</span></p></div></body></tt>"""
        val previous = TTMLParser.RESPECT_TTML_LYRIC_OFFSET
        TTMLParser.RESPECT_TTML_LYRIC_OFFSET = true
        try {
            val doc = TTMLParser.parseDocument(withOffset).getOrThrow()
            val line = doc.lines[0]
            assertEquals(20484L, line.timing.startMs)
            assertEquals(22888L, line.timing.endMs)
            assertEquals(20484L, line.main.segments[0].timing?.startMs)
            assertEquals(21703L, line.main.segments[0].timing?.endMs)
            assertEquals(21703L, line.main.segments[1].timing?.startMs)
            assertEquals(22888L, line.main.segments[1].timing?.endMs)

            val parsed = TTMLParser.parseTTML(withOffset)
            assertEquals(1, parsed.size)
            assertEquals(20484L, (parsed[0].startTime * 1000.0).roundToLong())
            assertEquals(20484L, (parsed[0].words[0].startTime * 1000.0).roundToLong())
            assertEquals(21703L, (parsed[0].words[0].endTime * 1000.0).roundToLong())
        } finally {
            TTMLParser.RESPECT_TTML_LYRIC_OFFSET = previous
        }
    }

    @Test
    fun `isValidLyricsCandidate rejects TTML body duration mismatches for wrong audio cuts`() {
        val twoLineStudioTtml =
            """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><body dur="187000ms"><div><p begin="19984ms" end="22388ms"><span begin="19984ms" end="21203ms">மாமதுர</span> <span begin="21203ms" end="22388ms">அன்னக்கொடி</span></p><p begin="23000ms" end="26000ms"><span begin="23000ms" end="26000ms">வணக்கம்</span></p></div></body></tt>"""
        val twoLineExtendedCutTtml =
            """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><body dur="240000ms"><div><p begin="19984ms" end="22388ms"><span begin="19984ms" end="21203ms">மாமதுர</span> <span begin="21203ms" end="22388ms">அன்னக்கொடி</span></p><p begin="23000ms" end="26000ms"><span begin="23000ms" end="26000ms">வணக்கம்</span></p></div></body></tt>"""

        assertTrue(LrcParser.isValidLyricsCandidate(twoLineStudioTtml, durationSeconds = 187))
        assertTrue(LrcParser.isValidLyricsCandidate(twoLineStudioTtml, durationSeconds = 195))
        assertFalse(LrcParser.isValidLyricsCandidate(twoLineStudioTtml, durationSeconds = 240))
        assertFalse(LrcParser.isValidLyricsCandidate(twoLineExtendedCutTtml, durationSeconds = 187))
    }

    @Test
    fun `end to end multi-span Tamil TTML and single-span TTML sync line and word lookup`() {
        // Sample A — multi-span Tamil word-level TTML
        val sampleAEntries = LrcParser.parseTtml(tamilWordTtml, durationSeconds = 187)
        assertEquals(1, sampleAEntries.size)
        val lineA = sampleAEntries[0]
        assertEquals(19984L, lineA.time)
        assertEquals(22388L, lineA.time + lineA.durationMs)
        val wordsA = lineA.words.orEmpty()
        assertEquals(2, wordsA.size)
        assertEquals("மாமதுர", wordsA[0].text.trim())
        assertEquals(19984L, (wordsA[0].startTime * 1000.0).roundToLong())
        assertEquals(21203L, (wordsA[0].endTime * 1000.0).roundToLong())
        assertEquals("அன்னக்கொடி", wordsA[1].text.trim())
        assertEquals(21203L, (wordsA[1].startTime * 1000.0).roundToLong())
        assertEquals(22388L, (wordsA[1].endTime * 1000.0).roundToLong())

        assertEquals(0, LrcParser.findCurrentLineIndex(sampleAEntries, 20500L, leadMs = 90L))
        assertEquals(0, LrcParser.findCurrentLineIndex(sampleAEntries, 21800L, leadMs = 90L))
        val chunksA = LyricLineChunker.buildChunks(lineA, nextEntryTimeMs = null)
        assertEquals(1, chunksA.size)
        val chunkWordsA = chunksA[0].words
        assertEquals(2, chunkWordsA.size)
        assertEquals(0, chunkWordsA.indexOfFirst { val p = LyricLineChunker.computeWordProgress(it, 20500L); p > 0f && p < 1f })
        assertEquals(1, chunkWordsA.indexOfFirst { val p = LyricLineChunker.computeWordProgress(it, 21800L); p > 0f && p < 1f })

        // Sample B — single-span TTML
        val sampleBEntries = LrcParser.parseTtml(singleSpanTtml, durationSeconds = 187)
        assertEquals(1, sampleBEntries.size)
        val lineB = sampleBEntries[0]
        assertEquals(780L, lineB.time)
        assertEquals(4350L, lineB.time + lineB.durationMs)
        assertEquals(0, LrcParser.findCurrentLineIndex(sampleBEntries, 2000L, leadMs = 90L))
        val chunksB = LyricLineChunker.buildChunks(lineB, nextEntryTimeMs = null)
        assertEquals(1, chunksB.size)
        assertEquals(780L, chunksB[0].startMs)
        assertEquals(4350L, chunksB[0].endMs)
    }

    @Test
    fun `parseTtml and resolveSyncType anchor timing mode to root tt element`() {
        val ttmlWithStrayHeadTiming =
            """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><head><metadata><meta name="note" content='timing="Line"'/></metadata></head><body dur="187000ms"><div><p begin="19984ms" end="22388ms" ttm:agent="v1" itunes:key="L1"><span begin="19984ms" end="21203ms">மாமதுர</span> <span begin="21203ms" end="22388ms">அன்னக்கொடி</span></p></div></body></tt>"""
        assertEquals(TtmlTimingMode.WORD, LrcParser.resolveTtmlTimingMode(ttmlWithStrayHeadTiming))
        assertEquals(LyricsSyncType.WORD, LrcParser.resolveSyncType(ttmlWithStrayHeadTiming, "BetterLyrics"))
        val entries = LrcParser.parseTtml(ttmlWithStrayHeadTiming, durationSeconds = 187)
        assertEquals(1, entries.size)
        val words = entries[0].words.orEmpty()
        assertEquals(2, words.size)
        assertEquals(19984L, (words[0].startTime * 1000.0).roundToLong())
        assertEquals(21203L, (words[0].endTime * 1000.0).roundToLong())
        assertEquals(21203L, (words[1].startTime * 1000.0).roundToLong())
        assertEquals(22388L, (words[1].endTime * 1000.0).roundToLong())
    }

    @Test
    fun `parseLyrics preserves enhanced LRC multi-word timestamps and falls back on malformed tags`() {
        val enhancedWithEnd = "[00:19.984]<00:19.984>மாமதுர <00:21.203>அன்னக்கொடி<00:22.388>"
        val parsed = LrcParser.parseLyrics(enhancedWithEnd, trackDurationMs = 187_000L)
        assertEquals(1, parsed.size)
        assertEquals(19984L, parsed[0].time)
        assertEquals(2404L, parsed[0].durationMs)
        assertEquals("மாமதுர அன்னக்கொடி", parsed[0].text)
        val words = parsed[0].words.orEmpty()
        assertEquals(2, words.size)
        assertEquals("மாமதுர", words[0].text.trim())
        assertEquals(19984L, (words[0].startTime * 1000.0).roundToLong())
        assertEquals(21203L, (words[0].endTime * 1000.0).roundToLong())
        assertEquals("அன்னக்கொடி", words[1].text.trim())
        assertEquals(21203L, (words[1].startTime * 1000.0).roundToLong())
        assertEquals(22388L, (words[1].endTime * 1000.0).roundToLong())

        val enhancedWithoutTrailingTag =
            "[00:19.984]<00:19.984>மாமதுர <00:21.203>அன்னக்கொடி\n[00:23.000]வணக்கம்"
        val parsedOpen = LrcParser.parseLyrics(enhancedWithoutTrailingTag, trackDurationMs = 187_000L)
        assertEquals(2, parsedOpen.size)
        val openWords = parsedOpen[0].words.orEmpty()
        assertEquals(2, openWords.size)
        assertEquals(19984L, (openWords[0].startTime * 1000.0).roundToLong())
        assertEquals(21203L, (openWords[0].endTime * 1000.0).roundToLong())
        assertEquals(21203L, (openWords[1].startTime * 1000.0).roundToLong())
        assertTrue((openWords[1].endTime * 1000.0).roundToLong() in 21204L..22920L)

        // Malformed / stale out-of-range word tag falls back cleanly to estimated timings
        val staleMalformed = "[00:19.984]<05:33.000>மாமதுர <00:21.203>அன்னக்கொடி"
        val parsedFallback = LrcParser.parseLyrics(staleMalformed, trackDurationMs = 187_000L)
        assertEquals(1, parsedFallback.size)
        assertEquals("மாமதுர அன்னக்கொடி", parsedFallback[0].text)
        assertEquals(19984L, parsedFallback[0].time)
        val fallbackWords = parsedFallback[0].words.orEmpty()
        assertEquals(2, fallbackWords.size)
        assertEquals(19984L, (fallbackWords[0].startTime * 1000.0).roundToLong())
    }
}
