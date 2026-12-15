/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.lyrics.LyricsEntry
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * 3D Z-Axis Tunnel lyrics mode (slot-based continuous depth).
 *
 * Depth model: a pure, stateless [continuousTunnelIndex] maps the upstream
 * clock to a continuous float index. A word's slot is
 * `word.index - continuousIndex` (0 = focal/crisp, positive = upcoming in
 * the tunnel, negative = exiting past the camera), and every per-frame
 * value (scale, alpha, translation, blur) is a pure function of that slot
 * computed inside the per-word `graphicsLayer {}` lambda. There is
 * deliberately no local `withFrameNanos` loop, spring, or inertia state in
 * this file: a seek therefore snaps instantly (the pure function re-derives
 * from the new clock on the next layer invalidation) and pause freezes the
 * upstream clock, hence freezes every layer value.
 *
 * Clock decision (verified, not assumed): the frame clock is owned upstream
 * by `LyricsTimingCoordinator`; its `playbackPositionMs` snapshot state is
 * rewritten each frame and [playbackPosition] reads it, so reading it inside
 * a `graphicsLayer {}` lambda (or the starfield Canvas draw scope) registers
 * a layer/draw-phase observation only — per-frame writes invalidate the
 * layer at 60/120 fps, never recomposition. Composition here runs only when
 * the coarse anchor (see [tunnelAnchorIndex]) or the coarse breathing-dot
 * state changes, via `snapshotFlow` + `distinctUntilChangedBy`; that rebuilds
 * at most the 5-word window (prev + anchor..anchor+4) and the coarse text
 * colour. All per-frame physics lives in the layer lambdas, whose only
 * snapshot-state read is [playbackPosition] (captured vals are plain).
 *
 * Dwell + handoff: inside word i the continuous index holds at `i.index`
 * for the first 65% of the word (crisp at the focal point), then smoothstep-
 * hands off to the next word, completing exactly at the next word's start —
 * so word i goes slot 0 -> -1 while word i+1 goes 1 -> 0 seamlessly. During
 * instrumental gaps the same transition runs across the gap tail so the next
 * word arrives focal exactly at its start; a finished word that would linger
 * focal through a long gap is instead pushed out by the in-layer gap-dim
 * factor (alpha scaled toward 0.15 far outside the word's own window).
 * Long gaps / before-first (within 800 ms) / after-last are covered by the
 * anchor window, so the starfield never empties the tunnel.
 *
 * Geometry: vanishing point (50% x, 32% y), focal point (50% x, 52% y).
 * Upcoming: `z = 1 + slot * 1.45`, `scale = 1 / z` (slot 0 -> 1.0), alpha
 * fog piecewise-linear down to 0 at slot 3.6, rising toward the vanishing
 * point with a per-word horizontal stagger. Exiting: scale/offset/alpha are
 * powered curves of `exitP = -slot / 0.65`, driving the word past the camera
 * and down while an AGSL radial zoom blur (API 33+, [TunnelZoomBlurShaderHolder])
 * ramps with `exitP^1.3 * 1.2` (Compose `BlurEffect` fallback on API 31..32,
 * no effect below API 31). The radial-warp starfield is always the first
 * child of the root box and follows the same vanishing point; it freezes
 * while paused because its clock is read in the draw phase, and renders
 * statically when [LocalAnimationsDisabled] is set. During long gaps a subtle
 * breathing dot pulses at the vanishing point.
 *
 * Text: one line per word (`maxLines = 1`, `softWrap = false`,
 * `overflow = Visible`), surrounded by first-strong-isolate / pop-directional
 * isolates (U+2068/U+2069) so Arabic RTL words render correctly in an LTR
 * tunnel, adaptive font size via [tunnelWordFontSizeSp], and
 * `letterSpacing = 0` for Arabic-script text (non-zero tracking breaks cursive
 * joining). Host contrast and gestures are unchanged: the root
 * `combinedClickable` stays outermost (tap/long-press resolve the active line
 * from the clock at press time via [indexOfActiveWord]), and the starfield
 * Canvas carries no pointer input.
 *
 * Unit note (verified against existing consumers): [ISyncedLine.start] /
 * [ISyncedLine.end] and `KaraokeSyllable.start` / `end` are **Int
 * milliseconds**; `WordTimestamp.startTime` / `endTime` in the [LyricsEntry]
 * overload are **Double seconds** and are converted with
 * `(sec * 1000.0).roundToLong()` below.
*/
@Composable
internal fun ZAxisTunnelLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    val timedWords = remember(lines) { buildTimedWordsFromLines(lines) }

    var anchorIndex by remember(timedWords) { mutableIntStateOf(0) }
    var nowMsSnapshot by remember(timedWords) { mutableLongStateOf(-1L) }

    // Coarse anchor tracking: recompose only when the anchor (first word
    // with endMs > pos) or the coarse breathing-dot state flips — both are
    // word-boundary events, never per-frame ticks. Per-frame smoothness
    // comes from the graphicsLayer reads below. nowMsSnapshot is the coarse
    // position captured at that same boundary moment and is used ONLY to
    // build the window / dot state — it is deliberately not read per frame.
    // Distinct also keys on the dot state so the dot turns off promptly when
    // the next word enters its 800 ms approach window (still coarse: at
    // most ~2 recompositions per word, not per frame).
    LaunchedEffect(timedWords) {
        snapshotFlow { playbackPosition() }
            .map { pos ->
                val posMs = pos.toLong()
                val anchor = tunnelAnchorIndex(timedWords, posMs)
                Triple(posMs, anchor, tunnelShowBreathingDot(timedWords, anchor, posMs))
            }
            .distinctUntilChangedBy { it.second to it.third }
            .collect { (posMs, anchor, _) ->
                nowMsSnapshot = posMs
                anchorIndex = anchor
            }
    }

    val animationsDisabled = LocalAnimationsDisabled.current
    // Deterministic starfield seeds (Random(42)); computed once, stable
    // across word changes. See the KDoc above.
    val starParticles = remember { buildTunnelStarParticles() }
    val showBreathingDot = tunnelShowBreathingDot(timedWords, anchorIndex, nowMsSnapshot)
    // AGSL zoom-blur holder (API 33+ only; mirrors BookPaperShaderHolder).
    // Instantiated only under the SDK check; below API 33 (or on AGSL
    // compile failure) it stays null and the exiting word falls back to
    // BlurEffect / no effect. RuntimeShader is never referenced outside
    // TunnelZoomBlurShaderHolder below.
    val zoomBlurHolder =
        remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { TunnelZoomBlurShaderHolder() }.getOrNull()
            } else {
                null
            }
        }

    // Render window, rebuilt only on anchor change: positions
    // anchor-1..anchor+4 (prev exiting word + focal-approaching word + 4
    // upcoming), ordered back-to-front — descending anchor+4..anchor, then
    // anchor-1 LAST (closest to the viewer, draws over everything). Anchoring
    // on "first word with endMs > pos" (not "active word") keeps the window
    // non-empty during gaps / before-first / after-last. Each entry carries
    // its list position for the coarse colour below.
    val renderWords =
        remember(timedWords, anchorIndex) {
            val staged = mutableListOf<Pair<Int, TimedWord>>()
            for (position in anchorIndex + 4 downTo anchorIndex) {
                timedWords.getOrNull(position)?.let { staged += position to it }
            }
            timedWords.getOrNull(anchorIndex - 1)?.let { staged += (anchorIndex - 1) to it }
            staged
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(TunnelBackgroundColor)
                .combinedClickable(
                    // Resolve the active line from the clock at press time
                    // (not from a composition-captured index), so taps are
                    // correct in gaps and after seeks within a word.
                    onClick = {
                        val active = indexOfActiveWord(timedWords, playbackPosition())
                        timedWords
                            .getOrNull(active)
                            ?.let { word -> lines.getOrNull(word.lineIndex) }
                            ?.let { onLineClicked(it) }
                    },
                    onLongClick = {
                        val active = indexOfActiveWord(timedWords, playbackPosition())
                        timedWords
                            .getOrNull(active)
                            ?.let { word -> lines.getOrNull(word.lineIndex) }
                            ?.let { onLinePressed(it) }
                    },
                ),
    ) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val densityPx = density.density
        val focalX = maxWidthPx * 0.50f
        val vanishingPointX = focalX
        val vanishingPointY = maxHeightPx * 0.32f
        val focalY = maxHeightPx * 0.52f
        // Captured once (plain floats) so the layer lambda below never
        // needs a Density receiver; reading captured vals is free.
        val approachSidePx = with(density) { 48.dp.toPx() }
        val approachRisePx = with(density) { 95.dp.toPx() }
        val exitDownPx = with(density) { 140.dp.toPx() }
        val exitSidePx = with(density) { 60.dp.toPx() }
        val farBlurMaxPx = with(density) { 6.dp.toPx() }
        val cameraDistancePx = 16f * densityPx
        val containerWidthDp = maxWidth.value

        // Radial-warp starfield: always the first child (behind every word,
        // and the ONLY content during intro/instrumental gaps). Canvas has
        // no pointer input, so the root combinedClickable still receives
        // all gestures. playbackPosition() is read INSIDE the draw scope:
        // a draw-phase snapshot read (Book pattern), so per-frame clock
        // writes invalidate this draw only — never recomposition. Pause
        // freezes the upstream clock, hence freezes the starfield.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val nowMs = playbackPosition().toLong().coerceAtLeast(0L)
            val tSec = if (animationsDisabled) 0f else nowMs / 1000f
            val vpX = size.width * 0.50f
            val vpY = size.height * 0.32f
            val maxRadius = hypot(size.width * 0.50f, size.height * 0.68f) * 1.05f
            val strokeWidthPx = 1.5.dp.toPx()
            starParticles.forEach { particle ->
                val progress =
                    (particle.offset + tSec * particle.ratePerSec) % 1f
                val fadeIn = (progress / 0.12f).coerceIn(0f, 1f)
                val fadeOut = ((1f - progress) / 0.25f).coerceIn(0f, 1f)
                val alpha = particle.alpha * fadeIn * fadeOut
                if (alpha <= 0.004f) return@forEach
                val radius = progress * maxRadius
                val headX = vpX + particle.dirX * radius
                val headY = vpY + particle.dirY * radius
                val streakPx =
                    ((6f + 34f * progress) * particle.lengthScale).dp.toPx()
                if (streakPx < 1f) return@forEach
                drawLine(
                    color = Color.White.copy(alpha = alpha),
                    start =
                        Offset(headX - particle.dirX * streakPx, headY - particle.dirY * streakPx),
                    end = Offset(headX, headY),
                    strokeWidth = strokeWidthPx,
                    cap = StrokeCap.Round,
                )
            }
            if (showBreathingDot) {
                // Long instrumental / intro / after-last only (composition-
                // known coarse state): a faint steady/pulsing dot at the
                // vanishing point. Alpha is tied to the same draw-phase
                // clock (sin), so it also freezes while paused; disabled
                // animations -> steady.
                val dotAlpha =
                    if (animationsDisabled) {
                        0.20f
                    } else {
                        0.20f + 0.15f * sin(tSec * 2.094f)
                    }
                drawCircle(
                    color = Color.White.copy(alpha = dotAlpha.coerceIn(0f, 0.35f)),
                    radius = 3.dp.toPx(),
                    center = Offset(vpX, vpY),
                )
            }
        }

        renderWords.forEach { (position, word) ->
            val offsetFromAnchor = position - anchorIndex
            // Coarse composition colour only (see KDoc): focal word and the
            // exiting previous word are crisp white; upcoming words step
            // down muted -> darker by anchor distance. Per-frame fade is
            // the layer alpha, not a colour change.
            val color =
                when {
                    offsetFromAnchor <= 0 -> Color.White
                    offsetFromAnchor == 1 -> TunnelUpcomingColor
                    offsetFromAnchor == 2 ->
                        lerpTunnelColor(TunnelFarUpcomingColor, TunnelUpcomingColor, 0.5f)
                    else -> TunnelFarUpcomingColor
                }
            // Normalised per-word stagger sign (-1..1) from the deterministic
            // cycle; applied scaled by slot inside the layer lambda.
            val staggerSign =
                (TunnelStaggerCycle[word.index.mod(TunnelStaggerCycle.size)] / 0.18f)
                    .coerceIn(-1f, 1f)
            val fontSizeSp = tunnelWordFontSizeSp(word.text.length, containerWidthDp)
            // Non-zero letter tracking breaks Arabic cursive joining.
            val letterSpacing = if (containsArabicScript(word.text)) 0.sp else (-1.25).sp
            // Plain captured values for the layer lambda; the only
            // snapshot-state read inside it is playbackPosition(). The FULL
            // timedWords list is captured so the lambda can derive the
            // continuous index (hence this word's slot) from the clock.
            val wordIndex = word.index
            val startMs = word.startMs
            val endMs = word.endMs

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    // First-strong-isolate / pop-directional-isolate so an
                    // RTL (Arabic) word gets correct bidi embedding inside
                    // the otherwise-LTR tunnel layout.
                    text = "\u2068${word.text}\u2069",
                    style =
                        TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Black,
                            fontSize = fontSizeSp.sp,
                            letterSpacing = letterSpacing,
                            color = color,
                            textAlign = TextAlign.Center,
                        ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    modifier =
                        Modifier.graphicsLayer {
                            // THE per-frame read: upstream snapshot clock
                            // (see KDoc). Invalidates this layer only — no
                            // recomposition per frame.
                            val nowMs = playbackPosition().toLong().coerceAtLeast(0L)
                            val contIdx = continuousTunnelIndex(nowMs, timedWords)
                            val slot = wordIndex.toFloat() - contIdx

                            if (slot < -0.75f || slot > 3.8f) {
                                // Culled: reset every transform so no stale
                                // state survives, and skip renderEffect work.
                                translationX = 0f
                                translationY = 0f
                                scaleX = 1f
                                scaleY = 1f
                                this.alpha = 0f
                                cameraDistance = cameraDistancePx
                                renderEffect = null
                            } else {
                                var targetCenterX = focalX
                                var targetCenterY = focalY
                                var layerScale = 1f
                                var layerAlpha = 1f
                                var exitBlurStrength = 0f
                                var farBlurRadiusPx = 0f

                                if (slot >= 0f) {
                                    // UPCOMING: reciprocal-depth approach.
                                    // s=0 -> z=1 (scale 1.0, focal); the
                                    // focal band s in 0..0.15 stays alpha 1
                                    // and near-scale (0.82 at s=0.15), so
                                    // there is no pop at handoff.
                                    val z = 1f + slot * 1.45f
                                    layerScale = (1f / z).coerceIn(0.18f, 1f)
                                    layerAlpha = tunnelUpcomingAlpha(slot)
                                    targetCenterY =
                                        focalY - slot.pow(0.85f) * approachRisePx
                                    targetCenterX =
                                        focalX + staggerSign * slot * approachSidePx
                                    // Distance blur only for far words
                                    // (at most ~2 such layers in the window);
                                    // plain BlurEffect, AGSL is exit-only.
                                    if (slot >= 1.8f) {
                                        farBlurRadiusPx =
                                            (slot * 1.1f * densityPx).coerceAtMost(farBlurMaxPx)
                                    }
                                } else {
                                    // EXITING: fly past the camera.
                                    val exitP = (-slot / 0.65f).coerceIn(0f, 1f)
                                    layerScale = 1f + exitP.pow(1.6f) * 2.6f
                                    targetCenterY =
                                        focalY + exitP.pow(1.4f) * exitDownPx
                                    targetCenterX =
                                        focalX + staggerSign * exitP * exitSidePx
                                    // Alpha holds at 1 through the focal band
                                    // tail (slot >= -0.10) per spec, then
                                    // fades on a remapped exitP so alpha
                                    // reaches 0 at slot -0.65 while scale /
                                    // translation above keep the spec exitP
                                    // (gentle at small exitP: ~1.13x scale,
                                    // ~10dp drift at slot -0.10 — mild).
                                    layerAlpha =
                                        if (slot >= -0.10f) {
                                            1f
                                        } else {
                                            val remapped =
                                                ((-slot - 0.10f) / 0.55f).coerceIn(0f, 1f)
                                            (1f - remapped.pow(0.75f)).coerceIn(0f, 1f)
                                        }
                                    if (exitP > 0.02f) {
                                        exitBlurStrength = exitP.pow(1.3f) * 1.2f
                                    }
                                }

                                // GAP DIM: a word far outside its own
                                // [startMs-800ms, endMs+300ms] window is
                                // dimmed toward 0.15x, so a finished word
                                // never sits focal through a long
                                // instrumental (and a far-future word does
                                // not glow early). Applies on top of the
                                // slot alpha in both branches.
                                val distOutsideMs =
                                    maxOf(
                                        nowMs - endMs - 300L,
                                        startMs - 800L - nowMs,
                                        0L,
                                    )
                                if (distOutsideMs > 0L) {
                                    val dimFactor =
                                        1f -
                                            (distOutsideMs.toFloat() / 1200f)
                                                .coerceIn(0f, 1f) * 0.85f
                                    layerAlpha *= dimFactor
                                }

                                // Alignment.Center puts the text centre at
                                // the box centre; translate from there to
                                // the tunnel target centre, in px.
                                translationX = targetCenterX - maxWidthPx / 2f
                                translationY = targetCenterY - maxHeightPx / 2f
                                scaleX = layerScale
                                scaleY = layerScale
                                this.alpha = layerAlpha.coerceIn(0f, 1f)
                                cameraDistance = cameraDistancePx
                                // Exiting word: fresh AGSL effect per frame
                                // via the shared holder (uniforms set before
                                // creation, Book pattern), BlurEffect fallback
                                // on API 31..32 / holder failure. Far upcoming
                                // words: plain BlurEffect only. Otherwise
                                // null. Shader centre/resolution are in this
                                // Text layer's local coords: the layer's
                                // untranslated top-left in parent space is
                                // (maxWidthPx/2 - size.width/2, ...), and
                                // translation shifts the rendering, so the
                                // screen vanishing point maps to local
                                // (vanishingPoint - topLeft - translation).
                                renderEffect =
                                    when {
                                        exitBlurStrength > 0.001f ->
                                            tunnelExitRenderEffect(
                                                holder = zoomBlurHolder,
                                                strength = exitBlurStrength,
                                                localCenterX =
                                                    vanishingPointX -
                                                        (maxWidthPx / 2f - size.width / 2f) -
                                                        translationX,
                                                localCenterY =
                                                    vanishingPointY -
                                                        (maxHeightPx / 2f - size.height / 2f) -
                                                        translationY,
                                                layerWidth = size.width.toFloat(),
                                                layerHeight = size.height.toFloat(),
                                            )
                                        farBlurRadiusPx >= 0.5f ->
                                            tunnelFarBlurEffect(farBlurRadiusPx)
                                        else -> null
                                    }
                            }
                        },
                )
            }
        }
    }
}

