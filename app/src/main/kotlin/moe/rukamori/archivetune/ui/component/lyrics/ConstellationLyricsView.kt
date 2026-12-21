/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalAnimationsDisabled

internal val ConstellationBgBottom = Color(0xFF070A11)
internal val ConstellationBgZenith = Color(0xFF0D1322)
internal val ConstellationTextWhite = Color(0xFFF8FAFC)
internal val ConstellationSilverWhite = Color(0xFFCBD5E1)
internal val ConstellationIceBlue = Color(0xFF7DD3FC)
internal val ConstellationSoftViolet = Color(0xFFA78BFA)

private const val STAR_COUNT = 45
private const val MAX_NODES_PER_CHUNK = 9
private const val INSTRUMENTAL_GAP_MS = 3500
private const val RETICLE_ROTATION_DEG_PER_SEC = 12f
private const val WORD_REVEAL_MS = 130f
private const val SEGMENT_DRAW_MS = 220f
private const val STANZA_FADEOUT_MS = 260
private const val PAUSE_DECEL_SECONDS = 0.35f
private const val PLAY_ACCEL_SECONDS = 0.25f

private val MINOR_WORDS =
    setOf(
        "a", "an", "the", "to", "of", "in", "on", "my", "you", "me",
        "and", "but", "or", "is", "it", "we", "so", "for", "at", "by",
        "no", "be", "am", "as", "if", "do", "go", "up", "us", "he", "she",
    )

/**
 * Constellation (`CONSTELLATION`) kinetic star-map lyrics mode:
 *
 * - Deep celestial midnight slate canvas surrounded by [AmbientBezelAuraOverlay].
 * - 45 deterministic Mulberry32 ambient dust stars with slow drift, twinkle, and
 *   non-consuming magnetic touch lean.
 * - Universal word-step timing supporting native [KaraokeLine] syllable timestamps
 *   and a proportional LRC word synthesizer fallback for every song.
 * - 3-tier dynamic word-weight typography measured accurately via [TextMeasurer]
 *   with `1.32f` line-height safety for Indic/Malayalam/Tamil/Hindi/Arabic scripts.
 * - Portrait-safe collision-free descending S-curve star-map layout engine cached
 *   per `(lineIndex, chunkIndex, viewportSize)`.
 * - Progressive `1.dp` vector polylines, crisp star anchor nodes, and a damped
 *   spring-gliding astronomical crosshair reticle (`⊕`).
 * - Monotonic external `clockSeconds` loop that smoothly decelerates to a freeze
 *   and exits frame scheduling when paused.
 */
