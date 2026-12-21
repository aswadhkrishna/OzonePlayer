/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Serializable
data class SocialProfileDto(
    val uid: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val bio: String = "",
    val invitePolicy: String = "EVERYONE",
    val pubKey: String? = null,
    val updatedAt: Long = 0L,
)

@Serializable
data class SocialUpsertProfileRequest(
    val uid: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val bio: String = "",
    val invitePolicy: String = "EVERYONE",
    val pubKey: String? = null,
)

@Serializable
data class SocialUpsertProfileResponse(
    val ok: Boolean = true,
    val profile: SocialProfileDto? = null,
    val socialToken: String? = null,
)

@Serializable
data class SocialSearchProfilesResponse(
    val ok: Boolean = true,
    val profiles: List<SocialProfileDto> = emptyList(),
)

@Serializable
data class SocialThreadMemberDto(
    val uid: String,
    val username: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val isRequest: Boolean = false,
)

@Serializable
data class SocialThreadDto(
    val id: String,
    val type: String = "DM",
    val memberIds: List<String> = emptyList(),
    val members: List<SocialThreadMemberDto> = emptyList(),
    val memberSetKey: String? = null,
    val title: String? = null,
    val isCustomGroup: Boolean = false,
    val isRequest: Boolean = false,
    val activeSessionId: String? = null,
    val activeTrackTitle: String? = null,
    val activeSessionHostUid: String? = null,
    val activeSessionJoinCode: String? = null,
    val lastMessagePreview: String = "",
    val lastTimestampMs: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class SocialResolveThreadRequest(
    val memberIds: List<String>,
    val title: String? = null,
    val isCustomGroup: Boolean = false,
)

@Serializable
data class SocialResolveThreadResponse(
    val ok: Boolean = true,
    val thread: SocialThreadDto? = null,
    val reused: Boolean = false,
)

@Serializable
data class SocialListThreadsResponse(
    val ok: Boolean = true,
    val threads: List<SocialThreadDto> = emptyList(),
)

@Serializable
data class SocialMessageDto(
    val id: String,
    val threadId: String,
    val senderUid: String,
    val kind: String = "TEXT",
    val body: String? = null,
    val payload: JsonObject? = null,
    val createdAt: Long = 0L,
)

@Serializable
data class SocialGetMessagesResponse(
    val ok: Boolean = true,
    val messages: List<SocialMessageDto> = emptyList(),
)

@Serializable
data class SocialPostMessageRequest(
    val id: String? = null,
    val kind: String,
    val body: String? = null,
    val payload: JsonObject? = null,
)

@Serializable
data class SocialPostMessageResponse(
    val ok: Boolean = true,
    val message: SocialMessageDto? = null,
)

@Serializable
data class SocialEndSessionRequest(
    val sessionId: String? = null,
)

@Serializable
data class SocialEndSessionResponse(
    val ok: Boolean = true,
    val endedCount: Int = 0,
)

@Serializable
data class SocialNoteDto(
    val uid: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val trackTitle: String,
    val isLive: Boolean = false,
    val expiresAt: Long = 0L,
)

@Serializable
data class SocialPutNoteRequest(
    val trackTitle: String,
    val isLive: Boolean = false,
)

@Serializable
data class SocialPutNoteResponse(
    val ok: Boolean = true,
    val note: SocialNoteDto? = null,
)

@Serializable
data class SocialGetNotesResponse(
    val ok: Boolean = true,
    val notes: List<SocialNoteDto> = emptyList(),
)

/**
 * Ktor OkHttp client for `/v1/social/` endpoints on the existing `ozone-together-relay` Worker.
 * Shares the same `$baseUrl/v1` convention and [TogetherOnlineApiException] as [TogetherOnlineApi].
 */
class SocialOnlineApi(
    baseUrl: String,
) {
    private val v1BaseUrl: String =
        baseUrl
            .trimEnd('/')
            .let { if (it.endsWith("/v1")) it else "$it/v1" }

    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private val client: HttpClient = HttpClient(OkHttp) {
        engine {
            config {
                connectTimeout(15, TimeUnit.SECONDS)
                readTimeout(15, TimeUnit.SECONDS)
                writeTimeout(15, TimeUnit.SECONDS)
                retryOnConnectionFailure(true)
            }
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun requireOk(status: Int, raw: String) {
        if (status !in 200..299) {
            throw TogetherOnlineApiException("Social API error ($status): ${raw.take(200)}", statusCode = status)
        }
    }

    suspend fun upsertProfile(
        request: SocialUpsertProfileRequest,
        socialToken: String? = null,
    ): SocialUpsertProfileResponse {
        val resp = client.post("$v1BaseUrl/social/profile") {
            if (!socialToken.isNullOrBlank()) header("X-Social-Token", socialToken)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SocialUpsertProfileRequest.serializer(), request))
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialUpsertProfileResponse.serializer(), raw)
    }

    suspend fun searchProfiles(
        query: String,
        socialToken: String,
    ): List<SocialProfileDto> {
        val resp = client.get("$v1BaseUrl/social/profiles/search?q=${encode(query)}") {
            header("X-Social-Token", socialToken)
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialSearchProfilesResponse.serializer(), raw).profiles
    }

    suspend fun resolveThread(
        request: SocialResolveThreadRequest,
        socialToken: String,
    ): SocialResolveThreadResponse {
        val resp = client.post("$v1BaseUrl/social/threads/resolve") {
            header("X-Social-Token", socialToken)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SocialResolveThreadRequest.serializer(), request))
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialResolveThreadResponse.serializer(), raw)
    }

    suspend fun listThreads(
        socialToken: String,
    ): List<SocialThreadDto> {
        val resp = client.get("$v1BaseUrl/social/threads") {
            header("X-Social-Token", socialToken)
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialListThreadsResponse.serializer(), raw).threads
    }

    suspend fun getMessages(
        threadId: String,
        socialToken: String,
        before: Long = 0L,
        limit: Int = 30,
    ): List<SocialMessageDto> {
        val query = if (before > 0L) "before=$before&limit=$limit" else "limit=$limit"
        val resp = client.get("$v1BaseUrl/social/threads/${encode(threadId)}/messages?$query") {
            header("X-Social-Token", socialToken)
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialGetMessagesResponse.serializer(), raw).messages
    }

    suspend fun postMessage(
        threadId: String,
        request: SocialPostMessageRequest,
        socialToken: String,
    ): SocialMessageDto? {
        val resp = client.post("$v1BaseUrl/social/threads/${encode(threadId)}/messages") {
            header("X-Social-Token", socialToken)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SocialPostMessageRequest.serializer(), request))
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialPostMessageResponse.serializer(), raw).message
    }

    suspend fun endSession(
        threadId: String,
        sessionId: String?,
        socialToken: String,
    ) {
        val resp = client.post("$v1BaseUrl/social/threads/${encode(threadId)}/session/end") {
            header("X-Social-Token", socialToken)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SocialEndSessionRequest.serializer(), SocialEndSessionRequest(sessionId)))
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
    }

    suspend fun putNote(
        trackTitle: String,
        isLive: Boolean,
        socialToken: String,
    ): SocialNoteDto? {
        val resp = client.put("$v1BaseUrl/social/notes") {
            header("X-Social-Token", socialToken)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SocialPutNoteRequest.serializer(), SocialPutNoteRequest(trackTitle, isLive)))
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialPutNoteResponse.serializer(), raw).note
    }

    suspend fun getNotes(
        socialToken: String,
    ): List<SocialNoteDto> {
        val resp = client.get("$v1BaseUrl/social/notes") {
            header("X-Social-Token", socialToken)
        }
        val raw = resp.bodyAsText()
        requireOk(resp.status.value, raw)
        return json.decodeFromString(SocialGetNotesResponse.serializer(), raw).notes
    }
}
