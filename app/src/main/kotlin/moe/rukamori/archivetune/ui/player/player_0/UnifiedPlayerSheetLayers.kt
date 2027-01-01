/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.kyant.backdrop.Backdrop
import dev.chrisbanes.haze.HazeState
import moe.rukamori.archivetune.ui.component.backdropLiquidGlass
import moe.rukamori.archivetune.ui.component.clearLiquidGlassPill
import moe.rukamori.archivetune.ui.component.isBackdropGlassCapable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.constants.FloatingToolbarHorizontalPadding
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.extensions.toMediaMetadata
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.dualplay.DualPlayEngine
import moe.rukamori.archivetune.playback.dualplay.DualPlaySheetTarget
import moe.rukamori.archivetune.playback.dualplay.DualPlayState
import moe.rukamori.archivetune.ui.player.player_0.PlayerPaletteExtractor
import moe.rukamori.archivetune.ui.player.player_0.dualplay.rememberPaneSourceA
import moe.rukamori.archivetune.ui.player.player_0.dualplay.rememberPaneSourceB
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.constants.MiniPlayerHeight
import moe.rukamori.archivetune.ui.component.clearLiquidGlassPill
import moe.rukamori.archivetune.ui.component.backdropLiquidGlass
import moe.rukamori.archivetune.ui.player.player_0.dualplay.DualMiniPlayer
import moe.rukamori.archivetune.ui.player.player_0.MiniPlayerContentInternal
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.player.player_0.scoped.FullPlayerVisualState
import moe.rukamori.archivetune.ui.player.player_0.scoped.SheetVerticalDragGestureHandler
import moe.rukamori.archivetune.ui.player.player_0.sett.PlayerMenuScreen
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.state.QueueUiState
import moe.rukamori.archivetune.ui.state.UpdateState