@Composable
internal fun ConstellationLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    accentColor: Color? = null,
    cardCornerRadius: Dp = 0.dp,
    safeTopPadding: Dp = 72.dp,
    safeBottomPadding: Dp = 72.dp,
) {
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
            else constellationActiveLineIndex(lines, playbackPosition()),
        )
    }

    LaunchedEffect(lines) {
        snapshotFlow { playbackPosition() }
            .map { pos -> constellationActiveLineIndex(lines, pos) }
            .distinctUntilChanged()
            .collect { activeIndex = it }
    }

    val isInInstrumentalGap =
        remember(lines, activeIndex) {
            isInstrumentalBreak(lines, activeIndex)
        }
    val resolvedLineIndex = if (activeIndex in lines.indices && !isInInstrumentalGap) activeIndex else -1
    val activeLine = if (resolvedLineIndex in lines.indices) lines[resolvedLineIndex] else null

    val lineEndMs =
        remember(lines, resolvedLineIndex) {
            if (resolvedLineIndex in lines.indices) {
                computeLineEndMs(lines, resolvedLineIndex)
            } else {
                0
            }
        }

    val chunks =
        remember(activeLine, resolvedLineIndex, lineEndMs) {
            if (activeLine != null && resolvedLineIndex >= 0) {
                tokenizeAndChunkLine(activeLine, lineEndMs)
            } else {
                emptyList()
            }
        }

    var activeChunkIndex by remember(resolvedLineIndex, chunks) {
        mutableIntStateOf(
            if (chunks.isEmpty()) 0
            else chunkIndexForPosition(chunks, playbackPosition()),
        )
    }
    LaunchedEffect(resolvedLineIndex, chunks) {
        if (chunks.size <= 1) {
            activeChunkIndex = 0
            return@LaunchedEffect
        }
        snapshotFlow { playbackPosition() }
            .map { pos -> chunkIndexForPosition(chunks, pos) }
            .distinctUntilChanged()
            .collect { activeChunkIndex = it }
    }

    val activeChunk = chunks.getOrNull(activeChunkIndex)

    // Monotonic playback clock with smooth decelerate-to-freeze on pause.
    val clockState = remember { ConstellationClockState() }
    val reticleState = remember { ConstellationReticleState() }
    val touchState = remember { ConstellationTouchState() }
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)

    // Observable clock value drives AmbientBezelAuraOverlay and Canvas invalidations
    // only while frames are actually stepping; exits cleanly when paused & settled.
    var clockSeconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled) {
        if (animationsDisabled || !isLifecycleResumed) {
            clockState.forceStop()
            return@LaunchedEffect
        }
        if (!isPlaying && clockState.motionSpeed <= 0.001f) {
            clockState.forceStop()
            return@LaunchedEffect
        }
        clockState.onLoopStart()
        while (true) {
            val shouldContinue =
                withFrameNanos { frameNanos ->
                    val dt = clockState.computeDeltaSeconds(frameNanos)
                    val targetSpeed = if (latestIsPlaying.value && !latestAnimationsDisabled.value) 1f else 0f
                    val rate = if (targetSpeed > clockState.motionSpeed) 1f / PLAY_ACCEL_SECONDS else 1f / PAUSE_DECEL_SECONDS
                    clockState.motionSpeed =
                        if (clockState.motionSpeed < targetSpeed) {
                            (clockState.motionSpeed + dt * rate).coerceAtMost(targetSpeed)
                        } else {
                            (clockState.motionSpeed - dt * rate).coerceAtLeast(targetSpeed)
                        }
                    clockState.accumulatedSeconds += dt * clockState.motionSpeed
                    clockSeconds = clockState.accumulatedSeconds

                    // Smoothly glide reticle spring toward its target node while running.
                    reticleState.stepSpring(dt)

                    // Keep running while playing, decelerating, or touch glow is fading.
                    val touchActive = touchState.stepDecay(dt)
                    val reticleSettling = reticleState.isMoving()
                    latestIsPlaying.value || clockState.motionSpeed > 0.001f || touchActive || reticleSettling
                }
            if (!shouldContinue) {
                clockState.motionSpeed = 0f
                break
            }
        }
    }

    val dustStars = remember { generateDustStars(seed = 0xC057E11A.toInt(), count = STAR_COUNT) }
    val bgBrush = remember {
        Brush.verticalGradient(
            0f to ConstellationBgZenith,
            0.55f to Color(0xFF090D17),
            1f to ConstellationBgBottom,
        )
    }

    // Stanza cross-fade tracker.
    val outgoingFade = remember { Animatable(0f) }
    val outgoingHolder = remember { ConstellationOutgoingHolder() }
    var outgoingLayout by remember { mutableStateOf<StanzaConstellationLayout?>(null) }

    val clickInteractionSource = remember { MutableInteractionSource() }
    val clipShape = remember(cardCornerRadius) {
        if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .clip(clipShape)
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
                                        touchState.update(firstDown.position.x, firstDown.position.y, true)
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
                                        touchState.release()
                                        break
                                    } else {
                                        touchState.update(tracked.position.x, tracked.position.y, true)
                                    }
                                }
                            }
                        } finally {
                            touchState.release()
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
        val viewportW = if (maxWidth != Dp.Infinity && maxWidth > 0.dp) maxWidth else 360.dp
        val viewportH = if (maxHeight != Dp.Infinity && maxHeight > 0.dp) maxHeight else 640.dp
        val viewportWPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val viewportHPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)
        val safeTopPx = with(density) { safeTopPadding.toPx() }.coerceIn(0f, viewportHPx * 0.42f)
        val safeBottomPx = with(density) { safeBottomPadding.toPx() }.coerceIn(0f, viewportHPx * 0.42f)

        val currentLayout =
            remember(
                resolvedLineIndex,
                activeChunkIndex,
                activeChunk,
                viewportWPx,
                viewportHPx,
                safeTopPx,
                safeBottomPx,
                density.density,
                density.fontScale,
            ) {
                if (activeChunk != null && resolvedLineIndex >= 0 && activeChunk.tokens.isNotEmpty()) {
                    buildStanzaConstellationLayout(
                        lineIndex = resolvedLineIndex,
                        chunkIndex = activeChunkIndex,
                        tokens = activeChunk.tokens,
                        textMeasurer = textMeasurer,
                        viewportWPx = viewportWPx,
                        viewportHPx = viewportHPx,
                        safeTopPx = safeTopPx,
                        safeBottomPx = safeBottomPx,
                        density = density,
                    )
                } else {
                    null
                }
            }

        val layoutKey =
            if (currentLayout != null) {
                "${currentLayout.lineIndex}:${currentLayout.chunkIndex}"
            } else {
                ""
            }

        LaunchedEffect(layoutKey, currentLayout, animationsDisabled) {
            val prev = outgoingHolder.currentLayout
            outgoingHolder.currentLayout = currentLayout
            if (prev != null && prev.layoutId != currentLayout?.layoutId) {
                if (animationsDisabled) {
                    outgoingLayout = null
                    outgoingFade.snapTo(0f)
                } else {
                    outgoingLayout = prev
                    try {
                        outgoingFade.snapTo(1f)
                        outgoingFade.animateTo(
                            0f,
                            tween(durationMillis = STANZA_FADEOUT_MS, easing = FastOutSlowInEasing),
                        )
                    } finally {
                        outgoingLayout = null
                    }
                }
            }
            // Snap reticle immediately when entering a fresh stanza so it never flies across blank space.
            currentLayout?.nodes?.firstOrNull()?.let { firstNode ->
                reticleState.snapTo(firstNode.starPos.x, firstNode.starPos.y)
            }
        }

        val starGlowBrush =
            remember {
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.55f),
                    0.35f to ConstellationIceBlue.copy(alpha = 0.24f),
                    1f to Color.Transparent,
                )
            }
        val reticleHaloBrush =
            remember {
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.85f),
                    0.32f to ConstellationIceBlue.copy(alpha = 0.34f),
                    1f to Color.Transparent,
                )
            }

        // Layer 1: Deep celestial slate canvas + dust starfield + constellation graphics.
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = bgBrush)

            // Ambient dust starfield with parallax drift, twinkle, and magnetic touch lean.
            drawDustStarfield(
                stars = dustStars,
                clockSeconds = clockSeconds,
                touch = touchState,
                width = size.width,
                height = size.height,
                density = density,
            )

            // Faint outgoing constellation fade-out on stanza change.
            val prev = outgoingLayout
            val outAlpha = outgoingFade.value
            if (prev != null && outAlpha > 0.01f) {
                drawCompletedConstellation(
                    layout = prev,
                    alpha = outAlpha * 0.65f,
                    density = density,
                )
            }

            val posMs = playbackPosition()
            val layout = currentLayout
            if (layout != null && layout.nodes.isNotEmpty()) {
                val activeNodeIdx = findActiveNodeIndex(layout.nodes, posMs)
                val targetNode = layout.nodes[activeNodeIdx]
                reticleState.setTarget(targetNode.starPos.x, targetNode.starPos.y)
                if (animationsDisabled || !isPlaying) {
                    reticleState.snapTo(targetNode.starPos.x, targetNode.starPos.y)
                }

                // Connecting polylines.
                drawConstellationSegments(
                    nodes = layout.nodes,
                    activeNodeIdx = activeNodeIdx,
                    posMs = posMs,
                    density = density,
                )

                // Star nodes + dynamic word-weight typography.
                drawConstellationNodesAndWords(
                    nodes = layout.nodes,
                    activeNodeIdx = activeNodeIdx,
                    posMs = posMs,
                    density = density,
                    starGlowBrush = starGlowBrush,
                )

                // Astronomical crosshair reticle (⊕).
                val reticlePos = Offset(reticleState.currentX, reticleState.currentY)
                drawAstronomicalReticle(
                    center = reticlePos,
                    clockSeconds = clockSeconds,
                    density = density,
                    haloBrush = reticleHaloBrush,
                )
            } else {
                // Calm centered 3-node mini-constellation (• — • — •) for intro / instrumental breaks.
                drawInstrumentalMiniConstellation(
                    clockSeconds = clockSeconds,
                    density = density,
                    safeTopPx = safeTopPx,
                    safeBottomPx = safeBottomPx,
                    haloBrush = reticleHaloBrush,
                )
            }
        }

        // Layer 2: Reusable sweeping 4-edge ambient bezel aura overlay.
        AmbientBezelAuraOverlay(
            clockSeconds = clockSeconds,
            cornerRadius = cardCornerRadius,
            bloomDepth = 28.dp,
            intensity = if (isInInstrumentalGap) 0.78f else 0.96f,
            primaryColor = ConstellationIceBlue,
            secondaryColor = ConstellationSoftViolet,
            highlightColor = ConstellationTextWhite,
            accentTint = accentColor,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private enum class WordWeightTier {
    MINOR,
    STANDARD,
    HERO,
}

private data class ConstellationWordToken(
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val tier: WordWeightTier,
)

private data class ConstellationChunk(
    val tokens: List<ConstellationWordToken>,
    val startMs: Int,
    val endMs: Int,
)

private data class ConstellationNode(
    val token: ConstellationWordToken,
    val textLayout: TextLayoutResult,
    val textTopLeft: Offset,
    val starPos: Offset,
    val textRect: Rect,
)

private data class StanzaConstellationLayout(
    val lineIndex: Int,
    val chunkIndex: Int,
    val nodes: List<ConstellationNode>,
) {
    val layoutId: String get() = "$lineIndex:$chunkIndex"
}

private data class DustStar(
    val xNorm: Float,
    val yNorm: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val twinkleSpeed: Float,
    val phase: Float,
    val driftSpeedX: Float,
    val driftSpeedY: Float,
)

private class ConstellationClockState {
    var lastFrameNanos: Long = 0L
    var accumulatedSeconds: Float = 0f
    var motionSpeed: Float = 0f

    fun onLoopStart() {
        lastFrameNanos = 0L
    }

    fun forceStop() {
        lastFrameNanos = 0L
        motionSpeed = 0f
    }

    fun computeDeltaSeconds(frameNanos: Long): Float {
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameNanos
            return 0f
        }
        val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
        lastFrameNanos = frameNanos
        return dt
    }
}

