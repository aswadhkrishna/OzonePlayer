/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.language

import java.util.Locale
import kotlin.math.abs

enum class AudioLanguage(
    val code: String,
    val label: String,
    val keywords: List<String>,
) {
    MALAYALAM(code = "ML", label = "Malayalam", keywords = listOf("malayalam", "mal")),
    TAMIL(code = "TA", label = "Tamil", keywords = listOf("tamil", "tam")),
    TELUGU(code = "TE", label = "Telugu", keywords = listOf("telugu", "tel")),
    HINDI(code = "HI", label = "Hindi", keywords = listOf("hindi")),
    KANNADA(code = "KN", label = "Kannada", keywords = listOf("kannada", "kan")),
}

data class TrackLanguageContext(
    val rawTitle: String,
    val cleanTitle: String,
    val movieName: String?,
    val artists: List<String>,
    val durationMs: Long,
    val currentLanguage: AudioLanguage?,
    val songId: String = "",
    val isExplicitMovieContext: Boolean = false,
)

data class LanguageCandidate(
    val songId: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationMs: Long,
    val thumbnailUrl: String? = null,
)

data class LanguageVersionMatch(
    val language: AudioLanguage,
    val songId: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationMs: Long,
    val thumbnailUrl: String? = null,
    val score: Int,
)

/**
 * Pure-Kotlin matching and scoring engine for discovering genuine multi-language
 * dubbed versions of a playing track (e.g. Malayalam/Tamil/Telugu/Hindi/Kannada
 * soundtrack editions) with strict anti-junk filtering.
 *
 * Zero Android dependencies — fully unit-testable on the JVM.
 */
object SongLanguageMatcher {
    const val MIN_ACCEPTANCE_SCORE = 60
    const val MAX_DURATION_DELTA_MS = 4_500L
    const val MAX_DIFFERENT_TITLE_DURATION_DELTA_MS = 1_500L
    const val MIN_PHONETIC_MODE_A_SIMILARITY = 0.58f
    const val TIGHT_DURATION_MODE_A_SIMILARITY = 0.72f
    const val MIN_LOOKUP_DURATION_MS = 45_000L
    const val MAX_LOOKUP_DURATION_MS = 720_000L
    private const val END_GUARD_MS = 1_500L

    internal data class EvaluatedCandidate(
        val candidate: LanguageCandidate,
        val score: Int,
        val isModeA: Boolean,
        val normalizedTitleKey: String,
        val durationDeltaMs: Long,
    )

