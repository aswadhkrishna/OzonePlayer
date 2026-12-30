/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import java.lang.Character
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalAnimationsDisabled

/**
 * Book Highlight lyrics mode.
 *
 * One unified, gapless 5x5 Book Grid on an oversized canvas: every cell is
 * a single serif prose [Text] that fills the cell (no floating lyric texts,
 * no background tiles behind a separate lyric layer). Lyric lines are
 * embedded inline as styled spans inside prose cells in the inner 3x3 core
 * (cols/rows 1..3), always surrounded by one outer ring of pure prose; the
 * deterministic mod-9 cycle in `cellForLineIndex` places consecutive lines
 * in distinct core cells. The active lyric span is styled SansSerif Black
 * and highlighted inside its own cell's `drawWithContent` (bleed/core rects
 * behind the glyphs, a translucent wash over them).
 *
 * Camera: the oversized canvas sits in a viewport-sized, clipped,
 * `Alignment.TopStart` container (never Center, whose negative half-canvas
 * offset would fight the origin-(0,0) layer math). The canvas
 * `graphicsLayer` uses `TransformOrigin(0f, 0f)` with
 * `translation = safeCenter - (baseCamera + penFollow) * scale`. The
 * base camera target is the active lyric span's real layout bounding-box
 * center inside its cell once runs exist (pre-cached across the rolling
 * window `anchor ± 2` so the bbox is known on frame 0), and the active
 * cell's geometric center (or the canvas center when there is no anchor)
 * before that — never (0, 0). While the Stabilo highlight sweeps, a
 * damped pen-tip follow offset (`penFollowX/Y`) glides smoothly toward
 * `(tip - lyricCenter) * 0.35f`, strictly clamped within `±16%` viewport
 * width / `±8%` viewport height, and decays to `0` during pans and
 * instrumental holds. The oversized canvas child carries NO RenderEffect
 * (its RenderNode bounds would clip canvas/highlight bleed). The AGSL paper
 * effect — grain + vignette + velocity directional motion blur — lives on
 * the viewport-sized clipped stage wrapper instead: `clipToBounds()` precedes
 * its `graphicsLayer` so the effect rasterizes at 1x viewport, never on the
 * oversized canvas child or the root. If the effect is null (pre-API 33,
 * compile failure, or zero size on the first frame) the background color
 * plus the edgeBrush overlay still render.
 *
 * The frame clock ([playbackPosition]) is read inside `drawWithContent`
 * (the highlight sweep) and inside effects (`snapshotFlow` active-index
 * collector, frame-clock seek & pen-tip loop), plus once per [lines] to
 * seed the initial active index — never as a continuously-tracked
 * composition read. All hooks are unconditional so hook order is stable
 * when [lines] is empty; with no lines the pure-prose grid still renders
 * over the paper, so the page is never blank.
 */
