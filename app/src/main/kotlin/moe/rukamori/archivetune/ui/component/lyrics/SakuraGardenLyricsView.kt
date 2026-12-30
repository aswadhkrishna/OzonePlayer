/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.graphics.BlurMaskFilter
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalAnimationsDisabled

internal val SakuraDefaultBgTop = Color(0xFF0A0B10)
internal val SakuraDefaultBgBottom = Color(0xFF16151E)
internal val SakuraDefaultTextInk = Color(0xFFF7F4F0)
internal val SakuraDefaultPetalTint = Color(0xFFFFD6E6)
private val SakuraHankoColor = Color(0xFFC83E37)
private val SakuraStamenGold = Color(0xFFF5D08A)
private val SakuraFireflyCore = Color(0xFFFFE29A)
private val SakuraBranchDark = Color(0xFF1D1419)
private val SakuraBranchRim = Color(0xFF3E2D36)
private val SakuraLocaleJa = LocaleList("ja")

private data class SakuraPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val textInk: Color,
    val petalPrimary: Color,
    val petalHighlight: Color,
    val glowColor: Color,
    val glowAlpha: Float,
)

private val SakuraShrineDuskPalette =
    SakuraPalette(
        bgTop = Color(0xFF1B1217),
        bgBottom = Color(0xFF2A1A22),
        textInk = Color(0xFFFAF3E8),
        petalPrimary = Color(0xFFFFD8E2),
        petalHighlight = Color(0xFFFFF5F0),
        glowColor = Color(0xFFFFE4CF),
        glowAlpha = 0.13f,
    )

private val SakuraMoonlitIndigoPalette =
    SakuraPalette(
        bgTop = Color(0xFF0D1422),
        bgBottom = Color(0xFF18243A),
        textInk = Color(0xFFF5F2EE),
        petalPrimary = Color(0xFFFFE1EC),
        petalHighlight = Color(0xFFFFFFFF),
        glowColor = Color(0xFFDCE8FF),
        glowAlpha = 0.14f,
    )

private val SakuraMidnightSumiPalette =
    SakuraPalette(
        bgTop = SakuraDefaultBgTop,
        bgBottom = SakuraDefaultBgBottom,
        textInk = SakuraDefaultTextInk,
        petalPrimary = SakuraDefaultPetalTint,
        petalHighlight = Color(0xFFFFF4F8),
        glowColor = Color(0xFFFFE8F1),
        glowAlpha = 0.12f,
    )

private fun resolveSakuraPalette(accentColor: Color?): SakuraPalette {
    if (accentColor == null) return SakuraMidnightSumiPalette
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(accentColor.toArgb(), hsv)
    val hue = hsv[0]
    val sat = hsv[1]
    val value = hsv[2]
    if (sat < 0.22f || value < 0.18f) return SakuraMidnightSumiPalette
    return when {
        hue < 65f || hue >= 310f -> SakuraShrineDuskPalette
        hue in 140f..280f -> SakuraMoonlitIndigoPalette
        else -> SakuraMidnightSumiPalette
    }
}

private const val SAKURA_LAYER_FAR = 0
private const val SAKURA_LAYER_MID = 1
private const val SAKURA_LAYER_BOKEH = 2

private class SakuraPetal {
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var sizePx: Float = 10f
    var alpha: Float = 0.5f
    var layer: Int = SAKURA_LAYER_MID
    var yaw: Float = 0f
    var pitch: Float = 0f
    var roll: Float = 0f
    var yawSpeed: Float = 0f
    var pitchSpeed: Float = 0f
    var rollSpeed: Float = 0f
    var swayPhase: Float = 0f
    var swayAmp: Float = 12f
    var tintMix: Float = 0f
    var active: Boolean = true
    var life: Float = 0f
    var maxLife: Float = 0f
    var perchTimer: Float = 0f
}

private class SakuraFirefly {
    var x: Float = 0f
    var y: Float = 0f
    var vy: Float = 0f
    var radiusPx: Float = 2f
    var phase: Float = 0f
    var swayFreq: Float = 1f
    var swayAmp: Float = 10f
}

private class SakuraRng(seed: Long) {
    private var state: Int = (seed.toInt() xor 0x6D2B79F5)

    fun nextFloat(): Float {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
        val res = (t xor (t ushr 14)) ushr 0
        return res / 4294967296f
    }

    fun range(min: Float, max: Float): Float = min + (max - min) * nextFloat()
}