/**
 * One tunnel word. [startMs] / [endMs] are Int-ms-compatible millisecond
 * timestamps (matching the Int-ms `playbackPosition()` clock). [index] is
 * sequential across the whole song; [lineIndex] is the index into the
 * source lines/entries list actually used for tap handling (extra field
 * beyond the minimal text/start/end/index, kept for reliable line lookup).
 */
internal data class TimedWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val index: Int,
    val lineIndex: Int,
)

/**
 * Core spec builder: map [LyricsEntry] words to [TimedWord]s.
 *
 * Word-level path: `WordTimestamp.startTime` / `endTime` are seconds
 * (Double) and convert `(sec * 1000.0).roundToLong()` to ms. Background
 * words are dropped when main (non-background) words exist, mirroring
 * `LyricsModelParser` main/background separation.
 *
 * Line-level fallback: split [LyricsEntry.text] on whitespace (attached
 * punctuation stays with its token) and distribute the line duration
 * proportionally by `(word.length.coerceAtLeast(2) + 1)` weights.
 *
 * This overload is the shared core logic (fallback split + end capping are
 * reused by the [ISyncedLine] builder below via [splitLineWordsProportionally]
 * and [capTimedWordEnds]) and is kept as the canonical `LyricsEntry`
 * mapping from the spec; the composable itself consumes [ISyncedLine]s
 * because `LyricsDisplayView` only passes `syncedLyrics.lines`, so this
 * overload currently has no composable caller. It is `internal` (not
 * private) so it stays available/testable without dead-private warnings.
 */