@Composable
internal fun UnifiedPlayerSheetLayers(
    state: PlayerUiState,
    queueState: QueueUiState,
    updateState: UpdateState,
    miniHorizontalInset: Dp = FloatingToolbarHorizontalPadding,
    expansionFractionProvider: () -> Float,
    lyricsFractionProvider: () -> Float,
    queueFractionProvider: () -> Float,
    playbackProgress: StateFlow<Long>,
    fullPlayerVisualState: FullPlayerVisualState,
    onAction: (PlayerAction) -> Unit,
    onCloseLyricsClick: () -> Unit,
    onCloseQueueClick: () -> Unit = {},
    onMoreQueueClick: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onMoreLyricsClick: () -> Unit,
    onSearchLyricsClick: () -> Unit,
    onCollapseClick: () -> Unit,
    onExpandClick: () -> Unit,
    onSeek: (Float) -> Unit,
    onBackgroundStyleChanged: (Boolean) -> Unit,
    onImmersiveChanged: (Boolean) -> Unit,
    onOpenSettingsMenu: (PlayerMenuScreen) -> Unit,
    modifier: Modifier = Modifier,
    onSeekStarted: () -> Unit,
    dragHandler: SheetVerticalDragGestureHandler? = null,
    sheetTarget: DualPlaySheetTarget = DualPlaySheetTarget.PLAYER_A,
    onOpenQueueB: () -> Unit = {},
    onOpenLyricsA: () -> Unit = {},
    onOpenLyricsB: () -> Unit = {},
    onSearchForDeckB: () -> Unit = {},
    dualState: DualPlayState? = null,
    dualPlayEngine: DualPlayEngine? = null,
    hazeState: HazeState? = null,
    glassBackdrop: Backdrop? = null,
    blurNavBar: Boolean = true,
    pureBlack: Boolean = false,
    hideMiniPlayer: Boolean = false,
) {
    val density = LocalDensity.current.density
    val canvasState = rememberPlayerCanvasState(state.trackUrl, state.title, state.artist)

    val playerConnection = LocalPlayerConnection.current
    val effectiveEngine = dualPlayEngine ?: playerConnection?.dualPlayEngine
    val collectedDualState by (effectiveEngine?.state ?: flowOf(DualPlayState()))
        .collectAsState(effectiveEngine?.state?.value ?: DualPlayState())
    val effectiveDualState = dualState ?: collectedDualState
    val itemB = effectiveDualState.playerBMediaItem
    val metadataB = remember(itemB, effectiveDualState.playerBDuration) {
        itemB?.toMediaMetadata(effectiveDualState.playerBDuration)
    }
    val database = playerConnection?.service?.database
    val lyricsBFlow = remember(itemB?.mediaId) {
        if (itemB?.mediaId != null) database?.lyrics(itemB.mediaId) ?: flowOf(null) else flowOf(null)
    }

    LaunchedEffect(sheetTarget, itemB?.mediaId) {
        if (sheetTarget == DualPlaySheetTarget.PLAYER_B && itemB != null) {
            val meta = metadataB
            val s = playerConnection?.service
            if (meta != null && s != null) {
                val db = s.database
                if (db.lyrics(meta.id).first() == null) {
                    withContext(Dispatchers.IO) {
                        try {
                            val lyr = s.lyricsHelper.getLyrics(meta)
                            db.query {
                                insertLyricsIfAbsent(id = meta.id, lyrics = lyr)
                            }
                        } catch (_: Throwable) {}
                    }
                }
            }
        }
    }

    var vibrantColorB by remember { mutableIntStateOf(0xFF4DD0E1.toInt()) }
    var gradientColorB by remember { mutableIntStateOf(0xFF1E1E24.toInt()) }

    val paneSourceA = rememberPaneSourceA(
        state = state,
        queueState = queueState,
        playbackProgress = playbackProgress,
        mediaMetadata = playerConnection?.mediaMetadata?.value,
        onAction = onAction,
        onSeek = onSeek,
        onSeekStarted = onSeekStarted,
    )

    val paneSourceB = if (effectiveEngine != null && effectiveDualState.playerBMediaItem != null) {
        rememberPaneSourceB(
            baseState = state,
            dualState = effectiveDualState,
            engine = effectiveEngine,
            vibrantColorB = vibrantColorB,
            gradientColorB = gradientColorB,
            mediaMetadataB = metadataB,
            onOpenLyricsB = onOpenLyricsB,
            onOpenQueueB = onOpenQueueB,
        )
    } else {
        paneSourceA
    }

    if (itemB != null) {
        val targetCoverUrlB = paneSourceB.uiState.coverUrl.trim().takeIf(String::isNotBlank)
        key(itemB.mediaId) {
            PlayerPaletteExtractor(
                targetUrl = targetCoverUrlB,
                trackUrl = itemB.mediaId,
                onColorsExtracted = { vibrant, _, gradient ->
                    vibrantColorB = vibrant
                    gradientColorB = gradient
                }
            )
        }
    }

    val activePaneSource = if (sheetTarget == DualPlaySheetTarget.PLAYER_B) paneSourceB else paneSourceA

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = expansionFractionProvider().coerceIn(0f, 1f)
                }
        ) {
            PlayerBackgroundLayers(
                state = activePaneSource.uiState,
                canvasState = canvasState,
                expansionFractionProvider = expansionFractionProvider,
                lyricsFractionProvider = lyricsFractionProvider,
                queueFractionProvider = queueFractionProvider,
                onColorsExtracted = { vibrant, darkMuted, gradient ->
                    if (sheetTarget == DualPlaySheetTarget.PLAYER_B) {
                        vibrantColorB = vibrant
                        gradientColorB = gradient
                    } else {
                        onAction(PlayerAction.UpdateColors(vibrant, darkMuted, gradient))
                    }
                },
            )
        }

        val isMiniPlayerVisible by remember {
            derivedStateOf { expansionFractionProvider() < 0.05f }
        }

        val showMiniPlayer by remember(hideMiniPlayer) {
            derivedStateOf {
                val frac = expansionFractionProvider()
                !(hideMiniPlayer && frac < 0.02f) && frac < 1f
            }
        }

        if (showMiniPlayer) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MiniPlayerHeight)
                    .graphicsLayer {
                        val fraction = expansionFractionProvider()
                        alpha = (1f - (fraction / 0.3f)).coerceIn(0f, 1f)
                    }
                    .padding(horizontal = miniHorizontalInset)
            ) {
                val isDualMiniActive = effectiveDualState.enabled
                AnimatedContent(
                    targetState = isDualMiniActive,
                    modifier = Modifier.fillMaxWidth().height(MiniPlayerHeight),
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(250)) + scaleIn(initialScale = 0.96f, animationSpec = tween(250)))
                            .togetherWith(fadeOut(animationSpec = tween(200)) + scaleOut(targetScale = 0.96f, animationSpec = tween(200)))
                    },
                    label = "MiniPlayerSwitch",
                ) { dualActive ->
                    if (dualActive) {
                        DualMiniPlayer(
                            paneSourceA = paneSourceA,
                            paneSourceB = paneSourceB,
                            onExpandClick = onExpandClick,
                            expansionFractionProvider = expansionFractionProvider,
                            isVisible = isMiniPlayerVisible,
                            engine = effectiveEngine,
                            hazeState = hazeState,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(MiniPlayerHeight)
                        ) {
                            // Layer 1: Glass background pill (Kyant Backdrop on API 31+, Haze fallback otherwise)
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .then(
                                        if (glassBackdrop != null) {
                                            Modifier.backdropLiquidGlass(
                                                backdrop = glassBackdrop,
                                                shape = RoundedCornerShape(28.dp),
                                                isDark = pureBlack || isSystemInDarkTheme(),
                                                interactive = true,
                                                pressedScale = 1.04f,
                                            )
                                        } else {
                                            Modifier.clearLiquidGlassPill(
                                                shape = RoundedCornerShape(28.dp),
                                                hazeState = hazeState,
                                                pureBlack = pureBlack,
                                                showBorder = true,
                                                cornerRadiusDp = 28.dp,
                                            )
                                        }
                                    )
                            )

                            // Layer 2: Foreground content (album art, progress ring, title, artist, buttons) drawn on top
                            MiniPlayerContentInternal(
                                state = state,
                                expansionFractionProvider = expansionFractionProvider,
                                playbackProgress = playbackProgress,
                                onAction = onAction,
                                onMediaAreaClick = onExpandClick,
                                isVisible = isMiniPlayerVisible,
                            )
                        }
                    }
                }
            }
        }

            val isFullPlayerVisible by remember {
                derivedStateOf { expansionFractionProvider() > 0.05f }
            }

            if (isFullPlayerVisible) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val lyricsFraction = lyricsFractionProvider()
                            val expansionFraction = expansionFractionProvider()

                            alpha = expansionFraction.coerceIn(0f, 1f) *
                                    (1f - lyricsFraction.coerceIn(0f, 1f))

                            translationY = if (expansionFraction <= 0.005f) {
                                10000f
                            } else {
                                -(200f * density * lyricsFraction)
                            }
                        }
                ) {
                    FullPlayer(
                        state = state,
                        canvasState = canvasState,
                        playbackProgress = playbackProgress,
                        updateState = updateState,
                        slideOffset = expansionFractionProvider,
                        onCollapseClick = onCollapseClick,
                        onAction = onAction,
                        onSeek = onSeek,
                        onBackgroundStyleChanged = onBackgroundStyleChanged,
                        onOpenSettingsMenu = onOpenSettingsMenu,
                        onOpenQueue = onOpenQueue,
                        onSeekStarted = onSeekStarted,
                        lyricsFractionProvider = lyricsFractionProvider,
                        queueFractionProvider = queueFractionProvider,
                        isVisible = isFullPlayerVisible,
                        onOpenQueueB = onOpenQueueB,
                        onOpenLyricsA = onOpenLyricsA,
                        onOpenLyricsB = onOpenLyricsB,
                        onSearchForDeckB = onSearchForDeckB,
                    )
                }
            }

            val isLyricsMounted by remember {
                derivedStateOf { lyricsFractionProvider() > 0.001f }
            }

            if (isLyricsMounted) {
                PlayerLyricsLayer(
                    state = activePaneSource.uiState,
                    lyricsFractionProvider = lyricsFractionProvider,
                    playbackProgress = activePaneSource.positionFlow,
                    onAction = { action -> activePaneSource.onAction(action) },
                    onCloseLyricsClick = onCloseLyricsClick,
                    onMoreLyricsClick = onMoreLyricsClick,
                    onSearchLyricsClick = onSearchLyricsClick,
                    onSeek = { seekPos -> activePaneSource.onSeek(seekPos) },
                    onSeekStarted = onSeekStarted,
                    dragHandler = dragHandler,
                    playerOverride = if (sheetTarget == DualPlaySheetTarget.PLAYER_B) dualPlayEngine?.getPlayerB() else null,
                    mediaMetadataOverride = if (sheetTarget == DualPlaySheetTarget.PLAYER_B) metadataB else null,
                    lyricsOverride = if (sheetTarget == DualPlaySheetTarget.PLAYER_B) lyricsBFlow else null,
                    sheetTarget = sheetTarget,
                )
            }

            val isQueueMounted by remember {
                derivedStateOf { queueFractionProvider() > 0.001f }
            }

            if (isQueueMounted) {
                PlayerQueueLayer(
                    state = activePaneSource.uiState,
                    queueState = activePaneSource.queueState,
                    queueFractionProvider = queueFractionProvider,
                    onAction = { action -> activePaneSource.onAction(action) },
                    onCloseQueueClick = onCloseQueueClick,
                    onMoreQueueClick = onMoreQueueClick,
                    dragHandler = dragHandler,
                    sheetTarget = sheetTarget,
                )
            }
        }
    }
