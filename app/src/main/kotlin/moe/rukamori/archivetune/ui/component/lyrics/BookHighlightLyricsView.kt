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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalAnimationsDisabled

/**
 * Book Highlight lyrics mode.
 *
 * Phase 1: static paper page with the active lyric line woven into an
 * original prose paragraph. The active index is derived from
 * [playbackPosition] via `snapshotFlow` + `distinctUntilChanged`, so the
 * paragraph is only rebuilt when the active line actually changes instead of
 * on every playback-position tick. The [TextLayoutResult] and the active
 * character range ([BookParagraph.activeStart] / [BookParagraph.activeEnd])
 * are captured for the sweep.
 *
 * Phase 2 (this file): continuous Stabilo-style highlighter sweep over the
 * active range. The frame clock ([playbackPosition]) is read only inside
 * `drawWithContent`, so per-frame position changes invalidate draw only and
 * never trigger recomposition. Behind the glyphs an outer bleed + core
 * rounded-rect pair is drawn per visual line, then the text, then a
 * translucent wash over the text. There is deliberately no
 * `SpanStyle(background = ...)` on the active span — the marker is pure
 * draw-phase geometry from [sweepProgressChar] / [computeHighlightRects].
 *
 * Phase 3: book camera motion + AGSL paper grain/vignette. A wrapper Box
 * around the [Text] carries a slight tilt (`rotationZ`/`rotationX` +
 * [cameraDistance]) and a slow per-line zoom; the wrapper (not the Text)
 * is transformed so Phase 2 layout-relative rects stay aligned with the
 * glyphs — glyphs and highlight move together. On instrumental holds the
 * wrapper alpha breathes instead of flashing blank. On API 33+ a guarded
 * AGSL `RuntimeShader` render effect on the root paper Box adds fine
 * grain + vignette (mirrors the `DoubleTapSeekOverlay` pattern:
 * `RenderEffect.createRuntimeShaderEffect(...).asComposeRenderEffect()`
 * inside `graphicsLayer`); below API 33 the effect is null and the
 * Compose gradient edge overlay remains the vignette fallback.
 * All Phase 3 hooks are declared before the empty-lines early return so
 * hook order is stable when [lines] is empty.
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

    // Glyph-level geometry for the Phase 2 sweep: the draw block maps the
    // active range through this layout result on every frame. Reading
    // playbackPosition() there is draw-phase only (see drawWithContent below).
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val paragraph = remember(activeIndex, lines) { buildBookParagraph(lines, activeIndex) }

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

    // --- Phase 3 hooks (all before the empty-lines early return below) ---

    val density = LocalDensity.current.density
    val animationsDisabled = LocalAnimationsDisabled.current

    // Camera zoom: slow push-in across the active line's own span. Read
    // only inside the wrapper graphicsLayer (draw-phase), never in
    // composition layout. Reduced motion: static mid-zoom, no animation.
    val zoomAnim = remember { Animatable(1.02f) }
    LaunchedEffect(paragraph.lineIndex, animationsDisabled) {
        if (animationsDisabled) {
            zoomAnim.snapTo(1.06f)
        } else {
            zoomAnim.snapTo(1.02f)
            val line = paragraph.line
            val dur =
                ((line?.end ?: 0) - (line?.start ?: 0)).coerceIn(800, 10000)
            zoomAnim.animateTo(
                1.10f,
                tween(durationMillis = dur, easing = LinearEasing),
            )
        }
    }

    // Instrumental-hold breathing: paragraph.lineIndex != raw activeIndex
    // means the retained page is showing during a gap. The transition is
    // declared unconditionally (hook-order safety); its value is read
    // only when held, inside the wrapper graphicsLayer.
    val isHeldPage = paragraph.lineIndex != activeIndex
    val breathingTransition =
        rememberInfiniteTransition(label = "BookPageBreathing")
    val breathingAlpha by
        breathingTransition.animateFloat(
            initialValue = 0.92f,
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
    val paperSeed = paragraph.lineIndex.mod(10).toFloat()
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

    val activeLine = paragraph.line ?: return

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .onSizeChanged { paperSize = it }
                .background(BookPaperColor)
                .graphicsLayer { renderEffect = paperEffect },
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Phase 3 camera wrapper: transforms live here, NOT on the
            // Text, so Phase 2 layout-relative rects stay aligned with
            // the glyphs (glyphs + highlight move together). Animatable /
            // transition values are read only inside this graphicsLayer.
            Box(
                modifier =
                    Modifier.graphicsLayer {
                        rotationZ = -1.2f
                        rotationX = 4f
                        cameraDistance = 14f * density
                        val zoom = zoomAnim.value
                        scaleX = zoom
                        scaleY = zoom
                        alpha =
                            if (isHeldPage && !animationsDisabled) breathingAlpha else 1f
                    },
            ) {
                Text(
                    text = paragraph.text,
                    style =
                        TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontSize = 27.sp,
                            lineHeight = 38.sp,
                        ),
                    textAlign = TextAlign.Start,
                    // Chain order matters for rect alignment:
                    // TextLayoutResult coordinates are relative to the Text's own
                    // layout box (inside any external padding). Padding must be
                    // OUTSIDE (before) graphicsLayer/drawWithContent so the draw
                    // node's bounds coincide with the text layout box and
                    // drawContent() draws glyphs at exactly the coordinates the
                    // layout describes; if padding were inside drawWithContent,
                    // rects drawn at layout-relative coords would be shifted by
                    // the padding amount. graphicsLayer(Offscreen) sits on the
                    // same element as drawWithContent so the over-text wash
                    // composites predictably. combinedClickable stays outermost
                    // so the tap area includes the padding (Phase 1 placement;
                    // pointer handling is unaffected by draw order).
                    modifier =
                        Modifier
                            .combinedClickable(
                                onClick = { onLineClicked(activeLine) },
                                onLongClick = { onLinePressed(activeLine) },
                            )
                            .padding(horizontal = 32.dp)
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                val layout = textLayoutResult
                                if (layout == null) {
                                    drawContent()
                                } else {
                                    // ONLY place playbackPosition() is called for
                                    // the sweep: a draw-phase read, so per-frame
                                    // changes invalidate draw only, never
                                    // recomposition. (The snapshotFlow above is
                                    // the Phase 1 active-index derivation.)
                                    val nowMs = playbackPosition()
                                    val progressChar =
                                        sweepProgressChar(
                                            line = activeLine,
                                            activeStart = paragraph.activeStart,
                                            activeEnd = paragraph.activeEnd,
                                            nowMs = nowMs,
                                        )
                                    val rects =
                                        computeHighlightRects(
                                            layout = layout,
                                            activeStart = paragraph.activeStart,
                                            activeEnd = paragraph.activeEnd,
                                            progressChar = progressChar,
                                            outerBleedX = 2.dp.toPx(),
                                            outerBleedY = 1.5.dp.toPx(),
                                            cornerRadiusPx = 6.dp.toPx(),
                                            textLength = paragraph.text.length,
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
                                }
                            },
                    onTextLayout = { textLayoutResult = it },
                )
            }
        }

        // Top/bottom page-edge shadow. Plain Box with no clickable/pointer
        // input, so taps pass through to the text underneath.
        Box(modifier = Modifier.fillMaxSize().background(edgeBrush))
    }
}

/**
 * One built paragraph for the page.
 *
 * [activeStart] / [activeEnd] are character offsets of the active lyric text
 * inside [text]; the Phase 2 highlighter sweep maps this range through the
 * captured [TextLayoutResult] to draw the marker stroke. [lineIndex] is the
 * retained (non-blank) line index actually shown.
 */
