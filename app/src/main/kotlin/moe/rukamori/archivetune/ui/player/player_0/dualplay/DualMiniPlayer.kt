/*
 * Ozone Player (2026) | Dual Play Mini Player
 * GNU General Public License v3.0
 */
package moe.rukamori.archivetune.ui.player.player_0.dualplay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.MiniPlayerHeight
import moe.rukamori.archivetune.playback.dualplay.DualPlayEngine
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.utils.bounceClick

private val DualMiniNeutralSurface = Color(0xFF1A1A22)

/**
 * Full-width Dual Play Mini Player pill matching the single mini-player dock geometry:
 * - Always strictly fills [MiniPlayerHeight] above the bottom navigation bar.
 * - Paired circular artworks for Deck A & Deck B with smooth vinyl spin when playing.
 * - Crisp, readable Deck A & Deck B track titles (no anime mascot placeholder flashes).
 * - One-tap Play/Pause toggle for both decks and one-tap expand back into split view.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun DualMiniPlayer(
    paneSourceA: PaneSource,
    paneSourceB: PaneSource,
    onExpandClick: () -> Unit,
    expansionFractionProvider: () -> Float = { 0f },
    isVisible: Boolean = true,
    engine: DualPlayEngine? = null,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current
    val effectiveEngine = engine ?: playerConnection?.dualPlayEngine

    val hasSongB = paneSourceB.mediaItem != null && paneSourceB.uiState.trackUrl.isNotBlank()
    val isPlayingA = paneSourceA.uiState.isPlaying
    val isPlayingB = hasSongB && paneSourceB.uiState.isPlaying
    val anyPlaying = isPlayingA || isPlayingB

    val onPlayPauseBoth: () -> Unit = {
        if (anyPlaying) {
            if (isPlayingA) {
                if (effectiveEngine != null) effectiveEngine.pauseA() else paneSourceA.onAction(PlayerAction.PlayPause)
            }
            if (isPlayingB) {
                if (effectiveEngine != null) effectiveEngine.pauseB() else paneSourceB.onAction(PlayerAction.PlayPause)
            }
        } else {
            if (effectiveEngine != null) effectiveEngine.playA() else paneSourceA.onAction(PlayerAction.PlayPause)
            if (hasSongB) {
                if (effectiveEngine != null) effectiveEngine.playB() else paneSourceB.onAction(PlayerAction.PlayPause)
            }
        }
    }

    val rawColorA = if (paneSourceA.uiState.vibrantColor != 0) Color(paneSourceA.uiState.vibrantColor) else Color(0xFF4DD0E1)
    val rawColorB = if (hasSongB && paneSourceB.uiState.vibrantColor != 0) Color(paneSourceB.uiState.vibrantColor) else Color(0xFFBA68C8)

    val colorA by animateColorAsState(
        targetValue = rawColorA,
        animationSpec = tween(durationMillis = 500),
        label = "DualMiniColorA",
    )
    val colorB by animateColorAsState(
        targetValue = rawColorB,
        animationSpec = tween(durationMillis = 500),
        label = "DualMiniColorB",
    )

    val titleA = paneSourceA.uiState.title.ifBlank { "Deck A" }
    val titleB = if (hasSongB) paneSourceB.uiState.title.ifBlank { "Deck B" } else "Tap to pick Song B"

    val pillShape = RoundedCornerShape(28.dp)
    val fontFamily = LocalArchiveTuneFontFamily.current

    val pillTintBrush = remember(colorA, colorB) {
        Brush.horizontalGradient(
            0.0f to colorA.copy(alpha = 0.28f),
            0.5f to Color(0xFF1A1A22).copy(alpha = 0.86f),
            1.0f to colorB.copy(alpha = 0.26f),
        )
    }
    val pillBorderBrush = remember(colorA, colorB) {
        Brush.horizontalGradient(
            0.0f to colorA.copy(alpha = 0.55f),
            0.5f to Color.White.copy(alpha = 0.18f),
            1.0f to colorB.copy(alpha = 0.55f),
        )
    }

    val canUseDualMiniBlur =
        hazeState != null &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            moe.rukamori.archivetune.LocalVisualPerformanceMode.current == moe.rukamori.archivetune.VisualPerformanceMode.FULL
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .shadow(elevation = 10.dp, shape = pillShape)
            .clip(pillShape)
            .then(
                if (canUseDualMiniBlur && hazeState != null) {
                    val blurStyle = remember(hazeState) {
                        HazeBlurStyle {
                            backgroundColor(Color.Transparent)
                            blurRadius(22.dp)
                            noiseFactor(0.04f)
                        }
                    }
                    Modifier.hazeBlur(
                        input = HazeInput.Sources(hazeState),
                        style = blurStyle,
                        performanceMode = HazePerformanceMode.Fixed(0.75f),
                    )
                } else {
                    Modifier
                },
            )
            .background(if (canUseDualMiniBlur) Color(0xD9121218) else Color(0xE6121218))
            .background(pillTintBrush)
            .border(width = 1.dp, brush = pillBorderBrush, shape = pillShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onExpandClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Paired dual circular artwork
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(44.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                DualMiniDisc(
                    coverUrl = paneSourceA.uiState.coverUrl,
                    accentColor = colorA,
                    isPlaying = isPlayingA,
                    isVisible = isVisible,
                    cacheKeyPrefix = "dual_mini_a",
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                DualMiniDisc(
                    coverUrl = if (hasSongB) paneSourceB.uiState.coverUrl else "",
                    accentColor = colorB,
                    isPlaying = isPlayingB,
                    isVisible = isVisible,
                    cacheKeyPrefix = "dual_mini_b",
                    isEmptySlot = !hasSongB,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = 24.dp),
                )
            }

            // Readable Deck A & Deck B titles
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "L",
                        color = colorA,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = fontFamily,
                    )
                    Text(
                        text = titleA,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "R",
                        color = colorB,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = fontFamily,
                    )
                    Text(
                        text = titleB,
                        color = if (hasSongB) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(2.dp))

            // Play / Pause both decks button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .bounceClick(pressedScale = 0.88f) {
                        onPlayPauseBoth()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = rememberVectorPainter(if (anyPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow),
                    contentDescription = stringResource(R.string.play_pause),
                    modifier = Modifier.size(22.dp),
                    colorFilter = ColorFilter.tint(Color.White),
                )
            }
        }
    }
}

@Composable
private fun DualMiniDisc(
    coverUrl: String,
    accentColor: Color,
    isPlaying: Boolean,
    isVisible: Boolean,
    cacheKeyPrefix: String,
    isEmptySlot: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val animationsDisabled = moe.rukamori.archivetune.LocalAnimationsDisabled.current
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val rotation = remember { Animatable(0f) }

    LaunchedEffect(isPlaying, isVisible, animationsDisabled, visualMode) {
        if (
            !isPlaying ||
            !isVisible ||
            animationsDisabled ||
            visualMode != moe.rukamori.archivetune.VisualPerformanceMode.FULL
        ) {
            return@LaunchedEffect
        }
        while (true) {
            val startDeg = rotation.value % 360f
            rotation.snapTo(startDeg)
            rotation.animateTo(
                targetValue = startDeg + 360f,
                animationSpec = tween(durationMillis = 15000, easing = LinearEasing),
            )
        }
    }

    val neutralPlaceholder = remember { ColorPainter(DualMiniNeutralSurface) }
    val cleanUrl = coverUrl.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(DualMiniNeutralSurface)
            .border(1.5.dp, accentColor.copy(alpha = if (isEmptySlot) 0.45f else 0.85f), CircleShape)
            .graphicsLayer {
                rotationZ = rotation.value
                alpha = if (isPlaying || isEmptySlot) 1f else 0.72f
            },
        contentAlignment = Alignment.Center,
    ) {
        if (cleanUrl == null) {
            Icon(
                painter = painterResource(if (isEmptySlot) R.drawable.add else R.drawable.music_note),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(16.dp),
            )
        } else {
            val request = remember(cleanUrl, cacheKeyPrefix) {
                ImageRequest.Builder(context)
                    .data(cleanUrl)
                    .size(96)
                    .crossfade(false)
                    .allowHardware(true)
                    .memoryCacheKey("$cacheKeyPrefix:$cleanUrl")
                    .placeholderMemoryCacheKey("$cacheKeyPrefix:$cleanUrl")
                    .diskCacheKey("$cacheKeyPrefix:$cleanUrl")
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholder = neutralPlaceholder,
                error = neutralPlaceholder,
            )
        }
    }
}
