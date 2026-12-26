package moe.rukamori.archivetune.ui.player.player_0

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus

/**
 * Calibrated low-chroma porcelain palette derived from the active track's album artwork.
 */
private data class PorcelainPalette(
    val waveTail: Color,
    val waveBody: Color,
    val auraFilament: Color,
    val orbCore: Color,
    val unfilledTrack: Color,
    val stamenGold: Color,
)

private val FallbackSilverSakuraPalette = PorcelainPalette(
    waveTail = Color(0xFFA79DA4),
    waveBody = Color(0xFFE8CCD3),
    auraFilament = lerp(Color(0xFFE8CCD3), Color.White, 0.38f),
    orbCore = lerp(Color(0xFFE8CCD3), Color(0xFFFAF7F4), 0.76f),
    unfilledTrack = lerp(Color(0xFF3E3F46), Color(0xFFA79DA4), 0.24f).copy(alpha = 0.48f),
    stamenGold = Color(0xFFE6C478),
)

private fun calibratePorcelainPalette(source: Color): PorcelainPalette {
    if (source.alpha <= 0.01f) return FallbackSilverSakuraPalette

    val r = source.red
    val g = source.green
    val b = source.blue
    val cMax = max(r, max(g, b))
    val cMin = min(r, min(g, b))
    val delta = cMax - cMin
    val l = (cMax + cMin) * 0.5f
    val rawSat = if (delta < 1e-4f) {
        0f
    } else {
        delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-4f)
    }

    // Monochrome / greyscale covers gracefully use Moonlight Silver-Sakura
    if (rawSat < 0.08f) return FallbackSilverSakuraPalette

    val rawHue = when {
        delta < 1e-4f -> 0f
        cMax == r -> 60f * (((g - b) / delta) % 6f)
        cMax == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    val h = if (rawHue < 0f) rawHue + 360f else rawHue
    val s = rawSat.coerceIn(0.36f, 0.62f)

    val waveTail = hslToColor(h, (s * 0.85f).coerceIn(0f, 1f), 0.56f)
    val waveBody = hslToColor(h, s, 0.78f)
    val auraFilament = lerp(waveBody, Color.White, 0.38f)
    val orbCore = lerp(waveBody, Color(0xFFFAF7F4), 0.76f)
    val unfilledTrack = lerp(Color(0xFF3E3F46), waveTail, 0.24f).copy(alpha = 0.48f)
    val stamenGold = if (h in 45f..75f) Color(0xFFFFF5E1) else Color(0xFFE6C478)

    return PorcelainPalette(
        waveTail = waveTail,
        waveBody = waveBody,
        auraFilament = auraFilament,
        orbCore = orbCore,
        unfilledTrack = unfilledTrack,
        stamenGold = stamenGold,
    )
}

private fun hslToColor(h: Float, s: Float, l: Float, alpha: Float = 1f): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val hp = ((h % 360f) + 360f) % 360f / 60f
    val x = c * (1f - abs((hp % 2f) - 1f))
    val m = l - c * 0.5f

    val r1: Float
    val g1: Float
    val b1: Float
    when {
        hp < 1f -> { r1 = c; g1 = x; b1 = 0f }
        hp < 2f -> { r1 = x; g1 = c; b1 = 0f }
        hp < 3f -> { r1 = 0f; g1 = c; b1 = x }
        hp < 4f -> { r1 = 0f; g1 = x; b1 = c }
        hp < 5f -> { r1 = x; g1 = 0f; b1 = c }
        else -> { r1 = c; g1 = 0f; b1 = x }
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = alpha.coerceIn(0f, 1f),
    )
}

private object HanabiraTokens {
    val DefaultSakuraAccent: Color = Color(0xFFF1BAC6)

    // Lush, bold proportions inside 50.dp vertical corridor
    val CorridorHeightDp = 50.dp
    val TrackInsetDp = 12.dp
    val WaveStrokeWidthDp = 5.5.dp
    val AuraOuterStrokeWidthDp = 10.0.dp
    val AuraInnerStrokeWidthDp = 7.5.dp
    val FilamentAStrokeWidthDp = 1.35.dp
    val FilamentBStrokeWidthDp = 1.0.dp
    val UnfilledStrokeWidthDp = 4.0.dp
    val WavelengthDp = 26.dp
    val StartTaperDp = 8.dp
    val EndTaperDp = 10.dp

    // Minimal luminous playhead orb (zero flower glued on center dot)
    val RestThumbRadiusDp = 5.5.dp
    val ScrubThumbRadiusDp = 7.5.dp
    val ThumbRimStrokeDp = 1.2.dp

    // Mini blossom stamen & edge-safe corridor margins
    val MiniBlossomStamenRadiusDp = 0.85.dp
    val CorridorMarginDp = 4.dp
    val LeftEdgeFadeWidthDp = 20.dp
    val DragBurstThresholdDp = 2.dp

    const val WAVE_PHASE_SPEED_RAD = 2.5f
    const val AMP_IDLE_PLAYING_DP = 4.6f
    const val AMP_SCRUB_PLAYING_DP = 5.6f
    const val AMP_REST_DP = 0.0f
    const val AMP_SETTLE_TAU_SEC = 0.10f // ~300ms to 95% settle
    const val PULSE_CYCLE_SEC = 2.6f
    const val ORB_PULSE_DURATION_SEC = 0.32f
    const val TWO_PI_F = (2.0 * PI).toFloat()

    // Fixed pre-allocated pools (zero per-frame heap allocations)
    const val FLOWING_SAKURA_POOL_SIZE = 24
    const val POLLEN_SPARK_POOL_SIZE = 14
    const val ORBITER_COUNT = 3

    const val BLOOM_IN_SEC = 0.14f
    const val PEAK_FRONT_ALPHA = 0.92f

    // Precomputed 5-petal angles for mini drifting sakura blossoms
    val PetalAnglesDeg = floatArrayOf(0f, 72f, 144f, 216f, 288f)
}

