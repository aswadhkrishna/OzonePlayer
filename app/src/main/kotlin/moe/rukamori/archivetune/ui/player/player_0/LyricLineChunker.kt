/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import moe.rukamori.archivetune.lyrics.LyricsEntry
import kotlin.math.roundToLong

/**
 * Splits a synced lyric line into balanced, word-aware display chunks with
 * per-word timing metadata so the mini lyrics preview above the song title can
 * illuminate words kinetically without horizontal marquee scrolling.
 */
internal object LyricLineChunker {
    const val DEFAULT_MAX_WORDS = 7
    const val DEFAULT_MAX_CHARS = 42
    const val DEFAULT_ORPHAN_MERGE_MAX_CHARS = 46

    data class ChunkWordTiming(
        val text: String,
        val startMs: Long,
        val endMs: Long,
    )

    data class Chunk(
        val text: String,
        val startWordIndex: Int,
        val endWordIndexInclusive: Int,
        val startMs: Long,
        val endMs: Long,
        val words: List<ChunkWordTiming>,
        val startWeight: Float,
        val endWeight: Float,
    ) {
        val wordIndices: IntRange get() = startWordIndex..endWordIndexInclusive
    }

    fun chunkLine(
        lineText: String,
        maxWords: Int = DEFAULT_MAX_WORDS,
        maxChars: Int = DEFAULT_MAX_CHARS,
        orphanMergeMaxChars: Int = DEFAULT_ORPHAN_MERGE_MAX_CHARS,
    ): List<String> {
        val words = lineText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return computeChunkRanges(words, maxWords, maxChars, orphanMergeMaxChars).map { range ->
            words.subList(range.first, range.last + 1).joinToString(" ")
        }
    }

    fun buildChunks(
        entry: LyricsEntry,
        nextEntryTimeMs: Long?,
        maxWords: Int = DEFAULT_MAX_WORDS,
        maxChars: Int = DEFAULT_MAX_CHARS,
        orphanMergeMaxChars: Int = DEFAULT_ORPHAN_MERGE_MAX_CHARS,
    ): List<Chunk> {
        val timedWords = entry.words?.filter { it.text.isNotBlank() }.orEmpty()
        if (timedWords.isNotEmpty()) {
            val tokens = timedWords.map { it.text.trim() }
            val ranges = computeChunkRanges(tokens, maxWords, maxChars, orphanMergeMaxChars)
            if (ranges.isEmpty()) return emptyList()

            val chunkTexts = ranges.map { range ->
                tokens.subList(range.first, range.last + 1).joinToString(" ")
            }
            val totalChars = chunkTexts.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1).toFloat()
            var accumulated = 0f

            return ranges.mapIndexed { index, range ->
                val wordTimings = mutableListOf<ChunkWordTiming>()
                for (wIdx in range) {
                    val raw = timedWords[wIdx]
                    val startMs = (raw.startTime * 1000.0).roundToLong().coerceAtLeast(0L)
                    val endMs = (raw.endTime * 1000.0).roundToLong().coerceAtLeast(startMs + 1L)
                    wordTimings.add(
                        ChunkWordTiming(
                            text = tokens[wIdx],
                            startMs = startMs,
                            endMs = endMs,
                        ),
                    )
                }
                val chunkText = chunkTexts[index]
                val startWeight = accumulated / totalChars
                accumulated += chunkText.length.coerceAtLeast(1)
                val endWeight = if (index == ranges.lastIndex) {
                    1f
                } else {
                    (accumulated / totalChars).coerceIn(startWeight, 1f)
                }
                Chunk(
                    text = chunkText,
                    startWordIndex = range.first,
                    endWordIndexInclusive = range.last,
                    startMs = wordTimings.first().startMs,
                    endMs = wordTimings.last().endMs,
                    words = wordTimings,
                    startWeight = startWeight,
                    endWeight = endWeight,
                )
            }
        }

        val lineWords = entry.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (lineWords.isEmpty()) return emptyList()

        val ranges = computeChunkRanges(lineWords, maxWords, maxChars, orphanMergeMaxChars)
        if (ranges.isEmpty()) return emptyList()