private class ConstellationReticleState {
    var initialized = false
    var currentX = 0f
    var currentY = 0f
    var velX = 0f
    var velY = 0f
    var targetX = 0f
    var targetY = 0f

    fun setTarget(x: Float, y: Float) {
        if (!initialized) {
            snapTo(x, y)
            return
        }
        targetX = x
        targetY = y
    }

    fun snapTo(x: Float, y: Float) {
        initialized = true
        currentX = x
        currentY = y
        targetX = x
        targetY = y
        velX = 0f
        velY = 0f
    }

    fun stepSpring(dt: Float) {
        if (!initialized || dt <= 0f) return
        val stiffness = 120f
        val damping = 17f
        val ax = (targetX - currentX) * stiffness - velX * damping
        val ay = (targetY - currentY) * stiffness - velY * damping
        velX += ax * dt
        velY += ay * dt
        currentX += velX * dt
        currentY += velY * dt
    }

    fun isMoving(): Boolean {
        if (!initialized) return false
        return abs(targetX - currentX) > 0.4f || abs(targetY - currentY) > 0.4f ||
            abs(velX) > 0.5f || abs(velY) > 0.5f
    }
}

private class ConstellationTouchState {
    var x = 0f
    var y = 0f
    var pressed = false
    var strength = 0f

    fun update(px: Float, py: Float, isDown: Boolean) {
        x = px
        y = py
        pressed = isDown
        if (isDown) strength = 1f
    }

    fun release() {
        pressed = false
    }

    fun stepDecay(dt: Float): Boolean {
        if (pressed) {
            strength = 1f
            return true
        }
        if (strength <= 0.001f) {
            strength = 0f
            return false
        }
        strength = (strength * exp(-dt * 4.5f)).coerceAtLeast(0f)
        return strength > 0.001f
    }
}

private class ConstellationOutgoingHolder {
    var currentLayout: StanzaConstellationLayout? = null
}