internal fun buildTimedWordsFromEntries(entries: List<LyricsEntry>): List<TimedWord> {
    val words = mutableListOf<TimedWord>()
    var nextIndex = 0

    entries.forEachIndexed { lineIndex, entry ->
        if (entry.time < 0L || entry.isInstrumental) return@forEachIndexed
        if (entry.text.isBlank() && entry.words.isNullOrEmpty()) return@forEachIndexed

        val wordTimestamps = entry.words.orEmpty()
        val mainWords =
            wordTimestamps.filter { !it.isBackground && it.text.isNotBlank() }
        val effectiveWords =
            if (mainWords.isNotEmpty()) {
                mainWords
            } else {
                wordTimestamps.filter { it.text.isNotBlank() }
            }

        if (effectiveWords.isNotEmpty()) {
            effectiveWords.forEach { word ->
                val text = word.text.trim()
                if (text.isEmpty()) return@forEach
                words +=
                    TimedWord(
                        text = text,
                        startMs = (word.startTime * 1000.0).roundToLong().coerceAtLeast(0L),
                        endMs = (word.endTime * 1000.0).roundToLong().coerceAtLeast(0L),
                        index = nextIndex++,
                        lineIndex = lineIndex,
                    )
            }
        } else {
            val text = entry.text.trim()
            if (text.isEmpty()) return@forEachIndexed
            val startMs = entry.time
            val nextStart = entries.getOrNull(lineIndex + 1)?.time?.takeIf { it > startMs }
            val maxSing = (text.length * 120L).coerceIn(800L, 8000L)
            val estimatedEnd =
                if (nextStart != null) {
                    minOf(nextStart - 80L, startMs + maxSing)
                } else {
                    startMs + maxSing
                }
            val lineEnd =
                if (entry.durationMs > 0L) {
                    startMs + entry.durationMs
                } else {
                    estimatedEnd
                }.coerceAtLeast(startMs + 300L)
            val split =
                splitLineWordsProportionally(
                    text = text,
                    startMs = startMs,
                    endMs = lineEnd,
                    lineIndex = lineIndex,
                    startingIndex = nextIndex,
                )
            words += split
            nextIndex += split.size
        }
    }

    return words.sortedBy { it.startMs }.let { sorted ->
        capTimedWordEnds(sorted.mapIndexed { i, word -> word.copy(index = i) })
    }
}

