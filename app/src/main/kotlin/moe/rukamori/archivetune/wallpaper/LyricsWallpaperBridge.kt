/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.wallpaper

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.constants.LiveWallpaperMode
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.lyrics.LyricsEntry

/**
 * Immutable playback + lyrics + wallpaper configuration snapshot shared between
 * background [moe.rukamori.archivetune.playback.MusicService] and [OzoneLyricsWallpaperService].
 *
 * Uses a playback anchor (`positionAtAnchorMs` + `anchorElapsedRealtimeMs` + `playbackSpeed`)
 * so the wallpaper render loop can interpolate `currentPositionMs()` smoothly at 60fps via
 * [SystemClock.elapsedRealtime] without flooding [StateFlow] every frame.
 */
data class WallpaperPlaybackSnapshot(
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
    val syncedLines: List<LyricsEntry> = emptyList(),
    val activePlayerStyle: LyricsAnimationStyle = LyricsAnimationStyle.TYPE_GARDEN,
    val wallpaperMode: LiveWallpaperMode = LiveWallpaperMode.FOLLOW_PLAYER,
    val safeZoneEnabled: Boolean = true,
    val topInsetFraction: Float = 0.28f,
    val bottomInsetFraction: Float = 0.16f,
    val idleImageVersion: Long = 0L,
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

    fun hasSyncedLyrics(): Boolean = syncedLines.isNotEmpty()

    fun resolvedStyle(): LiveWallpaperMode =
        when (wallpaperMode) {
            LiveWallpaperMode.TYPE_GARDEN -> LiveWallpaperMode.TYPE_GARDEN
            LiveWallpaperMode.BOOK_HIGHLIGHT -> LiveWallpaperMode.BOOK_HIGHLIGHT
            LiveWallpaperMode.FOLLOW_PLAYER ->
                if (activePlayerStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT) {
                    LiveWallpaperMode.BOOK_HIGHLIGHT
                } else {
                    LiveWallpaperMode.TYPE_GARDEN
                }
        }
}

/**
 * Lightweight in-process singleton bridging background [MusicService] playback/lyrics state
 * and [OzoneLyricsWallpaperService] across lock-screen and home-screen sessions.
 */
object LyricsWallpaperBridge {
    private val lock = Any()
    private val activeEngineCount = AtomicInteger(0)

    private val _engineActiveFlow = MutableStateFlow(false)
    val engineActiveFlow: StateFlow<Boolean> = _engineActiveFlow.asStateFlow()

    private val _lockScreenActiveFlow = MutableStateFlow(false)
    val lockScreenActiveFlow: StateFlow<Boolean> = _lockScreenActiveFlow.asStateFlow()

    @Volatile
    var currentSnapshot: WallpaperPlaybackSnapshot = WallpaperPlaybackSnapshot()
        private set

    private val _snapshot = MutableStateFlow(WallpaperPlaybackSnapshot())
    val snapshot: StateFlow<WallpaperPlaybackSnapshot> = _snapshot.asStateFlow()

    fun onEngineCreated() {
        val count = activeEngineCount.incrementAndGet()
        if (count > 0) {
            _engineActiveFlow.value = true
        }
    }

    fun onEngineDestroyed() {
        val count = activeEngineCount.updateAndGet { prev -> (prev - 1).coerceAtLeast(0) }
        _engineActiveFlow.value = count > 0
    }

    fun isWallpaperEngineActive(): Boolean = activeEngineCount.get() > 0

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

    fun updatePreferences(
        activePlayerStyle: LyricsAnimationStyle,
        wallpaperMode: LiveWallpaperMode,
        safeZoneEnabled: Boolean,
        topInsetFraction: Float,
        bottomInsetFraction: Float,
        idleImageVersion: Long,
    ) {
        val safeTop = topInsetFraction.coerceIn(0.10f, 0.45f)
        val safeBottom = bottomInsetFraction.coerceIn(0.08f, 0.35f)
        synchronized(lock) {
            val prev = currentSnapshot
            if (
                prev.activePlayerStyle == activePlayerStyle &&
                prev.wallpaperMode == wallpaperMode &&
                prev.safeZoneEnabled == safeZoneEnabled &&
                prev.topInsetFraction == safeTop &&
                prev.bottomInsetFraction == safeBottom &&
                prev.idleImageVersion == idleImageVersion
            ) {
                return
            }
            val updated =
                prev.copy(
                    activePlayerStyle = activePlayerStyle,
                    wallpaperMode = wallpaperMode,
                    safeZoneEnabled = safeZoneEnabled,
                    topInsetFraction = safeTop,
                    bottomInsetFraction = safeBottom,
                    idleImageVersion = idleImageVersion,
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
