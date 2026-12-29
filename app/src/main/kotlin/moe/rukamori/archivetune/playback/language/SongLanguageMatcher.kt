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
    const val MAX_DURATION_DELTA_MS = 6_000L
    const val MIN_LOOKUP_DURATION_MS = 45_000L
    const val MAX_LOOKUP_DURATION_MS = 720_000L
    private const val END_GUARD_MS = 1_500L

    private val FROM_QUOTED_REGEX =
        Regex("""[\(\[]\s*from\s+["'“”‘’]([^"'“”‘’\]\)]+)["'“”‘’]\s*[\)\]]""", RegexOption.IGNORE_CASE)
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

    fun scoreCandidate(
        origin: TrackLanguageContext,
        candidate: LanguageCandidate,
        targetLanguage: AudioLanguage,
    ): Int {
        if (candidate.songId.isBlank()) return -1
        if (origin.songId.isNotBlank() && candidate.songId == origin.songId) return -1

        // Hard duration filter: reject mismatches > 6000ms when both durations are known.
        if (origin.durationMs > 0L && candidate.durationMs > 0L) {
            val deltaMs = abs(candidate.durationMs - origin.durationMs)
            if (deltaMs > MAX_DURATION_DELTA_MS) return -1
        }

        // Hard junk token filter (only reject tokens absent from the original track title).
        val originLower = origin.rawTitle.lowercase(Locale.ROOT)
        val candTitleLower = candidate.title.lowercase(Locale.ROOT)
        for (junk in JUNK_TOKENS) {
            if (containsPhrase(candTitleLower, junk) && !containsPhrase(originLower, junk)) {
                return -1
            }
        }

        val candCombined = listOfNotNull(candidate.title, candidate.album).joinToString(" ")
        val explicitCandLang =
            detectLanguageFromKeywords(candCombined)
                ?: detectLanguageFromScript(candidate.title)
                ?: candidate.album?.let(::detectLanguageFromScript)

        // Hard reject if candidate explicitly signals a DIFFERENT language than targetLanguage.
        if (explicitCandLang != null && explicitCandLang != targetLanguage) {
            return -1
        }

        val hasTargetLanguageSignal = explicitCandLang == targetLanguage
        if (!hasTargetLanguageSignal) {
            return -1
        }

        var score = 35 // Target language signal

        // Duration tightness
        if (origin.durationMs > 0L && candidate.durationMs > 0L) {
            val deltaMs = abs(candidate.durationMs - origin.durationMs)
            score +=
                when {
                    deltaMs <= 2_000L -> 35
                    deltaMs <= 4_000L -> 24
                    else -> 12
                }
        }

        // Artist / composer token overlap
        val originArtistTokens = extractTokens(origin.artists.joinToString(" "))
        val candArtistTokens = extractTokens(candidate.artists.joinToString(" "))
        val hasArtistOverlap = originArtistTokens.isNotEmpty() && originArtistTokens.any { it in candArtistTokens }
        if (hasArtistOverlap) {
            score += 25
        }

        // Clean title or movie name token overlap
        val candMovie = extractMovieFromTitle(candidate.title) ?: candidate.album?.let(::cleanAlbumMovieName)
        val candCleanTitle = cleanSongTitle(candidate.title)
        val originTitleTokens = extractTokens(origin.cleanTitle)
        val candTitleTokens = extractTokens(candCleanTitle)
        val originMovieTokens = origin.movieName?.let(::extractTokens).orEmpty()
        val candMovieTokens = candMovie?.let(::extractTokens).orEmpty()
        val candAllContextTokens = candTitleTokens + candMovieTokens

        val hasTitleOverlap = originTitleTokens.isNotEmpty() && originTitleTokens.any { it in candTitleTokens }
        val hasMovieOverlap =
            originMovieTokens.isNotEmpty() &&
                (originMovieTokens.any { it in candMovieTokens } || originMovieTokens.any { it in candAllContextTokens })
        val hasTitleOrMovieOverlap = hasTitleOverlap || hasMovieOverlap
        if (hasTitleOrMovieOverlap) {
            score += 20
        }

        // Require at least one identity link beyond language + duration to prevent false positives.
        if (!hasArtistOverlap && !hasTitleOrMovieOverlap) {
            return -1
        }

        return score.coerceIn(0, 100)
    }

    fun pickBestVersions(
        origin: TrackLanguageContext,
        candidatesByLanguage: Map<AudioLanguage, List<LanguageCandidate>>,
    ): List<LanguageVersionMatch> {
        val matches = mutableListOf<LanguageVersionMatch>()
        for (language in AudioLanguage.entries) {
            if (language == origin.currentLanguage) continue
            val candidates = candidatesByLanguage[language].orEmpty()
            var bestMatch: LanguageVersionMatch? = null
            for (candidate in candidates) {
                val score = scoreCandidate(origin, candidate, language)
                if (score >= MIN_ACCEPTANCE_SCORE && (bestMatch == null || score > bestMatch.score)) {
                    bestMatch =
                        LanguageVersionMatch(
                            language = language,
                            songId = candidate.songId,
                            title = candidate.title,
                            artists = candidate.artists,
                            album = candidate.album,
                            durationMs = candidate.durationMs,
                            thumbnailUrl = candidate.thumbnailUrl,
                            score = score,
                        )
                }
            }
            if (bestMatch != null) {
                matches += bestMatch
            }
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

    private fun extractTokens(text: String): Set<String> =
        NON_ALNUM_REGEX
            .split(text.lowercase(Locale.ROOT))
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .toSet()
}
