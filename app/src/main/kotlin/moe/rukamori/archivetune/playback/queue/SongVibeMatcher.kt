/*
 * Ozone Player (2026) | Adaptive Vibe Queue Engine v2
 * Multi-Signal Fusion, Hard Vibe Gate, Deduplication & Energy Arc Sequencer
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.queue

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.constants.SmartVibeQueueKey
import moe.rukamori.archivetune.db.TrackVibeProfileDao
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.utils.dataStore
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class ResolvedTrackVibe(
    val vibe: SongVibe,
    val energyScore: Int,
    val languageTag: LanguageTag?,
    val sourceConfidence: Float,
    val fromAudioProfile: Boolean,
    val artistPriorMatch: SongVibe? = null,
)

object SongVibeMatcher {

    @Volatile
    var isEnabled: Boolean = true

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    @Volatile
    private var isInitialized = false

    private val trackProfileCache = ConcurrentHashMap<String, TrackVibeProfile>()
    private val artistPriorCache = ConcurrentHashMap<String, ArtistVibePrior>()

    fun initialize(context: Context) {
        if (isInitialized) return
        isInitialized = true

        val appContext = context.applicationContext
        scope.launch {
            appContext.dataStore.data
                .map { it[SmartVibeQueueKey] ?: true }
                .distinctUntilChanged()
                .collect { enabled ->
                    isEnabled = enabled
                }
        }
    }

    fun cacheProfile(profile: TrackVibeProfile) {
        if (profile.songId.isBlank()) return
        trackProfileCache[profile.songId] = profile
    }

    fun getCachedProfile(songId: String?): TrackVibeProfile? =
        if (songId.isNullOrBlank()) null else trackProfileCache[songId]

    fun cacheArtistPrior(prior: ArtistVibePrior) {
        if (prior.artistNameNormalized.isBlank()) return
        artistPriorCache[prior.artistNameNormalized] = prior
    }

    fun clearCachesForTest() {
        trackProfileCache.clear()
        artistPriorCache.clear()
    }

    suspend fun warmProfiles(
        songIds: Collection<String>,
        dao: TrackVibeProfileDao?,
    ) {
        if (dao == null || songIds.isEmpty()) return
        val missing = songIds.filter { it.isNotBlank() && !trackProfileCache.containsKey(it) }.distinct()
        if (missing.isEmpty()) return
        missing.chunked(200).forEach { chunk ->
            runCatching { dao.getVibeProfiles(chunk) }
                .getOrNull()
                ?.forEach { entity ->
                    trackProfileCache[entity.songId] = TrackVibeProfile.fromEntity(entity)
                }
        }
    }

    suspend fun warmArtistPriors(dao: TrackVibeProfileDao?) {
        if (dao == null) return
        val samples = runCatching { dao.getRecentArtistVibeSamples(600) }.getOrNull() ?: return
        if (samples.isEmpty()) return

        val grouped = samples.groupBy { normalizePrimaryArtist(it.artistName) }
        for ((artistKey, entries) in grouped) {
            if (artistKey.isBlank()) continue
            val vibeWeights = mutableMapOf<SongVibe, Float>()
            val langWeights = mutableMapOf<LanguageTag, Float>()
            var weightedEnergy = 0f
            var weightTotal = 0f
            for (sample in entries) {
                val vibe = SongVibe.fromStorage(sample.vibeClass)
                val w = sample.sourceConfidence.coerceIn(0.2f, 1.0f)
                if (vibe != SongVibe.NEUTRAL) {
                    vibeWeights[vibe] = (vibeWeights[vibe] ?: 0f) + w
                }
                LanguageTag.fromStorage(sample.languageTag)?.let { lang ->
                    langWeights[lang] = (langWeights[lang] ?: 0f) + w
                }
                weightedEnergy += sample.energyScore * w
                weightTotal += w
            }
            val dominantVibe = vibeWeights.maxByOrNull { it.value }?.key ?: SongVibe.NEUTRAL
            val avgEnergy = if (weightTotal > 0f) (weightedEnergy / weightTotal).toInt().coerceIn(0, 100) else 50
            val dominantLang = langWeights.maxByOrNull { it.value }?.key
            artistPriorCache[artistKey] = ArtistVibePrior(
                artistNameNormalized = artistKey,
                dominantVibe = dominantVibe,
                averageEnergy = avgEnergy,
                dominantLanguage = dominantLang,
                sampleCount = entries.size,
            )
        }
    }

    // ── Word-Boundary Regex Lexicons ──────────────────────────────────────────

    private val POWER_KEYWORDS = listOf(
        "kuthu", "dappankuthu", "mass", "adichupoli", "party", "dj", "remix", "mashup",
        "bass", "edm", "club", "item", "folk", "bhangra", "rap", "trap", "phonk", "gym",
        "workout", "beast", "bgm", "theme", "promo", "rave", "techno", "dance",
        "beat", "beats", "dhol", "power", "anthem", "electronic", "hype", "energy",
        "pump", "fast", "hip hop", "rock", "metal", "hardstyle", "dubstep", "psytrance",
        "bass boosted", "speed up", "nonstop", "megamix",
        // Regional & popular high-energy tracks
        "badass", "hukum", "vaathi", "naa ready", "kadharalz", "arabic kuthu",
        "aluma doluma", "aaluma doluma", "thee thalapathy", "whistle podu", "bloody sweet",
        "ordinary person", "lokiverse", "vikram", "leo", "jailer", "goat", "devara",
        "daavudi", "chuttamalle", "illuminati", "jaada", "scene mone", "galatta", "arm",
        "manjummel", "neela nilave", "kudukku", "jimikki", "pala palli", "thallumaala",
        "ole melody", "tupathu", "daku", "katchi sera", "aasa kooda", "tauba tauba",
        "jalabulajangu", "dippam", "chellama", "private party", "rowdy", "marana",
        "chaleya", "jawan", "zinda banda", "naatu naatu", "dosti", "komuram",
        "bheemudo", "raaghavan", "shoorveer", "aarambham", "fighter", "animal",
        "arjan vailly",
    )

    private val LOVE_KEYWORDS = listOf(
        "love", "pranayam", "romance", "romantic", "melody", "mazha", "nila", "kadhal",
        "kaadhal", "ishq", "pyaar", "pyar", "mohabbat", "premam", "hridayam", "sneham",
        "uyire", "nenjodu", "kanave", "soul", "duet", "poove", "kaathal", "kaathalae",
        "enna", "malare", "dil", "sweet", "vaseegara", "nee paartha", "idhazhin oram",
        "maruvaarthai", "thalli pogathey", "hosanna", "enodu nee irundhal", "ennodu nee",
        "kurumugil", "darshana", "aaradhike", "kannazhaga", "anbil avan", "kesariya",
        "ranjha", "raataan lambiyan", "pehla nasha", "tum hi ho", "hawayein",
        "apna bana le", "teree sang", "samjhawan", "kaun tujhe", "jeena jeena",
        "sun saathiya", "gerua", "khairiyat", "chal ghar chalen", "aaromale",
        "anuragathin", "kiliye", "mazhaye", "valibam", "ishqam", "ishqan",
    )

    private val SAD_KEYWORDS = listOf(
        "sad", "heartbreak", "pain", "alone", "tears", "tear", "breakup", "viraham",
        "mizhi", "nov", "unplugged", "acoustic", "piano", "violin", "emotional",
        "bewafa", "judai", "judaai", "tanhai", "soulful", "reprise", "dard", "alvida",
        "sorrow", "death", "goodbye", "melancholy", "depressed", "lonely", "broken",
        "grief", "lullaby", "aararo", "porkanda singam", "kanave kanave", "po nee po",
        "channa mereya", "marakkuma nenjam", "agar tum saath ho", "rathamaarey",
        "mother song", "amma", "appaa", "hamari adhuri kahani", "bekhayali",
        "tujhe kitna chahne lage", "phir bhi tumko chaahunga", "bikhra", "qaafirana",
        "luka chuppi", "vida", "mourning",
    )

    private val CHILL_LOFI_KEYWORDS = listOf(
        "lofi", "lo-fi", "slowed", "reverb", "chill", "ambient", "instrumental",
        "sleep", "rain", "study", "flute", "guitar", "cover", "soothing",
        "late night", "relax", "soft",
    )

    private val UPBEAT_GROOVE_KEYWORDS = listOf(
        "feel good", "pop", "funky", "groove", "road trip", "vibe", "indie",
        "chillhop", "upbeat", "disco", "funk", "synthwave",
    )

    private val DEVOTIONAL_KEYWORDS = listOf(
        "bhajan", "aarti", "sloka", "mantra", "stotram", "kirtan", "carnatic",
        "hindustani", "raga", "ragam", "classical", "devotional", "keerthanam",
        "sopana", "suprabhatam", "gayatri", "chalisa", "harivarasanam", "thillana",
    )

    private val POWER_MODIFIER_REGEX = buildWordBoundaryRegex(
        listOf("dj", "remix", "mashup", "kuthu", "dappankuthu", "edm", "phonk", "hardstyle", "dubstep", "bass boosted", "speed up", "nonstop", "megamix"),
    )
    private val CHILL_MODIFIER_REGEX = buildWordBoundaryRegex(
        listOf("lofi", "lo-fi", "slowed", "reverb", "unplugged", "acoustic", "instrumental", "soothing"),
    )
    private val MIX_TITLE_REGEX = buildWordBoundaryRegex(
        listOf("nonstop", "non-stop", "megamix", "mashup", "medley", "jukebox", "full album", "dj mix"),
    )
    private val PROMO_SHORT_REGEX = buildWordBoundaryRegex(
        listOf("bgm", "teaser", "trailer", "promo", "ringtone", "status", "shorts"),
    )

    private val POWER_REGEX = buildWordBoundaryRegex(POWER_KEYWORDS)
    private val LOVE_REGEX = buildWordBoundaryRegex(LOVE_KEYWORDS)
    private val SAD_REGEX = buildWordBoundaryRegex(SAD_KEYWORDS)
    private val CHILL_REGEX = buildWordBoundaryRegex(CHILL_LOFI_KEYWORDS)
    private val GROOVE_REGEX = buildWordBoundaryRegex(UPBEAT_GROOVE_KEYWORDS)
    private val DEVOTIONAL_REGEX = buildWordBoundaryRegex(DEVOTIONAL_KEYWORDS)

    private val ML_TOKENS_REGEX = buildWordBoundaryRegex(
        listOf(
            "malayalam", "pranayam", "mazha", "hridayam", "sneham", "adichupoli", "kudukku",
            "jimikki", "thallumaala", "manjummel", "malare", "aaromale", "anuragathin", "kiliye",
            "illuminati", "mizhi", "viraham", "harivarasanam", "darshana", "aaradhike", "mazhaye",
            "sushin shyam", "vineeth sreenivasan", "hesham abdul wahab", "shaan rahman",
            "jakes bejoy", "deepak dev", "gopi sundar", "ks chithra", "k.s. chithra",
            "kj yesudas", "k.j. yesudas", "vijay yesudas", "sitara krishnakumar", "vidyasagar",
        ),
    )
    private val TA_TOKENS_REGEX = buildWordBoundaryRegex(
        listOf(
            "tamil", "kuthu", "dappankuthu", "kadhal", "kaadhal", "uyire", "nenjodu", "kanave",
            "poove", "kaathal", "kaathalae", "vaathi", "naa ready", "hukum", "badass",
            "arabic kuthu", "vaseegara", "idhazhin oram", "porkanda singam", "nee paartha",
            "maruvaarthai", "thalli pogathey", "kannazhaga", "po nee po", "marakkuma nenjam",
            "anirudh", "anirudh ravichander", "yuvan shankar raja", "gv prakash",
            "santhosh narayanan", "harris jayaraj", "ilayaraja",
        ),
    )
    private val HI_TOKENS_REGEX = buildWordBoundaryRegex(
        listOf(
            "hindi", "bollywood", "ishq", "pyaar", "pyar", "mohabbat", "bewafa", "judai",
            "judaai", "tanhai", "kesariya", "channa mereya", "tum hi ho", "ranjha", "bhangra",
            "punjabi", "dard", "alvida", "hawayein", "khairiyat", "gerua", "bekhayali",
            "arijit singh", "pritam", "atif aslam", "shreya ghoshal", "sonu nigam",
            "vishal-shekhar", "mithoon", "sachin-jigar", "arjan vailly",
        ),
    )
    private val TE_TOKENS_REGEX = buildWordBoundaryRegex(
        listOf(
            "telugu", "tollywood", "naatu naatu", "chuttamalle", "daavudi", "devara",
            "komuram", "bheemudo", "thaman", "devi sri prasad", "keeravani",
        ),
    )
    private val EN_TOKENS_REGEX = buildWordBoundaryRegex(
        listOf(
            "english", "lofi", "lo-fi", "phonk", "edm", "dubstep", "synthwave", "chillhop",
            "indie", "acoustic", "taylor swift", "the weeknd", "ed sheeran", "billie eilish",
            "dua lipa", "coldplay", "imagine dragons",
        ),
    )

    // Curated predominantly melody/vocalist profiles (no multi-genre mass composers like Anirudh/Sushin/ARR)
    private val CURATED_MELODY_VOCALISTS: Set<String> = setOf(
        "shreya ghoshal",
        "k.s. chithra",
        "ks chithra",
        "chithra",
        "k.j. yesudas",
        "kj yesudas",
        "yesudas",
        "bombay jayashri",
        "haricharan",
        "pradeep kumar",
        "karthik",
        "chinmayi",
        "chinmayi sripada",
        "arijit singh",
        "mohit chauhan",
        "atif aslam",
        "p. jayachandran",
        "madhu balakrishnan",
        "sujatha mohan",
        "sujatha",
        "p. unnikrishnan",
        "unnikrishnan",
        "vijay yesudas",
        "vineeth sreenivasan",
        "hesham abdul wahab",
        "sid sriram",
        "s. janaki",
        "lata mangeshkar",
        "sonu nigam",
        "kk",
        "javed ali",
        "jubin nautiyal",
        "armaan malik",
        "saindhavi",
        "shakthisree gopalan",
    )

    private val BRACKET_SUFFIX_REGEX = Regex("""\([^)]*\)|\[[^\]]*\]|\{[^}]*\}""")
    private val DEDUP_NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}\s]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val ARTIST_SPLIT_REGEX = Regex("""\s*(?:,|&|\bfeat\.?\b|\bft\.?\b|/|\bx\b)\s*""", RegexOption.IGNORE_CASE)

    private fun buildWordBoundaryRegex(phrases: List<String>): Regex {
        val alternation = phrases
            .distinct()
            .sortedByDescending { it.length }
            .joinToString(separator = "|") { Regex.escape(it) }
        return Regex("""\b(?:$alternation)\b""", RegexOption.IGNORE_CASE)
    }

    private fun scoreRegexMatches(regex: Regex, text: String): Int {
        val matches = regex.findAll(text)
            .map { it.value.lowercase(Locale.ROOT) }
            .distinct()
            .toList()
        var total = 0
        for (match in matches) {
            total += when {
                ' ' in match -> 4
                match.length > 5 -> 2
                else -> 1
            }
        }
        return total
    }

    fun detectLanguageTag(title: String?, artist: String? = null): LanguageTag? {
        val combined = "${title.orEmpty()} ${artist.orEmpty()}".trim()
        if (combined.isBlank()) return null

        for (ch in combined) {
            when (ch.code) {
                in 0x0D00..0x0D7F -> return LanguageTag.ML
                in 0x0B80..0x0BFF -> return LanguageTag.TA
                in 0x0900..0x097F -> return LanguageTag.HI
                in 0x0C00..0x0C7F -> return LanguageTag.TE
            }
        }

        val mlHits = ML_TOKENS_REGEX.findAll(combined).count()
        val taHits = TA_TOKENS_REGEX.findAll(combined).count()
        val hiHits = HI_TOKENS_REGEX.findAll(combined).count()
        val teHits = TE_TOKENS_REGEX.findAll(combined).count()
        val enHits = EN_TOKENS_REGEX.findAll(combined).count()

        val maxHits = maxOf(mlHits, taHits, hiHits, teHits, enHits)
        if (maxHits == 0) return null

        return when (maxHits) {
            mlHits -> LanguageTag.ML
            taHits -> LanguageTag.TA
            hiHits -> LanguageTag.HI
            teHits -> LanguageTag.TE
            enHits -> LanguageTag.EN
            else -> null
        }
    }

    fun detectVibe(title: String?, artist: String? = null): SongVibe {
        if (title.isNullOrBlank()) return SongVibe.NEUTRAL
        val text = "$title ${artist.orEmpty()}"

        var powerScore = scoreRegexMatches(POWER_REGEX, text)
        var loveScore = scoreRegexMatches(LOVE_REGEX, text)
        var sadScore = scoreRegexMatches(SAD_REGEX, text)
        var chillScore = scoreRegexMatches(CHILL_REGEX, text)
        val grooveScore = scoreRegexMatches(GROOVE_REGEX, text)
        val devotionalScore = scoreRegexMatches(DEVOTIONAL_REGEX, text)

        // Explicit transformation markers ("DJ Remix", "Slowed + Reverb", etc.) decisively override base song mood
        if (POWER_MODIFIER_REGEX.containsMatchIn(title)) {
            powerScore += 4
        }
        if (CHILL_MODIFIER_REGEX.containsMatchIn(title) && !POWER_MODIFIER_REGEX.containsMatchIn(title)) {
            chillScore += 3
        }

        val maxScore = maxOf(powerScore, loveScore, sadScore, chillScore, grooveScore, devotionalScore)
        if (maxScore == 0) return SongVibe.NEUTRAL

        return when {
            powerScore == maxScore -> SongVibe.POWER_DANCE
            sadScore == maxScore -> SongVibe.EMOTIONAL_SAD
            loveScore == maxScore -> SongVibe.LOVE_ROMANTIC
            chillScore == maxScore -> SongVibe.CHILL_LOFI
            devotionalScore == maxScore -> SongVibe.DEVOTIONAL_CLASSICAL
            grooveScore == maxScore -> SongVibe.UPBEAT_GROOVE
            else -> SongVibe.NEUTRAL
        }
    }

    fun detectVibe(metadata: MediaMetadata?): SongVibe {
        if (metadata == null) return SongVibe.NEUTRAL
        val artists = metadata.artists.joinToString(separator = " ") { it.name }
        return detectVibe(metadata.title, artists)
    }

    fun detectVibe(mediaItem: MediaItem): SongVibe {
        val meta = mediaItem.metadata
        if (meta != null) return detectVibe(meta)
        val title = mediaItem.mediaMetadata.title?.toString()
        val artist = mediaItem.mediaMetadata.artist?.toString()
        return detectVibe(title, artist)
    }

    fun resolveTrackVibe(
        mediaId: String?,
        title: String?,
        artistsText: String?,
    ): ResolvedTrackVibe {
        val cached = getCachedProfile(mediaId)
        val metaVibe = detectVibe(title, artistsText)
        val detectedLang = cached?.languageTag ?: detectLanguageTag(title, artistsText)

        val primaryArtist = normalizePrimaryArtist(artistsText.orEmpty())
        val learnedPrior = if (primaryArtist.isNotBlank()) artistPriorCache[primaryArtist] else null
        val isCuratedMelody = primaryArtist in CURATED_MELODY_VOCALISTS

        if (cached != null && cached.sourceConfidence >= 0.80f && cached.vibeClass != SongVibe.NEUTRAL) {
            return ResolvedTrackVibe(
                vibe = cached.vibeClass,
                energyScore = cached.energyScore,
                languageTag = detectedLang,
                sourceConfidence = cached.sourceConfidence,
                fromAudioProfile = true,
                artistPriorMatch = learnedPrior?.dominantVibe ?: if (isCuratedMelody) SongVibe.LOVE_ROMANTIC else null,
            )
        }

        if (metaVibe != SongVibe.NEUTRAL) {
            val energy = cached?.energyScore ?: metaVibe.defaultEnergyScore
            return ResolvedTrackVibe(
                vibe = metaVibe,
                energyScore = energy,
                languageTag = detectedLang,
                sourceConfidence = 0.75f,
                fromAudioProfile = false,
                artistPriorMatch = learnedPrior?.dominantVibe ?: if (isCuratedMelody) SongVibe.LOVE_ROMANTIC else null,
            )
        }

        if (learnedPrior != null && learnedPrior.sampleCount >= 2 && learnedPrior.dominantVibe != SongVibe.NEUTRAL) {
            return ResolvedTrackVibe(
                vibe = learnedPrior.dominantVibe,
                energyScore = learnedPrior.averageEnergy,
                languageTag = detectedLang ?: learnedPrior.dominantLanguage,
                sourceConfidence = 0.55f,
                fromAudioProfile = false,
                artistPriorMatch = learnedPrior.dominantVibe,
            )
        }

        if (isCuratedMelody) {
            return ResolvedTrackVibe(
                vibe = SongVibe.LOVE_ROMANTIC,
                energyScore = 40,
                languageTag = detectedLang,
                sourceConfidence = 0.45f,
                fromAudioProfile = false,
                artistPriorMatch = SongVibe.LOVE_ROMANTIC,
            )
        }

        return ResolvedTrackVibe(
            vibe = cached?.vibeClass ?: SongVibe.NEUTRAL,
            energyScore = cached?.energyScore ?: 50,
            languageTag = detectedLang,
            sourceConfidence = cached?.sourceConfidence ?: 0.25f,
            fromAudioProfile = cached != null,
            artistPriorMatch = null,
        )
    }

    fun resolveTrackVibe(metadata: MediaMetadata?): ResolvedTrackVibe {
        if (metadata == null) {
            return ResolvedTrackVibe(SongVibe.NEUTRAL, 50, null, 0.25f, false)
        }
        val artistsText = metadata.artists.joinToString(", ") { it.name }
        return resolveTrackVibe(metadata.id, metadata.title, artistsText)
    }

    fun resolveTrackVibe(mediaItem: MediaItem): ResolvedTrackVibe {
        val meta = mediaItem.metadata
        if (meta != null) return resolveTrackVibe(meta)
        val title = mediaItem.mediaMetadata.title?.toString()
        val artist = mediaItem.mediaMetadata.artist?.toString()
        return resolveTrackVibe(mediaItem.mediaId, title, artist)
    }

    fun getCompatibilityScore(vibe: SongVibe, targetVibe: SongVibe): Int =
        when (targetVibe) {
            SongVibe.POWER_DANCE -> when (vibe) {
                SongVibe.POWER_DANCE -> 100
                SongVibe.UPBEAT_GROOVE -> 72
                SongVibe.NEUTRAL -> 48
                SongVibe.LOVE_ROMANTIC -> 15
                SongVibe.DEVOTIONAL_CLASSICAL -> 5
                SongVibe.CHILL_LOFI -> 0
                SongVibe.EMOTIONAL_SAD -> 0
            }
            SongVibe.UPBEAT_GROOVE -> when (vibe) {
                SongVibe.UPBEAT_GROOVE -> 100
                SongVibe.POWER_DANCE -> 70
                SongVibe.LOVE_ROMANTIC -> 60
                SongVibe.NEUTRAL -> 55
                SongVibe.CHILL_LOFI -> 30
                SongVibe.DEVOTIONAL_CLASSICAL -> 20
                SongVibe.EMOTIONAL_SAD -> 15
            }
            SongVibe.LOVE_ROMANTIC -> when (vibe) {
                SongVibe.LOVE_ROMANTIC -> 100
                SongVibe.CHILL_LOFI -> 76
                SongVibe.EMOTIONAL_SAD -> 58
                SongVibe.NEUTRAL -> 52
                SongVibe.DEVOTIONAL_CLASSICAL -> 48
                SongVibe.UPBEAT_GROOVE -> 35
                SongVibe.POWER_DANCE -> 0
            }
            SongVibe.EMOTIONAL_SAD -> when (vibe) {
                SongVibe.EMOTIONAL_SAD -> 100
                SongVibe.LOVE_ROMANTIC -> 72
                SongVibe.CHILL_LOFI -> 70
                SongVibe.DEVOTIONAL_CLASSICAL -> 45
                SongVibe.NEUTRAL -> 42
                SongVibe.UPBEAT_GROOVE -> 18
                SongVibe.POWER_DANCE -> 0
            }
            SongVibe.CHILL_LOFI -> when (vibe) {
                SongVibe.CHILL_LOFI -> 100
                SongVibe.LOVE_ROMANTIC -> 78
                SongVibe.EMOTIONAL_SAD -> 66
                SongVibe.DEVOTIONAL_CLASSICAL -> 55
                SongVibe.NEUTRAL -> 50
                SongVibe.UPBEAT_GROOVE -> 32
                SongVibe.POWER_DANCE -> 0
            }
            SongVibe.DEVOTIONAL_CLASSICAL -> when (vibe) {
                SongVibe.DEVOTIONAL_CLASSICAL -> 100
                SongVibe.CHILL_LOFI -> 70
                SongVibe.LOVE_ROMANTIC -> 58
                SongVibe.EMOTIONAL_SAD -> 50
                SongVibe.NEUTRAL -> 45
                SongVibe.UPBEAT_GROOVE -> 15
                SongVibe.POWER_DANCE -> 0
            }
            SongVibe.NEUTRAL -> 50
        }

    fun passesHardVibeGate(
        candidate: ResolvedTrackVibe,
        target: SessionVibeTarget,
    ): Boolean {
        if (target.lockMode == VibeLockMode.OFF) return true
        val effectiveTarget = effectiveTargetVibe(target)
        if (effectiveTarget == SongVibe.NEUTRAL && target.lockMode == VibeLockMode.AUTO_SMART) {
            return true
        }

        if (effectiveTarget.isCalmFamily || target.lockMode == VibeLockMode.MELODY_CHILL) {
            if (candidate.vibe == SongVibe.POWER_DANCE || candidate.energyScore >= 72) {
                return false
            }
            if (target.lockMode == VibeLockMode.MELODY_CHILL &&
                candidate.vibe == SongVibe.UPBEAT_GROOVE &&
                candidate.energyScore >= 68
            ) {
                return false
            }
            return true
        }

        if (effectiveTarget == SongVibe.POWER_DANCE || target.lockMode == VibeLockMode.PARTY_BEAST || target.isBeastMode) {
            if (candidate.vibe == SongVibe.EMOTIONAL_SAD ||
                candidate.vibe == SongVibe.CHILL_LOFI ||
                candidate.vibe == SongVibe.DEVOTIONAL_CLASSICAL ||
                candidate.energyScore <= 38
            ) {
                return false
            }
            if ((target.lockMode == VibeLockMode.PARTY_BEAST || target.isBeastMode) &&
                candidate.vibe == SongVibe.LOVE_ROMANTIC &&
                candidate.energyScore <= 48
            ) {
                return false
            }
            return true
        }

        if (effectiveTarget == SongVibe.UPBEAT_GROOVE) {
            if (candidate.vibe == SongVibe.EMOTIONAL_SAD && candidate.energyScore <= 32) return false
            if (candidate.vibe == SongVibe.CHILL_LOFI && candidate.energyScore <= 28) return false
            if (candidate.vibe == SongVibe.POWER_DANCE && candidate.energyScore >= 92 && target.targetEnergy < 65) return false
        }

        return true
    }

    fun effectiveTargetVibe(target: SessionVibeTarget): SongVibe =
        when {
            target.lockMode == VibeLockMode.OFF -> SongVibe.NEUTRAL
            target.lockMode == VibeLockMode.PARTY_BEAST || target.isBeastMode -> SongVibe.POWER_DANCE
            target.lockMode == VibeLockMode.MELODY_CHILL ->
                if (target.targetVibe.isCalmFamily) target.targetVibe else SongVibe.LOVE_ROMANTIC
            else -> target.targetVibe
        }

    fun curate(
        candidates: List<MediaItem>,
        target: SessionVibeTarget,
        existingItems: List<MediaItem> = emptyList(),
        pinnedMediaIds: Set<String> = emptySet(),
        enabled: Boolean = isEnabled,
    ): CurationResult {
        if (candidates.isEmpty()) return CurationResult(emptyList(), droppedCount = 0, rawCount = 0)

        val filteringActive =
            target.lockMode != VibeLockMode.OFF &&
                (enabled || target.isBeastMode || target.lockMode != VibeLockMode.AUTO_SMART)

        val seenMediaIds = existingItems.mapTo(mutableSetOf()) { it.mediaId }
        val seenNormalizedKeys = existingItems.mapNotNullTo(mutableSetOf()) { buildDedupKey(it) }

        val effectiveTarget = effectiveTargetVibe(target)
        val effectiveEnergy =
            when {
                target.lockMode == VibeLockMode.PARTY_BEAST || target.isBeastMode -> maxOf(target.targetEnergy, 82)
                target.lockMode == VibeLockMode.MELODY_CHILL -> minOf(target.targetEnergy, 42)
                else -> target.targetEnergy
            }

        data class ScoredCandidate(
            val item: MediaItem,
            val resolved: ResolvedTrackVibe,
            val primaryArtist: String,
            val compatibilityScore: Float,
        )

        val acceptedScored = mutableListOf<ScoredCandidate>()
        var droppedCount = 0

        for (item in candidates) {
            val mediaId = item.mediaId
            val isPinned = mediaId in pinnedMediaIds

            if (mediaId in seenMediaIds) {
                droppedCount++
                continue
            }
            val dedupKey = buildDedupKey(item)
            if (dedupKey != null && dedupKey in seenNormalizedKeys) {
                droppedCount++
                continue
            }

            if (!isPinned && filteringActive && mediaId in target.rejectedMediaIds) {
                droppedCount++
                continue
            }

            val resolved = resolveTrackVibe(item)
            if (!isPinned && filteringActive && !passesHardVibeGate(resolved, target)) {
                droppedCount++
                continue
            }

            seenMediaIds.add(mediaId)
            if (dedupKey != null) seenNormalizedKeys.add(dedupKey)

            var score = if (effectiveTarget == SongVibe.NEUTRAL) {
                50f
            } else {
                getCompatibilityScore(resolved.vibe, effectiveTarget).toFloat()
            }

            // Soft artist prior tie-breaker (+15 max)
            val artistPrior = resolved.artistPriorMatch
            if (artistPrior != null && effectiveTarget != SongVibe.NEUTRAL) {
                if (artistPrior == effectiveTarget) {
                    score += 15f
                } else if (artistPrior.isCalmFamily && effectiveTarget.isCalmFamily) {
                    score += 10f
                }
            }

            // Language / region coherence bonus (+15 / -15)
            val targetLang = target.dominantLanguage
            val itemLang = resolved.languageTag
            if (targetLang != null && itemLang != null && !target.mixLanguages) {
                if (itemLang == targetLang) {
                    score += 15f
                } else if (itemLang != LanguageTag.OTHER && targetLang != LanguageTag.OTHER) {
                    score -= 15f
                    if (effectiveTarget != SongVibe.NEUTRAL &&
                        getCompatibilityScore(resolved.vibe, effectiveTarget) < 50
                    ) {
                        score -= 10f
                    }
                }
            }

            // Format & duration guard
            val title = item.metadata?.title ?: item.mediaMetadata.title?.toString().orEmpty()
            val durationSec = item.metadata?.duration ?: -1
            if (durationSec > 420 && MIX_TITLE_REGEX.containsMatchIn(title)) {
                score -= if (effectiveTarget.isCalmFamily) 45f else 20f
            }
            if (durationSec in 1..89 && PROMO_SHORT_REGEX.containsMatchIn(title)) {
                score -= if (effectiveTarget.isCalmFamily) 35f else 10f
            }

            // Energy proximity bonus
            val energyDiff = abs(resolved.energyScore - effectiveEnergy)
            score += (20f - energyDiff * 0.35f).coerceIn(-15f, 20f)

            val artistRaw = item.metadata?.artists?.firstOrNull()?.name
                ?: item.mediaMetadata.artist?.toString().orEmpty()
            acceptedScored.add(
                ScoredCandidate(
                    item = item,
                    resolved = resolved,
                    primaryArtist = normalizePrimaryArtist(artistRaw),
                    compatibilityScore = score,
                ),
            )
        }

        if (!filteringActive || acceptedScored.size <= 1) {
            return CurationResult(
                accepted = acceptedScored.map { it.item },
                droppedCount = droppedCount,
                rawCount = candidates.size,
            )
        }

        // Smooth Energy Arc + Artist Spacing sequencing
        val remaining = acceptedScored.sortedByDescending { it.compatibilityScore }.toMutableList()
        val sequenced = ArrayList<MediaItem>(remaining.size)

        var prevEnergy = effectiveEnergy
        var prevArtist = existingItems.lastOrNull()?.let { last ->
            val raw = last.metadata?.artists?.firstOrNull()?.name
                ?: last.mediaMetadata.artist?.toString().orEmpty()
            normalizePrimaryArtist(raw)
        }.orEmpty()

        while (remaining.isNotEmpty()) {
            val windowLimit = minOf(remaining.size, 8)
            var bestIdx = 0
            var bestTotal = Float.NEGATIVE_INFINITY
            val hasAlternativeArtist =
                prevArtist.isNotBlank() && remaining.any { it.primaryArtist != prevArtist }

            for (i in 0 until windowLimit) {
                val cand = remaining[i]
                val energyStepPenalty = abs(cand.resolved.energyScore - prevEnergy) * 0.45f
                val artistPenalty =
                    if (hasAlternativeArtist && cand.primaryArtist.isNotBlank() && cand.primaryArtist == prevArtist) {
                        50f
                    } else {
                        0f
                    }
                val combined = cand.compatibilityScore - energyStepPenalty - artistPenalty
                if (combined > bestTotal) {
                    bestTotal = combined
                    bestIdx = i
                }
            }

            val chosen = remaining.removeAt(bestIdx)
            sequenced.add(chosen.item)
            prevEnergy = chosen.resolved.energyScore
            prevArtist = chosen.primaryArtist
        }

        return CurationResult(
            accepted = sequenced,
            droppedCount = droppedCount,
            rawCount = candidates.size,
        )
    }

    /**
     * Legacy compatibility entry point for sorting without dropping items.
     */
    fun reorderQueue(
        items: List<MediaItem>,
        seed: MediaMetadata?,
        isBeastMode: Boolean = false,
        enabled: Boolean = isEnabled,
    ): List<MediaItem> {
        if (!enabled && !isBeastMode) return items
        if (items.size <= 1) return items

        val targetVibe = when {
            isBeastMode -> SongVibe.POWER_DANCE
            seed != null -> {
                val detected = detectVibe(seed)
                if (detected == SongVibe.NEUTRAL) return items
                detected
            }
            else -> return items
        }

        val seedId = seed?.id ?: items.firstOrNull()?.mediaId
        val pinnedItem = if (seedId != null) items.firstOrNull { it.mediaId == seedId } else null
        val remaining = if (pinnedItem != null) items.filter { it.mediaId != seedId } else items

        val sortedRemaining = remaining.sortedByDescending { item ->
            val vibe = detectVibe(item)
            getCompatibilityScore(vibe, targetVibe)
        }

        return if (pinnedItem != null) {
            listOf(pinnedItem) + sortedRemaining
        } else {
            sortedRemaining
        }
    }

    fun normalizeTitleForDedup(title: String?): String {
        if (title.isNullOrBlank()) return ""
        val withoutBrackets = BRACKET_SUFFIX_REGEX.replace(title, " ")
        val withoutPipeSuffix = withoutBrackets.substringBefore('|')
        return DEDUP_NON_ALNUM_REGEX.replace(withoutPipeSuffix, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    fun normalizePrimaryArtist(artist: String?): String {
        if (artist.isNullOrBlank()) return ""
        val first = ARTIST_SPLIT_REGEX.split(artist).firstOrNull().orEmpty()
        return DEDUP_NON_ALNUM_REGEX.replace(first, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    fun buildDedupKey(item: MediaItem): String? {
        val title = item.metadata?.title ?: item.mediaMetadata.title?.toString()
        val normTitle = normalizeTitleForDedup(title)
        if (normTitle.isBlank()) return null
        val artist = item.metadata?.artists?.firstOrNull()?.name
            ?: item.mediaMetadata.artist?.toString()
        val normArtist = normalizePrimaryArtist(artist)
        return "$normTitle|$normArtist"
    }
}
