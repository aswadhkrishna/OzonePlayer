/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import moe.rukamori.archivetune.core.common.math.levenshteinDistance
import java.text.Normalizer
import kotlin.math.abs

data class CleanedLyricsQuery(
    val title: String,
    val artist: String,
    val fullCleanArtist: String,
    val primaryArtist: String,
    val album: String?,
    val variantTags: Set<String>,
)

object LyricsQueryNormalizer {
    private val COMBINING_MARKS_REGEX = Regex("""\p{M}+""")
    private val PAREN_BLOCK_REGEX = Regex("""(\([^()]*\)|\[[^\[\]]*\])""")
    private val TRAILING_NOISE_DASH_REGEX = Regex(
        """(?i)\s+[-–—]\s+(?:official\s+(?:music\s+|lyric\s+|video\s+)?(?:video|audio)|lyric(?:al)?(?:\s+video)?|full\s+(?:song|audio|video)|audio|video|hd|4k|visualizer|lyrics|topic)\b.*$""",
    )
    private val ARTIST_NOISE_REGEX = Regex("""(?i)(?:\s*-\s*topic\b|\bvevo\b|\bofficial\b)""")
    private val FEAT_SPLIT_REGEX = Regex("""(?i)\s*(?:\(|\[)?\b(?:feat\.?|ft\.?|featuring)\b\s*""")
    private val ARTIST_DELIM_REGEX = Regex("""(?i)\s*(?:[,&/;、+]|(?:\s+x\s+))\s*""")
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}\s]+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val NOISE_PAREN_HINT_REGEX = Regex(
        """(?i)\b(?:from\s+["'“”‘’]?|official|audio|video|lyric|lyrical|full\s+song|full\s+video|hd|4k|8k|visualizer|explicit|clean|prod\.?|remaster(?:ed)?|motion\s+picture|soundtrack|feat\.?|ft\.?|featuring)\b""",
    )

    private val ARTIST_STOP_WORDS = setOf("the", "dj", "mc", "official", "music", "topic", "vevo", "various", "artists")

    private val VARIANT_PATTERNS: List<Pair<String, Regex>> = listOf(
        "remix" to Regex("""(?i)\bremix(?:ed)?\b"""),
        "slowed" to Regex("""(?i)\bslowed\b"""),
        "reverb" to Regex("""(?i)\breverb\b"""),
        "lofi" to Regex("""(?i)\blo-?fi\b"""),
        "acoustic" to Regex("""(?i)\bacoustic\b"""),
        "live" to Regex("""(?i)\blive\b"""),
        "unplugged" to Regex("""(?i)\bunplugged\b"""),
        "instrumental" to Regex("""(?i)\binstrumental\b"""),
        "karaoke" to Regex("""(?i)\bkaraoke\b"""),
        "cover" to Regex("""(?i)\bcover\b"""),
        "afrobeat" to Regex("""(?i)\bafro-?beats?\b"""),
        "mashup" to Regex("""(?i)\bmash-?up\b"""),
        "spedup" to Regex("""(?i)\b(?:sped\s*up|speed\s*up|nightcore)\b"""),
        "acapella" to Regex("""(?i)\ba\s*capp?ella\b"""),
        "8d" to Regex("""(?i)\b8d\b"""),
    )

    private val HARD_CONFLICT_VARIANTS = setOf(
        "remix",
        "slowed",
        "reverb",
        "lofi",
        "acoustic",
        "live",
        "unplugged",
        "instrumental",
        "karaoke",
        "cover",
        "afrobeat",
        "mashup",
        "spedup",
        "acapella",
        "8d",
    )

    fun extractVariantTags(title: String): Set<String> {
        if (title.isBlank()) return emptySet()
        return buildSet {
            VARIANT_PATTERNS.forEach { (tag, regex) ->
                if (regex.containsMatchIn(title)) add(tag)
            }
        }
    }

    fun cleanTitle(rawTitle: String): String {
        if (rawTitle.isBlank()) return ""
        val beforePipe = rawTitle.substringBefore('|').trim().ifBlank { rawTitle.trim() }
        var cleaned = TRAILING_NOISE_DASH_REGEX.replace(beforePipe, "").trim()

        // Strip noise inside (...) / [...] while preserving variant tags like (Remix) or (Slowed & Reverb).
        cleaned = PAREN_BLOCK_REGEX.replace(cleaned) { match ->
            val inside = match.value.drop(1).dropLast(1)
            val hasPreservedVariant = extractVariantTags(inside).isNotEmpty()
            if (hasPreservedVariant) {
                match.value
            } else if (NOISE_PAREN_HINT_REGEX.containsMatchIn(inside)) {
                ""
            } else {
                match.value
            }
        }

        // Handle trailing "feat. ..." without parentheses cleanly if dangling
        cleaned = FEAT_SPLIT_REGEX.split(cleaned).firstOrNull()?.trim().orEmpty().ifBlank { cleaned }
        return cleaned.replace(MULTI_SPACE_REGEX, " ").trim(' ', '-', '–', '—')
    }

    fun extractArtistTokens(rawArtist: String): List<String> {
        if (rawArtist.isBlank()) return emptyList()
        val stripped = rawArtist
            .replace(ARTIST_NOISE_REGEX, " ")
            .replace(FEAT_SPLIT_REGEX, ", ")
            .replace(")", " ")
            .replace("]", " ")
        val seen = LinkedHashSet<String>()
        return stripped
            .split(ARTIST_DELIM_REGEX)
            .map { it.replace(MULTI_SPACE_REGEX, " ").trim() }
            .filter { token ->
                token.isNotBlank() &&
                    !token.equals("various artists", ignoreCase = true) &&
                    !token.equals("unknown artist", ignoreCase = true) &&
                    seen.add(token.lowercase())
            }
    }

    fun cleanArtist(rawArtist: String): Pair<String, String> {
        val tokens = extractArtistTokens(rawArtist)
        if (tokens.isEmpty()) {
            val trimmed = rawArtist.trim()
            return trimmed to trimmed
        }
        return tokens.joinToString(", ") to tokens.first()
    }

    fun cleanAlbum(rawAlbum: String?): String? {
        val trimmed = rawAlbum?.substringBefore('|')?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val cleaned = PAREN_BLOCK_REGEX.replace(trimmed) { match ->
            val inside = match.value.drop(1).dropLast(1)
            if (NOISE_PAREN_HINT_REGEX.containsMatchIn(inside) ||
                inside.contains("deluxe", ignoreCase = true) ||
                inside.contains("edition", ignoreCase = true)
            ) {
                ""
            } else {
                match.value
            }
        }.replace(MULTI_SPACE_REGEX, " ").trim()
        return cleaned.takeIf { it.isNotBlank() }
    }

    fun cleanQuery(
        rawTitle: String,
        rawArtist: String,
        rawAlbum: String? = null,
    ): CleanedLyricsQuery {
        val cleanedTitle = cleanTitle(rawTitle)
        val (fullArtist, primaryArtist) = cleanArtist(rawArtist)
        return CleanedLyricsQuery(
            title = cleanedTitle,
            artist = fullArtist,
            fullCleanArtist = fullArtist,
            primaryArtist = primaryArtist,
            album = cleanAlbum(rawAlbum),
            variantTags = extractVariantTags(rawTitle),
        )
    }

    fun normalizeComparable(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val noMarks = COMBINING_MARKS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX
            .replace(noMarks.lowercase(), " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private fun coreTitleComparable(rawOrCleanedTitle: String): String {
        val cleaned = cleanTitle(rawOrCleanedTitle)
        val withoutVariantParens = PAREN_BLOCK_REGEX.replace(cleaned) { match ->
            val inside = match.value.drop(1).dropLast(1)
            if (extractVariantTags(inside).isNotEmpty()) "" else match.value
        }
        var normalized = normalizeComparable(withoutVariantParens)
        if (normalized.isNotBlank()) {
            // Also strip trailing bare variant words from normalized string for core comparison
            val tokens = normalized.split(' ').filter { it.isNotBlank() }
            val stripped = tokens.dropLastWhile { token ->
                VARIANT_PATTERNS.any { (tag, rx) ->
                    token == tag || rx.matches(token) || token == "up" || token == "sped" || token == "lo" || token == "fi"
                }
            }
            if (stripped.isNotEmpty()) {
                normalized = stripped.joinToString(" ")
            }
        }
        return normalized.ifBlank { normalizeComparable(cleaned) }
    }

    fun variantsCompatible(
        queryTitle: String,
        candidateTitle: String,
    ): Boolean {
        val qVariants = extractVariantTags(queryTitle).intersect(HARD_CONFLICT_VARIANTS)
        val cVariants = extractVariantTags(candidateTitle).intersect(HARD_CONFLICT_VARIANTS)
        if (qVariants.isEmpty() && cVariants.isEmpty()) return true
        if (qVariants.isEmpty() != cVariants.isEmpty()) return false
        return qVariants.any { it in cVariants } && cVariants.none { it !in qVariants }
    }

    fun titlesMatch(
        queryTitle: String,
        candidateTitle: String,
    ): Boolean = titleSimilarity(queryTitle, candidateTitle) >= 0.70

    fun titleSimilarity(
        queryTitle: String,
        candidateTitle: String,
    ): Double {
        if (!variantsCompatible(queryTitle, candidateTitle)) return 0.0
        val qCore = coreTitleComparable(queryTitle)
        val cCore = coreTitleComparable(candidateTitle)
        if (qCore.isBlank() || cCore.isBlank()) return 0.0
        if (qCore == cCore) return 1.0

        val qCompact = qCore.replace(" ", "")
        val cCompact = cCore.replace(" ", "")
        if (qCompact == cCompact) return 0.98

        val qTokens = qCore.split(' ').filter { it.isNotBlank() }.toSet()
        val cTokens = cCore.split(' ').filter { it.isNotBlank() }.toSet()
        if (qTokens.isEmpty() || cTokens.isEmpty()) return 0.0

        var matchedCount = 0
        for (qt in qTokens) {
            if (cTokens.any { ct -> tokensMatch(qt, ct) }) {
                matchedCount++
            }
        }
        val overlap = matchedCount.toDouble() / maxOf(qTokens.size, cTokens.size).toDouble()

        val maxLen = maxOf(qCompact.length, cCompact.length)
        val editSim = if (maxLen > 0) 1.0 - (levenshteinDistance(qCompact, cCompact).toDouble() / maxLen) else 0.0

        return maxOf(overlap, if (editSim >= 0.82) editSim else 0.0)
    }

    fun artistsMatch(
        queryArtist: String,
        candidateArtist: String,
    ): Boolean = artistSimilarity(queryArtist, candidateArtist) >= 0.65

    fun artistSimilarity(
        queryArtist: String,
        candidateArtist: String,
    ): Double {
        if (queryArtist.isBlank() || candidateArtist.isBlank()) return 0.75
        val qArtists = extractArtistTokens(queryArtist).map(::normalizeComparable).filter { it.isNotBlank() }
        val cArtists = extractArtistTokens(candidateArtist).map(::normalizeComparable).filter { it.isNotBlank() }
        if (qArtists.isEmpty() || cArtists.isEmpty()) return 0.75

        var bestScore = 0.0
        for (qa in qArtists) {
            for (ca in cArtists) {
                if (qa == ca) return 1.0
                val qaCompact = qa.replace(" ", "")
                val caCompact = ca.replace(" ", "")
                if (qaCompact == caCompact) return 0.96

                val qWords = qa.split(' ').filter { it.isNotBlank() && it !in ARTIST_STOP_WORDS }
                val cWords = ca.split(' ').filter { it.isNotBlank() && it !in ARTIST_STOP_WORDS }
                if (qWords.isEmpty() || cWords.isEmpty()) continue

                val matchedWords = qWords.count { qw -> cWords.any { cw -> tokensMatch(qw, cw) } }
                val ratio = matchedWords.toDouble() / maxOf(qWords.size, cWords.size).toDouble()
                val minSubsetMatch = matchedWords == minOf(qWords.size, cWords.size) && minOf(qWords.size, cWords.size) >= 1 &&
                    matchedWords.toDouble() / maxOf(qWords.size, cWords.size).toDouble() >= 0.5
                val fullArtistContainment = (qaCompact.length >= 4 && caCompact.contains(qaCompact)) ||
                    (caCompact.length >= 4 && qaCompact.contains(caCompact))

                val pairScore = when {
                    matchedWords == qWords.size && matchedWords == cWords.size -> 0.95
                    ratio >= 0.65 || minSubsetMatch || fullArtistContainment -> maxOf(ratio, 0.75)
                    else -> {
                        val maxLen = maxOf(qaCompact.length, caCompact.length)
                        val edit = if (maxLen >= 5) 1.0 - (levenshteinDistance(qaCompact, caCompact).toDouble() / maxLen) else 0.0
                        if (edit >= 0.80) edit else 0.0
                    }
                }
                if (pairScore > bestScore) bestScore = pairScore
            }
        }
        return bestScore
    }

    fun durationMatches(
        queryDurationSec: Int,
        candidateDurationSec: Int,
        maxDeltaSec: Int = 6,
    ): Boolean {
        if (queryDurationSec <= 0 || candidateDurationSec <= 0) return true
        return abs(queryDurationSec - candidateDurationSec) <= maxDeltaSec
    }

    fun isStrictMatch(
        queryTitle: String,
        queryArtist: String,
        queryDurationSec: Int,
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationSec: Int,
        maxDurationDeltaSec: Int = 6,
    ): Boolean {
        if (!variantsCompatible(queryTitle, candidateTitle)) return false
        if (!durationMatches(queryDurationSec, candidateDurationSec, maxDurationDeltaSec)) return false
        if (titleSimilarity(queryTitle, candidateTitle) < 0.70) return false
        if (queryArtist.isNotBlank() && candidateArtist.isNotBlank()) {
            if (!artistsMatch(queryArtist, candidateArtist)) return false
        }
        return true
    }

    fun matchScore(
        queryTitle: String,
        queryArtist: String,
        queryDurationSec: Int,
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationSec: Int,
    ): Double {
        val titleSim = titleSimilarity(queryTitle, candidateTitle)
        val artistSim = if (queryArtist.isNotBlank() && candidateArtist.isNotBlank()) {
            artistSimilarity(queryArtist, candidateArtist)
        } else {
            0.75
        }
        val durationBonus = if (queryDurationSec > 0 && candidateDurationSec > 0) {
            val delta = abs(queryDurationSec - candidateDurationSec)
            when {
                delta <= 2 -> 0.25
                delta <= 4 -> 0.15
                delta <= 6 -> 0.05
                else -> -0.50
            }
        } else {
            0.0
        }
        return (titleSim * 0.55) + (artistSim * 0.45) + durationBonus
    }

    private fun tokensMatch(
        a: String,
        b: String,
    ): Boolean {
        if (a == b) return true
        val minLen = minOf(a.length, b.length)
        return minLen >= 5 && levenshteinDistance(a, b) <= 1
    }
}
