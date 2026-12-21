/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import android.content.Context
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import moe.rukamori.archivetune.constants.SocialAuthTokenKey
import moe.rukamori.archivetune.constants.SocialProfileAvatarUriKey
import moe.rukamori.archivetune.constants.SocialProfileBioKey
import moe.rukamori.archivetune.constants.SocialProfileDisplayNameKey
import moe.rukamori.archivetune.constants.SocialProfileInvitePolicyKey
import moe.rukamori.archivetune.constants.SocialProfileUidKey
import moe.rukamori.archivetune.constants.SocialProfileUsernameKey
import moe.rukamori.archivetune.constants.TogetherChatIdentitySecretKey
import moe.rukamori.archivetune.together.SocialMessageDto
import moe.rukamori.archivetune.together.SocialNoteDto
import moe.rukamori.archivetune.together.SocialOnlineApi
import moe.rukamori.archivetune.together.SocialPostMessageRequest
import moe.rukamori.archivetune.together.SocialProfileDto
import moe.rukamori.archivetune.together.SocialResolveThreadRequest
import moe.rukamori.archivetune.together.SocialThreadDto
import moe.rukamori.archivetune.together.SocialUpsertProfileRequest
import moe.rukamori.archivetune.together.TogetherCrypto
import moe.rukamori.archivetune.together.TogetherOnlineEndpoint
import moe.rukamori.archivetune.utils.dataStore
import java.util.UUID

/**
 * Production [ChatRepository] backed by Cloudflare D1 (`/v1/social/`) via [SocialOnlineApi].
 * Reuses [TogetherOnlineEndpoint] for Worker URL discovery and [TogetherCrypto] for the user's
 * public identity key, while persisting profile metadata in plain DataStore and the auth token
 * strictly in `secure_settings.preferences_pb`.
 *
 * Gracefully degrades to the local cached state when offline or before profile registration.
 */
object CloudflareSocialChatRepository : ChatRepository {
    private val initMutex = Mutex()
    private var appContext: Context? = null
    private var cachedApi: SocialOnlineApi? = null
    private var cachedBaseUrl: String? = null

    private val profileState = MutableStateFlow(
        OzoneProfile(
            uid = "",
            username = "",
            displayName = "Ozone Listener",
        ),
    )
    private val directoryState = MutableStateFlow<Map<String, OzoneProfile>>(emptyMap())
    private val threadsState = MutableStateFlow<List<ChatThread>>(emptyList())
    private val notesState = MutableStateFlow<List<ListeningNote>>(emptyList())
    private val messagesState = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private val lastErrorState = MutableStateFlow<String?>(null)
    private val _joinedSessionId = MutableStateFlow<String?>(null)

    override val joinedSessionId: StateFlow<String?> = _joinedSessionId.asStateFlow()
    val lastError: Flow<String?> = lastErrorState.asStateFlow()

    fun setLocalJoinedSessionId(sessionId: String?) {
        _joinedSessionId.value = sessionId
    }

    fun clearError() {
        lastErrorState.value = null
    }

