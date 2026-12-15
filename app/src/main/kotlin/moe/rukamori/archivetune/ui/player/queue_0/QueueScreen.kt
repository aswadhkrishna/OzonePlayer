/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.queue_0

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.media3.common.Timeline
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.CropThumbnailToSquareKey
import moe.rukamori.archivetune.constants.EnableHapticFeedbackKey
import moe.rukamori.archivetune.playback.queue.SongVibe
import moe.rukamori.archivetune.playback.queue.VibeLockMode
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.QueueUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.LocalOzoneColors
import moe.rukamori.archivetune.ui.theme.darkOzoneColorScheme
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard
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
    var showVibeSelectorSheet by remember { mutableStateOf(false) }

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
                    QueueVibePillBar(
                        lockMode = state.vibeLockMode,
                        detectedVibe = state.detectedSessionVibe,
                        onClick = {
                            haptics.click()
                            showVibeSelectorSheet = true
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

                if (showVibeSelectorSheet) {
                    QueueVibeSelectorDialog(
                        currentMode = state.vibeLockMode,
                        onSelectMode = { mode ->
                            haptics.click()
                            onAction(PlayerAction.SetVibeLockMode(mode))
                            showVibeSelectorSheet = false
                        },
                        onDismiss = { showVibeSelectorSheet = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueVibePillBar(
    lockMode: VibeLockMode,
    detectedVibe: SongVibe?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when (lockMode) {
        VibeLockMode.AUTO_SMART -> {
            if (detectedVibe != null && detectedVibe != SongVibe.NEUTRAL) {
                stringResource(R.string.vibe_pill_auto_detected, detectedVibe.displayLabel)
            } else {
                stringResource(R.string.vibe_pill_auto)
            }
        }
        VibeLockMode.MELODY_CHILL -> stringResource(R.string.vibe_pill_melody_lock)
        VibeLockMode.PARTY_BEAST -> stringResource(R.string.vibe_pill_party_lock)
        VibeLockMode.OFF -> stringResource(R.string.vibe_pill_off)
    }

    val isOff = lockMode == VibeLockMode.OFF
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (isOff) 0.04f else 0.08f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (isOff) 0.08f else 0.14f),
                    shape = CircleShape,
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.auto_awesome),
                contentDescription = null,
                tint = Color.White.copy(alpha = if (isOff) 0.42f else 0.85f),
                modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = Color.White.copy(alpha = if (isOff) 0.54f else 0.90f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                painter = painterResource(R.drawable.expand_more),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.50f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun QueueVibeSelectorDialog(
    currentMode: VibeLockMode,
    onSelectMode: (VibeLockMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val font = LocalArchiveTuneFontFamily.current
    val panelShape = remember { RoundedCornerShape(SettingsDimensions.BottomSheetCornerRadius) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = SettingsDimensions.BottomSheetHorizontalPadding)
                .padding(bottom = 28.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .ozoneGlassCard(
                        shape = panelShape,
                        backgroundColor = Color(0xFF141416),
                        borderColor = Color.White.copy(alpha = 0.12f),
                        strokeWidth = SettingsDimensions.GlassBorderThickness,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    text = stringResource(R.string.vibe_mode_sheet_title),
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = font,
                    modifier = Modifier.padding(bottom = 12.dp),
                )

                val options = listOf(
                    Triple(VibeLockMode.AUTO_SMART, stringResource(R.string.vibe_mode_auto_title), stringResource(R.string.vibe_mode_auto_desc)),
                    Triple(VibeLockMode.MELODY_CHILL, stringResource(R.string.vibe_mode_melody_title), stringResource(R.string.vibe_mode_melody_desc)),
                    Triple(VibeLockMode.PARTY_BEAST, stringResource(R.string.vibe_mode_party_title), stringResource(R.string.vibe_mode_party_desc)),
                    Triple(VibeLockMode.OFF, stringResource(R.string.vibe_mode_off_title), stringResource(R.string.vibe_mode_off_desc)),
                )

                options.forEachIndexed { idx, (mode, title, subtitle) ->
                    val selected = currentMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = if (selected) 0.10f else 0.04f))
                            .clickable { onSelectMode(mode) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            Text(
                                text = subtitle,
                                color = Color.White.copy(alpha = 0.60f),
                                fontSize = 12.sp,
                            )
                        }
                        if (selected) {
                            Icon(
                                painter = painterResource(R.drawable.check),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (idx < options.lastIndex) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}
