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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalAnimationsDisabled

internal val ConstellationBgBottom = Color(0xFF060912)
internal val ConstellationBgZenith = Color(0xFF0A0F1D)
internal val ConstellationTextWhite = Color(0xFFFFFFFF)
internal val ConstellationSilverWhite = Color(0xFFCBD5E1)
internal val ConstellationIceBlue = Color(0xFF7DD3FC)
internal val ConstellationSoftViolet = Color(0xFFA78BFA)
private val StarTintIceBlue = Color(0xFFCBE7FF)
private val StarTintWarmGold = Color(0xFFFFF1D6)

private const val MICRO_STAR_COUNT = 95
private const val MID_STAR_COUNT = 40
private const val HERO_STAR_COUNT = 12
private const val MAX_NODES_PER_CHUNK = 9
private const val INSTRUMENTAL_GAP_MS = 3500
private const val RETICLE_ROTATION_DEG_PER_SEC = 14f
private const val WORD_REVEAL_MS = 140f
private const val WORD_SETTLE_MS = 260f
private const val SEGMENT_DRAW_MS = 180f
private const val STANZA_FADEOUT_MS = 260
private const val PAUSE_DECEL_SECONDS = 0.35f
private const val PLAY_ACCEL_SECONDS = 0.25f

private const val INTERNAL_VERTICAL_MARGIN_DP = 24f
private const val HORIZ_SAFE_MARGIN_DP = 22f
private const val MIN_NODE_DISTANCE_DP = 64f
private const val MIN_TEXT_RECT_GAP_DP = 14f
private const val STAR_LABEL_OFFSET_DP = 14f
private const val MAX_PAN_X_DP = 16f
private const val MAX_PAN_Y_DP = 14f

private val ACTIVE_TEXT_SHADOW =
    Shadow(
        color = Color.White.copy(alpha = 0.28f),
        offset = Offset.Zero,
        blurRadius = 18f,
    )

private val MINOR_WORDS =
    setOf(
        "a", "an", "the", "to", "of", "in", "on", "my", "you", "me",
        "and", "but", "or", "is", "it", "we", "so", "for", "at", "by",
        "no", "be", "am", "as", "if", "do", "go", "up", "us", "he", "she",
    )

