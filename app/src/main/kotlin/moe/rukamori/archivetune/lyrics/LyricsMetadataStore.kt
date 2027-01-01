/*
 * Ozone Player (2026)
 * Lightweight In-Memory + SharedPreferences Stores for Active Lyrics Provider & Per-Song Sync Offset
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Collections

private const val MAX_STORED_SONGS = 500
private const val PREFS_ACTIVE_PROVIDER = "ozone_lyrics_active_providers"
private const val PREFS_SYNC_OFFSETS = "ozone_lyrics_sync_offsets"
private const val KEY_ENTRIES_JSON = "entries_json"
private const val MIN_SYNC_OFFSET_MS = -5_000
private const val MAX_SYNC_OFFSET_MS = 5_000

/**
 * Lightweight bounded LRU + SharedPreferences cache tracking which lyrics provider supplied
 * the currently stored lyrics for a `songId` (zero Room DB schema changes).
 */
object LyricsActiveProviderStore {
    private val lock = Any()
    private val entries =
        object : LinkedHashMap<String, String>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
                size > MAX_STORED_SONGS
        }

    @Volatile
    private var prefs: SharedPreferences? = null
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    fun init(context: Context?) {
        val appContext = context?.applicationContext ?: return
        synchronized(lock) {
            if (prefs != null) return
            val sp = appContext.getSharedPreferences(PREFS_ACTIVE_PROVIDER, Context.MODE_PRIVATE) ?: return
            prefs = sp
            val raw = sp.getString(KEY_ENTRIES_JSON, null)
            if (!raw.isNullOrBlank()) {
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }
                    .getOrNull()
                    ?.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) entries[k] = v
                    }
            }
        }
    }

    fun get(songId: String?): String? {
        val id = songId?.trim().orEmpty()
        if (id.isEmpty()) return null
        return synchronized(lock) { entries[id] }
    }

    fun set(songId: String?, providerName: String?) {
        val id = songId?.trim().orEmpty()
        val provider = providerName?.trim().orEmpty()
        if (id.isEmpty() || provider.isEmpty()) return
        synchronized(lock) {
            if (entries[id] == provider) return
            entries[id] = provider
            persistLocked()
        }
        _version.value = _version.value + 1L
    }

    fun clear(songId: String?) {
        val id = songId?.trim().orEmpty()
        if (id.isEmpty()) return
        synchronized(lock) {
            if (entries.remove(id) == null) return
            persistLocked()
        }
        _version.value = _version.value + 1L
    }

    private fun persistLocked() {
        val sp = prefs ?: return
        val snapshot = Collections.unmodifiableMap(LinkedHashMap(entries))
        runCatching {
            sp.edit().putString(KEY_ENTRIES_JSON, Json.encodeToString(snapshot)).apply()
        }
    }
}

/**
 * Lightweight bounded LRU + SharedPreferences cache storing per-song lyrics sync offsets (`-5000..+5000 ms`).
 * Automatically resets to `0` for tracks without a saved custom offset.
 */
object LyricsSyncOffsetStore {
    private val lock = Any()
    private val entries =
        object : LinkedHashMap<String, Int>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean =
                size > MAX_STORED_SONGS
        }

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context?) {
        val appContext = context?.applicationContext ?: return
        synchronized(lock) {
            if (prefs != null) return
            val sp = appContext.getSharedPreferences(PREFS_SYNC_OFFSETS, Context.MODE_PRIVATE) ?: return
            prefs = sp
            val raw = sp.getString(KEY_ENTRIES_JSON, null)
            if (!raw.isNullOrBlank()) {
                runCatching { Json.decodeFromString<Map<String, Int>>(raw) }
                    .getOrNull()
                    ?.forEach { (k, v) ->
                        if (k.isNotBlank() && v != 0) {
                            entries[k] = v.coerceIn(MIN_SYNC_OFFSET_MS, MAX_SYNC_OFFSET_MS)
                        }
                    }
            }
        }
    }

    fun get(songId: String?): Int {
        val id = songId?.trim().orEmpty()
        if (id.isEmpty()) return 0
        return synchronized(lock) { entries[id] ?: 0 }
    }

    fun set(songId: String?, offsetMs: Int) {
        val id = songId?.trim().orEmpty()
        if (id.isEmpty()) return
        val clamped = offsetMs.coerceIn(MIN_SYNC_OFFSET_MS, MAX_SYNC_OFFSET_MS)
        synchronized(lock) {
            if (clamped == 0) {
                if (entries.remove(id) == null) return
            } else {
                if (entries[id] == clamped) return
                entries[id] = clamped
            }
            persistLocked()
        }
    }

    private fun persistLocked() {
        val sp = prefs ?: return
        val snapshot = Collections.unmodifiableMap(LinkedHashMap(entries))
        runCatching {
            sp.edit().putString(KEY_ENTRIES_JSON, Json.encodeToString(snapshot)).apply()
        }
    }
}
