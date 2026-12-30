/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled

// Monochrome Cinema Brutalist palette (pure OLED black center + silver mist perimeter).
internal val Kinetic3DBgBlack = Color(0xFF000000)
internal val Kinetic3DTextWhite = Color(0xFFF6F7FA)
internal val Kinetic3DMistSilver = Color(0xFFDCE2EC)
internal val Kinetic3DExtrudeFront = Color(0xFF686E7A)
internal val Kinetic3DExtrudeBevel = Color(0xFF525864)
internal val Kinetic3DExtrudeMid = Color(0xFF3E4450)
internal val Kinetic3DExtrudeBack = Color(0xFF1B1E24)
internal val Kinetic3DBackFaceLight = Color(0xFF585E6A)
internal val Kinetic3DBackFaceDark = Color(0xFF1B1E24)

private val KineticWaterfallPrev1Color = Color(0xFFC8CDD8)
private val KineticWaterfallPrev2Color = Color(0xFF8E95A3)
private val KineticOrbitalRingColor = Color(0xFFEAECEF)

private const val KINETIC_INSTRUMENTAL_BREAK_MS = 3500
private const val KINETIC_FAST_CADENCE_MS = 260f
private const val KINETIC_MAX_CHUNK_CHARS = 12
private const val KINETIC_SHORT_WORD_MERGE_MS = 360
private const val KINETIC_EXTRUSION_SLICES = 18
private const val KINETIC_MAX_EXTRUDE_DEPTH_DP = 16f
private const val KINETIC_PAUSE_DECEL_SECONDS = 0.35f
private const val KINETIC_PLAY_ACCEL_SECONDS = 0.25f

private const val KINETIC_MIN_FONT_SP = 36f
private const val KINETIC_MAX_FONT_SP = 82f
private const val KINETIC_HORIZONTAL_PADDING_DP = 36f
private const val KINETIC_CAMERA_DISTANCE = 14f

private const val KINETIC_LATIN_TRACKING = -0.055f
private const val KINETIC_STROKE_WEIGHT_RATIO = 0.028f
private const val KINETIC_DRUM_LATIN_TRACKING = -0.032f
private const val KINETIC_DRUM_STROKE_WEIGHT_RATIO = 0.016f

private const val KINETIC_FISHEYE_BARREL = 0.58f
private const val KINETIC_FISHEYE_BLUR_BASE = 0.032f
private const val KINETIC_FISHEYE_BLUR_ATTACK = 0.14f

private val KINETIC_SHORT_CONNECTORS =
    setOf(
        "i", "a", "to", "in", "on", "my", "we", "as", "of", "at",
        "it's", "i'm", "so", "be", "me", "no", "is", "by", "or", "if",
        "up", "an", "do", "go", "he", "us",
    )

// Organic Backlit Cinema Haze: pure black center (inner ~62%), 4 drifting corner cloud lobes.
private const val SMOKY_HAZE_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uPulse;

float lobe(float2 uv, float2 center, float2 radii) {
    float2 d = (uv - center) / max(radii, float2(0.05));
    float r2 = dot(d, d);
    return smoothstep(1.0, 0.0, r2);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;

    // Keep inner ~62% strictly pitch-black OLED behind the lyrics.
    float2 centered = (uv - float2(0.5)) * float2(1.62, 1.55);
    float centerDist = length(centered);
    float centerKeepout = smoothstep(0.60, 0.96, centerDist);
    if (centerKeepout <= 0.002) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    float t = uTime * 0.24;
    float2 c0 = float2(0.06 + 0.09 * sin(t * 0.9), 0.10 + 0.08 * cos(t * 0.7));
    float2 c1 = float2(0.94 + 0.08 * cos(t * 0.8), 0.14 + 0.09 * sin(t * 0.65));
    float2 c2 = float2(0.08 + 0.10 * cos(t * 0.75 + 1.2), 0.88 + 0.08 * sin(t * 0.95));
    float2 c3 = float2(0.92 + 0.09 * sin(t * 0.6 + 2.1), 0.86 + 0.09 * cos(t * 0.82));

    float cloud = 0.0;
    cloud += lobe(uv, c0, float2(0.46, 0.34)) * 0.65;
    cloud += lobe(uv, c1, float2(0.44, 0.38)) * 0.62;
    cloud += lobe(uv, c2, float2(0.48, 0.36)) * 0.68;
    cloud += lobe(uv, c3, float2(0.45, 0.35)) * 0.64;

    // Smooth 2-octave trigonometric turbulence for organic drifting smoke.
    float turb1 = 0.5 + 0.5 * sin(uv.x * 5.2 + t * 1.1 + cos(uv.y * 4.4 - t * 0.8) * 1.3);
    float turb2 = 0.5 + 0.5 * cos(uv.y * 7.6 - t * 1.5 + sin(uv.x * 6.3 + t * 0.9) * 1.1);
    float smoke = mix(turb1, turb2, 0.42);

    float intensity = cloud * (0.55 + 0.45 * smoke) * centerKeepout;
    float alpha = clamp(intensity * (0.28 + 0.10 * uPulse), 0.0, 0.40);
    half3 silver = half3(0.863, 0.886, 0.925);
    return half4(silver * alpha, alpha);
}
"""

// Strong Glass-Dome Spherical Barrel Warp + 11-tap Radial Zoom-Blur & Optical Bloom.
private const val FISHEYE_RADIAL_AGSL = """
uniform shader composable;
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uRadius;
uniform float uBarrel;
uniform float uBlur;

half4 main(float2 fragCoord) {
    float rad = max(uRadius, 1.0);
    float2 p = (fragCoord - uCenter) / rad;
    float r2 = dot(p, p);
    float warp = 1.0 / (1.0 + uBarrel * r2);
    float2 warpedCoord = uCenter + p * warp * rad;

    half4 acc = half4(0.0);
    float totalW = 0.0;
    float2 dir = (warpedCoord - uCenter) * clamp(uBlur, 0.0, 0.22);
    for (int i = 0; i < 11; i++) {
        float t = float(i) / 10.0;
        float2 sampleCoord = warpedCoord - dir * t;
        float w = 1.0 - t * 0.48;
        if (sampleCoord.x >= 0.0 && sampleCoord.x <= uResolution.x &&
            sampleCoord.y >= 0.0 && sampleCoord.y <= uResolution.y) {
            acc += composable.eval(sampleCoord) * w;
        }
        totalW += w;
    }
    return acc / max(totalW, 0.001);
}
"""

// Cinema IMAX Curved Cylinder + 3D Barrel Magnification + 7-tap Vertical Entry Blur + Specular Silver Sheen.
private const val CONCAVE_BOWL_AGSL = """
uniform shader composable;
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uBendPx;
uniform float uCylRadius;
uniform float uEntryBlur;
uniform float uSheenPos;

