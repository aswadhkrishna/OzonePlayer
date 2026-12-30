/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0.full

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.constants.LyraArtworkEnabledKey
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.playback.smart.TrackAnalyzer
import moe.rukamori.archivetune.ui.player.player_0.DoubleTapSeekOverlay
import moe.rukamori.archivetune.ui.player.player_0.GlobalFullPlayerRippleState
import moe.rukamori.archivetune.ui.player.player_0.waterRippleEffect
import moe.rukamori.archivetune.ui.player.player_0.FullPlayerMotionState
import moe.rukamori.archivetune.ui.player.player_0.PlayerCanvasState
import moe.rukamori.archivetune.ui.player.player_0.PlayerCoverCard
import moe.rukamori.archivetune.ui.player.player_0.PlayerCoverGlow
import androidx.compose.foundation.shape.RoundedCornerShape
import moe.rukamori.archivetune.ui.player.player_0.LyricsOverArtwork
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.player.player_0.playerArtworkFade
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

@Composable
internal fun FullPlayerCoverSlot(
    state: PlayerUiState,
    canvasState: PlayerCanvasState,
    motionState: FullPlayerMotionState,
    rootCoordinates: LayoutCoordinates?,
    rootHeightPx: Float,
    safeWidthPx: Float,
    capsuleHeaderHeightPx: Float,
    toolbarTopInRoot: Float,
    slideOffset: () -> Float,
    queueFractionProvider: () -> Float,
    onAction: (PlayerAction) -> Unit,
    onSeek: (Float) -> Unit,
    playbackProgress: StateFlow<Long>,
    isDoubleTapToSeekEnabled: Boolean = true,
    seekStepSeconds: Int = 10,
    modifier: Modifier = Modifier,
) {
    val playPauseScaleState = rememberCoverPlayPauseScale(state.isPlaying)
    val trackSwitchScale = remember { Animatable(1f) }
    val coroutineScope = rememberCoroutineScope()
    val currentPosition by playbackProgress.collectAsState()
    val progressFraction = if (state.durationMs > 0) (currentPosition.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val animationsDisabled = LocalAnimationsDisabled.current
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val isReducedMotion = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION
    val isCinemaLite = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE
    val (lyraArtworkEnabled) = rememberPreference(LyraArtworkEnabledKey, defaultValue = false)
    val isBeatSyncedActive =
        lyraArtworkEnabled &&
            !isReducedMotion &&
            state.isPlaying &&
            !state.isImmersiveEnabled &&
            !motionState.isOverlayVisible
    val trackBpm =
        remember(state.trackUrl) {
            val analyzedBpm = state.trackUrl.takeIf { it.isNotBlank() }?.let { TrackAnalyzer.getCached(it)?.bpm } ?: 0.0
            if (analyzedBpm in 55.0..195.0) analyzedBpm else 114.0
        }
    var beatPulseScale by remember { mutableFloatStateOf(1f) }
    var beatTiltDeg by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isBeatSyncedActive, isCinemaLite, trackBpm) {
        if (!isBeatSyncedActive) {
            beatPulseScale = 1f
            beatTiltDeg = 0f
            return@LaunchedEffect
        }
        val beatsPerSec = trackBpm / 60.0
        val minFrameNanos = if (isCinemaLite) 32_000_000L else 0L
        var startNanos = 0L
        var lastCommitNanos = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (minFrameNanos > 0L && lastCommitNanos != 0L && (now - lastCommitNanos) < minFrameNanos) {
                    return@withFrameNanos
                }
                lastCommitNanos = now
                if (startNanos == 0L) startNanos = now
                val elapsedSec = (now - startNanos) / 1_000_000_000.0
                val beatPhase = (elapsedSec * beatsPerSec) % 1.0
                // Sharp attack, smooth exponential decay per beat
                val envelope = ((1.0 - beatPhase).pow(2.4)).toFloat()
                beatPulseScale = 1f + 0.018f * envelope
                beatTiltDeg = (sin(elapsedSec * beatsPerSec * PI) * 0.45).toFloat()
            }
        }
    }

    val isCoverGlowEnabled by remember(
        state.isAlbumCoverGlowEnabled,
        state.isPlaying,
        state.isImmersiveEnabled,
        motionState.isOverlayVisible,
        slideOffset,
        queueFractionProvider,
    ) {
        derivedStateOf {
            val isCoverVisible = !state.isImmersiveEnabled && !motionState.isOverlayVisible
            isCoverVisible &&
                    state.isAlbumCoverGlowEnabled &&
                    state.isPlaying &&
                    slideOffset() > 0.95f &&
                    queueFractionProvider().coerceIn(0f, 1f) < 0.05f
        }
    }

    var cardWidthPx by remember { mutableFloatStateOf(0f) }
    var cardTopInRoot by remember { mutableFloatStateOf(0f) }

    // Crossfade driver for the on-artwork lyrics: blurs/scales the artwork
    // underneath while LyricsOverArtwork fades its scrim + lyrics in.
    val canLiveBlurArtwork =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            visualMode == moe.rukamori.archivetune.VisualPerformanceMode.FULL
    val lyricsStyle by rememberEnumPreference(LyricsAnimationStyleKey, LyricsAnimationStyle.TYPE_GARDEN)
    val lyricsOverArtworkFraction by animateFloatAsState(
        targetValue = if (state.isLyricsOverArtwork) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (visualMode == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION) 0 else if (visualMode == moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE) 140 else 450,
        ),
        label = "LyricsOverArtworkFraction",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .onGloballyPositioned { slotCoords ->
                if (rootCoordinates != null && rootCoordinates.isAttached && slotCoords.isAttached) {
                    cardTopInRoot = rootCoordinates.localPositionOf(slotCoords, Offset.Zero).y
                }
            }
    ) {
        Box(
            modifier = (
                if (state.isImmersiveEnabled) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                }
            ).onSizeChanged { size ->
                cardWidthPx = if (size.width > 0) size.width.toFloat() else 0f
            }
        ) {
            DoubleTapSeekOverlay(
                durationMs = state.durationMs,
                positionFlow = playbackProgress,
                onSeek = onSeek,
                enabled = isDoubleTapToSeekEnabled && !motionState.isOverlayVisible && !state.isLyricsOverArtwork && queueFractionProvider() < 0.05f,
                seekStepSeconds = seekStepSeconds,
                rippleState = GlobalFullPlayerRippleState,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val isCoverVisible = !state.isImmersiveEnabled && !motionState.isOverlayVisible
                            val effectiveScale = playPauseScaleState.value * trackSwitchScale.value * beatPulseScale

                            val kinematics = calculateCoverKinematics(
                                q = queueFractionProvider().coerceIn(0f, 1f),
                                playPauseScale = effectiveScale,
                                isCoverVisible = isCoverVisible,
                                safeWidthPx = safeWidthPx,
                                cardWidthPx = cardWidthPx,
                                cardTopInRoot = cardTopInRoot,
                                toolbarTopInRoot = toolbarTopInRoot,
                                rootHeightPx = rootHeightPx,
                                capsuleHeaderHeightPx = capsuleHeaderHeightPx,
                                extraLiftPx = 40.dp.toPx(),
                                gapPx = 16.dp.toPx(),
                            )
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleX = kinematics.scale
                            scaleY = kinematics.scale
                            rotationZ = if (isCoverVisible) beatTiltDeg * (1f - queueFractionProvider().coerceIn(0f, 1f)) else 0f
                            translationY = kinematics.translationY
                            alpha = kinematics.alpha
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .playerArtworkFade(queueFractionProvider)
                    ) {
                        PlayerCoverGlow(
                            coverUrl = state.coverUrl,
                            enabled = isCoverGlowEnabled,
                            modifier = Modifier.fillMaxSize(),
                        )

                        PlayerCoverCard(
                            coverUrl = state.coverUrl,
                            placeholderResId = state.placeholderResId,
                            gestureEnabled = motionState.coverGestureEnabled,
                            mediaId = state.trackUrl,
                            songTitle = state.title,
                            artistName = state.artist,
                            isPlaying = motionState.canPlayCanvas,
                            progress = progressFraction,
                            canvasState = canvasState,
                            onCoverLoaded = {
                                coroutineScope.launch {
                                    trackSwitchScale.snapTo(0.88f)
                                    trackSwitchScale.animateTo(
                                        targetValue = 1f,
                                        animationSpec = spring(
                                            dampingRatio = 0.58f,
                                            stiffness = 340f,
                                        )
                                    )
                                }
                            },
                            onNext = { onAction(PlayerAction.Next) },
                            onPrevious = { onAction(PlayerAction.Previous) },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // FULL API 31+: slight scale hides transparent blur edge.
                                    // API < 31 / CINEMA_LITE: subtle settle down to 0.97f behind obsidian scrim.
                                    val coverScale =
                                        if (canLiveBlurArtwork) 1f + 0.04f * lyricsOverArtworkFraction
                                        else 1f - 0.03f * lyricsOverArtworkFraction
                                    scaleX = coverScale
                                    scaleY = coverScale
                                }
                                .then(
                                    if (lyricsOverArtworkFraction > 0.01f && canLiveBlurArtwork) {
                                        Modifier.blur((18f * lyricsOverArtworkFraction).dp)
                                    } else {
                                        Modifier
                                    }
                                )
                                .waterRippleEffect(GlobalFullPlayerRippleState)
                        )

                        if (lyricsOverArtworkFraction > 0.01f && !canLiveBlurArtwork) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            colors = listOf(
                                                androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.62f * lyricsOverArtworkFraction),
                                                androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f * lyricsOverArtworkFraction),
                                                androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.68f * lyricsOverArtworkFraction),
                                            ),
                                        ),
                                    ),
                            )
                        }

                    }
                }
            }

            // Lyrics over the artwork, sibling of the kinematics box so it also
            // shows in immersive mode (where the cover card itself is faded out
            // and the full-bleed background artwork shows through). Covers both
            // the card layout and the immersive/full-bleed layout.
            LyricsOverArtwork(
                state = state,
                playbackProgress = playbackProgress,
                onRetryLyrics = { onAction(PlayerAction.SearchLyrics) },
                onOpenFullLyrics = { onAction(PlayerAction.Lyrics) },
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (state.isImmersiveEnabled ||
                            lyricsStyle == LyricsAnimationStyle.TYPE_GARDEN ||
                            lyricsStyle == LyricsAnimationStyle.SAKURA_GARDEN ||
                            lyricsStyle == LyricsAnimationStyle.SONIC_GLITCH ||
                            lyricsStyle == LyricsAnimationStyle.CONSTELLATION ||
                            lyricsStyle == LyricsAnimationStyle.KINETIC_3D ||
                            lyricsStyle == LyricsAnimationStyle.POLARITY_CUT
                        ) {
                            Modifier
                        } else {
                            Modifier.clip(RoundedCornerShape(24.dp))
                        }
                    ),
            )
        }
    }
}
