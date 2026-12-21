/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.UUID

interface ChatRepository {
    val joinedSessionId: StateFlow<String?>
    fun observeProfile(): Flow<OzoneProfile>
    suspend fun updateProfile(profile: OzoneProfile): Result<OzoneProfile>
    fun observeThreads(): Flow<List<ChatThread>>
    fun observeThread(threadId: String): Flow<ChatThread?>
    fun observeNotes(): Flow<List<ListeningNote>>
    fun observeMessages(threadId: String): Flow<List<ChatMessage>>
    fun observeDirectory(): Flow<Map<String, OzoneProfile>>
    suspend fun updateMyNote(trackTitle: String, isLive: Boolean = true)
    suspend fun resolveOrCreateThread(
        memberIds: List<String>,
        title: String? = null,
        isCustomGroup: Boolean = false,
    ): ChatThread
    suspend fun upgradeSessionToGroup(
        sourceThreadId: String,
        additionalMemberIds: List<String>,
    ): ChatThread
    suspend fun endSession(threadId: String)
    suspend fun sendText(threadId: String, body: String): ChatMessage.Text
    suspend fun sendSessionInvite(
        threadId: String,
        sessionId: String,
        trackId: String,
        title: String,
        artist: String,
        artUrl: String? = null,
        status: SessionInviteStatus = SessionInviteStatus.LIVE,
        hostUid: String? = null,
        joinCode: String? = null,
    ): ChatMessage.SessionInvite
    suspend fun joinSession(threadId: String, sessionId: String, joinCode: String?)
    suspend fun leaveSession()
    suspend fun shareLyricSnippet(
        threadId: String,
        trackId: String,
        title: String,
        artist: String,
        lyricLine: String,
    ): ChatMessage.LyricSnippet
    suspend fun searchProfiles(query: String): List<OzoneProfile>
}

/**
 * Zero-backend in-memory [ChatRepository] so the Chats UI works end-to-end immediately.
 * Replace or back with remote transport when wiring the backend.
 */
object InMemorySocialChatRepository : ChatRepository {
    private val localUid = "local-ozone-user"
    private val _joinedSessionId = MutableStateFlow<String?>(null)
    override val joinedSessionId: StateFlow<String?> = _joinedSessionId.asStateFlow()

    private val profileState = MutableStateFlow(
        OzoneProfile(
            uid = localUid,
            username = "ozone.listener",
            displayName = "Ozone Listener",
            bio = "Listening in lossless.",
            invitePolicy = InvitePolicy.EVERYONE,
        ),
    )

    private val directoryState = MutableStateFlow(listOf(profileState.value))

    private val notesState = MutableStateFlow<List<ListeningNote>>(emptyList())

