/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.constants.HoldToFeelHapticsKey
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.utils.rememberPreference

// Impact 2.0 strict-SkSL AGSL shader (API 33+).
// ZERO RGB rainbow, ZERO grey shockwave circles, ZERO white ember sticks.
// Rest state (thump ~= 0): 100% bright, razor-sharp, full-bleed CENTER_CROP cover art.
private const val IMPACT_V2_AGSL = """
uniform shader uImage;
uniform float2 uResolution;
uniform float2 uImageSize;
uniform float uHasImage;
uniform float uSubThump;
uniform float uGhostScale;
uniform float uGhostAlpha;
uniform float uGlitchPower;
uniform float uGlitchTick;
uniform float uRecoilRad;
uniform float2 uShakePx;
uniform float uDimOverlay;

float hash11(float n) {
    return fract(sin(n * 127.1 + 311.7) * 43758.5453123);
}

half4 sampleCoverPx(float2 px) {
    if (uHasImage < 0.5) {
        return half4(half3(0.06, 0.06, 0.07), half(1.0));
    }
    float2 img = max(uImageSize, float2(1.0));
    float2 safePx = clamp(px, float2(1.0), max(img - float2(1.0), float2(1.0)));
    return uImage.eval(safePx);
}

float2 uvToCoverPx(float2 normUv) {
    float2 res = max(uResolution, float2(1.0));
    float2 img = max(uImageSize, float2(1.0));
    float viewAspect = res.x / max(res.y, 1.0);
    float imgAspect = img.x / max(img.y, 1.0);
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

    // 1. Physical subwoofer cone excursion: outward zoom + 3D center bulge.
    float thump = max(uSubThump, 0.0);
    p = p / max(1.0 + thump * 0.15, 0.5);
    p = p * (1.0 - thump * 0.20 * max(0.0, 0.36 - r2));

    // Alternating micro-rotation recoil + directional micro-shake.
    float c = cos(uRecoilRad);
    float s = sin(uRecoilRad);
    float2 rotP = float2(p.x * c - p.y * s, p.x * s + p.y * c);
    float2 baseUv = rotP + float2(0.5) + (uShakePx / res);
    float2 mainPx = uvToCoverPx(baseUv);

    // 2. Sharp non-rainbow horizontal slice-tear on hard beats.
    float sliceShiftPx = 0.0;
    if (uGlitchPower > 0.10) {
        float bandCount = 7.0 + floor(hash11(uGlitchTick * 1.9) * 7.0);
        float bandIdx = floor(uv.y * bandCount);
        float rnd = hash11(bandIdx * 13.7 + uGlitchTick * 7.3);
        float threshold = mix(0.84, 0.50, uGlitchPower);
        if (rnd > threshold) {
            float signedDir = hash11(bandIdx * 29.1 + uGlitchTick * 3.1) * 2.0 - 1.0;
            sliceShiftPx = signedDir * (uGlitchPower * uGlitchPower * 24.0);
        }
    }
    float maxImgX = max(uImageSize.x - 1.0, 1.0);
    mainPx.x = clamp(mainPx.x + sliceShiftPx, 1.0, maxImgX);

    float3 col = float3(sampleCoverPx(mainPx).rgb);

    // 3. Monochrome Aura ghost shockwave (artwork silhouette bursts outward on kicks).
    if (uGhostAlpha > 0.01) {
        float2 ghostUv = (uv - float2(0.5)) / max(1.0 + uGhostScale, 0.5) + float2(0.5);
        float3 ghostRgb = float3(sampleCoverPx(uvToCoverPx(ghostUv)).rgb);
        float ghostLum = smoothstep(0.28, 0.92, dot(ghostRgb, float3(0.299, 0.587, 0.114)));
        col = max(col, col + float3(ghostLum) * (uGhostAlpha * 0.62));
    }

    // 4. Clean drop exposure & highlight pop.
    if (thump > 0.005) {
        col = col * (1.0 + thump * 0.24);
        col = col + pow(max(col, float3(0.001)), float3(2.4)) * (thump * 0.20);
    }

    // 5. Optional lyrics scrim (used behind SonicGlitchLyricsView only).
    if (uDimOverlay > 0.001) {
        col = col * (1.0 - clamp(uDimOverlay, 0.0, 0.72));
    }

    return half4(half3(clamp(col, float3(0.0), float3(1.0))), half(1.0));
}
"""