private class SakuraSimulationState(
    isInline: Boolean,
) {
    val petalCount = if (isInline) 18 else 34
    val burstCount = 8
    val fireflyCount = if (isInline) 4 else 7

    val petals = Array(petalCount) { SakuraPetal() }
    val burstPetals = Array(burstCount) { SakuraPetal().apply { active = false } }
    val fireflies = Array(fireflyCount) { SakuraFirefly() }
    val rng = SakuraRng(0x5A4B5552L)

    var initialized = false
    var viewportW = 0f
    var viewportH = 0f
    var clockSec = 0f
    var windGustX = 0f
    var windGustY = 0f
    var nextPerchCooldown = 5.4f
    var perchActive = false
    var burstCursor = 0
    var motionScale = 1f

    // Pre-allocated blossom anchor positions (x, y pairs in viewport px) for respawning.
    val blossomAnchorsX = FloatArray(7)
    val blossomAnchorsY = FloatArray(7)
    var blossomCount = if (isInline) 4 else 7

    // Pre-allocated static washi fiber line coords (x1, y1, x2, y2, alpha) * 18.
    val fiberCount = 18
    val fiberData = FloatArray(fiberCount * 5)

    val framePulse = mutableFloatStateOf(0f)

    // Active lyric bounding top for petal perch moment (written during SideEffect).
    var lyricTopY = 0f
    var lyricCenterX = 0f
    var lyricHalfW = 0f

    init {
        val fiberRng = SakuraRng(0x41F27B11L)
        for (i in 0 until fiberCount) {
            val base = i * 5
            val x1 = fiberRng.range(0.02f, 0.98f)
            val y1 = fiberRng.range(0.04f, 0.96f)
            val horiz = fiberRng.nextFloat() < 0.72f
            val len = fiberRng.range(0.08f, 0.24f)
            val x2 = if (horiz) (x1 + len).coerceAtMost(0.99f) else (x1 + fiberRng.range(-0.025f, 0.025f)).coerceIn(0.01f, 0.99f)
            val y2 = if (horiz) (y1 + fiberRng.range(-0.015f, 0.015f)).coerceIn(0.01f, 0.99f) else (y1 + len * 0.7f).coerceAtMost(0.99f)
            fiberData[base] = x1
            fiberData[base + 1] = y1
            fiberData[base + 2] = x2
            fiberData[base + 3] = y2
            fiberData[base + 4] = fiberRng.range(0.025f, 0.040f)
        }
    }

    fun ensureInitialized(w: Float, h: Float, densityPx: Float) {
        if (w <= 1f || h <= 1f) return
        if (initialized && abs(viewportW - w) < 2f && abs(viewportH - h) < 2f) return
        viewportW = w
        viewportH = h
        updateBlossomAnchors(w, h)

        val bokehCount = if (petalCount <= 18) 2 else 3
        val farCount = (petalCount * 0.35f).toInt()
        for (i in 0 until petalCount) {
            val p = petals[i]
            val layer =
                when {
                    i < bokehCount -> SAKURA_LAYER_BOKEH
                    i < bokehCount + farCount -> SAKURA_LAYER_FAR
                    else -> SAKURA_LAYER_MID
                }
            initPetal(p, layer, densityPx, scatterVertically = true)
        }
        for (i in 0 until fireflyCount) {
            val f = fireflies[i]
            f.x = rng.range(w * 0.08f, w * 0.92f)
            f.y = rng.range(h * 0.12f, h * 0.96f)
            f.vy = rng.range(9f, 20f) * densityPx * 0.45f
            f.radiusPx = rng.range(1.5f, 2.8f) * densityPx
            f.phase = rng.range(0f, (PI * 2.0).toFloat())
            f.swayFreq = rng.range(0.55f, 1.15f)
            f.swayAmp = rng.range(7f, 16f) * densityPx
        }
        initialized = true
    }

    private fun updateBlossomAnchors(w: Float, h: Float) {
        val branchSpan = minOf(w * 0.62f, h * 0.30f)
        if (blossomCount <= 4) {
            blossomAnchorsX[0] = w - branchSpan * 0.16f
            blossomAnchorsY[0] = branchSpan * 0.22f
            blossomAnchorsX[1] = w - branchSpan * 0.40f
            blossomAnchorsY[1] = branchSpan * 0.30f
            blossomAnchorsX[2] = w - branchSpan * 0.62f
            blossomAnchorsY[2] = branchSpan * 0.46f
            blossomAnchorsX[3] = w - branchSpan * 0.80f
            blossomAnchorsY[3] = branchSpan * 0.36f
        } else {
            blossomAnchorsX[0] = w - branchSpan * 0.14f
            blossomAnchorsY[0] = branchSpan * 0.18f
            blossomAnchorsX[1] = w - branchSpan * 0.32f
            blossomAnchorsY[1] = branchSpan * 0.28f
            blossomAnchorsX[2] = w - branchSpan * 0.50f
            blossomAnchorsY[2] = branchSpan * 0.22f
            blossomAnchorsX[3] = w - branchSpan * 0.58f
            blossomAnchorsY[3] = branchSpan * 0.42f
            blossomAnchorsX[4] = w - branchSpan * 0.76f
            blossomAnchorsY[4] = branchSpan * 0.35f
            blossomAnchorsX[5] = w - branchSpan * 0.86f
            blossomAnchorsY[5] = branchSpan * 0.52f
            blossomAnchorsX[6] = w - branchSpan * 0.28f
            blossomAnchorsY[6] = branchSpan * 0.46f
        }
    }

    private fun initPetal(
        p: SakuraPetal,
        layer: Int,
        densityPx: Float,
        scatterVertically: Boolean,
    ) {
        p.layer = layer
        p.active = true
        p.perchTimer = 0f
        p.life = 0f
        p.maxLife = 0f
        val spawnFromBranch = !scatterVertically && layer != SAKURA_LAYER_BOKEH && rng.nextFloat() < 0.42f
        if (spawnFromBranch && blossomCount > 0) {
            val idx = (rng.nextFloat() * blossomCount).toInt().coerceIn(0, blossomCount - 1)
            p.x = blossomAnchorsX[idx] + rng.range(-8f, 8f) * densityPx
            p.y = blossomAnchorsY[idx] + rng.range(-6f, 6f) * densityPx
        } else {
            p.x = rng.range(viewportW * 0.04f, viewportW * 1.12f)
            p.y =
                if (scatterVertically) rng.range(-viewportH * 0.1f, viewportH * 1.05f)
                else rng.range(-36f * densityPx, -10f * densityPx)
        }
        when (layer) {
            SAKURA_LAYER_FAR -> {
                p.sizePx = rng.range(5f, 8f) * densityPx
                p.alpha = rng.range(0.28f, 0.48f)
                p.vx = rng.range(-14f, -4f) * densityPx
                p.vy = rng.range(16f, 28f) * densityPx
                p.swayAmp = rng.range(6f, 13f) * densityPx
            }
            SAKURA_LAYER_BOKEH -> {
                p.sizePx = rng.range(22f, 34f) * densityPx
                p.alpha = rng.range(0.14f, 0.24f)
                p.vx = rng.range(-26f, -11f) * densityPx
                p.vy = rng.range(26f, 44f) * densityPx
                p.swayAmp = rng.range(12f, 22f) * densityPx
            }
            else -> {
                p.sizePx = rng.range(9f, 14f) * densityPx
                p.alpha = rng.range(0.56f, 0.88f)
                p.vx = rng.range(-22f, -7f) * densityPx
                p.vy = rng.range(26f, 46f) * densityPx
                p.swayAmp = rng.range(10f, 20f) * densityPx
            }
        }
        p.yaw = rng.range(0f, (PI * 2.0).toFloat())
        p.pitch = rng.range(0f, (PI * 2.0).toFloat())
        p.roll = rng.range(0f, (PI * 2.0).toFloat())
        p.yawSpeed = rng.range(0.6f, 1.8f) * (if (rng.nextFloat() < 0.5f) 1f else -1f)
        p.pitchSpeed = rng.range(0.8f, 2.2f) * (if (rng.nextFloat() < 0.5f) 1f else -1f)
        p.rollSpeed = rng.range(0.5f, 1.5f) * (if (rng.nextFloat() < 0.5f) 1f else -1f)
        p.swayPhase = rng.range(0f, (PI * 2.0).toFloat())
        p.tintMix = rng.nextFloat()
    }

    fun spawnBurst(originX: Float, originY: Float, densityPx: Float, count: Int) {
        if (viewportW <= 1f || viewportH <= 1f) return
        val n = count.coerceIn(1, 2)
        for (i in 0 until n) {
            val p = burstPetals[burstCursor]
            burstCursor = (burstCursor + 1) % burstCount
            p.layer = SAKURA_LAYER_MID
            p.active = true
            p.life = 0f
            p.maxLife = rng.range(1.6f, 2.8f)
            p.perchTimer = 0f
            p.x = originX + rng.range(-10f, 12f) * densityPx
            p.y = originY + rng.range(-8f, 8f) * densityPx
            p.vx = rng.range(14f, 46f) * densityPx * (if (rng.nextFloat() < 0.35f) -1f else 1f)
            p.vy = rng.range(-24f, 14f) * densityPx
            p.sizePx = rng.range(7.5f, 12.5f) * densityPx
            p.alpha = rng.range(0.62f, 0.90f)
            p.yaw = rng.range(0f, (PI * 2.0).toFloat())
            p.pitch = rng.range(0f, (PI * 2.0).toFloat())
            p.roll = rng.range(0f, (PI * 2.0).toFloat())
            p.yawSpeed = rng.range(1.2f, 2.8f)
            p.pitchSpeed = rng.range(1.5f, 3.0f)
            p.rollSpeed = rng.range(0.8f, 2.0f)
            p.swayPhase = rng.range(0f, (PI * 2.0).toFloat())
            p.swayAmp = rng.range(8f, 16f) * densityPx
            p.tintMix = rng.nextFloat()
        }
    }

    fun addWindGust(dvx: Float, dvy: Float, maxGust: Float) {
        windGustX = (windGustX + dvx).coerceIn(-maxGust, maxGust)
        windGustY = (windGustY + dvy).coerceIn(-maxGust * 0.65f, maxGust * 0.65f)
    }

    fun step(dtRaw: Float, densityPx: Float, coasting: Boolean) {
        val dt = dtRaw.coerceIn(0f, 0.05f)
        if (coasting) {
            motionScale = (motionScale - dt / 0.45f).coerceAtLeast(0f)
        } else {
            motionScale = (motionScale + dt / 0.25f).coerceAtMost(1f)
        }
        val m = motionScale
        if (m <= 0.001f && abs(windGustX) < 1f && abs(windGustY) < 1f) return

        val scaledDt = dt * m
        clockSec += scaledDt
        val decay = exp(-dt * 2.4f)
        windGustX *= decay
        windGustY *= decay

        if (!coasting && nextPerchCooldown > 0f) {
            nextPerchCooldown -= scaledDt
        }

        val w = viewportW
        val h = viewportH
        val margin = 48f * densityPx

        for (i in 0 until petalCount) {
            val p = petals[i]
            val layerGustMul =
                when (p.layer) {
                    SAKURA_LAYER_FAR -> 0.45f
                    SAKURA_LAYER_BOKEH -> 1.15f
                    else -> 0.85f
                }

            // Optional serene perch near active lyric upper contour.
            if (p.perchTimer > 0f) {
                p.perchTimer -= scaledDt
                p.vx *= 0.88f
                p.vy *= 0.88f
                if (p.perchTimer <= 0f) {
                    perchActive = false
                    p.vx = rng.range(-20f, -8f) * densityPx
                    p.vy = rng.range(18f, 34f) * densityPx
                }
            } else {
                val swayX = sin(clockSec * 1.15f + p.swayPhase) * p.swayAmp
                p.x += (p.vx + swayX + windGustX * layerGustMul) * scaledDt
                p.y += (p.vy + windGustY * layerGustMul * 0.55f) * scaledDt
                p.yaw += p.yawSpeed * scaledDt
                p.pitch += p.pitchSpeed * scaledDt
                p.roll += p.rollSpeed * scaledDt

                // Try landing one mid-plane petal softly near the active lyric top edge.
                if (
                    !perchActive &&
                    nextPerchCooldown <= 0f &&
                    p.layer == SAKURA_LAYER_MID &&
                    lyricHalfW > 20f &&
                    abs(p.x - lyricCenterX) < lyricHalfW * 0.72f &&
                    abs(p.y - (lyricTopY - p.sizePx * 0.35f)) < 14f * densityPx
                ) {
                    p.perchTimer = 1.1f
                    perchActive = true
                    nextPerchCooldown = rng.range(5.2f, 7.2f)
                }
            }

            if (p.y > h + margin || p.x < -margin || p.x > w + margin * 2.2f) {
                if (p.perchTimer > 0f) {
                    p.perchTimer = 0f
                    perchActive = false
                }
                initPetal(p, p.layer, densityPx, scatterVertically = false)
            }
        }

        // Step word/line burst petals.
        for (i in 0 until burstCount) {
            val p = burstPetals[i]
            if (!p.active) continue
            p.life += scaledDt
            if (p.life >= p.maxLife || p.y > h + margin) {
                p.active = false
                continue
            }
            p.vy += 28f * densityPx * scaledDt
            p.vx *= exp(-scaledDt * 0.9f)
            val sway = sin(clockSec * 1.6f + p.swayPhase) * p.swayAmp
            p.x += (p.vx + sway + windGustX * 0.9f) * scaledDt
            p.y += (p.vy + windGustY * 0.5f) * scaledDt
            p.yaw += p.yawSpeed * scaledDt
            p.pitch += p.pitchSpeed * scaledDt
            p.roll += p.rollSpeed * scaledDt
        }

        // Step upward hotaru fireflies.
        for (i in 0 until fireflyCount) {
            val f = fireflies[i]
            f.y -= (f.vy - windGustY * 0.25f) * scaledDt
            f.x += (sin(clockSec * f.swayFreq + f.phase) * f.swayAmp + windGustX * 0.30f) * scaledDt
            if (f.y < -16f * densityPx) {
                f.y = h + rng.range(8f, 32f) * densityPx
                f.x = rng.range(w * 0.06f, w * 0.94f)
            } else if (f.x < -16f * densityPx) {
                f.x = w + 12f * densityPx
            } else if (f.x > w + 16f * densityPx) {
                f.x = -12f * densityPx
            }
        }

        framePulse.floatValue += 1f
        if (framePulse.floatValue > 1_000_000f) framePulse.floatValue = 0f
    }
}

