/*
 * Ozone Player (2026) | Dual Play Split View
 * GNU General Public License v3.0
 */
package moe.rukamori.archivetune.ui.player.player_0.dualplay

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.CoachTipDualPlaySeenKey
import moe.rukamori.archivetune.constants.DoubleTapSeekStepKey
import moe.rukamori.archivetune.ui.screens.whatsnew.CoachTipId
import moe.rukamori.archivetune.ui.screens.whatsnew.ContextualCoachTip
import moe.rukamori.archivetune.constants.DoubleTapToSeekKey
import moe.rukamori.archivetune.constants.SpeedDialSongIdsKey
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.extensions.toMediaMetadata
import moe.rukamori.archivetune.playback.dualplay.DualPlaySheetTarget
import moe.rukamori.archivetune.playback.dualplay.DualPlayState
import moe.rukamori.archivetune.playback.dualplay.DualPlayUiRules
import moe.rukamori.archivetune.playback.dualplay.EarSelection
import moe.rukamori.archivetune.ui.haptics.LocalOzoneHaptics
import moe.rukamori.archivetune.ui.menu.AddToPlaylistDialog
import moe.rukamori.archivetune.ui.menu.EqualizerDialog
import moe.rukamori.archivetune.ui.menu.TempoPitchDialog
import moe.rukamori.archivetune.ui.player.player_0.AddictiveHeartButton
import moe.rukamori.archivetune.ui.player.player_0.DoubleTapSeekOverlay
import moe.rukamori.archivetune.ui.player.player_0.PlayerBackgroundLayers
import moe.rukamori.archivetune.ui.player.player_0.PlayerControls
import moe.rukamori.archivetune.ui.player.player_0.PlayerPaletteExtractor
import moe.rukamori.archivetune.ui.player.player_0.WaterRippleState
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerBottomBar
import moe.rukamori.archivetune.ui.player.player_0.sett.CompactMenuRow
import moe.rukamori.archivetune.ui.player.player_0.sett.DownloadMenuContent
import moe.rukamori.archivetune.ui.player.player_0.sett.PlayerMenuScreen
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.state.QueueUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.utils.ShowMediaInfo
import moe.rukamori.archivetune.ui.utils.bounceClick
import moe.rukamori.archivetune.utils.SpeedDialPin
import moe.rukamori.archivetune.utils.SpeedDialPinType
import moe.rukamori.archivetune.utils.parseSpeedDialPins
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.utils.serializeSpeedDialPins
import moe.rukamori.archivetune.utils.toggleSpeedDialPin
import kotlin.math.abs
import kotlin.math.roundToInt

