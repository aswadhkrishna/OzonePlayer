/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.media.FaceDetector
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.ui.component.lyrics.rememberIsBluetoothAudioOutput

private const val FACE_SCAN_SIZE = 256
private const val MAX_FACE_SLOTS = 4
private const val LIVING_PAUSE_DECEL_SECONDS = 0.45f
private const val LIVING_PLAY_ACCEL_SECONDS = 0.30f

private data class FaceLockRect(
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
)

private val EMPTY_FACE_LOCK = FaceLockRect(0f, 0f, 0f, 0f)

private data class PreparedLivingArtwork(
    val bitmap: Bitmap,
    val faces: List<FaceLockRect>,
)

// Hardware-accelerated Face-Locked Cinemagraph AGSL shader (API 33+):
// - True CENTER_CROP aspect-fill with subtle cinema breath zoom (>= 1.018)
// - Face core lock (uFace0..uFace3) + hair rim freedom
// - Poster typography & solid-banner protection mask
// - Divergence-free analytic curl-noise breeze (hair, clouds, foliage, mist)
// - Subtle reflective water ripple & moving sunlight shimmer
// - 100% authentic original artwork colors (ZERO chromatic split, ZERO scanlines, ZERO vignette)
private const val LIVING_ARTWORK_AGSL = """
uniform shader uImage;
uniform float2 uResolution;
uniform float2 uImageSize;
uniform float uTime;
uniform float uAmp;
uniform float uMelody;
uniform float uSubBass;
uniform float4 uFace0;
uniform float4 uFace1;
uniform float4 uFace2;
uniform float4 uFace3;

half4 sampleImgClamped(float2 px) {
    float2 hi = max(uImageSize - float2(1.0), float2(1.0));
    return uImage.eval(clamp(px, float2(1.0), hi));
}

float lumaOf(half3 c) {
    return dot(float3(c), float3(0.299, 0.587, 0.114));
}

float faceMaskFactor(float2 uv, float4 f) {
    if (f.z <= 0.001) return 1.0;
    float2 dVec = (uv - f.xy) / max(f.zw, float2(0.02));
    float d = length(dVec);
    return smoothstep(0.88, 1.55, d);
}

// Smooth divergence-free analytic curl noise from 2 trig wave potentials.
float2 curlBreeze(float2 uv, float t) {
    float x1 = uv.x * 4.4 + t * 0.42;
    float y1 = uv.y * 4.1 - t * 0.34;
    float vx1 = -cos(y1) * sin(x1 * 0.9);
    float vy1 =  sin(x1) * cos(y1 * 0.85);

    float x2 = uv.x * 8.6 - t * 0.62;
    float y2 = uv.y * 7.8 + t * 0.51;
    float vx2 = -cos(y2 + sin(x2) * 0.6) * 0.42;
    float vy2 =  cos(x2 + sin(y2) * 0.6) * 0.42;

    return float2(vx1 + vx2, vy1 + vy2);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 img = max(uImageSize, float2(1.0));
    float2 uv = fragCoord / res;

    // Exact CENTER_CROP aspect-fill UV mapping + gentle cinema breath zoom.
    float viewAspect = res.x / res.y;
    float imgAspect = img.x / img.y;
    float2 cropScale = float2(1.0);
    if (viewAspect > imgAspect) {
        cropScale.y = imgAspect / max(viewAspect, 0.01);
    } else {
        cropScale.x = viewAspect / max(imgAspect, 0.01);
    }
    float breathZoom = 1.018 + uAmp * (sin(uTime * 0.45) * 0.012 + uMelody * 0.014);
    float2 imgUv = (uv - float2(0.5)) * (cropScale / max(breathZoom, 0.5)) + float2(0.5);
    float2 basePx = imgUv * img;

    // Smart Motion Protection Mask:
    // 1) Face core lock (eyes, nose, mouth, jaw stay 100% locked; outer hair moves freely).
    float motionMask = 1.0;
    motionMask *= faceMaskFactor(imgUv, uFace0);
    motionMask *= faceMaskFactor(imgUv, uFace1);
    motionMask *= faceMaskFactor(imgUv, uFace2);
    motionMask *= faceMaskFactor(imgUv, uFace3);

    // 2) Soft border guard to prevent edge seam stretching.
    float edgeX = smoothstep(0.0, 0.035, uv.x) * smoothstep(1.0, 0.965, uv.x);
    float edgeY = smoothstep(0.0, 0.035, uv.y) * smoothstep(1.0, 0.965, uv.y);
    motionMask *= edgeX * edgeY;

    // 3) Poster typography & solid-banner protection (compare wide vs sharp local gradient).
    half4 c0 = sampleImgClamped(basePx);
    float l0 = lumaOf(c0.rgb);
    float lW1 = lumaOf(sampleImgClamped(basePx + float2(6.0, 0.0)).rgb);
    float lW2 = lumaOf(sampleImgClamped(basePx - float2(6.0, 0.0)).rgb);
    float lW3 = lumaOf(sampleImgClamped(basePx + float2(0.0, 6.0)).rgb);
    float lW4 = lumaOf(sampleImgClamped(basePx - float2(0.0, 6.0)).rgb);
    float wideVar = abs(lW1 - lW2) + abs(lW3 - lW4);

    float lN1 = lumaOf(sampleImgClamped(basePx + float2(1.5, 0.0)).rgb);
    float lN2 = lumaOf(sampleImgClamped(basePx - float2(1.5, 0.0)).rgb);
    float lN3 = lumaOf(sampleImgClamped(basePx + float2(0.0, 1.5)).rgb);
    float lN4 = lumaOf(sampleImgClamped(basePx - float2(0.0, 1.5)).rgb);
    float sharpStep = abs(lN1 - lN2) + abs(lN3 - lN4);

    float isSolidBanner = smoothstep(0.02, 0.08, wideVar);
    float isHardText = 1.0 - smoothstep(0.18, 0.52, sharpStep);
    motionMask *= mix(0.22, 1.0, isSolidBanner) * mix(0.32, 1.0, isHardText);

    // Density-independent displacement scale.
    float resScale = min(img.x, img.y) / 420.0;
    float2 curl = curlBreeze(imgUv, uTime * 0.85);
    float breezePx = (3.4 + (uMelody * 1.2 + uSubBass * 0.6)) * resScale;
    float2 breezeDisp = curl * breezePx;

    // Layer 2: Reflective water ripple & soft sunlight shimmer in bright middle-to-lower band.
    float bandWeight = smoothstep(0.38, 0.68, imgUv.y) * smoothstep(1.0, 0.88, imgUv.y);
    float brightWeight = smoothstep(0.46, 0.82, l0);
    float horizDetail = smoothstep(0.02, 0.14, abs(lN1 - lN2));
    float waterWeight = bandWeight * brightWeight * (0.45 + 0.55 * horizDetail) * motionMask;
    float rippleX = sin(imgUv.y * 58.0 - uTime * 2.1 + curl.x * 3.0) * waterWeight * (2.6 * resScale);

    float2 finalDisp = (breezeDisp * motionMask + float2(rippleX, 0.0)) * uAmp;
    half4 color = sampleImgClamped(basePx + finalDisp);

    // Whisper-soft sunlight / specular shimmer on reflective water highlights.
    float glint = pow(max(0.0, sin(imgUv.x * 26.0 + uTime * 1.4) * cos(imgUv.y * 34.0 - uTime * 1.8)), 6.0);
    float shimmer = waterWeight * glint * (0.045 + uMelody * 0.055) * uAmp;
    float3 outRgb = clamp(float3(color.rgb) + float3(shimmer), float3(0.0), float3(1.0));

    // 100% authentic original artwork colors — single unified sample, zero grading distortion.
    return half4(outRgb, 1.0);
}
"""