private class SakuraDrawCache(densityPx: Float) {
    // Classic notched sakura petal (heart-notched outer tip, tapered base), normalized in -1..1.
    val petalPath =
        Path().apply {
            moveTo(0f, 1.0f)
            cubicTo(-0.72f, 0.52f, -0.92f, -0.35f, -0.36f, -0.95f)
            cubicTo(-0.18f, -1.04f, -0.06f, -0.82f, 0f, -0.68f)
            cubicTo(0.06f, -0.82f, 0.18f, -1.04f, 0.36f, -0.95f)
            cubicTo(0.92f, -0.35f, 0.72f, 0.52f, 0f, 1.0f)
            close()
        }

    // Native Android Path + Paint with cached BlurMaskFilter for bokeh petals (zero per-frame alloc).
    val nativePetalPath =
        AndroidPath().apply {
            moveTo(0f, 1.0f)
            cubicTo(-0.72f, 0.52f, -0.92f, -0.35f, -0.36f, -0.95f)
            cubicTo(-0.18f, -1.04f, -0.06f, -0.82f, 0f, -0.68f)
            cubicTo(0.06f, -0.82f, 0.18f, -1.04f, 0.36f, -0.95f)
            cubicTo(0.92f, -0.35f, 0.72f, 0.52f, 0f, 1.0f)
            close()
        }

