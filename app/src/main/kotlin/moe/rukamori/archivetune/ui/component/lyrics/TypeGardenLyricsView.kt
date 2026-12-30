/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import java.lang.Character
import java.text.BreakIterator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.R

/**
 * Type Garden (`TYPE_GARDEN`) kinetic botanical lyrics mode — Phases 1, 2 & 3:
 *
 * - 5 chapter-synced palettes (`Orchid Noir`, `Moss Hibiscus`, `Paper Cosmos`,
 *   `Rose Noir`, `Midnight Indigo`) mapped deterministically from song gaps
 *   (`> 2200ms`) or every 4 lines so seeking always reproduces exact chapters.
 * - Dual continuously rotating corner flowers (`tg_flower_1..5`) anchored at
 *   bottom-left (`+8°/s`) and top-right (`-12°/s`), crossfading + scale-blooming
 *   across chapter transitions, with procedural fallback while decoding.
 * - Auto-fitted editorial serif typography (`18..46.sp`, `~1.90x` line height)
 *   measured unbroken in Unicode isolates (`FSI..PDI` / `RLI..PDI`) so Malayalam,
 *   Tamil, Arabic, and Latin shaping never breaks, revealed via a ~22.dp soft
 *   feathered ink-dissolve alpha mask paired with per-grapheme/word-band kinetic
 *   botanical ink-bloom (`0.78 -> 1.03 -> 1.0` spring scale, `+10.dp -> 0.dp`
 *   float, and luminous petal-tint halo) inside a strict inner safe-zone box.
 * - 3-Pass Procedural Botanical Engine (`GardenLine`, seeded via
 *   Mulberry32): over/under weaving vines (`layer = 0 / 1`), arching word
 *   bridges with space-cut spring recoil, angled thorns, spring-popped leaves
 *   with background-cut center veins, staggered 6-petal spiral roses (78%
 *   behind word cores for legibility), damped birth sway, 8fps hand-drawn
 *   boil, and 320ms outgoing line wither — all zero-GC with pre-allocated
 *   reusable `Path`s / cached `Stroke`s and paused freeze safety.
 * - Phase 3 Foreground Butterfly Flock & Passive Touch Lean: 4 procedural
 *   butterflies with a 3-state flight/perch state machine (`FLUTTERING`,
 *   `FLYING_TO_PERCH` / `PERCHED` onto `wordTopAnchors` or bloomed rose tips,
 *   `TAKEOFF` on line advance/seek) plus non-consuming `PointerEventPass.Initial`
 *   touch lean (`faceTurn` on roses and stem sway toward pointer).
 */
@Composable
internal fun TypeGardenLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    cardCornerRadius: Dp = 0.dp,
    safeTopFraction: Float = 0.15f,
    safeBottomFraction: Float = 0.15f,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val textMeasurer = rememberTextMeasurer()

    var isLifecycleResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> isLifecycleResumed = true
                    Lifecycle.Event.ON_PAUSE -> isLifecycleResumed = false
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var activeIndex by remember(lines) {
        mutableIntStateOf(
            if (lines.isEmpty()) -1
            else gardenIndexOfActiveLine(lines, playbackPosition()),
        )
    }

    LaunchedEffect(lines) {
        snapshotFlow { playbackPosition() }
            .map { pos -> gardenIndexOfActiveLine(lines, pos) }
            .distinctUntilChanged()
            .collect { activeIndex = it }
    }

    val anchorIndex =
        if (lines.isEmpty() || activeIndex < 0) -1
        else gardenRetainedLineIndex(lines, activeIndex)
    val activeLine = if (anchorIndex in lines.indices) lines[anchorIndex] else null

    // Deterministic precomputed chapter index per line (0..4).
    val chapterMap = remember(lines) { computeGardenChapterIndices(lines) }
    val targetChapterIndex =
        if (anchorIndex in chapterMap.indices) chapterMap[anchorIndex] else 0

    // Chapter morph state (750ms palette lerp, 650ms flower crossfade+bloom).
    var settledChapterIndex by remember { mutableIntStateOf(targetChapterIndex) }
    var outgoingChapterIndex by remember { mutableIntStateOf(targetChapterIndex) }
    val themeMorphAnim = remember { Animatable(1f) }
    val flowerMorphAnim = remember { Animatable(1f) }

    LaunchedEffect(targetChapterIndex, animationsDisabled) {
        if (targetChapterIndex == settledChapterIndex) {
            themeMorphAnim.snapTo(1f)
            flowerMorphAnim.snapTo(1f)
            return@LaunchedEffect
        }
        outgoingChapterIndex = settledChapterIndex
        settledChapterIndex = targetChapterIndex
        if (animationsDisabled) {
            themeMorphAnim.snapTo(1f)
            flowerMorphAnim.snapTo(1f)
        } else {
            themeMorphAnim.snapTo(0f)
            flowerMorphAnim.snapTo(0f)
            launch {
                themeMorphAnim.animateTo(
                    1f,
                    tween(durationMillis = 750, easing = FastOutSlowInEasing),
                )
            }
            launch {
                flowerMorphAnim.animateTo(
                    1f,
                    tween(durationMillis = 650, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    // Async decode tg_flower_1..5 (1024x1024 RGBA WebP) on IO with inSampleSize=1 so
    // first frame never drops; procedural blossom fallback renders while loading.
    val flowerBitmaps = remember { mutableStateListOf<ImageBitmap?>(null, null, null, null, null) }
    LaunchedEffect(context) {
        withContext(Dispatchers.IO) {
            val opts =
                BitmapFactory.Options().apply {
                    inSampleSize = 1
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            GardenChapterThemes.forEachIndexed { idx, theme ->
                val decoded =
                    runCatching {
                        BitmapFactory.decodeResource(context.resources, theme.flowerRes, opts)
                            ?.asImageBitmap()
                    }.getOrNull()
                if (decoded != null) {
                    withContext(Dispatchers.Main) {
                        flowerBitmaps[idx] = decoded
                    }
                }
            }
        }
    }

    // Zero-recomposition animation clock state for corner flowers, ink-bloom, flock & touch.
    val clockState = remember { GardenFrameClockState() }
    val flockState = remember { GardenFlockState() }
    val touchState = remember { GardenTouchState() }
    val stageContext = remember { GardenStageContext() }
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)

    LaunchedEffect(lines) {
        clockState.reset()
        touchState.reset()
        flockState.onLinesChanged()
    }

    LaunchedEffect(lines, isLifecycleResumed, animationsDisabled) {
        if (animationsDisabled || !isLifecycleResumed) {
            touchState.reset()
            flockState.ensureInitialized(stageContext.viewportWPx, stageContext.viewportHPx)
            return@LaunchedEffect
        }
        clockState.onLoopRestart()
        while (true) {
            val shouldContinue =
                withFrameNanos { frameNanos ->
                    val nowPosMs = playbackPosition()
                    clockState.stepFrame(
                        frameNanos = frameNanos,
                        playbackPosMs = nowPosMs,
                        animationsDisabled = latestAnimationsDisabled.value,
                        stage = stageContext,
                        flock = flockState,
                        touch = touchState,
                    )
                }
            if (!shouldContinue) break
        }
    }

    // Reusable objects for draw phase (zero per-frame heap allocations).
    val revealCursor = remember { GardenRevealCursor() }
    val outgoingCursor = remember { GardenRevealCursor() }
    val fallbackPetalPath = remember { Path() }
    val drawScratch = remember { GardenDrawScratch() }
    val clickInteractionSource = remember { MutableInteractionSource() }
    val witherAnim = remember { Animatable(0f) }
    val outgoingSnapshot = remember { GardenOutgoingSnapshot() }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        var activeId: PointerId? = null
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val changes = event.changes
                                if (changes.isEmpty()) break
                                if (activeId == null) {
                                    var firstDown: PointerInputChange? = null
                                    for (i in changes.indices) {
                                        if (changes[i].pressed) {
                                            firstDown = changes[i]
                                            break
                                        }
                                    }
                                    if (firstDown != null) {
                                        activeId = firstDown.id
                                        touchState.onTouchMove(firstDown.position.x, firstDown.position.y)
                                    } else {
                                        break
                                    }
                                } else {
                                    var tracked: PointerInputChange? = null
                                    for (i in changes.indices) {
                                        if (changes[i].id == activeId) {
                                            tracked = changes[i]
                                            break
                                        }
                                    }
                                    if (tracked == null || !tracked.pressed) {
                                        touchState.onTouchRelease()
                                        break
                                    } else {
                                        touchState.onTouchMove(tracked.position.x, tracked.position.y)
                                    }
                                }
                            }
                        } finally {
                            touchState.onTouchRelease()
                        }
                    }
                }
                .combinedClickable(
                    interactionSource = clickInteractionSource,
                    indication = null,
                    enabled = activeLine != null,
                    onClick = { activeLine?.let(onLineClicked) },
                    onLongClick = { activeLine?.let(onLinePressed) },
                ),
    ) {
        val viewportW =
            if (maxWidth != Dp.Infinity && maxWidth != Dp.Unspecified && maxWidth > 0.dp) maxWidth else 360.dp
        val viewportH =
            if (maxHeight != Dp.Infinity && maxHeight != Dp.Unspecified && maxHeight > 0.dp) maxHeight else 640.dp
        val viewportWPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val viewportHPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)

        val activeText = activeLine?.lineText()?.trim().orEmpty()
        val measuredLyric =
            remember(
                anchorIndex,
                activeLine,
                activeText,
                viewportWPx,
                viewportHPx,
                safeTopFraction,
                safeBottomFraction,
                density.density,
                density.fontScale,
            ) {
                if (anchorIndex >= 0 && activeLine != null && activeText.isNotBlank()) {
                    measureGardenLyric(
                        textMeasurer = textMeasurer,
                        line = activeLine,
                        rawText = activeText,
                        viewportWPx = viewportWPx,
                        viewportHPx = viewportHPx,
                        safeTopFraction = safeTopFraction,
                        safeBottomFraction = safeBottomFraction,
                        density = density,
                    )
                } else {
                    null
                }
            }

        val currentBotany =
            remember(anchorIndex, measuredLyric, activeLine, viewportWPx, viewportHPx) {
                if (anchorIndex >= 0 && measuredLyric != null && activeLine != null) {
                    buildGardenLine(
                        lineIndex = anchorIndex,
                        line = activeLine,
                        measured = measuredLyric,
                        viewportWPx = viewportWPx,
                        viewportHPx = viewportHPx,
                    )
                } else {
                    null
                }
            }

        // Capture outgoing line + botany when anchorIndex advances (or on seek)
        // so it smoothly withers 1f -> 0f over 320ms behind/alongside the new line.
        val outgoingHolder = remember(lines) { GardenOutgoingTracker() }
        LaunchedEffect(lines) {
            outgoingSnapshot.clear()
            witherAnim.snapTo(0f)
        }
        LaunchedEffect(anchorIndex, measuredLyric, currentBotany, lines, animationsDisabled) {
            val prev = outgoingHolder.currentSnapshot
            outgoingHolder.currentSnapshot =
                if (anchorIndex >= 0 && activeLine != null && measuredLyric != null && currentBotany != null) {
                    GardenActiveSnapshot(
                        anchorIndex = anchorIndex,
                        line = activeLine,
                        measured = measuredLyric,
                        botany = currentBotany,
                    )
                } else {
                    null
                }
            if (prev != null && prev.anchorIndex != anchorIndex) {
                if (animationsDisabled) {
                    outgoingSnapshot.clear()
                    witherAnim.snapTo(0f)
                } else {
                    val curPos = playbackPosition()
                    val outPos =
                        if (curPos >= prev.line.start) curPos
                        else maxOf(prev.line.end, prev.line.start + 2500)
                    outgoingSnapshot.copyFrom(prev, outPos)
                    try {
                        witherAnim.snapTo(1f)
                        witherAnim.animateTo(
                            0f,
                            tween(durationMillis = 320, easing = FastOutSlowInEasing),
                        )
                    } finally {
                        outgoingSnapshot.clear()
                    }
                }
            }
        }

        val topScrimPx = with(density) { 124.dp.toPx() }
        val revealFeatherPx = with(density) { 22.dp.toPx() }
        val bloomFloatPx = with(density) { 10.dp.toPx() }
        val butterflyBaseSizePx = with(density) { 13.5.dp.toPx() }

        SideEffect {
            stageContext.lines = lines
            stageContext.anchorIndex = anchorIndex
            stageContext.activeLine = activeLine
            stageContext.measured = measuredLyric
            stageContext.botany = currentBotany
            stageContext.viewportWPx = viewportWPx
            stageContext.viewportHPx = viewportHPx
            stageContext.butterflyBaseSizePx = butterflyBaseSizePx
        }
        val topScrimDarkBrush =
            remember(topScrimPx) {
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.14f),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = topScrimPx,
                )
            }
        val topScrimLightBrush =
            remember(topScrimPx) {
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.22f),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = topScrimPx,
                )
            }
        val cardShape =
            remember(cardCornerRadius) {
                if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
            }
        val emptyMotifStroke =
            remember(density) {
                Stroke(width = with(density) { 1.5.dp.toPx() })
            }

        // Inner Clipped Stage: chapter background, background/foreground botany, and ink-bloom lyrics
        // remain cleanly framed inside the card border (`cardShape`).
        Canvas(modifier = Modifier.fillMaxSize().clip(cardShape)) {
            // Tick draw invalidation smoothly while frame clock advances.
            clockState.framePulse.floatValue

            val colorT = themeMorphAnim.value.coerceIn(0f, 1f)
            val prevTheme = GardenChapterThemes[outgoingChapterIndex.coerceIn(0, GardenChapterThemes.lastIndex)]
            val curTheme = GardenChapterThemes[settledChapterIndex.coerceIn(0, GardenChapterThemes.lastIndex)]

            val bgColor = lerp(prevTheme.bg, curTheme.bg, colorT)
            val textColor = lerp(prevTheme.text, curTheme.text, colorT)
            val stemColor = lerp(prevTheme.stem, curTheme.stem, colorT)
            val roseColor = lerp(prevTheme.rose, curTheme.rose, colorT)
            val lineColor = lerp(prevTheme.line, curTheme.line, colorT)

            // Pass 1: Seamless chapter background + protective header scrim.
            drawRect(color = bgColor)

            // Subtle top protective gradient behind the floating header capsule,
            // strengthened on the light Paper Cosmos chapter for clean pill contrast.
            val isLightBg = bgColor.luminance() > 0.45f
            drawRect(
                brush = if (isLightBg) topScrimLightBrush else topScrimDarkBrush,
                size = Size(size.width, topScrimPx),
            )

            if (lines.isEmpty()) {
                // Keep subtle thematic ring motif if track has no synced lines.
                drawCircle(
                    color = stemColor.copy(alpha = 0.14f),
                    radius = size.minDimension * 0.12f,
                    center = Offset(size.width / 2f, size.height * 0.46f),
                    style = emptyMotifStroke,
                )
                drawCircle(
                    color = roseColor.copy(alpha = 0.22f),
                    radius = size.minDimension * 0.03f,
                    center = Offset(size.width / 2f, size.height * 0.46f),
                )
            }

            // Compute frame-synchronized reveal cursors & touch geometry.
            val nowPosMs = playbackPosition()
            val boilTick =
                if (animationsDisabled) 0
                else (clockState.playElapsedMs / 120L).toInt()
            val breezeSec = if (animationsDisabled) 0f else clockState.idleElapsedSec

            val touchWeight = if (animationsDisabled) 0f else touchState.smoothWeight
            val touchX = touchState.smoothX
            val touchY = touchState.smoothY
            val defaultTouchRadiusPx = size.minDimension * 0.42f

            val wither = witherAnim.value.coerceIn(0f, 1f)
            val outMeasured = outgoingSnapshot.measured
            val outBotany = outgoingSnapshot.botany
            val outLine = outgoingSnapshot.line
            val outTimeMs = outgoingSnapshot.frozenPosMs
            val outTouchRadius =
                if (outMeasured != null) maxOf(outMeasured.fontSizePx * 3.8f, defaultTouchRadiusPx) else 0f
            val outTouchLocalX = if (outMeasured != null) touchX - outMeasured.topLeft.x else 0f
            val outTouchLocalY = if (outMeasured != null) touchY - outMeasured.topLeft.y else 0f
            if (wither > 0.005f && outMeasured != null && outBotany != null && outLine != null) {
                computeGardenRevealCursor(
                    measured = outMeasured,
                    line = outLine,
                    nowMs = outTimeMs,
                    animationsDisabled = animationsDisabled,
                    out = outgoingCursor,
                )
            }

            val measured = measuredLyric
            val botany = currentBotany
            val line = activeLine
            val activeTouchRadius =
                if (measured != null) maxOf(measured.fontSizePx * 3.8f, defaultTouchRadiusPx) else 0f
            val activeTouchLocalX = if (measured != null) touchX - measured.topLeft.x else 0f
            val activeTouchLocalY = if (measured != null) touchY - measured.topLeft.y else 0f
            if (measured != null && line != null) {
                computeGardenRevealCursor(
                    measured = measured,
                    line = line,
                    nowMs = nowPosMs,
                    animationsDisabled = animationsDisabled,
                    out = revealCursor,
                )
            }

            // Pass 2: Background Garden Botany (layer == 0 stems, leaves & roses behind text).
            if (wither > 0.005f && outMeasured != null && outBotany != null && outLine != null) {
                translate(left = outMeasured.topLeft.x, top = outMeasured.topLeft.y) {
                    drawGardenBotanyLayer(
                        botany = outBotany,
                        targetLayer = 0,
                        nowMs = outTimeMs,
                        boilTick = boilTick,
                        breezeSec = breezeSec,
                        wither = wither,
                        animationsDisabled = animationsDisabled,
                        touchLocalX = outTouchLocalX,
                        touchLocalY = outTouchLocalY,
                        touchWeight = touchWeight,
                        touchRadiusPx = outTouchRadius,
                        bgColor = bgColor,
                        stemColor = stemColor,
                        roseColor = roseColor,
                        lineColor = lineColor,
                        scratch = drawScratch,
                    )
                }
            }
            if (measured != null && line != null && botany != null) {
                translate(left = measured.topLeft.x, top = measured.topLeft.y) {
                    drawGardenBotanyLayer(
                        botany = botany,
                        targetLayer = 0,
                        nowMs = nowPosMs,
                        boilTick = boilTick,
                        breezeSec = breezeSec,
                        wither = 1f,
                        animationsDisabled = animationsDisabled,
                        touchLocalX = activeTouchLocalX,
                        touchLocalY = activeTouchLocalY,
                        touchWeight = touchWeight,
                        touchRadiusPx = activeTouchRadius,
                        bgColor = bgColor,
                        stemColor = stemColor,
                        roseColor = roseColor,
                        lineColor = lineColor,
                        scratch = drawScratch,
                    )
                }
            }

            // Pass 3: Serif Lyric Typography (outgoing withering text + incoming ink-bloom text).
            if (wither > 0.005f && outMeasured != null && outBotany != null && outLine != null) {
                translate(left = outMeasured.topLeft.x, top = outMeasured.topLeft.y) {
                    drawGardenRevealedText(
                        measured = outMeasured,
                        cursor = outgoingCursor,
                        nowMs = outTimeMs,
                        textColor = textColor.copy(alpha = textColor.alpha * wither),
                        roseColor = roseColor.copy(alpha = roseColor.alpha * wither),
                        featherPx = revealFeatherPx,
                        floatMaxPx = bloomFloatPx,
                        animationsDisabled = animationsDisabled,
                        drawBloom = false,
                        scratch = drawScratch,
                    )
                }
            }
            if (measured != null && line != null) {
                translate(left = measured.topLeft.x, top = measured.topLeft.y) {
                    drawGardenRevealedText(
                        measured = measured,
                        cursor = revealCursor,
                        nowMs = nowPosMs,
                        textColor = textColor,
                        roseColor = roseColor,
                        featherPx = revealFeatherPx,
                        floatMaxPx = bloomFloatPx,
                        animationsDisabled = animationsDisabled,
                        drawBloom = true,
                        scratch = drawScratch,
                    )
                }
            }

            // Pass 4: Foreground Garden Botany (layer == 1 stems, leaves & roses weaving over text).
            if (wither > 0.005f && outMeasured != null && outBotany != null && outLine != null) {
                translate(left = outMeasured.topLeft.x, top = outMeasured.topLeft.y) {
                    drawGardenBotanyLayer(
                        botany = outBotany,
                        targetLayer = 1,
                        nowMs = outTimeMs,
                        boilTick = boilTick,
                        breezeSec = breezeSec,
                        wither = wither,
                        animationsDisabled = animationsDisabled,
                        touchLocalX = outTouchLocalX,
                        touchLocalY = outTouchLocalY,
                        touchWeight = touchWeight,
                        touchRadiusPx = outTouchRadius,
                        bgColor = bgColor,
                        stemColor = stemColor,
                        roseColor = roseColor,
                        lineColor = lineColor,
                        scratch = drawScratch,
                    )
                }
            }
            if (measured != null && line != null && botany != null) {
                translate(left = measured.topLeft.x, top = measured.topLeft.y) {
                    drawGardenBotanyLayer(
                        botany = botany,
                        targetLayer = 1,
                        nowMs = nowPosMs,
                        boilTick = boilTick,
                        breezeSec = breezeSec,
                        wither = 1f,
                        animationsDisabled = animationsDisabled,
                        touchLocalX = activeTouchLocalX,
                        touchLocalY = activeTouchLocalY,
                        touchWeight = touchWeight,
                        touchRadiusPx = activeTouchRadius,
                        bgColor = bgColor,
                        stemColor = stemColor,
                        roseColor = roseColor,
                        lineColor = lineColor,
                        scratch = drawScratch,
                    )
                }
            }
        }

        // Outer Unclipped Overlay: renders ONLY the 2 rotating corner flowers and
        // topmost butterfly flock so petals can spill gracefully outside the card border.
        Canvas(modifier = Modifier.fillMaxSize()) {
            clockState.framePulse.floatValue

            val colorT = themeMorphAnim.value.coerceIn(0f, 1f)
            val flowerT = flowerMorphAnim.value.coerceIn(0f, 1f)
            val prevTheme = GardenChapterThemes[outgoingChapterIndex.coerceIn(0, GardenChapterThemes.lastIndex)]
            val curTheme = GardenChapterThemes[settledChapterIndex.coerceIn(0, GardenChapterThemes.lastIndex)]

            val textColor = lerp(prevTheme.text, curTheme.text, colorT)
            val stemColor = lerp(prevTheme.stem, curTheme.stem, colorT)
            val roseColor = lerp(prevTheme.rose, curTheme.rose, colorT)
            val lineColor = lerp(prevTheme.line, curTheme.line, colorT)

            // Pass 5: Main Rotating Corner Flowers (Bottom-Left Big & Top-Right Small) —
            // anchored across the corners so petals overflow outside the card border without clipping.
            val heroCenter = Offset(size.width * 0.03f, size.height * 0.96f)
            val heroDiameter = size.width * 0.52f
            val accentCenter = Offset(size.width * 0.96f, size.height * 0.04f)
            val accentDiameter = size.width * 0.28f

            val outgoingBmp = flowerBitmaps.getOrNull(outgoingChapterIndex)
            val currentBmp = flowerBitmaps.getOrNull(settledChapterIndex)

            if (outgoingChapterIndex != settledChapterIndex && flowerT < 0.999f) {
                val outAlpha = 1f - flowerT
                val outScale = 1f - 0.12f * flowerT
                drawCornerFlower(
                    bitmap = outgoingBmp,
                    theme = prevTheme,
                    center = heroCenter,
                    diameterPx = heroDiameter,
                    angleDeg = clockState.heroAngleDeg,
                    scale = outScale,
                    alpha = outAlpha,
                    fallbackPath = fallbackPetalPath,
                )
                drawCornerFlower(
                    bitmap = outgoingBmp,
                    theme = prevTheme,
                    center = accentCenter,
                    diameterPx = accentDiameter,
                    angleDeg = clockState.accentAngleDeg,
                    scale = outScale,
                    alpha = outAlpha,
                    fallbackPath = fallbackPetalPath,
                )
            }

            val inAlpha = if (outgoingChapterIndex != settledChapterIndex) flowerT else 1f
            val inScale = if (outgoingChapterIndex != settledChapterIndex) 0.82f + 0.18f * flowerT else 1f
            drawCornerFlower(
                bitmap = currentBmp,
                theme = curTheme,
                center = heroCenter,
                diameterPx = heroDiameter,
                angleDeg = clockState.heroAngleDeg,
                scale = inScale,
                alpha = inAlpha,
                fallbackPath = fallbackPetalPath,
            )
            drawCornerFlower(
                bitmap = currentBmp,
                theme = curTheme,
                center = accentCenter,
                diameterPx = accentDiameter,
                angleDeg = clockState.accentAngleDeg,
                scale = inScale,
                alpha = inAlpha,
                fallbackPath = fallbackPetalPath,
            )

            // Pass 6 (Topmost Foreground): 3-State Ambient & Word-Perching Butterfly Flock.
            drawGardenButterflies(
                flockState = flockState,
                baseSizePx = butterflyBaseSizePx,
                textColor = textColor,
                roseColor = roseColor,
                stemColor = stemColor,
                lineColor = lineColor,
                animationsDisabled = animationsDisabled,
                scratch = drawScratch,
            )
        }
    }
}

