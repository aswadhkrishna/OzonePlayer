/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Clean Subwoofer Cone Thump + Pure Non-Rainbow Monochrome Aura Glitch AGSL shader (API 33+).
// ZERO RGB rainbow channels, ZERO shockwave circles, ZERO white ember sticks, ZERO muddy dimming.
// At rest (uSubThump == 0, uGlitchPower == 0), artwork is 100% bright, full-bleed CENTER_CROP HD.
private const val SONIC_SUBWOOFER_AURA_AGSL = """
uniform shader uImage;
uniform float2 uResolution;
uniform float2 uImageSize;
uniform float uHasImage;
uniform float uSubThump;
uniform float uGlitchPower;
uniform float uGlitchTick;
uniform float uOverdrive;
uniform float uTiltX;
uniform float uTiltY;
uniform float2 uShakePx;
uniform float uDimOverlay;

float hash11(float n) {
    return fract(sin(n * 127.1 + 311.7) * 43758.5453123);
}

half4 sampleCoverPx(float2 px) {
    if (uHasImage < 0.5) {
        return half4(0.06, 0.06, 0.07, 1.0);
    }
    float2 img = max(uImageSize, float2(1.0));
    return uImage.eval(clamp(px, float2(1.0), img - float2(1.0)));
}

float2 uvToCoverPx(float2 normUv) {
    float2 res = max(uResolution, float2(1.0));
    float2 img = max(uImageSize, float2(1.0));
    float viewAspect = res.x / res.y;
    float imgAspect = img.x / img.y;
    float2 scale = float2(1.0);
    if (viewAspect > imgAspect) {
        scale.y = imgAspect / max(viewAspect, 0.01);
    } else {
        scale.x = viewAspect / max(imgAspect, 0.01);
    }
    float2 centered = (normUv - float2(0.5)) * scale + float2(0.5);
    return clamp(centered, float2(0.002), float2(0.998)) * img;
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float2 p = uv - float2(0.5);
    float r2 = dot(p, p);

    // Physical subwoofer diaphragm excursion: stiff outward zoom + 3D center barrel bulge.
    float thump = max(uSubThump, 0.0) + uOverdrive * 0.45;
    p = p / max(1.0 + thump * 0.165, 0.5);
    p = p * (1.0 - thump * 0.22 * max(0.0, 0.36 - r2));

    float2 baseUv = p + float2(0.5) + float2(uTiltX * 0.032, uTiltY * 0.032) + (uShakePx / res);
    float2 mainPx = uvToCoverPx(baseUv);

    // Pure non-rainbow Aura horizontal slice-tear bands (clean sharp offsets, zero wavy noodles).
    float sliceShiftPx = 0.0;
    if (uGlitchPower > 0.06) {
        float bandCount = 8.0 + floor(hash11(uGlitchTick * 1.7) * 6.0);
        float bandIdx = floor(uv.y * bandCount);
        float rnd = hash11(bandIdx * 13.7 + uGlitchTick * 7.3);
        float threshold = mix(0.84, 0.52, uGlitchPower);
        if (rnd > threshold) {
            float signedDir = (hash11(bandIdx * 29.1 + uGlitchTick * 3.1) * 2.0 - 1.0);
            sliceShiftPx = signedDir * (uGlitchPower * uGlitchPower * 26.0);
        }
    }
    mainPx.x = clamp(mainPx.x + sliceShiftPx, 1.0, max(uImageSize.x - 1.0, 1.0));

    // Single authentic artwork sample — 100% original colors, ZERO RGB rainbow!
    float3 col = float3(sampleCoverPx(mainPx).rgb);

    // Monochrome white/silver Aura ghost echo on high-contrast edges during beats.
    if (uGlitchPower > 0.08) {
        float ghostShift = uGlitchPower * 16.0;
        half3 ghostA = sampleCoverPx(mainPx + float2(ghostShift, 0.0)).rgb;
        half3 ghostB = sampleCoverPx(mainPx - float2(ghostShift, 0.0)).rgb;
        float lumA = dot(float3(ghostA), float3(0.299, 0.587, 0.114));
        float lumB = dot(float3(ghostB), float3(0.299, 0.587, 0.114));
        float auraGhost = max(lumA, lumB);
        col += float3(smoothstep(0.42, 0.95, auraGhost)) * (uGlitchPower * 0.34);
    }

    // Subwoofer thump exposure & crisp dark-cinema contrast pop (bright HD at rest!).
    if (thump > 0.005) {
        col = col * (1.0 + thump * 0.26) + pow(max(col, float3(0.001)), float3(2.2)) * (thump * 0.22);
    }

    // Optional clean dark center scrim ONLY when rendered behind foreground Glitch Lyrics.
    if (uDimOverlay > 0.001) {
        col *= (1.0 - clamp(uDimOverlay, 0.0, 0.72));
    }

    return half4(half3(clamp(col, float3(0.0), float3(1.0))), 1.0);
}
"""