private fun constellationActiveLineIndex(
    lines: List<ISyncedLine>,
    posMs: Int,
): Int {
    if (lines.isEmpty()) return -1
    if (posMs < lines.first().start) return -1
    var active = 0
    for (i in lines.indices) {
        if (lines[i].start <= posMs) {
            active = i
        } else {
            break
        }
    }
    return active
}

private fun isInstrumentalBreak(
    lines: List<ISyncedLine>,
    activeIndex: Int,
): Boolean {
    if (lines.isEmpty() || activeIndex < 0) return true
    val line = lines[activeIndex]
    val text = line.lineText().trim()
    if (text.isBlank()) return true
    val nextLine = lines.getOrNull(activeIndex + 1)
    if (nextLine != null && line.end > line.start) {
        val gap = nextLine.start - line.end
        if (gap >= INSTRUMENTAL_GAP_MS && text.isBlank()) return true
    }
    return false
}

private fun computeLineEndMs(
    lines: List<ISyncedLine>,
    index: Int,
): Int {
    val line = lines[index]
    if (line.end > line.start + 250) return line.end
    val nextStart = lines.getOrNull(index + 1)?.start ?: (line.start + 3600)
    return max(line.start + 1200, min(nextStart, line.start + 6000))
}

private fun tokenizeAndChunkLine(
    line: ISyncedLine,
    lineEndMs: Int,
): List<ConstellationChunk> {
    val rawText = line.lineText().trim()
    if (rawText.isEmpty()) return emptyList()

    val rawTokens: List<Pair<String, Pair<Int, Int>>> =
        if (line is KaraokeLine && line.syllables.isNotEmpty()) {
            mergeSyllablesIntoWords(line, lineEndMs)
        } else {
            synthesizeWordTimings(rawText, line.start, lineEndMs)
        }

    if (rawTokens.isEmpty()) return emptyList()

    // Chunk overly long lines cleanly into max 8-9 nodes per constellation frame.
    val chunkSize =
        when {
            rawTokens.size <= MAX_NODES_PER_CHUNK -> rawTokens.size
            rawTokens.size <= 16 -> (rawTokens.size + 1) / 2
            else -> 8
        }

    val result = mutableListOf<ConstellationChunk>()
    var idx = 0
    while (idx < rawTokens.size) {
        val end = min(idx + chunkSize, rawTokens.size)
        val slice = rawTokens.subList(idx, end)
        val tiers = classifyWordTiers(slice.map { it.first })
        val tokens =
            slice.mapIndexed { i, entry ->
                ConstellationWordToken(
                    text = entry.first,
                    startMs = entry.second.first,
                    endMs = entry.second.second,
                    tier = tiers[i],
                )
            }
        result +=
            ConstellationChunk(
                tokens = tokens,
                startMs = tokens.first().startMs,
                endMs = tokens.last().endMs,
            )
        idx = end
    }
    return result
}

private fun mergeSyllablesIntoWords(
    line: KaraokeLine,
    lineEndMs: Int,
): List<Pair<String, Pair<Int, Int>>> {
    val words = mutableListOf<Pair<String, Pair<Int, Int>>>()
    val buf = StringBuilder()
    var wStart = -1
    var wEnd = -1

    fun flushWord() {
        val cleaned = buf.toString().trim()
        if (cleaned.isNotEmpty()) {
            val start = if (wStart >= 0) wStart else line.start
            val end = if (wEnd > start) wEnd else start + 260
            words += cleaned to (start to end)
        }
        buf.setLength(0)
        wStart = -1
        wEnd = -1
    }

    for (syllable in line.syllables) {
        val part = syllable.content
        if (part.isEmpty()) continue
        if (part.isBlank()) {
            flushWord()
            continue
        }
        if (part.startsWith(" ") && buf.isNotEmpty()) {
            flushWord()
        }
        val trimmedStart = part.trimStart()
        val pieces = trimmedStart.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (pieces.size <= 1) {
            if (wStart < 0) wStart = syllable.start
            wEnd = if (syllable.end > syllable.start) syllable.end else max(wEnd, syllable.start + 180)
            buf.append(part.trim())
            if (part.endsWith(" ")) {
                flushWord()
            }
        } else {
            val sStart = syllable.start
            val sEnd = if (syllable.end > syllable.start) syllable.end else lineEndMs
            val span = (sEnd - sStart).coerceAtLeast(pieces.size * 120)
            val totalLen = pieces.sumOf { it.length.coerceAtLeast(1) }.toFloat()
            var cursor = sStart.toFloat()
            for (pIdx in pieces.indices) {
                val piece = pieces[pIdx]
                val dur = span * (piece.length.coerceAtLeast(1) / totalLen)
                if (pIdx == 0 && buf.isNotEmpty()) {
                    buf.append(piece)
                    wEnd = (cursor + dur).toInt()
                    flushWord()
                } else if (pIdx == pieces.lastIndex && !part.endsWith(" ")) {
                    wStart = cursor.toInt()
                    wEnd = (cursor + dur).toInt()
                    buf.append(piece)
                } else {
                    words += piece to (cursor.toInt() to (cursor + dur).toInt())
                }
                cursor += dur
            }
        }
    }
    flushWord()

    // Group standalone ultra-short punctuation with its preceding word.
    return attachStandalonePunctuation(words)
}

