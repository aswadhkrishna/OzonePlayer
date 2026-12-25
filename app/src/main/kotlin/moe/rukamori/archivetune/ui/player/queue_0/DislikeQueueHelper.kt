/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.queue_0

object DislikeQueueHelper {
    fun parseDislikedIds(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        return raw.split(',').mapTo(mutableSetOf()) { it.trim() }.filterTo(mutableSetOf()) { it.isNotEmpty() }
    }

    fun isTrackDisliked(trackId: String, raw: String): Boolean {
        if (trackId.isBlank() || raw.isBlank()) return false
        return parseDislikedIds(raw).contains(trackId)
    }

    fun toggleDislike(trackId: String, raw: String): Pair<String, Boolean> {
        val current = parseDislikedIds(raw).toMutableSet()
        val added = if (current.contains(trackId)) {
            current.remove(trackId)
            false
        } else {
            if (trackId.isNotBlank()) current.add(trackId)
            true
        }
        return current.sorted().joinToString(",") to added
    }
}
