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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Sonic Impact v3 (Aura Edition) AGSL shader:
// Zero horizontal noodle wave; After Effects velocity-edit radial zoom blur, alternating
// Dutch-angle recoil, damped micro-shake, 2 expanding optical shockwave lens rings,
// edge-only cinema prism, hot specular bloom, and rare Sakuga B&W/speed-line impact frame.
private const val SONIC_IMPACT_V3_AGSL = """
uniform shader uImage;
uniform float2 uResolution;
uniform float2 uImageSize;
uniform float uHasImage;
uniform float uTime;
uniform float uSubBass;
uniform float uKickPunch;
uniform float uHighBurst;
uniform float uOverdrive;
uniform float uTiltX;
uniform float uTiltY;
uniform float uRecoilAngle;
uniform float2 uShakeOffset;
uniform float2 uWave0;
uniform float2 uWave1;
uniform float uImpactFrame;
uniform float uDimOverlay;
uniform float uSeed;
uniform float3 uAccent;

half4 sampleCover(float2 normUv) {
    if (uHasImage < 0.5) {
        float2 p = normUv - float2(0.5);
        float d = length(p);
        float ring = smoothstep(0.025, 0.0, abs(fract(d * 5.0 - uTime * 0.25) - 0.5));
        float lum = clamp(ring * 0.55 + smoothstep(0.75, 0.0, d) * 0.28, 0.0, 1.0);
        return half4(half3(mix(uAccent, float3(1.0), lum * 0.6) * lum), 1.0);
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
    float2 p = uv - float2(0.5);

    // Physical camera recoil: Z-zoom velocity slam + alternating Dutch-angle snap + damped micro-shake.
    float zoom = 1.0 + uKickPunch * 0.145 + uOverdrive * 0.085;
    float ca = cos(uRecoilAngle);
    float sa = sin(uRecoilAngle);
    float2 rotP = float2(p.x * ca - p.y * sa, p.x * sa + p.y * ca);
    float2 camP = rotP / max(zoom, 0.5);
    float2 shakeUv = uShakeOffset / res;
    float2 baseUv = camP + float2(0.5) + float2(uTiltX * 0.038, uTiltY * 0.038) + shakeUv;

    // Expanding optical shockwave lens rings (uWave0, uWave1 = float2(radius, strength)).
    float aspect = res.x / max(res.y, 1.0);
    float2 aspectP = float2(p.x * aspect, p.y);
    float distCenter = length(aspectP);
    float2 radialDir = distCenter > 0.001 ? (p / distCenter) : float2(0.0);

    float waveRefract = 0.0;
    float waveRim = 0.0;
    float d0 = abs(distCenter - uWave0.x);
    if (uWave0.y > 0.01 && d0 < 0.075) {
        float m0 = smoothstep(0.075, 0.0, d0);
        waveRefract += m0 * uWave0.y * 0.032;
        waveRim += smoothstep(0.018, 0.0, d0) * uWave0.y * 0.65;
    }
    float d1 = abs(distCenter - uWave1.x);
    if (uWave1.y > 0.01 && d1 < 0.075) {
        float m1 = smoothstep(0.075, 0.0, d1);
        waveRefract += m1 * uWave1.y * 0.032;
        waveRim += smoothstep(0.018, 0.0, d1) * uWave1.y * 0.65;
    }

    float2 refractedUv = baseUv - radialDir * waveRefract;

    // 6-tap optical radial zoom blur (After Effects velocity punch; 0 blur between beats).
    float blurAmt = uKickPunch * 0.052 + uOverdrive * 0.025;
    half3 accum = half3(0.0);
    accum += sampleCover(refractedUv).rgb * 0.28;
    accum += sampleCover(refractedUv - p * (blurAmt * 0.20)).rgb * 0.22;
    accum += sampleCover(refractedUv - p * (blurAmt * 0.40)).rgb * 0.17;
    accum += sampleCover(refractedUv - p * (blurAmt * 0.60)).rgb * 0.13;
    accum += sampleCover(refractedUv - p * (blurAmt * 0.80)).rgb * 0.11;
    accum += sampleCover(refractedUv - p * blurAmt).rgb * 0.09;

    // Edge-only cinema optical prism (keeps center faces/logos crisp).
    float edgeMask = smoothstep(0.16, 0.92, length(p * 1.45));
    float prismAmt = edgeMask * (0.003 + uKickPunch * 0.028 + uOverdrive * 0.014);
    float2 prismOffset = radialDir * prismAmt;
    half r = sampleCover(refractedUv + prismOffset).r;
    half b = sampleCover(refractedUv - prismOffset).b;
    float3 col = mix(float3(accum), float3(r, accum.g, b), clamp(edgeMask * (0.45 + uKickPunch * 0.55), 0.0, 1.0));

    // Hot specular film bloom on bright regions during kicks/snares.
    float luma = lumaOf(half3(col));
    float bloomMask = pow(max(0.0, luma - 0.56), 1.8);
    col += col * bloomMask * (uKickPunch * 1.35 + uHighBurst * 0.65);

    // Specular highlight rim along expanding shockwave lens ring front.
    col += mix(float3(1.0), uAccent, 0.28) * waveRim;

    // Optional center darkening scrim when rendered behind foreground Glitch Lyrics.
    if (uDimOverlay > 0.001) {
        float centerDim = mix(uDimOverlay * 0.65, uDimOverlay, smoothstep(0.95, 0.12, length(p * 1.35)));
        col *= (1.0 - centerDim);
    }

    // Rare Sakuga anime impact frame: inverted high-contrast ink + radial speed-lines!
    if (uImpactFrame > 0.02) {
        float inv = 1.0 - luma;
        float manga = smoothstep(0.28, 0.72, inv);
        float angle = atan(p.y, p.x);
        float spoke = sin(angle * 48.0 + uSeed * 3.1) * sin(angle * 19.0 - uSeed * 1.7);
        float speedMask = smoothstep(0.26, 0.78, length(p * 1.55));
        float speedLines = smoothstep(0.32, 0.88, spoke) * speedMask;
        float3 impactCol = float3(clamp(manga + speedLines * 0.85, 0.0, 1.0));
        col = mix(col, impactCol, clamp(uImpactFrame * 0.92, 0.0, 1.0));
    }

    // Deep OLED radial dark vignette melting outer edges cleanly into #000000.
    float vig = smoothstep(1.02, 0.24, length(p * float2(1.45, 1.32)));
    col *= mix(0.26, 1.0, vig);

    return half4(clamp(col, float3(0.0), float3(1.0)), 1.0);
}
"""