private val zeroWidthRegex = Regex("[\\u200B-\\u200D\\uFEFF\\u2060\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
private val SheetSurfaceColor = Color(0xFF17171D)
private val SheetScrimColor =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Color.Black.copy(alpha = 0.58f)
    else Color.Black.copy(alpha = 0.78f)
private val DeckNeutralPlaceholder = Color(0xFF1A1A22)
private val WarmIvoryInk = Color(0xFFF5F1E8)
private const val INLINE_VOLUME_AUTO_COLLAPSE_MS = 4_000L

private fun sanitizeTrackTitle(title: String): String {
    return title.replace(zeroWidthRegex, "").trim()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DualPlaySplitView(
    state: PlayerUiState,
    playbackProgress: StateFlow<Long>,
    onAction: (PlayerAction) -> Unit,
    onSeekA: (Float) -> Unit,
    onCollapseClick: () -> Unit = {},
    onOpenSettingsMenu: (PlayerMenuScreen) -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onOpenQueueB: () -> Unit = {},
    onOpenLyricsA: () -> Unit = {},
    onOpenLyricsB: () -> Unit = {},
    onSearchForDeckB: () -> Unit = {},
    lyricsFractionProvider: () -> Float = { 0f },
    queueFractionProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val haptics = LocalOzoneHaptics.current
    val playerConnection = LocalPlayerConnection.current
    val engine = playerConnection?.dualPlayEngine ?: return

    val dualState by engine.state.collectAsState(DualPlayState())
    val itemB = dualState.playerBMediaItem
    val hasSongB = itemB != null
    val rawTitleB = itemB?.mediaMetadata?.title?.toString().orEmpty()
    val titleB = remember(rawTitleB) { sanitizeTrackTitle(rawTitleB) }
    val artistB = itemB?.mediaMetadata?.artist?.toString().orEmpty()
    val artworkUriB = itemB?.mediaMetadata?.artworkUri?.toString()
    val titleA = remember(state.title) { sanitizeTrackTitle(state.title) }

    var vibrantColorB by remember { mutableIntStateOf(0xFF4DD0E1.toInt()) }
    var gradientColorB by remember { mutableIntStateOf(0xFF1A1C24.toInt()) }
    var showPickFromQueueSheet by remember { mutableStateOf(false) }
    var isDeckAOptionsOpen by remember { mutableStateOf(false) }
    var isDeckBOptionsOpen by remember { mutableStateOf(false) }
    var swapIconRotationTarget by remember { mutableFloatStateOf(0f) }
    val swapIconRotation by animateFloatAsState(
        targetValue = swapIconRotationTarget,
        animationSpec = spring(
            dampingRatio = 0.68f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "SwapHandleSpin",
    )
    val hapticFeedback = LocalHapticFeedback.current

    key(itemB?.mediaId ?: artworkUriB) {
        if (hasSongB) {
            PlayerPaletteExtractor(
                targetUrl = artworkUriB,
                trackUrl = itemB?.mediaId ?: "playerB",
                onColorsExtracted = { vibrant, _, gradient ->
                    vibrantColorB = vibrant
                    gradientColorB = gradient
                },
            )
        }
    }

    val stateA = remember(state, titleA) {
        state.copy(
            title = titleA,
            isImmersiveEnabled = true,
            isLyricsVisible = false,
            isLyricsOverArtwork = false,
            isQueueVisible = false,
        )
    }

    val stateB = remember(
        itemB,
        titleB,
        artistB,
        artworkUriB,
        vibrantColorB,
        gradientColorB,
        dualState.playerBIsPlaying,
        dualState.playerBDuration,
        dualState.playerBIsLiked,
        state.isBlurBackgroundEnabled,
        state.isAlbumCoverGlowEnabled,
    ) {
        state.copy(
            trackUrl = itemB?.mediaId ?: "",
            title = titleB,
            artist = artistB,
            coverUrl = artworkUriB.orEmpty(),
            isPlaying = dualState.playerBIsPlaying,
            durationMs = dualState.playerBDuration,
            isLiked = dualState.playerBIsLiked,
            vibrantColor = vibrantColorB,
            gradientColor = gradientColorB,
            isImmersiveEnabled = true,
            isLyricsVisible = false,
            isLyricsOverArtwork = false,
            isQueueVisible = false,
        )
    }

    val metadataA = playerConnection.mediaMetadata.collectAsStateWithLifecycle().value
    val paneSourceA = rememberPaneSourceA(
        state = stateA,
        queueState = QueueUiState(),
        playbackProgress = playbackProgress,
        mediaMetadata = metadataA,
        onAction = onAction,
        onSeek = onSeekA,
    )

    val metadataB = remember(itemB, dualState.playerBDuration) {
        itemB?.toMediaMetadata(dualState.playerBDuration)
    }

    val context = LocalContext.current
    val paneSourceB = rememberPaneSourceB(
        baseState = stateB,
        dualState = dualState,
        engine = engine,
        vibrantColorB = vibrantColorB,
        gradientColorB = gradientColorB,
        mediaMetadataB = metadataB,
        onOpenLyricsB = onOpenLyricsB,
        onOpenQueueB = onOpenQueueB,
        onShareTrack = { url ->
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, url)
                type = "text/plain"
            }
            context.startActivity(
                Intent.createChooser(sendIntent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        },
        onNavigate = { _ ->
            onCollapseClick()
        },
    )

    val coroutineScope = rememberCoroutineScope()
    val fontFamily = LocalArchiveTuneFontFamily.current
    val (coachTipDualPlaySeen, setCoachTipDualPlaySeen) =
        rememberPreference(CoachTipDualPlaySeenKey, defaultValue = false)

    val dividerFractionAnim = remember { Animatable(0.50f) }
    var controlsHeightPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val totalHeightDp = with(density) { totalHeightPx.toDp() }

        val minPaneHeightPx = maxOf(controlsHeightPx.toFloat(), with(density) { 260.dp.toPx() })
        val minFraction = (minPaneHeightPx / totalHeightPx).coerceIn(0.24f, 0.45f)
        val maxFraction = 1f - minFraction

        val snapTargets = remember(minFraction, maxFraction) {
            floatArrayOf(
                0.35f.coerceIn(minFraction, maxFraction),
                0.50f,
                0.65f.coerceIn(minFraction, maxFraction),
            )
        }

        val currentFraction = dividerFractionAnim.value.coerceIn(minFraction, maxFraction)
        val topPaneHeightDp = totalHeightDp * currentFraction
        val bottomPaneHeightDp = totalHeightDp * (1f - currentFraction)
        val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        val lFraction = lyricsFractionProvider().coerceIn(0f, 1f)
        val qFraction = queueFractionProvider().coerceIn(0f, 1f)
        val lyricsForegroundAlpha = (1f - lFraction).coerceIn(0f, 1f)
        val bottomPaneQueueAlpha = (1f - (qFraction / 0.35f)).coerceIn(0f, 1f)
        val topPaneQueueAlpha = if (qFraction <= 0.45f) 1f else (1f - (qFraction - 0.45f) / 0.13f).coerceIn(0f, 1f)

        val topForegroundAlpha = minOf(lyricsForegroundAlpha, topPaneQueueAlpha)
        val bottomForegroundAlpha = minOf(lyricsForegroundAlpha, bottomPaneQueueAlpha)
        val dividerAlpha = minOf(lyricsForegroundAlpha, (1f - (qFraction / 0.25f)).coerceIn(0f, 1f))
        val isAnySheetOpen = isDeckAOptionsOpen || isDeckBOptionsOpen || showPickFromQueueSheet || qFraction > 0.05f
        val visualModeDual = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
        val canUseDualLiveBlur =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                visualModeDual == moe.rukamori.archivetune.VisualPerformanceMode.FULL
        val backdropBlurDp by animateDpAsState(
            targetValue = if (isAnySheetOpen && canUseDualLiveBlur) 18.dp else 0.dp,
            animationSpec = tween(durationMillis = if (visualModeDual == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION) 0 else if (visualModeDual == moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE) 140 else 220),
            label = "DualPlaySheetBackdropBlur",
        )
        val backdropBlurModifier = if (canUseDualLiveBlur && backdropBlurDp > 0.dp) {
            Modifier.blur(backdropBlurDp)
        } else {
            Modifier
        }

        Column(modifier = Modifier.fillMaxSize().then(backdropBlurModifier)) {
            // ── TOP PANE: Deck A ──────────────────────────────────────────────
            ImmersiveNowPlayingPane(
                paneHeightDp = topPaneHeightDp,
                paneSource = paneSourceA,
                paneState = stateA,
                artworkCacheKey = "dual_bg_a_${stateA.trackUrl}",
                title = titleA,
                artist = state.artist,
                isPlaying = state.isPlaying,
                positionFlow = playbackProgress,
                durationMs = state.durationMs,
                currentEar = dualState.earSelectionA,
                disabledEar = dualState.earSelectionB,
                onEarSelected = { engine.setEarA(it) },
                isLikeEnabled = true,
                onAction = { action ->
                    if (action is PlayerAction.Lyrics) onOpenLyricsA() else onAction(action)
                },
                onSeek = { onSeekA(it.toFloat()) },
                onPlayPause = { onAction(PlayerAction.PlayPause) },
                onPrev = { onAction(PlayerAction.Previous) },
                onNext = { onAction(PlayerAction.Next) },
                isNextEnabled = true,
                isPrevEnabled = true,
                shuffleContent = null,
                repeatContent = null,
                isBottomBarEnabled = true,
                onOpenQueue = onOpenQueue,
                isTopPane = true,
                onCollapseClick = onCollapseClick,
                volume = dualState.volumeA,
                onVolumeChange = { engine.setVolumeA(it) },
                onSwapEars = {
                    swapIconRotationTarget += 180f
                    engine.swapEars()
                },
                onDisableDualPlay = { engine.disable() },
                earAForTopBar = dualState.earSelectionA,
                earBForTopBar = dualState.earSelectionB,
                bottomGapDp = 14.dp,
                onControlsHeightMeasured = { if (it > controlsHeightPx) controlsHeightPx = it },
                controlsHeightPx = controlsHeightPx,
                foregroundAlphaProvider = { topForegroundAlpha },
                onOptionsSheetVisibilityChanged = { visible -> isDeckAOptionsOpen = visible },
            )

            // ── BOTTOM PANE: Deck B (or Empty Onboarding State) ───────────────
            if (hasSongB) {
                val isRepeatOneB = dualState.playerBRepeatMode == Player.REPEAT_MODE_ONE
                val isRepeatAllB = dualState.playerBRepeatMode == Player.REPEAT_MODE_ALL
                val repeatIconB = when {
                    isRepeatOneB -> R.drawable.ic_repeat_one
                    isRepeatAllB -> R.drawable.ic_repeat_on
                    else -> R.drawable.ic_repeat
                }
                val repeatTintB = if (isRepeatOneB || isRepeatAllB) Color(vibrantColorB) else Color.White.copy(alpha = 0.5f)
                val hasNextItemB = dualState.playerBQueueWindows.size > 1 || (engine.getPlayerB()?.hasNextMediaItem() == true)

                ImmersiveNowPlayingPane(
                    paneHeightDp = bottomPaneHeightDp,
                    paneSource = paneSourceB,
                    paneState = stateB,
                    artworkCacheKey = "dual_bg_b_${stateB.trackUrl}",
                    title = titleB,
                    artist = artistB,
                    isPlaying = dualState.playerBIsPlaying,
                    positionFlow = engine.playerBPosition,
                    durationMs = dualState.playerBDuration,
                    currentEar = dualState.earSelectionB,
                    disabledEar = dualState.earSelectionA,
                    onEarSelected = { engine.setEarB(it) },
                    isLikeEnabled = true,
                    onAction = { action ->
                        when (action) {
                            is PlayerAction.Like, is PlayerAction.ToggleLike -> engine.toggleLikeB()
                            is PlayerAction.Lyrics -> onOpenLyricsB()
                            else -> {}
                        }
                    },
                    onSeek = { engine.seekB(it) },
                    onPlayPause = {
                        if (dualState.playerBIsPlaying) engine.pauseB() else engine.playB()
                    },
                    onPrev = { engine.prevB() },
                    onNext = { engine.nextB() },
                    isNextEnabled = hasNextItemB,
                    isPrevEnabled = true,
                    shuffleContent = {
                        val isShuffleActiveB = dualState.playerBShuffleModeEnabled
                        val shuffleColorB = if (isShuffleActiveB) Color(vibrantColorB) else Color.White.copy(alpha = 0.5f)
                        Box(
                            modifier = Modifier
                                .bounceClick(pressedScale = 0.86f) { engine.toggleShuffleB() }
                                .size(44.dp)
                                .clip(CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_shuffle),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                colorFilter = ColorFilter.tint(shuffleColorB),
                            )
                        }
                    },
                    repeatContent = {
                        Box(
                            modifier = Modifier
                                .bounceClick(pressedScale = 0.86f) { engine.toggleRepeatB() }
                                .size(44.dp)
                                .clip(CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(id = repeatIconB),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                colorFilter = ColorFilter.tint(repeatTintB),
                            )
                        }
                    },
                    isBottomBarEnabled = true,
                    onOpenQueue = onOpenQueueB,
                    isTopPane = false,
                    onCollapseClick = {},
                    volume = dualState.volumeB,
                    onVolumeChange = { engine.setVolumeB(it) },
                    onSwapEars = {
                        swapIconRotationTarget += 180f
                        engine.swapEars()
                    },
                    onDisableDualPlay = { engine.disable() },
                    earAForTopBar = dualState.earSelectionA,
                    earBForTopBar = dualState.earSelectionB,
                    bottomGapDp = navBarBottomDp + 8.dp,
                    onControlsHeightMeasured = { if (it > controlsHeightPx) controlsHeightPx = it },
                    controlsHeightPx = controlsHeightPx,
                    foregroundAlphaProvider = { bottomForegroundAlpha },
                    onOptionsSheetVisibilityChanged = { visible -> isDeckBOptionsOpen = visible },
                )
            } else {
                EmptyDeckBPane(
                    paneHeightDp = bottomPaneHeightDp,
                    earLabel = DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_B, dualState.earSelectionB),
                    accentColor = Color(vibrantColorB),
                    bottomGapDp = navBarBottomDp + 16.dp,
                    onSearchClick = {
                        haptics.click()
                        onSearchForDeckB()
                    },
                    onPickFromQueueClick = {
                        haptics.click()
                        showPickFromQueueSheet = true
                    },
                    modifier = Modifier.graphicsLayer { alpha = bottomForegroundAlpha },
                )
            }
        }

        // ── INTERACTIVE CENTER DIVIDER (L ⇄ R swap + drag + double-tap reset) ─
        val draggableState = rememberDraggableState { deltaPx ->
            val newFraction = (dividerFractionAnim.value + deltaPx / totalHeightPx).coerceIn(minFraction, maxFraction)
            coroutineScope.launch {
                dividerFractionAnim.snapTo(newFraction)
            }
        }
        val dividerSwapLabel = DualPlayUiRules.swapIndicatorLabel(dualState.earSelectionA, dualState.earSelectionB)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .offset {
                    IntOffset(
                        x = 0,
                        y = with(density) { (topPaneHeightDp - 17.dp).roundToPx() },
                    )
                }
                .graphicsLayer { alpha = dividerAlpha }
                .then(backdropBlurModifier)
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Vertical,
                    enabled = dividerAlpha >= 0.95f,
                    onDragStopped = {
                        val cur = dividerFractionAnim.value
                        val closest = snapTargets.minByOrNull { abs(it - cur) } ?: 0.50f
                        coroutineScope.launch {
                            haptics.click()
                            dividerFractionAnim.animateTo(
                                targetValue = closest,
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                            )
                        }
                    },
                )
                .pointerInput(dividerAlpha >= 0.95f) {
                    if (dividerAlpha >= 0.95f) {
                        detectTapGestures(
                            onDoubleTap = {
                                coroutineScope.launch {
                                    haptics.click()
                                    dividerFractionAnim.animateTo(
                                        targetValue = 0.50f,
                                        animationSpec = spring(
                                            dampingRatio = 0.78f,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.16f)),
            )
            Row(
                modifier = Modifier
                    .height(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC181920))
                    .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .clickable(enabled = dividerAlpha >= 0.95f) {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        swapIconRotationTarget += 180f
                        engine.swapEars()
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.restore),
                    contentDescription = "Swap Left and Right ears",
                    tint = WarmIvoryInk,
                    modifier = Modifier
                        .size(13.dp)
                        .graphicsLayer { rotationZ = swapIconRotation },
                )
                Crossfade(
                    targetState = dividerSwapLabel,
                    animationSpec = tween(180),
                    label = "DividerSwapLabel",
                ) { label ->
                    Text(
                        text = label,
                        color = WarmIvoryInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        fontFamily = fontFamily,
                        maxLines = 1,
                    )
                }
            }
        }

        Box(
            contentAlignment = Alignment.TopCenter,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .offset {
                        IntOffset(
                            x = 0,
                            y = with(density) { (topPaneHeightDp + 24.dp).roundToPx() },
                        )
                    }
                    .padding(horizontal = 20.dp),
        ) {
            ContextualCoachTip(
                tipId = CoachTipId.DUAL_PLAY,
                message = "Tip · Deck A plays in Left ear, Deck B plays in Right ear",
                visible = !coachTipDualPlaySeen && dividerAlpha >= 0.95f && !isAnySheetOpen,
                onDismiss = { setCoachTipDualPlaySeen(true) },
            )
        }
    }

    if (showPickFromQueueSheet) {
        PickSongBFromQueueSheet(
            onDismiss = { showPickFromQueueSheet = false },
            onSelectItem = { item ->
                showPickFromQueueSheet = false
                engine.setMediaItemB(item)
                engine.playB()
            },
        )
    }
}