private class PlayheadOrbiter(
    val rxDp: Float,
    val ryDp: Float,
    tiltDeg: Float,
    val baseSpeedRad: Float,
    val sizeDp: Float,
    val isMiniBlossom: Boolean,
    val useOrbCore: Boolean,
    var angleRad: Float,
) {
    val tiltCos: Float = cos(tiltDeg * (PI / 180.0)).toFloat()
    val tiltSin: Float = sin(tiltDeg * (PI / 180.0)).toFloat()
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var rollDeg: Float = 0f
}

private class FlowingSakura {
    var active: Boolean = false
    var isMiniBlossom: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var vx: Float = 0f
    var orbitAngleRad: Float = 0f
    var orbitOmegaRad: Float = 0f
    var startRadiusPx: Float = 0f
    var endRadiusPx: Float = 0f
    var sizePx: Float = 0f
    var age: Float = 0f
    var life: Float = 2.0f
    var rollDeg: Float = 0f
    var rollSpeedDeg: Float = 0f
    var pitchRad: Float = 0f
    var pitchSpeedRad: Float = 0f
    var isOrbCore: Boolean = false
}

private class PollenSpark {
    var active: Boolean = false
    var useAuraColor: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var radiusPx: Float = 0f
    var age: Float = 0f
    var life: Float = 0.45f
}

private class HanabiraBrushCache {
    private var lastWaveLeft = Float.NaN
    private var lastWaveRight = Float.NaN
    private var lastWaveTail = Color.Unspecified
    private var lastWaveBody = Color.Unspecified
    private var lastOrbCore = Color.Unspecified
    private var waveBrush: Brush = Brush.horizontalGradient(
        0.0f to FallbackSilverSakuraPalette.waveTail,
        0.65f to FallbackSilverSakuraPalette.waveBody,
        1.0f to FallbackSilverSakuraPalette.orbCore,
        startX = 0f,
        endX = 1f,
    )

    private var lastFilALeft = Float.NaN
    private var lastFilARight = Float.NaN
    private var lastFilAColor = Color.Unspecified
    private var lastFilAAlpha = Float.NaN
    private var filABrush: Brush = Brush.horizontalGradient(
        0.0f to Color.Transparent,
        1.0f to FallbackSilverSakuraPalette.auraFilament.copy(alpha = 0.24f),
        startX = 0f,
        endX = 1f,
    )

    private var lastFilBLeft = Float.NaN
    private var lastFilBRight = Float.NaN
    private var lastFilBColor = Color.Unspecified
    private var lastFilBAlpha = Float.NaN
    private var filBBrush: Brush = Brush.horizontalGradient(
        0.0f to Color.Transparent,
        1.0f to FallbackSilverSakuraPalette.orbCore.copy(alpha = 0.16f),
        startX = 0f,
        endX = 1f,
    )

    private var lastHaloColor = Color.Unspecified
    private var lastHaloAlpha = Float.NaN
    private var haloBrush: Brush = Brush.radialGradient(
        colors = listOf(FallbackSilverSakuraPalette.auraFilament.copy(alpha = 0.20f), Color.Transparent),
        center = Offset.Zero,
        radius = 1f,
    )

    fun getWaveBrush(startX: Float, endX: Float, tail: Color, body: Color, core: Color): Brush {
        val safeEnd = endX.coerceAtLeast(startX + 1f)
        if (lastWaveLeft.isNaN() ||
            abs(startX - lastWaveLeft) >= 0.75f ||
            abs(safeEnd - lastWaveRight) >= 0.75f ||
            tail != lastWaveTail ||
            body != lastWaveBody ||
            core != lastOrbCore
        ) {
            lastWaveLeft = startX
            lastWaveRight = safeEnd
            lastWaveTail = tail
            lastWaveBody = body
            lastOrbCore = core
            waveBrush = Brush.horizontalGradient(
                0.0f to tail,
                0.65f to body,
                1.0f to core,
                startX = startX,
                endX = safeEnd,
            )
        }
        return waveBrush
    }

    fun getFilamentABrush(startX: Float, endX: Float, color: Color, alpha: Float): Brush {
        val safeEnd = endX.coerceAtLeast(startX + 1f)
        if (lastFilALeft.isNaN() ||
            abs(startX - lastFilALeft) >= 0.75f ||
            abs(safeEnd - lastFilARight) >= 0.75f ||
            color != lastFilAColor ||
            abs(alpha - lastFilAAlpha) >= 0.005f
        ) {
            lastFilALeft = startX
            lastFilARight = safeEnd
            lastFilAColor = color
            lastFilAAlpha = alpha
            filABrush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.55f to color.copy(alpha = alpha * 0.45f),
                1.0f to color.copy(alpha = alpha),
                startX = startX,
                endX = safeEnd,
            )
        }
        return filABrush
    }

    fun getFilamentBBrush(startX: Float, endX: Float, color: Color, alpha: Float): Brush {
        val safeEnd = endX.coerceAtLeast(startX + 1f)
        if (lastFilBLeft.isNaN() ||
            abs(startX - lastFilBLeft) >= 0.75f ||
            abs(safeEnd - lastFilBRight) >= 0.75f ||
            color != lastFilBColor ||
            abs(alpha - lastFilBAlpha) >= 0.005f
        ) {
            lastFilBLeft = startX
            lastFilBRight = safeEnd
            lastFilBColor = color
            lastFilBAlpha = alpha
            filBBrush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.50f to color.copy(alpha = alpha * 0.42f),
                1.0f to color.copy(alpha = alpha),
                startX = startX,
                endX = safeEnd,
            )
        }
        return filBBrush
    }

    fun getHaloBrush(color: Color, alpha: Float): Brush {
        if (lastHaloAlpha.isNaN() || color != lastHaloColor || abs(alpha - lastHaloAlpha) >= 0.005f) {
            lastHaloColor = color
            lastHaloAlpha = alpha
            haloBrush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = alpha.coerceIn(0f, 1f)), Color.Transparent),
                center = Offset.Zero,
                radius = 1f,
            )
        }
        return haloBrush
    }
}