private class AuraEmber {
    var angle: Float = 0f
    var depth: Float = 0f
    var speed: Float = 0.2f
    var sizePx: Float = 2f
    var brightness: Float = 0.6f
    var useAccent: Boolean = false
}

private class AuraEmberPool {
    val embers = Array(28) { AuraEmber() }
    var lastClock: Float = -1f

    init {
        var seed = 0x41B92F3D
        fun nextRand(): Float {
            seed += 0x6D2B79F5
            var t = seed
            t = (t xor (t ushr 15)) * (t or 1)
            t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
            return ((t xor (t ushr 14)) ushr 0) / 4294967296f
        }
        for (i in embers.indices) {
            val e = embers[i]
            e.angle = nextRand() * (PI * 2.0).toFloat()
            e.depth = 0.08f + nextRand() * 0.92f
            e.speed = 0.14f + nextRand() * 0.26f
            e.sizePx = 1.2f + nextRand() * 2.1f
            e.brightness = 0.42f + nextRand() * 0.58f
            e.useAccent = i % 3 == 0
        }
    }

    fun step(clockSec: Float, kickPunch: Float, overdrive: Float) {
        val dt =
            if (lastClock < 0f || clockSec < lastClock) 0.016f
            else (clockSec - lastClock).coerceIn(0f, 0.05f)
        lastClock = clockSec
        val surge = 1.0f + kickPunch * 4.8f + overdrive * 3.2f
        for (i in embers.indices) {
            val e = embers[i]
            e.depth += e.speed * surge * dt
            if (e.depth > 1.05f) {
                e.depth = 0.06f + (e.depth - 1.05f) * 0.3f
            }
        }
    }
}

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
    val emberPool = remember { AuraEmberPool() }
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
            SonicImpactV3AgslCanvas(
                shaderHolder = shaderHolder,
                imageShader = bitmapShader ?: fallbackDummyShader,
                hasImage = bitmapShader != null,
                imageWidth = artworkBitmap?.width?.toFloat() ?: 2f,
                imageHeight = artworkBitmap?.height?.toFloat() ?: 2f,
                state = state,
                accentColor = accentColor,
                kickPunch = kickPunch,
                subBass = subBass,
                highBurst = highBurst,
                overdrive = overdrive,
                dimOverlay = dimForLyricsOverlay,
                frameTick = frameTick,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // API < 33 crisp Compose Canvas fallback with Dutch-angle recoil, shockwave & speed-lines.
            Canvas(modifier = Modifier.fillMaxSize()) {
                val _tick = frameTick
                val w = size.width
                val h = size.height
                val scale = 1.0f + kickPunch * 0.14f + overdrive * 0.08f + _tick * 0f
                val img = fallbackImageBitmap
                withTransform({
                    translate(left = state.shakeOffsetX, top = state.shakeOffsetY)
                    scale(scaleX = scale, scaleY = scale, pivot = Offset(w * 0.5f, h * 0.5f))
                    rotate(degrees = state.recoilAngle * 57.29578f, pivot = Offset(w * 0.5f, h * 0.5f))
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
                        drawImage(image = img, dstOffset = IntOffset(ox, oy), dstSize = IntSize(drawW, drawH))
                    }
                }
                if (dimForLyricsOverlay > 0.001f) {
                    drawRect(color = Color.Black.copy(alpha = dimForLyricsOverlay.coerceIn(0f, 0.72f)))
                }
                for (i in 0..1) {
                    val s = state.shockStrength[i]
                    if (s > 0.02f) {
                        drawCircle(
                            color = accentColor.copy(alpha = (s * 0.45f).coerceIn(0f, 0.5f)),
                            radius = state.shockRadius[i] * min(w, h) * 0.5f,
                            center = Offset(w * 0.5f, h * 0.5f),
                            style = Stroke(width = with(density) { 2.dp.toPx() }),
                        )
                    }
                }
                if (state.impactFrame > 0.05f) {
                    drawRect(color = Color.White.copy(alpha = (state.impactFrame * 0.35f).coerceIn(0f, 0.45f)))
                }
            }
        }

        // 3D warp-speed embers overlay (pre-allocated 28-slot pool, zero per-frame allocations).
        Canvas(modifier = Modifier.fillMaxSize()) {
            val _tick = frameTick
            emberPool.step(state.clockSeconds + _tick * 0f, kickPunch, overdrive)
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val maxR = hypot(cx, cy) * 1.05f
            val streakFactor = kickPunch * 28f * density.density + overdrive * 18f * density.density

            for (i in emberPool.embers.indices) {
                val e = emberPool.embers[i]
                val r = e.depth * e.depth * maxR
                val cosA = cos(e.angle)
                val sinA = sin(e.angle)
                val px = cx + cosA * r
                val py = cy + sinA * r
                val alpha = (e.brightness * e.depth * (0.42f + kickPunch * 0.55f)).coerceIn(0f, 0.92f)
                val col = (if (e.useAccent) accentColor else Color.White).copy(alpha = alpha)
                val radPx = (e.sizePx * (0.45f + e.depth * 0.95f) * density.density).coerceAtLeast(1f)
                if (streakFactor > 3.5f) {
                    val tailLen = streakFactor * e.depth
                    drawLine(
                        color = col,
                        start = Offset(px - cosA * tailLen, py - sinA * tailLen),
                        end = Offset(px, py),
                        strokeWidth = radPx * 0.95f,
                        cap = StrokeCap.Round,
                    )
                } else {
                    drawCircle(color = col, radius = radPx, center = Offset(px, py))
                }
            }
        }

        // Whisper-minimal Swiss corner registration crosshairs & bottom sub-bass kick hairline.
        if (dimForLyricsOverlay < 0.05f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val topPx = with(density) { topSafePadding.toPx() }.coerceAtMost(size.height * 0.4f)
                val botPx = (size.height - with(density) { bottomSafePadding.toPx() }).coerceAtLeast(size.height * 0.6f)
                val marginX = with(density) { 18.dp.toPx() }
                val crossLen = with(density) { 7.dp.toPx() }
                val strokePx = with(density) { 1.dp.toPx() }
                val crossColor = Color.White.copy(alpha = 0.28f + kickPunch * 0.20f)

                val c0x = marginX
                val c1x = size.width - marginX
                val c0y = topPx + with(density) { 10.dp.toPx() }
                val c1y = botPx - with(density) { 10.dp.toPx() }
                drawLine(crossColor, Offset(c0x - crossLen * 0.5f, c0y), Offset(c0x + crossLen * 0.5f, c0y), strokePx)
                drawLine(crossColor, Offset(c0x, c0y - crossLen * 0.5f), Offset(c0x, c0y + crossLen * 0.5f), strokePx)
                drawLine(crossColor, Offset(c1x - crossLen * 0.5f, c0y), Offset(c1x + crossLen * 0.5f, c0y), strokePx)
                drawLine(crossColor, Offset(c1x, c0y - crossLen * 0.5f), Offset(c1x, c0y + crossLen * 0.5f), strokePx)
                drawLine(crossColor, Offset(c0x - crossLen * 0.5f, c1y), Offset(c0x + crossLen * 0.5f, c1y), strokePx)
                drawLine(crossColor, Offset(c0x, c1y - crossLen * 0.5f), Offset(c0x, c1y + crossLen * 0.5f), strokePx)
                drawLine(crossColor, Offset(c1x - crossLen * 0.5f, c1y), Offset(c1x + crossLen * 0.5f, c1y), strokePx)
                drawLine(crossColor, Offset(c1x, c1y - crossLen * 0.5f), Offset(c1x, c1y + crossLen * 0.5f), strokePx)

                if (!isLockScreen || kickPunch > 0.05f) {
                    val maxW = with(density) { 96.dp.toPx() }
                    val barW = (maxW * (0.22f + 0.78f * (subBass * 0.6f + kickPunch * 0.55f))).coerceIn(12f, maxW)
                    val barH = with(density) { 1.5.dp.toPx() }
                    drawLine(
                        color = Color.White.copy(alpha = 0.58f + kickPunch * 0.34f),
                        start = Offset((size.width - barW) * 0.5f, c1y),
                        end = Offset((size.width + barW) * 0.5f, c1y),
                        strokeWidth = barH,
                    )
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SonicImpactV3AgslCanvas(
    shaderHolder: Any,
    imageShader: BitmapShader,
    hasImage: Boolean,
    imageWidth: Float,
    imageHeight: Float,
    state: SanctuarySharedState,
    accentColor: Color,
    kickPunch: Float,
    subBass: Float,
    highBurst: Float,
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
        shader.setFloatUniform("uTime", state.clockSeconds + _tick * 0f)
        shader.setFloatUniform("uSubBass", subBass)
        shader.setFloatUniform("uKickPunch", kickPunch)
        shader.setFloatUniform("uHighBurst", highBurst)
        shader.setFloatUniform("uOverdrive", overdrive)
        shader.setFloatUniform("uTiltX", state.tiltX)
        shader.setFloatUniform("uTiltY", state.tiltY)
        shader.setFloatUniform("uRecoilAngle", state.recoilAngle)
        shader.setFloatUniform("uShakeOffset", state.shakeOffsetX, state.shakeOffsetY)
        shader.setFloatUniform("uWave0", state.shockRadius[0], state.shockStrength[0])
        shader.setFloatUniform("uWave1", state.shockRadius[1], state.shockStrength[1])
        shader.setFloatUniform("uImpactFrame", state.impactFrame)
        shader.setFloatUniform("uDimOverlay", dimOverlay)
        shader.setFloatUniform("uSeed", state.lastKickCounter.toFloat() * 1.37f + state.lastHighCounter.toFloat() * 0.7f)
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
    RuntimeShader(SONIC_IMPACT_V3_AGSL)
