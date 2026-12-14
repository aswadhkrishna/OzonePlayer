/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lockscreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.constants.LockScreenLyricsMode

private val BookVeilColor = Color(0xFFF7F3EA)
private val BookClockInkColor = Color(0xFF0E1117)
private val DarkCapsuleText = Color(0xFFFFFFFF)
private val LightCapsuleText = Color(0xFF161214)

private const val MAX_CLOCK_SLOTS = 6
private const val DIGIT_REGROW_MS = 820f

@Composable
internal fun BotanicalClockOverlay(
    chapterBgColor: Color,
    chapterTextColor: Color,
    stemColor: Color,
    roseColor: Color,
    lineColor: Color,
    isLightTheme: Boolean,
    resolvedMode: LockScreenLyricsMode,
    clockGardenEnabled: Boolean,
    showNotifications: Boolean,
    notifications: List<LockNotificationItem>,
    onNotificationClick: (LockNotificationItem) -> Unit,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    topActionSlot: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val textMeasurer = rememberTextMeasurer()

    val timeMillis = rememberClockTickMillis(context)
    val minuteEpoch = timeMillis / 60_000L
    val timeString =
        remember(timeMillis, context) {
            val is24Hour = DateFormat.is24HourFormat(context)
            val pattern = if (is24Hour) "HH:mm" else "h:mm"
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timeMillis))
        }
    val dateString =
        remember(timeMillis) {
            SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(timeMillis))
        }

    val clockStyle =
        remember {
            TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Normal,
                fontSize = 76.sp,
                lineHeight = 80.sp,
                letterSpacing = (-1.5).sp,
            )
        }

    val measuredClock: TextLayoutResult =
        remember(timeString, density.density, density.fontScale) {
            textMeasurer.measure(
                text = timeString,
                style = clockStyle,
                maxLines = 1,
            )
        }

    val digitBounds =
        remember(measuredClock, timeString) {
            List(timeString.length) { idx ->
                val ch = timeString[idx]
                if (ch.isDigit()) {
                    runCatching { measuredClock.getBoundingBox(idx) }.getOrNull()
                } else {
                    null
                }
            }
        }

    val clockAnimState = remember { BotanicalClockFrameState() }
    val slotTracker = remember { ClockDigitBotanyTracker() }
    val slotBotanies =
        remember(timeString, minuteEpoch, digitBounds, density.density) {
            val densityPx = density.density
            val result = mutableListOf<ClockDigitBotany?>()
            for (i in timeString.indices) {
                val ch = timeString[i]
                val bounds = digitBounds.getOrNull(i)
                if (!ch.isDigit() || bounds == null || i >= MAX_CLOCK_SLOTS) {
                    slotTracker.clearSlot(i)
                    result.add(null)
                } else {
                    result.add(
                        slotTracker.updateAndGetSpec(
                            slotIndex = i,
                            digitChar = ch,
                            minuteEpoch = minuteEpoch,
                            bounds = bounds,
                            densityPx = densityPx,
                            currentPlayElapsedMs = clockAnimState.playElapsedMs,
                        ),
                    )
                }
            }
            slotTracker.pruneFrom(timeString.length)
            result
        }

    LaunchedEffect(isActive, animationsDisabled) {
        if (!isActive || animationsDisabled) return@LaunchedEffect
        var prevNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (prevNanos != 0L) {
                    val dtMs = ((frameNanos - prevNanos) / 1_000_000L).coerceIn(0L, 64L)
                    clockAnimState.advance(dtMs)
                }
                prevNanos = frameNanos
            }
        }
    }

    val reusablePath = remember { Path() }
    val drawBotany =
        resolvedMode == LockScreenLyricsMode.TYPE_GARDEN && clockGardenEnabled

    val clockInk =
        if (resolvedMode == LockScreenLyricsMode.BOOK_HIGHLIGHT) {
            BookClockInkColor
        } else {
            chapterTextColor
        }

    val bookVeilBrush =
        remember {
            Brush.verticalGradient(
                0.0f to BookVeilColor.copy(alpha = 0.96f),
                0.70f to BookVeilColor.copy(alpha = 0.88f),
                1.0f to Color.Transparent,
            )
        }

    val showNotificationRow =
        showNotifications &&
            notifications.isNotEmpty() &&
            LockNotificationBridge.isNotificationAccessEnabled(context)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (resolvedMode == LockScreenLyricsMode.BOOK_HIGHLIGHT) {
                        Modifier.background(bookVeilBrush)
                    } else {
                        Modifier
                    },
                )
                .statusBarsPadding()
                .padding(top = 14.dp, bottom = 18.dp, start = 20.dp, end = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (topActionSlot != null) {
            topActionSlot()
            Spacer(modifier = Modifier.height(8.dp))
        }

        Text(
            text = dateString,
            color = clockInk.copy(alpha = 0.80f),
            fontFamily = FontFamily.Serif,
            fontSize = 14.sp,
            letterSpacing = 0.8.sp,
        )

        Spacer(modifier = Modifier.height(8.dp))

        val measuredWidthDp = with(density) { measuredClock.size.width.toDp() }
        val measuredHeightDp = with(density) { measuredClock.size.height.toDp() }

        Box(
            modifier =
                Modifier
                    .size(width = measuredWidthDp + 28.dp, height = measuredHeightDp + 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (drawBotany) {
                // Behind digits (~78% of botanical strokes/buds) so digits remain 100% legible.
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val elapsedMs = clockAnimState.pulse.floatValue
                    val originX = (size.width - measuredClock.size.width) * 0.5f
                    val originY = (size.height - measuredClock.size.height) * 0.5f
                    drawClockBotanyLayer(
                        slots = slotBotanies,
                        slotStartPlayMs = slotTracker.slotStartPlayMs,
                        elapsedPlayMs = elapsedMs,
                        targetLayer = 0,
                        originX = originX,
                        originY = originY,
                        animationsDisabled = animationsDisabled,
                        stemColor = stemColor,
                        roseColor = roseColor,
                        lineColor = lineColor,
                        reusablePath = reusablePath,
                    )
                }
            }

            Text(
                text = timeString,
                color = clockInk,
                style = clockStyle,
                maxLines = 1,
            )

            if (drawBotany) {
                // Foreground delicate accent wisps & miniature rosebuds (~22%).
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val elapsedMs = clockAnimState.pulse.floatValue
                    val originX = (size.width - measuredClock.size.width) * 0.5f
                    val originY = (size.height - measuredClock.size.height) * 0.5f
                    drawClockBotanyLayer(
                        slots = slotBotanies,
                        slotStartPlayMs = slotTracker.slotStartPlayMs,
                        elapsedPlayMs = elapsedMs,
                        targetLayer = 1,
                        originX = originX,
                        originY = originY,
                        animationsDisabled = animationsDisabled,
                        stemColor = stemColor,
                        roseColor = roseColor,
                        lineColor = lineColor,
                        reusablePath = reusablePath,
                    )
                }
            }
        }

        if (showNotificationRow) {
            Spacer(modifier = Modifier.height(8.dp))
            LockNotificationPillsRow(
                notifications = notifications,
                chapterBgColor = chapterBgColor,
                isLightTheme = isLightTheme,
                onNotificationClick = onNotificationClick,
            )
        }
    }
}

