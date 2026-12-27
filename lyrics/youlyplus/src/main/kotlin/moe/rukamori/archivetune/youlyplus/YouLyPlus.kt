/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.youlyplus

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.lyrics.LyricsQueryNormalizer
import moe.rukamori.archivetune.youlyplus.models.YouLyPlusLine
import moe.rukamori.archivetune.youlyplus.models.YouLyPlusLyricsResponse
import moe.rukamori.archivetune.youlyplus.models.YouLyPlusMetadata
import moe.rukamori.archivetune.youlyplus.models.YouLyPlusTtmlResponse
import java.util.Locale

object YouLyPlus {
    private const val TTML_PATH = "v1/ttml/get"
    private const val LYRICS_PATH = "v2/lyrics/get"

    private val baseUrls =
        listOf(
            "https://lyricsplus.binimum.org/",
            "https://lyricsplus.prjktla.my.id/",
            "https://lyricsplus.prjktla.workers.dev/",
            "https://lyricsplus.atomix.one/",
            "https://lyricsplus-seven.vercel.app/",
        )

    private val jsonFormat by lazy {
        Json {
            isLenient = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                requestTimeoutMillis = 4_500
                connectTimeoutMillis = 3_000
                socketTimeoutMillis = 4_500
            }

            defaultRequest {
                headers.append("Accept", "application/json")
                headers.append("User-Agent", "ArchiveTune")
            }

            expectSuccess = false
        }
    }

    var logger: ((String) -> Unit)? = null

    suspend fun getLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int = -1,
    ): Result<String> {
        val q = LyricsQueryNormalizer.cleanQuery(title, artist, album)
        if (q.title.isBlank() || q.fullCleanArtist.isBlank()) {
            return Result.failure(IllegalArgumentException("Song title and artist are required"))
        }

        return try {
            val lyrics =
                fetchTtml(title, artist, q.title, q.fullCleanArtist, q.album.orEmpty(), durationSeconds)
                    ?: fetchLyricsAsLrc(title, artist, q.title, q.fullCleanArtist, q.album.orEmpty(), durationSeconds)
                    ?: throw IllegalStateException("Lyrics unavailable")
            Result.success(lyrics)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getAllLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int = -1,
        callback: (String) -> Unit,
    ) {
        getLyrics(
            title = title,
            artist = artist,
            album = album,
            durationSeconds = durationSeconds,
        ).onSuccess(callback)
    }

    private fun isMetadataAcceptable(
        rawTitle: String,
        rawArtist: String,
        queryDurationSec: Int,
        metaTitle: String?,
        metaArtist: String?,
        metaDurationSec: Int?,
        metadata: YouLyPlusMetadata?,
    ): Boolean {
        val resolvedTitle = metadata?.title?.takeIf { it.isNotBlank() } ?: metaTitle?.takeIf { it.isNotBlank() }
        val resolvedArtist = metadata?.artist?.takeIf { it.isNotBlank() } ?: metaArtist?.takeIf { it.isNotBlank() }
        val resolvedDur =
            metadata?.duration?.takeIf { it > 0 }
                ?: metadata?.durationMs?.takeIf { it > 0L }?.let { (it / 1000L).toInt() }
                ?: metaDurationSec?.takeIf { it > 0 }
                ?: -1
        if (resolvedTitle == null && resolvedArtist == null && resolvedDur <= 0) return true
        return LyricsQueryNormalizer.isStrictMatch(
            queryTitle = rawTitle,
            queryArtist = rawArtist,
            queryDurationSec = queryDurationSec,
            candidateTitle = resolvedTitle ?: rawTitle,
            candidateArtist = resolvedArtist.orEmpty(),
            candidateDurationSec = resolvedDur,
            maxDurationDeltaSec = 6,
        )
    }

    private suspend fun fetchTtml(
        rawTitle: String,
        rawArtist: String,
        title: String,
        artist: String,
        album: String,
        durationSeconds: Int,
    ): String? =
        fetchFromMirrors(TTML_PATH, title, artist, album, durationSeconds) { body ->
            val trimmed = body.trim()
            if (trimmed.startsWith("<")) {
                trimmed.takeIf { it.isNotBlank() }
            } else {
                val parsed = jsonFormat.decodeFromString<YouLyPlusTtmlResponse>(body)
                if (!isMetadataAcceptable(rawTitle, rawArtist, durationSeconds, parsed.title, parsed.artist, parsed.duration, parsed.metadata)) {
                    null
                } else {
                    parsed.ttml?.trim()?.takeIf { it.isNotBlank() && it.startsWith("<") }
                }
            }
        }

    private suspend fun fetchLyricsAsLrc(
        rawTitle: String,
        rawArtist: String,
        title: String,
        artist: String,
        album: String,
        durationSeconds: Int,
    ): String? =
        fetchFromMirrors(LYRICS_PATH, title, artist, album, durationSeconds) { body ->
            val response = jsonFormat.decodeFromString<YouLyPlusLyricsResponse>(body)
            if (!isMetadataAcceptable(rawTitle, rawArtist, durationSeconds, response.title, response.artist, response.duration, response.metadata)) {
                null
            } else {
                response.toLyricsText()
            }
        }

    private suspend fun fetchFromMirrors(
        path: String,
        title: String,
        artist: String,
        album: String,
        durationSeconds: Int,
        decode: (String) -> String?,
    ): String? =
        supervisorScope {
            val pending: MutableList<Deferred<String?>> =
                baseUrls.map { baseUrl ->
                    async {
                        currentCoroutineContext().ensureActive()
                        val endpoint = baseUrl + path
                        try {
                            val response =
                                client.get(endpoint) {
                                    parameter("title", title)
                                    parameter("artist", artist)
                                    if (album.isNotBlank()) parameter("album", album)
                                    if (durationSeconds > 0) parameter("duration", durationSeconds)
                                }
                            if (!response.status.isSuccess()) return@async null
                            val body = response.bodyAsText()
                            decode(body)?.takeIf { it.isNotBlank() }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            logger?.invoke("YouLyPlus $path fetch error from $baseUrl: ${e.message}")
                            null
                        }
                    }
                }.toMutableList()
            val allJobs = pending.toList()
            try {
                while (pending.isNotEmpty()) {
                    val (finished, result) =
                        select<Pair<Deferred<String?>, String?>> {
                            pending.forEach { deferred ->
                                deferred.onAwait { deferred to it }
                            }
                        }
                    pending.remove(finished)
                    if (!result.isNullOrBlank()) {
                        logger?.invoke("YouLyPlus $path matched concurrently (length=${result.length})")
                        return@supervisorScope result
                    }
                }
                null
            } finally {
                allJobs.forEach { it.cancel() }
            }
        }

    private fun YouLyPlusLyricsResponse.toLyricsText(): String? {
        if (lyrics.isEmpty()) return null

        val timedLines = lyrics.filter { it.time != null }
        if (timedLines.isNotEmpty()) {
            return timedLines
                .joinToString("\n") { line ->
                    buildString {
                        append(formatLrcTimestamp(line.time ?: 0L, bracketed = true))
                        val syllables = line.syllabus.orEmpty().filter { !it.text.isNullOrBlank() && it.time != null }
                        if (type.equals("Word", ignoreCase = true) && syllables.isNotEmpty()) {
                            syllables.forEach { syllable ->
                                append(formatLrcTimestamp(syllable.time ?: 0L, bracketed = false))
                                append(syllable.text.orEmpty())
                            }
                        } else {
                            append(line.text.orEmpty())
                        }
                    }
                }.takeIf { it.isNotBlank() }
        }

        return lyrics
            .mapNotNull(YouLyPlusLine::text)
            .map(String::trim)
            .filter(String::isNotBlank)
            .joinToString("\n")
            .takeIf(String::isNotBlank)
    }

    private fun formatLrcTimestamp(
        timeMs: Long,
        bracketed: Boolean,
    ): String {
        val safeTime = timeMs.coerceAtLeast(0L)
        val minutes = safeTime / 60000L
        val seconds = (safeTime % 60000L) / 1000L
        val millis = safeTime % 1000L
        val timestamp = String.format(Locale.US, "%02d:%02d.%03d", minutes, seconds, millis)
        return if (bracketed) "[$timestamp]" else "<$timestamp>"
    }
}
