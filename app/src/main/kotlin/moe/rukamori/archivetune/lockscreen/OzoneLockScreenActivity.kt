/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lockscreen

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LiveWallpaperMode
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.ui.component.lyrics.BookHighlightLyricsView
import moe.rukamori.archivetune.ui.component.lyrics.GardenChapterThemes
import moe.rukamori.archivetune.ui.component.lyrics.TypeGardenLyricsView
import moe.rukamori.archivetune.ui.component.lyrics.buildSyncedLyrics
import moe.rukamori.archivetune.ui.component.lyrics.computeGardenChapterIndices
import moe.rukamori.archivetune.ui.component.lyrics.gardenIndexOfActiveLine
import moe.rukamori.archivetune.ui.component.lyrics.gardenRetainedLineIndex
import moe.rukamori.archivetune.wallpaper.LyricsWallpaperBridge
import moe.rukamori.archivetune.wallpaper.WallpaperPlaybackSnapshot

private val BookHighlightLockPaperColor = Color(0xFFECEFF3)
private val BookHighlightLockTextColor = Color(0xFF0E1117)
private val BookHighlightLockStemColor = Color(0xFF3E4C3A)
private val BookHighlightLockRoseColor = Color(0xFFFFE854)
private val BookHighlightLockLineColor = Color(0xFF14181F)
private const val SAMPLE_PREVIEW_LOOP_MS = 28_000L

private val SampleLockScreenEntries: List<LyricsEntry> =
    listOf(
        LyricsEntry(time = 0L, text = "Midnight petals open slowly in the dark"),
        LyricsEntry(time = 3_400L, text = "Golden ink across the quiet windowpane"),
        LyricsEntry(time = 7_200L, text = "Every chord remembers where the garden grew"),
        LyricsEntry(time = 11_000L, text = "Hold this chorus till the morning finds the room"),
        LyricsEntry(time = 15_800L, text = "Pages turn beneath a warm and silver glow"),
        LyricsEntry(time = 19_600L, text = "Roses trace the margin line by quiet line"),
        LyricsEntry(time = 23_500L, text = "Stay awake until the melody lets go"),
    )

/**
 * Full-screen aesthetic music lock screen hosting edge-to-edge Type Garden or Book Highlight
 * synced lyrics framed inside the middle safe zone, adaptive status bar contrast,
 * [BotanicalClockOverlay] with optional frosted notification pills, chapter-adaptive
 * [LockScreenMiniPlayerCapsule], and swipe-up keyguard dismiss.
 */
class OzoneLockScreenActivity : ComponentActivity() {
    private var isPreviewModeState by mutableStateOf(false)
    private var isActivityStartedState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isPreviewModeState = intent?.getBooleanExtra(EXTRA_PREVIEW_MODE, false) ?: false

        configureLockScreenWindow()

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        isActivityStartedState = true
                        LyricsWallpaperBridge.setLockScreenActive(true)
                        MusicLockScreenController.notifyUiVisibility(true)
                        MusicLockScreenController.requestSyncSnapshot()
                    }
                    Lifecycle.Event.ON_STOP -> {
                        isActivityStartedState = false
                        LyricsWallpaperBridge.setLockScreenActive(false)
                        MusicLockScreenController.notifyUiVisibility(false)
                    }
                    else -> Unit
                }
            },
        )

        setContent {
            val snapshot by LyricsWallpaperBridge.snapshot.collectAsState()
            val config by MusicLockScreenController.config.collectAsState()
            val notifications by LockNotificationBridge.notifications.collectAsState()

            LaunchedEffect(isPreviewModeState) {
                MusicLockScreenController.dismissSignal.collect {
                    if (!isPreviewModeState && !isFinishing && !isDestroyed) {
                        finishWithoutAnimation()
                    }
                }
            }

            CompositionLocalProvider(
                LocalAnimationsDisabled provides !isActivityStartedState,
            ) {
                LockScreenRoot(
                    snapshot = snapshot,
                    config = config,
                    notifications = notifications,
                    isPreviewMode = isPreviewModeState,
                    isActive = isActivityStartedState,
                    onUpdateSystemBarsLight = ::applySystemBarAppearance,
                    onRequestUnlock = { onUnlockedAction, onCancelled ->
                        requestUnlockOrClose(
                            onUnlocked = onUnlockedAction,
                            onCancelled = onCancelled,
                        )
                    },
                    onClosePreview = ::finishWithoutAnimation,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isPreviewModeState = intent.getBooleanExtra(EXTRA_PREVIEW_MODE, false)
    }

    @Suppress("DEPRECATION")
    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }

    private fun applySystemBarAppearance(useDarkIcons: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = useDarkIcons
        controller.isAppearanceLightNavigationBars = useDarkIcons
    }

    private fun requestUnlockOrClose(
        onUnlocked: () -> Unit = {},
        onCancelled: () -> Unit = {},
    ) {
        if (isPreviewModeState) {
            onUnlocked()
            finishWithoutAnimation()
            return
        }
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        if (keyguardManager == null || !keyguardManager.isKeyguardLocked) {
            onUnlocked()
            finishWithoutAnimation()
            return
        }
        keyguardManager.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    onUnlocked()
                    if (!isFinishing && !isDestroyed) {
                        finishWithoutAnimation()
                    }
                }

                override fun onDismissCancelled() {
                    onCancelled()
                }

                override fun onDismissError() {
                    onCancelled()
                }
            },
        )
    }

    @Suppress("DEPRECATION")
    private fun finishWithoutAnimation() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"
    }
}

