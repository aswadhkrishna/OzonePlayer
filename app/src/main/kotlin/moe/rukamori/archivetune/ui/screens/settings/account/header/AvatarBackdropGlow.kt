/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings.account.header

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// ==========================================
// ANIMATION TIMING CONTROLS
// ==========================================
private const val GLOW_LOOP_DURATION_MS = 45000f
private const val GLOW_LOOP_DISTANCE = 4.0f
private const val GLOW_SPEED = GLOW_LOOP_DISTANCE / GLOW_LOOP_DURATION_MS

@Language("AGSL")
private const val AVATAR_WARP_SHADER = """
uniform float2 resolution;
uniform float time;
layout(color) uniform half4 baseColor;
uniform float hasAvatar;
uniform shader avatarTex;

// ==========================================
// LIGHT GEOMETRY & FALLOFF
// ==========================================
const float2 GLOW_CENTER = float2(0.50, 0.22);
const float GLOW_WIDTH = 0.90;
const float GLOW_HEIGHT = 1.10;
const float GLOW_FALLOFF = 1.45;
const float OPACITY = 0.65;

const float FADE_START = 0.35;
const float FADE_END = 0.85;

// ==========================================
// WAVE CONTROLS & DOWNWARD MOTION
// ==========================================
const float NOISE_SCALE = 0.90;
const float NOISE_DETAIL = 1.20;
const float NOISE_WARP = 2.20;
const float WARP_AMOUNT = 0.14;
const float LOOP_DISTANCE = 4.0;

// ==========================================
// SIMPLEX NOISE
// ==========================================
vec3 mod289(vec3 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
vec2 mod289(vec2 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
vec3 permute(vec3 x) { return mod289(((x * 34.0) + 1.0) * x); }

float snoise(vec2 v) {
    const vec4 C = vec4(
        0.211324865405187,
        0.366025403784439,
        -0.577350269189626,
        0.024390243902439
    );

    vec2 i = floor(v + dot(v, C.yy));
    vec2 x0 = v - i + dot(i, C.xx);
    vec2 i1 = (x0.x > x0.y) ? vec2(1.0, 0.0) : vec2(0.0, 1.0);

    vec4 x12 = x0.xyxy + C.xxzz;
    x12.xy -= i1;
    i = mod289(i);

    vec3 p = permute(
        permute(i.y + vec3(0.0, i1.y, 1.0))
        + i.x + vec3(0.0, i1.x, 1.0)
    );

    vec3 m = max(
        0.5 - vec3(
            dot(x0, x0),
            dot(x12.xy, x12.xy),
            dot(x12.zw, x12.zw)
        ),
        0.0
    );

    m = m * m;
    m = m * m;

    vec3 x = 2.0 * fract(p * C.www) - 1.0;
    vec3 h = abs(x) - 0.5;
    vec3 ox = floor(x + 0.5);
    vec3 a0 = x - ox;

    m *= 1.79284291400159 - 0.85373472095314 * (a0 * a0 + h * h);

    vec3 g;
    g.x = a0.x * x0.x + h.x * x0.y;
    g.yz = a0.yz * x12.xz + h.yz * x12.yw;

    return 130.0 * dot(m, g);
}

// ==========================================
// DOMAIN WARPING (Seamless Loop)
// ==========================================
vec2 warpedNoise(vec2 uv, float t) {
    float phase = fract(t / LOOP_DISTANCE);
    float blend = phase * phase * (3.0 - 2.0 * phase);

    // Y-axis phase offset creates seamless downward flow
    float offsetA = -phase * LOOP_DISTANCE;
    float offsetB = (1.0 - phase) * LOOP_DISTANCE;

    vec2 qA = vec2(
        snoise(uv * NOISE_SCALE + vec2(0.0, offsetA)),
        snoise(uv * NOISE_SCALE + vec2(5.2, 1.3 + offsetA))
    );
    vec2 qB = vec2(
        snoise(uv * NOISE_SCALE + vec2(0.0, offsetB)),
        snoise(uv * NOISE_SCALE + vec2(5.2, 1.3 + offsetB))
    );

    vec2 rA = vec2(
        snoise(uv * NOISE_DETAIL + NOISE_WARP * qA + vec2(1.7, 9.2 + offsetA * 0.7)),
        snoise(uv * NOISE_DETAIL + NOISE_WARP * qA + vec2(8.3, 2.8 + offsetA * 0.6))
    );
    vec2 rB = vec2(
        snoise(uv * NOISE_DETAIL + NOISE_WARP * qB + vec2(1.7, 9.2 + offsetB * 0.7)),
        snoise(uv * NOISE_DETAIL + NOISE_WARP * qB + vec2(8.3, 2.8 + offsetB * 0.6))
    );

    return mix(rA, rB, blend);
}

// ==========================================
// MAIN SHADER
// ==========================================
half4 main(float2 fragCoord) {
    vec2 uv = fragCoord / resolution;

    // Distortion vector
    vec2 warp = warpedNoise(uv, time);

    // Warped glow dome coordinates
    vec2 domeUv = (uv - GLOW_CENTER) + warp * WARP_AMOUNT;

    // Broad soft elliptical Gaussian falloff
    float d = length(domeUv * vec2(GLOW_WIDTH, GLOW_HEIGHT));
    float edge = exp(-GLOW_FALLOFF * d * d) * OPACITY;

    // Bottom edge fade-out
    float bottomFade = smoothstep(FADE_END, FADE_START, uv.y);

    // Dithering
    float dither = (fract(dot(fragCoord, vec2(0.7548776662, 0.5698402909))) - 0.5) / 255.0;

    float rawAlpha = edge * bottomFade;
    float alpha = clamp(rawAlpha + (rawAlpha > 0.01 ? dither : 0.0), 0.0, 1.0);

    half3 color;
    if (hasAvatar > 0.5) {
        vec2 sampleUv = clamp((domeUv * 0.85) + 0.5, 0.0, 1.0);
        color = avatarTex.eval(sampleUv * resolution).rgb + dither;
    } else {
        color = baseColor.rgb;
    }

    return half4(color * alpha, alpha);
}
"""