/**
 * Primary builder used by the composable, from synced lines.
 *
 * Karaoke path: `KaraokeLine` syllables map directly — `syllable.start` /
 * `syllable.end` are already Int milliseconds (no conversion), verified via
 * `LyricsModelParser.toKaraokeSyllables` + `BookHighlightLyricsView`'s
 * `sweepProgressChar`. Blank/whitespace-only syllables (separator units)
 * are skipped. Standalone accompaniment (background-vocal) lines are
 * skipped so parallel background vocals do not interleave into the tunnel
 * timeline; upstream already separates background words out of the main
 * syllables (`LyricsModelParser` main/`isBackground` split).
 *
 * Fallback path (plain `SyncedLine` / non-karaoke): [lineText] split on
 * whitespace, proportionally timed (see [splitLineWordsProportionally]).
 * [ISyncedLine.end] exists (Int ms, used by Book view) and is honoured when
 * valid; otherwise the `LrcParser.estimateWordTimings` estimate is used
 * (next line start, or `text.length * 120` coerced to 800..8000 ms).
 */
internal fun buildTimedWordsFromLines(lines: List<ISyncedLine>): List<TimedWord> {
    val words = mutableListOf<TimedWord>()
    var nextIndex = 0

    lines.forEachIndexed { lineIndex, line ->
        if (line is KaraokeLine.AccompanimentKaraokeLine) return@forEachIndexed

        if (line is KaraokeLine && line.syllables.isNotEmpty()) {
            line.syllables.forEach { syllable ->
                val text = syllable.content.trim()
                if (text.isEmpty()) return@forEach
                words +=
                    TimedWord(
                        text = text,
                        startMs = syllable.start.toLong().coerceAtLeast(0L),
                        endMs = syllable.end.toLong().coerceAtLeast(0L),
                        index = nextIndex++,
                        lineIndex = lineIndex,
                    )
            }
        } else {
            val text = line.lineText().trim()
            if (text.isEmpty()) return@forEachIndexed
            val startMs = line.start.toLong().coerceAtLeast(0L)
            val nextStart =
                lines.getOrNull(lineIndex + 1)?.start?.toLong()?.takeIf { it > startMs }
            val maxSing = (text.length * 120L).coerceIn(800L, 8000L)
            val estimatedEnd =
                if (nextStart != null) {
                    minOf(nextStart - 80L, startMs + maxSing)
                } else {
                    startMs + maxSing
                }.coerceAtLeast(startMs + 300L)
            val byEnd = line.end.toLong().takeIf { it > startMs }
            val lineEnd =
                if (byEnd != null) {
                    minOf(byEnd, estimatedEnd.coerceAtLeast(startMs + 300L))
                } else {
                    estimatedEnd
                }.coerceAtLeast(startMs + 300L)
            val split =
                splitLineWordsProportionally(
                    text = text,
                    startMs = startMs,
                    endMs = lineEnd,
                    lineIndex = lineIndex,
                    startingIndex = nextIndex,
                )
            words += split
            nextIndex += split.size
        }
    }

    return words.sortedBy { it.startMs }.let { sorted ->
        // Re-sequence index after sorting so index order matches time order.
        capTimedWordEnds(sorted.mapIndexed { i, word -> word.copy(index = i) })
    }
}