    val bokehPaint =
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.FILL
            maskFilter = BlurMaskFilter((8f * densityPx).coerceAtLeast(2f), BlurMaskFilter.Blur.NORMAL)
        }

    val fiberStroke = Stroke(width = (0.85f * densityPx).coerceAtLeast(0.75f), cap = StrokeCap.Round)
    val hankoBorderStroke = Stroke(width = (1.1f * densityPx).coerceAtLeast(1f))
    val branchMainStroke = Stroke(width = (4.6f * densityPx).coerceAtLeast(3f), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val branchTwigStroke = Stroke(width = (2.3f * densityPx).coerceAtLeast(1.6f), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val branchRimStroke = Stroke(width = (1.2f * densityPx).coerceAtLeast(0.9f), cap = StrokeCap.Round)
    val branchMainPath = Path()
    val branchTwigPathA = Path()
    val branchTwigPathB = Path()
}

private data class SakuraMeasuredLine(
    val displayText: String,
    val layout: TextLayoutResult,
    val fontSizeSp: Float,
    val topLeft: Offset,
    val wordSpans: List<SakuraWordSpan>,
)

private data class SakuraWordSpan(
    val startMs: Int,
    val endMs: Int,
    val minLeft: Float,
    val maxRight: Float,
    val lineTop: Float,
    val lineBottom: Float,
    val lineIdx: Int,
)

private fun sakuraContainsComplexScript(text: String): Boolean =
    text.any { ch ->
        val c = ch.code
        c in 0x0590..0x06FF || // Hebrew / Arabic
            c in 0x0900..0x0D7F || // Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada, Malayalam
            c in 0x0E00..0x0E7F || // Thai
            c in 0x3040..0x9FFF || // Japanese / CJK
            c in 0xAC00..0xD7AF // Hangul
    }

private fun sakuraPrepareDisplayText(rawText: String): String {
    val normalized = rawText.replace(Regex("\\s+"), " ").trim()
    if (normalized.isEmpty()) return ""
    val complex = sakuraContainsComplexScript(normalized)
    if (complex) return normalized
    val words = normalized.split(' ')
    val out = ArrayList<String>(words.size + 2)
    for (word in words) {
        if (word.length > 16) out += sakuraSplitLongLatinToken(word) else out += word
    }
    return out.joinToString(" ")
}

private fun sakuraSplitLongLatinToken(token: String): List<String> {
    if (token.length <= 16) return listOf(token)
    val mid = token.length / 2
    val minPart = 4
    val vowels = "aeiouAEIOU"
    var bestIdx = -1
    var bestDist = Int.MAX_VALUE
    for (i in minPart..(token.length - minPart)) {
        if (token[i - 1] in vowels && token[i] !in vowels) {
            val d = abs(i - mid)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
    }
    if (bestIdx == -1) bestIdx = mid.coerceIn(minPart, token.length - minPart)
    val left = token.substring(0, bestIdx)
    val right = token.substring(bestIdx)
    val result = mutableListOf<String>()
    if (left.length > 16) result += sakuraSplitLongLatinToken(left) else result += left
    if (right.length > 16) result += sakuraSplitLongLatinToken(right) else result += right
    return result
}

private fun sakuraHasTrailingOrphan(layout: TextLayoutResult, text: String): Boolean {
    if (layout.lineCount < 2) return false
    val lastIdx = layout.lineCount - 1
    val s = layout.getLineStart(lastIdx).coerceIn(0, text.length)
    val e = layout.getLineEnd(lastIdx, visibleEnd = true).coerceIn(s, text.length)
    val lastLine = text.substring(s, e).trim()
    return lastLine.length in 1..3 && !lastLine.contains(' ')
}

private fun sakuraRebalanceText(text: String): String? {
    val words = text.split(' ').filter { it.isNotEmpty() }
    if (words.size < 3) return null
    val totalLen = text.length
    val targetMid = totalLen / 2
    var bestSplit = -1
    var bestScore = Int.MAX_VALUE
    var acc = 0
    for (i in 0 until words.lastIndex) {
        acc += words[i].length + (if (i > 0) 1 else 0)
        if (totalLen - acc - 1 <= 3) continue
        val score = abs(acc - targetMid)
        if (score < bestScore) {
            bestScore = score
            bestSplit = i
        }
    }
    if (bestSplit < 0) return null
    return words.subList(0, bestSplit + 1).joinToString(" ") + "\n" +
        words.subList(bestSplit + 1, words.size).joinToString(" ")
}

private fun measureSakuraLyric(
    textMeasurer: TextMeasurer,
    line: ISyncedLine,
    rawText: String,
    viewportWPx: Float,
    viewportHPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    isInline: Boolean,
    density: Density,
): SakuraMeasuredLine {
    val displayText = sakuraPrepareDisplayText(rawText)
    val complex = sakuraContainsComplexScript(displayText)
    val hPad = maxOf(with(density) { (if (isInline) 24.dp else 32.dp).toPx() }, viewportWPx * 0.11f)
    val safeW = (viewportWPx - hPad * 2f).coerceAtLeast(100f)
    val safeWInt = safeW.toInt().coerceAtLeast(100)
    val safeH = (viewportHPx - safeTopPx - safeBottomPx).coerceAtLeast(96f)
    val minSp = if (isInline) 18f else 25f
    val maxSp =
        when {
            isInline && displayText.length <= 18 -> 30f
            isInline && displayText.length <= 36 -> 24f
            isInline -> 20f
            displayText.length <= 16 -> 42f
            displayText.length <= 34 -> 34f
            displayText.length <= 58 -> 29f
            else -> 25f
        }.coerceAtLeast(minSp)

    var chosenSp = maxSp
    var activeText = displayText
    lateinit var finalLayout: TextLayoutResult
    while (true) {
        val candidate =
            textMeasurer.measure(
                text = AnnotatedString(activeText),
                style =
                    TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = chosenSp.sp,
                        lineHeight = (chosenSp * 1.38f).sp,
                        letterSpacing = if (complex) 0.sp else 0.4.sp,
                        localeList = SakuraLocaleJa,
                        textAlign = TextAlign.Center,
                    ),
                overflow = TextOverflow.Clip,
                softWrap = true,
                maxLines = 8,
                constraints = Constraints(maxWidth = safeWInt),
            )
        finalLayout = candidate
        val fits =
            candidate.size.width <= safeW + 0.5f &&
                candidate.size.height <= safeH + 0.5f &&
                !candidate.didOverflowWidth &&
                !candidate.didOverflowHeight
        if (fits || chosenSp <= minSp) break
        chosenSp = (chosenSp - 1.5f).coerceAtLeast(minSp)
    }

    if (!complex && sakuraHasTrailingOrphan(finalLayout, activeText)) {
        val balanced = sakuraRebalanceText(activeText)
        if (balanced != null) {
            val balLayout =
                textMeasurer.measure(
                    text = AnnotatedString(balanced),
                    style =
                        TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = chosenSp.sp,
                            lineHeight = (chosenSp * 1.38f).sp,
                            letterSpacing = 0.4.sp,
                            localeList = SakuraLocaleJa,
                            textAlign = TextAlign.Center,
                        ),
                    overflow = TextOverflow.Clip,
                    softWrap = true,
                    maxLines = 8,
                    constraints = Constraints(maxWidth = safeWInt),
                )
            if (balLayout.size.width <= safeW + 0.5f &&
                balLayout.size.height <= safeH + 0.5f &&
                !balLayout.didOverflowWidth &&
                !balLayout.didOverflowHeight &&
                !sakuraHasTrailingOrphan(balLayout, balanced)
            ) {
                finalLayout = balLayout
                activeText = balanced
            }
        }
    }

    val topY = safeTopPx + ((safeH - finalLayout.size.height) * 0.48f).coerceAtLeast(0f)
    val topLeft = Offset((viewportWPx - finalLayout.size.width) * 0.5f, topY)

    // Precompute word-sync bounding spans once per line (zero per-frame work).
    val spans = mutableListOf<SakuraWordSpan>()
    if (line is KaraokeLine && line.syllables.isNotEmpty()) {
        var searchIdx = 0
        for (syl in line.syllables) {
            val tok = syl.content.trim()
            if (tok.isEmpty()) continue
            val match = activeText.indexOf(tok, startIndex = searchIdx)
            if (match < 0) continue
            val endOff = (match + tok.length).coerceAtMost(activeText.length)
            searchIdx = endOff
            val maxOff = (activeText.length - 1).coerceAtLeast(0)
            val visLine = finalLayout.getLineForOffset(match.coerceIn(0, maxOff))
            var minL = Float.POSITIVE_INFINITY
            var maxR = Float.NEGATIVE_INFINITY
            for (o in match until endOff) {
                val b = finalLayout.getBoundingBox(o.coerceIn(0, maxOff))
                if (b.left.isFinite() && b.right.isFinite()) {
                    minL = minOf(minL, b.left)
                    maxR = maxOf(maxR, b.right)
                }
            }
            if (minL.isFinite() && maxR.isFinite()) {
                spans +=
                    SakuraWordSpan(
                        startMs = syl.start,
                        endMs = syl.end.coerceAtLeast(syl.start + 60),
                        minLeft = minL,
                        maxRight = maxR,
                        lineTop = finalLayout.getLineTop(visLine),
                        lineBottom = finalLayout.getLineBottom(visLine),
                        lineIdx = visLine,
                    )
            }
        }
    }
    return SakuraMeasuredLine(activeText, finalLayout, chosenSp, topLeft, spans)
}

