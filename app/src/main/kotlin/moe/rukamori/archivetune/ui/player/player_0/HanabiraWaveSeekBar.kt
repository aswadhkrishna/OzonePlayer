package moe.rukamori.archivetune.ui.player.player_0

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus

private object HanabiraTokens {
    // OKLCH-calibrated Porcelain Sakura & Kintsugi Gold palette
    val SumiTwig: Color = Color(0xFF493D41).copy(alpha = 0.52f)
    val MutedUme: Color = Color(0xFFB46E7B)
    val PorcelainSakura: Color = Color(0xFFF1BAC6)
    val MoonlightIvory: Color = Color(0xFFFAF5F0)
    val KintsugiGold: Color = Color(0xFFE6C478)
    val WaveUnderGlow: Color = PorcelainSakura.copy(alpha = 0.16f)
    val ThumbRimHighlight: Color = PorcelainSakura.copy(alpha = 0.55f)

    // Lush, bold proportions inside 48.dp corridor
    val CorridorHeightDp = 48.dp
    val TrackInsetDp = 10.dp
    val WaveStrokeWidthDp = 5.5.dp
    val WaveGlowStrokeWidthDp = 9.0.dp
    val UnfilledStrokeWidthDp = 4.0.dp
    val WavelengthDp = 26.dp
    val StartTaperDp = 8.dp
    val EndTaperDp = 10.dp

    // Minimal luminous playhead orb (zero flower stuck on tip)
    val RestThumbRadiusDp = 5.5.dp
    val ScrubThumbRadiusDp = 7.5.dp
    val ThumbRimStrokeDp = 1.2.dp

    // Mini sakura blossom stamen & boundary safety
    val MiniBlossomStamenRadiusDp = 0.85.dp
    val CorridorMarginDp = 3.dp
    val LeftEdgeFadeWidthDp = 18.dp
    val DragBurstThresholdDp = 2.dp

    const val WAVE_PHASE_SPEED_RAD = 2.5f
    const val AMP_IDLE_PLAYING_DP = 4.6f
    const val AMP_SCRUB_PLAYING_DP = 5.6f
    const val AMP_REST_DP = 0.0f
    const val AMP_SETTLE_TAU_SEC = 0.10f // ~300ms to 95% settle
    const val TWO_PI_F = (2.0 * PI).toFloat()

    // Fixed pre-allocated pools (zero per-frame heap allocations)
    const val FLOWING_SAKURA_POOL_SIZE = 26
    const val POLLEN_SPARK_POOL_SIZE = 14

    const val BLOOM_IN_SEC = 0.14f
    const val PEAK_SAKURA_ALPHA = 0.88f

    // Precomputed 5-petal angles for mini drifting sakura blossoms
    val PetalAnglesDeg = floatArrayOf(0f, 72f, 144f, 216f, 288f)
}

private class FlowingSakura {
    var active: Boolean = false
    var isMiniBlossom: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var baseOffsetY: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var dragRate: Float = 0.25f
    var sizePx: Float = 0f
    var age: Float = 0f
    var life: Float = 1.8f
    var rollDeg: Float = 0f
    var rollSpeedDeg: Float = 0f
    var pitchRad: Float = 0f
    var pitchSpeedRad: Float = 0f
    var swayPhase: Float = 0f
    var swayFreqRad: Float = 3.0f
    var swayAmpPx: Float = 0f
    var isIvory: Boolean = false
}

private class PollenSpark {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var radiusPx: Float = 0f
    var age: Float = 0f
    var life: Float = 0.45f
}

private class HanabiraBrushCache {
    var lastGradLeft: Float = Float.NaN
    var lastGradRight: Float = Float.NaN
    var waveBrush: Brush = Brush.horizontalGradient(
        0.0f to HanabiraTokens.MutedUme,
        0.65f to HanabiraTokens.PorcelainSakura,
        1.0f to HanabiraTokens.MoonlightIvory,
        startX = 0f,
        endX = 1f,
    )

    var lastHaloAlpha: Float = Float.NaN
    var haloBrush: Brush = Brush.radialGradient(
        colors = listOf(
            HanabiraTokens.PorcelainSakura.copy(alpha = 0.22f),
            Color.Transparent,
        ),
        center = Offset.Zero,
        radius = 1f,
    )