internal data class GardenChapterTheme(
    val name: String,
    val bg: Color,
    val text: Color,
    val stem: Color,
    val rose: Color,
    val line: Color,
    @DrawableRes val flowerRes: Int,
)

internal val GardenChapterThemes: List<GardenChapterTheme> =
    listOf(
        GardenChapterTheme(
            name = "Orchid Noir",
            bg = Color(0xFF140A1F),
            text = Color(0xFFFFFFFF),
            stem = Color(0xFF2FB8A6),
            rose = Color(0xFFE63CFF),
            line = Color(0xFFF9D1FF),
            flowerRes = R.drawable.tg_flower_1,
        ),
        GardenChapterTheme(
            name = "Moss Hibiscus",
            bg = Color(0xFF133A2A),
            text = Color(0xFFF6F1E7),
            stem = Color(0xFF7FD18B),
            rose = Color(0xFFFF6B7A),
            line = Color(0xFFFFD6DB),
            flowerRes = R.drawable.tg_flower_2,
        ),
        GardenChapterTheme(
            name = "Paper Cosmos",
            bg = Color(0xFFF3EEE4),
            text = Color(0xFF161214),
            stem = Color(0xFF1C2B8F),
            rose = Color(0xFFA80D32),
            line = Color(0xFFFFD2C4),
            flowerRes = R.drawable.tg_flower_3,
        ),
        GardenChapterTheme(
            name = "Rose Noir",
            bg = Color(0xFF000000),
            text = Color(0xFFFFFFFF),
            stem = Color(0xFF3257FF),
            rose = Color(0xFFFF1400),
            line = Color(0xFFFFB4A8),
            flowerRes = R.drawable.tg_flower_4,
        ),
        GardenChapterTheme(
            name = "Midnight Indigo",
            bg = Color(0xFF0D1B4C),
            text = Color(0xFFFFFFFF),
            stem = Color(0xFF9FB4FF),
            rose = Color(0xFFFFCA58),
            line = Color(0xFFFFE6B8),
            flowerRes = R.drawable.tg_flower_5,
        ),
    )

/**
 * Deterministic chapter assignment across [lines]: advances `0..4` whenever a
 * non-blank musical pause exceeds `2200ms` (`line.start - prevLine.end > 2200`)
 * or every `4` non-blank lines. Precomputed once per [lines] so seeking always
 * lands in the exact same chapter palette and flower species.
 */
internal fun computeGardenChapterIndices(lines: List<ISyncedLine>): IntArray {
    if (lines.isEmpty()) return IntArray(0)
    val result = IntArray(lines.size)
    var chapter = 0
    var linesInChapter = 0
    var prevNonBlankIdx = -1

    for (i in lines.indices) {
        val text = lines[i].lineText().trim()
        if (text.isBlank()) {
            result[i] = chapter
            continue
        }
        if (prevNonBlankIdx >= 0) {
            val prev = lines[prevNonBlankIdx]
            val prevEffectiveEnd =
                if (prev.end > prev.start) prev.end else prev.start + 3500
            val gapMs = lines[i].start - prevEffectiveEnd
            if (gapMs > 2200 || linesInChapter >= 4) {
                chapter = (chapter + 1) % GardenChapterThemes.size
                linesInChapter = 1
            } else {
                linesInChapter++
            }
        } else {
            linesInChapter = 1
        }
        result[i] = chapter
        prevNonBlankIdx = i
    }
    return result
}

private class GardenStageContext {
    var lines: List<ISyncedLine> = emptyList()
    var anchorIndex: Int = -1
    var activeLine: ISyncedLine? = null
    var measured: GardenMeasuredLyric? = null
    var botany: GardenLine? = null
    var viewportWPx: Float = 0f
    var viewportHPx: Float = 0f
    var butterflyBaseSizePx: Float = 36f
}

private class GardenTouchState {
    var targetActive: Boolean = false
    var rawX: Float = 0f
    var rawY: Float = 0f
    var smoothWeight: Float = 0f
    var smoothX: Float = 0f
    var smoothY: Float = 0f
    private var hasSeededPos: Boolean = false

    fun onTouchMove(x: Float, y: Float) {
        rawX = x
        rawY = y
        if (!targetActive || !hasSeededPos) {
            smoothX = x
            smoothY = y
            hasSeededPos = true
        }
        targetActive = true
    }

    fun onTouchRelease() {
        targetActive = false
    }

    fun reset() {
        targetActive = false
        smoothWeight = 0f
        hasSeededPos = false
    }

    fun step(dtSec: Float): Boolean {
        val prevW = smoothWeight
        val prevX = smoothX
        val prevY = smoothY
        if (targetActive) {
            val wAlpha = 1f - exp(-dtSec * 14f)
            val pAlpha = 1f - exp(-dtSec * 18f)
            smoothWeight += (1f - smoothWeight) * wAlpha
            smoothX += (rawX - smoothX) * pAlpha
            smoothY += (rawY - smoothY) * pAlpha
        } else {
            smoothWeight *= exp(-dtSec * 5.5f)
            if (smoothWeight < 0.002f) smoothWeight = 0f
        }
        return targetActive ||
            prevW > 0.002f ||
            smoothWeight > 0.002f ||
            abs(smoothX - prevX) > 0.05f ||
            abs(smoothY - prevY) > 0.05f
    }
}

private class GardenFrameClockState {
    val framePulse = mutableFloatStateOf(0f)
    var heroAngleDeg: Float = 0f
    var accentAngleDeg: Float = 0f
    var idleElapsedSec: Float = 0f
    val playElapsedMs: Long
        get() = playElapsedNs / 1_000_000L

    private var playElapsedNs: Long = 0L
    private var prevFrameNanos: Long = -1L

    fun reset() {
        prevFrameNanos = -1L
    }

    fun onLoopRestart() {
        prevFrameNanos = -1L
    }

    fun stepFrame(
        frameNanos: Long,
        playbackPosMs: Int,
        animationsDisabled: Boolean,
        stage: GardenStageContext,
        flock: GardenFlockState,
        touch: GardenTouchState,
    ): Boolean {
        if (prevFrameNanos < 0L) {
            prevFrameNanos = frameNanos
            flock.ensureInitialized(stage.viewportWPx, stage.viewportHPx)
            return true
        }
        val dtNs = (frameNanos - prevFrameNanos).coerceIn(0L, 100_000_000L)
        prevFrameNanos = frameNanos
        if (animationsDisabled) {
            touch.reset()
            flock.ensureInitialized(stage.viewportWPx, stage.viewportHPx)
            return false
        }
        if (dtNs <= 0L) return true
        val dtSec = dtNs / 1_000_000_000f
        heroAngleDeg = (heroAngleDeg + 8f * dtSec) % 360f
        accentAngleDeg = (accentAngleDeg - 12f * dtSec) % 360f
        idleElapsedSec += dtSec
        playElapsedNs += dtNs
        touch.step(dtSec)
        flock.step(
            dtSec = dtSec,
            nowMs = playbackPosMs,
            breezeSec = idleElapsedSec,
            stage = stage,
            touch = touch,
        )
        framePulse.floatValue = (framePulse.floatValue + 1f) % 10_000f
        return true
    }
}

private fun DrawScope.drawCornerFlower(
    bitmap: ImageBitmap?,
    theme: GardenChapterTheme,
    center: Offset,
    diameterPx: Float,
    angleDeg: Float,
    scale: Float,
    alpha: Float,
    fallbackPath: Path,
) {
    if (alpha <= 0.005f || diameterPx <= 1f || scale <= 0.01f) return
    if (bitmap != null) {
        val fitScale = (diameterPx / bitmap.width.coerceAtLeast(1).toFloat()) * scale
        withTransform({
            translate(center.x, center.y)
            rotate(angleDeg, Offset.Zero)
            scale(fitScale, fitScale, Offset.Zero)
        }) {
            drawImage(
                image = bitmap,
                topLeft = Offset(-bitmap.width / 2f, -bitmap.height / 2f),
                alpha = alpha.coerceIn(0f, 1f),
            )
        }
    } else {
        // Lightweight procedural botanical fallback while IO bitmap decodes (or on failure).
        val r = (diameterPx * 0.44f) * scale
        withTransform({
            translate(center.x, center.y)
            rotate(angleDeg, Offset.Zero)
        }) {
            val petalCount = 6
            for (p in 0 until petalCount) {
                val theta = (p * (2.0 * PI / petalCount)).toFloat()
                val tipX = cos(theta) * r
                val tipY = sin(theta) * r
                val orthoX = -sin(theta) * (r * 0.44f)
                val orthoY = cos(theta) * (r * 0.44f)
                fallbackPath.rewind()
                fallbackPath.moveTo(0f, 0f)
                fallbackPath.cubicTo(
                    tipX * 0.35f + orthoX,
                    tipY * 0.35f + orthoY,
                    tipX * 0.85f + orthoX * 0.65f,
                    tipY * 0.85f + orthoY * 0.65f,
                    tipX,
                    tipY,
                )
                fallbackPath.cubicTo(
                    tipX * 0.85f - orthoX * 0.65f,
                    tipY * 0.85f - orthoY * 0.65f,
                    tipX * 0.35f - orthoX,
                    tipY * 0.35f - orthoY,
                    0f,
                    0f,
                )
                fallbackPath.close()
                drawPath(
                    path = fallbackPath,
                    color = theme.rose.copy(alpha = 0.24f * alpha),
                )
            }
            drawCircle(
                color = theme.line.copy(alpha = 0.32f * alpha),
                radius = r * 0.18f,
                center = Offset.Zero,
            )
        }
    }
}

private data class GardenGraphemeCluster(
    val startOffset: Int,
    val endOffset: Int,
    val visualLine: Int,
    val runIndexOnLine: Int,
    val minLeft: Float,
    val maxRight: Float,
    val lineTop: Float,
    val lineBottom: Float,
    val lineBaseline: Float,
    val isRtl: Boolean,
    val isWhitespace: Boolean,
    val cumWeightStart: Float,
    val cumWeightEnd: Float,
)

private data class GardenLineRunBounds(
    val minLeft: Float,
    val maxRight: Float,
    val isRtl: Boolean,
    val firstClusterBirthMs: Int = 0,
    val lastClusterBirthMs: Int = 0,
    val lastClusterEndMs: Int = 0,
)

private data class GardenBloomBand(
    val visualLine: Int,
    val runIndexOnLine: Int,
    val minLeft: Float,
    val maxRight: Float,
    val lineTop: Float,
    val lineBottom: Float,
    val lineBaseline: Float,
    val isRtl: Boolean,
    val birthMs: Int,
)

private data class GardenSyllableSpan(
    val startMs: Int,
    val endMs: Int,
    val firstCluster: Int,
    val lastCluster: Int,
)

/** Word-top coordinate anchor for Phase 3 butterfly perching. */
internal data class GardenWordAnchor(
    val centerX: Float,
    val topY: Float,
    val lineIndex: Int,
)

private data class GardenMeasuredLyric(
    val layout: TextLayoutResult,
    val topLeft: Offset,
    val fontSizePx: Float,
    val cleanLength: Int,
    val isComplexScript: Boolean,
    val typingFinishMs: Int,
    val clusters: List<GardenGraphemeCluster>,
    val clusterBirths: IntArray,
    val visualLineRuns: List<List<GardenLineRunBounds>>,
    val bloomBands: List<GardenBloomBand>,
    val syllableSpans: List<GardenSyllableSpan>,
    val wordTopAnchors: List<GardenWordAnchor>,
    val wordCoreBoxes: List<Rect>,
    val wordIds: IntArray,
)

private class GardenRevealCursor {
    var activeVisualLine: Int = 0
    var activeRunIndexOnLine: Int = 0
    var revealEdgeX: Float = 0f
    var hasVisibleGlyphs: Boolean = false
}

private const val GARDEN_BLOOM_DURATION_MS = 260f
private const val GARDEN_BLOOM_DURATION_INT = 260

private fun gardenBloomSpring(p: Float): Float {
    if (p <= 0f) return 0f
    if (p >= 1f) return 1f
    // Underdamped spring settling smoothly to 1f at p=1 (cos(1.5*PI) == 0),
    // peaking near ~1.136 so 0.78f + 0.22f * spring hits ~1.03f.
    return 1f - exp(-3.1f * p) * cos(1.5f * PI.toFloat() * p)
}

private fun gardenAllLinesAndWordsFit(
    layout: TextLayoutResult,
    isolatedStr: String,
    wordStarts: List<Int>,
    wordEnds: List<Int>,
    safeTextWidthPx: Float,
): Boolean {
    val tol = safeTextWidthPx + 0.5f
    for (lineIdx in 0 until layout.lineCount) {
        if (layout.getLineRight(lineIdx) - layout.getLineLeft(lineIdx) > tol) {
            return false
        }
    }
    val maxOffset = (isolatedStr.length - 1).coerceAtLeast(0)
    for (wIdx in wordStarts.indices) {
        val wStart = wordStarts[wIdx].coerceIn(0, maxOffset)
        val wEnd = wordEnds[wIdx].coerceIn(wStart, isolatedStr.length)
        if (wEnd <= wStart) continue
        val lastOff = (wEnd - 1).coerceAtLeast(wStart)
        if (layout.getLineForOffset(wStart) != layout.getLineForOffset(lastOff)) {
            return false
        }
        var minL = Float.POSITIVE_INFINITY
        var maxR = Float.NEGATIVE_INFINITY
        for (off in wStart until wEnd) {
            if (Character.isLowSurrogate(isolatedStr[off])) continue
            val box = layout.getBoundingBox(off)
            if (box.left.isFinite() && box.right.isFinite()) {
                minL = minOf(minL, box.left)
                maxR = maxOf(maxR, box.right)
            }
        }
        if (minL.isFinite() && maxR.isFinite() && (maxR - minL) > tol) {
            return false
        }
    }
    return true
}

/**
 * Prepares lyric text for balanced, orphan-free display in Type Garden:
 * - Splits any single unbroken Latin token longer than 16 chars near its midpoint
 *   at a clean vowel/syllable boundary (minimum 4 chars per chunk) so glued
 *   agglutinative romanizations never shrink tiny or wrap 2-letter orphans.
 * - Leaves complex Indic/Arabic scripts untouched so native shaping never breaks.
 */
private fun gardenPrepareDisplayText(
    rawText: String,
    complexScript: Boolean,
): String {
    if (complexScript || rawText.isBlank()) return rawText
    val normalized = rawText.replace(Regex("\\s+"), " ").trim()
    val words = normalized.split(' ')
    val out = ArrayList<String>(words.size + 2)
    for (word in words) {
        if (word.length > 16) {
            out += gardenSplitLongLatinToken(word)
        } else {
            out += word
        }
    }
    return out.joinToString(" ")
}