/**
 * Sakura Garden (`SAKURA_GARDEN`) — Kyoto Wabi-Sabi / Makoto Shinkai inspired
 * serif lyrics view with swaying top-right cherry blossom branch, 3-layer 3D
 * falling notched sakura petals (with cached bokeh foreground depth), upward
 * drifting hotaru fireflies, minimal vermilion hanko seal, and tactile finger
 * wind gusts.
 */
@Composable
internal fun SakuraGardenLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    accentColor: Color? = null,
    cardCornerRadius: Dp = 0.dp,
    safeTopPadding: Dp = 0.dp,
    safeBottomPadding: Dp = 0.dp,
    isInline: Boolean = false,
    onToggleUiChrome: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val textMeasurer = rememberTextMeasurer()
    val palette = remember(accentColor) { resolveSakuraPalette(accentColor) }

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

    var activeIndex by remember(lines) {
        mutableIntStateOf(
            if (lines.isEmpty()) -1
            else gardenIndexOfActiveLine(lines, playbackPosition()),
        )
    }
    LaunchedEffect(lines) {
        snapshotFlow { playbackPosition() }
            .map { pos -> gardenIndexOfActiveLine(lines, pos) }
            .distinctUntilChanged()
            .collect { activeIndex = it }
    }

    val anchorIndex =
        if (lines.isEmpty() || activeIndex < 0) -1
        else gardenRetainedLineIndex(lines, activeIndex)
    val activeLine = if (anchorIndex in lines.indices) lines[anchorIndex] else null
    val prevLine = if (!isInline && anchorIndex > 0) lines[anchorIndex - 1] else null
    val nextLine = if (!isInline && anchorIndex >= 0 && anchorIndex + 1 < lines.size) lines[anchorIndex + 1] else null

    val sim = remember(isInline) { SakuraSimulationState(isInline = isInline) }
    val drawCache = remember(density.density) { SakuraDrawCache(density.density) }
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestActiveLine = rememberUpdatedState(activeLine)
    val latestOnLineClicked = rememberUpdatedState(onLineClicked)
    val latestOnToggleChrome = rememberUpdatedState(onToggleUiChrome)

    val hankoLayout =
        remember(textMeasurer) {
            textMeasurer.measure(
                text = AnnotatedString("音"),
                style =
                    TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        localeList = SakuraLocaleJa,
                        color = SakuraHankoColor.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                    ),
                maxLines = 1,
            )
        }

    // Monotonic frame loop: smoothly coasts down to zero when paused and exits completely.
    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled) {
        if (animationsDisabled || !isLifecycleResumed) return@LaunchedEffect
        val coasting = !isPlaying
        if (coasting && sim.motionScale <= 0.001f && abs(sim.windGustX) < 1f) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            var keepRunning = true
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((frameNanos - lastNanos) / 1_000_000_000f)
                lastNanos = frameNanos
                sim.step(dt, density.density, coasting = !latestIsPlaying.value)
                if (!latestIsPlaying.value && sim.motionScale <= 0.001f && abs(sim.windGustX) < 1f) {
                    keepRunning = false
                }
            }
            if (!keepRunning) break
        }
    }

    val cardShape =
        remember(cardCornerRadius) {
            if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .clip(cardShape)
                .pointerInput(Unit) {
                    val tapSlopPx = 14.dp.toPx()
                    val maxGust = 220f * density.density
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        val downTime = down.uptimeMillis
                        var lastPos = downPos
                        var lastTime = downTime
                        var movedFar = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                val dtMs = change.uptimeMillis - downTime
                                if (!movedFar && dtMs < 240L) {
                                    val toggle = latestOnToggleChrome.value
                                    if (toggle != null) {
                                        toggle()
                                    } else {
                                        latestActiveLine.value?.let(latestOnLineClicked.value)
                                    }
                                }
                                break
                            }
                            val delta = change.position - lastPos
                            val dtSec = ((change.uptimeMillis - lastTime).coerceAtLeast(8L)) / 1000f
                            val totalDist = hypot(change.position.x - downPos.x, change.position.y - downPos.y)
                            if (totalDist > tapSlopPx) movedFar = true
                            if (movedFar) {
                                sim.addWindGust(
                                    dvx = (delta.x / dtSec) * 0.14f,
                                    dvy = (delta.y / dtSec) * 0.08f,
                                    maxGust = maxGust,
                                )
                            }
                            lastPos = change.position
                            lastTime = change.uptimeMillis
                        }
                    }
                },
    ) {
        val viewportWPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewportHPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val topPadPx =
            if (safeTopPadding > 0.dp) with(density) { safeTopPadding.toPx() }
            else viewportHPx * (if (isInline) 0.18f else 0.16f)
        val bottomPadPx =
            if (safeBottomPadding > 0.dp) with(density) { safeBottomPadding.toPx() }
            else viewportHPx * (if (isInline) 0.12f else 0.18f)

        val activeText = activeLine?.lineText()?.trim().orEmpty()
        val measured =
            remember(anchorIndex, activeText, viewportWPx, viewportHPx, topPadPx, bottomPadPx, isInline) {
                if (anchorIndex >= 0 && activeLine != null && activeText.isNotEmpty()) {
                    measureSakuraLyric(
                        textMeasurer = textMeasurer,
                        line = activeLine,
                        rawText = activeText,
                        viewportWPx = viewportWPx,
                        viewportHPx = viewportHPx,
                        safeTopPx = topPadPx,
                        safeBottomPx = bottomPadPx,
                        isInline = isInline,
                        density = density,
                    )
                } else {
                    null
                }
            }

        val prevText = prevLine?.lineText()?.trim().orEmpty()
        val prevLayout =
            remember(prevText, viewportWPx, isInline) {
                if (!isInline && prevText.isNotEmpty()) {
                    textMeasurer.measure(
                        text = AnnotatedString(sakuraPrepareDisplayText(prevText)),
                        style =
                            TextStyle(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Normal,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                localeList = SakuraLocaleJa,
                                textAlign = TextAlign.Center,
                                color = palette.textInk.copy(alpha = 0.24f),
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = (viewportWPx * 0.78f).toInt().coerceAtLeast(100)),
                    )
                } else {
                    null
                }
            }

        val nextText = nextLine?.lineText()?.trim().orEmpty()
        val nextLayout =
            remember(nextText, viewportWPx, isInline) {
                if (!isInline && nextText.isNotEmpty()) {
                    textMeasurer.measure(
                        text = AnnotatedString(sakuraPrepareDisplayText(nextText)),
                        style =
                            TextStyle(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Normal,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                localeList = SakuraLocaleJa,
                                textAlign = TextAlign.Center,
                                color = palette.textInk.copy(alpha = 0.22f),
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = (viewportWPx * 0.78f).toInt().coerceAtLeast(100)),
                    )
                } else {
                    null
                }
            }

        // Spawn gentle 1–2 petal burst when the active lyric line advances.
        var lastBurstAnchor by remember(lines) { mutableIntStateOf(-1) }
        SideEffect {
            sim.ensureInitialized(viewportWPx, viewportHPx, density.density)
            if (measured != null) {
                sim.lyricTopY = measured.topLeft.y
                sim.lyricCenterX = measured.topLeft.x + measured.layout.size.width * 0.5f
                sim.lyricHalfW = measured.layout.size.width * 0.5f
                if (anchorIndex != lastBurstAnchor && anchorIndex >= 0) {
                    lastBurstAnchor = anchorIndex
                    if (!animationsDisabled) {
                        sim.spawnBurst(
                            originX = (measured.topLeft.x + measured.layout.size.width * 0.85f).coerceAtMost(viewportWPx * 0.90f),
                            originY = measured.topLeft.y + measured.layout.size.height * 0.25f,
                            densityPx = density.density,
                            count = 2,
                        )
                    }
                }
            } else {
                sim.lyricHalfW = 0f
            }
        }

        val bgBrush =
            remember(palette, viewportHPx) {
                Brush.verticalGradient(
                    0f to palette.bgTop,
                    1f to palette.bgBottom,
                    startY = 0f,
                    endY = viewportHPx,
                )
            }
        val moonGlowBrush =
            remember(palette, viewportWPx, viewportHPx) {
                Brush.radialGradient(
                    colors = listOf(palette.glowColor.copy(alpha = palette.glowAlpha), Color.Transparent),
                    center = Offset(viewportWPx * 0.86f, viewportHPx * 0.14f),
                    radius = minOf(viewportWPx, viewportHPx) * 0.62f,
                )
            }
        val hankoSizePx = with(density) { 22.dp.toPx() }
        val hankoRadiusPx = with(density) { 3.dp.toPx() }
        val hankoMarginRightPx = with(density) { 20.dp.toPx() }
        val hankoBottomOffsetPx = bottomPadPx + with(density) { 16.dp.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Tick draw invalidation from the monotonic simulation loop.
            sim.framePulse.floatValue

            val w = size.width
            val h = size.height
            val t = if (animationsDisabled) 0f else sim.clockSec
            val gustFactor = (sim.windGustX / (220f * density.density)).coerceIn(-1f, 1f)

            // 1. Washi twilight backdrop + top-right moonlight glow + static paper fibers.
            drawRect(brush = bgBrush)
            drawRect(brush = moonGlowBrush)
            val fiberColorBase = palette.textInk
            for (i in 0 until sim.fiberCount) {
                val base = i * 5
                drawLine(
                    color = fiberColorBase.copy(alpha = sim.fiberData[base + 4]),
                    start = Offset(sim.fiberData[base] * w, sim.fiberData[base + 1] * h),
                    end = Offset(sim.fiberData[base + 2] * w, sim.fiberData[base + 3] * h),
                    strokeWidth = drawCache.fiberStroke.width,
                    cap = StrokeCap.Round,
                )
            }

            // 2. Far background falling petals (behind branch & lyrics).
            drawSakuraPetalLayer(sim.petals, SAKURA_LAYER_FAR, palette, drawCache)

            // 3. Upward drifting hotaru fireflies.
            for (i in 0 until sim.fireflyCount) {
                val f = sim.fireflies[i]
                val pulse = 0.45f + 0.55f * (0.5f + 0.5f * sin(t * 2.1f + f.phase))
                drawCircle(
                    color = SakuraFireflyCore.copy(alpha = 0.16f * pulse),
                    radius = f.radiusPx * 3.1f,
                    center = Offset(f.x, f.y),
                )
                drawCircle(
                    color = SakuraFireflyCore.copy(alpha = 0.85f * pulse),
                    radius = f.radiusPx,
                    center = Offset(f.x, f.y),
                )
            }

            // 4. Swaying top-right cherry blossom branch (Eda) + 5-petal blossoms.
            val branchSwayDeg =
                if (animationsDisabled) 0f
                else (sin(t * 0.75f) + 0.4f * sin(t * 1.35f)) * 1.9f + gustFactor * 4.5f
            drawSakuraBranch(w, h, sim.blossomCount, branchSwayDeg, palette, drawCache, density.density)

            // 5. Mid-plane falling petals + word/line burst petals.
            drawSakuraPetalLayer(sim.petals, SAKURA_LAYER_MID, palette, drawCache)
            drawSakuraBurstPetals(sim.burstPetals, palette, drawCache)

            // 6. Kyoto Mincho lyric typography + sumi-ink word/line bloom.
            val nowPosMs = playbackPosition()
            if (measured != null && activeLine != null) {
                if (prevLayout != null) {
                    val px = (w - prevLayout.size.width) * 0.5f
                    val py = (measured.topLeft.y - prevLayout.size.height - with(density) { 18.dp.toPx() }).coerceAtLeast(topPadPx * 0.55f)
                    if (py + prevLayout.size.height < measured.topLeft.y - 6f) {
                        drawText(textLayoutResult = prevLayout, topLeft = Offset(px, py))
                    }
                }

                translate(left = measured.topLeft.x, top = measured.topLeft.y) {
                    drawSakuraSumiText(
                        measured = measured,
                        line = activeLine,
                        nowPosMs = nowPosMs,
                        palette = palette,
                        animationsDisabled = animationsDisabled,
                    )
                }

                if (nextLayout != null) {
                    val nx = (w - nextLayout.size.width) * 0.5f
                    val ny = measured.topLeft.y + measured.layout.size.height + with(density) { 18.dp.toPx() }
                    if (ny + nextLayout.size.height < h - bottomPadPx * 0.65f) {
                        drawText(textLayoutResult = nextLayout, topLeft = Offset(nx, ny))
                    }
                }
            }

            // 7. Minimal vermilion Hanko seal (full-screen & lock screen only).
            if (!isInline) {
                val hx = w - hankoMarginRightPx - hankoSizePx
                val hy = (h - hankoBottomOffsetPx - hankoSizePx).coerceAtLeast(topPadPx)
                val sealColor = SakuraHankoColor.copy(alpha = 0.34f)
                drawRoundRect(
                    color = sealColor.copy(alpha = 0.14f),
                    topLeft = Offset(hx, hy),
                    size = Size(hankoSizePx, hankoSizePx),
                    cornerRadius = CornerRadius(hankoRadiusPx, hankoRadiusPx),
                )
                drawRoundRect(
                    color = sealColor,
                    topLeft = Offset(hx, hy),
                    size = Size(hankoSizePx, hankoSizePx),
                    cornerRadius = CornerRadius(hankoRadiusPx, hankoRadiusPx),
                    style = drawCache.hankoBorderStroke,
                )
                drawText(
                    textLayoutResult = hankoLayout,
                    topLeft =
                        Offset(
                            x = hx + (hankoSizePx - hankoLayout.size.width) * 0.5f,
                            y = hy + (hankoSizePx - hankoLayout.size.height) * 0.5f,
                        ),
                )
            }

            // 8. Foreground blurred bokeh petals sweeping lazily above lyrics.
            drawSakuraBokehLayer(sim.petals, palette, drawCache)
        }
    }
}