@Composable
private fun LockNotificationPillsRow(
    notifications: List<LockNotificationItem>,
    chapterBgColor: Color,
    isLightTheme: Boolean,
    onNotificationClick: (LockNotificationItem) -> Unit,
) {
    val pillBg =
        if (isLightTheme) {
            BookVeilColor.copy(alpha = 0.82f)
        } else {
            lerp(chapterBgColor, Color.White, 0.11f).copy(alpha = 0.62f)
        }
    val pillBorder =
        if (isLightTheme) {
            LightCapsuleText.copy(alpha = 0.14f)
        } else {
            DarkCapsuleText.copy(alpha = 0.18f)
        }
    val pillInk = if (isLightTheme) LightCapsuleText else DarkCapsuleText

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        notifications.take(4).forEach { item ->
            Row(
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(1.dp, pillBorder, CircleShape)
                        .clickable { onNotificationClick(item) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.iconBitmap != null) {
                    Image(
                        bitmap = item.iconBitmap,
                        contentDescription = null,
                        colorFilter =
                            if (item.isTemplateMonochrome) {
                                ColorFilter.tint(pillInk)
                            } else {
                                null
                            },
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(pillInk.copy(alpha = 0.78f)),
                    )
                }
                Text(
                    text = item.displayLabel(),
                    color = pillInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 112.dp),
                )
            }
        }
    }
}

