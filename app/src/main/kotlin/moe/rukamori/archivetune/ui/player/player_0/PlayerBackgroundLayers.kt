/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import moe.rukamori.archivetune.ui.player.player_0.GlobalFullPlayerRippleState
import moe.rukamori.archivetune.ui.player.player_0.WaterRippleState
import moe.rukamori.archivetune.ui.player.player_0.waterRippleEffect
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.PlayerUiState

@OptIn(ExperimentalHazeApi::class)
@Composable
fun PlayerBackgroundLayers(
    state: PlayerUiState,
    modifier: Modifier = Modifier,
    canvasState: PlayerCanvasState = rememberPlayerCanvasState(state.trackUrl, state.title, state.artist),
    gradientColor: Color = Color(state.gradientColor),
    expansionFractionProvider: () -> Float = { 1f },
    lyricsFractionProvider: () -> Float = { if (state.isLyricsVisible) 1f else 0f },
    queueFractionProvider: () -> Float = { 0f },
    onColorsExtracted: (vibrant: Int, darkMuted: Int, gradient: Int) -> Unit = { _, _, _ -> },
    clearArtworkFadeEndY: Float? = null,
    rippleState: WaterRippleState? = null,
    artworkCacheKey: String? = null,
    disableArtworkCrossfade: Boolean = false,
) {

    val currentState by rememberUpdatedState(state)
    val currentCanvasState by rememberUpdatedState(canvasState)
    val currentExpansionProvider by rememberUpdatedState(expansionFractionProvider)
    val currentLyricsProvider by rememberUpdatedState(lyricsFractionProvider)
    val currentQueueProvider by rememberUpdatedState(queueFractionProvider)

    val blurOverlayAlpha by animateFloatAsState(
        targetValue = if (state.isBlurBackgroundEnabled) 1f else 0f,
        animationSpec = tween(500),
        label = "BlurOverlayTransition"
    )
    val playerHazeState = remember { HazeState() }

    val isOverlayVisible by remember {
        derivedStateOf {
            currentState.isLyricsVisible || currentLyricsProvider() > 0.5f
        }
    }

    val isLayerOnScreen by remember {
        derivedStateOf { currentExpansionProvider() > 0.005f }
    }
    val needsBlur by remember {
        derivedStateOf {
            (currentState.isBlurBackgroundEnabled || blurOverlayAlpha > 0.005f) && isLayerOnScreen
        }
    }
    val immersiveTransitionAlpha by animateFloatAsState(
        targetValue = if (state.isImmersiveEnabled && !isOverlayVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "ImmersiveThemeTransition"
    )

    val targetUrl = state.coverUrl.trim().takeIf(String::isNotBlank)


    key(state.trackUrl) {
        PlayerPaletteExtractor(
            targetUrl = targetUrl,
            trackUrl = state.trackUrl,
            onColorsExtracted = onColorsExtracted
        )
    }


    // ПОСТАВИТЬ:
    val animatedBgColor by animateColorAsState(
        targetValue = gradientColor,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "VibrantGradientColor"
    )

    val glowTransition by animateFloatAsState(
        targetValue = if (state.isAlbumCoverGlowEnabled) 1f else 0f,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "GlowInvertedBackgroundTransition"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val currentBg = animatedBgColor
                val currentGlow = glowTransition

                val charcoalTone = lerp(Color(0xFF080808), currentBg, 0.05f)
                val midTone = lerp(currentBg, Color(0xFF101010), 0.50f)
                val deepTone = lerp(currentBg, Color(0xFF060606), 0.90f)

                val stop0 = lerp(currentBg, charcoalTone, currentGlow)
                val stop35 = lerp(currentBg, charcoalTone, currentGlow)
                val stop70 = lerp(midTone, currentBg.copy(alpha = 0.70f), currentGlow)
                val stop100 = lerp(deepTone, charcoalTone, currentGlow)

                val brush = Brush.verticalGradient(
                    0.0f to stop0,
                    0.35f to stop35,
                    0.70f to stop70,
                    1.0f to stop100,
                    startY = 0f,
                    endY = size.height
                )

                onDrawBehind {
                    drawRect(brush = brush)
                }
            }
    ) {
        val shouldRenderHeavyBackground by remember {
            derivedStateOf { currentExpansionProvider() > 0.05f }
        }

        if (!shouldRenderHeavyBackground) {
            return@Box
        }

        val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
        val useLiveHazeBlur =
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                visualMode == moe.rukamori.archivetune.VisualPerformanceMode.FULL

        val painters = rememberPlayerBackgroundPainters(
            targetUrl = targetUrl,
            needsBlur = needsBlur,
            cacheKey = artworkCacheKey,
            disableCrossfade = disableArtworkCrossfade,
            preBlurOffline = !useLiveHazeBlur,
        )


        if (needsBlur && painters.currentBlurPainter != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = blurOverlayAlpha }
            ) {
                if (useLiveHazeBlur) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(playerHazeState)
                    ) {
                        Image(
                            painter = painters.currentBlurPainter,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeBlur(
                                input = HazeInput.Sources(playerHazeState),
                                style = HazeBlurStyle {
                                    val tintEffect = HazeColorEffect.tint(Color.Black.copy(alpha = 0.35f))
                                    backgroundColor(Color.Transparent)
                                    colorEffects(listOf(tintEffect))
                                    fallbackColorEffect(tintEffect)
                                    blurRadius(56.dp)
                                    noiseFactor(SettingsDimensions.HazeNoiseFactor)
                                },
                                performanceMode = HazePerformanceMode.Fixed(SettingsDimensions.HazeQualityFraction),
                            )
                    )
                } else {
                    // API < 31 & CINEMA_LITE: cached pre-blurred bitmap + subtle depth tint (0% ongoing GPU blur cost).
                    Image(
                        painter = painters.currentBlurPainter,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                onDrawBehind {
                                    drawRect(Color.Black.copy(alpha = 0.34f))
                                }
                            }
                    )
                }

                // Subtle tinted lower depth veil: keeps upper artwork & blur color rich while
                // giving white typography, frosted track, and porcelain wave effortless OLED depth.
                val tintedDeep = lerp(Color(0xFF07080A), Color(state.vibrantColor), 0.10f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val veilBrush = Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.45f to Color.Transparent,
                                0.68f to tintedDeep.copy(alpha = 0.34f),
                                1.00f to tintedDeep.copy(alpha = 0.56f),
                                startY = 0f,
                                endY = size.height,
                            )
                            onDrawBehind {
                                drawRect(brush = veilBrush)
                            }
                        }
                )
            }
        }

        var isCanvasReady by remember(state.trackUrl) { mutableStateOf(false) }

        val isCanvasActive by remember {
            derivedStateOf {
                currentCanvasState.isCanvasEnabled &&
                        currentCanvasState.artwork != null &&
                        currentExpansionProvider() > 0.05f
            }
        }

        val queueArtworkFade by remember {
            derivedStateOf {
                (1f - (currentQueueProvider() - 0.45f) / (0.85f - 0.45f)).coerceIn(0f, 1f)
            }
        }

        val painter = painters.currentClearPainter
        val effectiveRippleState = rippleState ?: if (state.isImmersiveEnabled) GlobalFullPlayerRippleState else null
        if (painter != null && !(isCanvasActive && isCanvasReady)) {
            Image(
                painter = painter,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .align(Alignment.TopCenter)
                    .waterRippleEffect(effectiveRippleState)
                    .artworkBottomFade(immersiveTransitionAlpha * queueArtworkFade, clearArtworkFadeEndY),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            )
        }

        if (isCanvasActive) {
            PlayerCanvasArtworkHost(
                state = state,
                canvasState = canvasState,
                immersiveTransitionAlpha = immersiveTransitionAlpha * queueArtworkFade,
                lyricsFractionProvider = lyricsFractionProvider,
                queueFractionProvider = queueFractionProvider,
                onReadyChange = { isCanvasReady = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .align(Alignment.TopCenter)
                    .waterRippleEffect(effectiveRippleState)
                    .artworkBottomFade(immersiveTransitionAlpha * queueArtworkFade, clearArtworkFadeEndY)
            )
        }
    }
}

internal fun Modifier.artworkBottomFade(
    alpha: Float,
    fadeEndY: Float? = null,
): Modifier = this
    .graphicsLayer {
        this.alpha = alpha
        this.compositingStrategy = if (alpha > 0.01f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithCache {
        val targetEndY = fadeEndY ?: size.height
        val maskBrush = Brush.verticalGradient(
            0.0f to Color.Black,
            0.35f to Color.Black,
            0.70f to Color.Black.copy(alpha = 0.35f),
            1.0f to Color.Transparent,
            startY = 0f,
            endY = targetEndY
        )
        onDrawWithContent {
            if (alpha < 0.01f) return@onDrawWithContent
            drawContent()
            drawRect(
                brush = maskBrush,
                blendMode = BlendMode.DstIn
            )
        }
    }