@Composable
internal fun BookHighlightLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    safeCenterYFraction: Float = 0.47f,
) {
    // Seeded once per [lines] from the current position so the first frame
    // already anchors on the playing line; the snapshotFlow below then keeps
    // it live (and emits immediately on first collection). indexOfActiveLine
    // returns -1 only for empty lines and 0 before the first line, so
    // coerceAtLeast(0) preserves the old 0 fallback for the empty case.
    var activeIndex by remember(lines) {
        mutableIntStateOf(
            if (lines.isEmpty()) 0
            else indexOfActiveLine(lines, playbackPosition()).coerceAtLeast(0),
        )
    }

    LaunchedEffect(lines) {
        snapshotFlow { playbackPosition() }
            .map { pos -> indexOfActiveLine(lines, pos) }
            .distinctUntilChanged()
            .collect { activeIndex = it }
    }

    val density = LocalDensity.current
    val animationsDisabled = LocalAnimationsDisabled.current

    // Retained anchor: last non-blank line (instrumental gaps hold it).
    // Plain computation (not a hook); -1 only when there are no lines.
    val anchorIndex = if (lines.isEmpty()) -1 else retainedLineIndex(lines, activeIndex)
    val isHeld = anchorIndex >= 0 && anchorIndex != activeIndex

    // Camera state. baseX/baseY are px canvas centers (NaN until the first
    // pan snap); read only inside the canvas graphicsLayer.
    val baseX = remember { Animatable(Float.NaN) }
    val baseY = remember { Animatable(Float.NaN) }
    val baseScale = remember { Animatable(1.06f) }

    // Zero-recomposition Stabilo pen-tip follow offset (canvas px) and
    // instantaneous velocity (canvas px/s). Read only inside graphicsLayer.
    val penFollowX = remember { mutableFloatStateOf(0f) }
    val penFollowY = remember { mutableFloatStateOf(0f) }
    val penVelX = remember { mutableFloatStateOf(0f) }
    val penVelY = remember { mutableFloatStateOf(0f) }

    // Wall-clock seek detector state (plain object; never triggers recomposition).
    val seekClockState = remember { BookSeekClockState() }

    // Pre-cached cell layouts across the rolling window (anchor ± 2) so
    // the upcoming active lyric's bbox is already known on frame 0 without
    // clearing/retargeting on anchor changes.
    val cellLayouts = remember { mutableStateMapOf<Int, CachedBookCellLayout>() }

    // Instrumental-hold breathing: only ticks continuously in FULL visual mode.
    val breathingAlpha by
        if (!animationsDisabled) {
            val breathingTransition =
                rememberInfiniteTransition(label = "BookPageBreathing")
            breathingTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 1600),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "BookPageBreathingAlpha",
            )
        } else {
            remember { mutableFloatStateOf(0.98f) }
        }

    // AGSL paper grain/vignette (API 33+). The holder class is only ever
    // instantiated under the SDK check (same guard as LavaBackground);
    // below API 33 paperEffect stays null and the gradient edge overlay
    // below is the vignette fallback. RuntimeShader is never referenced
    // outside the guarded holder. This effect lives on the
    // viewport-sized clipToBounds stage wrapper (1x RenderNode) below —
    // never on the root or the oversized canvas child.
    var paperSize by remember { mutableStateOf(IntSize.Zero) }
    val paperSeed = (if (anchorIndex >= 0) anchorIndex else 0).mod(10).toFloat()
    // runCatching at both construction sites: a hypothetical AGSL compile
    // or RenderEffect creation failure on an API 33+ device degrades to a
    // null effect here, leaving the gradient edge overlay as the vignette
    // fallback instead of crashing composition.
    val paperShaderHolder =
        remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { BookPaperShaderHolder() }.getOrNull()
            } else {
                null
            }
        }
    // The cached static paperEffect is remembered inside the
    // BoxWithConstraints scope below (keyed also by safeCenterX/Y) so its
    // uFocusCenter uniform carries the real focal center, not (0, 0).

    val edgeBrush =
        remember {
            val edge = BookEdgeColor
            Brush.verticalGradient(
                colorStops =
                    arrayOf(
                        0f to edge.copy(alpha = 0.10f),
                        0.18f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1f to edge.copy(alpha = 0.12f),
                    ),
            )
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .onSizeChanged { paperSize = it }
                .background(BookPaperColor),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Viewport size (Dp), with a finite fallback so no Dp.Infinity
            // ever leaks into canvas geometry. px sizes are captured as
            // plain Floats here, before any layer lambda reads them.
            val viewportW =
                if (maxWidth != Dp.Infinity && maxWidth != Dp.Unspecified && maxWidth > 0.dp) {
                    maxWidth
                } else {
                    360.dp
                }
            val viewportH =
                if (maxHeight != Dp.Infinity && maxHeight != Dp.Unspecified && maxHeight > 0.dp) {
                    maxHeight
                } else {
                    640.dp
                }
            val viewportWPx = with(density) { viewportW.toPx() }
            val viewportHPx = with(density) { viewportH.toPx() }

            // Unified 5x5 grid geometry (Dp).
            val gutterX = 20.dp
            val gutterY = 4.dp
            val cellW = viewportW * 0.78f
            val cellH = viewportH * 0.78f
            val canvasW = cellW * 5f + gutterX * 4f
            val canvasH = cellH * 5f + gutterY * 4f

            // Same geometry in px (plain Floats, captured before layers).
            val gutterXPx = with(density) { gutterX.toPx() }
            val gutterYPx = with(density) { gutterY.toPx() }
            val cellWPx = with(density) { cellW.toPx() }
            val cellHPx = with(density) { cellH.toPx() }
            val canvasWPx = with(density) { canvasW.toPx() }
            val canvasHPx = with(density) { canvasH.toPx() }
            // Single source for the cell content padding: used by the inner
            // Box padding, the linesPerCell math, and (as px) the camera bbox.
            val cellPadH = 18.dp
            val cellPadV = 6.dp
            val cellPadHPx = with(density) { cellPadH.toPx() }
            val cellPadVPx = with(density) { cellPadV.toPx() }
            val cellInnerHPx = (cellHPx - cellPadVPx * 2f).coerceAtLeast(1f)
            val safeCenterX = viewportWPx * 0.50f
            val safeCenterY = viewportHPx * safeCenterYFraction.coerceIn(0.30f, 0.65f)

            // Cached static (zero-velocity) paper effect for the stage.
            // Remembered HERE, after safeCenterX/Y exist, and keyed by them
            // so uFocusCenter is always the real focal center (never the
            // (0, 0) default); recreated when seed/size/focus change.
            // Uniforms are set inside createEffect() so the fresh
            // RenderEffect carries them (uniform mutation alone is not
            // reliably picked up by the RenderNode).
            val paperEffect =
                remember(
                    paperShaderHolder,
                    paperSeed,
                    paperSize.width,
                    paperSize.height,
                    safeCenterX,
                    safeCenterY,
                ) {
                    // Zero-size guard: paperSize starts at IntSize.Zero, so
                    // on the first frame uSize would be coerced to 1x1 and
                    // the vignette would compute against a 1px extent
                    // (one-frame dark flash).
                    if (
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            paperSize.width > 0 &&
                            paperSize.height > 0
                    ) {
                        runCatching {
                            paperShaderHolder?.createEffect(
                                seed = paperSeed,
                                width = paperSize.width.toFloat(),
                                height = paperSize.height.toFloat(),
                                focusX = safeCenterX,
                                focusY = safeCenterY,
                            )
                        }.getOrNull()
                    } else {
                        null
                    }
                }

            // Lines of prose that fit one cell under the vertical padding
            // (fontScale-aware via sp -> Dp conversion).
            val lineHeightDp = with(density) { 32.sp.toDp() }
            val linesPerCell =
                floor(((cellH - cellPadV * 2) / lineHeightDp).toDouble()).toInt().coerceAtLeast(3)
            // Rough chars-per-line estimate for the prefix/fill budgeting in
            // buildBookCells: ~half the 23sp font size per average glyph.
            val approxCharWidthDp = with(density) { 11.sp.toDp() }
            val charsPerLineEstimate =
                if (approxCharWidthDp > 0.dp) {
                    ((cellW - cellPadH * 2) / approxCharWidthDp).toInt().coerceIn(10, 80)
                } else {
                    30
                }

            // Geometric camera fallback: the anchor cell's center in canvas
            // px, or the canvas center with no anchor. NEVER (0, 0).
            val anchorCell: Pair<Int, Int>? =
                if (anchorIndex >= 0) cellForLineIndex(anchorIndex) else null
            val geometricCenter: Offset =
                if (anchorCell != null) {
                    Offset(
                        x = anchorCell.first * (cellWPx + gutterXPx) + cellWPx / 2f,
                        y = anchorCell.second * (cellHPx + gutterYPx) + cellHPx / 2f,
                    )
                } else {
                    Offset(x = canvasWPx / 2f, y = canvasHPx / 2f)
                }
            val layerFallbackX = geometricCenter.x
            val layerFallbackY = geometricCenter.y

            // Rolling window: anchor ± 2, in indices, non-blank except the
            // anchor itself (retained non-blank unless every line is blank).
            // Max 5 lyrics, each in a distinct inner-core cell (mod-9 cycle).
            val windowIndices: List<Int> =
                if (anchorIndex >= 0) {
                    (anchorIndex - 2..anchorIndex + 2)
                        .filter { it in lines.indices }
                        .filter { index -> index == anchorIndex || lines[index].lineText().isNotBlank() }
                } else {
                    emptyList()
                }

            val cells =
                remember(
                    lines,
                    windowIndices,
                    anchorIndex,
                    cellW,
                    cellH,
                    gutterX,
                    gutterY,
                    linesPerCell,
                    charsPerLineEstimate,
                ) {
                    buildBookCells(
                        lines = lines,
                        windowIndices = windowIndices,
                        anchorIndex = anchorIndex,
                        cellW = cellW,
                        cellH = cellH,
                        gutterX = gutterX,
                        gutterY = gutterY,
                        linesPerCell = linesPerCell,
                        charsPerLineEstimate = charsPerLineEstimate,
                    )
                }

            val activeCell = cells.firstOrNull { it.lyricIndex == anchorIndex && anchorIndex >= 0 }
            val activeRange = activeCell?.lyricRange
            val activeCellPlainText = activeCell?.plainText.orEmpty()
            // Single source of truth for the camera bbox origin: the cell
            // actually found for drawing (activeCell), falling back to the
            // recomputed cycle cell only when no active cell exists.
            val cameraAnchorCell: Pair<Int, Int>? =
                activeCell?.let { it.col to it.row } ?: anchorCell

            // Prune cached layouts outside the rolling window so the map stays <= 5 entries.
            LaunchedEffect(windowIndices) {
                val keys = cellLayouts.keys.toList()
                for (key in keys) {
                    if (key !in windowIndices) {
                        cellLayouts.remove(key)
                    }
                }
            }

            val activeCellLayoutEntry =
                if (anchorIndex >= 0) cellLayouts[anchorIndex] else null
            val activeLayout =
                if (
                    activeCellLayoutEntry != null &&
                        activeCellLayoutEntry.plainText == activeCellPlainText
                ) {
                    activeCellLayoutEntry.layout
                } else {
                    null
                }

            // Cached logical BiDi runs for the active lyric span in its
            // cell's layout (either pre-cached from the rolling window or
            // freshly laid out in active style). The range end is EXCLUSIVE:
            // lyricRange.last is inclusive, hence + 1.
            val activeRuns: List<BookHighlightRun> =
                remember(
                    activeLayout,
                    anchorIndex,
                    activeRange,
                    activeCellPlainText,
                    cellInnerHPx,
                ) {
                    val layout = activeLayout
                    val range = activeRange
                    if (
                        layout != null &&
                            range != null &&
                            anchorIndex >= 0 &&
                            layout.layoutInput.text.text == activeCellPlainText
                    ) {
                        buildHighlightRuns(layout, range.first, range.last + 1, cellInnerHPx)
                    } else {
                        emptyList()
                    }
                }

            val activeRunsCenter: Offset? =
                remember(activeRuns) {
                    if (activeRuns.isEmpty()) {
                        null
                    } else {
                        val minLeft = activeRuns.minOf { it.minLeft }
                        val maxRight = activeRuns.maxOf { it.maxRight }
                        val minTop = activeRuns.minOf { it.top }
                        val maxBottom = activeRuns.maxOf { it.bottom }
                        Offset((minLeft + maxRight) / 2f, (minTop + maxBottom) / 2f)
                    }
                }

            // Desired camera center in canvas px: active lyric bbox center once
            // runs exist, falling back to geometricCenter when uncached.
            val desiredCameraTarget: Offset =
                remember(activeRunsCenter, cameraAnchorCell, geometricCenter, cellWPx, gutterXPx, cellHPx, gutterYPx, cellPadHPx, cellPadVPx) {
                    if (activeRunsCenter != null && cameraAnchorCell != null) {
                        Offset(
                            x = cameraAnchorCell.first * (cellWPx + gutterXPx) + cellPadHPx +
                                activeRunsCenter.x,
                            y = cameraAnchorCell.second * (cellHPx + gutterYPx) + cellPadVPx +
                                activeRunsCenter.y,
                        )
                    } else {
                        geometricCenter
                    }
                }

            val latestDesiredTarget = rememberUpdatedState(desiredCameraTarget)
            val latestAnchorIndex = rememberUpdatedState(anchorIndex)
            val latestIsHeld = rememberUpdatedState(isHeld)
            val latestActiveRuns = rememberUpdatedState(activeRuns)
            val latestActiveRunsCenter = rememberUpdatedState(activeRunsCenter)
            val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
            val latestViewportWPx = rememberUpdatedState(viewportWPx)
            val latestViewportHPx = rememberUpdatedState(viewportHPx)

            // Frame-clock loop (zero recomposition):
            // 1) Wall-clock true seek detection with pause/resume safety:
            //    only evaluates when wallDeltaMs in 1..300L; resets baseline on
            //    background return or pause-resume jumps (> 300L).
            // 2) Damped Stabilo pen-tip follow (<= +-16% W / +-8% H) + decay
            //    to 0 during pans and instrumental holds, plus instantaneous
            //    pen velocity (penVelX, penVelY) for Phase 3 AGSL motion blur.
            LaunchedEffect(lines) {
                seekClockState.reset()
                while (true) {
                    withFrameNanos { frameNanos ->
                        val nowWallMs = frameNanos / 1_000_000L
                        val nowMs = playbackPosition()
                        val wallDeltaMs = seekClockState.advanceFrame(nowMs, nowWallMs)
                        if (wallDeltaMs !in 1L..300L) {
                            return@withFrameNanos
                        }

                        val animDisabled = latestAnimationsDisabled.value
                        val runs = latestActiveRuns.value
                        val runsCenter = latestActiveRunsCenter.value
                        val aIndex = latestAnchorIndex.value
                        val held = latestIsHeld.value
                        val vpW = latestViewportWPx.value
                        val vpH = latestViewportHPx.value
                        val activeLine = if (aIndex in lines.indices) lines[aIndex] else null
                        val isPanning = baseX.isRunning || baseY.isRunning

                        val targetFollowX: Float
                        val targetFollowY: Float
                        if (
                            animDisabled ||
                                held ||
                                isPanning ||
                                runs.isEmpty() ||
                                runsCenter == null ||
                                activeLine == null
                        ) {
                            targetFollowX = 0f
                            targetFollowY = 0f
                        } else {
                            val fraction = lineSweepFraction(activeLine, nowMs)
                            val segments = consumedSegmentsForProgress(runs, fraction)
                            val tip =
                                if (segments.isNotEmpty()) {
                                    segments.last().tip
                                } else {
                                    val firstRun = runs.first()
                                    Offset(
                                        x = if (!firstRun.isRtl) firstRun.minLeft else firstRun.maxRight,
                                        y = (firstRun.top + firstRun.bottom) / 2f,
                                    )
                                }
                            val maxFollowX = vpW * 0.16f
                            val maxFollowY = vpH * 0.08f
                            targetFollowX =
                                ((tip.x - runsCenter.x) * 0.35f).coerceIn(-maxFollowX, maxFollowX)
                            targetFollowY =
                                ((tip.y - runsCenter.y) * 0.35f).coerceIn(-maxFollowY, maxFollowY)
                        }

                        if (animDisabled) {
                            if (penFollowX.floatValue != 0f) penFollowX.floatValue = 0f
                            if (penFollowY.floatValue != 0f) penFollowY.floatValue = 0f
                            if (penVelX.floatValue != 0f) penVelX.floatValue = 0f
                            if (penVelY.floatValue != 0f) penVelY.floatValue = 0f
                        } else {
                            val dtSec = (wallDeltaMs.coerceAtMost(50L)).toFloat() / 1000f
                            val curX = penFollowX.floatValue
                            val curY = penFollowY.floatValue
                            val lambda = if (isPanning || held) 11f else 7.5f
                            val alpha = 1f - exp(-lambda * dtSec)
                            val nextX =
                                if (abs(targetFollowX - curX) < 0.05f) {
                                    targetFollowX
                                } else {
                                    curX + (targetFollowX - curX) * alpha
                                }
                            val nextY =
                                if (abs(targetFollowY - curY) < 0.05f) {
                                    targetFollowY
                                } else {
                                    curY + (targetFollowY - curY) * alpha
                                }
                            if (nextX != curX) penFollowX.floatValue = nextX
                            if (nextY != curY) penFollowY.floatValue = nextY
                            penVelX.floatValue = if (nextX != curX) (nextX - curX) / dtSec else 0f
                            penVelY.floatValue = if (nextY != curY) (nextY - curY) / dtSec else 0f
                        }
                    }
                }
            }

            // Camera pan: keyed on anchorIndex so normal line transitions launch
            // ONE uninterrupted 380..580ms FastOutSlowInEasing pan + 0.91f..1.06f
            // zoom breath directly toward the pre-cached lyric bbox. Late
            // layout refinements (e.g. 23sp -> 25sp upgrade or post-seek layout)
            // smoothly retarget baseX/baseY via animateTo without cancelling the
            // zoom breath or snapping. snapAll() runs strictly on initial mount
            // (NaN), animationsDisabled, or confirmed wall-clock user seeks.
            LaunchedEffect(anchorIndex, lines, animationsDisabled) {
                if (anchorIndex < 0 || anchorIndex !in lines.indices) return@LaunchedEffect

                val initialTarget = latestDesiredTarget.value
                val startX = baseX.value
                val startY = baseY.value
                val nowWallMs = System.nanoTime() / 1_000_000L
                val isConfirmedSeek =
                    seekClockState.consumeRecentSeek(
                        nowMs = playbackPosition(),
                        nowWallMs = nowWallMs,
                    )

                suspend fun snapAll(tx: Float, ty: Float) {
                    penFollowX.floatValue = 0f
                    penFollowY.floatValue = 0f
                    penVelX.floatValue = 0f
                    penVelY.floatValue = 0f
                    baseX.snapTo(tx)
                    baseY.snapTo(ty)
                    baseScale.snapTo(1.06f)
                }

                if (startX.isNaN() || startY.isNaN() || animationsDisabled || isConfirmedSeek) {
                    snapAll(initialTarget.x, initialTarget.y)
                    var trackedTarget = initialTarget
                    snapshotFlow { latestDesiredTarget.value }.collect { refined ->
                        if (
                            hypot(refined.x - trackedTarget.x, refined.y - trackedTarget.y) > 1.5f
                        ) {
                            trackedTarget = refined
                            if (animationsDisabled) {
                                snapAll(refined.x, refined.y)
                            } else {
                                // Smoothly animate when an uncached layout arrives after mount/seek.
                                coroutineScope {
                                    launch {
                                        baseX.animateTo(
                                            refined.x,
                                            tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                        )
                                    }
                                    launch {
                                        baseY.animateTo(
                                            refined.y,
                                            tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val dxViewports = (initialTarget.x - startX) / viewportWPx.coerceAtLeast(1f)
                    val dyViewports = (initialTarget.y - startY) / viewportHPx.coerceAtLeast(1f)
                    val distance = sqrt(dxViewports * dxViewports + dyViewports * dyViewports)
                    val panDurationMs = (360f + distance * 135f).toInt().coerceIn(380, 580)
                    val panEndWallMs = nowWallMs + panDurationMs

                    coroutineScope {
                        suspend fun animateXY(target: Offset, durationMillis: Int) {
                            coroutineScope {
                                launch {
                                    baseX.animateTo(
                                        target.x,
                                        tween(
                                            durationMillis = durationMillis,
                                            easing = FastOutSlowInEasing,
                                        ),
                                    )
                                }
                                launch {
                                    baseY.animateTo(
                                        target.y,
                                        tween(
                                            durationMillis = durationMillis,
                                            easing = FastOutSlowInEasing,
                                        ),
                                    )
                                }
                            }
                        }

                        launch {
                            if (distance > 0.75f) {
                                val outMillis = (panDurationMs * 42) / 100
                                baseScale.animateTo(
                                    0.91f,
                                    tween(durationMillis = outMillis, easing = FastOutSlowInEasing),
                                )
                                baseScale.animateTo(
                                    1.06f,
                                    tween(
                                        durationMillis = panDurationMs - outMillis,
                                        easing = FastOutSlowInEasing,
                                    ),
                                )
                            } else {
                                baseScale.animateTo(
                                    1.06f,
                                    tween(
                                        durationMillis = panDurationMs,
                                        easing = FastOutSlowInEasing,
                                    ),
                                )
                            }
                        }

                        var currentTarget = initialTarget
                        var xyJob: Job = launch { animateXY(currentTarget, panDurationMs) }

                        snapshotFlow { latestDesiredTarget.value }.collect { refined ->
                            if (
                                hypot(refined.x - currentTarget.x, refined.y - currentTarget.y) > 1.5f
                            ) {
                                currentTarget = refined
                                xyJob.cancel()
                                val remainingMs =
                                    (panEndWallMs - System.nanoTime() / 1_000_000L)
                                        .coerceIn(220L, panDurationMs.toLong())
                                        .toInt()
                                xyJob = launch { animateXY(currentTarget, remainingMs) }
                            }
                        }
                    }
                }
            }

            // Viewport container: clipped to the viewport, TopStart origin
            // so the canvas layer's origin-(0,0) math is exact (a Center
            // alignment would pre-offset the oversized canvas by a negative
            // half-canvas and break the translation formula). The AGSL
            // paper effect (grain + vignette + velocity motion blur) lives
            // on this viewport-sized clipped stage wrapper — never on the
            // oversized canvas child, whose RenderNode bounds would clip.
            // clipToBounds() precedes graphicsLayer so the effect
            // rasterizes at 1x viewport; the canvas layer itself carries
            // no RenderEffect — see the class KDoc.
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .graphicsLayer {
                            clip = false
                            // Combined velocity (layer phase, not composition):
                            // camera pan velocity + pen-tip follow velocity,
                            // converted to viewport px per 60Hz frame and clamped
                            // to a 20px smear vector (uVelocity is the shader's
                            // total blur vector in fragCoord px).
                            val scaleNow =
                                if (baseScale.value.isNaN() || !baseScale.value.isFinite()) {
                                    1.06f
                                } else {
                                    baseScale.value
                                }
                            val baseVx =
                                if (
                                    baseX.value.isNaN() ||
                                        baseX.velocity.isNaN() ||
                                        !baseX.velocity.isFinite()
                                ) {
                                    0f
                                } else {
                                    baseX.velocity
                                }
                            val baseVy =
                                if (
                                    baseY.value.isNaN() ||
                                        baseY.velocity.isNaN() ||
                                        !baseY.velocity.isFinite()
                                ) {
                                    0f
                                } else {
                                    baseY.velocity
                                }
                            val followVx =
                                if (penVelX.floatValue.isNaN() || !penVelX.floatValue.isFinite()) {
                                    0f
                                } else {
                                    penVelX.floatValue
                                }
                            val followVy =
                                if (penVelY.floatValue.isNaN() || !penVelY.floatValue.isFinite()) {
                                    0f
                                } else {
                                    penVelY.floatValue
                                }
                            var totalVx =
                                if (animationsDisabled) {
                                    0f
                                } else {
                                    (baseVx * scaleNow + followVx * scaleNow) / 60f
                                }
                            var totalVy =
                                if (animationsDisabled) {
                                    0f
                                } else {
                                    (baseVy * scaleNow + followVy * scaleNow) / 60f
                                }
                            val speed = hypot(totalVx, totalVy)
                            if (speed > 20f && speed > 0f) {
                                val clampScale = 20f / speed
                                totalVx *= clampScale
                                totalVy *= clampScale
                            }
                            // While panning/gliding (> 0.35px), update the live
                            // RuntimeShader and recreate its RenderEffect every
                            // frame so Android's RenderNode picks up live
                            // uVelocity; when settled/paused, reuse the cached
                            // static RenderEffect with zero allocations.
                            val stageW = paperSize.width.toFloat()
                            val stageH = paperSize.height.toFloat()
                            renderEffect =
                                if (
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !animationsDisabled &&
                                        stageW > 0f &&
                                        stageH > 0f &&
                                        hypot(totalVx, totalVy) > 0.35f
                                ) {
                                    paperShaderHolder?.createLiveEffect(
                                        seed = paperSeed,
                                        width = stageW,
                                        height = stageH,
                                        stepX = totalVx,
                                        stepY = totalVy,
                                        focusX = safeCenterX,
                                        focusY = safeCenterY,
                                    ) ?: paperEffect
                                } else {
                                    paperEffect
                                }
                        },
                contentAlignment = Alignment.TopStart,
            ) {
                // Custom Layout (replaces requiredWidth/requiredHeight on
                // the canvas): the child is measured at the fixed oversized
                // grid size and placed at (0, 0), while this Layout reports
                // the viewport size — so apparentToRealOffset at the stage
                // origin stays (0, 0). Math check: with TransformOrigin
                // (0, 0) and translation = safeCenter - cam * scale, the
                // canvas point cam maps to cam * scale + (safeCenter -
                // cam * scale) = safeCenter. For cell (2, 2) the geometric
                // cam is its center (2 * (cell + gutter) + cell / 2), and
                // the bbox cam is the lyric-span center inside that cell —
                // either way that point lands exactly on safeCenter.
                Layout(
                    content = {
                        Box(
                            modifier =
                                Modifier
                                    .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0f)
                                clip = false
                                val scaleNow = baseScale.value
                                scaleX = scaleNow
                                scaleY = scaleNow
                                val camX =
                                    (if (baseX.value.isNaN()) layerFallbackX else baseX.value) +
                                        penFollowX.floatValue
                                val camY =
                                    (if (baseY.value.isNaN()) layerFallbackY else baseY.value) +
                                        penFollowY.floatValue
                                translationX = safeCenterX - camX * scaleNow
                                translationY = safeCenterY - camY * scaleNow
                                alpha =
                                    if (isHeld && !animationsDisabled) breathingAlpha else 1f
                            },
                ) {
                    val cellTextStyle =
                        TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontSize = 23.sp,
                            lineHeight = 32.sp,
                            color = BookProseColor,
                        )
                    cells.forEach { cell ->
                        val lyricLine = cell.lyricIndex?.let { lines.getOrNull(it) }
                        val isActiveCell =
                            cell.lyricIndex != null && cell.lyricIndex == anchorIndex && anchorIndex >= 0
                        // Cell-sized box at its grid offset. Clicks sit on
                        // the outermost cell container, outside the inner
                        // padding Box, so taps land anywhere in the cell.
                        // Pure-prose cells are not clickable. The paper
                        // background sits behind the Text, so cells/gutters
                        // stay seamless paper even if text ever underfills.
                        Box(
                            modifier =
                                Modifier
                                    .offset(x = cell.leftDp, y = cell.topDp)
                                    .size(width = cellW, height = cellH)
                                    .clipToBounds()
                                    .background(BookPaperColor)
                                    .then(
                                        if (lyricLine != null) {
                                            Modifier.combinedClickable(
                                                onClick = { onLineClicked(lyricLine) },
                                                onLongClick = { onLinePressed(lyricLine) },
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                        ) {
                            // Content padding lives on this inner Box, NOT on
                            // the Text: the Text's draw bounds then start
                            // exactly at the padded glyph origin, so highlight
                            // rects coincide with glyphs and the camera bbox
                            // math adds exactly (cellPadHPx, cellPadVPx).
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = cellPadH, vertical = cellPadV),
                            ) {
                                if (isActiveCell && lyricLine != null) {
                                    Text(
                                        text = cell.annotated,
                                        style = cellTextStyle,
                                        maxLines = linesPerCell + 2,
                                        overflow = TextOverflow.Clip,
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                // No Offscreen graphicsLayer here: it
                                                // rasterized the Text to its bounds and
                                                // clipped the drawWithContent bleed rects
                                                // extending past the Text edges. The
                                                // behind-glyph rects composite fine in
                                                // this same draw scope before drawContent.
                                                .drawWithContent {
                                                    // ONLY place playbackPosition() is
                                                    // called for the sweep: a draw-phase
                                                    // read, so per-frame changes
                                                    // invalidate draw only, never
                                                    // recomposition. The highlight is
                                                    // drawn inside this cell's own Text
                                                    // draw scope — behind the glyphs,
                                                    // then a wash over them.
                                                    val nowMs = playbackPosition()
                                                    val fraction = lineSweepFraction(lyricLine, nowMs)
                                                    val rects =
                                                        computeHighlightRects(
                                                            runs = activeRuns,
                                                            fraction = fraction,
                                                            outerBleedX = 2.dp.toPx(),
                                                            outerBleedY = 1.5.dp.toPx(),
                                                            cornerRadiusPx = 6.dp.toPx(),
                                                        )
                                                    // 1. Behind text: outer bleed, then core.
                                                    rects.forEach { rect ->
                                                        drawRoundRect(
                                                            color = BookHighlightOuterColor,
                                                            topLeft = rect.outerTopLeft,
                                                            size = rect.outerSize,
                                                            cornerRadius =
                                                                CornerRadius(rect.outerCornerRadius, rect.outerCornerRadius),
                                                        )
                                                        drawRoundRect(
                                                            color = BookHighlightCoreColor,
                                                            topLeft = rect.coreTopLeft,
                                                            size = rect.coreSize,
                                                            cornerRadius =
                                                                CornerRadius(rect.coreCornerRadius, rect.coreCornerRadius),
                                                        )
                                                    }
                                                    drawContent()
                                                    // 3. Over text: translucent wash (SrcOver).
                                                    rects.forEach { rect ->
                                                        drawRoundRect(
                                                            color = BookHighlightWashColor,
                                                            topLeft = rect.coreTopLeft,
                                                            size = rect.coreSize,
                                                            cornerRadius =
                                                                CornerRadius(rect.coreCornerRadius, rect.coreCornerRadius),
                                                        )
                                                    }
                                                },
                                        onTextLayout = { layout ->
                                            recordCellLayout(
                                                cellLayouts = cellLayouts,
                                                lineIndex = cell.lyricIndex,
                                                plainText = cell.plainText,
                                                isActiveStyle = true,
                                                layout = layout,
                                            )
                                        },
                                    )
                                } else {
                                    // Non-active cell: subtle blur so the
                                    // prose recedes behind the active cell.
                                    // Modifier.blur is API 31+ (S); guarded
                                    // to a no-op below that. The active-cell
                                    // Text above never gets this modifier.
                                    Text(
                                        text = cell.annotated,
                                        style = cellTextStyle,
                                        maxLines = linesPerCell + 2,
                                        overflow = TextOverflow.Clip,
                                        onTextLayout =
                                            if (cell.lyricIndex != null) {
                                                { layout ->
                                                    recordCellLayout(
                                                        cellLayouts = cellLayouts,
                                                        lineIndex = cell.lyricIndex,
                                                        plainText = cell.plainText,
                                                        isActiveStyle = false,
                                                        layout = layout,
                                                    )
                                                }
                                            } else {
                                                {}
                                            },
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (
                                                        Build.VERSION.SDK_INT >=
                                                            Build.VERSION_CODES.S
                                                    ) {
                                                        Modifier.blur(1.5.dp)
                                                    } else {
                                                        Modifier
                                                    },
                                                ),
                                    )
                                }
                            }
                        }
                    }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) { measurables, constraints ->
                    val gridW = canvasW.roundToPx().coerceAtLeast(1)
                    val gridH = canvasH.roundToPx().coerceAtLeast(1)
                    val placeables =
                        measurables.map { it.measure(Constraints.fixed(gridW, gridH)) }
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeables.forEach { it.place(0, 0) }
                    }
                }
            }
        }

        // Top/bottom page-edge shadow. Plain Box with no clickable/pointer
        // input, so taps pass through to the grid underneath.
        Box(modifier = Modifier.fillMaxSize().background(edgeBrush))
    }
}

private data class CachedBookCellLayout(
    val plainText: String,
    val isActiveStyle: Boolean,
    val layout: TextLayoutResult,
)

private fun recordCellLayout(
    cellLayouts: MutableMap<Int, CachedBookCellLayout>,
    lineIndex: Int?,
    plainText: String,
    isActiveStyle: Boolean,
    layout: TextLayoutResult,
) {
    if (lineIndex == null) return
    val existing = cellLayouts[lineIndex]
    if (
        existing == null ||
            existing.plainText != plainText ||
            existing.isActiveStyle != isActiveStyle ||
            existing.layout !== layout
    ) {
        cellLayouts[lineIndex] =
            CachedBookCellLayout(
                plainText = plainText,
                isActiveStyle = isActiveStyle,
                layout = layout,
            )
    }
}

private class BookSeekClockState {
    var hasBaseline: Boolean = false
    var prevNowMs: Int = 0
    var prevWallMs: Long = -1L
    var lastSeekWallMs: Long = 0L

    fun reset() {
        hasBaseline = false
        prevNowMs = 0
        prevWallMs = -1L
        lastSeekWallMs = 0L
    }

    /**
     * Advances one frame and returns `wallDeltaMs` (or `-1L` when initializing
     * or resetting baseline after a >300ms stall/background return).
     */
    fun advanceFrame(
        nowMs: Int,
        nowWallMs: Long,
    ): Long {
        if (!hasBaseline || prevWallMs < 0L) {
            hasBaseline = true
            prevNowMs = nowMs
            prevWallMs = nowWallMs
            return -1L
        }
        val wallDeltaMs = nowWallMs - prevWallMs
        if (wallDeltaMs !in 1L..300L) {
            // Background return or long frame stall: reset baseline without snapping.
            prevNowMs = nowMs
            prevWallMs = nowWallMs
            return -1L
        }
        val posDeltaMs = nowMs - prevNowMs
        if (abs(posDeltaMs - wallDeltaMs) > 650L) {
            lastSeekWallMs = nowWallMs
        }
        prevNowMs = nowMs
        prevWallMs = nowWallMs
        return wallDeltaMs
    }

    /**
     * Checks both recently flagged frame seeks and direct position jumps in case
     * [LaunchedEffect] runs before the next `withFrameNanos` tick.
     */
    fun consumeRecentSeek(
        nowMs: Int,
        nowWallMs: Long,
    ): Boolean {
        if (hasBaseline && prevWallMs >= 0L) {
            val wallDeltaMs = nowWallMs - prevWallMs
            if (wallDeltaMs in 0L..300L && abs((nowMs - prevNowMs) - wallDeltaMs) > 650L) {
                prevNowMs = nowMs
                prevWallMs = nowWallMs
                lastSeekWallMs = 0L
                return true
            }
        }
        if (lastSeekWallMs > 0L && (nowWallMs - lastSeekWallMs) <= 300L) {
            lastSeekWallMs = 0L
            return true
        }
        return false
    }
}

/**
 * One cell of the 5x5 Book Grid: grid coords, top-left offset in Dp, the
 * lyric it hosts (null for pure prose), its full [AnnotatedString], the
 * same content as plain text (for layout-identity checks), and the
 * inclusive character range of the embedded lyric span (null for pure
 * prose). Only the lyric span carries a [SpanStyle]; prefix/suffix prose
 * inherit the cell's base serif style.
 */
private data class BookCell(
    val col: Int,
    val row: Int,
    val leftDp: Dp,
    val topDp: Dp,
    val lyricIndex: Int?,
    val annotated: AnnotatedString,
    val plainText: String,
    val lyricRange: IntRange?,
)

/**
 * Deterministic cycle of the 9 inner-core cells (cols/rows 1..3), in
 * (col, row) grid coords, exactly:
 * CENTER(2,2) -> RIGHT(3,2) -> TOP_RIGHT(3,1) -> TOP(2,1) -> TOP_LEFT(1,1)
 * -> BOTTOM_RIGHT(3,3) -> BOTTOM(2,3) -> LEFT(1,2) -> BOTTOM_LEFT(1,3),
 * then repeat. Consecutive entries always differ, and because the cycle
 * length (9) exceeds the rolling window (<= 5, anchor ± 2), any rolling
 * window of <= 5 indices maps to distinct cells under [cellForLineIndex].
 */
private val BookInnerCycle: List<Pair<Int, Int>> =
    listOf(
        2 to 2, // CENTER
        3 to 2, // RIGHT
        3 to 1, // TOP_RIGHT
        2 to 1, // TOP
        1 to 1, // TOP_LEFT
        3 to 3, // BOTTOM_RIGHT
        2 to 3, // BOTTOM
        1 to 2, // LEFT
        1 to 3, // BOTTOM_LEFT
    )

/** Inner-core cell for line [index]: `cycle[floorMod(index, 9)]` (negative-safe). */
private fun cellForLineIndex(index: Int): Pair<Int, Int> =
    BookInnerCycle[Math.floorMod(index, BookInnerCycle.size)]

/**
 * Builds all 25 grid cells. Pure-prose cells repeat their deterministic
 * passage (`(col + row * 5) % BookPassages.size`) to >= 1500 chars (and
 * >= linesPerCell * charsPerLineEstimate) so no cell ever shows an empty
 * bottom. A lyric-hosting cell is prefix (budgeted passage chars + space)
 * + isolate-wrapped lyric + suffix (space + repeated passage) to the same
 * fill target; the prefix budget shrinks for long/multi-line lyrics
 * (length tiers, capped so prefix+lyric fits [linesPerCell]) so a long
 * lyric's tail is not pushed past the cell's clipped last line. The lyric
 * span — isolate characters included, so [buildHighlightRuns] covers them (it
 * skips the isolates themselves) — is the only styled range: SansSerif
 * Black 25.sp in [BookActiveColor] for the anchor, SemiBold prose color
 * at base size for inactive neighbours. The space separators sit OUTSIDE
 * the isolate/span, so they stay plain prose.
 */
private fun buildBookCells(
    lines: List<ISyncedLine>,
    windowIndices: List<Int>,
    anchorIndex: Int,
    cellW: Dp,
    cellH: Dp,
    gutterX: Dp,
    gutterY: Dp,
    linesPerCell: Int,
    charsPerLineEstimate: Int,
): List<BookCell> {
    // Fill target: enough chars so dense prose always overflows past the
    // cell bottom regardless of font metrics, glyph widths, or fontScale.
    val minTargetChars =
        maxOf(2200, (linesPerCell + 3) * 55, (linesPerCell + 3) * charsPerLineEstimate * 2)
    val cells = mutableListOf<BookCell>()
    for (row in 0 until 5) {
        for (col in 0 until 5) {
            val leftDp = (cellW + gutterX) * col.toFloat()
            val topDp = (cellH + gutterY) * row.toFloat()
            val passage = BookPassages[(col + row * 5) % BookPassages.size]
            val passageText = passage.first + " " + passage.second
            val lyricIndex =
                windowIndices.firstOrNull { cellForLineIndex(it) == (col to row) }
            if (lyricIndex == null) {
                val plain =
                    buildString {
                        while (length < minTargetChars) {
                            append(passageText)
                            append(' ')
                        }
                    }
                cells +=
                    BookCell(
                        col = col,
                        row = row,
                        leftDp = leftDp,
                        topDp = topDp,
                        lyricIndex = null,
                        annotated = AnnotatedString(plain),
                        plainText = plain,
                        lyricRange = null,
                    )
            } else {
                val lyricRaw = lines[lyricIndex].lineText().trim()
                val wrapped = wrapLyricIsolate(lyricRaw)
                // Prefix budget: length-tiered, then capped so prefix+lyric
                // fits the cell. A fixed ~160-char prefix pushed a long
                // lyric's tail past linesPerCell (clipped, highlight lost);
                // explicit '\n's in the lyric consume lines too.
                val tieredPrefixChars =
                    when {
                        lyricRaw.length > 600 -> 40
                        lyricRaw.length > 300 -> 80
                        else -> 160
                    }
                val lyricLinesEstimate =
                    lyricRaw.length / charsPerLineEstimate.coerceAtLeast(1) +
                        lyricRaw.count { it == '\n' } +
                        1
                val prefixLinesAllowed = (linesPerCell - lyricLinesEstimate - 1).coerceAtLeast(0)
                val prefixChars = minOf(tieredPrefixChars, prefixLinesAllowed * charsPerLineEstimate)
                val prefixPlain =
                    if (prefixChars > 0) passageText.take(prefixChars).trimEnd() + " " else ""
                val suffixPlain =
                    buildString {
                        append(' ')
                        while (prefixPlain.length + wrapped.length + length < minTargetChars) {
                            append(passageText)
                            append(' ')
                        }
                    }
                val lyricStyle =
                    if (lyricIndex == anchorIndex) {
                        SpanStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Black,
                            fontSize = 25.sp,
                            color = BookActiveColor,
                        )
                    } else {
                        SpanStyle(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 23.sp,
                            color = BookProseColor,
                        )
                    }
                var lyricRange: IntRange? = null
                val annotated =
                    buildAnnotatedString {
                        append(prefixPlain)
                        val start = length
                        withStyle(lyricStyle) { append(wrapped) }
                        lyricRange = start until length
                        append(suffixPlain)
                    }
                cells +=
                    BookCell(
                        col = col,
                        row = row,
                        leftDp = leftDp,
                        topDp = topDp,
                        lyricIndex = lyricIndex,
                        annotated = annotated,
                        plainText = annotated.text,
                        lyricRange = lyricRange,
                    )
            }
        }
    }
    return cells
}