private fun synthesizeWordTimings(
    rawText: String,
    startMs: Int,
    endMs: Int,
): List<Pair<String, Pair<Int, Int>>> {
    val rawParts = rawText.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (rawParts.isEmpty()) return emptyList()
    val merged = attachStandalonePunctuation(rawParts.map { it to (startMs to endMs) }).map { it.first }
    val totalDuration = (endMs - startMs).coerceAtLeast(merged.size * 180)
    val weights =
        merged.map { word ->
            val len = word.filter { it.isLetterOrDigit() }.length.coerceAtLeast(1)
            (0.6f + len * 0.22f).coerceIn(0.75f, 3.0f)
        }
    val weightSum = weights.sum().coerceAtLeast(1f)
    var cursor = startMs.toFloat()
    return merged.mapIndexed { idx, word ->
        val dur = totalDuration * (weights[idx] / weightSum)
        val wStart = cursor.toInt()
        val wEnd = (cursor + dur).toInt().coerceAtLeast(wStart + 90)
        cursor += dur
        word to (wStart to wEnd)
    }
}

private fun attachStandalonePunctuation(
    words: List<Pair<String, Pair<Int, Int>>>,
): List<Pair<String, Pair<Int, Int>>> {
    if (words.size <= 1) return words
    val out = mutableListOf<Pair<String, Pair<Int, Int>>>()
    for (entry in words) {
        val text = entry.first
        val isPunctOnly = text.length <= 2 && text.none { it.isLetterOrDigit() }
        if (isPunctOnly && out.isNotEmpty()) {
            val prev = out.last()
            out[out.lastIndex] = (prev.first + text) to (prev.second.first to max(prev.second.second, entry.second.second))
        } else {
            out += entry
        }
    }
    return out
}

private fun classifyWordTiers(words: List<String>): List<WordWeightTier> {
    if (words.isEmpty()) return emptyList()
    val cleanLengths = words.map { w -> w.filter { it.isLetterOrDigit() }.length }
    val maxLen = cleanLengths.maxOrNull() ?: 0
    val tiers = MutableList(words.size) { WordWeightTier.STANDARD }

    // 1. Mark minor / filler words.
    for (i in words.indices) {
        val lower = words[i].lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() }
        if (lower in MINOR_WORDS || (cleanLengths[i] in 1..3 && words.size >= 4)) {
            tiers[i] = WordWeightTier.MINOR
        }
    }

    // 2. Promote up to 2 hero words: longest word, final word, or >= 6 char emphasized words.
    var heroCount = 0
    val longestIdx = cleanLengths.indexOfFirst { it == maxLen && it >= 4 }
    if (longestIdx >= 0) {
        tiers[longestIdx] = WordWeightTier.HERO
        heroCount++
    }
    val lastIdx = words.lastIndex
    if (heroCount < 2 && lastIdx >= 0 && tiers[lastIdx] != WordWeightTier.HERO && cleanLengths[lastIdx] >= 3) {
        tiers[lastIdx] = WordWeightTier.HERO
        heroCount++
    }
    if (heroCount < 2) {
        for (i in words.indices) {
            if (tiers[i] != WordWeightTier.HERO && cleanLengths[i] >= 6) {
                tiers[i] = WordWeightTier.HERO
                heroCount++
                if (heroCount >= 2) break
            }
        }
    }
    return tiers
}

private fun chunkIndexForPosition(
    chunks: List<ConstellationChunk>,
    posMs: Int,
): Int {
    if (chunks.size <= 1) return 0
    var active = 0
    for (i in chunks.indices) {
        if (chunks[i].startMs <= posMs) {
            active = i
        } else {
            break
        }
    }
    return active
}

private fun findActiveNodeIndex(
    nodes: List<ConstellationNode>,
    posMs: Int,
): Int {
    if (nodes.isEmpty()) return 0
    var active = 0
    for (i in nodes.indices) {
        if (nodes[i].token.startMs <= posMs) {
            active = i
        } else {
            break
        }
    }
    return active
}