private class ImpactV2State {
    var lastFrameNanos: Long = 0L

    // Subwoofer cone spring.
    var conePos: Float = 0f
    var coneVel: Float = 0f

    // Monochrome Aura ghost shockwave.
    var ghostProgress: Float = 1f
    var ghostAlpha: Float = 0f
    var lastGhostMs: Long = 0L

    // Alternating recoil & directional micro-shake.
    var recoilSign: Float = 1f
    var recoilAngleDeg: Float = 0f
    var shakeX: Float = 0f
    var shakeY: Float = 0f

    // Non-rainbow glitch state.
    var glitchPower: Float = 0f
    var glitchTick: Int = 0
    var lastGlitchStepMs: Long = 0L

    // Audio event tracking & calm/feel-good auto-intensity gate.
    var lastKickCounter: Long = 0L
    var bassEnergy: Float = 0f
    var heavyBeatGate: Float = 0f

    // 3D drag parallax & hold-to-overdrive.
    var isPressed: Boolean = false
    var isHolding: Boolean = false
    var pressDownMs: Long = 0L
    var pressMovedPx: Float = 0f
    var hapticFiredForPress: Boolean = false
    var overdrive: Float = 0f
    var targetRotX: Float = 0f
    var targetRotY: Float = 0f
    var rotX: Float = 0f
    var rotY: Float = 0f

    fun launchGhost(nowMs: Long, strength: Float, intensity: Float) {
        if (intensity <= 0.01f) return
        lastGhostMs = nowMs
        ghostProgress = 0f
        ghostAlpha = (0.48f * strength.coerceIn(0.65f, 1.0f) * intensity).coerceIn(0f, 0.56f)
    }

    fun triggerKick(nowMs: Long, strength: Float, intensity: Float) {
        if (intensity <= 0.01f) return
        val s = strength.coerceIn(0.45f, 1.0f) * intensity
        val boost = 1f + overdrive * 0.35f
        recoilSign = -recoilSign
        coneVel += 12.5f * s * boost
        conePos = maxOf(conePos, s * 0.78f * boost).coerceAtMost(1.25f)
        recoilAngleDeg = recoilSign * 2.2f * s * boost
        shakeX = recoilSign * 7.0f * s * boost
        shakeY = -recoilSign * 3.8f * s * boost
        launchGhost(nowMs, strength, intensity)
    }

    fun resetLoopClock() {
        lastFrameNanos = 0L
    }

    fun computeDt(frameNanos: Long): Float {
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameNanos
            return 0.016f
        }
        val raw = ((frameNanos - lastFrameNanos) / 1_000_000_000.0).toFloat()
        lastFrameNanos = frameNanos
        return if (raw.isFinite()) raw.coerceIn(0.001f, 0.05f) else 0.016f
    }
}

