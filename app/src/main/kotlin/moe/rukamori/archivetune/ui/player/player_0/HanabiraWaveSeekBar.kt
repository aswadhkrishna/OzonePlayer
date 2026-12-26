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
import androidx.compose.ui.graphics.lerp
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
    val SumiTwig: Color = Color(0xFF493D41).copy(alpha = 0.45f)
    val MutedUme: Color = Color(0xFFB46E7B)
    val PorcelainSakura: Color = Color(0xFFF1BAC6)
    val MoonlightIvory: Color = Color(0xFFFAF5F0)
    val KintsugiGold: Color = Color(0xFFE6C478)
    val WaveTipHighlight: Color = lerp(PorcelainSakura, MoonlightIvory, 0.35f)

    val TrackInsetDp = 10.dp
    val CorridorHeightDp = 44.dp
    val WaveStrokeWidthDp = 3.2.dp
    val UnfilledStrokeWidthDp = 2.5.dp
    val WavelengthDp = 24.dp
    val StartTaperDp = 8.dp
    val EndTaperDp = 10.dp
    val RestBlossomRadiusDp = 6.5.dp
    val ScrubBlossomRadiusDp = 8.5.dp
    val StamenCenterRadiusDp = 1.8.dp
    val StamenTipRadiusDp = 0.7.dp
    val StamenRingRadiusDp = 3.0.dp
    val CorridorMarginDp = 4.dp

    const val WAVE_PHASE_SPEED_RAD = 2.4f
    const val BLOSSOM_SPIN_DEG_PER_SEC = 12f
    const val AMP_IDLE_PLAYING_DP = 3.8f
    const val AMP_SCRUB_PLAYING_DP = 4.8f
    const val AMP_REST_DP = 0.0f
    const val AMP_SETTLE_TAU_SEC = 0.11f // ~320ms to 95% settle
    const val TWO_PI_F = (2.0 * PI).toFloat()

    const val WAVE_PETAL_POOL_SIZE = 14
    const val SCRUB_PARTICLE_POOL_SIZE = 16

    // Precomputed unit directions for 5 evenly spaced petals (0, 72, 144, 216, 288 deg)
    val PetalAnglesDeg = floatArrayOf(0f, 72f, 144f, 216f, 288f)
    val StamenAnglesRad = FloatArray(5) { idx ->
        ((idx * 72f - 90f) * (PI / 180.0)).toFloat()
    }
    val StamenCos = FloatArray(5) { idx -> cos(StamenAnglesRad[idx]) }
    val StamenSin = FloatArray(5) { idx -> sin(StamenAnglesRad[idx]) }
}

private class WavePetal {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var sizePx: Float = 0f
    var age: Float = 0f
    var life: Float = 1f
    var rollDeg: Float = 0f
    var rollSpeedDeg: Float = 0f
    var pitchRad: Float = 0f
    var pitchSpeedRad: Float = 0f
    var swayPhase: Float = 0f
    var swayAmpPx: Float = 0f
    var isIvory: Boolean = false
}

private class ScrubParticle {
    var active: Boolean = false
    var isGoldPollen: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var sizePx: Float = 0f
    var age: Float = 0f
    var life: Float = 0.5f
    var rollDeg: Float = 0f
    var rollSpeedDeg: Float = 0f
    var pitchRad: Float = 0f
    var pitchSpeedRad: Float = 0f
    var isIvory: Boolean = false
}

private class HanabiraBrushCache {
    var lastGradLeft: Float = Float.NaN
    var lastGradRight: Float = Float.NaN
    var waveBrush: Brush = Brush.horizontalGradient(
        colors = listOf(HanabiraTokens.MutedUme, HanabiraTokens.PorcelainSakura, HanabiraTokens.WaveTipHighlight),
        startX = 0f,
        endX = 1f,
    )

