/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lockscreen

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.lyrics.LyricsEntry

/**
 * Immutable playback + lyrics snapshot shared between background
 * [moe.rukamori.archivetune.playback.MusicService] and [OzoneLockScreenActivity].
 *
 * Uses a playback anchor (`positionAtAnchorMs` + `anchorElapsedRealtimeMs` + `playbackSpeed`)
 * so the lock screen render loop can interpolate `currentPositionMs()` smoothly at 60fps via
 * [SystemClock.elapsedRealtime] without flooding [StateFlow] every frame.
 */
data class LockScreenPlaybackSnapshot(
    val songId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUrl: String? = null,
    val isLiked: Boolean = false,
    val isPlaying: Boolean = false,
    val positionAtAnchorMs: Long = 0L,
    val anchorElapsedRealtimeMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val durationMs: Long = 0L,
    val lyricsOffsetMs: Int = 0,
    val syncedLines: List<LyricsEntry> = emptyList(),
    val activePlayerStyle: LyricsAnimationStyle = LyricsAnimationStyle.TYPE_GARDEN,
    val snapshotVersion: Long = 0L,
) {
    fun currentPositionMs(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Long {
        if (!isPlaying) return positionAtAnchorMs.coerceAtLeast(0L)
        val elapsed = (nowElapsedMs - anchorElapsedRealtimeMs).coerceAtLeast(0L)
        val speed = playbackSpeed.coerceIn(0.25f, 4f)
        val interpolated = positionAtAnchorMs + (elapsed * speed).toLong()
        return if (durationMs > 0L) {
            interpolated.coerceIn(0L, durationMs)
        } else {
            interpolated.coerceAtLeast(0L)
        }
    }

    fun effectiveLyricsPositionMs(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Long =
        (currentPositionMs(nowElapsedMs) + lyricsOffsetMs.toLong() + LockScreenPlaybackBridge.LYRIC_VISUAL_LEAD_MS)
            .coerceAtLeast(0L)

    fun hasSyncedLyrics(): Boolean = syncedLines.isNotEmpty()
}

/**
 * Lightweight in-process singleton bridging background [moe.rukamori.archivetune.playback.MusicService]
 * playback/lyrics state and [OzoneLockScreenActivity].
 */
object LockScreenPlaybackBridge {
    const val LYRIC_VISUAL_LEAD_MS = 130L
    private val lock = Any()

    private val _lockScreenActiveFlow = MutableStateFlow(false)
    val lockScreenActiveFlow: StateFlow<Boolean> = _lockScreenActiveFlow.asStateFlow()

    @Volatile
    var currentSnapshot: LockScreenPlaybackSnapshot = LockScreenPlaybackSnapshot()
        private set

    private val _snapshot = MutableStateFlow(LockScreenPlaybackSnapshot())
    val snapshot: StateFlow<LockScreenPlaybackSnapshot> = _snapshot.asStateFlow()

    fun isLockScreenActive(): Boolean = _lockScreenActiveFlow.value

    fun setLockScreenActive(active: Boolean) {
        _lockScreenActiveFlow.value = active
    }

    fun updatePlaybackState(
        songId: String?,
        title: String,
        artist: String,
        isPlaying: Boolean,
        positionMs: Long,
        playbackSpeed: Float,
        durationMs: Long,
        artworkUrl: String? = null,
        isLiked: Boolean = false,
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val safePos = positionMs.coerceAtLeast(0L)
        val safeSpeed = playbackSpeed.coerceIn(0.25f, 4f)
        val safeDur = durationMs.coerceAtLeast(0L)
        synchronized(lock) {
            val prev = currentSnapshot
            val trackChanged = prev.songId != songId
            val resolvedArtwork = artworkUrl ?: if (!trackChanged) prev.artworkUrl else null
            val updated =
                prev.copy(
                    songId = songId,
                    title = title,
                    artist = artist,
                    artworkUrl = resolvedArtwork,
                    isLiked = isLiked,
                    isPlaying = isPlaying,
                    positionAtAnchorMs = safePos,
                    anchorElapsedRealtimeMs = nowElapsed,
                    playbackSpeed = safeSpeed,
                    durationMs = safeDur,
                    lyricsOffsetMs = if (trackChanged) 0 else prev.lyricsOffsetMs,
                    syncedLines = if (trackChanged) emptyList() else prev.syncedLines,
                    snapshotVersion = prev.snapshotVersion + 1L,
                )
            currentSnapshot = updated
            _snapshot.value = updated
        }
    }

    fun updateLyrics(
        songId: String?,
        syncedLines: List<LyricsEntry>,
    ) {
        if (songId.isNullOrBlank()) return
        synchronized(lock) {
            val prev = currentSnapshot
            if (prev.songId != songId) return
            val updated =
                prev.copy(
                    syncedLines = syncedLines,
                    snapshotVersion = prev.snapshotVersion + 1L,
                )
            currentSnapshot = updated
            _snapshot.value = updated
        }
    }

    fun updateLyricsFromRaw(
        songId: String?,
        rawLyrics: String?,
        trackDurationMs: Long = 0L,
    ) {
        if (songId.isNullOrBlank()) return
        val parsed = parseSyncedLyrics(rawLyrics, trackDurationMs)
        updateLyrics(songId, parsed)
    }

    fun parseSyncedLyrics(
        rawLyrics: String?,
        trackDurationMs: Long = 0L,
    ): List<LyricsEntry> {
        if (rawLyrics.isNullOrBlank() || rawLyrics == LYRICS_NOT_FOUND) return emptyList()
        val normalized = LrcParser.normalizeLyricsText(rawLyrics)
        if (normalized.isBlank() || normalized == LYRICS_NOT_FOUND) return emptyList()
        val entries =
            when {
                LrcParser.isTtml(normalized) ->
                    runCatching {
                        LrcParser.parseTtml(normalized, (trackDurationMs / 1000L).toInt())
                    }.getOrDefault(emptyList())
                LrcParser.isLineSyncedLrc(normalized) ->
                    runCatching {
                        LrcParser.parseLyrics(
                            lyrics = normalized,
                            trackDurationMs = trackDurationMs,
                            estimateWordTimings = true,
                        )
                    }.getOrDefault(emptyList())
                else -> emptyList()
            }
        if (entries.isEmpty()) return emptyList()
        return entries
            .filter { it.time >= 0L && !it.isInstrumental && it.text.isNotBlank() }
            .sortedBy { it.time }
    }

    fun updateLyricsOffset(
        songId: String?,
        offsetMs: Int,
    ) {
        synchronized(lock) {
            val prev = currentSnapshot
            if (songId != null && prev.songId != songId) return
            if (prev.lyricsOffsetMs == offsetMs) return
            val updated =
                prev.copy(
                    lyricsOffsetMs = offsetMs,
                    snapshotVersion = prev.snapshotVersion + 1L,
                )
            currentSnapshot = updated
            _snapshot.value = updated
        }
    }

    fun updatePlayerStyle(activePlayerStyle: LyricsAnimationStyle) {
        synchronized(lock) {
            val prev = currentSnapshot
            if (prev.activePlayerStyle == activePlayerStyle) return
            val updated =
                prev.copy(
                    activePlayerStyle = activePlayerStyle,
                    snapshotVersion = prev.snapshotVersion + 1L,
                )
            currentSnapshot = updated
            _snapshot.value = updated
        }
    }

    fun clearPlayback() {
        synchronized(lock) {
            val prev = currentSnapshot
            val updated =
                prev.copy(
                    songId = null,
                    title = "",
                    artist = "",
                    artworkUrl = null,
                    isLiked = false,
                    isPlaying = false,
                    positionAtAnchorMs = 0L,
                    anchorElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                    durationMs = 0L,
                    syncedLines = emptyList(),
                    snapshotVersion = prev.snapshotVersion + 1L,
                )
            currentSnapshot = updated
            _snapshot.value = updated
        }
    }
}
