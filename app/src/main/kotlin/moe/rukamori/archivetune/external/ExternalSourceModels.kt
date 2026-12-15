/*
 * Ozone Player (2026)
 * Pure-Kotlin External Media Source abstraction & R8-safe domain models.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.external

import moe.rukamori.archivetune.models.MediaMetadata
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

enum class ExternalSourceKind {
    SUBSONIC,
}

enum class ExternalStreamFormat(
    val prefValue: String,
    val label: String,
    val subsonicFormat: String,
    val maxBitRateKbps: Int?,
    val isLossless: Boolean,
) {
    RAW(
        prefValue = "RAW",
        label = "Original / Lossless (RAW)",
        subsonicFormat = "raw",
        maxBitRateKbps = null,
        isLossless = true,
    ),
    MP3_320(
        prefValue = "MP3_320",
        label = "MP3 320 kbps",
        subsonicFormat = "mp3",
        maxBitRateKbps = 320,
        isLossless = false,
    ),
    OPUS_192(
        prefValue = "OPUS_192",
        label = "Opus 192 kbps",
        subsonicFormat = "opus",
        maxBitRateKbps = 192,
        isLossless = false,
    ),
    AAC_256(
        prefValue = "AAC_256",
        label = "AAC 256 kbps",
        subsonicFormat = "aac",
        maxBitRateKbps = 256,
        isLossless = false,
    ),
    ;

    companion object {
        fun fromPrefValue(value: String?): ExternalStreamFormat =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: RAW
    }
}

data class ExternalServerConfig(
    val id: String = "subsonic_primary",
    val kind: ExternalSourceKind = ExternalSourceKind.SUBSONIC,
    val displayName: String,
    val serverUrl: String,
    val username: String,
    val isEnabled: Boolean = true,
    val isLanHttp: Boolean = false,
    val isInsecurePublicHttp: Boolean = false,
) {
    override fun toString(): String =
        "ExternalServerConfig(id=$id, kind=$kind, displayName=$displayName, serverUrl=${ExternalSourceRedactor.redactUrl(serverUrl)}, isEnabled=$isEnabled)"
}

data class ExternalPingResult(
    val ok: Boolean,
    val latencyMs: Long,
    val apiVersion: String? = null,
    val serverType: String? = null,
    val serverVersion: String? = null,
    val openSubsonic: Boolean = false,
    val errorMessage: String? = null,
)

data class ExternalTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val durationSec: Int = 0,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    val suffix: String? = null,
    val contentType: String? = null,
    val bitRateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channelCount: Int? = null,
    val coverArtId: String? = null,
    val coverArtUrl: String? = null,
) {
    val mediaId: String
        get() = buildSubsonicMediaId(id)

    fun toMediaMetadata(): MediaMetadata =
        MediaMetadata(
            id = mediaId,
            title = title,
            artists = listOf(
                MediaMetadata.Artist(
                    id = artistId?.let { "subsonic_artist_$it" },
                    name = artist.ifBlank { "Unknown Artist" },
                ),
            ),
            duration = durationSec.coerceAtLeast(0),
            thumbnailUrl = coverArtUrl,
            album = album?.takeIf { it.isNotBlank() }?.let { albumTitle ->
                MediaMetadata.Album(
                    id = albumId?.let { "subsonic_album_$it" } ?: "subsonic_album_${id}",
                    title = albumTitle,
                )
            },
        )
}

data class ExternalAlbum(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val year: Int? = null,
    val songCount: Int = 0,
    val durationSec: Int = 0,
    val coverArtId: String? = null,
    val coverArtUrl: String? = null,
)

data class ExternalArtist(
    val id: String,
    val name: String,
    val albumCount: Int = 0,
    val coverArtId: String? = null,
    val coverArtUrl: String? = null,
)

data class ExternalPlaylist(
    val id: String,
    val name: String,
    val owner: String? = null,
    val songCount: Int = 0,
    val durationSec: Int = 0,
    val coverArtId: String? = null,
    val coverArtUrl: String? = null,
)

data class ExternalSearchResults(
    val tracks: List<ExternalTrack> = emptyList(),
    val albums: List<ExternalAlbum> = emptyList(),
    val artists: List<ExternalArtist> = emptyList(),
)

data class ExternalResolvedStream(
    val trackId: String,
    val streamUrl: String,
    val mimeType: String,
    val codec: String?,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val bitsPerSample: Int?,
    val isLossless: Boolean,
) {
    override fun toString(): String =
        "ExternalResolvedStream(trackId=$trackId, url=${ExternalSourceRedactor.redactUrl(streamUrl)}, mime=$mimeType, codec=$codec, bitrate=$bitrateKbps)"
}

interface ExternalMediaSource {
    val kind: ExternalSourceKind

    suspend fun testConnection(): ExternalPingResult

    suspend fun getAlbums(
        type: String = "newest",
        size: Int = 40,
        offset: Int = 0,
    ): Result<List<ExternalAlbum>>

    suspend fun getAlbumTracks(albumId: String): Result<Pair<ExternalAlbum?, List<ExternalTrack>>>

    suspend fun getArtists(): Result<List<ExternalArtist>>

    suspend fun getArtistAlbums(artistId: String): Result<Pair<ExternalArtist?, List<ExternalAlbum>>>

    suspend fun getPlaylists(): Result<List<ExternalPlaylist>>

    suspend fun getPlaylistTracks(playlistId: String): Result<Pair<ExternalPlaylist?, List<ExternalTrack>>>

    suspend fun search(
        query: String,
        count: Int = 20,
    ): Result<ExternalSearchResults>

    suspend fun resolveStream(
        trackId: String,
        format: ExternalStreamFormat = ExternalStreamFormat.RAW,
    ): Result<ExternalResolvedStream>
}

object ExternalSourceRedactor {
    private val sensitiveParamRegex = Regex("(?i)([?&](?:t|s|u|p|password|token|salt)=)([^&\\s]+)")
    private val sensitiveInlineRegex = Regex("(?i)\\b(password|token|salt)=([^&\\s,;]+)")
    private val subsonicAuthQueryRegex = Regex("(?i)(?:^|[?&])(?:t|s|p)=[^&]+")

    fun containsSubsonicAuthParams(rawUrl: String?): Boolean {
        val url = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val lower = url.lowercase(Locale.US)
        val hasSubsonicEndpoint = lower.contains("/rest/") &&
            (lower.contains("stream.view") || lower.contains("getcoverart.view") || lower.contains(".view"))
        return hasSubsonicEndpoint && subsonicAuthQueryRegex.containsMatchIn(url)
    }

    /**
     * Produces a deterministic Coil memory/disk cache key for Subsonic `getCoverArt.view` URLs
     * stripped of volatile `s=` (salt), `t=` (token), and `u=` (username) parameters.
     */
    fun stableCoverArtCacheKey(rawUrl: String?): String? {
        val raw = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = raw.lowercase(Locale.US)
        if (!lower.contains("getcoverart")) return null
        return runCatching {
            val uri = URI(raw)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return@runCatching null
            val host = uri.host?.lowercase(Locale.US) ?: return@runCatching null
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            val path = uri.rawPath.orEmpty()
            val params = uri.rawQuery
                ?.split('&')
                ?.mapNotNull { pair ->
                    val eq = pair.indexOf('=')
                    if (eq <= 0) return@mapNotNull null
                    val k = pair.substring(0, eq)
                    val v = pair.substring(eq + 1)
                    k to v
                }
                ?.toMap()
                .orEmpty()
            val coverId = params["id"]?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val size = params["size"]?.takeIf { it.isNotBlank() } ?: "default"
            "subsonic_cover:$scheme://$host$portPart$path?id=$coverId&size=$size"
        }.getOrNull()
    }

    fun redactUrl(rawUrl: String): String {
        if (rawUrl.isBlank()) return rawUrl
        return sensitiveParamRegex.replace(rawUrl) { match ->
            "${match.groupValues[1]}[REDACTED]"
        }
    }

    fun redactMessage(message: String?): String {
        val raw = message ?: return ""
        val urlRedacted = sensitiveParamRegex.replace(raw) { match ->
            "${match.groupValues[1]}[REDACTED]"
        }
        return sensitiveInlineRegex.replace(urlRedacted) { match ->
            "${match.groupValues[1]}=[REDACTED]"
        }
    }

    fun redactThrowable(throwable: Throwable): String {
        val msg = redactMessage(throwable.message)
        return if (msg.isBlank()) throwable::class.java.simpleName else "${throwable::class.java.simpleName}: $msg"
    }
}

