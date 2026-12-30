/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import java.util.Locale

/**
 * Enforcement tier for lyrics script/language validation:
 * - [EXPLICIT_LOCK] (Level 1): Explicit dub tag or Indic script in title/album
 *   (e.g. `Badass (From "Leo (Malayalam)")`). Conflicting Indic scripts are HARD REJECTED.
 * - [SOFT_HINT] (Level 2): Noisy/external audio metadata hint (e.g. JioSaavn `language`).
 *   Matching scripts are strongly preferred, but conflicting scripts are deferred as a
 *   fallback rather than dropped completely if no matching lyrics exist on any provider.
 */
enum class LanguageEnforcementLevel {
    NONE,
    EXPLICIT_LOCK,
    SOFT_HINT,
}

data class LanguageExpectation(
    val language: String?,
    val level: LanguageEnforcementLevel,
)

enum class ScriptDecision {
    ACCEPT,
    DEFER_FALLBACK,
    HARD_REJECT,
}

data class CleanFallbackQuery(
    val title: String,
    val artist: String,
    val album: String? = null,
)

data class TieredLyricsCandidate(
    val providerName: String,
    val providerIndex: Int,
    val lyrics: String,
    val quality: Int,
    val decision: ScriptDecision,
)

/**
 * Pure-Kotlin language & script guard for lyrics resolution.
 *
 * Prevents explicitly regional tracks (e.g. `Badass (From "Leo (Malayalam)")`)
 * from accepting or caching conflicting Indic-script lyrics (e.g. Hindi Devanagari)
 * while still allowing English / Manglish / Romanized lyrics and gracefully
 * falling back on noisy Level-2 audio metadata hints.
 */
object LyricsLanguageGuard {
    private const val MIN_TOTAL_INDIC_CHARS = 15
    private const val CONFLICT_MIN_ABS_CHARS = 20
    private const val CONFLICT_MIN_RATIO = 0.25

    private val SUPPORTED_LANGUAGES =
        listOf("malayalam", "tamil", "telugu", "hindi", "kannada")

    private val SHORT_CODE_LANGUAGE_MAP =
        mapOf(
            "mal" to "malayalam",
            "tam" to "tamil",
            "tel" to "telugu",
            "kan" to "kannada",
            "hin" to "hindi",
        )

    private val SHORT_LANG_CODE_REGEX =
        Regex(
            """(?:\(\s*(mal|tam|tel|kan|hin)\s*\)|\[\s*(mal|tam|tel|kan|hin)\s*\]|[-–—|_·/]\s*(mal|tam|tel|kan|hin)(?=$|[\s\)\]\-–—|_·/.,])|\s(mal|tam|tel|kan|hin)\s*$)""",
            RegexOption.IGNORE_CASE,
        )

