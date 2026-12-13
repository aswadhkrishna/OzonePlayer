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
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * 3D Z-Axis Tunnel lyrics mode.
 *
 * Phase 2/3 (this file): continuous time-based reciprocal-z flight plus a
 * radial-warp starfield backdrop and an AGSL zoom-blur on the exiting word.
 * Words approach from the vanishing point (50% x, 40% y) at [TunnelZFar],
 * settle at the focal point (50% x, 52% y) at `z = 1.0` while active, then
 * fly past the camera toward [TunnelZNear] over 500 ms. There is still
 * deliberately no local `withFrameNanos` loop in this file: every per-frame
 * value (word physics, starfield draw) is derived from the upstream clock
 * read inside a `graphicsLayer {}` / Canvas draw phase.
 *
 * Clock decision (verified, not assumed): the frame clock is owned upstream
 * by `LyricsTimingCoordinator`. Its `playbackPositionMs` is a snapshot
 * `MutableLongState` (`LyricsTimingCoordinator.kt:72-75`) rewritten each
 * frame from the `withFrameNanos` anchor/drift loop (`:128`, `:155-157`),
 * and `playbackSyncPosition` (`:162-180`) reads `playbackPositionMs.longValue`.
 * Because [playbackPosition] is therefore snapshot-state-backed, reading it
 * inside a per-word `graphicsLayer {}` lambda (below) registers a layer-phase
 * observation only: per-frame writes invalidate the layer at 60/120 fps,
 * never recomposition. This mirrors `BookHighlightLyricsView`, which reads
 * `playbackPosition()` inside `drawWithContent` (`BookHighlightLyricsView.kt:284-294`)
 * and reads animation state inside its wrapper `graphicsLayer` (`:243`).
 * Composition here runs only on active-word changes (the Phase 1
 * `snapshotFlow` + `distinctUntilChangedBy` below), which rebuilds the
 * coarse cull window and the coarse (index-distance) text colour; all
 * per-frame physics (z, scale, alpha, translation) is computed inside the
 * `graphicsLayer` lambda from that same upstream clock. Per-frame colour
 * interpolation is intentionally not done — colour cannot change per frame
 * without a composition parameter change, and the layer alpha plus the
 * coarse active=white / upcoming=muted colour already carry the fade.
 *
 * Pause/seek: when paused the upstream loop freezes `playbackPositionMs`
 * (it polls the raw player position instead of advancing, `:116-126`), so
 * every layer value freezes with no local animation to stop. On seek the
 * distinct active index changes immediately, the window is rebuilt around
 * the new coarse position, and stale exiting words are not composed unless
 * they are the new active word's predecessor within the window below. A
 * seek *within* the same word does not recompose the window, but the layer
 * lambdas re-read the new clock value on its next invalidation, so physics
 * still jumps to the seek position with no lingering trail.
 *
 * Phase 3 starfield: a lightweight [Canvas] is always the first child of
 * the root box (even during intro/instrumental gaps, when no words are
 * composed), drawing ~40 deterministic streak particles radiating from the
 * vanishing point. Particle seeds (angle, cycle offset, speed, length,
 * alpha 0.10..0.28) come from `kotlin.random.Random(42)` remembered once.
 * Progress is read from [playbackPosition] INSIDE the Canvas draw scope
 * (draw phase only, zero recomposition — exactly the
 * `BookHighlightLyricsView` draw-phase read pattern): because the upstream
 * clock freezes while paused, the starfield freezes with it, moves while
 * playing, and re-derives instantly after a seek. When
 * [LocalAnimationsDisabled] is set, particles render statically at their
 * seed offsets (clock ignored) via a cheap branch on the captured boolean.
 * Choice for instrumental gaps (`activeWordIndex < 0`, a composition-known
 * coarse state): clean starfield plus one very subtle breathing dot at the
 * vanishing point (alpha 0.05..0.35 from `sin(nowMs)` in the same draw
 * scope; steady 0.20 when animations are disabled) — no text.
 *
 * Phase 3 zoom-blur: only the exiting word gets a render effect, assigned
 * inside its existing per-frame `graphicsLayer {}` lambda (no extra
 * recomposition). API 33+: a 10-tap radial AGSL shader
 * ([TUNNEL_ZOOM_BLUR_SHADER]) smears along the vanishing-point direction,
 * `blurStrength = (1 - z / 0.85) * 1.2` clamped, so it ramps up as the word
 * flies past the camera. It mirrors `BookPaperShaderHolder` exactly:
 * [TunnelZoomBlurShaderHolder] is an `@RequiresApi(TIRAMISU)` class and
 * `RuntimeShader` is referenced only inside it; the holder is created under
 * an `SDK_INT >= TIRAMISU` check inside `runCatching { ... }.getOrNull()`;
 * the effect is produced by
 * `RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()`
 * with uniforms set BEFORE effect creation (per the Book note that uniform
 * mutation alone is not reliably picked up by the RenderNode — so the
 * exiting word creates a fresh effect per frame, for its 500 ms exit only).
 * The shader's `center`/`resolution` uniforms are in the word layer's LOCAL
 * coordinates (the Text layer's own bounds, since the effect is attached to
 * the Text `graphicsLayer`), derived from the layer `size` and the final
 * translation so the smear centre stays on the screen vanishing point.
 * Fallbacks, in order: holder null/failed on API 33+ (or API 31..32) ->
 * Compose `BlurEffect` (radius <= 18 px, `TileMode.Clamp`, guarded
 * `SDK_INT >= S` and `isSupported()`, mirroring `LyricsImageCard.
 * rememberNativeBlurEffect`) — this is the per-frame equivalent of
 * `Modifier.blur` (a per-frame radius cannot be expressed as a static
 * modifier without recomposition); API < 31 (minSdk is 26,
 * `app/build.gradle.kts:69`) -> no effect, the alpha/scale fly-past alone
 * carries the exit. Approaching/active words always set
 * `renderEffect = null` explicitly. Because only the exiting word ever
 * assigns an effect and its layer leaves composition after the exit
 * window, no stale shader state can survive a seek: the next exiting word
 * creates its effect with fresh uniforms.
 *
 * Host contrast (verified, no host change): the tunnel's black background
 * is the standard dark treatment. `LyricsContentCard` applies its opaque
 * dark pill only for `BOOK_HIGHLIGHT` and the accent pill otherwise —
 * correct on tunnel black; `LyricsOverArtwork`'s paper exceptions
 * (instrumental-dots suppression, dark icon tint) key on `isBookHighlight`
 * only, so the tunnel keeps the white icon and the standard top-centre
 * `InstrumentalDotsOverlay` (which composes ABOVE this whole view and is
 * unaffected by the in-Canvas breathing dot). Unsynced lyrics are
 * unaffected: `LyricsDisplayView`'s `!isSynced` branch only special-cases
 * `BOOK_HIGHLIGHT` paper and otherwise shows `PlainLyricsView`.
 * Gestures: the root `combinedClickable` stays the outermost modifier and
 * the starfield [Canvas] carries no pointer input, so tap/long-press
 * behaviour is unchanged.
 *
 * Unit note (verified against existing consumers): [ISyncedLine.start] /
 * [ISyncedLine.end] and `KaraokeSyllable.start` / `end` are **Int
 * milliseconds** — `LyricsModelParser.toKaraokeSyllables` converts
 * `WordTimestamp` seconds via `toMilliseconds()` (seconds * 1000), and
 * `BookHighlightLyricsView.sweepProgressChar` compares the Int-ms
 * `playbackPosition()` directly against `syllable.start` / `syllable.end`.
 * `WordTimestamp.startTime` / `endTime` in the [LyricsEntry] overload are
 * **Double seconds** and are converted with `roundToLong() * 1000` ms
 * maths below (`(sec * 1000.0).roundToLong()`), matching
 * `PlayerLiveLyricLine.liveLyricFillFraction`.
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

    var activeWordIndex by remember(timedWords) { mutableIntStateOf(-1) }
    var nowMsSnapshot by remember(timedWords) { mutableLongStateOf(-1L) }

    // Coarse active tracking: recompose only when the active word changes.
    // Distinct is on the word index (not the raw ms), so playback ticks
    // inside one word do not recompose; per-frame smoothness comes from the
    // graphicsLayer reads below, not from this flow. nowMsSnapshot is the
    // coarse position captured at that same word-change moment and is used
    // ONLY to build the cull window — it is deliberately not read per frame.
    LaunchedEffect(timedWords) {
        snapshotFlow { playbackPosition() }
            .map { pos -> pos.toLong() to indexOfActiveWord(timedWords, pos) }
            .distinctUntilChangedBy { it.second }
            .collect { (posMs, index) ->
                nowMsSnapshot = posMs
                activeWordIndex = index
            }
    }
    val activeLine =
        timedWords.getOrNull(activeWordIndex)?.let { word -> lines.getOrNull(word.lineIndex) }

    val animationsDisabled = LocalAnimationsDisabled.current
    // Deterministic starfield seeds (Random(42)); computed once, stable
    // across word changes. See the Phase 3 KDoc above.
    val starParticles = remember { buildTunnelStarParticles() }
    val showBreathingDot = activeWordIndex < 0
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

    // Cull window, rebuilt only when the active word (or its coarse
    // timestamp) changes: compose at most 8 words — the previous word (only
    // if its interval still overlaps [now-650, ..], i.e. it can still be
    // inside its 500 ms exit), the active word (always, even after a seek
    // into the middle of a long word whose start is >650 ms in the past),
    // and up to the next 6 upcoming words whose startMs is within
    // now+3400 ms. Upcoming words beyond the horizon enter composition at a
    // later active-word transition, by which time they are inside it.
    // Render order is back-to-front: farthest upcoming first, then nearer
    // upcoming words, the active word, and the exiting previous word last
    // (closest to the viewer, so it draws over everything).
    val renderWords =
        remember(timedWords, activeWordIndex, nowMsSnapshot) {
            if (activeWordIndex < 0) {
                emptyList()
            } else {
                val coarseNow = nowMsSnapshot
                val upcoming = mutableListOf<TimedWord>()
                for (distance in 1..6) {
                    val word = timedWords.getOrNull(activeWordIndex + distance) ?: break
                    if (word.startMs > coarseNow + 3400L) break
                    upcoming += word
                }
                val staged = mutableListOf<TimedWord>()
                staged += upcoming.asReversed()
                timedWords.getOrNull(activeWordIndex)?.let { staged += it }
                timedWords
                    .getOrNull(activeWordIndex - 1)
                    ?.takeIf { it.endMs >= coarseNow - 650L }
                    ?.let { staged += it }
                staged
            }
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(TunnelBackgroundColor)
                .combinedClickable(
                    onClick = { activeLine?.let { onLineClicked(it) } },
                    onLongClick = { activeLine?.let { onLinePressed(it) } },
                ),
    ) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val densityPx = density.density
        val vanishingPointX = maxWidthPx * 0.50f
        val vanishingPointY = maxHeightPx * 0.40f
        val focalY = maxHeightPx * 0.52f
        // Captured once (plain floats) so the layer lambda below never
        // needs a Density receiver; reading captured vals is free.
        val exitDriftPx = with(density) { 48.dp.toPx() }
        val cameraDistancePx = 16f * densityPx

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
            val vpY = size.height * 0.40f
            val maxRadius = hypot(size.width * 0.50f, size.height * 0.60f) * 1.05f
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
                // Instrumental/intro only (composition-known state): a
                // faint steady/pulsing dot at the vanishing point. Alpha
                // is tied to the same draw-phase clock (sin), so it also
                // freezes while paused; disabled animations -> steady.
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

        if (activeWordIndex >= 0 && renderWords.isNotEmpty()) {
            renderWords.forEach { word ->
                val offsetFromActive = word.index - timedWords[activeWordIndex].index
                // Coarse composition colour only (see KDoc): active and the
                // exiting previous word are crisp white; upcoming words lerp
                // far->near by index distance. Per-frame fade is the layer
                // alpha, not a colour change.
                val color =
                    if (offsetFromActive > 0) {
                        val distance = offsetFromActive.coerceIn(1, 6)
                        lerpTunnelColor(
                            far = TunnelFarColor,
                            near = TunnelNearColor,
                            fraction = 1f - distance / 6f,
                        )
                    } else {
                        TunnelNearColor
                    }
                val staggerPx =
                    TunnelStaggerCycle[word.index.mod(TunnelStaggerCycle.size)] *
                        maxWidthPx
                // Plain captured values for the layer lambda; the only
                // snapshot-state read inside it is playbackPosition().
                val startMs = word.startMs
                val endMs = word.endMs

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = word.text,
                        style =
                            TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Black,
                                fontSize = 40.sp,
                                letterSpacing = (-1.25).sp,
                                color = color,
                                textAlign = TextAlign.Center,
                            ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier =
                            Modifier.graphicsLayer {
                                // THE per-frame read: upstream snapshot
                                // clock (see KDoc). Invalidates this layer
                                // only — no recomposition per frame.
                                val nowMs = playbackPosition().toLong()
                                // Defaults are overwritten by every branch
                                // below; they only keep initialisation obvious.
                                var z = TunnelZFocus
                                var targetCenterX = vanishingPointX
                                var targetCenterY = focalY
                                var layerAlpha = 1f
                                var exitBlurStrength = 0f
                                when {
                                    nowMs < startMs -> {
                                        // Approaching over a 3400 ms horizon:
                                        // fraction 1 = far, 0 = at focus.
                                        val fraction =
                                            ((startMs - nowMs).toFloat() / 3400f)
                                                .coerceIn(0f, 1f)
                                        val eased = smoothstepFloat(fraction)
                                        z = lerpFloat(TunnelZFocus, TunnelZFar, eased)
                                        val distanceFromFocus =
                                            ((z - TunnelZFocus) /
                                                    (TunnelZFar - TunnelZFocus))
                                                .coerceIn(0f, 1f)
                                        targetCenterX =
                                            vanishingPointX +
                                                staggerPx * distanceFromFocus
                                        targetCenterY =
                                            lerpFloat(
                                                vanishingPointY,
                                                focalY,
                                                1f - distanceFromFocus,
                                            )
                                        layerAlpha =
                                            (0.85f * (1f - eased)).coerceIn(0f, 1f)
                                    }
                                    nowMs <= endMs -> {
                                        val durationMs = (endMs - startMs).coerceAtLeast(1L)
                                        val progress =
                                            ((nowMs - startMs).toFloat() /
                                                    durationMs.toFloat())
                                                .coerceIn(0f, 1f)
                                        z = lerpFloat(TunnelZFocus, TunnelZActiveEnd, progress)
                                        targetCenterX = vanishingPointX
                                        targetCenterY = focalY
                                        layerAlpha = 1f
                                    }
                                    else -> {
                                        // Exiting over 500 ms: ease-in-quad z
                                        // accelerates past the camera.
                                        val exitProgress =
                                            ((nowMs - endMs).toFloat() / 500f)
                                                .coerceIn(0f, 1f)
                                        z =
                                            lerpFloat(
                                                TunnelZActiveEnd,
                                                TunnelZNear,
                                                exitProgress * exitProgress,
                                            )
                                        targetCenterX =
                                            vanishingPointX +
                                                staggerPx * exitProgress * 2f
                                        targetCenterY =
                                            focalY + exitProgress * exitDriftPx
                                        layerAlpha = 1f - exitProgress
                                        // Zoom-blur ramps with the fly-past:
                                        // 0 at z=0.85 (exit start), ~0.95 at
                                        // z=TunnelZNear. Only this branch ever
                                        // assigns a non-null renderEffect.
                                        exitBlurStrength =
                                            ((1f - z / TunnelZActiveEnd)
                                                .coerceIn(0f, 1f) * 1.2f)
                                    }
                                }
                                // Alignment.Center puts the text centre at
                                // the box centre; translate from there to the
                                // tunnel target centre, in px.
                                translationX = targetCenterX - maxWidthPx / 2f
                                translationY = targetCenterY - maxHeightPx / 2f
                                val scale = (1f / z).coerceIn(0.1f, 5.5f)
                                scaleX = scale
                                scaleY = scale
                                this.alpha = layerAlpha
                                cameraDistance = cameraDistancePx
                                // Exiting word only (see KDoc): fresh AGSL
                                // effect per frame via the shared holder
                                // (uniforms set before creation, Book
                                // pattern), BlurEffect fallback on API
                                // 31..32 / holder failure, null below
                                // API 31 and for every non-exiting word.
                                // Shader centre/resolution are in this
                                // Text layer's local coords: the layer's
                                // untranslated top-left in parent space is
                                // (maxWidthPx/2 - size.width/2, ...), and
                                // translation shifts the rendering, so the
                                // screen vanishing point maps to local
                                // (vanishingPoint - topLeft - translation).
                                renderEffect =
                                    if (exitBlurStrength > 0.001f) {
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
                                    } else {
                                        null
                                    }
                            },
                    )
                }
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

private const val TunnelZFar = 5.5f
private const val TunnelZFocus = 1.0f
private const val TunnelZActiveEnd = 0.85f
private const val TunnelZNear = 0.18f

private val TunnelBackgroundColor = Color(0xFF000000)
private val TunnelFarColor = Color(0xFFB8C0CC)
private val TunnelNearColor = Color(0xFFFFFFFF)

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
