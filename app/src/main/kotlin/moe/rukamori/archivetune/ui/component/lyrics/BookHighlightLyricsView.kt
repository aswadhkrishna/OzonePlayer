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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import java.lang.Character
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalAnimationsDisabled

/**
 * Book Highlight lyrics mode.
 *
 * Phase 2: the active lyric line lives on an oversized 2D "book spread" —
 * dense serif prose tiles everywhere (including the off-screen buffer) plus
 * a rolling window of lyric blocks at deterministic bounded positions (see
 * [buildBookPositions]). A camera ([baseX]/[baseY]/[baseScale] plus the
 * pen-tip [followX]/[followY], read only inside the canvas `graphicsLayer`)
 * pans and breathes between blocks. The Phase 1 BiDi run machinery
 * ([buildHighlightRuns] / [computeHighlightRects]) is reused per active
 * block, and [penTipForProgress] now feeds the camera follow offset.
 *
 * The frame clock ([playbackPosition]) is read only inside `drawWithContent`
 * (the highlight sweep) and inside the follow effect's `snapshotFlow`
 * collector (no recomposition — only Animatable values read in the layer
 * change). There is deliberately no per-line rotation: a
 * `rotationX`/`rotationZ` wrapper is incompatible with the origin-(0,0)
 * translation camera math used here.
 *
 * Phase 3: subtle background optical blur (dual-layer `Modifier.blur` on
 * the prose tiles and inactive lyric blocks; the active block stays crisp)
 * plus velocity-driven directional motion blur on the canvas layer —
 * AGSL on API 33+, scalar Compose `BlurEffect` on API 31+, null below.
 * Per-frame fresh effects follow the Tunnel pattern (uniform mutation
 * alone is not reliably picked up by the RenderNode). The existing
 * paper-grain AGSL shader on the root Box stays.
 *
 * All hooks are declared unconditionally (outer scope, or before any
 * content branch inside `BoxWithConstraints`) so hook order is stable when
 * [lines] is empty; the camera effects guard on `anchor >= 0`. With no
 * lines the spread still renders its prose tiles over the paper, so the
 * page is never blank.
 */
