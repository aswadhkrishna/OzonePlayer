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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import kotlin.math.hypot
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Proven Canvas + BitmapShader + RuntimeShader TouchDesigner "Sound-to-Image" v2 AGSL shader.
// Zero RenderEffect over AsyncImage — always crisp and live at 60–120fps on API 33+ GPUs.
private const val SONIC_IMPACT_V2_AGSL = """
uniform shader uImage;
uniform float2 uResolution;
uniform float2 uImageSize;
uniform float uHasImage;
uniform float uTime;
uniform float uSubBass;
uniform float uMelody;
uniform float uKickPunch;
uniform float uHighBurst;
uniform float uOverdrive;
uniform float uTiltX;
uniform float uTiltY;
uniform float uSeed;
uniform float3 uAccent;

half4 sampleCover(float2 normUv) {
    if (uHasImage < 0.5) {
        // Crisp procedural monolith grid fallback while loading or missing album art.
        float gx = smoothstep(0.06, 0.0, abs(fract(normUv.x * 8.0) - 0.5));
        float gy = smoothstep(0.06, 0.0, abs(fract(normUv.y * 12.0) - 0.5));
        float wave = 0.5 + 0.5 * sin(normUv.y * 14.0 - uTime * 2.4 + normUv.x * 6.0);
        float lum = clamp(max(gx, gy) * 0.72 + wave * 0.28, 0.0, 1.0);
        return half4(half3(mix(uAccent, float3(1.0), lum * 0.65) * lum), 1.0);
    }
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
    float2 px = clamp(centered, float2(0.002), float2(0.998)) * img;
    return uImage.eval(px);
}

float lumaOf(half3 c) {
    return dot(float3(c), float3(0.299, 0.587, 0.114));
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;

    // Aspect-fill Z-Zoom kick slam + subtle beat-reactive tilt/sway.
    float zoom = 1.0 + uKickPunch * 0.14 + uSubBass * 0.04 + uOverdrive * 0.08;
    float2 centeredUv = (uv - float2(0.5)) / max(zoom, 0.5) + float2(0.5) + float2(uTiltX * 0.04, uTiltY * 0.04);

    // Base sample for luminance height-map.
    half4 src = sampleCover(centeredUv);
    float luma = lumaOf(src.rgb);

    // Horizontal glitch-slice bands on genuine high-transient snares / vocal chops.
    float sliceId = floor(uv.y * 20.0);
    float sliceHash = sin(sliceId * 43.7 + uSeed);
    float slicePx = (abs(sliceHash) > 0.72 ? sign(sliceHash) * 42.0 : 0.0) * max(uHighBurst, uKickPunch * 0.30);

    // Dead-calm stillness between beats (0px idle jitter!); explosive relief ONLY on real kicks!
    float dispY = -(luma - 0.35) * (uKickPunch * 64.0 + uOverdrive * 36.0);
    float waveX = sin(uv.y * 42.0 - uTime * 7.0) * (uKickPunch * 36.0 + uOverdrive * 14.0);
    float2 dispOffsetUv = float2((slicePx + waveX) / res.x, dispY / res.y);
    float2 dispUv = centeredUv + dispOffsetUv;

    // Beat-locked RGB chromatic prism split (zero jitter when silent).
    float splitPx = uKickPunch * 28.0 + uSubBass * 4.5 + uOverdrive * 14.0;
    float2 splitDir = normalize(float2(1.0, 0.18) + float2(uTiltX, uTiltY) * 1.4 + float2(0.0001));
    float2 splitUv = splitDir * (splitPx / res);
    half r = sampleCover(dispUv + splitUv).r;
    half g = sampleCover(dispUv).g;
    half b = sampleCover(dispUv - splitUv).b;
    half3 col = half3(r, g, b);

    // Fast 4-tap Sobel luminance edge trace.
    float2 stepUv = float2(2.5 / res.x, 2.5 / res.y);
    float lR = lumaOf(sampleCover(dispUv + float2(stepUv.x, 0.0)).rgb);
    float lL = lumaOf(sampleCover(dispUv - float2(stepUv.x, 0.0)).rgb);
    float lU = lumaOf(sampleCover(dispUv - float2(0.0, stepUv.y)).rgb);
    float lD = lumaOf(sampleCover(dispUv + float2(0.0, stepUv.y)).rgb);
    float edge = clamp((abs(lR - lL) + abs(lU - lD)) * 2.8, 0.0, 1.0);

    // Crush deep shadows cleanly toward true #000000 OLED void so contours POP!
    float3 crushed = smoothstep(float3(0.06), float3(0.92), float3(col));

    // Crisp horizontal topographic scanlines modulated softly by luma & subBass.
    float scan = 0.5 + 0.5 * sin(fragCoord.y * 0.62);
    float scanAlpha = (0.08 + 0.16 * uSubBass + 0.12 * uKickPunch) * (0.35 + 0.65 * luma);
    crushed *= (1.0 - scan * scanAlpha);

    // Subtle continuous bass breath on glowing contour lines + sharp flash on real kicks/snares!
    float bassBreath = pow(clamp(uSubBass, 0.0, 1.0), 2.2) * 0.22;
    float edgeGlow = clamp(0.14 + bassBreath + uKickPunch * 0.90 + uHighBurst * 0.95 + uOverdrive * 0.45, 0.0, 1.45);
    float3 edgeColor = mix(float3(1.0), uAccent, 0.38);
    crushed += edgeColor * (edge * edgeGlow);

    // Dark radial OLED vignette melting edges cleanly into #000000.
    float rad = length((uv - float2(0.5)) * float2(1.05, 0.95));
    float vig = smoothstep(0.95, 0.25, rad);
    crushed *= mix(0.22, 1.0, vig);

    return half4(clamp(crushed, float3(0.0), float3(1.0)), 1.0);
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
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val shaderHolder = remember { createSonicImpactShader() }
    val tapSlopPx = with(density) { 12.dp.toPx() }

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
    val kickPunch = state.liveImpact.coerceIn(0f, 1.2f)
    val subBass = state.smoothSubBass.coerceIn(0f, 1.0f)
    val melody = state.smoothMelody.coerceIn(0f, 1.0f)
    val highBurst = state.liveChops.coerceIn(0f, 1.2f)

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
                                state.targetTiltX = (state.targetTiltX + (dx / minDim) * 1.8f).coerceIn(-0.6f, 0.6f)
                                state.targetTiltY = (state.targetTiltY + (dy / minDim) * 1.8f).coerceIn(-0.6f, 0.6f)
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
            SonicImpactV2AgslCanvas(
                shaderHolder = shaderHolder,
                imageShader = bitmapShader ?: fallbackDummyShader,
                hasImage = bitmapShader != null,
                imageWidth = artworkBitmap?.width?.toFloat() ?: 2f,
                imageHeight = artworkBitmap?.height?.toFloat() ?: 2f,
                state = state,
                accentColor = accentColor,
                kickPunch = kickPunch,
                subBass = subBass,
                melody = melody,
                highBurst = highBurst,
                overdrive = overdrive,
                frameTick = frameTick,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // API < 33 crisp Compose Canvas fallback with live Z-punch, tilt, R/B split & scanlines.
            val altSign = if ((state.lastKickCounter % 2L) == 0L) 1f else -1f
            Canvas(modifier = Modifier.fillMaxSize()) {
                val _tick = frameTick
                val w = size.width
                val h = size.height
                val scale = 1.0f + kickPunch * 0.12f + subBass * 0.03f + overdrive * 0.07f + _tick * 0f
                val img = fallbackImageBitmap
                withTransform({
                    scale(scaleX = scale, scaleY = scale, pivot = Offset(w * 0.5f, h * 0.5f))
                    rotate(degrees = altSign * 2.0f * kickPunch, pivot = Offset(w * 0.5f, h * 0.5f))
                }) {
                    if (img != null) {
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
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(ox, oy),
                            dstSize = IntSize(drawW, drawH),
                        )
                    }
                }
                if (kickPunch > 0.04f || highBurst > 0.06f) {
                    drawRect(
                        brush =
                            Brush.radialGradient(
                                0.0f to Color.Transparent,
                                0.68f to accentColor.copy(alpha = (kickPunch * 0.24f).coerceIn(0f, 0.34f)),
                                1.0f to Color.White.copy(alpha = (highBurst * 0.26f).coerceIn(0f, 0.34f)),
                            ),
                    )
                }
            }
        }

        // Whisper-minimal Swiss corner registration crosshairs & bottom sub-bass kick hairline.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topPx = with(density) { topSafePadding.toPx() }.coerceAtMost(size.height * 0.4f)
            val botPx = (size.height - with(density) { bottomSafePadding.toPx() }).coerceAtLeast(size.height * 0.6f)
            val marginX = with(density) { 18.dp.toPx() }
            val crossLen = with(density) { 7.dp.toPx() }
            val strokePx = with(density) { 1.dp.toPx() }
            val crossColor = Color.White.copy(alpha = 0.28f + kickPunch * 0.20f)

            val corners =
                arrayOf(
                    Offset(marginX, topPx + with(density) { 10.dp.toPx() }),
                    Offset(size.width - marginX, topPx + with(density) { 10.dp.toPx() }),
                    Offset(marginX, botPx - with(density) { 10.dp.toPx() }),
                    Offset(size.width - marginX, botPx - with(density) { 10.dp.toPx() }),
                )
            for (c in corners) {
                drawLine(crossColor, Offset(c.x - crossLen * 0.5f, c.y), Offset(c.x + crossLen * 0.5f, c.y), strokePx)
                drawLine(crossColor, Offset(c.x, c.y - crossLen * 0.5f), Offset(c.x, c.y + crossLen * 0.5f), strokePx)
            }

            if (!isLockScreen || kickPunch > 0.05f) {
                val maxW = with(density) { 96.dp.toPx() }
                val barW = (maxW * (0.22f + 0.78f * (subBass * 0.6f + kickPunch * 0.55f))).coerceIn(12f, maxW)
                val barH = with(density) { 1.5.dp.toPx() }
                val y = botPx - with(density) { 10.dp.toPx() }
                drawLine(
                    color = Color.White.copy(alpha = 0.58f + kickPunch * 0.34f),
                    start = Offset((size.width - barW) * 0.5f, y),
                    end = Offset((size.width + barW) * 0.5f, y),
                    strokeWidth = barH,
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SonicImpactV2AgslCanvas(
    shaderHolder: Any,
    imageShader: BitmapShader,
    hasImage: Boolean,
    imageWidth: Float,
    imageHeight: Float,
    state: SanctuarySharedState,
    accentColor: Color,
    kickPunch: Float,
    subBass: Float,
    melody: Float,
    highBurst: Float,
    overdrive: Float,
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
        shader.setFloatUniform("uTime", state.clockSeconds + _tick * 0f)
        shader.setFloatUniform("uSubBass", subBass)
        shader.setFloatUniform("uMelody", melody)
        shader.setFloatUniform("uKickPunch", kickPunch)
        shader.setFloatUniform("uHighBurst", highBurst)
        shader.setFloatUniform("uOverdrive", overdrive)
        shader.setFloatUniform("uTiltX", state.tiltX)
        shader.setFloatUniform("uTiltY", state.tiltY)
        shader.setFloatUniform("uSeed", state.lastHighCounter.toFloat() * 1.37f + state.fallbackBeatCount.toFloat() * 0.7f)
        shader.setFloatUniform("uAccent", accentColor.red, accentColor.green, accentColor.blue)
        paint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

private fun createSonicImpactShader(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return createSonicImpactShaderApi33()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createSonicImpactShaderApi33(): RuntimeShader =
    RuntimeShader(SONIC_IMPACT_V2_AGSL)