private fun gardenSplitLongLatinToken(token: String): List<String> {
    if (token.length <= 16) return listOf(token)
    val mid = token.length / 2
    val minPart = 4
    val vowels = "aeiouAEIOU"
    var bestIdx = -1
    var bestDist = Int.MAX_VALUE
    for (i in minPart..(token.length - minPart)) {
        // Prefer breaking right after a vowel (clean open-syllable break for Indic romanizations).
        if (token[i - 1] in vowels && token[i] !in vowels) {
            val d = abs(i - mid)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
    }
    if (bestIdx == -1) {
        bestIdx = mid.coerceIn(minPart, token.length - minPart)
    }
    val left = token.substring(0, bestIdx)
    val right = token.substring(bestIdx)
    val result = mutableListOf<String>()
    if (left.length > 16) result += gardenSplitLongLatinToken(left) else result += left
    if (right.length > 16) result += gardenSplitLongLatinToken(right) else result += right
    return result
}

private fun gardenHasTrailingOrphan(
    layout: TextLayoutResult,
    isolatedStr: String,
): Boolean {
    if (layout.lineCount < 2) return false
    val lastIdx = layout.lineCount - 1
    val s = layout.getLineStart(lastIdx).coerceIn(0, isolatedStr.length)
    val e = layout.getLineEnd(lastIdx, visibleEnd = true).coerceIn(s, isolatedStr.length)
    val lastLineText = isolatedStr.substring(s, e).replace("\u2067", "").replace("\u2068", "").replace("\u2069", "").trim()
    return lastLineText.length in 1..3 && !lastLineText.contains(' ')
}

private fun gardenRebalanceText(text: String): String? {
    val words = text.split(' ').filter { it.isNotEmpty() }
    if (words.size < 3) return null
    val totalLen = text.length
    val targetMid = totalLen / 2
    var bestSplit = -1
    var bestScore = Int.MAX_VALUE
    var acc = 0
    for (i in 0 until words.lastIndex) {
        acc += words[i].length + (if (i > 0) 1 else 0)
        val remaining = totalLen - acc - 1
        if (remaining <= 3) continue
        val score = abs(acc - targetMid)
        if (score < bestScore) {
            bestScore = score
            bestSplit = i
        }
    }
    if (bestSplit < 0) return null
    val first = words.subList(0, bestSplit + 1).joinToString(" ")
    val second = words.subList(bestSplit + 1, words.size).joinToString(" ")
    return "$first\n$second"
}

private fun measureGardenLyric(
    textMeasurer: TextMeasurer,
    line: ISyncedLine,
    rawText: String,
    viewportWPx: Float,
    viewportHPx: Float,
    safeTopFraction: Float,
    safeBottomFraction: Float,
    density: androidx.compose.ui.unit.Density,
): GardenMeasuredLyric {
    val complexScript = containsComplexScript(rawText)
    val displayText = gardenPrepareDisplayText(rawText, complexScript)
    val isRtlPrimary = gardenIsPrimaryStrongRtl(displayText)
    val isolatedStr =
        if (isRtlPrimary) "\u2067$displayText\u2069" else "\u2068$displayText\u2069"
    val annotated = AnnotatedString(isolatedStr)

    // Strict inner safe-zone margins so text never touches card edges or corners.
    val horizontalPaddingPx = maxOf(with(density) { 28.dp.toPx() }, viewportWPx * 0.13f)
    val safeTextWidthPx = (viewportWPx - horizontalPaddingPx * 2f).coerceAtLeast(100f)
    val safeTextWidthInt = safeTextWidthPx.toInt().coerceAtLeast(100)
    val minVerticalPx = with(density) { 36.dp.toPx() }
    val topPaddingPx = maxOf(minVerticalPx, viewportHPx * safeTopFraction.coerceIn(0.08f, 0.45f))
    val bottomPaddingPx = maxOf(minVerticalPx, viewportHPx * safeBottomFraction.coerceIn(0.08f, 0.45f))
    val safeTextHeightPx = (viewportHPx - topPaddingPx - bottomPaddingPx).coerceAtLeast(100f)

    // Collect single-word spans in isolatedStr coordinates (+1 offset) for overflow checks.
    val wordStarts = mutableListOf<Int>()
    val wordEnds = mutableListOf<Int>()
    var wsCount = 0
    var scanIdx = 0
    while (scanIdx < displayText.length) {
        val ch = displayText[scanIdx]
        if (ch.isWhitespace() || ch == '-' || ch == '/') {
            scanIdx++
            continue
        }
        val tokStart = scanIdx
        while (scanIdx < displayText.length) {
            val c = displayText[scanIdx]
            if (c.isWhitespace() || c == '-' || c == '/') break
            scanIdx++
        }
        wordStarts += tokStart + 1
        wordEnds += scanIdx + 1
        if (tokStart == 0 || displayText[tokStart - 1].isWhitespace()) {
            wsCount++
        }
    }

    // Healthy minimum font size: 18.sp in inline square card, 22.sp full-screen.
    val minSp = if (viewportHPx >= with(density) { 520.dp.toPx() }) 22f else 18f

    // Target display size: ~46.sp for short lines down to ~28.sp for multi-line verses,
    // stepping down by 1.5.sp (down to minSp) until block & every word fit safeTextWidth × safeTextHeight.
    val targetStartSp =
        when {
            displayText.length <= 16 && wsCount <= 3 -> 46f
            displayText.length <= 32 && wsCount <= 6 -> 38f
            displayText.length <= 54 && wsCount <= 9 -> 32f
            else -> 28f
        }.coerceAtLeast(minSp)
    var chosenSp = targetStartSp
    var finalFontSp = minSp
    var activeIsolatedStr = isolatedStr
    lateinit var finalLayout: TextLayoutResult
    while (true) {
        val candidate =
            textMeasurer.measure(
                text = annotated,
                style =
                    TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = chosenSp.sp,
                        lineHeight = (chosenSp * 1.90f).sp,
                        letterSpacing = if (complexScript) 0.sp else (-0.4).sp,
                        textAlign = TextAlign.Center,
                    ),
                overflow = TextOverflow.Clip,
                softWrap = true,
                maxLines = 10,
                constraints = Constraints(maxWidth = safeTextWidthInt),
            )
        finalLayout = candidate
        finalFontSp = chosenSp
        val fitsSafeBox =
            candidate.size.width <= safeTextWidthPx + 0.5f &&
                candidate.size.height <= safeTextHeightPx + 0.5f &&
                !candidate.didOverflowWidth &&
                !candidate.didOverflowHeight &&
                gardenAllLinesAndWordsFit(
                    layout = candidate,
                    isolatedStr = isolatedStr,
                    wordStarts = wordStarts,
                    wordEnds = wordEnds,
                    safeTextWidthPx = safeTextWidthPx,
                )
        if (fitsSafeBox || chosenSp <= minSp) {
            break
        }
        chosenSp = (chosenSp - 1.5f).coerceAtLeast(minSp)
    }

    // Anti-orphan rebalancing: if a multi-word wrap leaves a 1–3 char orphan word
    // alone on the last line, try a clean midpoint break if it still fits comfortably.
    var activeDisplayText = displayText
    if (!complexScript && gardenHasTrailingOrphan(finalLayout, isolatedStr)) {
        val balanced = gardenRebalanceText(displayText)
        if (balanced != null) {
            val balIsolated = if (isRtlPrimary) "\u2067$balanced\u2069" else "\u2068$balanced\u2069"
            val balLayout =
                textMeasurer.measure(
                    text = AnnotatedString(balIsolated),
                    style =
                        TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            fontSize = finalFontSp.sp,
                            lineHeight = (finalFontSp * 1.90f).sp,
                            letterSpacing = (-0.4).sp,
                            textAlign = TextAlign.Center,
                        ),
                    overflow = TextOverflow.Clip,
                    softWrap = true,
                    maxLines = 10,
                    constraints = Constraints(maxWidth = safeTextWidthInt),
                )
            if (balLayout.size.width <= safeTextWidthPx + 0.5f &&
                balLayout.size.height <= safeTextHeightPx + 0.5f &&
                !balLayout.didOverflowWidth &&
                !balLayout.didOverflowHeight &&
                !gardenHasTrailingOrphan(balLayout, balIsolated)
            ) {
                finalLayout = balLayout
                activeIsolatedStr = balIsolated
                activeDisplayText = balanced
            }
        }
    }
    val fontSizePx = with(density) { finalFontSp.sp.toPx() }
    val topY =
        if (finalLayout.size.height <= safeTextHeightPx + 0.5f) {
            topPaddingPx + ((safeTextHeightPx - finalLayout.size.height) * 0.45f).coerceAtLeast(0f)
        } else {
            (topPaddingPx + ((safeTextHeightPx - finalLayout.size.height) * 0.5f)).coerceAtLeast(0f)
        }
    val topLeft =
        Offset(
            x = (viewportWPx - finalLayout.size.width) * 0.5f,
            y = topY,
        )

    // Build ordered grapheme clusters using java.text.BreakIterator over activeDisplayText,
    // mapped to +1 offset inside activeIsolatedStr so shaping stays completely unbroken.
    val breaker = BreakIterator.getCharacterInstance()
    breaker.setText(activeDisplayText)
    val rawClusters = mutableListOf<Pair<Int, Int>>()
    var start = breaker.first()
    var end = breaker.next()
    while (end != BreakIterator.DONE) {
        if (end > start) {
            rawClusters += (start + 1) to (end + 1)
        }
        start = end
        end = breaker.next()
    }

    val lineCount = finalLayout.lineCount
    val maxOffset = (activeIsolatedStr.length - 1).coerceAtLeast(0)
    val visualLineRuns = MutableList(lineCount) { mutableListOf<GardenLineRunBounds>() }

    // Weight table for smooth line-level pacing with brief rhythmic beats at spaces.
    val weights = FloatArray(rawClusters.size)
    var totalWeight = 0f
    for (idx in rawClusters.indices) {
        val (sOff, eOff) = rawClusters[idx]
        val ch = activeIsolatedStr[sOff]
        val w =
            when {
                ch.isWhitespace() -> 1.85f
                ch == ',' || ch == '.' || ch == '!' || ch == '?' || ch == ';' || ch == ':' -> 1.45f
                else -> 1.0f
            }
        weights[idx] = w
        totalWeight += w
    }
    if (totalWeight <= 0f) totalWeight = 1f

    val clusters = ArrayList<GardenGraphemeCluster>(rawClusters.size)
    var runningWeight = 0f

    for (idx in rawClusters.indices) {
        val (sOff, eOff) = rawClusters[idx]
        val visLine = finalLayout.getLineForOffset(sOff.coerceIn(0, maxOffset)).coerceIn(0, (lineCount - 1).coerceAtLeast(0))
        val isRtl = finalLayout.getBidiRunDirection(sOff.coerceIn(0, maxOffset)) == ResolvedTextDirection.Rtl
        var minL = Float.POSITIVE_INFINITY
        var maxR = Float.NEGATIVE_INFINITY
        for (off in sOff until eOff) {
            val ch = activeIsolatedStr[off]
            if (Character.isLowSurrogate(ch)) continue
            val box = finalLayout.getBoundingBox(off.coerceIn(0, maxOffset))
            if (box.left.isFinite() && box.right.isFinite()) {
                minL = minOf(minL, box.left)
                maxR = maxOf(maxR, box.right)
            }
        }
        if (!minL.isFinite() || !maxR.isFinite()) {
            val fallbackX = finalLayout.getLineLeft(visLine)
            minL = fallbackX
            maxR = fallbackX
        }
        if (maxR < minL) {
            val tmp = minL
            minL = maxR
            maxR = tmp
        }

        val runsOnLine = visualLineRuns[visLine]
        val lastRun = runsOnLine.lastOrNull()
        val runIdx: Int
        if (lastRun != null && lastRun.isRtl == isRtl) {
            runIdx = runsOnLine.lastIndex
            runsOnLine[runIdx] =
                lastRun.copy(
                    minLeft = minOf(lastRun.minLeft, minL),
                    maxRight = maxOf(lastRun.maxRight, maxR),
                )
        } else {
            runIdx = runsOnLine.size
            runsOnLine += GardenLineRunBounds(minLeft = minL, maxRight = maxR, isRtl = isRtl)
        }

        val wStart = runningWeight / totalWeight
        runningWeight += weights[idx]
        val wEnd = (runningWeight / totalWeight).coerceAtMost(1f)
        val isWs = (sOff until eOff).all { activeIsolatedStr[it].isWhitespace() }

        clusters +=
            GardenGraphemeCluster(
                startOffset = sOff,
                endOffset = eOff,
                visualLine = visLine,
                runIndexOnLine = runIdx,
                minLeft = minL,
                maxRight = maxR,
                lineTop = finalLayout.getLineTop(visLine),
                lineBottom = finalLayout.getLineBottom(visLine),
                lineBaseline = finalLayout.getLineBaseline(visLine),
                isRtl = isRtl,
                isWhitespace = isWs,
                cumWeightStart = wStart,
                cumWeightEnd = wEnd,
            )
    }

    // Build word-sync spans when KaraokeLine syllables are available.
    val syllableSpans = mutableListOf<GardenSyllableSpan>()
    if (line is KaraokeLine && line.syllables.isNotEmpty() && clusters.isNotEmpty()) {
        var searchRawOffset = 0
        for (syllable in line.syllables) {
            val sContent = syllable.content
            if (sContent.isEmpty()) continue
            val matchIdx = activeDisplayText.indexOf(sContent, startIndex = searchRawOffset)
            val spanRawStart: Int
            val spanRawEnd: Int
            if (matchIdx >= 0) {
                spanRawStart = matchIdx + 1
                spanRawEnd = matchIdx + sContent.length + 1
                searchRawOffset = matchIdx + sContent.length
            } else {
                val trimContent = sContent.trim()
                val trimMatch = if (trimContent.isNotEmpty()) activeDisplayText.indexOf(trimContent, startIndex = searchRawOffset) else -1
                if (trimMatch >= 0) {
                    spanRawStart = trimMatch + 1
                    spanRawEnd = trimMatch + trimContent.length + 1
                    searchRawOffset = trimMatch + trimContent.length
                } else {
                    continue
                }
            }
            var firstC = -1
            var lastC = -1
            for (cIdx in clusters.indices) {
                val c = clusters[cIdx]
                if (c.endOffset > spanRawStart && c.startOffset < spanRawEnd) {
                    if (firstC < 0) firstC = cIdx
                    lastC = cIdx
                }
            }
            if (firstC >= 0) {
                val durEnd =
                    if (syllable.end > syllable.start) syllable.end
                    else syllable.start + (sContent.length * 70).coerceIn(180, 750)
                syllableSpans += GardenSyllableSpan(syllable.start, durEnd, firstC, lastC)
            }
        }
    }

    // Extract word-top anchors (for Phase 3 butterflies), word core rects
    // (for rose legibility rule), and per-cluster wordIds (for bridges/cuts).
    val wordAnchors = mutableListOf<GardenWordAnchor>()
    val wordCoreBoxes = mutableListOf<Rect>()
    val wordIds = IntArray(clusters.size) { -1 }
    var currentWordId = 0
    var inWord = false
    var wordMinX = Float.POSITIVE_INFINITY
    var wordMaxX = Float.NEGATIVE_INFINITY
    var wordLineTop = 0f
    var wordLineBottom = 0f
    var wordLineBaseline = 0f
    var wordLine = -1
    fun flushWord() {
        if (wordMinX.isFinite() && wordMaxX > wordMinX) {
            val wordTopY = (wordLineBaseline - fontSizePx * 0.82f).coerceAtLeast(wordLineTop)
            wordAnchors +=
                GardenWordAnchor(
                    centerX = topLeft.x + (wordMinX + wordMaxX) / 2f,
                    topY = topLeft.y + wordTopY,
                    lineIndex = wordLine,
                )
            wordCoreBoxes +=
                Rect(
                    left = wordMinX,
                    top = (wordLineBaseline - fontSizePx * 0.78f).coerceAtLeast(wordLineTop),
                    right = wordMaxX,
                    bottom = (wordLineBaseline + fontSizePx * 0.16f).coerceAtMost(wordLineBottom),
                )
        }
        wordMinX = Float.POSITIVE_INFINITY
        wordMaxX = Float.NEGATIVE_INFINITY
        wordLine = -1
    }
    for (idx in clusters.indices) {
        val c = clusters[idx]
        if (c.isWhitespace) {
            if (inWord) {
                flushWord()
                currentWordId++
                inWord = false
            }
        } else {
            if (wordLine != -1 && wordLine != c.visualLine) {
                flushWord()
                currentWordId++
            }
            inWord = true
            wordIds[idx] = currentWordId
            wordLine = c.visualLine
            wordLineTop = c.lineTop
            wordLineBottom = c.lineBottom
            wordLineBaseline = c.lineBaseline
            wordMinX = minOf(wordMinX, c.minLeft)
            wordMaxX = maxOf(wordMaxX, c.maxRight)
        }
    }
    if (inWord) flushWord()

    val typingFinishMs =
        if (syllableSpans.isNotEmpty()) {
            var maxFinish = line.start
            for (span in syllableSpans) {
                val activeSpanMs = ((span.endMs - span.startMs) * 0.85f).coerceAtLeast(60f)
                val endMs = span.startMs + activeSpanMs.toInt()
                if (endMs > maxFinish) maxFinish = endMs
            }
            maxFinish
        } else {
            val lineDurMs =
                if (line.end > line.start) (line.end - line.start).toFloat()
                else (rawText.length * 65).coerceIn(2200, 4500).toFloat()
            val typingWindowMs = (lineDurMs * 0.70f).coerceIn(420f, 4500f)
            line.start + typingWindowMs.toInt()
        }

    // Precompute cluster birth/end timestamps, run timing spans, and ink-bloom bands.
    val clusterBirths = IntArray(clusters.size)
    val clusterEnds = IntArray(clusters.size)
    computeClusterTimings(
        line = line,
        cleanLength = rawText.length,
        clusters = clusters,
        syllableSpans = syllableSpans,
        outBirths = clusterBirths,
        outEnds = clusterEnds,
    )

    for (lineIdx in visualLineRuns.indices) {
        val runsOnLine = visualLineRuns[lineIdx]
        for (rIdx in runsOnLine.indices) {
            var firstBirth = Int.MAX_VALUE
            var lastBirth = Int.MIN_VALUE
            var lastEnd = Int.MIN_VALUE
            for (cIdx in clusters.indices) {
                val c = clusters[cIdx]
                if (c.visualLine == lineIdx && c.runIndexOnLine == rIdx) {
                    val b = clusterBirths[cIdx]
                    val e = clusterEnds[cIdx]
                    if (b < firstBirth) firstBirth = b
                    if (b > lastBirth) lastBirth = b
                    if (e > lastEnd) lastEnd = e
                }
            }
            if (firstBirth == Int.MAX_VALUE) {
                firstBirth = line.start
                lastBirth = line.start
                lastEnd = line.start
            }
            runsOnLine[rIdx] =
                runsOnLine[rIdx].copy(
                    firstClusterBirthMs = firstBirth,
                    lastClusterBirthMs = lastBirth,
                    lastClusterEndMs = lastEnd,
                )
        }
    }

    val bloomBands = mutableListOf<GardenBloomBand>()
    if (complexScript) {
        // Group contiguous clusters of the same word within a run into unbroken word-bands
        // so Indic conjuncts (e.g. Malayalam/Tamil) and Arabic ligatures stay 100% intact.
        var openBand = false
        var bVisLine = -1
        var bRunIdx = -1
        var bWordId = -1
        var bMinL = 0f
        var bMaxR = 0f
        var bLineTop = 0f
        var bLineBottom = 0f
        var bLineBaseline = 0f
        var bIsRtl = false
        var bBirthMs = 0
        fun flushBloomBand() {
            if (openBand && bMaxR > bMinL) {
                bloomBands +=
                    GardenBloomBand(
                        visualLine = bVisLine,
                        runIndexOnLine = bRunIdx,
                        minLeft = bMinL,
                        maxRight = bMaxR,
                        lineTop = bLineTop,
                        lineBottom = bLineBottom,
                        lineBaseline = bLineBaseline,
                        isRtl = bIsRtl,
                        birthMs = bBirthMs,
                    )
            }
            openBand = false
        }
        for (cIdx in clusters.indices) {
            val c = clusters[cIdx]
            val wId = wordIds[cIdx]
            if (c.isWhitespace || wId < 0) {
                flushBloomBand()
                continue
            }
            if (openBand && bVisLine == c.visualLine && bRunIdx == c.runIndexOnLine && bWordId == wId) {
                bMinL = minOf(bMinL, c.minLeft)
                bMaxR = maxOf(bMaxR, c.maxRight)
                bBirthMs = minOf(bBirthMs, clusterBirths[cIdx])
            } else {
                flushBloomBand()
                openBand = true
                bVisLine = c.visualLine
                bRunIdx = c.runIndexOnLine
                bWordId = wId
                bMinL = c.minLeft
                bMaxR = c.maxRight
                bLineTop = c.lineTop
                bLineBottom = c.lineBottom
                bLineBaseline = c.lineBaseline
                bIsRtl = c.isRtl
                bBirthMs = clusterBirths[cIdx]
            }
        }
        flushBloomBand()
    } else {
        for (cIdx in clusters.indices) {
            val c = clusters[cIdx]
            if (c.isWhitespace || c.maxRight - c.minLeft <= 0.05f) continue
            bloomBands +=
                GardenBloomBand(
                    visualLine = c.visualLine,
                    runIndexOnLine = c.runIndexOnLine,
                    minLeft = c.minLeft,
                    maxRight = c.maxRight,
                    lineTop = c.lineTop,
                    lineBottom = c.lineBottom,
                    lineBaseline = c.lineBaseline,
                    isRtl = c.isRtl,
                    birthMs = clusterBirths[cIdx],
                )
        }
    }

    return GardenMeasuredLyric(
        layout = finalLayout,
        topLeft = topLeft,
        fontSizePx = fontSizePx,
        cleanLength = rawText.length,
        isComplexScript = complexScript,
        typingFinishMs = typingFinishMs,
        clusters = clusters,
        clusterBirths = clusterBirths,
        visualLineRuns = visualLineRuns,
        bloomBands = bloomBands,
        syllableSpans = syllableSpans,
        wordTopAnchors = wordAnchors,
        wordCoreBoxes = wordCoreBoxes,
        wordIds = wordIds,
    )
}

