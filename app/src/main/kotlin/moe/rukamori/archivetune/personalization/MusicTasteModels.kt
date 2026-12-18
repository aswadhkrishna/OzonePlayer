/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LanguageCodeToName
import moe.rukamori.archivetune.playback.queue.SongVibe
import java.security.MessageDigest
import java.util.Locale

@Immutable
data class MusicLanguageOption(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val queryKeyword: String,
    val scriptRange: CharRange? = null,
    val artistAndTitleHints: List<String> = emptyList(),
)

/**
 * Curated catalog of music languages supported across YouTube Music, JioSaavn, and local tags.
 * Stable [code] values (ISO 639-1 / BCP-47) are persisted; display labels are never persisted.
 */
object MusicLanguageCatalog {
    val options: List<MusicLanguageOption> = listOf(
        MusicLanguageOption(
            code = "ml",
            englishName = "Malayalam",
            nativeName = LanguageCodeToName["ml"] ?: "മലയാളം",
            queryKeyword = "malayalam",
            scriptRange = '\u0D00'..'\u0D7F',
            artistAndTitleHints = listOf(
                "sushin", "hesham", "deepak dev", "shaan rahman", "yesudas", "chithra",
                "mg sreekumar", "vineeth", "sithara", "job kurian", "harisankar", "rex vijayan",
                "jassie gift", "vidyasagar", "malayalam", "gopi sundar", "bijibal", "dabzee",
                "fejo", "thirumaali", "neeraj madhav", "jakes bejoy", "christo xavier", "vishnu vijay",
            ),
        ),
        MusicLanguageOption(
            code = "ta",
            englishName = "Tamil",
            nativeName = LanguageCodeToName["ta"] ?: "தமிழ்",
            queryKeyword = "tamil",
            scriptRange = '\u0B80'..'\u0BFF',
            artistAndTitleHints = listOf(
                "anirudh", "a.r. rahman", "ar rahman", "yuvan", "ilaiyaraaja", "ilayaraja",
                "harris jayaraj", "sid sriram", "dhanush", "santhosh narayanan", "d. imman",
                "gv prakash", "tamil", "vijay antony", "hiphop tamizha", "sean roldan", "kollywood",
            ),
        ),
        MusicLanguageOption(
            code = "hi",
            englishName = "Hindi",
            nativeName = LanguageCodeToName["hi"] ?: "हिन्दी",
            queryKeyword = "hindi",
            scriptRange = '\u0900'..'\u097F',
            artistAndTitleHints = listOf(
                "arijit", "pritam", "badshah", "sachin-jigar", "shreya ghoshal", "vishal-shekhar",
                "neha kakkar", "jubin nautiyal", "hindi", "bollywood", "kumar sanu", "alka yagnik",
                "sonu nigam", "udit narayan", "atif aslam", "armaan malik", "amit trivedi",
            ),
        ),
        MusicLanguageOption(
            code = "en",
            englishName = "English",
            nativeName = "English",
            queryKeyword = "english",
            artistAndTitleHints = listOf(
                "taylor swift", "the weeknd", "ed sheeran", "billie eilish", "drake", "eminem",
                "coldplay", "linkin park", "imagine dragons", "dua lipa", "post malone", "bruno mars",
                "travis scott", "kendrick lamar", "rihanna", "adele", "lana del rey", "english",
            ),
        ),
        MusicLanguageOption(
            code = "te",
            englishName = "Telugu",
            nativeName = LanguageCodeToName["te"] ?: "తెలుగు",
            queryKeyword = "telugu",
            scriptRange = '\u0C00'..'\u0C7F',
            artistAndTitleHints = listOf(
                "thaman", "devi sri prasad", "dsp", "keeravani", "sid sriram", "anup rubens",
                "telugu", "tollywood", "ram miriyala", "mangli",
            ),
        ),
        MusicLanguageOption(
            code = "kn",
            englishName = "Kannada",
            nativeName = LanguageCodeToName["kn"] ?: "ಕನ್ನಡ",
            queryKeyword = "kannada",
            scriptRange = '\u0C80'..'\u0CFF',
            artistAndTitleHints = listOf(
                "vijay prakash", "arjun janya", "charan raj", "raghu dixit", "sanjith hegde",
                "kannada", "sandalwood", "chandan shetty",
            ),
        ),
        MusicLanguageOption(
            code = "pa",
            englishName = "Punjabi",
            nativeName = "ਪੰਜਾਬੀ",
            queryKeyword = "punjabi",
            scriptRange = '\u0A00'..'\u0A7F',
            artistAndTitleHints = listOf(
                "diljit", "ap dhillon", "sidhu moose", "karan aujla", "guru randhawa",
                "harrdy sandhu", "shubh", "b praak", "punjabi", "jass manak",
            ),
        ),
        MusicLanguageOption(
            code = "bn",
            englishName = "Bengali",
            nativeName = "বাংলা",
            queryKeyword = "bengali",
            scriptRange = '\u0980'..'\u09FF',
            artistAndTitleHints = listOf(
                "anupam roy", "fossils", "rupam islam", "bengali", "bangla", "rabindra",
            ),
        ),
        MusicLanguageOption(
            code = "mr",
            englishName = "Marathi",
            nativeName = "मराठी",
            queryKeyword = "marathi",
            artistAndTitleHints = listOf("ajay-atul", "marathi", "avadhoot gupte"),
        ),
        MusicLanguageOption(
            code = "ja",
            englishName = "Japanese",
            nativeName = LanguageCodeToName["ja"] ?: "日本語",
            queryKeyword = "japanese",
            scriptRange = '\u3040'..'\u30FF',
            artistAndTitleHints = listOf("yoasobi", "ado", "kenshi yonezu", "radwimps", "j-pop", "anime", "japanese"),
        ),
        MusicLanguageOption(
            code = "ko",
            englishName = "Korean",
            nativeName = LanguageCodeToName["ko"] ?: "한국어",
            queryKeyword = "korean",
            scriptRange = '\uAC00'..'\uD7AF',
            artistAndTitleHints = listOf("bts", "blackpink", "newjeans", "twice", "stray kids", "k-pop", "kpop", "korean"),
        ),
        MusicLanguageOption(
            code = "es",
            englishName = "Spanish",
            nativeName = LanguageCodeToName["es"] ?: "Español",
            queryKeyword = "spanish",
            artistAndTitleHints = listOf("bad bunny", "karol g", "shakira", "j balvin", "reggaeton", "latin", "spanish"),
        ),
        MusicLanguageOption(
            code = "ar",
            englishName = "Arabic",
            nativeName = LanguageCodeToName["ar"] ?: "العربية",
            queryKeyword = "arabic",
            scriptRange = '\u0600'..'\u06FF',
            artistAndTitleHints = listOf("amr diab", "nancy ajram", "arabic"),
        ),
        MusicLanguageOption(
            code = "fr",
            englishName = "French",
            nativeName = LanguageCodeToName["fr"] ?: "Français",
            queryKeyword = "french",
            artistAndTitleHints = listOf("stromae", "indila", "aya nakamura", "french"),
        ),
    )

