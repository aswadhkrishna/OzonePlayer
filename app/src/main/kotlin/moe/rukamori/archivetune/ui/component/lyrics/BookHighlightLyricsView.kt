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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt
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
 * `translation = safeCenter - camera * scale` verbatim — there is no
 * pen-tip follow offset. The camera target is the active lyric span's
 * real layout bounding-box center inside its cell once runs exist, and
 * the active cell's geometric center (or the canvas center when there is
 * no anchor) before that — never (0, 0). The oversized canvas child
 * carries NO RenderEffect (its RenderNode bounds would clip canvas/
 * highlight bleed). The AGSL paper effect — grain + vignette + velocity
 * directional motion blur — lives on the viewport-sized clipped stage
 * wrapper instead: `clipToBounds()` precedes its `graphicsLayer` so the
 * effect rasterizes at 1x viewport, never on the oversized canvas child
 * or the root. If the effect is null (pre-API 33, compile failure, or
 * zero size on the first frame) the background color plus the edgeBrush
 * overlay still render.
 *
 * The frame clock ([playbackPosition]) is read inside
 * `drawWithContent` (the highlight sweep) and inside effects
 * (`snapshotFlow` active-index collector, seek check in the pan effect),
 * plus once per [lines] to seed the initial active index — never as a
 * continuously-tracked composition read. All hooks are unconditional so hook order is
 * stable when [lines] is empty; with no lines the pure-prose grid still
 * renders over the paper, so the page is never blank.
 */
