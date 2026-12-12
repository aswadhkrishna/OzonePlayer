/*
 * Copyright 2026 Morphe | Adapted for Ozone Player
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.home.effects

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val LAVA_SHADER = """
uniform float4 blobs[8];
uniform float4 colors[8];
uniform float alpha;

half4 main(float2 p) {
    float field = 0.0;
    float3 color = float3(0.0);
    for (int i = 0; i < 8; i++) {
        float4 b = blobs[i];
        float2 d = p - b.xy;
        d.y /= b.w;
        float f = b.z * b.z / max(dot(d, d), 1.0);
        field += f;
        color += colors[i].rgb * f;
    }
    color /= max(field, 0.0001);
    float body = smoothstep(0.85, 1.15, field);
    float halo = smoothstep(0.3, 0.9, field) * 0.3;
    float a = max(body, halo) * alpha;
    return half4(color * a, a);
}
"""

private const val BLOB_COUNT = 8

@Composable
fun LavaBackground(
    modifier: Modifier = Modifier,
    parallaxEnabled: Boolean = true,
    parallaxSensitivity: Float = 0.6f,
    brightness: Float = 1f,
    isVisible: Boolean = true,
) {
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.tertiary
    )
    val isDark = isSystemInDarkTheme()
    val baseAlpha = if (isDark) 0.16f else 0.12f
    val waxAlpha = baseAlpha * brightness.coerceIn(0f, 2f)

    val context = LocalContext.current
    val parallaxState = rememberParallaxState(
        enableParallax = parallaxEnabled && isVisible,
        sensitivity = parallaxSensitivity * 0.5f,
        context = context
    )

    val time = rememberAnimatedTime(
        speedMultiplier = 1f,
        isVisible = isVisible
    )

    val lava = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LavaShader() else null
    }
    val softwareLava = remember {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) LavaMetaballSoftwareRenderer() else null
    }
    val blobs = remember { LavaBlobs() }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (!isVisible) return@Canvas

        blobs.update(
            t = time.value,
            size = size,
            density = density,
            tiltX = parallaxState.tiltX.value,
            tiltY = parallaxState.tiltY.value
        )

        if (lava != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            drawRect(lava.brushFor(blobs, colors, waxAlpha))
        } else if (softwareLava != null) {
            softwareLava.draw(this, blobs, colors, waxAlpha)
        }
    }
}

private class LavaBlobs {
    val x = FloatArray(BLOB_COUNT)
    val y = FloatArray(BLOB_COUNT)
    val radius = FloatArray(BLOB_COUNT)
    val stretch = FloatArray(BLOB_COUNT)

    fun update(t: Float, size: Size, density: Float, tiltX: Float, tiltY: Float) {
        val twoPi = 2f * PI.toFloat()
        LAVA_BLOBS.forEachIndexed { i, blob ->
            val climb = twoPi * t / blob.climbPeriod + blob.phase
            val sway = sin(twoPi * t / blob.swayPeriod + blob.phase * 1.7f)
            val breath = sin(twoPi * t / blob.breathPeriod + blob.phase * 0.6f)

            val parallax = blob.depth * 50f
            x[i] = (blob.x + 0.05f * sway) * size.width + tiltX * parallax
            y[i] = (0.5f - blob.travel * sin(climb)) * size.height + tiltY * parallax
            radius[i] = blob.radius * density * (1f + 0.09f * breath)
            stretch[i] = 1f + 0.4f * abs(cos(climb))
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LavaShader {
    private val shader = RuntimeShader(LAVA_SHADER)
    private val brush = ShaderBrush(shader)
    private val blobUniform = FloatArray(BLOB_COUNT * 4)
    private val colorUniform = FloatArray(BLOB_COUNT * 4)

    fun brushFor(blobs: LavaBlobs, colors: List<Color>, alpha: Float): Brush {
        for (i in 0 until BLOB_COUNT) {
            blobUniform[i * 4] = blobs.x[i]
            blobUniform[i * 4 + 1] = blobs.y[i]
            blobUniform[i * 4 + 2] = blobs.radius[i]
            blobUniform[i * 4 + 3] = blobs.stretch[i]

            val color = colors[LAVA_BLOBS[i].colorIndex]
            colorUniform[i * 4] = color.red
            colorUniform[i * 4 + 1] = color.green
            colorUniform[i * 4 + 2] = color.blue
            colorUniform[i * 4 + 3] = 1f
        }
        shader.setFloatUniform("blobs", blobUniform)
        shader.setFloatUniform("colors", colorUniform)
        shader.setFloatUniform("alpha", alpha)
        return brush
    }
}

private const val LAVA_BUFFER_WIDTH = 96

/**
 * Software metaball field renderer for Android 8-12 (API 26-32), matching [LAVA_SHADER]
 * body/halo thresholds and color mixing without requiring AGSL RuntimeShader.
 */
private class LavaMetaballSoftwareRenderer {
    private var bitmap: Bitmap? = null
    private var imageBitmap: ImageBitmap? = null
    private var pixels = IntArray(0)
    private var bufW = 0
    private var bufH = 0

    private val bx = FloatArray(BLOB_COUNT)
    private val by = FloatArray(BLOB_COUNT)
    private val br2 = FloatArray(BLOB_COUNT)
    private val invStretchSq = FloatArray(BLOB_COUNT)
    private val cr = FloatArray(BLOB_COUNT)
    private val cg = FloatArray(BLOB_COUNT)
    private val cb = FloatArray(BLOB_COUNT)