@Composable
private fun LockScreenRoot(
    snapshot: WallpaperPlaybackSnapshot,
    config: MusicLockScreenConfig,
    notifications: List<LockNotificationItem>,
    isPreviewMode: Boolean,
    isActive: Boolean,
    onUpdateSystemBarsLight: (Boolean) -> Unit,
    onRequestUnlock: (onUnlocked: () -> Unit, onCancelled: () -> Unit) -> Unit,
    onClosePreview: () -> Unit,
) {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val resolvedMode = config.resolvedStyle(snapshot.activePlayerStyle)
    val hasRealTrack = !snapshot.songId.isNullOrBlank() && snapshot.title.isNotBlank()
    val useSampleLyrics = isPreviewMode && snapshot.syncedLines.isEmpty()

    val displayEntries =
        remember(snapshot.syncedLines, useSampleLyrics) {
            if (useSampleLyrics) SampleLockScreenEntries else snapshot.syncedLines
        }
    val syncedModel =
        remember(displayEntries) {
            buildSyncedLyrics(
                entries = displayEntries,
                isTtml = displayEntries.any { !it.words.isNullOrEmpty() },
                romanizationMap = emptyMap(),
            )
        }
    val lines: List<ISyncedLine> = syncedModel.lines

    // Local preview playback controls when in preview mode with no active playback.
    val useSyntheticClock = isPreviewMode && !snapshot.isPlaying
    var previewIsPlaying by remember(isPreviewMode) { mutableStateOf(true) }
    var previewBaseOffsetMs by remember(isPreviewMode) { mutableLongStateOf(0L) }
    var previewAnchorMs by remember(isPreviewMode) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var previewLiked by remember { mutableStateOf(false) }

    var frameClockPosMs by remember { mutableLongStateOf(snapshot.currentPositionMs().coerceAtLeast(0L)) }

    LaunchedEffect(
        isActive,
        snapshot,
        useSyntheticClock,
        previewIsPlaying,
        previewBaseOffsetMs,
        previewAnchorMs,
    ) {
        if (!isActive) return@LaunchedEffect
        if (useSyntheticClock) {
            if (!previewIsPlaying) {
                frameClockPosMs = previewBaseOffsetMs % SAMPLE_PREVIEW_LOOP_MS
                return@LaunchedEffect
            }
            while (true) {
                withFrameNanos {
                    val elapsed = (SystemClock.elapsedRealtime() - previewAnchorMs).coerceAtLeast(0L)
                    frameClockPosMs = (previewBaseOffsetMs + elapsed) % SAMPLE_PREVIEW_LOOP_MS
                }
            }
        } else if (!snapshot.isPlaying) {
            frameClockPosMs = snapshot.currentPositionMs()
            return@LaunchedEffect
        } else {
            while (true) {
                withFrameNanos {
                    frameClockPosMs = snapshot.currentPositionMs(SystemClock.elapsedRealtime())
                }
            }
        }
    }

    val currentPosMs =
        if (snapshot.isPlaying || useSyntheticClock) {
            frameClockPosMs
        } else {
            snapshot.currentPositionMs()
        }
    val chapterMap = remember(lines) { computeGardenChapterIndices(lines) }
    val activeIdx =
        if (lines.isEmpty()) -1
        else gardenIndexOfActiveLine(lines, currentPosMs.toInt())
    val anchorIdx =
        if (activeIdx < 0) -1
        else gardenRetainedLineIndex(lines, activeIdx)
    val chapterIndex =
        if (anchorIdx in chapterMap.indices) chapterMap[anchorIdx]
        else 0
    val targetTheme = GardenChapterThemes[chapterIndex.coerceIn(0, GardenChapterThemes.lastIndex)]

    val isBookMode = resolvedMode == LiveWallpaperMode.BOOK_HIGHLIGHT
    val colorAnimSpec = tween<Color>(durationMillis = 750, easing = FastOutSlowInEasing)

    val animatedBgColor by
        animateColorAsState(
            targetValue = if (isBookMode) BookHighlightLockPaperColor else targetTheme.bg,
            animationSpec = colorAnimSpec,
            label = "LockScreenBg",
        )
    val animatedTextColor by
        animateColorAsState(
            targetValue = if (isBookMode) BookHighlightLockTextColor else targetTheme.text,
            animationSpec = colorAnimSpec,
            label = "LockScreenText",
        )
    val animatedStemColor by
        animateColorAsState(
            targetValue = if (isBookMode) BookHighlightLockStemColor else targetTheme.stem,
            animationSpec = colorAnimSpec,
            label = "LockScreenStem",
        )
    val animatedRoseColor by
        animateColorAsState(
            targetValue = if (isBookMode) BookHighlightLockRoseColor else targetTheme.rose,
            animationSpec = colorAnimSpec,
            label = "LockScreenRose",
        )
    val animatedLineColor by
        animateColorAsState(
            targetValue = if (isBookMode) BookHighlightLockLineColor else targetTheme.line,
            animationSpec = colorAnimSpec,
            label = "LockScreenLine",
        )

    val isLightTheme = animatedBgColor.luminance() > 0.45f
    val view = LocalView.current
    SideEffect {
        if (view.isAttachedToWindow) {
            onUpdateSystemBarsLight(isLightTheme)
        }
    }

    // Swipe-up peel & unlock physics.
    val unlockThresholdPx = with(density) { 112.dp.toPx() }
    val maxDragUpPx = with(density) { 260.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }
    val peelAlpha =
        (1f - (-dragOffsetY.value / maxDragUpPx).coerceIn(0f, 0.72f))
            .coerceIn(0.28f, 1f)

    val effectiveDurationMs =
        if (hasRealTrack && snapshot.durationMs > 0L) snapshot.durationMs
        else SAMPLE_PREVIEW_LOOP_MS
    val effectivePlaying = if (useSyntheticClock) previewIsPlaying else snapshot.isPlaying
    val effectiveLiked = if (hasRealTrack) snapshot.isLiked else previewLiked

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(animatedBgColor)
                .graphicsLayer {
                    translationY = dragOffsetY.value
                    alpha = peelAlpha
                },
    ) {
        // Middle Zone + Full-Bleed Backdrop: lyrics stay strictly inside middle ~50% safe zone (27%..77%).
        if (isBookMode) {
            BookHighlightLyricsView(
                lines = lines,
                playbackPosition = { frameClockPosMs.toInt() },
                onLineClicked = { line ->
                    if (useSyntheticClock) {
                        previewBaseOffsetMs = line.start.toLong().coerceIn(0L, SAMPLE_PREVIEW_LOOP_MS)
                        previewAnchorMs = SystemClock.elapsedRealtime()
                        frameClockPosMs = previewBaseOffsetMs
                    } else {
                        MusicLockScreenController.triggerSeekTo(line.start.toLong())
                    }
                },
                onLinePressed = {},
                safeCenterYFraction = 0.51f,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            TypeGardenLyricsView(
                lines = lines,
                playbackPosition = { frameClockPosMs.toInt() },
                onLineClicked = { line ->
                    if (useSyntheticClock) {
                        previewBaseOffsetMs = line.start.toLong().coerceIn(0L, SAMPLE_PREVIEW_LOOP_MS)
                        previewAnchorMs = SystemClock.elapsedRealtime()
                        frameClockPosMs = previewBaseOffsetMs
                    } else {
                        MusicLockScreenController.triggerSeekTo(line.start.toLong())
                    }
                },
                onLinePressed = {},
                safeTopFraction = 0.27f,
                safeBottomFraction = 0.23f,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Top Zone (~26%): Botanical Editorial Clock + optional Minimal Frosted Notification Pills.
        BotanicalClockOverlay(
            chapterBgColor = animatedBgColor,
            chapterTextColor = animatedTextColor,
            stemColor = animatedStemColor,
            roseColor = animatedRoseColor,
            lineColor = animatedLineColor,
            isLightTheme = isLightTheme,
            resolvedMode = resolvedMode,
            clockGardenEnabled = config.clockGarden,
            showNotifications = config.showNotifications,
            notifications = notifications,
            onNotificationClick = { item ->
                val pending = item.contentIntent
                onRequestUnlock(
                    {
                        try {
                            pending?.send()
                        } catch (_: PendingIntent.CanceledException) {
                        } catch (_: SecurityException) {
                        }
                    },
                    {},
                )
            },
            isActive = isActive,
            topActionSlot =
                if (isPreviewMode) {
                    {
                        Row(
                            modifier =
                                Modifier
                                    .clip(CircleShape)
                                    .background(animatedTextColor.copy(alpha = 0.12f))
                                    .border(1.dp, animatedTextColor.copy(alpha = 0.24f), CircleShape)
                                    .clickable(onClick = onClosePreview)
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = null,
                                tint = animatedTextColor,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.lock_screen_preview_exit),
                                color = animatedTextColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                } else {
                    null
                },
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // Bottom Zone (~22%): Chapter-Adaptive Frosted Mini-Player Capsule + Swipe-Up Unlock Handle.
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to animatedBgColor.copy(alpha = 0.44f),
                        ),
                    )
                    .pointerInput(unlockThresholdPx, maxDragUpPx) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                coroutineScope.launch {
                                    if (-dragOffsetY.value >= unlockThresholdPx) {
                                        dragOffsetY.animateTo(
                                            targetValue = -maxDragUpPx,
                                            animationSpec = tween(durationMillis = 180),
                                        )
                                        onRequestUnlock(
                                            {},
                                            {
                                                coroutineScope.launch {
                                                    dragOffsetY.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = tween(durationMillis = 220),
                                                    )
                                                }
                                            },
                                        )
                                    } else {
                                        dragOffsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = tween(durationMillis = 220),
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                coroutineScope.launch {
                                    dragOffsetY.animateTo(0f, tween(durationMillis = 220))
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                coroutineScope.launch {
                                    val next = (dragOffsetY.value + dragAmount).coerceIn(-maxDragUpPx, 0f)
                                    dragOffsetY.snapTo(next)
                                }
                            },
                        )
                    }
                    .navigationBarsPadding()
                    .padding(top = 12.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LockScreenMiniPlayerCapsule(
                title = snapshot.title,
                artist = snapshot.artist,
                artworkUrl = snapshot.artworkUrl,
                isPlaying = effectivePlaying,
                isLiked = effectiveLiked,
                positionMs = currentPosMs,
                durationMs = effectiveDurationMs,
                resolvedMode = resolvedMode,
                chapterBgColor = animatedBgColor,
                chapterRoseColor = animatedRoseColor,
                isLightTheme = isLightTheme,
                onPlayPause = {
                    if (hasRealTrack) {
                        MusicLockScreenController.triggerPlayPause()
                    } else if (useSyntheticClock) {
                        if (previewIsPlaying) {
                            previewBaseOffsetMs = frameClockPosMs
                            previewIsPlaying = false
                        } else {
                            previewAnchorMs = SystemClock.elapsedRealtime()
                            previewIsPlaying = true
                        }
                    }
                },
                onSkipNext = {
                    if (hasRealTrack) {
                        MusicLockScreenController.triggerSkipNext()
                    }
                },
                onSkipPrevious = {
                    if (hasRealTrack) {
                        MusicLockScreenController.triggerSkipPrevious()
                    }
                },
                onSeekTo = { posMs ->
                    if (hasRealTrack) {
                        MusicLockScreenController.triggerSeekTo(posMs)
                    } else if (useSyntheticClock) {
                        previewBaseOffsetMs = posMs.coerceIn(0L, SAMPLE_PREVIEW_LOOP_MS)
                        previewAnchorMs = SystemClock.elapsedRealtime()
                        frameClockPosMs = previewBaseOffsetMs
                    }
                },
                onToggleLike = {
                    if (hasRealTrack) {
                        MusicLockScreenController.triggerToggleLike()
                    } else {
                        previewLiked = !previewLiked
                    }
                },
            )

            Row(
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .background(animatedTextColor.copy(alpha = 0.08f))
                        .border(1.dp, animatedTextColor.copy(alpha = 0.16f), CircleShape)
                        .clickable { onRequestUnlock({}, {}) }
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_upward),
                    contentDescription = null,
                    tint = animatedTextColor.copy(alpha = 0.80f),
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.lock_screen_swipe_up_unlock),
                    color = animatedTextColor.copy(alpha = 0.80f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Box(
                modifier =
                    Modifier
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(animatedTextColor.copy(alpha = 0.34f)),
            )
        }
    }
}
