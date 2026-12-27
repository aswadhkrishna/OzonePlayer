/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lrclib

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.lrclib.models.Track
import moe.rukamori.archivetune.lrclib.models.bestMatchingFor
import moe.rukamori.archivetune.lyrics.LyricsQueryNormalizer
import kotlin.math.abs

object LrcLib {
    private const val MAX_SEARCH_RESULTS = 5
    private const val MAX_DURATION_DELTA_SECONDS = 6

    private val client by lazy {
        HttpClient(CIO) {
            install(ContentNegotiation) {
                json(
                    Json {
                        isLenient = true
                        ignoreUnknownKeys = true
                    },
                )
            }

            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
                socketTimeoutMillis = 15000
            }

            defaultRequest {
                url("https://lrclib.net")
            }

            expectSuccess = true
        }
    }

    private suspend fun queryLyrics(
        artist: String,
        title: String,
        album: String? = null,
    ): List<Track> =
        client
            .get("/api/search") {
                parameter("track_name", title)
                if (artist.isNotBlank()) parameter("artist_name", artist)
                if (!album.isNullOrBlank()) parameter("album_name", album)
            }.body<List<Track>>()
            .filter { track -> track.syncedLyrics.isUsableLyrics() || track.plainLyrics.isUsableLyrics() }

    private fun List<Track>.filterStrictMatches(
        rawTitle: String,
        rawArtist: String,
        duration: Int,
    ): List<Track> =
        filter { track ->
            LyricsQueryNormalizer.isStrictMatch(
                queryTitle = rawTitle,
                queryArtist = rawArtist,
                queryDurationSec = duration,
                candidateTitle = track.trackName,
                candidateArtist = track.artistName,
                candidateDurationSec = track.duration.toInt(),
                maxDurationDeltaSec = MAX_DURATION_DELTA_SECONDS,
            )
        }

    private suspend fun searchValidatedTracks(
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): List<Track> {
        val q = LyricsQueryNormalizer.cleanQuery(title, artist, album)
        if (q.title.isBlank()) return emptyList()

        val firstPass =
            runCatching { queryLyrics(q.fullCleanArtist, q.title, q.album) }
                .getOrDefault(emptyList())
                .filterStrictMatches(title, artist, duration)
        if (firstPass.isNotEmpty()) return firstPass

        if (!q.album.isNullOrBlank()) {
            val noAlbumPass =
                runCatching { queryLyrics(q.fullCleanArtist, q.title, null) }
                    .getOrDefault(emptyList())
                    .filterStrictMatches(title, artist, duration)
            if (noAlbumPass.isNotEmpty()) return noAlbumPass
        }

        if (q.primaryArtist.isNotBlank() && !q.primaryArtist.equals(q.fullCleanArtist, ignoreCase = true)) {
            val primaryArtistPass =
                runCatching { queryLyrics(q.primaryArtist, q.title, null) }
                    .getOrDefault(emptyList())
                    .filterStrictMatches(title, artist, duration)
            if (primaryArtistPass.isNotEmpty()) return primaryArtistPass
        }

        // Title-only fallback guarded by strict Title + Artist + Duration <= 6s validation
        if (q.artist.isNotBlank()) {
            val titleOnlyPass =
                runCatching { queryLyrics("", q.title, null) }
                    .getOrDefault(emptyList())
                    .filterStrictMatches(title, artist, duration)
            if (titleOnlyPass.isNotEmpty()) return titleOnlyPass
        }

        return emptyList()
    }

    suspend fun getLyrics(
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
    ) = runCatching {
        val tracks = searchValidatedTracks(title, artist, duration, album)
        val best = tracks.bestMatchingFor(duration, title, artist)
            ?: throw IllegalStateException("Lyrics unavailable")
        best.preferredLyrics() ?: throw IllegalStateException("Lyrics unavailable")
    }

    suspend fun getAllLyrics(
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
        callback: (String) -> Unit,
    ) {
        val tracks = searchValidatedTracks(title, artist, duration, album)
        var count = 0
        var emittedPlainLyrics = false

        val sortedTracks =
            tracks.sortedWith(
                compareByDescending<Track> { if (it.syncedLyrics.isUsableLyrics()) 1 else 0 }
                    .thenByDescending { track ->
                        LyricsQueryNormalizer.matchScore(
                            queryTitle = title,
                            queryArtist = artist,
                            queryDurationSec = duration,
                            candidateTitle = track.trackName,
                            candidateArtist = track.artistName,
                            candidateDurationSec = track.duration.toInt(),
                        )
                    }.thenBy { track ->
                        if (duration > 0) abs(track.duration.toInt() - duration) else 0
                    },
            )

        sortedTracks.forEach { track ->
            currentCoroutineContext().ensureActive()
            if (count >= MAX_SEARCH_RESULTS) return

            track.syncedLyrics?.takeIf(String::isNotBlank)?.let { lyrics ->
                callback(lyrics)
                count++
            }

            if (!emittedPlainLyrics && count < MAX_SEARCH_RESULTS) {
                track.plainLyrics?.takeIf(String::isNotBlank)?.let { lyrics ->
                    callback(lyrics)
                    count++
                    emittedPlainLyrics = true
                }
            }
        }
    }

    private fun Track.preferredLyrics(): String? = syncedLyrics.takeIf { it.isUsableLyrics() } ?: plainLyrics.takeIf { it.isUsableLyrics() }

    private fun String?.isUsableLyrics(): Boolean = !isNullOrBlank()

    suspend fun lyrics(
        artist: String,
        title: String,
    ) = runCatching {
        queryLyrics(artist = artist, title = title, album = null)
    }
}