/**
 * AGSL paper grain + vignette + velocity directional motion blur + focal DOF
 * (Phase 3, API 33+ only — see [BookPaperShaderHolder]). Fine grain
 * (hash of `floor(fragCoord * 0.7)` offset by the `uSeed` uniform) is
 * mixed with a coarser hash; noise stays in [-0.5, 0.5] and scales rgb
 * by `(1.0 + noise * 0.07)` (~0.035 intensity, subtle). The vignette
 * darkens toward the corners to 0.90. Motion blur is a symmetric 9-tap
 * average along `uVelocity` (total smear vector in fragCoord px, clamped
 * to 20px on the Kotlin side; taps k in -4..4), evaluated across the
 * ENTIRE viewport whenever `dot(uVelocity, uVelocity) > 0.0001` so fast
 * whip-pans smear both center and outer prose. Elliptical focal-zone DOF
 * around `uFocusCenter` (radii uSize.x*0.42 / uSize.y*0.18, feathered by
 * `smoothstep(1.0, 1.45, normalized distance)`) keeps the central active
 * lyric and Stabilo highlight razor-sharp (`dof = 0.0`) while adding
 * subtle ~1.6px optical lens softness outside the focus band (dual-ring
 * 8-tap + center kernel at rest, perpendicular ribbon spread during fast
 * pans, with a smooth crossfade at low tail speeds). Grain/vignette
 * apply to the final rgb; alpha comes from the center sample untouched.
 */
