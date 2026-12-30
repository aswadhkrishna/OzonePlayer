/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.constants.CoachTipKineticLyricsSeenKey
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.ui.screens.whatsnew.CoachTipId
import moe.rukamori.archivetune.ui.screens.whatsnew.ContextualCoachTip
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.db.entities.LyricsEntity
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.lyrics.LrcParser.isInstrumentalPlaceholderEntries
import moe.rukamori.archivetune.lyrics.LrcParser.isInstrumentalPlaceholderRaw
import moe.rukamori.archivetune.lyrics.LrcParser.isLineSyncedLrc
import moe.rukamori.archivetune.lyrics.LrcParser.isTtml
import moe.rukamori.archivetune.lyrics.LrcParser.parseLyrics
import moe.rukamori.archivetune.lyrics.LrcParser.parseTtml
import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.ui.component.shareLyricsAsText

@Composable
fun LyricsEnhanced(
    sliderPositionProvider: () -> Long?,
    lyricsSyncOffset: Int,
    modifier: Modifier = Modifier,
    textColorOverride: Color? = null,
    accentColorOverride: Color? = null,
    lyricsLineBlurOverride: Boolean? = null,
    isReadyToParse: Boolean = true,
    isLyricsVisible: Boolean = true,
    lazyListState: LazyListState? = null,
    playerOverride: Player? = null,
    mediaMetadataOverride: MediaMetadata? = null,
    lyricsOverride: Flow<LyricsEntity?>? = null,
    onRetryLyrics: (() -> Unit)? = null,
    cardCornerRadius: Dp = 0.dp,
    isInlineOverlay: Boolean = false,
    isLoadingLyrics: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val player = playerOverride ?: playerConnection.player
    val context = LocalContext.current
    val view = LocalView.current
    val animationsDisabled = LocalAnimationsDisabled.current

    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        isPlaying = player.isPlaying
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                    isPlaying = isPlayingNow
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
        }
    }

    val mainMetadata by playerConnection.mediaMetadata.collectAsState()
    val mediaMetadata = mediaMetadataOverride ?: mainMetadata
    val playbackParameters by playerConnection.playbackParameters.collectAsState()

    val styleState = rememberLyricsStyleState(
        textColorOverride = textColorOverride,
        lyricsLineBlurOverride = lyricsLineBlurOverride,
    )

    var showShareDialog by remember { mutableStateOf(false) }
    var shareDialogData by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var showShareImageDialog by remember { mutableStateOf(false) }

    val activeLyricsFlow = lyricsOverride ?: playerConnection.currentLyrics
    val currentLyrics by activeLyricsFlow.collectAsState(initial = null)
    val lyrics =
        remember(currentLyrics, mediaMetadata?.id) {
            currentLyrics
                ?.takeIf { lyricsEntity -> lyricsEntity.id == mediaMetadata?.id }
                ?.lyrics
                ?.let { raw -> if (isInstrumentalPlaceholderRaw(raw)) LYRICS_NOT_FOUND else raw }
        }
    val showTranslations =
        remember(currentLyrics?.source) {
            currentLyrics?.source == LyricsEntity.Source.AI_TRANSLATION.value
        }
    val lyricsSessionKey =
        remember(mediaMetadata?.id, lyrics) {
            mediaMetadata?.id.orEmpty() to lyrics
        }

    val isSynced = remember(lyrics) { lyrics != null && (isLineSyncedLrc(lyrics) || isTtml(lyrics)) }
    val isTtmlFormat = remember(lyrics) { lyrics != null && isTtml(lyrics) }

    val trackDurationMs = remember(mediaMetadata, player) {
        val metaDuration = (mediaMetadata?.duration ?: 0) * 1000L
        if (metaDuration > 0L) metaDuration else (player?.duration?.takeIf { it > 0L } ?: 0L)
    }

    val parsedLyricsState: Pair<String?, List<LyricsEntry>> by produceState(
        initialValue = null to emptyList(),
        key1 = lyrics,
        key2 = trackDurationMs,
    ) {
        val raw = lyrics
        if (raw == null || raw == LYRICS_NOT_FOUND) {
            value = raw to emptyList()
        } else {
            value =
                withContext(Dispatchers.Default) {
                    val parsed =
                        when {
                            isTtml(raw) -> parseTtml(raw, (trackDurationMs / 1000).toInt())
                            isLineSyncedLrc(raw) -> parseLyrics(raw, trackDurationMs)
                            else -> raw.lines().filter { it.isNotBlank() }.map { LyricsEntry(time = -1L, text = it.trim()) }
                        }
                    raw to (if (isInstrumentalPlaceholderEntries(parsed)) emptyList() else parsed)
                }
        }
    }
    val lyricsEntries = parsedLyricsState.second
    val isParsingLyrics = lyrics != null && lyrics != LYRICS_NOT_FOUND && parsedLyricsState.first != lyrics

    val isWordSynced = remember(lyricsEntries, isTtmlFormat) {
        isTtmlFormat || lyricsEntries.any { it.words != null }
    }

    var syncedLyrics by remember(lyricsSessionKey) { mutableStateOf(SyncedLyrics(emptyList())) }
    var syncedLyricsRenderVersion by remember(lyricsSessionKey) { mutableIntStateOf(0) }

    LaunchedEffect(lyricsEntries, isWordSynced) {
        syncedLyrics = if (lyricsEntries.isEmpty()) {
            SyncedLyrics(emptyList())
        } else {
            withContext(Dispatchers.Default) { buildSyncedLyrics(lyricsEntries, isWordSynced, emptyMap()) }
        }
    }

    LyricsRomanizationEffect(
        lyricsEntries = lyricsEntries,
        isTtmlFormat = isWordSynced,
        romanizationPreferences = styleState.romanizationPreferences,
        isReadyToParse = isReadyToParse,
        onEnrichedLyrics = { enriched ->
            syncedLyrics = enriched
            syncedLyricsRenderVersion += 1
        },
    )

    val defaultListState = key(lyricsSessionKey) { rememberLazyListState() }
    val listState = lazyListState ?: defaultListState

    val timingState =
        rememberLyricsTimingState(
            player = player,
            lyricsSessionKey = lyricsSessionKey,
            syncedLyrics = syncedLyrics,
            isTtmlFormat = isWordSynced,
            animationsDisabled = animationsDisabled,
            playbackSpeed = playbackParameters.speed,
            isReadyToParse = isReadyToParse,
            isLyricsVisible = isLyricsVisible,
            sliderPositionProvider = sliderPositionProvider,
            lyricsSyncOffset = lyricsSyncOffset,
            listState = listState,
            isSelectionModeActive = false,
        )

    val selectionState =
        rememberLyricsSelectionState(
            context = context,
            mediaMetadata = mediaMetadata,
            lyricsEntries = lyricsEntries,
            isSynced = isSynced,
            syncedLyrics = syncedLyrics,
            showTranslations = showTranslations,
            lyricsClick = styleState.lyricsClick,
            onSeekTo = timingState.seekTo,
            onShareLyrics = { data ->
                shareDialogData = data
                showShareDialog = true
            },
        )

    // Book Highlight, Z-Axis Tunnel, OLED Ambient Aura, Acid Pop Duotone,
    // Editorial Swiss and Type Garden do not use the list state, so focus
    // auto-scroll does not apply.
    if (styleState.lyricsStyle != LyricsAnimationStyle.BOOK_HIGHLIGHT &&
        styleState.lyricsStyle != LyricsAnimationStyle.Z_AXIS_TUNNEL &&
        styleState.lyricsStyle != LyricsAnimationStyle.OLED_AMBIENT_AURA &&
        styleState.lyricsStyle != LyricsAnimationStyle.ACID_POP_DUOTONE &&
        styleState.lyricsStyle != LyricsAnimationStyle.EDITORIAL_SWISS &&
        styleState.lyricsStyle != LyricsAnimationStyle.TYPE_GARDEN &&
        styleState.lyricsStyle != LyricsAnimationStyle.SAKURA_GARDEN &&
        styleState.lyricsStyle != LyricsAnimationStyle.SONIC_GLITCH &&
        styleState.lyricsStyle != LyricsAnimationStyle.CONSTELLATION &&
        styleState.lyricsStyle != LyricsAnimationStyle.KINETIC_3D &&
        styleState.lyricsStyle != LyricsAnimationStyle.POLARITY_CUT
    ) {
        LyricsFocusAutoScrollEffect(
            listState = listState,
            syncedLyrics = syncedLyrics,
            lyricsSessionKey = lyricsSessionKey,
            isSynced = isSynced,
            isTtmlFormat = isWordSynced,
            isReadyToParse = isReadyToParse,
            isLyricsVisible = isLyricsVisible,
            isManualScrolling = timingState.isManualScrolling,
            isSelectionModeActive = selectionState.isSelectionModeActive,
            lineFocusPosition = timingState.lineFocusPosition,
        )
    }

    val shouldKeepScreenOn = isLyricsVisible && isPlaying
    DisposableEffect(view, shouldKeepScreenOn) {
        val previousKeepScreenOn = view.keepScreenOn
        if (shouldKeepScreenOn) {
            view.keepScreenOn = true
        }
        onDispose {
            view.keepScreenOn = previousKeepScreenOn
        }
    }

    val (coachTipKineticLyricsSeen, setCoachTipKineticLyricsSeen) =
        rememberPreference(CoachTipKineticLyricsSeenKey, defaultValue = false)

    Box(modifier = modifier) {
        LyricsDisplayView(
            lyrics = lyrics,
            isSynced = isSynced,
            syncedLyrics = syncedLyrics,
            plainLyrics = selectionState.plainLyrics,
            listState = listState,
            selectedLineKeySet = selectionState.selectedLineKeySet,
            textColor = styleState.textColor,
            normalTextStyle = styleState.normalTextStyle,
            accompanimentTextStyle = styleState.accompanimentTextStyle,
            phoneticTextStyle = styleState.phoneticTextStyle,
            lyricsLineBlur = styleState.lyricsLineBlur,
            isReadyToParse = isReadyToParse,
            showTranslations = showTranslations,
            romanizationPreferences = styleState.romanizationPreferences,
            lyricsSessionKey = lyricsSessionKey,
            syncedLyricsRenderVersion = syncedLyricsRenderVersion,
            lyricsTextSize = styleState.lyricsTextSize,
            lyricsLineSpacing = styleState.lyricsLineSpacing,
            lyricsStyle = styleState.lyricsStyle,
            timingState = timingState,
            onPlainLineClicked = selectionState.onPlainLineClicked,
            onPlainLinePressed = selectionState.onPlainLinePressed,
            onKaraokeLineClicked = selectionState.onKaraokeLineClicked,
            onKaraokeLinePressed = selectionState.onKaraokeLinePressed,
            modifier = Modifier.fillMaxSize(),
            songTitle = mediaMetadata?.title.orEmpty(),
            songArtist = mediaMetadata?.artists?.joinToString(", ") { it.name }.orEmpty(),
            artworkUrl = mediaMetadata?.thumbnailUrl,
            onRetry = onRetryLyrics,
            cardCornerRadius = cardCornerRadius,
            isPlaying = isPlaying,
            accentColorOverride = accentColorOverride,
            isInlineOverlay = isInlineOverlay,
            isLoadingLyrics = isLoadingLyrics || isParsingLyrics,
        )

        ContextualCoachTip(
            tipId = CoachTipId.KINETIC_LYRICS,
            message = "Tip · Tap styles to switch between Classic & 9 Kinetic lyrics",
            visible = isLyricsVisible && !isInlineOverlay && lyricsEntries.isNotEmpty() && !coachTipKineticLyricsSeen,
            onDismiss = { setCoachTipKineticLyricsSeen(true) },
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp, start = 16.dp, end = 16.dp),
        )
    }

    if (selectionState.isSelectionModeActive && selectionState.selectionLines.isNotEmpty()) {
        LyricsSelectionBottomSheet(
            lines = selectionState.selectionLines,
            selectedLineKeys = selectionState.selectedLineKeySet,
            onToggleLine = selectionState.toggleSelectedLine,
            onDismissRequest = selectionState.dismissSelection,
            onShareSelected = selectionState.shareSelectedLyrics,
        )
    }

    LyricsShareChoiceDialog(
        showShareDialog = showShareDialog,
        onDismissShareDialog = { showShareDialog = false },
        showShareImageDialog = showShareImageDialog,
        onDismissShareImageDialog = { showShareImageDialog = false },
        shareDialogData = shareDialogData,
        mediaMetadata = mediaMetadata,
        onShareText = { payload ->
            shareLyricsAsText(
                context = context,
                payload = payload,
                songId = mediaMetadata?.id,
            )
        },
        onOpenShareImage = { data ->
            shareDialogData = data
            showShareImageDialog = true
        },
    )
}