private fun buildStanzaConstellationLayout(
    lineIndex: Int,
    chunkIndex: Int,
    tokens: List<ConstellationWordToken>,
    textMeasurer: TextMeasurer,
    viewportWPx: Float,
    viewportHPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    density: Density,
): StanzaConstellationLayout {
    val horizPadPx = with(density) { 24.dp.toPx() }
    val minGapPx = with(density) { 14.dp.toPx() }
    val minSegPx = with(density) { 48.dp.toPx() }
    val starOffsetYPx = with(density) { 10.dp.toPx() }

    val safeLeft = horizPadPx
    val safeRight = (viewportWPx - horizPadPx).coerceAtLeast(safeLeft + 60f)
    val safeTop = safeTopPx
    val safeBottom = (viewportHPx - safeBottomPx).coerceAtLeast(safeTop + 120f)
    val safeW = (safeRight - safeLeft).coerceAtLeast(60f)
    val safeH = (safeBottom - safeTop).coerceAtLeast(120f)

    val maxWordWidthPx = (safeW * 0.88f).toInt().coerceAtLeast(60)
    val seedText = tokens.joinToString(" ") { it.text }
    val rng = Mulberry32((lineIndex * 73856093) xor (chunkIndex * 19349663) xor seedText.hashCode())

    // Measure every word using Compose TextMeasurer with Indic-safe 1.32f line height.
    val measuredLayouts =
        tokens.map { token ->
            val (fontSizeSp, weight) =
                when (token.tier) {
                    WordWeightTier.MINOR -> 13f to FontWeight.Medium
                    WordWeightTier.STANDARD -> 19f to FontWeight.SemiBold
                    WordWeightTier.HERO -> (27f + (token.text.length.coerceIn(4, 10) - 4) * 0.65f).coerceAtMost(31f) to FontWeight.ExtraBold
                }
            val style =
                TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.32f).sp,
                    fontWeight = weight,
                    color = ConstellationTextWhite,
                    letterSpacing = if (token.tier == WordWeightTier.HERO) (-0.4).sp else 0.sp,
                )
            textMeasurer.measure(
                text = token.text,
                style = style,
                constraints = Constraints(maxWidth = maxWordWidthPx),
            )
        }

    val n = tokens.size
    val placedRects = mutableListOf<Rect>()
    val nodes = mutableListOf<ConstellationNode>()

    val topBand = safeTop + with(density) { 16.dp.toPx() }
    val usableH = (safeH - with(density) { 32.dp.toPx() }).coerceAtLeast(80f)

    for (i in 0 until n) {
        val layout = measuredLayouts[i]
        val w = layout.size.width.toFloat()
        val h = layout.size.height.toFloat()

        // Vertical progress along descending S-curve with gentle jitter.
        val tY = if (n == 1) 0.45f else (i.toFloat() / (n - 1).toFloat())
        val baseCenterY = topBand + usableH * (0.08f + tY * 0.84f)

        // Alternate horizontal quadrants smoothly for striking star-chart zigzags.
        val quadrantBias =
            when {
                n == 1 -> 0.50f
                i % 2 == 0 -> 0.24f + rng.nextFloat() * 0.22f
                else -> 0.56f + rng.nextFloat() * 0.24f
            }
        val baseCenterX = safeLeft + safeW * quadrantBias

        var bestTopLeft = clampTopLeft(baseCenterX - w * 0.5f, baseCenterY - h * 0.5f, w, h, safeLeft, safeRight, safeTop, safeBottom, starOffsetYPx)
        var bestStarPos = computeStarAnchor(i, bestTopLeft, w, h, starOffsetYPx)

        // Up to 12 deterministic nudge attempts for collision-free, crisp spacing.
        var accepted = false
        for (attempt in 0 until 12) {
            val candX =
                if (attempt == 0) baseCenterX - w * 0.5f
                else {
                    val spreadX = safeW * (0.14f + attempt * 0.045f)
                    (baseCenterX - w * 0.5f) + (rng.nextFloat() * 2f - 1f) * spreadX
                }
            val candY =
                if (attempt == 0) baseCenterY - h * 0.5f
                else {
                    val spreadY = (usableH / max(n, 2)) * (0.35f + attempt * 0.08f)
                    (baseCenterY - h * 0.5f) + (rng.nextFloat() * 2f - 1f) * spreadY
                }
            val clamped = clampTopLeft(candX, candY, w, h, safeLeft, safeRight, safeTop, safeBottom, starOffsetYPx)
            val candRect = Rect(clamped.x, clamped.y, clamped.x + w, clamped.y + h)
            val candStar = computeStarAnchor(i, clamped, w, h, starOffsetYPx)

            val overlaps =
                placedRects.any { existing ->
                    rectIntersectsWithGap(candRect, existing, minGapPx)
                }
            val tooCloseToPrevStar =
                if (nodes.isNotEmpty()) {
                    val prevStar = nodes.last().starPos
                    hypot(candStar.x - prevStar.x, candStar.y - prevStar.y) < minSegPx
                } else {
                    false
                }

            if (!overlaps && (!tooCloseToPrevStar || attempt >= 8)) {
                bestTopLeft = clamped
                bestStarPos = candStar
                accepted = true
                break
            }
            if (!overlaps) {
                bestTopLeft = clamped
                bestStarPos = candStar
            }
        }

        if (!accepted) {
            // Keep strictly inside safe bounds.
            bestTopLeft = clampTopLeft(bestTopLeft.x, bestTopLeft.y, w, h, safeLeft, safeRight, safeTop, safeBottom, starOffsetYPx)
            bestStarPos = computeStarAnchor(i, bestTopLeft, w, h, starOffsetYPx)
        }

        val finalRect = Rect(bestTopLeft.x, bestTopLeft.y, bestTopLeft.x + w, bestTopLeft.y + h)
        placedRects += finalRect
        nodes +=
            ConstellationNode(
                token = tokens[i],
                textLayout = layout,
                textTopLeft = bestTopLeft,
                starPos = bestStarPos,
                textRect = finalRect,
            )
    }

    return StanzaConstellationLayout(
        lineIndex = lineIndex,
        chunkIndex = chunkIndex,
        nodes = nodes,
    )
}

private fun clampTopLeft(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    safeLeft: Float,
    safeRight: Float,
    safeTop: Float,
    safeBottom: Float,
    starOffsetYPx: Float,
): Offset {
    val maxX = (safeRight - w).coerceAtLeast(safeLeft)
    val minY = safeTop + starOffsetYPx
    val maxY = (safeBottom - h).coerceAtLeast(minY)
    return Offset(
        x = x.coerceIn(safeLeft, maxX),
        y = y.coerceIn(minY, maxY),
    )
}

private fun computeStarAnchor(
    nodeIndex: Int,
    topLeft: Offset,
    width: Float,
    height: Float,
    starOffsetYPx: Float,
): Offset {
    // Anchor star sits cleanly above/beside the word's edge so lines never cut across letters.
    val xFrac = if (nodeIndex % 2 == 0) 0.14f else 0.86f
    return Offset(
        x = topLeft.x + width * xFrac,
        y = topLeft.y - starOffsetYPx,
    )
}

private fun rectIntersectsWithGap(a: Rect, b: Rect, gap: Float): Boolean {
    return a.left - gap < b.right &&
        a.right + gap > b.left &&
        a.top - gap < b.bottom &&
        a.bottom + gap > b.top
}