    private val threadsState = MutableStateFlow<List<ChatThread>>(emptyList())
    private val messagesState = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())

    /**
     * Explicit QA-only helper to populate sample NPCs, notes, and threads in `r8Qa` builds.
     */
    fun seedDemoData() {
        val now = System.currentTimeMillis()
        val aria = OzoneProfile(
            uid = "peer-aria",
            username = "aria.waves",
            displayName = "Aria",
            bio = "Late-night synth & ambient",
        )
        val dev = OzoneProfile(
            uid = "peer-dev",
            username = "dev.beats",
            displayName = "Dev",
            bio = "Basslines & studio sessions",
        )
        val mira = OzoneProfile(
            uid = "peer-mira",
            username = "mira.fm",
            displayName = "Mira",
            bio = "Sharing lyrics on repeat",
        )
        directoryState.value = listOf(profileState.value, aria, dev, mira)
        notesState.value = listOf(
            ListeningNote(
                uid = aria.uid,
                displayName = aria.displayName,
                username = aria.username,
                trackTitle = "Midnight City",
                isLive = true,
                updatedAtMs = now - 60_000L,
            ),
            ListeningNote(
                uid = dev.uid,
                displayName = dev.displayName,
                username = dev.username,
                trackTitle = "Resonance",
                isLive = true,
                updatedAtMs = now - 180_000L,
            ),
            ListeningNote(
                uid = mira.uid,
                displayName = mira.displayName,
                username = mira.username,
                trackTitle = "Sunset Lover",
                isLive = false,
                updatedAtMs = now - 900_000L,
            ),
        )

        val ariaMembers = listOf(localUid, aria.uid)
        val ariaKey = computeMemberSetKey(ariaMembers)
        val ariaThreadId = "dm_${ariaKey.take(16)}"

        val groupMembers = listOf(localUid, aria.uid, dev.uid)
        val groupKey = computeMemberSetKey(groupMembers)
        val groupThreadId = "grp_${groupKey.take(16)}"

        threadsState.value = listOf(
            ChatThread(
                id = ariaThreadId,
                type = ThreadType.DM,
                memberIds = ariaMembers,
                memberSetKey = ariaKey,
                title = "Aria",
                activeSessionId = "sess-aria-live",
                activeTrackTitle = "Midnight City",
                lastMessagePreview = "Jump into this session",
                lastTimestampMs = now - 120_000L,
                unreadCount = 1,
            ),
            ChatThread(
                id = groupThreadId,
                type = ThreadType.GROUP,
                memberIds = groupMembers,
                memberSetKey = groupKey,
                title = "Aria & Dev",
                isCustomGroup = false,
                activeSessionId = "sess-group-live",
                activeTrackTitle = "Resonance",
                lastMessagePreview = "Shared a lyric snippet",
                lastTimestampMs = now - 600_000L,
                unreadCount = 0,
            ),
        )
        messagesState.value = mapOf(
            ariaThreadId to listOf(
                ChatMessage.SessionInvite(
                    id = "msg-aria-1",
                    threadId = ariaThreadId,
                    senderUid = aria.uid,
                    timestampMs = now - 120_000L,
                    sessionId = "sess-aria-live",
                    trackId = "track-midnight-city",
                    title = "Midnight City",
                    artist = "M83",
                    status = SessionInviteStatus.LIVE,
                    startedAtMs = now - 240_000L,
                ),
            ),
            groupThreadId to listOf(
                ChatMessage.LyricSnippet(
                    id = "msg-grp-1",
                    threadId = groupThreadId,
                    senderUid = dev.uid,
                    timestampMs = now - 600_000L,
                    trackId = "track-resonance",
                    title = "Resonance",
                    artist = "HOME",
                    lyricLine = "Late night frequencies drifting through the glass.",
                ),
            ),
        )
    }

    /**
     * Explicit QA-only helper to restore a clean empty social state in `r8Qa` builds.
     */
    fun clearDemoData() {
        directoryState.value = listOf(profileState.value)
        notesState.value = emptyList()
        threadsState.value = emptyList()
        messagesState.value = emptyMap()
    }

    override fun observeProfile(): Flow<OzoneProfile> = profileState

    override suspend fun updateProfile(profile: OzoneProfile): Result<OzoneProfile> {
        val normalized = profile.copy(username = OzoneProfile.normalizeUsername(profile.username))
        if (!OzoneProfile.isValidUsername(normalized.username)) {
            return Result.failure(
                IllegalArgumentException("Username must match ${OzoneProfile.USERNAME_REGEX.pattern}"),
            )
        }
        // TODO(backend): Persist updated OzoneProfile to remote identity service and check uniqueness.
        profileState.value = normalized
        directoryState.update { existing ->
            existing.filterNot { it.uid == normalized.uid } + normalized
        }
        return Result.success(normalized)
    }

    override fun observeThreads(): Flow<List<ChatThread>> =
        threadsState.map { threads -> threads.sortedByDescending { it.lastTimestampMs } }

    override fun observeThread(threadId: String): Flow<ChatThread?> =
        threadsState.map { threads -> threads.firstOrNull { it.id == threadId } }

    override fun observeNotes(): Flow<List<ListeningNote>> =
        notesState.map { notes -> notes.sortedByDescending { it.updatedAtMs } }

    override fun observeMessages(threadId: String): Flow<List<ChatMessage>> =
        messagesState.map { map -> map[threadId].orEmpty().sortedBy { it.timestampMs } }

    override fun observeDirectory(): Flow<Map<String, OzoneProfile>> =
        directoryState.map { list -> list.associateBy { it.uid } }

    override suspend fun updateMyNote(trackTitle: String, isLive: Boolean) {
        val me = profileState.value
        val trimmed = trackTitle.trim()
        // TODO(backend): Publish local user's ListeningNote with TTL expiry.
        notesState.update { existing ->
            val withoutMe = existing.filterNot { it.uid == me.uid }
            if (trimmed.isEmpty()) {
                withoutMe
            } else {
                listOf(
                    ListeningNote(
                        uid = me.uid,
                        displayName = me.displayName,
                        username = me.username,
                        avatarUri = me.avatarUri,
                        trackTitle = trimmed,
                        isLive = isLive,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                ) + withoutMe
            }
        }
    }

    override suspend fun resolveOrCreateThread(
        memberIds: List<String>,
        title: String?,
        isCustomGroup: Boolean,
    ): ChatThread {
        val normalizedMembers = (memberIds + profileState.value.uid)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        val key = computeMemberSetKey(normalizedMembers)

        // Reuse existing DM or matching auto-group (exact same memberSetKey, isCustomGroup = false).
        val existing = threadsState.value.firstOrNull { thread ->
            thread.memberSetKey == key && (thread.type == ThreadType.DM || (!isCustomGroup && !thread.isCustomGroup))
        }
        if (existing != null) return existing

        val type = if (normalizedMembers.size <= 2) ThreadType.DM else ThreadType.GROUP
        val prefix = if (type == ThreadType.DM) "dm" else "grp"
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: resolveDefaultTitle(normalizedMembers)
        val created = ChatThread(
            id = "${prefix}_${key.take(16)}${if (isCustomGroup) "_${UUID.randomUUID().toString().take(6)}" else ""}",
            type = type,
            memberIds = normalizedMembers,
            memberSetKey = key,
            title = resolvedTitle,
            isCustomGroup = isCustomGroup && type == ThreadType.GROUP,
            lastTimestampMs = System.currentTimeMillis(),
        )
        // TODO(backend): Upsert thread remotely by memberSetKey (for DMs and auto-groups).
        threadsState.update { listOf(created) + it }
        return created
    }

    override suspend fun upgradeSessionToGroup(
        sourceThreadId: String,
        additionalMemberIds: List<String>,
    ): ChatThread {
        val source = threadsState.value.firstOrNull { it.id == sourceThreadId }
            ?: return resolveOrCreateThread(additionalMemberIds)
        val mergedMembers = (source.memberIds + additionalMemberIds).distinct()
        val target = resolveOrCreateThread(memberIds = mergedMembers, isCustomGroup = false)
        val liveSessionId = source.activeSessionId
        val liveTrackTitle = source.activeTrackTitle
        if (liveSessionId != null) {
            // TODO(backend): Migrate/bind active Music Together sessionId onto the upgraded group thread.
            threadsState.update { list ->
                list.map { thread ->
                    if (thread.id == target.id) {
                        thread.copy(
                            activeSessionId = liveSessionId,
                            activeTrackTitle = liveTrackTitle,
                            lastTimestampMs = System.currentTimeMillis(),
                        )
                    } else {
                        thread
                    }
                }
            }
            return threadsState.value.first { it.id == target.id }
        }
        return target
    }

    override suspend fun endSession(threadId: String) {
        _joinedSessionId.value = null
        // TODO(backend): Broadcast session-ended event to all thread participants.
        threadsState.update { threads ->
            threads.map { thread ->
                if (thread.id == threadId) {
                    thread.copy(activeSessionId = null, activeTrackTitle = null)
                } else {
                    thread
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
        val message = ChatMessage.Text(
            id = "msg_${UUID.randomUUID()}",
            threadId = threadId,
            senderUid = profileState.value.uid,
            timestampMs = System.currentTimeMillis(),
            body = body.trim(),
        )
        // TODO(backend): Deliver text message over chat transport.
        appendMessage(message, preview = message.body)
        return message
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
        val effectiveHostUid = hostUid ?: profileState.value.uid
        val message = ChatMessage.SessionInvite(
            id = "msg_${UUID.randomUUID()}",
            threadId = threadId,
            senderUid = profileState.value.uid,
            timestampMs = System.currentTimeMillis(),
            sessionId = sessionId,
            trackId = trackId,
            title = title,
            artist = artist,
            artUrl = artUrl,
            status = status,
            hostUid = effectiveHostUid,
            joinCode = joinCode,
        )
        if (status == SessionInviteStatus.LIVE) {
            _joinedSessionId.value = sessionId
        }
        // TODO(backend): Publish Music Together session invite event and sync live status.
        appendMessage(
            message = message,
            preview = "Session: $title",
            activeSessionId = sessionId.takeIf { status == SessionInviteStatus.LIVE },
            activeTrackTitle = title.takeIf { status == SessionInviteStatus.LIVE },
        )
        return message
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
        val message = ChatMessage.LyricSnippet(
            id = "msg_${UUID.randomUUID()}",
            threadId = threadId,
            senderUid = profileState.value.uid,
            timestampMs = System.currentTimeMillis(),
            trackId = trackId,
            title = title,
            artist = artist,
            lyricLine = lyricLine.trim(),
        )
        // TODO(backend): Send lyric snippet message to thread.
        appendMessage(message, preview = "\"${message.lyricLine}\"")
        return message
    }

    override suspend fun searchProfiles(query: String): List<OzoneProfile> {
        val needle = query.trim().removePrefix("@").lowercase()
        // TODO(backend): Query remote profile directory by username/displayName prefix.
        val selfUid = profileState.value.uid
        return directoryState.value.filter { profile ->
            profile.uid != selfUid && (
                needle.isEmpty() ||
                    profile.username.contains(needle) ||
                    profile.displayName.lowercase().contains(needle)
                )
        }
    }

    private fun appendMessage(
        message: ChatMessage,
        preview: String,
        activeSessionId: String? = null,
        activeTrackTitle: String? = null,
    ) {
        messagesState.update { current ->
            val updated = current[message.threadId].orEmpty() + message
            current + (message.threadId to updated)
        }
        threadsState.update { threads ->
            threads.map { thread ->
                if (thread.id == message.threadId) {
                    thread.copy(
                        lastMessagePreview = preview,
                        lastTimestampMs = message.timestampMs,
                        activeSessionId = activeSessionId ?: thread.activeSessionId,
                        activeTrackTitle = activeTrackTitle ?: thread.activeTrackTitle,
                    )
                } else {
                    thread
                }
            }
        }
    }

    private fun resolveDefaultTitle(memberIds: List<String>): String {
        val selfUid = profileState.value.uid
        val others = memberIds.filterNot { it == selfUid }
        val names = others.mapNotNull { uid ->
            directoryState.value.firstOrNull { it.uid == uid }?.displayName
        }
        return when {
            names.isEmpty() -> "New Chat"
            names.size == 1 -> names.first()
            names.size == 2 -> "${names[0]} & ${names[1]}"
            else -> "${names[0]}, ${names[1]} +${names.size - 2}"
        }
    }
}