    fun getWaveBrush(startX: Float, endX: Float): Brush {
        val safeEnd = endX.coerceAtLeast(startX + 1f)
        if (lastGradLeft.isNaN() || abs(startX - lastGradLeft) >= 0.75f || abs(safeEnd - lastGradRight) >= 0.75f) {
            lastGradLeft = startX
            lastGradRight = safeEnd
            waveBrush = Brush.horizontalGradient(
                0.0f to HanabiraTokens.MutedUme,
                0.68f to HanabiraTokens.PorcelainSakura,
                1.0f to HanabiraTokens.MoonlightIvory,
                startX = startX,
                endX = safeEnd,
            )
        }
        return waveBrush
    }

    fun getHaloBrush(alpha: Float): Brush {
        if (lastHaloAlpha.isNaN() || abs(alpha - lastHaloAlpha) >= 0.005f) {
            lastHaloAlpha = alpha
            haloBrush = Brush.radialGradient(
                colors = listOf(
                    HanabiraTokens.PorcelainSakura.copy(alpha = alpha.coerceIn(0f, 1f)),
                    Color.Transparent,
                ),
                center = Offset.Zero,
                radius = 1f,
            )
        }
        return haloBrush
    }
}

private fun buildNormalizedNotchedPetalPath(): Path = Path().apply {
    // Origin (0, 0) at petal base, tip pointing outward along -Y, normalized to length 1f
    moveTo(0f, 0f)
    cubicTo(-0.34f, -0.18f, -0.44f, -0.66f, -0.20f, -0.96f)
    cubicTo(-0.11f, -1.03f, -0.04f, -0.95f, 0f, -0.84f)
    cubicTo(0.04f, -0.95f, 0.11f, -1.03f, 0.20f, -0.96f)
    cubicTo(0.44f, -0.66f, 0.34f, -0.18f, 0f, 0f)
    close()
}