    suspend fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        initMutex.withLock {
            if (appContext == null) {
                appContext = ctx
            }
            val prefs = ctx.dataStore.data.first()
            var uid = prefs[SocialProfileUidKey].orEmpty()
            if (uid.isBlank()) {
                uid = "oz_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                ctx.dataStore.edit { it[SocialProfileUidKey] = uid }
            }
            val policyRaw = prefs[SocialProfileInvitePolicyKey] ?: InvitePolicy.EVERYONE.name
            val policy = runCatching { InvitePolicy.valueOf(policyRaw) }.getOrDefault(InvitePolicy.EVERYONE)
            val loaded = OzoneProfile(
                uid = uid,
                username = prefs[SocialProfileUsernameKey].orEmpty(),
                displayName = prefs[SocialProfileDisplayNameKey].orEmpty().ifBlank { "Ozone Listener" },
                avatarUri = prefs[SocialProfileAvatarUriKey]?.takeIf { it.isNotBlank() },
                bio = prefs[SocialProfileBioKey].orEmpty(),
                invitePolicy = policy,
            )
            profileState.value = loaded
            directoryState.update { it + (loaded.uid to loaded) }
        }
    }

    private suspend fun apiOrNull(): SocialOnlineApi? {
        val ctx = appContext ?: return null
        val baseUrl = TogetherOnlineEndpoint.baseUrlOrNull(ctx.dataStore) ?: return null
        if (cachedApi == null || cachedBaseUrl != baseUrl) {
            cachedBaseUrl = baseUrl
            cachedApi = SocialOnlineApi(baseUrl)
        }
        return cachedApi
    }

    private suspend fun socialTokenOrNull(): String? {
        val ctx = appContext ?: return null
        return ctx.dataStore.data.first()[SocialAuthTokenKey]?.takeIf { it.isNotBlank() }
    }

    private suspend fun ensurePublicKeyOrNull(): String? {
        val ctx = appContext ?: return null
        val existingRaw = ctx.dataStore.data.first()[TogetherChatIdentitySecretKey]
        val existing = TogetherCrypto.deserializeIdentity(existingRaw)
        if (existing != null) return existing.publicKeyBase64
        val generated = TogetherCrypto.generateIdentityKeyPair()
        val serialized = TogetherCrypto.serializeIdentity(generated)
        ctx.dataStore.edit { it[TogetherChatIdentitySecretKey] = serialized }
        return generated.publicKeyBase64
    }

    /** Refreshes threads and active listening notes; safe to call from a 12s inbox poller. */
    suspend fun refreshInbox() {
        val token = socialTokenOrNull() ?: return
        val api = apiOrNull() ?: return
        runCatching {
            val remoteThreads = api.listThreads(token)
            val remoteNotes = api.getNotes(token)
            val newDirectory = mutableMapOf<String, OzoneProfile>()
            newDirectory[profileState.value.uid] = profileState.value
            remoteThreads.forEach { thread ->
                thread.members.forEach { m ->
                    newDirectory[m.uid] = OzoneProfile(
                        uid = m.uid,
                        username = m.username,
                        displayName = m.displayName.ifBlank { m.username.ifBlank { m.uid } },
                        avatarUri = m.avatarUrl,
                    )
                }
            }
            directoryState.update { it + newDirectory }
            threadsState.value = remoteThreads.map { it.toDomain(profileState.value.uid) }
            notesState.value = remoteNotes.map { it.toDomain() }
            lastErrorState.value = null
        }.onFailure { err ->
            lastErrorState.value = err.message ?: "Unable to reach Ozone Social"
        }
    }

    /** Refreshes messages for a single active thread; safe to call from a 4s room poller. */
    suspend fun refreshMessages(threadId: String) {
        val token = socialTokenOrNull() ?: return
        val api = apiOrNull() ?: return
        runCatching {
            val remote = api.getMessages(threadId = threadId, socialToken = token, limit = 50)
            messagesState.update { it + (threadId to remote.map { dto -> dto.toDomain() }) }
            lastErrorState.value = null
        }.onFailure { err ->
            lastErrorState.value = err.message ?: "Unable to sync messages"
        }
    }

    override fun observeProfile(): Flow<OzoneProfile> = profileState

    override suspend fun updateProfile(profile: OzoneProfile): Result<OzoneProfile> = runCatching {
        val ctx = appContext ?: error("Social repository not initialized")
        val normalized = profile.copy(
            uid = profile.uid.ifBlank { profileState.value.uid },
            username = OzoneProfile.normalizeUsername(profile.username),
        )
        require(OzoneProfile.isValidUsername(normalized.username)) {
            "Username must match ${OzoneProfile.USERNAME_REGEX.pattern}"
        }
        val api = apiOrNull() ?: error("Relay endpoint unavailable")
        val existingToken = socialTokenOrNull()
        val pubKey = runCatching { ensurePublicKeyOrNull() }.getOrNull()

        val resp = api.upsertProfile(
            request = SocialUpsertProfileRequest(
                uid = normalized.uid,
                username = normalized.username,
                displayName = normalized.displayName.ifBlank { normalized.username },
                avatarUrl = normalized.avatarUri,
                bio = normalized.bio,
                invitePolicy = normalized.invitePolicy.name,
                pubKey = pubKey,
            ),
            socialToken = existingToken,
        )
        val saved = resp.profile?.toDomain() ?: normalized
        ctx.dataStore.edit { prefs ->
            prefs[SocialProfileUidKey] = saved.uid
            prefs[SocialProfileUsernameKey] = saved.username
            prefs[SocialProfileDisplayNameKey] = saved.displayName
            if (saved.avatarUri != null) {
                prefs[SocialProfileAvatarUriKey] = saved.avatarUri
            } else {
                prefs.remove(SocialProfileAvatarUriKey)
            }
            prefs[SocialProfileBioKey] = saved.bio
            prefs[SocialProfileInvitePolicyKey] = saved.invitePolicy.name
            if (!resp.socialToken.isNullOrBlank()) {
                prefs[SocialAuthTokenKey] = resp.socialToken
            }
        }
        profileState.value = saved
        directoryState.update { it + (saved.uid to saved) }
        lastErrorState.value = null
        saved
    }.onFailure { err ->
        lastErrorState.value = err.message ?: "Could not save profile"
    }

    override fun observeThreads(): Flow<List<ChatThread>> =
        threadsState.map { threads -> threads.sortedByDescending { it.lastTimestampMs } }

    override fun observeThread(threadId: String): Flow<ChatThread?> =
        threadsState.map { threads -> threads.firstOrNull { it.id == threadId } }

    override fun observeNotes(): Flow<List<ListeningNote>> =
        notesState.map { notes -> notes.sortedByDescending { it.updatedAtMs } }

    override fun observeMessages(threadId: String): Flow<List<ChatMessage>> =
        messagesState.map { map -> map[threadId].orEmpty().sortedBy { it.timestampMs } }

    override fun observeDirectory(): Flow<Map<String, OzoneProfile>> = directoryState

    override suspend fun updateMyNote(trackTitle: String, isLive: Boolean) {
        val token = socialTokenOrNull() ?: return
        val api = apiOrNull() ?: return
        runCatching {
            val saved = api.putNote(trackTitle = trackTitle.trim(), isLive = isLive, socialToken = token)
            notesState.update { existing ->
                val withoutMe = existing.filterNot { it.uid == profileState.value.uid }
                if (saved != null) listOf(saved.toDomain()) + withoutMe else withoutMe
            }
            lastErrorState.value = null
        }.onFailure { err ->
            lastErrorState.value = err.message ?: "Could not update note"
        }
    }

    override suspend fun resolveOrCreateThread(
        memberIds: List<String>,
        title: String?,
        isCustomGroup: Boolean,
    ): ChatThread {
        val selfUid = profileState.value.uid
        val normalizedMembers = (memberIds + selfUid)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        val token = socialTokenOrNull()
        val api = apiOrNull()
        if (token != null && api != null) {
            val resp = runCatching {
                api.resolveThread(
                    request = SocialResolveThreadRequest(
                        memberIds = normalizedMembers,
                        title = title,
                        isCustomGroup = isCustomGroup,
                    ),
                    socialToken = token,
                )
            }.onFailure { err ->
                lastErrorState.value = err.message ?: "Could not open chat"
            }.getOrNull()
            val remoteThread = resp?.thread?.toDomain(selfUid)
            if (remoteThread != null) {
                resp.thread.members.forEach { m ->
                    directoryState.update {
                        it + (
                            m.uid to OzoneProfile(
                                uid = m.uid,
                                username = m.username,
                                displayName = m.displayName.ifBlank { m.username.ifBlank { m.uid } },
                                avatarUri = m.avatarUrl,
                            )
                            )
                    }
                }
                threadsState.update { list ->
                    listOf(remoteThread) + list.filterNot { it.id == remoteThread.id }
                }
                return remoteThread
            }
        }
        // Fallback offline local thread shell
        val key = computeMemberSetKey(normalizedMembers)
        val type = if (normalizedMembers.size <= 2) ThreadType.DM else ThreadType.GROUP
        val prefix = if (type == ThreadType.DM) "dm" else "grp"
        return ChatThread(
            id = "${prefix}_${key.take(16)}",
            type = type,
            memberIds = normalizedMembers,
            memberSetKey = key,
            title = title?.takeIf { it.isNotBlank() } ?: "Chat",
            isCustomGroup = isCustomGroup && type == ThreadType.GROUP,
            lastTimestampMs = System.currentTimeMillis(),
        )
    }

    override suspend fun upgradeSessionToGroup(
        sourceThreadId: String,
        additionalMemberIds: List<String>,
    ): ChatThread {
        val source = threadsState.value.firstOrNull { it.id == sourceThreadId }
            ?: return resolveOrCreateThread(additionalMemberIds)
        val merged = (source.memberIds + additionalMemberIds).distinct()
        val target = resolveOrCreateThread(memberIds = merged, isCustomGroup = false)
        val liveSessionId = source.activeSessionId
        if (liveSessionId != null) {
            sendSessionInvite(
                threadId = target.id,
                sessionId = liveSessionId,
                trackId = "current_track",
                title = source.activeTrackTitle ?: "Live Session",
                artist = "OzonePlayer",
                status = SessionInviteStatus.LIVE,
            )
        }
        return target
    }

    override suspend fun endSession(threadId: String) {
        val thread = threadsState.value.firstOrNull { it.id == threadId }
        val hostUid = thread?.activeSessionHostUid
        if (hostUid != null && hostUid != profileState.value.uid) {
            // Only the host may end the session; guests must call leaveSession().
            leaveSession()
            return
        }
        val currentSessionId = thread?.activeSessionId
        val token = socialTokenOrNull()
        val api = apiOrNull()
        if (token != null && api != null) {
            runCatching {
                api.endSession(threadId = threadId, sessionId = currentSessionId, socialToken = token)
            }.onFailure { err ->
                lastErrorState.value = err.message ?: "Could not end session"
            }
        }
        if (_joinedSessionId.value == currentSessionId) {
            _joinedSessionId.value = null
        }
        threadsState.update { list ->
            list.map {
                if (it.id == threadId) {
                    it.copy(
                        activeSessionId = null,
                        activeTrackTitle = null,
                        activeSessionHostUid = null,
                        activeSessionJoinCode = null,
                    )
                } else {
                    it
                }
            }
        }
        messagesState.update { map ->
            val updated = map[threadId].orEmpty().map { msg ->
                if (msg is ChatMessage.SessionInvite && msg.status == SessionInviteStatus.LIVE) {
                    msg.copy(status = SessionInviteStatus.ENDED)
                } else {
                    msg
                }
            }
            map + (threadId to updated)
        }
    }

    override suspend fun sendText(threadId: String, body: String): ChatMessage.Text {
        val trimmed = body.trim()
        val local = ChatMessage.Text(
            id = "msg_${UUID.randomUUID().toString().replace("-", "")}",
            threadId = threadId,
            senderUid = profileState.value.uid,
            timestampMs = System.currentTimeMillis(),
            body = trimmed,
        )
        appendLocalMessage(local, trimmed)
        val token = socialTokenOrNull()
        val api = apiOrNull()
        if (token != null && api != null) {
            runCatching {
                api.postMessage(
                    threadId = threadId,
                    request = SocialPostMessageRequest(id = local.id, kind = "TEXT", body = trimmed),
                    socialToken = token,
                )
            }.onFailure { err ->
                lastErrorState.value = err.message ?: "Message failed to send"
            }
        }
        return local
    }

    override suspend fun sendSessionInvite(
        threadId: String,
        sessionId: String,
        trackId: String,
        title: String,
        artist: String,
        artUrl: String?,
        status: SessionInviteStatus,
        hostUid: String?,
        joinCode: String?,
    ): ChatMessage.SessionInvite {
        val now = System.currentTimeMillis()
        val effectiveHostUid = hostUid ?: profileState.value.uid
        val local = ChatMessage.SessionInvite(
            id = "msg_${UUID.randomUUID().toString().replace("-", "")}",
            threadId = threadId,
            senderUid = profileState.value.uid,
            timestampMs = now,
            sessionId = sessionId,
            trackId = trackId,
            title = title,
            artist = artist,
            artUrl = artUrl,
            status = status,
            startedAtMs = now,
            hostUid = effectiveHostUid,
            joinCode = joinCode,
        )
        if (status == SessionInviteStatus.LIVE) {
            _joinedSessionId.value = sessionId
        }
        appendLocalMessage(
            message = local,
            preview = "Session: $title",
            activeSessionId = sessionId.takeIf { status == SessionInviteStatus.LIVE },
            activeTrackTitle = title.takeIf { status == SessionInviteStatus.LIVE },
            activeSessionHostUid = effectiveHostUid.takeIf { status == SessionInviteStatus.LIVE },
            activeSessionJoinCode = joinCode.takeIf { status == SessionInviteStatus.LIVE },
        )
        val token = socialTokenOrNull()
        val api = apiOrNull()
        if (token != null && api != null) {
            val payload = buildJsonObject {
                put("sessionId", sessionId)
                put("trackId", trackId)
                put("title", title)
                put("artist", artist)
                if (artUrl != null) put("artUrl", artUrl)
                put("status", status.name)
                put("startedAtMs", now)
                put("hostUid", effectiveHostUid)
                if (!joinCode.isNullOrBlank()) put("joinCode", joinCode)
            }
            runCatching {
                api.postMessage(
                    threadId = threadId,
                    request = SocialPostMessageRequest(id = local.id, kind = "SESSION_INVITE", payload = payload),
                    socialToken = token,
                )
            }.onFailure { err ->
                lastErrorState.value = err.message ?: "Invite failed to send"
            }
        }
        return local
    }

    override suspend fun joinSession(threadId: String, sessionId: String, joinCode: String?) {
        _joinedSessionId.value = sessionId
    }

    override suspend fun leaveSession() {
        _joinedSessionId.value = null
    }

    override suspend fun shareLyricSnippet(
        threadId: String,
        trackId: String,
        title: String,
        artist: String,
        lyricLine: String,
    ): ChatMessage.LyricSnippet {
        val now = System.currentTimeMillis()
        val local = ChatMessage.LyricSnippet(
            id = "msg_${UUID.randomUUID().toString().replace("-", "")}",
            threadId = threadId,
            senderUid = profileState.value.uid,
            timestampMs = now,
            trackId = trackId,
            title = title,
            artist = artist,
            lyricLine = lyricLine.trim(),
        )
        appendLocalMessage(local, "\"${local.lyricLine}\"")
        val token = socialTokenOrNull()
        val api = apiOrNull()
        if (token != null && api != null) {
            val payload = buildJsonObject {
                put("trackId", trackId)
                put("title", title)
                put("artist", artist)
                put("lyricLine", local.lyricLine)
                put("timestampMs", now)
            }
            runCatching {
                api.postMessage(
                    threadId = threadId,
                    request = SocialPostMessageRequest(id = local.id, kind = "LYRIC_SNIPPET", payload = payload),
                    socialToken = token,
                )
            }.onFailure { err ->
                lastErrorState.value = err.message ?: "Lyric snippet failed to send"
            }
        }
        return local
    }

    override suspend fun searchProfiles(query: String): List<OzoneProfile> {
        val token = socialTokenOrNull() ?: return emptyList()
        val api = apiOrNull() ?: return emptyList()
        return runCatching {
            val found = api.searchProfiles(query = query.trim().removePrefix("@"), socialToken = token)
                .map { it.toDomain() }
            directoryState.update { existing -> existing + found.associateBy { it.uid } }
            found
        }.onFailure { err ->
            lastErrorState.value = err.message ?: "Search failed"
        }.getOrDefault(emptyList())
    }

    private fun appendLocalMessage(
        message: ChatMessage,
        preview: String,
        activeSessionId: String? = null,
        activeTrackTitle: String? = null,
        activeSessionHostUid: String? = null,
        activeSessionJoinCode: String? = null,
    ) {
        messagesState.update { current ->
            current + (message.threadId to (current[message.threadId].orEmpty() + message))
        }
        threadsState.update { threads ->
            threads.map { thread ->
                if (thread.id == message.threadId) {
                    thread.copy(
                        lastMessagePreview = preview,
                        lastTimestampMs = message.timestampMs,
                        activeSessionId = activeSessionId ?: thread.activeSessionId,
                        activeTrackTitle = activeTrackTitle ?: thread.activeTrackTitle,
                        activeSessionHostUid = activeSessionHostUid ?: thread.activeSessionHostUid,
                        activeSessionJoinCode = activeSessionJoinCode ?: thread.activeSessionJoinCode,
                    )
                } else {
                    thread
                }
            }
        }
    }

    private fun SocialProfileDto.toDomain(): OzoneProfile = OzoneProfile(
        uid = uid,
        username = username,
        displayName = displayName,
        avatarUri = avatarUrl,
        bio = bio,
        invitePolicy = runCatching { InvitePolicy.valueOf(invitePolicy.uppercase()) }
            .getOrDefault(InvitePolicy.EVERYONE),
    )

    private fun SocialNoteDto.toDomain(): ListeningNote = ListeningNote(
        uid = uid,
        displayName = displayName,
        username = username,
        avatarUri = avatarUrl,
        trackTitle = trackTitle,
        isLive = isLive,
        updatedAtMs = expiresAt,
    )

    private fun SocialThreadDto.toDomain(selfUid: String): ChatThread {
        val otherName = members.firstOrNull { it.uid != selfUid }?.displayName
        val resolvedTitle = title?.takeIf { it.isNotBlank() }
            ?: otherName?.takeIf { it.isNotBlank() }
            ?: "Chat"
        return ChatThread(
            id = id,
            type = if (type.equals("GROUP", ignoreCase = true)) ThreadType.GROUP else ThreadType.DM,
            memberIds = memberIds,
            memberSetKey = memberSetKey.orEmpty(),
            title = resolvedTitle,
            isCustomGroup = isCustomGroup,
            isRequest = isRequest,
            activeSessionId = activeSessionId,
            activeTrackTitle = activeTrackTitle,
            activeSessionHostUid = activeSessionHostUid,
            activeSessionJoinCode = activeSessionJoinCode,
            lastMessagePreview = lastMessagePreview,
            lastTimestampMs = lastTimestampMs.takeIf { it > 0L } ?: updatedAt,
        )
    }

    private fun SocialMessageDto.toDomain(): ChatMessage = when (kind.uppercase()) {
        "SESSION_INVITE" -> {
            val statusRaw = payload?.get("status")?.jsonPrimitive?.content.orEmpty()
            val status = if (statusRaw.equals("ENDED", ignoreCase = true)) {
                SessionInviteStatus.ENDED
            } else {
                SessionInviteStatus.LIVE
            }
            ChatMessage.SessionInvite(
                id = id,
                threadId = threadId,
                senderUid = senderUid,
                timestampMs = createdAt,
                sessionId = payload?.get("sessionId")?.jsonPrimitive?.content.orEmpty(),
                trackId = payload?.get("trackId")?.jsonPrimitive?.content.orEmpty(),
                title = payload?.get("title")?.jsonPrimitive?.content.orEmpty().ifBlank { "Live Session" },
                artist = payload?.get("artist")?.jsonPrimitive?.content.orEmpty().ifBlank { "OzonePlayer" },
                artUrl = payload?.get("artUrl")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                status = status,
                startedAtMs = payload?.get("startedAtMs")?.jsonPrimitive?.longOrNull ?: createdAt,
                hostUid = payload?.get("hostUid")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                joinCode = payload?.get("joinCode")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
            )
        }
        "LYRIC_SNIPPET" -> ChatMessage.LyricSnippet(
            id = id,
            threadId = threadId,
            senderUid = senderUid,
            timestampMs = payload?.get("timestampMs")?.jsonPrimitive?.longOrNull ?: createdAt,
            trackId = payload?.get("trackId")?.jsonPrimitive?.content.orEmpty(),
            title = payload?.get("title")?.jsonPrimitive?.content.orEmpty().ifBlank { "Track" },
            artist = payload?.get("artist")?.jsonPrimitive?.content.orEmpty().ifBlank { "OzonePlayer" },
            lyricLine = payload?.get("lyricLine")?.jsonPrimitive?.content.orEmpty(),
        )
        else -> ChatMessage.Text(
            id = id,
            threadId = threadId,
            senderUid = senderUid,
            timestampMs = createdAt,
            body = body.orEmpty(),
        )
    }
}
