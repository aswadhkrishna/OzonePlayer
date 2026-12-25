/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.component

import android.widget.Toast
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
import androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING
import androidx.media3.exoplayer.offline.Download.STATE_QUEUED
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.TrackSwipeAction
import moe.rukamori.archivetune.constants.TrackSwipeLeftActionKey
import moe.rukamori.archivetune.constants.TrackSwipeRightActionKey
import moe.rukamori.archivetune.utils.rememberEnumPreference
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SwipeToSongBox(
    modifier: Modifier = Modifier,
    mediaItem: MediaItem,
    contentBackgroundColor: Color? = null,
    isFavorite: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val ctx = LocalContext.current
    val player = LocalPlayerConnection.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offset = remember { mutableStateOf(0f) }
    var armedThreshold by remember { mutableStateOf(false) }

    val (rightAction) = rememberEnumPreference(TrackSwipeRightActionKey, defaultValue = TrackSwipeAction.PLAY_NEXT)
    val (leftAction) = rememberEnumPreference(TrackSwipeLeftActionKey, defaultValue = TrackSwipeAction.ADD_TO_QUEUE)

    val effectiveRight =
        if (rightAction == TrackSwipeAction.TOGGLE_LIKE && onToggleLike == null) {
            TrackSwipeAction.NONE
        } else {
            rightAction
        }
    val effectiveLeft =
        if (leftAction == TrackSwipeAction.TOGGLE_LIKE && onToggleLike == null) {
            TrackSwipeAction.NONE
        } else {
            leftAction
        }

    val threshold = with(density) { 84.dp.toPx() }
    val maxRight = if (effectiveRight != TrackSwipeAction.NONE) threshold * 1.15f else 0f
    val maxLeft = if (effectiveLeft != TrackSwipeAction.NONE) -threshold * 1.15f else 0f
    val resolvedContentBackgroundColor = contentBackgroundColor ?: MaterialTheme.colorScheme.surface

    val dragState =
        rememberDraggableState { delta ->
            val next = (offset.value + delta).coerceIn(maxLeft, maxRight)
            val nowArmed = abs(next) >= threshold
            if (nowArmed && !armedThreshold) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            armedThreshold = nowArmed
            offset.value = next
        }

    fun executeAction(action: TrackSwipeAction) {
        when (action) {
            TrackSwipeAction.PLAY_NEXT -> {
                player?.playNext(listOf(mediaItem))
                Toast.makeText(ctx, R.string.play_next, Toast.LENGTH_SHORT).show()
            }

            TrackSwipeAction.ADD_TO_QUEUE -> {
                player?.addToQueue(listOf(mediaItem))
                Toast.makeText(ctx, R.string.add_to_queue, Toast.LENGTH_SHORT).show()
            }

            TrackSwipeAction.TOGGLE_LIKE -> {
                onToggleLike?.invoke()
                val toastRes = if (isFavorite) R.string.swipe_action_unlike else R.string.swipe_action_like
                Toast.makeText(ctx, toastRes, Toast.LENGTH_SHORT).show()
            }

            TrackSwipeAction.NONE -> Unit
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = effectiveRight != TrackSwipeAction.NONE || effectiveLeft != TrackSwipeAction.NONE,
                    state = dragState,
                    onDragStopped = {
                        val current = offset.value
                        armedThreshold = false
                        when {
                            current >= threshold && effectiveRight != TrackSwipeAction.NONE -> {
                                executeAction(effectiveRight)
                                reset(offset, scope)
                            }

                            current <= -threshold && effectiveLeft != TrackSwipeAction.NONE -> {
                                executeAction(effectiveLeft)
                                reset(offset, scope)
                            }

                            else -> {
                                reset(offset, scope)
                            }
                        }
                    },
                ),
    ) {
        if (offset.value != 0f) {
            val isRightSwipe = offset.value > 0f
            val activeAction = if (isRightSwipe) effectiveRight else effectiveLeft
            val progress = (abs(offset.value) / threshold).coerceIn(0f, 1f)
            val isArmed = progress >= 1f

            val (iconRes, labelRes, bg, tint) =
                when (activeAction) {
                    TrackSwipeAction.PLAY_NEXT ->
                        Quadruple(
                            R.drawable.playlist_play,
                            R.string.play_next,
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                        )

                    TrackSwipeAction.ADD_TO_QUEUE ->
                        Quadruple(
                            R.drawable.queue_music,
                            R.string.add_to_queue,
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                        )

                    TrackSwipeAction.TOGGLE_LIKE ->
                        Quadruple(
                            if (isFavorite) R.drawable.favorite_border else R.drawable.favorite,
                            if (isFavorite) R.string.swipe_action_unlike else R.string.swipe_action_like,
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.onErrorContainer,
                        )

                    TrackSwipeAction.NONE ->
                        Quadruple(
                            R.drawable.queue_music,
                            R.string.swipe_action_none,
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                }

            val align = if (isRightSwipe) Alignment.CenterStart else Alignment.CenterEnd

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 8.dp)
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg.copy(alpha = if (isArmed) 0.96f else 0.55f + progress * 0.35f)),
                contentAlignment = align,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier =
                        Modifier
                            .padding(horizontal = 18.dp)
                            .alpha(0.35f + progress * 0.65f)
                            .scale(if (isArmed) 1.06f else 0.92f + progress * 0.1f),
                ) {
                    if (!isRightSwipe) {
                        Text(
                            text = stringResource(labelRes),
                            color = tint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                    if (isRightSwipe) {
                        Text(
                            text = stringResource(labelRes),
                            color = tint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Box(
            modifier =
                Modifier
                    .offset { IntOffset(offset.value.roundToInt(), 0) }
                    .fillMaxWidth()
                    .background(resolvedContentBackgroundColor),
            content = content,
        )
    }
}

private fun reset(
    offset: MutableState<Float>,
    scope: CoroutineScope,
) {
    scope.launch {
        animate(
            initialValue = offset.value,
            targetValue = 0f,
            animationSpec = tween(durationMillis = 300),
        ) { value, _ -> offset.value = value }
    }
}

data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)

@Composable
fun ItemFavoriteBadge(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.favorite),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier =
            modifier
                .size(18.dp)
                .padding(end = 2.dp),
    )
}

@Composable
fun ItemLibraryBadge(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.library_add_check),
        contentDescription = null,
        modifier =
            modifier
                .size(18.dp)
                .padding(end = 2.dp),
    )
}

@Composable
fun ItemDownloadBadge(
    state: Int?,
    percent: Float = -1f,
    modifier: Modifier = Modifier,
) {
    when (state) {
        STATE_COMPLETED -> {
            Icon(
                painter = painterResource(R.drawable.offline),
                contentDescription = null,
                modifier =
                    modifier
                        .size(18.dp)
                        .padding(end = 2.dp),
            )
        }

        STATE_QUEUED, STATE_DOWNLOADING -> {
            if (percent > 0f) {
                Box(contentAlignment = Alignment.Center, modifier = modifier) {
                    CircularProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Text(
                        text = "${percent.toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                CircularWavyProgressIndicator(
                    modifier =
                        modifier
                            .size(16.dp)
                            .padding(end = 2.dp),
                )
            }
        }

        else -> { /* no icon */ }
    }
}

@Composable
fun ItemExplicitBadge(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.explicit),
        contentDescription = null,
        modifier =
            modifier
                .size(18.dp)
                .padding(end = 2.dp),
    )
}