    private val byCode = options.associateBy { it.code.lowercase(Locale.ROOT) }

    fun findByCode(code: String?): MusicLanguageOption? {
        val normalized = normalizeCode(code) ?: return null
        return byCode[normalized]
    }

    fun normalizeCode(code: String?): String? {
        val raw = code?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        val base = raw.substringBefore('-').substringBefore('_')
        return when {
            raw in byCode -> raw
            base in byCode -> base
            raw in LanguageCodeToName -> raw
            base in LanguageCodeToName -> base
            else -> null
        }
    }

    fun queryKeywordFor(code: String): String =
        findByCode(code)?.queryKeyword
            ?: LanguageCodeToName[code]?.lowercase(Locale.ROOT)
            ?: code

    fun displayNameFor(code: String): String =
        findByCode(code)?.englishName
            ?: LanguageCodeToName[code]
            ?: code.uppercase(Locale.ROOT)
}

/**
 * Stable internal mood taxonomy mapped to [SongVibe] and safe keyword signals.
 * Never invents provider-specific genre/mood IDs. When track metadata lacks explicit
 * mood tags, the engine falls back to [SongVibeMatcher] + safe keyword tokens and
 * treats unknown metadata as neutral (0.0 boost, never excluded).
 */
enum class MusicMoodOption(
    val id: String,
    @StringRes val labelResId: Int,
    val mappedVibe: SongVibe?,
    val keywordTokens: List<String>,
) {
    ROMANTIC("romantic", R.string.taste_mood_romantic, SongVibe.LOVE_ROMANTIC, listOf("love", "romantic", "romance", "duet", "ishq", "premam", "kadhal")),
    HAPPY("happy", R.string.taste_mood_happy, SongVibe.POWER_DANCE, listOf("happy", "feel good", "sunshine", "joy", "upbeat", "smile", "celebration")),
    SAD("sad", R.string.taste_mood_sad, SongVibe.EMOTIONAL_SAD, listOf("sad", "heartbreak", "breakup", "tears", "alone", "dard", "melancholy")),
    CHILL("chill", R.string.taste_mood_chill, SongVibe.LOVE_ROMANTIC, listOf("chill", "lofi", "lo-fi", "ambient", "soft", "relax", "unplugged", "late night")),
    EMOTIONAL("emotional", R.string.taste_mood_emotional, SongVibe.EMOTIONAL_SAD, listOf("emotional", "soulful", "heart", "nostalgic", "memories", "feelings")),
    ENERGETIC("energetic", R.string.taste_mood_energetic, SongVibe.POWER_DANCE, listOf("energetic", "workout", "gym", "pump", "hype", "fast", "bass", "power", "anthem")),
    PARTY("party", R.string.taste_mood_party, SongVibe.POWER_DANCE, listOf("party", "club", "dance", "dj", "remix", "kuthu", "banger")),
    FOCUS("focus", R.string.taste_mood_focus, null, listOf("focus", "study", "instrumental", "piano", "classical", "ambient")),
    DEVOTIONAL("devotional", R.string.taste_mood_devotional, null, listOf("devotional", "bhajan", "prayer", "worship", "gospel", "sufi", "qawwali")),
    ;

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: String?): MusicMoodOption? = id?.trim()?.lowercase(Locale.ROOT)?.let { byId[it] }
    }
}