private const val SUBSONIC_SCHEME = "subsonic"
private const val SUBSONIC_TRACK_HOST = "track"

fun buildSubsonicMediaId(trackId: String): String {
    val encoded = URLEncoder.encode(trackId, Charsets.UTF_8.name())
    return "$SUBSONIC_SCHEME://$SUBSONIC_TRACK_HOST/$encoded"
}

fun extractSubsonicTrackId(mediaIdOrUri: String?): String? {
    val raw = mediaIdOrUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (!raw.lowercase(Locale.US).startsWith("$SUBSONIC_SCHEME://")) return null
    return runCatching {
        val uri = URI(raw)
        val path = uri.rawPath?.trimStart('/').orEmpty()
        val encodedId = when {
            uri.host.equals(SUBSONIC_TRACK_HOST, ignoreCase = true) && path.isNotEmpty() -> path
            !uri.host.isNullOrBlank() && path.isEmpty() -> uri.host
            path.isNotEmpty() -> path
            else -> null
        } ?: return@runCatching null
        URLDecoder.decode(encodedId, Charsets.UTF_8.name()).takeIf { it.isNotBlank() }
    }.getOrNull()
}

fun isSubsonicMediaIdOrUri(value: String?): Boolean =
    extractSubsonicTrackId(value) != null