private fun DrawScope.drawSakuraBranch(
    w: Float,
    h: Float,
    blossomCount: Int,
    swayDeg: Float,
    palette: SakuraPalette,
    cache: SakuraDrawCache,
    densityPx: Float,
) {
    val span = minOf(w * 0.62f, h * 0.30f)
    val pivot = Offset(w + 6f * densityPx, -6f * densityPx)
    withTransform({
        rotate(degrees = swayDeg, pivot = pivot)
    }) {
        cache.branchMainPath.reset()
        cache.branchMainPath.moveTo(w + 10f * densityPx, -6f * densityPx)
        cache.branchMainPath.cubicTo(
            w - span * 0.25f, span * 0.18f,
            w - span * 0.48f, span * 0.28f,
            w - span * 0.84f, span * 0.38f,
        )
        cache.branchTwigPathA.reset()
        cache.branchTwigPathA.moveTo(w - span * 0.36f, span * 0.24f)
        cache.branchTwigPathA.quadraticTo(
            w - span * 0.50f, span * 0.36f,
            w - span * 0.62f, span * 0.46f,
        )
        cache.branchTwigPathB.reset()
        cache.branchTwigPathB.moveTo(w - span * 0.52f, span * 0.30f)
        cache.branchTwigPathB.quadraticTo(
            w - span * 0.68f, span * 0.42f,
            w - span * 0.86f, span * 0.52f,
        )

        drawPath(cache.branchMainPath, SakuraBranchDark, style = cache.branchMainStroke)
        drawPath(cache.branchMainPath, SakuraBranchRim.copy(alpha = 0.55f), style = cache.branchRimStroke)
        drawPath(cache.branchTwigPathA, SakuraBranchDark, style = cache.branchTwigStroke)
        if (blossomCount > 4) {
            drawPath(cache.branchTwigPathB, SakuraBranchDark, style = cache.branchTwigStroke)
        }

        // Draw 5-petal notched sakura blossoms anchored along twigs.
        for (i in 0 until blossomCount) {
            val (bx, by, br) =
                when (i) {
                    0 -> Triple(w - span * 0.16f, span * 0.18f, 11.5f * densityPx)
                    1 -> Triple(w - span * 0.36f, span * 0.26f, 10.0f * densityPx)
                    2 -> Triple(w - span * 0.62f, span * 0.46f, 9.2f * densityPx)
                    3 -> Triple(w - span * 0.80f, span * 0.36f, 11.0f * densityPx)
                    4 -> Triple(w - span * 0.50f, span * 0.22f, 8.8f * densityPx)
                    5 -> Triple(w - span * 0.86f, span * 0.52f, 9.8f * densityPx)
                    else -> Triple(w - span * 0.28f, span * 0.42f, 8.5f * densityPx)
                }
            drawSakuraBlossomCluster(bx, by, br, i * 37f, palette, cache)
        }
    }
}