private fun computeGardenRevealCursor(
    measured: GardenMeasuredLyric,
    line: ISyncedLine,
    nowMs: Int,
    animationsDisabled: Boolean,
    out: GardenRevealCursor,
) {
    val clusters = measured.clusters
    if (clusters.isEmpty()) {
        out.hasVisibleGlyphs = false
        return
    }

    val lastIdx = clusters.lastIndex
    if (animationsDisabled) {
        val last = clusters[lastIdx]
        out.activeVisualLine = last.visualLine
        out.activeRunIndexOnLine = last.runIndexOnLine
        out.revealEdgeX = if (last.isRtl) last.minLeft else last.maxRight
        out.hasVisibleGlyphs = true
        return
    }

    var clusterPosFloat = 0f

    val spans = measured.syllableSpans
    if (spans.isNotEmpty()) {
        var resolved = false
        for (span in spans) {
            if (nowMs < span.startMs) {
                clusterPosFloat = span.firstCluster.toFloat()
                resolved = true
                break
            }
            val activeSpanMs = ((span.endMs - span.startMs) * 0.85f).coerceAtLeast(60f)
            if (nowMs < span.startMs + activeSpanMs) {
                val frac = ((nowMs - span.startMs).toFloat() / activeSpanMs).coerceIn(0f, 1f)
                val count = (span.lastCluster - span.firstCluster + 1).coerceAtLeast(1)
                clusterPosFloat = span.firstCluster + frac * count
                resolved = true
                break
            }
        }
        if (!resolved) {
            clusterPosFloat = (lastIdx + 1).toFloat()
        }
    } else {
        val lineDurMs =
            if (line.end > line.start) {
                (line.end - line.start).toFloat()
            } else {
                (measured.cleanLength * 65).coerceIn(2200, 4500).toFloat()
            }
        val typingWindowMs = (lineDurMs * 0.70f).coerceIn(420f, 4500f)
        val rawTypingFrac = ((nowMs - line.start).toFloat() / typingWindowMs).coerceIn(0f, 1f)

        if (rawTypingFrac <= 0f) {
            clusterPosFloat = 0f
        } else if (rawTypingFrac >= 1f) {
            clusterPosFloat = (lastIdx + 1).toFloat()
        } else {
            var matched = false
            for (i in clusters.indices) {
                val c = clusters[i]
                if (rawTypingFrac <= c.cumWeightEnd) {
                    val spanW = (c.cumWeightEnd - c.cumWeightStart).coerceAtLeast(0.0001f)
                    val sub = ((rawTypingFrac - c.cumWeightStart) / spanW).coerceIn(0f, 1f)
                    clusterPosFloat = i + sub
                    matched = true
                    break
                }
            }
            if (!matched) {
                clusterPosFloat = (lastIdx + 1).toFloat()
            }
        }
    }

    if (clusterPosFloat <= 0.001f) {
        val first = clusters.first()
        val startX = if (first.isRtl) first.maxRight else first.minLeft
        out.activeVisualLine = first.visualLine
        out.activeRunIndexOnLine = first.runIndexOnLine
        out.revealEdgeX = startX
        out.hasVisibleGlyphs = false
        return
    }

    val idx = clusterPosFloat.toInt().coerceIn(0, lastIdx)
    val sub = (clusterPosFloat - idx).coerceIn(0f, 1f)
    val cluster = clusters[idx]
    val completedAll = clusterPosFloat >= lastIdx + 0.999f

    val edgeX =
        when {
            completedAll -> if (cluster.isRtl) cluster.minLeft else cluster.maxRight
            measured.isComplexScript -> {
                // Smooth horizontal glide across unbroken Indic/Arabic glyph clusters.
                if (cluster.isRtl) {
                    cluster.maxRight - (cluster.maxRight - cluster.minLeft) * sub
                } else {
                    cluster.minLeft + (cluster.maxRight - cluster.minLeft) * sub
                }
            }
            else -> {
                // Crisp character reveal with subtle fast glide across the active glyph.
                val eased = (sub * 1.45f).coerceIn(0f, 1f)
                if (cluster.isRtl) {
                    cluster.maxRight - (cluster.maxRight - cluster.minLeft) * eased
                } else {
                    cluster.minLeft + (cluster.maxRight - cluster.minLeft) * eased
                }
            }
        }

    out.activeVisualLine = cluster.visualLine
    out.activeRunIndexOnLine = cluster.runIndexOnLine
    out.revealEdgeX = edgeX
    out.hasVisibleGlyphs = true
}

private fun containsComplexScript(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        if (
            code in 0x0600..0x06FF || // Arabic
                code in 0x0750..0x077F || // Arabic Supplement
                code in 0x0900..0x097F || // Devanagari
                code in 0x0B80..0x0BFF || // Tamil
                code in 0x0C00..0x0C7F || // Telugu
                code in 0x0C80..0x0CFF || // Kannada
                code in 0x0D00..0x0D7F || // Malayalam
                code in 0x0E00..0x0E7F // Thai
        ) {
            return true
        }
    }
    return false
}

private fun gardenIsPrimaryStrongRtl(text: String): Boolean {
    for (c in text) {
        when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            else -> continue
        }
    }
    return false
}

/** Last index whose start is at or before [pos]; 0 before the first line, -1 when [lines] is empty. */
internal fun gardenIndexOfActiveLine(
    lines: List<ISyncedLine>,
    pos: Int,
): Int {
    if (lines.isEmpty()) return -1
    if (pos < lines.first().start) return 0
    var active = 0
    for (index in lines.indices) {
        if (lines[index].start <= pos) {
            active = index
        } else {
            break
        }
    }
    return active.coerceIn(0, lines.lastIndex)
}

/** Retained non-blank line for instrumental gaps. */
internal fun gardenRetainedLineIndex(
    lines: List<ISyncedLine>,
    rawIndex: Int,
): Int {
    if (lines.isEmpty()) return -1
    val clamped = rawIndex.coerceIn(0, lines.lastIndex)
    if (lines[clamped].lineText().isNotBlank()) return clamped
    for (index in clamped - 1 downTo 0) {
        if (lines[index].lineText().isNotBlank()) return index
    }
    return 0
}