private fun DrawScope.drawDustStarfield(
    stars: List<DustStar>,
    clockSeconds: Float,
    touch: ConstellationTouchState,
    width: Float,
    height: Float,
    density: Density,
) {
    val maxPullPx = with(density) { 10.dp.toPx() }
    val pullRadiusPx = with(density) { 150.dp.toPx() }

    for (i in stars.indices) {
        val star = stars[i]
        var sx = ((star.xNorm + clockSeconds * star.driftSpeedX) % 1f + 1f) % 1f * width
        var sy = ((star.yNorm + clockSeconds * star.driftSpeedY) % 1f + 1f) % 1f * height

        if (touch.strength > 0.01f) {
            val dx = touch.x - sx
            val dy = touch.y - sy
            val dist = hypot(dx, dy)
            if (dist in 1f..pullRadiusPx) {
                val factor = (1f - dist / pullRadiusPx) * touch.strength
                sx += (dx / dist) * maxPullPx * factor
                sy += (dy / dist) * maxPullPx * factor
            }
        }

        val twinkle = 0.62f + 0.38f * sin(clockSeconds * star.twinkleSpeed + star.phase)
        val alpha = (star.baseAlpha * twinkle).coerceIn(0.06f, 0.55f)
        val radiusPx = with(density) { star.radiusDp.dp.toPx() }
        drawCircle(
            color = ConstellationTextWhite.copy(alpha = alpha),
            radius = radiusPx,
            center = Offset(sx, sy),
        )
    }

    // Subtle gossamer ring shimmer near touch point.
    if (touch.strength > 0.01f) {
        val ringRadius = with(density) { 26.dp.toPx() } * (0.85f + 0.15f * touch.strength)
        drawCircle(
            color = ConstellationIceBlue.copy(alpha = 0.14f * touch.strength),
            radius = ringRadius,
            center = Offset(touch.x, touch.y),
            style = Stroke(width = with(density) { 1.dp.toPx() }),
        )
    }
}

