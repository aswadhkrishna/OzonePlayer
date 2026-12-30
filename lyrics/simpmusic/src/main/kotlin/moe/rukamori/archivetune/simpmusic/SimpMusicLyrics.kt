/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.simpmusic

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.lyrics.LyricsQueryNormalizer
import moe.rukamori.archivetune.simpmusic.models.LyricsData
import moe.rukamori.archivetune.simpmusic.models.SimpMusicApiResponse
import kotlin.math.abs

object SimpMusicLyrics {
    private const val BASE_URL = "https://api-lyrics.simpmusic.org/v1/"
    private const val MAX_DURATION_DELTA_SEC = 6

    private val client by lazy {
        HttpClient(CIO) {
            install(ContentNegotiation) {
                json(
                    Json {
                        isLenient = true
                        ignoreUnknownKeys = true
                        explicitNulls = false
                    },
                )
            }

            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
                socketTimeoutMillis = 15000
            }

            defaultRequest {
                url(BASE_URL)
                header(HttpHeaders.Accept, "application/json")
                header(HttpHeaders.UserAgent, "SimpMusicLyrics/1.0")
                header(HttpHeaders.ContentType, "application/json")
            }

            expectSuccess = false
        }
    }

    suspend fun getLyricsByVideoId(videoId: String): List<LyricsData> =
        runCatching {
            val response = client.get(BASE_URL + videoId)

            if (response.status == HttpStatusCode.OK) {
                val apiResponse = response.body<SimpMusicApiResponse>()
                if (apiResponse.success) {
                    apiResponse.data
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())

    private fun LyricsData.isValidForQuery(
        title: String,
        artist: String,
        duration: Int,
    ): Boolean {
        val candDuration = this.duration ?: 0
        if (duration > 0 && candDuration > 0 && abs(candDuration - duration) > MAX_DURATION_DELTA_SEC) {
            return false
        }
        val candTitle = this.title?.trim().orEmpty()
        val candArtist = this.artist?.trim().orEmpty()
        if (title.isNotBlank() && (candTitle.isNotBlank() || candArtist.isNotBlank())) {
            return LyricsQueryNormalizer.isStrictMatch(
                queryTitle = title,
                queryArtist = artist,
                queryDurationSec = duration,
                candidateTitle = candTitle.ifBlank { title },
                candidateArtist = candArtist,
                candidateDurationSec = candDuration,
                maxDurationDeltaSec = MAX_DURATION_DELTA_SEC,
            )
        }
        return true
    }

    suspend fun getLyrics(
        videoId: String,
        duration: Int = 0,
        title: String = "",
        artist: String = "",
    ): Result<String> =
        runCatching {
            val tracks = getLyricsByVideoId(videoId)
                .filter { it.isValidForQuery(title, artist, duration) }

            if (tracks.isEmpty()) {
                throw IllegalStateException("Lyrics unavailable")
            }

            val bestMatch =
                tracks.maxByOrNull { track ->
                    val syncScore = when {
                        !track.richSyncLyrics.isNullOrBlank() -> 20.0
                        !track.syncedLyrics.isNullOrBlank() -> 10.0
                        else -> 0.0
                    }
                    val durationPenalty = if (duration > 0 && (track.duration ?: 0) > 0) {
                        abs((track.duration ?: 0) - duration) * 0.1
                    } else {
                        0.0
                    }
                    syncScore - durationPenalty
                }

            val lyrics =
                bestMatch?.richSyncLyrics?.takeIf { it.isNotBlank() }
                    ?: bestMatch?.syncedLyrics?.takeIf { it.isNotBlank() }
                    ?: bestMatch?.plainLyrics?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Lyrics unavailable")

            lyrics
        }

    suspend fun getAllLyrics(
        videoId: String,
        duration: Int = 0,
        title: String = "",
        artist: String = "",
        callback: (String) -> Unit,
    ) {
        val tracks = getLyricsByVideoId(videoId)
            .filter { it.isValidForQuery(title, artist, duration) }
        var count = 0
        var plain = 0

        val sortedTracks =
            if (duration > 0) {
                tracks.sortedBy { abs((it.duration ?: duration) - duration) }
            } else {
                tracks
            }

        sortedTracks.forEach { track ->
            if (count <= 4) {
                val synced = track.richSyncLyrics?.takeIf { it.isNotBlank() } ?: track.syncedLyrics?.takeIf { it.isNotBlank() }
                if (synced != null) {
                    count++
                    callback(synced)
                }
                if (track.plainLyrics != null && plain == 0) {
                    count++
                    plain++
                    callback(track.plainLyrics)
                }
            }
        }
    }
}
