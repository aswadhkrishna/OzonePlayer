/*
 * Ozone Player (2026) | Dual Play Sheet Target
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dualplay

enum class DualPlaySheetTarget {
    PLAYER_A,
    PLAYER_B,
}

/** Pure UI helpers for Dual Play split-view, deck labels, and header context. */
object DualPlayUiRules {
    fun shouldShowSplitView(enabled: Boolean, splitViewActive: Boolean): Boolean =
        enabled && splitViewActive

    fun deckEarTag(target: DualPlaySheetTarget, ear: EarSelection?): String {
        val deckName = if (target == DualPlaySheetTarget.PLAYER_A) "DECK A" else "DECK B"
        val earCode = when (ear) {
            EarSelection.L -> "L"
            EarSelection.R -> "R"
            EarSelection.M -> "L+R"
            null -> if (target == DualPlaySheetTarget.PLAYER_A) "L" else "R"
        }
        return "$deckName · $earCode"
    }

    fun deckOptionsTitle(target: DualPlaySheetTarget): String =
        if (target == DualPlaySheetTarget.PLAYER_A) "Deck A Options" else "Deck B Options"

    fun deckQueueTitle(target: DualPlaySheetTarget): String =
        if (target == DualPlaySheetTarget.PLAYER_A) "Deck A · Up Next" else "Deck B · Up Next"

    fun swapIndicatorLabel(earA: EarSelection?, earB: EarSelection?): String {
        val a = when (earA) {
            EarSelection.L -> "L"
            EarSelection.R -> "R"
            EarSelection.M -> "M"
            null -> "L"
        }
        val b = when (earB) {
            EarSelection.L -> "L"
            EarSelection.R -> "R"
            EarSelection.M -> "M"
            null -> "R"
        }
        return "$a ⇄ $b"
    }

    /**
     * Prevents a stale queue title from displaying under an unrelated playing song.
     * Prefers [queueTitle] when it looks like a real playlist/context name or matches
     * the current track/album; otherwise falls back to [album].
     */
    fun resolveNowPlayingSubtitle(
        queueTitle: String?,
        album: String?,
        currentTrackTitle: String?,
    ): String? {
        val cleanQueue = queueTitle?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAlbum = album?.trim()?.takeIf { it.isNotEmpty() }
        val cleanTrack = currentTrackTitle?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanQueue != null) {
            val isStaleSelfTitle = cleanTrack != null &&
                !cleanQueue.equals(cleanTrack, ignoreCase = true) &&
                !cleanQueue.contains("radio", ignoreCase = true) &&
                !cleanQueue.contains("mix", ignoreCase = true) &&
                !cleanQueue.contains("playlist", ignoreCase = true) &&
                !cleanQueue.contains("liked", ignoreCase = true) &&
                !cleanQueue.contains("favorites", ignoreCase = true) &&
                cleanAlbum != null &&
                cleanQueue.equals(cleanAlbum, ignoreCase = true).not()
            if (isStaleSelfTitle && cleanQueue.contains("…") || (isStaleSelfTitle && cleanQueue.endsWith("..."))) {
                return cleanAlbum
            }
            return cleanQueue
        }
        return cleanAlbum
    }
}