/**
 * Split [text] on whitespace (attached punctuation such as `"me,"` /
 * `"you're"` stays in its token) and distribute `[startMs, endMs)`
 * proportionally by `(word.length.coerceAtLeast(2) + 1)` weights.
 */
private fun splitLineWordsProportionally(
    text: String,
    startMs: Long,
    endMs: Long,
    lineIndex: Int,
    startingIndex: Int,
): List<TimedWord> {
    val tokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()

    val weights = tokens.map { (it.length.coerceAtLeast(2) + 1).toFloat() }
    val totalWeight = weights.sum().coerceAtLeast(1f)
    val durationMs = (endMs - startMs).coerceAtLeast(tokens.size.toLong())

    var cumulativeWeight = 0f
    return tokens.mapIndexed { tokenIndex, token ->
        val tokenStart =
            startMs + (durationMs.toFloat() * cumulativeWeight / totalWeight).roundToLong()
        cumulativeWeight += weights[tokenIndex]
        val tokenEnd =
            if (tokenIndex == tokens.lastIndex) {
                endMs
            } else {
                startMs +
                    (durationMs.toFloat() * cumulativeWeight / totalWeight).roundToLong()
            }
        TimedWord(
            text = token,
            startMs = tokenStart,
            endMs = tokenEnd,
            index = startingIndex + tokenIndex,
            lineIndex = lineIndex,
        )
    }
}

