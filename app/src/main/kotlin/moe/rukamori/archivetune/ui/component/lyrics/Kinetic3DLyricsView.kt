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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled

// Monochrome Cinema Brutalist palette (pure OLED black center + silver mist perimeter).
internal val Kinetic3DBgBlack = Color(0xFF000000)
internal val Kinetic3DTextWhite = Color(0xFFF4F5F7)
internal val Kinetic3DMistSilver = Color(0xFFD8DCE4)
internal val Kinetic3DExtrudeFront = Color(0xFF9EA3AD)
internal val Kinetic3DExtrudeBack = Color(0xFF343840)
internal val Kinetic3DExtrudeMid = Color(0xFF9096A2)
internal val Kinetic3DBackFaceLight = Color(0xFFB8BDC7)
internal val Kinetic3DBackFaceDark = Color(0xFF4A4F59)

private const val KINETIC_INSTRUMENTAL_BREAK_MS = 3500
private const val KINETIC_FAST_CADENCE_MS = 260f
private const val KINETIC_MAX_CHUNK_CHARS = 12
private const val KINETIC_EXTRUSION_SLICES = 10
private const val KINETIC_PAUSE_DECEL_SECONDS = 0.35f
private const val KINETIC_PLAY_ACCEL_SECONDS = 0.25f

private const val KINETIC_MIN_FONT_SP = 36f
private const val KINETIC_MAX_FONT_SP = 74f
private const val KINETIC_HORIZONTAL_PADDING_DP = 44f
private const val KINETIC_CAMERA_DISTANCE = 14f

private const val AGSL_SMOKY_MIST = """
uniform float2 uResolution;
uniform float uTime;
uniform float uPulse;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise2(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.52;
    for (int i = 0; i < 3; i++) {
        v += a * noise2(p);
        p = p * 2.07 + float2(1.7, 9.2);
        a *= 0.48;
    }
    return v;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0));
    float edgeLeft = smoothstep(0.24, 0.0, uv.x);
    float edgeRight = smoothstep(0.76, 1.0, uv.x);
    float edgeTop = smoothstep(0.22, 0.0, uv.y);
    float edgeBottom = smoothstep(0.78, 1.0, uv.y);
    float edgeMask = max(max(edgeLeft, edgeRight), max(edgeTop, edgeBottom));
    edgeMask = pow(edgeMask, 1.35);

    if (edgeMask <= 0.002) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    float t = uTime * 0.22;
    float2 flow = uv * float2(3.8, 5.2) + float2(sin(t * 0.8 + uv.y * 3.1) * 0.45, -t * 0.9);
    float mist = fbm(flow);
    float drift = 0.5 + 0.5 * sin(uv.x * 4.5 - t * 1.4 + mist * 3.2);
    float density = mix(mist, drift, 0.35);

    float alpha = edgeMask * (0.14 + 0.20 * density + 0.10 * uPulse);
    alpha = clamp(alpha, 0.0, 0.34);

    half3 silver = half3(0.847, 0.863, 0.894);
    return half4(silver * alpha, alpha);
}
"""

private const val AGSL_FISHEYE_BLUR = """
uniform shader uContent;
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uBarrel;
uniform float uBlur;

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 p = (fragCoord - uCenter) / (min(res.x, res.y) * 0.55);
    float r2 = dot(p, p);
    float warp = 1.0 + uBarrel * r2;
    float2 baseUv = uCenter + p * warp * (min(res.x, res.y) * 0.55);

    if (uBlur <= 0.002) {
        return uContent.eval(baseUv);
    }

    half4 acc = half4(0.0);
    float2 dir = (baseUv - uCenter) * uBlur * 0.14;
    for (int i = 0; i < 7; i++) {
        float t = float(i) / 6.0;
        float w = 1.0 - t * 0.55;
        acc += uContent.eval(baseUv - dir * t) * w;
    }
    return acc / 5.075;
}
"""

