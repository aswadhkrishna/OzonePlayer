/*
 * Ozone Player (2026) | Double Tap to Seek with AGSL Water Ripple Physics
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.ui.player.player_0

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.ui.haptics.LocalOzoneHaptics
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

// ── AGSL WATER RIPPLE SHADER (PHYSICAL REFRACTION DISTORTION & CREST HIGHLIGHT) ──
private const val WATER_RIPPLE_SHADER_SRC = """
    uniform shader content;
    uniform float2 size;
    uniform float4 r0;
    uniform float4 r1;
    uniform float4 r2;
    uniform float amp;
    uniform float waveLen;
    uniform float specular;

    float3 disp(float2 p, float4 r) {
        float t = r.z;
        if (t <= 0.0 || t >= 1.0) { return float3(0.0, 0.0, 0.0); }
        float2 c = float2(r.x + r.w * size.x * 0.25 * t, r.y);
        float2 d = p - c;
        float dist = length(d);
        float front = t * size.x * 0.55;
        float x = dist - front;
        float arg = x / (waveLen * 1.6);
        float env = exp(-arg * arg) * (1.0 - t) * (1.0 - t);
        float w = sin(6.2831853 * x / waveLen) * env * amp;
        float2 dir = dist > 0.001 ? (d / dist) : float2(0.0, 0.0);
        return float3(dir.x * w, dir.y * w, w);
    }

    half4 main(float2 p) {
        float3 d0 = disp(p, r0);
        float3 d1 = disp(p, r1);
        float3 d2 = disp(p, r2);
        float2 q = p + d0.xy + d1.xy + d2.xy;
        half4 color = content.eval(q);
        float w = d0.z;
        if (abs(d1.z) > abs(w)) { w = d1.z; }
        if (abs(d2.z) > abs(w)) { w = d2.z; }
        float denom = amp > 0.0001 ? amp : 1.0;
        color.rgb += half3(specular * clamp(w / denom, -1.0, 1.0));
        return color;
    }
"""

// ── DOUBLE TAP TO SEEK & WATER RIPPLE TIMING CONSTANTS ─────────────────────────
const val RIPPLE_DURATION_MS = 1000L
const val RIPPLE_DURATION_BATTERY_MS = 800L
const val RING_STAGGER_MS = 90L
const val ACCUMULATION_WINDOW_MS = 700L
const val MAX_ACTIVE_RIPPLES = 3
const val MAX_ACTIVE_RIPPLES_BATTERY = 1
const val MAX_RINGS_NORMAL = 3
const val MAX_RINGS_BATTERY_SAVER = 1
const val RADIUS_SCREEN_WIDTH_FRACTION = 0.55f
const val TRAVEL_SCREEN_WIDTH_FRACTION = 0.25f
const val STRETCH_FACTOR = 1.35f
const val STROKE_WIDTH_START_DP = 5f
const val STROKE_WIDTH_END_DP = 1f
const val ALPHA_START = 0.22f // 40% of previous 0.55f for thin subtle crest fallback
const val LABEL_FADE_IN_MS = 140
const val LABEL_FADE_OUT_MS = 240
const val WAVE_AMP_PX = 14f
const val WAVE_LEN_PX = 90f
const val SPECULAR = 0.08f

class ActiveRipple(
    val id: Long,
    val origin: Offset,
    val rootOrigin: Offset = origin,
    val isForward: Boolean,
    val progress: Animatable<Float, AnimationVector1D> = Animatable(0f),
    var job: Job? = null,
)

@Stable
class WaterRippleState {
    val activeRipples = mutableStateListOf<ActiveRipple>()
    var rippleIdCounter by mutableLongStateOf(0L)
    var isPowerSaveMode by mutableStateOf(false)
    var animationsDisabled by mutableStateOf(false)
    var animatorScale by mutableFloatStateOf(1f)
    var isSoftwareDistortionActive by mutableStateOf(false)

    private var cachedShader: RuntimeShader? = null

    fun getOrCreateShader(): RuntimeShader? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        if (cachedShader == null) {
            try {
                cachedShader = RuntimeShader(WATER_RIPPLE_SHADER_SRC)
            } catch (_: Throwable) {
                cachedShader = null
            }
        }
        return cachedShader
    }
}

val GlobalFullPlayerRippleState = WaterRippleState()

private const val RIPPLE_MESH_COLS = 28
private const val RIPPLE_MESH_ROWS = 28
private const val TWO_PI = (2.0 * PI).toFloat()

internal fun computeRippleDisplacement(
    px: Float,
    py: Float,
    width: Float,
    height: Float,
    originX: Float,
    originY: Float,
    progress: Float,
    directionSign: Float,
    amp: Float,
    waveLen: Float,
): Pair<Float, Float> {
    if (progress <= 0f || progress >= 1f || width <= 0f || height <= 0f) return 0f to 0f
    val cx = originX + directionSign * width * 0.25f * progress
    val cy = originY
    val dx = px - cx
    val dy = py - cy
    val dist = sqrt(dx * dx + dy * dy)
    val front = progress * width * 0.55f
    val x = dist - front
    val arg = x / (waveLen * 1.6f)
    val env = exp((-arg * arg).toDouble()).toFloat() * (1f - progress) * (1f - progress)
    val w = sin(TWO_PI * x / waveLen) * env * amp
    return if (dist > 0.001f) {
        (dx / dist) * w to (dy / dist) * w
    } else {
        0f to 0f
    }
}

/**
 * Applies the AGSL water ripple distortion on Android 13+ (API 33+) and a GPU-accelerated
 * bitmap-mesh wave refraction + specular wavefront highlight on Android 8-12 (API 26-32).
 * Active only while ripples are progressing; zero overhead when idle.
 */