private class LivingArtworkAnimState {
    var lastFrameNanos: Long = 0L
    var clockSeconds: Float = 0f
    var motionSpeed: Float = 0f
    var smoothMelody: Float = 0.22f
    var smoothSubBass: Float = 0.10f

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
 * Offline 60fps GPU **Living Artwork** cinemagraph engine for the main Now Playing cover card.
 *
 * - Pure AOSP `android.media.FaceDetector` (100% FOSS + GMS compatible, zero ML Kit).
 * - Preserves 100% authentic artwork colors (zero chromatic split, zero scanlines, zero vignette).
 * - Zero impact on ExoPlayer `AudioOffload` (reads [OzoneAudioEnergyBus] opportunistically).
 * - Pointer-transparent: never intercepts swipes, taps, or long-presses on the cover card.
 */
@Composable
internal fun LivingArtworkView(
    artworkUrl: String?,
    isPlaying: Boolean,
    isActivePage: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled || !isActivePage || artworkUrl.isNullOrBlank()) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val isBluetoothOutput = rememberIsBluetoothAudioOutput()
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestIsActivePage = rememberUpdatedState(isActivePage)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)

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

    // Load software-safe ARGB_8888 Bitmap + run one-shot background FaceDetector scan.
    var prepared by remember(artworkUrl) { mutableStateOf<PreparedLivingArtwork?>(null) }
    LaunchedEffect(artworkUrl) {
        val result =
            withContext(Dispatchers.IO) {
                try {
                    val request =
                        ImageRequest.Builder(context)
                            .data(artworkUrl)
                            .size(768)
                            .allowHardware(false)
                            .build()
                    val raw = context.imageLoader.execute(request).image?.toBitmap() ?: return@withContext null
                    val argb =
                        if (raw.config != Bitmap.Config.ARGB_8888) {
                            raw.copy(Bitmap.Config.ARGB_8888, false)
                        } else {
                            raw
                        }
                    val faces =
                        withContext(Dispatchers.Default) {
                            detectFacesNormalized(argb)
                        }
                    PreparedLivingArtwork(bitmap = argb, faces = faces)
                } catch (_: Throwable) {
                    null
                }
            }
        prepared = result
    }

    val fadeInAlpha by animateFloatAsState(
        targetValue = if (prepared != null) 1f else 0f,
        animationSpec = tween(durationMillis = 280),
        label = "LivingArtworkFadeIn",
    )

    val animState = remember { LivingArtworkAnimState() }
    var frameTick by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, isActivePage, isLifecycleResumed, enabled, animationsDisabled) {
        if (animationsDisabled || !isLifecycleResumed || !enabled) {
            animState.forceStop()
            return@LaunchedEffect
        }
        val shouldRun = isPlaying && isActivePage
        if (!shouldRun && animState.motionSpeed <= 0.001f) {
            animState.forceStop()
            return@LaunchedEffect
        }

        animState.onLoopStart()
        while (true) {
            val keepGoing =
                withFrameNanos { frameNanos ->
                    val dt = animState.computeDt(frameNanos)
                    val targetSpeed =
                        if (latestIsPlaying.value && latestIsActivePage.value && !latestAnimationsDisabled.value) 1f
                        else 0f
                    val rate =
                        if (targetSpeed > animState.motionSpeed) 1f / LIVING_PLAY_ACCEL_SECONDS
                        else 1f / LIVING_PAUSE_DECEL_SECONDS
                    animState.motionSpeed =
                        if (animState.motionSpeed < targetSpeed) {
                            (animState.motionSpeed + dt * rate).coerceAtMost(targetSpeed)
                        } else {
                            (animState.motionSpeed - dt * rate).coerceAtLeast(targetSpeed)
                        }
                    animState.clockSeconds += dt * animState.motionSpeed

                    // Opportunistically read audio energy — NEVER forces AudioOffload off!
                    val snap = OzoneAudioEnergyBus.readSnapshot(SystemClock.elapsedRealtime(), isBluetoothOutput)
                    val targetMel: Float
                    val targetSub: Float
                    if (snap.isLive) {
                        targetMel = snap.melodyEnergy
                        targetSub = snap.subBass
                    } else {
                        targetMel = 0.22f + 0.14f * sin(animState.clockSeconds * 0.55f)
                        targetSub = 0.10f + 0.06f * cos(animState.clockSeconds * 0.42f)
                    }
                    animState.smoothMelody += (targetMel - animState.smoothMelody) * (1f - exp(-dt / 0.22f))
                    animState.smoothSubBass += (targetSub - animState.smoothSubBass) * (1f - exp(-dt / 0.18f))

                    frameTick = animState.clockSeconds + animState.motionSpeed * 0.0001f
                    targetSpeed > 0f || animState.motionSpeed > 0.001f
                }
            if (!keepGoing) {
                animState.forceStop()
                break
            }
        }
    }

    val cur = prepared ?: return
    val shaderHolder = remember { createLivingArtworkShader() }
    val bitmapShader =
        remember(cur.bitmap) {
            BitmapShader(cur.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
    val f0 = cur.faces.getOrElse(0) { EMPTY_FACE_LOCK }
    val f1 = cur.faces.getOrElse(1) { EMPTY_FACE_LOCK }
    val f2 = cur.faces.getOrElse(2) { EMPTY_FACE_LOCK }
    val f3 = cur.faces.getOrElse(3) { EMPTY_FACE_LOCK }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fadeInAlpha },
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
            LivingArtworkAgslCanvas(
                shaderHolder = shaderHolder,
                imageShader = bitmapShader,
                imageWidth = cur.bitmap.width.toFloat(),
                imageHeight = cur.bitmap.height.toFloat(),
                animState = animState,
                f0 = f0,
                f1 = f1,
                f2 = f2,
                f3 = f3,
                frameTick = frameTick,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // API < 33 subtle breathing scale + gentle micro-pan fallback.
            val fallbackBmp = remember(cur.bitmap) { cur.bitmap.asImageBitmap() }
            val panPx = with(density) { 3.dp.toPx() }
            Image(
                bitmap = fallbackBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val _t = frameTick
                            val s = 1.0f + animState.motionSpeed * (0.016f + 0.016f * sin(animState.clockSeconds * 0.45f))
                            scaleX = s + _t * 0f
                            scaleY = s
                            translationX = panPx * animState.motionSpeed * sin(animState.clockSeconds * 0.35f)
                            translationY = panPx * animState.motionSpeed * cos(animState.clockSeconds * 0.28f)
                        },
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LivingArtworkAgslCanvas(
    shaderHolder: Any,
    imageShader: BitmapShader,
    imageWidth: Float,
    imageHeight: Float,
    animState: LivingArtworkAnimState,
    f0: FaceLockRect,
    f1: FaceLockRect,
    f2: FaceLockRect,
    f3: FaceLockRect,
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
        shader.setFloatUniform("uTime", animState.clockSeconds + _tick * 0f)
        shader.setFloatUniform("uAmp", animState.motionSpeed)
        shader.setFloatUniform("uMelody", animState.smoothMelody)
        shader.setFloatUniform("uSubBass", animState.smoothSubBass)
        shader.setFloatUniform("uFace0", f0.cx, f0.cy, f0.rx, f0.ry)
        shader.setFloatUniform("uFace1", f1.cx, f1.cy, f1.rx, f1.ry)
        shader.setFloatUniform("uFace2", f2.cx, f2.cy, f2.rx, f2.ry)
        shader.setFloatUniform("uFace3", f3.cx, f3.cy, f3.rx, f3.ry)
        paint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

/**
 * One-shot AOSP [FaceDetector] scan on a temporary even-width 256x256 RGB_565 bitmap.
 * Always recycles the temporary bitmap cleanly in `finally`.
 */
private fun detectFacesNormalized(source: Bitmap): List<FaceLockRect> {
    val rgb565 = Bitmap.createBitmap(FACE_SCAN_SIZE, FACE_SCAN_SIZE, Bitmap.Config.RGB_565)
    return try {
        val canvas = AndroidCanvas(rgb565)
        canvas.drawBitmap(
            source,
            Rect(0, 0, source.width, source.height),
            Rect(0, 0, FACE_SCAN_SIZE, FACE_SCAN_SIZE),
            null,
        )
        val faces = arrayOfNulls<FaceDetector.Face>(MAX_FACE_SLOTS)
        val found = FaceDetector(FACE_SCAN_SIZE, FACE_SCAN_SIZE, MAX_FACE_SLOTS).findFaces(rgb565, faces)
        val mid = PointF()
        val results = ArrayList<FaceLockRect>(found.coerceAtLeast(0))
        for (i in 0 until found) {
            val face = faces[i] ?: continue
            if (face.confidence() < 0.35f) continue
            face.getMidPoint(mid)
            val eyesDist = face.eyesDistance()
            val cx = (mid.x / FACE_SCAN_SIZE.toFloat()).coerceIn(0f, 1f)
            val cy = ((mid.y + eyesDist * 0.18f) / FACE_SCAN_SIZE.toFloat()).coerceIn(0f, 1f)
            val rx = (eyesDist * 0.92f / FACE_SCAN_SIZE.toFloat()).coerceIn(0.05f, 0.28f)
            val ry = (eyesDist * 1.18f / FACE_SCAN_SIZE.toFloat()).coerceIn(0.07f, 0.36f)
            results += FaceLockRect(cx = cx, cy = cy, rx = rx, ry = ry)
        }
        results
    } catch (_: Throwable) {
        emptyList()
    } finally {
        if (!rgb565.isRecycled) rgb565.recycle()
    }
}

private fun createLivingArtworkShader(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return createLivingArtworkShaderApi33()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLivingArtworkShaderApi33(): RuntimeShader? =
    runCatching { RuntimeShader(LIVING_ARTWORK_AGSL) }.getOrNull()