@Composable
private fun rememberClockTickMillis(context: Context): Long {
    var timeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    ctx: Context?,
                    intent: Intent?,
                ) {
                    timeMillis = System.currentTimeMillis()
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return timeMillis
}

private class BotanicalClockFrameState {
    var playElapsedMs: Float = 0f
        private set
    val pulse = mutableFloatStateOf(0f)

    fun advance(dtMs: Long) {
        playElapsedMs += dtMs.toFloat()
        pulse.floatValue = playElapsedMs
    }
}

private data class ClockStemSpec(
    val layer: Int,
    val startX: Float,
    val startY: Float,
    val ctrlX: Float,
    val ctrlY: Float,
    val endX: Float,
    val endY: Float,
    val strokeWidthPx: Float,
    val leaves: List<ClockLeafSpec>,
    val buds: List<ClockRosebudSpec>,
)

private data class ClockLeafSpec(
    val layer: Int,
    val tOnStem: Float,
    val angleRad: Float,
    val lengthPx: Float,
    val widthPx: Float,
)

private data class ClockRosebudSpec(
    val layer: Int,
    val tOnStem: Float,
    val radiusPx: Float,
    val petalCount: Int,
    val rotOffset: Float,
)

private data class ClockDigitBotany(
    val slotIndex: Int,
    val digitChar: Char,
    val minuteEpoch: Long,
    val bounds: Rect,
    val densityPx: Float,
    val stems: List<ClockStemSpec>,
)

private class ClockDigitBotanyTracker {
    private val lastChar = CharArray(MAX_CLOCK_SLOTS) { '\u0000' }
    private val lastSpecs = arrayOfNulls<ClockDigitBotany>(MAX_CLOCK_SLOTS)
    val slotStartPlayMs = FloatArray(MAX_CLOCK_SLOTS) { -10_000f }

    fun updateAndGetSpec(
        slotIndex: Int,
        digitChar: Char,
        minuteEpoch: Long,
        bounds: Rect,
        densityPx: Float,
        currentPlayElapsedMs: Float,
    ): ClockDigitBotany {
        val existing = lastSpecs[slotIndex]
        val digitChanged = lastChar[slotIndex] != digitChar
        if (existing != null && !digitChanged && existing.bounds == bounds && existing.densityPx == densityPx) {
            return existing
        }
        if (digitChanged) {
            slotStartPlayMs[slotIndex] = currentPlayElapsedMs
            lastChar[slotIndex] = digitChar
        }
        val built =
            generateClockDigitBotany(
                slotIndex = slotIndex,
                digitChar = digitChar,
                minuteEpoch = minuteEpoch,
                bounds = bounds,
                densityPx = densityPx,
            )
        lastSpecs[slotIndex] = built
        return built
    }

    fun clearSlot(slotIndex: Int) {
        if (slotIndex in 0 until MAX_CLOCK_SLOTS) {
            lastChar[slotIndex] = '\u0000'
            lastSpecs[slotIndex] = null
        }
    }

    fun pruneFrom(startIndex: Int) {
        for (i in startIndex until MAX_CLOCK_SLOTS) {
            clearSlot(i)
        }
    }
}

private class ClockMulberry32(seed: Long) {
    private var state: Long = (seed and 0xFFFFFFFFL)

    fun nextFloat(): Float {
        state = (state + 0x6D2B79F5L) and 0xFFFFFFFFL
        var t = (state xor (state ushr 15)) * ((state or 1L) and 0xFFFFFFFFL)
        t = (t and 0xFFFFFFFFL)
        val x = ((t + ((t xor (t ushr 7)) * ((t or 61L) and 0xFFFFFFFFL))) and 0xFFFFFFFFL)
        val out = (x xor (x ushr 14)) and 0xFFFFFFFFL
        return (out.toDouble() / 4294967296.0).toFloat()
    }

    fun range(min: Float, max: Float): Float = min + (max - min) * nextFloat()
}