fun Modifier.waterRippleEffect(
    rippleState: WaterRippleState?,
    amp: Float = WAVE_AMP_PX,
    waveLen: Float = WAVE_LEN_PX,
    specular: Float = SPECULAR,
): Modifier {
    if (rippleState == null) return this
    return this.composed {
        var layerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Modifier
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        layerCoords = coords
                    }
                }
                .graphicsLayer {
                    val shouldAnimate = !rippleState.animationsDisabled && rippleState.animatorScale > 0f
                    val hasActiveRipples = rippleState.activeRipples.isNotEmpty()

                    if (shouldAnimate && !rippleState.isPowerSaveMode && hasActiveRipples) {
                        val shader = rippleState.getOrCreateShader()
                        val w = size.width
                        val h = size.height
                        if (shader != null && w > 0f && h > 0f) {
                            shader.setFloatUniform("size", w, h)
                            shader.setFloatUniform("amp", amp)
                            shader.setFloatUniform("waveLen", waveLen)
                            shader.setFloatUniform("specular", specular)

                            val layerOriginInRoot = if (layerCoords?.isAttached == true) {
                                layerCoords!!.positionInRoot()
                            } else {
                                Offset.Zero
                            }

                            for (i in 0 until 3) {
                                val ripple = rippleState.activeRipples.getOrNull(i)
                                val uniformName = "r$i"
                                if (ripple != null) {
                                    val p = ripple.progress.value
                                    val dir = if (ripple.isForward) 1.0f else -1.0f
                                    val localX = ripple.rootOrigin.x - layerOriginInRoot.x
                                    val localY = ripple.rootOrigin.y - layerOriginInRoot.y
                                    shader.setFloatUniform(uniformName, localX, localY, p, dir)
                                } else {
                                    shader.setFloatUniform(uniformName, 0f, 0f, -1f, 1f)
                                }
                            }

                            // Recreate RenderEffect when uniforms change so Android RenderNode applies the update
                            renderEffect = RenderEffect
                                .createRuntimeShaderEffect(shader, "content")
                                .asComposeRenderEffect()
                        } else {
                            renderEffect = null
                        }
                    } else {
                        renderEffect = null
                    }
                }
        } else {
            val captureLayer = rememberGraphicsLayer()
            var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
            val meshVerts = remember {
                FloatArray((RIPPLE_MESH_COLS + 1) * (RIPPLE_MESH_ROWS + 1) * 2)
            }
            val meshPaint = remember {
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            }

            val shouldAnimate = !rippleState.animationsDisabled && rippleState.animatorScale > 0f
            val hasActiveRipples = rippleState.activeRipples.isNotEmpty()
            val distortEnabled = shouldAnimate && !rippleState.isPowerSaveMode && hasActiveRipples

            LaunchedEffect(distortEnabled, rippleState.rippleIdCounter) {
                if (!distortEnabled) {
                    capturedBitmap = null
                    rippleState.isSoftwareDistortionActive = false
                    return@LaunchedEffect
                }
                if (capturedBitmap == null) {
                    withFrameNanos { }
                    if (captureLayer.size.width > 0 && captureLayer.size.height > 0) {
                        val raw = runCatching { captureLayer.toImageBitmap().asAndroidBitmap() }.getOrNull()
                        val safe = if (raw != null && !raw.isRecycled) {
                            if (raw.config == Bitmap.Config.HARDWARE) {
                                runCatching { raw.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                            } else {
                                raw
                            }
                        } else {
                            null
                        }
                        if (safe != null) {
                            capturedBitmap = safe
                            rippleState.isSoftwareDistortionActive = true
                        }
                    }
                }
            }

            DisposableEffect(Unit) {
                onDispose {
                    capturedBitmap = null
                    rippleState.isSoftwareDistortionActive = false
                }
            }

            Modifier
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        layerCoords = coords
                    }
                }
                .drawWithContent {
                    if (!distortEnabled) {
                        drawContent()
                        return@drawWithContent
                    }
                    val bmp = capturedBitmap?.takeIf { !it.isRecycled }
                    if (bmp == null) {
                        captureLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(captureLayer)
                        return@drawWithContent
                    }

                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) {
                        drawContent()
                        return@drawWithContent
                    }

                    val layerOriginInRoot = if (layerCoords?.isAttached == true) {
                        layerCoords!!.positionInRoot()
                    } else {
                        Offset.Zero
                    }
                    val active = rippleState.activeRipples
                    val rippleCount = active.size.coerceAtMost(3)

                    var vIdx = 0
                    for (iy in 0..RIPPLE_MESH_ROWS) {
                        val ny = iy.toFloat() / RIPPLE_MESH_ROWS
                        val py = ny * h
                        val edgeY = if (iy == 0 || iy == RIPPLE_MESH_ROWS) 0f else (ny * (1f - ny) * 4f).coerceIn(0f, 1f)
                        for (ix in 0..RIPPLE_MESH_COLS) {
                            val nx = ix.toFloat() / RIPPLE_MESH_COLS
                            val px = nx * w
                            val edgeX = if (ix == 0 || ix == RIPPLE_MESH_COLS) 0f else (nx * (1f - nx) * 4f).coerceIn(0f, 1f)
                            val borderPin = edgeX * edgeY

                            var dispX = 0f
                            var dispY = 0f
                            for (rIdx in 0 until rippleCount) {
                                val r = active[rIdx]
                                val dir = if (r.isForward) 1.0f else -1.0f
                                val localX = r.rootOrigin.x - layerOriginInRoot.x
                                val localY = r.rootOrigin.y - layerOriginInRoot.y
                                val (dx, dy) = computeRippleDisplacement(
                                    px = px,
                                    py = py,
                                    width = w,
                                    height = h,
                                    originX = localX,
                                    originY = localY,
                                    progress = r.progress.value,
                                    directionSign = dir,
                                    amp = amp,
                                    waveLen = waveLen,
                                )
                                dispX += dx
                                dispY += dy
                            }
                            meshVerts[vIdx++] = (px - dispX * borderPin).coerceIn(0f, w)
                            meshVerts[vIdx++] = (py - dispY * borderPin).coerceIn(0f, h)
                        }
                    }

                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.save()
                        val sx = w / bmp.width.toFloat().coerceAtLeast(1f)
                        val sy = h / bmp.height.toFloat().coerceAtLeast(1f)
                        // Scale vertex coordinates into bitmap pixel space, then draw scaled to layer bounds
                        canvas.nativeCanvas.scale(sx, sy)
                        if (sx != 1f || sy != 1f) {
                            var i = 0
                            while (i < meshVerts.size) {
                                meshVerts[i] /= sx
                                meshVerts[i + 1] /= sy
                                i += 2
                            }
                        }
                        canvas.nativeCanvas.drawBitmapMesh(
                            bmp,
                            RIPPLE_MESH_COLS,
                            RIPPLE_MESH_ROWS,
                            meshVerts,
                            0,
                            null,
                            0,
                            meshPaint,
                        )
                        canvas.nativeCanvas.restore()
                    }

                    // Specular crest highlight matching the AGSL shader's crest shimmer
                    for (rIdx in 0 until rippleCount) {
                        val r = active[rIdx]
                        val p = r.progress.value
                        if (p <= 0f || p >= 1f) continue
                        val dir = if (r.isForward) 1.0f else -1.0f
                        val localX = (r.rootOrigin.x - layerOriginInRoot.x) + dir * w * 0.25f * p
                        val localY = r.rootOrigin.y - layerOriginInRoot.y
                        val front = p * w * 0.55f
                        val crestAlpha = ((1f - p) * (1f - p) * specular * 2.2f).coerceIn(0f, 0.24f)
                        if (front > 2f && crestAlpha > 0.005f) {
                            drawCircle(
                                color = Color.White.copy(alpha = crestAlpha),
                                radius = front,
                                center = Offset(localX, localY),
                                style = Stroke(width = (waveLen * 0.22f).coerceAtLeast(4f)),
                                blendMode = BlendMode.Plus,
                            )
                        }
                    }
                }
        }
    }
}