private const val BOOK_PAPER_SHADER = """
    uniform shader content;
    uniform float2 uSize;
    uniform float uSeed;
    uniform float2 uVelocity;
    uniform float2 uFocusCenter;

    float hash12(float2 p) {
        vec3 p3 = fract(vec3(p.xyx) * 0.1031);
        p3 += dot(p3, p3.yzx + 33.33);
        return fract((p3.x + p3.y) * p3.z);
    }

    half4 sampleDofRing(float2 fragCoord, half4 centerSample) {
        half4 ring = centerSample * 0.16;
        ring += content.eval(fragCoord + float2(0.9, 0.0)) * 0.11;
        ring += content.eval(fragCoord + float2(-0.9, 0.0)) * 0.11;
        ring += content.eval(fragCoord + float2(0.0, 0.9)) * 0.11;
        ring += content.eval(fragCoord + float2(0.0, -0.9)) * 0.11;
        ring += content.eval(fragCoord + float2(1.35, 1.35)) * 0.10;
        ring += content.eval(fragCoord + float2(-1.35, 1.35)) * 0.10;
        ring += content.eval(fragCoord + float2(1.35, -1.35)) * 0.10;
        ring += content.eval(fragCoord + float2(-1.35, -1.35)) * 0.10;
        return ring;
    }

    half4 main(float2 fragCoord) {
        half4 c = content.eval(fragCoord);
        float2 dofRadii = max(uSize * float2(0.42, 0.18), float2(1.0));
        float dofDist = length((fragCoord - uFocusCenter) / dofRadii);
        float dof = clamp(smoothstep(1.0, 1.45, dofDist), 0.0, 1.0);
        float velSq = dot(uVelocity, uVelocity);

        half4 blurred;
        if (velSq <= 0.0001) {
            if (dof <= 0.001) {
                blurred = c;
            } else {
                half4 dofSoft = sampleDofRing(fragCoord, c);
                blurred = mix(c, dofSoft, dof);
            }
        } else {
            float velLen = sqrt(velSq);
            float2 perp = float2(-uVelocity.y, uVelocity.x) / max(velLen, 0.0001);
            float perpSpread = 1.6 * dof;
            half4 accum = half4(0.0, 0.0, 0.0, 0.0);
            accum += content.eval(fragCoord + uVelocity * -1.0 + perp * (0.8 * perpSpread));
            accum += content.eval(fragCoord + uVelocity * -0.75 - perp * (1.0 * perpSpread));
            accum += content.eval(fragCoord + uVelocity * -0.5 + perp * (1.0 * perpSpread));
            accum += content.eval(fragCoord + uVelocity * -0.25 - perp * (0.7 * perpSpread));
            accum += c;
            accum += content.eval(fragCoord + uVelocity * 0.25 + perp * (0.7 * perpSpread));
            accum += content.eval(fragCoord + uVelocity * 0.5 - perp * (1.0 * perpSpread));
            accum += content.eval(fragCoord + uVelocity * 0.75 + perp * (1.0 * perpSpread));
            accum += content.eval(fragCoord + uVelocity * 1.0 - perp * (0.8 * perpSpread));
            half4 motionBlurred = accum * 0.111111;
            if (dof > 0.001 && velLen < 3.0) {
                half4 dofSoft = sampleDofRing(fragCoord, c);
                float lowSpeedMix = smoothstep(3.0, 0.4, velLen) * dof;
                blurred = mix(motionBlurred, dofSoft, lowSpeedMix);
            } else {
                blurred = motionBlurred;
            }
        }

        float fine = hash12(floor(fragCoord * 0.7) + float2(uSeed * 17.0)) - 0.5;
        float coarse = hash12(floor(fragCoord * 0.25) + float2(uSeed * 7.0)) - 0.5;
        float noise = fine * 0.65 + coarse * 0.35;
        float grainFactor = 1.0 + noise * 0.07;
        float2 uv = fragCoord / max(uSize, float2(1.0));
        float d = length(uv - 0.5);
        float vigFactor = mix(1.0, 0.90, smoothstep(0.55, 1.05, d));
        return half4(blurred.rgb * grainFactor * vigFactor, c.a);
    }
"""