@Composable
internal fun BookHighlightLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Not seeded from playbackPosition(): reading it during composition would
    // subscribe to the per-frame position state. The snapshotFlow below emits
    // the current position immediately on first collection.
    var activeIndex by remember(lines) { mutableIntStateOf(0) }

    LaunchedEffect(lines) {
        snapshotFlow { playbackPosition() }
            .map { pos -> indexOfActiveLine(lines, pos) }
            .distinctUntilChanged()
            .collect { activeIndex = it }
    }

    val density = LocalDensity.current
    val densityFloat = density.density
    val animationsDisabled = LocalAnimationsDisabled.current

    // Retained anchor: last non-blank line (instrumental gaps hold it).
    // Plain computation (not a hook); -1 only when there are no lines.
    val anchorIndex = if (lines.isEmpty()) -1 else retainedLineIndex(lines, activeIndex)
    val isHeld = anchorIndex >= 0 && anchorIndex != activeIndex

    // Camera state. baseX/baseY are px canvas centers (NaN until the first
    // pan snap); all five are read only inside the canvas graphicsLayer.
    val baseX = remember { Animatable(Float.NaN) }
    val baseY = remember { Animatable(Float.NaN) }
    val baseScale = remember { Animatable(1.06f) }
    val followX = remember { Animatable(0f) }
    val followY = remember { Animatable(0f) }
    // Last anchor the pan effect handled (seek-jump detection).
    var lastAnchor by remember { mutableIntStateOf(-1) }

    // Active-block layout + pen tip (tip written from drawWithContent,
    // guarded there so writes do not loop).
    var activeLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var activeTip by remember { mutableStateOf<Offset?>(null) }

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
    // outside the guarded holder.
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
    // Recreated when seed/size change; uniforms are set inside
    // createEffect() so the fresh RenderEffect carries them (uniform
    // mutation alone is not reliably picked up by the RenderNode).
    val paperEffect =
        remember(paperShaderHolder, paperSeed, paperSize.width, paperSize.height) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching {
                    paperShaderHolder?.createEffect(
                        seed = paperSeed,
                        width = paperSize.width.toFloat(),
                        height = paperSize.height.toFloat(),
                    )
                }.getOrNull()
            } else {
                null
            }
        }

    // Phase 3 motion-blur AGSL holder (API 33+ only, same guarded
    // instantiation discipline as the paper holder above) and the camera
    // velocity holder mutated only inside the canvas graphicsLayer lambda
    // (UI/draw thread) — deliberately plain vars, no snapshot state, so
    // velocity writes never recompose. Both declared unconditionally.
    val motionBlurHolder =
        remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { BookMotionBlurShaderHolder() }.getOrNull()
            } else {
                null
            }
        }
    val cameraVelocity = remember { BookCameraVelocityHolder() }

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
                .background(BookPaperColor)
                .graphicsLayer { renderEffect = paperEffect },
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
            val blockWidth = viewportW * 0.68f
            val blockWidthPx = viewportWPx * 0.68f

            val geometry =
                remember(lines, viewportW, viewportH, viewportWPx, viewportHPx) {
                    buildBookSpreadGeometry(
                        lineCount = lines.size,
                        viewportW = viewportW,
                        viewportH = viewportH,
                        viewportWPx = viewportWPx,
                        viewportHPx = viewportHPx,
                    )
                }
            val tiles =
                remember(geometry.canvasW, geometry.canvasH, viewportW, viewportH) {
                    buildBookProseTiles(
                        canvasW = geometry.canvasW,
                        canvasH = geometry.canvasH,
                        viewportW = viewportW,
                        viewportH = viewportH,
                    )
                }

            val anchorLine = lines.getOrNull(anchorIndex)
            val activeTextRaw = anchorLine?.lineText()?.trim().orEmpty()
            val wrappedActiveText = remember(activeTextRaw) { wrapLyricIsolate(activeTextRaw) }
            // Cached logical BiDi runs for THIS block's layout. A stale
            // layout from the previous line (text mismatch during the
            // transition) yields no runs rather than wrong-geometry rects.
            // layoutInput.text is an AnnotatedString; compare its .text.
            val activeRuns: List<BookHighlightRun> =
                remember(activeLayout, wrappedActiveText) {
                    val layout = activeLayout
                    if (layout != null && layout.layoutInput.text.text == wrappedActiveText) {
                        buildHighlightRuns(layout, 0, wrappedActiveText.length)
                    } else {
                        emptyList()
                    }
                }

            // Camera pan: runs when the retained anchor (or canvas size)
            // changes. Snaps on first placement, reduced motion, and seek
            // jumps (anchor jumped AND playback is far from the line);
            // otherwise tweens base + a zoom breath (out to 0.93 and back
            // to 1.06 on long hops, straight to 1.06 on short ones).
            LaunchedEffect(anchorIndex, geometry.canvasW, geometry.canvasH, animationsDisabled) {
                if (anchorIndex < 0 || anchorIndex !in lines.indices) return@LaunchedEffect
                val line = lines[anchorIndex]
                val previousAnchor = lastAnchor
                val targetXPx = geometry.centerXsPx[anchorIndex]
                val targetYPx = geometry.centerYsPx[anchorIndex]
                val startX = baseX.value
                val startY = baseY.value

                suspend fun snapAll() {
                    baseX.snapTo(targetXPx)
                    baseY.snapTo(targetYPx)
                    baseScale.snapTo(1.06f)
                    followX.snapTo(0f)
                    followY.snapTo(0f)
                }

                if (startX.isNaN() || startY.isNaN() || animationsDisabled) {
                    snapAll()
                } else {
                    val jumpedLines = previousAnchor != -1 && abs(anchorIndex - previousAnchor) > 1
                    val nowMs = playbackPosition()
                    val timeFar = nowMs < line.start - 800 || nowMs > line.end + 400
                    if (jumpedLines && timeFar) {
                        snapAll()
                    } else {
                        val dxViewports = (targetXPx - startX) / viewportWPx.coerceAtLeast(1f)
                        val dyViewports = (targetYPx - startY) / viewportHPx.coerceAtLeast(1f)
                        val distance = sqrt(dxViewports * dxViewports + dyViewports * dyViewports)
                        val duration = (320 + distance * 110).toInt().coerceIn(320, 480)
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
                                if (distance > 0.9f) {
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
                lastAnchor = anchorIndex
            }

            // Pen-tip follow: playbackPosition() is the per-frame trigger
            // (snapshotFlow); activeTip is read fresh inside the collector
            // (a state read in a coroutine — no recomposition, only the
            // follow Animatables change, and those are read in the layer).
            // The tip can be a frame stale relative to the draw that wrote
            // it; the 0.18 smoothing makes that invisible.
            LaunchedEffect(anchorIndex, animationsDisabled, viewportWPx, viewportHPx, blockWidthPx) {
                if (anchorIndex < 0) return@LaunchedEffect
                if (animationsDisabled) {
                    followX.snapTo(0f)
                    followY.snapTo(0f)
                    return@LaunchedEffect
                }
                // Seek polish (Phase 3): a >1000ms playback jump snaps the
                // follow offset straight to target instead of damped
                // drift. Paused playback emits nothing here (position
                // frozen), so the follow offset simply freezes; the
                // layer's dt==0 velocity decay then settles the motion
                // blur to null. Instrumental gaps need no special case:
                // the retained anchor's tip sits at the line end
                // (fraction 1), so the target settles clamped and the
                // camera stills while breathing continues.
                var lastFollowPos = -1
                snapshotFlow { playbackPosition() }.collect { pos ->
                    val tip = activeTip
                    val targetX =
                        if (tip == null) {
                            0f
                        } else {
                            ((tip.x - blockWidthPx / 2f) * 0.22f)
                                .coerceIn(-viewportWPx * 0.18f, viewportWPx * 0.18f)
                        }
                    val targetY =
                        if (tip == null) {
                            0f
                        } else {
                            ((tip.y - 64f * densityFloat) * 0.22f)
                                .coerceIn(-viewportHPx * 0.15f, viewportHPx * 0.15f)
                        }
                    val jump = lastFollowPos >= 0 && abs(pos - lastFollowPos) > 1000
                    if (jump) {
                        followX.snapTo(targetX)
                        followY.snapTo(targetY)
                    } else {
                        followX.snapTo(followX.value + (targetX - followX.value) * 0.18f)
                        followY.snapTo(followY.value + (targetY - followY.value) * 0.18f)
                    }
                    lastFollowPos = pos
                }
            }

            // Rolling window: anchor ± (3 back, 5 forward), blank lines
            // skipped except the anchor itself (retained non-blank unless
            // every line is blank).
            val windowIndices: List<Int> =
                if (anchorIndex >= 0) {
                    (anchorIndex - 3..anchorIndex + 5)
                        .filter { it in lines.indices }
                        .filter { index -> index == anchorIndex || lines[index].lineText().isNotBlank() }
                } else {
                    emptyList()
                }

            // Oversized camera canvas. Children are laid out at absolute
            // canvas coords; the layer translates/scales the whole spread
            // so the camera center (base + follow, px) sits at the viewport
            // center. NaN base (before the first pan snap, or no anchor)
            // falls back to canvas origin — prose tiles still show.
            //
            // Phase 3: velocity-driven directional motion blur on this
            // layer. Camera velocity (px/s of the unscaled canvas-total
            // center) is estimated from playbackPosition() deltas —
            // read here, in the layer, per the Tunnel precedent (a
            // snapshot read in the layer only re-applies the layer; it
            // never recomposes). Per-frame fresh effect creation follows
            // the Tunnel/codebase pattern: uniform mutation alone is not
            // reliably picked up by the RenderNode. The velocity holder
            // vars are mutated only in this lambda (UI/draw thread),
            // deliberately. renderEffect is explicitly nulled at low
            // strength so no stale effect survives settle/seek.
            Box(
                modifier =
                    Modifier
                        .requiredWidth(geometry.canvasW)
                        .requiredHeight(geometry.canvasH)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            clip = false
                            val scaleNow = baseScale.value
                            scaleX = scaleNow
                            scaleY = scaleNow
                            val baseCenterX = baseX.value
                            val baseCenterY = baseY.value
                            val cameraX = if (baseCenterX.isNaN()) 0f else baseCenterX + followX.value
                            val cameraY = if (baseCenterY.isNaN()) 0f else baseCenterY + followY.value
                            translationX = viewportWPx / 2f - cameraX * scaleNow
                            translationY = viewportHPx / 2f - cameraY * scaleNow
                            alpha =
                                if (isHeld && !animationsDisabled) breathingAlpha else 1f

                            // Raw totals (NaN before the first pan snap):
                            // the NaN guard in the velocity update below
                            // makes the first valid sample reset instead
                            // of spiking from the 0f translation fallback.
                            val totalX = baseCenterX + followX.value
                            val totalY = baseCenterY + followY.value
                            val nowPos = playbackPosition()
                            val holder = cameraVelocity
                            val dtMs = if (holder.lastPosMs < 0) 0 else nowPos - holder.lastPosMs
                            when {
                                dtMs in 1..100 && !holder.lastX.isNaN() && !holder.lastY.isNaN() &&
                                    !totalX.isNaN() && !totalY.isNaN() -> {
                                    val instVx = (totalX - holder.lastX) / dtMs * 1000f
                                    val instVy = (totalY - holder.lastY) / dtMs * 1000f
                                    holder.vx += (instVx - holder.vx) * 0.35f
                                    holder.vy += (instVy - holder.vy) * 0.35f
                                    holder.lastX = totalX
                                    holder.lastY = totalY
                                    holder.lastPosMs = nowPos
                                }
                                dtMs == 0 -> {
                                    // Paused (position frozen) or repeated
                                    // invocation in the same tick: decay.
                                    holder.vx *= 0.7f
                                    holder.vy *= 0.7f
                                    if (!holder.lastX.isNaN()) {
                                        holder.lastX = totalX
                                        holder.lastY = totalY
                                    }
                                    holder.lastPosMs = nowPos
                                }
                                else -> {
                                    // dt>100 stall/seek jump/first frame:
                                    // reset — never a velocity spike.
                                    holder.vx = 0f
                                    holder.vy = 0f
                                    holder.lastX = totalX
                                    holder.lastY = totalY
                                    holder.lastPosMs = nowPos
                                }
                            }
                            if (holder.vx.isNaN() || holder.vx.isInfinite()) holder.vx = 0f
                            if (holder.vy.isNaN() || holder.vy.isInfinite()) holder.vy = 0f
                            val speed = sqrt(holder.vx * holder.vx + holder.vy * holder.vy)
                            val strengthPx = (speed * 0.0022f).coerceIn(0f, 12f)
                            // AGSL first (API 33+); a creation failure
                            // falls through to the scalar fallback below.
                            val agslEffect =
                                if (
                                    strengthPx >= 0.4f &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        motionBlurHolder != null
                                ) {
                                    val safeSpeed = speed.coerceAtLeast(1f)
                                    runCatching {
                                        motionBlurHolder.createEffect(
                                            dirX = holder.vx / safeSpeed,
                                            dirY = holder.vy / safeSpeed,
                                            strengthPx = strengthPx,
                                        )
                                    }.getOrNull()
                                } else {
                                    null
                                }
                            renderEffect =
                                when {
                                    strengthPx < 0.4f -> null
                                    agslEffect != null -> agslEffect
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                                        val radiusPx =
                                            (strengthPx * 0.35f).coerceIn(0.5f, 6f)
                                        runCatching {
                                            BlurEffect(
                                                radiusX = radiusPx,
                                                radiusY = radiusPx,
                                                edgeTreatment = TileMode.Clamp,
                                            )
                                        }
                                            .getOrNull()
                                            ?.takeIf { it.isSupported() }
                                    }
                                    else -> null
                                }
                        },
            ) {
                // Phase 3 background optical blur — dual-layer by design:
                // prose tiles and inactive lyric blocks each carry a
                // subtle Modifier.blur (draw-only; prose has no clickable,
                // inactive combinedClickable stays functional), while the
                // active block below carries none so lyric + highlight
                // stay razor sharp. A single unified AGSL mask shader
                // cannot make this background/active distinction for a
                // multi-Text layout without region masking hacks, hence
                // the per-node blur. ~1.2-1.3dp is a printed-lens
                // softness, barely-there at rest. On API < 31 Compose
                // Modifier.blur degrades gracefully (no-op per library
                // implementation, same as the Editorial precedent).
                // Dense serif prose everywhere, including off-screen buffer.
                tiles.forEach { tile ->
                    Text(
                        text = BookTileTexts[tile.passageIndex],
                        style =
                            TextStyle(
                                fontFamily = FontFamily.Serif,
                                fontSize = 26.sp,
                                lineHeight = 37.sp,
                                color = BookProseColor.copy(alpha = 0.9f),
                            ),
                            modifier =
                                Modifier
                                    .offset(x = tile.x, y = tile.y)
                                    .width(tile.width)
                                    .padding(18.dp)
                                    .blur(1.3.dp),
                    )
                }

                windowIndices.forEach { index ->
                    val line = lines[index]
                    val blockLeft = geometry.centerXDp(index) - blockWidth / 2f
                    val blockTop = geometry.centerYDp(index) - 64.dp
                    if (index == anchorIndex) {
                        Text(
                            text = wrappedActiveText,
                            style =
                                TextStyle(
                                    fontFamily = FontFamily.SansSerif,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 27.sp,
                                    letterSpacing = (-0.5).sp,
                                    color = BookActiveColor,
                                ),
                            // Zero internal padding on the active Text
                            // (Phase 1 lesson): padding inside the draw node
                            // would shift rect coords off the glyphs. Width
                            // is applied outside graphicsLayer/drawWithContent
                            // so the draw bounds coincide with the layout box;
                            // combinedClickable stays outermost for taps.
                            modifier =
                                Modifier
                                    .offset(x = blockLeft, y = blockTop)
                                    .width(blockWidth)
                                    .combinedClickable(
                                        onClick = { onLineClicked(line) },
                                        onLongClick = { onLinePressed(line) },
                                    )
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        // ONLY place playbackPosition() is called
                                        // for the sweep: a draw-phase read, so
                                        // per-frame changes invalidate draw only,
                                        // never recomposition.
                                        val nowMs = playbackPosition()
                                        val fraction = lineSweepFraction(line, nowMs)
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
                                        // Pen tip for the camera follow effect.
                                        // Written only when it moved > 0.5px (or
                                        // appeared/disappeared) to avoid draw
                                        // invalidation loops. Tip coords are in
                                        // THIS Text's local space.
                                        val tip = penTipForProgress(activeRuns, fraction)
                                        val previousTip = activeTip
                                        if (tip == null) {
                                            if (previousTip != null) activeTip = null
                                        } else if (
                                            previousTip == null ||
                                                abs(tip.x - previousTip.x) > 0.5f ||
                                                abs(tip.y - previousTip.y) > 0.5f
                                        ) {
                                            activeTip = tip
                                        }
                                    },
                            onTextLayout = { activeLayout = it },
                        )
                    } else {
                        Text(
                            text = wrapLyricIsolate(line.lineText().trim()),
                            style =
                                TextStyle(
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 25.sp,
                                    lineHeight = 36.sp,
                                    color = BookProseColor.copy(alpha = 0.85f),
                                ),
                            modifier =
                                Modifier
                                    .offset(x = blockLeft, y = blockTop)
                                    .width(blockWidth)
                                    .combinedClickable(
                                        onClick = { onLineClicked(line) },
                                        onLongClick = { onLinePressed(line) },
                                    )
                                    .blur(1.2.dp),
                        )
                    }
                }
            }
        }

        // Top/bottom page-edge shadow. Plain Box with no clickable/pointer
        // input, so taps pass through to the spread underneath.
        Box(modifier = Modifier.fillMaxSize().background(edgeBrush))
    }
}