private fun smoothstep01(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

@Composable
fun HanabiraWaveSeekBar(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    isPlaying: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onValueChangeStarted: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") accentColor: Color = HanabiraTokens.PorcelainSakura,
    inactiveTrackColor: Color = HanabiraTokens.SumiTwig,
    progressFractionProvider: (() -> Float)? = null,
) {
    val context = LocalContext.current
    val localDensity = LocalDensity.current
    val pxPerDp = localDensity.density
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isLifecycleResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val animationsDisabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val rangeSpan = valueRange.endInclusive - valueRange.start
    val externalFraction = if (rangeSpan > 0f) {
        ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
    } else {
        0f
    }

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeStarted by rememberUpdatedState(onValueChangeStarted)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val currentValueRange by rememberUpdatedState(valueRange)
    val currentFractionProvider by rememberUpdatedState(progressFractionProvider)
    val currentExternalFraction by rememberUpdatedState(externalFraction)

    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) HanabiraTokens.ScrubThumbRadiusDp else HanabiraTokens.RestThumbRadiusDp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "HanabiraThumbRadius",
    )

    // Pre-allocated geometry, strokes, brushes, and fixed-size particle pools (zero per-frame allocations)
    val petalPath = remember { buildNormalizedNotchedPetalPath() }
    val wavePath = remember { Path() }
    val waveStroke = remember(localDensity) {
        Stroke(
            width = with(localDensity) { HanabiraTokens.WaveStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val waveGlowStroke = remember(localDensity) {
        Stroke(
            width = with(localDensity) { HanabiraTokens.WaveGlowStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val thumbRimStroke = remember(localDensity) {
        Stroke(width = with(localDensity) { HanabiraTokens.ThumbRimStrokeDp.toPx() })
    }
    val brushCache = remember { HanabiraBrushCache() }
    val sakuraPool = remember { Array(HanabiraTokens.FLOWING_SAKURA_POOL_SIZE) { FlowingSakura() } }
    val pollenPool = remember { Array(HanabiraTokens.POLLEN_SPARK_POOL_SIZE) { PollenSpark() } }
    val random = remember { Random(2026) }

    // Precomputed layout px values
    val trackInsetPx = with(localDensity) { HanabiraTokens.TrackInsetDp.toPx() }
    val wavelengthPx = with(localDensity) { HanabiraTokens.WavelengthDp.toPx() }
    val startTaperPx = with(localDensity) { HanabiraTokens.StartTaperDp.toPx() }
    val endTaperPx = with(localDensity) { HanabiraTokens.EndTaperDp.toPx() }
    val waveStrokePx = with(localDensity) { HanabiraTokens.WaveStrokeWidthDp.toPx() }
    val waveGlowStrokePx = with(localDensity) { HanabiraTokens.WaveGlowStrokeWidthDp.toPx() }
    val unfilledStrokePx = with(localDensity) { HanabiraTokens.UnfilledStrokeWidthDp.toPx() }
    val miniStamenRadiusPx = with(localDensity) { HanabiraTokens.MiniBlossomStamenRadiusDp.toPx() }
    val corridorMarginPx = with(localDensity) { HanabiraTokens.CorridorMarginDp.toPx() }
    val leftEdgeFadePx = with(localDensity) { HanabiraTokens.LeftEdgeFadeWidthDp.toPx() }
    val dragThresholdPx = with(localDensity) { HanabiraTokens.DragBurstThresholdDp.toPx() }

    // Cached canvas geometry for particle spawning
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }
    var canvasHeightPx by remember { mutableFloatStateOf(with(localDensity) { HanabiraTokens.CorridorHeightDp.toPx() }) }

    // Mutable animation states (frame tick triggers Canvas redraw cleanly)
    var wavePhaseRad by remember { mutableFloatStateOf(0f) }
    var currentAmpDp by remember {
        mutableFloatStateOf(if (isPlaying) HanabiraTokens.AMP_IDLE_PLAYING_DP else HanabiraTokens.AMP_REST_DP)
    }
    var energyHaloBoost by remember { mutableFloatStateOf(0f) }
    var spawnCountdownSec by remember { mutableFloatStateOf(0.06f) }
    var hasSeededInitialStream by remember { mutableStateOf(false) }
    var hasActiveParticles by remember { mutableStateOf(false) }
    var frameTick by remember { mutableIntStateOf(0) }
    var lastScrubSpawnNanos by remember { mutableStateOf(0L) }

    fun findFreeSakuraSlot(): FlowingSakura? {
        for (i in 0 until sakuraPool.size) {
            if (!sakuraPool[i].active) return sakuraPool[i]
        }
        return null
    }

    fun findFreePollenSlot(): PollenSpark? {
        for (i in 0 until pollenPool.size) {
            if (!pollenPool[i].active) return pollenPool[i]
        }
        return null
    }

    // Spawn a petal or mini 5-petal blossom directly from (playheadX - 2.dp, centerY) moving LEFTWARD (vx < 0)
    fun spawnPlayheadStreamParticle(fraction: Float, preSeedAgeSec: Float = 0f, preSeedDistancePx: Float = 0f) {
        val width = canvasWidthPx
        val height = canvasHeightPx
        val trackLeft = trackInsetPx
        val trackRight = width - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 8f) return

        val slot = findFreeSakuraSlot() ?: return
        val playheadX = trackLeft + fraction * trackWidth
        val centerY = height * 0.5f

        val isMiniBlossom = random.nextFloat() < 0.25f
        val speedDp = 34f + random.nextFloat() * 34f // 34..68 dp/s leftward!
        val verticalDir = if (random.nextBoolean()) 1f else -1f
        val targetEnvelopeDp = 14f + random.nextFloat() * 5f // ±14..19 dp corridor envelope
        val spawnJitterY = (random.nextFloat() - 0.5f) * 4f * pxPerDp

        slot.active = true
        slot.isMiniBlossom = isMiniBlossom
        slot.x = (playheadX - 2f * pxPerDp - preSeedDistancePx).coerceAtLeast(trackLeft + 2f * pxPerDp)
        slot.baseOffsetY = verticalDir * (targetEnvelopeDp * (0.28f + random.nextFloat() * 0.72f)) * pxPerDp
        slot.y = (centerY + spawnJitterY + if (preSeedAgeSec > 0f) slot.baseOffsetY * 0.55f else 0f)
            .coerceIn(corridorMarginPx, (height - corridorMarginPx).coerceAtLeast(corridorMarginPx))
        slot.vx = -speedDp * pxPerDp // Strictly opposite to playback progress (right -> left)
        slot.vy = verticalDir * (8f + random.nextFloat() * 14f) * pxPerDp
        slot.dragRate = 0.22f
        slot.sizePx = if (isMiniBlossom) {
            (7.0f + random.nextFloat() * 2.5f) * pxPerDp // 7.0..9.5 dp diameter
        } else {
            (5.5f + random.nextFloat() * 3.0f) * pxPerDp // 5.5..8.5 dp petal length
        }
        slot.life = 1.4f + random.nextFloat() * 0.8f
        slot.age = preSeedAgeSec.coerceIn(0f, slot.life * 0.65f)
        slot.rollDeg = random.nextFloat() * 360f
        slot.rollSpeedDeg = if (isMiniBlossom) {
            (if (random.nextBoolean()) 1f else -1f) * (24f + random.nextFloat() * 32f)
        } else {
            (if (random.nextBoolean()) 1f else -1f) * (58f + random.nextFloat() * 78f)
        }
        slot.pitchRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.pitchSpeedRad = 2.2f + random.nextFloat() * 2.8f
        slot.swayPhase = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.swayFreqRad = 2.6f + random.nextFloat() * 1.8f
        slot.swayAmpPx = (5.0f + random.nextFloat() * 6.0f) * pxPerDp
        slot.isIvory = random.nextFloat() < 0.42f
        hasActiveParticles = true
    }

    // Pre-seed 5 staggered leftward particles when playback starts/mounts past 12%
    fun seedInitialStreamIfNeeded(fraction: Float) {
        if (hasSeededInitialStream || animationsDisabled || !isPlaying || fraction <= 0.12f) return
        val trackLeft = trackInsetPx
        val trackRight = canvasWidthPx - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 16f) return

        val filledSpan = fraction * trackWidth
        val maxSeedDist = (filledSpan * 0.72f).coerceAtMost(130f * pxPerDp)
        for (i in 0 until 5) {
            val stepFrac = (i + 0.4f) / 5.2f
            val distPx = stepFrac * maxSeedDist
            val ageSec = 0.20f + stepFrac * 0.85f
            spawnPlayheadStreamParticle(fraction = fraction, preSeedAgeSec = ageSec, preSeedDistancePx = distPx)
        }
        hasSeededInitialStream = true
    }

    // Tactile wind-stream burst opposite to horizontal drag direction + Kintsugi Gold pollen sparks
    fun spawnScrubWindBurst(fraction: Float, dragDeltaX: Float) {
        if (animationsDisabled) return
        val nowNanos = System.nanoTime()
        if (nowNanos - lastScrubSpawnNanos < 38_000_000L) return
        lastScrubSpawnNanos = nowNanos

        val width = canvasWidthPx
        val height = canvasHeightPx
        val trackLeft = trackInsetPx
        val trackRight = width - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 1f) return

        val playheadX = trackLeft + fraction * trackWidth
        val centerY = height * 0.5f
        // Drag right -> burst flies left (-1); drag left -> burst flies right (+1)
        val dir = if (dragDeltaX >= 0f) -1f else 1f
        val petalCount = if (abs(dragDeltaX) > 6f * pxPerDp) 2 else 1

        for (i in 0 until petalCount) {
            val slot = findFreeSakuraSlot() ?: break
            val isMiniBlossom = random.nextFloat() < 0.28f
            val speedDp = 90f + random.nextFloat() * 50f // 90..140 dp/s opposite to drag
            val verticalDir = if (random.nextBoolean()) 1f else -1f

            slot.active = true
            slot.isMiniBlossom = isMiniBlossom
            slot.x = playheadX + dir * (2f + random.nextFloat() * 3f) * pxPerDp
            slot.y = (centerY + (random.nextFloat() - 0.5f) * 6f * pxPerDp)
                .coerceIn(corridorMarginPx, (height - corridorMarginPx).coerceAtLeast(corridorMarginPx))
            slot.baseOffsetY = verticalDir * (12f + random.nextFloat() * 7f) * pxPerDp
            slot.vx = dir * speedDp * pxPerDp
            slot.vy = (random.nextFloat() - 0.5f) * 58f * pxPerDp
            slot.dragRate = 1.6f
            slot.sizePx = if (isMiniBlossom) {
                (7.0f + random.nextFloat() * 2.5f) * pxPerDp
            } else {
                (5.5f + random.nextFloat() * 3.0f) * pxPerDp
            }
            slot.age = 0f
            slot.life = 0.70f + random.nextFloat() * 0.45f
            slot.rollDeg = random.nextFloat() * 360f
            slot.rollSpeedDeg = (if (random.nextBoolean()) 1f else -1f) * (120f + random.nextFloat() * 140f)
            slot.pitchRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
            slot.pitchSpeedRad = 3.5f + random.nextFloat() * 4.0f
            slot.swayPhase = random.nextFloat() * HanabiraTokens.TWO_PI_F
            slot.swayFreqRad = 3.8f + random.nextFloat() * 2.0f
            slot.swayAmpPx = (4.0f + random.nextFloat() * 4.0f) * pxPerDp
            slot.isIvory = random.nextFloat() < 0.40f
            hasActiveParticles = true
        }

        // 1–2 Kintsugi Gold pollen sparks (1.5..2.2 dp diameter -> 0.75..1.1 dp radius)
        val sparkCount = if (abs(dragDeltaX) > 6f * pxPerDp) 2 else 1
        for (i in 0 until sparkCount) {
            val spark = findFreePollenSlot() ?: break
            val speedDp = 90f + random.nextFloat() * 50f
            spark.active = true
            spark.x = playheadX + dir * (1f + random.nextFloat() * 2f) * pxPerDp
            spark.y = (centerY + (random.nextFloat() - 0.5f) * 6f * pxPerDp)
                .coerceIn(corridorMarginPx, (height - corridorMarginPx).coerceAtLeast(corridorMarginPx))
            spark.vx = dir * speedDp * pxPerDp
            spark.vy = (random.nextFloat() - 0.5f) * 64f * pxPerDp
            spark.radiusPx = (0.75f + random.nextFloat() * 0.35f) * pxPerDp
            spark.age = 0f
            spark.life = 0.38f + random.nextFloat() * 0.24f
            hasActiveParticles = true
        }
    }

    // Reset pre-seed latch whenever playback pauses so resuming at fraction > 0.12f seeds fresh gracefully
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            hasSeededInitialStream = false
        }
    }

    // Main animation loop: exits completely when paused, idle, flat, and particle-free (0% idle CPU drain)
    LaunchedEffect(isPlaying, isDragging, hasActiveParticles, animationsDisabled, isLifecycleResumed) {
        if (!isLifecycleResumed) return@LaunchedEffect

        val targetAmpDp = when {
            animationsDisabled -> if (isPlaying || isDragging) HanabiraTokens.AMP_IDLE_PLAYING_DP else HanabiraTokens.AMP_REST_DP
            isDragging -> HanabiraTokens.AMP_SCRUB_PLAYING_DP
            isPlaying -> HanabiraTokens.AMP_IDLE_PLAYING_DP
            else -> HanabiraTokens.AMP_REST_DP
        }

        if (animationsDisabled) {
            currentAmpDp = targetAmpDp
            energyHaloBoost = 0f
            frameTick++
            return@LaunchedEffect
        }

        if (!isPlaying && !isDragging && currentAmpDp < 0.01f && !hasActiveParticles) {
            currentAmpDp = 0f
            energyHaloBoost = 0f
            frameTick++
            return@LaunchedEffect
        }

        var lastNanos = 0L
        while (true) {
            var shouldExit = false
            withFrameNanos { nowNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = nowNanos

                // Exponential amplitude settle (~300ms to 95%)
                val alpha = 1f - exp(-dt / HanabiraTokens.AMP_SETTLE_TAU_SEC)
                currentAmpDp += (targetAmpDp - currentAmpDp) * alpha
                if (abs(currentAmpDp - targetAmpDp) < 0.01f) {
                    currentAmpDp = targetAmpDp
                }

                // Wave phase glide while playing
                if (isPlaying) {
                    wavePhaseRad = (wavePhaseRad + dt * HanabiraTokens.WAVE_PHASE_SPEED_RAD) % HanabiraTokens.TWO_PI_F
                }

                // Passive audio energy read ONLY if visualizer tap is already live (never acquires tap!)
                val targetHaloBoost = if (isPlaying && OzoneAudioEnergyBus.visualizerTapActive) {
                    val snap = OzoneAudioEnergyBus.readSnapshot()
                    if (snap.isLive) (snap.overall.coerceIn(0f, 1f) * 0.08f) else 0f
                } else {
                    0f
                }
                energyHaloBoost += (targetHaloBoost - energyHaloBoost) * (1f - exp(-dt * 10f))

                // Continuous backward stream spawning from playhead point (every 170ms..240ms while playing)
                if (isPlaying && canvasWidthPx > 2f) {
                    val activeFrac = if (isDragging) {
                        dragFraction
                    } else {
                        currentFractionProvider?.invoke()?.coerceIn(0f, 1f) ?: currentExternalFraction
                    }
                    seedInitialStreamIfNeeded(activeFrac)

                    spawnCountdownSec -= dt
                    if (spawnCountdownSec <= 0f) {
                        spawnPlayheadStreamParticle(activeFrac)
                        spawnCountdownSec = 0.17f + random.nextFloat() * 0.07f
                    }
                }

                // Update flowing sakura petals & mini blossoms
                var anyActive = false
                val minY = corridorMarginPx
                val maxY = (canvasHeightPx - corridorMarginPx).coerceAtLeast(minY)
                val trackLeft = trackInsetPx
                val trackRight = (canvasWidthPx - trackInsetPx).coerceAtLeast(trackLeft + 1f)

                for (i in 0 until sakuraPool.size) {
                    val p = sakuraPool[i]
                    if (!p.active) continue
                    p.age += dt
                    if (p.age >= p.life || p.x < trackLeft - 6f * pxPerDp || p.x > trackRight + 6f * pxPerDp) {
                        p.active = false
                        continue
                    }
                    anyActive = true
                    val dragFactor = exp(-dt * p.dragRate)
                    p.vx *= dragFactor
                    p.vy *= exp(-dt * 1.4f)
                    p.x += p.vx * dt
                    p.y += p.vy * dt + sin(p.age * p.swayFreqRad + p.swayPhase) * p.swayAmpPx * dt
                    if (p.y < minY) p.y = minY else if (p.y > maxY) p.y = maxY
                    p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                    p.pitchRad = (p.pitchRad + p.pitchSpeedRad * dt) % HanabiraTokens.TWO_PI_F
                }

                // Update scrub Kintsugi Gold pollen sparks
                for (i in 0 until pollenPool.size) {
                    val s = pollenPool[i]
                    if (!s.active) continue
                    s.age += dt
                    if (s.age >= s.life || s.x < trackLeft - 4f * pxPerDp || s.x > trackRight + 4f * pxPerDp) {
                        s.active = false
                        continue
                    }
                    anyActive = true
                    val dragFactor = exp(-dt * 2.4f)
                    s.vx *= dragFactor
                    s.vy *= dragFactor
                    s.x += s.vx * dt
                    s.y += s.vy * dt
                    if (s.y < minY) s.y = minY else if (s.y > maxY) s.y = maxY
                }

                hasActiveParticles = anyActive
                frameTick++

                if (!isPlaying && !isDragging && currentAmpDp < 0.01f && !anyActive) {
                    currentAmpDp = 0f
                    energyHaloBoost = 0f
                    shouldExit = true
                }
            }
            if (shouldExit) break
        }
    }

    val accessibilityFraction = if (isDragging) dragFraction else externalFraction

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(HanabiraTokens.CorridorHeightDp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(accessibilityFraction, 0f..1f)
            }
            .then(
                if (enabled) {
                    Modifier.pointerInput(enabled, valueRange) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val width = size.width.toFloat()
                            val trackLeft = trackInsetPx
                            val trackRight = width - trackInsetPx
                            val trackWidth = trackRight - trackLeft
                            if (trackWidth <= 1f) return@awaitEachGesture

                            val range = currentValueRange
                            val span = range.endInclusive - range.start
                            val startFrac = ((down.position.x - trackLeft) / trackWidth).coerceIn(0f, 1f)
                            down.consume()

                            isDragging = true
                            dragFraction = startFrac
                            runCatching {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            currentOnValueChangeStarted?.invoke()
                            if (span > 0f) {
                                currentOnValueChange((range.start + startFrac * span).coerceIn(range))
                            }

                            var currentPointerId = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == currentPointerId }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                currentPointerId = change.id

                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }

                                val deltaX = change.positionChange().x
                                val nextFrac = ((change.position.x - trackLeft) / trackWidth).coerceIn(0f, 1f)
                                change.consume()
                                dragFraction = nextFrac

                                if (span > 0f) {
                                    currentOnValueChange((range.start + nextFrac * span).coerceIn(range))
                                }

                                if (abs(deltaX) > dragThresholdPx) {
                                    spawnScrubWindBurst(nextFrac, deltaX)
                                }
                            }

                            isDragging = false
                            runCatching {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            currentOnValueChangeFinished?.invoke()
                        }
                    }
                } else {
                    Modifier
                }
            ),
    ) {
        // Read frameTick so Compose invalidates draw phase on each animation frame
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick

        val width = size.width
        val height = size.height
        canvasWidthPx = width
        canvasHeightPx = height

        val trackLeft = trackInsetPx
        val trackRight = width - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 1f || height <= 1f) return@Canvas

        val fraction = if (isDragging) {
            dragFraction
        } else {
            currentFractionProvider?.invoke()?.coerceIn(0f, 1f) ?: currentExternalFraction
        }
        val playheadX = trackLeft + fraction * trackWidth
        val centerY = height * 0.5f

        // 1. Bold unfilled straight track (Sumi Twig @ 0.52f, 4.0.dp)
        if (trackRight > playheadX + 0.5f) {
            drawLine(
                color = inactiveTrackColor,
                start = Offset(playheadX, centerY),
                end = Offset(trackRight, centerY),
                strokeWidth = unfilledStrokePx,
                cap = StrokeCap.Round,
            )
        }

        // 2. Thick living sine wave filled track (5.5.dp + subtle 9.0.dp under-glow)
        val filledSpan = playheadX - trackLeft
        if (filledSpan > 1f) {
            val ampPx = currentAmpDp * this.density
            val brush = brushCache.getWaveBrush(trackLeft, playheadX)

            if (ampPx <= 0.15f) {
                drawLine(
                    color = HanabiraTokens.WaveUnderGlow,
                    start = Offset(trackLeft, centerY),
                    end = Offset(playheadX, centerY),
                    strokeWidth = waveGlowStrokePx,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    brush = brush,
                    start = Offset(trackLeft, centerY),
                    end = Offset(playheadX, centerY),
                    strokeWidth = waveStrokePx,
                    cap = StrokeCap.Round,
                )
            } else {
                wavePath.reset()
                val k = HanabiraTokens.TWO_PI_F / wavelengthPx
                val stepPx = 2.dp.toPx().coerceAtLeast(1.5f)
                var x = trackLeft
                var first = true
                while (x <= playheadX) {
                    val distStart = x - trackLeft
                    val distEnd = playheadX - x
                    val startTaper = smoothstep01(distStart / startTaperPx)
                    val endTaper = smoothstep01(distEnd / endTaperPx)
                    val y = centerY + sin(distStart * k - wavePhaseRad) * ampPx * startTaper * endTaper
                    if (first) {
                        wavePath.moveTo(x, y)
                        first = false
                    } else {
                        wavePath.lineTo(x, y)
                    }
                    if (x == playheadX) break
                    x = (x + stepPx).coerceAtMost(playheadX)
                }
                // Soft porcelain under-glow (9.0.dp @ 0.16f)
                drawPath(
                    path = wavePath,
                    color = HanabiraTokens.WaveUnderGlow,
                    style = waveGlowStroke,
                )
                // Main thick porcelain wave gradient (5.5.dp)
                drawPath(
                    path = wavePath,
                    brush = brush,
                    style = waveStroke,
                )
            }
        }

        // 3. Opposite-direction drifting sakura petals & mini 5-petal blossoms (pre-allocated pool)
        for (i in 0 until sakuraPool.size) {
            val p = sakuraPool[i]
            if (!p.active) continue
            val t = (p.age / p.life).coerceIn(0f, 1f)
            val bloomFactor = (p.age / HanabiraTokens.BLOOM_IN_SEC).coerceIn(0f, 1f)
            val lifeFade = when {
                t > 0.55f -> (1f - t) / 0.45f
                else -> 1f
            }
            val leftFade = smoothstep01((p.x - trackLeft) / leftEdgeFadePx)
            val alpha = HanabiraTokens.PEAK_SAKURA_ALPHA * bloomFactor * lifeFade * leftFade
            if (alpha <= 0.01f) continue

            val scalePop = 0.35f + 0.65f * bloomFactor
            val color = if (p.isIvory) HanabiraTokens.MoonlightIvory else HanabiraTokens.PorcelainSakura

            if (p.isMiniBlossom) {
                drawMiniSakuraBlossom(
                    petalPath = petalPath,
                    cx = p.x,
                    cy = p.y,
                    petalRadiusPx = p.sizePx * 0.5f * scalePop,
                    stamenRadiusPx = miniStamenRadiusPx * scalePop,
                    rotationDeg = p.rollDeg,
                    petalColor = color,
                    alpha = alpha,
                )
            } else {
                val pitchScale = 0.30f + 0.70f * abs(cos(p.pitchRad))
                drawSinglePetal(
                    petalPath = petalPath,
                    cx = p.x,
                    cy = p.y,
                    sizePx = p.sizePx * scalePop,
                    scaleXFactor = pitchScale,
                    rotationDeg = p.rollDeg,
                    color = color,
                    alpha = alpha,
                )
            }
        }

        // 4. Tactile scrub Kintsugi Gold pollen sparks (pre-allocated pool)
        for (i in 0 until pollenPool.size) {
            val s = pollenPool[i]
            if (!s.active) continue
            val t = (s.age / s.life).coerceIn(0f, 1f)
            val fade = (1f - t) * (1f - t)
            val leftFade = smoothstep01((s.x - trackLeft) / leftEdgeFadePx)
            val alpha = 0.92f * fade * leftFade
            if (alpha <= 0.01f) continue
            drawCircle(
                color = HanabiraTokens.KintsugiGold.copy(alpha = alpha),
                radius = s.radiusPx * (1f - t * 0.35f),
                center = Offset(s.x, s.y),
            )
        }

        // 5. Minimal luminous playhead orb (NO flower stuck on tip!)
        val thumbRadiusPx = thumbRadiusDp.toPx()
        val baseHaloAlpha = if (isDragging) 0.34f else 0.22f
        val haloAlpha = (baseHaloAlpha + energyHaloBoost).coerceIn(0f, 0.42f)
        val haloRadiusPx = thumbRadiusPx * 2.1f

        withTransform({
            translate(left = playheadX, top = centerY)
            scale(scaleX = haloRadiusPx, scaleY = haloRadiusPx, pivot = Offset.Zero)
        }) {
            drawCircle(
                brush = brushCache.getHaloBrush(haloAlpha),
                radius = 1f,
                center = Offset.Zero,
            )
        }

        drawCircle(
            color = HanabiraTokens.MoonlightIvory,
            radius = thumbRadiusPx,
            center = Offset(playheadX, centerY),
        )
        drawCircle(
            color = HanabiraTokens.ThumbRimHighlight,
            radius = thumbRadiusPx,
            center = Offset(playheadX, centerY),
            style = thumbRimStroke,
        )
    }
}