/**
 * DoubleTapSeekOverlay handles double-tap seek detection, label accumulation,
 * and initiates physical water ripples driven by [rippleState].
 * Displays plain bold white "+10" / "-10" text. Thin white rings are drawn ONLY
 * as fallback when the AGSL runtime shader cannot run (below Android 13, or battery saver on).
 */
@Composable
fun DoubleTapSeekOverlay(
    durationMs: Long,
    positionFlow: StateFlow<Long>,
    onSeek: (Float) -> Unit,
    likeBurstState: LikeBurstState,
    isLiked: Boolean,
    onLike: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    seekStepSeconds: Int = 10,
    rippleState: WaterRippleState = GlobalFullPlayerRippleState,
    content: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalOzoneHaptics.current
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    val currentIsLiked by rememberUpdatedState(isLiked)
    val currentOnLike by rememberUpdatedState(onLike)

    // ── Reduced Motion & Battery Saver Observers ───────────────────────────────
    val animationsDisabled = LocalAnimationsDisabled.current
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    var isPowerSaveMode by remember { mutableStateOf(powerManager?.isPowerSaveMode == true) }

    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                isPowerSaveMode = powerManager?.isPowerSaveMode == true
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        context.registerReceiver(receiver, filter)
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {}
        }
    }

    var animatorScale by remember {
        mutableFloatStateOf(
            try {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                )
            } catch (_: Exception) {
                1f
            }
        )
    }

    // Sync environment state to the active ripple controller
    rippleState.isPowerSaveMode = isPowerSaveMode
    rippleState.animationsDisabled = animationsDisabled
    rippleState.animatorScale = animatorScale

    // ── Accumulation State ─────────────────────────────────────────────────────
    var isAccumulating by remember { mutableStateOf(false) }
    var accumulatedSeconds by remember { mutableIntStateOf(0) }
    var activeIsForward by remember { mutableStateOf(true) }
    var lastTapTimestampMs by remember { mutableLongStateOf(0L) }
    var targetSeekPositionMs by remember { mutableLongStateOf(-1L) }

    val labelAlpha = remember { Animatable(0f) }
    var labelFadeJob by remember { mutableStateOf<Job?>(null) }
    var accumulationTimerJob by remember { mutableStateOf<Job?>(null) }

    val startStrokePx = with(density) { STROKE_WIDTH_START_DP.dp.toPx() }
    val endStrokePx = with(density) { STROKE_WIDTH_END_DP.dp.toPx() }

    var overlayCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    fun triggerSeekAndRipple(offset: Offset, rootOffset: Offset, isRightSide: Boolean) {
        val now = System.currentTimeMillis()
        val isWindowActive = isAccumulating && (now - lastTapTimestampMs <= ACCUMULATION_WINDOW_MS)
        lastTapTimestampMs = now

        val isSameDirection = (isRightSide == activeIsForward)
        if (!isWindowActive || !isSameDirection) {
            isAccumulating = true
            activeIsForward = isRightSide
            accumulatedSeconds = seekStepSeconds
            targetSeekPositionMs = -1L
        } else {
            accumulatedSeconds += seekStepSeconds
        }

        haptics.segmentTick()

        val basePos = if (targetSeekPositionMs >= 0L) targetSeekPositionMs else positionFlow.value
        val stepMs = seekStepSeconds * 1000L
        val deltaMs = if (activeIsForward) stepMs else -stepMs
        val newPos = (basePos + deltaMs).coerceIn(0L, durationMs)
        targetSeekPositionMs = newPos
        onSeek(newPos.toFloat())

        val shouldAnimate = !animationsDisabled && animatorScale > 0f
        if (shouldAnimate) {
            val maxRipples = if (isPowerSaveMode) MAX_ACTIVE_RIPPLES_BATTERY else MAX_ACTIVE_RIPPLES
            val ripple = ActiveRipple(
                id = ++rippleState.rippleIdCounter,
                origin = offset,
                rootOrigin = rootOffset,
                isForward = activeIsForward
            )

            if (rippleState.activeRipples.size >= maxRipples) {
                val oldest = rippleState.activeRipples.removeAt(0)
                oldest.job?.cancel()
            }
            rippleState.activeRipples.add(ripple)

            val duration = if (isPowerSaveMode) RIPPLE_DURATION_BATTERY_MS else RIPPLE_DURATION_MS
            ripple.job = coroutineScope.launch {
                ripple.progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = duration.toInt(),
                        easing = LinearEasing
                    )
                )
                rippleState.activeRipples.remove(ripple)
            }
        }

        labelFadeJob?.cancel()
        labelFadeJob = coroutineScope.launch {
            labelAlpha.animateTo(1f, tween(LABEL_FADE_IN_MS))
        }

        accumulationTimerJob?.cancel()
        accumulationTimerJob = coroutineScope.launch {
            delay(ACCUMULATION_WINDOW_MS)
            isAccumulating = false
            targetSeekPositionMs = -1L
            labelAlpha.animateTo(0f, tween(LABEL_FADE_OUT_MS))
            accumulatedSeconds = 0
        }
    }

    Box(modifier = modifier) {
        if (content != null) {
            content()
        }

        // Overlay layer: Gestures & Crisp bold text & Thin white rings
        if (enabled || onLike != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { overlayCoordinates = it }
                    .pointerInput(enabled, durationMs, seekStepSeconds, likeBurstState) {
                        detectTapGestures(
                        onDoubleTap = { offset ->
                            val leftZoneEnd = size.width * 0.30f
                            val rightZoneStart = size.width * 0.70f
                            if (offset.x >= leftZoneEnd && offset.x < rightZoneStart) {
                                likeBurstState.trigger(offset)
                                if (currentOnLike != null && likeBurstState.shouldDispatchLike(currentIsLiked)) {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnLike?.invoke()
                                }
                            } else {
                                if (!enabled || durationMs <= 0L) return@detectTapGestures
                                val isRightSide = offset.x >= rightZoneStart
                                val rootOffset = if (overlayCoordinates?.isAttached == true) {
                                    overlayCoordinates!!.positionInRoot() + offset
                                } else {
                                    offset
                                }
                                triggerSeekAndRipple(offset, rootOffset, isRightSide)
                            }
                        },
                        onTap = { offset ->
                            if (!enabled || durationMs <= 0L) return@detectTapGestures
                            val now = System.currentTimeMillis()
                            val isWindowActive = isAccumulating && (now - lastTapTimestampMs <= ACCUMULATION_WINDOW_MS)
                            if (!isWindowActive) return@detectTapGestures

                            val isRightSide = offset.x >= (size.width / 2f)
                            val rootOffset = if (overlayCoordinates?.isAttached == true) {
                                overlayCoordinates!!.positionInRoot() + offset
                            } else {
                                offset
                            }
                            triggerSeekAndRipple(offset, rootOffset, isRightSide)
                        }
                    )
                }
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                val canvasWidth = size.width
                val canvasHeight = size.height
                if (canvasWidth <= 0f || canvasHeight <= 0f) return@Canvas

                // Ring overlay is drawn ONLY as fallback when neither AGSL shader nor software mesh ripple is active
                val isShaderSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                val isShaderActive = isShaderSupported && !isPowerSaveMode && !animationsDisabled && animatorScale > 0f
                val isMeshActive = rippleState.isSoftwareDistortionActive && !isPowerSaveMode && !animationsDisabled && animatorScale > 0f
                val shouldDrawRings = !animationsDisabled && animatorScale > 0f && !isShaderActive && !isMeshActive
                if (shouldDrawRings) {
                    val screenWidth = context.resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(canvasWidth)
                    val maxRadius = screenWidth * RADIUS_SCREEN_WIDTH_FRACTION
                    val maxTravel = screenWidth * TRAVEL_SCREEN_WIDTH_FRACTION
                    val ringCount = if (isPowerSaveMode) MAX_RINGS_BATTERY_SAVER else MAX_RINGS_NORMAL
                    val duration = (if (isPowerSaveMode) RIPPLE_DURATION_BATTERY_MS else RIPPLE_DURATION_MS).toFloat()
                    val staggerFraction = RING_STAGGER_MS.toFloat() / duration

                    for (ripple in rippleState.activeRipples) {
                        val directionX = if (ripple.isForward) 1f else -1f
                        val masterP = ripple.progress.value
                        if (masterP <= 0f || masterP >= 1f) continue

                        for (ringIdx in 0 until ringCount) {
                            val staggerOffset = ringIdx * staggerFraction
                            val p = ((masterP - staggerOffset) / (1f - staggerOffset)).coerceIn(0f, 1f)
                            if (p <= 0f || p >= 1f) continue

                            val centerX = ripple.origin.x + (p * maxTravel * directionX)
                            val centerY = ripple.origin.y
                            val radius = p * maxRadius
                            val radiusX = radius * STRETCH_FACTOR
                            val radiusY = radius

                            val strokeWidth = startStrokePx + p * (endStrokePx - startStrokePx)
                            val quadraticFalloff = (1f - p) * (1f - p)
                            val alpha = (ALPHA_START * quadraticFalloff).coerceIn(0f, 1f)

                            if (alpha > 0.005f && strokeWidth > 0.1f && radius > 0.5f) {
                                drawOval(
                                    color = Color.White.copy(alpha = alpha),
                                    topLeft = Offset(centerX - radiusX, centerY - radiusY),
                                    size = Size(radiusX * 2f, radiusY * 2f),
                                    style = Stroke(width = strokeWidth)
                                )
                                }
                            }
                        }
                    }
                }

                // Plain +10 / -10 text (no chevrons, no pill, no border/outline, white bold)
                val currentLabelAlpha = labelAlpha.value
                if (currentLabelAlpha > 0.01f && accumulatedSeconds > 0) {
                    val text = if (activeIsForward) "+$accumulatedSeconds" else "-$accumulatedSeconds"

                    val textStyle = TextStyle(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = currentLabelAlpha)
                    )

                    val textResult = textMeasurer.measure(
                        text = AnnotatedString(text),
                        style = textStyle
                    )

                    val textWidth = textResult.size.width.toFloat()
                    val textHeight = textResult.size.height.toFloat()

                    val targetCenterX = if (activeIsForward) canvasWidth * 0.75f else canvasWidth * 0.25f
                    val targetCenterY = canvasHeight * 0.5f

                    val textLeft = targetCenterX - (textWidth / 2f)
                    val textTop = targetCenterY - (textHeight / 2f)

                    drawText(
                        textLayoutResult = textResult,
                        topLeft = Offset(textLeft, textTop),
                        color = Color.White.copy(alpha = currentLabelAlpha)
                    )
                }
            }
        }
        }

        LikeBurstLayer(
            state = likeBurstState,
            reducedMotion = animationsDisabled || animatorScale <= 0f || isPowerSaveMode,
            modifier = Modifier.matchParentSize(),
        )
    }
}
