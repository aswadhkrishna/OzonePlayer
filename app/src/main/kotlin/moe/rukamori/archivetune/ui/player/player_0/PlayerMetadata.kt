package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.player.player_0.dualplay.FullPlayerToolbarEarButtons

import moe.rukamori.archivetune.ui.component.MarqueeText
import moe.rukamori.archivetune.ui.component.lyrics.KineticScriptActionButton
import moe.rukamori.archivetune.ui.component.lyrics.KineticScriptSwitcherSnapshot
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.SoftTextShadow

@Composable
fun PlayerMetadata(
    title: String,
    artist: String,
    state: PlayerUiState,
    onAction: (PlayerAction) -> Unit,
    modifier: Modifier = Modifier,
    onMoreClick: () -> Unit = {},
    isVisible: Boolean = true,
    enabled: Boolean = true,
    likeFractionProvider: (() -> Float)? = null,
    likeEnabled: Boolean = true,
    earButtons: @Composable (() -> Unit)? = null,
    playbackProgress: StateFlow<Long>? = null,
    onLyricLineClick: (() -> Unit)? = null,
    kineticScriptSwitcher: KineticScriptSwitcherSnapshot? = null,
) {
    val haptics = rememberOzoneHaptics()
    val gradientEdgeColor = Color.Black

    val playerConnection = LocalPlayerConnection.current
    val dualPlayEngine = playerConnection?.dualPlayEngine
    val dualPlayState by (dualPlayEngine?.state ?: flowOf(null)).collectAsState(null)
    val isDualPlaySingle = dualPlayState?.enabled == true && dualPlayState?.splitViewActive != true

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            val liveProgress = playbackProgress
            val liveLyricClick = onLyricLineClick
            if (liveProgress != null && liveLyricClick != null) {
                PlayerLiveLyricLine(
                    state = state,
                    playbackProgress = liveProgress,
                    onClick = liveLyricClick,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }

            // Клик по треку -> Открыть альбом
            var lastTrackClickTime by remember { mutableLongStateOf(0L) }
            val trackInteraction = remember { MutableInteractionSource() }
            val isTrackPressed by trackInteraction.collectIsPressedAsState()
            val trackScale by animateFloatAsState(
                targetValue = if (isTrackPressed) 0.97f else 1f,
                animationSpec = tween(120),
                label = "TrackClickBounce"
            )

            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = if (enabled) trackScale else 1f
                        scaleY = if (enabled) trackScale else 1f
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .clip(RoundedCornerShape(4.dp))
                    .then(
                        if (enabled) {
                            Modifier.clickable(
                                interactionSource = trackInteraction,
                                indication = null
                            ) {
                        val now = System.currentTimeMillis()
                        if (now - lastTrackClickTime > 450L) {
                            lastTrackClickTime = now
                            onAction(PlayerAction.OpenAlbum)
                        }
                    }
                } else Modifier
            )
            ) {
                MarqueeText(
                    text = title,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        shadow = SoftTextShadow
                    ),
                    maxLines = 1,
                    modifier = Modifier,
                    isVisible = isVisible
                )
            }

            // Клик по артисту -> Открыть артиста
            var lastArtistClickTime by remember { mutableLongStateOf(0L) }
            val artistInteraction = remember { MutableInteractionSource() }
            val isArtistPressed by artistInteraction.collectIsPressedAsState()
            val artistScale by animateFloatAsState(
                targetValue = if (isArtistPressed) 0.97f else 1f,
                animationSpec = tween(120),
                label = "ArtistClickBounce"
            )

            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .graphicsLayer {
                        scaleX = if (enabled) artistScale else 1f
                        scaleY = if (enabled) artistScale else 1f
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .clip(RoundedCornerShape(4.dp))
                    .then(
                        if (enabled) {
                            Modifier.clickable(
                                interactionSource = artistInteraction,
                                indication = null
                            ) {
                        val now = System.currentTimeMillis()
                        if (now - lastArtistClickTime > 450L) {
                            lastArtistClickTime = now
                            onAction(PlayerAction.OpenArtist)
                        }
                    }
                } else Modifier
            )
            ) {
                MarqueeText(
                    text = artist,
                    style = TextStyle(
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 16.sp,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        shadow = SoftTextShadow
                    ),
                    maxLines = 1,
                    modifier = Modifier,
                    isVisible = isVisible
                )
            }

        }

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (earButtons != null) {
                earButtons()
            } else if (state.isImmersiveEnabled && isDualPlaySingle) {
                FullPlayerToolbarEarButtons(
                    currentEar = dualPlayState?.earSelectionA,
                    onEarSelected = { ear ->
                        if (dualPlayState?.earSelectionA != ear) {
                            dualPlayEngine?.setEarA(ear)
                        }
                    },
                    circleSize = 26.dp,
                    gap = 3.dp,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }

            var lastScriptSnapshot by remember { mutableStateOf<KineticScriptSwitcherSnapshot?>(null) }
            if (kineticScriptSwitcher != null) {
                lastScriptSnapshot = kineticScriptSwitcher
            }
            AnimatedVisibility(
                visible = kineticScriptSwitcher != null && enabled,
                enter = fadeIn(tween(180)) + expandHorizontally(expandFrom = Alignment.End),
                exit = fadeOut(tween(160)) + shrinkHorizontally(shrinkTowards = Alignment.End),
                modifier =
                    Modifier
                        .padding(start = 6.dp)
                        .graphicsLayer {
                            if (likeFractionProvider != null) {
                                val p = (likeFractionProvider.invoke() / 0.45f).coerceIn(0f, 1f)
                                alpha = (1f - p).coerceIn(0f, 1f)
                            }
                        },
            ) {
                val activeSnapshot = kineticScriptSwitcher ?: lastScriptSnapshot
                if (activeSnapshot != null) {
                    KineticScriptActionButton(snapshot = activeSnapshot)
                }
            }

            // Кнопка лайка
            var lastLikeClickTime by remember { mutableLongStateOf(0L) }

            val porcelainEcho by animateColorAsState(
                targetValue = resolvePorcelainAccent(Color(state.vibrantColor)),
                animationSpec = tween(500),
                label = "MetadataPorcelainEcho",
            )
            val heartColor by animateColorAsState(
                targetValue = if (state.isLiked) porcelainEcho else Color.White.copy(alpha = if (likeEnabled) 0.68f else 0.38f),
                animationSpec = tween(300),
                label = "MetadataHeartColor"
            )

            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (isPressed) 0.85f else 1f,
                label = "LikeBounce"
            )

            val resolvedLikeEnabled = enabled && likeEnabled

            Box(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = if (resolvedLikeEnabled) scale else 1f
                        scaleY = if (resolvedLikeEnabled) scale else 1f
                        if (likeFractionProvider != null) {
                            val p = (likeFractionProvider.invoke() / 0.45f).coerceIn(0f, 1f)
                            alpha = (1f - p).coerceIn(0f, 1f)
                        } else if (!likeEnabled) {
                            alpha = 0.38f
                        }
                    }
                    .clip(CircleShape)
                    .then(
                        if (resolvedLikeEnabled) {
                            Modifier.clickable(
                                interactionSource = interactionSource,
                                indication = null
                            ) {
                        val now = System.currentTimeMillis()
                        if (now - lastLikeClickTime > 450L) {
                            lastLikeClickTime = now
                            onAction(PlayerAction.Like)
                        }
                    }
                } else Modifier
            ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = if (state.isLiked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline),
                    contentDescription = null,
                    tint = heartColor,
                    modifier = Modifier.size(30.dp)
                )
            }

            if (state.isImmersiveEnabled) {
                var lastMoreClickTime by remember { mutableLongStateOf(0L) }
                val moreInteractionSource = remember { MutableInteractionSource() }
                val isMorePressed by moreInteractionSource.collectIsPressedAsState()
                val moreScale by animateFloatAsState(
                    targetValue = if (isMorePressed) 0.85f else 1f,
                    label = "MetadataMoreBounce"
                )

                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(48.dp)
                        .graphicsLayer {
                            scaleX = if (enabled) moreScale else 1f
                            scaleY = if (enabled) moreScale else 1f
                        }
                        .clip(CircleShape)
                        .then(
                            if (enabled) {
                                Modifier.clickable(
                                    interactionSource = moreInteractionSource,
                                    indication = null
                                ) {
                            val now = System.currentTimeMillis()
                            if (now - lastMoreClickTime > 450L) {
                                lastMoreClickTime = now
                                haptics.click()
                                onMoreClick()
                            }
                        }
                    } else Modifier
                ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_more),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