private fun DrawScope.drawGardenRevealedText(
    measured: GardenMeasuredLyric,
    cursor: GardenRevealCursor,
    nowMs: Int,
    textColor: Color,
    roseColor: Color,
    featherPx: Float,
    floatMaxPx: Float,
    animationsDisabled: Boolean,
    drawBloom: Boolean,
    scratch: GardenDrawScratch,
) {
    val layout = measured.layout
    if (layout.lineCount <= 0 || textColor.alpha <= 0.004f) return

    if (animationsDisabled) {
        drawText(
            textLayoutResult = layout,
            color = textColor,
            topLeft = Offset.Zero,
        )
        return
    }

    if (!cursor.hasVisibleGlyphs) return

    val linePadY = measured.fontSizePx * 0.24f
    val activeVisLine = cursor.activeVisualLine
    val activeRunIdx = cursor.activeRunIndexOnLine
    val bands = measured.bloomBands

    for (lineIdx in 0 until layout.lineCount) {
        if (lineIdx > activeVisLine) break
        val runBounds = measured.visualLineRuns.getOrNull(lineIdx).orEmpty()
        if (runBounds.isEmpty()) continue

        val lineTop = layout.getLineTop(lineIdx)
        val lineBottom = layout.getLineBottom(lineIdx)
        val cTop = (lineTop - linePadY).coerceAtLeast(-linePadY)
        val cBottom = lineBottom + linePadY

        if (lineIdx < activeVisLine) {
            var allLineSettled = true
            for (rIdx in runBounds.indices) {
                val run = runBounds[rIdx]
                val tailDone = (nowMs - run.lastClusterEndMs) >= GARDEN_BLOOM_DURATION_INT
                val bloomDone = !drawBloom || (nowMs - run.lastClusterBirthMs) >= GARDEN_BLOOM_DURATION_INT
                if (!tailDone || !bloomDone) {
                    allLineSettled = false
                    break
                }
            }
            if (allLineSettled) {
                clipRect(
                    left = -24f,
                    top = cTop,
                    right = layout.size.width.toFloat() + 24f,
                    bottom = cBottom,
                ) {
                    drawText(
                        textLayoutResult = layout,
                        color = textColor,
                        topLeft = Offset.Zero,
                    )
                }
                continue
            }
        }

        for (rIdx in runBounds.indices) {
            if (lineIdx == activeVisLine && rIdx > activeRunIdx) break
            val run = runBounds[rIdx]
            val leftPad = if (rIdx == 0) 10f else 1.5f
            val rightPad = if (rIdx == runBounds.lastIndex) 10f else 1.5f
            val rLeft = run.minLeft - leftPad
            val rRight = run.maxRight + rightPad
            if (rRight <= rLeft) continue

            val isPastRun = lineIdx < activeVisLine || rIdx < activeRunIdx
            val tailElapsedMs = (nowMs - run.lastClusterEndMs).coerceAtLeast(0)
            val tailT =
                if (isPastRun || nowMs >= run.lastClusterEndMs) {
                    (tailElapsedMs.toFloat() / GARDEN_BLOOM_DURATION_MS).coerceIn(0f, 1f)
                } else {
                    0f
                }
            val bloomDone = !drawBloom || (nowMs - run.lastClusterBirthMs) >= GARDEN_BLOOM_DURATION_INT

            if (tailT >= 0.999f && bloomDone) {
                clipRect(
                    left = rLeft,
                    top = cTop,
                    right = rRight,
                    bottom = cBottom,
                ) {
                    drawText(
                        textLayoutResult = layout,
                        color = textColor,
                        topLeft = Offset.Zero,
                    )
                }
                continue
            }

            val baseFront: Float
            val transpX: Float
            val opaqueX: Float
            if (!run.isRtl) {
                baseFront = if (isPastRun) run.maxRight else cursor.revealEdgeX.coerceIn(rLeft, run.maxRight)
                val extraSlide = (rRight - run.maxRight) + featherPx
                transpX = baseFront + extraSlide * tailT
                opaqueX = transpX - featherPx
                if (transpX <= rLeft) continue
            } else {
                baseFront = if (isPastRun) run.minLeft else cursor.revealEdgeX.coerceIn(run.minLeft, rRight)
                val extraSlide = (run.minLeft - rLeft) + featherPx
                transpX = baseFront - extraSlide * tailT
                opaqueX = transpX + featherPx
                if (transpX >= rRight) continue
            }

            val needsMask = if (run.isRtl) opaqueX > rLeft else opaqueX < rRight
            val padX = featherPx + measured.fontSizePx * 0.65f
            val padYTop = maxOf(linePadY, measured.fontSizePx * 0.65f)
            val padYBot = maxOf(linePadY, floatMaxPx + measured.fontSizePx * 0.65f)
            val layerBounds =
                Rect(
                    left = rLeft - padX,
                    top = cTop - padYTop,
                    right = rRight + padX,
                    bottom = cBottom + padYBot,
                )

            val canvas = drawContext.canvas
            if (needsMask) {
                canvas.saveLayer(layerBounds, scratch.layerPaint)
            }
            try {
                if (!drawBloom) {
                    clipRect(
                        left = rLeft,
                        top = cTop,
                        right = rRight,
                        bottom = cBottom,
                    ) {
                        drawText(
                            textLayoutResult = layout,
                            color = textColor,
                            topLeft = Offset.Zero,
                        )
                    }
                } else {
                    var firstBandIdx = -1
                    var lastBandIdx = -1
                    var firstNonSettledIdx = -1
                    var settledCount = 0
                    for (bIdx in bands.indices) {
                        val b = bands[bIdx]
                        if (b.visualLine == lineIdx && b.runIndexOnLine == rIdx) {
                            if (firstBandIdx < 0) firstBandIdx = bIdx
                            lastBandIdx = bIdx
                            if (firstNonSettledIdx < 0) {
                                if (nowMs - b.birthMs >= GARDEN_BLOOM_DURATION_INT) {
                                    settledCount++
                                } else {
                                    firstNonSettledIdx = bIdx
                                }
                            }
                        }
                    }

                    if (firstBandIdx >= 0) {
                        if (firstNonSettledIdx < 0) {
                            clipRect(
                                left = rLeft,
                                top = cTop,
                                right = rRight,
                                bottom = cBottom,
                            ) {
                                drawText(
                                    textLayoutResult = layout,
                                    color = textColor,
                                    topLeft = Offset.Zero,
                                )
                            }
                        } else {
                            if (settledCount > 0) {
                                val firstUnsettled = bands[firstNonSettledIdx]
                                if (!run.isRtl) {
                                    val settledRight = firstUnsettled.minLeft.coerceIn(rLeft, rRight)
                                    if (settledRight > rLeft) {
                                        clipRect(
                                            left = rLeft,
                                            top = cTop,
                                            right = settledRight,
                                            bottom = cBottom,
                                        ) {
                                            drawText(
                                                textLayoutResult = layout,
                                                color = textColor,
                                                topLeft = Offset.Zero,
                                            )
                                        }
                                    }
                                } else {
                                    val settledLeft = firstUnsettled.maxRight.coerceIn(rLeft, rRight)
                                    if (rRight > settledLeft) {
                                        clipRect(
                                            left = settledLeft,
                                            top = cTop,
                                            right = rRight,
                                            bottom = cBottom,
                                        ) {
                                            drawText(
                                                textLayoutResult = layout,
                                                color = textColor,
                                                topLeft = Offset.Zero,
                                            )
                                        }
                                    }
                                }
                            }

                            for (bIdx in firstNonSettledIdx..lastBandIdx) {
                                val band = bands[bIdx]
                                if (band.visualLine != lineIdx || band.runIndexOnLine != rIdx) continue
                                val rawElapsed = nowMs - band.birthMs
                                val alreadyCrossed =
                                    if (!run.isRtl) band.minLeft < baseFront - 0.5f
                                    else band.maxRight > baseFront + 0.5f
                                val elapsed =
                                    if (alreadyCrossed) rawElapsed.coerceAtLeast(1) else rawElapsed
                                if (elapsed <= 0) continue

                                val clipL =
                                    if ((!run.isRtl && bIdx == firstBandIdx) || (run.isRtl && bIdx == lastBandIdx)) {
                                        minOf(band.minLeft, rLeft)
                                    } else {
                                        band.minLeft
                                    }
                                val clipR =
                                    if ((!run.isRtl && bIdx == lastBandIdx) || (run.isRtl && bIdx == firstBandIdx)) {
                                        maxOf(band.maxRight, rRight)
                                    } else {
                                        band.maxRight
                                    }
                                if (clipR <= clipL) continue

                                if (elapsed >= GARDEN_BLOOM_DURATION_INT) {
                                    clipRect(
                                        left = clipL,
                                        top = cTop,
                                        right = clipR,
                                        bottom = cBottom,
                                    ) {
                                        drawText(
                                            textLayoutResult = layout,
                                            color = textColor,
                                            topLeft = Offset.Zero,
                                        )
                                    }
                                } else {
                                    val p = (elapsed.toFloat() / GARDEN_BLOOM_DURATION_MS).coerceIn(0f, 1f)
                                    val spring = gardenBloomSpring(p)
                                    val bloomScale = 0.78f + 0.22f * spring
                                    val invP = 1f - p
                                    val floatDy = floatMaxPx * (invP * invP * invP)
                                    val inkColor = lerp(roseColor, textColor, p)
                                    val haloPulse = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                                    val pivotX = (band.minLeft + band.maxRight) * 0.5f
                                    val pivotY =
                                        (band.lineBaseline - measured.fontSizePx * 0.34f)
                                            .coerceIn(band.lineTop, band.lineBottom)

                                    val haloAlpha = 0.22f * haloPulse * textColor.alpha
                                    if (haloAlpha > 0.005f) {
                                        val bandW = band.maxRight - band.minLeft
                                        val haloRx = maxOf(bandW * 0.62f, measured.fontSizePx * 0.62f) * bloomScale
                                        val haloRy = measured.fontSizePx * 0.66f * bloomScale
                                        val haloCenterY = pivotY + floatDy
                                        drawOval(
                                            color = roseColor.copy(alpha = haloAlpha * 0.32f),
                                            topLeft = Offset(pivotX - haloRx * 1.32f, haloCenterY - haloRy * 1.32f),
                                            size = Size(haloRx * 2.64f, haloRy * 2.64f),
                                        )
                                        drawOval(
                                            color = roseColor.copy(alpha = haloAlpha * 0.55f),
                                            topLeft = Offset(pivotX - haloRx * 0.85f, haloCenterY - haloRy * 0.85f),
                                            size = Size(haloRx * 1.70f, haloRy * 1.70f),
                                        )
                                        drawOval(
                                            color = roseColor.copy(alpha = haloAlpha * 0.80f),
                                            topLeft = Offset(pivotX - haloRx * 0.45f, haloCenterY - haloRy * 0.45f),
                                            size = Size(haloRx * 0.90f, haloRy * 0.90f),
                                        )
                                    }

                                    val enterAlpha = (p / 0.22f).coerceIn(0.18f, 1f)
                                    withTransform({
                                        translate(pivotX, pivotY + floatDy)
                                        scale(bloomScale, bloomScale, Offset.Zero)
                                        translate(-pivotX, -pivotY)
                                    }) {
                                        clipRect(
                                            left = clipL,
                                            top = cTop,
                                            right = clipR,
                                            bottom = cBottom,
                                        ) {
                                            drawText(
                                                textLayoutResult = layout,
                                                color = inkColor.copy(alpha = inkColor.alpha * enterAlpha),
                                                topLeft = Offset.Zero,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (needsMask) {
                    if (drawBloom && measured.isComplexScript) {
                        if (!run.isRtl) {
                            val glowStart = transpX - featherPx * 1.5f
                            val glowEnd = transpX.coerceAtLeast(glowStart + 1f)
                            drawRect(
                                brush =
                                    Brush.horizontalGradient(
                                        0f to Color.Transparent,
                                        0.55f to roseColor.copy(alpha = 0.55f * textColor.alpha),
                                        1f to roseColor.copy(alpha = 0.85f * textColor.alpha),
                                        startX = glowStart,
                                        endX = glowEnd,
                                    ),
                                topLeft = Offset(layerBounds.left, layerBounds.top),
                                size = Size(layerBounds.width, layerBounds.height),
                                blendMode = BlendMode.SrcAtop,
                            )
                        } else {
                            val glowStart = transpX
                            val glowEnd = (transpX + featherPx * 1.5f).coerceAtLeast(glowStart + 1f)
                            drawRect(
                                brush =
                                    Brush.horizontalGradient(
                                        0f to roseColor.copy(alpha = 0.85f * textColor.alpha),
                                        0.45f to roseColor.copy(alpha = 0.55f * textColor.alpha),
                                        1f to Color.Transparent,
                                        startX = glowStart,
                                        endX = glowEnd,
                                    ),
                                topLeft = Offset(layerBounds.left, layerBounds.top),
                                size = Size(layerBounds.width, layerBounds.height),
                                blendMode = BlendMode.SrcAtop,
                            )
                        }
                    }

                    if (!run.isRtl) {
                        val gradStart = opaqueX
                        val gradEnd = transpX.coerceAtLeast(gradStart + 1f)
                        drawRect(
                            brush =
                                Brush.horizontalGradient(
                                    0f to Color.Black,
                                    0.33f to Color.Black.copy(alpha = 0.74f),
                                    0.67f to Color.Black.copy(alpha = 0.26f),
                                    1f to Color.Transparent,
                                    startX = gradStart,
                                    endX = gradEnd,
                                ),
                            topLeft = Offset(layerBounds.left, layerBounds.top),
                            size = Size(layerBounds.width, layerBounds.height),
                            blendMode = BlendMode.DstIn,
                        )
                    } else {
                        val gradStart = transpX
                        val gradEnd = opaqueX.coerceAtLeast(gradStart + 1f)
                        drawRect(
                            brush =
                                Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    0.33f to Color.Black.copy(alpha = 0.26f),
                                    0.67f to Color.Black.copy(alpha = 0.74f),
                                    1f to Color.Black,
                                    startX = gradStart,
                                    endX = gradEnd,
                                ),
                            topLeft = Offset(layerBounds.left, layerBounds.top),
                            size = Size(layerBounds.width, layerBounds.height),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                }
            } finally {
                if (needsMask) {
                    canvas.restore()
                }
            }
        }
    }
}

// =============================================================================
// Phase 2: 3-Pass Procedural Botanical Engine (Mulberry32, Vines, Bridges,
// Space-Cut Recoil, Thorns, Spring Leaves, 6-Petal Spiral Roses, 8fps Boil)
// =============================================================================

private class GardenPrng(seed: Int) {
    private var state: Int = seed

    fun nextFloat(): Float {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
        val res = t xor (t ushr 14)
        return (res.toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
    }

    fun range(min: Float, max: Float): Float = min + (max - min) * nextFloat()

    fun intRange(min: Int, maxExclusive: Int): Int {
        val span = (maxExclusive - min).coerceAtLeast(1)
        return (min + (nextFloat() * span).toInt()).coerceIn(min, maxExclusive - 1)
    }
}

private data class GardenWeaveSegment(
    val u0: Float,
    val u1: Float,
    val layer: Int,
    val stroke: Stroke,
)

private data class GardenThorn(
    val u: Float,
    val side: Float,
    val len: Float,
    val layer: Int,
)

private data class GardenLeaf(
    val u: Float,
    val angleOffsetRad: Float,
    val len: Float,
    val width: Float,
    val birthOffsetMs: Int,
    val layer: Int,
    val seed: Int,
)

private data class GardenCurl(
    val layer: Int,
    val direction: Float,
    val radius: Float,
    val turns: Float,
    val stroke: Stroke,
)

private data class GardenRose(
    val x: Float,
    val y: Float,
    val radius: Float,
    val birthMs: Int,
    val layer: Int,
    val turns: Float,
    val baseRotRad: Float,
    val seed: Int,
    val attachedVineIndex: Int,
    val highlightStroke: Stroke,
    val spiralStroke: Stroke,
)

private data class GardenVine(
    val ptsX: FloatArray,
    val ptsY: FloatArray,
    val strokeW: Float,
    val birthMs: Int,
    val growDurMs: Float,
    val swayPhase: Float,
    val segments: List<GardenWeaveSegment>,
    val thorns: List<GardenThorn>,
    val leaves: List<GardenLeaf>,
    val curl: GardenCurl?,
    val seed: Int,
)

private data class GardenBridge(
    val ptsX: FloatArray,
    val ptsY: FloatArray,
    val strokeW: Float,
    val stroke: Stroke,
    val birthMs: Int,
    val growDurMs: Float,
    val segments: List<GardenWeaveSegment>,
    val leaves: List<GardenLeaf>,
    val seed: Int,
)

private data class GardenCutStub(
    val startX: Float,
    val startY: Float,
    val dirX: Float,
    val dirY: Float,
    val maxLen: Float,
    val strokeW: Float,
    val stroke: Stroke,
    val birthMs: Int,
    val cutMs: Int,
    val layer: Int,
    val seed: Int,
)

private class GardenLine(
    val vines: List<GardenVine>,
    val bridges: List<GardenBridge>,
    val cutStubs: List<GardenCutStub>,
    val roses: List<GardenRose>,
)

private data class GardenActiveSnapshot(
    val anchorIndex: Int,
    val line: ISyncedLine,
    val measured: GardenMeasuredLyric,
    val botany: GardenLine,
)

private class GardenOutgoingTracker {
    var currentSnapshot: GardenActiveSnapshot? = null
}

private class GardenOutgoingSnapshot {
    var line: ISyncedLine? = null
    var measured: GardenMeasuredLyric? = null
    var botany: GardenLine? = null
    var frozenPosMs: Int = 0

    fun copyFrom(src: GardenActiveSnapshot, posMs: Int) {
        line = src.line
        measured = src.measured
        botany = src.botany
        frozenPosMs = posMs
    }

    fun clear() {
        line = null
        measured = null
        botany = null
    }
}

private class GardenDrawScratch {
    val layerPaint = Paint()
    val vinePath = Path()
    val leafPath = Path()
    val veinPath = Path()
    val thornPath = Path()
    val petalPath = Path()
    val spiralPath = Path()
    val calyxPath = Path()
    val curlPath = Path()
    val wingPath = Path()
    val spotPath = Path()
    val bodyPath = Path()

    var evalIdx: Int = 0
    var evalX: Float = 0f
    var evalY: Float = 0f

    // Pre-allocated quantized round strokes (0.8f..5.8f in 0.1f steps) for zero-GC draw calls.
    private val roundStrokes: Array<Stroke> =
        Array(51) { idx ->
            Stroke(
                width = 0.8f + idx * 0.1f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
        }

    fun roundStroke(widthPx: Float): Stroke {
        val idx = ((widthPx - 0.8f) * 10f + 0.5f).toInt().coerceIn(0, roundStrokes.lastIndex)
        return roundStrokes[idx]
    }

    fun evalPolyline(
        ptsX: FloatArray,
        ptsY: FloatArray,
        u: Float,
    ) {
        val maxIdx = ptsX.lastIndex
        if (maxIdx <= 0) {
            evalIdx = 0
            evalX = ptsX.firstOrNull() ?: 0f
            evalY = ptsY.firstOrNull() ?: 0f
            return
        }
        val clamped = u.coerceIn(0f, 1f) * maxIdx
        val idx = clamped.toInt().coerceIn(0, maxIdx - 1)
        val f = clamped - idx
        evalIdx = idx
        evalX = ptsX[idx] + (ptsX[idx + 1] - ptsX[idx]) * f
        evalY = ptsY[idx] + (ptsY[idx + 1] - ptsY[idx]) * f
    }
}

private fun gardenSpring(tSec: Float, k: Float = 7f, w: Float = 15f): Float {
    if (tSec <= 0f) return 0f
    return (1f - exp(-tSec * k) * cos(tSec * w)).coerceIn(0f, 1.25f)
}

private fun boilHash(seed: Int, boilTick: Int): Float {
    var h = seed xor (boilTick * 0x45D9F3B)
    h = (h xor (h ushr 16)) * 0x45D9F3B
    h = (h xor (h ushr 16)) * 0x45D9F3B
    h = h xor (h ushr 16)
    return ((h and 0xFFFF) / 32767.5f) - 1f
}

private fun computeClusterTimings(
    line: ISyncedLine,
    cleanLength: Int,
    clusters: List<GardenGraphemeCluster>,
    syllableSpans: List<GardenSyllableSpan>,
    outBirths: IntArray,
    outEnds: IntArray,
) {
    if (clusters.isEmpty()) return

    if (syllableSpans.isNotEmpty()) {
        // Fill spans first, then assign inter-word gaps to the preceding span's
        // completion time (bounded by next span) so space cuts fire cleanly.
        val assigned = BooleanArray(clusters.size)
        val spanActiveEndByCluster = IntArray(clusters.size)
        for (span in syllableSpans) {
            val activeMs = ((span.endMs - span.startMs) * 0.85f).coerceAtLeast(60f)
            val activeEndMs = span.startMs + activeMs.toInt()
            val count = (span.lastCluster - span.firstCluster + 1).coerceAtLeast(1)
            for (cIdx in span.firstCluster..span.lastCluster) {
                if (cIdx in clusters.indices) {
                    val fStart = (cIdx - span.firstCluster).toFloat() / count.toFloat()
                    val fEnd = (cIdx + 1 - span.firstCluster).toFloat() / count.toFloat()
                    outBirths[cIdx] = span.startMs + (fStart * activeMs).toInt()
                    outEnds[cIdx] = (span.startMs + (fEnd * activeMs).toInt()).coerceAtLeast(outBirths[cIdx] + 1)
                    spanActiveEndByCluster[cIdx] = activeEndMs
                    assigned[cIdx] = true
                }
            }
        }
        var lastActiveEndMs = line.start
        for (i in clusters.indices) {
            if (assigned[i]) {
                lastActiveEndMs = spanActiveEndByCluster[i]
            } else {
                var nextStart = Int.MAX_VALUE
                for (j in i + 1 until clusters.size) {
                    if (assigned[j]) {
                        nextStart = outBirths[j]
                        break
                    }
                }
                val b = minOf(lastActiveEndMs, nextStart).coerceAtLeast(line.start)
                outBirths[i] = b
                outEnds[i] = maxOf(b, lastActiveEndMs)
            }
        }
    } else {
        val lineDurMs =
            if (line.end > line.start) (line.end - line.start).toFloat()
            else (cleanLength * 65).coerceIn(2200, 4500).toFloat()
        val typingWindowMs = (lineDurMs * 0.70f).coerceIn(420f, 4500f)
        for (i in clusters.indices) {
            val b = line.start + (clusters[i].cumWeightStart * typingWindowMs).toInt()
            val e = line.start + (clusters[i].cumWeightEnd * typingWindowMs).toInt()
            outBirths[i] = b
            outEnds[i] = maxOf(b + 1, e)
        }
    }
}

private fun softClampCoord(
    v: Float,
    minBound: Float,
    maxBound: Float,
    cushion: Float,
): Float {
    if (minBound >= maxBound) return (minBound + maxBound) * 0.5f
    val c = cushion.coerceAtMost((maxBound - minBound) * 0.25f).coerceAtLeast(1f)
    return when {
        v < minBound + c -> {
            val over = (minBound + c) - v
            minBound + c * (1f - over / (over + c))
        }
        v > maxBound - c -> {
            val over = v - (maxBound - c)
            maxBound - c * (1f - over / (over + c))
        }
        else -> v
    }.coerceIn(minBound, maxBound)
}

private data class GardenAnchorNode(
    val clusterIdx: Int,
    val x: Float,
    val y: Float,
    val shoulderY: Float,
    val baseY: Float,
    val birthMs: Int,
    val wordId: Int,
    val visualLine: Int,
    val isRtl: Boolean,
)

private fun buildGardenLine(
    lineIndex: Int,
    line: ISyncedLine,
    measured: GardenMeasuredLyric,
    viewportWPx: Float,
    viewportHPx: Float,
): GardenLine {
    val clusters = measured.clusters
    if (clusters.isEmpty()) {
        return GardenLine(emptyList(), emptyList(), emptyList(), emptyList())
    }
    val lineSeed = ((lineIndex + 1) * 73856093) xor (measured.cleanLength * 19349663) xor line.start xor 0x517CC1B7
    val prng = GardenPrng(lineSeed)
    val clusterBirths = measured.clusterBirths
    val fontSize = measured.fontSizePx
    val minAnchorSpacing = (fontSize * 0.54f).coerceAtLeast(20f)

    // Softly contain all procedural botanical coordinates inside the stage card bounds.
    val stagePadPx = minOf(viewportWPx, viewportHPx) * 0.03f
    val minStageX = stagePadPx - measured.topLeft.x
    val maxStageX = (viewportWPx - stagePadPx - measured.topLeft.x).coerceAtLeast(minStageX)
    val minStageY = stagePadPx - measured.topLeft.y
    val maxStageY = (viewportHPx - stagePadPx - measured.topLeft.y).coerceAtLeast(minStageY)
    val vineEdgePad = fontSize * 0.42f
    val vineMinX = (minStageX + vineEdgePad).coerceAtMost((minStageX + maxStageX) * 0.5f)
    val vineMaxX = (maxStageX - vineEdgePad).coerceAtLeast(vineMinX)
    val vineMinY = (minStageY + vineEdgePad).coerceAtMost((minStageY + maxStageY) * 0.5f)
    val vineMaxY = (maxStageY - vineEdgePad).coerceAtLeast(vineMinY)
    val vineCushion = fontSize * 0.55f

    // Pick evenly spaced anchors across non-whitespace clusters (including word starts/ends).
    val anchors = mutableListOf<GardenAnchorNode>()
    var lastPickedX = Float.NEGATIVE_INFINITY
    var lastPickedLine = -1
    for (i in clusters.indices) {
        val c = clusters[i]
        if (c.isWhitespace) continue
        val wId = measured.wordIds[i]
        val isWordStart = i == 0 || measured.wordIds[i - 1] != wId
        val isWordEnd = i == clusters.lastIndex || measured.wordIds[i + 1] != wId
        val cx = (c.minLeft + c.maxRight) * 0.5f
        val lineChanged = lastPickedLine != c.visualLine
        val farEnough = abs(cx - lastPickedX) >= minAnchorSpacing
        if (isWordStart || isWordEnd || lineChanged || farEnough) {
            val shoulderY = (c.lineBaseline - fontSize * 0.58f).coerceIn(c.lineTop, c.lineBaseline)
            val baseY = (c.lineBaseline + fontSize * 0.08f).coerceIn(c.lineBaseline, c.lineBottom)
            anchors +=
                GardenAnchorNode(
                    clusterIdx = i,
                    x = cx,
                    y = (shoulderY + baseY) * 0.5f,
                    shoulderY = shoulderY,
                    baseY = baseY,
                    birthMs = clusterBirths[i],
                    wordId = wId,
                    visualLine = c.visualLine,
                    isRtl = c.isRtl,
                )
            lastPickedX = cx
            lastPickedLine = c.visualLine
        }
    }

    val vines = mutableListOf<GardenVine>()
    val bridges = mutableListOf<GardenBridge>()
    val cutStubs = mutableListOf<GardenCutStub>()
    val roses = mutableListOf<GardenRose>()

    val baseStroke = (fontSize * 0.046f).coerceIn(2.2f, 4.6f)
    val coreBoxes = measured.wordCoreBoxes

    fun isPointOverWordCore(px: Float, py: Float, pad: Float): Boolean {
        for (rect in coreBoxes) {
            if (
                px >= rect.left - pad &&
                    px <= rect.right + pad &&
                    py >= rect.top - pad &&
                    py <= rect.bottom + pad
            ) {
                return true
            }
        }
        return false
    }

    fun buildWeaveSegments(
        segCount: Int,
        startLayer: Int,
        strokeWidth: Float,
    ): List<GardenWeaveSegment> {
        val segs = ArrayList<GardenWeaveSegment>(segCount)
        var u = 0f
        var layer = startLayer
        for (s in 0 until segCount) {
            val maxAllowed = (1f - (segCount - 1 - s) * 0.14f).coerceAtLeast(u + 0.04f)
            val nextU =
                if (s == segCount - 1) 1f
                else minOf(u + prng.range(0.18f, 0.40f), maxAllowed)
            if (nextU > u + 0.015f) {
                val segW = strokeWidth * (0.72f + 0.28f * (1f - u * 0.5f))
                segs +=
                    GardenWeaveSegment(
                        u0 = u,
                        u1 = nextU,
                        layer = layer,
                        stroke = Stroke(width = segW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
            }
            u = nextU
            layer = 1 - layer
            if (u >= 0.99f) break
        }
        if (segs.isEmpty()) {
            segs +=
                GardenWeaveSegment(
                    u0 = 0f,
                    u1 = 1f,
                    layer = startLayer,
                    stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
        }
        return segs
    }

    fun layerAtU(segs: List<GardenWeaveSegment>, u: Float): Int {
        for (seg in segs) {
            if (u >= seg.u0 && u <= seg.u1) return seg.layer
        }
        return segs.last().layer
    }

    // 1. Vines, thorns, spring leaves & spiral roses at selected anchors.
    val densityScale = if (anchors.size > 16) 0.80f else 1f
    for (aIdx in anchors.indices) {
        val anchor = anchors[aIdx]
        val mustSpawn = vines.isEmpty() && aIdx == anchors.lastIndex
        val spawnChance =
            (if (aIdx == 0 || aIdx == anchors.lastIndex || aIdx % 2 == 0) 0.84f else 0.56f) * densityScale
        if (!mustSpawn && prng.nextFloat() > spawnChance) continue

        val isDownward = !mustSpawn && prng.nextFloat() < 0.24f
        val rootX = (anchor.x + prng.range(-fontSize * 0.08f, fontSize * 0.08f)).coerceIn(minStageX, maxStageX)
        val rootY = (if (isDownward) anchor.baseY else anchor.shoulderY).coerceIn(minStageY, maxStageY)
        var angle =
            if (isDownward) {
                (PI / 2.0).toFloat() + prng.range(-0.52f, 0.52f)
            } else {
                (-PI / 2.0).toFloat() + prng.range(-0.62f, 0.62f)
            }

        val maxLenMult = if (!isDownward && anchor.visualLine == 0) 1.75f else 2.25f
        val totalLen = fontSize * prng.range(0.85f, maxLenMult)
        val steps = 13
        val ptsX = FloatArray(steps + 1)
        val ptsY = FloatArray(steps + 1)
        ptsX[0] = rootX
        ptsY[0] = rootY

        val drift = prng.range(-0.10f, 0.10f)
        val waveAmp = prng.range(0.10f, 0.26f)
        val waveFreq = prng.range(0.42f, 0.78f)
        val wavePhase = prng.range(0f, (PI * 2.0).toFloat())
        val stepLen = totalLen / steps

        var curX = rootX
        var curY = rootY
        for (s in 1..steps) {
            angle += drift + sin(s * waveFreq + wavePhase) * waveAmp
            curX = softClampCoord(curX + cos(angle) * stepLen, vineMinX, vineMaxX, vineCushion)
            curY = softClampCoord(curY + sin(angle) * stepLen, vineMinY, vineMaxY, vineCushion)
            ptsX[s] = curX
            ptsY[s] = curY
        }

        val vineStrokeW = baseStroke * prng.range(0.82f, 1.15f)
        val growDurMs = prng.range(320f, 480f)
        val segCount = prng.intRange(2, 5)
        val startLayer = if (prng.nextFloat() < 0.62f) 0 else 1
        val segments = buildWeaveSegments(segCount, startLayer, vineStrokeW)

        val thorns = mutableListOf<GardenThorn>()
        val thornCount = prng.intRange(1, 4)
        for (t in 0 until thornCount) {
            val u = prng.range(0.22f, 0.78f)
            thorns +=
                GardenThorn(
                    u = u,
                    side = if (t % 2 == 0) 1f else -1f,
                    len = fontSize * prng.range(0.09f, 0.15f),
                    layer = layerAtU(segments, u),
                )
        }

        val leaves = mutableListOf<GardenLeaf>()
        val leafCount = prng.intRange(2, 5)
        for (l in 0 until leafCount) {
            val u = prng.range(0.25f, 0.85f)
            val side = if (l % 2 == 0) 1f else -1f
            leaves +=
                GardenLeaf(
                    u = u,
                    angleOffsetRad = side * prng.range(0.55f, 1.05f),
                    len = fontSize * prng.range(0.26f, 0.44f),
                    width = fontSize * prng.range(0.11f, 0.18f),
                    birthOffsetMs = (u * growDurMs * 0.65f).toInt(),
                    layer = layerAtU(segments, u),
                    seed = prng.intRange(1, 999999),
                )
        }

        val hasRose =
            !isDownward &&
                (mustSpawn || prng.nextFloat() < 0.48f || (roses.isEmpty() && aIdx >= anchors.lastIndex - 1))
        val tipX = ptsX[steps]
        val tipY = ptsY[steps]
        val vineIdx = vines.size

        var curl: GardenCurl? = null
        if (hasRose) {
            val roseRadius = fontSize * prng.range(0.24f, 0.40f)
            val roseMinX = (minStageX + roseRadius).coerceAtMost((minStageX + maxStageX) * 0.5f)
            val roseMaxX = (maxStageX - roseRadius).coerceAtLeast(roseMinX)
            val roseMinY = (minStageY + roseRadius).coerceAtMost((minStageY + maxStageY) * 0.5f)
            val roseMaxY = (maxStageY - roseRadius).coerceAtLeast(roseMinY)
            val roseX = softClampCoord(tipX, roseMinX, roseMaxX, roseRadius * 0.6f)
            val roseY = softClampCoord(tipY, roseMinY, roseMaxY, roseRadius * 0.6f)
            val overCore = isPointOverWordCore(roseX, roseY, roseRadius * 0.45f)
            val roseLayer =
                if (overCore) {
                    if (prng.nextFloat() < 0.78f) 0 else 1
                } else {
                    if (prng.nextFloat() < 0.55f) 0 else 1
                }
            roses +=
                GardenRose(
                    x = roseX,
                    y = roseY,
                    radius = roseRadius,
                    birthMs = anchor.birthMs + (growDurMs * 0.72f).toInt(),
                    layer = roseLayer,
                    turns = prng.range(1.8f, 2.8f),
                    baseRotRad = prng.range(0f, (PI * 2.0).toFloat()),
                    seed = prng.intRange(1, 999999),
                    attachedVineIndex = vineIdx,
                    highlightStroke =
                        Stroke(
                            width = (roseRadius * 0.09f).coerceIn(1.2f, 2.4f),
                            cap = StrokeCap.Round,
                        ),
                    spiralStroke =
                        Stroke(
                            width = (roseRadius * 0.11f).coerceIn(1.3f, 2.5f),
                            cap = StrokeCap.Round,
                        ),
                )
        } else {
            // Add 2-leaf tip fan or spiral curl tip on non-rose vines.
            if (prng.nextFloat() < 0.65f) {
                val tipLayer = layerAtU(segments, 0.90f)
                val tipBirthOffset = (growDurMs * 0.68f).toInt()
                leaves +=
                    GardenLeaf(
                        u = 0.90f,
                        angleOffsetRad = 0.52f,
                        len = fontSize * prng.range(0.22f, 0.34f),
                        width = fontSize * prng.range(0.09f, 0.14f),
                        birthOffsetMs = tipBirthOffset,
                        layer = tipLayer,
                        seed = prng.intRange(1, 999999),
                    )
                leaves +=
                    GardenLeaf(
                        u = 0.90f,
                        angleOffsetRad = -0.52f,
                        len = fontSize * prng.range(0.22f, 0.34f),
                        width = fontSize * prng.range(0.09f, 0.14f),
                        birthOffsetMs = tipBirthOffset + 35,
                        layer = tipLayer,
                        seed = prng.intRange(1, 999999),
                    )
            }
            if (prng.nextFloat() < 0.45f) {
                curl =
                    GardenCurl(
                        layer = segments.last().layer,
                        direction = if (prng.nextFloat() < 0.5f) 1f else -1f,
                        radius = fontSize * prng.range(0.11f, 0.18f),
                        turns = prng.range(1.3f, 2.1f),
                        stroke = Stroke(width = vineStrokeW * 0.65f, cap = StrokeCap.Round),
                    )
            }
        }

        vines +=
            GardenVine(
                ptsX = ptsX,
                ptsY = ptsY,
                strokeW = vineStrokeW,
                birthMs = anchor.birthMs,
                growDurMs = growDurMs,
                swayPhase = prng.range(0f, (PI * 2.0).toFloat()),
                segments = segments,
                thorns = thorns,
                leaves = leaves,
                curl = curl,
                seed = prng.intRange(1, 999999),
            )
    }

    // 2. Word Bridges (same wordId & visualLine) + Space-Cut Recoil stubs.
    for (k in 0 until anchors.lastIndex) {
        val a0 = anchors[k]
        val a1 = anchors[k + 1]
        if (a0.wordId == a1.wordId && a0.visualLine == a1.visualLine) {
            val archDir = if (prng.nextFloat() < 0.60f) -1f else 1f
            val y0 = if (archDir < 0f) a0.shoulderY else a0.baseY
            val y1 = if (archDir < 0f) a1.shoulderY else a1.baseY
            val dx = a1.x - a0.x
            val archH = fontSize * prng.range(0.24f, 0.52f) * archDir
            val cp1x = a0.x + dx * 0.30f
            val cp1y = y0 + archH
            val cp2x = a0.x + dx * 0.70f
            val cp2y = y1 + archH

            val steps = 10
            val ptsX = FloatArray(steps + 1)
            val ptsY = FloatArray(steps + 1)
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val mt = 1f - t
                val rawBx = mt * mt * mt * a0.x + 3f * mt * mt * t * cp1x + 3f * mt * t * t * cp2x + t * t * t * a1.x
                val rawBy = mt * mt * mt * y0 + 3f * mt * mt * t * cp1y + 3f * mt * t * t * cp2y + t * t * t * y1
                ptsX[s] = softClampCoord(rawBx, vineMinX, vineMaxX, vineCushion)
                ptsY[s] = softClampCoord(rawBy, vineMinY, vineMaxY, vineCushion)
            }

            val bridgeStrokeW = baseStroke * 0.85f
            val bridgeDurMs = (a1.birthMs - a0.birthMs).toFloat().coerceIn(180f, 500f)
            val segs =
                buildWeaveSegments(
                    segCount = prng.intRange(2, 4),
                    startLayer = if (prng.nextFloat() < 0.5f) 0 else 1,
                    strokeWidth = bridgeStrokeW,
                )
            val bridgeLeaves = mutableListOf<GardenLeaf>()
            if (prng.nextFloat() < 0.65f) {
                val lu = prng.range(0.32f, 0.68f)
                bridgeLeaves +=
                    GardenLeaf(
                        u = lu,
                        angleOffsetRad = archDir * prng.range(0.55f, 0.95f),
                        len = fontSize * prng.range(0.20f, 0.34f),
                        width = fontSize * prng.range(0.08f, 0.14f),
                        birthOffsetMs = (lu * bridgeDurMs * 0.65f).toInt(),
                        layer = layerAtU(segs, lu),
                        seed = prng.intRange(1, 999999),
                    )
            }

            bridges +=
                GardenBridge(
                    ptsX = ptsX,
                    ptsY = ptsY,
                    strokeW = bridgeStrokeW,
                    stroke = Stroke(width = bridgeStrokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    birthMs = minOf(a0.birthMs, a1.birthMs) + 30,
                    growDurMs = bridgeDurMs,
                    segments = segs,
                    leaves = bridgeLeaves,
                    seed = prng.intRange(1, 999999),
                )
        } else if (a0.wordId != a1.wordId) {
            // Space cuts the bridge stem: sprout a short severed stub that recoils when the space hits.
            val nextClusterIdx = (a0.clusterIdx + 1).coerceAtMost(clusters.lastIndex)
            val spaceBirthMs = maxOf(clusterBirths[nextClusterIdx], a0.birthMs + 75)
            val dirSign = if (a0.isRtl) -1f else 1f
            val stubAngle = if (prng.nextFloat() < 0.5f) -0.35f else 0.25f
            val stubStrokeW = baseStroke * 0.9f
            cutStubs +=
                GardenCutStub(
                    startX = a0.x,
                    startY = a0.shoulderY + (a0.baseY - a0.shoulderY) * 0.4f,
                    dirX = dirSign * cos(stubAngle),
                    dirY = sin(stubAngle),
                    maxLen = fontSize * prng.range(0.24f, 0.38f),
                    strokeW = stubStrokeW,
                    stroke = Stroke(width = stubStrokeW, cap = StrokeCap.Butt),
                    birthMs = a0.birthMs,
                    cutMs = spaceBirthMs,
                    layer = if (prng.nextFloat() < 0.5f) 0 else 1,
                    seed = prng.intRange(1, 999999),
                )
        }
    }

    return GardenLine(
        vines = vines,
        bridges = bridges,
        cutStubs = cutStubs,
        roses = roses,
    )
}

private fun rotatePointAround(
    px: Float,
    py: Float,
    cx: Float,
    cy: Float,
    rad: Float,
): Offset {
    if (abs(rad) < 0.0001f) return Offset(px, py)
    val dx = px - cx
    val dy = py - cy
    val c = cos(rad)
    val s = sin(rad)
    return Offset(cx + dx * c - dy * s, cy + dx * s + dy * c)
}

private fun DrawScope.drawBotanicalLeaf(
    x: Float,
    y: Float,
    angleRad: Float,
    len: Float,
    width: Float,
    scale: Float,
    stemColor: Color,
    bgColor: Color,
    alpha: Float,
    scratch: GardenDrawScratch,
) {
    if (scale <= 0.02f || alpha <= 0.01f) return
    val l = len * scale
    val w = width * scale
    val cosA = cos(angleRad)
    val sinA = sin(angleRad)
    val tipX = x + cosA * l
    val tipY = y + sinA * l
    val normX = -sinA * w
    val normY = cosA * w

    val leafPath = scratch.leafPath
    leafPath.rewind()
    leafPath.moveTo(x, y)
    leafPath.cubicTo(
        x + cosA * l * 0.28f + normX,
        y + sinA * l * 0.28f + normY,
        x + cosA * l * 0.72f + normX * 0.55f,
        y + sinA * l * 0.72f + normY * 0.55f,
        tipX,
        tipY,
    )
    leafPath.cubicTo(
        x + cosA * l * 0.72f - normX * 0.55f,
        y + sinA * l * 0.72f - normY * 0.55f,
        x + cosA * l * 0.28f - normX,
        y + sinA * l * 0.28f - normY,
        x,
        y,
    )
    leafPath.close()
    drawPath(path = leafPath, color = stemColor.copy(alpha = stemColor.alpha * alpha))

    // Thin background-colored center vein cut with gentle organic mid-rib curve.
    val veinPath = scratch.veinPath
    veinPath.rewind()
    veinPath.moveTo(x + cosA * l * 0.07f, y + sinA * l * 0.07f)
    veinPath.quadraticTo(
        x + cosA * l * 0.45f + normX * 0.10f,
        y + sinA * l * 0.45f + normY * 0.10f,
        x + cosA * l * 0.83f,
        y + sinA * l * 0.83f,
    )
    drawPath(
        path = veinPath,
        color = bgColor.copy(alpha = 0.88f * alpha),
        style = scratch.roundStroke((l * 0.065f).coerceIn(1.0f, 2.2f)),
    )
}

private fun DrawScope.drawBotanicalThorn(
    x: Float,
    y: Float,
    tangentRad: Float,
    side: Float,
    len: Float,
    stemColor: Color,
    alpha: Float,
    scratch: GardenDrawScratch,
) {
    if (len <= 0.5f || alpha <= 0.01f) return
    val cosT = cos(tangentRad)
    val sinT = sin(tangentRad)
    val tipAngle = tangentRad + side * 1.12f
    val tipX = x + cos(tipAngle) * len
    val tipY = y + sin(tipAngle) * len
    val baseHalf = len * 0.36f
    val p = scratch.thornPath
    p.rewind()
    p.moveTo(x - cosT * baseHalf, y - sinT * baseHalf)
    p.lineTo(tipX, tipY)
    p.lineTo(x + cosT * baseHalf * 0.55f, y + sinT * baseHalf * 0.55f)
    p.close()
    drawPath(path = p, color = stemColor.copy(alpha = stemColor.alpha * alpha))
}

private fun computeVineTouchLeanRad(
    rootX: Float,
    rootY: Float,
    tipX: Float,
    tipY: Float,
    touchLocalX: Float,
    touchLocalY: Float,
    touchWeight: Float,
    touchRadiusPx: Float,
): Float {
    if (touchWeight <= 0.002f || touchRadiusPx <= 1f) return 0f
    val midX = (rootX + tipX) * 0.5f
    val midY = (rootY + tipY) * 0.5f
    val dist = hypot(touchLocalX - midX, touchLocalY - midY)
    val prox = (1f - dist / touchRadiusPx).coerceIn(0f, 1f)
    if (prox <= 0.001f) return 0f
    val falloff = prox * prox * (3f - 2f * prox)
    val vdx = tipX - rootX
    val vdy = tipY - rootY
    val rdx = touchLocalX - rootX
    val rdy = touchLocalY - rootY
    val denom = (hypot(vdx, vdy) * hypot(rdx, rdy)).coerceAtLeast(1f)
    val sinDelta = ((vdx * rdy - vdy * rdx) / denom).coerceIn(-1f, 1f)
    return sinDelta * falloff * touchWeight * 0.24f
}

private fun DrawScope.drawSpiralRose(
    rose: GardenRose,
    center: Offset,
    elapsedMs: Float,
    boilRot: Float,
    wither: Float,
    faceShiftX: Float,
    faceShiftY: Float,
    faceTurnRot: Float,
    animationsDisabled: Boolean,
    stemColor: Color,
    roseColor: Color,
    lineColor: Color,
    bgColor: Color,
    scratch: GardenDrawScratch,
) {
    if (elapsedMs <= 0f || wither <= 0.01f) return
    val baseRadius = rose.radius * wither
    if (baseRadius <= 1f) return

    // Scalloped lower calyx rim behind petals.
    val calyxScale =
        if (animationsDisabled) 1f
        else gardenSpring((elapsedMs / 1000f).coerceAtLeast(0f), k = 7f, w = 15f)
    if (calyxScale > 0.02f) {
        val calyxPath = scratch.calyxPath
        calyxPath.rewind()
        val cr = baseRadius * 0.98f * calyxScale
        val lobes = 5
        val stepRad = (2f * PI.toFloat()) / lobes
        for (i in 0 until lobes) {
            val a0 = rose.baseRotRad + 0.35f + i * stepRad
            val aMid = a0 + stepRad * 0.5f
            val a1 = a0 + stepRad
            val x0 = cos(a0) * cr * 0.58f
            val y0 = sin(a0) * cr * 0.58f
            val cx = cos(aMid) * cr * 1.08f
            val cy = sin(aMid) * cr * 1.08f
            val x1 = cos(a1) * cr * 0.58f
            val y1 = sin(a1) * cr * 0.58f
            if (i == 0) calyxPath.moveTo(x0, y0)
            calyxPath.quadraticTo(cx, cy, x1, y1)
        }
        calyxPath.close()
        withTransform({
            translate(center.x - faceShiftX * 0.25f, center.y - faceShiftY * 0.25f)
            rotate(((boilRot + faceTurnRot * 0.5f) * 180f / PI.toFloat()), Offset.Zero)
        }) {
            drawPath(path = calyxPath, color = stemColor.copy(alpha = 0.85f * wither))
        }
    }

    // 6 ruffled ellipse petals staggered by 85ms springs, 3 back (0/120/240) + 3 front (60/180/300).
    val backColor = lerp(roseColor, bgColor, 0.24f)
    val highlightColor = lerp(roseColor, lineColor, 0.58f)
    val petalHighlightStroke =
        if (wither >= 0.999f) rose.highlightStroke
        else scratch.roundStroke((baseRadius * 0.09f).coerceIn(1.0f, 2.4f))
    val spiralStroke =
        if (wither >= 0.999f) rose.spiralStroke
        else scratch.roundStroke((baseRadius * 0.11f).coerceIn(1.0f, 2.5f))
    val spiralColor =
        if (roseColor.luminance() > 0.5f) lerp(roseColor, bgColor, 0.55f)
        else lerp(lineColor, Color.White, 0.25f)
    val petalCount = 6
    val triadStep = (2.0 * PI / 3.0).toFloat()

    // Rotate parallax faceTurn shift into rose local space so petals/spiral align toward pointer.
    val roseAngleRad = rose.baseRotRad + boilRot + faceTurnRot
    val cosNeg = cos(-roseAngleRad)
    val sinNeg = sin(-roseAngleRad)
    val localFaceX = faceShiftX * cosNeg - faceShiftY * sinNeg
    val localFaceY = faceShiftX * sinNeg + faceShiftY * cosNeg

    withTransform({
        translate(center.x, center.y)
        rotate((roseAngleRad * 180f / PI.toFloat()), Offset.Zero)
    }) {
        for (pIdx in 0 until petalCount) {
            val pElapsedMs = elapsedMs - pIdx * 85f
            if (pElapsedMs <= 0f) continue
            val petalScale =
                if (animationsDisabled) 1f
                else gardenSpring(pElapsedMs / 1000f, k = 7f, w = 15f)
            if (petalScale <= 0.01f) continue

            val isBack = pIdx < 3
            val theta =
                if (isBack) {
                    pIdx * triadStep + 0.14f
                } else {
                    (pIdx - 3) * triadStep + (PI.toFloat() / 3f)
                }
            val dist = baseRadius * (if (isBack) 0.42f else 0.34f) * petalScale
            val rx = baseRadius * (if (isBack) 0.62f else 0.56f) * petalScale
            val ry = baseRadius * (if (isBack) 0.46f else 0.42f) * petalScale
            val shiftFactor = if (isBack) -0.20f else 0.50f

            withTransform({
                translate(localFaceX * shiftFactor, localFaceY * shiftFactor)
                rotate((theta * 180f / PI.toFloat()), Offset.Zero)
                translate(dist, 0f)
            }) {
                // Ruffled organic ellipse petal via 4 cubic curves.
                val petalPath = scratch.petalPath
                petalPath.rewind()
                petalPath.moveTo(-rx * 0.6f, 0f)
                petalPath.cubicTo(-rx * 0.35f, -ry, rx * 0.65f, -ry * 1.08f, rx, -ry * 0.14f)
                petalPath.cubicTo(rx * 1.06f, 0f, rx * 1.02f, ry * 0.18f, rx * 0.92f, ry * 0.32f)
                petalPath.cubicTo(rx * 0.52f, ry * 1.06f, -rx * 0.35f, ry * 0.95f, -rx * 0.6f, 0f)
                petalPath.close()

                drawPath(
                    path = petalPath,
                    color = (if (isBack) backColor else roseColor).copy(alpha = wither),
                )

                // Inner highlight arc on foreground petals.
                if (!isBack) {
                    val vein = scratch.veinPath
                    vein.rewind()
                    vein.moveTo(rx * 0.05f, -ry * 0.52f)
                    vein.cubicTo(rx * 0.45f, -ry * 0.64f, rx * 0.72f, -ry * 0.35f, rx * 0.78f, 0f)
                    drawPath(
                        path = vein,
                        color = highlightColor.copy(alpha = 0.55f * wither),
                        style = petalHighlightStroke,
                    )
                }
            }
        }

        // Progressive Archimedean spiral center (1.8-2.8 turns), shifting toward pointer on faceTurn.
        val spiralFrac =
            if (animationsDisabled) 1f
            else ((elapsedMs - 240f) / 340f).coerceIn(0f, 1f)
        if (spiralFrac > 0.05f) {
            val spiralPath = scratch.spiralPath
            spiralPath.rewind()
            val maxTheta = rose.turns * 2f * PI.toFloat() * spiralFrac
            val steps = 28
            val maxR = baseRadius * 0.42f
            for (s in 0..steps) {
                val frac = s.toFloat() / steps
                val th = maxTheta * frac
                val rr = maxR * (th / (rose.turns * 2f * PI.toFloat()))
                val sx = localFaceX + cos(th) * rr
                val sy = localFaceY + sin(th) * rr
                if (s == 0) spiralPath.moveTo(sx, sy) else spiralPath.lineTo(sx, sy)
            }
            drawPath(
                path = spiralPath,
                color = spiralColor.copy(alpha = 0.85f * wither),
                style = spiralStroke,
            )
        }
    }
}

private fun DrawScope.drawGardenBotanyLayer(
    botany: GardenLine,
    targetLayer: Int,
    nowMs: Int,
    boilTick: Int,
    breezeSec: Float,
    wither: Float,
    animationsDisabled: Boolean,
    touchLocalX: Float,
    touchLocalY: Float,
    touchWeight: Float,
    touchRadiusPx: Float,
    bgColor: Color,
    stemColor: Color,
    roseColor: Color,
    lineColor: Color,
    scratch: GardenDrawScratch,
) {
    if (wither <= 0.01f) return
    val isWithering = wither < 0.999f

    // 1. Weaving Vines + attached Thorns, Leaves & Curls.
    for (vIdx in botany.vines.indices) {
        val vine = botany.vines[vIdx]
        val elapsedMs = (nowMs - vine.birthMs).toFloat()
        if (elapsedMs <= 0f) continue

        val rawGrow =
            if (animationsDisabled) 1f
            else (elapsedMs / vine.growDurMs).coerceIn(0f, 1f)
        val maxU = 1f - (1f - rawGrow) * (1f - rawGrow) * (1f - rawGrow)
        if (maxU <= 0.01f) continue

        val maxIdx = vine.ptsX.lastIndex
        val rootX = vine.ptsX[0]
        val rootY = vine.ptsY[0]
        val ageSec = elapsedMs / 1000f
        val birthSway =
            if (animationsDisabled) 0f
            else exp(-ageSec * 3.2f) * sin(ageSec * 11f) * 0.14f
        val breezeSway =
            if (animationsDisabled) 0f
            else sin(breezeSec * 1.45f + vine.swayPhase) * 0.035f
        val boilRot =
            if (animationsDisabled) 0f
            else boilHash(vine.seed, boilTick) * 0.03f
        val wiltDroop = if (isWithering) (1f - wither) * 0.08f * (if ((vine.seed and 1) == 0) 1f else -1f) else 0f
        val touchLeanRad =
            if (animationsDisabled) 0f
            else {
                computeVineTouchLeanRad(
                    rootX = rootX,
                    rootY = rootY,
                    tipX = vine.ptsX[maxIdx],
                    tipY = vine.ptsY[maxIdx],
                    touchLocalX = touchLocalX,
                    touchLocalY = touchLocalY,
                    touchWeight = touchWeight,
                    touchRadiusPx = touchRadiusPx,
                )
            }
        val jx = if (animationsDisabled) 0f else boilHash(vine.seed xor 0x1A2B3C4D, boilTick) * 1.15f
        val jy = if (animationsDisabled) 0f else boilHash(vine.seed xor 0x5E6F7A8B, boilTick) * 1.15f

        val totalSwayRad = birthSway + breezeSway + boilRot + wiltDroop + touchLeanRad
        val stemScale = if (isWithering) 0.85f + 0.15f * wither else 1f

        withTransform({
            translate(rootX + jx, rootY + jy)
            rotate((totalSwayRad * 180f / PI.toFloat()), Offset.Zero)
            if (isWithering) {
                scale(stemScale, stemScale, Offset.Zero)
            }
            translate(-rootX, -rootY)
        }) {
            // Vine weave segments matching targetLayer.
            for (seg in vine.segments) {
                if (seg.layer != targetLayer) continue
                val uStart = seg.u0
                val uEnd = minOf(seg.u1, maxU)
                if (uEnd <= uStart + 0.005f) continue

                val p = scratch.vinePath
                p.rewind()
                scratch.evalPolyline(vine.ptsX, vine.ptsY, uStart)
                p.moveTo(scratch.evalX, scratch.evalY)
                val firstIdx = scratch.evalIdx + 1
                val lastWholeIdx = (uEnd * maxIdx).toInt().coerceIn(0, maxIdx)
                for (i in firstIdx..lastWholeIdx) {
                    if (i > 0 && i <= maxIdx) {
                        p.lineTo(vine.ptsX[i], vine.ptsY[i])
                    }
                }
                scratch.evalPolyline(vine.ptsX, vine.ptsY, uEnd)
                p.lineTo(scratch.evalX, scratch.evalY)

                val stroke =
                    if (!isWithering) seg.stroke
                    else scratch.roundStroke(seg.stroke.width * (0.35f + 0.65f * wither))
                drawPath(
                    path = p,
                    color = stemColor.copy(alpha = stemColor.alpha * wither),
                    style = stroke,
                )
            }

            // Thorns matching targetLayer.
            for (thorn in vine.thorns) {
                if (thorn.layer != targetLayer || maxU < thorn.u) continue
                val thornGrow = ((maxU - thorn.u) / 0.10f).coerceIn(0.15f, 1f)
                scratch.evalPolyline(vine.ptsX, vine.ptsY, thorn.u)
                val idx = scratch.evalIdx.coerceIn(0, maxIdx - 1)
                val tang = atan2(vine.ptsY[idx + 1] - vine.ptsY[idx], vine.ptsX[idx + 1] - vine.ptsX[idx])
                drawBotanicalThorn(
                    x = scratch.evalX,
                    y = scratch.evalY,
                    tangentRad = tang,
                    side = thorn.side,
                    len = thorn.len * thornGrow * wither,
                    stemColor = stemColor,
                    alpha = wither,
                    scratch = scratch,
                )
            }

            // Spring leaves matching targetLayer.
            for (leaf in vine.leaves) {
                if (leaf.layer != targetLayer || maxU < leaf.u) continue
                val leafElapsedMs = elapsedMs - leaf.birthOffsetMs
                if (leafElapsedMs <= 0f) continue
                val leafScale =
                    (if (animationsDisabled) 1f else gardenSpring(leafElapsedMs / 1000f, k = 7f, w = 15f)) * wither
                scratch.evalPolyline(vine.ptsX, vine.ptsY, leaf.u)
                val idx = scratch.evalIdx.coerceIn(0, maxIdx - 1)
                val tang = atan2(vine.ptsY[idx + 1] - vine.ptsY[idx], vine.ptsX[idx + 1] - vine.ptsX[idx])
                drawBotanicalLeaf(
                    x = scratch.evalX,
                    y = scratch.evalY,
                    angleRad = tang + leaf.angleOffsetRad,
                    len = leaf.len,
                    width = leaf.width,
                    scale = leafScale,
                    stemColor = stemColor,
                    bgColor = bgColor,
                    alpha = wither,
                    scratch = scratch,
                )
            }

            // Optional spiral curl tip.
            val curl = vine.curl
            if (curl != null && curl.layer == targetLayer && maxU > 0.92f) {
                val curlGrow = ((maxU - 0.92f) / 0.08f).coerceIn(0f, 1f)
                val tipX = vine.ptsX[maxIdx]
                val tipY = vine.ptsY[maxIdx]
                val tang = atan2(vine.ptsY[maxIdx] - vine.ptsY[maxIdx - 1], vine.ptsX[maxIdx] - vine.ptsX[maxIdx - 1])
                val curlPath = scratch.curlPath
                curlPath.rewind()
                val maxA = curl.turns * 2f * PI.toFloat() * curlGrow
                val centerDist = curl.radius * (0.55f + 0.45f * wither)
                val cx = tipX + cos(tang + curl.direction * (PI.toFloat() / 2f)) * centerDist
                val cy = tipY + sin(tang + curl.direction * (PI.toFloat() / 2f)) * centerDist
                val startAng = atan2(tipY - cy, tipX - cx)
                val steps = 24
                for (s in 0..steps) {
                    val f = s.toFloat() / steps
                    val ang = startAng + curl.direction * maxA * f
                    val r = centerDist * (1f - f * 0.78f)
                    val px = cx + cos(ang) * r
                    val py = cy + sin(ang) * r
                    if (s == 0) curlPath.moveTo(px, py) else curlPath.lineTo(px, py)
                }
                val curlStroke =
                    if (!isWithering) curl.stroke
                    else scratch.roundStroke(curl.stroke.width * (0.4f + 0.6f * wither))
                drawPath(
                    path = curlPath,
                    color = stemColor.copy(alpha = 0.90f * wither),
                    style = curlStroke,
                )
            }
        }
    }

    // 2. Arching Word Bridges.
    for (bridge in botany.bridges) {
        val elapsedMs = (nowMs - bridge.birthMs).toFloat()
        if (elapsedMs <= 0f) continue
        val rawGrow =
            if (animationsDisabled) 1f
            else (elapsedMs / bridge.growDurMs).coerceIn(0f, 1f)
        val maxU = 1f - (1f - rawGrow) * (1f - rawGrow)
        if (maxU <= 0.01f) continue

        val jx = if (animationsDisabled) 0f else boilHash(bridge.seed, boilTick) * 0.9f
        val jy = if (animationsDisabled) 0f else boilHash(bridge.seed xor 0x3C4D5E6F, boilTick) * 0.9f
        val maxIdx = bridge.ptsX.lastIndex

        withTransform({ translate(jx, jy) }) {
            for (seg in bridge.segments) {
                if (seg.layer != targetLayer) continue
                val uEnd = minOf(seg.u1, maxU)
                if (uEnd <= seg.u0 + 0.005f) continue

                val p = scratch.vinePath
                p.rewind()
                scratch.evalPolyline(bridge.ptsX, bridge.ptsY, seg.u0)
                p.moveTo(scratch.evalX, scratch.evalY)
                val firstIdx = scratch.evalIdx + 1
                val lastWholeIdx = (uEnd * maxIdx).toInt().coerceIn(0, maxIdx)
                for (i in firstIdx..lastWholeIdx) {
                    p.lineTo(bridge.ptsX[i], bridge.ptsY[i])
                }
                scratch.evalPolyline(bridge.ptsX, bridge.ptsY, uEnd)
                p.lineTo(scratch.evalX, scratch.evalY)
                val bStroke =
                    if (!isWithering) bridge.stroke
                    else scratch.roundStroke(bridge.stroke.width * (0.35f + 0.65f * wither))
                drawPath(
                    path = p,
                    color = stemColor.copy(alpha = 0.88f * wither),
                    style = bStroke,
                )
            }

            for (leaf in bridge.leaves) {
                if (leaf.layer != targetLayer || maxU < leaf.u) continue
                val leafElapsedMs = elapsedMs - leaf.birthOffsetMs
                if (leafElapsedMs <= 0f) continue
                val leafScale =
                    (if (animationsDisabled) 1f else gardenSpring(leafElapsedMs / 1000f, k = 7f, w = 15f)) * wither
                scratch.evalPolyline(bridge.ptsX, bridge.ptsY, leaf.u)
                val idx = scratch.evalIdx.coerceIn(0, maxIdx - 1)
                val tang = atan2(bridge.ptsY[idx + 1] - bridge.ptsY[idx], bridge.ptsX[idx + 1] - bridge.ptsX[idx])
                drawBotanicalLeaf(
                    x = scratch.evalX,
                    y = scratch.evalY,
                    angleRad = tang + leaf.angleOffsetRad,
                    len = leaf.len,
                    width = leaf.width,
                    scale = leafScale,
                    stemColor = stemColor,
                    bgColor = bgColor,
                    alpha = wither,
                    scratch = scratch,
                )
            }
        }
    }

    // 3. Space-Cut Recoil Stubs.
    for (stub in botany.cutStubs) {
        if (stub.layer != targetLayer) continue
        val elapsedMs = (nowMs - stub.birthMs).toFloat()
        if (elapsedMs <= 0f) continue
        val growFrac =
            if (animationsDisabled) 1f
            else (elapsedMs / 180f).coerceIn(0f, 1f)
        val cutElapsedSec = ((nowMs - stub.cutMs).toFloat() / 1000f).coerceAtLeast(0f)
        val recoilFrac =
            if (nowMs <= stub.cutMs || animationsDisabled) 0f
            else gardenSpring(cutElapsedSec, k = 9f, w = 18f) * 0.56f
        val len = stub.maxLen * (growFrac - recoilFrac).coerceIn(0.18f, 1f) * wither
        if (len <= 1f) continue

        val jx = if (animationsDisabled) 0f else boilHash(stub.seed, boilTick) * 0.8f
        val jy = if (animationsDisabled) 0f else boilHash(stub.seed xor 0x11223344, boilTick) * 0.8f
        val sx = stub.startX + jx
        val sy = stub.startY + jy
        val ex = sx + stub.dirX * len
        val ey = sy + stub.dirY * len
        val p = scratch.vinePath
        p.rewind()
        p.moveTo(sx, sy)
        p.quadraticTo(
            (sx + ex) * 0.5f,
            (sy + ey) * 0.5f - len * 0.14f,
            ex,
            ey,
        )
        drawPath(
            path = p,
            color = stemColor.copy(alpha = 0.86f * wither),
            style = stub.stroke,
        )
    }

    // 4. 6-Petal Spiral Roses matching targetLayer (synced to host vine sway + touch faceTurn).
    for (rose in botany.roses) {
        if (rose.layer != targetLayer) continue
        val elapsedMs = (nowMs - rose.birthMs).toFloat()
        if (elapsedMs <= 0f) continue

        val hostVine = botany.vines.getOrNull(rose.attachedVineIndex)
        val roseCenter =
            if (hostVine != null) {
                val vElapsedMs = (nowMs - hostVine.birthMs).toFloat()
                val ageSec = (vElapsedMs / 1000f).coerceAtLeast(0f)
                val birthSway =
                    if (animationsDisabled) 0f
                    else exp(-ageSec * 3.2f) * sin(ageSec * 11f) * 0.14f
                val breezeSway =
                    if (animationsDisabled) 0f
                    else sin(breezeSec * 1.45f + hostVine.swayPhase) * 0.035f
                val boilRot =
                    if (animationsDisabled) 0f
                    else boilHash(hostVine.seed, boilTick) * 0.03f
                val wiltDroop =
                    if (isWithering) (1f - wither) * 0.08f * (if ((hostVine.seed and 1) == 0) 1f else -1f) else 0f
                val rx0 = hostVine.ptsX[0]
                val ry0 = hostVine.ptsY[0]
                val vMaxIdx = hostVine.ptsX.lastIndex
                val touchLeanRad =
                    if (animationsDisabled) 0f
                    else {
                        computeVineTouchLeanRad(
                            rootX = rx0,
                            rootY = ry0,
                            tipX = hostVine.ptsX[vMaxIdx],
                            tipY = hostVine.ptsY[vMaxIdx],
                            touchLocalX = touchLocalX,
                            touchLocalY = touchLocalY,
                            touchWeight = touchWeight,
                            touchRadiusPx = touchRadiusPx,
                        )
                    }
                val jx = if (animationsDisabled) 0f else boilHash(hostVine.seed xor 0x1A2B3C4D, boilTick) * 1.15f
                val jy = if (animationsDisabled) 0f else boilHash(hostVine.seed xor 0x5E6F7A8B, boilTick) * 1.15f
                val stemScale = if (isWithering) 0.85f + 0.15f * wither else 1f
                val scaledX = rx0 + (rose.x - rx0) * stemScale
                val scaledY = ry0 + (rose.y - ry0) * stemScale
                val rotated =
                    rotatePointAround(
                        px = scaledX,
                        py = scaledY,
                        cx = rx0,
                        cy = ry0,
                        rad = birthSway + breezeSway + boilRot + wiltDroop + touchLeanRad,
                    )
                Offset(rotated.x + jx, rotated.y + jy)
            } else {
                Offset(rose.x, rose.y)
            }

        var faceShiftX = 0f
        var faceShiftY = 0f
        var faceTurnRot = 0f
        if (touchWeight > 0.002f && !animationsDisabled) {
            val fdx = touchLocalX - roseCenter.x
            val fdy = touchLocalY - roseCenter.y
            val fDist = hypot(fdx, fdy)
            val prox = (1f - fDist / touchRadiusPx).coerceIn(0f, 1f)
            if (prox > 0.001f && fDist > 1f) {
                val falloff = prox * prox * (3f - 2f * prox) * touchWeight
                val ux = fdx / fDist
                val uy = fdy / fDist
                val mag = rose.radius * 0.24f * falloff
                faceShiftX = ux * mag
                faceShiftY = uy * mag
                faceTurnRot = ux * 0.16f * falloff
            }
        }

        val roseBoilRot = if (animationsDisabled) 0f else boilHash(rose.seed, boilTick) * 0.03f
        drawSpiralRose(
            rose = rose,
            center = roseCenter,
            elapsedMs = elapsedMs,
            boilRot = roseBoilRot,
            wither = wither,
            faceShiftX = faceShiftX,
            faceShiftY = faceShiftY,
            faceTurnRot = faceTurnRot,
            animationsDisabled = animationsDisabled,
            stemColor = stemColor,
            roseColor = roseColor,
            lineColor = lineColor,
            bgColor = bgColor,
            scratch = scratch,
        )
    }
}

// =============================================================================
// Phase 3: 3-State Ambient & Word-Perching Butterfly Flock (Pass 6)
// =============================================================================

private enum class GardenButterflyState {
    FLUTTERING,
    FLYING_TO_PERCH,
    PERCHED,
    TAKEOFF,
}

private enum class GardenPerchMode {
    NONE,
    INTRO_CORNER,
    LYRIC_ANCHOR,
}

private class GardenButterfly(val index: Int) {
    var state: GardenButterflyState = GardenButterflyState.FLUTTERING
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var angRad: Float = 0f
    var flapPhase: Float = index * 1.47f
    var open: Float = 0.72f
    val scale: Float =
        when (index) {
            0 -> 1.08f
            1 -> 0.94f
            2 -> 0.88f
            else -> 1.00f
        }
    val homeNormX: Float =
        when (index) {
            0 -> 0.22f
            1 -> 0.78f
            2 -> 0.15f
            else -> 0.85f
        }
    val homeNormY: Float =
        when (index) {
            0 -> 0.19f
            1 -> 0.21f
            2 -> 0.45f
            else -> 0.47f
        }
    val orbitAmpX: Float = if (index < 2) 0.14f else 0.08f
    val orbitAmpY: Float = if (index < 2) 0.07f else 0.14f
    val orbitSpeed: Float = 0.55f + (index % 3) * 0.13f
    val phaseOffset: Float = index * 1.68f
    val flapSpeed: Float = 15.5f + (index % 3) * 2.2f

    var perchMode: GardenPerchMode = GardenPerchMode.NONE
    var perchSlotIdx: Int = -1
    var perchIsRose: Boolean = false
    var perchX: Float = 0f
    var perchY: Float = 0f
    var takeoffTimerSec: Float = 0f
    var sitFlexTimerSec: Float = 0f
    var nextSitFlexInSec: Float = 1.8f + index * 0.65f
}

private class GardenFlockState {
    val butterflies = Array(4) { GardenButterfly(it) }
    private var initialized: Boolean = false
    private var lastAnchorIndex: Int = -1
    private var lastPlaybackMs: Int = Int.MIN_VALUE
    private var lastPerchMode: GardenPerchMode = GardenPerchMode.NONE

    // Pre-allocated candidate buffers (zero GC during frame steps).
    private val candX = FloatArray(4)
    private val candY = FloatArray(4)
    private val candIsRose = BooleanArray(4)
    private val candSlotIdx = IntArray(4)
    private var candCount: Int = 0

    fun onLinesChanged() {
        lastAnchorIndex = -1
        lastPlaybackMs = Int.MIN_VALUE
        lastPerchMode = GardenPerchMode.NONE
        for (b in butterflies) {
            if (b.state == GardenButterflyState.PERCHED || b.state == GardenButterflyState.FLYING_TO_PERCH) {
                triggerTakeoff(b, 0f, 0f)
            }
        }
    }

    fun ensureInitialized(viewportW: Float, viewportH: Float) {
        if (initialized || viewportW <= 1f || viewportH <= 1f) return
        initialized = true
        for (b in butterflies) {
            b.x = viewportW * b.homeNormX
            b.y = viewportH * b.homeNormY
            b.vx = 0f
            b.vy = 0f
            b.angRad = ((b.index % 2) * 2 - 1) * 0.18f
            b.open = 0.72f
            b.state = GardenButterflyState.FLUTTERING
        }
    }

    private fun triggerTakeoff(
        b: GardenButterfly,
        viewportW: Float,
        viewportH: Float,
    ) {
        val refW = if (viewportW > 1f) viewportW else 1080f
        val refH = if (viewportH > 1f) viewportH else 1920f
        val side = if (b.x >= refW * 0.5f) 1f else -1f
        b.state = GardenButterflyState.TAKEOFF
        b.takeoffTimerSec = 0.44f + (b.index % 2) * 0.08f
        b.vx = side * refW * (0.14f + (b.index % 2) * 0.05f)
        b.vy = -refH * (0.24f + (b.index % 3) * 0.04f)
        b.perchMode = GardenPerchMode.NONE
        b.perchSlotIdx = -1
        b.perchIsRose = false
    }

    private fun resolveBloomedRoseTarget(
        roseIdx: Int,
        nowMs: Int,
        breezeSec: Float,
        stage: GardenStageContext,
        touch: GardenTouchState,
        outIndex: Int,
    ): Boolean {
        val measured = stage.measured ?: return false
        val botany = stage.botany ?: return false
        val rose = botany.roses.getOrNull(roseIdx) ?: return false
        val hostVine = botany.vines.getOrNull(rose.attachedVineIndex)
        val localCenter =
            if (hostVine != null) {
                val vElapsedMs = (nowMs - hostVine.birthMs).toFloat().coerceAtLeast(0f)
                val ageSec = vElapsedMs / 1000f
                val birthSway = exp(-ageSec * 3.2f) * sin(ageSec * 11f) * 0.14f
                val breezeSway = sin(breezeSec * 1.45f + hostVine.swayPhase) * 0.035f
                val rx0 = hostVine.ptsX[0]
                val ry0 = hostVine.ptsY[0]
                val vMaxIdx = hostVine.ptsX.lastIndex
                val touchRadius = maxOf(measured.fontSizePx * 3.8f, min(stage.viewportWPx, stage.viewportHPx) * 0.42f)
                val touchLean =
                    computeVineTouchLeanRad(
                        rootX = rx0,
                        rootY = ry0,
                        tipX = hostVine.ptsX[vMaxIdx],
                        tipY = hostVine.ptsY[vMaxIdx],
                        touchLocalX = touch.smoothX - measured.topLeft.x,
                        touchLocalY = touch.smoothY - measured.topLeft.y,
                        touchWeight = touch.smoothWeight,
                        touchRadiusPx = touchRadius,
                    )
                rotatePointAround(
                    px = rose.x,
                    py = rose.y,
                    cx = rx0,
                    cy = ry0,
                    rad = birthSway + breezeSway + touchLean,
                )
            } else {
                Offset(rose.x, rose.y)
            }
        candX[outIndex] = measured.topLeft.x + localCenter.x
        candY[outIndex] = measured.topLeft.y + localCenter.y - rose.radius * 0.52f
        return true
    }

    private fun addWordCandidate(
        anchors: List<GardenWordAnchor>,
        aIdx: Int,
        halfBodyPad: Float,
    ) {
        if (candCount >= 3 || aIdx !in anchors.indices) return
        val a = anchors[aIdx]
        candX[candCount] = a.centerX
        candY[candCount] = a.topY - halfBodyPad
        candIsRose[candCount] = false
        candSlotIdx[candCount] = aIdx
        candCount++
    }

    private fun refreshCandidates(
        perchMode: GardenPerchMode,
        nowMs: Int,
        breezeSec: Float,
        stage: GardenStageContext,
        touch: GardenTouchState,
    ) {
        candCount = 0
        val w = stage.viewportWPx
        val h = stage.viewportHPx
        if (perchMode == GardenPerchMode.INTRO_CORNER) {
            candX[0] = w * 0.21f
            candY[0] = h * 0.78f
            candIsRose[0] = false
            candSlotIdx[0] = 0
            candX[1] = w * 0.83f
            candY[1] = h * 0.21f
            candIsRose[1] = false
            candSlotIdx[1] = 1
            candCount = 2
            return
        }
        if (perchMode != GardenPerchMode.LYRIC_ANCHOR) return
        val measured = stage.measured ?: return
        val anchors = measured.wordTopAnchors
        val botany = stage.botany
        val halfBodyPad = stage.butterflyBaseSizePx * 0.34f

        var bloomedRoseIdx = -1
        if (botany != null) {
            for (rIdx in botany.roses.indices) {
                if (nowMs >= botany.roses[rIdx].birthMs + 320) {
                    bloomedRoseIdx = rIdx
                    break
                }
            }
        }

        val wordCount = anchors.size
        if (wordCount == 0) return

        // Assign up to 3 distinct targets: prioritize wordTopAnchors + optional bloomed rose tip.
        if (wordCount == 1) {
            addWordCandidate(anchors, 0, halfBodyPad)
            if (bloomedRoseIdx >= 0 && resolveBloomedRoseTarget(bloomedRoseIdx, nowMs, breezeSec, stage, touch, candCount)) {
                candIsRose[candCount] = true
                candSlotIdx[candCount] = bloomedRoseIdx
                candCount++
            }
        } else if (wordCount == 2) {
            addWordCandidate(anchors, 0, halfBodyPad)
            addWordCandidate(anchors, 1, halfBodyPad)
            if (bloomedRoseIdx >= 0 && resolveBloomedRoseTarget(bloomedRoseIdx, nowMs, breezeSec, stage, touch, candCount)) {
                candIsRose[candCount] = true
                candSlotIdx[candCount] = bloomedRoseIdx
                candCount++
            }
        } else {
            addWordCandidate(anchors, 0, halfBodyPad)
            if (bloomedRoseIdx >= 0 && resolveBloomedRoseTarget(bloomedRoseIdx, nowMs, breezeSec, stage, touch, candCount)) {
                candIsRose[candCount] = true
                candSlotIdx[candCount] = bloomedRoseIdx
                candCount++
            } else {
                addWordCandidate(anchors, wordCount / 2, halfBodyPad)
            }
            addWordCandidate(anchors, wordCount - 1, halfBodyPad)
        }
    }

    fun step(
        dtSec: Float,
        nowMs: Int,
        breezeSec: Float,
        stage: GardenStageContext,
        touch: GardenTouchState,
    ) {
        val w = stage.viewportWPx
        val h = stage.viewportHPx
        if (w <= 1f || h <= 1f) return
        ensureInitialized(w, h)

        val anchorChanged = stage.anchorIndex != lastAnchorIndex
        val seeked = lastPlaybackMs != Int.MIN_VALUE && abs(nowMs - lastPlaybackMs) > 550
        lastAnchorIndex = stage.anchorIndex
        lastPlaybackMs = nowMs

        if (anchorChanged || seeked) {
            for (b in butterflies) {
                if (b.state == GardenButterflyState.PERCHED || b.state == GardenButterflyState.FLYING_TO_PERCH) {
                    triggerTakeoff(b, w, h)
                }
            }
        }

        val lines = stage.lines
        val activeLine = stage.activeLine
        val measured = stage.measured
        val perchMode =
            when {
                lines.isEmpty() -> GardenPerchMode.NONE
                nowMs < lines.first().start -> GardenPerchMode.INTRO_CORNER
                activeLine != null && measured != null -> {
                    val heldAfterTyping = nowMs >= measured.typingFinishMs + 900
                    val inBreak = activeLine.end > activeLine.start && nowMs > activeLine.end + 300
                    if (heldAfterTyping || inBreak) GardenPerchMode.LYRIC_ANCHOR else GardenPerchMode.NONE
                }
                else -> GardenPerchMode.NONE
            }

        if (perchMode == GardenPerchMode.NONE && lastPerchMode != GardenPerchMode.NONE) {
            for (b in butterflies) {
                if (b.state == GardenButterflyState.PERCHED || b.state == GardenButterflyState.FLYING_TO_PERCH) {
                    triggerTakeoff(b, w, h)
                }
            }
        }

        if (perchMode != GardenPerchMode.NONE) {
            refreshCandidates(perchMode, nowMs, breezeSec, stage, touch)
            for (i in 0 until candCount) {
                val b = butterflies[i]
                if (b.state == GardenButterflyState.FLUTTERING ||
                    (b.state == GardenButterflyState.FLYING_TO_PERCH && (b.perchMode != perchMode || anchorChanged))
                ) {
                    b.state = GardenButterflyState.FLYING_TO_PERCH
                    b.perchMode = perchMode
                    b.perchIsRose = candIsRose[i]
                    b.perchSlotIdx = candSlotIdx[i]
                    b.perchX = candX[i]
                    b.perchY = candY[i]
                } else if ((b.state == GardenButterflyState.PERCHED || b.state == GardenButterflyState.FLYING_TO_PERCH) &&
                    b.perchMode == perchMode &&
                    b.perchIsRose == candIsRose[i] &&
                    b.perchSlotIdx == candSlotIdx[i]
                ) {
                    // Track live perch coordinate (e.g. rose sway / touch lean / breeze) without teleporting.
                    b.perchX = candX[i]
                    b.perchY = candY[i]
                }
            }
        }
        lastPerchMode = perchMode

        val marginX = w * 0.06f
        val marginY = h * 0.08f
        val safePad = stage.butterflyBaseSizePx * 2.2f

        for (b in butterflies) {
            when (b.state) {
                GardenButterflyState.TAKEOFF -> {
                    b.takeoffTimerSec -= dtSec
                    val side = if (b.x >= w * 0.5f) 1f else -1f
                    b.vx += side * w * 0.22f * dtSec
                    b.vy += -h * 0.34f * dtSec
                    b.vx *= exp(-dtSec * 2.2f)
                    b.vy *= exp(-dtSec * 2.2f)
                    b.x += b.vx * dtSec
                    b.y += b.vy * dtSec
                    b.flapPhase += dtSec * 23f
                    b.open = (0.5f + 0.5f * sin(b.flapPhase)).coerceIn(0.08f, 1f)
                    val targetBank = (b.vx / (w * 0.35f)).coerceIn(-0.75f, 0.75f)
                    b.angRad += (targetBank - b.angRad) * (1f - exp(-dtSec * 10f))
                    if (b.takeoffTimerSec <= 0f) {
                        b.state = GardenButterflyState.FLUTTERING
                    }
                }

                GardenButterflyState.FLUTTERING -> {
                    val orbitA = breezeSec * b.orbitSpeed + b.phaseOffset
                    var tx = w * b.homeNormX + sin(orbitA) * w * b.orbitAmpX
                    var ty = h * b.homeNormY + sin(orbitA * 2f + 0.7f) * h * b.orbitAmpY

                    // Gently steer clear of the active typing text center when words are revealing.
                    if (perchMode == GardenPerchMode.NONE && measured != null) {
                        val boxLeft = measured.topLeft.x - safePad
                        val boxTop = measured.topLeft.y - safePad
                        val boxRight = measured.topLeft.x + measured.layout.size.width + safePad
                        val boxBottom = measured.topLeft.y + measured.layout.size.height + safePad
                        if (b.x in boxLeft..boxRight && b.y in boxTop..boxBottom) {
                            val cx = (boxLeft + boxRight) * 0.5f
                            val cy = (boxTop + boxBottom) * 0.5f
                            val rdx = b.x - cx
                            val rdy = b.y - cy
                            val rDist = hypot(rdx, rdy).coerceAtLeast(1f)
                            tx += (rdx / rDist) * w * 0.18f
                            ty += -h * 0.16f + (rdy / rDist) * h * 0.08f
                        }
                    }

                    val ax = (tx - b.x) * 4.2f - b.vx * 2.7f
                    val ay = (ty - b.y) * 4.2f - b.vy * 2.7f
                    b.vx += ax * dtSec
                    b.vy += ay * dtSec
                    b.x += b.vx * dtSec
                    b.y += b.vy * dtSec + sin(b.flapPhase * 0.45f) * 16f * dtSec
                    b.flapPhase += dtSec * b.flapSpeed
                    b.open = (0.5f + 0.5f * sin(b.flapPhase)).coerceIn(0.08f, 1f)
                    val targetBank = (b.vx / (w * 0.30f)).coerceIn(-0.72f, 0.72f)
                    b.angRad += (targetBank - b.angRad) * (1f - exp(-dtSec * 8f))
                }

                GardenButterflyState.FLYING_TO_PERCH -> {
                    val dx = b.perchX - b.x
                    val dy = b.perchY - b.y
                    val dist = hypot(dx, dy)
                    if (dist < 5f && hypot(b.vx, b.vy) < 34f) {
                        b.state = GardenButterflyState.PERCHED
                        b.x = b.perchX
                        b.y = b.perchY
                        b.vx = 0f
                        b.vy = 0f
                        b.sitFlexTimerSec = 0f
                        b.nextSitFlexInSec = 1.6f + b.index * 0.65f
                    } else {
                        // Curved swoop from afar, transitioning to soft critically damped landing near perch.
                        val arcFactor = ((dist - 24f) / 180f).coerceIn(0f, 1f)
                        val invDist = 1f / dist.coerceAtLeast(1f)
                        val perpX = -dy * invDist
                        val perpY = dx * invDist
                        val swirl = sin(dist * 0.014f + b.phaseOffset) * 52f * arcFactor
                        val pullK = if (dist < 48f) 11.5f else 6.8f
                        val dampK = if (dist < 48f) 6.4f else 4.2f
                        val ax = (dx + perpX * swirl) * pullK - b.vx * dampK
                        val ay = (dy + perpY * swirl) * pullK - b.vy * dampK
                        b.vx += ax * dtSec
                        b.vy += ay * dtSec
                        b.x += b.vx * dtSec
                        b.y += b.vy * dtSec

                        val flapRate = 6.5f + 10.5f * (dist / (h * 0.25f)).coerceIn(0f, 1f)
                        b.flapPhase += dtSec * flapRate
                        b.open = (0.45f + 0.45f * sin(b.flapPhase)).coerceIn(0.10f, 0.96f)
                        val settleBank =
                            if (dist < 56f) ((b.index % 2) * 2 - 1) * 0.18f
                            else (b.vx / (w * 0.32f)).coerceIn(-0.68f, 0.68f)
                        b.angRad += (settleBank - b.angRad) * (1f - exp(-dtSec * 9f))
                    }
                }

                GardenButterflyState.PERCHED -> {
                    val wordBreezeX = if (b.perchIsRose) 0f else sin(breezeSec * 1.45f + b.phaseOffset) * 2.0f
                    val wordBreezeY = if (b.perchIsRose) 0f else cos(breezeSec * 1.15f + b.phaseOffset) * 1.0f
                    b.x = b.perchX + wordBreezeX
                    b.y = b.perchY + wordBreezeY
                    b.flapPhase += dtSec * 2.15f

                    var burstBoost = 0f
                    if (b.sitFlexTimerSec > 0f) {
                        b.sitFlexTimerSec = (b.sitFlexTimerSec - dtSec).coerceAtLeast(0f)
                        val burstP = 1f - (b.sitFlexTimerSec / 0.56f)
                        burstBoost = 0.44f * sin(burstP * PI.toFloat())
                    } else {
                        b.nextSitFlexInSec -= dtSec
                        if (b.nextSitFlexInSec <= 0f) {
                            b.sitFlexTimerSec = 0.56f
                            b.nextSitFlexInSec = 2.6f + (b.index % 3) * 0.65f
                        }
                    }

                    // Calm breathing cycle: 0.22 + 0.14 * sin(ph) + occasional gentle wing-flex burst.
                    b.open = (0.22f + 0.14f * sin(b.flapPhase) + burstBoost).coerceIn(0.06f, 0.95f)
                    val sitTilt = ((b.index % 2) * 2 - 1) * 0.18f + sin(breezeSec * 1.2f + b.phaseOffset) * 0.04f
                    b.angRad += (sitTilt - b.angRad) * (1f - exp(-dtSec * 8f))
                }
            }

            b.x = b.x.coerceIn(marginX, (w - marginX).coerceAtLeast(marginX))
            b.y = b.y.coerceIn(marginY, (h - marginY).coerceAtLeast(marginY))
        }
    }
}

private fun DrawScope.drawGardenButterflies(
    flockState: GardenFlockState,
    baseSizePx: Float,
    textColor: Color,
    roseColor: Color,
    stemColor: Color,
    lineColor: Color,
    animationsDisabled: Boolean,
    scratch: GardenDrawScratch,
) {
    if (baseSizePx <= 1f) return
    val hindColor = lerp(textColor, roseColor, 0.18f)
    val rimColor = stemColor.copy(alpha = 0.36f)
    val rimStroke = scratch.roundStroke(1.0f)
    val antennaStroke = scratch.roundStroke((baseSizePx * 0.08f).coerceIn(0.9f, 1.8f))

    val count = if (animationsDisabled) 3 else flockState.butterflies.size
    for (i in 0 until count) {
        val b = flockState.butterflies[i]
        val bx =
            if (animationsDisabled) size.width * b.homeNormX
            else b.x
        val by =
            if (animationsDisabled) size.height * b.homeNormY
            else b.y
        if (bx <= 0f && by <= 0f) continue
        val s = baseSizePx * b.scale
        val open = if (animationsDisabled) 0.72f else b.open
        val wingScaleX = (0.18f + 0.82f * open).coerceIn(0.16f, 1.0f)
        val angDeg = (if (animationsDisabled) (((i % 2) * 2 - 1) * 0.18f) else b.angRad) * 180f / PI.toFloat()

        withTransform({
            translate(bx, by)
            rotate(angDeg, Offset.Zero)
        }) {
            // Draw left (-1f) and right (+1f) dual forewings + hindwings + spots.
            for (sideIdx in 0..1) {
                val side = if (sideIdx == 0) -1f else 1f
                val wSpan = s * wingScaleX

                // Hindwing (lower scalloped lobe).
                val wingPath = scratch.wingPath
                wingPath.rewind()
                wingPath.moveTo(0f, s * 0.04f)
                wingPath.cubicTo(
                    side * wSpan * 0.62f,
                    s * 0.08f,
                    side * wSpan * 0.92f,
                    s * 0.44f,
                    side * wSpan * 0.66f,
                    s * 0.78f,
                )
                wingPath.cubicTo(
                    side * wSpan * 0.38f,
                    s * 0.92f,
                    side * wSpan * 0.12f,
                    s * 0.66f,
                    0f,
                    s * 0.34f,
                )
                wingPath.close()
                drawPath(path = wingPath, color = hindColor.copy(alpha = 0.88f))
                drawPath(path = wingPath, color = rimColor, style = rimStroke)

                // Forewing (upper sweeping lobe).
                wingPath.rewind()
                wingPath.moveTo(0f, -s * 0.14f)
                wingPath.cubicTo(
                    side * wSpan * 0.48f,
                    -s * 0.96f,
                    side * wSpan * 1.18f,
                    -s * 0.92f,
                    side * wSpan * 1.08f,
                    -s * 0.22f,
                )
                wingPath.cubicTo(
                    side * wSpan * 0.96f,
                    s * 0.18f,
                    side * wSpan * 0.36f,
                    s * 0.24f,
                    0f,
                    s * 0.16f,
                )
                wingPath.close()
                drawPath(path = wingPath, color = textColor.copy(alpha = 0.93f))
                drawPath(path = wingPath, color = rimColor, style = rimStroke)

                // Inner wing spots (roseColor + delicate lineColor accent).
                val spotPath = scratch.spotPath
                spotPath.rewind()
                val fSpotX = side * wSpan * 0.58f
                val fSpotY = -s * 0.34f
                val fRx = (wSpan * 0.20f).coerceAtLeast(1f)
                val fRy = s * 0.16f
                spotPath.moveTo(fSpotX - fRx, fSpotY)
                spotPath.cubicTo(fSpotX - fRx, fSpotY - fRy, fSpotX + fRx, fSpotY - fRy, fSpotX + fRx, fSpotY)
                spotPath.cubicTo(fSpotX + fRx, fSpotY + fRy, fSpotX - fRx, fSpotY + fRy, fSpotX - fRx, fSpotY)
                spotPath.close()
                drawPath(path = spotPath, color = roseColor.copy(alpha = 0.90f))

                val hSpotX = side * wSpan * 0.42f
                val hSpotY = s * 0.44f
                val hR = (wSpan * 0.12f).coerceAtLeast(0.8f)
                drawCircle(
                    color = lineColor.copy(alpha = 0.72f),
                    radius = hR,
                    center = Offset(hSpotX, hSpotY),
                )
            }

            // Slender body (thorax + abdomen) & curved antennae in stemColor.
            val bodyPath = scratch.bodyPath
            bodyPath.rewind()
            val bw = (s * 0.085f).coerceAtLeast(1.2f)
            bodyPath.moveTo(0f, -s * 0.38f)
            bodyPath.cubicTo(bw, -s * 0.28f, bw, s * 0.16f, 0f, s * 0.48f)
            bodyPath.cubicTo(-bw, s * 0.16f, -bw, -s * 0.28f, 0f, -s * 0.38f)
            bodyPath.close()
            drawPath(path = bodyPath, color = stemColor)

            val curlPath = scratch.curlPath
            for (sideIdx in 0..1) {
                val side = if (sideIdx == 0) -1f else 1f
                curlPath.rewind()
                curlPath.moveTo(side * bw * 0.35f, -s * 0.34f)
                curlPath.quadraticTo(
                    side * s * 0.14f,
                    -s * 0.62f,
                    side * s * 0.28f,
                    -s * 0.70f,
                )
                drawPath(path = curlPath, color = stemColor, style = antennaStroke)
                drawCircle(
                    color = roseColor.copy(alpha = 0.9f),
                    radius = (s * 0.045f).coerceAtLeast(1.0f),
                    center = Offset(side * s * 0.28f, -s * 0.70f),
                )
            }
        }
    }
}