/**
 * Stable internal style/genre taxonomy. Unknown/missing provider genre metadata is
 * handled gracefully as neutral (no penalty) and never invents external provider IDs.
 */
enum class MusicGenreOption(
    val id: String,
    @StringRes val labelResId: Int,
    val keywordTokens: List<String>,
) {
    MELODY("melody", R.string.taste_genre_melody, listOf("melody", "melodic", "duet", "evergreen", "romantic")),
    POP("pop", R.string.taste_genre_pop, listOf("pop", "synthpop", "k-pop", "j-pop", "indian pop")),
    HIP_HOP("hip_hop", R.string.taste_genre_hip_hop, listOf("hip hop", "hip-hop", "trap", "boom bap", "r&b")),
    RAP("rap", R.string.taste_genre_rap, listOf("rap", "freestyle", "drill", "cypher", "desi hip hop")),
    INDIE("indie", R.string.taste_genre_indie, listOf("indie", "alternative", "alt", "bedroom pop")),
    CLASSICAL("classical", R.string.taste_genre_classical, listOf("classical", "carnatic", "hindustani", "orchestra", "symphony")),
    ACOUSTIC("acoustic", R.string.taste_genre_acoustic, listOf("acoustic", "unplugged", "guitar", "piano")),
    INSTRUMENTAL("instrumental", R.string.taste_genre_instrumental, listOf("instrumental", "ost", "score", "bgm", "theme", "karaoke")),
    ELECTRONIC("electronic", R.string.taste_genre_electronic, listOf("electronic", "edm", "house", "techno", "trance", "synth", "dubstep")),
    ROCK("rock", R.string.taste_genre_rock, listOf("rock", "metal", "punk", "grunge", "guitar")),
    LOFI("lofi", R.string.taste_genre_lofi, listOf("lofi", "lo-fi", "slowed", "reverb", "chillhop")),
    FOLK("folk", R.string.taste_genre_folk, listOf("folk", "naadan", "country", "traditional")),
    RNB("rnb", R.string.taste_genre_rnb, listOf("r&b", "rnb", "soul", "neo soul")),
    SOUNDTRACK("soundtrack", R.string.taste_genre_soundtrack, listOf("soundtrack", "ost", "movie", "film", "cinema", "bgm")),
    ;

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: String?): MusicGenreOption? = id?.trim()?.lowercase(Locale.ROOT)?.let { byId[it] }
    }
}

