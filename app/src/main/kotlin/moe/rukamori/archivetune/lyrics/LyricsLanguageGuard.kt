/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import java.util.Locale

/**
 * Pure-Kotlin language & script guard for lyrics resolution.
 *
 * Prevents explicitly regional tracks (e.g. `Badass (From "Leo (Malayalam)")`)
 * from accepting or caching conflicting Indic-script lyrics (e.g. Hindi Devanagari)
 * while still allowing English / Manglish / Romanized lyrics.
 */
object LyricsLanguageGuard {
    private const val MIN_TOTAL_INDIC_CHARS = 15
    private const val CONFLICT_MIN_ABS_CHARS = 20
    private const val CONFLICT_MIN_RATIO = 0.25

    private val SUPPORTED_LANGUAGES =
        listOf("malayalam", "tamil", "telugu", "hindi", "kannada")

    private val FROM_QUOTED_REGEX =
        Regex("""[\(\[]\s*from\s+["'“”‘’]([^"'“”‘’]+)["'“”‘’]\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val XML_TAG_REGEX = Regex("""<[^>]+>""")
    private val LRC_TIMESTAMP_REGEX = Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?\]""")
    private val ENHANCED_TIMESTAMP_REGEX = Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""")

    /**
     * Extracts the expected language (`"malayalam"`, `"tamil"`, `"telugu"`,
     * `"hindi"`, `"kannada"`, or `null`) from raw title and album metadata
     * before any parenthesis stripping occurs.
     */
    fun extractExpectedLanguage(
        title: String,
        album: String?,
    ): String? {
        detectExplicitLanguage(title)?.let { return it }
        if (!album.isNullOrBlank()) {
            detectExplicitLanguage(album)?.let { return it }
        }
        detectScriptLanguage(title)?.let { return it }
        if (!album.isNullOrBlank()) {
            detectScriptLanguage(album)?.let { return it }
        }
        return null
    }

    /**
     * Ensures the album hint passed to lyrics providers keeps any explicit
     * language marker present in [title] or [album] (e.g. `Leo (Malayalam)`).
     */
    fun resolveEffectiveAlbum(
        title: String,
        album: String?,
    ): String? {
        val trimmedAlbum = album?.trim()?.takeIf { it.isNotEmpty() }
        val expected = extractExpectedLanguage(title, trimmedAlbum) ?: return trimmedAlbum
        if (trimmedAlbum != null) {
            return if (detectExplicitLanguage(trimmedAlbum) == expected) {
                trimmedAlbum
            } else {
                val label = expected.replaceFirstChar { it.titlecase(Locale.ROOT) }
                "$trimmedAlbum ($label)"
            }
        }
        val fromTitle = FROM_QUOTED_REGEX.find(title)?.groupValues?.getOrNull(1)?.trim()
        if (!fromTitle.isNullOrBlank()) {
            return if (detectExplicitLanguage(fromTitle) == expected) {
                fromTitle
            } else {
                val label = expected.replaceFirstChar { it.titlecase(Locale.ROOT) }
                "$fromTitle ($label)"
            }
        }
        return null
    }

    /**
     * Returns `true` when [lyricsText] is compatible with [expectedLanguage].
     *
     * - If [expectedLanguage] is `null`: always returns `true`.
     * - If [lyricsText] is English / Romanized / Manglish (`< 15` Indic chars): returns `true`.
     * - If a conflicting Indic script accounts for `>= 20` chars or `>= 25%` of Indic chars
     *   while the expected script is absent or outnumbered: returns `false`.
     */
    fun isScriptCompatible(
        expectedLanguage: String?,
        lyricsText: String,
    ): Boolean {
        val expected = expectedLanguage?.trim()?.lowercase(Locale.ROOT)?.takeIf { it in SUPPORTED_LANGUAGES }
            ?: return true
        val plain = stripMarkup(lyricsText)
        if (plain.isBlank()) return true

        var malayalamCount = 0
        var tamilCount = 0
        var teluguCount = 0
        var hindiCount = 0
        var kannadaCount = 0

        for (ch in plain) {
            when (ch.code) {
                in 0x0D00..0x0D7F -> malayalamCount++
                in 0x0B80..0x0BFF -> tamilCount++
                in 0x0C00..0x0C7F -> teluguCount++
                in 0x0900..0x097F -> hindiCount++
                in 0x0C80..0x0CFF -> kannadaCount++
            }
        }

        val totalIndic = malayalamCount + tamilCount + teluguCount + hindiCount + kannadaCount
        if (totalIndic < MIN_TOTAL_INDIC_CHARS) return true

        val counts =
            mapOf(
                "malayalam" to malayalamCount,
                "tamil" to tamilCount,
                "telugu" to teluguCount,
                "hindi" to hindiCount,
                "kannada" to kannadaCount,
            )

        val expectedCount = counts[expected] ?: 0
        val conflictingMax = counts.filterKeys { it != expected }.values.maxOrNull() ?: 0
        if (conflictingMax == 0) return true

        val conflictingRatio = conflictingMax.toDouble() / totalIndic.toDouble()
        if (expectedCount == 0 && (conflictingMax >= CONFLICT_MIN_ABS_CHARS || conflictingRatio >= CONFLICT_MIN_RATIO)) {
            return false
        }
        if (conflictingMax >= CONFLICT_MIN_ABS_CHARS && conflictingMax > expectedCount) {
            return false
        }
        if (conflictingRatio >= CONFLICT_MIN_RATIO && conflictingMax >= expectedCount) {
            return false
        }
        return true
    }

    internal fun stripMarkup(lyricsText: String): String =
        lyricsText
            .replace(ENHANCED_TIMESTAMP_REGEX, " ")
            .replace(XML_TAG_REGEX, " ")
            .replace(LRC_TIMESTAMP_REGEX, " ")

    private fun detectExplicitLanguage(text: String): String? {
        val lower = text.lowercase(Locale.ROOT)
        for (lang in SUPPORTED_LANGUAGES) {
            val pattern = Regex("""(?<![\p{L}\p{N}])${Regex.escape(lang)}(?![\p{L}\p{N}])""")
            if (pattern.containsMatchIn(lower)) return lang
        }
        return null
    }

    private fun detectScriptLanguage(text: String): String? {
        for (ch in text) {
            when (ch.code) {
                in 0x0D00..0x0D7F -> return "malayalam"
                in 0x0B80..0x0BFF -> return "tamil"
                in 0x0C00..0x0C7F -> return "telugu"
                in 0x0900..0x097F -> return "hindi"
                in 0x0C80..0x0CFF -> return "kannada"
            }
        }
        return null
    }
}