@Composable
fun AvatarBackdropGlow(
    accentColor: Color,
    avatarBitmap: Bitmap? = null,
    modifier: Modifier = Modifier,
    isPaused: Boolean = false,
) {
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && visualMode == moe.rukamori.archivetune.VisualPerformanceMode.FULL) {
        AgslBackdropGlow(
            accentColor = accentColor,
            avatarBitmap = avatarBitmap,
            isPaused = isPaused,
            modifier = modifier,
        )
    } else {
        FallbackBackdropGlow(
            accentColor = accentColor,
            isPaused = isPaused,
            visualMode = visualMode,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslBackdropGlow(
    accentColor: Color,
    avatarBitmap: Bitmap?,
    isPaused: Boolean,
    modifier: Modifier = Modifier,
) {
    val shader =
        remember {
            runCatching { RuntimeShader(AVATAR_WARP_SHADER) }
                .onFailure {
                    Log.w("AvatarBackdropGlow", "AGSL compile failed, using Canvas wave fallback", it)
                }.getOrNull()
        }
    if (shader == null) {
        FallbackBackdropGlow(
            accentColor = accentColor,
            isPaused = isPaused,
            visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current,
            modifier = modifier,
        )
        return
    }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }
    val avatarMatrix = remember { Matrix() }

    var currentTime by rememberSaveable { mutableFloatStateOf(0f) }

    LaunchedEffect(isPaused) {
        if (isPaused) return@LaunchedEffect

        var lastFrameMs = withInfiniteAnimationFrameMillis { it }
        while (true) {
            withInfiniteAnimationFrameMillis { frameMs ->
                val delta = (frameMs - lastFrameMs).coerceAtLeast(0L)
                lastFrameMs = frameMs
                currentTime = (currentTime + delta * GLOW_SPEED) % GLOW_LOOP_DISTANCE
            }
        }
    }

    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val bitmapShader = remember(avatarBitmap) {
        avatarBitmap?.let {
            BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp + statusBarHeight)
    ) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas

        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", currentTime)
        shader.setColorUniform(
            "baseColor",
            android.graphics.Color.valueOf(
                accentColor.red,
                accentColor.green,
                accentColor.blue,
                1.0f
            )
        )

        if (bitmapShader != null && avatarBitmap != null && avatarBitmap.width > 0 && avatarBitmap.height > 0) {
            avatarMatrix.setScale(
                size.width / avatarBitmap.width.toFloat(),
                size.height / avatarBitmap.height.toFloat()
            )
            bitmapShader.setLocalMatrix(avatarMatrix)

            shader.setFloatUniform("hasAvatar", 1.0f)
            shader.setInputShader("avatarTex", bitmapShader)
        } else {
            shader.setFloatUniform("hasAvatar", 0.0f)
        }

        drawRect(brush = shaderBrush)
    }
}

