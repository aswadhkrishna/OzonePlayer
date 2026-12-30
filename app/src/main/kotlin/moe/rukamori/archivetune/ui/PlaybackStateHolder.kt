package moe.rukamori.archivetune.ui

import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.db.entities.codecLabel
import moe.rukamori.archivetune.db.entities.formattedBitrate
import moe.rukamori.archivetune.db.entities.formattedQuality
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.covers.UltraHdArtworkRepository
import moe.rukamori.archivetune.playback.smart.TrackAnalyzer
import moe.rukamori.archivetune.ui.player.findCause
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.utils.YTPlayerUtils

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStateHolder(
    private val coroutineScope: CoroutineScope,
    private val connectionFlow: StateFlow<PlayerConnection?>,
    private val playerConnectionProvider: () -> PlayerConnection?,
    private val audioPlayerProvider: () -> Player?,
    private val uiStateProvider: () -> PlayerUiState,
    private val updateUiState: ((PlayerUiState) -> PlayerUiState) -> Unit,
    private val onResetLyrics: () -> Unit,
    private val onManageTicker: (Boolean) -> Unit,
    private val onFetchLyrics: () -> Unit = {},
) {
    private val sleepTimer get() = playerConnectionProvider()?.service?.sleepTimer

    init {
        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { it.error }
                .collect { error ->
                    if (moe.rukamori.archivetune.BuildConfig.DEBUG && error != null) {
                        val hasLogin = error.findCause<YTPlayerUtils.LoginRequiredForPlaybackException>() != null ||
                            error.findCause<YTPlayerUtils.InvalidPlaybackLoginContextException>() != null
                        if (hasLogin) {
                            moe.rukamori.archivetune.playback.PlaybackTiming.log(
                                "LOGIN_REQUIRED_UI_DELIVERED",
                                mediaId = uiStateProvider().trackUrl,
                                extra = "code=${error.errorCode}",
                            )
                        }
                    }
                    updateUiState { it.copy(playbackError = error) }
                }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { it.service.sleepTimer.remainingSeconds }
                .collect { seconds ->
                    updateUiState {
                        it.copy(sleepTimerRemainingSeconds = if (seconds > 0L) seconds.toInt() else null)
                    }
                }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { connection -> connection.mediaMetadata }
                .collect { metadata ->
                    if (metadata == null) {
                        val oldId = uiStateProvider().trackUrl
                        if (oldId.isNotEmpty()) {
                            onResetLyrics()
                        }
                        updateUiState {
                            it.copy(
                                trackUrl = "",
                                title = "",
                                artist = "",
                                album = null,
                                coverUrl = "",
                                isPlaying = false,
                                trackAnalysis = null,
                            )
                        }
                        return@collect
                    }
                    val title = metadata.title
                    val artist = metadata.artists.joinToString { it.name }
                    val album = metadata.album?.title?.trim()?.takeIf(String::isNotBlank)

                    val resolvedDuration = if (metadata.duration > 0) {
                        metadata.duration * 1000L
                    } else {
                        audioPlayerProvider()?.duration?.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                    }

                    val incomingCoverUrl = metadata.thumbnailUrl?.trim()?.takeIf(String::isNotBlank)
                    val cachedHdCoverUrl =
                        if (title.isNotBlank() && artist.isNotBlank()) {
                            UltraHdArtworkRepository.getCachedHdCover(
                                rawTitle = title,
                                rawArtist = artist,
                                rawAlbum = album,
                            )
                        } else {
                            null
                        }

                    if (title.isNotBlank() && artist.isNotBlank() && cachedHdCoverUrl == null) {
                        UltraHdArtworkRepository.resolveUltraHdArtwork(
                            rawTitle = title,
                            rawArtist = artist,
                            rawAlbum = album,
                            durationMs = resolvedDuration,
                        )
                    }

                    val oldId = uiStateProvider().trackUrl
                    val newId = metadata.id
                    val trackChanged = oldId != newId
                    val shouldAutoFetchLyrics =
                        trackChanged && (uiStateProvider().isLyricsVisible || uiStateProvider().isLyricsOverArtwork)
                    if (trackChanged && !shouldAutoFetchLyrics) {
                        onResetLyrics()
                    }

                    updateUiState { currentUi ->
                        val resolvedCoverUrl = cachedHdCoverUrl
                            ?: incomingCoverUrl
                            ?: currentUi.coverUrl.takeIf { oldId == newId && it.isNotBlank() }
                            ?: ""
                        if (shouldAutoFetchLyrics) {
                            currentUi.copy(
                                title = title,
                                artist = artist,
                                album = album,
                                trackUrl = metadata.id,
                                durationMs = resolvedDuration,
                                coverUrl = resolvedCoverUrl,
                                trackAnalysis = TrackAnalyzer.getCached(metadata.id),
                                lyricsList = emptyList(),
                                isSynced = false,
                                currentLineIndex = -1,
                                lyricsError = null,
                                isLoadingLyrics = true,
                            )
                        } else {
                            currentUi.copy(
                                title = title,
                                artist = artist,
                                album = album,
                                trackUrl = metadata.id,
                                durationMs = resolvedDuration,
                                coverUrl = resolvedCoverUrl,
                                trackAnalysis = TrackAnalyzer.getCached(metadata.id),
                            )
                        }
                    }

                    if (shouldAutoFetchLyrics) {
                        onFetchLyrics()
                    }
                }
        }

        coroutineScope.launch {
            UltraHdArtworkRepository.coversFlow.collect { coversMap ->
                if (coversMap.isEmpty()) return@collect
                updateUiState { currentUi ->
                    if (currentUi.title.isBlank() || currentUi.artist.isBlank()) {
                        return@updateUiState currentUi
                    }
                    val normalizedAlbum = currentUi.album?.trim()?.takeIf(String::isNotBlank)
                    val key = UltraHdArtworkRepository.makeSongKey(
                        rawTitle = currentUi.title,
                        rawArtist = currentUi.artist,
                        rawAlbum = normalizedAlbum,
                    )
                    val hdUrl = coversMap[key]?.takeIf(String::isNotBlank) ?: return@updateUiState currentUi
                    if (currentUi.coverUrl == hdUrl) currentUi else currentUi.copy(coverUrl = hdUrl)
                }
            }
        }

        coroutineScope.launch {
            TrackAnalyzer.analysisEvents.collect { (mediaId, analysis) ->
                updateUiState { current ->
                    if (current.trackUrl == mediaId) {
                        current.copy(trackAnalysis = analysis)
                    } else {
                        current
                    }
                }
            }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { it.playbackState }
                .collect { playbackState ->
                    val realDuration = audioPlayerProvider()?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }
                    updateUiState { current ->
                        current.copy(
                            isLoading = playbackState == Player.STATE_BUFFERING,
                            isReady = playbackState == Player.STATE_READY,
                            durationMs = if (realDuration != null && current.durationMs <= 0L) realDuration else current.durationMs,
                        )
                    }
                }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { connection ->
                    combine(connection.mediaMetadata, connection.currentSong) { metadata, song ->
                        if (metadata == null) return@combine false
                        if (song != null) return@combine song.song.liked
                        val cleanSpotifyId = (metadata.spotifyTrackId ?: metadata.id)
                            .removePrefix("spotify:track:")
                            .removePrefix("spotify:")
                            .takeIf { it.isNotBlank() }
                        connection.service.database.getSongByMetadata(
                            songId = metadata.id,
                            spotifyId = cleanSpotifyId,
                            isrc = metadata.isrc?.takeIf { it.isNotBlank() },
                        )?.song?.liked == true
                    }
                }
                .collect { isLiked ->
                    updateUiState { currentUi ->
                        currentUi.copy(isLiked = isLiked)
                    }
                }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { connection -> connection.isPlaying }
                .collect { playing ->
                    updateUiState { it.copy(isPlaying = playing) }
                    onManageTicker(playing)
                }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { connection ->
                    combine(
                        connection.currentFormat,
                        connection.audioFormat,
                        connection.measuredBitrateKbps,
                    ) { dbFormat, liveFormat, measuredBitrate ->
                        when {
                            !liveFormat.isNullOrBlank() && liveFormat != "UNKNOWN" -> liveFormat
                            dbFormat != null -> {
                                val isLossless = dbFormat.codecLabel() == "FLAC" || dbFormat.codecLabel() == "ALAC"
                                val codec = dbFormat.codecLabel()
                                if (isLossless) {
                                    val quality = dbFormat.formattedQuality()
                                    if (quality.isNotBlank() && quality != "Unknown") "$codec | $quality" else codec
                                } else {
                                    if (measuredBitrate != null && measuredBitrate > 0) {
                                        "$codec | ~$measuredBitrate kbps"
                                    } else {
                                        codec
                                    }
                                }
                            }
                            else -> ""
                        }
                    }
                }
                .collect { format ->
                    updateUiState { it.copy(codecInfo = format) }
                }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { it.shuffleModeEnabled }
                .collect { enabled ->
                    updateUiState { it.copy(shuffleState = if (enabled) "on" else "off") }
                }
        }

        coroutineScope.launch {
            connectionFlow
                .filterNotNull()
                .flatMapLatest { it.repeatMode }
                .collect { mode ->
                    val state = when (mode) {
                        Player.REPEAT_MODE_OFF -> "off"
                        Player.REPEAT_MODE_ONE -> "one"
                        Player.REPEAT_MODE_ALL -> "all"
                        else -> "off"
                    }
                    updateUiState { it.copy(repeatState = state) }
                }
        }
    }

    fun togglePlayPause() {
        val player = audioPlayerProvider() ?: return
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
        } else if (player.playbackState == Player.STATE_BUFFERING) {
            if (player.playWhenReady) {
                player.pause()
            } else {
                playerConnectionProvider()?.service?.forceRevivePlayback()
            }
            return
        }
        if (player.playWhenReady) player.pause() else player.play()
    }

    fun playNext() {
        playerConnectionProvider()?.seekToNext()
    }

    fun playPrevious() {
        playerConnectionProvider()?.seekToPrevious()
    }

    fun toggleShuffle() {
        val player = audioPlayerProvider() ?: return
        player.shuffleModeEnabled = !player.shuffleModeEnabled
    }

    fun toggleRepeat() {
        val player = audioPlayerProvider() ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun toggleLike() {
        playerConnectionProvider()?.toggleLike()
    }

    fun adjustSleepTimer(minutes: Int) {
        val timer = sleepTimer ?: return
        val currentSeconds = timer.remainingSeconds.value
        val newMinutes = (currentSeconds / 60) + minutes
        if (newMinutes > 0) {
            timer.start(newMinutes.toInt())
        } else {
            timer.stop()
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimer?.start(minutes)
    }

    fun stopSleepTimer() {
        sleepTimer?.stop()
    }
}