/**
 * Cap every word's effective duration at 1600 ms and at the next word's
 * start (in list order, which builders keep time-sorted), keeping
 * `endMs > startMs`. When no next word constrains it, the end is at least
 * ~120 ms after the start.
 */
private fun capTimedWordEnds(words: List<TimedWord>): List<TimedWord> {
    if (words.isEmpty()) return words
    return words.mapIndexed { index, word ->
        val nextStartMs = words.getOrNull(index + 1)?.startMs
        var endMs = minOf(word.endMs, word.startMs + 1600L)
        if (nextStartMs != null && nextStartMs > word.startMs) {
            endMs = minOf(endMs, nextStartMs)
        }
        endMs =
            if (nextStartMs == null) {
                endMs.coerceAtLeast(word.startMs + 120L)
            } else {
                endMs.coerceAtLeast(word.startMs + 1L)
            }
        if (endMs == word.endMs) word else word.copy(endMs = endMs)
    }
}

/** Last word whose `[startMs, endMs)` contains [posMs], or -1 (before first / in a gap). */
private fun indexOfActiveWord(
    words: List<TimedWord>,
    posMs: Int,
): Int {
    val pos = posMs.toLong()
    for (index in words.indices) {
        val word = words[index]
        if (pos < word.startMs) return -1
        if (pos < word.endMs) return index
    }
    return -1
}

/**
 * Continuous tunnel index at [nowMs]: a pure, stateless function of the
 * clock and the word list (no inertia/spring/state), so a seek snaps
 * instantly and pause freezes it with the upstream clock.
 *
 * Dwell + handoff shape: inside word i the index holds at `i.index` for the
 * first 65% of the word — the word sits crisply at the focal point (slot 0)
 * while it is sung — then smoothstep-hands off toward the next word,
 * completing exactly at the next word's `startMs` (word i: slot 0 -> -1,
 * word i+1: slot 1 -> 0). Before the first word it transitions from
 * `first.index - 1` over `[first.startMs - 800, first.startMs]`; after the
 * last word it rests at `last.index + 1`. In a gap the handoff from the
 * previous word runs across the gap tail (previous word's 65% point ->
 * next start), arriving focal exactly at the next start; long-gap lingering
 * is handled by the in-layer gap-dim, not here. Empty list -> 0.
 *
 * Complexity: linear scan with early break (O(words) worst case, typically
 * O(anchor)). Each visible layer calls this per frame: ~5 layers x up to a
 * few hundred words x 120 fps is a few hundred thousand simple comparisons
 * per second — trivial, and far simpler than a binary search here.
 */
internal fun continuousTunnelIndex(nowMs: Long, words: List<TimedWord>): Float {
    if (words.isEmpty()) return 0f

    // Smoothstep handoff from `from` toward `targetIndex`, starting at 65%
    // of `from`'s duration and completing at `transitionEndMs`.
    fun transitionIndex(
        from: TimedWord,
        targetIndex: Float,
        transitionEndMs: Long,
    ): Float {
        val durationMs = (from.endMs - from.startMs).toFloat()
        if (durationMs <= 0f) {
            // capTimedWordEnds guarantees endMs > startMs; guarded anyway.
            return if (nowMs >= transitionEndMs) targetIndex else from.index.toFloat()
        }
        var transStartMs = from.startMs.toFloat() + 0.65f * durationMs
        var transEndMs = transitionEndMs.toFloat()
        if (transEndMs <= transStartMs) transEndMs = from.endMs.toFloat()
        if (transEndMs <= transStartMs) transEndMs = transStartMs + 1f
        val p =
            ((nowMs.toFloat() - transStartMs) / (transEndMs - transStartMs))
                .coerceIn(0f, 1f)
        return from.index.toFloat() +
            (targetIndex - from.index.toFloat()) * smoothstepFloat(p)
    }

    val first = words.first()
    if (nowMs < first.startMs) {
        val windowStartMs = maxOf(0L, first.startMs - 800L)
        if (nowMs < windowStartMs) return (first.index - 1).toFloat()
        val spanMs = (first.startMs - windowStartMs).toFloat()
        val p =
            if (spanMs <= 0f) {
                1f
            } else {
                ((nowMs - windowStartMs).toFloat() / spanMs).coerceIn(0f, 1f)
            }
        return (first.index - 1).toFloat() + smoothstepFloat(p)
    }

    for (i in words.indices) {
        val word = words[i]
        if (nowMs < word.startMs) {
            // Gap before `word` (i > 0: nowMs >= first.startMs was handled
            // above): hand off from the previous word, arriving focal at
            // this word's start.
            if (i == 0) return (word.index - 1).toFloat()
            return transitionIndex(words[i - 1], word.index.toFloat(), word.startMs)
        }
        if (nowMs <= word.endMs) {
            // Inside `word`: dwell at its index, then hand off. The last
            // word transitions to last.index + 1 over its final 35%.
            val next = words.getOrNull(i + 1)
            val targetIndex = (next?.index ?: (word.index + 1)).toFloat()
            return transitionIndex(word, targetIndex, next?.startMs ?: word.endMs)
        }
    }
    // Past the last word's end.
    return (words.last().index + 1).toFloat()
}

