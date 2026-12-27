package moe.rukamori.archivetune.ui.player.player_0

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.collectAsState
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus

private enum class SeekbarFlavor {
    HANABIRA,
    YUKI,
    HINOKO,
    HOTARU,
    KOMOREBI,
    HOSHIZORA,
    SUMI,
}

private data class FlavorPalette(
    val waveTail: Color,
    val waveBody: Color,
    val auraFilament: Color,
    val orbCore: Color,
    val unfilledTrack: Color,
    val accent: Color,
)

private val SumiPalette = FlavorPalette(
    waveTail = Color(0xFF8C8984),
    waveBody = Color(0xFFEAE6E0),
    auraFilament = Color(0xFFF5F3EE),
    orbCore = Color(0xFFF8F6F2),
    unfilledTrack = lerp(Color.White, Color(0xFFEAE6E0), 0.14f).copy(alpha = 0.24f),
    accent = Color(0xFFDFD6C5),
)

private val HanabiraBasePalette = FlavorPalette(
    waveTail = Color(0xFFB46E7B),
    waveBody = Color(0xFFF1BAC6),
    auraFilament = lerp(Color(0xFFF1BAC6), Color(0xFFFAF5F0), 0.38f),
    orbCore = Color(0xFFFAF5F0),
    unfilledTrack = lerp(Color.White, Color(0xFFF1BAC6), 0.14f).copy(alpha = 0.24f),
    accent = Color(0xFFE6C478),
)

private val YukiBasePalette = FlavorPalette(
    waveTail = Color(0xFF5A8FB0),
    waveBody = Color(0xFFB8DCF2),
    auraFilament = lerp(Color(0xFFB8DCF2), Color(0xFFF4FAFF), 0.45f),
    orbCore = Color(0xFFF4FAFF),
    unfilledTrack = lerp(Color.White, Color(0xFFB8DCF2), 0.14f).copy(alpha = 0.24f),
    accent = Color(0xFFE2F3FF),
)

private val HinokoBasePalette = FlavorPalette(
    waveTail = Color(0xFF9E3B42),
    waveBody = Color(0xFFE88B8E),
    auraFilament = lerp(Color(0xFFE88B8E), Color(0xFFFFF1E6), 0.42f),
    orbCore = Color(0xFFFFF1E6),
    unfilledTrack = lerp(Color.White, Color(0xFFE88B8E), 0.14f).copy(alpha = 0.24f),
    accent = Color(0xFFF0C37E),
)

private val HotaruBasePalette = FlavorPalette(
    waveTail = Color(0xFFAD8247),
    waveBody = Color(0xFFEED29A),
    auraFilament = lerp(Color(0xFFEED29A), Color(0xFFFCF7EB), 0.42f),
    orbCore = Color(0xFFFCF7EB),
    unfilledTrack = lerp(Color.White, Color(0xFFEED29A), 0.14f).copy(alpha = 0.24f),
    accent = Color(0xFFF5D387),
)

private val KomorebiBasePalette = FlavorPalette(
    waveTail = Color(0xFF4E8A74),
    waveBody = Color(0xFFA8DBC4),
    auraFilament = lerp(Color(0xFFA8DBC4), Color(0xFFF2FAF6), 0.40f),
    orbCore = Color(0xFFF2FAF6),
    unfilledTrack = lerp(Color.White, Color(0xFFA8DBC4), 0.14f).copy(alpha = 0.24f),
    accent = Color(0xFFE4DFB0),
)

private val HoshizoraBasePalette = FlavorPalette(
    waveTail = Color(0xFF726696),
    waveBody = Color(0xFFC9BFE6),
    auraFilament = lerp(Color(0xFFC9BFE6), Color(0xFFF7F5FC), 0.42f),
    orbCore = Color(0xFFF7F5FC),
    unfilledTrack = lerp(Color.White, Color(0xFFC9BFE6), 0.14f).copy(alpha = 0.24f),
    accent = Color(0xFFEDE4D0),
)

/**
 * Pure helper returning the calibrated porcelain accent color used by [HanabiraWaveSeekBar]
 * (including the monochrome Moonlight Silver fallback) for subtle UI harmony echoes.
 */
internal fun resolvePorcelainAccent(source: Color): Color {
    val flavor = resolveFlavor(source)
    return resolvePalette(source, flavor).waveBody
}

private fun basePaletteFor(flavor: SeekbarFlavor): FlavorPalette = when (flavor) {
    SeekbarFlavor.HANABIRA -> HanabiraBasePalette
    SeekbarFlavor.YUKI -> YukiBasePalette
    SeekbarFlavor.HINOKO -> HinokoBasePalette
    SeekbarFlavor.HOTARU -> HotaruBasePalette
    SeekbarFlavor.KOMOREBI -> KomorebiBasePalette
    SeekbarFlavor.HOSHIZORA -> HoshizoraBasePalette
    SeekbarFlavor.SUMI -> SumiPalette
}

private fun resolveFlavor(source: Color): SeekbarFlavor {
    if (source.alpha <= 0.01f) return SeekbarFlavor.SUMI
    val r = source.red
    val g = source.green
    val b = source.blue
    val cMax = max(r, max(g, b))
    val cMin = min(r, min(g, b))
    val delta = cMax - cMin
    val l = (cMax + cMin) * 0.5f
    val rawSat = if (delta < 1e-4f) 0f else delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-4f)
    if (rawSat < 0.08f) return SeekbarFlavor.SUMI

    val rawHue = when {
        delta < 1e-4f -> 0f
        cMax == r -> 60f * (((g - b) / delta) % 6f)
        cMax == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    val h = if (rawHue < 0f) rawHue + 360f else rawHue

    return when {
        h >= 350f || h < 18f -> SeekbarFlavor.HINOKO
        h < 68f -> SeekbarFlavor.HOTARU
        h < 185f -> SeekbarFlavor.KOMOREBI
        h < 250f -> SeekbarFlavor.YUKI
        h < 305f -> SeekbarFlavor.HOSHIZORA
        else -> SeekbarFlavor.HANABIRA
    }
}