/**
 * Holds separate static and live AGSL [RuntimeShader] instances plus their
 * compose [androidx.compose.ui.graphics.RenderEffect]s. Instantiated only
 * under an API 33+ check in `BookHighlightLyricsView` (mirrors `LavaShader`
 * / `DoubleTapSeekOverlay`); `RuntimeShader` is never referenced outside
 * this guarded class.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class BookPaperShaderHolder {
    private val staticShader = RuntimeShader(BOOK_PAPER_SHADER)
    private val liveShader = RuntimeShader(BOOK_PAPER_SHADER)

    private fun applyUniforms(
        target: RuntimeShader,
        seed: Float,
        width: Float,
        height: Float,
        velX: Float,
        velY: Float,
        focusX: Float,
        focusY: Float,
    ) {
        target.setFloatUniform("uSeed", seed)
        target.setFloatUniform(
            "uSize",
            width.coerceAtLeast(1f),
            height.coerceAtLeast(1f),
        )
        target.setFloatUniform("uVelocity", velX, velY)
        target.setFloatUniform("uFocusCenter", focusX, focusY)
    }

    fun createEffect(
        seed: Float,
        width: Float,
        height: Float,
        focusX: Float,
        focusY: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        applyUniforms(
            target = staticShader,
            seed = seed,
            width = width,
            height = height,
            velX = 0f,
            velY = 0f,
            focusX = focusX,
            focusY = focusY,
        )
        return RenderEffect
            .createRuntimeShaderEffect(staticShader, "content")
            .asComposeRenderEffect()
    }

    /**
     * Live per-frame variant used while the camera pans/glides: updates
     * uniforms (`uVelocity` = total screen-space blur vector in px,
     * length-clamped to 20px by the caller; `uFocusCenter` in stage px) on
     * [liveShader] (keeping [staticShader] isolated), then returns a freshly
     * recreated [RenderEffect] so Android's RenderNode picks up the new
     * velocity vector. Failures degrade to null so the caller falls back to
     * the cached static effect.
     */
    fun createLiveEffect(
        seed: Float,
        width: Float,
        height: Float,
        stepX: Float,
        stepY: Float,
        focusX: Float,
        focusY: Float,
    ): androidx.compose.ui.graphics.RenderEffect? =
        runCatching {
            applyUniforms(
                target = liveShader,
                seed = seed,
                width = width,
                height = height,
                velX = stepX,
                velY = stepY,
                focusX = focusX,
                focusY = focusY,
            )
            RenderEffect
                .createRuntimeShaderEffect(liveShader, "content")
                .asComposeRenderEffect()
        }.getOrNull()
}


