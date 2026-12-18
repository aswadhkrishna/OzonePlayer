/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.scrobbling

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import moe.rukamori.archivetune.ui.screens.settings.ListenBrainzManager
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class LastFmTransferState(
    val running: Boolean = false,
    val imported: Int = 0,
    val total: Int = 0,
    val skipped: Int = 0,
    val message: String? = null,
)

internal const val LB_MAX_LISTENS_PER_REQUEST = 1000
internal const val LB_MAX_LISTEN_BYTES = 10_000
internal const val LB_LISTEN_MINIMUM_TS = 1_033_410_600L

private val UUID_REGEX = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

internal fun buildImportListenJson(
    timestampSec: Long,
    artist: String,
    track: String,
    album: String = "",
    artistMbid: String = "",
    albumMbid: String = "",
    trackMbid: String = "",
    nowSec: Long = System.currentTimeMillis() / 1000L,
): String? {
    if (timestampSec < LB_LISTEN_MINIMUM_TS || timestampSec >= nowSec) return null
    val cleanArtist = artist.replace("\u0000", "").trim().ifEmpty { return null }
    val cleanTrack = track.replace("\u0000", "").trim().ifEmpty { return null }
    val cleanAlbum = album.replace("\u0000", "").trim()

    val listen =
        buildJsonObject {
            put("listened_at", timestampSec)
            put(
                "track_metadata",
                buildJsonObject {
                    put("artist_name", cleanArtist)
                    put("track_name", cleanTrack)
                    if (cleanAlbum.isNotEmpty()) put("release_name", cleanAlbum)
                    put(
                        "additional_info",
                        buildJsonObject {
                            put("submission_client", "OzonePlayer")
                            artistMbid.trim().takeIf { UUID_REGEX.matches(it) }?.let {
                                put("artist_mbids", buildJsonArray { add(JsonPrimitive(it)) })
                            }
                            albumMbid.trim().takeIf { UUID_REGEX.matches(it) }?.let {
                                put("release_mbid", it)
                            }
                            trackMbid.trim().takeIf { UUID_REGEX.matches(it) }?.let {
                                put("recording_mbid", it)
                            }
                        },
                    )
                },
            )
        }.toString()
    return listen.takeIf { it.toByteArray(Charsets.UTF_8).size <= LB_MAX_LISTEN_BYTES }
}

internal fun buildListenBrainzImportPayload(listens: List<String>): String =
    listens.joinToString(separator = ",", prefix = """{"listen_type":"import","payload":[""", postfix = "]}")

/**
 * One-tap Last.fm → ListenBrainz history transfer. Fetches public Last.fm recent tracks via
 * mainstream.ghan.nl relay and batch-imports them into ListenBrainz / compatible servers.
 */
