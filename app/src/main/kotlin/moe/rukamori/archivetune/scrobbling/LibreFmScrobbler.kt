/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.scrobbling

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.security.MessageDigest
import java.util.TreeMap
import java.util.concurrent.TimeUnit

/**
 * Independent Libre.fm scrobbler compatible with Audioscrobbler 2.0 (`https://libre.fm/2.0/`),
 * allowing simultaneous scrobbling alongside Last.fm and ListenBrainz.
 */
object LibreFmScrobbler {
    private const val TAG = "LibreFmScrobbler"
    private const val ENDPOINT = "https://libre.fm/2.0/"
    private const val COMPAT_API_KEY = "archivetune"
    private const val COMPAT_SECRET = "archivetune"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    data class AuthResult(
        val username: String,
        val sessionKey: String,
    )

    suspend fun authenticateMobile(
        username: String,
        password: String,
    ): Result<AuthResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUser = username.trim()
            val cleanPass = password
            require(cleanUser.isNotBlank() && cleanPass.isNotBlank()) { "Username and password required" }

            val params =
                TreeMap<String, String>().apply {
                    put("method", "auth.getMobileSession")
                    put("api_key", COMPAT_API_KEY)
                    put("username", cleanUser)
                    put("password", cleanPass)
                }
            val apiSig = signParams(params)
            val bodyBuilder = FormBody.Builder()
            params.forEach { (k, v) -> bodyBuilder.add(k, v) }
            bodyBuilder.add("api_sig", apiSig)
            bodyBuilder.add("format", "json")

            val request =
                Request.Builder()
                    .url(ENDPOINT)
                    .post(bodyBuilder.build())
                    .build()

            val responseText =
                httpClient.newCall(request).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("Libre.fm HTTP ${resp.code}: $text")
                    }
                    text
                }
            val root = json.parseToJsonElement(responseText).jsonObject
            root["message"]?.jsonPrimitive?.content?.let { errMsg ->
                if (root["error"] != null) error(errMsg)
            }
            val session = root["session"]?.jsonObject ?: error("Invalid Libre.fm auth response")
            val key = session["key"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: error("Missing Libre.fm session key")
            val name = session["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: cleanUser
            AuthResult(username = name, sessionKey = key)
        }
    }

    suspend fun updateNowPlaying(
        sessionKey: String,
        artist: String,
        track: String,
        album: String? = null,
        durationSeconds: Int? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        if (sessionKey.isBlank() || artist.isBlank() || track.isBlank()) return@withContext false
        runCatching {
            val params =
                TreeMap<String, String>().apply {
                    put("method", "track.updateNowPlaying")
                    put("api_key", COMPAT_API_KEY)
                    put("sk", sessionKey)
                    put("artist", artist)
                    put("track", track)
                    album?.takeIf { it.isNotBlank() }?.let { put("album", it) }
                    durationSeconds?.takeIf { it > 0 }?.let { put("duration", it.toString()) }
                }
            executeSignedPost(params)
        }.getOrElse {
            Timber.tag(TAG).v(it, "Libre.fm updateNowPlaying failed")
            false
        }
    }

    suspend fun scrobble(
        sessionKey: String,
        artist: String,
        track: String,
        timestampSeconds: Long,
        album: String? = null,
        durationSeconds: Int? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        if (sessionKey.isBlank() || artist.isBlank() || track.isBlank()) return@withContext false
        runCatching {
            val params =
                TreeMap<String, String>().apply {
                    put("method", "track.scrobble")
                    put("api_key", COMPAT_API_KEY)
                    put("sk", sessionKey)
                    put("artist[0]", artist)
                    put("track[0]", track)
                    put("timestamp[0]", timestampSeconds.toString())
                    album?.takeIf { it.isNotBlank() }?.let { put("album[0]", it) }
                    durationSeconds?.takeIf { it > 0 }?.let { put("duration[0]", it.toString()) }
                }
            executeSignedPost(params)
        }.getOrElse {
            Timber.tag(TAG).v(it, "Libre.fm scrobble failed")
            false
        }
    }

    private fun executeSignedPost(params: TreeMap<String, String>): Boolean {
        val sig = signParams(params)
        val form = FormBody.Builder()
        params.forEach { (k, v) -> form.add(k, v) }
        form.add("api_sig", sig)
        form.add("format", "json")

        val request =
            Request.Builder()
                .url(ENDPOINT)
                .post(form.build())
                .build()

        return httpClient.newCall(request).execute().use { resp ->
            resp.isSuccessful
        }
    }

    internal fun signParams(params: Map<String, String>, secret: String = COMPAT_SECRET): String {
        val sorted = TreeMap(params)
        val raw =
            buildString {
                sorted.forEach { (k, v) ->
                    append(k)
                    append(v)
                }
                append(secret)
            }
        val digest = MessageDigest.getInstance("MD5").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