private fun generateClockDigitBotany(
    slotIndex: Int,
    digitChar: Char,
    minuteEpoch: Long,
    bounds: Rect,
    densityPx: Float,
): ClockDigitBotany {
    val seed =
        (minuteEpoch * 1315423911L) xor
            (slotIndex.toLong() * 2654435761L) xor
            (digitChar.code.toLong() * 97531L)
    val rng = ClockMulberry32(seed)

    val w = bounds.width.coerceAtLeast(18f * densityPx)
    val h = bounds.height.coerceAtLeast(36f * densityPx)
    val stems = ArrayList<ClockStemSpec>(2)

    val stemCount = if (rng.nextFloat() > 0.32f) 2 else 1
    for (sIdx in 0 until stemCount) {
        val fromTop = if (sIdx == 0) rng.nextFloat() > 0.45f else !stems[0].startY.let { it < bounds.center.y }
        val startX = bounds.left + w * rng.range(0.18f, 0.82f)
        val startY = if (fromTop) bounds.top + h * 0.14f else bounds.bottom - h * 0.12f
        val endX =
            if (slotIndex <= 1) {
                bounds.left - w * rng.range(0.08f, 0.34f)
            } else {
                bounds.right + w * rng.range(0.08f, 0.34f)
            }
        val endY =
            if (fromTop) {
                bounds.top - h * rng.range(0.06f, 0.24f)
            } else {
                bounds.bottom + h * rng.range(0.04f, 0.20f)
            }
        val midX = (startX + endX) * 0.5f + rng.range(-w * 0.28f, w * 0.28f)
        val midY = (startY + endY) * 0.5f + rng.range(-h * 0.18f, h * 0.18f)

        val leaves = ArrayList<ClockLeafSpec>(3)
        val leafCount = 2 + if (rng.nextFloat() > 0.45f) 1 else 0
        for (lIdx in 0 until leafCount) {
            // ~78% behind digit (layer 0), only outermost leaf tips occasionally layer 1.
            val layer = if (lIdx == leafCount - 1 && rng.nextFloat() > 0.78f) 1 else 0
            leaves +=
                ClockLeafSpec(
                    layer = layer,
                    tOnStem = rng.range(0.32f, 0.82f),
                    angleRad = rng.range(-1.9f, 1.9f),
                    lengthPx = rng.range(5.5f, 9.5f) * densityPx,
                    widthPx = rng.range(2.6f, 4.2f) * densityPx,
                )
        }

        val buds = ArrayList<ClockRosebudSpec>(1)
        if (sIdx == 0 || rng.nextFloat() > 0.35f) {
            val budLayer = if (rng.nextFloat() > 0.78f) 1 else 0
            buds +=
                ClockRosebudSpec(
                    layer = budLayer,
                    tOnStem = rng.range(0.84f, 1.0f),
                    radiusPx = rng.range(3.2f, 5.4f) * densityPx,
                    petalCount = 5,
                    rotOffset = rng.range(0f, (PI * 2.0).toFloat()),
                )
        }

        stems +=
            ClockStemSpec(
                layer = 0, // Stems stay behind digits so time readability is never compromised
                startX = startX,
                startY = startY,
                ctrlX = midX,
                ctrlY = midY,
                endX = endX,
                endY = endY,
                strokeWidthPx = rng.range(1.25f, 1.85f) * densityPx,
                leaves = leaves,
                buds = buds,
            )
    }

    return ClockDigitBotany(
        slotIndex = slotIndex,
        digitChar = digitChar,
        minuteEpoch = minuteEpoch,
        bounds = bounds,
        densityPx = densityPx,
        stems = stems,
    )
}