/**
 * Constellation (`CONSTELLATION`) kinetic astronomical star-map lyrics mode:
 *
 * - Deep celestial midnight canvas (`#060912` with subtle cool midnight bloom)
 *   surrounded by [AmbientBezelAuraOverlay].
 * - 3-layer deterministic Mulberry32 starfield (95 micro-stars, 40 tinted mid
 *   twinkling stars, 12 hero 4-point diffraction sparkle stars) with smooth
 *   pause-to-freeze monotonic clock and magnetic touch pull.
 * - Organic 2D astronomical constellation layout engine rotating across 6
 *   distinct star-map archetypes with optional mirror/rotation variations,
 *   secondary triangulation chords, and strict safe-inset collision avoidance.
 * - High-contrast editorial display typography: active word pops in at
 *   `24.sp–38.sp` ExtraBold/Black (`-0.03em`) with tight `Shadow` emphasis glow
 *   (zero hard-edged background discs), while settled words smoothly scale down
 *   into crisp star-catalog labels (`11.sp–20.sp`).
 * - Sharp `⊕` telescope crosshair reticle rotating at `14°/sec` with damped
 *   spring glide and living camera pan-follow.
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
    val reticleState = remember { ConstellationSpringPoint(stiffness = 135f, damping = 18f) }
    val cameraState = remember { ConstellationSpringPoint(stiffness = 48f, damping = 13f) }
    val touchState = remember { ConstellationTouchState() }
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)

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

                    reticleState.stepSpring(dt)
                    cameraState.stepSpring(dt)

                    val touchActive = touchState.stepDecay(dt)
                    val springSettling = reticleState.isMoving() || cameraState.isMoving()
                    latestIsPlaying.value || clockState.motionSpeed > 0.001f || touchActive || springSettling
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
            0.50f to Color(0xFF070B16),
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
        val internalMarginYPx = with(density) { INTERNAL_VERTICAL_MARGIN_DP.dp.toPx() }
        val safeTopPx = (with(density) { safeTopPadding.toPx() } + internalMarginYPx).coerceIn(0f, viewportHPx * 0.44f)
        val safeBottomPx = (with(density) { safeBottomPadding.toPx() } + internalMarginYPx).coerceIn(0f, viewportHPx * 0.44f)
        val maxPanXPx = with(density) { MAX_PAN_X_DP.dp.toPx() }
        val maxPanYPx = with(density) { MAX_PAN_Y_DP.dp.toPx() }

        // Pre-computed deterministic 3-layer starfield remembered per viewport size.
        val starField =
            remember(viewportWPx.toInt(), viewportHPx.toInt()) {
                generateStarFieldSpec(seed = 0xC057E11A.toInt())
            }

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
            currentLayout?.nodes?.firstOrNull()?.let { firstNode ->
                reticleState.snapTo(firstNode.starPos.x, firstNode.starPos.y)
                cameraState.snapTo(0f, 0f)
            }
        }

        val starGlowBrush =
            remember {
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.65f),
                    0.35f to ConstellationIceBlue.copy(alpha = 0.28f),
                    1f to Color.Transparent,
                )
            }
        val reticleHaloBrush =
            remember {
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.90f),
                    0.28f to ConstellationIceBlue.copy(alpha = 0.36f),
                    0.62f to ConstellationSoftViolet.copy(alpha = 0.14f),
                    1f to Color.Transparent,
                )
            }
        val nebulaBloomBrush =
            remember(viewportWPx, viewportHPx) {
                Brush.radialGradient(
                    colors =
                        listOf(
                            Color(0xFF1D2E5E).copy(alpha = 0.11f),
                            Color(0xFF161D3A).copy(alpha = 0.06f),
                            Color.Transparent,
                        ),
                    center = Offset(viewportWPx * 0.48f, viewportHPx * 0.36f),
                    radius = max(viewportWPx, viewportHPx) * 0.68f,
                )
            }

        // Pre-build reusable diamond core path for reticle to avoid per-frame allocations.
        val reticleDiamondPath = remember { Path() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = bgBrush)
            drawRect(brush = nebulaBloomBrush)

            val posMs = playbackPosition()
            val layout = currentLayout
            val activeNodeIdx =
                if (layout != null && layout.nodes.isNotEmpty()) {
                    findActiveNodeIndex(layout.nodes, posMs)
                } else {
                    0
                }

            // Compute living camera pan-follow opposite to active node offset, strictly clamped.
            if (layout != null && layout.nodes.isNotEmpty()) {
                val targetNode = layout.nodes[activeNodeIdx]
                reticleState.setTarget(targetNode.starPos.x, targetNode.starPos.y)

                val safeCenterX = size.width * 0.5f
                val safeCenterY = safeTopPx + (size.height - safeTopPx - safeBottomPx) * 0.5f
                val rawPanX = ((safeCenterX - targetNode.starPos.x) * 0.14f).coerceIn(-maxPanXPx, maxPanXPx)
                val rawPanY = ((safeCenterY - targetNode.starPos.y) * 0.12f).coerceIn(-maxPanYPx, maxPanYPx)

                // Clamp camera pan so active node + text remain strictly inside safe bounds.
                val minAllowedPanY = (safeTopPx - min(targetNode.starPos.y - 18f, targetNode.textRect.top)).coerceAtMost(0f)
                val maxAllowedPanY = ((size.height - safeBottomPx) - max(targetNode.starPos.y + 18f, targetNode.textRect.bottom)).coerceAtLeast(0f)
                val safePanY = rawPanY.coerceIn(min(minAllowedPanY, maxAllowedPanY), max(minAllowedPanY, maxAllowedPanY))
                cameraState.setTarget(rawPanX, safePanY)

                if (animationsDisabled || !isPlaying) {
                    reticleState.snapTo(targetNode.starPos.x, targetNode.starPos.y)
                    cameraState.snapTo(rawPanX, safePanY)
                }
            } else {
                cameraState.setTarget(0f, 0f)
            }

            val panX = cameraState.currentX
            val panY = cameraState.currentY

            // Rich 3-layer deep-space starfield with subtle 0.35x camera parallax.
            drawRichStarfield(
                spec = starField,
                clockSeconds = clockSeconds,
                touch = touchState,
                width = size.width,
                height = size.height,
                density = density,
                parallaxX = panX * 0.35f,
                parallaxY = panY * 0.35f,
            )

            // Translate entire constellation star-map layer smoothly with camera pan-follow.
            withTransform({
                translate(left = panX, top = panY)
            }) {
                // Outgoing constellation fade-out on stanza change.
                val prev = outgoingLayout
                val outAlpha = outgoingFade.value
                if (prev != null && outAlpha > 0.01f) {
                    drawCompletedConstellation(
                        layout = prev,
                        alpha = outAlpha * 0.62f,
                        density = density,
                    )
                }

                if (layout != null && layout.nodes.isNotEmpty()) {
                    // Secondary triangulation chords (subtle astronomical web when >= 4 revealed nodes).
                    drawSecondaryTriangulationChords(
                        nodes = layout.nodes,
                        chords = layout.secondaryChords,
                        activeNodeIdx = activeNodeIdx,
                        density = density,
                    )

                    // Connecting primary constellation vectors.
                    drawConstellationSegments(
                        nodes = layout.nodes,
                        activeNodeIdx = activeNodeIdx,
                        posMs = posMs,
                        density = density,
                    )

                    // Star dots + high-contrast dynamic scale-pop typography.
                    drawConstellationNodesAndWords(
                        nodes = layout.nodes,
                        activeNodeIdx = activeNodeIdx,
                        posMs = posMs,
                        density = density,
                        starGlowBrush = starGlowBrush,
                    )

                    // Iconic telescope crosshair reticle (⊕).
                    val reticlePos = Offset(reticleState.currentX, reticleState.currentY)
                    drawAstronomicalReticle(
                        center = reticlePos,
                        clockSeconds = clockSeconds,
                        density = density,
                        haloBrush = reticleHaloBrush,
                        diamondPath = reticleDiamondPath,
                    )
                } else {
                    drawInstrumentalMiniConstellation(
                        clockSeconds = clockSeconds,
                        density = density,
                        safeTopPx = safeTopPx,
                        safeBottomPx = safeBottomPx,
                        haloBrush = reticleHaloBrush,
                    )
                }
            }
        }

        // Layer 2: Luminous sweeping 4-edge ambient bezel aura overlay.
        AmbientBezelAuraOverlay(
            clockSeconds = clockSeconds,
            cornerRadius = cardCornerRadius,
            bloomDepth = 26.dp,
            intensity = if (isInInstrumentalGap) 0.80f else 1.0f,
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

private enum class ConstellationArchetype {
    CENTER_OUT_SPIRAL,
    RIGHT_TO_LEFT_ARC,
    RISING_CASSIOPEIA,
    CLOSED_LOOP_POLYGON,
    WIDE_DIAGONAL_SWEEP,
    ORGANIC_FREE_WALK,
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
    val settledScale: Float,
    val scalePivot: Offset,
)

private data class StanzaConstellationLayout(
    val lineIndex: Int,
    val chunkIndex: Int,
    val nodes: List<ConstellationNode>,
    val secondaryChords: List<Pair<Int, Int>>,
) {
    val layoutId: String get() = "$lineIndex:$chunkIndex"
}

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

private class ConstellationSpringPoint(
    private val stiffness: Float,
    private val damping: Float,
) {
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
        val ax = (targetX - currentX) * stiffness - velX * damping
        val ay = (targetY - currentY) * stiffness - velY * damping
        velX += ax * dt
        velY += ay * dt
        currentX += velX * dt
        currentY += velY * dt
    }

    fun isMoving(): Boolean {
        if (!initialized) return false
        return abs(targetX - currentX) > 0.35f || abs(targetY - currentY) > 0.35f ||
            abs(velX) > 0.45f || abs(velY) > 0.45f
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

    for (i in words.indices) {
        val lower = words[i].lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() }
        if (lower in MINOR_WORDS || (cleanLengths[i] in 1..3 && words.size >= 4)) {
            tiers[i] = WordWeightTier.MINOR
        }
    }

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

private fun generateArchetypeTargets(
    count: Int,
    archetype: ConstellationArchetype,
    rng: Mulberry32,
): List<Offset> {
    if (count <= 0) return emptyList()
    if (count == 1) return listOf(Offset(0.50f, 0.48f))

    val rawPoints = ArrayList<Offset>(count)
    when (archetype) {
        ConstellationArchetype.CENTER_OUT_SPIRAL -> {
            // Starts near screen center and branches outward with crisp angular turns.
            val cx = 0.45f + rng.nextFloat() * 0.10f
            val cy = 0.45f + rng.nextFloat() * 0.10f
            rawPoints += Offset(cx, cy)
            var angle = rng.nextFloat() * (PI.toFloat() * 2f)
            val turnSign = if (rng.nextFloat() < 0.5f) 1f else -1f
            for (i in 1 until count) {
                val frac = i.toFloat() / (count - 1).coerceAtLeast(1).toFloat()
                val radius = 0.18f + frac * 0.28f
                val turnDeg = 72f + rng.nextFloat() * 58f
                angle += turnSign * (turnDeg * PI.toFloat() / 180f)
                val px = (cx + cos(angle) * radius).coerceIn(0.10f, 0.90f)
                val py = (cy + sin(angle) * radius).coerceIn(0.10f, 0.90f)
                rawPoints += Offset(px, py)
            }
        }

        ConstellationArchetype.RIGHT_TO_LEFT_ARC -> {
            // Starts on right/upper-right and arcs leftward with sharp triangular kinks.
            val startY = 0.20f + rng.nextFloat() * 0.16f
            for (i in 0 until count) {
                val t = i.toFloat() / (count - 1).toFloat()
                val x = (0.86f - t * 0.72f + (rng.nextFloat() - 0.5f) * 0.09f).coerceIn(0.10f, 0.90f)
                val arc = sin(t * PI.toFloat()) * (if (rng.nextFloat() < 0.5f) 0.12f else -0.10f)
                val kink = if (i % 2 == 0) -0.14f else 0.18f
                val y = (startY + t * 0.40f + arc + kink * (0.65f + rng.nextFloat() * 0.45f)).coerceIn(0.10f, 0.90f)
                rawPoints += Offset(x, y)
            }
        }

        ConstellationArchetype.RISING_CASSIOPEIA -> {
            // Starts in lower-middle and climbs upward across wide diagonal jumps (crown / W).
            val startX = 0.34f + rng.nextFloat() * 0.32f
            rawPoints += Offset(startX, 0.80f + rng.nextFloat() * 0.09f)
            for (i in 1 until count) {
                val t = i.toFloat() / (count - 1).toFloat()
                val crownX =
                    if (i % 2 == 1) 0.14f + rng.nextFloat() * 0.26f
                    else 0.62f + rng.nextFloat() * 0.26f
                val climbY = (0.82f - t * 0.68f + (rng.nextFloat() - 0.5f) * 0.14f).coerceIn(0.10f, 0.90f)
                rawPoints += Offset(crownX.coerceIn(0.10f, 0.90f), climbY)
            }
        }

        ConstellationArchetype.CLOSED_LOOP_POLYGON -> {
            // Dramatic triangle / quadrilateral / polygon loop crossing back toward earlier quadrants.
            val cx = 0.50f + (rng.nextFloat() - 0.5f) * 0.08f
            val cy = 0.50f + (rng.nextFloat() - 0.5f) * 0.08f
            val baseAngle = rng.nextFloat() * (PI.toFloat() * 2f)
            val stepAngle = (PI.toFloat() * 2f) / count.coerceAtLeast(3)
            val dir = if (rng.nextFloat() < 0.5f) 1f else -1f
            for (i in 0 until count) {
                val a = baseAngle + dir * (i * stepAngle + (rng.nextFloat() - 0.5f) * stepAngle * 0.36f)
                val rx = 0.28f + rng.nextFloat() * 0.15f
                val ry = 0.28f + rng.nextFloat() * 0.15f
                rawPoints += Offset(
                    (cx + cos(a) * rx).coerceIn(0.10f, 0.90f),
                    (cy + sin(a) * ry).coerceIn(0.10f, 0.90f),
                )
            }
        }

        ConstellationArchetype.WIDE_DIAGONAL_SWEEP -> {
            // Long dramatic star-vector leap across the screen followed by tight clustered nodes.
            val startLeft = rng.nextFloat() < 0.5f
            val startTop = rng.nextFloat() < 0.5f
            val p0 = Offset(if (startLeft) 0.14f else 0.86f, if (startTop) 0.16f else 0.82f)
            val p1 = Offset(if (startLeft) 0.80f else 0.20f, if (startTop) 0.72f else 0.26f)
            rawPoints += p0
            rawPoints += p1
            var cursor = p1
            var heading = if (startTop) -PI.toFloat() * 0.65f else PI.toFloat() * 0.65f
            for (i in 2 until count) {
                val turn = (if (rng.nextFloat() < 0.5f) 1f else -1f) * ((55f + rng.nextFloat() * 75f) * PI.toFloat() / 180f)
                heading += turn
                val step = 0.19f + rng.nextFloat() * 0.14f
                val nx = (cursor.x + cos(heading) * step).coerceIn(0.12f, 0.88f)
                val ny = (cursor.y + sin(heading) * step).coerceIn(0.12f, 0.88f)
                cursor = Offset(nx, ny)
                rawPoints += cursor
            }
        }

        ConstellationArchetype.ORGANIC_FREE_WALK -> {
            // True 2D polar-angle random walk (±45°..±145° turns, allowed in ANY direction).
            var cx = 0.28f + rng.nextFloat() * 0.44f
            var cy = 0.28f + rng.nextFloat() * 0.44f
            var heading = rng.nextFloat() * (PI.toFloat() * 2f)
            rawPoints += Offset(cx, cy)
            for (i in 1 until count) {
                val turnDeg = 45f + rng.nextFloat() * 100f
                val sign = if (rng.nextFloat() < 0.5f) 1f else -1f
                heading += sign * (turnDeg * PI.toFloat() / 180f)
                val step = 0.25f + rng.nextFloat() * 0.15f
                var nx = cx + cos(heading) * step
                var ny = cy + sin(heading) * step

                // Reflect heading softly inward if approaching box borders.
                if (nx < 0.11f || nx > 0.89f) {
                    heading = PI.toFloat() - heading
                    nx = cx + cos(heading) * step
                }
                if (ny < 0.11f || ny > 0.89f) {
                    heading = -heading
                    ny = cy + sin(heading) * step
                }
                cx = nx.coerceIn(0.10f, 0.90f)
                cy = ny.coerceIn(0.10f, 0.90f)
                rawPoints += Offset(cx, cy)
            }
        }
    }

    // Apply random mirror & subtle rotation around center (0.5, 0.5) for fresh star-maps every stanza.
    val flipX = rng.nextFloat() < 0.5f
    val flipY = rng.nextFloat() < 0.5f
    val rotRad = (rng.nextFloat() - 0.5f) * 0.55f
    val cosR = cos(rotRad)
    val sinR = sin(rotRad)

    return rawPoints.map { pt ->
        val mx = if (flipX) 1f - pt.x else pt.x
        val my = if (flipY) 1f - pt.y else pt.y
        val dx = mx - 0.5f
        val dy = my - 0.5f
        Offset(
            x = (0.5f + dx * cosR - dy * sinR).coerceIn(0.10f, 0.90f),
            y = (0.5f + dx * sinR + dy * cosR).coerceIn(0.10f, 0.90f),
        )
    }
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
    val horizPadPx = with(density) { HORIZ_SAFE_MARGIN_DP.dp.toPx() }
    val minGapPx = with(density) { MIN_TEXT_RECT_GAP_DP.dp.toPx() }
    val minNodeDistPx = with(density) { MIN_NODE_DISTANCE_DP.dp.toPx() }
    val starOffsetPx = with(density) { STAR_LABEL_OFFSET_DP.dp.toPx() }

    val safeLeft = horizPadPx
    val safeRight = (viewportWPx - horizPadPx).coerceAtLeast(safeLeft + 80f)
    val safeTop = safeTopPx
    val safeBottom = (viewportHPx - safeBottomPx).coerceAtLeast(safeTop + 120f)
    val safeW = (safeRight - safeLeft).coerceAtLeast(80f)
    val safeH = (safeBottom - safeTop).coerceAtLeast(120f)

    val maxWordWidthPx = (safeW * 0.86f).toInt().coerceAtLeast(60)
    val seedText = tokens.joinToString(" ") { it.text }
    val rng = Mulberry32((lineIndex * 73856093) xor (chunkIndex * 19349663) xor seedText.hashCode())

    val archetypes = ConstellationArchetype.entries
    val pickedArchetype = archetypes[(abs(lineIndex * 3 + chunkIndex * 5 + (rng.nextFloat() * 100f).toInt())) % archetypes.size]
    val normalizedTargets = generateArchetypeTargets(tokens.size, pickedArchetype, rng)

    // Measure EVERY word at its peak active ExtraBold/Black size first so expansion never collides or clips.
    val measuredSpecs =
        tokens.map { token ->
            val peakFontSp: Float
            val settledFontSp: Float
            val weight: FontWeight
            when (token.tier) {
                WordWeightTier.MINOR -> {
                    peakFontSp = 24f
                    settledFontSp = 11.5f
                    weight = FontWeight.ExtraBold
                }
                WordWeightTier.STANDARD -> {
                    peakFontSp = 32f
                    settledFontSp = 13.5f
                    weight = FontWeight.ExtraBold
                }
                WordWeightTier.HERO -> {
                    peakFontSp = (34f + (token.text.length.coerceIn(4, 10) - 4) * 0.68f).coerceAtMost(38f)
                    settledFontSp = (17.5f + (token.text.length.coerceIn(4, 10) - 4) * 0.4f).coerceAtMost(20f)
                    weight = FontWeight.Black
                }
            }
            val style =
                TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontSize = peakFontSp.sp,
                    lineHeight = (peakFontSp * 1.24f).sp,
                    fontWeight = weight,
                    color = ConstellationTextWhite,
                    letterSpacing = (-0.03).em,
                )
            val layout =
                textMeasurer.measure(
                    text = token.text,
                    style = style,
                    constraints = Constraints(maxWidth = maxWordWidthPx),
                )
            MeasuredTokenSpec(
                token = token,
                layout = layout,
                settledScale = (settledFontSp / peakFontSp).coerceIn(0.36f, 0.65f),
            )
        }

    val placedPeakRects = mutableListOf<Rect>()
    val placedSettledRects = mutableListOf<Rect>()
    val nodes = mutableListOf<ConstellationNode>()

    for (i in tokens.indices) {
        val spec = measuredSpecs[i]
        val w = spec.layout.size.width.toFloat()
        val h = spec.layout.size.height.toFloat()
        val targetNorm = normalizedTargets[i]
        val targetStarX = safeLeft + safeW * targetNorm.x
        val targetStarY = safeTop + safeH * targetNorm.y

        var bestPlacement = placeWordNearStar(targetStarX, targetStarY, w, h, safeLeft, safeRight, safeTop, safeBottom, starOffsetPx)
        var accepted = false

        // Pass 1: Strict collision check against peak rects + min node distance >= 64.dp.
        for (attempt in 0 until 28) {
            val candStarX: Float
            val candStarY: Float
            if (attempt == 0) {
                candStarX = targetStarX
                candStarY = targetStarY
            } else {
                val angle = attempt * 2.39996f + rng.nextFloat() * 0.5f // golden-angle spiral search
                val radiusX = safeW * (0.08f + attempt * 0.025f)
                val radiusY = safeH * (0.06f + attempt * 0.022f)
                candStarX = (targetStarX + cos(angle) * radiusX).coerceIn(safeLeft + 8f, safeRight - 8f)
                candStarY = (targetStarY + sin(angle) * radiusY).coerceIn(safeTop + 8f, safeBottom - 8f)
            }

            val placement = placeWordNearStar(candStarX, candStarY, w, h, safeLeft, safeRight, safeTop, safeBottom, starOffsetPx)
            val candPeakRect = Rect(placement.textTopLeft.x, placement.textTopLeft.y, placement.textTopLeft.x + w, placement.textTopLeft.y + h)
            val peakOverlap = placedPeakRects.any { rectIntersectsWithGap(candPeakRect, it, minGapPx) }
            val tooCloseStar =
                nodes.any { existing ->
                    hypot(placement.starPos.x - existing.starPos.x, placement.starPos.y - existing.starPos.y) < minNodeDistPx
                }

            if (!peakOverlap && !tooCloseStar) {
                bestPlacement = placement
                accepted = true
                break
            }
            if (!peakOverlap && attempt >= 16) {
                bestPlacement = placement
                accepted = true
                break
            }
        }

        // Pass 2 (narrow screen fallback): ensure settled rects never collide and stay strictly in safe bounds.
        if (!accepted) {
            var bestScore = Float.MAX_VALUE
            for (attempt in 0 until 32) {
                val candStarX = safeLeft + 10f + rng.nextFloat() * (safeW - 20f).coerceAtLeast(1f)
                val candStarY = safeTop + 10f + rng.nextFloat() * (safeH - 20f).coerceAtLeast(1f)
                val placement = placeWordNearStar(candStarX, candStarY, w, h, safeLeft, safeRight, safeTop, safeBottom, starOffsetPx)
                val settledRect = computeScaledRect(placement.textTopLeft, w, h, spec.settledScale, placement.scalePivot)
                val settledOverlap = placedSettledRects.any { rectIntersectsWithGap(settledRect, it, minGapPx * 0.85f) }
                val minDistToOthers =
                    if (nodes.isEmpty()) 999f
                    else nodes.minOf { hypot(placement.starPos.x - it.starPos.x, placement.starPos.y - it.starPos.y) }
                val distPenalty = (minNodeDistPx - minDistToOthers).coerceAtLeast(0f)
                val score = (if (settledOverlap) 1000f else 0f) + distPenalty + hypot(candStarX - targetStarX, candStarY - targetStarY) * 0.15f
                if (score < bestScore) {
                    bestScore = score
                    bestPlacement = placement
                }
            }
        }

        val peakRect = Rect(bestPlacement.textTopLeft.x, bestPlacement.textTopLeft.y, bestPlacement.textTopLeft.x + w, bestPlacement.textTopLeft.y + h)
        val settledRect = computeScaledRect(bestPlacement.textTopLeft, w, h, spec.settledScale, bestPlacement.scalePivot)
        placedPeakRects += peakRect
        placedSettledRects += settledRect

        nodes +=
            ConstellationNode(
                token = spec.token,
                textLayout = spec.layout,
                textTopLeft = bestPlacement.textTopLeft,
                starPos = bestPlacement.starPos,
                textRect = peakRect,
                settledScale = spec.settledScale,
                scalePivot = bestPlacement.scalePivot,
            )
    }

    // Pre-compute subtle secondary astronomical triangulation chords between non-consecutive nodes.
    val minChordPx = with(density) { 82.dp.toPx() }
    val maxChordPx = with(density) { 220.dp.toPx() }
    val chords = mutableListOf<Pair<Int, Int>>()
    if (nodes.size >= 4) {
        for (i in 0 until nodes.size) {
            for (j in i + 2 until nodes.size) {
                val dist = hypot(nodes[j].starPos.x - nodes[i].starPos.x, nodes[j].starPos.y - nodes[i].starPos.y)
                if (dist in minChordPx..maxChordPx) {
                    chords += i to j
                    if (chords.size >= 4) break
                }
            }
            if (chords.size >= 4) break
        }
    }

    return StanzaConstellationLayout(
        lineIndex = lineIndex,
        chunkIndex = chunkIndex,
        nodes = nodes,
        secondaryChords = chords,
    )
}

private data class MeasuredTokenSpec(
    val token: ConstellationWordToken,
    val layout: TextLayoutResult,
    val settledScale: Float,
)

private data class NodePlacement(
    val starPos: Offset,
    val textTopLeft: Offset,
    val scalePivot: Offset,
)

private fun placeWordNearStar(
    starX: Float,
    starY: Float,
    textW: Float,
    textH: Float,
    safeLeft: Float,
    safeRight: Float,
    safeTop: Float,
    safeBottom: Float,
    offsetPx: Float,
): NodePlacement {
    val clampedStarX = starX.coerceIn(safeLeft + 6f, safeRight - 6f)
    val clampedStarY = starY.coerceIn(safeTop + 6f, safeBottom - 6f)

    // Prefer placing label cleanly below/beside star dot (~14.dp offset), flipping inward near edges.
    val placeLeft = clampedStarX > (safeLeft + safeRight) * 0.54f
    val placeAbove = clampedStarY + offsetPx + textH > safeBottom - 4f

    val rawTextX = if (placeLeft) clampedStarX - offsetPx * 0.5f - textW else clampedStarX + offsetPx * 0.5f
    val rawTextY = if (placeAbove) clampedStarY - offsetPx - textH else clampedStarY + offsetPx

    val maxTextX = (safeRight - textW).coerceAtLeast(safeLeft)
    val maxTextY = (safeBottom - textH).coerceAtLeast(safeTop)
    val finalTextX = rawTextX.coerceIn(safeLeft, maxTextX)
    val finalTextY = rawTextY.coerceIn(safeTop, maxTextY)

    // Scale pivot stays pinned toward the star dot side so shrinking words stay anchored neatly next to their star.
    val pivotX = if (placeLeft) finalTextX + textW else finalTextX
    val pivotY = if (placeAbove) finalTextY + textH else finalTextY

    return NodePlacement(
        starPos = Offset(clampedStarX, clampedStarY),
        textTopLeft = Offset(finalTextX, finalTextY),
        scalePivot = Offset(pivotX, pivotY),
    )
}

private fun computeScaledRect(
    topLeft: Offset,
    width: Float,
    height: Float,
    scale: Float,
    pivot: Offset,
): Rect {
    val left = pivot.x + (topLeft.x - pivot.x) * scale
    val top = pivot.y + (topLeft.y - pivot.y) * scale
    val right = pivot.x + (topLeft.x + width - pivot.x) * scale
    val bottom = pivot.y + (topLeft.y + height - pivot.y) * scale
    return Rect(left, top, right, bottom)
}

private fun rectIntersectsWithGap(a: Rect, b: Rect, gap: Float): Boolean {
    return a.left - gap < b.right &&
        a.right + gap > b.left &&
        a.top - gap < b.bottom &&
        a.bottom + gap > b.top
}

private fun DrawScope.drawRichStarfield(
    spec: StarFieldSpec,
    clockSeconds: Float,
    touch: ConstellationTouchState,
    width: Float,
    height: Float,
    density: Density,
    parallaxX: Float,
    parallaxY: Float,
) {
    val maxPullPx = with(density) { 10.dp.toPx() }
    val pullRadiusPx = with(density) { 150.dp.toPx() }

    // Layer 1: 95 Deep micro-stars (0.6dp - 1.1dp, gentle slow drift).
    for (i in spec.microStars.indices) {
        val star = spec.microStars[i]
        var sx = (((star.xNorm + clockSeconds * star.driftSpeedX) % 1f + 1f) % 1f) * width + parallaxX * 0.45f
        var sy = (((star.yNorm + clockSeconds * star.driftSpeedY) % 1f + 1f) % 1f) * height + parallaxY * 0.45f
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

    // Layer 2: 40 Mid twinkling stars (1.2dp - 1.9dp, astronomical tints).
    for (i in spec.midStars.indices) {
        val star = spec.midStars[i]
        var sx = (((star.xNorm + clockSeconds * star.driftSpeedX) % 1f + 1f) % 1f) * width + parallaxX * 0.8f
        var sy = (((star.yNorm + clockSeconds * star.driftSpeedY) % 1f + 1f) % 1f) * height + parallaxY * 0.8f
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

    // Layer 3: 12 Hero 4-point diffraction sparkle stars (1.8dp core + tapering razor spikes).
    val spikeStrokePx = with(density) { 0.85.dp.toPx() }
    for (i in spec.heroStars.indices) {
        val star = spec.heroStars[i]
        val sx = (((star.xNorm + clockSeconds * star.driftSpeedX) % 1f + 1f) % 1f) * width + parallaxX
        val sy = (((star.yNorm + clockSeconds * star.driftSpeedY) % 1f + 1f) % 1f) * height + parallaxY
        val breathe = 0.60f + 0.40f * (0.5f + 0.5f * sin(clockSeconds * star.breatheSpeed + star.phase))
        val corePx = with(density) { star.coreRadiusDp.dp.toPx() }
        val spikePx = with(density) { star.spikeLenDp.dp.toPx() } * (0.82f + 0.28f * breathe)

        // Horizontal and vertical razor-thin diffraction spikes.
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

    // Subtle gossamer ring shimmer near active touch point.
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

private fun DrawScope.drawSecondaryTriangulationChords(
    nodes: List<ConstellationNode>,
    chords: List<Pair<Int, Int>>,
    activeNodeIdx: Int,
    density: Density,
) {
    if (activeNodeIdx + 1 < 4 || chords.isEmpty()) return
    val chordWidthPx = with(density) { 0.6.dp.toPx() }
    for (chord in chords) {
        val i = chord.first
        val j = chord.second
        if (j <= activeNodeIdx && i < nodes.size && j < nodes.size) {
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = nodes[i].starPos,
                end = nodes[j].starPos,
                strokeWidth = chordWidthPx,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawConstellationSegments(
    nodes: List<ConstellationNode>,
    activeNodeIdx: Int,
    posMs: Int,
    density: Density,
) {
    val lineWidthPx = with(density) { 1.1.dp.toPx() }
    for (i in 1..activeNodeIdx.coerceAtMost(nodes.lastIndex)) {
        val from = nodes[i - 1].starPos
        val to = nodes[i].starPos
        if (i < activeNodeIdx) {
            val age = activeNodeIdx - i
            val alpha = (0.56f - (age - 1) * 0.06f).coerceIn(0.30f, 0.56f)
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
                color = ConstellationTextWhite.copy(alpha = 0.78f),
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
    val coreRadiusPx = with(density) { 2.6.dp.toPx() }
    val haloRadiusPx = with(density) { 6.5.dp.toPx() }

    for (i in 0..activeNodeIdx.coerceAtMost(nodes.lastIndex)) {
        val node = nodes[i]
        val isActive = i == activeNodeIdx
        val elapsedSinceStart = (posMs - node.token.startMs).coerceAtLeast(0).toFloat()

        // Active word pops in smoothly (140ms). Settled past word scales down over 260ms into a crisp star-catalog label.
        val revealT = if (isActive) easeOutCubic((elapsedSinceStart / WORD_REVEAL_MS).coerceIn(0f, 1f)) else 1f
        val settleProgress =
            if (isActive) {
                0f
            } else {
                val nextStartMs = nodes.getOrNull(i + 1)?.token?.startMs ?: node.token.endMs
                val settledElapsed = (posMs - nextStartMs).coerceAtLeast(0).toFloat()
                easeOutCubic((settledElapsed / WORD_SETTLE_MS).coerceIn(0f, 1f))
            }

        val scale =
            if (isActive) {
                0.86f + 0.14f * revealT
            } else {
                1f + (node.settledScale - 1f) * settleProgress
            }

        val targetAlpha =
            if (isActive) {
                when (node.token.tier) {
                    WordWeightTier.HERO -> 1.0f
                    WordWeightTier.STANDARD -> 0.98f
                    WordWeightTier.MINOR -> 0.90f
                } * revealT
            } else {
                1f + (0.62f - 1f) * settleProgress
            }
        val finalAlpha = targetAlpha.coerceIn(0f, 1f)

        // Crisp star anchor dot + soft radial glow (NO gray disc behind text!).
        withTransform({
            translate(left = node.starPos.x, top = node.starPos.y)
        }) {
            drawCircle(
                brush = starGlowBrush,
                radius = haloRadiusPx * if (isActive) 1.35f else 0.95f,
                center = Offset.Zero,
                alpha = if (isActive) 0.56f else 0.24f,
            )
        }
        drawCircle(
            color = ConstellationTextWhite.copy(alpha = if (isActive) 1f else 0.80f),
            radius = if (isActive) coreRadiusPx * 1.15f else coreRadiusPx * 0.85f,
            center = node.starPos,
        )

        val tintColor =
            if (isActive) {
                Color.White.copy(alpha = finalAlpha)
            } else {
                ConstellationSilverWhite.copy(alpha = finalAlpha)
            }

        // Apply tight emphasis Shadow ONLY on the active word (zero giant gray circles).
        val wordShadow = if (isActive) ACTIVE_TEXT_SHADOW else null

        withTransform({
            scale(scaleX = scale, scaleY = scale, pivot = node.scalePivot)
        }) {
            drawText(
                textLayoutResult = node.textLayout,
                color = tintColor,
                topLeft = node.textTopLeft,
                shadow = wordShadow,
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
    val chordWidthPx = with(density) { 0.6.dp.toPx() }
    val coreRadiusPx = with(density) { 2.dp.toPx() }
    val nodes = layout.nodes
    for (chord in layout.secondaryChords) {
        drawLine(
            color = Color.White.copy(alpha = 0.12f * alpha),
            start = nodes[chord.first].starPos,
            end = nodes[chord.second].starPos,
            strokeWidth = chordWidthPx,
            cap = StrokeCap.Round,
        )
    }
    for (i in 1 until nodes.size) {
        drawLine(
            color = ConstellationTextWhite.copy(alpha = 0.34f * alpha),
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
        withTransform({
            scale(scaleX = node.settledScale, scaleY = node.settledScale, pivot = node.scalePivot)
        }) {
            drawText(
                textLayoutResult = node.textLayout,
                color = ConstellationSilverWhite.copy(alpha = 0.56f * alpha),
                topLeft = node.textTopLeft,
            )
        }
    }
}

private fun DrawScope.drawAstronomicalReticle(
    center: Offset,
    clockSeconds: Float,
    density: Density,
    haloBrush: Brush,
    diamondPath: Path,
) {
    val circleRadiusPx = with(density) { 14.dp.toPx() }
    val tickOuterPx = circleRadiusPx + with(density) { 6.dp.toPx() }
    val tickInnerPx = circleRadiusPx - with(density) { 2.dp.toPx() }
    val strokePx = with(density) { 1.2.dp.toPx() }
    val diamondRadiusPx = with(density) { 5.dp.toPx() }
    val diamondWaistPx = diamondRadiusPx * 0.28f
    val glowRadiusPx = with(density) { 20.dp.toPx() }
    val angleRad = (clockSeconds * RETICLE_ROTATION_DEG_PER_SEC) * (PI.toFloat() / 180f)

    // Soft radial core flare (NOT a flat circle).
    withTransform({
        translate(left = center.x, top = center.y)
    }) {
        drawCircle(
            brush = haloBrush,
            radius = glowRadiusPx,
            center = Offset.Zero,
        )
    }

    // Crisp outer astronomical ring (1.2dp, alpha 0.92).
    drawCircle(
        color = Color.White.copy(alpha = 0.92f),
        radius = circleRadiusPx,
        center = center,
        style = Stroke(width = strokePx),
    )

    // 4 sharp rotating cardinal crosshair ticks extending 6dp outside the ring.
    for (k in 0 until 4) {
        val a = angleRad + k * (PI.toFloat() * 0.5f)
        val cx = cos(a)
        val sy = sin(a)
        drawLine(
            color = Color.White.copy(alpha = 0.92f),
            start = Offset(center.x + cx * tickInnerPx, center.y + sy * tickInnerPx),
            end = Offset(center.x + cx * tickOuterPx, center.y + sy * tickOuterPx),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }

    // Crisp rotating internal 4-point concave diamond/star core (5dp).
    diamondPath.reset()
    val rotDeg = (clockSeconds * RETICLE_ROTATION_DEG_PER_SEC)
    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = rotDeg, pivot = Offset.Zero)
    }) {
        diamondPath.moveTo(0f, -diamondRadiusPx)
        diamondPath.lineTo(diamondWaistPx, -diamondWaistPx)
        diamondPath.lineTo(diamondRadiusPx, 0f)
        diamondPath.lineTo(diamondWaistPx, diamondWaistPx)
        diamondPath.lineTo(0f, diamondRadiusPx)
        diamondPath.lineTo(-diamondWaistPx, diamondWaistPx)
        diamondPath.lineTo(-diamondRadiusPx, 0f)
        diamondPath.lineTo(-diamondWaistPx, -diamondWaistPx)
        diamondPath.close()
        drawPath(path = diamondPath, color = Color.White)
    }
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
    val span = with(density) { 46.dp.toPx() }
    val breath = 0.84f + 0.16f * sin(clockSeconds * 1.15f)
    val lift = with(density) { 8.dp.toPx() } * sin(clockSeconds * 0.7f)

    val p0 = Offset(cx - span, cy + lift * 0.3f)
    val p1 = Offset(cx, cy - with(density) { 12.dp.toPx() } - lift * 0.4f)
    val p2 = Offset(cx + span, cy + lift * 0.3f)
    val strokePx = with(density) { 1.1.dp.toPx() }

    drawLine(
        color = ConstellationTextWhite.copy(alpha = 0.42f * breath),
        start = p0,
        end = p1,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = ConstellationTextWhite.copy(alpha = 0.42f * breath),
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
                brush = haloBrush,
                radius = with(density) { if (idx == 1) 15.dp.toPx() else 10.dp.toPx() },
                center = Offset.Zero,
                alpha = 0.50f * nodePulse,
            )
        }
        drawCircle(
            color = ConstellationTextWhite.copy(alpha = 0.90f * nodePulse),
            radius = with(density) { if (idx == 1) 3.dp.toPx() else 2.2.dp.toPx() },
            center = p,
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
                    tintRoll < 0.80f -> StarTintIceBlue
                    else -> StarTintWarmGold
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
