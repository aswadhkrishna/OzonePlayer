/*
 * Ozone Player (2026)
 * Lightweight Invisible Queue Sanity Guards (ZERO rigid mood buckets!)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.queue

import androidx.media3.common.MediaItem
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.models.MediaMetadata
import java.util.Locale
import kotlin.random.Random

internal object SmartQueueCurator {
    private const val MIN_VALID_DURATION_SEC = 60
    private const val COOLDOWN_PENALTY = -50f
    private const val JITTER_SPAN = 8f
    private const val ARTIST_PENALTY_PER_SKIP = -30f
    private const val ARTIST_BOOST_VALUE = 18f

    private val BRACKET_CONTENT_REGEX = Regex("\\s*[(\\[{][^)\\]}]*[)\\]}]")
    private val PIPE_SUFFIX_REGEX = Regex("\\s*\\|.*$")
    private val VARIANT_SUFFIX_REGEX = Regex(
        "\\s*-\\s*(slowed(?:\\s*\\+?\\s*reverb)?|reverb|official\\s+(?:audio|video|music\\s+video)|" +
            "lyrical(?:\\s+video)?|lyrics?|orchestral|instrumental|bgm|promo|visualizer|audio|video).*$",
        RegexOption.IGNORE_CASE,
    )
    private val FEAT_REGEX = Regex("\\s*(?:\\bfeat\\.?|\\bft\\.?|featuring)\\b.*$", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val ARTIST_SPLIT_REGEX = Regex("\\s*(?:,|&|/|\\bfeat\\.?|\\bft\\.?|\\bx\\b)\\s*", RegexOption.IGNORE_CASE)

    // High-precision extreme Drift Phonk / Brazilian Funk / Hardstyle lexicon (whole-word only)
    private val PHONK_TERMS = listOf(
        "phonk",
        "montagem",
        "automotivo",
        "brazilian funk",
        "krushclub",
        "hardstyle",
        "ultra slowed",
        "super slowed",
        "bass boosted",
        "kordhell",
        "dvrst",
        "interworld",
        "playaphonk",
        "sxmpra",
        "hxvvxn",
        "hensonn",
        "ghostface playa",
        "kslv",
        "moon deity",
        "slxughter",
        "zmajor",
        "coretekk",
        "brutalist",
        "devastation",
        "extinctio",
        "metamorphosis",
        "murder in my mind",
    )

    private val PHONK_REGEX: Regex = Regex(
        "\\b(?:" + PHONK_TERMS.joinToString("|") { Regex.escape(it) } + ")\\b",
        RegexOption.IGNORE_CASE,
    )

    fun normalizeTitleForDedup(rawTitle: String?): String {
        if (rawTitle.isNullOrBlank()) return ""
        return rawTitle
            .lowercase(Locale.ROOT)
            .replace(PIPE_SUFFIX_REGEX, "")
            .replace(BRACKET_CONTENT_REGEX, "")
            .replace(VARIANT_SUFFIX_REGEX, "")
            .replace(FEAT_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim(' ', '-', '_', '.', ',')
    }

    fun normalizePrimaryArtist(rawArtist: String?): String {
        if (rawArtist.isNullOrBlank()) return ""
        val first = rawArtist.split(ARTIST_SPLIT_REGEX).firstOrNull().orEmpty()
        return first
            .lowercase(Locale.ROOT)
            .replace(MULTI_SPACE_REGEX, " ")
            .trim(' ', '-', '_', '.', ',')
    }

    fun dedupKey(title: String?, artist: String?): String {
        val t = normalizeTitleForDedup(title)
        if (t.isEmpty()) return ""
        val a = normalizePrimaryArtist(artist)
        return if (a.isNotEmpty()) "$t::$a" else t
    }

    fun isPhonkTrack(title: String?, artist: String?): Boolean {
        val combined = buildString {
            if (!title.isNullOrBlank()) append(title)
            append(' ')
            if (!artist.isNullOrBlank()) append(artist)
        }
        return PHONK_REGEX.containsMatchIn(combined)
    }

    fun isPhonkTrack(item: MediaItem): Boolean {
        val meta = item.metadata
        val title = meta?.title ?: item.mediaMetadata.title?.toString()
        val artist = meta?.artists?.joinToString(" ") { it.name } ?: item.mediaMetadata.artist?.toString()
        return isPhonkTrack(title, artist)
    }

    fun isPhonkTrack(metadata: MediaMetadata?): Boolean {
        if (metadata == null) return false
        return isPhonkTrack(metadata.title, metadata.artists.joinToString(" ") { it.name })
    }

    /**
     * Curates radio candidates with zero rigid mood buckets:
     * 1. Strict variant deduplication (mediaId + normalized title::primaryArtist)
     * 2. Short-snippet filter (drops known duration in 1..59s)
     * 3. Asymmetric silent Phonk-clash guard (non-Phonk seed drops Phonk candidates)
     * 4. Session blocklist / artist hard-block filtering
     * 5. 48h cooldown demotion (-50f, preferring fresh tracks whenever enough exist)
     * 6. Deterministic seeded exploration jitter (+/-8f) + live skip/like artist steering
     */
    fun curate(
        candidates: List<MediaItem>,
        seedMetadata: MediaMetadata?,
        existingItems: List<MediaItem>,
        sessionSeed: Long,
        blockedIds: Set<String> = emptySet(),
        blockedArtists: Set<String> = emptySet(),
        artistSkipCounts: Map<String, Int> = emptyMap(),
        artistBoosts: Map<String, Float> = emptyMap(),
        cooldownIds: Set<String> = QueueCooldownStore.cooldownIds(),
        cooldownKeys: Set<String> = QueueCooldownStore.cooldownKeys(),
    ): List<MediaItem> {
        if (candidates.isEmpty()) return emptyList()

        val seedIsPhonk = isPhonkTrack(seedMetadata)
        val seenIds = mutableSetOf<String>()
        val seenKeys = mutableSetOf<String>()

        seedMetadata?.let { seed ->
            if (seed.id.isNotBlank()) seenIds.add(seed.id)
            val key = dedupKey(seed.title, seed.artists.firstOrNull()?.name)
            if (key.isNotEmpty()) seenKeys.add(key)
        }
        for (item in existingItems) {
            if (item.mediaId.isNotBlank()) seenIds.add(item.mediaId)
            val meta = item.metadata
            val title = meta?.title ?: item.mediaMetadata.title?.toString()
            val artist = meta?.artists?.firstOrNull()?.name ?: item.mediaMetadata.artist?.toString()
            val key = dedupKey(title, artist)
            if (key.isNotEmpty()) seenKeys.add(key)
        }

        val fresh = mutableListOf<ScoredCandidate>()
        val cooledDown = mutableListOf<ScoredCandidate>()
        val rng = Random(sessionSeed)

        candidates.forEachIndexed { index, item ->
            val mediaId = item.mediaId
            if (mediaId.isBlank() || mediaId in seenIds || mediaId in blockedIds) return@forEachIndexed

            val meta = item.metadata
            val title = meta?.title ?: item.mediaMetadata.title?.toString()
            val primaryArtist = meta?.artists?.firstOrNull()?.name ?: item.mediaMetadata.artist?.toString()
            val artistKey = normalizePrimaryArtist(primaryArtist)
            if (artistKey.isNotEmpty() && artistKey in blockedArtists) return@forEachIndexed

            // Short-snippet filter (drop promo/BGM clips < 60s when duration is known)
            val durationSec = meta?.duration ?: -1
            if (durationSec in 1 until MIN_VALID_DURATION_SEC) return@forEachIndexed

            // Asymmetric Phonk-clash guard (ONLY extreme mismatch!)
            if (!seedIsPhonk && isPhonkTrack(title, meta?.artists?.joinToString(" ") { it.name } ?: primaryArtist)) {
                return@forEachIndexed
            }

            // Strict variant deduplication
            val key = dedupKey(title, primaryArtist)
            if (key.isNotEmpty() && !seenKeys.add(key)) return@forEachIndexed
            seenIds.add(mediaId)

            val onCooldown = mediaId in cooldownIds || (key.isNotEmpty() && key in cooldownKeys)

            // Preserve YouTube's natural rank order gently while applying steering + fresh jitter
            val baseRankScore = (candidates.size - index).toFloat() * 0.65f
            val skipCount = artistSkipCounts[artistKey] ?: 0
            val skipPenalty = skipCount * ARTIST_PENALTY_PER_SKIP
            val boost = (artistBoosts[artistKey] ?: 0f).coerceAtMost(ARTIST_BOOST_VALUE * 2f)
            val jitter = (rng.nextFloat() * 2f - 1f) * JITTER_SPAN
            val cooldownPenalty = if (onCooldown) COOLDOWN_PENALTY else 0f

            val score = baseRankScore + skipPenalty + boost + jitter + cooldownPenalty
            val entry = ScoredCandidate(item = item, score = score)
            if (onCooldown) {
                cooledDown.add(entry)
            } else {
                fresh.add(entry)
            }
        }

        fresh.sortByDescending { it.score }
        if (fresh.size >= 6 || cooledDown.isEmpty()) {
            return fresh.map { it.item }
        }

        cooledDown.sortByDescending { it.score }
        return buildList(fresh.size + cooledDown.size) {
            fresh.forEach { add(it.item) }
            cooledDown.forEach { add(it.item) }
        }
    }

    private data class ScoredCandidate(
        val item: MediaItem,
        val score: Float,
    )
}
