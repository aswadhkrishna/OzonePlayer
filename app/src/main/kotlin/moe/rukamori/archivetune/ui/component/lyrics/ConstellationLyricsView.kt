/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled

internal val ConstellationBgBottom = Color(0xFF060912)
internal val ConstellationBgZenith = Color(0xFF0A0F1D)
internal val ConstellationTextWhite = Color(0xFFFFFFFF)
internal val ConstellationSilverWhite = Color(0xFFCBD5E1)
internal val ConstellationIceBlue = Color(0xFF7DD3FC)
internal val ConstellationSoftViolet = Color(0xFFA78BFA)
private val StarlightCyan = Color(0xFFE0F2FE)
private val StarTintIceBlue = Color(0xFFCBE7FF)
private val StarTintLavender = Color(0xFFDDD6FE)

private const val MICRO_STAR_COUNT = 95
private const val MID_STAR_COUNT = 40
private const val HERO_STAR_COUNT = 12

private const val INSTRUMENTAL_BREAK_MS = 4000
private const val FAST_CADENCE_THRESHOLD_MS = 280f
private const val MAX_FAST_CHUNK_CHARS = 14
private const val MAX_TRAIL_NODES = 18
private const val SEEK_SNAP_THRESHOLD_MS = 2500

private const val WORD_REVEAL_MS = 130f
private const val WORD_SETTLE_MS = 260f
private const val RIPPLE_DURATION_MS = 550f
private const val MAX_BEAM_DRAW_MS = 180f
private const val PAUSE_DECEL_SECONDS = 0.35f
private const val PLAY_ACCEL_SECONDS = 0.25f

private const val MIN_WORLD_NODE_DIST_DP = 68f
private const val MIN_WORLD_TEXT_GAP_DP = 14f
private const val STAR_LABEL_OFFSET_DP = 13f
private const val INTERNAL_VERTICAL_MARGIN_DP = 24f

private val ACTIVE_TEXT_SHADOW =
    Shadow(
        color = Color(0xFFBAE6FD).copy(alpha = 0.28f),
        offset = Offset.Zero,
        blurRadius = 14f,
    )

private val MINOR_WORDS =
    setOf(
        "a", "an", "the", "to", "of", "in", "on", "my", "you", "me",
        "and", "but", "or", "is", "it", "we", "so", "for", "at", "by",
        "no", "be", "am", "as", "if", "do", "go", "up", "us", "he", "she",
    )