    private val FROM_QUOTED_REGEX =
        Regex("""[\(\[]\s*from\s+["'“”‘’]([^"'“”‘’]+)["'“”‘’]\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val FROM_UNQUOTED_REGEX =
        Regex("""[\(\[]\s*from\s+([^\]\)]+?)[\)\]]""", RegexOption.IGNORE_CASE)
    private val PIPE_SUFFIX_REGEX = Regex("""\s*\|\s*([^|]+)$""")
    private val PAREN_LANG_REGEX =
        Regex("""[\(\[]([^\)\]]*(?:malayalam|tamil|telugu|hindi|kannada|mal|tam|tel|kan)(?:\s+version)?[^\)\]]*)[\)\]]""", RegexOption.IGNORE_CASE)
    private val DASH_LANG_REGEX =
        Regex("""\s*[-–—]\s*(?:malayalam|tamil|telugu|hindi|kannada)(?:\s+version)?\s*$""", RegexOption.IGNORE_CASE)
    private val NOISE_SUFFIX_REGEX =
        Regex(
            """\s*(?:[\(\[](?:full\s+video|lyrical(?:\s+video)?|official\s+(?:audio|video|lyric\s+video|music\s+video)|video\s+song|audio\s+song|song|audio|hd|4k|original\s+motion\s+picture\s+soundtrack|ost)[\)\]]|[-–—]\s*(?:full\s+video|lyrical(?:\s+video)?|official\s+(?:audio|video)|video\s+song|song|audio)\s*$)""",
            RegexOption.IGNORE_CASE,
        )
    private val TRAILING_NOISE_WORDS_REGEX =
        Regex("""\s+(?:full\s+video|lyrical(?:\s+video)?|official\s+(?:audio|video)|video\s+song|song)\s*$""", RegexOption.IGNORE_CASE)
    private val ALBUM_STRIP_REGEX =
        Regex(
            """\s*[\(\[](?:malayalam|tamil|telugu|hindi|kannada|original\s+motion\s+picture\s+soundtrack|ost|soundtrack|motion\s+picture\s+soundtrack)[^\)\]]*[\)\]]""",
            RegexOption.IGNORE_CASE,
        )
    private val ALBUM_DASH_LANG_REGEX =
        Regex("""\s*[-–—]\s*(?:malayalam|tamil|telugu|hindi|kannada|original\s+motion\s+picture\s+soundtrack|ost)\s*$""", RegexOption.IGNORE_CASE)
    private val SOUNDTRACK_MARKER_REGEX =
        Regex("""\b(?:original\s+motion\s+picture\s+soundtrack|soundtrack|ost)\b""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val JUNK_TOKENS =
        listOf(
            "slowed",
            "reverb",
            "8d",
            "lofi",
            "lo-fi",
            "remix",
            "dj",
            "mashup",
            "cover",
            "karaoke",
            "instrumental",
            "ringtone",
            "whatsapp status",
            "jukebox",
            "nonstop",
            "teaser",
            "trailer",
            "bgm",
            "shorts",
            "sped up",
            "nightcore",
        )

    private val STOP_WORDS =
        setOf(
            "the", "a", "an", "of", "in", "on", "to", "for", "and", "or", "by", "with", "at",
            "from", "part", "vol", "song", "songs", "audio", "video", "official", "lyrical",
            "full", "version", "ost", "soundtrack", "original", "motion", "picture", "music",
            "malayalam", "tamil", "telugu", "hindi", "kannada", "mal", "tam", "tel", "kan",
            "feat", "ft", "movie", "film",
        )

    private val KNOWN_COMPOSER_HINTS =
        setOf(
            "anirudh", "sushin", "rahman", "thaman", "keeravaani", "devi sri prasad", "dsp",
            "ilaiyaraaja", "ilayaraja", "yuvan", "harris", "santhosh narayanan", "gv prakash",
            "hesam", "hesham", "jakes", "deepak dev", "gopi sundar", "shaan rahman",
            "pritam", "vishal-shekhar", "amit trivedi", "shankar-ehsaan-loy", "ravi basrur",
            "ajaneesh", "charan raj", "arjun janya", "mickey j meyer", "vishal chandrashekhar",
            "sam cs", "saish", "yash", "kalyani", "sid sriram", "shreya ghoshal", "arijit",
        )

    fun extractTrackContext(
        title: String,
        album: String?,
        artists: List<String>,
        durationMs: Long = 0L,
        songId: String = "",
    ): TrackLanguageContext {
        val rawTitle = title.trim()
        val movieFromTitle = extractMovieFromTitle(rawTitle)
        val movieFromAlbum = album?.let(::cleanAlbumMovieName)?.takeIf { it.isNotBlank() }
        val movieName = movieFromTitle ?: movieFromAlbum

        val cleanTitle = cleanSongTitle(rawTitle)
        val combinedMeta = listOfNotNull(rawTitle, album).joinToString(" ")
        val currentLanguage =
            detectLanguageFromKeywords(combinedMeta)
                ?: detectLanguageFromScript(rawTitle)
                ?: album?.let(::detectLanguageFromScript)

        val isExplicitMovieContext =
            movieFromTitle != null ||
                (album != null && (SOUNDTRACK_MARKER_REGEX.containsMatchIn(album) || detectLanguageFromKeywords(album) != null))

        return TrackLanguageContext(
            rawTitle = rawTitle,
            cleanTitle = cleanTitle.ifBlank { rawTitle },
            movieName = movieName,
            artists = artists.map { it.trim() }.filter { it.isNotEmpty() },
            durationMs = durationMs.coerceAtLeast(0L),
            currentLanguage = currentLanguage,
            songId = songId.trim(),
            isExplicitMovieContext = isExplicitMovieContext,
        )
    }

    fun computePhoneticTitleSimilarity(
        a: String,
        b: String,
    ): Float {
        val normA = normalizePhonetic(a)
        val normB = normalizePhonetic(b)
        if (normA.isEmpty() || normB.isEmpty()) return 0f
        if (normA == normB) return 1f
        val fullSim = normalizedLevenshteinSimilarity(normA, normB)
        val skelA = consonantSkeleton(normA)
        val skelB = consonantSkeleton(normB)
        val skelSim =
            if (skelA.length >= 3 && skelB.length >= 3) {
                normalizedLevenshteinSimilarity(skelA, skelB)
            } else {
                0f
            }
        return if (fullSim >= 0.45f) maxOf(fullSim, skelSim) else fullSim
    }

    internal fun evaluateCandidate(
        origin: TrackLanguageContext,
        candidate: LanguageCandidate,
        targetLanguage: AudioLanguage,
    ): EvaluatedCandidate? {
        if (candidate.songId.isBlank()) return null
        if (origin.songId.isNotBlank() && candidate.songId == origin.songId) return null

        // Hard junk token filter (only reject tokens absent from the original track title).
        val originLower = origin.rawTitle.lowercase(Locale.ROOT)
        val candTitleLower = candidate.title.lowercase(Locale.ROOT)
        for (junk in JUNK_TOKENS) {
            if (containsPhrase(candTitleLower, junk) && !containsPhrase(originLower, junk)) {
                return null
            }
        }

        val candCombined = listOfNotNull(candidate.title, candidate.album).joinToString(" ")
        val explicitCandLang =
            detectLanguageFromKeywords(candCombined)
                ?: detectLanguageFromScript(candidate.title)
                ?: candidate.album?.let(::detectLanguageFromScript)

        // Hard reject if candidate explicitly signals a DIFFERENT language or lacks target language signal.
        if (explicitCandLang == null || explicitCandLang != targetLanguage) {
            return null
        }

        val bothDurationsKnown = origin.durationMs > 0L && candidate.durationMs > 0L
        val durationDeltaMs = if (bothDurationsKnown) abs(candidate.durationMs - origin.durationMs) else Long.MAX_VALUE

        val originArtistTokens = extractTokens(origin.artists.joinToString(" "))
        val candArtistTokens = extractTokens(candidate.artists.joinToString(" "))
        val hasArtistOverlap = originArtistTokens.isNotEmpty() && originArtistTokens.any { it in candArtistTokens }

        val candMovie = extractMovieFromTitle(candidate.title) ?: candidate.album?.let(::cleanAlbumMovieName)
        val candCleanTitle = cleanSongTitle(candidate.title)
        val originMovieTokens = origin.movieName?.let(::extractTokens).orEmpty()
        val candMovieTokens = candMovie?.let(::extractTokens).orEmpty()
        val hasMovieMatch =
            originMovieTokens.isNotEmpty() &&
                candMovieTokens.isNotEmpty() &&
                originMovieTokens.any { it in candMovieTokens }

        val phoneticTitleSim = computePhoneticTitleSimilarity(origin.cleanTitle, candCleanTitle)
        val isModeA = phoneticTitleSim >= MIN_PHONETIC_MODE_A_SIMILARITY

        val score =
            if (isModeA) {
                // Mode A — Cognate / Same Title: allow up to 4.5s delta and require >= 1 context anchor.
                if (bothDurationsKnown && durationDeltaMs > MAX_DURATION_DELTA_MS) return null
                val hasTightDurationAnchor =
                    bothDurationsKnown &&
                        durationDeltaMs <= 2_000L &&
                        phoneticTitleSim >= TIGHT_DURATION_MODE_A_SIMILARITY
                if (!hasMovieMatch && !hasArtistOverlap && !hasTightDurationAnchor) return null

                var s = 35 + 30 // Language + Mode A phonetic title bonus
                if (bothDurationsKnown) {
                    s += if (durationDeltaMs <= 2_000L) 20 else 10
                }
                if (hasMovieMatch) s += 10
                if (hasArtistOverlap) s += 10
                s.coerceIn(0, 100)
            } else {
                // Mode B — Different Dubbed Title (e.g. Naatu Naatu <-> Karinthol):
                // Enforce ALL 3 strict master-stem locks so unrelated soundtrack songs NEVER pass.
                if (!bothDurationsKnown || durationDeltaMs > MAX_DIFFERENT_TITLE_DURATION_DELTA_MS) return null
                if (!hasMovieMatch) return null
                if (!hasArtistOverlap) return null
                (35 + 25 + 20 + 15).coerceIn(0, 100)
            }

        return EvaluatedCandidate(
            candidate = candidate,
            score = score,
            isModeA = isModeA,
            normalizedTitleKey = normalizePhonetic(candCleanTitle),
            durationDeltaMs = if (bothDurationsKnown) durationDeltaMs else Long.MAX_VALUE,
        )
    }

    fun scoreCandidate(
        origin: TrackLanguageContext,
        candidate: LanguageCandidate,
        targetLanguage: AudioLanguage,
    ): Int = evaluateCandidate(origin, candidate, targetLanguage)?.score ?: -1

    fun pickBestVersions(
        origin: TrackLanguageContext,
        candidatesByLanguage: Map<AudioLanguage, List<LanguageCandidate>>,
    ): List<LanguageVersionMatch> {
        val matches = mutableListOf<LanguageVersionMatch>()
        for (language in AudioLanguage.entries) {
            if (language == origin.currentLanguage) continue
            val evaluated =
                candidatesByLanguage[language]
                    .orEmpty()
                    .mapNotNull { evaluateCandidate(origin, it, language) }
                    .filter { it.score >= MIN_ACCEPTANCE_SCORE }
            if (evaluated.isEmpty()) continue

            val modeACandidates = evaluated.filter { it.isModeA }
            val chosen =
                if (modeACandidates.isNotEmpty()) {
                    // Prefer Mode A (title-matched) over Mode B; break ties by tighter duration.
                    modeACandidates.sortedWith(
                        compareByDescending<EvaluatedCandidate> { it.score }
                            .thenBy { it.durationDeltaMs },
                    ).first()
                } else {
                    // Collision guard: reject ALL Mode B hits if 2+ distinct songs tie within <= 1.5s.
                    val distinctTitles = evaluated.map { it.normalizedTitleKey }.filter { it.isNotEmpty() }.toSet()
                    if (distinctTitles.size >= 2) {
                        continue
                    }
                    evaluated.sortedWith(
                        compareByDescending<EvaluatedCandidate> { it.score }
                            .thenBy { it.durationDeltaMs },
                    ).first()
                }

            val cand = chosen.candidate
            matches +=
                LanguageVersionMatch(
                    language = language,
                    songId = cand.songId,
                    title = cand.title,
                    artists = cand.artists,
                    album = cand.album,
                    durationMs = cand.durationMs,
                    thumbnailUrl = cand.thumbnailUrl,
                    score = chosen.score,
                )
        }
        return matches.sortedBy { it.language.ordinal }
    }

    fun shouldLookupLanguages(
        songId: String,
        isLocal: Boolean,
        isDualPlayActive: Boolean,
        durationMs: Long,
        context: TrackLanguageContext,
    ): Boolean {
        if (isLocal || isDualPlayActive || songId.isBlank()) return false
        if (durationMs > 0L && (durationMs < MIN_LOOKUP_DURATION_MS || durationMs > MAX_LOOKUP_DURATION_MS)) {
            return false
        }
        if (context.currentLanguage != null) return true
        if (context.isExplicitMovieContext) return true
        val artistBlob = context.artists.joinToString(" ").lowercase(Locale.ROOT)
        return KNOWN_COMPOSER_HINTS.any { artistBlob.contains(it) }
    }

    fun targetLanguagesFor(origin: TrackLanguageContext): List<AudioLanguage> =
        AudioLanguage.entries.filter { it != origin.currentLanguage }

    fun buildPrimaryQuery(
        origin: TrackLanguageContext,
        targetLanguage: AudioLanguage,
    ): String {
        val parts =
            if (!origin.movieName.isNullOrBlank()) {
                listOf(origin.cleanTitle, origin.movieName, targetLanguage.label)
            } else {
                listOf(origin.cleanTitle, origin.artists.firstOrNull().orEmpty(), targetLanguage.label)
            }
        return parts.filter { it.isNotBlank() }.joinToString(" ").replace(WHITESPACE_REGEX, " ").trim()
    }

    fun buildFallbackMovieQuery(
        origin: TrackLanguageContext,
        targetLanguage: AudioLanguage,
    ): String? {
        val movie = origin.movieName?.takeIf { it.isNotBlank() } ?: return null
        return "$movie ${targetLanguage.label} song".replace(WHITESPACE_REGEX, " ").trim()
    }

    fun computeSafeResumePositionMs(
        currentPositionMs: Long,
        targetDurationMs: Long,
    ): Long {
        val safePos = currentPositionMs.coerceAtLeast(0L)
        if (targetDurationMs <= 0L) return safePos
        val maxPos = (targetDurationMs - END_GUARD_MS).coerceAtLeast(0L)
        return safePos.coerceIn(0L, maxPos)
    }

    fun detectLanguageFromKeywords(text: String): AudioLanguage? {
        val normalized = text.lowercase(Locale.ROOT)
        // Prefer full language names first so short codes ("mal"/"tam"/"tel"/"kan") never shadow them.
        for (lang in AudioLanguage.entries) {
            if (containsPhrase(normalized, lang.label.lowercase(Locale.ROOT))) {
                return lang
            }
        }
        for (lang in AudioLanguage.entries) {
            for (keyword in lang.keywords) {
                if (keyword == lang.label.lowercase(Locale.ROOT)) continue
                if (containsBracketedOrDelimitedCode(normalized, keyword)) {
                    return lang
                }
            }
        }
        return null
    }

    fun detectLanguageFromScript(text: String): AudioLanguage? {
        for (ch in text) {
            when (ch.code) {
                in 0x0D00..0x0D7F -> return AudioLanguage.MALAYALAM
                in 0x0B80..0x0BFF -> return AudioLanguage.TAMIL
                in 0x0C00..0x0C7F -> return AudioLanguage.TELUGU
                in 0x0900..0x097F -> return AudioLanguage.HINDI
                in 0x0C80..0x0CFF -> return AudioLanguage.KANNADA
            }
        }
        return null
    }

    private fun extractMovieFromTitle(rawTitle: String): String? {
        FROM_QUOTED_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        FROM_UNQUOTED_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        PIPE_SUFFIX_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)?.let(::cleanAlbumMovieName)?.takeIf { it.isNotBlank() }?.let { return it }
        return null
    }

    private fun cleanAlbumMovieName(album: String): String {
        var working = album.trim()
        working = ALBUM_STRIP_REGEX.replace(working, "")
        working = ALBUM_DASH_LANG_REGEX.replace(working, "")
        return working.replace(WHITESPACE_REGEX, " ").trim().trim('"', '\'', '-', '–', '—')
    }

    private fun cleanSongTitle(rawTitle: String): String {
        var working = rawTitle.trim()
        working = FROM_QUOTED_REGEX.replace(working, "")
        working = FROM_UNQUOTED_REGEX.replace(working, "")
        working = PIPE_SUFFIX_REGEX.replace(working, "")
        working = PAREN_LANG_REGEX.replace(working, "")
        working = DASH_LANG_REGEX.replace(working, "")
        // Strip stacked noise suffixes iteratively (e.g. "(Official Audio) (Full Video)").
        repeat(3) {
            val next = NOISE_SUFFIX_REGEX.replace(working, "")
            if (next == working) return@repeat
            working = next
        }
        working = TRAILING_NOISE_WORDS_REGEX.replace(working, "")
        return working.replace(WHITESPACE_REGEX, " ").trim().trim('-', '–', '—')
    }

    private fun containsPhrase(
        haystackLower: String,
        phraseLower: String,
    ): Boolean {
        val pattern = Regex("""(?<![\p{L}\p{N}])${Regex.escape(phraseLower)}(?![\p{L}\p{N}])""")
        return pattern.containsMatchIn(haystackLower)
    }

    private fun containsBracketedOrDelimitedCode(
        haystackLower: String,
        codeLower: String,
    ): Boolean {
        val pattern = Regex("""[\(\[\-–—/]\s*${Regex.escape(codeLower)}(?:\s+version)?\s*[\)\]\-–—/]|\s[-–—]\s*${Regex.escape(codeLower)}\s*$""")
        return pattern.containsMatchIn(haystackLower)
    }

    private fun normalizePhonetic(text: String): String =
        NON_ALNUM_REGEX
            .replace(text.lowercase(Locale.ROOT), "")
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("kk", "k")
            .replace("tt", "t")
            .replace("nn", "n")
            .replace("dd", "d")
            .replace("mm", "m")
            .replace(Regex("""(.)\1+"""), "$1")

    private fun consonantSkeleton(normalized: String): String =
        normalized.filter { it !in "aeiou" }

    private fun normalizedLevenshteinSimilarity(
        a: String,
        b: String,
    ): Float {
        if (a == b) return 1f
        val maxLen = maxOf(a.length, b.length)
        if (maxLen == 0) return 0f
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return (1f - prev[b.length].toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    private fun extractTokens(text: String): Set<String> =
        NON_ALNUM_REGEX
            .split(text.lowercase(Locale.ROOT))
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .toSet()
}