    fun draw(drawScope: DrawScope, blobs: LavaBlobs, colors: List<Color>, alpha: Float) {
        val dstW = drawScope.size.width.roundToInt().coerceAtLeast(1)
        val dstH = drawScope.size.height.roundToInt().coerceAtLeast(1)
        val targetW = LAVA_BUFFER_WIDTH
        val targetH = ((targetW.toFloat() * dstH) / dstW.toFloat()).roundToInt().coerceIn(64, 192)

        if (bitmap == null || bufW != targetW || bufH != targetH) {
            bufW = targetW
            bufH = targetH
            pixels = IntArray(targetW * targetH)
            bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also {
                imageBitmap = it.asImageBitmap()
            }
        }

        val scaleX = targetW.toFloat() / drawScope.size.width.coerceAtLeast(1f)
        val scaleY = targetH.toFloat() / drawScope.size.height.coerceAtLeast(1f)
        for (i in 0 until BLOB_COUNT) {
            bx[i] = blobs.x[i] * scaleX
            by[i] = blobs.y[i] * scaleY
            val r = blobs.radius[i] * scaleX
            br2[i] = r * r
            val s = blobs.stretch[i].coerceAtLeast(0.01f)
            invStretchSq[i] = 1f / (s * s)
            val c = colors[LAVA_BLOBS[i].colorIndex]
            cr[i] = c.red
            cg[i] = c.green
            cb[i] = c.blue
        }

        renderLavaMetaballPixels(
            pixels = pixels,
            width = targetW,
            height = targetH,
            bx = bx,
            by = by,
            br2 = br2,
            invStretchSq = invStretchSq,
            cr = cr,
            cg = cg,
            cb = cb,
            alpha = alpha,
        )

        val bmp = bitmap ?: return
        val img = imageBitmap ?: return
        bmp.setPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        drawScope.drawImage(
            image = img,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(dstW, dstH),
            filterQuality = FilterQuality.High,
        )
    }
}

internal fun renderLavaMetaballPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    bx: FloatArray,
    by: FloatArray,
    br2: FloatArray,
    invStretchSq: FloatArray,
    cr: FloatArray,
    cg: FloatArray,
    cb: FloatArray,
    alpha: Float,
) {
    val count = bx.size
    var idx = 0
    for (y in 0 until height) {
        val py = y + 0.5f
        for (x in 0 until width) {
            val px = x + 0.5f
            var field = 0f
            var rSum = 0f
            var gSum = 0f
            var bSum = 0f
            for (i in 0 until count) {
                val dx = px - bx[i]
                val dy = py - by[i]
                val distSq = max(dx * dx + dy * dy * invStretchSq[i], 1f)
                val f = br2[i] / distSq
                field += f
                rSum += cr[i] * f
                gSum += cg[i] * f
                bSum += cb[i] * f
            }
            val invField = 1f / max(field, 0.0001f)
            val body = smoothstep(0.85f, 1.15f, field)
            val halo = smoothstep(0.3f, 0.9f, field) * 0.3f
            val a = (max(body, halo) * alpha).coerceIn(0f, 1f)
            if (a <= 0.002f) {
                pixels[idx++] = 0
            } else {
                val r = (rSum * invField).coerceIn(0f, 1f)
                val g = (gSum * invField).coerceIn(0f, 1f)
                val b = (bSum * invField).coerceIn(0f, 1f)
                val aInt = (a * 255f + 0.5f).toInt()
                val rInt = (r * 255f + 0.5f).toInt()
                val gInt = (g * 255f + 0.5f).toInt()
                val bInt = (b * 255f + 0.5f).toInt()
                pixels[idx++] = (aInt shl 24) or (rInt shl 16) or (gInt shl 8) or bInt
            }
        }
    }
}

private inline fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private class LavaBlob(
    val x: Float,
    val travel: Float,
    val radius: Float,
    val climbPeriod: Float,
    val swayPeriod: Float,
    val breathPeriod: Float,
    val phase: Float,
    val depth: Float,
    val colorIndex: Int
)

private val LAVA_BLOBS = listOf(
    LavaBlob(0.22f, 0.36f, 64f, 34000f, 13000f, 9000f, 0.0f, 0.8f, 0),
    LavaBlob(0.70f, 0.40f, 52f, 41000f, 15000f, 11000f, 2.1f, 0.6f, 2),
    LavaBlob(0.45f, 0.30f, 46f, 29000f, 11000f, 8000f, 4.0f, 0.5f, 1),
    LavaBlob(0.82f, 0.34f, 58f, 37000f, 17000f, 10000f, 1.2f, 0.7f, 0),
    LavaBlob(0.15f, 0.42f, 42f, 45000f, 12000f, 12000f, 3.3f, 0.4f, 2),
    LavaBlob(0.58f, 0.38f, 60f, 32000f, 14000f, 9500f, 5.1f, 0.65f, 1),
    LavaBlob(0.35f, 0.44f, 38f, 39000f, 16000f, 8500f, 0.7f, 0.45f, 0),
    LavaBlob(0.90f, 0.28f, 44f, 43000f, 10000f, 10500f, 2.8f, 0.55f, 1)
)