@Composable
private fun EmptyDeckBPane(
    paneHeightDp: Dp,
    earLabel: String,
    accentColor: Color,
    bottomGapDp: Dp,
    onSearchClick: () -> Unit,
    onPickFromQueueClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(paneHeightDp)
            .clipToBounds()
            .background(
                Brush.verticalGradient(
                    0.0f to Color(0xFF14151C),
                    1.0f to Color(0xFF0A0B0F),
                ),
            )
            .padding(horizontal = 24.dp)
            .padding(bottom = bottomGapDp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            DeckLabelPill(text = earLabel, accentColor = accentColor)
            Text(
                text = "Pick Song B for Right ear",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = fontFamily,
            )
            Text(
                text = "Deck A keeps playing on the left. Search any track or choose one from your queue.",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 13.sp,
                fontFamily = fontFamily,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onSearchClick,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF101014),
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.search),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Search a song",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onPickFromQueueClick,
                    shape = RoundedCornerShape(24.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.queue_music),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "From queue",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickSongBFromQueueSheet(
    onDismiss: () -> Unit,
    onSelectItem: (androidx.media3.common.MediaItem) -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current
    val windows by (playerConnection?.queueWindows ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsState(emptyList())
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fontFamily = LocalArchiveTuneFontFamily.current
    val placeholder = remember { ColorPainter(DeckNeutralPlaceholder) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetSurfaceColor,
        scrimColor = SheetScrimColor,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Pick Song B from queue",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fontFamily,
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = stringResource(R.string.close),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (windows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Your queue is empty. Search for a song to play on Deck B.",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 14.sp,
                        fontFamily = fontFamily,
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(windows, key = { idx, w -> "${w.uid}_$idx" }) { _, window ->
                        val item = window.mediaItem
                        val meta = item.metadata
                        val title = sanitizeTrackTitle(meta?.title ?: item.mediaMetadata.title?.toString().orEmpty())
                        val artist = meta?.artists?.joinToString(", ") { it.name }
                            ?: item.mediaMetadata.artist?.toString().orEmpty()
                        val artUrl = meta?.thumbnailUrl ?: item.mediaMetadata.artworkUri?.toString()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectItem(item) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AsyncImage(
                                model = artUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                placeholder = placeholder,
                                error = placeholder,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DeckNeutralPlaceholder),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title.ifBlank { "Untitled" },
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = fontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (artist.isNotBlank()) {
                                    Text(
                                        text = artist,
                                        color = Color.White.copy(alpha = 0.65f),
                                        fontSize = 12.sp,
                                        fontFamily = fontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckLabelPill(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(accentColor.copy(alpha = 0.20f))
            .background(Color.Black.copy(alpha = 0.34f))
            .border(1.dp, accentColor.copy(alpha = 0.58f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = text,
            animationSpec = tween(durationMillis = 180),
            label = "DeckEarBadgeCrossfade",
        ) { label ->
            Text(
                text = label,
                color = WarmIvoryInk,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                fontFamily = fontFamily,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DualPlayTopActionBar(
    earA: EarSelection?,
    earB: EarSelection?,
    onCollapseClick: () -> Unit,
    onSwapEars: () -> Unit,
    onExitDualPlay: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalOzoneHaptics.current
    val fontFamily = LocalArchiveTuneFontFamily.current
    val swapLabel = DualPlayUiRules.swapIndicatorLabel(earA, earB)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: Collapse down-arrow
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.38f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .then(
                    if (enabled) {
                        Modifier.clickable {
                            haptics.click()
                            onCollapseClick()
                        }
                    } else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_collapse),
                contentDescription = stringResource(R.string.collapse_player),
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }

        // Right: Swap Ears + Direct Exit Dual Play pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                    .then(
                        if (enabled) {
                            Modifier.clickable {
                                haptics.click()
                                onSwapEars()
                            }
                        } else Modifier,
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.restore),
                    contentDescription = "Swap ears",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = swapLabel,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fontFamily,
                    maxLines = 1,
                )
            }

            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(Color(0x66FF4D4D))
                    .border(1.dp, Color(0x99FF6B6B), CircleShape)
                    .then(
                        if (enabled) {
                            Modifier.clickable {
                                haptics.click()
                                onExitDualPlay()
                            }
                        } else Modifier,
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = "Exit Dual Play",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "End",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fontFamily,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Single instance of an immersive Dual Play deck pane.
 * Backdrop bleeds edge-to-edge; top pane controls strictly respect status bar padding.
 */
@Composable
private fun ImmersiveNowPlayingPane(
    paneHeightDp: Dp,
    paneSource: PaneSource,
    paneState: PlayerUiState,
    artworkCacheKey: String,
    title: String,
    artist: String,
    isPlaying: Boolean,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    currentEar: EarSelection?,
    disabledEar: EarSelection?,
    onEarSelected: (EarSelection) -> Unit,
    isLikeEnabled: Boolean,
    onAction: (PlayerAction) -> Unit,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    isNextEnabled: Boolean,
    isPrevEnabled: Boolean,
    shuffleContent: @Composable (() -> Unit)?,
    repeatContent: @Composable (() -> Unit)?,
    isBottomBarEnabled: Boolean,
    onOpenQueue: () -> Unit,
    isTopPane: Boolean,
    onCollapseClick: () -> Unit,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onSwapEars: () -> Unit,
    onDisableDualPlay: () -> Unit,
    earAForTopBar: EarSelection?,
    earBForTopBar: EarSelection?,
    bottomGapDp: Dp,
    onControlsHeightMeasured: (Int) -> Unit,
    controlsHeightPx: Int = 0,
    foregroundAlphaProvider: () -> Float = { 1f },
    onOptionsSheetVisibilityChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showInlineVolume by remember { mutableStateOf(false) }
    var volumeInteractionTick by remember { mutableIntStateOf(0) }
    var lastVolumeValue by remember { mutableFloatStateOf(volume) }
    var activeSecondaryDialog by remember { mutableStateOf<DualPlaySecondaryDialog?>(null) }
    val dialogContext = LocalContext.current
    val dialogConnection = LocalPlayerConnection.current
    val dialogEqLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val hapticFeedback = LocalHapticFeedback.current

    LaunchedEffect(showOptionsSheet) {
        onOptionsSheetVisibilityChanged(showOptionsSheet)
    }
    LaunchedEffect(showInlineVolume, volumeInteractionTick) {
        if (showInlineVolume) {
            delay(INLINE_VOLUME_AUTO_COLLAPSE_MS)
            showInlineVolume = false
        }
    }
    LaunchedEffect(volume) {
        lastVolumeValue = volume
    }

    val density = LocalDensity.current
    val paneHeightPx = with(density) { paneHeightDp.toPx() }
    val effectiveControlsHeightPx = if (controlsHeightPx > 0) {
        controlsHeightPx.toFloat()
    } else {
        with(density) { 270.dp.toPx() }
    }
    val controlsTopPx = (paneHeightPx - effectiveControlsHeightPx).coerceAtLeast(0f)
    val clearArtworkFadeEndY = controlsTopPx + with(density) { 16.dp.toPx() }

    val isForegroundInteractive by remember(foregroundAlphaProvider) {
        derivedStateOf { foregroundAlphaProvider() >= 0.95f }
    }

    var localGradientColor by remember(paneState.trackUrl, paneState.gradientColor) { mutableIntStateOf(paneState.gradientColor) }
    var localVibrantColor by remember(paneState.trackUrl, paneState.vibrantColor) { mutableIntStateOf(paneState.vibrantColor) }
    val paneRippleState = remember { WaterRippleState() }
    val fontFamily = LocalArchiveTuneFontFamily.current
    val deckEarLabel = DualPlayUiRules.deckEarTag(paneSource.target, currentEar)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(paneHeightDp)
            .clipToBounds(),
    ) {
        // 1. Edge-to-edge stabilized artwork backdrop (deterministic cache key, no flicker on sheet open/close)
        PlayerBackgroundLayers(
            state = paneState.copy(gradientColor = localGradientColor, vibrantColor = localVibrantColor),
            gradientColor = Color(localGradientColor),
            expansionFractionProvider = { 1f },
            lyricsFractionProvider = { 0f },
            queueFractionProvider = { 0f },
            onColorsExtracted = { vibrant, _, gradient ->
                localVibrantColor = vibrant
                localGradientColor = gradient
            },
            clearArtworkFadeEndY = clearArtworkFadeEndY,
            rippleState = paneRippleState,
            artworkCacheKey = artworkCacheKey,
            disableArtworkCrossfade = true,
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle readability scrim behind deck controls
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = if (isTopPane) 0.25f else 0.12f),
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.58f),
                    ),
                ),
        )

        // 2. Foreground Content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = foregroundAlphaProvider() },
            verticalArrangement = Arrangement.Bottom,
        ) {
            if (isTopPane) {
                DualPlayTopActionBar(
                    earA = earAForTopBar,
                    earB = earBForTopBar,
                    onCollapseClick = onCollapseClick,
                    onSwapEars = onSwapEars,
                    onExitDualPlay = onDisableDualPlay,
                    enabled = isForegroundInteractive,
                )
            }

            // Artwork double-tap area (swipe down on top pane collapses to DualMiniPlayer)
            val (isDoubleTapToSeekEnabled) = rememberPreference(DoubleTapToSeekKey, defaultValue = true)
            val (seekStepSeconds) = rememberPreference(DoubleTapSeekStepKey, defaultValue = 10)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(
                        if (isTopPane && isForegroundInteractive) {
                            Modifier.pointerInput(Unit) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount > 18f) onCollapseClick()
                                }
                            }
                        } else Modifier,
                    ),
            ) {
                DoubleTapSeekOverlay(
                    durationMs = durationMs,
                    positionFlow = positionFlow,
                    onSeek = { onSeek(it.toLong()) },
                    enabled = isDoubleTapToSeekEnabled && isForegroundInteractive,
                    seekStepSeconds = seekStepSeconds,
                    rippleState = paneRippleState,
                    modifier = Modifier.fillMaxSize(),
                )

                // Floating inline per-deck volume slider overlay (zero layout jump / zoom on deck!)
                androidx.compose.animation.AnimatedVisibility(
                    visible = showInlineVolume && isForegroundInteractive,
                    enter = fadeIn(tween(180)) + expandVertically(
                        expandFrom = Alignment.Bottom,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                    ),
                    exit = fadeOut(tween(160)) + shrinkVertically(shrinkTowards = Alignment.Bottom),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .widthIn(max = 360.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xE014151C))
                            .border(1.dp, Color(localVibrantColor).copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.volume_up),
                            contentDescription = null,
                            tint = WarmIvoryInk,
                            modifier = Modifier.size(16.dp),
                        )
                        Slider(
                            value = volume,
                            onValueChange = { next ->
                                val clamped = next.coerceIn(0f, 1f)
                                if (DualPlayUiRules.crossedVolumeDetent(lastVolumeValue, clamped)) {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                lastVolumeValue = clamped
                                volumeInteractionTick++
                                onVolumeChange(clamped)
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = WarmIvoryInk,
                                activeTrackColor = Color(localVibrantColor),
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp),
                        )
                        Text(
                            text = DualPlayUiRules.formatVolumePercent(volume),
                            color = WarmIvoryInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            fontFamily = fontFamily,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Controls Block Container (Anchored at bottom, uncramped & marquee-free)
            CompositionLocalProvider(LocalMarqueeEnabled provides false) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SettingsDimensions.PlayerControlsHorizontalPadding)
                        .widthIn(max = 420.dp)
                        .align(Alignment.CenterHorizontally)
                        .onSizeChanged { onControlsHeightMeasured(it.height) },
                ) {
                    // Row A: Compact deck label + generous full-width song title & artist (no marquee clipping)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        DeckLabelPill(
                            text = deckEarLabel,
                            accentColor = Color(localVibrantColor),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = title.ifBlank { if (isTopPane) "Deck A" else "Deck B" },
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = fontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (artist.isNotBlank()) {
                            Text(
                                text = artist,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp,
                                fontFamily = fontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Row B: Balanced control strip ([L | R | M] + ♥ + inline Volume toggle + ⋮)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        FullPlayerToolbarEarButtons(
                            currentEar = currentEar,
                            disabledEar = disabledEar,
                            onEarSelected = { if (isForegroundInteractive) onEarSelected(it) },
                            circleSize = 30.dp,
                            gap = 4.dp,
                            fontSize = 11.sp,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            AddictiveHeartButton(
                                isLiked = paneState.isLiked,
                                onToggle = { if (isForegroundInteractive) onAction(PlayerAction.Like) },
                                enabled = isForegroundInteractive && isLikeEnabled,
                                iconSize = 24.dp,
                                trackKey = paneState.trackUrl,
                                modifier = Modifier.size(40.dp),
                            )

                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (showInlineVolume) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                    .clickable(enabled = isForegroundInteractive) {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showInlineVolume = !showInlineVolume
                                        if (showInlineVolume) volumeInteractionTick++
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.volume_up),
                                    contentDescription = "Deck volume",
                                    tint = if (showInlineVolume) WarmIvoryInk else Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = isForegroundInteractive) {
                                        showOptionsSheet = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_more),
                                    contentDescription = DualPlayUiRules.deckOptionsTitle(paneSource.target),
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Row C: Seekbar & transport controls (isolated position polling)
                    PaneControlsRow(
                        isPlaying = isPlaying,
                        positionFlow = positionFlow,
                        durationMs = durationMs,
                        onSeek = { if (isForegroundInteractive) onSeek(it) },
                        onPlayPause = { if (isForegroundInteractive) onPlayPause() },
                        onPrev = { if (isForegroundInteractive) onPrev() },
                        onNext = { if (isForegroundInteractive) onNext() },
                        isNextEnabled = isNextEnabled && isForegroundInteractive,
                        isPrevEnabled = isPrevEnabled && isForegroundInteractive,
                        shuffleContent = shuffleContent,
                        repeatContent = repeatContent,
                        paneState = paneState,
                        onAction = { if (isForegroundInteractive) onAction(it) },
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Row D: Lyrics & Queue bottom bar
                    PlayerBottomBar(
                        state = paneState,
                        onAction = { if (isForegroundInteractive) onAction(it) },
                        onOpenQueue = { if (isForegroundInteractive) onOpenQueue() },
                        enabled = isBottomBarEnabled && isForegroundInteractive,
                    )

                    Spacer(modifier = Modifier.height(bottomGapDp))
                }
            }
        }

        // 3. Single-Layer Deck Options ModalBottomSheet (zero nested duplicate sheets)
        if (showOptionsSheet) {
            DualPlayPaneOptionsSheet(
                paneSource = paneSource,
                volume = volume,
                onVolumeChange = onVolumeChange,
                onSwapEars = onSwapEars,
                onDisableDualPlay = onDisableDualPlay,
                onOpenSecondaryDialog = { dialog ->
                    showOptionsSheet = false
                    onOptionsSheetVisibilityChanged(false)
                    activeSecondaryDialog = dialog
                },
                onDismiss = {
                    showOptionsSheet = false
                    onOptionsSheetVisibilityChanged(false)
                },
            )
        }

        // Secondary pickers open strictly AFTER options sheet is dismissed (zero stacked sheets)
        when (activeSecondaryDialog) {
            DualPlaySecondaryDialog.ADD_TO_PLAYLIST -> {
                val trackId = paneSource.uiState.trackUrl
                if (trackId.isNotBlank()) {
                    AddToPlaylistDialog(
                        isVisible = true,
                        onGetSong = { listOf(trackId) },
                        onDismiss = { activeSecondaryDialog = null },
                    )
                } else {
                    activeSecondaryDialog = null
                }
            }
            DualPlaySecondaryDialog.EQUALIZER -> {
                EqualizerDialog(
                    onDismiss = { activeSecondaryDialog = null },
                    openSystemEqualizer = {
                        try {
                            val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                dialogConnection?.localPlayer?.audioSessionId?.let { extra ->
                                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, extra)
                                }
                                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, dialogContext.packageName)
                                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                            }
                            if (intent.resolveActivity(dialogContext.packageManager) != null) {
                                dialogEqLauncher.launch(intent)
                            } else {
                                Toast.makeText(dialogContext, dialogContext.getString(R.string.system_equalizer_not_found), Toast.LENGTH_SHORT).show()
                            }
                        } catch (_: Exception) {
                            Toast.makeText(dialogContext, dialogContext.getString(R.string.system_equalizer_not_found), Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
            DualPlaySecondaryDialog.PLAYBACK_SPEED -> {
                TempoPitchDialog(onDismiss = { activeSecondaryDialog = null })
            }
            null -> {}
        }
    }
}

@Composable
private fun PaneControlsRow(
    isPlaying: Boolean,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    isNextEnabled: Boolean,
    isPrevEnabled: Boolean,
    shuffleContent: @Composable (() -> Unit)?,
    repeatContent: @Composable (() -> Unit)?,
    paneState: PlayerUiState,
    onAction: (PlayerAction) -> Unit,
) {
    val position by positionFlow.collectAsStateWithLifecycle(0L)

    val resolvedShuffleContent: @Composable () -> Unit = shuffleContent ?: {
        val isShuffleActive = paneState.shuffleState != "off"
        val shuffleColor = if (isShuffleActive) Color(paneState.vibrantColor) else Color.White.copy(alpha = 0.5f)
        val shuffleIcon = when (paneState.shuffleState) {
            "smart" -> R.drawable.ic_shuffle_mix
            else -> R.drawable.ic_shuffle
        }
        Box(
            modifier = Modifier
                .bounceClick(pressedScale = 0.86f) { onAction(PlayerAction.Shuffle) }
                .size(44.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = shuffleIcon),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(shuffleColor),
            )
        }
    }

    val resolvedRepeatContent: @Composable () -> Unit = repeatContent ?: {
        val isRepeatActive = paneState.repeatState != "off"
        val repeatColor = if (isRepeatActive) Color(paneState.vibrantColor) else Color.White.copy(alpha = 0.5f)
        val repeatIcon = when (paneState.repeatState) {
            "one" -> R.drawable.ic_repeat_one
            "all", "on" -> R.drawable.ic_repeat_on
            else -> R.drawable.ic_repeat
        }
        Box(
            modifier = Modifier
                .bounceClick(pressedScale = 0.86f) { onAction(PlayerAction.Repeat) }
                .size(44.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = repeatIcon),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(repeatColor),
            )
        }
    }

    PlayerControls(
        isPlaying = isPlaying,
        position = position,
        duration = durationMs,
        onSeek = onSeek,
        onPlayPause = onPlayPause,
        onPrev = onPrev,
        onNext = onNext,
        isNextEnabled = isNextEnabled,
        isPrevEnabled = isPrevEnabled,
        shuffleContent = resolvedShuffleContent,
        repeatContent = resolvedRepeatContent,
        modifier = Modifier.fillMaxWidth(),
    )
}

private enum class DualPlayMenuSubScreen {
    MAIN,
    DETAILS,
    DOWNLOAD,
}

private enum class DualPlaySecondaryDialog {
    ADD_TO_PLAYLIST,
    EQUALIZER,
    PLAYBACK_SPEED,
}

/**
 * Single consolidated ModalBottomSheet for Deck A or Deck B options.
 * - Uses explicit [paneSource] (no Deck A / Deck B cross-contamination!).
 * - High-contrast solid tonal surface + dark scrim so background controls never bleed through.
 * - Dismisses cleanly BEFORE launching navigation or standalone secondary dialogs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DualPlayPaneOptionsSheet(
    paneSource: PaneSource,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onSwapEars: () -> Unit,
    onDisableDualPlay: () -> Unit,
    onOpenSecondaryDialog: (DualPlaySecondaryDialog) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalOzoneHaptics.current
    val fontFamily = LocalArchiveTuneFontFamily.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var currentSubScreen by remember { mutableStateOf(DualPlayMenuSubScreen.MAIN) }

    val state = paneSource.uiState
    val songId = state.trackUrl
    val paneLabel = DualPlayUiRules.deckOptionsTitle(paneSource.target)
    val neutralPlaceholder = remember { ColorPainter(DeckNeutralPlaceholder) }

    val (speedDialSongIds, onSpeedDialSongIdsChange) = rememberPreference(SpeedDialSongIdsKey, "")
    val speedDialPins = remember(speedDialSongIds) { parseSpeedDialPins(speedDialSongIds) }
    val songPin = remember(songId) { SpeedDialPin(type = SpeedDialPinType.SONG, id = songId) }
    val isPinned = remember(speedDialPins, songPin) {
        speedDialPins.any { it.type == songPin.type && it.id == songPin.id }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetSurfaceColor,
        scrimColor = SheetScrimColor,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (currentSubScreen) {
                DualPlayMenuSubScreen.DETAILS -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { currentSubScreen = DualPlayMenuSubScreen.MAIN }
                            .padding(vertical = 4.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.track_details),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = fontFamily,
                        )
                    }
                    if (songId.isNotBlank()) {
                        ShowMediaInfo(videoId = songId)
                    }
                }

                DualPlayMenuSubScreen.DOWNLOAD -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { currentSubScreen = DualPlayMenuSubScreen.MAIN }
                            .padding(vertical = 4.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.download),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = fontFamily,
                        )
                    }
                    DownloadMenuContent(
                        state = state,
                        onDismissRequest = onDismiss,
                    )
                }

                DualPlayMenuSubScreen.MAIN -> {
                    // Explicit Deck header with thumbnail & close button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val thumbRequest = remember(state.coverUrl, songId) {
                            ImageRequest.Builder(context)
                                .data(state.coverUrl.takeIf { it.isNotBlank() })
                                .size(96)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = thumbRequest,
                            contentDescription = null,
                            placeholder = neutralPlaceholder,
                            error = neutralPlaceholder,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DeckNeutralPlaceholder),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = paneLabel,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = fontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (state.title.isNotBlank()) {
                                Text(
                                    text = if (state.artist.isNotBlank()) "${state.title} • ${state.artist}" else state.title,
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.sp,
                                    fontFamily = fontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = stringResource(R.string.close),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    // Per-deck volume slider
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    painter = painterResource(R.drawable.volume_up),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (paneSource.target == DualPlaySheetTarget.PLAYER_A) "Deck A Volume" else "Deck B Volume",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = fontFamily,
                                )
                            }
                            Text(
                                text = "${(volume * 100).roundToInt()}%",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                fontFamily = fontFamily,
                            )
                        }
                        Slider(
                            value = volume,
                            onValueChange = onVolumeChange,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color(state.vibrantColor),
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    // Single consolidated, zero-duplicate action list
                    val actionsCount = 9 +
                        (if (paneSource.hasArtistId) 1 else 0) +
                        (if (paneSource.hasAlbumId) 1 else 0)
                    var rowIndex = 0

                    CompactMenuRow(
                        title = "Swap ears",
                        subtitle = "Flip Left and Right ear routing",
                        iconResId = R.drawable.restore,
                        onClick = {
                            haptics.click()
                            onDismiss()
                            onSwapEars()
                        },
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    CompactMenuRow(
                        title = stringResource(R.string.share),
                        subtitle = "Share track link",
                        iconResId = R.drawable.ic_share,
                        onClick = {
                            onDismiss()
                            paneSource.onAction(PlayerAction.Share)
                        },
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    CompactMenuRow(
                        title = stringResource(R.string.add_to_playlist_title),
                        subtitle = stringResource(R.string.add_to_playlist_desc),
                        iconResId = R.drawable.playlist_add,
                        onClick = {
                            onOpenSecondaryDialog(DualPlaySecondaryDialog.ADD_TO_PLAYLIST)
                        },
                        showArrow = true,
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    CompactMenuRow(
                        title = stringResource(R.string.download),
                        subtitle = stringResource(R.string.save_track_offline),
                        iconResId = R.drawable.download,
                        onClick = {
                            currentSubScreen = DualPlayMenuSubScreen.DOWNLOAD
                        },
                        showArrow = true,
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    CompactMenuRow(
                        title = stringResource(R.string.track_details),
                        subtitle = stringResource(R.string.track_details_desc),
                        iconResId = R.drawable.ic_about,
                        onClick = {
                            currentSubScreen = DualPlayMenuSubScreen.DETAILS
                        },
                        showArrow = true,
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    if (paneSource.hasArtistId) {
                        CompactMenuRow(
                            title = stringResource(R.string.view_artist),
                            subtitle = state.artist,
                            iconResId = R.drawable.artist,
                            onClick = {
                                onDismiss()
                                paneSource.onAction(PlayerAction.OpenArtist)
                            },
                            showArrow = true,
                            index = rowIndex++,
                            count = actionsCount,
                        )
                    }

                    if (paneSource.hasAlbumId) {
                        CompactMenuRow(
                            title = stringResource(R.string.view_album),
                            subtitle = state.album.orEmpty(),
                            iconResId = R.drawable.album,
                            onClick = {
                                onDismiss()
                                paneSource.onAction(PlayerAction.OpenAlbum)
                            },
                            showArrow = true,
                            index = rowIndex++,
                            count = actionsCount,
                        )
                    }

                    CompactMenuRow(
                        title = stringResource(R.string.start_radio_title),
                        subtitle = stringResource(R.string.start_radio_desc),
                        iconResId = R.drawable.radio,
                        onClick = {
                            onDismiss()
                            paneSource.onAction(PlayerAction.StartRadio)
                        },
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    CompactMenuRow(
                        title = if (isPinned) stringResource(R.string.unpin_track) else stringResource(R.string.pin_track),
                        subtitle = if (isPinned) stringResource(R.string.remove_from_speed_dial_title) else stringResource(R.string.pin_to_speed_dial_title),
                        iconResId = if (isPinned) R.drawable.bookmark_filled else R.drawable.bookmark,
                        isActive = isPinned,
                        activeIconTint = Color(state.vibrantColor),
                        onClick = {
                            val updated = toggleSpeedDialPin(speedDialPins, songPin)
                            onSpeedDialSongIdsChange(serializeSpeedDialPins(updated))
                        },
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    CompactMenuRow(
                        title = stringResource(R.string.equalizer),
                        subtitle = stringResource(R.string.system_audio_effects),
                        iconResId = R.drawable.equalizer,
                        onClick = {
                            onOpenSecondaryDialog(DualPlaySecondaryDialog.EQUALIZER)
                        },
                        showArrow = true,
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    CompactMenuRow(
                        title = stringResource(R.string.playback_speed_label),
                        subtitle = stringResource(R.string.playback_speed_desc),
                        iconResId = R.drawable.speed,
                        onClick = {
                            onOpenSecondaryDialog(DualPlaySecondaryDialog.PLAYBACK_SPEED)
                        },
                        showArrow = true,
                        index = rowIndex++,
                        count = actionsCount,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptics.click()
                                onDismiss()
                                onDisableDualPlay()
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Exit Dual Play",
                            color = Color(0xFFFF5252),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = fontFamily,
                        )
                    }
                }
            }
        }
    }
}
