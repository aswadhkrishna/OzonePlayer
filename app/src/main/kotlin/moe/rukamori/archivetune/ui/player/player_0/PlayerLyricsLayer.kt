/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.db.entities.LyricsEntity
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.dualplay.DualPlaySheetTarget
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.player.lyrics_0.LyricsColumn
import moe.rukamori.archivetune.ui.player.lyrics_0.LyricsHeader
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.player.player_0.scoped.ActiveDragSheet
import moe.rukamori.archivetune.ui.player.player_0.scoped.SheetVerticalDragGestureHandler
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.utils.rememberEnumPreference

@Composable
internal fun PlayerLyricsLayer(
    state: PlayerUiState,
    lyricsFractionProvider: () -> Float,
    playbackProgress: StateFlow<Long>,
    onAction: (PlayerAction) -> Unit,
    onCloseLyricsClick: () -> Unit,
    onMoreLyricsClick: () -> Unit,
    onSearchLyricsClick: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekStarted: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandler: SheetVerticalDragGestureHandler? = null,
    playerOverride: Player? = null,
    mediaMetadataOverride: MediaMetadata? = null,
    lyricsOverride: Flow<LyricsEntity?>? = null,
    sheetTarget: DualPlaySheetTarget = DualPlaySheetTarget.PLAYER_A,
) {
    val haptics = rememberOzoneHaptics()

    // Same read as LyricsContentCard.kt:88 — Book Highlight and Type Garden
    // go full-bleed on the primary sheet (stage to the top edge, square
    // corners); every other style keeps the default rounded sheet under the
    // capsule header.
    val lyricsStyle by rememberEnumPreference(LyricsAnimationStyleKey, LyricsAnimationStyle.TYPE_GARDEN)
    val isFullBleedStyle =
        lyricsStyle == LyricsAnimationStyle.BOOK_HIGHLIGHT ||
            lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN ||
            lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN ||
            lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH ||
            lyricsStyle == LyricsAnimationStyle.CONSTELLATION ||
            lyricsStyle == LyricsAnimationStyle.KINETIC_3D ||
            lyricsStyle == LyricsAnimationStyle.POLARITY_CUT

    val lyricsListState = rememberLazyListState()
    val canDragLyrics by remember(lyricsListState) {
        derivedStateOf {
            lyricsFractionProvider() > 0.05f &&
                    lyricsListState.firstVisibleItemIndex == 0 &&
                    lyricsListState.firstVisibleItemScrollOffset == 0
        }
    }
    val lyricsNestedScrollConnection = remember(dragHandler) {
        dragHandler?.createNestedScrollConnection(
            canDragProvider = { canDragLyrics },
            targetSheet = ActiveDragSheet.LYRICS
        )
    }

    PlayerOverlaySheet(
        fractionProvider = lyricsFractionProvider,
        backgroundColor = Color.Transparent,
        modifier = modifier,
        cardShape =
            if (isFullBleedStyle) RectangleShape
            else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        fullBleedTop = isFullBleedStyle,
        showDragHandle = false,
        dragHandler = dragHandler,
        headerContent = {
            val isHeaderVisible by remember {
                derivedStateOf { lyricsFractionProvider() > 0.05f }
            }

            if (isHeaderVisible) {
                LyricsHeader(
                    state = state,
                    animateProgressProvider = lyricsFractionProvider,
                    onCloseClick = onCloseLyricsClick,
                    onMoreClick = {
                        haptics.click()
                        onMoreLyricsClick()
                    },
                    isVisible = true,
                    sheetTarget = sheetTarget,
                    mediaMetadataOverride = mediaMetadataOverride,
                    playerOverride = playerOverride,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (lyricsNestedScrollConnection != null) {
                        Modifier.nestedScroll(lyricsNestedScrollConnection)
                    } else {
                        Modifier
                    }
                )
        ) {
            LyricsColumn(
                state = state,
                animateProgressProvider = lyricsFractionProvider,
                playbackProgress = playbackProgress,
                onCloseClick = onCloseLyricsClick,
                onMoreClick = onMoreLyricsClick,
                onSearchClick = onSearchLyricsClick,
                lazyListState = lyricsListState,
                onAction = onAction,
                onLineClick = { timeMs -> onSeek(timeMs.toFloat()) },
                onSeek = onSeek,
                onSeekStarted = onSeekStarted,
                playerOverride = playerOverride,
                mediaMetadataOverride = mediaMetadataOverride,
                lyricsOverride = lyricsOverride,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