private fun resolvePalette(source: Color, flavor: SeekbarFlavor): FlavorPalette {
    val base = basePaletteFor(flavor)
    if (flavor == SeekbarFlavor.SUMI || source.alpha <= 0.01f) return base

    val r = source.red
    val g = source.green
    val b = source.blue
    val cMax = max(r, max(g, b))
    val cMin = min(r, min(g, b))
    val delta = cMax - cMin
    val l = (cMax + cMin) * 0.5f
    val rawSat = if (delta < 1e-4f) 0f else delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-4f)
    val rawHue = when {
        delta < 1e-4f -> 0f
        cMax == r -> 60f * (((g - b) / delta) % 6f)
        cMax == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    val h = if (rawHue < 0f) rawHue + 360f else rawHue

    val clampedSat = when (flavor) {
        SeekbarFlavor.YUKI -> rawSat.coerceIn(0.36f, 0.58f)
        SeekbarFlavor.HINOKO -> rawSat.coerceIn(0.42f, 0.64f)
        SeekbarFlavor.HOTARU -> rawSat.coerceIn(0.38f, 0.58f)
        SeekbarFlavor.KOMOREBI -> rawSat.coerceIn(0.34f, 0.54f)
        SeekbarFlavor.HOSHIZORA -> rawSat.coerceIn(0.28f, 0.48f) // Lila-rule safe!
        SeekbarFlavor.HANABIRA -> rawSat.coerceIn(0.36f, 0.58f)
        SeekbarFlavor.SUMI -> 0f
    }
    val blend = if (flavor == SeekbarFlavor.HANABIRA) 0.30f else 0.35f
    val tailL = when (flavor) {
        SeekbarFlavor.KOMOREBI -> 0.45f
        SeekbarFlavor.HINOKO -> 0.48f
        SeekbarFlavor.HOTARU, SeekbarFlavor.HOSHIZORA -> 0.50f
        SeekbarFlavor.YUKI -> 0.52f
        else -> 0.56f
    }
    val bodyL = when (flavor) {
        SeekbarFlavor.HINOKO -> 0.74f
        SeekbarFlavor.KOMOREBI -> 0.76f
        SeekbarFlavor.HOTARU -> 0.77f
        else -> 0.80f
    }

    val waveTail = lerp(base.waveTail, hslToColor(h, (clampedSat * 0.85f).coerceIn(0f, 1f), tailL), blend)
    val waveBody = lerp(base.waveBody, hslToColor(h, clampedSat, bodyL), blend)
    val auraFilament = lerp(waveBody, base.orbCore, 0.42f)
    val unfilledTrack = lerp(Color.White, waveBody, 0.14f).copy(alpha = 0.24f)

    return FlavorPalette(
        waveTail = waveTail,
        waveBody = waveBody,
        auraFilament = auraFilament,
        orbCore = base.orbCore,
        unfilledTrack = unfilledTrack,
        accent = base.accent,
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

    // Sculpted quiet-luxury proportions inside compact 42.dp vertical corridor
    val CorridorHeightDp = 42.dp
    val TrackInsetDp = 6.dp
    val WaveStrokeWidthDp = 4.4.dp
    val AuraOuterStrokeWidthDp = 8.2.dp
    val AuraInnerStrokeWidthDp = 6.2.dp
    val FilamentAStrokeWidthDp = 1.1.dp
    val FilamentBStrokeWidthDp = 0.85.dp
    val UnfilledStrokeWidthDp = 3.2.dp
    val WavelengthDp = 24.dp
    val StartTaperDp = 12.dp
    val EndTaperDp = 10.dp

    // Sleek minimal pearl playhead orb (NO shape glued on center bead)
    val RestThumbRadiusDp = 4.5.dp
    val ScrubThumbRadiusDp = 6.2.dp
    val ThumbRimStrokeDp = 1.0.dp

    val MiniBlossomStamenRadiusDp = 0.78.dp
    val MistRingStrokeDp = 0.9.dp
    val CorridorMarginDp = 3.dp
    val LeftEdgeFadeWidthDp = 18.dp
    val DragBurstThresholdDp = 2.dp

    // Calm, serene minimal motion tuning
    const val WAVE_PHASE_SPEED_RAD = 1.25f
    const val PULSE_CYCLE_SEC = 4.0f
    const val ORB_PULSE_DURATION_SEC = 0.42f
    const val AMP_IDLE_PLAYING_DP = 3.6f
    const val AMP_SCRUB_PLAYING_DP = 4.6f
    const val AMP_REST_DP = 0.0f
    const val AMP_SETTLE_TAU_SEC = 0.11f // ~330ms to 95% settle
    const val TWO_PI_F = (2.0 * PI).toFloat()

    // Fixed pre-allocated pools (zero per-frame heap allocations)
    const val FLOWING_POOL_SIZE = 18
    const val POLLEN_SPARK_POOL_SIZE = 14
    const val ORBITER_COUNT = 3

    const val BLOOM_IN_SEC = 0.22f
    const val PEAK_FRONT_ALPHA = 0.90f

    val PetalAnglesDeg = floatArrayOf(0f, 72f, 144f, 216f, 288f)
}

private class PlayheadOrbiter(
    val rxDp: Float,
    val ryDp: Float,
    tiltDeg: Float,
    val baseSpeedRad: Float,
    val sizeDp: Float,
    val isSecondaryShape: Boolean,
    val useCoreColor: Boolean,
    var angleRad: Float,
) {
    val tiltCos: Float = cos(tiltDeg * (PI / 180.0)).toFloat()
    val tiltSin: Float = sin(tiltDeg * (PI / 180.0)).toFloat()
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var rollDeg: Float = 0f
}

private class FlowingParticle {
    var active: Boolean = false
    var flavor: SeekbarFlavor = SeekbarFlavor.HANABIRA
    var isSecondary: Boolean = false
    var isTertiary: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var driftYBase: Float = 0f
    var orbitAngleRad: Float = 0f
    var orbitOmegaRad: Float = 0f
    var startRadiusPx: Float = 0f
    var endRadiusPx: Float = 0f
    var sizePx: Float = 0f
    var age: Float = 0f
    var life: Float = 2.6f
    var rollDeg: Float = 0f
    var rollSpeedDeg: Float = 0f
    var pitchRad: Float = 0f
    var pitchSpeedRad: Float = 0f
    var phase: Float = 0f
    var useCoreColor: Boolean = false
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

private class HanabiraPaths {
    val sakuraPetal: Path = buildNormalizedNotchedPetalPath()
    val snowflake: Path = buildSnowflakePath()
    val star4: Path = buildStar4Path()
    val ember: Path = buildEmberPath()
    val ginkgo: Path = buildGinkgoPath()
    val bambooLeaf: Path = buildBambooLeafPath()
    val bambooVein: Path = buildBambooVeinPath()
    val crescent: Path = buildCrescentPath()
    val wave: Path = Path()
    val filamentA: Path = Path()
    val filamentB: Path = Path()
    val pulse: Path = Path()
}

private class HanabiraBrushCache {
    private var lastWaveLeft = Float.NaN
    private var lastWaveRight = Float.NaN
    private var lastWaveTail = Color.Unspecified
    private var lastWaveBody = Color.Unspecified
    private var lastOrbCore = Color.Unspecified
    private var waveBrush: Brush = Brush.horizontalGradient(
        0.0f to HanabiraBasePalette.waveTail,
        0.65f to HanabiraBasePalette.waveBody,
        1.0f to HanabiraBasePalette.orbCore,
        startX = 0f,
        endX = 1f,
    )

    private var lastFilALeft = Float.NaN
    private var lastFilARight = Float.NaN
    private var lastFilAColor = Color.Unspecified
    private var lastFilAAlpha = Float.NaN
    private var filABrush: Brush = Brush.horizontalGradient(
        0.0f to Color.Transparent,
        1.0f to HanabiraBasePalette.auraFilament.copy(alpha = 0.22f),
        startX = 0f,
        endX = 1f,
    )

    private var lastFilBLeft = Float.NaN
    private var lastFilBRight = Float.NaN
    private var lastFilBColor = Color.Unspecified
    private var lastFilBAlpha = Float.NaN
    private var filBBrush: Brush = Brush.horizontalGradient(
        0.0f to Color.Transparent,
        1.0f to HanabiraBasePalette.orbCore.copy(alpha = 0.14f),
        startX = 0f,
        endX = 1f,
    )

    private var lastHaloColor = Color.Unspecified
    private var lastHaloAlpha = Float.NaN
    private var haloBrush: Brush = Brush.radialGradient(
        colors = listOf(HanabiraBasePalette.auraFilament.copy(alpha = 0.20f), Color.Transparent),
        center = Offset.Zero,
        radius = 1f,
    )

    private var lastFireflyColor = Color.Unspecified
    private var lastFireflyAlpha = Float.NaN
    private var fireflyHaloBrush: Brush = Brush.radialGradient(
        colors = listOf(HotaruBasePalette.accent.copy(alpha = 0.45f), Color.Transparent),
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

    fun getFireflyHaloBrush(color: Color, alpha: Float): Brush {
        if (lastFireflyAlpha.isNaN() || color != lastFireflyColor || abs(alpha - lastFireflyAlpha) >= 0.008f) {
            lastFireflyColor = color
            lastFireflyAlpha = alpha
            fireflyHaloBrush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = alpha.coerceIn(0f, 1f)), Color.Transparent),
                center = Offset.Zero,
                radius = 1f,
            )
        }
        return fireflyHaloBrush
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

private fun buildSnowflakePath(): Path = Path().apply {
    // 6-point crystalline snowflake centered at (0,0), unit radius 1f
    val branchPos = 0.62f
    val branchLen = 0.26f
    for (i in 0 until 6) {
        val angle = i * (PI / 3.0)
        val cx = cos(angle).toFloat()
        val sy = sin(angle).toFloat()
        moveTo(0f, 0f)
        lineTo(cx, sy)
        val bx = cx * branchPos
        val by = sy * branchPos
        val a1 = angle + PI / 3.0
        val a2 = angle - PI / 3.0
        moveTo(bx, by)
        lineTo(bx + cos(a1).toFloat() * branchLen, by + sin(a1).toFloat() * branchLen)
        moveTo(bx, by)
        lineTo(bx + cos(a2).toFloat() * branchLen, by + sin(a2).toFloat() * branchLen)
    }
}

private fun buildStar4Path(): Path = Path().apply {
    // Concave symmetrical 4-point celestial diamond star centered at (0,0), outer radius 1f
    val inner = 0.22f
    moveTo(0f, -1f)
    quadraticTo(inner, -inner, 1f, 0f)
    quadraticTo(inner, inner, 0f, 1f)
    quadraticTo(-inner, inner, -1f, 0f)
    quadraticTo(-inner, -inner, 0f, -1f)
    close()
}

private fun buildEmberPath(): Path = Path().apply {
    // Sleek tapered curved ember teardrop pointing along +X, length ~1f
    moveTo(0.55f, 0f)
    cubicTo(0.25f, -0.22f, -0.25f, -0.20f, -0.55f, 0f)
    cubicTo(-0.25f, 0.16f, 0.22f, 0.18f, 0.55f, 0f)
    close()
}

private fun buildGinkgoPath(): Path = Path().apply {
    // Delicate fan-shaped ginkgo leaf fanning along -Y from origin (0,0)
    moveTo(0f, 0.08f)
    lineTo(0f, -0.18f)
    cubicTo(-0.18f, -0.34f, -0.62f, -0.46f, -0.68f, -0.78f)
    cubicTo(-0.46f, -0.96f, -0.14f, -0.98f, -0.04f, -0.82f)
    lineTo(0f, -0.66f)
    lineTo(0.04f, -0.82f)
    cubicTo(0.14f, -0.98f, 0.46f, -0.96f, 0.68f, -0.78f)
    cubicTo(0.62f, -0.46f, 0.18f, -0.34f, 0f, -0.18f)
    close()
}

private fun buildBambooLeafPath(): Path = Path().apply {
    // Slender pointed almond bamboo/willow leaf along -Y, length 1f
    moveTo(0f, 0f)
    cubicTo(-0.24f, -0.28f, -0.22f, -0.72f, 0f, -1f)
    cubicTo(0.22f, -0.72f, 0.24f, -0.28f, 0f, 0f)
    close()
}

private fun buildBambooVeinPath(): Path = Path().apply {
    moveTo(0f, -0.08f)
    lineTo(0f, -0.88f)
}

private fun buildCrescentPath(): Path = Path().apply {
    // Refined hairline crescent moon centered around (0,0), radius ~0.8f
    moveTo(0.25f, -0.78f)
    cubicTo(-0.52f, -0.64f, -0.68f, 0.34f, 0.05f, 0.78f)
    cubicTo(0.22f, 0.86f, 0.42f, 0.82f, 0.54f, 0.72f)
    cubicTo(-0.18f, 0.64f, -0.34f, -0.26f, 0.25f, -0.78f)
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
    isVisible: Boolean = true,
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

    // Automatic hue-to-flavor resolution + smooth 520ms crossfade between tracks/flavors
    val activeFlavor = remember(artworkAccentColor) {
        resolveFlavor(artworkAccentColor)
    }
    val targetPalette = remember(artworkAccentColor, activeFlavor) {
        resolvePalette(artworkAccentColor, activeFlavor)
    }
    val waveTailColor by animateColorAsState(
        targetValue = targetPalette.waveTail,
        animationSpec = tween(520),
        label = "HanabiraWaveTail",
    )
    val waveBodyColor by animateColorAsState(
        targetValue = targetPalette.waveBody,
        animationSpec = tween(520),
        label = "HanabiraWaveBody",
    )
    val auraFilamentColor by animateColorAsState(
        targetValue = targetPalette.auraFilament,
        animationSpec = tween(520),
        label = "HanabiraAuraFilament",
    )
    val orbCoreColor by animateColorAsState(
        targetValue = targetPalette.orbCore,
        animationSpec = tween(520),
        label = "HanabiraOrbCore",
    )
    val unfilledTrackColor by animateColorAsState(
        targetValue = if (inactiveTrackColor != Color.Unspecified) inactiveTrackColor else targetPalette.unfilledTrack,
        animationSpec = tween(520),
        label = "HanabiraUnfilledTrack",
    )
    val accentColor by animateColorAsState(
        targetValue = targetPalette.accent,
        animationSpec = tween(520),
        label = "HanabiraFlavorAccent",
    )

    val config by HanabiraDebugStore.config.collectAsState()
    val currentConfig by rememberUpdatedState(config)
    val currentIsPlaying by rememberUpdatedState(isPlaying)

    val effectiveAmpFactor by animateFloatAsState(
        targetValue = if (isPlaying) 1f else config.pausedAmplitudeRatio.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "HanabiraEffectiveAmpFactor",
    )
    val effectiveSpeedFactor by animateFloatAsState(
        targetValue = if (isPlaying) 1f else config.pausedSpeedRatio.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "HanabiraEffectiveSpeedFactor",
    )
    val currentAmpFactor by rememberUpdatedState(effectiveAmpFactor)
    val currentSpeedFactor by rememberUpdatedState(effectiveSpeedFactor)

    val currentFlavor by rememberUpdatedState(activeFlavor)

    var isDragging by remember { mutableStateOf(false) }
    val currentIsDragging by rememberUpdatedState(isDragging)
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
        targetValue = if (isDragging) {
            (config.playheadRadiusDp * 1.22f).dp
        } else {
            config.playheadRadiusDp.dp
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "HanabiraThumbRadius",
    )

    // Pre-allocated procedural vector paths, strokes, brushes & fixed pools (zero per-frame allocations)
    val paths = remember { HanabiraPaths() }
    val waveStroke = remember(localDensity, config.filledStrokeDp) {
        Stroke(
            width = with(localDensity) { config.filledStrokeDp.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val glowStroke = remember(localDensity, config.filledStrokeDp) {
        Stroke(
            width = with(localDensity) { (config.filledStrokeDp * 2.4f).dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val auraOuterStroke = remember(localDensity, config.filledStrokeDp) {
        Stroke(
            width = with(localDensity) { maxOf(HanabiraTokens.AuraOuterStrokeWidthDp.value, config.filledStrokeDp * 1.85f).dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val auraInnerStroke = remember(localDensity, config.filledStrokeDp) {
        Stroke(
            width = with(localDensity) { maxOf(HanabiraTokens.AuraInnerStrokeWidthDp.value, config.filledStrokeDp * 1.40f).dp.toPx() },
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
    val mistRingStroke = remember(localDensity) {
        Stroke(width = with(localDensity) { HanabiraTokens.MistRingStrokeDp.toPx() })
    }
    // Normalized unit-space strokes (drawn inside scale transforms, zero per-frame allocations)
    val snowflakeUnitStroke = remember {
        Stroke(width = 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val bambooVeinUnitStroke = remember {
        Stroke(width = 0.06f, cap = StrokeCap.Round)
    }

    val brushCache = remember { HanabiraBrushCache() }
    val orbiters = remember {
        Array(HanabiraTokens.ORBITER_COUNT) { idx ->
            when (idx) {
                0 -> PlayheadOrbiter(
                    rxDp = 9.5f, ryDp = 6.2f, tiltDeg = -24f, baseSpeedRad = 0.65f,
                    sizeDp = 4.0f, isSecondaryShape = false, useCoreColor = false, angleRad = 0.5f,
                )
                1 -> PlayheadOrbiter(
                    rxDp = 11.2f, ryDp = 7.4f, tiltDeg = 18f, baseSpeedRad = -0.82f,
                    sizeDp = 4.6f, isSecondaryShape = false, useCoreColor = true, angleRad = 2.7f,
                )
                else -> PlayheadOrbiter(
                    rxDp = 12.8f, ryDp = 8.4f, tiltDeg = -8f, baseSpeedRad = 0.54f,
                    sizeDp = 5.2f, isSecondaryShape = true, useCoreColor = false, angleRad = 4.6f,
                )
            }
        }
    }
    val particlePool = remember { Array(HanabiraTokens.FLOWING_POOL_SIZE) { FlowingParticle() } }
    val pollenPool = remember { Array(HanabiraTokens.POLLEN_SPARK_POOL_SIZE) { PollenSpark() } }
    val random = remember { Random(2026) }

    // Precomputed layout px values
    val trackInsetPx = with(localDensity) { HanabiraTokens.TrackInsetDp.toPx() }
    val wavelengthPx = with(localDensity) { config.wavelengthDp.coerceAtLeast(8f).dp.toPx() }
    val startTaperPx = with(localDensity) { HanabiraTokens.StartTaperDp.toPx() }
    val endTaperPx = with(localDensity) { HanabiraTokens.EndTaperDp.toPx() }
    val waveStrokePx = with(localDensity) { config.filledStrokeDp.dp.toPx() }
    val glowStrokePx = with(localDensity) { (config.filledStrokeDp * 2.4f).dp.toPx() }
    val auraOuterPx = with(localDensity) { maxOf(HanabiraTokens.AuraOuterStrokeWidthDp.value, config.filledStrokeDp * 1.85f).dp.toPx() }
    val auraInnerPx = with(localDensity) { maxOf(HanabiraTokens.AuraInnerStrokeWidthDp.value, config.filledStrokeDp * 1.40f).dp.toPx() }
    val unfilledStrokePx = with(localDensity) { config.unfilledStrokeDp.dp.toPx() }
    val miniStamenRadiusPx = with(localDensity) { HanabiraTokens.MiniBlossomStamenRadiusDp.toPx() }
    val corridorMarginPx = with(localDensity) { HanabiraTokens.CorridorMarginDp.toPx() }
    val leftEdgeFadePx = with(localDensity) { HanabiraTokens.LeftEdgeFadeWidthDp.toPx() }
    val dragThresholdPx = with(localDensity) { HanabiraTokens.DragBurstThresholdDp.toPx() }

    // Cached canvas geometry
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }
    var canvasHeightPx by remember { mutableFloatStateOf(with(localDensity) { HanabiraTokens.CorridorHeightDp.toPx() }) }

    // Mutable animation states (frameTick invalidates Canvas cleanly)
    var wavePhaseRad by remember { mutableFloatStateOf(0f) }
    var filamentPhaseA by remember { mutableFloatStateOf(0f) }
    var filamentPhaseB by remember { mutableFloatStateOf(1.8f) }
    var currentAmpDp by remember {
        mutableFloatStateOf(
            if (isPlaying) config.amplitudeDp else config.amplitudeDp * config.pausedAmplitudeRatio,
        )
    }
    var orbiterSpinBoost by remember { mutableFloatStateOf(0f) }
    var orbiterRadiusScale by remember { mutableFloatStateOf(1f) }
    var orbiterAlphaScale by remember { mutableFloatStateOf(if (isPlaying) 1f else 0.58f) }
    var pulseU by remember { mutableFloatStateOf(0f) }
    var orbPulseTimer by remember { mutableFloatStateOf(0f) }
    var energyHaloBoost by remember { mutableFloatStateOf(0f) }
    var spawnCountdownSec by remember { mutableFloatStateOf(0.18f) }
    var hasSeededInitialStream by remember { mutableStateOf(false) }
    var hasActiveParticles by remember { mutableStateOf(false) }
    var frameTick by remember { mutableIntStateOf(0) }
    var lastScrubSpawnNanos by remember { mutableStateOf(0L) }

    fun findFreeParticleSlot(): FlowingParticle? {
        for (i in 0 until particlePool.size) {
            if (!particlePool[i].active) return particlePool[i]
        }
        return null
    }

    fun findFreePollenSlot(): PollenSpark? {
        for (i in 0 until pollenPool.size) {
            if (!pollenPool[i].active) return pollenPool[i]
        }
        return null
    }

    fun configureParticleForFlavor(
        slot: FlowingParticle,
        flavor: SeekbarFlavor,
        fraction: Float,
        dirSign: Float,
        speedMinDp: Float,
        speedMaxDp: Float,
        preSeedAgeSec: Float = 0f,
        preSeedDistPx: Float = 0f,
    ) {
        val trackLeft = trackInsetPx
        val trackRight = canvasWidthPx - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 8f) return

        val playheadX = trackLeft + fraction * trackWidth
        val centerY = canvasHeightPx * 0.5f
        val speedDp = speedMinDp + random.nextFloat() * (speedMaxDp - speedMinDp)
        val omegaDir = if (random.nextBoolean()) 1f else -1f
        val rollVal = random.nextFloat()

        slot.active = true
        slot.flavor = flavor
        slot.isSecondary = false
        slot.isTertiary = false
        slot.x = (playheadX + dirSign * 2f * pxPerDp + dirSign * preSeedDistPx)
            .coerceIn(trackLeft + 2f * pxPerDp, trackRight - 2f * pxPerDp)
        slot.vx = dirSign * speedDp * pxPerDp
        slot.vy = 0f
        slot.orbitAngleRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.phase = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.startRadiusPx = 4.5f * pxPerDp
        slot.endRadiusPx = (10.0f + random.nextFloat() * 3.0f) * pxPerDp
        slot.life = 2.2f + random.nextFloat() * 1.0f
        slot.age = preSeedAgeSec.coerceIn(0f, slot.life * 0.65f)
        slot.rollDeg = random.nextFloat() * 360f
        slot.pitchRad = random.nextFloat() * HanabiraTokens.TWO_PI_F
        slot.pitchSpeedRad = 1.0f + random.nextFloat() * 1.2f
        slot.useCoreColor = random.nextFloat() < 0.42f

        when (flavor) {
            SeekbarFlavor.HANABIRA -> {
                slot.isSecondary = rollVal < 0.28f
                slot.orbitOmegaRad = omegaDir * (1.15f + random.nextFloat() * 0.90f)
                slot.sizePx = if (slot.isSecondary) {
                    (6.5f + random.nextFloat() * 1.7f) * pxPerDp // 6.5..8.2 dp mini blossom
                } else {
                    (5.0f + random.nextFloat() * 2.2f) * pxPerDp // 5.0..7.2 dp notched petal
                }
                slot.rollSpeedDeg = omegaDir * (if (slot.isSecondary) 14f else 28f + random.nextFloat() * 34f)
            }
            SeekbarFlavor.YUKI -> {
                slot.isSecondary = rollVal < 0.40f // 4-point frost diamond
                slot.orbitOmegaRad = omegaDir * (0.4f + random.nextFloat() * 0.35f)
                slot.driftYBase = centerY - (8.0f + random.nextFloat() * 8.0f) * pxPerDp + (preSeedAgeSec * 5f * pxPerDp)
                slot.vy = (4.0f + random.nextFloat() * 5.0f) * pxPerDp // slow sink
                slot.sizePx = if (slot.isSecondary) {
                    (3.5f + random.nextFloat() * 1.5f) * pxPerDp
                } else {
                    (6.0f + random.nextFloat() * 2.2f) * pxPerDp
                }
                slot.rollSpeedDeg = omegaDir * 34f // ~0.6 rad/s steady crystalline spin
            }
            SeekbarFlavor.HINOKO -> {
                slot.isSecondary = rollVal < 0.36f // glowing micro cinder dot
                slot.orbitOmegaRad = omegaDir * (0.8f + random.nextFloat() * 0.6f)
                slot.driftYBase = centerY + (random.nextFloat() - 0.3f) * 6f * pxPerDp - (preSeedAgeSec * 6f * pxPerDp)
                slot.vy = -(6.0f + random.nextFloat() * 7.0f) * pxPerDp // buoyant upward drift
                slot.sizePx = if (slot.isSecondary) {
                    (2.0f + random.nextFloat() * 1.0f) * pxPerDp
                } else {
                    (4.5f + random.nextFloat() * 2.3f) * pxPerDp
                }
                slot.rollSpeedDeg = 0f
            }
            SeekbarFlavor.HOTARU -> {
                slot.isSecondary = rollVal < 0.28f // delicate fan-shaped ginkgo leaf
                slot.orbitOmegaRad = omegaDir * (0.9f + random.nextFloat() * 0.7f)
                slot.driftYBase = centerY + (random.nextFloat() - 0.5f) * 10f * pxPerDp
                slot.sizePx = if (slot.isSecondary) {
                    (6.0f + random.nextFloat() * 1.6f) * pxPerDp
                } else {
                    (2.2f + random.nextFloat() * 0.6f) * pxPerDp // firefly core
                }
                slot.rollSpeedDeg = omegaDir * (if (slot.isSecondary) 18f else 0f)
            }
            SeekbarFlavor.KOMOREBI -> {
                slot.isSecondary = rollVal < 0.34f // translucent morning dew mote
                slot.orbitOmegaRad = omegaDir * (1.10f + random.nextFloat() * 0.75f)
                slot.sizePx = if (slot.isSecondary) {
                    (2.0f + random.nextFloat() * 1.2f) * pxPerDp
                } else {
                    (6.5f + random.nextFloat() * 2.0f) * pxPerDp // slender bamboo leaf
                }
                slot.rollSpeedDeg = 0f
            }
            SeekbarFlavor.HOSHIZORA -> {
                slot.isSecondary = rollVal in 0.64f..0.84f // hairline crescent moon
                slot.isTertiary = rollVal > 0.84f // pinpoint dust star
                slot.orbitOmegaRad = omegaDir * (1.05f + random.nextFloat() * 0.70f)
                slot.sizePx = when {
                    slot.isTertiary -> (1.4f + random.nextFloat() * 0.6f) * pxPerDp
                    slot.isSecondary -> (5.5f + random.nextFloat() * 1.3f) * pxPerDp
                    else -> (4.8f + random.nextFloat() * 2.4f) * pxPerDp
                }
                slot.rollSpeedDeg = omegaDir * (if (slot.isSecondary) 10f else 18f)
            }
            SeekbarFlavor.SUMI -> {
                slot.isSecondary = rollVal in 0.50f..0.80f // soft-edged silver ink mist ring
                slot.isTertiary = rollVal > 0.80f // micro dust mote
                slot.orbitOmegaRad = omegaDir * (0.92f + random.nextFloat() * 0.65f) // ~0.8x zen speed
                slot.sizePx = when {
                    slot.isTertiary -> (1.6f + random.nextFloat() * 0.8f) * pxPerDp
                    slot.isSecondary -> (5.0f + random.nextFloat() * 2.4f) * pxPerDp
                    else -> (4.6f + random.nextFloat() * 1.8f) * pxPerDp
                }
                slot.rollSpeedDeg = omegaDir * 16f
            }
        }

        val lifeT = (slot.age / slot.life).coerceIn(0f, 1f)
        val radius = slot.startRadiusPx + (slot.endRadiusPx - slot.startRadiusPx) * lifeT
        slot.y = when (flavor) {
            SeekbarFlavor.YUKI, SeekbarFlavor.HINOKO, SeekbarFlavor.HOTARU ->
                slot.driftYBase.coerceIn(corridorMarginPx, (canvasHeightPx - corridorMarginPx).coerceAtLeast(corridorMarginPx))
            else ->
                (centerY + sin(slot.orbitAngleRad) * radius)
                    .coerceIn(corridorMarginPx, (canvasHeightPx - corridorMarginPx).coerceAtLeast(corridorMarginPx))
        }
        slot.z = cos(slot.orbitAngleRad)
        hasActiveParticles = true
    }

    fun seedInitialStreamIfNeeded(fraction: Float) {
        if (hasSeededInitialStream || animationsDisabled || !isPlaying || fraction <= 0.12f) return
        val trackWidth = (canvasWidthPx - 2f * trackInsetPx).coerceAtLeast(0f)
        if (trackWidth <= 16f) return

        val filledSpan = fraction * trackWidth
        val maxDist = (filledSpan * 0.65f).coerceAtMost(110f * pxPerDp)
        for (i in 0 until 4) {
            val slot = findFreeParticleSlot() ?: break
            val u = (i + 0.4f) / 4.4f
            configureParticleForFlavor(
                slot = slot,
                flavor = currentFlavor,
                fraction = fraction,
                dirSign = -1f,
                speedMinDp = 14f,
                speedMaxDp = 28f,
                preSeedAgeSec = 0.25f + u * 1.15f,
                preSeedDistPx = u * maxDist,
            )
        }
        hasSeededInitialStream = true
    }

    fun spawnScrubWindBurst(fraction: Float, dragDeltaX: Float) {
        if (animationsDisabled) return
        val nowNanos = System.nanoTime()
        if (nowNanos - lastScrubSpawnNanos < 52_000_000L) return
        lastScrubSpawnNanos = nowNanos

        val trackLeft = trackInsetPx
        val trackRight = canvasWidthPx - trackInsetPx
        val trackWidth = trackRight - trackLeft
        if (trackWidth <= 1f) return

        val playheadX = trackLeft + fraction * trackWidth
        val centerY = canvasHeightPx * 0.5f
        val dir = if (dragDeltaX >= 0f) -1f else 1f
        val slot = findFreeParticleSlot()
        if (slot != null) {
            configureParticleForFlavor(
                slot = slot,
                flavor = currentFlavor,
                fraction = fraction,
                dirSign = dir,
                speedMinDp = 45f,
                speedMaxDp = 75f,
            )
            slot.life = 0.95f + random.nextFloat() * 0.45f
        }

        val sparkCount = if (abs(dragDeltaX) > 6f * pxPerDp) 2 else 1
        for (i in 0 until sparkCount) {
            val spark = findFreePollenSlot() ?: break
            val speedDp = 45f + random.nextFloat() * 30f
            spark.active = true
            spark.useAuraColor = random.nextFloat() < 0.42f
            spark.x = playheadX + dir * (1f + random.nextFloat() * 2f) * pxPerDp
            spark.y = (centerY + (random.nextFloat() - 0.5f) * 6f * pxPerDp)
                .coerceIn(corridorMarginPx, (canvasHeightPx - corridorMarginPx).coerceAtLeast(corridorMarginPx))
            spark.vx = dir * speedDp * pxPerDp
            spark.vy = (random.nextFloat() - 0.5f) * 42f * pxPerDp
            spark.radiusPx = (0.80f + random.nextFloat() * 0.35f) * pxPerDp
            spark.age = 0f
            spark.life = 0.40f + random.nextFloat() * 0.25f
            hasActiveParticles = true
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            hasSeededInitialStream = false
        }
    }

    // Continuous zen frame clock: stays alive while visible & resumed (including paused calm breathing)
    // and exits cleanly when collapsed/off-screen or lifecycle paused to save battery.
    LaunchedEffect(isVisible, animationsDisabled, isLifecycleResumed) {
        if (!isVisible || !isLifecycleResumed) return@LaunchedEffect

        if (animationsDisabled) {
            val cfg = currentConfig
            val ampFactorNow = currentAmpFactor
            currentAmpDp = if (currentIsPlaying || currentIsDragging) cfg.amplitudeDp else cfg.amplitudeDp * ampFactorNow
            orbiterSpinBoost = 0f
            orbiterRadiusScale = 1f
            orbiterAlphaScale = if (currentIsPlaying || currentIsDragging) 1.0f else 0.58f
            orbPulseTimer = 0f
            energyHaloBoost = 0f
            frameTick++
            return@LaunchedEffect
        }

        var lastNanos = 0L
        while (true) {
            withFrameNanos { nowNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = nowNanos

                val cfg = currentConfig
                val playingNow = currentIsPlaying
                val draggingNow = currentIsDragging
                val ampFactorNow = currentAmpFactor
                val speedFactorNow = currentSpeedFactor

                val targetAmpDp = if (draggingNow) {
                    maxOf(cfg.amplitudeDp * 1.10f, cfg.amplitudeDp * ampFactorNow)
                } else {
                    cfg.amplitudeDp * ampFactorNow
                }
                val ampAlpha = 1f - exp(-dt / HanabiraTokens.AMP_SETTLE_TAU_SEC)
                currentAmpDp += (targetAmpDp - currentAmpDp) * ampAlpha
                if (abs(currentAmpDp - targetAmpDp) < 0.005f) {
                    currentAmpDp = targetAmpDp
                }

                val flavorNow = currentFlavor
                val zenScale = if (flavorNow == SeekbarFlavor.SUMI) 0.80f else 1.0f
                val motionMul = zenScale * cfg.waveSpeed.coerceIn(0.05f, 4.0f) * speedFactorNow.coerceIn(0f, 1.5f)

                // Continuous silk wave & aura filament phase progression (calm slow breathing on pause)
                if (motionMul > 0.001f) {
                    wavePhaseRad = (wavePhaseRad + dt * HanabiraTokens.WAVE_PHASE_SPEED_RAD * motionMul) % HanabiraTokens.TWO_PI_F
                    filamentPhaseA = (filamentPhaseA + dt * (HanabiraTokens.WAVE_PHASE_SPEED_RAD * 0.72f + 0.28f) * motionMul) % HanabiraTokens.TWO_PI_F
                    filamentPhaseB = (filamentPhaseB - dt * (HanabiraTokens.WAVE_PHASE_SPEED_RAD * 1.24f - 0.18f) * motionMul) % HanabiraTokens.TWO_PI_F
                    if (filamentPhaseB < 0f) filamentPhaseB += HanabiraTokens.TWO_PI_F
                }

                if (playingNow) {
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
                val targetHaloBoost = if (playingNow && OzoneAudioEnergyBus.visualizerTapActive) {
                    val snap = OzoneAudioEnergyBus.readSnapshot()
                    if (snap.isLive) (snap.overall.coerceIn(0f, 1f) * 0.08f) else 0f
                } else {
                    0f
                }
                energyHaloBoost += (targetHaloBoost - energyHaloBoost) * (1f - exp(-dt * 8f))

                // Continuous calm playhead orbiters (never freeze dead on pause)
                val targetOrbiterRadius = if (draggingNow) 1.22f else 1.0f
                val targetOrbiterAlpha = if (playingNow || draggingNow) 1.0f else 0.58f
                val orbLerp = 1f - exp(-dt * 6.5f)
                orbiterRadiusScale += (targetOrbiterRadius - orbiterRadiusScale) * orbLerp
                orbiterAlphaScale += (targetOrbiterAlpha - orbiterAlphaScale) * (1f - exp(-dt * 4.5f))
                val baseSpeedMul = (if (draggingNow) 0.85f else speedFactorNow.coerceIn(0f, 1.5f)) * zenScale * cfg.waveSpeed.coerceIn(0.05f, 4.0f)
                orbiterSpinBoost *= exp(-dt * 4.0f)
                if (abs(orbiterSpinBoost) < 0.015f) orbiterSpinBoost = 0f

                for (i in 0 until orbiters.size) {
                    val o = orbiters[i]
                    val signedBoost = if (o.baseSpeedRad >= 0f) orbiterSpinBoost else -orbiterSpinBoost
                    o.angleRad = (o.angleRad + (o.baseSpeedRad * baseSpeedMul + signedBoost) * dt) % HanabiraTokens.TWO_PI_F
                    o.rollDeg = (o.rollDeg + (if (o.baseSpeedRad >= 0f) 20f else -20f) * baseSpeedMul * dt) % 360f
                }

                // Airy calm spawn cadence: 340..480ms while playing
                if (playingNow && canvasWidthPx > 2f) {
                    val activeFrac = if (draggingNow) {
                        dragFraction
                    } else {
                        currentFractionProvider?.invoke()?.coerceIn(0f, 1f) ?: currentExternalFraction
                    }
                    seedInitialStreamIfNeeded(activeFrac)

                    spawnCountdownSec -= dt
                    if (spawnCountdownSec <= 0f) {
                        val slot = findFreeParticleSlot()
                        if (slot != null) {
                            configureParticleForFlavor(
                                slot = slot,
                                flavor = flavorNow,
                                fraction = activeFrac,
                                dirSign = -1f,
                                speedMinDp = 14f,
                                speedMaxDp = 28f,
                            )
                        }
                        spawnCountdownSec = 0.34f + random.nextFloat() * 0.14f
                    }
                }

                // Update particles with per-flavor physics
                var anyActive = false
                val minY = corridorMarginPx
                val maxY = (canvasHeightPx - corridorMarginPx).coerceAtLeast(minY)
                val centerY = canvasHeightPx * 0.5f
                val trackLeft = trackInsetPx
                val trackRight = (canvasWidthPx - trackInsetPx).coerceAtLeast(trackLeft + 1f)

                for (i in 0 until particlePool.size) {
                    val p = particlePool[i]
                    if (!p.active) continue
                    p.age += dt
                    if (p.age >= p.life || p.x < trackLeft - 6f * pxPerDp || p.x > trackRight + 6f * pxPerDp) {
                        p.active = false
                        continue
                    }
                    anyActive = true
                    val lifeT = (p.age / p.life).coerceIn(0f, 1f)

                    when (p.flavor) {
                        SeekbarFlavor.YUKI -> {
                            val sway = sin(p.age * 1.4f + p.phase) * 8.0f * pxPerDp
                            p.x += (p.vx + sway) * dt
                            p.driftYBase += p.vy * dt
                            p.y = p.driftYBase.coerceIn(minY, maxY)
                            p.orbitAngleRad = (p.orbitAngleRad + p.orbitOmegaRad * dt) % HanabiraTokens.TWO_PI_F
                            p.z = cos(p.orbitAngleRad)
                            p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                        }
                        SeekbarFlavor.HINOKO -> {
                            val curl = sin(p.age * 2.2f + p.phase) * 5.0f * pxPerDp
                            val stepX = (p.vx) * dt
                            val stepY = (p.vy + curl) * dt
                            p.x += stepX
                            p.driftYBase += stepY
                            p.y = p.driftYBase.coerceIn(minY, (centerY + 6f * pxPerDp).coerceAtMost(maxY))
                            p.orbitAngleRad = (p.orbitAngleRad + p.orbitOmegaRad * dt) % HanabiraTokens.TWO_PI_F
                            p.z = cos(p.orbitAngleRad)
                            p.rollDeg = (atan2(stepY, stepX) * (180.0 / PI)).toFloat()
                        }
                        SeekbarFlavor.HOTARU -> {
                            val fx = sin(p.age * 1.1f + p.phase) * 7.5f * pxPerDp
                            val fy = cos(p.age * 0.7f + p.phase) * 11.0f * pxPerDp
                            p.x += (p.vx + fx) * dt
                            p.y = (p.driftYBase + fy).coerceIn(minY, maxY)
                            p.orbitAngleRad = (p.orbitAngleRad + p.orbitOmegaRad * dt) % HanabiraTokens.TWO_PI_F
                            p.z = cos(p.orbitAngleRad)
                            p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                        }
                        SeekbarFlavor.KOMOREBI -> {
                            p.x += p.vx * dt
                            p.vx *= exp(-dt * 0.12f)
                            p.orbitAngleRad = (p.orbitAngleRad + p.orbitOmegaRad * dt) % HanabiraTokens.TWO_PI_F
                            val radius = p.startRadiusPx + (p.endRadiusPx - p.startRadiusPx) * lifeT
                            p.y = (centerY + sin(p.orbitAngleRad) * radius).coerceIn(minY, maxY)
                            p.z = cos(p.orbitAngleRad)
                            p.rollDeg = sin(p.age * 1.8f + p.phase) * 38f
                        }
                        SeekbarFlavor.HOSHIZORA -> {
                            p.x += p.vx * dt
                            p.orbitAngleRad = (p.orbitAngleRad + p.orbitOmegaRad * dt) % HanabiraTokens.TWO_PI_F
                            val radius = p.startRadiusPx + (p.endRadiusPx - p.startRadiusPx) * lifeT
                            p.y = (centerY + sin(p.orbitAngleRad) * radius).coerceIn(minY, maxY)
                            p.z = cos(p.orbitAngleRad)
                            p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                        }
                        SeekbarFlavor.SUMI -> {
                            p.x += (p.vx * 0.80f) * dt
                            p.orbitAngleRad = (p.orbitAngleRad + (p.orbitOmegaRad * 0.80f) * dt) % HanabiraTokens.TWO_PI_F
                            val radius = p.startRadiusPx + (p.endRadiusPx - p.startRadiusPx) * lifeT
                            p.y = (centerY + sin(p.orbitAngleRad) * radius).coerceIn(minY, maxY)
                            p.z = cos(p.orbitAngleRad)
                            p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                        }
                        SeekbarFlavor.HANABIRA -> {
                            p.x += p.vx * dt
                            p.vx *= exp(-dt * 0.14f)
                            p.orbitAngleRad = (p.orbitAngleRad + p.orbitOmegaRad * dt) % HanabiraTokens.TWO_PI_F
                            val radius = p.startRadiusPx + (p.endRadiusPx - p.startRadiusPx) * lifeT
                            p.y = (centerY + sin(p.orbitAngleRad) * radius).coerceIn(minY, maxY)
                            p.z = cos(p.orbitAngleRad)
                            p.rollDeg = (p.rollDeg + p.rollSpeedDeg * dt) % 360f
                            p.pitchRad = (p.pitchRad + p.pitchSpeedRad * dt) % HanabiraTokens.TWO_PI_F
                        }
                    }
                }

                // Update scrub micro-sparks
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
            }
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
                                    orbiterSpinBoost = (orbiterSpinBoost + abs(deltaX) * 0.14f).coerceIn(0f, 3.8f)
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

        val orbScale = config.orbitScale.coerceIn(0.4f, 2.2f)
        val minY = corridorMarginPx
        val maxY = (height - corridorMarginPx).coerceAtLeast(minY)
        for (i in 0 until orbiters.size) {
            val o = orbiters[i]
            val rx = o.rxDp * this.density * orbiterRadiusScale * orbScale
            val ry = o.ryDp * this.density * orbiterRadiusScale * orbScale
            val lx = cos(o.angleRad) * rx
            val ly = sin(o.angleRad) * ry
            o.x = playheadX + (lx * o.tiltCos - ly * o.tiltSin)
            o.y = (centerY + (lx * o.tiltSin + ly * o.tiltCos)).coerceIn(minY, maxY)
            o.z = sin(o.angleRad)
        }

        // ============================================================
        // PASS 1 — Back-Half Orbiting Motifs (z < 0)
        // ============================================================
        drawDepthPass(
            particlePool = particlePool,
            orbiters = orbiters,
            paths = paths,
            brushCache = brushCache,
            activeFlavor = activeFlavor,
            drawFrontHalf = false,
            trackLeft = trackLeft,
            leftEdgeFadePx = leftEdgeFadePx,
            pxPerDp = this.density,
            miniStamenRadiusPx = miniStamenRadiusPx,
            orbiterAlphaScale = orbiterAlphaScale,
            orbitScale = orbScale,
            waveBodyColor = waveBodyColor,
            orbCoreColor = orbCoreColor,
            accentColor = accentColor,
            mistRingStroke = mistRingStroke,
            snowflakeUnitStroke = snowflakeUnitStroke,
            bambooVeinUnitStroke = bambooVeinUnitStroke,
        )

        // ============================================================
        // PASS 2 — Unfilled Track + Soft Glow + Silk-Ribbon Wave + Orb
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
            val glowAlpha = config.glowAlpha.coerceIn(0f, 0.60f)
            val glowColor = lerp(waveBodyColor, auraFilamentColor, 0.35f).copy(alpha = glowAlpha)
            val waveBrush = brushCache.getWaveBrush(
                startX = trackLeft,
                endX = playheadX,
                tail = waveTailColor,
                body = waveBodyColor,
                core = orbCoreColor,
            )
            val auraOuterAlpha = if (isDragging) 0.11f else 0.08f
            val auraInnerAlpha = if (isDragging) 0.16f else 0.11f

            if (ampPx <= 0.15f) {
                if (glowAlpha > 0.005f) {
                    drawLine(
                        color = glowColor,
                        start = Offset(trackLeft, centerY),
                        end = Offset(playheadX, centerY),
                        strokeWidth = glowStrokePx,
                        cap = StrokeCap.Round,
                    )
                }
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
                paths.wave.reset()
                paths.filamentA.reset()
                paths.filamentB.reset()
                val k = HanabiraTokens.TWO_PI_F / wavelengthPx
                val hBlend = config.harmonicBlend.coerceIn(0f, 0.45f)
                val stepPx = 2.dp.toPx().coerceAtLeast(1.5f)
                val filAmpMulA = if (activeFlavor == SeekbarFlavor.HINOKO) 1.32f else 1.48f
                val filAmpMulB = if (activeFlavor == SeekbarFlavor.HINOKO) 1.18f else 1.25f
                val ampA = ampPx * filAmpMulA
                val ampB = ampPx * filAmpMulB

                var x = trackLeft
                var first = true
                while (x <= playheadX) {
                    val distStart = x - trackLeft
                    val distEnd = playheadX - x
                    val taper = smoothstep01(distStart / startTaperPx) * smoothstep01(distEnd / endTaperPx)

                    val silkWave = sin(distStart * k - wavePhaseRad) * (1f - hBlend) +
                        sin(2f * distStart * k - wavePhaseRad * 1.45f + 0.6f) * hBlend
                    val yWave = centerY + silkWave * ampPx * taper
                    val yFilA = centerY + sin(distStart * (k * 0.72f) - filamentPhaseA) * ampA * taper
                    val yFilB = centerY + sin(distStart * (k * 1.28f) - filamentPhaseB) * ampB * taper

                    if (first) {
                        paths.wave.moveTo(x, yWave)
                        paths.filamentA.moveTo(x, yFilA)
                        paths.filamentB.moveTo(x, yFilB)
                        first = false
                    } else {
                        paths.wave.lineTo(x, yWave)
                        paths.filamentA.lineTo(x, yFilA)
                        paths.filamentB.lineTo(x, yFilB)
                    }
                    if (x == playheadX) break
                    x = (x + stepPx).coerceAtMost(playheadX)
                }

                if (glowAlpha > 0.005f) {
                    drawPath(
                        path = paths.wave,
                        color = glowColor,
                        style = glowStroke,
                    )
                }
                drawPath(
                    path = paths.wave,
                    color = auraFilamentColor.copy(alpha = auraOuterAlpha),
                    style = auraOuterStroke,
                )
                drawPath(
                    path = paths.wave,
                    color = auraFilamentColor.copy(alpha = auraInnerAlpha),
                    style = auraInnerStroke,
                )

                val filVisibility = (ampPx / (config.amplitudeDp.coerceAtLeast(1f) * this.density)).coerceIn(0f, 1f)
                if (filVisibility > 0.04f) {
                    drawPath(
                        path = paths.filamentA,
                        brush = brushCache.getFilamentABrush(trackLeft, playheadX, auraFilamentColor, 0.15f * filVisibility),
                        style = filamentAStroke,
                    )
                    drawPath(
                        path = paths.filamentB,
                        brush = brushCache.getFilamentBBrush(trackLeft, playheadX, orbCoreColor, 0.10f * filVisibility),
                        style = filamentBStroke,
                    )
                }

                drawPath(
                    path = paths.wave,
                    brush = waveBrush,
                    style = waveStroke,
                )

                // Whisper-soft slow traveling energy current (4.0s cycle)
                if (isPlaying && filledSpan > 16f) {
                    val pulseWidthPx = filledSpan * 0.18f
                    val pulseCenterX = trackLeft + pulseU * filledSpan
                    for (layer in 0 until 3) {
                        val halfLen = pulseWidthPx * (0.50f - layer * 0.14f)
                        val layerAlpha = when (layer) {
                            0 -> 0.12f
                            1 -> 0.22f
                            else -> 0.38f
                        }
                        val segStart = (pulseCenterX - halfLen).coerceAtLeast(trackLeft)
                        val segEnd = (pulseCenterX + halfLen).coerceAtMost(playheadX)
                        if (segEnd <= segStart + 1f) continue

                        paths.pulse.reset()
                        var px = segStart
                        var segFirst = true
                        while (px <= segEnd) {
                            val ds = px - trackLeft
                            val de = playheadX - px
                            val tp = smoothstep01(ds / startTaperPx) * smoothstep01(de / endTaperPx)
                            val silkP = sin(ds * k - wavePhaseRad) * (1f - hBlend) +
                                sin(2f * ds * k - wavePhaseRad * 1.45f + 0.6f) * hBlend
                            val py = centerY + silkP * ampPx * tp
                            if (segFirst) {
                                paths.pulse.moveTo(px, py)
                                segFirst = false
                            } else {
                                paths.pulse.lineTo(px, py)
                            }
                            if (px == segEnd) break
                            px = (px + stepPx).coerceAtMost(segEnd)
                        }
                        drawPath(
                            path = paths.pulse,
                            color = orbCoreColor.copy(alpha = layerAlpha),
                            style = waveStroke,
                        )
                    }
                }
            }
        }

        // Clean luminous playhead orb (NO motif glued on the center dot)
        val orbPulse = if (orbPulseTimer > 0f) {
            val u = 1f - (orbPulseTimer / HanabiraTokens.ORB_PULSE_DURATION_SEC).coerceIn(0f, 1f)
            sin(u * PI).toFloat()
        } else {
            0f
        }
        val thumbRadiusPx = thumbRadiusDp.toPx()
        val baseHaloAlpha = if (isDragging) 0.26f else 0.18f
        val haloAlpha = (baseHaloAlpha + orbPulse * 0.08f + energyHaloBoost).coerceIn(0f, 0.36f)
        val haloRadiusPx = thumbRadiusPx * (1.85f + orbPulse * 0.24f)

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
        // PASS 3 — Front-Half Orbiting Motifs & Scrub Sparks (z >= 0)
        // ============================================================
        drawDepthPass(
            particlePool = particlePool,
            orbiters = orbiters,
            paths = paths,
            brushCache = brushCache,
            activeFlavor = activeFlavor,
            drawFrontHalf = true,
            trackLeft = trackLeft,
            leftEdgeFadePx = leftEdgeFadePx,
            pxPerDp = this.density,
            miniStamenRadiusPx = miniStamenRadiusPx,
            orbiterAlphaScale = orbiterAlphaScale,
            orbitScale = orbScale,
            waveBodyColor = waveBodyColor,
            orbCoreColor = orbCoreColor,
            accentColor = accentColor,
            mistRingStroke = mistRingStroke,
            snowflakeUnitStroke = snowflakeUnitStroke,
            bambooVeinUnitStroke = bambooVeinUnitStroke,
        )

        for (i in 0 until pollenPool.size) {
            val s = pollenPool[i]
            if (!s.active) continue
            val t = (s.age / s.life).coerceIn(0f, 1f)
            val fade = (1f - t) * (1f - t)
            val leftFade = smoothstep01((s.x - trackLeft) / leftEdgeFadePx)
            val alpha = 0.88f * fade * leftFade
            if (alpha <= 0.01f) continue
            val sparkColor = if (s.useAuraColor) auraFilamentColor else accentColor
            drawCircle(
                color = sparkColor.copy(alpha = alpha),
                radius = s.radiusPx * (1f - t * 0.35f),
                center = Offset(s.x, s.y),
            )
        }
    }
}

private fun DrawScope.drawDepthPass(
    particlePool: Array<FlowingParticle>,
    orbiters: Array<PlayheadOrbiter>,
    paths: HanabiraPaths,
    brushCache: HanabiraBrushCache,
    activeFlavor: SeekbarFlavor,
    drawFrontHalf: Boolean,
    trackLeft: Float,
    leftEdgeFadePx: Float,
    pxPerDp: Float,
    miniStamenRadiusPx: Float,
    orbiterAlphaScale: Float,
    orbitScale: Float,
    waveBodyColor: Color,
    orbCoreColor: Color,
    accentColor: Color,
    mistRingStroke: Stroke,
    snowflakeUnitStroke: Stroke,
    bambooVeinUnitStroke: Stroke,
) {
    // Flowing flavor-matched particles (uses each particle's own snapshotted flavor!)
    for (i in 0 until particlePool.size) {
        val p = particlePool[i]
        if (!p.active) continue
        val isFront = p.z >= 0f
        if (isFront != drawFrontHalf) continue

        val t = (p.age / p.life).coerceIn(0f, 1f)
        val bloomFactor = (p.age / HanabiraTokens.BLOOM_IN_SEC).coerceIn(0f, 1f)
        val lifeFade = if (t > 0.58f) (1f - t) / 0.42f else 1f
        val leftFade = smoothstep01((p.x - trackLeft) / leftEdgeFadePx)

        val depthScale: Float
        val depthAlpha: Float
        if (isFront) {
            val zNorm = p.z.coerceIn(0f, 1f)
            depthScale = 0.94f + 0.20f * zNorm
            depthAlpha = 0.72f + 0.18f * zNorm
        } else {
            val zNorm = (p.z + 1f).coerceIn(0f, 1f)
            depthScale = 0.68f + 0.18f * zNorm
            depthAlpha = 0.28f + 0.18f * zNorm
        }

        val flavorMod = when (p.flavor) {
            SeekbarFlavor.YUKI -> 0.74f + 0.26f * abs(sin(p.age * 2.6f + p.phase))
            SeekbarFlavor.HINOKO -> 0.68f + 0.32f * (0.5f + 0.5f * sin(p.age * 9.0f + p.phase))
            SeekbarFlavor.HOTARU -> if (!p.isSecondary) {
                val b = 0.5f + 0.5f * sin(p.age * 1.9f + p.phase)
                0.14f + 0.86f * b * b
            } else 1f
            SeekbarFlavor.HOSHIZORA -> {
                val tw = 0.5f + 0.5f * sin(p.age * 2.4f + p.phase)
                0.42f + 0.58f * tw * tw
            }
            else -> 1f
        }

        val alpha = depthAlpha * bloomFactor * lifeFade * leftFade * flavorMod * (HanabiraTokens.PEAK_FRONT_ALPHA / 0.90f)
        if (alpha <= 0.01f) continue

        val pPalette = basePaletteFor(p.flavor)
        val primaryColor = if (p.useCoreColor) pPalette.orbCore else pPalette.waveBody
        val scalePop = (0.40f + 0.60f * bloomFactor) * depthScale

        drawFlavorMotif(
            flavor = p.flavor,
            isSecondary = p.isSecondary,
            isTertiary = p.isTertiary,
            paths = paths,
            brushCache = brushCache,
            cx = p.x,
            cy = p.y,
            sizePx = p.sizePx * scalePop,
            rotationDeg = p.rollDeg,
            pitchRad = p.pitchRad,
            miniStamenRadiusPx = miniStamenRadiusPx * depthScale,
            primaryColor = primaryColor,
            orbCoreColor = pPalette.orbCore,
            accentColor = pPalette.accent,
            alpha = alpha,
            mistRingStroke = mistRingStroke,
            snowflakeUnitStroke = snowflakeUnitStroke,
            bambooVeinUnitStroke = bambooVeinUnitStroke,
        )
    }

    // Playhead orbiters smoothly adopt active flavor's shape & crossfaded palette
    for (i in 0 until orbiters.size) {
        val o = orbiters[i]
        val isFront = o.z >= 0f
        if (isFront != drawFrontHalf) continue

        val depthScale: Float
        val depthAlpha: Float
        if (isFront) {
            val zNorm = o.z.coerceIn(0f, 1f)
            depthScale = 0.94f + 0.20f * zNorm
            depthAlpha = 0.74f + 0.18f * zNorm
        } else {
            val zNorm = (o.z + 1f).coerceIn(0f, 1f)
            depthScale = 0.68f + 0.18f * zNorm
            depthAlpha = 0.28f + 0.18f * zNorm
        }

        val alpha = depthAlpha * orbiterAlphaScale
        if (alpha <= 0.01f) continue
        val primaryColor = if (o.useCoreColor) orbCoreColor else waveBodyColor

        drawFlavorMotif(
            flavor = activeFlavor,
            isSecondary = o.isSecondaryShape,
            isTertiary = false,
            paths = paths,
            brushCache = brushCache,
            cx = o.x,
            cy = o.y,
            sizePx = o.sizeDp * pxPerDp * depthScale * orbitScale,
            rotationDeg = o.rollDeg + 45f,
            pitchRad = o.angleRad,
            miniStamenRadiusPx = miniStamenRadiusPx * depthScale * orbitScale,
            primaryColor = primaryColor,
            orbCoreColor = orbCoreColor,
            accentColor = accentColor,
            alpha = alpha,
            mistRingStroke = mistRingStroke,
            snowflakeUnitStroke = snowflakeUnitStroke,
            bambooVeinUnitStroke = bambooVeinUnitStroke,
        )
    }
}

private fun DrawScope.drawFlavorMotif(
    flavor: SeekbarFlavor,
    isSecondary: Boolean,
    isTertiary: Boolean,
    paths: HanabiraPaths,
    brushCache: HanabiraBrushCache,
    cx: Float,
    cy: Float,
    sizePx: Float,
    rotationDeg: Float,
    pitchRad: Float,
    miniStamenRadiusPx: Float,
    primaryColor: Color,
    orbCoreColor: Color,
    accentColor: Color,
    alpha: Float,
    mistRingStroke: Stroke,
    snowflakeUnitStroke: Stroke,
    bambooVeinUnitStroke: Stroke,
) {
    when (flavor) {
        SeekbarFlavor.HANABIRA -> {
            if (isSecondary) {
                drawMiniSakuraBlossom(
                    petalPath = paths.sakuraPetal,
                    cx = cx,
                    cy = cy,
                    petalRadiusPx = sizePx * 0.5f,
                    stamenRadiusPx = miniStamenRadiusPx,
                    rotationDeg = rotationDeg,
                    petalColor = primaryColor,
                    stamenColor = accentColor,
                    alpha = alpha,
                )
            } else {
                val pitchScale = 0.30f + 0.70f * abs(cos(pitchRad))
                drawScaledPath(paths.sakuraPetal, cx, cy, sizePx * pitchScale, sizePx, rotationDeg, primaryColor, alpha)
            }
        }
        SeekbarFlavor.YUKI -> {
            if (isSecondary) {
                val r = sizePx * 0.5f
                drawScaledPath(paths.star4, cx, cy, r, r, rotationDeg, accentColor, alpha)
            } else {
                val r = sizePx * 0.5f
                withTransform({
                    translate(left = cx, top = cy)
                    rotate(degrees = rotationDeg, pivot = Offset.Zero)
                    scale(scaleX = r, scaleY = r, pivot = Offset.Zero)
                }) {
                    drawPath(path = paths.snowflake, color = primaryColor, alpha = alpha, style = snowflakeUnitStroke)
                }
            }
        }
        SeekbarFlavor.HINOKO -> {
            if (isSecondary) {
                drawCircle(color = accentColor, radius = sizePx * 0.5f, center = Offset(cx, cy), alpha = alpha)
                drawCircle(color = orbCoreColor, radius = sizePx * 0.24f, center = Offset(cx, cy), alpha = alpha)
            } else {
                drawScaledPath(paths.ember, cx, cy, sizePx, sizePx * 0.9f, rotationDeg, primaryColor, alpha)
                drawScaledPath(paths.ember, cx, cy, sizePx * 0.55f, sizePx * 0.52f, rotationDeg, accentColor, alpha * 0.9f)
            }
        }
        SeekbarFlavor.HOTARU -> {
            if (isSecondary) {
                drawScaledPath(paths.ginkgo, cx, cy, sizePx, sizePx, rotationDeg, primaryColor, alpha)
            } else {
                val coreR = sizePx * 0.5f
                val haloR = coreR * 2.75f
                withTransform({
                    translate(left = cx, top = cy)
                    scale(scaleX = haloR, scaleY = haloR, pivot = Offset.Zero)
                }) {
                    drawCircle(
                        brush = brushCache.getFireflyHaloBrush(accentColor, alpha * 0.52f),
                        radius = 1f,
                        center = Offset.Zero,
                    )
                }
                drawCircle(color = orbCoreColor, radius = coreR, center = Offset(cx, cy), alpha = alpha)
            }
        }
        SeekbarFlavor.KOMOREBI -> {
            if (isSecondary) {
                drawCircle(color = accentColor, radius = sizePx * 0.5f, center = Offset(cx, cy), alpha = alpha * 0.72f)
                drawCircle(color = orbCoreColor, radius = sizePx * 0.26f, center = Offset(cx, cy), alpha = alpha)
            } else {
                withTransform({
                    translate(left = cx, top = cy)
                    rotate(degrees = rotationDeg, pivot = Offset.Zero)
                    scale(scaleX = sizePx, scaleY = sizePx, pivot = Offset.Zero)
                }) {
                    drawPath(path = paths.bambooLeaf, color = primaryColor, alpha = alpha)
                    drawPath(path = paths.bambooVein, color = orbCoreColor, alpha = alpha * 0.38f, style = bambooVeinUnitStroke)
                }
            }
        }
        SeekbarFlavor.HOSHIZORA -> {
            when {
                isTertiary -> drawCircle(color = orbCoreColor, radius = sizePx * 0.5f, center = Offset(cx, cy), alpha = alpha)
                isSecondary -> drawScaledPath(paths.crescent, cx, cy, sizePx * 0.52f, sizePx * 0.52f, rotationDeg, accentColor, alpha)
                else -> {
                    val r = sizePx * 0.52f
                    drawScaledPath(paths.star4, cx, cy, r, r, rotationDeg, orbCoreColor, alpha)
                }
            }
        }
        SeekbarFlavor.SUMI -> {
            when {
                isTertiary -> drawCircle(color = accentColor, radius = sizePx * 0.5f, center = Offset(cx, cy), alpha = alpha * 0.8f)
                isSecondary -> drawCircle(
                    color = primaryColor,
                    radius = sizePx * 0.5f,
                    center = Offset(cx, cy),
                    alpha = alpha * 0.58f,
                    style = mistRingStroke,
                )
                else -> {
                    val pitchScale = 0.45f + 0.55f * abs(cos(pitchRad))
                    drawScaledPath(paths.sakuraPetal, cx, cy, sizePx * pitchScale, sizePx, rotationDeg, primaryColor, alpha * 0.82f)
                }
            }
        }
    }
}

private fun DrawScope.drawScaledPath(
    path: Path,
    cx: Float,
    cy: Float,
    scaleX: Float,
    scaleY: Float,
    rotationDeg: Float,
    color: Color,
    alpha: Float,
) {
    withTransform({
        translate(left = cx, top = cy)
        rotate(degrees = rotationDeg, pivot = Offset.Zero)
        scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
    }) {
        drawPath(path = path, color = color, alpha = alpha)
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
                drawPath(path = petalPath, color = petalColor, alpha = alpha)
            }
        }
        drawCircle(color = stamenColor, radius = stamenRadiusPx, center = Offset.Zero, alpha = alpha)
    }
}