/**
 * Release era soft preferences. Evaluated ONLY against reliable release-year metadata
 * when available; never inferred from artist age or popularity.
 */
enum class MusicEraOption(
    val id: String,
    @StringRes val labelResId: Int,
    val startYear: Int?,
    val endYear: Int?,
) {
    ERA_1980S("1980s", R.string.taste_era_1980s, 1980, 1989),
    ERA_1990S("1990s", R.string.taste_era_1990s, 1990, 1999),
    ERA_2000S("2000s", R.string.taste_era_2000s, 2000, 2009),
    ERA_2010S("2010s", R.string.taste_era_2010s, 2010, 2019),
    MODERN("modern", R.string.taste_era_modern, 2020, 2099),
    NO_PREFERENCE("no_preference", R.string.taste_era_no_preference, null, null),
    ;

    fun matchesYear(year: Int?): Boolean {
        if (year == null || year <= 0) return false
        val start = startYear ?: return false
        val end = endYear ?: return false
        return year in start..end
    }

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: String?): MusicEraOption? = id?.trim()?.lowercase(Locale.ROOT)?.let { byId[it] }
    }
}

/**
 * Represents a user-selected favourite artist in local personalization preferences.
 * Distinct from followed/subscribed artists (`ArtistEntity.bookmarkedAt`).
 */
@Immutable
@Serializable
data class PreferredArtist(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    val provider: String = PROVIDER_YOUTUBE,
    val languageHint: String? = null,
) {
    companion object {
        const val PROVIDER_YOUTUBE = "youtube"
        const val PROVIDER_LOCAL = "local"
        const val PROVIDER_CATALOG = "catalog"
    }
}

