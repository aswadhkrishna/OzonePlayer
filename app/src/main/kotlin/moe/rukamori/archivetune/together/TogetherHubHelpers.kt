/*
 * Ozone Player (2026)
 * Pure JVM-testable helpers for the Listen Together Hub & Live Room UI.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

enum class JoinInputKind {
    EMPTY,
    LAN_LINK,
    LAN_HOST_PORT,
    ONLINE_CODE,
}

data class ParsedJoinInput(
    val kind: JoinInputKind,
    val normalized: String,
    val mode: MusicTogetherConnectionMode?,
    val isReadyToJoin: Boolean,
)

object TogetherHubHelpers {
    const val DEFAULT_DISPLAY_NAME = "Listener"
    const val REPEAT_MODE_OFF = 0
    const val REPEAT_MODE_ONE = 1
    const val REPEAT_MODE_ALL = 2

    private val hostPortRegex =
        Regex("""^([a-zA-Z0-9](?:[a-zA-Z0-9.\-]{0,251}[a-zA-Z0-9])?):(\d{1,5})$""")

    /**
     * Automatically classifies user-entered/pasted join input without requiring a mode toggle.
     */
    fun parseJoinInput(raw: String): ParsedJoinInput {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ParsedJoinInput(
                kind = JoinInputKind.EMPTY,
                normalized = "",
                mode = null,
                isReadyToJoin = false,
            )
        }

        if (TogetherLink.decode(trimmed) != null) {
            return ParsedJoinInput(
                kind = JoinInputKind.LAN_LINK,
                normalized = trimmed,
                mode = MusicTogetherConnectionMode.LAN,
                isReadyToJoin = true,
            )
        }

        val hostPortMatch = hostPortRegex.matchEntire(trimmed)
        if (hostPortMatch != null) {
            val port = hostPortMatch.groupValues[2].toIntOrNull()
            if (port != null && port in 1..65535) {
                return ParsedJoinInput(
                    kind = JoinInputKind.LAN_HOST_PORT,
                    normalized = trimmed,
                    mode = MusicTogetherConnectionMode.LAN,
                    isReadyToJoin = false,
                )
            }
        }

        return ParsedJoinInput(
            kind = JoinInputKind.ONLINE_CODE,
            normalized = trimmed,
            mode = MusicTogetherConnectionMode.ONLINE,
            isReadyToJoin = trimmed.isNotEmpty(),
        )
    }

    /**
     * Ensures display names are never empty or raw whitespace.
     */
    fun sanitizeDisplayName(raw: String?): String {
        val cleaned = raw?.trim().orEmpty().replace(Regex("\\s+"), " ")
        return cleaned.ifEmpty { DEFAULT_DISPLAY_NAME }
    }

    /**
     * Human-readable repeat mode label (never raw integers like "Repeat 0").
     */
    fun formatRepeatLabel(repeatMode: Int): String =
        when (repeatMode) {
            REPEAT_MODE_ONE -> "Repeat one"
            REPEAT_MODE_ALL -> "Repeat all"
            else -> "Repeat off"
        }

    /**
     * Extracts a compact room code for display in the Live Room bar while keeping full invite links for sharing.
     */
    fun shortInviteCode(
        sessionShareValue: String,
        isOnline: Boolean,
    ): String {
        val trimmed = sessionShareValue.trim()
        if (trimmed.isEmpty()) return ""
        if (isOnline) return trimmed
        val decoded = TogetherLink.decode(trimmed)
        return if (decoded != null) {
            LanRoomDiscoveryCodec.shortRoomCode(decoded.sessionId)
        } else {
            trimmed.take(8)
        }
    }
}
