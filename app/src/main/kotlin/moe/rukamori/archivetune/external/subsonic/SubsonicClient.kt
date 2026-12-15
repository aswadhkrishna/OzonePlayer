/*
 * Ozone Player (2026)
 * Pure-Kotlin Subsonic / OpenSubsonic / Navidrome API client (`v=1.16.1`, `f=json`, salted MD5 token auth).
 * R8-safe (`org.json`), zero GMS/Gson reflection, supports LAN `http://` sockets alongside `https://`.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.external.subsonic

import moe.rukamori.archivetune.external.ExternalAlbum
import moe.rukamori.archivetune.external.ExternalArtist
import moe.rukamori.archivetune.external.ExternalPingResult
import moe.rukamori.archivetune.external.ExternalPlaylist
import moe.rukamori.archivetune.external.ExternalSearchResults
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.ExternalStreamFormat
import moe.rukamori.archivetune.external.ExternalTrack
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SubsonicCredentials(
    val serverUrl: String,
    val username: String,
    val password: String = "",
    val salt: String? = null,
    val token: String? = null,
) {
    override fun toString(): String =
        "SubsonicCredentials(serverUrl=${ExternalSourceRedactor.redactUrl(serverUrl)}, username=$username)"
}

class SubsonicClient(
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
) {
    fun ping(
        credentials: SubsonicCredentials,
    ): ExternalPingResult {
        val startedNs = System.nanoTime()
        return runCatching {
            val url = buildRestUrl(
                credentials = credentials,
                endpoint = "ping.view",
            )
            val body = executeGet(url)
            val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
            parsePingResponse(body, latencyMs)
        }.getOrElse { err ->
            val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
            ExternalPingResult(
                ok = false,
                latencyMs = latencyMs,
                errorMessage = ExternalSourceRedactor.redactThrowable(err),
            )
        }
    }

    fun getAlbumList2(
        credentials: SubsonicCredentials,
        type: String = "newest",
        size: Int = 40,
        offset: Int = 0,
    ): Result<List<ExternalAlbum>> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "getAlbumList2.view",
            params = listOf(
                "type" to type,
                "size" to size.coerceIn(1, 200).toString(),
                "offset" to offset.coerceAtLeast(0).toString(),
            ),
        )
        val body = executeGet(url)
        parseAlbumList2Response(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun getAlbum(
        credentials: SubsonicCredentials,
        albumId: String,
    ): Result<Pair<ExternalAlbum?, List<ExternalTrack>>> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "getAlbum.view",
            params = listOf("id" to albumId),
        )
        val body = executeGet(url)
        parseAlbumResponse(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun getArtists(
        credentials: SubsonicCredentials,
    ): Result<List<ExternalArtist>> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "getArtists.view",
        )
        val body = executeGet(url)
        parseArtistsResponse(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun getArtist(
        credentials: SubsonicCredentials,
        artistId: String,
    ): Result<Pair<ExternalArtist?, List<ExternalAlbum>>> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "getArtist.view",
            params = listOf("id" to artistId),
        )
        val body = executeGet(url)
        parseArtistResponse(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun getPlaylists(
        credentials: SubsonicCredentials,
    ): Result<List<ExternalPlaylist>> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "getPlaylists.view",
        )
        val body = executeGet(url)
        parsePlaylistsResponse(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun getPlaylist(
        credentials: SubsonicCredentials,
        playlistId: String,
    ): Result<Pair<ExternalPlaylist?, List<ExternalTrack>>> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "getPlaylist.view",
            params = listOf("id" to playlistId),
        )
        val body = executeGet(url)
        parsePlaylistResponse(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun search3(
        credentials: SubsonicCredentials,
        query: String,
        songCount: Int = 25,
        albumCount: Int = 15,
        artistCount: Int = 15,
    ): Result<ExternalSearchResults> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "search3.view",
            params = listOf(
                "query" to query,
                "songCount" to songCount.coerceIn(0, 100).toString(),
                "albumCount" to albumCount.coerceIn(0, 100).toString(),
                "artistCount" to artistCount.coerceIn(0, 100).toString(),
            ),
        )
        val body = executeGet(url)
        parseSearch3Response(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun getSong(
        credentials: SubsonicCredentials,
        songId: String,
    ): Result<ExternalTrack?> = runCatching {
        val url = buildRestUrl(
            credentials = credentials,
            endpoint = "getSong.view",
            params = listOf("id" to songId),
        )
        val body = executeGet(url)
        parseSongResponse(body) { coverId ->
            coverId?.let { buildCoverArtUrl(credentials, it, size = 512) }
        }
    }

    fun buildStreamUrl(
        credentials: SubsonicCredentials,
        trackId: String,
        format: ExternalStreamFormat = ExternalStreamFormat.RAW,
    ): String {
        val params = buildList {
            add("id" to trackId)
            add("format" to format.subsonicFormat)
            format.maxBitRateKbps?.let { add("maxBitRate" to it.toString()) }
        }
        return buildRestUrl(
            credentials = credentials,
            endpoint = "stream.view",
            params = params,
            includeJsonFormat = false,
        )
    }

    fun buildCoverArtUrl(
        credentials: SubsonicCredentials,
        coverArtId: String,
        size: Int = 512,
    ): String =
        buildRestUrl(
            credentials = credentials,
            endpoint = "getCoverArt.view",
            params = listOf(
                "id" to coverArtId,
                "size" to size.coerceIn(64, 1500).toString(),
            ),
            includeJsonFormat = false,
        )

    fun buildRestUrl(
        credentials: SubsonicCredentials,
        endpoint: String,
        params: List<Pair<String, String>> = emptyList(),
        includeJsonFormat: Boolean = true,
    ): String {
        val baseUrl = normalizeServerUrl(credentials.serverUrl)
        val (salt, token) = resolveAuthPair(credentials)
        val queryPairs = buildList {
            addAll(params)
            add("u" to credentials.username.trim())
            add("t" to token)
            add("s" to salt)
            add("v" to API_VERSION)
            add("c" to CLIENT_NAME)
            if (includeJsonFormat) {
                add("f" to "json")
            }
        }
        val query = queryPairs.joinToString("&") { (k, v) ->
            "${urlEncode(k)}=${urlEncode(v)}"
        }
        return "$baseUrl/rest/${endpoint.trimStart('/')}?$query"
    }

    private fun executeGet(url: String): String {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase(Locale.US)
            ?: throw IllegalArgumentException("Invalid server URL scheme")
        val host = uri.host ?: throw IllegalArgumentException("Invalid server host")

        if (scheme == "http" && isLanHost(host)) {
            return executeLanHttpGet(uri)
        }

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "OzonePlayer/$CLIENT_NAME")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} ${response.message}")
            }
            return body
        }
    }

    private fun executeLanHttpGet(
        uri: URI,
        redirectsRemaining: Int = 3,
    ): String {
        val host = uri.host ?: throw IllegalArgumentException("Invalid LAN host")
        val port = if (uri.port > 0) uri.port else 80
        val path = buildString {
            append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
            uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
        }

        Socket().use { socket ->
            socket.connect(InetSocketAddress(InetAddress.getByName(host), port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS

            val req = buildString {
                append("GET ").append(path).append(" HTTP/1.1\r\n")
                append("Host: ").append(host)
                if (uri.port > 0) append(':').append(port)
                append("\r\n")
                append("User-Agent: OzonePlayer/1.0\r\n")
                append("Accept: application/json\r\n")
                append("Accept-Encoding: identity\r\n")
                append("Connection: close\r\n\r\n")
            }
            val out = socket.getOutputStream()
            out.write(req.toByteArray(Charsets.UTF_8))
            out.flush()

            val input = BufferedInputStream(socket.getInputStream(), 16_384)
            val statusLine = readHeaderLine(input) ?: throw IllegalStateException("Empty HTTP response")
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: throw IllegalStateException("Malformed HTTP status line")

            val headers = HashMap<String, String>()
            while (true) {
                val line = readHeaderLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase(Locale.US)
                    val value = line.substring(colon + 1).trim()
                    headers[key] = value
                }
            }

            if (statusCode in 300..399 && redirectsRemaining > 0) {
                val location = headers["location"]?.takeIf { it.isNotBlank() }
                if (location != null) {
                    val nextUri = uri.resolve(location)
                    if (nextUri.scheme.equals("http", ignoreCase = true) && nextUri.host?.let(::isLanHost) == true) {
                        return executeLanHttpGet(nextUri, redirectsRemaining - 1)
                    }
                    if (nextUri.scheme.equals("https", ignoreCase = true)) {
                        return executeGet(nextUri.toString())
                    }
                }
            }

            val bodyBytes = if (headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) {
                readChunkedBody(input)
            } else {
                val contentLength = headers["content-length"]?.toIntOrNull()
                readFixedOrEofBody(input, contentLength)
            }
            val bodyText = bodyBytes.toString(Charsets.UTF_8)
            if (statusCode !in 200..299) {
                throw IllegalStateException("HTTP $statusCode")
            }
            return bodyText
        }
    }

    companion object {
        const val API_VERSION = "1.16.1"
        const val CLIENT_NAME = "OzonePlayer"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 12_000
        private val secureRandom = SecureRandom()

        fun defaultOkHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()

        fun normalizeServerUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim().trimEnd('/')
            return if (trimmed.endsWith("/rest", ignoreCase = true)) {
                trimmed.dropLast(5).trimEnd('/')
            } else {
                trimmed
            }
        }

        fun isLanHost(host: String): Boolean {
            val clean = host.trim().trimStart('[').trimEnd(']')
            if (clean.isEmpty()) return false
            if (clean.equals("localhost", ignoreCase = true) ||
                clean.endsWith(".local", ignoreCase = true) ||
                clean.endsWith(".lan", ignoreCase = true) ||
                clean.endsWith(".home", ignoreCase = true) ||
                clean.equals("10.0.2.2", ignoreCase = true)
            ) {
                return true
            }
            val ipv4Match = IPV4_REGEX.matchEntire(clean)
            if (ipv4Match != null) {
                val a = ipv4Match.groupValues[1].toIntOrNull() ?: return false
                val b = ipv4Match.groupValues[2].toIntOrNull() ?: return false
                val c = ipv4Match.groupValues[3].toIntOrNull() ?: return false
                val d = ipv4Match.groupValues[4].toIntOrNull() ?: return false
                if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return false
                return a == 10 ||
                    (a == 172 && b in 16..31) ||
                    (a == 192 && b == 168) ||
                    (a == 169 && b == 254) ||
                    a == 127
            }
            // Only fall back to InetAddress lookup if numeric/host resolution doesn't block DNS unnecessarily.
            return runCatching {
                val addr = InetAddress.getByName(clean)
                addr is Inet4Address &&
                    (addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isLoopbackAddress)
            }.getOrDefault(false)
        }

        fun isLanHttpUrl(serverUrl: String): Boolean =
            runCatching {
                val uri = URI(serverUrl.trim())
                uri.scheme.equals("http", ignoreCase = true) && uri.host?.let(::isLanHost) == true
            }.getOrDefault(false)

        fun isInsecurePublicHttpUrl(serverUrl: String): Boolean =
            runCatching {
                val uri = URI(serverUrl.trim())
                uri.scheme.equals("http", ignoreCase = true) && uri.host?.let(::isLanHost) == false
            }.getOrDefault(false)

        fun generateSalt(byteCount: Int = 8): String {
            val bytes = ByteArray(byteCount.coerceAtLeast(6))
            secureRandom.nextBytes(bytes)
            return bytes.joinToString("") { b -> "%02x".format(Locale.US, b) }
        }

        fun computeSaltedToken(password: String, salt: String): String =
            md5Hex(password + salt)

        fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { b -> "%02x".format(Locale.US, b) }
        }

        fun resolveAuthPair(credentials: SubsonicCredentials): Pair<String, String> {
            val password = credentials.password
            if (password.isNotEmpty()) {
                val salt = credentials.salt?.takeIf { it.isNotBlank() } ?: generateSalt()
                val token = computeSaltedToken(password, salt)
                return salt to token
            }
            val salt = credentials.salt?.takeIf { it.isNotBlank() }.orEmpty()
            val token = credentials.token?.takeIf { it.isNotBlank() }.orEmpty()
            return salt to token
        }

        fun parsePingResponse(
            jsonText: String,
            latencyMs: Long = 0L,
        ): ExternalPingResult {
            val root = extractSubsonicResponse(jsonText)
            val status = root.optString("status")
            val version = root.optString("version").takeIf { it.isNotBlank() }
            val serverType = root.optString("type").takeIf { it.isNotBlank() }
            val serverVersion = root.optString("serverVersion").takeIf { it.isNotBlank() }
            val openSubsonic = root.optBoolean("openSubsonic", false)
            if (status.equals("ok", ignoreCase = true)) {
                return ExternalPingResult(
                    ok = true,
                    latencyMs = latencyMs,
                    apiVersion = version,
                    serverType = serverType,
                    serverVersion = serverVersion,
                    openSubsonic = openSubsonic,
                )
            }
            val errObj = root.optJSONObject("error")
            val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "Subsonic error ${errObj?.optInt("code") ?: -1}"
            return ExternalPingResult(
                ok = false,
                latencyMs = latencyMs,
                apiVersion = version,
                serverType = serverType,
                serverVersion = serverVersion,
                openSubsonic = openSubsonic,
                errorMessage = ExternalSourceRedactor.redactMessage(errMsg),
            )
        }

        fun parseAlbumList2Response(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): List<ExternalAlbum> {
            val root = requireOkSubsonicResponse(jsonText)
            val albumList = root.optJSONObject("albumList2") ?: return emptyList()
            val arr = albumList.optJSONArray("album") ?: return emptyList()
            return parseAlbumsArray(arr, coverUrlBuilder)
        }

        fun parseAlbumResponse(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): Pair<ExternalAlbum?, List<ExternalTrack>> {
            val root = requireOkSubsonicResponse(jsonText)
            val albumObj = root.optJSONObject("album") ?: return null to emptyList()
            val album = parseAlbumObject(albumObj, coverUrlBuilder)
            val songsArr = albumObj.optJSONArray("song") ?: JSONArray()
            val tracks = parseTracksArray(songsArr, coverUrlBuilder)
            return album to tracks
        }

        fun parseArtistsResponse(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): List<ExternalArtist> {
            val root = requireOkSubsonicResponse(jsonText)
            val artistsObj = root.optJSONObject("artists") ?: return emptyList()
            val indexes = artistsObj.optJSONArray("index") ?: return emptyList()
            val out = ArrayList<ExternalArtist>()
            for (i in 0 until indexes.length()) {
                val indexObj = indexes.optJSONObject(i) ?: continue
                val artistArr = indexObj.optJSONArray("artist") ?: continue
                for (j in 0 until artistArr.length()) {
                    val obj = artistArr.optJSONObject(j) ?: continue
                    parseArtistObject(obj, coverUrlBuilder)?.let(out::add)
                }
            }
            return out
        }

        fun parseArtistResponse(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): Pair<ExternalArtist?, List<ExternalAlbum>> {
            val root = requireOkSubsonicResponse(jsonText)
            val artistObj = root.optJSONObject("artist") ?: return null to emptyList()
            val artist = parseArtistObject(artistObj, coverUrlBuilder)
            val albumsArr = artistObj.optJSONArray("album") ?: JSONArray()
            return artist to parseAlbumsArray(albumsArr, coverUrlBuilder)
        }

        fun parsePlaylistsResponse(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): List<ExternalPlaylist> {
            val root = requireOkSubsonicResponse(jsonText)
            val playlistsObj = root.optJSONObject("playlists") ?: return emptyList()
            val arr = playlistsObj.optJSONArray("playlist") ?: return emptyList()
            val out = ArrayList<ExternalPlaylist>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parsePlaylistObject(obj, coverUrlBuilder)?.let(out::add)
            }
            return out
        }

        fun parsePlaylistResponse(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): Pair<ExternalPlaylist?, List<ExternalTrack>> {
            val root = requireOkSubsonicResponse(jsonText)
            val playlistObj = root.optJSONObject("playlist") ?: return null to emptyList()
            val playlist = parsePlaylistObject(playlistObj, coverUrlBuilder)
            val entries = playlistObj.optJSONArray("entry") ?: JSONArray()
            return playlist to parseTracksArray(entries, coverUrlBuilder)
        }

        fun parseSearch3Response(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): ExternalSearchResults {
            val root = requireOkSubsonicResponse(jsonText)
            val resultObj = root.optJSONObject("searchResult3") ?: return ExternalSearchResults()
            val songs = resultObj.optJSONArray("song")?.let { parseTracksArray(it, coverUrlBuilder) }.orEmpty()
            val albums = resultObj.optJSONArray("album")?.let { parseAlbumsArray(it, coverUrlBuilder) }.orEmpty()
            val artistsArr = resultObj.optJSONArray("artist")
            val artists = if (artistsArr != null) {
                (0 until artistsArr.length()).mapNotNull { idx ->
                    artistsArr.optJSONObject(idx)?.let { parseArtistObject(it, coverUrlBuilder) }
                }
            } else {
                emptyList()
            }
            return ExternalSearchResults(
                tracks = songs,
                albums = albums,
                artists = artists,
            )
        }

        fun parseSongResponse(
            jsonText: String,
            coverUrlBuilder: (String?) -> String? = { null },
        ): ExternalTrack? {
            val root = requireOkSubsonicResponse(jsonText)
            val songObj = root.optJSONObject("song") ?: return null
            return parseTrackObject(songObj, coverUrlBuilder)
        }

        private fun extractSubsonicResponse(jsonText: String): JSONObject {
            val outer = JSONObject(jsonText)
            return outer.optJSONObject("subsonic-response")
                ?: throw IllegalStateException("Missing subsonic-response object")
        }

        private fun requireOkSubsonicResponse(jsonText: String): JSONObject {
            val root = extractSubsonicResponse(jsonText)
            val status = root.optString("status")
            if (!status.equals("ok", ignoreCase = true)) {
                val errObj = root.optJSONObject("error")
                val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() } ?: "Subsonic request failed"
                throw IllegalStateException(ExternalSourceRedactor.redactMessage(errMsg))
            }
            return root
        }

        private fun parseAlbumsArray(
            arr: JSONArray,
            coverUrlBuilder: (String?) -> String?,
        ): List<ExternalAlbum> {
            val out = ArrayList<ExternalAlbum>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseAlbumObject(obj, coverUrlBuilder)?.let(out::add)
            }
            return out
        }

        private fun parseAlbumObject(
            obj: JSONObject,
            coverUrlBuilder: (String?) -> String?,
        ): ExternalAlbum? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val title = obj.optString("name").takeIf { it.isNotBlank() }
                ?: obj.optString("title").takeIf { it.isNotBlank() }
                ?: return null
            val coverArtId = obj.optString("coverArt").takeIf { it.isNotBlank() }
            return ExternalAlbum(
                id = id,
                title = title,
                artist = obj.optString("artist").ifBlank { "Unknown Artist" },
                artistId = obj.optString("artistId").takeIf { it.isNotBlank() },
                year = obj.optInt("year", 0).takeIf { it > 0 },
                songCount = obj.optInt("songCount", 0).coerceAtLeast(0),
                durationSec = obj.optInt("duration", 0).coerceAtLeast(0),
                coverArtId = coverArtId,
                coverArtUrl = coverUrlBuilder(coverArtId),
            )
        }

        private fun parseArtistObject(
            obj: JSONObject,
            coverUrlBuilder: (String?) -> String?,
        ): ExternalArtist? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return null
            val coverArtId = obj.optString("coverArt").takeIf { it.isNotBlank() }
            return ExternalArtist(
                id = id,
                name = name,
                albumCount = obj.optInt("albumCount", 0).coerceAtLeast(0),
                coverArtId = coverArtId,
                coverArtUrl = coverUrlBuilder(coverArtId),
            )
        }

        private fun parsePlaylistObject(
            obj: JSONObject,
            coverUrlBuilder: (String?) -> String?,
        ): ExternalPlaylist? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return null
            val coverArtId = obj.optString("coverArt").takeIf { it.isNotBlank() }
            return ExternalPlaylist(
                id = id,
                name = name,
                owner = obj.optString("owner").takeIf { it.isNotBlank() },
                songCount = obj.optInt("songCount", 0).coerceAtLeast(0),
                durationSec = obj.optInt("duration", 0).coerceAtLeast(0),
                coverArtId = coverArtId,
                coverArtUrl = coverUrlBuilder(coverArtId),
            )
        }

        private fun parseTracksArray(
            arr: JSONArray,
            coverUrlBuilder: (String?) -> String?,
        ): List<ExternalTrack> {
            val out = ArrayList<ExternalTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseTrackObject(obj, coverUrlBuilder)?.let(out::add)
            }
            return out
        }

        private fun parseTrackObject(
            obj: JSONObject,
            coverUrlBuilder: (String?) -> String?,
        ): ExternalTrack? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val title = obj.optString("title").takeIf { it.isNotBlank() } ?: return null
            val coverArtId = obj.optString("coverArt").takeIf { it.isNotBlank() }
            return ExternalTrack(
                id = id,
                title = title,
                artist = obj.optString("artist").ifBlank { "Unknown Artist" },
                artistId = obj.optString("artistId").takeIf { it.isNotBlank() },
                album = obj.optString("album").takeIf { it.isNotBlank() },
                albumId = obj.optString("albumId").takeIf { it.isNotBlank() },
                durationSec = obj.optInt("duration", 0).coerceAtLeast(0),
                trackNumber = obj.optInt("track", 0).takeIf { it > 0 },
                discNumber = obj.optInt("discNumber", 0).takeIf { it > 0 },
                year = obj.optInt("year", 0).takeIf { it > 0 },
                suffix = obj.optString("suffix").takeIf { it.isNotBlank() },
                contentType = obj.optString("contentType").takeIf { it.isNotBlank() },
                bitRateKbps = obj.optInt("bitRate", 0).takeIf { it > 0 },
                sampleRateHz = obj.optInt("samplingRate", 0).takeIf { it > 0 },
                bitDepth = obj.optInt("bitDepth", 0).takeIf { it > 0 },
                channelCount = obj.optInt("channelCount", 0).takeIf { it > 0 },
                coverArtId = coverArtId,
                coverArtUrl = coverUrlBuilder(coverArtId),
            )
        }

        private fun urlEncode(value: String): String =
            URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

        private fun readHeaderLine(input: InputStream): String? {
            val out = ByteArrayOutputStream(128)
            var prev = -1
            while (true) {
                val b = input.read()
                if (b == -1) {
                    return if (out.size() == 0) null else out.toByteArray().toString(Charsets.UTF_8).trimEnd('\r')
                }
                if (b == '\n'.code) {
                    val bytes = out.toByteArray()
                    val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                    return String(bytes, 0, len, Charsets.UTF_8)
                }
                out.write(b)
                prev = b
            }
        }

        private fun readFixedOrEofBody(input: InputStream, contentLength: Int?): ByteArray {
            if (contentLength != null && contentLength >= 0) {
                val out = ByteArray(contentLength)
                var offset = 0
                while (offset < contentLength) {
                    val n = input.read(out, offset, contentLength - offset)
                    if (n <= 0) break
                    offset += n
                }
                return if (offset == contentLength) out else out.copyOf(offset)
            }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        private fun readChunkedBody(input: InputStream): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val sizeLine = readHeaderLine(input)?.substringBefore(';')?.trim() ?: break
                val chunkSize = sizeLine.toIntOrNull(16) ?: break
                if (chunkSize == 0) break
                var remaining = chunkSize
                val buf = ByteArray(minOf(chunkSize, 8192))
                while (remaining > 0) {
                    val n = input.read(buf, 0, minOf(buf.size, remaining))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    remaining -= n
                }
                readHeaderLine(input) // trailing CRLF after chunk
            }
            return out.toByteArray()
        }

        private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    }
}