private fun DrawScope.drawClockBotanyLayer(
    slots: List<ClockDigitBotany?>,
    slotStartPlayMs: FloatArray,
    elapsedPlayMs: Float,
    targetLayer: Int,
    originX: Float,
    originY: Float,
    animationsDisabled: Boolean,
    stemColor: Color,
    roseColor: Color,
    lineColor: Color,
    reusablePath: Path,
) {
    val boilTick = if (animationsDisabled) 0 else (elapsedPlayMs / 120f).toInt()
    val breezeSec = if (animationsDisabled) 0f else elapsedPlayMs / 1000f

    for (slotIdx in slots.indices) {
        val digit = slots[slotIdx] ?: continue
        val startMs = if (slotIdx in slotStartPlayMs.indices) slotStartPlayMs[slotIdx] else -10_000f
        val growT =
            if (animationsDisabled || startMs < 0f) {
                1f
            } else {
                val u = ((elapsedPlayMs - startMs) / DIGIT_REGROW_MS).coerceIn(0f, 1f)
                clockGardenSpring(u)
            }
        if (growT <= 0.01f) continue

        for (stemIdx in digit.stems.indices) {
            val stem = digit.stems[stemIdx]
            val swayPx =
                if (animationsDisabled) {
                    0f
                } else {
                    sin(breezeSec * 1.45f + slotIdx * 1.1f + stemIdx * 0.9f) * 2.2f
                }
            val jitter =
                if (animationsDisabled) {
                    0f
                } else {
                    val h = ((boilTick + slotIdx * 13 + stemIdx * 7) * 2654435761L) and 0xFFL
                    ((h.toFloat() / 255f) - 0.5f) * 1.2f
                }

            val sx = originX + stem.startX
            val sy = originY + stem.startY
            val cx = originX + stem.ctrlX + swayPx * 0.5f + jitter
            val cy = originY + stem.ctrlY + jitter * 0.5f
            val ex = originX + stem.endX + swayPx + jitter
            val ey = originY + stem.endY + jitter * 0.6f

            val growEx = quadPoint(sx, cx, ex, growT)
            val growEy = quadPoint(sy, cy, ey, growT)
            val growCx = sx + (cx - sx) * growT
            val growCy = sy + (cy - sy) * growT

            if (stem.layer == targetLayer) {
                reusablePath.rewind()
                reusablePath.moveTo(sx, sy)
                reusablePath.quadraticTo(growCx, growCy, growEx, growEy)
                drawPath(
                    path = reusablePath,
                    color = stemColor.copy(alpha = 0.62f * growT.coerceIn(0f, 1f)),
                    style =
                        Stroke(
                            width = stem.strokeWidthPx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
            }

            for (leaf in stem.leaves) {
                if (leaf.layer != targetLayer) continue
                val localGrow = ((growT - leaf.tOnStem * 0.45f) / 0.55f).coerceIn(0f, 1f)
                if (localGrow <= 0.02f) continue

                val px = quadPoint(sx, cx, ex, leaf.tOnStem)
                val py = quadPoint(sy, cy, ey, leaf.tOnStem)
                val len = leaf.lengthPx * localGrow
                val wid = leaf.widthPx * localGrow

                withTransform({
                    translate(left = px, top = py)
                    rotate(degrees = (leaf.angleRad * 180f / PI.toFloat()) + swayPx * 1.4f, pivot = Offset.Zero)
                }) {
                    reusablePath.rewind()
                    reusablePath.moveTo(0f, 0f)
                    reusablePath.quadraticTo(len * 0.55f, -wid, len, 0f)
                    reusablePath.quadraticTo(len * 0.55f, wid, 0f, 0f)
                    reusablePath.close()
                    drawPath(
                        path = reusablePath,
                        color = stemColor.copy(alpha = 0.52f * localGrow),
                    )
                }
            }

            for (bud in stem.buds) {
                if (bud.layer != targetLayer) continue
                val budGrow = ((growT - 0.35f) / 0.65f).coerceIn(0f, 1f)
                if (budGrow <= 0.02f) continue

                val bx = quadPoint(sx, cx, ex, bud.tOnStem)
                val by = quadPoint(sy, cy, ey, bud.tOnStem)
                val r = bud.radiusPx * budGrow
                val rotDeg = (breezeSec * 8f + bud.rotOffset * 180f / PI.toFloat())

                for (p in 0 until bud.petalCount) {
                    val theta = p * (2f * PI.toFloat() / bud.petalCount) + rotDeg * PI.toFloat() / 180f
                    val px = bx + cos(theta) * r * 0.52f
                    val py = by + sin(theta) * r * 0.52f
                    drawCircle(
                        color = roseColor.copy(alpha = 0.74f * budGrow),
                        radius = r * 0.52f,
                        center = Offset(px, py),
                    )
                }
                drawCircle(
                    color = lineColor.copy(alpha = 0.85f * budGrow),
                    radius = r * 0.28f,
                    center = Offset(bx, by),
                )
            }
        }
    }
}

private fun quadPoint(p0: Float, p1: Float, p2: Float, t: Float): Float {
    val inv = 1f - t
    return inv * inv * p0 + 2f * inv * t * p1 + t * t * p2
}

private fun clockGardenSpring(u: Float): Float {
    val clamped = u.coerceIn(0f, 1f)
    if (clamped >= 1f) return 1f
    return (1f - exp((-6.2f * clamped).toDouble()).toFloat() * cos(11.5f * clamped))
        .coerceIn(0f, 1.12f)
}
