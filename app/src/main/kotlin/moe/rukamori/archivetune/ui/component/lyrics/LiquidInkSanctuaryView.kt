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
import android.view.HapticFeedbackConstants
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus

// Midnight-Solace fallback palette when album artwork is monochrome or unavailable.
private val FallbackDeepIndigo = Color(0xFF141B38)
private val FallbackIceSlate = Color(0xFF4C7FA8)
private val FallbackPearlMist = Color(0xFFCBE2F6)

private const val PAUSE_DECEL_SECONDS = 0.40f
private const val PLAY_ACCEL_SECONDS = 0.25f

// Strictly valid Android AGSL shader (API 33+): pure OLED #000000 void + 2-pass domain-warped
// silk plumes + tangential finger-swirl wake + thumb-hold gravity bloom + 1/255 micro-dither.
private const val LIQUID_INK_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uBass;
uniform float uMelody;
uniform float2 uTouchPos;
uniform float2 uTouchVel;
uniform float uTouchEnergy;
uniform float uHoldEnergy;
uniform float3 uColorDeep;
uniform float3 uColorMid;
uniform float3 uColorRim;

float2 warpField(float2 p, float t) {
    float wx = sin(p.y * 2.15 + t * 0.72 + cos(p.x * 1.45 - t * 0.55) * 1.15);
    float wy = cos(p.x * 2.05 - t * 0.64 + sin(p.y * 1.65 + t * 0.48) * 1.10);
    return float2(wx, wy);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float minDim = max(min(res.x, res.y), 1.0);
    float2 p = (fragCoord - res * 0.5) / (minDim * 0.5);

    // Interactive finger swirl + directional drag wake inside fluid coordinates.
    float2 tNorm = (uTouchPos - res * 0.5) / (minDim * 0.5);
    float2 toPixel = p - tNorm;
    float dTouch = length(toPixel);
    float touchFalloff = exp(-dTouch * dTouch * 2.8);
    float2 tangent = float2(-toPixel.y, toPixel.x) / max(dTouch, 0.08);
    float2 dragOffset = (uTouchVel * 0.26 + tangent * (0.28 + 0.34 * uHoldEnergy)) * touchFalloff * (uTouchEnergy + uHoldEnergy * 0.85);

    float t = uTime;
    float2 pFlow = p + dragOffset;

    // 2-pass domain-warped curl/silk advection for sinuous marble-in-water ribbons.
    float2 q = warpField(pFlow * (1.08 + uBass * 0.14), t);
    float2 r = warpField(pFlow * 1.15 + 1.35 * q + float2(0.18 * uMelody, -0.14 * uBass), t * 0.85);

    float ridgeRaw = sin((pFlow.x * 1.85 + r.x * 1.65) + cos(pFlow.y * 1.55 + r.y * 1.45));
    float silkBand = smoothstep(-0.35, 0.92, ridgeRaw);
    float foldDensity = smoothstep(0.12, 0.96, length(r) * 0.58 + silkBand * 0.52);

    // Soft elliptical OLED void vignette so ~35-45% of the frame stays true #000000 darkness.
    float radial = length(p * float2(0.84, 0.62));
    float voidMask = smoothstep(1.62, 0.18, radial + (1.0 - foldDensity) * 0.42);

    // Bass swells the deep/mid silk plume body; melody illuminates delicate specular silk crests.
    float inkMass = clamp(foldDensity * voidMask * (0.58 + 0.54 * uBass + 0.22 * uMelody), 0.0, 1.0);
    float rimCrest = pow(clamp(silkBand * foldDensity * voidMask, 0.0, 1.0), 3.4) * (0.36 + 0.68 * uMelody + 0.30 * uBass);

    // Calm thumb-hold gravity bloom + delicate ripple ring around fingertip.
    float holdBloom = exp(-dTouch * dTouch * 5.2) * uHoldEnergy * 0.62;
    float rippleRing = smoothstep(0.12, 0.0, abs(dTouch - (0.28 + 0.14 * sin(t * 2.8)))) * uHoldEnergy * 0.34;
    float touchGlow = clamp(holdBloom + rippleRing + touchFalloff * uTouchEnergy * 0.20, 0.0, 0.85);

    float3 col = float3(0.0);
    col = mix(col, uColorDeep, smoothstep(0.08, 0.62, inkMass));
    col = mix(col, uColorMid, smoothstep(0.32, 0.92, inkMass) * (0.72 + 0.28 * uBass));
    col += uColorRim * (rimCrest * 0.72 + touchGlow * 0.55);

    // Ultra-subtle 1/255 spatial micro-dither to prevent 8-bit OLED gradient banding.
    float dither = (fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5) * (1.0 / 255.0);
    col = clamp(col + float3(dither), float3(0.0), float3(1.0));

    return half4(col, 1.0);
}
"""

private data class LiquidSilkPalette(
    val deep: Color,
    val mid: Color,
    val rim: Color,
)

private class LiquidInkAnimState {
    var lastFrameNanos: Long = 0L
    var clockSeconds: Float = 0f
    var fluidTime: Float = 0f
    var motionSpeed: Float = 0f
    var smoothBass: Float = 0.22f
    var smoothMelody: Float = 0.20f

    // Interactive touch physics.
    var touchX: Float = 0f
    var touchY: Float = 0f
    var touchVelX: Float = 0f
    var touchVelY: Float = 0f
    var touchEnergy: Float = 0f
    var holdEnergy: Float = 0f
    var isPressed: Boolean = false
    var pressDownRealtimeMs: Long = 0L
    var pressMovedPx: Float = 0f
    var hapticFiredForPress: Boolean = false

    fun onLoopStart() {
        lastFrameNanos = 0L
    }

    fun forceStop() {
        lastFrameNanos = 0L
        motionSpeed = 0f
    }

    fun computeDt(frameNanos: Long): Float {
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameNanos
            return 0f
        }
        val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
        lastFrameNanos = frameNanos
        return dt
    }
}

/**
 * **Adaptive Liquid Ink** Non-Lyrics Sanctuary:
 *
 * Zero-permission, audio-reactive OLED liquid silk canvas driven by [OzoneAudioEnergyBus]
 * (with seamless organic breathing fallback when Bit-Perfect USB DAC bypass is active).
 * Supports finger-swirl advection, stationary thumb-bloom vortex + whisper haptic,
 * single-tap UI chrome wake/hide, and monotonic pause-to-freeze zero-idle rendering.
 */
@Composable
internal fun LiquidInkSanctuaryView(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    songTitle: String = "",
    songArtist: String = "",
    primaryAccent: Color? = null,
    secondaryAccent: Color? = null,
    cardCornerRadius: Dp = 0.dp,
    isLockScreen: Boolean = false,
    safeBottomPadding: Dp = 180.dp,
    onToggleUiChrome: () -> Unit = {},
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    val latestOnToggleUiChrome = rememberUpdatedState(onToggleUiChrome)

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

    val palette =
        remember(primaryAccent, secondaryAccent) {
            deriveLiquidSilkPalette(primaryAccent, secondaryAccent)
        }

    val animState = remember { LiquidInkAnimState() }
    var frameTick by remember { mutableFloatStateOf(0f) }
    var touchWakeNonce by remember { mutableStateOf(0) }

    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled, touchWakeNonce) {
        if (animationsDisabled || !isLifecycleResumed) {
            animState.forceStop()
            return@LaunchedEffect
        }
        val touchNeedsFrames = animState.isPressed || animState.touchEnergy > 0.008f || animState.holdEnergy > 0.008f
        if (!isPlaying && animState.motionSpeed <= 0.001f && !touchNeedsFrames) {
            animState.forceStop()
            return@LaunchedEffect
        }

        animState.onLoopStart()
        while (true) {
            val shouldContinue =
                withFrameNanos { frameNanos ->
                    val dt = animState.computeDt(frameNanos)
                    val targetSpeed =
                        if (latestIsPlaying.value && !latestAnimationsDisabled.value) 1f else 0f
                    val rate =
                        if (targetSpeed > animState.motionSpeed) 1f / PLAY_ACCEL_SECONDS
                        else 1f / PAUSE_DECEL_SECONDS
                    animState.motionSpeed =
                        if (animState.motionSpeed < targetSpeed) {
                            (animState.motionSpeed + dt * rate).coerceAtMost(targetSpeed)
                        } else {
                            (animState.motionSpeed - dt * rate).coerceAtLeast(targetSpeed)
                        }

                    val nowRealtime = SystemClock.elapsedRealtime()
                    animState.clockSeconds += dt * animState.motionSpeed

                    // Read zero-permission Media3 PCM audio energy tap; fallback smoothly when inactive/USB-bypassed.
                    val snap = OzoneAudioEnergyBus.readSnapshot(nowRealtime)
                    val targetBass: Float
                    val targetMelody: Float
                    if (snap.isLive) {
                        targetBass = snap.bass
                        targetMelody = snap.melody
                    } else if (latestIsPlaying.value) {
                        // Gentle dual-harmonic organic breathing tide for Bit-Perfect USB DAC bypass.
                        val t = animState.clockSeconds
                        targetBass = (0.32f + 0.16f * sin(t * 0.78f) + 0.06f * sin(t * 1.42f)).coerceIn(0.18f, 0.56f)
                        targetMelody = (0.28f + 0.14f * cos(t * 0.64f + 0.9f) + 0.05f * sin(t * 1.18f)).coerceIn(0.16f, 0.52f)
                    } else {
                        targetBass = animState.smoothBass
                        targetMelody = animState.smoothMelody
                    }

                    // Asymmetric viscous honey smoothing (fast attack, silky slow release).
                    if (animState.motionSpeed > 0.001f) {
                        val bassTau = if (targetBass > animState.smoothBass) 0.18f else 0.95f
                        val melTau = if (targetMelody > animState.smoothMelody) 0.16f else 0.78f
                        animState.smoothBass += (targetBass - animState.smoothBass) * (1f - exp(-dt / bassTau))
                        animState.smoothMelody += (targetMelody - animState.smoothMelody) * (1f - exp(-dt / melTau))
                    }

                    // Genre-adaptive fluid speed: ultra-slow on ambient, cinematic surge on heavy BGM/phonk.
                    animState.fluidTime +=
                        dt * (0.28f + animState.smoothBass * 0.52f + animState.smoothMelody * 0.25f) * animState.motionSpeed

                    // Update interactive touch physics & gentle whisper haptic on stationary hold.
                    if (animState.isPressed) {
                        val heldMs = nowRealtime - animState.pressDownRealtimeMs
                        val tapSlopPx = with(density) { 12.dp.toPx() }
                        if (heldMs > 280L && animState.pressMovedPx < tapSlopPx) {
                            animState.holdEnergy = (animState.holdEnergy + dt * 2.6f).coerceAtMost(1f)
                            if (!animState.hapticFiredForPress) {
                                animState.hapticFiredForPress = true
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                        animState.touchVelX *= exp(-dt * 6f)
                        animState.touchVelY *= exp(-dt * 6f)
                    } else {
                        animState.touchEnergy = (animState.touchEnergy * exp(-dt * 1.4f)).let { if (it < 0.005f) 0f else it }
                        animState.holdEnergy = (animState.holdEnergy * exp(-dt * 2.2f)).let { if (it < 0.005f) 0f else it }
                        animState.touchVelX *= exp(-dt * 3.0f)
                        animState.touchVelY *= exp(-dt * 3.0f)
                    }

                    frameTick = animState.fluidTime + animState.touchEnergy * 0.001f + animState.holdEnergy * 0.001f

                    val stillTouching =
                        animState.isPressed || animState.touchEnergy > 0.008f || animState.holdEnergy > 0.008f
                    latestIsPlaying.value || animState.motionSpeed > 0.001f || stillTouching
                }
            if (!shouldContinue) {
                animState.motionSpeed = 0f
                break
            }
        }
    }

    val clipShape: Shape =
        remember(cardCornerRadius) {
            if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
        }
    val shaderHolder = remember { createLiquidInkShaderHolder() }
    val tapSlopPx = with(density) { 12.dp.toPx() }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clip(clipShape)
                .background(Color.Black)
                .pointerInput(tapSlopPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downTime = SystemClock.elapsedRealtime()
                        var prevPos = down.position
                        var prevTime = downTime
                        animState.isPressed = true
                        animState.pressDownRealtimeMs = downTime
                        animState.pressMovedPx = 0f
                        animState.hapticFiredForPress = false
                        animState.touchX = down.position.x
                        animState.touchY = down.position.y
                        animState.touchVelX = 0f
                        animState.touchVelY = 0f
                        animState.touchEnergy = 0.72f
                        touchWakeNonce++

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) break

                                val now = SystemClock.elapsedRealtime()
                                val dtSec = ((now - prevTime).coerceAtLeast(8L)) / 1000f
                                val dx = change.position.x - prevPos.x
                                val dy = change.position.y - prevPos.y
                                val stepDist = hypot(dx, dy)
                                animState.pressMovedPx += stepDist
                                if (stepDist > 1f) {
                                    val minDim = min(size.width, size.height).coerceAtLeast(1).toFloat()
                                    val vx = ((dx / minDim) / dtSec).coerceIn(-4f, 4f)
                                    val vy = ((dy / minDim) / dtSec).coerceIn(-4f, 4f)
                                    animState.touchVelX = animState.touchVelX * 0.55f + vx * 0.45f
                                    animState.touchVelY = animState.touchVelY * 0.55f + vy * 0.45f
                                    animState.touchEnergy = 1.0f
                                }
                                animState.touchX = change.position.x
                                animState.touchY = change.position.y
                                prevPos = change.position
                                prevTime = now
                            }
                        } finally {
                            val totalMs = SystemClock.elapsedRealtime() - downTime
                            animState.isPressed = false
                            // Clean single quick tap toggles the 3s Melt-to-Zero UI chrome.
                            if (animState.pressMovedPx < tapSlopPx && totalMs < 240L) {
                                latestOnToggleUiChrome.value()
                            }
                        }
                    }
                },
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
            LiquidInkAgslCanvas(
                shaderHolder = shaderHolder,
                animState = animState,
                palette = palette,
                frameTick = frameTick,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LiquidInkFallbackCanvas(
                animState = animState,
                palette = palette,
                frameTick = frameTick,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Whisper-quiet ambient track signature (hidden on lock screen where mini-player already shows info).
        if (!isLockScreen && (songTitle.isNotBlank() || songArtist.isNotBlank())) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 32.dp)
                        .padding(bottom = (safeBottomPadding - 44.dp).coerceAtLeast(36.dp)),
            ) {
                if (songTitle.isNotBlank()) {
                    Text(
                        text = songTitle,
                        color = Color.White.copy(alpha = 0.24f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                if (songArtist.isNotBlank()) {
                    Text(
                        text = songArtist,
                        color = Color.White.copy(alpha = 0.16f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LiquidInkAgslCanvas(
    shaderHolder: Any,
    animState: LiquidInkAnimState,
    palette: LiquidSilkPalette,
    frameTick: Float,
    modifier: Modifier = Modifier,
) {
    val shader = shaderHolder as RuntimeShader
    val paint = remember(shader) { Paint() }
    Canvas(modifier = modifier) {
        // Read frameTick so Compose invalidates strictly on stepped frames.
        if (frameTick < -99999f || size.width <= 1f || size.height <= 1f) return@Canvas
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uTime", animState.fluidTime)
        shader.setFloatUniform("uBass", animState.smoothBass)
        shader.setFloatUniform("uMelody", animState.smoothMelody)
        shader.setFloatUniform("uTouchPos", animState.touchX, animState.touchY)
        shader.setFloatUniform("uTouchVel", animState.touchVelX, animState.touchVelY)
        shader.setFloatUniform("uTouchEnergy", animState.touchEnergy)
        shader.setFloatUniform("uHoldEnergy", animState.holdEnergy)
        shader.setFloatUniform("uColorDeep", palette.deep.red, palette.deep.green, palette.deep.blue)
        shader.setFloatUniform("uColorMid", palette.mid.red, palette.mid.green, palette.mid.blue)
        shader.setFloatUniform("uColorRim", palette.rim.red, palette.rim.green, palette.rim.blue)
        paint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

@Composable
private fun LiquidInkFallbackCanvas(
    animState: LiquidInkAnimState,
    palette: LiquidSilkPalette,
    frameTick: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (frameTick < -99999f || size.width <= 1f || size.height <= 1f) return@Canvas
        drawRect(color = Color.Black)
        val t = animState.fluidTime
        val minDim = min(size.width, size.height)
        val bass = animState.smoothBass
        val mel = animState.smoothMelody
        val touchPull = animState.touchEnergy * 0.22f

        for (i in 0 until 5) {
            val phase = i * 1.2566f
            var cx = size.width * (0.5f + 0.28f * sin(t * (0.42f + i * 0.05f) + phase))
            var cy = size.height * (0.5f + 0.26f * cos(t * (0.36f + i * 0.04f) + phase * 1.2f))
            if (touchPull > 0.01f) {
                cx += (animState.touchX - cx) * touchPull
                cy += (animState.touchY - cy) * touchPull
            }
            val radius = minDim * (0.40f + 0.14f * (i % 3) + 0.16f * bass)
            val color =
                when (i % 3) {
                    0 -> palette.deep.copy(alpha = 0.65f)
                    1 -> palette.mid.copy(alpha = (0.36f + 0.22f * bass).coerceIn(0f, 0.68f))
                    else -> palette.rim.copy(alpha = (0.16f + 0.16f * mel).coerceIn(0f, 0.38f))
                }
            val angleDeg = (t * (10f + i * 3.5f) + i * 36f)
            // Layered overlapping elongated radial ribbons for silky liquid feel on API < 33
            withTransform({
                rotate(degrees = angleDeg, pivot = Offset(cx, cy))
                scale(scaleX = 1.65f, scaleY = 0.68f, pivot = Offset(cx, cy))
            }) {
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            0f to color,
                            0.52f to color.copy(alpha = color.alpha * 0.32f),
                            1f to Color.Transparent,
                            center = Offset(cx, cy),
                            radius = radius,
                        ),
                    radius = radius,
                    center = Offset(cx, cy),
                    blendMode = if (i % 3 == 2) BlendMode.Screen else BlendMode.SrcOver,
                )
            }
        }
    }
}

private fun deriveLiquidSilkPalette(
    primary: Color?,
    secondary: Color?,
): LiquidSilkPalette {
    val hsv = FloatArray(3)
    val hasPrimary =
        primary != null && primary.alpha > 0.05f && run {
            android.graphics.Color.colorToHSV(primary.toArgb(), hsv)
            hsv[1] >= 0.16f
        }
    if (!hasPrimary) {
        return LiquidSilkPalette(
            deep = FallbackDeepIndigo,
            mid = FallbackIceSlate,
            rim = FallbackPearlMist,
        )
    }

    val baseHue = hsv[0]
    val baseSat = hsv[1].coerceIn(0.45f, 0.88f)
    val deep = Color(android.graphics.Color.HSVToColor(floatArrayOf(baseHue, (baseSat * 1.05f).coerceAtMost(0.95f), 0.26f)))
    val mid = Color(android.graphics.Color.HSVToColor(floatArrayOf(baseHue, baseSat, 0.68f)))

    val rimHue =
        if (secondary != null && secondary.alpha > 0.05f) {
            val sHsv = FloatArray(3)
            android.graphics.Color.colorToHSV(secondary.toArgb(), sHsv)
            if (sHsv[1] >= 0.18f) sHsv[0] else (baseHue + 28f) % 360f
        } else {
            (baseHue + 28f) % 360f
        }
    val rim = Color(android.graphics.Color.HSVToColor(floatArrayOf(rimHue, (baseSat * 0.42f).coerceAtMost(0.48f), 0.94f)))

    return LiquidSilkPalette(deep = deep, mid = mid, rim = rim)
}

private fun createLiquidInkShaderHolder(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return runCatching { createLiquidInkShaderApi33() }.getOrNull()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidInkShaderApi33(): RuntimeShader =
    RuntimeShader(LIQUID_INK_AGSL)
