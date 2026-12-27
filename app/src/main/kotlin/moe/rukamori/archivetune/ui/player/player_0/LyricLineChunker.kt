/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import moe.rukamori.archivetune.lyrics.LyricsEntry
import kotlin.math.roundToLong

/**
 * Splits a synced lyric line into balanced, word-aware display chunks so the
 * single-line preview above the song title never clips mid-word or needs
 * horizontal marquee scrolling.
 */
internal object LyricLineChunker {
    const val DEFAULT_MAX_WORDS = 5
    const val DEFAULT_MAX_CHARS = 30
    const val DEFAULT_ORPHAN_MERGE_MAX_CHARS = 34

    data class Chunk(
        val text: String,
        val wordIndices: IntRange,
        val startWeight: Float,
        val endWeight: Float,
    )

    fun chunkLine(
        lineText: String,
        maxWords: Int = DEFAULT_MAX_WORDS,
        maxChars: Int = DEFAULT_MAX_CHARS,
        orphanMergeMaxChars: Int = DEFAULT_ORPHAN_MERGE_MAX_CHARS,
    ): List<String> {
        val words = lineText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return chunkWords(words, maxWords, maxChars, orphanMergeMaxChars).map { it.text }
    }

    fun chunkWords(
        words: List<String>,
        maxWords: Int = DEFAULT_MAX_WORDS,
        maxChars: Int = DEFAULT_MAX_CHARS,
        orphanMergeMaxChars: Int = DEFAULT_ORPHAN_MERGE_MAX_CHARS,
    ): List<Chunk> {
        val cleanWords = words.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanWords.isEmpty()) return emptyList()

        val safeMaxWords = maxWords.coerceAtLeast(1)
        val safeMaxChars = maxChars.coerceAtLeast(1)

        val ranges = mutableListOf<IntRange>()
        var start = 0
        var curLen = 0
        var curWords = 0

        for (i in cleanWords.indices) {
            val wLen = cleanWords[i].length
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
        ranges.add(start until cleanWords.size)

        // Avoid leaving a lonely single-word orphan chunk when merging stays compact.
        if (ranges.size >= 2) {
            val last = ranges.last()
            if (last.last == last.first) {
                val prev = ranges[ranges.size - 2]
                val mergedLength = cleanWords.subList(prev.first, last.last + 1).joinToString(" ").length
                if (mergedLength <= orphanMergeMaxChars) {
                    ranges[ranges.size - 2] = prev.first..last.last
                    ranges.removeAt(ranges.lastIndex)
                }
            }
        }

        val chunkTexts = ranges.map { range ->
            cleanWords.subList(range.first, range.last + 1).joinToString(" ")
        }
        val totalChars = chunkTexts.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1).toFloat()
        var accumulated = 0f

        return ranges.mapIndexed { index, range ->
            val text = chunkTexts[index]
            val startWeight = accumulated / totalChars
            accumulated += text.length.coerceAtLeast(1)
            val endWeight = if (index == ranges.lastIndex) 1f else (accumulated / totalChars).coerceIn(startWeight, 1f)
            Chunk(
                text = text,
                wordIndices = range,
                startWeight = startWeight,
                endWeight = endWeight,
            )
        }
    }

    fun resolveActiveChunkIndex(
        chunks: List<Chunk>,
        progress: Float,
    ): Int {
        if (chunks.size <= 1) return 0
        val clamped = progress.coerceIn(0f, 1f)
        if (clamped <= 0f) return 0
        if (clamped >= 1f) return chunks.lastIndex
        for (i in chunks.indices) {
            if (clamped < chunks[i].endWeight || i == chunks.lastIndex) {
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
        val adjusted = (positionMs + syncOffsetMs).coerceAtLeast(0L)
        val timedWords = entry.words?.filter { it.text.isNotBlank() }.orEmpty()
        if (timedWords.isNotEmpty()) {
            val chunks = chunkWords(
                words = timedWords.map { it.text.trim() },
                maxWords = maxWords,
                maxChars = maxChars,
            )
            if (chunks.isEmpty()) return entry.text.trim()
            for (cIdx in chunks.indices) {
                val lastIdx = chunks[cIdx].wordIndices.last.coerceIn(0, timedWords.lastIndex)
                val lastWordEndMs = (timedWords[lastIdx].endTime * 1000.0).roundToLong()
                if (adjusted < lastWordEndMs) return chunks[cIdx].text
            }
            return chunks.last().text
        }

        val lineWords = entry.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val chunks = chunkWords(lineWords, maxWords, maxChars)
        if (chunks.isEmpty()) return entry.text.trim()
        if (chunks.size == 1) return chunks.first().text

        val progress = resolveLineProgress(entry, nextEntryTimeMs, adjusted)
        val idx = resolveActiveChunkIndex(chunks, progress)
        return chunks[idx].text
    }

    internal fun resolveLineProgress(
        entry: LyricsEntry,
        nextEntryTimeMs: Long?,
        adjustedPositionMs: Long,
    ): Float {
        val start = entry.time
        if (adjustedPositionMs <= start) return 0f
        val maxSing = (entry.text.trim().length * 120L).coerceIn(800L, 8_000L)
        val end = when {
            nextEntryTimeMs != null && nextEntryTimeMs > start ->
                minOf(nextEntryTimeMs - 80L, start + maxSing).coerceAtLeast(start + 300L)
            entry.durationMs > 0L -> start + entry.durationMs
            else -> start + maxSing
        }
        if (adjustedPositionMs >= end) return 1f
        return ((adjustedPositionMs - start).toFloat() / (end - start).coerceAtLeast(1L)).coerceIn(0f, 1f)
    }
}
