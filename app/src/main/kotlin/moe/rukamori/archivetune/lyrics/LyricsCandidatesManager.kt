/*
 * Ozone Player (2026)
 * Multi-Provider Lyrics Candidates Manager
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import androidx.collection.LruCache
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.constants.PreferredLyricsProvider
import moe.rukamori.archivetune.db.entities.LyricsEntity

enum class LyricsSyncKind {
    NONE,
    PLAIN,
    LINE,
    WORD,
}

data class CandidateState(
    val isChecking: Boolean = true,
    val lyrics: String? = null,
    val syncKind: LyricsSyncKind = LyricsSyncKind.NONE,
)

object LyricsCandidatesManager {
    private val cache = LruCache<String, Map<PreferredLyricsProvider, CandidateState>>(20)

    fun getCached(songId: String): Map<PreferredLyricsProvider, CandidateState>? = cache[songId]

    fun updateCache(songId: String, provider: PreferredLyricsProvider, state: CandidateState) {
        synchronized(cache) {
            val current = cache[songId]?.toMutableMap() ?: mutableMapOf()
            current[provider] = state
            cache.put(songId, current)
        }
    }

    fun clearCache() {
        synchronized(cache) {
            cache.evictAll()
        }
    }

    fun resolveProvider(provider: PreferredLyricsProvider): LyricsProvider =
        when (provider) {
            PreferredLyricsProvider.BETTER_LYRICS -> BetterLyricsProvider
            PreferredLyricsProvider.YOULY_PLUS -> YouLyPlusLyricsProvider
            PreferredLyricsProvider.LASTWAVE_ORIGINALS -> LastWaveOriginalsLyricsProvider
            PreferredLyricsProvider.LRCLIB -> LrcLibLyricsProvider
            PreferredLyricsProvider.KUGOU -> KuGouLyricsProvider
            PreferredLyricsProvider.SIMPMUSIC -> SimpMusicLyricsProvider
            PreferredLyricsProvider.UNISON -> UnisonLyricsProvider
        }

    suspend fun checkCandidate(
        provider: PreferredLyricsProvider,
        songId: String,
        title: String,
        artist: String,
        album: String?,
        duration: Int,
    ): CandidateState {
        val providerImpl = resolveProvider(provider)
        val result = runCatching {
            withTimeoutOrNull(7000L.milliseconds) {
                providerImpl.getLyrics(
                    id = songId,
                    title = title,
                    artist = artist,
                    album = album,
                    duration = duration,
                ).getOrNull()
            }
        }.getOrNull()

        val validLyrics = result?.let { LrcParser.lyricsOrNotFound(it) }?.takeIf {
            it.isNotBlank() &&
                it != LyricsEntity.LYRICS_NOT_FOUND &&
                LrcParser.isValidLyricsCandidate(it, duration)
        }

        val syncKind = when {
            validLyrics == null -> LyricsSyncKind.NONE
            else -> when (LrcParser.resolveSyncType(validLyrics, providerImpl.name)) {
                LyricsSyncType.WORD -> LyricsSyncKind.WORD
                LyricsSyncType.LINE -> LyricsSyncKind.LINE
                LyricsSyncType.PLAIN -> if (LrcParser.hasMeaningfulLyricsContent(validLyrics)) LyricsSyncKind.PLAIN else LyricsSyncKind.NONE
            }
        }

        return CandidateState(
            isChecking = false,
            lyrics = validLyrics,
            syncKind = syncKind,
        )
    }
}