@Composable
private fun FallbackBackdropGlow(
    accentColor: Color,
    isPaused: Boolean = false,
    visualMode: moe.rukamori.archivetune.VisualPerformanceMode = moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var phase by rememberSaveable { mutableFloatStateOf(0f) }

    LaunchedEffect(isPaused, isReducedMotion) {
        if (isPaused || isReducedMotion) return@LaunchedEffect
        val twoPi = (2.0 * PI).toFloat()
        var lastCommitMs = 0L
        while (true) {
            withInfiniteAnimationFrameMillis { frameMs ->
                // Lightweight ~30fps cadence for battery-friendly smooth wave drift (zero AGSL / zero blur).
                if (lastCommitMs != 0L && (frameMs - lastCommitMs) < 32L) return@withInfiniteAnimationFrameMillis
                val deltaMs = if (lastCommitMs == 0L) 0L else (frameMs - lastCommitMs).coerceAtMost(100L)
                lastCommitMs = frameMs
                phase = (phase + deltaMs * 0.00055f) % twoPi
            }
        }
    }

    val primaryStops = remember(accentColor) {
        val f = 2.4f
        Array(6) { i ->
            val l = i / 5.0f
            val alpha = if (i == 5) 0f else exp((-f * l * l).toDouble()).toFloat() * 0.62f
            l to accentColor.copy(alpha = alpha)
        }
    }
    val secondaryTint = remember(accentColor) {
        Color(
            red = (accentColor.red * 0.72f + 0.28f).coerceIn(0f, 1f),
            green = (accentColor.green * 0.80f + 0.14f).coerceIn(0f, 1f),
            blue = (accentColor.blue * 0.85f + 0.15f).coerceIn(0f, 1f),
            alpha = 0.34f,
        )
    }
    val leftWaveTint = remember(accentColor) {
        Color(
            red = (accentColor.red * 0.84f + 0.16f).coerceIn(0f, 1f),
            green = (accentColor.green * 0.78f + 0.16f).coerceIn(0f, 1f),
            blue = (accentColor.blue * 0.90f + 0.10f).coerceIn(0f, 1f),
            alpha = 0.28f,
        )
    }
    val waveRibbonA = remember { Path() }
    val waveRibbonB = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp + statusBarHeight)
    ) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val w = size.width
        val h = size.height
        val driftX = sin(phase) * w * 0.06f
        val driftY = cos(phase * 1.3f) * h * 0.03f

        // 1. Primary centered avatar-tinted radial lobe with gentle organic drift
        drawRect(
            brush = Brush.radialGradient(
                colorStops = primaryStops,
                center = Offset(w * 0.48f + driftX, h * 0.26f + driftY),
                radius = w * 0.72f,
            )
        )
        // 2. Right-side drifting lobe wrapping beside the avatar
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(secondaryTint, Color.Transparent),
                center = Offset(w * 0.78f - driftX * 1.2f, h * 0.32f - driftY * 1.1f),
                radius = w * 0.50f,
            )
        )
        // 3. Left-side counter-drifting lobe wrapping symmetrically beside the avatar
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(leftWaveTint, Color.Transparent),
                center = Offset(w * 0.20f + driftX * 1.1f, h * 0.34f + driftY),
                radius = w * 0.46f,
            )
        )

        // 4. Pure-Canvas flowing side wave ribbons (lightweight aurora motion, zero AGSL)
        val steps = 28
        val stepX = w / steps.toFloat()
        val k = (2.0 * PI / w).toFloat()

        waveRibbonA.reset()
        waveRibbonA.moveTo(0f, 0f)
        for (i in 0..steps) {
            val x = i * stepX
            val y = h * 0.46f + sin(x * k * 1.25f + phase) * (h * 0.075f) + cos(x * k * 2.1f - phase * 0.8f) * (h * 0.03f)
            waveRibbonA.lineTo(x, y)
        }
        waveRibbonA.lineTo(w, 0f)
        waveRibbonA.close()
        drawPath(
            path = waveRibbonA,
            brush = Brush.verticalGradient(
                0f to accentColor.copy(alpha = 0.20f),
                0.65f to accentColor.copy(alpha = 0.10f),
                1f to Color.Transparent,
                startY = 0f,
                endY = h * 0.62f,
            ),
        )

        waveRibbonB.reset()
        waveRibbonB.moveTo(0f, 0f)
        for (i in 0..steps) {
            val x = i * stepX
            val y = h * 0.54f + cos(x * k * 1.4f - phase * 1.15f) * (h * 0.06f) + sin(x * k * 0.85f + phase * 1.6f) * (h * 0.035f)
            waveRibbonB.lineTo(x, y)
        }
        waveRibbonB.lineTo(w, 0f)
        waveRibbonB.close()
        drawPath(
            path = waveRibbonB,
            brush = Brush.verticalGradient(
                0f to secondaryTint.copy(alpha = 0.16f),
                0.70f to leftWaveTint.copy(alpha = 0.08f),
                1f to Color.Transparent,
                startY = 0f,
                endY = h * 0.70f,
            ),
        )

        // 5. Soft top sheen so header icons & text read effortlessly
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.06f),
                0.35f to Color.Transparent,
                1f to Color.Transparent,
                startY = 0f,
                endY = h,
            )
        )
    }
}
// Retained from dev (Android 8 beauty-parity helpers): used by
// Android8BeautyParityTest; the composable glow above matches main.