/**
 * Infinite 2D Virtual Star-Map **Constellation** (`CONSTELLATION`) kinetic lyrics mode:
 *
 * - Single unbroken song-wide [ConstellationWorld] timeline extending freely beyond
 *   the phone screen (breaks cleanly only across `> 4.0s` instrumental gaps).
 * - Adaptive cadence pacing: 1 word per star on normal/slow tracks (`>= 280ms/word`)
 *   and crisp 2-word breath chunks on fast tracks (`< 280ms/word`).
 * - Critically-damped cinematic 2D camera with forward lead, breathing zoom (`0.90x–1.06x`),
 *   and `0.22x` deep-space starfield parallax across 147 crisp twinkling stars.
 * - Speed-adaptive two-stage trail fade: active word pops crisply (`130ms`), shrinks into a
 *   delicate star-chart label (`260ms`) that fades smoothly, while its `✦` star and hairline
 *   vector linger far behind.
 * - Offscreen vertical `BlendMode.DstIn` feather mask dissolves drifting stars cleanly before
 *   reaching top/bottom player controls or lock-screen overlays.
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
    safeTopPadding: Dp = 104.dp,
    safeBottomPadding: Dp = 196.dp,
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

    val lyricsHash =
        remember(lines) {
            var h = lines.size
            for (i in lines.indices) {
                val l = lines[i]
                h = 31 * h + l.start
                h = 31 * h + l.lineText().hashCode()
            }
            h
        }

    // Build unified song-wide virtual 2D star-map once per track & density (zero per-frame layout work).
    val world =
        remember(lyricsHash, density.density, density.fontScale, textMeasurer) {
            buildConstellationWorld(
                lines = lines,
                lyricsHash = lyricsHash,
                textMeasurer = textMeasurer,
                density = density,
            )
        }

    // Monotonic playback clock with smooth decelerate-to-freeze on pause.
    val clockState = remember { ConstellationClockState() }
    val cameraState = remember { ConstellationCameraState() }
    val touchState = remember { ConstellationTouchState() }
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    val latestPlaybackPosition = rememberUpdatedState(playbackPosition)
    val latestWorld = rememberUpdatedState(world)

    var clockSeconds by remember { mutableFloatStateOf(0f) }

    // Pre-computed deterministic 147-star deep-space field.
    val starField = remember { generateStarFieldSpec(seed = 0xC057E11A.toInt()) }

    // Reusable zero-GC Path for 4-point concave diamond stars (✦).
    val starPath = remember { Path() }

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
                    val scaledDt = dt * clockState.motionSpeed
                    clockState.accumulatedSeconds += scaledDt
                    clockSeconds = clockState.accumulatedSeconds

                    // Advance camera damping smoothly on the monotonic clock.
                    val curWorld = latestWorld.value
                    val posMs = latestPlaybackPosition.value()
                    val activeIdx = findActiveWorldNodeIndex(curWorld.nodes, posMs)
                    val inBreak = isInsideInstrumentalGap(curWorld, posMs, activeIdx)
                    val isSeekJump = abs(posMs - cameraState.lastPosMs) > SEEK_SNAP_THRESHOLD_MS
                    cameraState.lastPosMs = posMs

                    if (activeIdx in curWorld.nodes.indices && !inBreak) {
                        val activeNode = curWorld.nodes[activeIdx]
                        val nextNode = curWorld.nodes.getOrNull(activeIdx + 1)
                        val leadX: Float
                        val leadY: Float
                        if (nextNode != null && !nextNode.startsNewChain) {
                            leadX = (nextNode.worldPos.x - activeNode.worldPos.x) * 0.12f
                            leadY = (nextNode.worldPos.y - activeNode.worldPos.y) * 0.12f
                        } else {
                            leadX = 0f
                            leadY = 0f
                        }
                        val targetX = activeNode.worldPos.x + leadX
                        val targetY = activeNode.worldPos.y + leadY
                        val targetZoom =
                            when {
                                activeNode.isClimaxWord -> 1.06f
                                activeNode.msPerWord < FAST_CADENCE_THRESHOLD_MS -> 0.91f
                                else -> 1.00f
                            }
                        val responseRate =
                            when {
                                activeNode.msPerWord < FAST_CADENCE_THRESHOLD_MS -> 5.6f
                                activeNode.isClimaxWord -> 2.8f
                                else -> 3.8f
                            }
                        if (isSeekJump || !cameraState.initialized || latestAnimationsDisabled.value) {
                            cameraState.snapTo(targetX, targetY, targetZoom, activeIdx, clockState.accumulatedSeconds)
                        } else {
                            if (activeIdx != cameraState.lastActiveIndex) {
                                cameraState.lastActiveIndex = activeIdx
                                cameraState.rippleStartClock = clockState.accumulatedSeconds
                            }
                            cameraState.smoothToward(targetX, targetY, targetZoom, responseRate, scaledDt)
                        }
                    } else {
                        cameraState.smoothToward(cameraState.targetX, cameraState.targetY, 1.00f, 2.2f, scaledDt)
                    }

                    val touchActive = touchState.stepDecay(dt)
                    val cameraMoving = cameraState.isMoving()
                    latestIsPlaying.value || clockState.motionSpeed > 0.001f || touchActive || cameraMoving
                }
            if (!shouldContinue) {
                clockState.motionSpeed = 0f
                break
            }
        }
    }

    val bgBrush = remember {
        Brush.verticalGradient(
            0f to ConstellationBgZenith,
            0.52f to Color(0xFF070B16),
            1f to ConstellationBgBottom,
        )
    }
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
                    enabled = lines.isNotEmpty(),
                    onClick = {
                        val posMs = playbackPosition()
                        val idx = findActiveWorldNodeIndex(world.nodes, posMs)
                        val targetLine = world.nodes.getOrNull(idx)?.line ?: lines.firstOrNull()
                        targetLine?.let(onLineClicked)
                    },
                    onLongClick = {
                        val posMs = playbackPosition()
                        val idx = findActiveWorldNodeIndex(world.nodes, posMs)
                        val targetLine = world.nodes.getOrNull(idx)?.line ?: lines.firstOrNull()
                        targetLine?.let(onLinePressed)
                    },
                ),
    ) {
        val viewportW = if (maxWidth != Dp.Infinity && maxWidth > 0.dp) maxWidth else 360.dp
        val viewportH = if (maxHeight != Dp.Infinity && maxHeight > 0.dp) maxHeight else 640.dp
        val viewportWPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val viewportHPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)
        val internalMarginYPx = with(density) { INTERNAL_VERTICAL_MARGIN_DP.dp.toPx() }
        val safeTopPx = (with(density) { safeTopPadding.toPx() } + internalMarginYPx).coerceIn(0f, viewportHPx * 0.44f)
        val safeBottomPx = (with(density) { safeBottomPadding.toPx() } + internalMarginYPx).coerceIn(0f, viewportHPx * 0.44f)
        val featherPx = with(density) { 36.dp.toPx() }

        val nebulaBloomBrush =
            remember(viewportWPx, viewportHPx) {
                Brush.radialGradient(
                    colors =
                        listOf(
                            Color(0xFF1A2E5C).copy(alpha = 0.11f),
                            Color(0xFF151C3A).copy(alpha = 0.06f),
                            Color.Transparent,
                        ),
                    center = Offset(viewportWPx * 0.50f, viewportHPx * 0.40f),
                    radius = max(viewportWPx, viewportHPx) * 0.72f,
                )
            }
        val starGlowBrush =
            remember {
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.72f),
                    0.34f to ConstellationIceBlue.copy(alpha = 0.30f),
                    0.68f to ConstellationSoftViolet.copy(alpha = 0.10f),
                    1f to Color.Transparent,
                )
            }
        val edgeMaskBrush =
            remember(viewportHPx, safeTopPx, safeBottomPx, featherPx) {
                val topFadeStart = ((safeTopPx - featherPx * 0.55f) / viewportHPx).coerceIn(0f, 0.45f)
                val topFadeEnd = ((safeTopPx + featherPx * 0.75f) / viewportHPx).coerceIn(topFadeStart + 0.01f, 0.48f)
                val botFadeStart = ((viewportHPx - safeBottomPx - featherPx * 0.75f) / viewportHPx).coerceIn(0.52f, 0.99f)
                val botFadeEnd = ((viewportHPx - safeBottomPx + featherPx * 0.55f) / viewportHPx).coerceIn(botFadeStart + 0.01f, 1f)
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    topFadeStart to Color.Transparent,
                    topFadeEnd to Color.Black,
                    botFadeStart to Color.Black,
                    botFadeEnd to Color.Transparent,
                    1f to Color.Transparent,
                )
            }

        val posMsNow = playbackPosition()
        val activeIdxNow = findActiveWorldNodeIndex(world.nodes, posMsNow)
        val inBreakNow = isInsideInstrumentalGap(world, posMsNow, activeIdxNow)

        // Snap camera immediately when paused/initial/seeked so first frame is properly framed.
        if (!cameraState.initialized && activeIdxNow in world.nodes.indices) {
            val n0 = world.nodes[activeIdxNow]
            cameraState.snapTo(n0.worldPos.x, n0.worldPos.y, if (n0.isClimaxWord) 1.06f else 1.0f, activeIdxNow, clockSeconds)
        }

        // Layer 0: Deep midnight sky + 0.22x parallax 147-star deep-space field.
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = bgBrush)
            drawRect(brush = nebulaBloomBrush)
            drawRichParallaxStarfield(
                spec = starField,
                clockSeconds = clockSeconds,
                cameraX = cameraState.x,
                cameraY = cameraState.y,
                touch = touchState,
                width = size.width,
                height = size.height,
                density = density,
            )
        }

        // Layer 1: Offscreen-composited infinite 2D constellation world with vertical soft edge feather mask.
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(brush = edgeMaskBrush, blendMode = BlendMode.DstIn)
                    },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val posMs = playbackPosition()
                val activeIdx = findActiveWorldNodeIndex(world.nodes, posMs)
                val inBreak = isInsideInstrumentalGap(world, posMs, activeIdx)
                val safeCenterX = size.width * 0.5f
                val safeCenterY = safeTopPx + (size.height - safeTopPx - safeBottomPx) * 0.5f

                if (world.nodes.isEmpty() || inBreak || activeIdx < 0) {
                    drawInstrumentalMiniConstellation(
                        center = Offset(safeCenterX, safeCenterY),
                        clockSeconds = clockSeconds,
                        density = density,
                        starGlowBrush = starGlowBrush,
                        starPath = starPath,
                    )
                    return@Canvas
                }

                // Sync camera instantaneously if animations disabled or paused on a scrubbed position.
                if (animationsDisabled || (!isPlaying && abs(posMs - cameraState.lastPosMs) > SEEK_SNAP_THRESHOLD_MS)) {
                    val activeNode = world.nodes[activeIdx]
                    cameraState.snapTo(
                        x = activeNode.worldPos.x,
                        y = activeNode.worldPos.y,
                        zoom = if (activeNode.isClimaxWord) 1.06f else if (activeNode.msPerWord < FAST_CADENCE_THRESHOLD_MS) 0.91f else 1f,
                        activeIndex = activeIdx,
                        clock = clockSeconds,
                    )
                }

                val camX = cameraState.x
                val camY = cameraState.y
                val camZoom = cameraState.zoom

                withTransform({
                    translate(left = safeCenterX, top = safeCenterY)
                    scale(scaleX = camZoom, scaleY = camZoom, pivot = Offset.Zero)
                    translate(left = -camX, top = -camY)
                }) {
                    val startIdx = (activeIdx - MAX_TRAIL_NODES).coerceAtLeast(0)
                    val endIdx = activeIdx.coerceAtMost(world.nodes.lastIndex)
                    val activeNode = world.nodes[endIdx]
                    val localTempoFactor = (activeNode.msPerWord / 420f).coerceIn(0.45f, 1.55f)

                    // 1. Connecting vectors (hairline past trail + glowing animated beam to active node).
                    drawWorldConstellationBeams(
                        nodes = world.nodes,
                        startIdx = startIdx,
                        activeIdx = endIdx,
                        posMs = posMs,
                        localTempoFactor = localTempoFactor,
                        density = density,
                    )

                    // 2. Active node expanding ripple ring + subtle inner halo ring.
                    val rippleElapsedMs = ((clockSeconds - cameraState.rippleStartClock) * 1000f).coerceAtLeast(0f)
                    drawActiveRippleRings(
                        center = activeNode.worldPos,
                        rippleElapsedMs = rippleElapsedMs,
                        density = density,
                    )

                    // 3. 4-point concave diamond stars (✦) + speed-adaptive two-stage label fade.
                    drawWorldStarsAndLabels(
                        nodes = world.nodes,
                        startIdx = startIdx,
                        activeIdx = endIdx,
                        posMs = posMs,
                        localTempoFactor = localTempoFactor,
                        density = density,
                        starGlowBrush = starGlowBrush,
                        starPath = starPath,
                    )
                }
            }
        }

        // Layer 2: Luminous sweeping 4-edge ambient bezel aura overlay.
        AmbientBezelAuraOverlay(
            clockSeconds = clockSeconds,
            cornerRadius = cardCornerRadius,
            bloomDepth = 26.dp,
            intensity = if (inBreakNow) 0.78f else 1.0f,
            primaryColor = ConstellationIceBlue,
            secondaryColor = ConstellationSoftViolet,
            highlightColor = ConstellationTextWhite,
            accentTint = accentColor,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private data class WorldStarNode(
    val index: Int,
    val lineIndex: Int,
    val line: ISyncedLine,
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val durationMs: Int,
    val msPerWord: Float,
    val isMinor: Boolean,
    val isClimaxWord: Boolean,
    val startsNewChain: Boolean,
    val worldPos: Offset,
    val textTopLeft: Offset,
    val textLayout: TextLayoutResult,
    val textRect: Rect,
    val settledScale: Float,
    val scalePivot: Offset,
)

private data class ConstellationWorld(
    val nodes: List<WorldStarNode>,
    val instrumentalGaps: List<Pair<Int, Int>>,
)

private data class MicroStar(
    val xNorm: Float,
    val yNorm: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val driftSpeedX: Float,
    val driftSpeedY: Float,
)

private data class MidStar(
    val xNorm: Float,
    val yNorm: Float,
    val radiusDp: Float,
    val minAlpha: Float,
    val maxAlpha: Float,
    val twinkleSpeed: Float,
    val phase: Float,
    val tint: Color,
    val driftSpeedX: Float,
    val driftSpeedY: Float,
)

private data class HeroSparkleStar(
    val xNorm: Float,
    val yNorm: Float,
    val coreRadiusDp: Float,
    val spikeLenDp: Float,
    val breatheSpeed: Float,
    val phase: Float,
    val tint: Color,
    val driftSpeedX: Float,
    val driftSpeedY: Float,
)

private data class StarFieldSpec(
    val microStars: List<MicroStar>,
    val midStars: List<MidStar>,
    val heroStars: List<HeroSparkleStar>,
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

private class ConstellationCameraState {
    var initialized = false
    var x = 0f
    var y = 0f
    var zoom = 1f
    var targetX = 0f
    var targetY = 0f
    var targetZoom = 1f
    var lastActiveIndex = -1
    var lastPosMs = 0
    var rippleStartClock = -10f

    fun snapTo(
        x: Float,
        y: Float,
        zoom: Float,
        activeIndex: Int,
        clock: Float,
    ) {
        this.initialized = true
        this.x = x
        this.y = y
        this.zoom = zoom
        this.targetX = x
        this.targetY = y
        this.targetZoom = zoom
        this.lastActiveIndex = activeIndex
        this.rippleStartClock = clock
    }

    fun smoothToward(
        targetX: Float,
        targetY: Float,
        targetZoom: Float,
        responseRate: Float,
        dt: Float,
    ) {
        if (!initialized) {
            this.initialized = true
            this.x = targetX
            this.y = targetY
            this.zoom = targetZoom
        }
        this.targetX = targetX
        this.targetY = targetY
        this.targetZoom = targetZoom
        if (dt <= 0f) return
        val factor = (1f - exp(-responseRate * dt)).coerceIn(0f, 1f)
        x += (targetX - x) * factor
        y += (targetY - y) * factor
        val zoomFactor = (1f - exp(-2.8f * dt)).coerceIn(0f, 1f)
        zoom += (targetZoom - zoom) * zoomFactor
    }

    fun isMoving(): Boolean {
        if (!initialized) return false
        return abs(targetX - x) > 0.5f || abs(targetY - y) > 0.5f || abs(targetZoom - zoom) > 0.002f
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

private data class RawCadenceToken(
    val lineIndex: Int,
    val line: ISyncedLine,
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val msPerWord: Float,
    val isMinor: Boolean,
    val isClimaxWord: Boolean,
    val startsNewChain: Boolean,
)

private fun buildConstellationWorld(
    lines: List<ISyncedLine>,
    lyricsHash: Int,
    textMeasurer: TextMeasurer,
    density: Density,
): ConstellationWorld {
    if (lines.isEmpty()) return ConstellationWorld(emptyList(), emptyList())

    val rawTokens = mutableListOf<RawCadenceToken>()
    val instrumentalGaps = mutableListOf<Pair<Int, Int>>()
    var prevNonBlankEndMs = -1

    for (lineIdx in lines.indices) {
        val line = lines[lineIdx]
        val lineText = line.lineText().trim()
        if (lineText.isEmpty()) continue

        val lineEndMs = computeLineEndMs(lines, lineIdx)
        val gapFromPrev = if (prevNonBlankEndMs >= 0) line.start - prevNonBlankEndMs else 0
        val startsNewChain = prevNonBlankEndMs < 0 || gapFromPrev > INSTRUMENTAL_BREAK_MS
        if (prevNonBlankEndMs >= 0 && gapFromPrev > INSTRUMENTAL_BREAK_MS) {
            instrumentalGaps += prevNonBlankEndMs to line.start
        }

        val words =
            if (line is KaraokeLine && line.syllables.isNotEmpty()) {
                mergeSyllablesIntoWords(line, lineEndMs)
            } else {
                synthesizeWordTimings(lineText, line.start, lineEndMs)
            }
        if (words.isEmpty()) continue

        val lineDurationMs = (lineEndMs - line.start).coerceAtLeast(words.size * 120)
        val msPerWord = lineDurationMs.toFloat() / words.size.coerceAtLeast(1)

        // Adaptive cadence pacing: merge short/adjacent words into crisp 2-word breath chunks on fast songs.
        val paced =
            if (msPerWord < FAST_CADENCE_THRESHOLD_MS && words.size >= 3) {
                groupIntoFastBreathChunks(words)
            } else {
                words
            }

        for (i in paced.indices) {
            val (text, timing) = paced[i]
            val durMs = (timing.second - timing.first).coerceAtLeast(90)
            val cleanLower = text.lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() }
            val cleanLen = text.count { it.isLetterOrDigit() }
            val isMinor = !text.contains(' ') && (cleanLower in MINOR_WORDS || (cleanLen in 1..2 && paced.size >= 3))
            val isLast = i == paced.lastIndex
            val isClimax = durMs >= 850 || (isLast && durMs >= 650 && cleanLen >= 4)

            rawTokens +=
                RawCadenceToken(
                    lineIndex = lineIdx,
                    line = line,
                    text = text,
                    startMs = timing.first,
                    endMs = timing.second,
                    msPerWord = msPerWord,
                    isMinor = isMinor,
                    isClimaxWord = isClimax,
                    startsNewChain = startsNewChain && i == 0,
                )
        }
        prevNonBlankEndMs = lineEndMs
    }

    if (rawTokens.isEmpty()) return ConstellationWorld(emptyList(), instrumentalGaps)

    val rng = Mulberry32(lyricsHash xor 0x5A17F319)
    val minDistPx = with(density) { MIN_WORLD_NODE_DIST_DP.dp.toPx() }
    val minTextGapPx = with(density) { MIN_WORLD_TEXT_GAP_DP.dp.toPx() }
    val labelOffsetPx = with(density) { STAR_LABEL_OFFSET_DP.dp.toPx() }
    val maxWordWidthPx = with(density) { 260.dp.toPx() }.toInt().coerceAtLeast(80)

    // Pre-generate virtual 2D star positions with organic 360° wandering path + recent-14 collision avoidance.
    val starPositions = ArrayList<Offset>(rawTokens.size)
    var heading = rng.nextFloat() * (PI.toFloat() * 2f)
    var arcBias = if (rng.nextFloat() < 0.5f) 0.18f else -0.18f

    for (i in rawTokens.indices) {
        val tok = rawTokens[i]
        if (i == 0) {
            starPositions += Offset.Zero
            continue
        }
        val prev = starPositions[i - 1]
        if (i % 7 == 0) {
            arcBias = (rng.nextFloat() - 0.5f) * 0.45f
        }
        val stepMinDp = if (tok.msPerWord < FAST_CADENCE_THRESHOLD_MS) 76f else 96f
        val stepMaxDp = if (tok.msPerWord < FAST_CADENCE_THRESHOLD_MS) 112f else 158f
        val stepPx = with(density) { (stepMinDp + rng.nextFloat() * (stepMaxDp - stepMinDp)).dp.toPx() }

        var chosen = prev
        var found = false
        val lookbackStart = (i - 14).coerceAtLeast(0)

        for (attempt in 0 until 12) {
            val turnDeg = 38f + rng.nextFloat() * 97f
            val sign = if (rng.nextFloat() < 0.5f) 1f else -1f
            val candHeading =
                if (tok.startsNewChain && attempt == 0) {
                    heading + sign * (1.2f + rng.nextFloat() * 1.1f)
                } else {
                    heading + sign * (turnDeg * PI.toFloat() / 180f) + arcBias
                }
            val candPos = Offset(prev.x + cos(candHeading) * stepPx, prev.y + sin(candHeading) * stepPx)
            var collides = false
            for (k in lookbackStart until i) {
                if (hypot(candPos.x - starPositions[k].x, candPos.y - starPositions[k].y) < minDistPx) {
                    collides = true
                    break
                }
            }
            if (!collides) {
                chosen = candPos
                heading = candHeading
                found = true
                break
            }
        }
        if (!found) {
            val fallbackHeading = heading + (PI.toFloat() * 0.42f)
            chosen = Offset(prev.x + cos(fallbackHeading) * (stepPx * 1.18f), prev.y + sin(fallbackHeading) * (stepPx * 1.18f))
            heading = fallbackHeading
        }
        starPositions += chosen
    }

    // Measure every word at peak display size & anchor cleanly on the open side away from vector angles.
    val nodes = ArrayList<WorldStarNode>(rawTokens.size)
    val recentTextRects = mutableListOf<Rect>()

    for (i in rawTokens.indices) {
        val tok = rawTokens[i]
        val peakFontSp: Float
        val settledFontSp: Float
        val weight: FontWeight
        when {
            tok.isClimaxWord -> {
                peakFontSp = (34f + (tok.text.length.coerceIn(4, 12) - 4) * 1.0f).coerceAtMost(42f)
                settledFontSp = 13f
                weight = FontWeight.Black
            }
            tok.isMinor -> {
                peakFontSp = 21f
                settledFontSp = 11.5f
                weight = FontWeight.Bold
            }
            else -> {
                peakFontSp = (24f + (tok.text.length.coerceIn(3, 10) - 3) * 0.55f).coerceAtMost(28f)
                settledFontSp = 12.2f
                weight = FontWeight.ExtraBold
            }
        }
        val style =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontSize = peakFontSp.sp,
                lineHeight = (peakFontSp * 1.24f).sp,
                fontWeight = weight,
                color = ConstellationTextWhite,
                letterSpacing = (-0.02).em,
            )
        val layout =
            textMeasurer.measure(
                text = tok.text,
                style = style,
                constraints = Constraints(maxWidth = maxWordWidthPx),
            )
        val w = layout.size.width.toFloat()
        val h = layout.size.height.toFloat()
        val starPos = starPositions[i]
        val settledScale = (settledFontSp / peakFontSp).coerceIn(0.28f, 0.62f)

        val blockedAngles = mutableListOf<Float>()
        if (i > 0 && !tok.startsNewChain) {
            val prev = starPositions[i - 1]
            blockedAngles += atan2(prev.y - starPos.y, prev.x - starPos.x)
        }
        if (i < rawTokens.lastIndex && !rawTokens[i + 1].startsNewChain) {
            val next = starPositions[i + 1]
            blockedAngles += atan2(next.y - starPos.y, next.x - starPos.x)
        }

        // Evaluate 4 open anchor slots around the ✦ star (below, above, right, left).
        data class AnchorCand(
            val dirAngle: Float,
            val topLeft: Offset,
            val pivot: Offset,
        )
        val candidates =
            listOf(
                AnchorCand(
                    dirAngle = PI.toFloat() * 0.5f,
                    topLeft = Offset(starPos.x - w * 0.5f, starPos.y + labelOffsetPx),
                    pivot = Offset(starPos.x, starPos.y + labelOffsetPx),
                ),
                AnchorCand(
                    dirAngle = -PI.toFloat() * 0.5f,
                    topLeft = Offset(starPos.x - w * 0.5f, starPos.y - labelOffsetPx - h),
                    pivot = Offset(starPos.x, starPos.y - labelOffsetPx),
                ),
                AnchorCand(
                    dirAngle = 0f,
                    topLeft = Offset(starPos.x + labelOffsetPx, starPos.y - h * 0.5f),
                    pivot = Offset(starPos.x + labelOffsetPx, starPos.y),
                ),
                AnchorCand(
                    dirAngle = PI.toFloat(),
                    topLeft = Offset(starPos.x - labelOffsetPx - w, starPos.y - h * 0.5f),
                    pivot = Offset(starPos.x - labelOffsetPx, starPos.y),
                ),
            )

        var bestCand = candidates.first()
        var bestScore = Float.NEGATIVE_INFINITY
        val rectLookback = (recentTextRects.size - 14).coerceAtLeast(0)

        for (cand in candidates) {
            val rect = Rect(cand.topLeft.x, cand.topLeft.y, cand.topLeft.x + w, cand.topLeft.y + h)
            val minAngleClearance =
                if (blockedAngles.isEmpty()) PI.toFloat()
                else blockedAngles.minOf { angleDist(cand.dirAngle, it) }
            var overlapCount = 0
            for (k in rectLookback until recentTextRects.size) {
                if (rectIntersectsWithGap(rect, recentTextRects[k], minTextGapPx)) {
                    overlapCount++
                }
            }
            val score = minAngleClearance - overlapCount * 2.5f
            if (score > bestScore) {
                bestScore = score
                bestCand = cand
            }
        }

        val finalRect = Rect(bestCand.topLeft.x, bestCand.topLeft.y, bestCand.topLeft.x + w, bestCand.topLeft.y + h)
        recentTextRects += finalRect

        nodes +=
            WorldStarNode(
                index = i,
                lineIndex = tok.lineIndex,
                line = tok.line,
                text = tok.text,
                startMs = tok.startMs,
                endMs = tok.endMs,
                durationMs = (tok.endMs - tok.startMs).coerceAtLeast(90),
                msPerWord = tok.msPerWord,
                isMinor = tok.isMinor,
                isClimaxWord = tok.isClimaxWord,
                startsNewChain = tok.startsNewChain,
                worldPos = starPos,
                textTopLeft = bestCand.topLeft,
                textLayout = layout,
                textRect = finalRect,
                settledScale = settledScale,
                scalePivot = bestCand.pivot,
            )
    }

    return ConstellationWorld(nodes = nodes, instrumentalGaps = instrumentalGaps)
}

private fun groupIntoFastBreathChunks(
    words: List<Pair<String, Pair<Int, Int>>>,
): List<Pair<String, Pair<Int, Int>>> {
    val result = mutableListOf<Pair<String, Pair<Int, Int>>>()
    var i = 0
    while (i < words.size) {
        val cur = words[i]
        val next = words.getOrNull(i + 1)
        val curEndsSentence = cur.first.lastOrNull() in setOf(',', '.', '!', '?', ';', ':', '—')
        val combinedLen = if (next != null) cur.first.length + 1 + next.first.length else Int.MAX_VALUE
        if (next != null && !curEndsSentence && combinedLen <= MAX_FAST_CHUNK_CHARS) {
            result += "${cur.first} ${next.first}" to (cur.second.first to next.second.second)
            i += 2
        } else {
            result += cur
            i += 1
        }
    }
    return result
}

private fun computeLineEndMs(
    lines: List<ISyncedLine>,
    index: Int,
): Int {
    val line = lines[index]
    if (line.end > line.start + 250) return line.end
    val nextStart = lines.getOrNull(index + 1)?.start ?: (line.start + 3600)
    return max(line.start + 1000, min(nextStart, line.start + 6000))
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
            val end = if (wEnd > start) wEnd else start + 240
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
    val totalDuration = (endMs - startMs).coerceAtLeast(merged.size * 160)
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

private fun findActiveWorldNodeIndex(
    nodes: List<WorldStarNode>,
    posMs: Int,
): Int {
    if (nodes.isEmpty()) return -1
    if (posMs < nodes.first().startMs) return -1
    var lo = 0
    var hi = nodes.lastIndex
    var ans = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (nodes[mid].startMs <= posMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

private fun isInsideInstrumentalGap(
    world: ConstellationWorld,
    posMs: Int,
    activeIdx: Int,
): Boolean {
    if (world.nodes.isEmpty() || activeIdx < 0) return true
    for (gap in world.instrumentalGaps) {
        if (posMs in (gap.first + 250) until gap.second) return true
    }
    return false
}

private fun DrawScope.drawRichParallaxStarfield(
    spec: StarFieldSpec,
    clockSeconds: Float,
    cameraX: Float,
    cameraY: Float,
    touch: ConstellationTouchState,
    width: Float,
    height: Float,
    density: Density,
) {
    val maxPullPx = with(density) { 10.dp.toPx() }
    val pullRadiusPx = with(density) { 150.dp.toPx() }
    val pxOffX = -0.22f * cameraX
    val pxOffY = -0.22f * cameraY

    // Layer 1: 95 Deep micro-stars.
    for (i in spec.microStars.indices) {
        val star = spec.microStars[i]
        var sx = wrapCoord(star.xNorm * width + clockSeconds * star.driftSpeedX * width + pxOffX * 0.5f, width)
        var sy = wrapCoord(star.yNorm * height + clockSeconds * star.driftSpeedY * height + pxOffY * 0.5f, height)
        if (touch.strength > 0.01f) {
            val dx = touch.x - sx
            val dy = touch.y - sy
            val dist = hypot(dx, dy)
            if (dist in 1f..pullRadiusPx) {
                val factor = (1f - dist / pullRadiusPx) * touch.strength * 0.65f
                sx += (dx / dist) * maxPullPx * factor
                sy += (dy / dist) * maxPullPx * factor
            }
        }
        drawCircle(
            color = ConstellationTextWhite.copy(alpha = star.baseAlpha),
            radius = with(density) { star.radiusDp.dp.toPx() },
            center = Offset(sx, sy),
        )
    }

    // Layer 2: 40 Mid twinkling stars (pure white / ice blue / faint lavender — zero yellow).
    for (i in spec.midStars.indices) {
        val star = spec.midStars[i]
        var sx = wrapCoord(star.xNorm * width + clockSeconds * star.driftSpeedX * width + pxOffX * 0.85f, width)
        var sy = wrapCoord(star.yNorm * height + clockSeconds * star.driftSpeedY * height + pxOffY * 0.85f, height)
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
        val wave = 0.5f + 0.5f * sin(clockSeconds * star.twinkleSpeed + star.phase)
        val alpha = star.minAlpha + (star.maxAlpha - star.minAlpha) * wave
        drawCircle(
            color = star.tint.copy(alpha = alpha),
            radius = with(density) { star.radiusDp.dp.toPx() },
            center = Offset(sx, sy),
        )
    }

    // Layer 3: 12 Hero 4-point diffraction sparkle stars.
    val spikeStrokePx = with(density) { 0.85.dp.toPx() }
    for (i in spec.heroStars.indices) {
        val star = spec.heroStars[i]
        val sx = wrapCoord(star.xNorm * width + clockSeconds * star.driftSpeedX * width + pxOffX, width)
        val sy = wrapCoord(star.yNorm * height + clockSeconds * star.driftSpeedY * height + pxOffY, height)
        val breathe = 0.60f + 0.40f * (0.5f + 0.5f * sin(clockSeconds * star.breatheSpeed + star.phase))
        val corePx = with(density) { star.coreRadiusDp.dp.toPx() }
        val spikePx = with(density) { star.spikeLenDp.dp.toPx() } * (0.82f + 0.28f * breathe)

        drawLine(
            color = star.tint.copy(alpha = 0.52f * breathe),
            start = Offset(sx - spikePx, sy),
            end = Offset(sx + spikePx, sy),
            strokeWidth = spikeStrokePx,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = star.tint.copy(alpha = 0.52f * breathe),
            start = Offset(sx, sy - spikePx),
            end = Offset(sx, sy + spikePx),
            strokeWidth = spikeStrokePx,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = star.tint.copy(alpha = 0.92f * breathe),
            radius = corePx,
            center = Offset(sx, sy),
        )
    }

    if (touch.strength > 0.01f) {
        val ringRadius = with(density) { 26.dp.toPx() } * (0.85f + 0.15f * touch.strength)
        drawCircle(
            color = ConstellationIceBlue.copy(alpha = 0.15f * touch.strength),
            radius = ringRadius,
            center = Offset(touch.x, touch.y),
            style = Stroke(width = with(density) { 1.dp.toPx() }),
        )
    }
}

private fun DrawScope.drawWorldConstellationBeams(
    nodes: List<WorldStarNode>,
    startIdx: Int,
    activeIdx: Int,
    posMs: Int,
    localTempoFactor: Float,
    density: Density,
) {
    val trailWidthPx = with(density) { 0.9.dp.toPx() }
    val beamCoreWidthPx = with(density) { 1.4.dp.toPx() }
    val beamGlowWidthPx = with(density) { 3.5.dp.toPx() }

    val maxTrailDistNodes = (8f + (1.55f - localTempoFactor) * 5.5f).coerceIn(8f, 14f)
    val maxTrailTimeMs = (5000f + localTempoFactor * 3600f).coerceIn(4800f, 10500f)

    for (i in (startIdx + 1)..activeIdx) {
        val cur = nodes[i]
        if (cur.startsNewChain) continue
        val prev = nodes[i - 1]
        val from = prev.worldPos
        val to = cur.worldPos

        if (i < activeIdx) {
            val ageNodes = (activeIdx - i).toFloat()
            val ageMs = (posMs - cur.endMs).coerceAtLeast(0).toFloat()
            val distFade = (1f - ageNodes / maxTrailDistNodes).coerceIn(0f, 1f)
            val timeFade = (1f - ageMs / maxTrailTimeMs).coerceIn(0f, 1f)
            val alpha = (0.44f * min(distFade, timeFade)).coerceIn(0f, 0.44f)
            if (alpha > 0.01f) {
                drawLine(
                    color = ConstellationTextWhite.copy(alpha = alpha),
                    start = from,
                    end = to,
                    strokeWidth = trailWidthPx,
                    cap = StrokeCap.Round,
                )
            }
        } else {
            val animDurMs = min(MAX_BEAM_DRAW_MS, cur.durationMs * 0.45f).coerceAtLeast(60f)
            val elapsed = (posMs - cur.startMs).coerceAtLeast(0).toFloat()
            val t = easeOutCubic((elapsed / animDurMs).coerceIn(0f, 1f))
            val curEnd = Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)
            drawLine(
                color = StarlightCyan.copy(alpha = 0.22f),
                start = from,
                end = curEnd,
                strokeWidth = beamGlowWidthPx,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = StarlightCyan.copy(alpha = 0.90f),
                start = from,
                end = curEnd,
                strokeWidth = beamCoreWidthPx,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawActiveRippleRings(
    center: Offset,
    rippleElapsedMs: Float,
    density: Density,
) {
    val innerRadiusPx = with(density) { 13.dp.toPx() }
    val ringStrokePx = with(density) { 0.9.dp.toPx() }

    // Quiet subtle secondary inner halo ring while active.
    drawCircle(
        color = StarlightCyan.copy(alpha = 0.30f),
        radius = innerRadiusPx,
        center = center,
        style = Stroke(width = ringStrokePx),
    )

    // Delicate expanding pulse ripple ring (9dp -> 26dp, alpha 0.72 -> 0 over 550ms).
    if (rippleElapsedMs in 0f..RIPPLE_DURATION_MS) {
        val rawT = (rippleElapsedMs / RIPPLE_DURATION_MS).coerceIn(0f, 1f)
        val easedT = easeOutCubic(rawT)
        val rStart = with(density) { 9.dp.toPx() }
        val rEnd = with(density) { 26.dp.toPx() }
        val radius = rStart + (rEnd - rStart) * easedT
        val alpha = 0.72f * (1f - easedT)
        if (alpha > 0.01f) {
            drawCircle(
                color = StarlightCyan.copy(alpha = alpha),
                radius = radius,
                center = center,
                style = Stroke(width = ringStrokePx),
            )
        }
    }
}

private fun DrawScope.drawWorldStarsAndLabels(
    nodes: List<WorldStarNode>,
    startIdx: Int,
    activeIdx: Int,
    posMs: Int,
    localTempoFactor: Float,
    density: Density,
    starGlowBrush: Brush,
    starPath: Path,
) {
    val pastStarRadiusPx = with(density) { 5.dp.toPx() }
    val activeStarRadiusPx = with(density) { 11.dp.toPx() }
    val activeHaloRadiusPx = with(density) { 22.dp.toPx() }

    val maxStarTrailNodes = (8f + (1.55f - localTempoFactor) * 5.5f).coerceIn(8f, 14f)
    val maxStarTrailMs = (5000f + localTempoFactor * 3600f).coerceIn(4800f, 10500f)
    val maxTextTrailNodes = if (localTempoFactor < 0.72f) 4.6f else 3.6f
    val maxTextTrailMs = (1700f + localTempoFactor * 2200f).coerceIn(1600f, 4500f)

    for (i in startIdx..activeIdx) {
        val node = nodes[i]
        val isActive = i == activeIdx

        // Stage 2: 4-point concave diamond star (✦) visibility.
        val starAlpha: Float
        if (isActive) {
            starAlpha = 1f
        } else {
            val ageNodes = (activeIdx - i).toFloat()
            val ageMs = (posMs - node.endMs).coerceAtLeast(0).toFloat()
            val distFade = (1f - ageNodes / maxStarTrailNodes).coerceIn(0f, 1f)
            val timeFade = (1f - ageMs / maxStarTrailMs).coerceIn(0f, 1f)
            starAlpha = (0.48f * min(distFade, timeFade)).coerceIn(0f, 0.48f)
        }

        if (starAlpha > 0.01f) {
            if (isActive) {
                withTransform({
                    translate(left = node.worldPos.x, top = node.worldPos.y)
                }) {
                    drawCircle(
                        brush = starGlowBrush,
                        radius = activeHaloRadiusPx,
                        center = Offset.Zero,
                    )
                }
            }
            drawFourPointStar(
                path = starPath,
                center = node.worldPos,
                radius = if (isActive) activeStarRadiusPx else pastStarRadiusPx,
                color = if (isActive) Color.White else StarlightCyan.copy(alpha = starAlpha),
            )
        }

        // Stage 1: Active pop-in (130ms) & settled shrink (260ms) + speed-adaptive label fade.
        val scale: Float
        val textAlpha: Float
        if (isActive) {
            val elapsed = (posMs - node.startMs).coerceAtLeast(0).toFloat()
            val revealT = easeOutCubic((elapsed / WORD_REVEAL_MS).coerceIn(0f, 1f))
            scale = 0.94f + 0.06f * revealT
            textAlpha = revealT
        } else {
            val nextStartMs = nodes.getOrNull(i + 1)?.startMs ?: node.endMs
            val settledElapsed = (posMs - nextStartMs).coerceAtLeast(0).toFloat()
            val settleT = easeOutCubic((settledElapsed / WORD_SETTLE_MS).coerceIn(0f, 1f))
            scale = 1f + (node.settledScale - 1f) * settleT

            val ageNodes = (activeIdx - i).toFloat()
            val ageMs = (posMs - node.endMs).coerceAtLeast(0).toFloat()
            val distFade = (1f - (ageNodes - 0.5f) / maxTextTrailNodes).coerceIn(0f, 1f)
            val timeFade = (1f - ageMs / maxTextTrailMs).coerceIn(0f, 1f)
            val lingerFade = min(distFade, timeFade)
            val basePastAlpha = 1f + (0.62f - 1f) * settleT
            textAlpha = (basePastAlpha * lingerFade).coerceIn(0f, 1f)
        }

        if (textAlpha > 0.015f) {
            val wordColor =
                if (isActive) {
                    Color.White.copy(alpha = textAlpha)
                } else {
                    ConstellationSilverWhite.copy(alpha = textAlpha)
                }
            withTransform({
                scale(scaleX = scale, scaleY = scale, pivot = node.scalePivot)
            }) {
                drawText(
                    textLayoutResult = node.textLayout,
                    color = wordColor,
                    topLeft = node.textTopLeft,
                    shadow = if (isActive) ACTIVE_TEXT_SHADOW else null,
                )
            }
        }
    }
}

private fun DrawScope.drawFourPointStar(
    path: Path,
    center: Offset,
    radius: Float,
    color: Color,
) {
    val waist = radius * 0.24f
    path.reset()
    path.moveTo(center.x, center.y - radius)
    path.lineTo(center.x + waist, center.y - waist)
    path.lineTo(center.x + radius, center.y)
    path.lineTo(center.x + waist, center.y + waist)
    path.lineTo(center.x, center.y + radius)
    path.lineTo(center.x - waist, center.y + waist)
    path.lineTo(center.x - radius, center.y)
    path.lineTo(center.x - waist, center.y - waist)
    path.close()
    drawPath(path = path, color = color)
}

private fun DrawScope.drawInstrumentalMiniConstellation(
    center: Offset,
    clockSeconds: Float,
    density: Density,
    starGlowBrush: Brush,
    starPath: Path,
) {
    val span = with(density) { 48.dp.toPx() }
    val breath = 0.84f + 0.16f * sin(clockSeconds * 1.15f)
    val lift = with(density) { 7.dp.toPx() } * sin(clockSeconds * 0.72f)

    val p0 = Offset(center.x - span, center.y + lift * 0.3f)
    val p1 = Offset(center.x, center.y - with(density) { 12.dp.toPx() } - lift * 0.4f)
    val p2 = Offset(center.x + span, center.y + lift * 0.3f)
    val strokePx = with(density) { 1.dp.toPx() }

    drawLine(
        color = StarlightCyan.copy(alpha = 0.38f * breath),
        start = p0,
        end = p1,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = StarlightCyan.copy(alpha = 0.38f * breath),
        start = p1,
        end = p2,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )

    val points = listOf(p0, p1, p2)
    points.forEachIndexed { idx, p ->
        val nodePulse = 0.72f + 0.28f * sin(clockSeconds * 1.4f + idx * 1.1f)
        withTransform({
            translate(left = p.x, top = p.y)
        }) {
            drawCircle(
                brush = starGlowBrush,
                radius = with(density) { if (idx == 1) 18.dp.toPx() else 12.dp.toPx() },
                center = Offset.Zero,
                alpha = 0.55f * nodePulse,
            )
        }
        drawFourPointStar(
            path = starPath,
            center = p,
            radius = with(density) { if (idx == 1) 9.5.dp.toPx() else 6.dp.toPx() },
            color = ConstellationTextWhite.copy(alpha = 0.92f * nodePulse),
        )
    }
}

private fun generateStarFieldSpec(seed: Int): StarFieldSpec {
    val rng = Mulberry32(seed)

    val microStars =
        List(MICRO_STAR_COUNT) {
            MicroStar(
                xNorm = rng.nextFloat(),
                yNorm = rng.nextFloat(),
                radiusDp = 0.6f + rng.nextFloat() * 0.5f,
                baseAlpha = 0.14f + rng.nextFloat() * 0.26f,
                driftSpeedX = (rng.nextFloat() - 0.5f) * 0.0045f,
                driftSpeedY = (rng.nextFloat() - 0.5f) * 0.0035f,
            )
        }

    val midStars =
        List(MID_STAR_COUNT) {
            val tintRoll = rng.nextFloat()
            val tint =
                when {
                    tintRoll < 0.55f -> Color.White
                    tintRoll < 0.85f -> StarTintIceBlue
                    else -> StarTintLavender
                }
            MidStar(
                xNorm = rng.nextFloat(),
                yNorm = rng.nextFloat(),
                radiusDp = 1.2f + rng.nextFloat() * 0.7f,
                minAlpha = 0.25f + rng.nextFloat() * 0.10f,
                maxAlpha = 0.55f + rng.nextFloat() * 0.20f,
                twinkleSpeed = 0.8f + rng.nextFloat() * 1.9f,
                phase = rng.nextFloat() * (PI.toFloat() * 2f),
                tint = tint,
                driftSpeedX = (rng.nextFloat() - 0.5f) * 0.007f,
                driftSpeedY = (rng.nextFloat() - 0.5f) * 0.0055f,
            )
        }

    val heroStars =
        List(HERO_STAR_COUNT) {
            val tint = if (rng.nextFloat() < 0.65f) Color.White else StarTintIceBlue
            HeroSparkleStar(
                xNorm = 0.05f + rng.nextFloat() * 0.90f,
                yNorm = 0.05f + rng.nextFloat() * 0.90f,
                coreRadiusDp = 1.6f + rng.nextFloat() * 0.4f,
                spikeLenDp = 4.0f + rng.nextFloat() * 3.0f,
                breatheSpeed = 0.7f + rng.nextFloat() * 1.2f,
                phase = rng.nextFloat() * (PI.toFloat() * 2f),
                tint = tint,
                driftSpeedX = (rng.nextFloat() - 0.5f) * 0.003f,
                driftSpeedY = (rng.nextFloat() - 0.5f) * 0.0025f,
            )
        }

    return StarFieldSpec(
        microStars = microStars,
        midStars = midStars,
        heroStars = heroStars,
    )
}

private fun wrapCoord(value: Float, max: Float): Float {
    if (max <= 0f) return 0f
    return ((value % max) + max) % max
}

private fun angleDist(a: Float, b: Float): Float {
    var diff = abs(a - b) % (PI.toFloat() * 2f)
    if (diff > PI.toFloat()) diff = PI.toFloat() * 2f - diff
    return diff
}

private fun rectIntersectsWithGap(a: Rect, b: Rect, gap: Float): Boolean {
    return a.left - gap < b.right &&
        a.right + gap > b.left &&
        a.top - gap < b.bottom &&
        a.bottom + gap > b.top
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