/**
 * Coarse composition anchor: list position of the first word with
 * `endMs > posMs` (inside word i -> i; in a gap after i -> i+1; before the
 * first word -> 0; past the end -> `words.size`). Drives the render window
 * and recomposition, unlike [indexOfActiveWord] which is -1 in gaps.
 */
internal fun tunnelAnchorIndex(words: List<TimedWord>, posMs: Long): Int {
    for (index in words.indices) {
        if (words[index].endMs > posMs) return index
    }
    return words.size
}

/**
 * Coarse breathing-dot state: shown only when no word is playing or within
 * 800 ms of starting — empty list, past the last word, or more than 800 ms
 * before the anchor word starts.
 */
internal fun tunnelShowBreathingDot(
    words: List<TimedWord>,
    anchorIndex: Int,
    posMs: Long,
): Boolean {
    if (words.isEmpty() || anchorIndex < 0 || anchorIndex >= words.size) return true
    return posMs < words[anchorIndex].startMs - 800L
}

/**
 * Upcoming-word alpha fog, piecewise-linear in slot through
 * (0.15 -> 1.0), (1.0 -> 0.36), (2.0 -> 0.18), (3.0 -> 0.07), (3.6 -> 0.0).
 * Alpha is 1 for slot <= 0.15 (the focal band), 0 beyond 3.6.
 */
internal fun tunnelUpcomingAlpha(slot: Float): Float =
    when {
        slot <= 0.15f -> 1f
        slot < 1f -> lerpFloat(1f, 0.36f, (slot - 0.15f) / 0.85f)
        slot < 2f -> lerpFloat(0.36f, 0.18f, slot - 1f)
        slot < 3f -> lerpFloat(0.18f, 0.07f, slot - 2f)
        slot < 3.6f -> lerpFloat(0.07f, 0f, (slot - 3f) / 0.6f)
        else -> 0f
    }

/**
 * Adaptive single-word font size (sp) for the tunnel: short words are large
 * (52sp), medium words 42sp, long words shrink smoothly 36sp -> 30sp, with
 * explicit narrow-container caps and an estimated-fit cap
 * (`containerWidthDp / (len * 0.62)`, approximating average glyph advance)
 * so long words do not overflow the screen; never below 24sp (overflow is
 * Visible / no soft-wrap, so a slightly-too-wide word still renders).
 */
internal fun tunnelWordFontSizeSp(wordLength: Int, containerWidthDp: Float): Float {
    val len = wordLength.coerceAtLeast(1)
    var base =
        when {
            len <= 6 -> 52f
            len <= 10 -> 42f
            else -> (36f - (len - 11) * 0.7f).coerceIn(30f, 36f)
        }
    if (containerWidthDp < 360f && len > 12) base = minOf(base, 32f)
    if (containerWidthDp < 320f && len > 16) base = minOf(base, 30f)
    val fitCap =
        if (containerWidthDp > 0f) containerWidthDp / (len * 0.62f) else base
    return minOf(base, fitCap).coerceIn(24f, 52f)
}

/**
 * True if [text] contains any Arabic-script character (Arabic, Arabic
 * Supplement, Arabic Presentation Forms-A/B blocks). Such text must use
 * `letterSpacing = 0` so cursive joining is not broken.
 */
internal fun containsArabicScript(text: String): Boolean =
    text.any { ch ->
        ch in '\u0590'..'\u08FF' || ch in '\uFB50'..'\uFDCF' || ch in '\uFE70'..'\uFEFF'
    }

/**
 * Plain Compose blur for far upcoming words (AGSL is reserved for the
 * exiting word): guarded to API 31+ with `isSupported()`, null below —
 * graceful no-blur, the slot alpha/scale still carry the depth.
 */
private fun tunnelFarBlurEffect(
    radiusPx: Float,
): androidx.compose.ui.graphics.RenderEffect? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return runCatching {
            BlurEffect(
                radiusX = radiusPx,
                radiusY = radiusPx,
                edgeTreatment = TileMode.Clamp,
            )
        }
            .getOrNull()
            ?.takeIf { it.isSupported() }
    }
    return null
}

private fun lerpFloat(
    start: Float,
    stop: Float,
    fraction: Float,
): Float = start + (stop - start) * fraction.coerceIn(0f, 1f)

private fun lerpTunnelColor(
    far: Color,
    near: Color,
    fraction: Float,
): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = lerpFloat(far.red, near.red, f),
        green = lerpFloat(far.green, near.green, f),
        blue = lerpFloat(far.blue, near.blue, f),
        alpha = 1f,
    )
}

/**
 * Smoothstep easing `f*f*(3-2f)`: zero derivative at both ends of the
 * approaching fraction, so distant movement is slow and the word also
 * settles gently into the focal point instead of snapping onto it.
 */
private fun smoothstepFloat(fraction: Float): Float {
    val f = fraction.coerceIn(0f, 1f)
    return f * f * (3f - 2f * f)
}

private val TunnelBackgroundColor = Color(0xFF000000)
private val TunnelUpcomingColor = Color(0xFF9AA3B2)
private val TunnelFarUpcomingColor = Color(0xFF6E7787)

/** Deterministic per-word horizontal stagger, cycled by [TimedWord.index]. */
private val TunnelStaggerCycle = floatArrayOf(-0.18f, 0.14f, 0f, -0.08f, 0.18f)

/**
 * One radial-warp starfield particle. [dirX]/[dirY] is the precomputed unit
 * direction from the vanishing point; [offset] is its 0..1 cycle phase;
 * [ratePerSec] is cycles per second; [lengthScale] multiplies the streak
 * length; [alpha] is the peak alpha (0.10..0.28).
 */