internal class AvatarPixelSampler(bitmap: Bitmap) {
    val width: Int
    val height: Int
    private val pixels: IntArray

    init {
        val safeBitmap = if (bitmap.config == Bitmap.Config.HARDWARE || bitmap.config != Bitmap.Config.ARGB_8888) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
        } else {
            bitmap
        }
        width = safeBitmap.width.coerceAtLeast(1)
        height = safeBitmap.height.coerceAtLeast(1)
        pixels = IntArray(width * height)
        safeBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        if (safeBitmap !== bitmap) safeBitmap.recycle()
    }

    fun sampleRgb(u: Float, v: Float): Int {
        val fx = (u.coerceIn(0f, 1f) * (width - 1))
        val fy = (v.coerceIn(0f, 1f) * (height - 1))
        val x0 = fx.toInt().coerceIn(0, width - 1)
        val y0 = fy.toInt().coerceIn(0, height - 1)
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val tx = fx - x0
        val ty = fy - y0

        val c00 = pixels[y0 * width + x0]
        val c10 = pixels[y0 * width + x1]
        val c01 = pixels[y1 * width + x0]
        val c11 = pixels[y1 * width + x1]

        val w00 = (1f - tx) * (1f - ty)
        val w10 = tx * (1f - ty)
        val w01 = (1f - tx) * ty
        val w11 = tx * ty

        val r = ((c00 ushr 16 and 0xFF) * w00 + (c10 ushr 16 and 0xFF) * w10 + (c01 ushr 16 and 0xFF) * w01 + (c11 ushr 16 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val g = ((c00 ushr 8 and 0xFF) * w00 + (c10 ushr 8 and 0xFF) * w10 + (c01 ushr 8 and 0xFF) * w01 + (c11 ushr 8 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 + (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }
}

internal fun renderAvatarGlowPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    time: Float,
    baseR: Int,
    baseG: Int,
    baseB: Int,
    sampler: AvatarPixelSampler? = null,
) {
    val baseRgb = (baseR shl 16) or (baseG shl 8) or baseB
    val phase = (time / 4.0f) - floor(time / 4.0f)
    val blend = phase * phase * (3f - 2f * phase)
    val offsetA = -phase * 4.0f
    val offsetB = (1f - phase) * 4.0f

    var idx = 0
    for (y in 0 until height) {
        val uvY = (y + 0.5f) / height.toFloat()
        val fadeT = ((uvY - 0.85f) / (0.35f - 0.85f)).coerceIn(0f, 1f)
        val bottomFade = fadeT * fadeT * (3f - 2f * fadeT)
        if (bottomFade <= 0.001f) {
            for (x in 0 until width) pixels[idx++] = 0
            continue
        }
        for (x in 0 until width) {
            val uvX = (x + 0.5f) / width.toFloat()
            val qAx = simplexNoise2D(uvX * 0.90f, uvY * 0.90f + offsetA)
            val qAy = simplexNoise2D(uvX * 0.90f + 5.2f, uvY * 0.90f + 1.3f + offsetA)
            val qBx = simplexNoise2D(uvX * 0.90f, uvY * 0.90f + offsetB)
            val qBy = simplexNoise2D(uvX * 0.90f + 5.2f, uvY * 0.90f + 1.3f + offsetB)

            val rAx = simplexNoise2D(uvX * 1.20f + 2.20f * qAx + 1.7f, uvY * 1.20f + 2.20f * qAy + 9.2f + offsetA * 0.7f)
            val rAy = simplexNoise2D(uvX * 1.20f + 2.20f * qAx + 8.3f, uvY * 1.20f + 2.20f * qAy + 2.8f + offsetA * 0.6f)
            val rBx = simplexNoise2D(uvX * 1.20f + 2.20f * qBx + 1.7f, uvY * 1.20f + 2.20f * qBy + 9.2f + offsetB * 0.7f)
            val rBy = simplexNoise2D(uvX * 1.20f + 2.20f * qBx + 8.3f, uvY * 1.20f + 2.20f * qBy + 2.8f + offsetB * 0.6f)

            val warpX = rAx + (rBx - rAx) * blend
            val warpY = rAy + (rBy - rAy) * blend

            val domeX = (uvX - 0.50f) + warpX * 0.14f
            val domeY = (uvY - 0.22f) + warpY * 0.14f

            val scaledX = domeX * 0.90f
            val scaledY = domeY * 1.10f
            val d2 = scaledX * scaledX + scaledY * scaledY
            val edge = exp((-1.45f * d2).toDouble()).toFloat() * 0.65f
            val alpha = (edge * bottomFade).coerceIn(0f, 1f)
            if (alpha <= 0.002f) {
                pixels[idx++] = 0
            } else {
                val rgb = if (sampler != null) {
                    val sampleU = (domeX * 0.85f + 0.5f).coerceIn(0f, 1f)
                    val sampleV = (domeY * 0.85f + 0.5f).coerceIn(0f, 1f)
                    sampler.sampleRgb(sampleU, sampleV)
                } else {
                    baseRgb
                }
                val aInt = (alpha * 255f + 0.5f).toInt()
                pixels[idx++] = (aInt shl 24) or rgb
            }
        }
    }
}

private fun simplexNoise2D(vx: Float, vy: Float): Float {
    val c0 = 0.21132487f
    val c1 = 0.36602542f
    val c2 = -0.57735026f
    val c3 = 0.024390243f

    val s = (vx + vy) * c1
    val ix = floor(vx + s)
    val iy = floor(vy + s)
    val t = (ix + iy) * c0
    val x0 = vx - ix + t
    val y0 = vy - iy + t

    val i1x = if (x0 > y0) 1f else 0f
    val i1y = if (x0 > y0) 0f else 1f

    val x1 = x0 - i1x + c0
    val y1 = y0 - i1y + c0
    val x2 = x0 + c2
    val y2 = y0 + c2

    val miX = mod289(ix)
    val miY = mod289(iy)

    val py0 = permute289(miY)
    val py1 = permute289(miY + i1y)
    val py2 = permute289(miY + 1f)

    val p0 = permute289(py0 + miX)
    val p1 = permute289(py1 + miX + i1x)
    val p2 = permute289(py2 + miX + 1f)

    var m0 = max(0.5f - (x0 * x0 + y0 * y0), 0f)
    var m1 = max(0.5f - (x1 * x1 + y1 * y1), 0f)
    var m2 = max(0.5f - (x2 * x2 + y2 * y2), 0f)
    m0 *= m0; m0 *= m0
    m1 *= m1; m1 *= m1
    m2 *= m2; m2 *= m2

    val fx0 = 2f * fract(p0 * c3) - 1f
    val fx1 = 2f * fract(p1 * c3) - 1f
    val fx2 = 2f * fract(p2 * c3) - 1f

    val h0 = abs(fx0) - 0.5f
    val h1 = abs(fx1) - 0.5f
    val h2 = abs(fx2) - 0.5f

    val a0 = fx0 - floor(fx0 + 0.5f)
    val a1 = fx1 - floor(fx1 + 0.5f)
    val a2 = fx2 - floor(fx2 + 0.5f)

    m0 *= 1.7928429f - 0.85373473f * (a0 * a0 + h0 * h0)
    m1 *= 1.7928429f - 0.85373473f * (a1 * a1 + h1 * h1)
    m2 *= 1.7928429f - 0.85373473f * (a2 * a2 + h2 * h2)

    val g0 = a0 * x0 + h0 * y0
    val g1 = a1 * x1 + h1 * y1
    val g2 = a2 * x2 + h2 * y2
    return 130f * (m0 * g0 + m1 * g1 + m2 * g2)
}

private inline fun mod289(x: Float): Float = x - floor(x * (1f / 289f)) * 289f
private inline fun permute289(x: Float): Float = mod289(((x * 34f) + 1f) * x)
private inline fun fract(x: Float): Float = x - floor(x)