    private val FROM_QUOTED_REGEX =
        Regex("""[\(\[]\s*from\s+["'“”‘’]([^"'“”‘’]+)["'“”‘’]\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val FROM_UNQUOTED_REGEX =
        Regex("""[\(\[]\s*from\s+([^\]\)]+?)[\)\]]""", RegexOption.IGNORE_CASE)
    private val LANG_TAG_REGEX =
        Regex("""[\(\[](?:malayalam|tamil|telugu|hindi|kannada|punjabi|bengali|marathi)(?:\s+version)?[\)\]]""", RegexOption.IGNORE_CASE)
    private val NOISE_PAREN_REGEX =
        Regex("""[\(\[](?:official\s+(?:music\s+|lyric\s+|video\s+)?(?:video|audio)|lyric(?:al)?(?:\s+video)?|full\s+(?:song|video|audio)|visualizer|video\s+song|audio\s+song|hd|4k|8k|remaster(?:ed)?|explicit|clean)[\)\]]""", RegexOption.IGNORE_CASE)
    private val TRAILING_NOISE_DASH_REGEX =
        Regex("""\s*[-–—]\s*(?:official\s+(?:music\s+|lyric\s+)?(?:video|audio)|lyric(?:al)?(?:\s+video)?|full\s+(?:song|video|audio)|audio|video|hd|4k|visualizer|lyrics|malayalam|tamil|telugu|hindi|kannada)(?:\s+version)?\s*$""", RegexOption.IGNORE_CASE)
    private val TRAILING_BARE_LANG_REGEX =
        Regex("""\s+(?:malayalam|tamil|telugu|hindi|kannada|punjabi|bengali|marathi)(?:\s+version)?\s*$""", RegexOption.IGNORE_CASE)
    private val ARTIST_SPLIT_REGEX =
        Regex("""(?i)\s*(?:,|;|&|/|\bfeat(?:uring)?\.?\b|\bft\.?\b|\bwith\b)\s*""")
    private val ARTIST_NOISE_REGEX =
        Regex("""(?i)\s*-\s*topic\b|\bvevo\b""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val XML_TAG_REGEX = Regex("""<[^>]+>""")
    private val LRC_TIMESTAMP_REGEX = Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?\]""")
    private val ENHANCED_TIMESTAMP_REGEX = Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""")

    /**
     * Resolves a tiered [LanguageExpectation]:
     * - Explicit tag/script in [title] or [album] -> [LanguageEnforcementLevel.EXPLICIT_LOCK] (Level 1).
     * - Otherwise, valid [softMetadataLanguage] (e.g. JioSaavn `language`) -> [LanguageEnforcementLevel.SOFT_HINT] (Level 2).
     * - Otherwise -> [LanguageEnforcementLevel.NONE].
     */
    fun resolveExpectation(
        title: String,
        album: String?,
        softMetadataLanguage: String? = null,
    ): LanguageExpectation {
        val explicitLang = extractExpectedLanguage(title, album)
        if (explicitLang != null) {
            return LanguageExpectation(language = explicitLang, level = LanguageEnforcementLevel.EXPLICIT_LOCK)
        }
        val softLang = normalizeSupportedLanguage(softMetadataLanguage)
        if (softLang != null) {
            return LanguageExpectation(language = softLang, level = LanguageEnforcementLevel.SOFT_HINT)
        }
        return LanguageExpectation(language = null, level = LanguageEnforcementLevel.NONE)
    }

    /**
     * Extracts the explicit expected language (`"malayalam"`, `"tamil"`, `"telugu"`,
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
     * Builds a simplified Pass-2 fallback query by stripping `(From "...")`, nested
     * language tags, video noise suffixes, secondary artists, and album hints.
     * Returns `null` if the simplified query is identical to the primary query.
     */
    fun buildCleanFallbackQuery(
        rawTitle: String,
        rawArtists: String,
        rawAlbum: String?,
    ): CleanFallbackQuery? {
        var cleanTitle = rawTitle.substringBefore('|').trim()
        cleanTitle = FROM_QUOTED_REGEX.replace(cleanTitle, " ")
        cleanTitle = FROM_UNQUOTED_REGEX.replace(cleanTitle, " ")
        repeat(3) {
            val next =
                cleanTitle
                    .let { NOISE_PAREN_REGEX.replace(it, " ") }
                    .let { LANG_TAG_REGEX.replace(it, " ") }
                    .let { TRAILING_NOISE_DASH_REGEX.replace(it, " ") }
            if (next == cleanTitle) return@repeat
            cleanTitle = next
        }
        cleanTitle = TRAILING_BARE_LANG_REGEX.replace(cleanTitle, " ")
        cleanTitle = cleanTitle.replace(WHITESPACE_REGEX, " ").trim(' ', '-', '–', '—', '"', '\'')
        if (cleanTitle.isBlank()) return null

        val primaryArtist =
            rawArtists
                .replace(ARTIST_NOISE_REGEX, " ")
                .split(ARTIST_SPLIT_REGEX)
                .map { it.replace(WHITESPACE_REGEX, " ").trim() }
                .firstOrNull { it.isNotBlank() }
                ?: rawArtists.trim()

        val titleChanged = !cleanTitle.equals(rawTitle.trim(), ignoreCase = true)
        val artistChanged = !primaryArtist.equals(rawArtists.trim(), ignoreCase = true)
        val albumWasPresent = !rawAlbum.isNullOrBlank()
        if (!titleChanged && !artistChanged && !albumWasPresent) return null

        return CleanFallbackQuery(
            title = cleanTitle,
            artist = primaryArtist,
            album = null,
        )
    }

    /**
     * Evaluates a provider's lyrics text against a tiered [LanguageExpectation].
     */
    fun evaluateScriptDecision(
        expectation: LanguageExpectation,
        lyricsText: String,
    ): ScriptDecision {
        if (expectation.language == null || expectation.level == LanguageEnforcementLevel.NONE) {
            return ScriptDecision.ACCEPT
        }
        if (isScriptCompatible(expectation.language, lyricsText)) {
            return ScriptDecision.ACCEPT
        }
        return when (expectation.level) {
            LanguageEnforcementLevel.EXPLICIT_LOCK -> ScriptDecision.HARD_REJECT
            LanguageEnforcementLevel.SOFT_HINT -> ScriptDecision.DEFER_FALLBACK
            LanguageEnforcementLevel.NONE -> ScriptDecision.ACCEPT
        }
    }

    /**
     * Picks the best candidate respecting tiered enforcement:
     * 1. Prefer highest-quality [ScriptDecision.ACCEPT] candidate (ties broken by lower [TieredLyricsCandidate.providerIndex]).
     * 2. Only if zero [ScriptDecision.ACCEPT] candidates exist, return highest-quality [ScriptDecision.DEFER_FALLBACK].
     * 3. Never return [ScriptDecision.HARD_REJECT].
     */
    fun selectBestTieredCandidate(candidates: List<TieredLyricsCandidate>): TieredLyricsCandidate? {
        val accepted =
            candidates
                .filter { it.decision == ScriptDecision.ACCEPT }
                .sortedWith(
                    compareByDescending<TieredLyricsCandidate> { it.quality }
                        .thenBy { it.providerIndex },
                )
        if (accepted.isNotEmpty()) return accepted.first()

        return candidates
            .filter { it.decision == ScriptDecision.DEFER_FALLBACK }
            .sortedWith(
                compareByDescending<TieredLyricsCandidate> { it.quality }
                    .thenBy { it.providerIndex },
            )
            .firstOrNull()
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
        val expected = normalizeSupportedLanguage(expectedLanguage) ?: return true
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

    private fun normalizeSupportedLanguage(raw: String?): String? {
        val lower = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (lower.isEmpty()) return null
        return SUPPORTED_LANGUAGES.firstOrNull { lower == it || lower.startsWith(it) }
    }

    private fun detectExplicitLanguage(text: String): String? {
        val lower = text.lowercase(Locale.ROOT)
        for (lang in SUPPORTED_LANGUAGES) {
            val pattern = Regex("""(?<![\p{L}\p{N}])${Regex.escape(lang)}(?![\p{L}\p{N}])""")
            if (pattern.containsMatchIn(lower)) return lang
        }
        val shortMatch =
            SHORT_LANG_CODE_REGEX.find(lower)
                ?.groupValues
                ?.drop(1)
                ?.firstOrNull { it.isNotEmpty() }
        if (shortMatch != null) {
            SHORT_CODE_LANGUAGE_MAP[shortMatch]?.let { return it }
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