private fun DrawScope.drawSinglePetal(
    petalPath: Path,
    cx: Float,
    cy: Float,
    sizePx: Float,
    scaleXFactor: Float,
    rotationDeg: Float,
    color: Color,
    alpha: Float,
) {
    withTransform({
        translate(left = cx, top = cy)
        rotate(degrees = rotationDeg, pivot = Offset.Zero)
        scale(scaleX = sizePx * scaleXFactor, scaleY = sizePx, pivot = Offset.Zero)
    }) {
        drawPath(
            path = petalPath,
            color = color,
            alpha = alpha,
        )
    }
}

private fun DrawScope.drawMiniSakuraBlossom(
    petalPath: Path,
    cx: Float,
    cy: Float,
    petalRadiusPx: Float,
    stamenRadiusPx: Float,
    rotationDeg: Float,
    petalColor: Color,
    alpha: Float,
) {
    withTransform({
        translate(left = cx, top = cy)
        rotate(degrees = rotationDeg, pivot = Offset.Zero)
    }) {
        for (i in 0 until 5) {
            withTransform({
                rotate(degrees = HanabiraTokens.PetalAnglesDeg[i], pivot = Offset.Zero)
                scale(scaleX = petalRadiusPx, scaleY = petalRadiusPx, pivot = Offset.Zero)
            }) {
                drawPath(
                    path = petalPath,
                    color = petalColor,
                    alpha = alpha,
                )
            }
        }
        drawCircle(
            color = HanabiraTokens.KintsugiGold,
            radius = stamenRadiusPx,
            center = Offset.Zero,
            alpha = alpha,
        )
    }
}
