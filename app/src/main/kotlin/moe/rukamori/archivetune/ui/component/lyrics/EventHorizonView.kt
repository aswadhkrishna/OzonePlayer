/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.Paint
import android.graphics.RuntimeShader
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

// Strictly valid Android AGSL (API 33+): Interstellar Gargantua gravitational-lensing black hole,
// relativistic bent accretion disk, Doppler boost, 2-layer lensed starfield with hi-hat glints,
// 3 expanding kick shockwave refraction rings, and warp-dive star streaks on pure #000000 OLED.
private const val EVENT_HORIZON_AGSL = """
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uTime;
uniform float uMelody;
uniform float uPitch;
uniform float uKickPunch;
uniform float uHighBurst;
uniform float uTiltX;
uniform float uTiltY;
uniform float uDive;
uniform float2 uWave0;
uniform float2 uWave1;
uniform float2 uWave2;
uniform float3 uDiskWarm;
uniform float3 uDiskCore;
uniform float3 uDiskEdge;

float hash21(float2 p) {
    p = fract(p * float2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float plasmaNoise(float2 p) {
    float n = sin(p.x * 3.2 + cos(p.y * 5.4 + uTime * 0.65) * 1.4);
    n += 0.5 * cos(p.x * 7.8 - p.y * 4.2 - uTime * 1.15);
    return 0.5 + 0.5 * clamp(n * 0.66, -1.0, 1.0);
}

float3 starLayer(float2 uv, float scale, float highBurst, float timeOffset) {
    float2 gv = fract(uv * scale) - 0.5;
    float2 id = floor(uv * scale);
    float rnd = hash21(id);
    if (rnd < 0.86) return float3(0.0);

    float2 offset = float2(hash21(id + 1.7) - 0.5, hash21(id + 5.3) - 0.5) * 0.65;
    float2 sp = gv - offset;
    float d = length(sp);
    float size = 0.025 + 0.045 * fract(rnd * 37.1);
    float star = smoothstep(size, size * 0.18, d);

    float glint = 0.0;
    if (rnd > 0.965) {
        float cross = smoothstep(0.014, 0.0, abs(sp.x)) * smoothstep(0.24, 0.0, abs(sp.y))
                    + smoothstep(0.014, 0.0, abs(sp.y)) * smoothstep(0.24, 0.0, abs(sp.x));
        float twinkle = 0.55 + 0.45 * sin(uTime * 3.4 + rnd * 40.0 + timeOffset);
        glint = cross * (0.28 + 0.85 * highBurst) * twinkle;
    }

    float3 tint = mix(float3(0.84, 0.91, 1.0), float3(1.0, 0.91, 0.78), fract(rnd * 19.7));
    return tint * (star * (0.45 + 0.55 * fract(rnd * 11.3)) + glint * 0.7);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float minDim = max(min(res.x, res.y), 1.0);
    float zoom = 1.0 + uDive * 0.32;
    float2 p = (fragCoord - uCenter) / (minDim * 0.5 * zoom);
    float r = max(length(p), 0.001);
    float rHorizon = 0.38;

    // 3 concurrent expanding kick shockwave refraction rings.
    float waveDisp = 0.0;
    float waveGlow = 0.0;
    float2 w0 = uWave0;
    float2 w1 = uWave1;
    float2 w2 = uWave2;
    if (w0.y > 0.005) {
        float band0 = smoothstep(0.075, 0.0, abs(r - w0.x));
        waveDisp += band0 * w0.y * 0.045;
        waveGlow += band0 * w0.y * 0.32;
    }
    if (w1.y > 0.005) {
        float band1 = smoothstep(0.075, 0.0, abs(r - w1.x));
        waveDisp += band1 * w1.y * 0.045;
        waveGlow += band1 * w1.y * 0.32;
    }
    if (w2.y > 0.005) {
        float band2 = smoothstep(0.075, 0.0, abs(r - w2.x));
        waveDisp += band2 * w2.y * 0.045;
        waveGlow += band2 * w2.y * 0.32;
    }

    float2 dir = p / r;
    // Gravitational starfield deflection (Einstein-ring bending near Event Horizon).
    float deflect = (rHorizon * rHorizon) / max(r, rHorizon * 0.92);
    float2 lensedUv = p + dir * (deflect * 0.48 + waveDisp) + float2(uTiltX * 0.32, uTiltY * 0.32);

    // Subtle warp-dive radial stretch when holding into the horizon.
    float2 starUv = lensedUv;
    if (uDive > 0.02) {
        starUv = p * (1.0 - uDive * 0.16) + dir * (deflect * 0.55);
    }

    float3 col = float3(0.0);
    if (r > rHorizon * 0.98) {
        col += starLayer(starUv + float2(0.01 * uTime, 0.0), 8.5, uHighBurst, 0.0);
        col += starLayer(starUv * 1.45 - float2(0.0, 0.006 * uTime), 13.0, uHighBurst, 2.3) * 0.65;
    }

    // Tilted 3D equatorial accretion disk + upper/lower gravitational-lensed Gargantua arcs.
    float tiltAngle = uTiltX * 0.36;
    float cs = cos(tiltAngle);
    float sn = sin(tiltAngle);
    float2 pr = float2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);
    float tiltSquash = clamp(0.16 + uTiltY * 0.14, 0.08, 0.38);

    float2 diskCoord = float2(pr.x, pr.y / max(tiltSquash, 0.06));
    float dDisk = length(diskCoord);
    float diskAngle = atan(diskCoord.y, diskCoord.x);
    float diskBand = smoothstep(rHorizon * 0.95, rHorizon * 1.25, dDisk) *
                     smoothstep(2.05, rHorizon * 1.38, dDisk);
    float diskStream = plasmaNoise(float2(diskAngle * 1.6 + uTime * 0.32, dDisk * 4.5));
    // Subtle relativistic Doppler brightening on approaching left side.
    float doppler = clamp(0.76 - 0.34 * (pr.x / max(dDisk, 0.2)), 0.42, 1.28);
    float frontDisk = diskBand * (0.45 + 0.55 * diskStream) * doppler * (0.72 + 0.55 * uMelody + 0.22 * uKickPunch);

    // Lensed upper & lower halo arcs wrapping smoothly over & under the black shadow sphere.
    float haloR = length(float2(pr.x * 0.96, pr.y * (1.02 - 0.12 * uPitch)));
    float haloArc = smoothstep(rHorizon * 0.97, rHorizon * 1.12, haloR) *
                    smoothstep(rHorizon * 2.25, rHorizon * 1.22, haloR);
    float haloAngle = atan(pr.y, pr.x);
    float haloStream = plasmaNoise(float2(haloAngle * 1.2 - uTime * 0.24, haloR * 6.0));
    float verticalMask = smoothstep(0.08, 0.65, abs(pr.y / max(haloR, 0.05)));
    float haloGlow = haloArc * verticalMask * (0.42 + 0.58 * haloStream) * (0.68 + 0.62 * uMelody + 0.25 * uPitch);

    // Razor-sharp photon ring right around r = rHorizon * 1.04.
    float photonRing = exp(-pow((r - rHorizon * 1.04) / 0.036, 2.0)) *
                       (0.78 + 0.65 * uMelody + 0.42 * uPitch + 0.25 * uKickPunch);

    // Pure black Event Horizon occlusion behind front equatorial disk!
    float horizonOcclusion = smoothstep(rHorizon * 0.96, rHorizon * 1.03, r);
    float frontMask = smoothstep(-0.08, 0.10, pr.y);
    float diskFront = frontDisk * mix(horizonOcclusion, 1.0, frontMask);

    float3 plasma = mix(uDiskEdge, uDiskWarm, smoothstep(0.15, 0.68, diskStream + haloGlow * 0.45));
    plasma = mix(plasma, uDiskCore, smoothstep(0.55, 1.0, photonRing + diskFront * 0.55));

    col = col * horizonOcclusion;
    col += plasma * (diskFront * 0.92 + haloGlow * 0.62);
    col += uDiskCore * (photonRing * 1.08);
    col += mix(uDiskWarm, uDiskCore, 0.65) * waveGlow;

    // Preserve pure pitch-black center inside r < rHorizon * 0.94 unless crossed by front disk.
    float pureHole = smoothstep(rHorizon * 0.90, rHorizon * 0.98, r);
    col = mix(col * frontDisk * 0.85, col, pureHole);

    // Subtle micro-dither against 8-bit OLED banding.
    float dither = (hash21(fragCoord) - 0.5) * (1.0 / 255.0);
    col = clamp(col + float3(dither), float3(0.0), float3(1.0));
    return half4(col, 1.0);
}
"""