private fun DrawScope.drawConstellationSegments(
    nodes: List<ConstellationNode>,
    activeNodeIdx: Int,
    posMs: Int,
    density: Density,
) {
    val lineWidthPx = with(density) { 1.dp.toPx() }
    for (i in 1..activeNodeIdx.coerceAtMost(nodes.lastIndex)) {
        val from = nodes[i - 1].starPos
        val to = nodes[i].starPos
        if (i < activeNodeIdx) {
            val age = activeNodeIdx - i
            val alpha = (0.48f - (age - 1) * 0.06f).coerceIn(0.24f, 0.48f)
            drawLine(
                color = ConstellationTextWhite.copy(alpha = alpha),
                start = from,
                end = to,
                strokeWidth = lineWidthPx,
                cap = StrokeCap.Round,
            )
        } else {
            val elapsed = (posMs - nodes[i].token.startMs).coerceAtLeast(0).toFloat()
            val t = easeOutCubic((elapsed / SEGMENT_DRAW_MS).coerceIn(0f, 1f))
            val curEnd = Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)
            drawLine(
                color = ConstellationTextWhite.copy(alpha = 0.62f),
                start = from,
                end = curEnd,
                strokeWidth = lineWidthPx,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawConstellationNodesAndWords(
    nodes: List<ConstellationNode>,
    activeNodeIdx: Int,
    posMs: Int,
    density: Density,
    starGlowBrush: Brush,
) {
    val coreRadiusPx = with(density) { 2.5.dp.toPx() }
    val haloRadiusPx = with(density) { 6.dp.toPx() }

    for (i in 0..activeNodeIdx.coerceAtMost(nodes.lastIndex)) {
        val node = nodes[i]
        val isActive = i == activeNodeIdx
        val elapsed = (posMs - node.token.startMs).coerceAtLeast(0).toFloat()
        val revealT = if (isActive) easeOutCubic((elapsed / WORD_REVEAL_MS).coerceIn(0f, 1f)) else 1f

        val baseWordAlpha =
            when {
                isActive && node.token.tier == WordWeightTier.HERO -> 1f
                isActive && node.token.tier == WordWeightTier.STANDARD -> 0.92f
                isActive && node.token.tier == WordWeightTier.MINOR -> 0.76f
                else -> 0.58f
            }
        val finalAlpha = (baseWordAlpha * revealT).coerceIn(0f, 1f)
        val scale = if (isActive) 0.94f + 0.06f * revealT else 1f

        // Star dot core + soft halo.
        withTransform({
            translate(left = node.starPos.x, top = node.starPos.y)
        }) {
            drawCircle(
                brush = starGlowBrush,
                radius = haloRadiusPx * if (isActive) 1.2f else 1f,
                center = Offset.Zero,
                alpha = if (isActive) 0.45f else 0.25f,
            )
        }
        drawCircle(
            color = ConstellationTextWhite.copy(alpha = if (isActive) 1f else 0.78f),
            radius = coreRadiusPx,
            center = node.starPos,
        )

        // Subtle soft white halo behind active HERO words.
        if (isActive && node.token.tier == WordWeightTier.HERO) {
            drawCircle(
                color = ConstellationTextWhite.copy(alpha = 0.09f * revealT),
                radius = max(node.textRect.width, node.textRect.height) * 0.58f,
                center = node.textRect.center,
            )
        }

        // Crisp word rendering with snappy 0.94 -> 1.0 reveal scale.
        val pivot = node.textRect.center
        val tintColor =
            when (node.token.tier) {
                WordWeightTier.MINOR -> ConstellationSilverWhite.copy(alpha = finalAlpha)
                WordWeightTier.STANDARD -> ConstellationTextWhite.copy(alpha = finalAlpha)
                WordWeightTier.HERO -> Color.White.copy(alpha = finalAlpha)
            }
        withTransform({
            scale(scaleX = scale, scaleY = scale, pivot = pivot)
        }) {
            drawText(
                textLayoutResult = node.textLayout,
                color = tintColor,
                topLeft = node.textTopLeft,
            )
        }
    }
}

private fun DrawScope.drawCompletedConstellation(
    layout: StanzaConstellationLayout,
    alpha: Float,
    density: Density,
) {
    val lineWidthPx = with(density) { 1.dp.toPx() }
    val coreRadiusPx = with(density) { 2.dp.toPx() }
    val nodes = layout.nodes
    for (i in 1 until nodes.size) {
        drawLine(
            color = ConstellationTextWhite.copy(alpha = 0.30f * alpha),
            start = nodes[i - 1].starPos,
            end = nodes[i].starPos,
            strokeWidth = lineWidthPx,
            cap = StrokeCap.Round,
        )
    }
    for (node in nodes) {
        drawCircle(
            color = ConstellationTextWhite.copy(alpha = 0.65f * alpha),
            radius = coreRadiusPx,
            center = node.starPos,
        )
        drawText(
            textLayoutResult = node.textLayout,
            color = ConstellationTextWhite.copy(alpha = 0.55f * alpha),
            topLeft = node.textTopLeft,
        )
    }
}

private fun DrawScope.drawAstronomicalReticle(
    center: Offset,
    clockSeconds: Float,
    density: Density,
    haloBrush: Brush,
) {
    val circleRadiusPx = with(density) { 11.dp.toPx() }
    val tickOuterPx = circleRadiusPx + with(density) { 5.dp.toPx() }
    val tickInnerPx = circleRadiusPx - with(density) { 2.dp.toPx() }
    val strokePx = with(density) { 1.dp.toPx() }
    val coreRadiusPx = with(density) { 3.dp.toPx() }
    val glowRadiusPx = with(density) { 14.dp.toPx() }
    val angleRad = (clockSeconds * RETICLE_ROTATION_DEG_PER_SEC) * (PI.toFloat() / 180f)

    // Soft radial ice-white glow.
    withTransform({
        translate(left = center.x, top = center.y)
    }) {
        drawCircle(
            brush = haloBrush,
            radius = glowRadiusPx,
            center = Offset.Zero,
        )
    }

    // Outer astronomical ring.
    drawCircle(
        color = ConstellationTextWhite.copy(alpha = 0.85f),
        radius = circleRadiusPx,
        center = center,
        style = Stroke(width = strokePx),
    )

    // 4 slowly rotating cardinal crosshair ticks.
    for (k in 0 until 4) {
        val a = angleRad + k * (PI.toFloat() * 0.5f)
        val cx = cos(a)
        val sy = sin(a)
        drawLine(
            color = ConstellationTextWhite.copy(alpha = 0.85f),
            start = Offset(center.x + cx * tickInnerPx, center.y + sy * tickInnerPx),
            end = Offset(center.x + cx * tickOuterPx, center.y + sy * tickOuterPx),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }

    // Bright center star core.
    drawCircle(
        color = Color.White,
        radius = coreRadiusPx,
        center = center,
    )
}

private fun DrawScope.drawInstrumentalMiniConstellation(
    clockSeconds: Float,
    density: Density,
    safeTopPx: Float,
    safeBottomPx: Float,
    haloBrush: Brush,
) {
    val cx = size.width * 0.5f
    val cy = safeTopPx + ((size.height - safeTopPx - safeBottomPx) * 0.5f)
    val span = with(density) { 42.dp.toPx() }
    val breath = 0.82f + 0.18f * sin(clockSeconds * 1.15f)
    val lift = with(density) { 8.dp.toPx() } * sin(clockSeconds * 0.7f)

    val p0 = Offset(cx - span, cy + lift * 0.3f)
    val p1 = Offset(cx, cy - with(density) { 10.dp.toPx() } - lift * 0.4f)
    val p2 = Offset(cx + span, cy + lift * 0.3f)
    val strokePx = with(density) { 1.dp.toPx() }

    drawLine(
        color = ConstellationTextWhite.copy(alpha = 0.36f * breath),
        start = p0,
        end = p1,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = ConstellationTextWhite.copy(alpha = 0.36f * breath),
        start = p1,
        end = p2,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )

    val points = listOf(p0, p1, p2)
    points.forEachIndexed { idx, p ->
        val nodePulse = 0.70f + 0.30f * sin(clockSeconds * 1.4f + idx * 1.1f)
        withTransform({
            translate(left = p.x, top = p.y)
        }) {
            drawCircle(
                brush = haloBrush,
                radius = with(density) { if (idx == 1) 14.dp.toPx() else 10.dp.toPx() },
                center = Offset.Zero,
                alpha = 0.45f * nodePulse,
            )
        }
        drawCircle(
            color = ConstellationTextWhite.copy(alpha = 0.88f * nodePulse),
            radius = with(density) { if (idx == 1) 3.dp.toPx() else 2.2.dp.toPx() },
            center = p,
        )
    }
}

private fun generateDustStars(seed: Int, count: Int): List<DustStar> {
    val rng = Mulberry32(seed)
    return List(count) {
        DustStar(
            xNorm = rng.nextFloat(),
            yNorm = rng.nextFloat(),
            radiusDp = 0.8f + rng.nextFloat() * 1.2f,
            baseAlpha = 0.12f + rng.nextFloat() * 0.33f,
            twinkleSpeed = 0.8f + rng.nextFloat() * 1.9f,
            phase = rng.nextFloat() * (PI.toFloat() * 2f),
            driftSpeedX = (rng.nextFloat() - 0.5f) * 0.008f,
            driftSpeedY = (rng.nextFloat() - 0.5f) * 0.006f,
        )
    }
}

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}

private class Mulberry32(seed: Int) {
    private var state: Int = seed

    fun nextFloat(): Float {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
        val out = (t xor (t ushr 14)).toLong() and 0xFFFFFFFFL
        return out.toFloat() / 4294967296f
    }
}
