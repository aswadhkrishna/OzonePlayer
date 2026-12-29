/*
 * Ozone Player (2026)
 * Unit tests for TTML millisecond timestamp parsing, word-level span syncing, and body duration validation
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.lyrics

import moe.rukamori.archivetune.betterlyrics.TTMLParser
import moe.rukamori.archivetune.betterlyrics.TtmlTimingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class TtmlParserTest {
    private val tamilWordTtml =
        """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><body dur="187000ms"><div><p begin="19984ms" end="22388ms" ttm:agent="v1" itunes:key="L1"><span begin="19984ms" end="21203ms">மாமதுர</span> <span begin="21203ms" end="22388ms">அன்னக்கொடி</span></p></div></body></tt>"""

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
}
