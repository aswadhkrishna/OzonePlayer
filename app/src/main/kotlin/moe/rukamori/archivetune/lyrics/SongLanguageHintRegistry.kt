/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import java.util.Locale

/**
 * Thread-safe bounded LRU in-memory registry mapping `songId -> targetLanguageName`
 * (e.g. `"malayalam"`, `"tamil"`, `"telugu"`, `"hindi"`, `"kannada"`).
 *
 * Bridges language-switch intent from `PlayerConnection.switchSongLanguage` to
 * `LyricsDelegate`, `MusicServiceLifecycle`, and `LyricsPreloadManager` without
 * altering Room DB schemas or racing with Media3 metadata emissions.
 */
object SongLanguageHintRegistry {
    private const val MAX_ENTRIES = 128

    private val hints =
        object : LinkedHashMap<String, String>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
                size > MAX_ENTRIES
        }

    fun put(songId: String, language: String) {
        val key = songId.trim()
        val value = language.trim().lowercase(Locale.ROOT)
        if (key.isNotEmpty() && value.isNotEmpty()) {
            synchronized(hints) {
                hints[key] = value
            }
        }
    }

    fun get(songId: String?): String? {
        val key = songId?.trim().orEmpty()
        if (key.isEmpty()) return null
        return synchronized(hints) {
            hints[key]
        }
    }

    fun remove(songId: String?) {
        val key = songId?.trim().orEmpty()
        if (key.isNotEmpty()) {
            synchronized(hints) {
                hints.remove(key)
            }
        }
    }

    fun clear() {
        synchronized(hints) {
            hints.clear()
        }
    }
}