private val BookPaperColor = Color(0xFFECEFF3)
private val BookEdgeColor = Color(0xFF232730)
private val BookProseColor = Color(0xFF4E5563)
private val BookActiveColor = Color(0xFF0E1117)

// Highlighter marker (Phase 2). Drawn with the default SrcOver blend — the
// translucent wash predictably soaks over the #0E1117 active ink. Do NOT
// switch to a Multiply blend mode.
private val BookHighlightOuterColor = Color(0x66DEFF00)
private val BookHighlightCoreColor = Color(0xFFE6FF00)
private val BookHighlightWashColor = Color(0x2CE6FF00)


/**
 * Original prose passages used as the dense serif prose fill of every
 * grid cell. Each pair is (prefix, suffix), joined with a space and
 * repeated to fill a cell (>= 1500 chars). Lyric-hosting cells take a
 * length-budgeted prefix of their cell's passage, then the lyric, then repeated
 * passage prose as the suffix (see `buildBookCells`).
 */
private val BookPassages: List<Pair<String, String>> =
    listOf(
        "That morning had begun with a thin grey light at the windows, and by the time the kettle had boiled she was already thinking again of" to
            ", the memory settling beside her as she poured the tea and watched the steam rise, curling slowly into the cold and quiet kitchen air.",
        "He walked a long way through the village before the rain stopped, and all the while his mind kept returning, almost against his will, to" to
            ", turning the words over and over as the wet road shone under his feet and the rooftops dripped steadily on either side of the lane.",
        "In the letter she had written the night before, and never sent, there was one passage she kept rereading in her head, beginning" to
            "and ending there, where the sentence broke off and left the rest of the page blank beneath the fading lamplight in the small front room.",
        "The old house remembered everything, or so it seemed when the floorboards creaked in the empty hall and the stairs whispered upward toward" to
            ", the landing filling with evening shadow while somewhere below a door moved gently in a draught that smelled of rain and dust.",
        "She had promised herself she would not speak of it again, yet when the train pulled slowly out of the station she found herself murmuring" to
            "under her breath, the carriage rocking softly as the fields slid past the window and the last light thinned behind the hills.",
        "It was the kind of afternoon that stretches out beyond all measure, when every clock seems reluctant and every road leads only toward" to
            ", and he walked on through the heat with his hands in his pockets, listening to the distant church bell mark an hour that refused to arrive.",
        "Long after the others had gone to bed, she sat at the table with the accounts spread out before her, reading the same lines again, the ones that began" to
            "and trailed away into silence while the candle guttered and the night pressed patiently against the cold glass of the window.",
        "The market was loud with bells and shouting and the smell of oranges, but above it all, clear as if spoken close beside him, he heard" to
            "rising through the crowd as he stopped between the stalls, the cup in his hand forgotten while pigeons turned in the brightening sky overhead.",
        "Nobody in the house slept well that winter, and in the small hours, when the pipes knocked and the wind worried at the shutters, she would repeat" to
            "to herself like a charm against the dark, until the grey dawn seeped under the curtains and the room grew ordinary and bearable once more.",
        "Years later he would still remember the exact quality of that light, the way the dust hung in it, and how, standing in the doorway, he whispered" to
            "into the empty room, the words lingering there long after he had turned away and gone down the silent stairs toward the garden gate.",
    )