/**
 * AGSL paper grain + vignette (Phase 3, API 33+ only — see
 * [BookPaperShaderHolder]). Fine grain (hash of `floor(fragCoord * 0.7)`
 * offset by the `uSeed` uniform) is mixed with a coarser hash; noise stays in
 * [-0.5, 0.5] and scales rgb by `(1.0 + noise * 0.07)` (~0.035 intensity,
 * subtle). The vignette darkens toward the corners to 0.90. Alpha is
 * preserved untouched.
 */
private const val BOOK_PAPER_SHADER = """
    layout(color) uniform shader content;
    uniform float2 uSize;
    uniform float uSeed;

    float hash12(float2 p) {
        vec3 p3 = fract(vec3(p.xyx) * 0.1031);
        p3 += dot(p3, p3.yzx + 33.33);
        return fract((p3.x + p3.y) * p3.z);
    }

    half4 main(float2 fragCoord) {
        half4 c = content.eval(fragCoord);
        float fine = hash12(floor(fragCoord * 0.7) + float2(uSeed * 17.0)) - 0.5;
        float coarse = hash12(floor(fragCoord * 0.25) + float2(uSeed * 7.0)) - 0.5;
        float noise = fine * 0.65 + coarse * 0.35;
        float grainFactor = 1.0 + noise * 0.07;
        float2 uv = fragCoord / max(uSize, float2(1.0));
        float d = length(uv - 0.5);
        float vigFactor = mix(1.0, 0.90, smoothstep(0.55, 1.05, d));
        return half4(c.rgb * grainFactor * vigFactor, c.a);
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
    ): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("uSeed", seed)
        shader.setFloatUniform(
            "uSize",
            width.coerceAtLeast(1f),
            height.coerceAtLeast(1f),
        )
        return RenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }
}

/**
 * Directional motion blur (Phase 3, API 33+ AGSL, mirrors the paper
 * shader's declaration style and the Tunnel zoom blur's return shape).
 * `uDir` is the unit camera-travel direction in local px; `uStrength` is
 * the max tap offset in px. Nine unrolled taps (centre + symmetric pairs
 * at fractions -1, -0.71, -0.43, -0.14, 0.14, 0.43, 0.71, 1.0) are simply
 * averaged — safe and predictable, no loops. Below 0.05px strength the
 * early return makes it the identity.
 */
private const val BOOK_MOTION_BLUR_SHADER = """
    layout(color) uniform shader content;
    uniform float2 uDir;
    uniform float uStrength;

    half4 main(float2 fragCoord) {
        if (uStrength < 0.05) {
            return content.eval(fragCoord);
        }
        half4 sum = content.eval(fragCoord);
        sum += content.eval(fragCoord + uDir * uStrength * -1.0);
        sum += content.eval(fragCoord + uDir * uStrength * -0.71);
        sum += content.eval(fragCoord + uDir * uStrength * -0.43);
        sum += content.eval(fragCoord + uDir * uStrength * -0.14);
        sum += content.eval(fragCoord + uDir * uStrength * 0.14);
        sum += content.eval(fragCoord + uDir * uStrength * 0.43);
        sum += content.eval(fragCoord + uDir * uStrength * 0.71);
        sum += content.eval(fragCoord + uDir * uStrength * 1.0);
        half4 avg = sum / 9.0;
        return half4(avg.rgb, avg.a);
    }