@Composable
internal fun BookHighlightLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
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
    // Last anchor the pan effect handled (seek-jump detection).
    var lastAnchor by remember { mutableIntStateOf(-1) }
    // Desired camera center in canvas px. Starts at (0, 0) ONLY as an
    // uninitialized sentinel: before any value is set the pan effect
    // returns early and the canvas layer falls back to the geometric
    // center below — (0, 0) is therefore never used as a camera target.
    var cameraTarget by remember { mutableStateOf(Offset(0f, 0f)) }
    // Kind/anchor of the last consumed cameraTarget, for the bbox retarget
    // below: when runs first arrive for an anchor whose consumed target was
    // the geometric fallback, the pan effect smoothly retargets to the bbox
    // center with a short ease-out (no snap, no zoom-breath restart).
    var cameraTargetIsGeometric by remember { mutableStateOf(true) }
    var cameraTargetAnchor by remember { mutableIntStateOf(-1) }
    var pendingBboxRetarget by remember { mutableStateOf(false) }

    // Active-cell layout, tagged with the line index it belongs to so a
    // stale layout from the previous line can never produce runs for the
    // new line (written from onTextLayout — the existing pattern).
    var activeLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var activeLayoutLineIndex by remember { mutableIntStateOf(-1) }

    // Instrumental-hold breathing: while held, the canvas alpha breathes
    // instead of flashing blank. Declared unconditionally (hook-order
    // safety); read only when held, inside the canvas graphicsLayer.
    val breathingTransition =
        rememberInfiniteTransition(label = "BookPageBreathing")
    val breathingAlpha by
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
            val gutterY = 6.dp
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
            val cellPad = 18.dp
            val cellPadPx = with(density) { cellPad.toPx() }
            val safeCenterX = viewportWPx * 0.50f
            val safeCenterY = viewportHPx * 0.47f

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

            // Lines of prose that fit one cell under the 18.dp padding on
            // every side (fontScale-aware via sp -> Dp conversion).
            val lineHeightDp = with(density) { 32.sp.toDp() }
            val linesPerCell =
                floor(((cellH - cellPad * 2) / lineHeightDp).toDouble()).toInt().coerceAtLeast(3)
            // Rough chars-per-line estimate for the prefix/fill budgeting in
            // buildBookCells: ~half the 23sp font size per average glyph.
            val approxCharWidthDp = with(density) { 11.sp.toDp() }
            val charsPerLineEstimate =
                if (approxCharWidthDp > 0.dp) {
                    ((cellW - cellPad * 2) / approxCharWidthDp).toInt().coerceIn(10, 80)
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

            // R4/R6: drop a stale layout when the anchor changed. Guarded
            // on the tag so a fresh layout that already arrived for the new
            // anchor (onTextLayout can fire before this effect runs) is
            // never cleared; the runs remember guard below also rejects
            // any remaining stale layout.
            LaunchedEffect(anchorIndex) {
                if (activeLayoutLineIndex != anchorIndex) {
                    activeLayout = null
                    activeLayoutLineIndex = -1
                }
            }
            // Cached logical BiDi runs for the active lyric span in its
            // cell's layout. A stale layout (different line index or text)
            // yields no runs rather than wrong-geometry rects. The range
            // end is EXCLUSIVE: lyricRange.last is inclusive, hence + 1.
            val activeRuns: List<BookHighlightRun> =
                remember(activeLayout, activeLayoutLineIndex, anchorIndex, activeRange, activeCellPlainText) {
                    val layout = activeLayout
                    val range = activeRange
                    if (
                        layout != null &&
                            range != null &&
                            activeLayoutLineIndex == anchorIndex &&
                            layout.layoutInput.text.text == activeCellPlainText
                    ) {
                        buildHighlightRuns(layout, range.first, range.last + 1)
                    } else {
                        emptyList()
                    }
                }

            // Camera target: once runs exist, the lyric span's real bbox
            // center in canvas px (cell origin + 18.dp cell padding + the
            // runs' extent inside the cell Text); before that, the geometric
            // fallback. Written from an effect (never during layout/draw)
            // and only when it moved > 0.5px, so no loop is possible.
            LaunchedEffect(anchorIndex, activeRuns, geometricCenter.x, geometricCenter.y) {
                val desiredIsGeometric = !(activeRuns.isNotEmpty() && cameraAnchorCell != null)
                val desired: Offset =
                    if (activeRuns.isNotEmpty() && cameraAnchorCell != null) {
                        val minLeft = activeRuns.minOf { it.minLeft }
                        val maxRight = activeRuns.maxOf { it.maxRight }
                        val minTop = activeRuns.minOf { it.top }
                        val maxBottom = activeRuns.maxOf { it.bottom }
                        Offset(
                            x = cameraAnchorCell.first * (cellWPx + gutterXPx) + cellPadPx +
                                (minLeft + maxRight) / 2f,
                            y = cameraAnchorCell.second * (cellHPx + gutterYPx) + cellPadPx +
                                (minTop + maxBottom) / 2f,
                        )
                    } else {
                        geometricCenter
                    }
                // R3: value-equality deadband (>0.5px) already suppresses
                // churn from equal recomputed runs (equal lists also do not
                // restart this effect); flags only update on a real move.
                if (
                    abs(desired.x - cameraTarget.x) > 0.5f ||
                        abs(desired.y - cameraTarget.y) > 0.5f
                ) {
                    // First bbox target for an anchor whose consumed
                    // target was geometric -> pan effect smoothly retargets
                    // (short ease-out, no snap, no zoom-breath restart).
                    // Set BEFORE cameraTarget so the pan effect restart
                    // triggered by cameraTarget reads the latest flag.
                    pendingBboxRetarget =
                        cameraTargetIsGeometric &&
                            cameraTargetAnchor == anchorIndex &&
                            !desiredIsGeometric
                    cameraTargetIsGeometric = desiredIsGeometric
                    cameraTargetAnchor = anchorIndex
                    cameraTarget = desired
                }
            }

            // Camera pan: runs when the target center changes. Snaps on
            // first placement (NaN base), reduced motion, and seek jumps
            // (anchor jumped AND playback is far from the line); otherwise
            // tweens base + a zoom breath (out to 0.93 and back to 1.06 on
            // long hops, straight to 1.06 on short ones). A bbox refinement
            // for the same anchor (pendingBboxRetarget) with a short
            // remainder (<= 0.35 viewport widths) takes the short retarget
            // branch instead: 220ms ease-out from current values, scale
            // straight to 1.06 (the 0.93 breath dip is skipped); a large
            // remainder takes the normal branch at 360..520ms with breath.
            // The uninitialized
            // (0, 0) sentinel is skipped — the layer's geometric fallback
            // covers the canvas until the target effect above sets a real
            // center. No pen-tip follow offset: the layer translation is
            // exactly safeCenter - camera * scale.
            LaunchedEffect(cameraTarget.x, cameraTarget.y, animationsDisabled) {
                if (anchorIndex < 0 || anchorIndex !in lines.indices) return@LaunchedEffect
                if (cameraTarget.x == 0f && cameraTarget.y == 0f) return@LaunchedEffect
                val line = lines[anchorIndex]
                val previousAnchor = lastAnchor
                // R2: record the anchor BEFORE animating, so a cancelled
                // tween still updates seek-jump detection (previously set
                // only after coroutineScope, skipped on cancellation).
                lastAnchor = anchorIndex
                val targetXPx = cameraTarget.x
                val targetYPx = cameraTarget.y
                val startX = baseX.value
                val startY = baseY.value
                // Consume the one-shot bbox retarget flag for this target.
                // Read+clear here, before any snap/tween branch, so a snap
                // (NaN / animationsDisabled) can never leak a stale flag.
                val isBboxRetarget = pendingBboxRetarget
                pendingBboxRetarget = false
                // Remaining pan distance for a bbox retarget (NaN pre-snap,
                // where the snap branch below wins anyway): only a short
                // remainder (<= 0.35 viewport widths) takes the 220ms
                // no-breath settle; a large remainder falls through to the
                // normal distance-scaled pan (360..520ms + zoom breath).
                val remainingPx = hypot(targetXPx - baseX.value, targetYPx - baseY.value)
                val isLargeBboxRetarget =
                    isBboxRetarget && remainingPx > 0.35f * viewportWPx
                val useShortSettle = isBboxRetarget && !isLargeBboxRetarget

                suspend fun snapAll() {
                    baseX.snapTo(targetXPx)
                    baseY.snapTo(targetYPx)
                    baseScale.snapTo(1.06f)
                }

                if (startX.isNaN() || startY.isNaN() || animationsDisabled) {
                    snapAll()
                } else {
                    val jumpedLines = previousAnchor != -1 && abs(anchorIndex - previousAnchor) > 1
                    val nowMs = playbackPosition()
                    val timeFar = nowMs < line.start - 800 || nowMs > line.end + 400
                    if (jumpedLines && timeFar) {
                        snapAll()
                    } else if (useShortSettle) {
                        // Short bbox refinement mid-pan for the SAME anchor
                        // (remaining <= 0.35 viewport widths): 220ms ease-out
                        // retarget from the Animatable current values
                        // (cancelled tween hands over its in-flight value),
                        // scale straight to 1.06 — the 0.93 zoom-breath dip
                        // is NOT restarted here. Large remainders use the
                        // normal branch below (360..520ms + breath).
                        val retargetDuration = 220
                        coroutineScope {
                            launch {
                                baseX.animateTo(
                                    targetXPx,
                                    tween(durationMillis = retargetDuration, easing = FastOutSlowInEasing),
                                )
                            }
                            launch {
                                baseY.animateTo(
                                    targetYPx,
                                    tween(durationMillis = retargetDuration, easing = FastOutSlowInEasing),
                                )
                            }
                            launch {
                                baseScale.animateTo(
                                    1.06f,
                                    tween(durationMillis = retargetDuration, easing = FastOutSlowInEasing),
                                )
                            }
                        }
                    } else {
                        val dxViewports = (targetXPx - startX) / viewportWPx.coerceAtLeast(1f)
                        val dyViewports = (targetYPx - startY) / viewportHPx.coerceAtLeast(1f)
                        val distance = sqrt(dxViewports * dxViewports + dyViewports * dyViewports)
                        // Normal pans keep the 320..480ms formula; a large
                        // bbox retarget reuses this branch but its duration
                        // is clamped to 360..520ms (below).
                        val duration =
                            if (isLargeBboxRetarget) {
                                (320 + distance * 110).toInt().coerceIn(360, 520)
                            } else {
                                (320 + distance * 110).toInt().coerceIn(320, 480)
                            }
                        coroutineScope {
                            launch {
                                baseX.animateTo(
                                    targetXPx,
                                    tween(durationMillis = duration, easing = FastOutSlowInEasing),
                                )
                            }
                            launch {
                                baseY.animateTo(
                                    targetYPx,
                                    tween(durationMillis = duration, easing = FastOutSlowInEasing),
                                )
                            }
                            launch {
                                // Zoom breath on long hops, and always on a
                                // large bbox retarget (0.93 -> 1.06).
                                if (isLargeBboxRetarget || distance > 0.9f) {
                                    val outMillis = duration * 45 / 100
                                    baseScale.animateTo(
                                        0.93f,
                                        tween(durationMillis = outMillis, easing = FastOutSlowInEasing),
                                    )
                                    baseScale.animateTo(
                                        1.06f,
                                        tween(
                                            durationMillis = duration - outMillis,
                                            easing = FastOutSlowInEasing,
                                        ),
                                    )
                                } else {
                                    baseScale.animateTo(
                                        1.06f,
                                        tween(durationMillis = duration, easing = FastOutSlowInEasing),
                                    )
                                }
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
                            // Velocity (layer phase, not composition):
                            // Animatable.velocity is px/s in canvas space;
                            // convert to screen px per frame step via
                            // scaleNow / 60 and clamp the vector LENGTH to
                            // 16px (uVelocity is the shader's total blur
                            // vector in fragCoord px). Symmetric shader taps
                            // make the sign convention irrelevant. Zero when
                            // the camera value is NaN (pre-snap), like the
                            // canvas layer's fallback reads.
                            val scaleNow = baseScale.value
                            var stepX =
                                if (
                                    baseX.value.isNaN() ||
                                        baseX.velocity.isNaN() ||
                                        !baseX.velocity.isFinite()
                                ) {
                                    0f
                                } else {
                                    baseX.velocity * scaleNow / 60f
                                }
                            var stepY =
                                if (
                                    baseY.value.isNaN() ||
                                        baseY.velocity.isNaN() ||
                                        !baseY.velocity.isFinite()
                                ) {
                                    0f
                                } else {
                                    baseY.velocity * scaleNow / 60f
                                }
                            val stepLen = sqrt(stepX * stepX + stepY * stepY)
                            if (stepLen > 16f && stepLen > 0f) {
                                val clampScale = 16f / stepLen
                                stepX *= clampScale
                                stepY *= clampScale
                            }
                            // While panning, recreate the RuntimeShader
                            // effect every frame with live velocity on the
                            // SAME shader instance (uniform mutation alone
                            // is not reliably picked up by the RenderNode);
                            // stationary, reuse the cached static effect.
                            // Both carry uFocusCenter = (safeCenterX,
                            // safeCenterY) in stage px.
                            if (hypot(stepX, stepY) > 0.35f) {
                                renderEffect =
                                    paperShaderHolder?.createLiveEffect(
                                        seed = paperSeed,
                                        width = paperSize.width.toFloat(),
                                        height = paperSize.height.toFloat(),
                                        stepX = stepX,
                                        stepY = stepY,
                                        focusX = safeCenterX,
                                        focusY = safeCenterY,
                                    )
                            } else {
                                renderEffect = paperEffect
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
                                val camX = if (baseX.value.isNaN()) layerFallbackX else baseX.value
                                val camY = if (baseY.value.isNaN()) layerFallbackY else baseY.value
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
                                    .requiredWidth(cellW)
                                    .requiredHeight(cellH)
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
                            // 18.dp content padding lives on this inner Box,
                            // NOT on the Text: the Text's draw bounds then
                            // start exactly at the padded glyph origin, so
                            // highlight rects coincide with glyphs and the
                            // camera bbox math adds exactly cellPadPx.
                            Box(modifier = Modifier.fillMaxSize().padding(cellPad)) {
                                if (isActiveCell && lyricLine != null) {
                                    Text(
                                        text = cell.annotated,
                                        style = cellTextStyle,
                                        maxLines = linesPerCell,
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
                                            activeLayout = layout
                                            activeLayoutLineIndex = cell.lyricIndex ?: -1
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
                                        maxLines = linesPerCell,
                                        overflow = TextOverflow.Clip,
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (
                                                        Build.VERSION.SDK_INT >=
                                                            Build.VERSION_CODES.S
                                                    ) {
                                                        Modifier.blur(1.3.dp)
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
    // Fill target: at least 1500 chars, and enough to fill every visible
    // line at the estimated chars/line (linesPerCell * 50 is the floor).
    val minTargetChars =
        maxOf(1500, linesPerCell * 50, linesPerCell * charsPerLineEstimate)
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
 * AGSL paper grain + vignette + velocity directional motion blur
 * (Phase 3, API 33+ only — see [BookPaperShaderHolder]). Fine grain
 * (hash of `floor(fragCoord * 0.7)` offset by the `uSeed` uniform) is
 * mixed with a coarser hash; noise stays in [-0.5, 0.5] and scales rgb
 * by `(1.0 + noise * 0.07)` (~0.035 intensity, subtle). The vignette
 * darkens toward the corners to 0.90. Motion blur is a symmetric 9-tap
 * average along `uVelocity` (the TOTAL blur vector in fragCoord px,
 * length-clamped to 16px on the Kotlin side; tap k in -4..4 offsets by
 * `uVelocity * (k / 4.0)`), collapsing to a single center sample when
 * `uVelocity` is (near) zero. Focal-zone DOF: fragments inside the
 * ellipse around `uFocusCenter` (radii uSize.x*0.42 / uSize.y*0.18) keep
 * the motion-blurred color untouched; outside, it blends toward a
 * subtle 4-tap cross blur (radius 1.4px) by
 * `smoothstep(1.0, 1.45, normalized elliptical distance)`. Grain/
 * vignette apply to the final rgb; alpha comes from the center
 * (unblurred) sample and is preserved untouched.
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

    half4 main(float2 fragCoord) {
        half4 c = content.eval(fragCoord);
        half4 motionBlurred;
        if (dot(uVelocity, uVelocity) < 0.0001) {
            motionBlurred = c;
        } else {
            half4 accum = half4(0.0, 0.0, 0.0, 0.0);
            accum += content.eval(fragCoord + uVelocity * -1.0);
            accum += content.eval(fragCoord + uVelocity * -0.75);
            accum += content.eval(fragCoord + uVelocity * -0.5);
            accum += content.eval(fragCoord + uVelocity * -0.25);
            accum += content.eval(fragCoord + uVelocity * 0.0);
            accum += content.eval(fragCoord + uVelocity * 0.25);
            accum += content.eval(fragCoord + uVelocity * 0.5);
            accum += content.eval(fragCoord + uVelocity * 0.75);
            accum += content.eval(fragCoord + uVelocity * 1.0);
            motionBlurred = accum * 0.111111;
        }
        float2 dofRadii = max(uSize * float2(0.42, 0.18), float2(1.0));
        float dofDist = length((fragCoord - uFocusCenter) / dofRadii);
        float dof = clamp(smoothstep(1.0, 1.45, dofDist), 0.0, 1.0);
        half4 dofBlurred = half4(0.0, 0.0, 0.0, 0.0);
        dofBlurred += content.eval(fragCoord + float2(1.4, 0.0));
        dofBlurred += content.eval(fragCoord + float2(-1.4, 0.0));
        dofBlurred += content.eval(fragCoord + float2(0.0, 1.4));
        dofBlurred += content.eval(fragCoord + float2(0.0, -1.4));
        dofBlurred = dofBlurred * 0.25;
        half4 blurred = motionBlurred * (1.0 - dof) + dofBlurred * dof;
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
 * Holds the AGSL paper shader + its compose [androidx.compose.ui.graphics.RenderEffect].
 * Instantiated only under an API 33+ check in `BookHighlightLyricsView`
 * (mirrors `LavaShader` / `DoubleTapSeekOverlay`); `RuntimeShader` is
 * never referenced outside this guarded class.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class BookPaperShaderHolder {
    private val shader = RuntimeShader(BOOK_PAPER_SHADER)

    fun createEffect(
        seed: Float,
        width: Float,
        height: Float,
        focusX: Float,
        focusY: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("uSeed", seed)
        shader.setFloatUniform(
            "uSize",
            width.coerceAtLeast(1f),
            height.coerceAtLeast(1f),
        )
        shader.setFloatUniform("uVelocity", 0f, 0f)
        shader.setFloatUniform("uFocusCenter", focusX, focusY)
        return RenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }

    /**
     * Live per-frame variant used while the camera pans: sets every
     * uniform (uVelocity = the total per-frame blur vector in px,
     * length-clamped to 16px by the caller; uFocusCenter in stage px) on
     * the SAME [RuntimeShader] instance, then returns a freshly recreated
     * effect so the RenderNode picks the new velocity up (uniform mutation
     * alone is not reliably picked up). Failures degrade to null, which
     * leaves the stage un-effected for that frame instead of crashing draw.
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
            shader.setFloatUniform("uSeed", seed)
            shader.setFloatUniform(
                "uSize",
                width.coerceAtLeast(1f),
                height.coerceAtLeast(1f),
            )
            shader.setFloatUniform("uVelocity", stepX, stepY)
            shader.setFloatUniform("uFocusCenter", focusX, focusY)
            RenderEffect
                .createRuntimeShaderEffect(shader, "content")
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
                if (nowMs < syllable.end) {
                    val frac =
                        ((nowMs - syllable.start).toFloat() /
                            (syllable.end - syllable.start).coerceAtLeast(1))
                            .coerceIn(0f, 1f)
                    return ((charOffset + frac * len) / total).coerceIn(0f, 1f)
                }
                charOffset += len
            }
            return 1f
        }
        // total == 0 (all syllables empty): fall through to line-level sweep.
    }

    val frac =
        ((nowMs - line.start).toFloat() / (line.end - line.start).coerceAtLeast(1))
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
): List<BookHighlightRun> {
    val text = layout.layoutInput.text
    val clampedStart = start.coerceIn(0, text.length)
    val clampedEnd = end.coerceIn(clampedStart, text.length)
    if (clampedEnd <= clampedStart) return emptyList()
    // R5: the cell Text is maxLines-clipped (linesPerCell); offsets past
    // the last laid-out line have no valid geometry and can bias the
    // camera bbox / drop the highlight. Clamp to the visible range.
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
        if (ch == '\u2068' || ch == '\u2067' || ch == '\u2069') {
            isolatesSinceLastKept++
            continue
        }
        val line = layout.getLineForOffset(offset)
        if (line < 0 || line >= lineCount) break
        val isRtl = layout.getBidiRunDirection(offset) == ResolvedTextDirection.Rtl
        val box = layout.getBoundingBox(offset.coerceIn(0, maxOffset))
        val top = layout.getLineTop(line)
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