/**
 * Sweep progress as a fraction (0..1) of [line] at [nowMs] — the Phase 1
 * char-offset sweep math refactored to a pure-time fraction (no char
 * offsets; the active span is embedded inline in its prose cell). Karaoke lines sweep
 * syllable-by-syllable (fractional progress inside the sounding syllable);
 * other lines sweep over the whole line span with a subtle smoothstep
 * easing. Purely time-based: in an instrumental gap after a retained line
 * this naturally returns 1 (fully highlighted) — correct.
 */
private fun lineSweepFraction(
    line: ISyncedLine,
    nowMs: Int,
): Float {
    if (line is KaraokeLine && line.syllables.isNotEmpty()) {
        val total = line.syllables.sumOf { it.content.length }
        if (total > 0) {
            var charOffset = 0f
            for (syllable in line.syllables) {
                val len = syllable.content.length.toFloat()
                if (nowMs < syllable.start) {
                    return (charOffset / total).coerceIn(0f, 1f)
                }
                val syllableDuration =
                    if (syllable.end > syllable.start) {
                        syllable.end - syllable.start
                    } else {
                        (syllable.content.length * 70).coerceIn(220, 900)
                    }
                if (nowMs < syllable.start + syllableDuration) {
                    val frac =
                        ((nowMs - syllable.start).toFloat() / syllableDuration)
                            .coerceIn(0f, 1f)
                    return ((charOffset + frac * len) / total).coerceIn(0f, 1f)
                }
                charOffset += len
            }
            return 1f
        }
        // total == 0 (all syllables empty): fall through to line-level sweep.
    }

    val durationMs =
        if (line.end > line.start) {
            line.end - line.start
        } else {
            (line.lineText().trim().length * 65).coerceIn(2200, 4500)
        }
    val frac =
        ((nowMs - line.start).toFloat() / durationMs)
            .coerceIn(0f, 1f)
    return frac * frac * (3f - 2f * frac)
}


/** One visual line's highlighter geometry: outer bleed rect + inset core rect. */
private data class BookHighlightRect(
    val outerTopLeft: Offset,
    val outerSize: Size,
    val coreTopLeft: Offset,
    val coreSize: Size,
    val outerCornerRadius: Float,
    val coreCornerRadius: Float,
)

/**
 * One logical-order BiDi run of the active span on a single visual line:
 * consecutive logical offsets sharing [line] and [isRtl], merged into a
 * single x-extent ([minLeft]..[maxRight], always min <= max so
 * [width] >= 0) with the line's vertical extent. Runs are kept in logical
 * (reading) order, NOT visual order — the sweep paints them in this order,
 * growing LTR runs left-to-right and RTL runs right-to-left.
 */
private data class BookHighlightRun(
    val line: Int,
    val minLeft: Float,
    val maxRight: Float,
    val top: Float,
    val bottom: Float,
    val isRtl: Boolean,
) {
    val width: Float get() = (maxRight - minLeft).coerceAtLeast(0f)
}

/** One consumed portion of a [BookHighlightRun]: the swept [rect] plus its pen [tip]. */
private data class BookHighlightSegment(
    val rect: Rect,
    val tip: Offset,
    val isRtl: Boolean,
)