"""

/**
 * Holds the AGSL motion-blur shader (mirrors [BookPaperShaderHolder]
 * exactly). Instantiated only under an API 33+ check in
 * `BookHighlightLyricsView`; `RuntimeShader` is never referenced outside
 * this guarded class. [createEffect] sets every uniform BEFORE creating
 * the RenderEffect, so each fresh effect carries its uniforms (uniform
 * mutation alone is not reliably picked up by the RenderNode).
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class BookMotionBlurShaderHolder {
    private val shader = RuntimeShader(BOOK_MOTION_BLUR_SHADER)

    fun createEffect(
        dirX: Float,
        dirY: Float,
        strengthPx: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("uDir", dirX, dirY)
        shader.setFloatUniform("uStrength", strengthPx)
        return RenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }
}

/**
 * Camera velocity estimate for the Phase 3 motion blur, in canvas px/s.
 * Plain vars mutated only inside the canvas `graphicsLayer` lambda
 * (UI/draw thread) — deliberately not snapshot state, so velocity writes
 * never recompose. `lastX`/`lastY` start NaN (no valid sample yet) and
 * `lastPosMs` is the playback position at the last sample.
 */
private class BookCameraVelocityHolder {
    var lastX: Float = Float.NaN
    var lastY: Float = Float.NaN
    var lastPosMs: Int = -1
    var vx: Float = 0f
    var vy: Float = 0f
}

private val BookPaperColor = Color(0xFFECEFF3)
private val BookEdgeColor = Color(0xFF232730)
private val BookProseColor = Color(0xFF232730)
private val BookActiveColor = Color(0xFF14181F)

// Highlighter marker (Phase 2). Drawn with the default SrcOver blend — the
// translucent wash predictably soaks over the #14181F active ink. Do NOT
// switch to a Multiply blend mode.
private val BookHighlightOuterColor = Color(0x66DEFF00)
private val BookHighlightCoreColor = Color(0xFFE6FF00)
private val BookHighlightWashColor = Color(0x2CE6FF00)

/**
 * Original prose passages used as the dense serif tile fill on the spread.
 * Each pair is (prefix, suffix); in Phase 1 the active lyric was inserted
 * between them mid-sentence — in Phase 2 the pair is joined with a space
 * and repeated (see [BookTileTexts]) as static prose tiles.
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

/** Prose tile text per passage: prefix + " " + suffix repeated twice, truncated to ~600 chars. */
private val BookTileTexts: List<String> =
    BookPassages.map { (it.first + " " + it.second).repeat(2).take(600) }

/**
 * Sweep progress as a fraction (0..1) of [line] at [nowMs] — the Phase 1
 * char-offset sweep math refactored to a pure-time fraction (no char
 * offsets; the active span is now its own Text block). Karaoke lines sweep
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
 * Pen-tip position after consuming [fraction] of [runs]: the tip of the
 * last consumed segment (mid-line height), or null when nothing is
 * consumed yet. Consumed in Phase 2 by the camera follow effect (written
 * from the active block's `drawWithContent`).
 */
private fun penTipForProgress(
    runs: List<BookHighlightRun>,
    fraction: Float,
): Offset? = consumedSegmentsForProgress(runs, fraction).lastOrNull()?.tip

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
    val maxOffset = (text.length - 1).coerceAtLeast(0)
    val runs = mutableListOf<BookHighlightRun>()
    var lastKeptOffset = -1
    var isolatesSinceLastKept = 0
    for (offset in clampedStart until clampedEnd) {
        val ch = text[offset]
        if (ch == '\u2068' || ch == '\u2067' || ch == '\u2069') {
            isolatesSinceLastKept++
            continue
        }
        val line = layout.getLineForOffset(offset)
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

// Step directions for the bounded closed-loop walk (viewport units,
// normalized so diagonal magnitude == factor). Order: E, NE, N, W, SW, S,
// NW, SE — indexed by (i-1) % 8 for the step INTO line i.
private val BookStepDirections: List<Pair<Float, Float>> =
    listOf(
        1f to 0f,
        0.7071f to -0.7071f,
        0f to -1f,
        -1f to 0f,
        -0.7071f to 0.7071f,
        0f to 1f,
        -0.7071f to -0.7071f,
        0.7071f to 0.7071f,
    )

// Distance factors by opposite pair (a=E/W, b=NE/SW, c=N/S, d=NW/SE), chosen
// by 8-step cycle = ((i-1)/8) % 4. Opposite steps share a factor, so each
// 8-step cycle sums to zero and the walk stays bounded forever.
private val BookStepPairFactors: List<List<Float>> =
    listOf(
        listOf(0.50f, 1.40f, 0.65f, 1.20f),
        listOf(1.30f, 0.55f, 1.10f, 0.60f),
        listOf(0.65f, 1.20f, 0.50f, 1.45f),
        listOf(1.50f, 0.70f, 1.30f, 0.55f),
    )

/**
 * Deterministic spatial positions (viewport units) for [count] lyric lines:
 * pos[0] = (0,0); each step moves along the cycling direction by its pair
 * factor. Bounded — every 8-step cycle returns to its start (see
 * [BookStepPairFactors]).
 */
private fun buildBookPositions(count: Int): List<Pair<Float, Float>> {
    if (count <= 0) return emptyList()
    val positions = mutableListOf(0f to 0f)
    for (i in 1 until count) {
        val step = i - 1
        val directionIndex = step % 8
        val direction = BookStepDirections[directionIndex]
        val pairIndex =
            when (directionIndex) {
                0, 3 -> 0 // E / W pair (a)
                1, 4 -> 1 // NE / SW pair (b)
                2, 5 -> 2 // N / S pair (c)
                else -> 3 // NW / SE pair (d)
            }
        val factor = BookStepPairFactors[(step / 8) % 4][pairIndex]
        val previous = positions.last()
        positions +=
            (previous.first + direction.first * factor) to
                (previous.second + direction.second * factor)
    }
    return positions
}

/**
 * Spread geometry for a line list at a given viewport: the bounded positions
 * (viewport units), the oversized canvas size, the padding that centers the
 * positions' extent inside the canvas, and per-line block centers in both
 * Dp (layout) and px (camera math).
 */
private data class BookSpreadGeometry(
    val positions: List<Pair<Float, Float>>,
    val minX: Float,
    val minY: Float,
    val canvasW: Dp,
    val canvasH: Dp,
    val padX: Dp,
    val padY: Dp,
    val viewportW: Dp,
    val viewportH: Dp,
    val centerXsPx: List<Float>,
    val centerYsPx: List<Float>,
) {
    /** Block center canvas X (Dp) for [index]. */
    fun centerXDp(index: Int): Dp = padX + viewportW * (positions[index].first - minX)

    /** Block center canvas Y (Dp) for [index]. */
    fun centerYDp(index: Int): Dp = padY + viewportH * (positions[index].second - minY)
}

private fun buildBookSpreadGeometry(
    lineCount: Int,
    viewportW: Dp,
    viewportH: Dp,
    viewportWPx: Float,
    viewportHPx: Float,
): BookSpreadGeometry {
    val positions = buildBookPositions(lineCount)
    val minX = positions.minOfOrNull { it.first } ?: 0f
    val maxX = positions.maxOfOrNull { it.first } ?: 0f
    val minY = positions.minOfOrNull { it.second } ?: 0f
    val maxY = positions.maxOfOrNull { it.second } ?: 0f
    val extentX = maxX - minX
    val extentY = maxY - minY
    val canvasW = maxOf(viewportW * 2.8f, viewportW * extentX + viewportW * 1.6f)
    val canvasH = maxOf(viewportH * 2.4f, viewportH * extentY + viewportH * 1.6f)
    val padX = (canvasW - viewportW * extentX) / 2f
    val padY = (canvasH - viewportH * extentY) / 2f
    val pxPerDpX = if (viewportW.value > 0f) viewportWPx / viewportW.value else 1f
    val pxPerDpY = if (viewportH.value > 0f) viewportHPx / viewportH.value else 1f
    val centerXsPx =
        positions.map { (padX.value + (it.first - minX) * viewportW.value) * pxPerDpX }
    val centerYsPx =
        positions.map { (padY.value + (it.second - minY) * viewportH.value) * pxPerDpY }
    return BookSpreadGeometry(
        positions = positions,
        minX = minX,
        minY = minY,
        canvasW = canvasW,
        canvasH = canvasH,
        padX = padX,
        padY = padY,
        viewportW = viewportW,
        viewportH = viewportH,
        centerXsPx = centerXsPx,
        centerYsPx = centerYsPx,
    )
}

/** One prose tile on the canvas: top-left offset, width, and passage index. */
private data class BookProseTile(
    val x: Dp,
    val y: Dp,
    val width: Dp,
    val passageIndex: Int,
)

/**
 * Tiles covering the canvas (dense serif prose, including the off-screen
 * buffer). Tile size grows proportionally if the grid would exceed ~36
 * tiles on very large spreads.
 */
private fun buildBookProseTiles(
    canvasW: Dp,
    canvasH: Dp,
    viewportW: Dp,
    viewportH: Dp,
): List<BookProseTile> {
    var tileW = viewportW * 1.35f
    var tileH = viewportH * 1.15f
    var cols = ceil(canvasW / tileW).toInt().coerceAtLeast(1)
    var rows = ceil(canvasH / tileH).toInt().coerceAtLeast(1)
    while (cols * rows > 36) {
        tileW *= 1.25f
        tileH *= 1.25f
        cols = ceil(canvasW / tileW).toInt().coerceAtLeast(1)
        rows = ceil(canvasH / tileH).toInt().coerceAtLeast(1)
    }
    val tiles = mutableListOf<BookProseTile>()
    for (row in 0 until rows) {
        for (col in 0 until cols) {
            tiles +=
                BookProseTile(
                    x = tileW * col.toFloat(),
                    y = tileH * row.toFloat(),
                    width = tileW,
                    passageIndex = (col + row * cols) % BookPassages.size,
                )
        }
    }
    return tiles
}