private fun DrawScope.drawSakuraBlossomCluster(
    cx: Float,
    cy: Float,
    radiusPx: Float,
    baseAngle: Float,
    palette: SakuraPalette,
    cache: SakuraDrawCache,
) {
    for (p in 0 until 5) {
        val deg = baseAngle + p * 72f
        val rad = deg * (PI.toFloat() / 180f)
        val px = cx + sin(rad) * radiusPx * 0.52f
        val py = cy - cos(rad) * radiusPx * 0.52f
        withTransform({
            translate(px, py)
            rotate(degrees = deg, pivot = Offset.Zero)
            scale(scaleX = radiusPx * 0.52f, scaleY = radiusPx * 0.52f, pivot = Offset.Zero)
        }) {
            drawPath(
                path = cache.petalPath,
                color = lerp(palette.petalPrimary, palette.petalHighlight, if (p % 2 == 0) 0.35f else 0.7f).copy(alpha = 0.90f),
            )
        }
    }
    drawCircle(color = SakuraStamenGold.copy(alpha = 0.88f), radius = radiusPx * 0.16f, center = Offset(cx, cy))
}

private fun DrawScope.drawSakuraPetalLayer(
    petals: Array<SakuraPetal>,
    targetLayer: Int,
    palette: SakuraPalette,
    cache: SakuraDrawCache,
) {
    for (i in petals.indices) {
        val p = petals[i]
        if (!p.active || p.layer != targetLayer) continue
        val sx = (0.25f + 0.75f * abs(cos(p.pitch))) * p.sizePx * 0.52f
        val sy = (0.55f + 0.45f * abs(cos(p.yaw))) * p.sizePx * 0.58f
        val deg = (p.roll * 57.29578f)
        val color = lerp(palette.petalPrimary, palette.petalHighlight, p.tintMix).copy(alpha = p.alpha)
        withTransform({
            translate(p.x, p.y)
            rotate(degrees = deg, pivot = Offset.Zero)
            scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero)
        }) {
            drawPath(path = cache.petalPath, color = color)
        }
    }
}