@Composable
internal fun SonicImpactView(
    state: SanctuarySharedState,
    artworkUrl: String?,
    accentColor: Color,
    frameTick: Float,
    topSafePadding: Dp,
    bottomSafePadding: Dp,
    isLockScreen: Boolean,
    onToggleUiChrome: () -> Unit,
    onTouchWake: () -> Unit,
    modifier: Modifier = Modifier,
    dimForLyricsOverlay: Float = 0f,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val shaderHolder = remember { createSonicImpactShader() }
    val tapSlopPx = with(density) { 12.dp.toPx() }
    // Keep unused signature params clean for call-site compatibility.
    val _unusedKeep = topSafePadding.value + bottomSafePadding.value + (if (isLockScreen) 0f else 0f) + accentColor.alpha

    // Load software-safe ARGB_8888 Bitmap (allowHardware = false) so BitmapShader works on all GPUs.
    var artworkBitmap by remember(artworkUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            artworkBitmap = null
            return@LaunchedEffect
        }
        val loaded =
            withContext(Dispatchers.IO) {
                try {
                    val request =
                        ImageRequest.Builder(context)
                            .data(artworkUrl)
                            .size(768)
                            .allowHardware(false)
                            .build()
                    val raw = context.imageLoader.execute(request).image?.toBitmap()
                    if (raw != null && raw.config != Bitmap.Config.ARGB_8888) {
                        raw.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        raw
                    }
                } catch (_: Throwable) {
                    null
                }
            }
        artworkBitmap = loaded
    }

    val bitmapShader =
        remember(artworkBitmap) {
            artworkBitmap?.let { bmp ->
                BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
        }
    val fallbackImageBitmap = remember(artworkBitmap) { artworkBitmap?.asImageBitmap() }
    val fallbackDummyShader =
        remember {
            val tiny = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            BitmapShader(tiny, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }

    val overdrive = if (state.isOverdrive) 1.0f else 0.0f
    val safeCone = if (state.conePos.isFinite()) state.conePos else 0f
    val safeImpact = if (state.liveImpact.isFinite()) state.liveImpact else 0f
    val subThump = maxOf(safeCone.coerceIn(-0.08f, 1.15f), safeImpact * 0.92f).coerceIn(-0.08f, 1.15f)
    val glitchPower = if (state.auraGlitchPower.isFinite()) state.auraGlitchPower.coerceIn(0f, 1.0f) else 0f

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(tapSlopPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downTime = SystemClock.elapsedRealtime()
                        var prevPos = down.position
                        state.isPressed = true
                        state.pointerX = down.position.x
                        state.pointerY = down.position.y
                        state.pressDownRealtimeMs = downTime
                        state.pressMovedPx = 0f
                        state.hapticFiredForPress = false
                        onTouchWake()

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) break
                                val dx = change.position.x - prevPos.x
                                val dy = change.position.y - prevPos.y
                                state.pointerX = change.position.x
                                state.pointerY = change.position.y
                                state.pressMovedPx += hypot(dx, dy)
                                val minDim = min(size.width, size.height).coerceAtLeast(1).toFloat()
                                state.targetTiltX = (state.targetTiltX + (dx / minDim) * 1.8f).coerceIn(-0.55f, 0.55f)
                                state.targetTiltY = (state.targetTiltY + (dy / minDim) * 1.8f).coerceIn(-0.55f, 0.55f)
                                state.lastDragRealtimeMs = SystemClock.elapsedRealtime()
                                prevPos = change.position
                            }
                        } finally {
                            val totalMs = SystemClock.elapsedRealtime() - downTime
                            val wasHolding = state.isHolding
                            state.isPressed = false
                            state.isHolding = false
                            state.isOverdrive = false
                            if (!wasHolding && state.pressMovedPx < with(density) { 14.dp.toPx() } && totalMs < 220L) {
                                onToggleUiChrome()
                            }
                        }
                    }
                },
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
            SonicSubwooferAuraAgslCanvas(
                shaderHolder = shaderHolder,
                imageShader = bitmapShader ?: fallbackDummyShader,
                hasImage = bitmapShader != null,
                imageWidth = artworkBitmap?.width?.toFloat() ?: 2f,
                imageHeight = artworkBitmap?.height?.toFloat() ?: 2f,
                state = state,
                subThump = subThump,
                glitchPower = glitchPower,
                overdrive = overdrive,
                dimOverlay = dimForLyricsOverlay + _unusedKeep * 0f,
                frameTick = frameTick,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // API < 33 fallback: spring subwoofer scale thump, micro-shake, horizontal slice redraws, white aura flash.
            Canvas(modifier = Modifier.fillMaxSize()) {
                val _tick = frameTick
                val w = size.width
                val h = size.height
                val thump = subThump.coerceAtLeast(0f) + overdrive * 0.45f
                val scale = 1.0f + thump * 0.165f + _tick * 0f
                val img = fallbackImageBitmap ?: return@Canvas

                val imgRatio = img.width.toFloat() / img.height.coerceAtLeast(1).toFloat()
                val viewRatio = w / h.coerceAtLeast(1f)
                val drawW: Int
                val drawH: Int
                if (viewRatio > imgRatio) {
                    drawW = w.toInt()
                    drawH = (w / imgRatio).toInt()
                } else {
                    drawH = h.toInt()
                    drawW = (h * imgRatio).toInt()
                }
                val ox = ((w - drawW) * 0.5f).toInt()
                val oy = ((h - drawH) * 0.5f).toInt()

                if (glitchPower > 0.16f) {
                    val strips = 4
                    val stripH = h / strips
                    val maxShift = glitchPower * glitchPower * with(density) { 18.dp.toPx() }
                    for (s in 0 until strips) {
                        val hVal = (((state.auraGlitchTick * 31 + s * 17) * 1103515245 + 12345) ushr 16 and 0x7FFF) / 32767f * 2f - 1f
                        val shiftX = if (abs(hVal) > 0.45f) hVal * maxShift else 0f
                        clipRect(left = 0f, top = s * stripH, right = w, bottom = (s + 1) * stripH) {
                            withTransform({
                                translate(left = state.shakeOffsetX + shiftX, top = state.shakeOffsetY)
                                scale(scaleX = scale, scaleY = scale, pivot = Offset(w * 0.5f, h * 0.5f))
                            }) {
                                drawImage(image = img, dstOffset = IntOffset(ox, oy), dstSize = IntSize(drawW, drawH))
                            }
                        }
                    }
                } else {
                    withTransform({
                        translate(left = state.shakeOffsetX, top = state.shakeOffsetY)
                        scale(scaleX = scale, scaleY = scale, pivot = Offset(w * 0.5f, h * 0.5f))
                    }) {
                        drawImage(image = img, dstOffset = IntOffset(ox, oy), dstSize = IntSize(drawW, drawH))
                    }
                }

                if (glitchPower > 0.12f) {
                    drawRect(color = Color.White.copy(alpha = (glitchPower * 0.14f).coerceIn(0f, 0.22f)))
                }
                if (dimForLyricsOverlay > 0.001f) {
                    drawRect(color = Color.Black.copy(alpha = dimForLyricsOverlay.coerceIn(0f, 0.72f)))
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SonicSubwooferAuraAgslCanvas(
    shaderHolder: Any,
    imageShader: BitmapShader,
    hasImage: Boolean,
    imageWidth: Float,
    imageHeight: Float,
    state: SanctuarySharedState,
    subThump: Float,
    glitchPower: Float,
    overdrive: Float,
    dimOverlay: Float,
    frameTick: Float,
    modifier: Modifier = Modifier,
) {
    val shader = shaderHolder as RuntimeShader
    val paint = remember(shader) { Paint() }
    Canvas(modifier = modifier) {
        val _tick = frameTick
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        shader.setInputShader("uImage", imageShader)
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uImageSize", imageWidth.coerceAtLeast(1f), imageHeight.coerceAtLeast(1f))
        shader.setFloatUniform("uHasImage", if (hasImage) 1f else 0f)
        shader.setFloatUniform("uSubThump", subThump + _tick * 0f)
        shader.setFloatUniform("uGlitchPower", glitchPower)
        shader.setFloatUniform("uGlitchTick", state.auraGlitchTick.toFloat())
        shader.setFloatUniform("uOverdrive", overdrive)
        shader.setFloatUniform("uTiltX", state.tiltX)
        shader.setFloatUniform("uTiltY", state.tiltY)
        shader.setFloatUniform("uShakePx", state.shakeOffsetX, state.shakeOffsetY)
        shader.setFloatUniform("uDimOverlay", dimOverlay)
        paint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

private fun createSonicImpactShader(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return try {
        createSonicImpactShaderApi33()
    } catch (_: Throwable) {
        null
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createSonicImpactShaderApi33(): RuntimeShader =
    RuntimeShader(SONIC_SUBWOOFER_AURA_AGSL)