private fun buildNormalizedNotchedPetalPath(): Path = Path().apply {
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
    artworkAccentColor: Color = HanabiraTokens.DefaultSakuraAccent,
    inactiveTrackColor: Color = Color.Unspecified,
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

    // Artwork-adaptive porcelain palette with smooth 480ms cross-track transitions
    val targetPalette = remember(artworkAccentColor) {
        calibratePorcelainPalette(artworkAccentColor)
    }
    val waveTailColor by animateColorAsState(
        targetValue = targetPalette.waveTail,
        animationSpec = tween(480),
        label = "HanabiraWaveTail",
    )
    val waveBodyColor by animateColorAsState(
        targetValue = targetPalette.waveBody,
        animationSpec = tween(480),
        label = "HanabiraWaveBody",
    )
    val auraFilamentColor by animateColorAsState(
        targetValue = targetPalette.auraFilament,
        animationSpec = tween(480),
        label = "HanabiraAuraFilament",
    )
    val orbCoreColor by animateColorAsState(
        targetValue = targetPalette.orbCore,
        animationSpec = tween(480),
        label = "HanabiraOrbCore",
    )
    val unfilledTrackColor by animateColorAsState(
        targetValue = if (inactiveTrackColor != Color.Unspecified) inactiveTrackColor else targetPalette.unfilledTrack,
        animationSpec = tween(480),
        label = "HanabiraUnfilledTrack",
    )
    val stamenGoldColor by animateColorAsState(
        targetValue = targetPalette.stamenGold,
        animationSpec = tween(480),
        label = "HanabiraStamenGold",
    )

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

    // Pre-allocated geometry, strokes, brushes, and fixed-size pools (zero per-frame heap allocations)
    val petalPath = remember { buildNormalizedNotchedPetalPath() }
    val wavePath = remember { Path() }
    val filamentPathA = remember { Path() }
    val filamentPathB = remember { Path() }
    val pulsePath = remember { Path() }

    val waveStroke = remember(localDensity) {
        Stroke(
            width = with(localDensity) { HanabiraTokens.WaveStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val auraOuterStroke = remember(localDensity) {
        Stroke(
            width = with(localDensity) { HanabiraTokens.AuraOuterStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val auraInnerStroke = remember(localDensity) {
        Stroke(
            width = with(localDensity) { HanabiraTokens.AuraInnerStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val filamentAStroke = remember(localDensity) {
        Stroke(
            width = with(localDensity) { HanabiraTokens.FilamentAStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val filamentBStroke = remember(localDensity) {
        Stroke(
            width = with(localDensity) { HanabiraTokens.FilamentBStrokeWidthDp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val thumbRimStroke = remember(localDensity) {
        Stroke(width = with(localDensity) { HanabiraTokens.ThumbRimStrokeDp.toPx() })
    }

    val brushCache = remember { HanabiraBrushCache() }
    val orbiters = remember {
        Array(HanabiraTokens.ORBITER_COUNT) { idx ->
            when (idx) {
                0 -> PlayheadOrbiter(
                    rxDp = 11.0f, ryDp = 7.5f, tiltDeg = -24f, baseSpeedRad = 1.55f,
                    sizeDp = 4.8f, isMiniBlossom = false, useOrbCore = false, angleRad = 0.4f,
                )
                1 -> PlayheadOrbiter(
                    rxDp = 13.0f, ryDp = 9.0f, tiltDeg = 18f, baseSpeedRad = -1.95f,
                    sizeDp = 5.8f, isMiniBlossom = false, useOrbCore = true, angleRad = 2.6f,
                )
                else -> PlayheadOrbiter(
                    rxDp = 15.0f, ryDp = 10.5f, tiltDeg = -8f, baseSpeedRad = 1.25f,
                    sizeDp = 6.8f, isMiniBlossom = true, useOrbCore = false, angleRad = 4.5f,
                )
            }
        }
    }
    val sakuraPool = remember { Array(HanabiraTokens.FLOWING_SAKURA_POOL_SIZE) { FlowingSakura() } }
    val pollenPool = remember { Array(HanabiraTokens.POLLEN_SPARK_POOL_SIZE) { PollenSpark() } }
    val random = remember { Random(2026) }

    // Precomputed layout px values
    val trackInsetPx = with(localDensity) { HanabiraTokens.TrackInsetDp.toPx() }
    val wavelengthPx = with(localDensity) { HanabiraTokens.WavelengthDp.toPx() }
    val startTaperPx = with(localDensity) { HanabiraTokens.StartTaperDp.toPx() }
    val endTaperPx = with(localDensity) { HanabiraTokens.EndTaperDp.toPx() }
    val waveStrokePx = with(localDensity) { HanabiraTokens.WaveStrokeWidthDp.toPx() }
    val auraOuterPx = with(localDensity) { HanabiraTokens.AuraOuterStrokeWidthDp.toPx() }
    val auraInnerPx = with(localDensity) { HanabiraTokens.AuraInnerStrokeWidthDp.toPx() }
    val unfilledStrokePx = with(localDensity) { HanabiraTokens.UnfilledStrokeWidthDp.toPx() }
    val miniStamenRadiusPx = with(localDensity) { HanabiraTokens.MiniBlossomStamenRadiusDp.toPx() }
    val corridorMarginPx = with(localDensity) { HanabiraTokens.CorridorMarginDp.toPx() }
    val leftEdgeFadePx = with(localDensity) { HanabiraTokens.LeftEdgeFadeWidthDp.toPx() }
    val dragThresholdPx = with(localDensity) { HanabiraTokens.DragBurstThresholdDp.toPx() }

    // Cached canvas geometry for particle spawning
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }
    var canvasHeightPx by remember { mutableFloatStateOf(with(localDensity) { HanabiraTokens.CorridorHeightDp.toPx() }) }

    // Mutable animation states (frameTick invalidates Canvas cleanly)
    var wavePhaseRad by remember { mutableFloatStateOf(0f) }
    var filamentPhaseA by remember { mutableFloatStateOf(0f) }
    var filamentPhaseB by remember { mutableFloatStateOf(1.9f) }
    var currentAmpDp by remember {
        mutableFloatStateOf(if (isPlaying) HanabiraTokens.AMP_IDLE_PLAYING_DP else HanabiraTokens.AMP_REST_DP)
    }
    var orbiterSpinBoost by remember { mutableFloatStateOf(0f) }
    var orbiterRadiusScale by remember { mutableFloatStateOf(1f) }
    var orbiterAlphaScale by remember { mutableFloatStateOf(if (isPlaying) 1f else 0.25f) }
    var pulseU by remember { mutableFloatStateOf(0f) }
    var orbPulseTimer by remember { mutableFloatStateOf(0f) }
    var energyHaloBoost by remember { mutableFloatStateOf(0f) }
    var spawnCountdownSec by remember { mutableFloatStateOf(0.08f) }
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

    // Spawn a 3D helical petal or mini blossom directly from (playheadX - 2.dp, centerY) moving LEFTWARD
    fun spawnHelicalSakura(fraction: Float, preSeedAgeSec: Float = 0f, preSeedDistPx: Float = 0f) {
        val trackLeft = trackInsetPx
        val trackRight = canvasWidthPx - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 8f) return

        val slot = findFreeSakuraSlot() ?: return
        val playheadX = trackLeft + fraction * trackWidth
        val centerY = canvasHeightPx * 0.5f

        val isMiniBlossom = random.nextFloat() < 0.28f
        val speedDp = 32f + random.nextFloat() * 28f // 32..60 dp/s strictly leftward
        val omegaDir = if (random.nextBoolean()) 1f else -1f

        slot.active = true
        slot.isMiniBlossom = isMiniBlossom
        slot.x = (playheadX - 2f * pxPerDp - preSeedDistPx).coerceAtLeast(trackLeft + 2f * pxPerDp)
        slot.vx = -speedDp * pxPerDp
        slot.orbitAngleRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.orbitOmegaRad = omegaDir * (2.6f + random.nextFloat() * 1.8f)
        slot.startRadiusPx = 5.0f * pxPerDp
        slot.endRadiusPx = (13.0f + random.nextFloat() * 5.0f) * pxPerDp
        slot.sizePx = if (isMiniBlossom) {
            (7.0f + random.nextFloat() * 2.2f) * pxPerDp
        } else {
            (5.2f + random.nextFloat() * 2.6f) * pxPerDp
        }
        slot.life = 1.6f + random.nextFloat() * 0.8f
        slot.age = preSeedAgeSec.coerceIn(0f, slot.life * 0.65f)
        val lifeT = (slot.age / slot.life).coerceIn(0f, 1f)
        val radius = slot.startRadiusPx + (slot.endRadiusPx - slot.startRadiusPx) * lifeT
        slot.y = (centerY + sin(slot.orbitAngleRad) * radius)
            .coerceIn(corridorMarginPx, (canvasHeightPx - corridorMarginPx).coerceAtLeast(corridorMarginPx))
        slot.z = cos(slot.orbitAngleRad)
        slot.rollDeg = random.nextFloat() * 360f
        slot.rollSpeedDeg = if (isMiniBlossom) {
            omegaDir * (24f + random.nextFloat() * 28f)
        } else {
            omegaDir * (52f + random.nextFloat() * 72f)
        }
        slot.pitchRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.pitchSpeedRad = 2.0f + random.nextFloat() * 2.6f
        slot.isOrbCore = random.nextFloat() < 0.42f
        hasActiveParticles = true
    }

    fun seedInitialStreamIfNeeded(fraction: Float) {
        if (hasSeededInitialStream || animationsDisabled || !isPlaying || fraction <= 0.12f) return
        val trackWidth = (canvasWidthPx - 2f * trackInsetPx).coerceAtLeast(0f)
        if (trackWidth <= 16f) return

        val filledSpan = fraction * trackWidth
        val maxDist = (filledSpan * 0.72f).coerceAtMost(135f * pxPerDp)
        for (i in 0 until 5) {
            val u = (i + 0.35f) / 5.2f
            spawnHelicalSakura(fraction, preSeedAgeSec = 0.22f + u * 0.90f, preSeedDistPx = u * maxDist)
        }
        hasSeededInitialStream = true
    }

    fun spawnScrubWindBurst(fraction: Float, dragDeltaX: Float) {
        if (animationsDisabled) return
        val nowNanos = System.nanoTime()
        if (nowNanos - lastScrubSpawnNanos < 38_000_000L) return
        lastScrubSpawnNanos = nowNanos

        val trackLeft = trackInsetPx
        val trackRight = canvasWidthPx - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 1f) return

        val playheadX = trackLeft + fraction * trackWidth
        val centerY = canvasHeightPx * 0.5f
        val dir = if (dragDeltaX >= 0f) -1f else 1f
        val petalCount = if (abs(dragDeltaX) > 6f * pxPerDp) 2 else 1

        for (i in 0 until petalCount) {
            val slot = findFreeSakuraSlot() ?: break
            val isMiniBlossom = random.nextFloat() < 0.28f
            val speedDp = 82f + random.nextFloat() * 48f
            val omegaDir = if (random.nextBoolean()) 1f else -1f

            slot.active = true
            slot.isMiniBlossom = isMiniBlossom
            slot.x = playheadX + dir * (2f + random.nextFloat() * 3f) * pxPerDp
            slot.vx = dir * speedDp * pxPerDp
            slot.orbitAngleRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
            slot.orbitOmegaRad = omegaDir * (3.6f + random.nextFloat() * 2.2f)
            slot.startRadiusPx = 5.0f * pxPerDp
            slot.endRadiusPx = (14.0f + random.nextFloat() * 5.0f) * pxPerDp
            slot.sizePx = if (isMiniBlossom) {
                (7.0f + random.nextFloat() * 2.2f) * pxPerDp
            } else {
                (5.2f + random.nextFloat() * 2.6f) * pxPerDp
            }
            slot.age = 0f
            slot.life = 0.72f + random.nextFloat() * 0.45f
            slot.y = (centerY + sin(slot.orbitAngleRad) * slot.startRadiusPx)
                .coerceIn(corridorMarginPx, (canvasHeightPx - corridorMarginPx).coerceAtLeast(corridorMarginPx))
            slot.z = cos(slot.orbitAngleRad)
            slot.rollDeg = random.nextFloat() * 360f
            slot.rollSpeedDeg = omegaDir * (110f + random.nextFloat() * 120f)
            slot.pitchRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
            slot.pitchSpeedRad = 3.5f + random.nextFloat() * 3.8f
            slot.isOrbCore = random.nextFloat() < 0.42f
            hasActiveParticles = true
        }

        val sparkCount = if (abs(dragDeltaX) > 6f * pxPerDp) 2 else 1
        for (i in 0 until sparkCount) {
            val spark = findFreePollenSlot() ?: break
            val speedDp = 85f + random.nextFloat() * 52f
            spark.active = true
            spark.useAuraColor = random.nextFloat() < 0.42f
            spark.x = playheadX + dir * (1f + random.nextFloat() * 2f) * pxPerDp
            spark.y = (centerY + (random.nextFloat() - 0.5f) * 6f * pxPerDp)
                .coerceIn(corridorMarginPx, (canvasHeightPx - corridorMarginPx).coerceAtLeast(corridorMarginPx))
            spark.vx = dir * speedDp * pxPerDp
            spark.vy = (random.nextFloat() - 0.5f) * 62f * pxPerDp
            spark.radiusPx = (0.80f + random.nextFloat() * 0.40f) * pxPerDp
            spark.age = 0f
            spark.life = 0.36f + random.nextFloat() * 0.24f
            hasActiveParticles = true
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            hasSeededInitialStream = false
        }
    }

    // Main animation loop: exits cleanly when paused, idle, flat, and particle-free (0% idle CPU drain)
    LaunchedEffect(isPlaying, isDragging, hasActiveParticles, animationsDisabled, isLifecycleResumed) {
        if (!isLifecycleResumed) return@LaunchedEffect

        val targetAmpDp = when {
            animationsDisabled -> if (isPlaying || isDragging) HanabiraTokens.AMP_IDLE_PLAYING_DP else HanabiraTokens.AMP_REST_DP
            isDragging -> HanabiraTokens.AMP_SCRUB_PLAYING_DP
            isPlaying -> HanabiraTokens.AMP_IDLE_PLAYING_DP
            else -> HanabiraTokens.AMP_REST_DP
        }
        val targetOrbiterRadius = if (isDragging) 1.25f else 1.0f
        val targetOrbiterAlpha = if (isPlaying || isDragging) 1.0f else 0.25f

        if (animationsDisabled) {
            currentAmpDp = targetAmpDp
            orbiterSpinBoost = 0f
            orbiterRadiusScale = 1f
            orbiterAlphaScale = targetOrbiterAlpha
            orbPulseTimer = 0f
            energyHaloBoost = 0f
            frameTick++
            return@LaunchedEffect
        }

        val alreadySettled = !isPlaying && !isDragging &&
            currentAmpDp < 0.01f &&
            !hasActiveParticles &&
            abs(orbiterSpinBoost) < 0.05f &&
            orbPulseTimer <= 0.005f &&
            abs(orbiterAlphaScale - targetOrbiterAlpha) < 0.01f

        if (alreadySettled) {
            currentAmpDp = 0f
            orbiterSpinBoost = 0f
            orbiterRadiusScale = 1f
            orbiterAlphaScale = targetOrbiterAlpha
            orbPulseTimer = 0f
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

                val ampAlpha = 1f - exp(-dt / HanabiraTokens.AMP_SETTLE_TAU_SEC)
                currentAmpDp += (targetAmpDp - currentAmpDp) * ampAlpha
                if (abs(currentAmpDp - targetAmpDp) < 0.01f) {
                    currentAmpDp = targetAmpDp
                }

                // Wave & dual braided aura filament phases
                if (isPlaying) {
                    wavePhaseRad = (wavePhaseRad + dt * HanabiraTokens.WAVE_PHASE_SPEED_RAD) % HanabiraTokens.TWO_PI_F
                    filamentPhaseA = (filamentPhaseA + dt * (HanabiraTokens.WAVE_PHASE_SPEED_RAD * 0.72f + 0.55f)) % HanabiraTokens.TWO_PI_F
                    filamentPhaseB = (filamentPhaseB - dt * (HanabiraTokens.WAVE_PHASE_SPEED_RAD * 1.28f - 0.35f)) % HanabiraTokens.TWO_PI_F
                    if (filamentPhaseB < 0f) filamentPhaseB += HanabiraTokens.TWO_PI_F

                    // Traveling energy current pulse -> triggers soft orb breathe on arrival
                    pulseU += dt / HanabiraTokens.PULSE_CYCLE_SEC
                    if (pulseU >= 1f) {
                        pulseU -= 1f
                        orbPulseTimer = HanabiraTokens.ORB_PULSE_DURATION_SEC
                    }
                }

                if (orbPulseTimer > 0f) {
                    orbPulseTimer = (orbPulseTimer - dt).coerceAtLeast(0f)
                }

                // Passive audio energy breathe ONLY if visualizer tap is already live (never acquires tap!)
                val targetHaloBoost = if (isPlaying && OzoneAudioEnergyBus.visualizerTapActive) {
                    val snap = OzoneAudioEnergyBus.readSnapshot()
                    if (snap.isLive) (snap.overall.coerceIn(0f, 1f) * 0.08f) else 0f
                } else {
                    0f
                }
                energyHaloBoost += (targetHaloBoost - energyHaloBoost) * (1f - exp(-dt * 10f))

                // Playhead orbiters smooth radius, alpha & velocity boost
                val orbLerp = 1f - exp(-dt * 7.5f)
                orbiterRadiusScale += (targetOrbiterRadius - orbiterRadiusScale) * orbLerp
                orbiterAlphaScale += (targetOrbiterAlpha - orbiterAlphaScale) * (1f - exp(-dt * 5.0f))
                val baseSpeedMul = if (isPlaying) 1f else (if (isDragging) 0.75f else 0.12f)
                orbiterSpinBoost *= exp(-dt * 4.5f)
                if (abs(orbiterSpinBoost) < 0.02f) orbiterSpinBoost = 0f

                for (i in 0 until orbiters.size) {
                    val o = orbiters[i]
                    val signedBoost = if (o.baseSpeedRad >= 0f) orbiterSpinBoost else -orbiterSpinBoost
                    o.angleRad = (o.angleRad + (o.baseSpeedRad * baseSpeedMul + signedBoost) * dt) % HanabiraTokens.TWO_PI_F
                    o.rollDeg = (o.rollDeg + (if (o.baseSpeedRad >= 0f) 42f else -42f) * baseSpeedMul * dt) % 360f
                }

                // Continuous helical stream spawning from playhead point (180..250ms cadence)
                if (isPlaying && canvasWidthPx > 2f) {
                    val activeFrac = if (isDragging) {
                        dragFraction
                    } else {
                        currentFractionProvider?.invoke()?.coerceIn(0f, 1f) ?: currentExternalFraction
                    }
                    seedInitialStreamIfNeeded(activeFrac)

                    spawnCountdownSec -= dt
                    if (spawnCountdownSec <= 0f) {
                        spawnHelicalSakura(activeFrac)
                        spawnCountdownSec = 0.18f + random.nextFloat() * 0.07f
                    }
                }

                // Update 3D helical sakura petals & mini blossoms
                var anyActive = false
                val minY = corridorMarginPx
                val maxY = (canvasHeightPx - corridorMarginPx).coerceAtLeast(minY)
                val centerY = canvasHeightPx * 0.5f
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
                    p.x += p.vx * dt
                    p.vx *= exp(-dt * 0.16f)
                    p.orbitAngleRad = (p.orbitAngleRad + p.orbitOmegaRad * dt) % HanabiraTokens.TWO_PI_F
                    val lifeT = (p.age / p.life).coerceIn(0f, 1f)
                    val radius = p.startRadiusPx + (p.endRadiusPx - p.startRadiusPx) * lifeT
                    p.y = (centerY + sin(p.orbitAngleRad) * radius).coerceIn(minY, maxY)
                    p.z = cos(p.orbitAngleRad)
                    p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                    p.pitchRad = (p.pitchRad + p.pitchSpeedRad * dt) % HanabiraTokens.TWO_PI_F
                }

                // Update scrub pollen sparks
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
                    s.y = (s.y + s.vy * dt).coerceIn(minY, maxY)
                }

                hasActiveParticles = anyActive
                frameTick++

                val doneSettling = !isPlaying && !isDragging &&
                    currentAmpDp < 0.01f &&
                    !anyActive &&
                    abs(orbiterSpinBoost) < 0.02f &&
                    orbPulseTimer <= 0.005f &&
                    abs(orbiterAlphaScale - targetOrbiterAlpha) < 0.01f
                if (doneSettling) {
                    currentAmpDp = 0f
                    orbiterSpinBoost = 0f
                    orbiterAlphaScale = targetOrbiterAlpha
                    orbPulseTimer = 0f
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
                                    orbiterSpinBoost = (orbiterSpinBoost + abs(deltaX) * 0.22f).coerceIn(0f, 6.5f)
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

        // Compute current 3D positions of the 3 playhead orbiters
        val minY = corridorMarginPx
        val maxY = (height - corridorMarginPx).coerceAtLeast(minY)
        for (i in 0 until orbiters.size) {
            val o = orbiters[i]
            val rx = o.rxDp * this.density * orbiterRadiusScale
            val ry = o.ryDp * this.density * orbiterRadiusScale
            val lx = cos(o.angleRad) * rx
            val ly = sin(o.angleRad) * ry
            o.x = playheadX + (lx * o.tiltCos - ly * o.tiltSin)
            o.y = (centerY + (lx * o.tiltSin + ly * o.tiltCos)).coerceIn(minY, maxY)
            o.z = sin(o.angleRad)
        }

        // ============================================================
        // PASS 1 — Back-Half Orbiting Petals, Blossoms & Orbiters (z < 0)
        // ============================================================
        drawSakuraDepthPass(
            sakuraPool = sakuraPool,
            orbiters = orbiters,
            petalPath = petalPath,
            drawFrontHalf = false,
            trackLeft = trackLeft,
            leftEdgeFadePx = leftEdgeFadePx,
            pxPerDp = this.density,
            miniStamenRadiusPx = miniStamenRadiusPx,
            orbiterAlphaScale = orbiterAlphaScale,
            waveBodyColor = waveBodyColor,
            orbCoreColor = orbCoreColor,
            stamenGoldColor = stamenGoldColor,
        )

        // ============================================================
        // PASS 2 — Unfilled Track + Restrained Aura + Thick Wave + Orb
        // ============================================================
        if (trackRight > playheadX + 0.5f) {
            drawLine(
                color = unfilledTrackColor,
                start = Offset(playheadX, centerY),
                end = Offset(trackRight, centerY),
                strokeWidth = unfilledStrokePx,
                cap = StrokeCap.Round,
            )
        }

        val filledSpan = playheadX - trackLeft
        if (filledSpan > 1f) {
            val ampPx = currentAmpDp * this.density
            val waveBrush = brushCache.getWaveBrush(
                startX = trackLeft,
                endX = playheadX,
                tail = waveTailColor,
                body = waveBodyColor,
                core = orbCoreColor,
            )
            val auraOuterAlpha = if (isDragging) 0.16f else 0.11f
            val auraInnerAlpha = if (isDragging) 0.24f else 0.15f

            if (ampPx <= 0.15f) {
                drawLine(
                    color = auraFilamentColor.copy(alpha = auraOuterAlpha),
                    start = Offset(trackLeft, centerY),
                    end = Offset(playheadX, centerY),
                    strokeWidth = auraOuterPx,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = auraFilamentColor.copy(alpha = auraInnerAlpha),
                    start = Offset(trackLeft, centerY),
                    end = Offset(playheadX, centerY),
                    strokeWidth = auraInnerPx,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    brush = waveBrush,
                    start = Offset(trackLeft, centerY),
                    end = Offset(playheadX, centerY),
                    strokeWidth = waveStrokePx,
                    cap = StrokeCap.Round,
                )
            } else {
                wavePath.reset()
                filamentPathA.reset()
                filamentPathB.reset()
                val k = HanabiraTokens.TWO_PI_F / wavelengthPx
                val stepPx = 2.dp.toPx().coerceAtLeast(1.5f)
                val ampA = ampPx * 1.48f
                val ampB = ampPx * 1.25f

                var x = trackLeft
                var first = true
                while (x <= playheadX) {
                    val distStart = x - trackLeft
                    val distEnd = playheadX - x
                    val startTaper = smoothstep01(distStart / startTaperPx)
                    val endTaper = smoothstep01(distEnd / endTaperPx)
                    val taper = startTaper * endTaper

                    val yWave = centerY + sin(distStart * k - wavePhaseRad) * ampPx * taper
                    val yFilA = centerY + sin(distStart * (k * 0.72f) - filamentPhaseA) * ampA * taper
                    val yFilB = centerY + sin(distStart * (k * 1.28f) - filamentPhaseB) * ampB * taper

                    if (first) {
                        wavePath.moveTo(x, yWave)
                        filamentPathA.moveTo(x, yFilA)
                        filamentPathB.moveTo(x, yFilB)
                        first = false
                    } else {
                        wavePath.lineTo(x, yWave)
                        filamentPathA.lineTo(x, yFilA)
                        filamentPathB.lineTo(x, yFilB)
                    }
                    if (x == playheadX) break
                    x = (x + stepPx).coerceAtMost(playheadX)
                }

                // Soft under-aura strokes (10.dp @ 0.11f + 7.5.dp @ 0.15f)
                drawPath(
                    path = wavePath,
                    color = auraFilamentColor.copy(alpha = auraOuterAlpha),
                    style = auraOuterStroke,
                )
                drawPath(
                    path = wavePath,
                    color = auraFilamentColor.copy(alpha = auraInnerAlpha),
                    style = auraInnerStroke,
                )

                // Dual braided silk aura filaments pinching cleanly into (playheadX, centerY)
                val filVisibility = (ampPx / (HanabiraTokens.AMP_IDLE_PLAYING_DP * this.density)).coerceIn(0f, 1f)
                if (filVisibility > 0.04f) {
                    drawPath(
                        path = filamentPathA,
                        brush = brushCache.getFilamentABrush(trackLeft, playheadX, auraFilamentColor, 0.24f * filVisibility),
                        style = filamentAStroke,
                    )
                    drawPath(
                        path = filamentPathB,
                        brush = brushCache.getFilamentBBrush(trackLeft, playheadX, orbCoreColor, 0.16f * filVisibility),
                        style = filamentBStroke,
                    )
                }

                // Main chunky porcelain wave (5.5.dp)
                drawPath(
                    path = wavePath,
                    brush = waveBrush,
                    style = waveStroke,
                )

                // Subtle traveling energy current pulse gliding 0:00 -> playhead orb (3 layered segments, zero allocs)
                if (isPlaying && filledSpan > 16f) {
                    val pulseWidthPx = filledSpan * 0.18f
                    val pulseCenterX = trackLeft + pulseU * filledSpan
                    for (layer in 0 until 3) {
                        val halfLen = pulseWidthPx * (0.50f - layer * 0.14f)
                        val layerAlpha = when (layer) {
                            0 -> 0.14f
                            1 -> 0.24f
                            else -> 0.42f
                        }
                        val segStart = (pulseCenterX - halfLen).coerceAtLeast(trackLeft)
                        val segEnd = (pulseCenterX + halfLen).coerceAtMost(playheadX)
                        if (segEnd <= segStart + 1f) continue

                        pulsePath.reset()
                        var px = segStart
                        var segFirst = true
                        while (px <= segEnd) {
                            val ds = px - trackLeft
                            val de = playheadX - px
                            val tp = smoothstep01(ds / startTaperPx) * smoothstep01(de / endTaperPx)
                            val py = centerY + sin(ds * k - wavePhaseRad) * ampPx * tp
                            if (segFirst) {
                                pulsePath.moveTo(px, py)
                                segFirst = false
                            } else {
                                pulsePath.lineTo(px, py)
                            }
                            if (px == segEnd) break
                            px = (px + stepPx).coerceAtMost(segEnd)
                        }
                        drawPath(
                            path = pulsePath,
                            color = orbCoreColor.copy(alpha = layerAlpha),
                            style = waveStroke,
                        )
                    }
                }
            }
        }

        // Clean luminous playhead orb (NO flower glued on the center bead!)
        val orbPulse = if (orbPulseTimer > 0f) {
            val u = 1f - (orbPulseTimer / HanabiraTokens.ORB_PULSE_DURATION_SEC).coerceIn(0f, 1f)
            sin(u * PI).toFloat()
        } else {
            0f
        }
        val thumbRadiusPx = thumbRadiusDp.toPx()
        val baseHaloAlpha = if (isDragging) 0.30f else 0.20f
        val haloAlpha = (baseHaloAlpha + orbPulse * 0.12f + energyHaloBoost).coerceIn(0f, 0.44f)
        val haloRadiusPx = thumbRadiusPx * (2.15f + orbPulse * 0.35f)

        withTransform({
            translate(left = playheadX, top = centerY)
            scale(scaleX = haloRadiusPx, scaleY = haloRadiusPx, pivot = Offset.Zero)
        }) {
            drawCircle(
                brush = brushCache.getHaloBrush(auraFilamentColor, haloAlpha),
                radius = 1f,
                center = Offset.Zero,
            )
        }

        drawCircle(
            color = orbCoreColor,
            radius = thumbRadiusPx,
            center = Offset(playheadX, centerY),
        )
        drawCircle(
            color = waveBodyColor.copy(alpha = 0.62f),
            radius = thumbRadiusPx,
            center = Offset(playheadX, centerY),
            style = thumbRimStroke,
        )

        // ============================================================
        // PASS 3 — Front-Half Orbiting Petals, Blossoms, Orbiters & Sparks (z >= 0)
        // ============================================================
        drawSakuraDepthPass(
            sakuraPool = sakuraPool,
            orbiters = orbiters,
            petalPath = petalPath,
            drawFrontHalf = true,
            trackLeft = trackLeft,
            leftEdgeFadePx = leftEdgeFadePx,
            pxPerDp = this.density,
            miniStamenRadiusPx = miniStamenRadiusPx,
            orbiterAlphaScale = orbiterAlphaScale,
            waveBodyColor = waveBodyColor,
            orbCoreColor = orbCoreColor,
            stamenGoldColor = stamenGoldColor,
        )

        for (i in 0 until pollenPool.size) {
            val s = pollenPool[i]
            if (!s.active) continue
            val t = (s.age / s.life).coerceIn(0f, 1f)
            val fade = (1f - t) * (1f - t)
            val leftFade = smoothstep01((s.x - trackLeft) / leftEdgeFadePx)
            val alpha = 0.92f * fade * leftFade
            if (alpha <= 0.01f) continue
            val sparkColor = if (s.useAuraColor) auraFilamentColor else stamenGoldColor
            drawCircle(
                color = sparkColor.copy(alpha = alpha),
                radius = s.radiusPx * (1f - t * 0.35f),
                center = Offset(s.x, s.y),
            )
        }
    }
}

private fun DrawScope.drawSakuraDepthPass(
    sakuraPool: Array<FlowingSakura>,
    orbiters: Array<PlayheadOrbiter>,
    petalPath: Path,
    drawFrontHalf: Boolean,
    trackLeft: Float,
    leftEdgeFadePx: Float,
    pxPerDp: Float,
    miniStamenRadiusPx: Float,
    orbiterAlphaScale: Float,
    waveBodyColor: Color,
    orbCoreColor: Color,
    stamenGoldColor: Color,
) {
    // Helical wave-stream petals & mini blossoms
    for (i in 0 until sakuraPool.size) {
        val p = sakuraPool[i]
        if (!p.active) continue
        val isFront = p.z >= 0f
        if (isFront != drawFrontHalf) continue

        val t = (p.age / p.life).coerceIn(0f, 1f)
        val bloomFactor = (p.age / HanabiraTokens.BLOOM_IN_SEC).coerceIn(0f, 1f)
        val lifeFade = if (t > 0.56f) (1f - t) / 0.44f else 1f
        val leftFade = smoothstep01((p.x - trackLeft) / leftEdgeFadePx)

        val depthScale: Float
        val depthAlpha: Float
        if (isFront) {
            val zNorm = p.z.coerceIn(0f, 1f)
            depthScale = 0.95f + 0.23f * zNorm // 0.95..1.18
            depthAlpha = 0.72f + 0.20f * zNorm // 0.72..0.92
        } else {
            val zNorm = (p.z + 1f).coerceIn(0f, 1f)
            depthScale = 0.68f + 0.18f * zNorm // 0.68..0.86
            depthAlpha = 0.28f + 0.20f * zNorm // 0.28..0.48
        }

        val alpha = depthAlpha * bloomFactor * lifeFade * leftFade * (HanabiraTokens.PEAK_FRONT_ALPHA / 0.92f)
        if (alpha <= 0.01f) continue

        val scalePop = (0.35f + 0.65f * bloomFactor) * depthScale
        val color = if (p.isOrbCore) orbCoreColor else waveBodyColor

        if (p.isMiniBlossom) {
            drawMiniSakuraBlossom(
                petalPath = petalPath,
                cx = p.x,
                cy = p.y,
                petalRadiusPx = p.sizePx * 0.5f * scalePop,
                stamenRadiusPx = miniStamenRadiusPx * scalePop,
                rotationDeg = p.rollDeg,
                petalColor = color,
                stamenColor = stamenGoldColor,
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

    // Dedicated playhead orbiters circling the glowing orb on tilted 3D ellipses
    for (i in 0 until orbiters.size) {
        val o = orbiters[i]
        val isFront = o.z >= 0f
        if (isFront != drawFrontHalf) continue

        val depthScale: Float
        val depthAlpha: Float
        if (isFront) {
            val zNorm = o.z.coerceIn(0f, 1f)
            depthScale = 0.95f + 0.23f * zNorm
            depthAlpha = 0.76f + 0.18f * zNorm
        } else {
            val zNorm = (o.z + 1f).coerceIn(0f, 1f)
            depthScale = 0.68f + 0.18f * zNorm
            depthAlpha = 0.28f + 0.20f * zNorm
        }

        val alpha = depthAlpha * orbiterAlphaScale
        if (alpha <= 0.01f) continue
        val sizePx = o.sizeDp * pxPerDp * depthScale
        val color = if (o.useOrbCore) orbCoreColor else waveBodyColor

        if (o.isMiniBlossom) {
            drawMiniSakuraBlossom(
                petalPath = petalPath,
                cx = o.x,
                cy = o.y,
                petalRadiusPx = sizePx * 0.5f,
                stamenRadiusPx = miniStamenRadiusPx * depthScale,
                rotationDeg = o.rollDeg,
                petalColor = color,
                stamenColor = stamenGoldColor,
                alpha = alpha,
            )
        } else {
            val pitchScale = 0.55f + 0.45f * abs(cos(o.angleRad))
            drawSinglePetal(
                petalPath = petalPath,
                cx = o.x,
                cy = o.y,
                sizePx = sizePx,
                scaleXFactor = pitchScale,
                rotationDeg = o.rollDeg + 90f,
                color = color,
                alpha = alpha,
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

private fun DrawScope.drawMiniSakuraBlossom(
    petalPath: Path,
    cx: Float,
    cy: Float,
    petalRadiusPx: Float,
    stamenRadiusPx: Float,
    rotationDeg: Float,
    petalColor: Color,
    stamenColor: Color,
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
            color = stamenColor,
            radius = stamenRadiusPx,
            center = Offset.Zero,
            alpha = alpha,
        )
    }
}