@Immutable
@Serializable
data class MusicTastePreferences(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val selectedLanguageCodes: List<String> = emptyList(),
    val primaryLanguageCode: String? = null,
    val languagesSkippedOrNotSure: Boolean = false,
    val moodIds: List<String> = emptyList(),
    val genreIds: List<String> = emptyList(),
    val eraIds: List<String> = emptyList(),
    val favouriteArtists: List<PreferredArtist> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
) {
    val hasExplicitPreferences: Boolean
        get() =
            selectedLanguageCodes.isNotEmpty() ||
                moodIds.isNotEmpty() ||
                genreIds.isNotEmpty() ||
                eraIds.any { it != MusicEraOption.NO_PREFERENCE.id } ||
                favouriteArtists.isNotEmpty()

    val hasCompletedTasteSetup: Boolean
        get() = hasExplicitPreferences || languagesSkippedOrNotSure || updatedAtEpochMs > 0L

    /**
     * Enforces structural invariants:
     * - Normalizes and deduplicates language, mood, genre, and era IDs.
     * - Ensures [primaryLanguageCode] is null unless present in [selectedLanguageCodes].
     * - Deduplicates [favouriteArtists] by stable ID (falling back to normalized name).
     */
    fun normalized(): MusicTastePreferences {
        val cleanLanguages = selectedLanguageCodes.mapNotNull { MusicLanguageCatalog.normalizeCode(it) }.distinct()
        val cleanPrimary = primaryLanguageCode
            ?.let { MusicLanguageCatalog.normalizeCode(it) }
            ?.takeIf { it in cleanLanguages }

        val cleanMoods = moodIds.mapNotNull { MusicMoodOption.fromId(it)?.id }.distinct()
        val cleanGenres = genreIds.mapNotNull { MusicGenreOption.fromId(it)?.id }.distinct()

        val rawEras = eraIds.mapNotNull { MusicEraOption.fromId(it)?.id }.distinct()
        val cleanEras = if (rawEras.size > 1 && MusicEraOption.NO_PREFERENCE.id in rawEras) {
            rawEras.filterNot { it == MusicEraOption.NO_PREFERENCE.id }
        } else {
            rawEras
        }

        val cleanArtists = favouriteArtists
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { "${it.id.trim()}|${it.name.trim().lowercase(Locale.ROOT)}" }

        return copy(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            selectedLanguageCodes = cleanLanguages,
            primaryLanguageCode = cleanPrimary,
            languagesSkippedOrNotSure = languagesSkippedOrNotSure && cleanLanguages.isEmpty(),
            moodIds = cleanMoods,
            genreIds = cleanGenres,
            eraIds = cleanEras,
            favouriteArtists = cleanArtists,
        )
    }

    /**
     * Produces a short, deterministic, non-reversible fingerprint of explicit taste
     * selections for cache-key isolation. Never embeds raw user history or personal text.
     */
    fun fingerprint(): String {
        val norm = normalized()
        val raw = buildString {
            append("v").append(norm.schemaVersion)
            append("|l:").append(norm.selectedLanguageCodes.sorted().joinToString(","))
            append("|p:").append(norm.primaryLanguageCode.orEmpty())
            append("|m:").append(norm.moodIds.sorted().joinToString(","))
            append("|g:").append(norm.genreIds.sorted().joinToString(","))
            append("|e:").append(norm.eraIds.sorted().joinToString(","))
            append("|a:").append(norm.favouriteArtists.map { it.id }.sorted().joinToString(","))
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        val EMPTY = MusicTastePreferences()
    }
}

enum class TasteSurveyStatus {
    NOT_PROMPTED,
    SNOOZED,
    DISMISSED,
    COMPLETED,
}

@Immutable
data class TasteSurveyState(
    val status: TasteSurveyStatus = TasteSurveyStatus.NOT_PROMPTED,
    val dismissCount: Int = 0,
    val dismissedAtEpochMs: Long = 0L,
    val snoozedUntilEpochMs: Long = 0L,
)

@Immutable
@Serializable
data class FeedbackSeed(
    val trackId: String,
    val title: String,
    val artistName: String,
    val addedAtEpochMs: Long = 0L,
)

@Immutable
@Serializable
data class RecommendationFeedbackState(
    val notInterestedTrackIds: Set<String> = emptySet(),
    val notInterestedArtistKeys: Set<String> = emptySet(),
    val moreLikeThisSeeds: List<FeedbackSeed> = emptyList(),
) {
    fun fingerprint(): String {
        val raw = buildString {
            append("ni:").append(notInterestedTrackIds.sorted().joinToString(","))
            append("|na:").append(notInterestedArtistKeys.sorted().joinToString(","))
            append("|ml:").append(moreLikeThisSeeds.map { it.trackId }.sorted().joinToString(","))
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    companion object {
        val EMPTY = RecommendationFeedbackState()
    }
}