    var lastHaloAlpha: Float = Float.NaN
    var haloBrush: Brush = Brush.radialGradient(
        colors = listOf(
            HanabiraTokens.PorcelainSakura.copy(alpha = 0.18f),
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
                0.72f to HanabiraTokens.PorcelainSakura,
                1.0f to HanabiraTokens.WaveTipHighlight,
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
    val density = LocalDensity.current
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

    val blossomRadiusDp by animateDpAsState(
        targetValue = if (isDragging) HanabiraTokens.ScrubBlossomRadiusDp else HanabiraTokens.RestBlossomRadiusDp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "HanabiraBlossomRadius",
    )

    // Pre-allocated geometry, strokes, brushes, and fixed-size particle pools (zero per-frame allocations)
    val petalPath = remember { buildNormalizedNotchedPetalPath() }
    val wavePath = remember { Path() }
    val waveStroke = remember(density) {
        Stroke(
            width = with(density) { HanabiraTokens.WaveStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val brushCache = remember { HanabiraBrushCache() }
    val wavePetalPool = remember { Array(HanabiraTokens.WAVE_PETAL_POOL_SIZE) { WavePetal() } }
    val scrubParticlePool = remember { Array(HanabiraTokens.SCRUB_PARTICLE_POOL_SIZE) { ScrubParticle() } }
    val random = remember { Random(2026) }

    // Precomputed layout px values
    val trackInsetPx = with(density) { HanabiraTokens.TrackInsetDp.toPx() }
    val wavelengthPx = with(density) { HanabiraTokens.WavelengthDp.toPx() }
    val startTaperPx = with(density) { HanabiraTokens.StartTaperDp.toPx() }
    val endTaperPx = with(density) { HanabiraTokens.EndTaperDp.toPx() }
    val unfilledStrokePx = with(density) { HanabiraTokens.UnfilledStrokeWidthDp.toPx() }
    val stamenCenterPx = with(density) { HanabiraTokens.StamenCenterRadiusDp.toPx() }
    val stamenTipPx = with(density) { HanabiraTokens.StamenTipRadiusDp.toPx() }
    val stamenRingPx = with(density) { HanabiraTokens.StamenRingRadiusDp.toPx() }
    val corridorMarginPx = with(density) { HanabiraTokens.CorridorMarginDp.toPx() }
    val dragThresholdPx = with(density) { 3.dp.toPx() }

    // Cached canvas geometry for drag particle spawning
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }
    var canvasHeightPx by remember { mutableFloatStateOf(with(density) { HanabiraTokens.CorridorHeightDp.toPx() }) }

    // Mutable animation states (frame tick triggers Canvas redraw cleanly)
    var wavePhaseRad by remember { mutableFloatStateOf(0f) }
    var currentAmpDp by remember {
        mutableFloatStateOf(if (isPlaying) HanabiraTokens.AMP_IDLE_PLAYING_DP else HanabiraTokens.AMP_REST_DP)
    }
    var blossomAngleDeg by remember { mutableFloatStateOf(0f) }
    var blossomSpinBoostDeg by remember { mutableFloatStateOf(0f) }
    var energyHaloBoost by remember { mutableFloatStateOf(0f) }
    var spawnCountdownSec by remember { mutableFloatStateOf(1.2f) }
    var hasActiveParticles by remember { mutableStateOf(false) }
    var frameTick by remember { mutableIntStateOf(0) }
    var lastScrubSpawnNanos by remember { mutableStateOf(0L) }

    // Local helper to spawn a wave-wake petal without allocating
    fun spawnWavePetal(fraction: Float) {
        val width = canvasWidthPx
        val height = canvasHeightPx
        val trackLeft = trackInsetPx
        val trackRight = width - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 4f || fraction <= 0.04f) return

        var slot: WavePetal? = null
        for (i in 0 until wavePetalPool.size) {
            if (!wavePetalPool[i].active) {
                slot = wavePetalPool[i]
                break
            }
        }
        if (slot == null) return

        val playheadX = trackLeft + fraction * trackWidth
        val filledSpan = (playheadX - trackLeft).coerceAtLeast(1f)
        // Bias spawn gently toward active half near playhead
        val u = random.nextFloat()
        val biased = 1f - (1f - u) * (1f - u)
        val spawnX = trackLeft + biased * filledSpan
        val centerY = height * 0.5f
        val ampPx = currentAmpDp * density.density
        val k = HanabiraTokens.TWO_PI_F / wavelengthPx
        val waveY = centerY + sin((spawnX - trackLeft) * k - wavePhaseRad) * ampPx

        slot.active = true
        slot.x = spawnX
        slot.y = waveY
        slot.vx = -(6f + random.nextFloat() * 10f) * density.density
        slot.vy = (if (random.nextBoolean()) -1f else 1f) * (3.5f + random.nextFloat() * 5.5f) * density.density
        slot.sizePx = (4.0f + random.nextFloat() * 1.5f) * density.density
        slot.age = 0f
        slot.life = 1.8f + random.nextFloat() * 0.8f
        slot.rollDeg = random.nextFloat() * 360f
        slot.rollSpeedDeg = (if (random.nextBoolean()) 1f else -1f) * (38f + random.nextFloat() * 52f)
        slot.pitchRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.pitchSpeedRad = 1.8f + random.nextFloat() * 2.2f
        slot.swayPhase = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.swayAmpPx = (2.0f + random.nextFloat() * 2.5f) * density.density
        slot.isIvory = random.nextBoolean()
        hasActiveParticles = true
    }

    // Local helper to spawn scrub petal + gold pollen burst without allocating
    fun spawnScrubBurst(fraction: Float, dragDeltaX: Float) {
        if (animationsDisabled) return
        val nowNanos = System.nanoTime()
        if (nowNanos - lastScrubSpawnNanos < 42_000_000L) return
        lastScrubSpawnNanos = nowNanos

        val width = canvasWidthPx
        val height = canvasHeightPx
        val trackLeft = trackInsetPx
        val trackRight = width - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 1f) return

        val playheadX = trackLeft + fraction * trackWidth
        val centerY = height * 0.5f
        val dir = if (dragDeltaX >= 0f) -1f else 1f
        val speedScale = (abs(dragDeltaX) / (12f * density.density)).coerceIn(0.6f, 2.0f)

        val petalsToSpawn = if (abs(dragDeltaX) > 7f * density.density) 2 else 1
        var spawnedPetals = 0
        var spawnedGold = false

        for (i in 0 until scrubParticlePool.size) {
            val p = scrubParticlePool[i]
            if (p.active) continue
            if (spawnedPetals < petalsToSpawn) {
                p.active = true
                p.isGoldPollen = false
                p.x = playheadX + (random.nextFloat() - 0.5f) * 4f * density.density
                p.y = centerY + (random.nextFloat() - 0.5f) * 6f * density.density
                p.vx = dir * (28f + random.nextFloat() * 34f) * speedScale * density.density
                p.vy = (random.nextFloat() - 0.5f) * 44f * density.density
                p.sizePx = (4.5f + random.nextFloat() * 1.7f) * density.density
                p.age = 0f
                p.life = 0.45f + random.nextFloat() * 0.30f
                p.rollDeg = random.nextFloat() * 360f
                p.rollSpeedDeg = (if (random.nextBoolean()) 1f else -1f) * (120f + random.nextFloat() * 140f)
                p.pitchRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
                p.pitchSpeedRad = 3.5f + random.nextFloat() * 4.0f
                p.isIvory = random.nextFloat() < 0.38f
                spawnedPetals++
                hasActiveParticles = true
            } else if (!spawnedGold) {
                p.active = true
                p.isGoldPollen = true
                p.x = playheadX + (random.nextFloat() - 0.5f) * 3f * density.density
                p.y = centerY + (random.nextFloat() - 0.5f) * 5f * density.density
                p.vx = dir * (20f + random.nextFloat() * 38f) * speedScale * density.density
                p.vy = (random.nextFloat() - 0.5f) * 48f * density.density
                p.sizePx = (1.2f + random.nextFloat() * 0.6f) * density.density
                p.age = 0f
                p.life = 0.35f + random.nextFloat() * 0.20f
                p.rollDeg = 0f
                p.rollSpeedDeg = 0f
                p.pitchRad = 0f
                p.pitchSpeedRad = 0f
                p.isIvory = false
                spawnedGold = true
                hasActiveParticles = true
            }
            if (spawnedPetals >= petalsToSpawn && spawnedGold) break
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
            blossomSpinBoostDeg = 0f
            energyHaloBoost = 0f
            frameTick++
            return@LaunchedEffect
        }

        if (!isPlaying && !isDragging && currentAmpDp < 0.01f && !hasActiveParticles && abs(blossomSpinBoostDeg) < 0.5f) {
            currentAmpDp = 0f
            blossomSpinBoostDeg = 0f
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

                // Exponential amplitude settle (~320ms to 95%)
                val alpha = 1f - exp(-dt / HanabiraTokens.AMP_SETTLE_TAU_SEC)
                currentAmpDp += (targetAmpDp - currentAmpDp) * alpha
                if (abs(currentAmpDp - targetAmpDp) < 0.01f) {
                    currentAmpDp = targetAmpDp
                }

                // Phase glide while playing
                if (isPlaying) {
                    wavePhaseRad = (wavePhaseRad + dt * HanabiraTokens.WAVE_PHASE_SPEED_RAD) % HanabiraTokens.TWO_PI_F
                }

                // Blossom rotation: steady 12 deg/sec while playing + damped scrub velocity boost
                val baseSpin = if (isPlaying) HanabiraTokens.BLOSSOM_SPIN_DEG_PER_SEC else 0f
                blossomAngleDeg = (blossomAngleDeg + (baseSpin + blossomSpinBoostDeg) * dt) % 360f
                blossomSpinBoostDeg *= exp(-dt * 5.2f)
                if (abs(blossomSpinBoostDeg) < 0.25f) blossomSpinBoostDeg = 0f

                // Passive audio energy read ONLY if visualizer tap is already live (never acquires tap!)
                val targetHaloBoost = if (isPlaying && OzoneAudioEnergyBus.visualizerTapActive) {
                    val snap = OzoneAudioEnergyBus.readSnapshot()
                    if (snap.isLive) (snap.overall.coerceIn(0f, 1f) * 0.08f) else 0f
                } else {
                    0f
                }
                energyHaloBoost += (targetHaloBoost - energyHaloBoost) * (1f - exp(-dt * 10f))

                // Ambient petal spawn (1 petal every 1.6s..2.4s while playing)
                if (isPlaying) {
                    spawnCountdownSec -= dt
                    if (spawnCountdownSec <= 0f) {
                        val activeFrac = if (isDragging) {
                            dragFraction
                        } else {
                            currentFractionProvider?.invoke()?.coerceIn(0f, 1f) ?: currentExternalFraction
                        }
                        spawnWavePetal(activeFrac)
                        spawnCountdownSec = 1.6f + random.nextFloat() * 0.8f
                    }
                }

                // Update wave-wake petals
                var anyActive = false
                val minY = corridorMarginPx
                val maxY = (canvasHeightPx - corridorMarginPx).coerceAtLeast(minY)
                for (i in 0 until wavePetalPool.size) {
                    val p = wavePetalPool[i]
                    if (!p.active) continue
                    p.age += dt
                    if (p.age >= p.life) {
                        p.active = false
                        continue
                    }
                    anyActive = true
                    p.x += p.vx * dt
                    p.y += p.vy * dt + sin(p.age * 3.1f + p.swayPhase) * p.swayAmpPx * dt
                    if (p.y < minY) p.y = minY else if (p.y > maxY) p.y = maxY
                    p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                    p.pitchRad = (p.pitchRad + p.pitchSpeedRad * dt) % HanabiraTokens.TWO_PI_F
                }

                // Update scrub burst particles (petals + gold pollen)
                for (i in 0 until scrubParticlePool.size) {
                    val p = scrubParticlePool[i]
                    if (!p.active) continue
                    p.age += dt
                    if (p.age >= p.life) {
                        p.active = false
                        continue
                    }
                    anyActive = true
                    val dragFactor = exp(-dt * 3.2f)
                    p.vx *= dragFactor
                    p.vy *= dragFactor
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    if (p.y < minY) p.y = minY else if (p.y > maxY) p.y = maxY
                    if (!p.isGoldPollen) {
                        p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                        p.pitchRad = (p.pitchRad + p.pitchSpeedRad * dt) % HanabiraTokens.TWO_PI_F
                    }
                }

                hasActiveParticles = anyActive
                frameTick++

                if (!isPlaying && !isDragging && currentAmpDp < 0.01f && !anyActive && abs(blossomSpinBoostDeg) < 0.25f) {
                    currentAmpDp = 0f
                    blossomSpinBoostDeg = 0f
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
                                    blossomSpinBoostDeg = (blossomSpinBoostDeg + deltaX * 2.2f).coerceIn(-420f, 420f)
                                    spawnScrubBurst(nextFrac, deltaX)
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

        // 1. Unfilled calm straight track (Sumi Twig)
        if (trackRight > playheadX + 0.5f) {
            drawLine(
                color = inactiveTrackColor,
                start = Offset(playheadX, centerY),
                end = Offset(trackRight, centerY),
                strokeWidth = unfilledStrokePx,
                cap = StrokeCap.Round,
            )
        }

        // 2. Living sine wave filled track (Muted Ume -> Porcelain Sakura -> Ivory hint)
        val filledSpan = playheadX - trackLeft
        if (filledSpan > 1f) {
            val ampPx = currentAmpDp * this.density
            val brush = brushCache.getWaveBrush(trackLeft, playheadX)

            if (ampPx <= 0.15f) {
                drawLine(
                    brush = brush,
                    start = Offset(trackLeft, centerY),
                    end = Offset(playheadX, centerY),
                    strokeWidth = HanabiraTokens.WaveStrokeWidthDp.toPx(),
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
                drawPath(
                    path = wavePath,
                    brush = brush,
                    style = waveStroke,
                )
            }
        }

        // 3. Drifting wave-wake petals (pre-allocated pool, strictly inside 44.dp corridor)
        for (i in 0 until wavePetalPool.size) {
            val p = wavePetalPool[i]
            if (!p.active) continue
            val t = (p.age / p.life).coerceIn(0f, 1f)
            val env = when {
                t < 0.2f -> t / 0.2f
                t > 0.7f -> (1f - t) / 0.3f
                else -> 1f
            }
            val alpha = 0.48f * env
            if (alpha <= 0.01f) continue
            val pitchScale = 0.25f + 0.75f * abs(cos(p.pitchRad))
            val color = if (p.isIvory) HanabiraTokens.MoonlightIvory else HanabiraTokens.PorcelainSakura
            drawSinglePetal(
                petalPath = petalPath,
                cx = p.x,
                cy = p.y,
                sizePx = p.sizePx,
                scaleXFactor = pitchScale,
                rotationDeg = p.rollDeg,
                color = color,
                alpha = alpha,
            )
        }

        // 4. Tactile scrub burst petals + Kintsugi Gold pollen sparks (pre-allocated pool)
        for (i in 0 until scrubParticlePool.size) {
            val p = scrubParticlePool[i]
            if (!p.active) continue
            val t = (p.age / p.life).coerceIn(0f, 1f)
            val fade = (1f - t) * (1f - t)
            if (p.isGoldPollen) {
                val alpha = 0.90f * fade
                if (alpha <= 0.01f) continue
                drawCircle(
                    color = HanabiraTokens.KintsugiGold.copy(alpha = alpha),
                    radius = p.sizePx * (1f - t * 0.35f),
                    center = Offset(p.x, p.y),
                )
            } else {
                val alpha = 0.72f * fade
                if (alpha <= 0.01f) continue
                val pitchScale = 0.25f + 0.75f * abs(cos(p.pitchRad))
                val color = if (p.isIvory) HanabiraTokens.MoonlightIvory else HanabiraTokens.PorcelainSakura
                drawSinglePetal(
                    petalPath = petalPath,
                    cx = p.x,
                    cy = p.y,
                    sizePx = p.sizePx,
                    scaleXFactor = pitchScale,
                    rotationDeg = p.rollDeg,
                    color = color,
                    alpha = alpha,
                )
            }
        }

        // 5. Single focal hero — Procedural rotating 5-petal notched sakura blossom playhead
        val blossomRadiusPx = blossomRadiusDp.toPx()
        val baseHaloAlpha = if (isDragging) 0.28f else 0.18f
        val haloAlpha = (baseHaloAlpha + energyHaloBoost).coerceIn(0f, 0.36f)
        val haloRadiusPx = blossomRadiusPx * 2.0f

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

        withTransform({
            translate(left = playheadX, top = centerY)
            rotate(degrees = blossomAngleDeg, pivot = Offset.Zero)
        }) {
            // Outer porcelain sakura petal layer
            for (i in 0 until 5) {
                withTransform({
                    rotate(degrees = HanabiraTokens.PetalAnglesDeg[i], pivot = Offset.Zero)
                    scale(scaleX = blossomRadiusPx, scaleY = blossomRadiusPx, pivot = Offset.Zero)
                }) {
                    drawPath(path = petalPath, color = HanabiraTokens.PorcelainSakura)
                }
            }
            // Inner moonlight ivory ceramic depth layer (0.62x)
            val innerScale = blossomRadiusPx * 0.62f
            for (i in 0 until 5) {
                withTransform({
                    rotate(degrees = HanabiraTokens.PetalAnglesDeg[i], pivot = Offset.Zero)
                    scale(scaleX = innerScale, scaleY = innerScale, pivot = Offset.Zero)
                }) {
                    drawPath(path = petalPath, color = HanabiraTokens.MoonlightIvory)
                }
            }
            // Kintsugi Gold micro-ring stamen tips (5 tiny dots)
            for (i in 0 until 5) {
                drawCircle(
                    color = HanabiraTokens.KintsugiGold,
                    radius = stamenTipPx,
                    center = Offset(
                        x = HanabiraTokens.StamenCos[i] * stamenRingPx,
                        y = HanabiraTokens.StamenSin[i] * stamenRingPx,
                    ),
                )
            }
            // Kintsugi Gold center stamen dot
            drawCircle(
                color = HanabiraTokens.KintsugiGold,
                radius = stamenCenterPx,
                center = Offset.Zero,
            )
        }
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
