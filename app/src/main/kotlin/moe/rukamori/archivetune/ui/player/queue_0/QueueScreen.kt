/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.queue_0

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.media3.common.Timeline
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.CropThumbnailToSquareKey
import moe.rukamori.archivetune.constants.EnableHapticFeedbackKey
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.state.QueueUiState
import moe.rukamori.archivetune.ui.theme.LocalOzoneColors
import moe.rukamori.archivetune.ui.theme.darkOzoneColorScheme
import moe.rukamori.archivetune.utils.rememberPreference
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private const val BackwardPreloadThreshold = 2

internal val Timeline.Window.queueItemKey: Long
    get() =
        (uid.hashCode().toLong() shl Int.SIZE_BITS) xor
            (mediaItem.mediaId.hashCode().toLong() and UInt.MAX_VALUE.toLong())

@Composable
fun QueueScreen(
    state: QueueUiState,
    onAction: (PlayerAction) -> Unit,
    modifier: Modifier = Modifier,
    lazyListState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    queueFractionProvider: () -> Float = { 1f },
    isSheetActive: Boolean = true,
    onReorderStateChange: (Boolean) -> Unit = {},
    onCloseClick: () -> Unit = {},
    showVibePill: Boolean = true,
) {

    val (enableHapticFeedback) = rememberPreference(EnableHapticFeedbackKey, true)
    val (cropToSquare) = rememberPreference(CropThumbnailToSquareKey, false)
    val haptics = rememberOzoneHaptics()
    val hapticView = LocalView.current
    val playerConnection = LocalPlayerConnection.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val itemWidthPx = remember(configuration.screenWidthDp, density) {
        with(density) { (configuration.screenWidthDp.dp - 40.dp).toPx() }
    }

    val mutableQueueWindows = remember { mutableStateListOf<Timeline.Window>() }
    var dragFromKey by remember { mutableStateOf<Any?>(null) }
    var dragToKey by remember { mutableStateOf<Any?>(null) }
    var initialWindowsSnapshot by remember { mutableStateOf<List<Timeline.Window>?>(null) }
    var reorderHandleInUse by remember { mutableStateOf(false) }
    var backwardRequestLatched by remember { mutableStateOf(false) }

    val currentPlayingUid =
        remember(state.currentWindowIndex, state.queueWindows) {
            state.queueWindows.getOrNull(state.currentWindowIndex)?.uid
        }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            if (queueFractionProvider() <= 0.05f) {
                false
            } else {
                val layoutInfo = lazyListState.layoutInfo
                val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index
                lastVisibleIndex != null && lastVisibleIndex >= layoutInfo.totalItemsCount - 3
            }
        }.distinctUntilChanged()
            .collect { shouldLoadMore ->
                if (shouldLoadMore) {
                    playerConnection?.service?.requestQueuePagination()
                }
            }
    }

    val reorderableState =
        rememberReorderableLazyListState(
            lazyListState = lazyListState,
            onMove = { from, to ->
                if (dragFromKey == null) {
                    initialWindowsSnapshot = mutableQueueWindows.toList()
                    dragFromKey = from.key
                }
                dragToKey = to.key
                mutableQueueWindows.add(to.index, mutableQueueWindows.removeAt(from.index))
            },
        )

    val queueActive = rememberUpdatedState(isSheetActive)
    LaunchedEffect(lazyListState) {
        lazyListState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                backwardRequestLatched = false
            }
        }
    }
    val previousPageNestedScroll =
        remember(lazyListState, reorderableState, playerConnection) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                    if (!queueActive.value || reorderableState.isAnyItemDragging || reorderHandleInUse) {
                        return Offset.Zero
                    }
                    val firstVisibleIndex =
                        lazyListState.layoutInfo.visibleItemsInfo.firstOrNull()?.index
                            ?: return Offset.Zero
                    if (firstVisibleIndex > BackwardPreloadThreshold) {
                        backwardRequestLatched = false
                        return Offset.Zero
                    }
                    if (backwardRequestLatched) return Offset.Zero
                    val service = playerConnection?.service ?: return Offset.Zero
                    if (service.previousQueueLoading.value || !service.hasPreviousQueuePage()) {
                        return Offset.Zero
                    }
                    backwardRequestLatched = service.requestPreviousQueuePage()
                    return Offset.Zero
                }
            }
        }

    LaunchedEffect(state.queueWindows) {
        if (!reorderableState.isAnyItemDragging) {
            val isContentIdentical =
                mutableQueueWindows.size == state.queueWindows.size &&
                    mutableQueueWindows.indices.all { i ->
                        mutableQueueWindows[i].queueItemKey == state.queueWindows[i].queueItemKey
                    }
            if (!isContentIdentical) {
                mutableQueueWindows.clear()
                mutableQueueWindows.addAll(state.queueWindows)
            }
        }
    }

    LaunchedEffect(reorderableState.isAnyItemDragging) {
        onReorderStateChange(reorderableState.isAnyItemDragging)
        if (!reorderableState.isAnyItemDragging) {
            val fromKey = dragFromKey
            val toKey = dragToKey
            val snapshot = initialWindowsSnapshot
            if (fromKey != null && toKey != null && fromKey != toKey && snapshot != null) {
                val fromWindow = snapshot.firstOrNull { it.queueItemKey == fromKey }
                val toWindow = snapshot.firstOrNull { it.queueItemKey == toKey }
                if (fromWindow != null && toWindow != null) {
                    onAction(PlayerAction.MoveQueueItem(fromWindow.uid, toWindow.uid))
                }
            }
            dragFromKey = null
            dragToKey = null
            initialWindowsSnapshot = null
        }
    }

    val fadeHeight = 24.dp
    val darkScheme = remember { darkColorScheme() }
    val ozoneColors = remember(darkScheme) { darkOzoneColorScheme(darkScheme) }
    MaterialTheme(colorScheme = darkScheme) {
        CompositionLocalProvider(
            LocalContentColor provides Color.White,
            LocalOzoneColors provides ozoneColors,
        ) {
            val surfaceColor = MaterialTheme.colorScheme.surface


            Column(modifier = modifier.fillMaxSize()) {
                if (showVibePill) {
                    QueueRefreshPillBar(
                        isRefreshing = state.isRefreshingQueue,
                        onClick = {
                            if (!state.isRefreshingQueue) {
                                haptics.click()
                                onAction(PlayerAction.RefreshQueue)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                top = contentPadding.calculateTopPadding(),
                                bottom = 6.dp,
                                start = 20.dp,
                                end = 20.dp,
                            ),
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = lazyListState,
                        userScrollEnabled = !(reorderableState.isAnyItemDragging || reorderHandleInUse),
                        modifier = Modifier.fillMaxSize().nestedScroll(previousPageNestedScroll),
                        contentPadding = PaddingValues(
                            top = if (showVibePill) 4.dp else contentPadding.calculateTopPadding(),
                            bottom = contentPadding.calculateBottomPadding(),
                        ),
                    ) {
                    itemsIndexed(
            items = mutableQueueWindows,
            key = { _, window -> window.queueItemKey },
            contentType = { _, _ -> "queue_item" },
        ) { _, window ->
            ReorderableItem(
                state = reorderableState,
                key = window.queueItemKey,
                modifier = if (reorderableState.isAnyItemDragging) Modifier else Modifier.animateItem(),
            ) { isDragging ->
                val scale by animateFloatAsState(
                    targetValue = if (isDragging) 1.02f else 1f,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    label = "queueItemScale",
                )

                QueueItem(
                    window = window,
                    isActive = currentPlayingUid != null && window.uid == currentPlayingUid,
                    isDragging = isDragging,
                    cropToSquare = cropToSquare,
                    shouldLoadImage = isSheetActive,
                    itemWidthPx = itemWidthPx,
                    isSheetActive = isSheetActive,
                    enableHapticFeedback = enableHapticFeedback,
                    hapticView = hapticView,
                    onPlay = remember(window.uid, onAction) {
                        {
                            haptics.click()
                            onAction(PlayerAction.PlayQueueItem(window.uid))
                        }
                    },
                    onRemove = remember(window.uid, onAction) {
                        {
                            mutableQueueWindows.removeAll { it.uid == window.uid }
                            onAction(PlayerAction.RemoveQueueItem(window.uid))
                        }
                    },
                    dragHandle = {
                        IconButton(
                            onClick = {},
                            modifier =
                                Modifier
                                    .draggableHandle(
                                        onDragStarted = {
                                            reorderHandleInUse = true
                                            onReorderStateChange(true)
                                            if (enableHapticFeedback) {
                                                ViewCompat.performHapticFeedback(
                                                    hapticView,
                                                    HapticFeedbackConstantsCompat.GESTURE_START,
                                                )
                                            }
                                        },
                                        onDragStopped = {
                                            reorderHandleInUse = false
                                            onReorderStateChange(false)
                                            if (enableHapticFeedback) {
                                                ViewCompat.performHapticFeedback(
                                                    hapticView,
                                                    HapticFeedbackConstantsCompat.GESTURE_END,
                                                )
                                            }
                                        },
                                    )
                                    .graphicsLayer { alpha = 0.99f }
                                    .size(40.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.drag_handle),
                                contentDescription = null,
                            )
                        }
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                compositingStrategy =
                                    if (isDragging) CompositingStrategy.Offscreen
                                    else CompositingStrategy.Auto
                            },
                )
                        }
                    }
                    }
                }

            }
        }
    }
}

@Composable
private fun QueueRefreshPillBar(
    isRefreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spinDegrees = if (isRefreshing) {
        val transition = rememberInfiniteTransition(label = "QueueRefreshSpin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "QueueRefreshAngle",
        )
        angle
    } else {
        0f
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = CircleShape,
                )
                .clickable(enabled = !isRefreshing, onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.queue_refresh_cd),
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { rotationZ = spinDegrees },
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.queue_refresh),
                color = Color.White.copy(alpha = 0.90f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
