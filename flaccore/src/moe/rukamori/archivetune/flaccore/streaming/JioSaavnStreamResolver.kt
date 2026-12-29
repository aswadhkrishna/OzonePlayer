/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.flaccore.streaming

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.flaccore.FlacLogger
import moe.rukamori.archivetune.flaccore.model.TrackQuery
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class JioSaavnCandidate(
    val id: String,
    val title: String,
    val subtitle: String?,
    val album: String?,
    val durationSec: Long,
    val artists: List<String>,
    val encryptedMediaUrl: String,
    val imageUrl: String?,
    val has320Kbps: Boolean = true,
    val language: String = "",
)

/**
 * High-fidelity 320 kbps AAC stream-URL resolver backed by the JioSaavn catalog.
 * Resolves regional Indian (Malayalam, Tamil, Telugu, Hindi, Kannada, Punjabi)
 * and international tracks to direct Azure/Akamai CDN 320 kbps audio streams.
 */
class JioSaavnStreamResolver(
    private val client: OkHttpClient,
) {
    private val logger = FlacLogger(TAG)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val fastClient: OkHttpClient = client.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun resolve(query: TrackQuery, requestedQuality: Int): FlacStreamUrl? = withContext(Dispatchers.IO) {
        val negKey = negativeCacheKey(query)
        val cachedMissAt = negativeCache[negKey]
        if (cachedMissAt != null) {
            if (System.currentTimeMillis() - cachedMissAt < NEGATIVE_CACHE_TTL_MS) {
                logger.d("JioSaavn negative cache hit for '${query.title}'; failing fast in 0ms")
                return@withContext null
            }
            negativeCache.remove(negKey)
        }

        var best: JioSaavnCandidate? = null
        for (term in buildSearchTerms(query).take(3)) {
            val results = search(term)
            if (results.isEmpty()) continue
            val match = pickBestCandidate(results, query, require320Kbps = true)
            if (match != null) {
                best = match
                break
            }
        }
        if (best == null) {
            logger.d("No strict match met verification gate for '${query.title}'")
            negativeCache[negKey] = System.currentTimeMillis()
            return@withContext null
        }

        val rawUrl = JioSaavnDecryptor.decryptMediaUrl(best.encryptedMediaUrl) ?: run {
            logger.w("Failed to decrypt JioSaavn media URL for '${best.title}'")
            negativeCache[negKey] = System.currentTimeMillis()
            return@withContext null
        }

        val songKey = "jiosaavn_${best.id}"
        JioSaavnQualityCache.storeRawUrl(songKey, rawUrl)
        val workingTier = JioSaavnQualityCache.getWorkingTier(songKey)
        val streamUrl = JioSaavnDecryptor.getUrlForTier(rawUrl, workingTier)
        val nominalBitrate = if (workingTier.nominalBitrateKbps > 0) workingTier.nominalBitrateKbps else 160
        logger.i("JioSaavn resolved ${workingTier.nominalBitrateKbps}kbps stream: $streamUrl for '${query.title}'")

        FlacStreamUrl(
            url = streamUrl,
            expiresAtMs = System.currentTimeMillis() + 86_400_000L, // 24 hours
            codec = "aac",
            bitsPerSample = 16,
            sampleRateHz = 44100,
            bitrateKbps = nominalBitrate,
            coverArtUrl = best.imageUrl?.replace("150x150", "500x500"),
            origin = ORIGIN,
        )
    }

    suspend fun fetchSongDetails(songId: String): JioSaavnCandidate? = withContext(Dispatchers.IO) {
        val cleanId = songId.removePrefix("jiosaavn_").trim()
        if (cleanId.isBlank()) return@withContext null
        try {
            val url = BASE_URL.toHttpUrl().newBuilder()
                .addQueryParameter("__call", "song.getDetails")
                .addQueryParameter("pids", cleanId)
                .addQueryParameter("_format", "json")
                .addQueryParameter("_marker", "0")
                .addQueryParameter("api_version", "4")
                .addQueryParameter("ctx", "web6dot0")
                .build()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Referer", "https://www.jiosaavn.com/")
                .build()

            val response = fastClient.newCall(request).execute()
            if (!response.isSuccessful) return@withContext null

            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return@withContext null

            val root = json.parseToJsonElement(body) as? JsonObject ?: return@withContext null
            val songs = root["songs"] as? JsonArray ?: return@withContext null
            parseCandidateList(songs).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w("Failed to fetch JioSaavn song details for '$cleanId': ${e.message}")
            null
        }
    }

    suspend fun resolveById(songId: String): FlacStreamUrl? = withContext(Dispatchers.IO) {
        val candidate = fetchSongDetails(songId) ?: return@withContext null
        val rawUrl = JioSaavnDecryptor.decryptMediaUrl(candidate.encryptedMediaUrl) ?: return@withContext null
        val songKey = if (candidate.id.startsWith("jiosaavn_")) candidate.id else "jiosaavn_${candidate.id}"
        JioSaavnQualityCache.storeRawUrl(songKey, rawUrl)
        val workingTier = JioSaavnQualityCache.getWorkingTier(songKey)
        val streamUrl = JioSaavnDecryptor.getUrlForTier(rawUrl, workingTier)
        val nominalBitrate = if (workingTier.nominalBitrateKbps > 0) workingTier.nominalBitrateKbps else 160
        FlacStreamUrl(
            url = streamUrl,
            expiresAtMs = System.currentTimeMillis() + 86_400_000L,
            codec = "aac",
            bitsPerSample = 16,
            sampleRateHz = 44100,
            bitrateKbps = nominalBitrate,
            coverArtUrl = candidate.imageUrl?.replace("150x150", "500x500"),
            origin = ORIGIN,
        )
    }

    fun buildSearchTerms(query: TrackQuery): List<String> = buildList {
        val originLanguage = extractOriginLanguage(query.title, query.album)
        val movieName = extractMovieName(query.title)
        val cleanTitle = cleanString(query.title)
        val primaryArtist = cleanArtistDisplayTokens(query.artist).firstOrNull().orEmpty()

        if (originLanguage != null) {
            if (cleanTitle.isNotBlank() && !movieName.isNullOrBlank()) {
                add("$cleanTitle $movieName $originLanguage")
            }
            if (cleanTitle.isNotBlank()) {
                add("$cleanTitle $originLanguage")
            }
            if (cleanTitle.isNotBlank() && primaryArtist.isNotBlank()) {
                add("$cleanTitle $primaryArtist $originLanguage")
            }
        } else {
            if (cleanTitle.isNotBlank() && !movieName.isNullOrBlank()) {
                add("$cleanTitle $movieName")
            }
            if (cleanTitle.isNotBlank() && primaryArtist.isNotBlank()) {
                add("$cleanTitle $primaryArtist")
            }
            if (cleanTitle.isNotBlank()) {
                add(cleanTitle)
            }
        }
    }.distinct().take(3)

    private fun search(searchTerm: String): List<JioSaavnCandidate> = searchWithLimit(searchTerm, 10)

    suspend fun searchSongs(query: String, limit: Int = 30): List<JioSaavnCandidate> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val results = searchWithLimit(query, limit)
        if (results.isNotEmpty()) {
            return@withContext results
        }
        val clean = cleanString(query)
        if (clean.isNotBlank() && clean != query) {
            val fallback = searchWithLimit(clean, limit)
            if (fallback.isNotEmpty()) {
                return@withContext fallback
            }
        }
        emptyList()
    }

    private fun searchWithLimit(searchTerm: String, limit: Int): List<JioSaavnCandidate> {
        return try {
            val url = BASE_URL.toHttpUrl().newBuilder()
                .addQueryParameter("__call", "search.getResults")
                .addQueryParameter("_format", "json")
                .addQueryParameter("_marker", "0")
                .addQueryParameter("api_version", "4")
                .addQueryParameter("ctx", "web6dot0")
                .addQueryParameter("n", limit.toString())
                .addQueryParameter("p", "1")
                .addQueryParameter("q", searchTerm)
                .build()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Referer", "https://www.jiosaavn.com/")
                .build()

            val response = fastClient.newCall(request).execute()
            if (!response.isSuccessful) return emptyList()

            val body = response.body?.string().orEmpty()
            parseSearchResponse(body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w("JioSaavn search failed for '$searchTerm': ${e.message}")
            emptyList()
        }
    }

    fun parseSearchResponse(jsonString: String): List<JioSaavnCandidate> {
        if (jsonString.isBlank()) return emptyList()
        return try {
            val root = json.parseToJsonElement(jsonString) as? JsonObject ?: return emptyList()
            val results = root["results"] as? JsonArray ?: return emptyList()
            parseCandidateList(results)
        } catch (e: Exception) {
            logger.w("Failed to parse JioSaavn search response: ${e.message}")
            emptyList()
        }
    }

    private fun parseCandidateList(elements: JsonArray): List<JioSaavnCandidate> {
        return elements.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val title = unescapeHtml(obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val subtitle = unescapeHtml(obj["subtitle"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val image = obj["image"]?.jsonPrimitive?.contentOrNull
            val moreInfo = obj["more_info"] as? JsonObject
            val album = unescapeHtml(moreInfo?.get("album")?.jsonPrimitive?.contentOrNull.orEmpty())
            val encUrl = moreInfo?.get("encrypted_media_url")?.jsonPrimitive?.contentOrNull.orEmpty()
            val durationStr = moreInfo?.get("duration")?.jsonPrimitive?.contentOrNull.orEmpty()
            val durationSec = durationStr.toLongOrNull() ?: 0L
            val has320Kbps = moreInfo?.get("320kbps")?.jsonPrimitive?.contentOrNull
                ?.let { !it.equals("false", ignoreCase = true) } ?: true
            val language = unescapeHtml(
                obj["language"]?.jsonPrimitive?.contentOrNull
                    ?: moreInfo?.get("language")?.jsonPrimitive?.contentOrNull.orEmpty(),
            )

            val artistMap = moreInfo?.get("artistMap") as? JsonObject
            val artists = mutableListOf<String>()
            for (roleKey in listOf("primary_artists", "music", "singers", "featured_artists", "artists")) {
                (artistMap?.get(roleKey) as? JsonArray)?.forEach { a ->
                    (a as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.let { artists.add(unescapeHtml(it)) }
                }
            }
            if (artists.isEmpty() && subtitle.isNotBlank()) {
                artists.add(subtitle.substringBefore(" - ").trim())
            }

            if (id.isNotBlank() && title.isNotBlank() && encUrl.isNotBlank()) {
                JioSaavnCandidate(
                    id = id,
                    title = title,
                    subtitle = subtitle,
                    album = album,
                    durationSec = durationSec,
                    artists = artists.distinct(),
                    encryptedMediaUrl = encUrl,
                    imageUrl = image,
                    has320Kbps = has320Kbps,
                    language = language,
                )
            } else null
        }
    }

    fun pickBestCandidate(
        candidates: List<JioSaavnCandidate>,
        query: TrackQuery,
        require320Kbps: Boolean = false,
    ): JioSaavnCandidate? {
        val scored = candidates.mapNotNull { candidate ->
            if (require320Kbps && !candidate.has320Kbps) return@mapNotNull null
            val score = scoreCandidate(candidate, query) ?: return@mapNotNull null
            candidate to score
        }.sortedByDescending { it.second }

        return scored.firstOrNull()?.first
    }

    private fun scoreCandidate(candidate: JioSaavnCandidate, query: TrackQuery): Double? {
        val originLanguage = extractOriginLanguage(query.title, query.album)
        val cleanQueryTitle = cleanString(query.title).lowercase()
        val cleanCandidateTitle = cleanString(candidate.title).lowercase()
        if (cleanQueryTitle.isBlank() || cleanCandidateTitle.isBlank()) return null

        // Hard language lock: never swap an explicitly-labeled regional track (e.g. Malayalam)
        // for a different language (e.g. Hindi), and never let a tagged dub hijack an untagged release.
        val candidateMetaLang = extractExplicitLanguageFromMeta(candidate.title, candidate.album)
        val candidateApiLang = normalizeKnownLanguage(candidate.language)
        if (originLanguage != null) {
            if (candidateMetaLang != null && candidateMetaLang != originLanguage) {
                return null
            }
            if (candidateApiLang != null && candidateApiLang != originLanguage) {
                return null
            }
        } else if (candidateMetaLang != null) {
            // Origin has no explicit language tag: reject explicitly tagged dubbed editions like (Hindi)/(Telugu).
            return null
        }

        // Reject remix/slowed/reverb/instrumental/lofi/karaoke/orchestral/mashup/cover mismatches
        val queryVariants = extractVariantTags(query.title)
        val candidateVariants = extractVariantTags(candidate.title)
        if (queryVariants != candidateVariants) {
            return null
        }

        // 1. Strict Title Match (exact or token overlap >= 0.75)
        var score = 0.0
        if (originLanguage != null && (candidateMetaLang == originLanguage || candidateApiLang == originLanguage)) {
            score += 30.0
        }
        val isExactTitle = cleanCandidateTitle == cleanQueryTitle
        if (isExactTitle) {
            score += 60.0
        } else {
            val qTokens = cleanQueryTitle.split(" ").filter { it.isNotBlank() }.toSet()
            val cTokens = cleanCandidateTitle.split(" ").filter { it.isNotBlank() }.toSet()
            val maxTokens = maxOf(qTokens.size, cTokens.size)
            val overlap = if (maxTokens > 0) {
                qTokens.intersect(cTokens).size.toDouble() / maxTokens.toDouble()
            } else {
                0.0
            }
            if (overlap < 0.75) {
                return null
            }
            score += 40.0 * overlap
        }

        // 1b. Movie / Album match bonus (e.g. YT `(From "Jigarthanda DoubleX")` vs JioSaavn album `Jigarthanda DoubleX (OST)`)
        val queryMovie = extractMovieName(query.title)
        val hasMovieMatch = queryMovie != null && movieMatchesAlbum(queryMovie, candidate.album)
        if (hasMovieMatch) {
            score += 25.0
        }

        // 2. Containment-based YouTube-artist recall (never penalize extra actor/lyricist credits on JioSaavn!)
        val queryArtistTokens = cleanArtistTokens(query.artist)
        var matchedArtistCount = 0
        var exactArtistMatch = false
        if (queryArtistTokens.isNotEmpty()) {
            val candidateArtistSources = if (candidate.artists.isNotEmpty()) {
                candidate.artists
            } else {
                listOfNotNull(candidate.subtitle?.substringBefore(" - "))
            }
            val candidateArtistTokens = candidateArtistSources
                .flatMap { cleanArtistTokens(it) }
                .distinct()

            matchedArtistCount = queryArtistTokens.count { qa ->
                candidateArtistTokens.any { ca -> artistsMatch(qa, ca) }
            }
            exactArtistMatch = queryArtistTokens.any { qa -> candidateArtistTokens.any { it == qa } }

            if (matchedArtistCount == 0 && !(hasMovieMatch && isExactTitle)) {
                return null
            }
            if (matchedArtistCount > 0) {
                score += if (exactArtistMatch) 30.0 else 22.0
                if (matchedArtistCount >= 2 || matchedArtistCount == queryArtistTokens.size) {
                    score += 8.0
                }
            }
        }

        // 3. Asymmetric OMV Duration Sync Guard:
        //    - Reject candidates > 4s LONGER than YT (extended/slowed/wrong cut).
        //    - Allow clean studio tracks up to 35s SHORTER than YT when title + movie/composer strongly match (handles OMV intro/dialogue gap).
        val queryDurSec = (query.durationMs ?: 0L) / 1000L
        if (candidate.durationSec > 0L && queryDurSec > 0L) {
            val diff = candidate.durationSec - queryDurSec
            if (diff > 4L) {
                return null
            }
            if (diff < -35L) {
                return null
            }
            val absDiff = abs(diff)
            if (absDiff <= 2L) {
                score += 25.0
            } else if (absDiff <= 4L) {
                score += 10.0
            } else if (hasMovieMatch || (exactArtistMatch && isExactTitle)) {
                score += 8.0
            } else {
                return null
            }
        }

        if (candidate.has320Kbps) {
            score += 5.0
        }

        return score
    }

    private fun artistsMatch(qa: String, ca: String): Boolean {
        if (qa == ca) return true
        val qaCompact = qa.replace(" ", "")
        val caCompact = ca.replace(" ", "")
        if (qaCompact.length >= 4 && qaCompact == caCompact) return true
        if (qa.length >= 4 && ca.length >= 4 && (qa.contains(ca) || ca.contains(qa))) return true
        val qaWords = qa.split(" ").filter { it.length >= 4 }
        val caWords = ca.split(" ").filter { it.length >= 4 }
        if (qaWords.any { qw -> caWords.any { cw -> qw == cw } }) return true
        return qaWords.any { qw ->
            qw.length >= 5 && caWords.any { cw ->
                cw.length >= 5 && editDistanceAtMostOne(qw, cw)
            }
        }
    }

    private fun editDistanceAtMostOne(a: String, b: String): Boolean {
        if (a == b) return true
        val lenDiff = abs(a.length - b.length)
        if (lenDiff > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                if (a.length > b.length) {
                    i++
                } else if (b.length > a.length) {
                    j++
                } else {
                    i++
                    j++
                }
            }
        }
        if (i < a.length || j < b.length) edits++
        return edits <= 1
    }

    private fun extractVariantTags(rawTitle: String): Set<String> {
        val normalized = rawTitle.lowercase()
            .replace(Regex("""[^\p{L}\p{Nd}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
        val tags = mutableSetOf<String>()
        for (keyword in VARIANT_KEYWORDS) {
            if (Regex("""\b${Regex.escape(keyword)}\b""").containsMatchIn(normalized)) {
                tags.add(keyword)
            }
        }
        if (Regex("""\blo\s+fi\b""").containsMatchIn(normalized)) {
            tags.add("lofi")
        }
        return tags
    }

    internal fun extractOriginLanguage(rawTitle: String, rawAlbum: String? = null): String? {
        detectExplicitLanguage(rawTitle)?.let { return it }
        if (!rawAlbum.isNullOrBlank()) {
            detectExplicitLanguage(rawAlbum)?.let { return it }
        }
        detectScriptLanguage(rawTitle)?.let { return it }
        if (!rawAlbum.isNullOrBlank()) {
            detectScriptLanguage(rawAlbum)?.let { return it }
        }
        return null
    }

    private fun extractExplicitLanguageFromMeta(title: String, album: String?): String? {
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

    private fun detectExplicitLanguage(text: String): String? {
        val lower = text.lowercase()
        for (lang in KNOWN_LANGUAGES) {
            val pattern = Regex("""(?<![\p{L}\p{N}])${Regex.escape(lang)}(?![\p{L}\p{N}])""")
            if (pattern.containsMatchIn(lower)) return lang
        }
        return null
    }

    private fun normalizeKnownLanguage(raw: String?): String? {
        val lower = raw?.trim()?.lowercase().orEmpty()
        if (lower.isEmpty()) return null
        return KNOWN_LANGUAGES.firstOrNull { lower == it || lower.startsWith(it) }
    }

    private fun detectScriptLanguage(text: String): String? {
        for (ch in text) {
            when (ch.code) {
                in 0x0D00..0x0D7F -> return "malayalam"
                in 0x0B80..0x0BFF -> return "tamil"
                in 0x0C00..0x0C7F -> return "telugu"
                in 0x0900..0x097F -> return "hindi"
                in 0x0C80..0x0CFF -> return "kannada"
                in 0x0980..0x09FF -> return "bengali"
            }
        }
        return null
    }

    private fun extractMovieName(rawTitle: String): String? {
        val fromQuoted = FROM_QUOTED_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)
        val fromUnquoted = FROM_UNQUOTED_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)
        val pipeTail = PIPE_SUFFIX_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)
        val raw = (fromQuoted ?: fromUnquoted ?: pipeTail)?.trim() ?: return null
        val cleaned =
            cleanString(
                raw
                    .replace(OST_SUFFIX_REGEX, "")
                    .replace(LANG_TAG_REGEX, ""),
            )
        return cleaned.takeIf { it.length >= 2 }
    }

    private fun movieMatchesAlbum(movieName: String, album: String?): Boolean {
        if (album.isNullOrBlank()) return false
        val cleanedAlbum =
            cleanString(
                album
                    .replace(OST_SUFFIX_REGEX, "")
                    .replace(LANG_TAG_REGEX, ""),
            ).lowercase()
        val cleanedMovie = movieName.lowercase()
        if (cleanedAlbum.isBlank() || cleanedMovie.isBlank()) return false
        if (cleanedAlbum == cleanedMovie || cleanedAlbum.contains(cleanedMovie) || cleanedMovie.contains(cleanedAlbum)) {
            return true
        }
        val movieTokens = cleanedMovie.split(" ").filter { it.length >= 2 && it !in MOVIE_STOP_WORDS }.toSet()
        val albumTokens = cleanedAlbum.split(" ").filter { it.length >= 2 && it !in MOVIE_STOP_WORDS }.toSet()
        if (movieTokens.isEmpty() || albumTokens.isEmpty()) return false
        val matched = movieTokens.intersect(albumTokens).size
        return matched.toDouble() / movieTokens.size.toDouble() >= 0.75
    }

    private fun cleanArtistDisplayTokens(artistRaw: String): List<String> {
        if (artistRaw.isBlank()) return emptyList()
        val stripped = artistRaw
            .replace(Regex("""(?i)\s*-\s*topic\b"""), "")
            .replace(Regex("""(?i)vevo\b"""), "")
            .replace(Regex("""(?i)\bofficial\b"""), "")
        return stripped
            .split(Regex("""(?i)[,;&/|]|\s+\bx\b\s+|\bfeat(?:uring)?\.?\b|\bft\.?\b|\bwith\b"""))
            .map { cleanString(it) }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun cleanArtistTokens(artistRaw: String): List<String> =
        cleanArtistDisplayTokens(artistRaw)
            .map { it.lowercase() }
            .distinct()

    private fun cleanString(str: String): String {
        return str
            .replace(Regex("""\|.*$"""), "")
            .replace(Regex("""(?i)\s*-\s*official\s*(?:music\s*)?(?:video|audio|lyric(?:al)?(?:\s*video)?|full\s*song)?\b.*$"""), "")
            .replace(Regex("""(?i)\s*-\s*(?:lyrical(?:\s*video)?|lyric\s*video|full\s*song)\b.*$"""), "")
            .replace(Regex("""(?i)\(official\s*(?:music\s*)?(?:video|audio|lyric(?:al)?|visualizer)?\)"""), "")
            .replace(Regex("""(?i)\[official\s*(?:music\s*)?(?:video|audio|lyric(?:al)?|visualizer)?\]"""), "")
            .replace(Regex("""(?i)\((?:lyric(?:al)?\s*video|lyrical|visualizer|audio|video|full\s*song|hd|4k)\)"""), "")
            .replace(Regex("""(?i)\[(?:lyric(?:al)?\s*video|lyrical|visualizer|audio|video|full\s*song|hd|4k)\]"""), "")
            .replace(FROM_QUOTED_REGEX, "")
            .replace(FROM_UNQUOTED_REGEX, "")
            .replace(LANG_TAG_REGEX, "")
            .replace(TRAILING_BARE_LANG_REGEX, "")
            .replace(Regex("""[^\p{L}\p{Nd}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun unescapeHtml(text: String): String {
        return text.replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun negativeCacheKey(query: TrackQuery): String {
        val t = cleanString(query.title).lowercase()
        val a = cleanArtistTokens(query.artist).firstOrNull().orEmpty()
        val lang = extractOriginLanguage(query.title, query.album).orEmpty()
        return "$NEGATIVE_CACHE_VERSION|$t|$a|$lang"
    }

    companion object {
        const val TAG = "JioSaavnStreamResolver"
        const val ORIGIN = "jiosaavn"
        const val BASE_URL = "https://www.jiosaavn.com/api.php"
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val NEGATIVE_CACHE_VERSION = "v2"
        private const val NEGATIVE_CACHE_TTL_MS = 30 * 60 * 1000L
        private const val NEGATIVE_CACHE_MAX_SIZE = 300
        private val KNOWN_LANGUAGES = listOf(
            "malayalam",
            "tamil",
            "telugu",
            "hindi",
            "kannada",
            "bengali",
            "punjabi",
            "marathi",
        )
        private val FROM_QUOTED_REGEX =
            Regex("""[\(\[]\s*from\s+["'“”‘’]([^"'“”‘’]+)["'“”‘’]\s*[\)\]]""", RegexOption.IGNORE_CASE)
        private val FROM_UNQUOTED_REGEX =
            Regex("""[\(\[]\s*from\s+([^\]\)]+?)[\)\]]""", RegexOption.IGNORE_CASE)
        private val PIPE_SUFFIX_REGEX = Regex("""\s*\|\s*([^|]+)$""")
        private val OST_SUFFIX_REGEX =
            Regex("""(?i)\(?(?:original\s+motion\s+picture\s+soundtrack|soundtrack|ost)\)?""")
        private val LANG_TAG_REGEX =
            Regex("""(?i)[\(\[](?:malayalam|tamil|telugu|hindi|kannada|punjabi|bengali|marathi)[^\)\]]*[\)\]]""")
        private val TRAILING_BARE_LANG_REGEX =
            Regex("""(?i)\s+(?:malayalam|tamil|telugu|hindi|kannada|punjabi|bengali|marathi)(?:\s+version)?\s*$""")
        private val MOVIE_STOP_WORDS = setOf("the", "of", "in", "and", "part", "vol", "movie", "film", "song", "songs")
        private val VARIANT_KEYWORDS = listOf(
            "remix",
            "slowed",
            "reverb",
            "instrumental",
            "lofi",
            "karaoke",
            "orchestral",
            "mashup",
            "cover",
        )
        private val negativeCache: MutableMap<String, Long> = Collections.synchronizedMap(
            object : LinkedHashMap<String, Long>(NEGATIVE_CACHE_MAX_SIZE, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>): Boolean =
                    size > NEGATIVE_CACHE_MAX_SIZE
            },
        )

        fun markNegative(title: String, artist: String) {
            val cleanT = title
                .replace(Regex("""\|.*$"""), "")
                .replace(Regex("""[^\p{L}\p{Nd}\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .lowercase()
            val cleanA = artist
                .replace(Regex("""(?i)\s*-\s*topic\b"""), "")
                .split(Regex("""(?i)[,;&/|]|\bfeat(?:uring)?\.?\b|\bft\.?\b"""))
                .firstOrNull()
                ?.replace(Regex("""[^\p{L}\p{Nd}\s]"""), " ")
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                ?.lowercase()
                .orEmpty()
            if (cleanT.isNotBlank()) {
                negativeCache["$cleanT|$cleanA"] = System.currentTimeMillis()
            }
        }

        fun clearNegativeCache() {
            negativeCache.clear()
        }
    }
}