private const val AGSL_CONCAVE_BEND = """
uniform shader uContent;
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uBend;

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float xNorm = (fragCoord.x - uCenter.x) / max(res.x * 0.5, 1.0);
    float dy = uBend * res.y * 0.055 * (xNorm * xNorm);
    return uContent.eval(float2(fragCoord.x, fragCoord.y + dy));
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
    val upperText: String,
    val startMs: Int,
    val endMs: Int,
    val durationMs: Int,
    val isComplexScript: Boolean,
    val fittedFontSp: Float,
    val heroLayout: TextLayoutResult,
    val mediumLayout: TextLayoutResult,
    val smallLayout: TextLayoutResult,
    val ringLayout: TextLayoutResult,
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

/**
 * Monochrome Cinema Brutalist **Kinetic 3D** (`KINETIC_3D`) lyrics mode:
 *
 * - Pure `#000000` OLED center with smoky silver perimeter mist (AGSL on API 33+,
 *   drifting gradient vignette fallback on API < 33).
 * - 4 deterministic stanza-driven 3D motion archetypes:
 *   [KineticScene.DRUM_EXTRUDE], [KineticScene.FISHEYE_CONVEYOR],
 *   [KineticScene.CONCAVE_WATERFALL], and [KineticScene.ORBITAL_RING].
 * - Zero-GC 10-slice shaded 3D block extrusion, portrait zero-clipping auto-fit,
 *   script-safe orbital ring rendering, and smooth pause-to-freeze monotonic clock.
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

    // Pre-allocated extrusion slice color tables (zero per-frame allocations).
    val frontExtrusionColors =
        remember {
            Array(KINETIC_EXTRUSION_SLICES) { idx ->
                val t = idx.toFloat() / (KINETIC_EXTRUSION_SLICES - 1).coerceAtLeast(1)
                lerp(Kinetic3DExtrudeBack, Kinetic3DExtrudeMid, t)
            }
        }
    val backExtrusionColors =
        remember {
            Array(KINETIC_EXTRUSION_SLICES) { idx ->
                val t = idx.toFloat() / (KINETIC_EXTRUSION_SLICES - 1).coerceAtLeast(1)
                lerp(Kinetic3DBackFaceDark, Kinetic3DBackFaceLight, t)
            }
        }

    // Reusable zero-GC objects for Orbital Ring arc text.
    val ringArcPath = remember { android.graphics.Path() }
    val ringArcPaint =
        remember(density) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                color = android.graphics.Color.argb(175, 216, 220, 228)
            }
        }

    // Optional API 33+ AGSL shaders (safely null on API < 33).
    val mistShaderHolder = remember { createKineticRuntimeShader(AGSL_SMOKY_MIST) }
    val fisheyeShaderHolder = remember { createKineticRuntimeShader(AGSL_FISHEYE_BLUR) }
    val concaveShaderHolder = remember { createKineticRuntimeShader(AGSL_CONCAVE_BEND) }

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
            remember(lyricsHash, viewportWidthPx.toInt(), density.density, density.fontScale, textMeasurer) {
                buildKineticTimeline(
                    lines = lines,
                    lyricsHash = lyricsHash,
                    viewportWidthPx = viewportWidthPx,
                    textMeasurer = textMeasurer,
                    density = density,
                )
            }

        val edgeMaskBrush =
            remember(safeTopPx, safeBottomPx, viewportHeightPx) {
                val topEnd = ((safeTopPx + safeHeightPx * 0.06f) / viewportHeightPx).coerceIn(0.01f, 0.45f)
                val botStart = (1f - (safeBottomPx + safeHeightPx * 0.06f) / viewportHeightPx).coerceIn(0.55f, 0.99f)
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    (topEnd * 0.65f).coerceIn(0.005f, topEnd) to Color.Transparent,
                    topEnd to Color.White,
                    botStart to Color.White,
                    (botStart + (1f - botStart) * 0.35f).coerceIn(botStart, 0.995f) to Color.Transparent,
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
        val wordProgress =
            if (activeCue != null) {
                (wordElapsedMs / activeCue.durationMs.coerceAtLeast(160).toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
        val attackPulse =
            if (activeCue != null && !inBreak && !animationsDisabled) {
                (1f - (wordElapsedMs / 240f)).coerceIn(0f, 1f).let { it * it }
            } else {
                0f
            }

        // Layer 0: Smoky silver perimeter mist (AGSL on API 33+, drifting gradients on API < 33).
        SmokyMistBackground(
            clockSeconds = clockSeconds,
            pulse = attackPulse,
            mistShaderHolder = mistShaderHolder,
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
                val scene = activePhrase.scene
                val fisheyeBlurStrength =
                    if (scene == KineticScene.FISHEYE_CONVEYOR && !animationsDisabled) {
                        val decay = (1f - (wordProgress / 0.28f)).coerceIn(0f, 1f)
                        decay * decay
                    } else {
                        0f
                    }
                val sceneRenderModifier =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !animationsDisabled) {
                        when (scene) {
                            KineticScene.FISHEYE_CONVEYOR ->
                                buildFisheyeRenderEffectModifier(
                                    holder = fisheyeShaderHolder,
                                    width = viewportWidthPx,
                                    height = viewportHeightPx,
                                    centerX = safeCenterX,
                                    centerY = safeCenterY,
                                    barrel = 0.28f,
                                    blur = fisheyeBlurStrength,
                                )
                            KineticScene.CONCAVE_WATERFALL ->
                                buildConcaveRenderEffectModifier(
                                    holder = concaveShaderHolder,
                                    width = viewportWidthPx,
                                    height = viewportHeightPx,
                                    centerX = safeCenterX,
                                    centerY = safeCenterY,
                                    bend = 1.0f,
                                )
                            else -> Modifier
                        }
                    } else {
                        Modifier
                    }

                Box(modifier = Modifier.fillMaxSize().then(sceneRenderModifier)) {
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
                                safeHeightPx = safeHeightPx,
                                density = density,
                                animationsDisabled = animationsDisabled,
                                frontExtrusionColors = frontExtrusionColors,
                                backExtrusionColors = backExtrusionColors,
                            )
                        }
                        KineticScene.FISHEYE_CONVEYOR -> {
                            FisheyeConveyorScene(
                                cues = timeline.cues,
                                activeIdx = activeIdx,
                                wordElapsedMs = wordElapsedMs,
                                safeCenterX = safeCenterX,
                                safeCenterY = safeCenterY,
                                safeHeightPx = safeHeightPx,
                                density = density,
                                animationsDisabled = animationsDisabled,
                            )
                        }
                        KineticScene.CONCAVE_WATERFALL -> {
                            ConcaveWaterfallScene(
                                cues = timeline.cues,
                                activeIdx = activeIdx,
                                wordElapsedMs = wordElapsedMs,
                                safeCenterX = safeCenterX,
                                safeCenterY = safeCenterY,
                                safeHeightPx = safeHeightPx,
                                density = density,
                                animationsDisabled = animationsDisabled,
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
                                ringArcPath = ringArcPath,
                                ringArcPaint = ringArcPaint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmokyMistBackground(
    clockSeconds: Float,
    pulse: Float,
    mistShaderHolder: Any?,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mistShaderHolder != null) {
        SmokyMistAgslCanvas(
            clockSeconds = clockSeconds,
            pulse = pulse,
            shaderHolder = mistShaderHolder,
            modifier = modifier,
        )
    } else {
        // API < 33 crisp edge vignette mist fallback.
        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            val driftX = sin(clockSeconds * 0.35f) * w * 0.04f
            val driftY = cos(clockSeconds * 0.28f) * h * 0.03f
            val peakAlpha = (0.20f + 0.07f * pulse).coerceIn(0f, 0.30f)

            drawRect(
                brush =
                    Brush.horizontalGradient(
                        0.0f to Kinetic3DMistSilver.copy(alpha = peakAlpha * 0.85f),
                        0.22f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1.0f to Kinetic3DMistSilver.copy(alpha = peakAlpha * 0.85f),
                        startX = driftX,
                        endX = w + driftX,
                    ),
            )
            drawRect(
                brush =
                    Brush.verticalGradient(
                        0.0f to Kinetic3DMistSilver.copy(alpha = peakAlpha * 0.72f),
                        0.20f to Color.Transparent,
                        0.80f to Color.Transparent,
                        1.0f to Kinetic3DMistSilver.copy(alpha = peakAlpha * 0.72f),
                        startY = driftY,
                        endY = h + driftY,
                    ),
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SmokyMistAgslCanvas(
    clockSeconds: Float,
    pulse: Float,
    shaderHolder: Any,
    modifier: Modifier = Modifier,
) {
    val shader = shaderHolder as RuntimeShader
    val brush = remember(shader) { android.graphics.Paint() }
    Canvas(modifier = modifier) {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", clockSeconds)
        shader.setFloatUniform("uPulse", pulse)
        brush.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, brush)
        }
    }
}

private fun createKineticRuntimeShader(source: String): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return createKineticRuntimeShaderApi33(source)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createKineticRuntimeShaderApi33(source: String): RuntimeShader? =
    try {
        RuntimeShader(source)
    } catch (_: Throwable) {
        null
    }

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildFisheyeRenderEffectModifier(
    holder: Any?,
    width: Float,
    height: Float,
    centerX: Float,
    centerY: Float,
    barrel: Float,
    blur: Float,
): Modifier {
    val shader = holder as? RuntimeShader ?: return Modifier
    return Modifier.graphicsLayer {
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uCenter", centerX, centerY)
        shader.setFloatUniform("uBarrel", barrel)
        shader.setFloatUniform("uBlur", blur)
        renderEffect =
            RenderEffect
                .createRuntimeShaderEffect(shader, "uContent")
                .asComposeRenderEffect()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildConcaveRenderEffectModifier(
    holder: Any?,
    width: Float,
    height: Float,
    centerX: Float,
    centerY: Float,
    bend: Float,
): Modifier {
    val shader = holder as? RuntimeShader ?: return Modifier
    return Modifier.graphicsLayer {
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uCenter", centerX, centerY)
        shader.setFloatUniform("uBend", bend)
        renderEffect =
            RenderEffect
                .createRuntimeShaderEffect(shader, "uContent")
                .asComposeRenderEffect()
    }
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
    safeHeightPx: Float,
    density: Density,
    animationsDisabled: Boolean,
    frontExtrusionColors: Array<Color>,
    backExtrusionColors: Array<Color>,
) {
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 190f).coerceIn(0f, 1f))
    val idleFloatY = if (animationsDisabled) 0f else sin(clockSeconds * 1.1f) * with(density) { 4.dp.toPx() }
    val slotStepPx = (safeHeightPx * 0.21f).coerceIn(with(density) { 58.dp.toPx() }, with(density) { 112.dp.toPx() })
    val sliceStepPx = with(density) { 1.35.dp.toPx() }

    val offsets = intArrayOf(-2, -1, 1, 0)
    for (rel in offsets) {
        val idx = activeIdx + rel
        if (idx !in cues.indices) continue
        val cue = cues[idx]

        val baseRotX: Float
        val baseTransY: Float
        val baseScale: Float
        val baseAlpha: Float
        val baseRotY: Float
        val baseRotZ: Float
        val isBackFacing: Boolean

        when (rel) {
            0 -> {
                baseRotX = (1f - enterT) * 52f
                baseTransY = (1f - enterT) * slotStepPx * 0.55f + idleFloatY
                baseScale = 0.88f + 0.12f * enterT
                baseAlpha = 0.35f + 0.65f * enterT
                baseRotY = tiltSign * 10f
                baseRotZ = -4f * tiltSign
                isBackFacing = false
            }
            -1 -> {
                baseRotX = -48f * enterT
                baseTransY = -slotStepPx * (0.25f + 0.78f * enterT) + idleFloatY * 0.4f
                baseScale = 1.0f - 0.14f * enterT
                baseAlpha = 0.82f - 0.22f * enterT
                baseRotY = tiltSign * 7f
                baseRotZ = -2.5f * tiltSign
                isBackFacing = false
            }
            -2 -> {
                baseRotX = -48f - 110f * enterT
                baseTransY = -slotStepPx * (1.03f + 0.72f * enterT)
                baseScale = 0.86f - 0.14f * enterT
                baseAlpha = 0.62f * (1f - enterT * 0.72f)
                baseRotY = tiltSign * 5f
                baseRotZ = -1.5f * tiltSign
                isBackFacing = baseRotX < -90f
            }
            else -> { // +1 next preview
                baseRotX = 54f - 8f * enterT
                baseTransY = slotStepPx * (1.18f - 0.16f * enterT)
                baseScale = 0.78f
                baseAlpha = 0.32f * enterT
                baseRotY = tiltSign * 6f
                baseRotZ = -1.5f * tiltSign
                isBackFacing = false
            }
        }

        if (baseAlpha <= 0.02f) continue

        val layout = cue.heroLayout
        val extDx = (tiltSign * sliceStepPx * 0.9f)
        val extDy = sliceStepPx * (if (isBackFacing) -0.85f else 0.95f)
        val colors = if (isBackFacing) backExtrusionColors else frontExtrusionColors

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
                        translationY = baseTransY
                        rotationX = baseRotX
                        rotationY = baseRotY
                        rotationZ = baseRotZ
                        scaleX = baseScale
                        scaleY = baseScale
                        alpha = baseAlpha
                    },
        ) {
            val topLeft =
                Offset(
                    x = safeCenterX - layout.size.width * 0.5f,
                    y = safeCenterY - layout.size.height * 0.5f,
                )
            drawExtrudedText(
                layout = layout,
                topLeft = topLeft,
                extDx = extDx,
                extDy = extDy,
                sliceColors = colors,
                faceColor = if (rel == 0) Kinetic3DTextWhite else Kinetic3DExtrudeFront,
            )
        }
    }
}

private fun DrawScope.drawExtrudedText(
    layout: TextLayoutResult,
    topLeft: Offset,
    extDx: Float,
    extDy: Float,
    sliceColors: Array<Color>,
    faceColor: Color,
) {
    val count = sliceColors.size
    for (i in 0 until count) {
        val depth = (count - i).toFloat()
        drawText(
            textLayoutResult = layout,
            color = sliceColors[i],
            topLeft = Offset(topLeft.x + extDx * depth, topLeft.y + extDy * depth),
        )
    }
    drawText(
        textLayoutResult = layout,
        color = faceColor,
        topLeft = topLeft,
    )
}

@Composable
private fun FisheyeConveyorScene(
    cues: List<KineticCue>,
    activeIdx: Int,
    wordElapsedMs: Float,
    safeCenterX: Float,
    safeCenterY: Float,
    safeHeightPx: Float,
    density: Density,
    animationsDisabled: Boolean,
) {
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 200f).coerceIn(0f, 1f))
    val stepY = (safeHeightPx * 0.22f).coerceIn(with(density) { 62.dp.toPx() }, with(density) { 116.dp.toPx() })
    val popScale = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !animationsDisabled) {
        1.22f - 0.22f * enterT
    } else {
        1.08f - 0.08f * enterT
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        // Prev word
        val prevCue = cues.getOrNull(activeIdx - 1)
        if (prevCue != null) {
            val l = prevCue.mediumLayout
            val y = safeCenterY - stepY * (0.6f + 0.4f * enterT) - l.size.height * 0.5f
            drawText(
                textLayoutResult = l,
                color = Kinetic3DMistSilver.copy(alpha = 0.46f * (1f - 0.25f * enterT)),
                topLeft = Offset(safeCenterX - l.size.width * 0.5f, y),
            )
        }

        // Next word
        val nextCue = cues.getOrNull(activeIdx + 1)
        if (nextCue != null) {
            val l = nextCue.mediumLayout
            val y = safeCenterY + stepY * (1.28f - 0.28f * enterT) - l.size.height * 0.5f
            drawText(
                textLayoutResult = l,
                color = Kinetic3DMistSilver.copy(alpha = 0.30f * enterT + 0.14f),
                topLeft = Offset(safeCenterX - l.size.width * 0.5f, y),
            )
        }

        // Active center word
        val activeCue = cues[activeIdx]
        val l = activeCue.heroLayout
        val glideY = (1f - enterT) * stepY * 0.38f
        withTransform({
            scale(scaleX = popScale, scaleY = popScale, pivot = Offset(safeCenterX, safeCenterY + glideY))
        }) {
            drawText(
                textLayoutResult = l,
                color = Kinetic3DTextWhite,
                topLeft = Offset(safeCenterX - l.size.width * 0.5f, safeCenterY + glideY - l.size.height * 0.5f),
            )
        }
    }
}

@Composable
private fun ConcaveWaterfallScene(
    cues: List<KineticCue>,
    activeIdx: Int,
    wordElapsedMs: Float,
    safeCenterX: Float,
    safeCenterY: Float,
    safeHeightPx: Float,
    density: Density,
    animationsDisabled: Boolean,
) {
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 180f).coerceIn(0f, 1f))
    val gap1 = (safeHeightPx * 0.15f).coerceIn(with(density) { 42.dp.toPx() }, with(density) { 78.dp.toPx() })
    val gap2 = (safeHeightPx * 0.26f).coerceIn(with(density) { 76.dp.toPx() }, with(density) { 126.dp.toPx() })

    val fallbackTiltMod =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Modifier.graphicsLayer {
                cameraDistance = KINETIC_CAMERA_DISTANCE * density.density
                rotationX = 16f
            }
        } else {
            Modifier
        }

    Canvas(modifier = Modifier.fillMaxSize().then(fallbackTiltMod)) {
        val prev2 = cues.getOrNull(activeIdx - 2)
        if (prev2 != null) {
            val l = prev2.smallLayout
            drawText(
                textLayoutResult = l,
                color = Kinetic3DMistSilver.copy(alpha = 0.34f * enterT),
                topLeft = Offset(safeCenterX - l.size.width * 0.5f, safeCenterY - gap2 - l.size.height * 0.5f),
            )
        }
        val prev1 = cues.getOrNull(activeIdx - 1)
        if (prev1 != null) {
            val l = prev1.mediumLayout
            drawText(
                textLayoutResult = l,
                color = Kinetic3DMistSilver.copy(alpha = 0.66f),
                topLeft = Offset(safeCenterX - l.size.width * 0.5f, safeCenterY - gap1 - l.size.height * 0.5f),
            )
        }
        val activeCue = cues[activeIdx]
        val l = activeCue.heroLayout
        val slideY = (1f - enterT) * with(density) { 18.dp.toPx() }
        val scale = 0.92f + 0.08f * enterT
        withTransform({
            scale(scaleX = scale, scaleY = scale, pivot = Offset(safeCenterX, safeCenterY + slideY))
        }) {
            drawText(
                textLayoutResult = l,
                color = Kinetic3DTextWhite,
                topLeft = Offset(safeCenterX - l.size.width * 0.5f, safeCenterY + slideY - l.size.height * 0.5f),
            )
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
    ringArcPath: android.graphics.Path,
    ringArcPaint: Paint,
) {
    val enterT = if (animationsDisabled) 1f else easeOutCubic((wordElapsedMs / 140f).coerceIn(0f, 1f))
    val remainingPhraseMs = (phrase.endMs - posMs).coerceAtLeast(0)
    val whipT = if (remainingPhraseMs < 180 && !animationsDisabled) 1f - (remainingPhraseMs / 180f) else 0f
    val ringRadius = (min(safeWidthPx, safeHeightPx) * 0.34f).coerceAtLeast(with(density) { 88.dp.toPx() })
    val baseRotationRad = if (animationsDisabled) 0f else clockSeconds * 0.55f + whipT * 0.95f
    val ringAlpha = (1f - whipT * 0.72f).coerceIn(0f, 1f)
    val ringTextSizePx = with(density) { 13.5.sp.toPx() }
    val ringStrokePx = with(density) { 0.85.dp.toPx() }

    Canvas(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    cameraDistance = KINETIC_CAMERA_DISTANCE * density.density
                },
    ) {
        // Subtle hairline orbit guide ring.
        drawCircle(
            color = Kinetic3DMistSilver.copy(alpha = 0.16f * ringAlpha),
            radius = ringRadius,
            center = Offset(safeCenterX, safeCenterY),
            style = Stroke(width = ringStrokePx),
        )

        // Surrounding words of the current phrase orbiting the spotlight.
        val phraseStart = phrase.cueStartIndex
        val phraseEnd = phrase.cueEndIndex
        val surroundingCount = (phraseEnd - phraseStart).coerceAtLeast(1)
        var slot = 0
        for (i in phraseStart..phraseEnd) {
            if (i == activeIdx || i !in cues.indices) continue
            val cue = cues[i]
            val angleRad = baseRotationRad + (slot.toFloat() / surroundingCount.toFloat()) * (PI.toFloat() * 2f)
            slot++

            if (cue.isComplexScript) {
                // Preserve native shaping for Indic/Arabic/complex scripts (never split ligatures).
                val l = cue.ringLayout
                val ox = safeCenterX + cos(angleRad) * ringRadius
                val oy = safeCenterY + sin(angleRad) * ringRadius
                drawText(
                    textLayoutResult = l,
                    color = Kinetic3DMistSilver.copy(alpha = 0.68f * ringAlpha),
                    topLeft = Offset(ox - l.size.width * 0.5f, oy - l.size.height * 0.5f),
                )
            } else {
                // Crisp curved arc text for pure ASCII/Latin words using pre-allocated Path & Paint.
                val startDeg = Math.toDegrees(angleRad.toDouble()).toFloat() - 32f
                val sweepDeg = 64f
                ringArcPath.reset()
                ringArcPath.addArc(
                    safeCenterX - ringRadius,
                    safeCenterY - ringRadius,
                    safeCenterX + ringRadius,
                    safeCenterY + ringRadius,
                    startDeg,
                    sweepDeg,
                )
                ringArcPaint.textSize = ringTextSizePx
                ringArcPaint.alpha = (180f * ringAlpha).toInt().coerceIn(0, 255)
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawTextOnPath(cue.upperText, ringArcPath, 0f, 0f, ringArcPaint)
                }
            }
        }
    }

    // Center focal word with snappy 140ms rotationX slam.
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
                    rotationX = (1f - enterT) * 34f
                    scaleX = 0.93f + 0.07f * enterT
                    scaleY = 0.93f + 0.07f * enterT
                    alpha = (0.4f + 0.6f * enterT) * (1f - whipT * 0.35f)
                },
    ) {
        val l = activeCue.heroLayout
        drawText(
            textLayoutResult = l,
            color = Kinetic3DTextWhite,
            topLeft = Offset(safeCenterX - l.size.width * 0.5f, safeCenterY - l.size.height * 0.5f),
        )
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
    textMeasurer: TextMeasurer,
    density: Density,
): KineticTimeline {
    val cues = ArrayList<KineticCue>()
    val phrases = ArrayList<KineticPhrase>()
    val gaps = ArrayList<Pair<Int, Int>>()

    val maxFitWidthPx =
        (viewportWidthPx - with(density) { KINETIC_HORIZONTAL_PADDING_DP.dp.toPx() })
            .coerceAtLeast(with(density) { 120.dp.toPx() })
    val maxFitWidthInt = maxFitWidthPx.toInt().coerceAtLeast(80)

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

        val paced =
            if (msPerWord < KINETIC_FAST_CADENCE_MS && words.size >= 3) {
                groupKineticFastChunks(words)
            } else {
                words
            }

        // Deterministic scene pick seeded from (lineIndex, lineText.hashCode()), never repeating twice in a row.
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
            val display = if (isComplex) cleanWord else cleanWord.uppercase()

            val fittedSp =
                fitKineticFontSp(
                    text = display,
                    isComplexScript = isComplex,
                    maxWidthPx = maxFitWidthPx,
                    textMeasurer = textMeasurer,
                )
            val tracking = if (isComplex) 0.em else (-0.04).em
            val heroLineHeight = if (isComplex) (fittedSp * 1.28f).sp else (fittedSp * 1.02f).sp

            val heroLayout =
                textMeasurer.measure(
                    text = display,
                    style =
                        TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Black,
                            fontSize = fittedSp.sp,
                            lineHeight = heroLineHeight,
                            letterSpacing = tracking,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 2,
                    softWrap = false,
                    constraints = Constraints(maxWidth = maxFitWidthInt),
                )

            val medSp = (fittedSp * 0.52f).coerceIn(22f, 34f)
            val mediumLayout =
                textMeasurer.measure(
                    text = display,
                    style =
                        TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            fontSize = medSp.sp,
                            lineHeight = if (isComplex) (medSp * 1.28f).sp else (medSp * 1.05f).sp,
                            letterSpacing = tracking,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    softWrap = false,
                    constraints = Constraints(maxWidth = maxFitWidthInt),
                )

            val smallSp = 18f
            val smallLayout =
                textMeasurer.measure(
                    text = display,
                    style =
                        TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = smallSp.sp,
                            lineHeight = if (isComplex) (smallSp * 1.28f).sp else (smallSp * 1.1f).sp,
                            letterSpacing = tracking,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    softWrap = false,
                    constraints = Constraints(maxWidth = maxFitWidthInt),
                )

            val ringSp = 13.5f
            val ringLayout =
                textMeasurer.measure(
                    text = display,
                    style =
                        TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            fontSize = ringSp.sp,
                            lineHeight = (ringSp * 1.28f).sp,
                            letterSpacing = 0.em,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    softWrap = false,
                )

            cues +=
                KineticCue(
                    index = cues.size,
                    phraseIndex = phraseIdx,
                    lineIndex = lineIdx,
                    line = line,
                    text = cleanWord,
                    upperText = display,
                    startMs = timing.first,
                    endMs = timing.second,
                    durationMs = (timing.second - timing.first).coerceAtLeast(100),
                    isComplexScript = isComplex,
                    fittedFontSp = fittedSp,
                    heroLayout = heroLayout,
                    mediumLayout = mediumLayout,
                    smallLayout = smallLayout,
                    ringLayout = ringLayout,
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

private fun fitKineticFontSp(
    text: String,
    isComplexScript: Boolean,
    maxWidthPx: Float,
    textMeasurer: TextMeasurer,
): Float {
    val tracking = if (isComplexScript) 0.em else (-0.04).em
    var sp = KINETIC_MAX_FONT_SP
    while (sp > KINETIC_MIN_FONT_SP) {
        val result =
            textMeasurer.measure(
                text = text,
                style =
                    TextStyle(
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Black,
                        fontSize = sp.sp,
                        lineHeight = if (isComplexScript) (sp * 1.28f).sp else (sp * 1.02f).sp,
                        letterSpacing = tracking,
                    ),
                maxLines = 1,
                softWrap = false,
            )
        if (result.size.width.toFloat() <= maxWidthPx) {
            return sp
        }
        sp -= 4f
    }
    return KINETIC_MIN_FONT_SP
}

private fun hasComplexScript(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        // Indic (Devanagari..Malayalam), Arabic, Hebrew, Thai, Sinhala, etc.
        if (code in 0x0590..0x06FF || // Hebrew & Arabic
            code in 0x0900..0x0DFF || // Devanagari, Bengali, Tamil, Telugu, Kannada, Malayalam, Sinhala
            code in 0x0E00..0x0E7F || // Thai
            code > 0x024F // Non-Latin Extended scripts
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