internal data class EventHorizonPalette(
    val core: Color,
    val warm: Color,
    val edge: Color,
)

internal fun deriveEventHorizonPalette(accent: Color?): EventHorizonPalette {
    if (accent == null || accent.alpha <= 0.05f) {
        // Default Gargantua gold spectrum.
        return EventHorizonPalette(
            core = Color(0xFFFFF7E6),
            warm = Color(0xFFF5B971),
            edge = Color(0xFF8C5324),
        )
    }
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    if (hsv[1] < 0.14f) {
        // Cool Ice-Silver / Sapphire (Solace style).
        return EventHorizonPalette(
            core = Color(0xFFF0F7FF),
            warm = Color(0xFFBFDDF5),
            edge = Color(0xFF4A7BA8),
        )
    }
    val hue = hsv[0]
    return when {
        hue in 18f..65f -> EventHorizonPalette(
            core = Color(0xFFFFF7E6),
            warm = Color(0xFFF5B971),
            edge = Color(0xFF9A5C28),
        )
        hue in 160f..265f -> EventHorizonPalette(
            core = Color(0xFFF0F7FF),
            warm = Color(0xFFBFDDF5),
            edge = Color(0xFF4A7BA8),
        )
        else -> {
            val gradedWarm = lerp(accent, Color(0xFFF5C69A), 0.38f)
            val gradedCore = lerp(gradedWarm, Color(0xFFFFF8EE), 0.72f)
            val gradedEdge = lerp(accent, Color(0xFF2B1C14), 0.45f)
            EventHorizonPalette(core = gradedCore, warm = gradedWarm, edge = gradedEdge)
        }
    }
}

