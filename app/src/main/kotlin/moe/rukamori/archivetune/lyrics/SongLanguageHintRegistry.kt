/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe transient in-memory registry mapping `songId -> targetLanguageName`
 * (e.g. `"malayalam"`, `"tamil"`, `"telugu"`, `"hindi"`, `"kannada"`).
 *
 * Bridges language-switch intent from `PlayerConnection.switchSongLanguage` to
 * `LyricsDelegate`, `MusicServiceLifecycle`, and `LyricsPreloadManager` without
 * altering Room DB schemas or racing with Media3 metadata emissions.
 */
object SongLanguageHintRegistry {
    private val hints = ConcurrentHashMap<String, String>()

    fun put(songId: String, language: String) {
        val key = songId.trim()
        val value = language.trim().lowercase(Locale.ROOT)
        if (key.isNotEmpty() && value.isNotEmpty()) {
            hints[key] = value
        }
    }

    fun get(songId: String?): String? {
        val key = songId?.trim().orEmpty()
        if (key.isEmpty()) return null
        return hints[key]
    }

    fun remove(songId: String?) {
        val key = songId?.trim().orEmpty()
        if (key.isNotEmpty()) {
            hints.remove(key)
        }
    }

    fun clear() {
        hints.clear()
    }
}