private data class TunnelStarParticle(
    val dirX: Float,
    val dirY: Float,
    val offset: Float,
    val ratePerSec: Float,
    val lengthScale: Float,
    val alpha: Float,
)

/**
 * Deterministic seeds for the starfield (seed 42, remembered by the
 * composable). Speeds map the 0.10..0.28 range to a gentle
 * 0.025..0.043 cycles/sec drift; alphas stay in 0.10..0.28.
 */
private fun buildTunnelStarParticles(): List<TunnelStarParticle> {
    val rng = kotlin.random.Random(42)
    return List(40) {
        val angle = rng.nextFloat() * 6.2831855f
        val speed = 0.10f + rng.nextFloat() * 0.18f
        TunnelStarParticle(
            dirX = cos(angle),
            dirY = sin(angle),
            offset = rng.nextFloat(),
            ratePerSec = 0.015f + speed * 0.10f,
            lengthScale = 0.6f + rng.nextFloat() * 0.9f,
            alpha = 0.10f + rng.nextFloat() * 0.18f,
        )
    }
}

/**
 * 10-tap radial zoom-blur (API 33+ AGSL, mirrors the Book paper shader's
 * declaration style). `center`/`resolution` are in the target layer's local
 * pixel coords. Each tap pulls `content` along the vanishing-point
 * direction by `t * blurStrength * 0.035` (uv), centre-weighted; at
 * `blurStrength = 0` the early return makes it the identity. Alpha is the
 * weighted average (the layer alpha handles the exit fade separately).
 */
private const val TUNNEL_ZOOM_BLUR_SHADER = """
    layout(color) uniform shader content;
    uniform float2 center;
    uniform float blurStrength;
    uniform float2 resolution;

    half4 main(float2 fragCoord) {
        if (blurStrength < 0.001) {
            return content.eval(fragCoord);
        }
        float2 res = max(resolution, float2(1.0));
        float2 dir = fragCoord / res - center / res;
        half4 sum = half4(0.0);
        float total = 0.0;
        for (int i = 0; i < 10; i++) {
            float t = (float(i) / 9.0 - 0.5) * 2.0;
            float weight = 1.0 - 0.55 * abs(t);
            float2 offsetPx = dir * (t * blurStrength * 0.035) * res;
            sum += content.eval(fragCoord + offsetPx) * weight;
            total += weight;
        }
        half4 avg = sum / total;
        return half4(avg.rgb, avg.a);
    }
"""

/**
 * Holds the AGSL zoom-blur shader (mirrors `BookPaperShaderHolder` exactly).
 * Instantiated only under an API 33+ check in [ZAxisTunnelLyricsView];
 * `RuntimeShader` is never referenced outside this guarded class.
 * [createEffect] sets every uniform BEFORE creating the RenderEffect, so
 * each fresh effect carries its uniforms (uniform mutation alone is not
 * reliably picked up by the RenderNode).
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class TunnelZoomBlurShaderHolder {

    private val shader = RuntimeShader(TUNNEL_ZOOM_BLUR_SHADER)

    fun createEffect(
        strength: Float,
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("blurStrength", strength.coerceIn(0f, 1.5f))
        shader.setFloatUniform("center", centerX, centerY)
        shader.setFloatUniform(
            "resolution",
            width.coerceAtLeast(1f),
            height.coerceAtLeast(1f),
        )
        return AndroidRenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }
}

/**
 * Resolve the exiting word's render effect, in fallback order (see the
 * Phase 3 KDoc): AGSL via [holder] on API 33+ (fresh effect per call,
 * uniforms pre-set); then Compose `BlurEffect` on API 31+ (guarded call
 * site + `isSupported()`, mirroring `LyricsImageCard.
 * rememberNativeBlurEffect`); then null (API < 31, minSdk 26) — graceful
 * no-blur, the alpha/scale fly-past still sells the exit. A failed AGSL
 * creation also degrades to the BlurEffect branch rather than crashing.
 *
 * Note on the [TunnelZoomBlurShaderHolder] type reference in this signature
 * on API < 33: only the TYPE is referenced; the class is never instantiated
 * or dereferenced there (holder is null and the branch is SDK-guarded),
 * matching the Book holder's instantiation-only-under-guard discipline.
 * Lint may still want this function's own body guarded — every
 * API-gated call below sits inside its `SDK_INT` check.
 */
private fun tunnelExitRenderEffect(
    holder: TunnelZoomBlurShaderHolder?,
    strength: Float,
    localCenterX: Float,
    localCenterY: Float,
    layerWidth: Float,
    layerHeight: Float,
): androidx.compose.ui.graphics.RenderEffect? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && holder != null) {
        val agslEffect =
            runCatching {
                holder.createEffect(
                    strength = strength,
                    centerX = localCenterX,
                    centerY = localCenterY,
                    width = layerWidth,
                    height = layerHeight,
                )
            }
                .getOrNull()
        if (agslEffect != null) return agslEffect
        // Holder present but AGSL creation failed: fall through to blur.
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val radiusPx = (strength * 15f).coerceIn(0f, 18f)
        if (radiusPx >= 0.5f) {
            return runCatching {
                BlurEffect(
                    radiusX = radiusPx,
                    radiusY = radiusPx,
                    edgeTreatment = TileMode.Clamp,
                )
            }
                .getOrNull()
                ?.takeIf { it.isSupported() }
        }
    }
    return null
}