/** Total painted width of [runs] (sum of run widths, each >= 0). */
private fun highlightRunsWidth(runs: List<BookHighlightRun>): Float =
    runs.sumOf { it.width.toDouble() }.toFloat()

/**
 * Walks [runs] in logical order consuming [fraction] (0..1) of their total
 * width and returns one segment per (partially) consumed run. LTR runs grow
 * from [BookHighlightRun.minLeft]; RTL runs grow from
 * [BookHighlightRun.maxRight] leftwards, so every rect/tip is well-ordered
 * (no negative or inverted widths). Runs with take <= 0.001px are skipped.
 */
private fun consumedSegmentsForProgress(
    runs: List<BookHighlightRun>,
    fraction: Float,
): List<BookHighlightSegment> {
    if (runs.isEmpty()) return emptyList()
    val total = highlightRunsWidth(runs)
    if (total <= 0f) return emptyList()
    var remaining = total * fraction.coerceIn(0f, 1f)
    if (remaining <= 0.001f) return emptyList()
    val segments = mutableListOf<BookHighlightSegment>()
    for (run in runs) {
        val runWidth = run.width
        if (runWidth <= 0f) continue
        val take = minOf(remaining, runWidth)
        if (take <= 0.001f) continue
        val x =
            if (!run.isRtl) run.minLeft else run.maxRight - take
        val tipX =
            if (!run.isRtl) run.minLeft + take else run.maxRight - take
        segments +=
            BookHighlightSegment(
                rect = Rect(x, run.top, x + take, run.bottom),
                tip = Offset(tipX, (run.top + run.bottom) / 2f),
                isRtl = run.isRtl,
            )
        remaining -= take
        if (remaining <= 0.001f) break
    }
    return segments
}


/**
 * Builds logical-order BiDi runs for the active range [[start], [end]].
 * Isolate controls inserted by [wrapLyricIsolate] (U+2068/U+2067/U+2069)
 * are skipped — they carry no glyphs. Consecutive logical offsets merge
 * when they share visual line and resolved BiDi direction and are
 * contiguous (allowing only skipped isolates between kept offsets).
 * Direction comes from [TextLayoutResult.getBidiRunDirection] —
 * `androidx.compose.ui.text.style.ResolvedTextDirection`, present since
 * Compose UI 1.0.0 and in this project's Compose 1.12.0-beta02.
 */
private fun buildHighlightRuns(
    layout: TextLayoutResult,
    start: Int,
    end: Int,
    maxVisibleBottomPx: Float = Float.POSITIVE_INFINITY,
): List<BookHighlightRun> {
    val text = layout.layoutInput.text
    val clampedStart = start.coerceIn(0, text.length)
    val clampedEnd = end.coerceIn(clampedStart, text.length)
    if (clampedEnd <= clampedStart) return emptyList()
    // R5: the cell Text overflows past the cell bottom (Clip); offsets
    // past the last visible line have no visible geometry and can bias the
    // camera bbox / drop the highlight. Clamp to laid-out visible lines.
    val lineCount = layout.lineCount
    if (lineCount <= 0) return emptyList()
    val visibleEnd = layout.getLineEnd(lineCount - 1).coerceIn(clampedStart, clampedEnd)
    if (visibleEnd <= clampedStart) return emptyList()
    val maxOffset = (text.length - 1).coerceAtLeast(0)
    val runs = mutableListOf<BookHighlightRun>()
    var lastKeptOffset = -1
    var isolatesSinceLastKept = 0
    for (offset in clampedStart until visibleEnd) {
        val ch = text[offset]
        if (
            ch == '\u2068' ||
                ch == '\u2067' ||
                ch == '\u2069' ||
                Character.isLowSurrogate(ch)
        ) {
            isolatesSinceLastKept++
            continue
        }
        val line = layout.getLineForOffset(offset)
        if (line < 0 || line >= lineCount) break
        val top = layout.getLineTop(line)
        if (top >= maxVisibleBottomPx) break
        val isRtl = layout.getBidiRunDirection(offset) == ResolvedTextDirection.Rtl
        val box = layout.getBoundingBox(offset.coerceIn(0, maxOffset))
        val bottom = layout.getLineBottom(line)
        val last = runs.lastOrNull()
        val contiguous =
            lastKeptOffset >= 0 &&
                (offset == lastKeptOffset + 1 ||
                    (isolatesSinceLastKept > 0 && offset == lastKeptOffset + 1 + isolatesSinceLastKept))
        if (last != null && contiguous && last.line == line && last.isRtl == isRtl) {
            runs[runs.lastIndex] =
                last.copy(
                    minLeft = minOf(last.minLeft, box.left),
                    maxRight = maxOf(last.maxRight, box.right),
                )
        } else {
            runs +=
                BookHighlightRun(
                    line = line,
                    minLeft = box.left,
                    maxRight = box.right,
                    top = top,
                    bottom = bottom,
                    isRtl = isRtl,
                )
        }
        lastKeptOffset = offset
        isolatesSinceLastKept = 0
    }
    return runs
}

/**
 * Returns an outer-bleed/core rect pair per consumed run segment (see
 * [consumedSegmentsForProgress]). Bleeds and [cornerRadiusPx] are already
 * in px (converted from dp inside DrawScope by the caller). Corner radii
 * are coerced to height/2 to avoid exceptions on tiny heights. Segment
 * widths are always >= 0 by construction.
 */
private fun computeHighlightRects(
    runs: List<BookHighlightRun>,
    fraction: Float,
    outerBleedX: Float,
    outerBleedY: Float,
    cornerRadiusPx: Float,
): List<BookHighlightRect> {
    val segments = consumedSegmentsForProgress(runs, fraction)
    return segments.map { segment ->
        val rect = segment.rect
        val sweepWidth = rect.width.coerceAtLeast(0f)
        val lineHeight = (rect.bottom - rect.top).coerceAtLeast(0f)

        // Core is the outer rect inset by half the bleed on every side.
        val outerTopLeft = Offset(rect.left - outerBleedX, rect.top - outerBleedY)
        val outerSize = Size(sweepWidth + 2f * outerBleedX, lineHeight + 2f * outerBleedY)
        val coreTopLeft = Offset(rect.left - outerBleedX / 2f, rect.top - outerBleedY / 2f)
        val coreSize = Size(sweepWidth + outerBleedX, lineHeight + outerBleedY)
        BookHighlightRect(
            outerTopLeft = outerTopLeft,
            outerSize = outerSize,
            coreTopLeft = coreTopLeft,
            coreSize = coreSize,
            outerCornerRadius =
                minOf(cornerRadiusPx, outerSize.height / 2f).coerceAtLeast(0f),
            coreCornerRadius =
                minOf(cornerRadiusPx, coreSize.height / 2f).coerceAtLeast(0f),
        )
    }
}


/** Last index whose start is at or before [pos]; 0 before the first line, -1 when [lines] is empty. */
private fun indexOfActiveLine(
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

/**
 * Retained-page index for [rawIndex]: if the raw active line is blank
 * (instrumental gap), scan backwards for the last non-blank line and keep
 * showing it; if there is none, fall back to the first line.
 */
private fun retainedLineIndex(
    lines: List<ISyncedLine>,
    rawIndex: Int,
): Int {
    if (lines.isEmpty()) return 0
    val clamped = rawIndex.coerceIn(0, lines.lastIndex)
    if (lines[clamped].lineText().isNotBlank()) return clamped
    for (index in clamped - 1 downTo 0) {
        if (lines[index].lineText().isNotBlank()) return index
    }
    return 0
}

/**
 * Primary strong direction of [text]: the first strong character wins
 * (LEFT_TO_RIGHT => LTR, RIGHT_TO_LEFT / RIGHT_TO_LEFT_ARABIC => RTL);
 * neutral characters (digits, punctuation, spaces) are skipped. Returns
 * false (LTR) when [text] has no strong character — the caller then wraps
 * with FSI. Determines the isolate opener in [wrapLyricIsolate].
 */
private fun isPrimaryStrongRtl(text: String): Boolean {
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

/**
 * Wraps [text] in a Unicode isolate so surrounding context cannot reorder a
 * mixed-direction lyric: RLI..PDI when the primary strong direction is RTL,
 * FSI..PDI otherwise. Applied to EVERY lyric block (active and inactive).
 */
private fun wrapLyricIsolate(text: String): String =
    if (isPrimaryStrongRtl(text)) {
        "\u2067" + text + "\u2069" // RLI .. PDI
    } else {
        "\u2068" + text + "\u2069" // FSI .. PDI
    }