half4 main(float2 fragCoord) {
    float cylR = max(uCylRadius, 1.0);
    float nx = (fragCoord.x - uCenter.x) / cylR;
    float nxClamped = clamp(nx, -1.6, 1.6);
    float nx2 = nxClamped * nxClamped;

    // 3D lens barrel magnification at center + smooth edge perspective taper.
    float barrel = 1.0 + 0.18 * (1.0 - min(nx2, 1.0));
    float sx = uCenter.x + (fragCoord.x - uCenter.x) / max(barrel * (1.0 - 0.05 * abs(nxClamped)), 0.55);
    float dy = uBendPx * nx2;
    float syBase = fragCoord.y + dy;

    half4 col = half4(0.0);
    if (uEntryBlur > 0.5) {
        float totalW = 0.0;
        for (int i = 0; i < 7; i++) {
            float t = (float(i) / 6.0) - 0.5;
            float2 sampleCoord = float2(sx, syBase + uEntryBlur * t);
            float w = 1.0 - abs(t) * 0.9;
            if (sampleCoord.x >= 0.0 && sampleCoord.x <= uResolution.x &&
                sampleCoord.y >= 0.0 && sampleCoord.y <= uResolution.y) {
                col += composable.eval(sampleCoord) * w;
            }
            totalW += w;
        }
        col = col / max(totalW, 0.001);
    } else {
        float2 sampleCoord = float2(sx, syBase);
        if (sampleCoord.x < 0.0 || sampleCoord.x > uResolution.x ||
            sampleCoord.y < 0.0 || sampleCoord.y > uResolution.y) {
            return half4(0.0);
        }
        col = composable.eval(sampleCoord);
    }

    // Subtle diagonal silver-white cinema sheen strictly masked to visible text alpha.
    if (col.a > 0.05) {
        float2 res = max(uResolution, float2(1.0));
        float diag = (fragCoord.x / res.x) * 0.78 + (fragCoord.y / res.y) * 0.22;
        float dist = abs(diag - uSheenPos);
        float sheen = smoothstep(0.18, 0.0, dist) * 0.14;
        col.rgb = clamp(col.rgb + half3(sheen * col.a), half3(0.0), half3(1.0));
    }
    return col;
}
"""

// 9-tap Angular Rotational Motion-Blur Swirl for Orbital Ring whip transitions.
private const val SPIN_WHIP_AGSL = """
uniform shader composable;
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uSpinAngle;