object LastFmToListenBrainzTransfer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val _state = MutableStateFlow(LastFmTransferState())
    val state = _state.asStateFlow()
    private var activeJob: Job? = null

    @Synchronized
    fun start(
        lastFmUsername: String,
        listenBrainzToken: String,
        listenBrainzServerUrl: String = ListenBrainzManager.DEFAULT_SERVER_URL,
    ) {
        val user = lastFmUsername.trim()
        val token = listenBrainzToken.trim()
        if (activeJob?.isActive == true) return
        if (user.isBlank()) {
            _state.value = LastFmTransferState(message = "Enter your Last.fm username first.")
            return
        }
        if (token.isBlank()) {
            _state.value = LastFmTransferState(message = "Set your ListenBrainz token first.")
            return
        }

        val serverBase = ListenBrainzManager.normalizeServerUrl(listenBrainzServerUrl)
        _state.value = LastFmTransferState(running = true, message = "Verifying ListenBrainz token...")

        activeJob =
            scope.launch {
                var imported = 0
                var skipped = 0
                var total = 0
                try {
                    validateToken(serverBase, token)
                    val until = System.currentTimeMillis() / 1000L
                    var page = 1
                    var totalPages = 1
                    val collectedListens = ArrayList<String>()

                    while (page <= totalPages) {
                        currentCoroutineContext().ensureActive()
                        _state.value =
                            LastFmTransferState(
                                running = true,
                                message = "Fetching Last.fm history: page $page of $totalPages",
                            )
                        val recent = fetchRecentTracksPage(user, page, until)
                        val attr = recent["@attr"] as? JsonObject
                        totalPages = (attr?.get("totalPages").text()?.toIntOrNull() ?: 1).coerceAtLeast(1)

                        val tracksElement = recent["track"]
                        val trackList =
                            when (tracksElement) {
                                is JsonArray -> tracksElement
                                is JsonObject -> listOf(tracksElement)
                                else -> emptyList()
                            }

                        for (elem in trackList) {
                            val obj = elem as? JsonObject ?: continue
                            val nowPlaying =
                                ((obj["@attr"] as? JsonObject)?.get("nowplaying") as? JsonPrimitive)?.contentOrNull
                            if (nowPlaying == "true") continue

                            val ts =
                                ((obj["date"] as? JsonObject)?.get("uts") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                            val artistObj = obj["artist"] as? JsonObject
                            val artistName = artistObj?.get("#text").text().orEmpty()
                            val artistMbid = artistObj?.get("mbid").text().orEmpty()
                            val trackName = obj["name"].text().orEmpty()
                            val trackMbid = obj["mbid"].text().orEmpty()
                            val albumObj = obj["album"] as? JsonObject
                            val albumName = albumObj?.get("#text").text().orEmpty()
                            val albumMbid = albumObj?.get("mbid").text().orEmpty()

                            val listenJson =
                                if (ts != null) {
                                    buildImportListenJson(
                                        timestampSec = ts,
                                        artist = artistName,
                                        track = trackName,
                                        album = albumName,
                                        artistMbid = artistMbid,
                                        albumMbid = albumMbid,
                                        trackMbid = trackMbid,
                                        nowSec = until + 60L,
                                    )
                                } else {
                                    null
                                }

                            if (listenJson != null) {
                                collectedListens.add(listenJson)
                            } else {
                                skipped++
                            }
                        }
                        page++
                    }

                    total = collectedListens.size + skipped
                    if (collectedListens.isEmpty()) {
                        _state.value = LastFmTransferState(running = false, message = "No scrobbles found for $user.")
                        return@launch
                    }

                    collectedListens.chunked(LB_MAX_LISTENS_PER_REQUEST).forEach { chunk ->
                        currentCoroutineContext().ensureActive()
                        submitChunk(serverBase, token, chunk) { acc, rej ->
                            imported += acc
                            skipped += rej
                            _state.value =
                                LastFmTransferState(
                                    running = true,
                                    imported = imported,
                                    total = total,
                                    skipped = skipped,
                                    message = "Importing into ListenBrainz: $imported / $total",
                                )
                        }
                    }

                    _state.value =
                        LastFmTransferState(
                            running = false,
                            imported = imported,
                            total = total,
                            skipped = skipped,
                            message = "Transfer complete: $imported imported" + if (skipped > 0) " · $skipped skipped" else "",
                        )
                } catch (e: CancellationException) {
                    _state.value =
                        LastFmTransferState(
                            running = false,
                            imported = imported,
                            total = total,
                            skipped = skipped,
                            message = "Transfer cancelled ($imported imported so far).",
                        )
                    throw e
                } catch (e: TransferStoppedException) {
                    _state.value = LastFmTransferState(running = false, imported = imported, total = total, skipped = skipped, message = e.message)
                } catch (e: Exception) {
                    _state.value =
                        LastFmTransferState(
                            running = false,
                            imported = imported,
                            total = total,
                            skipped = skipped,
                            message = e.message ?: "Transfer failed. Check your connection and try again.",
                        )
                }
            }
    }

    fun cancel() {
        activeJob?.cancel()
    }

    private fun validateToken(serverBase: String, token: String) {
        val request =
            Request.Builder()
                .url("$serverBase/1/validate-token")
                .header("Authorization", "Token $token")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .get()
                .build()
        httpClient.newCall(request).execute().use { resp ->
            val bodyText = resp.body?.string().orEmpty()
            if (resp.code == 401 || resp.code == 403) {
                throw TransferStoppedException("Invalid or unauthorized ListenBrainz token.")
            }
            if (!resp.isSuccessful) throw IOException("ListenBrainz HTTP ${resp.code}")
            val parsed = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
            if ((parsed?.get("valid") as? JsonPrimitive)?.booleanOrNull != true) {
                throw TransferStoppedException("ListenBrainz rejected your token. Update it and try again.")
            }
        }
    }

    private suspend fun fetchRecentTracksPage(user: String, page: Int, until: Long): JsonObject {
        val lastFmUrl =
            "https://ws.audioscrobbler.com/2.0/".toHttpUrl().newBuilder()
                .addQueryParameter("method", "user.getRecentTracks")
                .addQueryParameter("user", user)
                .addQueryParameter("limit", "200")
                .addQueryParameter("page", page.toString())
                .addQueryParameter("to", until.toString())
                .addQueryParameter("extended", "0")
                .addQueryParameter("format", "json")
                .build()
        val relayUrl =
            "https://mainstream.ghan.nl/proxy.php".toHttpUrl().newBuilder()
                .addQueryParameter("mode", "json")
                .addQueryParameter("url", lastFmUrl.toString())
                .build()
        val request =
            Request.Builder()
                .url(relayUrl)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("User-Agent", "OzonePlayer/1.0")
                .build()

        var lastError: IOException? = null
        repeat(4) { attempt ->
            if (attempt > 0) delay(1_500L shl attempt)
            try {
                val (code, text) =
                    httpClient.newCall(request).execute().use { resp ->
                        resp.code to resp.body?.string().orEmpty()
                    }
                val startIdx = text.indexOf('{').coerceAtLeast(0)
                val parsed = runCatching { json.parseToJsonElement(text.substring(startIdx)) as? JsonObject }.getOrNull()
                    ?: throw IOException("Last.fm relay HTTP $code")
                val body = parsed["contents"] as? JsonObject ?: throw IOException("Last.fm relay response invalid")
                when ((body["error"] as? JsonPrimitive)?.intOrNull) {
                    null -> return body["recenttracks"] as? JsonObject ?: throw IOException("Missing recenttracks")
                    6 -> throw TransferStoppedException("Last.fm user \"$user\" not found.")
                    17 -> throw TransferStoppedException("Last.fm listening history is private for \"$user\".")
                    else -> throw IOException("Last.fm API error")
                }
            } catch (e: TransferStoppedException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                lastError = e
            }
        }
        throw lastError ?: IOException("Failed to fetch Last.fm history")
    }

    private suspend fun submitChunk(
        serverBase: String,
        token: String,
        listens: List<String>,
        onProgress: (accepted: Int, rejected: Int) -> Unit,
    ) {
        val payload = buildListenBrainzImportPayload(listens)
        val request =
            Request.Builder()
                .url("$serverBase/1/submit-listens")
                .header("Authorization", "Token $token")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val code =
                httpClient.newCall(request).execute().use { resp ->
                    resp.code
                }
            when {
                code in 200..299 -> {
                    onProgress(listens.size, 0)
                    return
                }
                code == 401 || code == 403 -> throw TransferStoppedException("ListenBrainz refused import (HTTP $code). Verify email & token scope.")
                code == 400 || code == 413 -> {
                    if (listens.size == 1) {
                        onProgress(0, 1)
                        return
                    }
                    val mid = listens.size / 2
                    submitChunk(serverBase, token, listens.subList(0, mid), onProgress)
                    submitChunk(serverBase, token, listens.subList(mid, listens.size), onProgress)
                    return
                }
                code == 408 || code == 429 || code in 500..599 -> {
                    if (++attempt > 5) throw TransferStoppedException("ListenBrainz temporarily unavailable (HTTP $code).")
                    delay(minOf(30_000L, 1_500L shl attempt))
                }
                else -> throw TransferStoppedException("ListenBrainz import failed (HTTP $code).")
            }
        }
    }

    private class TransferStoppedException(message: String) : Exception(message)

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
}