@Composable
internal fun EventHorizonView(
    state: SanctuarySharedState,
    palette: EventHorizonPalette,
    frameTick: Float,
    safeCenterYFraction: Float,
    onToggleUiChrome: () -> Unit,
    onTouchWake: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val shaderHolder = remember { createEventHorizonShader() }
    val tapSlopPx = with(density) { 12.dp.toPx() }
    val fallbackStars = remember { buildFallbackStarList(count = 130) }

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
                                state.targetTiltX = (state.targetTiltX + (dx / minDim) * 1.4f).coerceIn(-0.45f, 0.45f)
                                state.targetTiltY = (state.targetTiltY + (dy / minDim) * 1.4f).coerceIn(-0.45f, 0.45f)
                                state.lastDragRealtimeMs = SystemClock.elapsedRealtime()
                                prevPos = change.position
                            }
                        } finally {
                            val totalMs = SystemClock.elapsedRealtime() - downTime
                            val wasHolding = state.isHolding
                            state.isPressed = false
                            state.isHolding = false
                            if (!wasHolding && state.pressMovedPx < with(density) { 14.dp.toPx() } && totalMs < 220L) {
                                onToggleUiChrome()
                            }
                        }
                    }
                },
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
            EventHorizonAgslCanvas(
                shaderHolder = shaderHolder,
                state = state,
                palette = palette,
                frameTick = frameTick,
                safeCenterYFraction = safeCenterYFraction,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            EventHorizonFallbackCanvas(
                state = state,
                palette = palette,
                stars = fallbackStars,
                frameTick = frameTick,
                safeCenterYFraction = safeCenterYFraction,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun EventHorizonAgslCanvas(
    shaderHolder: Any,
    state: SanctuarySharedState,
    palette: EventHorizonPalette,
    frameTick: Float,
    safeCenterYFraction: Float,
    modifier: Modifier = Modifier,
) {
    val shader = shaderHolder as RuntimeShader
    val paint = remember(shader) { Paint() }
    Canvas(modifier = modifier) {
        val _tick = frameTick // subscribe to monotonic animation frames
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val cx = size.width * 0.5f
        val cy = size.height * safeCenterYFraction

        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uCenter", cx, cy)
        shader.setFloatUniform("uTime", state.clockSeconds + _tick * 0f)
        shader.setFloatUniform("uMelody", state.smoothMelody)
        shader.setFloatUniform("uPitch", state.smoothPitch)
        shader.setFloatUniform("uKickPunch", state.kickPunch)
        shader.setFloatUniform("uHighBurst", state.highBurst)
        shader.setFloatUniform("uTiltX", state.tiltX)
        shader.setFloatUniform("uTiltY", state.tiltY)
        shader.setFloatUniform("uDive", state.diveAmount)
        shader.setFloatUniform("uWave0", state.waveRadius[0], state.waveAlpha[0])
        shader.setFloatUniform("uWave1", state.waveRadius[1], state.waveAlpha[1])
        shader.setFloatUniform("uWave2", state.waveRadius[2], state.waveAlpha[2])
        shader.setFloatUniform("uDiskWarm", palette.warm.red, palette.warm.green, palette.warm.blue)
        shader.setFloatUniform("uDiskCore", palette.core.red, palette.core.green, palette.core.blue)
        shader.setFloatUniform("uDiskEdge", palette.edge.red, palette.edge.green, palette.edge.blue)

        paint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

private data class FallbackStar(
    val xNorm: Float,
    val yNorm: Float,
    val radiusDp: Float,
    val phase: Float,
)

private fun buildFallbackStarList(count: Int): List<FallbackStar> {
    var seed = 0x5EED1987
    fun next(): Float {
        seed += 0x6D2B79F5
        var t = seed
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
        val out = (t xor (t ushr 14)).toLong() and 0xFFFFFFFFL
        return out.toFloat() / 4294967296f
    }
    return List(count) {
        FallbackStar(
            xNorm = next(),
            yNorm = next(),
            radiusDp = 0.6f + next() * 1.1f,
            phase = next() * (PI.toFloat() * 2f),
        )
    }
}

@Composable
private fun EventHorizonFallbackCanvas(
    state: SanctuarySharedState,
    palette: EventHorizonPalette,
    stars: List<FallbackStar>,
    frameTick: Float,
    safeCenterYFraction: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    Canvas(modifier = modifier) {
        val _tick = frameTick
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * safeCenterYFraction
        val minDim = min(w, h)
        val zoom = 1f + state.diveAmount * 0.25f
        val rHole = minDim * 0.19f * zoom

        // 130 crisp twinkling stars.
        val t = state.clockSeconds + _tick * 0f
        for (s in stars) {
            val twinkle = 0.45f + 0.55f * sin(t * 1.8f + s.phase)
            val alpha = (0.35f + 0.55f * twinkle + state.highBurst * 0.25f).coerceIn(0f, 1f)
            drawCircle(
                color = Color.White.copy(alpha = alpha),
                radius = with(density) { s.radiusDp.dp.toPx() },
                center = Offset(s.xNorm * w, s.yNorm * h),
            )
        }

        // Expanding shockwave rings.
        for (i in 0..2) {
            val a = state.waveAlpha[i]
            if (a > 0.01f) {
                drawCircle(
                    color = palette.warm.copy(alpha = a * 0.42f),
                    radius = state.waveRadius[i] * minDim * 0.5f,
                    center = Offset(cx, cy),
                    style = Stroke(width = with(density) { 2.dp.toPx() }),
                )
            }
        }

        // Tilted Gargantua lensed halo + equatorial disk.
        withTransform({
            rotate(degrees = state.tiltX * 20f, pivot = Offset(cx, cy))
        }) {
            val haloR = rHole * (1.28f + 0.08f * state.smoothMelody)
            drawCircle(
                brush =
                    Brush.radialGradient(
                        0.0f to Color.Black,
                        0.55f to palette.warm.copy(alpha = 0.52f + 0.25f * state.smoothMelody),
                        0.82f to palette.edge.copy(alpha = 0.22f),
                        1.0f to Color.Transparent,
                        center = Offset(cx, cy),
                        radius = haloR * 1.6f,
                    ),
                radius = haloR * 1.6f,
                center = Offset(cx, cy),
            )

            // Lush multi-stop SweepGradient accretion aura around the horizon.
            val auraRadius = rHole * 2.35f
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to palette.core.copy(alpha = 0.72f),
                    0.42f to palette.warm.copy(alpha = 0.42f),
                    0.75f to palette.warm.copy(alpha = 0.14f),
                    1.0f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = auraRadius,
                ),
                radius = auraRadius,
                center = Offset(cx, cy),
            )
            drawCircle(
                brush = Brush.sweepGradient(
                    0.0f to palette.warm.copy(alpha = 0.35f),
                    0.22f to palette.core.copy(alpha = 0.72f),
                    0.48f to palette.warm.copy(alpha = 0.18f),
                    0.72f to palette.core.copy(alpha = 0.62f),
                    1.0f to palette.warm.copy(alpha = 0.35f),
                    center = Offset(cx, cy),
                ),
                radius = rHole * 1.48f,
                center = Offset(cx, cy),
                style = Stroke(width = rHole * 0.42f),
            )

            // Equatorial plasma disk.
            val diskW = rHole * 3.8f
            val diskH = rHole * (0.48f + abs(state.tiltY) * 0.35f)
            drawOval(
                brush =
                    Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.28f to palette.warm.copy(alpha = 0.85f),
                        0.5f to palette.core.copy(alpha = 0.92f),
                        0.72f to palette.warm.copy(alpha = 0.65f),
                        1.0f to Color.Transparent,
                        startX = cx - diskW * 0.5f,
                        endX = cx + diskW * 0.5f,
                    ),
                topLeft = Offset(cx - diskW * 0.5f, cy - diskH * 0.5f),
                size = Size(diskW, diskH),
            )
        }

        // Pure pitch-black Event Horizon shadow + crisp 1.dp luminous inner rim + photon ring.
        drawCircle(
            color = Color.Black,
            radius = rHole,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = palette.core.copy(alpha = 0.85f),
            radius = rHole,
            center = Offset(cx, cy),
            style = Stroke(width = with(density) { 1.dp.toPx() }),
        )
        drawCircle(
            color = palette.core.copy(alpha = (0.72f + 0.28f * state.smoothMelody).coerceIn(0f, 1f)),
            radius = rHole * 1.03f,
            center = Offset(cx, cy),
            style = Stroke(width = with(density) { (1.8f + 1.5f * state.smoothPitch).dp.toPx() }),
        )
    }
}

private fun createEventHorizonShader(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return createEventHorizonShaderApi33()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createEventHorizonShaderApi33(): RuntimeShader? =
    runCatching { RuntimeShader(EVENT_HORIZON_AGSL) }.getOrNull()