private fun detectImpactBluetoothOutput(context: Context): Boolean =
    try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val devices = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        devices.any { dev ->
            val t = dev.type
            t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }
    } catch (_: RuntimeException) {
        false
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
    isPlaying: Boolean = true,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val animationsDisabled = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION
    val isCinemaLite = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE
    val holdToFeelEnabled by rememberPreference(HoldToFeelHapticsKey, defaultValue = true)
    val hapticsController = rememberMusicHapticsController(enabled = holdToFeelEnabled)

    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestHoldToFeelEnabled = rememberUpdatedState(holdToFeelEnabled)
    val latestOnToggleChrome = rememberUpdatedState(onToggleUiChrome)
    val latestOnTouchWake = rememberUpdatedState(onTouchWake)

    val shaderHolder = remember { createImpactV2Shader() }
    val impact = remember { ImpactV2State() }
    var localFrameTick by remember { mutableFloatStateOf(0f) }

    // Keep unused signature params clean for call-site compatibility.
    val _compat = topSafePadding.value + bottomSafePadding.value + frameTick * 0f + (if (isLockScreen) 0f else 0f)

    // Acquire live PCM visualizer tap while Impact 2.0 is mounted.
    DisposableEffect(Unit) {
        OzoneAudioEnergyBus.acquireVisualizerTap()
        onDispose { OzoneAudioEnergyBus.releaseVisualizerTap() }
    }

    // Track live Bluetooth output route dynamically for exact ear-sync delay (340ms BT vs 200ms wired/speaker).
    var isBluetoothOutput by remember(context) {
        mutableStateOf(detectImpactBluetoothOutput(context))
    }
    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback =
            if (am != null) {
                object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectImpactBluetoothOutput(context)
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectImpactBluetoothOutput(context)
                    }
                }
            } else {
                null
            }
        if (am != null && callback != null) {
            am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
        onDispose {
            if (am != null && callback != null) {
                runCatching { am.unregisterAudioDeviceCallback(callback) }
            }
        }
    }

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

    // Self-contained 60-120fps physics loop (never freezes!).
    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled, isCinemaLite) {
        if (!isLifecycleResumed || animationsDisabled) {
            impact.conePos = 0f
            impact.coneVel = 0f
            impact.ghostAlpha = 0f
            impact.ghostProgress = 1f
            impact.recoilAngleDeg = 0f
            impact.shakeX = 0f
            impact.shakeY = 0f
            impact.glitchPower = 0f
            impact.heavyBeatGate = 0f
            impact.overdrive = 0f
            impact.isHolding = false
            hapticsController.cancel()
            return@LaunchedEffect
        }

        impact.resetLoopClock()
        val holdDriftPx = with(density) { 28.dp.toPx() }
        val minFrameNanos = if (isCinemaLite) 32_000_000L else 0L
        var lastCommitNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (minFrameNanos > 0L && lastCommitNanos != 0L && (frameNanos - lastCommitNanos) < minFrameNanos) {
                    return@withFrameNanos
                }
                lastCommitNanos = frameNanos
                val dt = impact.computeDt(frameNanos)
                val nowMs = SystemClock.elapsedRealtime()
                val snap = OzoneAudioEnergyBus.readSnapshot(nowMs, isBluetoothOutput)

                impact.bassEnergy =
                    if (snap.isLive) maxOf(snap.bassDrive, snap.bassTransient * 0.9f).coerceIn(0f, 1f)
                    else 0f

                // Calm / feel-good auto-intensity gate (~0.6s attack, ~1.2s release).
                val bassMassGate = ((snap.rawSubEnergy - 0.055f) / 0.095f).coerceIn(0f, 1f)
                val rhythmGate = ((snap.punchRatio - 0.36f) / 0.18f).coerceIn(0f, 1f)
                val rawGate = (bassMassGate * 0.55f + rhythmGate * 0.45f).coerceIn(0f, 1f)
                val targetGate =
                    when {
                        impact.overdrive > 0.1f -> 1f
                        snap.isLive -> rawGate
                        else -> 0f
                    }
                val gateTau = if (targetGate > impact.heavyBeatGate) 0.6f else 1.2f
                impact.heavyBeatGate =
                    (impact.heavyBeatGate + (targetGate - impact.heavyBeatGate) * (1f - exp(-dt / gateTau)))
                        .coerceIn(0f, 1f)
                val effectIntensity =
                    if (impact.heavyBeatGate < 0.25f) 0f
                    else ((impact.heavyBeatGate - 0.25f) / 0.75f).coerceIn(0f, 1f)

                // Handle hold-to-overdrive & beat-synced haptics.
                if (impact.isPressed) {
                    val heldMs = nowMs - impact.pressDownMs
                    if (heldMs > 160L && (impact.isHolding || impact.pressMovedPx < holdDriftPx)) {
                        impact.isHolding = true
                        impact.overdrive = (impact.overdrive + dt * 3.8f).coerceAtMost(1f)
                        if (!impact.hapticFiredForPress) {
                            impact.hapticFiredForPress = true
                            if (latestIsPlaying.value && latestHoldToFeelEnabled.value) {
                                hapticsController.onHoldEngaged(nowMs, snap, view)
                            }
                        }
                        if (latestIsPlaying.value && latestHoldToFeelEnabled.value) {
                            hapticsController.onAudioFrame(nowMs, snap, HapticProfile.IMPACT_SUBWOOFER)
                        }
                    }
                } else {
                    if (impact.isHolding || impact.hapticFiredForPress) {
                        impact.isHolding = false
                        impact.hapticFiredForPress = false
                        hapticsController.onHoldReleased()
                    }
                    impact.overdrive = (impact.overdrive - dt * 3.2f).coerceAtLeast(0f)
                }

                // Kick detection & ghost shockwave trigger (gated cleanly on calm songs).
                val kickDelta = snap.kickCounter - impact.lastKickCounter
                if (kickDelta > 0L && snap.isLive) {
                    impact.lastKickCounter = snap.kickCounter
                    impact.triggerKick(nowMs, snap.kickStrength, effectIntensity)
                } else if (snap.kickCounter < impact.lastKickCounter) {
                    impact.lastKickCounter = snap.kickCounter
                } else if (effectIntensity > 0.01f &&
                    snap.isLive &&
                    snap.bassTransient > 0.52f &&
                    (nowMs - impact.lastGhostMs) >= 160L
                ) {
                    impact.launchGhost(nowMs, snap.bassTransient, effectIntensity)
                }

                // 1. Stiff damped subwoofer cone spring (gentle <=2.5% breathing on calm tracks).
                val calmBreathTarget = if (snap.isLive) (snap.bassDrive * 0.14f).coerceIn(0f, 0.15f) else 0f
                val heavyDriveTarget =
                    if (snap.isLive) {
                        maxOf(snap.bassDrive * 0.92f, snap.bassTransient * 0.85f) * (1f + impact.overdrive * 0.35f)
                    } else {
                        0f
                    }
                val driveTarget = calmBreathTarget + (heavyDriveTarget - calmBreathTarget) * effectIntensity
                if (!impact.conePos.isFinite() || !impact.coneVel.isFinite()) {
                    impact.conePos = 0f
                    impact.coneVel = 0f
                }
                val force = (driveTarget - impact.conePos) * 280f - impact.coneVel * 25f
                impact.coneVel += force * dt
                val maxCone = 0.16f + (1.25f - 0.16f) * effectIntensity
                impact.conePos = (impact.conePos + impact.coneVel * dt).coerceIn(-0.08f, maxCone)

                // 2. Monochrome Aura ghost shockwave (~165ms expansion 1.00 -> 1.22).
                if (effectIntensity <= 0.01f) {
                    impact.ghostAlpha *= exp(-dt * 14f)
                    if (impact.ghostAlpha < 0.005f) {
                        impact.ghostAlpha = 0f
                        impact.ghostProgress = 1f
                    }
                } else if (impact.ghostAlpha > 0.005f) {
                    impact.ghostProgress = (impact.ghostProgress + dt / 0.165f).coerceAtMost(1f)
                    impact.ghostAlpha = (0.48f * effectIntensity * (1f - impact.ghostProgress)).coerceAtLeast(0f)
                    if (impact.ghostProgress >= 1f) impact.ghostAlpha = 0f
                }

                // 3. Alternating camera recoil (±2.2 deg) & directional micro-shake (±7px / ~65ms).
                val recoilDecay = exp(-dt * 14f)
                val shakeDecay = exp(-dt * 46f)
                impact.recoilAngleDeg =
                    if (effectIntensity <= 0.01f) 0f
                    else (impact.recoilAngleDeg * recoilDecay).let { if (it.isFinite()) it else 0f }
                impact.shakeX =
                    if (effectIntensity <= 0.01f) 0f
                    else (impact.shakeX * shakeDecay).let { if (it.isFinite()) it else 0f }
                impact.shakeY =
                    if (effectIntensity <= 0.01f) 0f
                    else (impact.shakeY * shakeDecay).let { if (it.isFinite()) it else 0f }

                // 4. Non-rainbow glitch power & deterministic ~34ms step clock (strictly 0 on calm songs).
                val highVal = if (snap.isLive) snap.highTransient * 0.88f else 0f
                val rawGlitch = ((maxOf(impact.conePos.coerceAtLeast(0f), highVal) - 0.22f) / 0.78f).coerceIn(0f, 1f)
                impact.glitchPower =
                    if (impact.heavyBeatGate < 0.25f) 0f
                    else (rawGlitch * effectIntensity).coerceIn(0f, 1f)
                if (impact.glitchPower > 0.08f && (nowMs - impact.lastGlitchStepMs) >= 34L) {
                    impact.lastGlitchStepMs = nowMs
                    impact.glitchTick++
                }

                // 5. Smooth 3D drag parallax return.
                if (!impact.isPressed) {
                    impact.targetRotX = 0f
                    impact.targetRotY = 0f
                }
                val rotLerp = 1f - exp(-dt * 8.5f)
                impact.rotX += (impact.targetRotX - impact.rotX) * rotLerp
                impact.rotY += (impact.targetRotY - impact.rotY) * rotLerp

                // Keep shared SanctuarySharedState mirrored so parent contact ring / lyrics stay coherent.
                state.isPressed = impact.isPressed
                state.isHolding = impact.isHolding
                state.isOverdrive = impact.overdrive > 0.15f
                state.conePos = impact.conePos
                state.auraGlitchPower = impact.glitchPower
                state.auraGlitchTick = impact.glitchTick
                state.recoilSign = impact.recoilSign
                state.shakeOffsetX = impact.shakeX
                state.shakeOffsetY = impact.shakeY

                localFrameTick += 1f
            }
        }
    }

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
    val ghostGrayscaleFilter =
        remember {
            val matrix = ColorMatrix().apply { setToSaturation(0f) }
            ColorFilter.colorMatrix(matrix)
        }

    val tapSlopPx = with(density) { 14.dp.toPx() }
    val rimGlowStrokePx = with(density) { 4.5.dp.toPx() }
    val rimCoreStrokePx = with(density) { 1.4.dp.toPx() }
    val bottomBarHeightPx = with(density) { 2.dp.toPx() }
    val cornerRadiusPx = with(density) { 16.dp.toPx() }
    val fallbackMaxShiftPx = with(density) { 18.dp.toPx() }
    val rimGlowStroke = remember(rimGlowStrokePx) { Stroke(width = rimGlowStrokePx) }
    val rimCoreStroke = remember(rimCoreStrokePx) { Stroke(width = rimCoreStrokePx) }
    val rimCorner = remember(cornerRadiusPx) { CornerRadius(cornerRadiusPx, cornerRadiusPx) }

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
                        impact.isPressed = true
                        impact.pressDownMs = downTime
                        impact.pressMovedPx = 0f
                        impact.hapticFiredForPress = false
                        state.pointerX = down.position.x
                        state.pointerY = down.position.y
                        latestOnTouchWake.value()

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) break
                                val dx = change.position.x - prevPos.x
                                val dy = change.position.y - prevPos.y
                                impact.pressMovedPx += hypot(dx, dy)
                                state.pointerX = change.position.x
                                state.pointerY = change.position.y
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val h = size.height.coerceAtLeast(1).toFloat()
                                val nx = ((change.position.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                                val ny = ((change.position.y / h) * 2f - 1f).coerceIn(-1f, 1f)
                                impact.targetRotY = nx * 10f
                                impact.targetRotX = -ny * 10f
                                prevPos = change.position
                            }
                        } finally {
                            val totalMs = SystemClock.elapsedRealtime() - downTime
                            val wasHolding = impact.isHolding
                            impact.isPressed = false
                            impact.isHolding = false
                            impact.targetRotX = 0f
                            impact.targetRotY = 0f
                            if (!wasHolding && impact.pressMovedPx < tapSlopPx && totalMs < 240L) {
                                latestOnToggleChrome.value()
                            }
                        }
                    }
                },
    ) {
        // 3D perspective slab for sleek drag parallax.
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val _t = localFrameTick
                        rotationX = impact.rotX + _t * 0f
                        rotationY = impact.rotY
                        cameraDistance = 14f * density.density
                    },
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
                ImpactV2AgslCanvas(
                    shaderHolder = shaderHolder,
                    imageShader = bitmapShader ?: fallbackDummyShader,
                    hasImage = bitmapShader != null,
                    imageWidth = artworkBitmap?.width?.toFloat() ?: 2f,
                    imageHeight = artworkBitmap?.height?.toFloat() ?: 2f,
                    impact = impact,
                    dimOverlay = dimForLyricsOverlay + _compat * 0f,
                    frameTick = localFrameTick,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // Full-parity API < 33 Compose fallback (zero per-frame heap allocations).
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val _t = localFrameTick
                    val w = size.width
                    val h = size.height
                    val img = fallbackImageBitmap ?: return@Canvas
                    val thump = impact.conePos.coerceAtLeast(0f) + impact.overdrive * 0.35f
                    val scale = 1f + thump * 0.15f + _t * 0f
                    val pivot = Offset(w * 0.5f, h * 0.5f)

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

                    if (impact.glitchPower > 0.14f) {
                        val strips = 5
                        val stripH = h / strips
                        val maxShift = impact.glitchPower * impact.glitchPower * fallbackMaxShiftPx
                        for (s in 0 until strips) {
                            val hVal =
                                (((impact.glitchTick * 31 + s * 17) * 1103515245 + 12345) ushr 16 and 0x7FFF) /
                                    32767f * 2f - 1f
                            val shiftX = if (abs(hVal) > 0.42f) hVal * maxShift else 0f
                            clipRect(left = 0f, top = s * stripH, right = w, bottom = (s + 1) * stripH) {
                                withTransform({
                                    translate(left = impact.shakeX + shiftX, top = impact.shakeY)
                                    rotate(degrees = impact.recoilAngleDeg, pivot = pivot)
                                    scale(scaleX = scale, scaleY = scale, pivot = pivot)
                                }) {
                                    drawImage(
                                        image = img,
                                        dstOffset = IntOffset(ox, oy),
                                        dstSize = IntSize(drawW, drawH),
                                    )
                                }
                            }
                        }
                    } else {
                        withTransform({
                            translate(left = impact.shakeX, top = impact.shakeY)
                            rotate(degrees = impact.recoilAngleDeg, pivot = pivot)
                            scale(scaleX = scale, scaleY = scale, pivot = pivot)
                        }) {
                            drawImage(
                                image = img,
                                dstOffset = IntOffset(ox, oy),
                                dstSize = IntSize(drawW, drawH),
                            )
                        }
                    }

                    // Monochrome Aura ghost-bitmap echo on kicks.
                    if (impact.ghostAlpha > 0.01f) {
                        val ghostScale = 1f + impact.ghostProgress * 0.22f
                        withTransform({
                            scale(scaleX = ghostScale, scaleY = ghostScale, pivot = pivot)
                        }) {
                            drawImage(
                                image = img,
                                dstOffset = IntOffset(ox, oy),
                                dstSize = IntSize(drawW, drawH),
                                alpha = (impact.ghostAlpha * 0.72f).coerceIn(0f, 0.50f),
                                colorFilter = ghostGrayscaleFilter,
                            )
                        }
                    }

                    // Drop exposure pop.
                    if (thump > 0.08f) {
                        drawRect(color = Color.White.copy(alpha = (thump * 0.14f).coerceIn(0f, 0.22f)))
                    }
                    if (dimForLyricsOverlay > 0.001f) {
                        drawRect(color = Color.Black.copy(alpha = dimForLyricsOverlay.coerceIn(0f, 0.72f)))
                    }
                }
            }
        }

        // Living Bass Aura Rim (strictly along outer perimeter + razor-thin bottom edge, zero cover clutter!).
        Canvas(modifier = Modifier.fillMaxSize()) {
            val _t = localFrameTick
            val w = size.width
            val h = size.height
            if (w <= 2f || h <= 2f) return@Canvas

            val calmRimScale = 0.25f + 0.75f * impact.heavyBeatGate
            val pulse =
                (maxOf(
                    impact.conePos.coerceAtLeast(0f),
                    impact.ghostAlpha * 1.4f,
                    impact.bassEnergy * 0.85f * calmRimScale,
                )).coerceIn(0f, 1.2f)
            val overdriveBoost = impact.overdrive * 0.24f
            val rimAlpha = (0.14f + pulse * 0.58f + overdriveBoost + _t * 0f).coerceIn(0.14f, 0.82f)
            val outerGlowAlpha = (0.06f + pulse * 0.34f + overdriveBoost * 0.6f).coerceIn(0.06f, 0.48f)

            drawRoundRect(
                color = accentColor.copy(alpha = outerGlowAlpha),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = rimCorner,
                style = rimGlowStroke,
            )
            drawRoundRect(
                color = Color.White.copy(alpha = rimAlpha * 0.55f),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = rimCorner,
                style = rimCoreStroke,
            )

            // Centered symmetrical razor-thin bottom hairline bass energy bar (2.dp flush against bottom edge).
            val barStrength =
                (maxOf(impact.bassEnergy * calmRimScale, impact.conePos.coerceAtLeast(0f) * 0.9f)).coerceIn(0f, 1f)
            if (barStrength > 0.02f) {
                val halfBarW = (w * 0.5f) * barStrength
                val barTop = h - bottomBarHeightPx
                val cx = w * 0.5f
                drawRect(
                    color = accentColor.copy(alpha = (barStrength * 0.55f).coerceIn(0f, 0.65f)),
                    topLeft = Offset(cx - halfBarW, barTop - bottomBarHeightPx * 0.5f),
                    size = Size(halfBarW * 2f, bottomBarHeightPx * 1.5f),
                )
                drawRect(
                    color = Color.White.copy(alpha = (0.35f + barStrength * 0.65f).coerceIn(0f, 1f)),
                    topLeft = Offset(cx - halfBarW, barTop),
                    size = Size(halfBarW * 2f, bottomBarHeightPx),
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ImpactV2AgslCanvas(
    shaderHolder: Any,
    imageShader: BitmapShader,
    hasImage: Boolean,
    imageWidth: Float,
    imageHeight: Float,
    impact: ImpactV2State,
    dimOverlay: Float,
    frameTick: Float,
    modifier: Modifier = Modifier,
) {
    val shader = shaderHolder as RuntimeShader
    val paint = remember(shader) { Paint() }
    Canvas(modifier = modifier) {
        val _t = frameTick
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val thump = impact.conePos.coerceAtLeast(0f) + impact.overdrive * 0.35f
        val recoilRad = (impact.recoilAngleDeg * (PI.toFloat() / 180f))
        val ghostScale = impact.ghostProgress * 0.22f

        shader.setInputShader("uImage", imageShader)
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uImageSize", imageWidth.coerceAtLeast(1f), imageHeight.coerceAtLeast(1f))
        shader.setFloatUniform("uHasImage", if (hasImage) 1f else 0f)
        shader.setFloatUniform("uSubThump", thump + _t * 0f)
        shader.setFloatUniform("uGhostScale", ghostScale)
        shader.setFloatUniform("uGhostAlpha", impact.ghostAlpha)
        shader.setFloatUniform("uGlitchPower", impact.glitchPower)
        shader.setFloatUniform("uGlitchTick", impact.glitchTick.toFloat())
        shader.setFloatUniform("uRecoilRad", recoilRad)
        shader.setFloatUniform("uShakePx", impact.shakeX, impact.shakeY)
        shader.setFloatUniform("uDimOverlay", dimOverlay)
        paint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

private fun createImpactV2Shader(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return try {
        createImpactV2ShaderApi33()
    } catch (_: Throwable) {
        null
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createImpactV2ShaderApi33(): RuntimeShader =
    RuntimeShader(IMPACT_V2_AGSL)
