/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.social

import androidx.compose.runtime.Immutable
import java.security.MessageDigest

enum class InvitePolicy {
    EVERYONE,
    MUTUALS,
    NOBODY,
}

/**
 * Ozone social identity, completely decoupled from YouTube/Google authentication.
 */
@Immutable
data class OzoneProfile(
    val uid: String,
    val username: String,
    val displayName: String,
    val avatarUri: String? = null,
    val bio: String = "",
    val invitePolicy: InvitePolicy = InvitePolicy.EVERYONE,
) {
    companion object {
        val USERNAME_REGEX: Regex = Regex("^[a-z0-9_.]{3,20}$")

        fun isValidUsername(raw: String): Boolean = USERNAME_REGEX.matches(raw)

        fun normalizeUsername(raw: String): String =
            raw.trim().removePrefix("@").lowercase()
    }
}

enum class ThreadType {
    DM,
    GROUP,
}

@Immutable
data class ChatThread(
    val id: String,
    val type: ThreadType,
    val memberIds: List<String>,
    val memberSetKey: String,
    val title: String,
    val isCustomGroup: Boolean = false,
    val isRequest: Boolean = false,
    val activeSessionId: String? = null,
    val activeTrackTitle: String? = null,
    val activeSessionHostUid: String? = null,
    val activeSessionJoinCode: String? = null,
    val lastMessagePreview: String = "",
    val lastTimestampMs: Long = 0L,
    val unreadCount: Int = 0,
)

enum class SessionInviteStatus {
    LIVE,
    ENDED,
}

@Immutable
sealed interface ChatMessage {
    val id: String
    val threadId: String
    val senderUid: String
    val timestampMs: Long

    @Immutable
    data class Text(
        override val id: String,
        override val threadId: String,
        override val senderUid: String,
        override val timestampMs: Long,
        val body: String,
    ) : ChatMessage

    @Immutable
    data class SessionInvite(
        override val id: String,
        override val threadId: String,
        override val senderUid: String,
        override val timestampMs: Long,
        val sessionId: String,
        val trackId: String,
        val title: String,
        val artist: String,
        val artUrl: String? = null,
        val status: SessionInviteStatus = SessionInviteStatus.LIVE,
        val startedAtMs: Long = timestampMs,
        val hostUid: String? = null,
        val joinCode: String? = null,
    ) : ChatMessage

    @Immutable
    data class LyricSnippet(
        override val id: String,
        override val threadId: String,
        override val senderUid: String,
        override val timestampMs: Long,
        val trackId: String,
        val title: String,
        val artist: String,
        val lyricLine: String,
    ) : ChatMessage
}

@Immutable
data class ListeningNote(
    val uid: String,
    val displayName: String,
    val username: String,
    val avatarUri: String? = null,
    val trackTitle: String,
    val isLive: Boolean,
    val updatedAtMs: Long,
)

/**
 * Computes a deterministic SHA-256 key for a set of member IDs (sorted, distinct, trimmed).
 * Guarantees that 2 members always map to the same DM thread and the exact same 3+ member set
 * reuses the same auto-group (`isCustomGroup = false`).
 */
fun computeMemberSetKey(ids: Collection<String>): String {
    val canonical = ids
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .sorted()
        .joinToString(separator = "|")
    val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
    return buildString(digest.size * 2) {
        for (byte in digest) {
            val value = byte.toInt() and 0xFF
            append(HEX_CHARS[value ushr 4])
            append(HEX_CHARS[value and 0x0F])
        }
    }
}

private const val HEX_CHARS = "0123456789abcdef"
