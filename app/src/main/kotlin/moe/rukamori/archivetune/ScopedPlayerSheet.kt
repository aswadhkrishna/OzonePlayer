package moe.rukamori.archivetune

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.kyant.backdrop.Backdrop
import dev.chrisbanes.haze.HazeState
import moe.rukamori.archivetune.constants.FloatingToolbarBottomPadding
import moe.rukamori.archivetune.constants.FloatingToolbarHeight
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.ui.PlayerViewModel
import moe.rukamori.archivetune.ui.player.player_0.UnifiedPlayerSheetV2
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.screens.Screens

@Composable
internal fun ScopedPlayerSheet(
    playerViewModel: PlayerViewModel,
    playerConnection: PlayerConnection?,
    navController: NavController,
    bottomNavigationBarHeight: Dp,
    navVisibleHeight: Dp = FloatingToolbarHeight,
    floatingToolbarBottomPadding: Dp = FloatingToolbarBottomPadding,
    hazeState: HazeState?,
    glassBackdrop: Backdrop? = null,
    blurNavBar: Boolean = true,
    pureBlack: Boolean,
    blurRadius: Float,
    useRail: Boolean = false,
    hideMiniPlayer: Boolean = false,
    dropState: MiniPlayerDropState = MiniPlayerDropState.Default,
    onExpansionFractionChanged: (Float) -> Unit,
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val queueState by playerViewModel.queueState.collectAsStateWithLifecycle()
    UnifiedPlayerSheetV2(
        state = uiState,
        queueState = queueState,
        playbackProgress = playerViewModel.playbackProgress,
        onAction = { action ->
            when (action) {
                is PlayerAction.StartRadio -> {
                    playerConnection?.startRadioSeamlessly()
                }
                is PlayerAction.OpenArtist -> {
                    playerConnection?.service?.currentMediaMetadata?.value?.artists?.firstOrNull()?.id?.let { artistId ->
                        playerViewModel.requestSheetCollapse()
                        navController.navigate("artist/$artistId")
                    }
                }
                is PlayerAction.OpenAlbum -> {
                    playerConnection?.service?.currentMediaMetadata?.value?.album?.id?.let { albumId ->
                        playerViewModel.requestSheetCollapse()
                        navController.navigate("album/$albumId")
                    }
                }
                else -> playerViewModel.handleAction(action)
            }
        },
        onLyricsClick = { playerViewModel.setLyricsVisible(true) },
        onCloseLyricsClick = { playerViewModel.setLyricsVisible(false) },
        onOpenQueue = { playerViewModel.setQueueVisible(true) },
        onCloseQueueClick = { playerViewModel.setQueueVisible(false) },
        onSearchLyricsClick = { playerViewModel.fetchLyrics() },
        onSeek = { position -> playerViewModel.seekTo(position.toLong()) },
        onSeekStarted = { playerViewModel.onSeekStarted() },
        onBackgroundStyleChanged = { playerViewModel.setBlurBackgroundEnabled(it) },
        onImmersiveChanged = { playerViewModel.setImmersiveEnabled(it) },

        bottomBarHeight = bottomNavigationBarHeight,
        navVisibleHeight = navVisibleHeight,
        floatingToolbarBottomPadding = floatingToolbarBottomPadding,
        useRail = useRail,
        onSearchForDeckB = {
            playerViewModel.requestSheetCollapse()
            navController.navigate(Screens.Search.route) {
                launchSingleTop = true
            }
        },
        hazeState = hazeState,
        glassBackdrop = glassBackdrop,
        blurNavBar = blurNavBar,
        pureBlack = pureBlack,
        blurRadius = blurRadius,
        hideMiniPlayer = hideMiniPlayer,
        dropState = dropState,
        onExpansionFractionChanged = onExpansionFractionChanged,
    )
}