private fun DrawScope.drawSakuraBurstPetals(
    bursts: Array<SakuraPetal>,
    palette: SakuraPalette,
    cache: SakuraDrawCache,
) {
    for (i in bursts.indices) {
        val p = bursts[i]
        if (!p.active) continue
        val fade = (1f - (p.life / p.maxLife).coerceIn(0f, 1f))
        val sx = (0.25f + 0.75f * abs(cos(p.pitch))) * p.sizePx * 0.52f
        val sy = (0.55f + 0.45f * abs(cos(p.yaw))) * p.sizePx * 0.58f
        val deg = (p.roll * 57.29578f)
        val color = lerp(palette.petalPrimary, palette.petalHighlight, p.tintMix).copy(alpha = p.alpha * fade)
        withTransform({
            translate(p.x, p.y)
            rotate(degrees = deg, pivot = Offset.Zero)
            scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero)
        }) {
            drawPath(path = cache.petalPath, color = color)
        }
    }
}

private fun DrawScope.drawSakuraBokehLayer(
    petals: Array<SakuraPetal>,
    palette: SakuraPalette,
    cache: SakuraDrawCache,
) {
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        for (i in petals.indices) {
            val p = petals[i]
            if (!p.active || p.layer != SAKURA_LAYER_BOKEH) continue
            val color = lerp(palette.petalPrimary, palette.petalHighlight, p.tintMix).copy(alpha = p.alpha)
            cache.bokehPaint.color = color.toArgb()
            val sx = (0.35f + 0.65f * abs(cos(p.pitch))) * p.sizePx * 0.5f
            val sy = (0.60f + 0.40f * abs(cos(p.yaw))) * p.sizePx * 0.56f
            nc.save()
            nc.translate(p.x, p.y)
            nc.rotate(p.roll * 57.29578f)
            nc.scale(sx, sy)
            nc.drawPath(cache.nativePetalPath, cache.bokehPaint)
            nc.restore()
        }
    }
}

private fun DrawScope.drawSakuraSumiText(
    measured: SakuraMeasuredLine,
    line: ISyncedLine,
    nowPosMs: Int,
    palette: SakuraPalette,
    animationsDisabled: Boolean,
) {
    val layout = measured.layout
    val baseInk = palette.textInk
    if (animationsDisabled) {
        // Keep crisp event-driven active-word contrast progression in CINEMA_LITE / REDUCED_MOTION
        // with zero per-frame petal/particle loop or bloom blur.
        drawText(textLayoutResult = layout, color = baseInk.copy(alpha = 0.38f))
        if (measured.wordSpans.isNotEmpty()) {
            for (i in measured.wordSpans.indices) {
                val sp = measured.wordSpans[i]
                if (nowPosMs < sp.startMs) continue
                clipRect(
                    left = sp.minLeft - 2f,
                    top = sp.lineTop - 2f,
                    right = sp.maxRight + 2f,
                    bottom = sp.lineBottom + 2f,
                ) {
                    drawText(textLayoutResult = layout, color = baseInk)
                }
            }
        } else {
            drawText(textLayoutResult = layout, color = baseInk)
        }
        return
    }

    // Always draw subtle muted wash underneath so the full phrase feels calmly grounded.
    drawText(textLayoutResult = layout, color = baseInk.copy(alpha = 0.34f))

    if (measured.wordSpans.isNotEmpty()) {
        // Word-synced sumi-ink bloom reveal per timed word span.
        for (i in measured.wordSpans.indices) {
            val sp = measured.wordSpans[i]
            val dur = (sp.endMs - sp.startMs).coerceAtLeast(80).toFloat()
            val p = ((nowPosMs - sp.startMs) / dur).coerceIn(0f, 1f)
            if (p <= 0f) continue
            val ease = 1f - (1f - p) * (1f - p)
            val rightX = sp.minLeft + (sp.maxRight - sp.minLeft) * (0.18f + 0.82f * ease)
            clipRect(
                left = sp.minLeft - 2f,
                top = sp.lineTop - 2f,
                right = rightX + 3f,
                bottom = sp.lineBottom + 2f,
            ) {
                if (p < 0.99f) {
                    drawText(textLayoutResult = layout, color = palette.petalPrimary.copy(alpha = 0.42f * (1f - p * 0.5f)))
                }
                drawText(textLayoutResult = layout, color = baseInk.copy(alpha = 0.35f + 0.65f * ease))
            }
        }
    } else {
        // Line-synced smooth left-to-right ink bloom sweep across each line.
        val dur = (line.end - line.start).coerceAtLeast(1200).toFloat()
        val lineProgress = ((nowPosMs - line.start) / (dur * 0.72f)).coerceIn(0f, 1f)
        val lineCount = layout.lineCount.coerceAtLeast(1)
        val scaled = lineProgress * lineCount
        for (lIdx in 0 until lineCount) {
            val seg = (scaled - lIdx).coerceIn(0f, 1f)
            if (seg <= 0f) continue
            val left = layout.getLineLeft(lIdx)
            val right = layout.getLineRight(lIdx)
            val revealRight = left + (right - left) * seg
            clipRect(
                left = left - 2f,
                top = layout.getLineTop(lIdx) - 2f,
                right = revealRight + 4f,
                bottom = layout.getLineBottom(lIdx) + 2f,
            ) {
                drawText(textLayoutResult = layout, color = baseInk)
            }
        }
    }
}
