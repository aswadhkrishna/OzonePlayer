/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.RenderEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.math.hypot
import kotlin.math.min

// TouchDesigner "Sound-to-Image" real-time audio-reactive artwork displacement (API 33+ AGSL).
private const val SONIC_IMPACT_AGSL = """
uniform shader composable;
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uKickPunch;
uniform float uSubBass;
uniform float uHighBurst;
uniform float2 uTouchOffset;
uniform float uTime;
uniform float uSeed;
uniform float3 uAccent;

half4 sampleClamped(float2 coord) {
    float2 c = clamp(coord, float2(0.0), max(uResolution - float2(1.0), float2(1.0)));
    return composable.eval(c);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float2 toEdge = fragCoord - uCenter;
    float dist = max(length(toEdge), 1.0);
    float2 radialDir = toEdge / dist;

    // Razor horizontal glitch-slice bands on high-transient snares / vocal chops.
    float sliceId = floor(uv.y * 18.0);
    float sliceHash = sin(sliceId * 43.0 + uSeed);
    float sliceShift = (abs(sliceHash) > 0.72 ? sign(sliceHash) * 34.0 : 0.0) * max(uHighBurst, uKickPunch * 0.35);
    // Subtle continuous bass-linked scanline wave so the cover always feels alive.
    float scanWave = sin(uv.y * 90.0 - uTime * 3.5) * (1.8 + uSubBass * 6.5 + uKickPunch * 8.0);
    float2 baseCoord = float2(fragCoord.x + sliceShift + scanWave, fragCoord.y);

    half4 base = sampleClamped(baseCoord);
    float luma = dot(float3(base.rgb), float3(0.299, 0.587, 0.114));

    // Kick-locked luminance height-displacement (bright areas pop forward in 3D relief!).
    float dispMag = (luma - 0.42) * (uKickPunch * 75.0 + uSubBass * 28.0 + 10.0);
    float2 dispDir = normalize(radialDir + uTouchOffset * 1.35 + float2(0.0001));
    float2 displacedCoord = baseCoord - dispDir * dispMag;

    // Beat-synced RGB chromatic prism split (subtle analog edge even between beats).
    float splitPx = uKickPunch * 22.0 + uSubBass * 7.0 + 3.5;
    float2 splitVec = dispDir * splitPx;
    half r = sampleClamped(displacedCoord + splitVec).r;
    half g = sampleClamped(displacedCoord).g;
    half b = sampleClamped(displacedCoord - splitVec).b;
    half3 col = half3(r, g, b);

    // 4-tap TouchDesigner Edge-TOP luminance contour flash on kicks, vocal chops & snares.
    float edgeStrength = clamp(uHighBurst * 0.95 + uKickPunch * 0.35, 0.0, 1.2);
    if (edgeStrength > 0.04) {
        float lR = dot(float3(sampleClamped(displacedCoord + float2(2.5, 0.0)).rgb), float3(0.299, 0.587, 0.114));
        float lL = dot(float3(sampleClamped(displacedCoord - float2(2.5, 0.0)).rgb), float3(0.299, 0.587, 0.114));
        float lU = dot(float3(sampleClamped(displacedCoord - float2(0.0, 2.5)).rgb), float3(0.299, 0.587, 0.114));
        float lD = dot(float3(sampleClamped(displacedCoord + float2(0.0, 2.5)).rgb), float3(0.299, 0.587, 0.114));
        float edge = clamp((abs(lR - lL) + abs(lU - lD)) * 3.0, 0.0, 1.0);
        half3 edgeColor = mix(half3(1.0), half3(uAccent), 0.45);
        col += edgeColor * (edge * edgeStrength);
    }

    return half4(clamp(col, half3(0.0), half3(1.0)), 1.0);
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
    val density = LocalDensity.current
    val shaderHolder = remember { createSonicImpactShader() }
    val tapSlopPx = with(density) { 12.dp.toPx() }

    val overdrive = if (state.isOverdrive) 1.55f else 1.0f
    val kickPunch = (state.kickPunch * overdrive).coerceIn(0f, 1.55f)
    val subBass = state.smoothSubBass
    val highBurst = (state.highBurst * overdrive).coerceIn(0f, 1.55f)
    val altSign = if ((state.lastKickCounter % 2L) == 0L) 1f else -1f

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
        val postProcessMod =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
                Modifier.graphicsLayer {
                    val _tick = frameTick
                    if (size.width <= 1f || size.height <= 1f) {
                        renderEffect = null
                        return@graphicsLayer
                    }
                    scaleX = 1.03f + kickPunch * 0.13f + subBass * 0.04f
                    scaleY = 1.03f + kickPunch * 0.13f + subBass * 0.04f
                    rotationZ = altSign * 2.4f * state.kickPunch
                    rotationX = -state.tiltY * 18f
                    rotationY = state.tiltX * 18f
                    cameraDistance = 14f * density.density
                    renderEffect =
                        createSonicImpactRenderEffect(
                            holder = shaderHolder,
                            width = size.width,
                            height = size.height,
                            kickPunch = kickPunch,
                            subBass = subBass,
                            highBurst = highBurst,
                            touchOffsetX = state.tiltX,
                            touchOffsetY = state.tiltY,
                            time = state.clockSeconds + _tick * 0f,
                            seed = state.lastHighCounter.toFloat() * 1.37f,
                            accent = accentColor,
                        )
                }
            } else {
                Modifier.graphicsLayer {
                    val _tick = frameTick
                    scaleX = 1.0f + kickPunch * 0.11f + subBass * 0.03f + _tick * 0f
                    scaleY = 1.0f + kickPunch * 0.11f + subBass * 0.03f
                    rotationZ = altSign * 1.8f * state.kickPunch
                    rotationX = -state.tiltY * 16f
                    rotationY = state.tiltX * 16f
                    cameraDistance = 14f * density.density
                }
            }

        Box(modifier = Modifier.fillMaxSize().then(postProcessMod)) {
            if (!artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // High-contrast monochrome geometric monolith grid fallback when artwork is absent.
                Canvas(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    val cols = 6
                    val rows = 10
                    val cw = size.width / cols
                    val ch = size.height / rows
                    val stroke = Stroke(width = with(density) { 1.dp.toPx() })
                    for (r in 0..rows) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.14f + kickPunch * 0.25f),
                            start = Offset(0f, r * ch),
                            end = Offset(size.width, r * ch),
                            strokeWidth = stroke.width,
                        )
                    }
                    for (c in 0..cols) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.14f + kickPunch * 0.25f),
                            start = Offset(c * cw, 0f),
                            end = Offset(c * cw, size.height),
                            strokeWidth = stroke.width,
                        )
                    }
                }
            }

            // API < 33 chromatic prism + crisp edge flash fallback.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && (kickPunch > 0.05f || highBurst > 0.08f)) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    0.0f to Color.Transparent,
                                    0.72f to accentColor.copy(alpha = (kickPunch * 0.20f).coerceIn(0f, 0.28f)),
                                    1.0f to Color.White.copy(alpha = (highBurst * 0.22f).coerceIn(0f, 0.30f)),
                                ),
                            ),
                )
            }
        }

        // Dark OLED edge vignette melting artwork cleanly into pure #000000 borders.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val vignetteAlpha = (0.76f - kickPunch * 0.08f).coerceIn(0.54f, 0.85f)
            drawRect(
                brush =
                    Brush.radialGradient(
                        0.0f to Color.Black.copy(alpha = 0.12f),
                        0.58f to Color.Black.copy(alpha = 0.36f),
                        1.0f to Color.Black.copy(alpha = vignetteAlpha),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = size.height * 0.68f,
                    ),
            )

            // Whisper-minimal Swiss corner registration crosshairs & bottom sub-bass kick hairline.
            val topPx = with(density) { topSafePadding.toPx() }.coerceAtMost(size.height * 0.4f)
            val botPx = (size.height - with(density) { bottomSafePadding.toPx() }).coerceAtLeast(size.height * 0.6f)
            val marginX = with(density) { 18.dp.toPx() }
            val crossLen = with(density) { 7.dp.toPx() }
            val strokePx = with(density) { 1.dp.toPx() }
            val crossColor = Color.White.copy(alpha = 0.26f + kickPunch * 0.18f)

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
                    color = Color.White.copy(alpha = 0.55f + kickPunch * 0.35f),
                    start = Offset((size.width - barW) * 0.5f, y),
                    end = Offset((size.width + barW) * 0.5f, y),
                    strokeWidth = barH,
                )
            }
        }
    }
}

private fun createSonicImpactShader(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return createSonicImpactShaderApi33()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createSonicImpactShaderApi33(): RuntimeShader =
    RuntimeShader(SONIC_IMPACT_AGSL)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createSonicImpactRenderEffect(
    holder: Any?,
    width: Float,
    height: Float,
    kickPunch: Float,
    subBass: Float,
    highBurst: Float,
    touchOffsetX: Float,
    touchOffsetY: Float,
    time: Float,
    seed: Float,
    accent: Color,
): androidx.compose.ui.graphics.RenderEffect? {
    val shader = holder as? RuntimeShader ?: return null
    shader.setFloatUniform("uResolution", width, height)
    shader.setFloatUniform("uCenter", width * 0.5f, height * 0.5f)
    shader.setFloatUniform("uKickPunch", kickPunch)
    shader.setFloatUniform("uSubBass", subBass)
    shader.setFloatUniform("uHighBurst", highBurst)
    shader.setFloatUniform("uTouchOffset", touchOffsetX, touchOffsetY)
    shader.setFloatUniform("uTime", time)
    shader.setFloatUniform("uSeed", seed)
    shader.setFloatUniform("uAccent", accent.red, accent.green, accent.blue)
    return RenderEffect
        .createRuntimeShaderEffect(shader, "composable")
        .asComposeRenderEffect()
}