private data class BookParagraph(
    val text: AnnotatedString,
    val activeStart: Int,
    val activeEnd: Int,
    val lineIndex: Int,
    val line: ISyncedLine?,
)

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
 * Original prose passages the active lyric line is woven into. Each pair is
 * (prefix, suffix); the lyric is inserted between them mid-sentence, so the
 * prefix leads into the lyric and the suffix continues naturally from it.
 * Prefix/suffix exclude the surrounding spaces — joining is handled by
 * [buildBookParagraph].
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
 * Sweep progress as a Float character offset within the paragraph text,
 * clamped to [[activeStart], [activeEnd]].
 *
 * Karaoke lines sweep syllable-by-syllable (fractional progress inside the
 * sounding syllable); the syllable char total is scaled onto the displayed
 * active length, which guards against `lineText().trim()` differences
 * between the syllable join and the displayed active text. Other lines sweep
 * over the whole line span with a subtle smoothstep easing. When [nowMs] is
 * in an instrumental gap after a retained line this naturally returns
 * [activeEnd] (fully highlighted) — correct.
 */
private fun sweepProgressChar(
    line: ISyncedLine,
    activeStart: Int,
    activeEnd: Int,
    nowMs: Int,
): Float {
    val activeLength = (activeEnd - activeStart).coerceAtLeast(0)
    if (activeLength == 0) return activeStart.toFloat()

    if (line is KaraokeLine && line.syllables.isNotEmpty()) {
        val total = line.syllables.sumOf { it.content.length }
        if (total > 0) {
            var charOffset = 0f
            for (syllable in line.syllables) {
                val len = syllable.content.length.toFloat()
                if (nowMs < syllable.start) {
                    return activeStart + (charOffset / total * activeLength)
                }
                if (nowMs < syllable.end) {
                    val frac =
                        ((nowMs - syllable.start).toFloat() /
                            (syllable.end - syllable.start).coerceAtLeast(1))
                            .coerceIn(0f, 1f)
                    return activeStart + ((charOffset + frac * len) / total * activeLength)
                }
                charOffset += len
            }
            return activeEnd.toFloat()
        }
        // total == 0 (all syllables empty): fall through to line-level sweep.
    }

    val frac =
        ((nowMs - line.start).toFloat() / (line.end - line.start).coerceAtLeast(1))
            .coerceIn(0f, 1f)
    val eased = frac * frac * (3f - 2f * frac)
    return activeStart + eased * activeLength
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
 * Intersects the swept range [[activeStart], [progressChar]] with every
 * visual line of [layout] and returns an outer-bleed/core rect pair per
 * intersected line. Bleeds and [cornerRadiusPx] are already in px (converted
 * from dp inside DrawScope by the caller). Corner radii are coerced to
 * height/2 to avoid exceptions on tiny heights.
 */
private fun computeHighlightRects(
    layout: TextLayoutResult,
    activeStart: Int,
    activeEnd: Int,
    progressChar: Float,
    outerBleedX: Float,
    outerBleedY: Float,
    cornerRadiusPx: Float,
    textLength: Int,
): List<BookHighlightRect> {
    if (textLength <= 0) return emptyList()
    val maxOffset = textLength - 1
    val rects = mutableListOf<BookHighlightRect>()
    for (line in 0 until layout.lineCount) {
        val lineStart = layout.getLineStart(line)
        val lineEnd = layout.getLineEnd(line)
        val intersectStart = maxOf(lineStart, activeStart)
        val intersectEnd = minOf(lineEnd, activeEnd)
        if (intersectStart >= intersectEnd) continue
        if (progressChar <= intersectStart) continue

        val xLeft = layout.getBoundingBox(intersectStart.coerceIn(0, maxOffset)).left
        val xRightFull = layout.getBoundingBox((intersectEnd - 1).coerceIn(0, maxOffset)).right
        val xProgress =
            if (progressChar >= intersectEnd) {
                xRightFull
            } else {
                val idx = progressChar.toInt().coerceIn(intersectStart, intersectEnd - 1)
                val bb = layout.getBoundingBox(idx.coerceIn(0, maxOffset))
                bb.left + (progressChar - idx) * bb.width.coerceAtLeast(0f)
            }
        val sweepWidth = (xProgress - xLeft).coerceAtLeast(0f)
        val yTop = layout.getLineTop(line)
        val yBottom = layout.getLineBottom(line)
        val lineHeight = (yBottom - yTop).coerceAtLeast(0f)

        // Core is the outer rect inset by half the bleed on every side.
        val outerTopLeft = Offset(xLeft - outerBleedX, yTop - outerBleedY)
        val outerSize = Size(sweepWidth + 2f * outerBleedX, lineHeight + 2f * outerBleedY)
        val coreTopLeft = Offset(xLeft - outerBleedX / 2f, yTop - outerBleedY / 2f)
        val coreSize = Size(sweepWidth + outerBleedX, lineHeight + outerBleedY)
        rects +=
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
    return rects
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

private fun buildBookParagraph(
    lines: List<ISyncedLine>,
    rawIndex: Int,
): BookParagraph {
    val lineIndex = retainedLineIndex(lines, rawIndex)
    val line = lines.getOrNull(lineIndex)
    val activeText = line?.lineText()?.trim().orEmpty()
    val (prefix, suffix) = BookPassages[lineIndex.mod(BookPassages.size)]

    val proseStyle =
        SpanStyle(
            fontFamily = FontFamily.Serif,
            fontSize = 27.sp,
            color = BookProseColor,
        )
    val activeStyle =
        SpanStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Black,
            fontSize = 27.sp,
            color = BookActiveColor,
            letterSpacing = (-0.5).sp,
        )

    var activeStart = 0
    var activeEnd = 0
    val text =
        buildAnnotatedString {
            withStyle(proseStyle) { append(prefix) }
            append(" ")
            activeStart = length
            withStyle(activeStyle) { append(activeText) }
            activeEnd = length
            append(" ")
            withStyle(proseStyle) { append(suffix) }
        }

    return BookParagraph(
        text = text,
        activeStart = activeStart,
        activeEnd = activeEnd,
        lineIndex = lineIndex,
        line = line,
    )
}