        val chunkTexts = ranges.map { range ->
            lineWords.subList(range.first, range.last + 1).joinToString(" ")
        }
        val totalChars = chunkTexts.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1).toFloat()
        val lineStartMs = entry.time.coerceAtLeast(0L)
        val lineEndMs = resolveLineEndMs(entry, nextEntryTimeMs)
        val lineSpanMs = (lineEndMs - lineStartMs).coerceAtLeast(ranges.size.toLong())

        var accumulated = 0f
        var cursorChunkStartMs = lineStartMs

        return ranges.mapIndexed { index, range ->
            val chunkText = chunkTexts[index]
            val startWeight = accumulated / totalChars
            accumulated += chunkText.length.coerceAtLeast(1)
            val endWeight = if (index == ranges.lastIndex) {
                1f
            } else {
                (accumulated / totalChars).coerceIn(startWeight, 1f)
            }

            val chunkStartMs = cursorChunkStartMs
            val chunkEndMs = if (index == ranges.lastIndex) {
                lineStartMs + lineSpanMs
            } else {
                (lineStartMs + (lineSpanMs * endWeight).roundToLong())
                    .coerceAtLeast(chunkStartMs + 1L)
                    .coerceAtMost(lineStartMs + lineSpanMs - (ranges.lastIndex - index))
            }
            cursorChunkStartMs = chunkEndMs

            val chunkTokens = lineWords.subList(range.first, range.last + 1)
            val wordTimings = distributeWordsTiming(
                tokens = chunkTokens,
                chunkStartMs = chunkStartMs,
                chunkEndMs = chunkEndMs,
            )

            Chunk(
                text = chunkText,
                startWordIndex = range.first,
                endWordIndexInclusive = range.last,
                startMs = chunkStartMs,
                endMs = chunkEndMs,
                words = wordTimings,
                startWeight = startWeight,
                endWeight = endWeight,
            )
        }
    }

    fun resolveActiveChunkIndex(
        chunks: List<Chunk>,
        positionMs: Long,
        syncOffsetMs: Int = 0,
    ): Int {
        if (chunks.size <= 1) return 0
        val adjusted = (positionMs + syncOffsetMs).coerceAtLeast(0L)
        for (i in chunks.indices) {
            if (adjusted < chunks[i].endMs) {
                return i
            }
        }
        return chunks.lastIndex
    }

    fun resolveActiveChunk(
        entry: LyricsEntry,
        nextEntryTimeMs: Long?,
        positionMs: Long,
        syncOffsetMs: Int = 0,
        maxWords: Int = DEFAULT_MAX_WORDS,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): String {
        val chunks = buildChunks(
            entry = entry,
            nextEntryTimeMs = nextEntryTimeMs,
            maxWords = maxWords,
            maxChars = maxChars,
        )
        if (chunks.isEmpty()) return entry.text.trim()
        val idx = resolveActiveChunkIndex(chunks, positionMs, syncOffsetMs)
        return chunks[idx].text
    }

    fun computeWordProgress(
        word: ChunkWordTiming,
        adjustedPositionMs: Long,
    ): Float {
        if (adjustedPositionMs <= word.startMs) return 0f
        if (adjustedPositionMs >= word.endMs) return 1f
        val duration = (word.endMs - word.startMs).coerceAtLeast(1L)
        return ((adjustedPositionMs - word.startMs).toFloat() / duration).coerceIn(0f, 1f)
    }

    internal fun resolveLineEndMs(
        entry: LyricsEntry,
        nextEntryTimeMs: Long?,
    ): Long {
        val start = entry.time.coerceAtLeast(0L)
        val maxSing = (entry.text.trim().length * 120L).coerceIn(800L, 8_000L)
        return when {
            nextEntryTimeMs != null && nextEntryTimeMs > start ->
                minOf(nextEntryTimeMs - 80L, start + maxSing).coerceAtLeast(start + 300L)
            entry.durationMs > 0L -> start + entry.durationMs
            else -> start + maxSing
        }
    }

    private fun computeChunkRanges(
        words: List<String>,
        maxWords: Int,
        maxChars: Int,
        orphanMergeMaxChars: Int,
    ): List<IntRange> {
        if (words.isEmpty()) return emptyList()
        val safeMaxWords = maxWords.coerceAtLeast(1)
        val safeMaxChars = maxChars.coerceAtLeast(1)

        val ranges = mutableListOf<IntRange>()
        var start = 0
        var curLen = 0
        var curWords = 0

        for (i in words.indices) {
            val wLen = words[i].length
            val candidateLen = if (curWords == 0) wLen else curLen + 1 + wLen
            val exceeds = curWords > 0 && (curWords >= safeMaxWords || candidateLen > safeMaxChars)
            if (exceeds) {
                ranges.add(start until i)
                start = i
                curLen = wLen
                curWords = 1
            } else {
                curLen = candidateLen
                curWords++
            }
        }
        ranges.add(start until words.size)

        // Merge lonely single-word orphan remainder into previous chunk if still compact.
        if (ranges.size >= 2) {
            val last = ranges.last()
            if (last.last == last.first) {
                val prev = ranges[ranges.size - 2]
                val mergedLength = words.subList(prev.first, last.last + 1).joinToString(" ").length
                if (mergedLength <= orphanMergeMaxChars) {
                    ranges[ranges.size - 2] = prev.first..last.last
                    ranges.removeAt(ranges.lastIndex)
                }
            }
        }
        return ranges
    }

    private fun distributeWordsTiming(
        tokens: List<String>,
        chunkStartMs: Long,
        chunkEndMs: Long,
    ): List<ChunkWordTiming> {
        if (tokens.isEmpty()) return emptyList()
        val totalSpan = (chunkEndMs - chunkStartMs).coerceAtLeast(tokens.size.toLong())
        val totalChars = tokens.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1).toFloat()

        var accChars = 0f
        var cursorMs = chunkStartMs
        return tokens.mapIndexed { idx, token ->
            accChars += token.length.coerceAtLeast(1)
            val wordStart = cursorMs
            val rawEnd = if (idx == tokens.lastIndex) {
                chunkStartMs + totalSpan
            } else {
                (chunkStartMs + (totalSpan * (accChars / totalChars)).roundToLong())
                    .coerceAtLeast(wordStart + 1L)
                    .coerceAtMost(chunkStartMs + totalSpan - (tokens.lastIndex - idx))
            }
            val wordSpan = rawEnd - wordStart
            // Subtle natural inter-word breath on non-final words when span allows
            val breathMs = if (idx < tokens.lastIndex && wordSpan > 120L) {
                minOf(45L, (wordSpan * 0.10f).toLong())
            } else {
                0L
            }
            val wordEnd = (rawEnd - breathMs).coerceAtLeast(wordStart + 1L)
            cursorMs = rawEnd
            ChunkWordTiming(
                text = token,
                startMs = wordStart,
                endMs = wordEnd,
            )
        }
    }
}