half4 main(float2 fragCoord) {
    float2 delta = fragCoord - uCenter;
    if (abs(uSpinAngle) <= 0.002) {
        return composable.eval(fragCoord);
    }
    half4 acc = half4(0.0);
    float totalW = 0.0;
    for (int i = 0; i < 9; i++) {
        float t = (float(i) / 8.0) - 0.5;
        float a = uSpinAngle * t;
        float cs = cos(a);
        float sn = sin(a);
        float2 rot = float2(delta.x * cs - delta.y * sn, delta.x * sn + delta.y * cs);
        float2 sampleCoord = uCenter + rot;
        float w = 1.0 - abs(t) * 0.8;
        if (sampleCoord.x >= 0.0 && sampleCoord.x <= uResolution.x &&
            sampleCoord.y >= 0.0 && sampleCoord.y <= uResolution.y) {
            acc += composable.eval(sampleCoord) * w;
        }
        totalW += w;
    }
    return acc / max(totalW, 0.001);
}
"""

internal enum class KineticScene {
    DRUM_EXTRUDE,
    FISHEYE_CONVEYOR,
    CONCAVE_WATERFALL,
    ORBITAL_RING,
}

private data class KineticPhrase(
    val lineIndex: Int,
    val line: ISyncedLine,
    val startMs: Int,
    val endMs: Int,
    val scene: KineticScene,
    val tiltSign: Float,
    val cueStartIndex: Int,
    val cueEndIndex: Int,
)

private data class KineticCue(
    val index: Int,
    val phraseIndex: Int,
    val lineIndex: Int,
    val line: ISyncedLine,
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val durationMs: Int,
    val isComplexScript: Boolean,
    val heroSizePx: Float,
    val heroWidthPx: Float,
    val fisheyeHeroSizePx: Float,
    val waterfallHeroSizePx: Float,
    val orbitalHeroSizePx: Float,
)

private data class KineticTimeline(
    val cues: List<KineticCue>,
    val phrases: List<KineticPhrase>,
    val instrumentalGaps: List<Pair<Int, Int>>,
)

private class KineticClockState {
    var lastFrameNanos: Long = 0L
    var accumulatedSeconds: Float = 0f
    var motionSpeed: Float = 1f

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
        val rawDt = (frameNanos - lastFrameNanos) / 1_000_000_000f
        lastFrameNanos = frameNanos
        return rawDt.coerceIn(0f, 0.05f)
    }
}

private class KineticMulberry32(seed: Int) {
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

private fun createHeavyTypeface(): Typeface =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        Typeface.create(Typeface.SANS_SERIF, 900, false)
    } else {
        Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

private fun configureHeavyPaint(
    paint: Paint,
    textSizePx: Float,
    colorArgb: Int,
    isComplexScript: Boolean,
    weightReinforcement: Float = 1f,
    letterSpacingOverride: Float = KINETIC_LATIN_TRACKING,
    strokeWeightRatioOverride: Float = KINETIC_STROKE_WEIGHT_RATIO,
) {
    paint.textSize = textSizePx
    paint.color = colorArgb
    paint.textAlign = Paint.Align.CENTER
    if (isComplexScript) {
        paint.letterSpacing = 0f
        paint.style = Paint.Style.FILL
        paint.strokeWidth = 0f
    } else {
        paint.letterSpacing = letterSpacingOverride
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeWidth = textSizePx * strokeWeightRatioOverride * weightReinforcement
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
    }
}

private fun centeredBaselineY(
    paint: Paint,
    centerY: Float,
): Float {
    val fm = paint.fontMetrics
    return centerY - (fm.ascent + fm.descent) * 0.5f
}

/**
 * Monochrome Cinema Brutalist **Kinetic 3D** (`KINETIC_3D`) lyrics mode:
 *
 * - Pure `#000000` OLED center with organic backlit cinema haze (AGSL on API 33+,
 *   drifting multi-lobe radial fallback on API < 33).
 * - True Weight-900 heavy grotesque natural-case typography (never forced uppercase).
 * - 4 deterministic stanza-driven 3D motion archetypes:
 *   [KineticScene.DRUM_EXTRUDE], [KineticScene.FISHEYE_CONVEYOR],
 *   [KineticScene.CONCAVE_WATERFALL], and [KineticScene.ORBITAL_RING].
 * - Live AGSL `RenderEffect` shaders with per-frame uniform snapshotting inside `graphicsLayer`.
 */
@Composable
internal fun Kinetic3DLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    cardCornerRadius: Dp = 0.dp,
    safeTopPadding: Dp = 104.dp,
    safeBottomPadding: Dp = 196.dp,
) {
    val density = LocalDensity.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current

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
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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

    val clockState = remember { KineticClockState() }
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
                    val targetSpeed =
                        if (latestIsPlaying.value && !latestAnimationsDisabled.value) 1f else 0f
                    val rate =
                        if (targetSpeed > clockState.motionSpeed) {
                            1f / KINETIC_PLAY_ACCEL_SECONDS
                        } else {
                            1f / KINETIC_PAUSE_DECEL_SECONDS
                        }
                    clockState.motionSpeed =
                        if (clockState.motionSpeed < targetSpeed) {
                            (clockState.motionSpeed + dt * rate).coerceAtMost(targetSpeed)
                        } else {
                            (clockState.motionSpeed - dt * rate).coerceAtLeast(targetSpeed)
                        }
                    clockState.accumulatedSeconds += dt * clockState.motionSpeed
                    clockSeconds = clockState.accumulatedSeconds
                    targetSpeed > 0f || clockState.motionSpeed > 0.001f
                }
            if (!shouldContinue) {
                clockState.forceStop()
                break
            }
        }
    }

    val clipShape = if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape

    // Pre-allocated Weight-900 typeface and reusable paints (zero per-frame allocations).
    val heavyTypeface = remember { createHeavyTypeface() }
    val measurePaint =
        remember(heavyTypeface) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = heavyTypeface
                textAlign = Paint.Align.CENTER
            }
        }
    val drawPaint =
        remember(heavyTypeface) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = heavyTypeface
                textAlign = Paint.Align.CENTER
            }
        }
    val ringArcPath = remember { android.graphics.Path() }

    // Pre-allocated 18-slice machined stone/slate 3D extrusion color tables (zero per-frame allocations).
    val frontExtrusionColorsArgb =
        remember {
            IntArray(KINETIC_EXTRUSION_SLICES) { idx ->
                val t = idx.toFloat() / (KINETIC_EXTRUSION_SLICES - 1).coerceAtLeast(1)
                val color =
                    when {
                        // Tight 1-slice dark contrast bevel step right behind the luminous white front face.
                        idx == KINETIC_EXTRUSION_SLICES - 1 -> Kinetic3DExtrudeBevel
                        t < 0.65f -> lerp(Kinetic3DExtrudeBack, Kinetic3DExtrudeMid, t / 0.65f)
                        else -> lerp(Kinetic3DExtrudeMid, Kinetic3DExtrudeFront, (t - 0.65f) / 0.35f)
                    }
                color.toArgb()
            }
        }
    val backExtrusionColorsArgb =
        remember {
            IntArray(KINETIC_EXTRUSION_SLICES) { idx ->
                val t = idx.toFloat() / (KINETIC_EXTRUSION_SLICES - 1).coerceAtLeast(1)
                lerp(Kinetic3DBackFaceDark, Kinetic3DBackFaceLight, t).toArgb()
            }
        }

    // Compile each AGSL RuntimeShader strictly ONCE in remember (safely null on API < 33).
    val hazeShaderHolder = remember { createKineticRuntimeShader(SMOKY_HAZE_AGSL) }
    val fisheyeShaderHolder = remember { createKineticRuntimeShader(FISHEYE_RADIAL_AGSL) }
    val concaveShaderHolder = remember { createKineticRuntimeShader(CONCAVE_BOWL_AGSL) }
    val spinWhipShaderHolder = remember { createKineticRuntimeShader(SPIN_WHIP_AGSL) }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .clip(clipShape)
                .background(Kinetic3DBgBlack)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        val posMs = playbackPosition()
                        val targetLine =
                            lines.lastOrNull { it.start <= posMs && it.lineText().isNotBlank() }
                                ?: lines.firstOrNull { it.lineText().isNotBlank() }
                        if (targetLine != null) onLineClicked(targetLine)
                    },
                    onLongClick = {
                        val posMs = playbackPosition()
                        val targetLine =
                            lines.lastOrNull { it.start <= posMs && it.lineText().isNotBlank() }
                                ?: lines.firstOrNull { it.lineText().isNotBlank() }
                        if (targetLine != null) onLinePressed(targetLine)
                    },
                ),
    ) {
        val viewportWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewportHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val safeTopPx = with(density) { safeTopPadding.toPx() }.coerceAtLeast(0f)
        val safeBottomPx = with(density) { safeBottomPadding.toPx() }.coerceAtLeast(0f)
        val safeHeightPx = (viewportHeightPx - safeTopPx - safeBottomPx).coerceAtLeast(viewportHeightPx * 0.3f)
        val safeCenterX = viewportWidthPx * 0.5f
        val safeCenterY = safeTopPx + safeHeightPx * 0.5f

        val timeline =
            remember(lyricsHash, viewportWidthPx.toInt(), density.density, density.fontScale, measurePaint) {
                buildKineticTimeline(
                    lines = lines,
                    lyricsHash = lyricsHash,
                    viewportWidthPx = viewportWidthPx,
                    measurePaint = measurePaint,
                    density = density,
                )
            }

        val edgeMaskBrush =
            remember(safeTopPx, safeBottomPx, viewportHeightPx) {
                val topEnd = ((safeTopPx + safeHeightPx * 0.05f) / viewportHeightPx).coerceIn(0.01f, 0.45f)
                val botStart = (1f - (safeBottomPx + safeHeightPx * 0.05f) / viewportHeightPx).coerceIn(0.55f, 0.99f)
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    (topEnd * 0.60f).coerceIn(0.005f, topEnd) to Color.Transparent,
                    topEnd to Color.White,
                    botStart to Color.White,
                    (botStart + (1f - botStart) * 0.40f).coerceIn(botStart, 0.995f) to Color.Transparent,
                    1.0f to Color.Transparent,
                )
            }

        val posMs = playbackPosition()
        val activeIdx = findActiveKineticCueIndex(timeline.cues, posMs)
        val inBreak = isInsideKineticGap(timeline, posMs, activeIdx)
        val activeCue = if (activeIdx in timeline.cues.indices) timeline.cues[activeIdx] else null
        val activePhrase =
            if (activeCue != null && activeCue.phraseIndex in timeline.phrases.indices) {
                timeline.phrases[activeCue.phraseIndex]
            } else {
                null
            }

        val wordElapsedMs =
            if (activeCue != null) (posMs - activeCue.startMs).coerceAtLeast(0).toFloat() else 0f
        val scene = activePhrase?.scene

        // Radial zoom-blur attack pulse (dreamy persistent base + explosive word-entry spike).
        val fisheyeBlur =
            if (scene == KineticScene.FISHEYE_CONVEYOR && !animationsDisabled) {
                KINETIC_FISHEYE_BLUR_BASE +
                    KINETIC_FISHEYE_BLUR_ATTACK * exp(-wordElapsedMs / 75f).coerceIn(0f, 1f)
            } else {
                0f
            }

        // Rotational spin-whip angle during opening 140ms & closing 220ms of Orbital Ring phrase.
        val orbitalSpinAngle =
            if (scene == KineticScene.ORBITAL_RING && activePhrase != null && !animationsDisabled) {
                val sincePhraseStartMs = (posMs - activePhrase.startMs).coerceAtLeast(0).toFloat()
                val untilPhraseEndMs = (activePhrase.endMs - posMs).coerceAtLeast(0).toFloat()
                val openWhip = if (sincePhraseStartMs < 140f) -(1f - sincePhraseStartMs / 140f) else 0f
                val closeWhip = if (untilPhraseEndMs < 220f) (1f - untilPhraseEndMs / 220f) else 0f
                val combined = openWhip * openWhip * (if (openWhip < 0f) -1f else 1f) + closeWhip * closeWhip
                combined * 0.38f
            } else {
                0f
            }

        val hazePulse =
            if (activeCue != null && !inBreak && !animationsDisabled) {
                val wordAttack = exp(-wordElapsedMs / 160f).coerceIn(0f, 1f)
                val fxBoost =
                    when (scene) {
                        KineticScene.FISHEYE_CONVEYOR -> 0.45f * exp(-wordElapsedMs / 220f)
                        KineticScene.ORBITAL_RING -> abs(orbitalSpinAngle) / 0.38f * 0.65f
                        else -> 0f
                    }
                (wordAttack + fxBoost).coerceIn(0f, 1f)
            } else {
                0f
            }

        // Layer 0: Organic backlit cinema haze around all 4 corners/edges (pure black center).
        SmokyHazeBackground(
            clockSeconds = clockSeconds,
            pulse = hazePulse,
            hazeShaderHolder = hazeShaderHolder,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 1: Offscreen-composited 3D typography stage with vertical safe-zone feathering.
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
            if (activeCue == null || activePhrase == null || inBreak) {
                InstrumentalPulseStage(
                    centerX = safeCenterX,
                    centerY = safeCenterY,
                    clockSeconds = clockSeconds,
                    density = density,
                )
            } else {
                // CRITICAL: Update uniforms & construct RenderEffect INSIDE graphicsLayer so Android
                // snapshots fresh uniform values on every animated frame!
                val postProcessModifier =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !animationsDisabled) {
                        Modifier.graphicsLayer {
                            if (size.width <= 1f || size.height <= 1f) {
                                renderEffect = null
                                return@graphicsLayer
                            }
                            renderEffect =
                                when (scene) {
                                    KineticScene.FISHEYE_CONVEYOR ->
                                        createFisheyeRenderEffect(
                                            holder = fisheyeShaderHolder,
                                            width = size.width,
                                            height = size.height,
                                            centerX = safeCenterX,
                                            centerY = safeCenterY,
                                            barrel = KINETIC_FISHEYE_BARREL,
                                            blur = fisheyeBlur,
                                        )
                                    KineticScene.CONCAVE_WATERFALL -> {
                                        val entryBlurPx =
                                            with(density) { 26.dp.toPx() } *
                                                exp(-wordElapsedMs / 62f).coerceIn(0f, 1f)
                                        val sheenPos = ((clockSeconds / 1.4f) % 1.35f) - 0.15f
                                        createConcaveRenderEffect(
                                            holder = concaveShaderHolder,
                                            width = size.width,
                                            height = size.height,
                                            centerX = safeCenterX,
                                            centerY = safeCenterY,
                                            bendPx = size.height * 0.088f,
                                            cylRadius = size.width * 0.36f,
                                            entryBlur = if (entryBlurPx > 0.6f) entryBlurPx else 0f,
                                            sheenPos = sheenPos,
                                        )
                                    }
                                    KineticScene.ORBITAL_RING ->
                                        if (abs(orbitalSpinAngle) > 0.002f) {
                                            createSpinWhipRenderEffect(
                                                holder = spinWhipShaderHolder,
                                                width = size.width,
                                                height = size.height,
                                                centerX = safeCenterX,
                                                centerY = safeCenterY,
                                                spinAngle = orbitalSpinAngle,
                                            )
                                        } else {
                                            null
                                        }
                                    else -> null
                                }
                        }
                    } else {
                        Modifier
                    }

                Box(modifier = Modifier.fillMaxSize().then(postProcessModifier)) {
                    when (scene) {
                        KineticScene.DRUM_EXTRUDE -> {
                            DrumExtrudeScene(
                                cues = timeline.cues,
                                activeIdx = activeIdx,
                                wordElapsedMs = wordElapsedMs,
                                tiltSign = activePhrase.tiltSign,
                                clockSeconds = clockSeconds,
                                safeCenterX = safeCenterX,
                                safeCenterY = safeCenterY,
                                density = density,
                                animationsDisabled = animationsDisabled,
                                drawPaint = drawPaint,
                                frontExtrusionColorsArgb = frontExtrusionColorsArgb,
                                backExtrusionColorsArgb = backExtrusionColorsArgb,
                            )
                        }
                        KineticScene.FISHEYE_CONVEYOR -> {
                            FisheyeConveyorScene(
                                cues = timeline.cues,
                                activeIdx = activeIdx,
                                wordElapsedMs = wordElapsedMs,
                                safeCenterX = safeCenterX,
                                safeCenterY = safeCenterY,
                                density = density,
                                animationsDisabled = animationsDisabled,
                                drawPaint = drawPaint,
                            )
                        }
                        KineticScene.CONCAVE_WATERFALL -> {
                            ConcaveWaterfallScene(
                                cues = timeline.cues,
                                activeIdx = activeIdx,
                                wordElapsedMs = wordElapsedMs,
                                clockSeconds = clockSeconds,
                                safeCenterX = safeCenterX,
                                safeCenterY = safeCenterY,
                                density = density,
                                animationsDisabled = animationsDisabled,
                                drawPaint = drawPaint,
                            )
                        }
                        KineticScene.ORBITAL_RING -> {
                            OrbitalRingScene(
                                cues = timeline.cues,
                                phrase = activePhrase,
                                activeIdx = activeIdx,
                                posMs = posMs,
                                wordElapsedMs = wordElapsedMs,
                                clockSeconds = clockSeconds,
                                safeCenterX = safeCenterX,
                                safeCenterY = safeCenterY,
                                safeWidthPx = viewportWidthPx,
                                safeHeightPx = safeHeightPx,
                                density = density,
                                animationsDisabled = animationsDisabled,
                                drawPaint = drawPaint,
                                ringArcPath = ringArcPath,
                            )
                        }
                        null -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun SmokyHazeBackground(
    clockSeconds: Float,
    pulse: Float,
    hazeShaderHolder: Any?,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && hazeShaderHolder != null) {
        SmokyHazeAgslCanvas(
            clockSeconds = clockSeconds,
            pulse = pulse,
            shaderHolder = hazeShaderHolder,
            modifier = modifier,
        )
    } else {
        // API < 33 drifting multi-lobe radial cinema haze fallback (pure black center).
        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            val t = clockSeconds * 0.24f
            val peakAlpha = (0.24f + 0.09f * pulse).coerceIn(0f, 0.36f)
            val lobeR = min(w, h) * 0.52f

            val centers =
                arrayOf(
                    Offset(w * (0.06f + 0.08f * sin(t * 0.9f)), h * (0.10f + 0.07f * cos(t * 0.7f))),
                    Offset(w * (0.94f + 0.07f * cos(t * 0.8f)), h * (0.14f + 0.08f * sin(t * 0.65f))),
                    Offset(w * (0.08f + 0.09f * cos(t * 0.75f + 1.2f)), h * (0.88f + 0.07f * sin(t * 0.95f))),
                    Offset(w * (0.92f + 0.08f * sin(t * 0.6f + 2.1f)), h * (0.86f + 0.08f * cos(t * 0.82f))),
                )
            for (c in centers) {
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            0.0f to Kinetic3DMistSilver.copy(alpha = peakAlpha),
                            0.55f to Kinetic3DMistSilver.copy(alpha = peakAlpha * 0.28f),
                            1.0f to Color.Transparent,
                            center = c,
                            radius = lobeR,
                        ),
                    radius = lobeR,
                    center = c,
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SmokyHazeAgslCanvas(
    clockSeconds: Float,
    pulse: Float,
    shaderHolder: Any,
    modifier: Modifier = Modifier,
) {
    val shader = shaderHolder as RuntimeShader
    val paint = remember(shader) { Paint() }
    Canvas(modifier = modifier) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uTime", clockSeconds)
        shader.setFloatUniform("uPulse", pulse)
        paint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

private fun createKineticRuntimeShader(source: String): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return createKineticRuntimeShaderApi33(source)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createKineticRuntimeShaderApi33(source: String): RuntimeShader? =
    runCatching { RuntimeShader(source) }.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createFisheyeRenderEffect(
    holder: Any?,
    width: Float,
    height: Float,
    centerX: Float,
    centerY: Float,
    barrel: Float,
    blur: Float,
): androidx.compose.ui.graphics.RenderEffect? {
    val shader = holder as? RuntimeShader ?: return null
    val radius = (min(width, height) * 0.56f).coerceAtLeast(1f)
    shader.setFloatUniform("uResolution", width, height)
    shader.setFloatUniform("uCenter", centerX, centerY)
    shader.setFloatUniform("uRadius", radius)
    shader.setFloatUniform("uBarrel", barrel)
    shader.setFloatUniform("uBlur", blur)
    return RenderEffect
        .createRuntimeShaderEffect(shader, "composable")
        .asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createConcaveRenderEffect(
    holder: Any?,
    width: Float,
    height: Float,
    centerX: Float,
    centerY: Float,
    bendPx: Float,
    cylRadius: Float,
    entryBlur: Float,
    sheenPos: Float,
): androidx.compose.ui.graphics.RenderEffect? {
    val shader = holder as? RuntimeShader ?: return null
    shader.setFloatUniform("uResolution", width, height)
    shader.setFloatUniform("uCenter", centerX, centerY)
    shader.setFloatUniform("uBendPx", bendPx)
    shader.setFloatUniform("uCylRadius", cylRadius)
    shader.setFloatUniform("uEntryBlur", entryBlur)
    shader.setFloatUniform("uSheenPos", sheenPos)
    return RenderEffect
        .createRuntimeShaderEffect(shader, "composable")
        .asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createSpinWhipRenderEffect(
    holder: Any?,
    width: Float,
    height: Float,
    centerX: Float,
    centerY: Float,
    spinAngle: Float,
): androidx.compose.ui.graphics.RenderEffect? {
    val shader = holder as? RuntimeShader ?: return null
    shader.setFloatUniform("uResolution", width, height)
    shader.setFloatUniform("uCenter", centerX, centerY)
    shader.setFloatUniform("uSpinAngle", spinAngle)
    return RenderEffect
        .createRuntimeShaderEffect(shader, "composable")
        .asComposeRenderEffect()
}

@Composable
private fun DrumExtrudeScene(
    cues: List<KineticCue>,
    activeIdx: Int,
    wordElapsedMs: Float,
    tiltSign: Float,
    clockSeconds: Float,
    safeCenterX: Float,
    safeCenterY: Float,
    density: Density,
    animationsDisabled: Boolean,
    drawPaint: Paint,
    frontExtrusionColorsArgb: IntArray,
    backExtrusionColorsArgb: IntArray,
) {
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 180f).coerceIn(0f, 1f))
    val idleSwayDeg = if (animationsDisabled) 0f else sin(clockSeconds * 1.15f) * 2.5f
    val idleFloatY = if (animationsDisabled) 0f else sin(clockSeconds * 1.05f) * with(density) { 2.5.dp.toPx() }

    val maxDepthPx = with(density) { KINETIC_MAX_EXTRUDE_DEPTH_DP.dp.toPx() }
    val sliceCount = KINETIC_EXTRUSION_SLICES
    val wordAltSign = if (activeIdx % 2 == 0) 1f else -1f

    // Dynamically measure active hero height + extrusion tail so prev1 & prev2 NEVER collide.
    val activeCue = cues[activeIdx]
    configureHeavyPaint(
        paint = drawPaint,
        textSizePx = activeCue.heroSizePx,
        colorArgb = 0xFFFFFFFF.toInt(),
        isComplexScript = activeCue.isComplexScript,
        letterSpacingOverride = KINETIC_DRUM_LATIN_TRACKING,
        strokeWeightRatioOverride = KINETIC_DRUM_STROKE_WEIGHT_RATIO,
    )
    val aFm = drawPaint.fontMetrics
    val activeHalfH = (aFm.descent - aFm.ascent) * 0.42f
    val activeExtrudeDropY = maxDepthPx * 0.85f

    val activeOffsetPx = with(density) { (-44).dp.toPx() }
    val prev1OffsetPx =
        max(
            with(density) { 58.dp.toPx() },
            activeOffsetPx + activeHalfH + activeExtrudeDropY + with(density) { 24.dp.toPx() },
        )
    val prev2OffsetPx =
        max(
            with(density) { 122.dp.toPx() },
            prev1OffsetPx + activeHalfH * 0.56f + maxDepthPx * 0.65f + with(density) { 26.dp.toPx() },
        )

    // Draw back-to-front: prev2 (upside-down bottom), prev1 (clean gap beneath), active (hero top).
    val order = intArrayOf(-2, -1, 0)
    for (rel in order) {
        val idx = activeIdx + rel
        if (idx !in cues.indices) continue
        val cue = cues[idx]

        val rotX: Float
        val rotY: Float
        val rotZ: Float
        val transY: Float
        val scale: Float
        var alpha: Float
        val textSizePx: Float
        val depthScale: Float

        when (rel) {
            0 -> {
                rotX = (1f - enterT) * 26f + idleSwayDeg * 0.45f
                rotY = wordAltSign * 14f + idleSwayDeg
                rotZ = -3.5f * tiltSign
                transY = activeOffsetPx + (1f - enterT) * with(density) { 22.dp.toPx() } + idleFloatY
                scale = 0.92f + 0.08f * enterT
                alpha = 0.55f + 0.45f * enterT
                textSizePx = cue.heroSizePx
                depthScale = 1.0f
            }
            -1 -> {
                rotX = 32f * enterT
                rotY = -wordAltSign * 10f
                rotZ = -2.0f * tiltSign
                transY = activeOffsetPx + (prev1OffsetPx - activeOffsetPx) * enterT + idleFloatY * 0.35f
                scale = 0.68f - 0.12f * enterT // Settles cleanly at 0.56f
                alpha = 0.84f - 0.10f * enterT // Settles cleanly at 0.74f
                textSizePx = cue.heroSizePx
                depthScale = 0.78f
            }
            else -> { // -2 upside-down block smoothly receding into depth
                rotX = 128f + 32f * enterT // Settles at 160f upside-down
                rotY = wordAltSign * 8f
                rotZ = -1.5f * tiltSign
                transY = prev1OffsetPx + (prev2OffsetPx - prev1OffsetPx) * enterT + idleFloatY * 0.15f
                scale = 0.50f - 0.08f * enterT // Settles cleanly at 0.42f
                alpha = 0.42f * (1f - enterT)
                textSizePx = cue.heroSizePx
                depthScale = 0.95f
            }
        }

        val edgeFade = edgeOnAlphaFactor(rotX)
        alpha *= edgeFade
        if (alpha <= 0.02f) continue

        val isBackFacing = abs(rotX) > 90f
        val colors = if (isBackFacing) backExtrusionColorsArgb else frontExtrusionColorsArgb
        val faceColor = if (rel == 0) Color.White else Color(0xFFE5E9F0)

        // Crisp angled 3D perspective extrusion (balanced 0.55x horizontal + 0.85x vertical depth).
        val totalDepth = maxDepthPx * depthScale
        val stepDirX = if (rel == -1) -wordAltSign else wordAltSign
        val sliceDx = (stepDirX * 0.55f) * (totalDepth / sliceCount)
        val sliceDy = (if (isBackFacing) -0.80f else 0.85f) * (totalDepth / sliceCount)

        Canvas(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        cameraDistance = KINETIC_CAMERA_DISTANCE * density.density
                        transformOrigin =
                            TransformOrigin(
                                pivotFractionX = 0.5f,
                                pivotFractionY = ((safeCenterY + transY) / size.height.coerceAtLeast(1f)).coerceIn(0.1f, 0.9f),
                            )
                        rotationX = rotX
                        rotationY = rotY
                        rotationZ = rotZ
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    },
        ) {
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val targetY = safeCenterY + transY
                configureHeavyPaint(
                    paint = drawPaint,
                    textSizePx = textSizePx,
                    colorArgb = colors[0],
                    isComplexScript = cue.isComplexScript,
                    letterSpacingOverride = KINETIC_DRUM_LATIN_TRACKING,
                    strokeWeightRatioOverride = KINETIC_DRUM_STROKE_WEIGHT_RATIO,
                )
                val baseY = centeredBaselineY(drawPaint, targetY)

                for (i in 0 until sliceCount) {
                    val depth = (sliceCount - i).toFloat()
                    drawPaint.color = colors[i]
                    nc.drawText(
                        cue.text,
                        safeCenterX + sliceDx * depth,
                        baseY + sliceDy * depth,
                        drawPaint,
                    )
                }
                drawPaint.color = faceColor.toArgb()
                nc.drawText(cue.text, safeCenterX, baseY, drawPaint)
            }
        }
    }
}

private fun edgeOnAlphaFactor(rotXDeg: Float): Float {
    val norm = abs(((rotXDeg % 360f) + 360f) % 360f)
    val distFrom90 = abs(norm - 90f)
    val distFrom270 = abs(norm - 270f)
    val d = min(distFrom90, distFrom270)
    return when {
        d <= 6f -> 0f // Strictly hidden between 84°..96° and 264°..276°
        d >= 18f -> 1f // Full visibility outside 72°..108°
        else -> (d - 6f) / 12f
    }
}

@Composable
private fun FisheyeConveyorScene(
    cues: List<KineticCue>,
    activeIdx: Int,
    wordElapsedMs: Float,
    safeCenterX: Float,
    safeCenterY: Float,
    density: Density,
    animationsDisabled: Boolean,
    drawPaint: Paint,
) {
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 185f).coerceIn(0f, 1f))
    val tightGapPx = with(density) { 6.dp.toPx() }
    val glideOffset = (1f - enterT) * with(density) { 26.dp.toPx() }
    val popScale =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !animationsDisabled) {
            1.22f - 0.22f * enterT
        } else {
            1.10f - 0.10f * enterT
        }

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val activeCue = cues[activeIdx]
            val activeSizePx = activeCue.fisheyeHeroSizePx * popScale
            val activeCenterY = safeCenterY + glideOffset

            // Measure active vertical half-extent so prev & next tuck tightly 6.dp away.
            configureHeavyPaint(drawPaint, activeSizePx, Kinetic3DTextWhite.toArgb(), activeCue.isComplexScript)
            val activeFm = drawPaint.fontMetrics
            val activeHalfH = (activeFm.descent - activeFm.ascent) * 0.36f
            val activeBaselineY = centeredBaselineY(drawPaint, activeCenterY)

            // Prev word tightly above active (~0.52x scale).
            val prevCue = cues.getOrNull(activeIdx - 1)
            if (prevCue != null) {
                val prevSizePx = (activeCue.fisheyeHeroSizePx * 0.52f).coerceAtLeast(with(density) { 24.sp.toPx() })
                configureHeavyPaint(
                    drawPaint,
                    prevSizePx,
                    Kinetic3DMistSilver.copy(alpha = 0.62f).toArgb(),
                    prevCue.isComplexScript,
                )
                val pFm = drawPaint.fontMetrics
                val pHalfH = (pFm.descent - pFm.ascent) * 0.36f
                val prevCenterY = activeCenterY - activeHalfH - tightGapPx - pHalfH
                nc.drawText(prevCue.text, safeCenterX, centeredBaselineY(drawPaint, prevCenterY), drawPaint)
            }

            // Next word tightly below active (~0.52x scale).
            val nextCue = cues.getOrNull(activeIdx + 1)
            if (nextCue != null) {
                val nextSizePx = (activeCue.fisheyeHeroSizePx * 0.52f).coerceAtLeast(with(density) { 24.sp.toPx() })
                configureHeavyPaint(
                    drawPaint,
                    nextSizePx,
                    Kinetic3DMistSilver.copy(alpha = 0.42f + 0.20f * enterT).toArgb(),
                    nextCue.isComplexScript,
                )
                val nFm = drawPaint.fontMetrics
                val nHalfH = (nFm.descent - nFm.ascent) * 0.36f
                val nextCenterY = activeCenterY + activeHalfH + tightGapPx + nHalfH
                nc.drawText(nextCue.text, safeCenterX, centeredBaselineY(drawPaint, nextCenterY), drawPaint)
            }

            // Draw massive center active word on top.
            configureHeavyPaint(drawPaint, activeSizePx, Kinetic3DTextWhite.toArgb(), activeCue.isComplexScript)
            nc.drawText(activeCue.text, safeCenterX, activeBaselineY, drawPaint)
        }
    }
}

@Composable
private fun ConcaveWaterfallScene(
    cues: List<KineticCue>,
    activeIdx: Int,
    wordElapsedMs: Float,
    clockSeconds: Float,
    safeCenterX: Float,
    safeCenterY: Float,
    density: Density,
    animationsDisabled: Boolean,
    drawPaint: Paint,
) {
    val activeCue = cues[activeIdx]
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 180f).coerceIn(0f, 1f))
    val holdFrac = (wordElapsedMs / activeCue.durationMs.coerceAtLeast(350)).coerceIn(0f, 1f)
    // Slow cinema Z-dolly push across the word's duration (freezes cleanly on pause via clockSeconds breathing).
    val idleBreath = if (animationsDisabled) 0f else sin(clockSeconds * 1.1f) * 0.012f
    val dollyScale = (0.98f + 0.09f * holdFrac + idleBreath).coerceIn(0.95f, 1.09f)
    val slideY = (1f - enterT) * with(density) { 26.dp.toPx() }
    val activeScale = (0.90f + 0.10f * enterT) * dollyScale

    val activeCenterY = safeCenterY + with(density) { 22.dp.toPx() } + slideY
    configureHeavyPaint(drawPaint, activeCue.waterfallHeroSizePx, Color.White.toArgb(), activeCue.isComplexScript)
    val aFm = drawPaint.fontMetrics
    val aHalfH = (aFm.descent - aFm.ascent) * 0.38f

    val prev1 = cues.getOrNull(activeIdx - 1)
    val prev2 = cues.getOrNull(activeIdx - 2)
    val p1SizePx = with(density) { 40.sp.toPx() }
    val p2SizePx = with(density) { 25.sp.toPx() }
    val prev1CenterY = activeCenterY - aHalfH - with(density) { 30.dp.toPx() }
    val prev2CenterY = prev1CenterY - with(density) { 46.dp.toPx() }

    val fallbackTiltMod =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Modifier.graphicsLayer {
                cameraDistance = 12f * density.density
                rotationX = 14f
            }
        } else {
            Modifier
        }

    Box(modifier = Modifier.fillMaxSize().then(fallbackTiltMod)) {
        // Prev2 (top background bokeh): tilted back -32°, muted #8E95A3, soft 3.5dp DoF blur on API 31+.
        if (prev2 != null) {
            val prev2BlurMod =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(3.5.dp) else Modifier
            Canvas(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(prev2BlurMod)
                        .graphicsLayer {
                            cameraDistance = 12f * density.density
                            transformOrigin =
                                TransformOrigin(
                                    pivotFractionX = 0.5f,
                                    pivotFractionY = (prev2CenterY / size.height.coerceAtLeast(1f)).coerceIn(0.08f, 0.92f),
                                )
                            rotationX = -32f
                            alpha = 0.28f * (0.72f + 0.28f * enterT)
                        },
            ) {
                drawIntoCanvas { canvas ->
                    configureHeavyPaint(drawPaint, p2SizePx, KineticWaterfallPrev2Color.toArgb(), prev2.isComplexScript)
                    canvas.nativeCanvas.drawText(
                        prev2.text,
                        safeCenterX,
                        centeredBaselineY(drawPaint, prev2CenterY),
                        drawPaint,
                    )
                }
            }
        }

        // Prev1 (middle depth): tilted back -16°, alpha 0.62, light 1.2dp optical softness on API 31+.
        if (prev1 != null) {
            val prev1BlurMod =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(1.2.dp) else Modifier
            Canvas(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(prev1BlurMod)
                        .graphicsLayer {
                            cameraDistance = 12f * density.density
                            transformOrigin =
                                TransformOrigin(
                                    pivotFractionX = 0.5f,
                                    pivotFractionY = (prev1CenterY / size.height.coerceAtLeast(1f)).coerceIn(0.08f, 0.92f),
                                )
                            rotationX = -16f
                            alpha = 0.62f
                        },
            ) {
                drawIntoCanvas { canvas ->
                    configureHeavyPaint(drawPaint, p1SizePx, KineticWaterfallPrev1Color.toArgb(), prev1.isComplexScript)
                    canvas.nativeCanvas.drawText(
                        prev1.text,
                        safeCenterX,
                        centeredBaselineY(drawPaint, prev1CenterY),
                        drawPaint,
                    )
                }
            }
        }

        // Active foreground hero: razor-sharp pure #FFFFFF with vertical slam + Z-dolly push.
        Canvas(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        cameraDistance = 12f * density.density
                        transformOrigin =
                            TransformOrigin(
                                pivotFractionX = 0.5f,
                                pivotFractionY = (activeCenterY / size.height.coerceAtLeast(1f)).coerceIn(0.10f, 0.92f),
                            )
                        scaleX = activeScale
                        scaleY = activeScale
                        alpha = (0.55f + 0.45f * enterT).coerceIn(0f, 1f)
                    },
        ) {
            drawIntoCanvas { canvas ->
                configureHeavyPaint(drawPaint, activeCue.waterfallHeroSizePx, Color.White.toArgb(), activeCue.isComplexScript)
                canvas.nativeCanvas.drawText(
                    activeCue.text,
                    safeCenterX,
                    centeredBaselineY(drawPaint, activeCenterY),
                    drawPaint,
                )
            }
        }
    }
}

@Composable
private fun OrbitalRingScene(
    cues: List<KineticCue>,
    phrase: KineticPhrase,
    activeIdx: Int,
    posMs: Int,
    wordElapsedMs: Float,
    clockSeconds: Float,
    safeCenterX: Float,
    safeCenterY: Float,
    safeWidthPx: Float,
    safeHeightPx: Float,
    density: Density,
    animationsDisabled: Boolean,
    drawPaint: Paint,
    ringArcPath: android.graphics.Path,
) {
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 140f).coerceIn(0f, 1f))
    val remainingPhraseMs = (phrase.endMs - posMs).coerceAtLeast(0)
    val whipT = if (remainingPhraseMs < 220 && !animationsDisabled) 1f - (remainingPhraseMs / 220f) else 0f

    // Tight chunky orbit (NO wireframe circle guide outline!).
    val ringRadius = (min(safeWidthPx, safeHeightPx) * 0.30f).coerceAtLeast(with(density) { 86.dp.toPx() })
    val baseRotationDeg = if (animationsDisabled) 0f else (clockSeconds * 28f) + whipT * 62f
    val ringAlpha = (0.88f * (1f - whipT * 0.32f)).coerceIn(0f, 1f)
    val ringTextSizePx = with(density) { 38.sp.toPx() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val phraseStart = phrase.cueStartIndex
            val phraseEnd = phrase.cueEndIndex
            val surroundingCount = (phraseEnd - phraseStart).coerceAtLeast(1)
            val slotStepDeg = 360f / surroundingCount.toFloat()

            var slot = 0
            for (i in phraseStart..phraseEnd) {
                if (i == activeIdx || i !in cues.indices) continue
                val cue = cues[i]
                val centerAngleDeg = baseRotationDeg + slot * slotStepDeg - 90f
                slot++

                val scaledRingSize =
                    if (cue.text.length > 9) ringTextSizePx * 0.86f else ringTextSizePx
                configureHeavyPaint(
                    drawPaint,
                    scaledRingSize,
                    KineticOrbitalRingColor.copy(alpha = ringAlpha).toArgb(),
                    cue.isComplexScript,
                )

                if (cue.isComplexScript) {
                    // Script-safe upright/tangential placement so Indic/Arabic ligatures never split.
                    val angleRad = Math.toRadians(centerAngleDeg.toDouble())
                    val ox = safeCenterX + (cos(angleRad) * ringRadius).toFloat()
                    val oy = safeCenterY + (sin(angleRad) * ringRadius).toFloat()
                    nc.drawText(cue.text, ox, centeredBaselineY(drawPaint, oy), drawPaint)
                } else {
                    // Chunky Weight-900 curved arc text hugging the spotlight.
                    val arcSpanDeg = 112f
                    val startDeg = centerAngleDeg - arcSpanDeg * 0.5f
                    ringArcPath.reset()
                    ringArcPath.addArc(
                        safeCenterX - ringRadius,
                        safeCenterY - ringRadius,
                        safeCenterX + ringRadius,
                        safeCenterY + ringRadius,
                        startDeg,
                        arcSpanDeg,
                    )
                    nc.drawTextOnPath(cue.text, ringArcPath, 0f, 0f, drawPaint)
                }
            }
        }
    }

    // Massive chunky lowercase center spotlight word with snappy 140ms rotationX slam.
    val activeCue = cues[activeIdx]
    Canvas(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    cameraDistance = KINETIC_CAMERA_DISTANCE * density.density
                    transformOrigin =
                        TransformOrigin(
                            pivotFractionX = 0.5f,
                            pivotFractionY = (safeCenterY / size.height.coerceAtLeast(1f)).coerceIn(0.1f, 0.9f),
                        )
                    rotationX = (1f - enterT) * 30f
                    scaleX = 0.93f + 0.07f * enterT
                    scaleY = 0.93f + 0.07f * enterT
                    alpha = (0.45f + 0.55f * enterT) * (1f - whipT * 0.25f)
                },
    ) {
        drawIntoCanvas { canvas ->
            configureHeavyPaint(
                drawPaint,
                activeCue.orbitalHeroSizePx,
                Kinetic3DTextWhite.toArgb(),
                activeCue.isComplexScript,
            )
            canvas.nativeCanvas.drawText(
                activeCue.text,
                safeCenterX,
                centeredBaselineY(drawPaint, safeCenterY),
                drawPaint,
            )
        }
    }
}

@Composable
private fun InstrumentalPulseStage(
    centerX: Float,
    centerY: Float,
    clockSeconds: Float,
    density: Density,
) {
    val gapPx = with(density) { 22.dp.toPx() }
    val baseRadiusPx = with(density) { 4.2.dp.toPx() }
    Canvas(modifier = Modifier.fillMaxSize()) {
        for (i in -1..1) {
            val phase = clockSeconds * 2.1f - i * 0.7f
            val pulse = 0.5f + 0.5f * sin(phase)
            val radius = baseRadiusPx * (0.72f + 0.42f * pulse)
            val alpha = 0.28f + 0.64f * pulse
            drawCircle(
                color = Kinetic3DTextWhite.copy(alpha = alpha),
                radius = radius,
                center = Offset(centerX + i * gapPx, centerY),
            )
        }
    }
}

private fun buildKineticTimeline(
    lines: List<ISyncedLine>,
    lyricsHash: Int,
    viewportWidthPx: Float,
    measurePaint: Paint,
    density: Density,
): KineticTimeline {
    val cues = ArrayList<KineticCue>()
    val phrases = ArrayList<KineticPhrase>()
    val gaps = ArrayList<Pair<Int, Int>>()

    val maxFitWidthPx =
        (viewportWidthPx - with(density) { KINETIC_HORIZONTAL_PADDING_DP.dp.toPx() })
            .coerceAtLeast(with(density) { 120.dp.toPx() })
    val fisheyeTargetWidthPx = viewportWidthPx * 0.84f

    val scenes = KineticScene.entries
    var prevScene: KineticScene? = null
    var prevNonBlankEndMs = -1

    for (lineIdx in lines.indices) {
        val line = lines[lineIdx]
        val lineText = line.lineText().trim()
        if (lineText.isEmpty()) continue

        val lineEndMs = computeKineticLineEndMs(lines, lineIdx)
        if (prevNonBlankEndMs >= 0 && line.start - prevNonBlankEndMs > KINETIC_INSTRUMENTAL_BREAK_MS) {
            gaps += prevNonBlankEndMs to line.start
        }

        val words =
            if (line is KaraokeLine && line.syllables.isNotEmpty()) {
                mergeKineticSyllables(line, lineEndMs)
            } else {
                synthesizeKineticWords(lineText, line.start, lineEndMs)
            }
        if (words.isEmpty()) continue

        val lineDurationMs = (lineEndMs - line.start).coerceAtLeast(words.size * 120)
        val msPerWord = lineDurationMs.toFloat() / words.size.coerceAtLeast(1)

        val fastChunked =
            if (msPerWord < KINETIC_FAST_CADENCE_MS && words.size >= 3) {
                groupKineticFastChunks(words)
            } else {
                words
            }

        // Pair lonely short connectors/pronouns (< 360ms) with their neighbor to kill awkward flashes.
        val paced = mergeShortConnectors(fastChunked)

        val rng = KineticMulberry32((lineIdx * 7919) xor lineText.hashCode() xor lyricsHash)
        var pickedIdx = (rng.nextFloat() * scenes.size).toInt().coerceIn(0, scenes.lastIndex)
        var scene = scenes[pickedIdx]
        if (scene == prevScene) {
            pickedIdx = (pickedIdx + 1 + (rng.nextFloat() * (scenes.size - 1)).toInt()) % scenes.size
            scene = scenes[pickedIdx]
        }
        prevScene = scene
        val tiltSign = if (rng.nextFloat() < 0.5f) -1f else 1f

        val phraseIdx = phrases.size
        val cueStartIndex = cues.size

        for (i in paced.indices) {
            val (rawWord, timing) = paced[i]
            val cleanWord = rawWord.trim()
            if (cleanWord.isEmpty()) continue
            val isComplex = hasComplexScript(cleanWord)

            // Preserve natural lyrics casing — NEVER call .uppercase()!
            val (heroSizePx, heroWidthPx) =
                fitKineticTextSizePx(
                    text = cleanWord,
                    isComplexScript = isComplex,
                    maxWidthPx = maxFitWidthPx,
                    minPx = with(density) { KINETIC_MIN_FONT_SP.sp.toPx() },
                    maxPx = with(density) { KINETIC_MAX_FONT_SP.sp.toPx() },
                    paint = measurePaint,
                )
            val (fisheyeSizePx, _) =
                fitKineticTextSizePx(
                    text = cleanWord,
                    isComplexScript = isComplex,
                    maxWidthPx = fisheyeTargetWidthPx,
                    minPx = with(density) { 40.sp.toPx() },
                    maxPx = with(density) { 92.sp.toPx() },
                    paint = measurePaint,
                )
            val waterfallMaxSp = if (cleanWord.length <= 4) 96f else 86f
            val waterfallFitMaxWidthPx =
                (viewportWidthPx - with(density) { 44.dp.toPx() }).coerceAtLeast(with(density) { 120.dp.toPx() })
            val (waterfallSizePx, _) =
                fitKineticTextSizePx(
                    text = cleanWord,
                    isComplexScript = isComplex,
                    maxWidthPx = waterfallFitMaxWidthPx,
                    minPx = with(density) { 52.sp.toPx() },
                    maxPx = with(density) { waterfallMaxSp.sp.toPx() },
                    paint = measurePaint,
                )
            val (orbitalSizePx, _) =
                fitKineticTextSizePx(
                    text = cleanWord,
                    isComplexScript = isComplex,
                    maxWidthPx = viewportWidthPx * 0.68f,
                    minPx = with(density) { 42.sp.toPx() },
                    maxPx = with(density) { 64.sp.toPx() },
                    paint = measurePaint,
                )

            cues +=
                KineticCue(
                    index = cues.size,
                    phraseIndex = phraseIdx,
                    lineIndex = lineIdx,
                    line = line,
                    text = cleanWord,
                    startMs = timing.first,
                    endMs = timing.second,
                    durationMs = (timing.second - timing.first).coerceAtLeast(100),
                    isComplexScript = isComplex,
                    heroSizePx = heroSizePx,
                    heroWidthPx = heroWidthPx,
                    fisheyeHeroSizePx = fisheyeSizePx,
                    waterfallHeroSizePx = waterfallSizePx,
                    orbitalHeroSizePx = orbitalSizePx,
                )
        }

        if (cues.size > cueStartIndex) {
            phrases +=
                KineticPhrase(
                    lineIndex = lineIdx,
                    line = line,
                    startMs = line.start,
                    endMs = lineEndMs,
                    scene = scene,
                    tiltSign = tiltSign,
                    cueStartIndex = cueStartIndex,
                    cueEndIndex = cues.lastIndex,
                )
        }
        prevNonBlankEndMs = lineEndMs
    }

    return KineticTimeline(cues = cues, phrases = phrases, instrumentalGaps = gaps)
}

private fun fitKineticTextSizePx(
    text: String,
    isComplexScript: Boolean,
    maxWidthPx: Float,
    minPx: Float,
    maxPx: Float,
    paint: Paint,
): Pair<Float, Float> {
    var sizePx = maxPx
    val stepPx = max(2f, (maxPx - minPx) / 14f)
    while (sizePx > minPx) {
        configureHeavyPaint(paint, sizePx, 0xFFFFFFFF.toInt(), isComplexScript)
        val w = paint.measureText(text)
        if (w <= maxWidthPx) {
            return sizePx to w
        }
        sizePx -= stepPx
    }
    configureHeavyPaint(paint, minPx, 0xFFFFFFFF.toInt(), isComplexScript)
    return minPx to paint.measureText(text)
}

private fun mergeShortConnectors(
    words: List<Pair<String, Pair<Int, Int>>>,
): List<Pair<String, Pair<Int, Int>>> {
    if (words.size <= 1) return words
    val result = mutableListOf<Pair<String, Pair<Int, Int>>>()
    var i = 0
    while (i < words.size) {
        val cur = words[i]
        val curLower = cur.first.trim().lowercase(Locale.ROOT).trimEnd(',', '.', '!', '?', ';', ':')
        val curDur = (cur.second.second - cur.second.first).coerceAtLeast(0)
        val isShortConnector =
            !cur.first.contains(' ') &&
                curLower in KINETIC_SHORT_CONNECTORS &&
                curDur < KINETIC_SHORT_WORD_MERGE_MS

        if (isShortConnector && i < words.lastIndex) {
            val next = words[i + 1]
            val combinedLen = cur.first.length + 1 + next.first.length
            if (combinedLen <= KINETIC_MAX_CHUNK_CHARS + 3) {
                result += "${cur.first} ${next.first}" to (cur.second.first to next.second.second)
                i += 2
                continue
            }
        }
        result += cur
        i += 1
    }
    return result
}

private fun hasComplexScript(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        if (code in 0x0590..0x06FF ||
            code in 0x0900..0x0DFF ||
            code in 0x0E00..0x0E7F ||
            code > 0x024F
        ) {
            return true
        }
    }
    return false
}

private fun findActiveKineticCueIndex(
    cues: List<KineticCue>,
    posMs: Int,
): Int {
    if (cues.isEmpty()) return -1
    var lo = 0
    var hi = cues.lastIndex
    var best = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (cues[mid].startMs <= posMs) {
            best = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return best
}

private fun isInsideKineticGap(
    timeline: KineticTimeline,
    posMs: Int,
    activeIdx: Int,
): Boolean {
    if (timeline.cues.isEmpty()) return true
    if (activeIdx < 0) return true
    for ((gapStart, gapEnd) in timeline.instrumentalGaps) {
        if (posMs in (gapStart + 1) until gapEnd) return true
    }
    val lastCue = timeline.cues.last()
    return posMs > lastCue.endMs + KINETIC_INSTRUMENTAL_BREAK_MS
}

private fun computeKineticLineEndMs(
    lines: List<ISyncedLine>,
    index: Int,
): Int {
    val line = lines[index]
    if (line.end > line.start + 250) return line.end
    val nextStart = lines.getOrNull(index + 1)?.start ?: (line.start + 3600)
    return max(line.start + 1000, min(nextStart, line.start + 6000))
}

private fun groupKineticFastChunks(
    words: List<Pair<String, Pair<Int, Int>>>,
): List<Pair<String, Pair<Int, Int>>> {
    val result = mutableListOf<Pair<String, Pair<Int, Int>>>()
    var i = 0
    while (i < words.size) {
        val cur = words[i]
        val next = words.getOrNull(i + 1)
        val curEndsSentence = cur.first.lastOrNull() in setOf(',', '.', '!', '?', ';', ':', '—')
        val combinedLen = if (next != null) cur.first.length + 1 + next.first.length else Int.MAX_VALUE
        if (next != null && !curEndsSentence && combinedLen <= KINETIC_MAX_CHUNK_CHARS) {
            result += "${cur.first} ${next.first}" to (cur.second.first to next.second.second)
            i += 2
        } else {
            result += cur
            i += 1
        }
    }
    return result
}

private fun mergeKineticSyllables(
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
    return words
}

private fun synthesizeKineticWords(
    rawText: String,
    startMs: Int,
    endMs: Int,
): List<Pair<String, Pair<Int, Int>>> {
    val parts = rawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return emptyList()
    val span = (endMs - startMs).coerceAtLeast(parts.size * 160)
    val totalWeight = parts.sumOf { it.length.coerceAtLeast(1) }.toFloat()
    val result = ArrayList<Pair<String, Pair<Int, Int>>>(parts.size)
    var cursor = startMs.toFloat()
    for (p in parts) {
        val dur = span * (p.length.coerceAtLeast(1) / totalWeight)
        result += p to (cursor.toInt() to (cursor + dur).toInt())
        cursor += dur
    }
    return result
}

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}
