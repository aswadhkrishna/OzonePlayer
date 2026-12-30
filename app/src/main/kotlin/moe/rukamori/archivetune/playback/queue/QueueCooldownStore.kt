/*
 * Ozone Player (2026)
 * Cross-Session 48h / 120-Track Anti-Repeat Cooldown Store (zero Room schema changes)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.queue

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import moe.rukamori.archivetune.extensions.metadata
import java.util.LinkedHashMap

internal object QueueCooldownStore {
    private const val PREFS_NAME = "ozone_queue_cooldown"
    private const val KEY_ENTRIES = "entries_v1"
    private const val MAX_ENTRIES = 120
    const val COOLDOWN_WINDOW_MS = 48L * 60L * 60L * 1000L

    private data class CooldownEntry(
        val mediaId: String,
        val normKey: String,
        val timestampMs: Long,
    )

    private val lock = Any()
    private val entries = LinkedHashMap<String, CooldownEntry>(MAX_ENTRIES + 8)

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var loaded = false

    fun initialize(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            if (!loaded) {
                loadLocked()
                loaded = true
            }
        }
    }

    fun record(
        mediaId: String?,
        title: String? = null,
        artist: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val safeId = mediaId?.trim().orEmpty()
        val normKey = SmartQueueCurator.dedupKey(title, artist)
        if (safeId.isEmpty() && normKey.isEmpty()) return

        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            val key = safeId.ifEmpty { normKey }
            entries.remove(key)
            entries[key] = CooldownEntry(mediaId = safeId, normKey = normKey, timestampMs = nowMs)
            trimLocked()
            persistLocked()
        }
    }

    fun recordAll(
        items: List<MediaItem>,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (items.isEmpty()) return
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            for (item in items) {
                val safeId = item.mediaId.trim()
                val title = item.metadata?.title ?: item.mediaMetadata.title?.toString()
                val artist = item.metadata?.artists?.firstOrNull()?.name ?: item.mediaMetadata.artist?.toString()
                val normKey = SmartQueueCurator.dedupKey(title, artist)
                if (safeId.isEmpty() && normKey.isEmpty()) continue
                val key = safeId.ifEmpty { normKey }
                entries.remove(key)
                entries[key] = CooldownEntry(mediaId = safeId, normKey = normKey, timestampMs = nowMs)
            }
            trimLocked()
            persistLocked()
        }
    }

    fun isOnCooldown(
        mediaId: String?,
        title: String? = null,
        artist: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val safeId = mediaId?.trim().orEmpty()
        val normKey = SmartQueueCurator.dedupKey(title, artist)
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            if (safeId.isNotEmpty() && entries.containsKey(safeId)) return true
            if (normKey.isNotEmpty()) {
                return entries.values.any { it.normKey == normKey }
            }
            return false
        }
    }

    fun cooldownIds(nowMs: Long = System.currentTimeMillis()): Set<String> =
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            entries.values.mapNotNullTo(mutableSetOf()) { it.mediaId.takeIf(String::isNotBlank) }
        }

    fun cooldownKeys(nowMs: Long = System.currentTimeMillis()): Set<String> =
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            entries.values.mapNotNullTo(mutableSetOf()) { it.normKey.takeIf(String::isNotBlank) }
        }

    fun clearForTest() {
        synchronized(lock) {
            entries.clear()
            loaded = true
            prefs?.edit()?.remove(KEY_ENTRIES)?.apply()
        }
    }

    private fun pruneExpiredLocked(nowMs: Long) {
        val cutoff = nowMs - COOLDOWN_WINDOW_MS
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.timestampMs < cutoff) {
                it.remove()
            }
        }
    }

    private fun trimLocked() {
        val it = entries.entries.iterator()
        while (entries.size > MAX_ENTRIES && it.hasNext()) {
            it.next()
            it.remove()
        }
    }

    private fun loadLocked() {
        val raw = prefs?.getString(KEY_ENTRIES, null).orEmpty()
        if (raw.isBlank()) return
        val nowMs = System.currentTimeMillis()
        val cutoff = nowMs - COOLDOWN_WINDOW_MS
        raw.split('\n').forEach { line ->
            val parts = line.split('\t')
            if (parts.size < 3) return@forEach
            val ts = parts[0].toLongOrNull() ?: return@forEach
            if (ts < cutoff) return@forEach
            val id = parts[1]
            val normKey = parts[2]
            val key = id.ifEmpty { normKey }
            if (key.isNotEmpty()) {
                entries[key] = CooldownEntry(mediaId = id, normKey = normKey, timestampMs = ts)
            }
        }
        trimLocked()
    }

    private fun persistLocked() {
        val p = prefs ?: return
        val serialized = buildString {
            entries.values.forEach { entry ->
                val cleanId = entry.mediaId.replace('\t', ' ').replace('\n', ' ')
                val cleanKey = entry.normKey.replace('\t', ' ').replace('\n', ' ')
                append(entry.timestampMs)
                append('\t')
                append(cleanId)
                append('\t')
                append(cleanKey)
                append('\n')
            }
        }.trimEnd('\n')
        p.edit().putString(KEY_ENTRIES, serialized).apply()
    }
}
