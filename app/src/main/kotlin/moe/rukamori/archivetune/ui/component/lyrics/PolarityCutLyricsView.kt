/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled

internal val PolarityBlackBg = Color(0xFF000000)
internal val PolarityBlackInk = Color(0xFFF7F8FA)
internal val PolarityWhiteBg = Color(0xFFF6F7F9)
internal val PolarityWhiteInk = Color(0xFF0A0B0E)
internal val PolaritySoftWhiteBg = Color(0xFF1B202A)
internal val PolaritySoftWhiteInk = Color(0xFFEDF1F7)
internal val PolarityFallbackAccent = Color(0xFF2EE6F5)

private const val POLARITY_INSTRUMENTAL_BREAK_MS = 3000
private const val POLARITY_FAST_CADENCE_MS = 240f
private const val POLARITY_MAX_FAST_CHUNK_CHARS = 14
private const val POLARITY_WORD_PUNCH_MS = 65f
private const val POLARITY_GHOST_ECHO_MS = 160f
private const val POLARITY_SLAM_PUNCH_MS = 90f
private const val POLARITY_PAUSE_DECEL_SECONDS = 0.30f
private const val POLARITY_PLAY_ACCEL_SECONDS = 0.22f
private const val POLARITY_SLAM_MIN_SPACING_LINES = 3

private enum class PolaritySurface {
    PITCH_BLACK,
    CRISP_WHITE,
    ACCENT_FLASH,
}

private data class PolarityPalette(
    val bg: Color,
    val ink: Color,
    val isLightSurface: Boolean,
)

private data class PolarityStep(
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val durationMs: Int,
    val invertsMidLine: Boolean,
)

private data class PolarityPhrase(
    val lineIndex: Int,
    val line: ISyncedLine,
    val startMs: Int,
    val endMs: Int,
    val steps: List<PolarityStep>,
    val isComplexScript: Boolean,
    val isImpactSlam: Boolean,
    val baseSurface: PolaritySurface,
    val midLineSurface: PolaritySurface,
    val fullText: String,
)

private data class PolarityTimeline(
    val phrases: List<PolarityPhrase>,
    val instrumentalGaps: List<Pair<Int, Int>>,
)

private data class GhostEchoSnapshot(
    val layout: TextLayoutResult,
    val topLeft: Offset,
    val startClock: Float,
    val driftSign: Float,
)

private class PolarityClockState {
    var lastFrameNanos: Long = 0L
    var accumulatedSeconds: Float = 0f
    var motionSpeed: Float = 0f

    fun onLoopStart() {
        lastFrameNanos = 0L
    }

    fun forceStop() {
        lastFrameNanos = 0L
        motionSpeed = 0f
    }

    fun computeDeltaSeconds(frameNanos: Long): Float {
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameNanos
            return 0f
        }
        val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
        lastFrameNanos = frameNanos
        return dt
    }
}

private class PolarityGhostHolder {
    var lastPhraseIdx: Int = -1
    var lastStepIdx: Int = -1
    var lastLineCount: Int = 0
    var lastSurface: PolaritySurface? = null
    var lastLayout: TextLayoutResult? = null
    var lastTopLeft: Offset = Offset.Zero
    var activeEcho: GhostEchoSnapshot? = null
}

/**
 * **Polarity Cut** (`POLARITY_CUT`) kinetic lyrics mode:
 *
 * Pure Jetpack Compose high-contrast instant-cut typography engine (zero AGSL shaders)
 * with effortless 60–120fps performance across all Android versions:
 * - Instant 1-frame polarity flips between `PITCH_BLACK`, `CRISP_WHITE` (or night-safe
 *   midnight-slate when [softPolarityEnabled] is true), and artwork-derived `ACCENT_FLASH`.
 * - Additive word-by-word center accumulation with crisp `65ms` punch-in (never truncating
 *   or half-masking words) and fast-cadence 2-word breath chunking (`< 240ms/word`).
 * - Translucent ghost-echo line shift when wrapping or advancing within the same polarity.
 * - Giant stretched-serif Impact Slams spaced `>= 3` lines apart (Unicode-safe for Indic/Arabic).
 * - Minimalist 3-dot instrumental pulse (`• • •`) driven by a monotonic pause-to-freeze clock.
 */
@Composable
internal fun PolarityCutLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    accentColor: Color? = null,
    softPolarityEnabled: Boolean = false,
    cardCornerRadius: Dp = 0.dp,
    safeTopPadding: Dp = 104.dp,
    safeBottomPadding: Dp = 196.dp,
    onSurfaceLightChanged: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val textMeasurer = rememberTextMeasurer()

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

    val lyricsHash =
        remember(lines) {
            var h = lines.size
            for (i in lines.indices) {
                val l = lines[i]
                h = 31 * h + l.start
                h = 31 * h + l.lineText().hashCode()
            }
            h
        }

    val timeline =
        remember(lyricsHash) {
            buildPolarityTimeline(lines, lyricsHash)
        }

    val clockState = remember { PolarityClockState() }
    val ghostHolder = remember { PolarityGhostHolder() }
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    var clockSeconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled) {
        if (animationsDisabled || !isLifecycleResumed) {
            clockState.forceStop()
            return@LaunchedEffect
        }
        if (!isPlaying && clockState.motionSpeed <= 0.001f) {
            clockState.forceStop()
            return@LaunchedEffect
        }
        clockState.onLoopStart()
        while (true) {
            val shouldContinue =
                withFrameNanos { frameNanos ->
                    val dt = clockState.computeDeltaSeconds(frameNanos)
                    val targetSpeed =
                        if (latestIsPlaying.value && !latestAnimationsDisabled.value) 1f else 0f
                    val rate =
                        if (targetSpeed > clockState.motionSpeed) {
                            1f / POLARITY_PLAY_ACCEL_SECONDS
                        } else {
                            1f / POLARITY_PAUSE_DECEL_SECONDS
                        }
                    clockState.motionSpeed =
                        if (clockState.motionSpeed < targetSpeed) {
                            (clockState.motionSpeed + dt * rate).coerceAtMost(targetSpeed)
                        } else {
                            (clockState.motionSpeed - dt * rate).coerceAtLeast(targetSpeed)
                        }
                    clockState.accumulatedSeconds += dt * clockState.motionSpeed
                    clockSeconds = clockState.accumulatedSeconds
                    latestIsPlaying.value || clockState.motionSpeed > 0.001f
                }
            if (!shouldContinue) {
                clockState.forceStop()
                break
            }
        }
    }

    val clipShape = remember(cardCornerRadius) {
        if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
    }
    val clickInteractionSource = remember { MutableInteractionSource() }
    val latestOnSurfaceLightChanged = rememberUpdatedState(onSurfaceLightChanged)

    // Precompute 3 crisp polarity palettes once per (accentColor, softPolarityEnabled).
    val blackPalette = remember {
        PolarityPalette(bg = PolarityBlackBg, ink = PolarityBlackInk, isLightSurface = false)
    }
    val whitePalette = remember(softPolarityEnabled) {
        if (softPolarityEnabled) {
            PolarityPalette(bg = PolaritySoftWhiteBg, ink = PolaritySoftWhiteInk, isLightSurface = false)
        } else {
            PolarityPalette(bg = PolarityWhiteBg, ink = PolarityWhiteInk, isLightSurface = true)
        }
    }
    val accentPalette = remember(accentColor, softPolarityEnabled) {
        buildAccentPolarityPalette(accentColor, softPolarityEnabled)
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .clip(clipShape)
                .combinedClickable(
                    interactionSource = clickInteractionSource,
                    indication = null,
                    enabled = lines.isNotEmpty(),
                    onClick = {
                        val posMs = playbackPosition()
                        val idx = findActivePolarityPhraseIndex(timeline.phrases, posMs)
                        val target = timeline.phrases.getOrNull(idx)?.line ?: lines.firstOrNull { it.lineText().isNotBlank() }
                        target?.let(onLineClicked)
                    },
                    onLongClick = {
                        val posMs = playbackPosition()
                        val idx = findActivePolarityPhraseIndex(timeline.phrases, posMs)
                        val target = timeline.phrases.getOrNull(idx)?.line ?: lines.firstOrNull { it.lineText().isNotBlank() }
                        target?.let(onLinePressed)
                    },
                ),
    ) {
        val viewportW = if (maxWidth != Dp.Infinity && maxWidth > 0.dp) maxWidth else 360.dp
        val viewportH = if (maxHeight != Dp.Infinity && maxHeight > 0.dp) maxHeight else 640.dp
        val viewportWPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val viewportHPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)
        val safeTopPx = with(density) { safeTopPadding.toPx() }.coerceIn(0f, viewportHPx * 0.42f)
        val safeBottomPx = with(density) { safeBottomPadding.toPx() }.coerceIn(0f, viewportHPx * 0.42f)
        val safeHeightPx = (viewportHPx - safeTopPx - safeBottomPx).coerceAtLeast(120f)
        val safeWidthPx = (viewportWPx - with(density) { 48.dp.toPx() }).coerceAtLeast(100f)
        val safeCenterX = viewportWPx * 0.5f
        val safeCenterY = safeTopPx + safeHeightPx * 0.5f

        val posMs = playbackPosition()
        val phraseIdx = findActivePolarityPhraseIndex(timeline.phrases, posMs)
        val inBreak = isInsidePolarityGap(timeline, posMs, phraseIdx)
        val activePhrase = if (!inBreak && phraseIdx in timeline.phrases.indices) timeline.phrases[phraseIdx] else null
        val activeStepIdx = if (activePhrase != null) findActiveStepIndex(activePhrase.steps, posMs) else 0
        val activeStep = activePhrase?.steps?.getOrNull(activeStepIdx)

        // Instant 1-frame polarity state (ZERO crossfade!).
        val surface =
            when {
                activePhrase == null || inBreak -> PolaritySurface.PITCH_BLACK
                activeStep?.invertsMidLine == true -> activePhrase.midLineSurface
                else -> activePhrase.baseSurface
            }
        val palette =
            when (surface) {
                PolaritySurface.PITCH_BLACK -> blackPalette
                PolaritySurface.CRISP_WHITE -> whitePalette
                PolaritySurface.ACCENT_FLASH -> accentPalette
            }

        LaunchedEffect(palette.isLightSurface) {
            latestOnSurfaceLightChanged.value(palette.isLightSurface)
        }
        DisposableEffect(Unit) {
            onDispose { latestOnSurfaceLightChanged.value(false) }
        }

        // Memoized full-phrase layout sizing per (phraseIdx, viewportWPx, density) for zero jitter while adding words.
        val phraseFontSp =
            remember(phraseIdx, activePhrase, safeWidthPx, density.density, density.fontScale) {
                if (activePhrase == null) {
                    30f
                } else if (activePhrase.isImpactSlam) {
                    computeImpactSlamFontSp(
                        phrase = activePhrase,
                        safeWidthPx = safeWidthPx * 0.92f,
                        textMeasurer = textMeasurer,
                    )
                } else {
                    computeAdditiveFontSp(
                        phrase = activePhrase,
                        safeWidthPx = safeWidthPx,
                        textMeasurer = textMeasurer,
                    )
                }
            }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(palette.bg),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (activePhrase == null || activeStep == null || inBreak) {
                    drawThreeDotInstrumentalPulse(
                        center = Offset(safeCenterX, safeCenterY),
                        clockSeconds = clockSeconds,
                        dotColor = PolarityBlackInk,
                        density = density,
                    )
                    return@Canvas
                }

                if (activePhrase.isImpactSlam) {
                    val elapsedMs = (posMs - activePhrase.startMs).coerceAtLeast(0).toFloat()
                    val punchT = if (animationsDisabled) 1f else easeOutCubic((elapsedMs / POLARITY_SLAM_PUNCH_MS).coerceIn(0f, 1f))
                    val punchScale = 1.10f - 0.10f * punchT
                    val targetStretchY = if (activePhrase.isComplexScript) 1.18f else 1.52f
                    val displayStr =
                        if (activePhrase.isComplexScript) activePhrase.fullText
                        else activePhrase.fullText.uppercase(Locale.ROOT)
                    val slamStyle =
                        TextStyle(
                            fontFamily = if (activePhrase.isComplexScript) FontFamily.SansSerif else FontFamily.Serif,
                            fontWeight = if (activePhrase.isComplexScript) FontWeight.Black else FontWeight.Bold,
                            fontSize = phraseFontSp.sp,
                            lineHeight = (phraseFontSp * if (activePhrase.isComplexScript) 1.24f else 1.02f).sp,
                            letterSpacing = if (activePhrase.isComplexScript) 0.em else (-0.04).em,
                            textAlign = TextAlign.Center,
                            color = palette.ink,
                        )
                    val layout =
                        textMeasurer.measure(
                            text = displayStr,
                            style = slamStyle,
                            constraints = Constraints(maxWidth = safeWidthPx.toInt().coerceAtLeast(80)),
                        )
                    val textW = layout.size.width.toFloat()
                    val textH = layout.size.height.toFloat()
                    // Clamp vertical stretch cleanly inside 55% of safe height so controls never collide.
                    val maxStretch = if (textH > 1f) (safeHeightPx * 0.55f) / textH else targetStretchY
                    val clampedStretchY = min(targetStretchY, maxStretch).coerceAtLeast(1.0f)
                    val topLeft = Offset(safeCenterX - textW * 0.5f, safeCenterY - textH * 0.5f)

                    // Update ghost holder cleanly so next normal phrase can avoid stale echo.
                    ghostHolder.lastPhraseIdx = phraseIdx
                    ghostHolder.lastStepIdx = activeStepIdx
                    ghostHolder.lastLineCount = layout.lineCount
                    ghostHolder.lastSurface = surface
                    ghostHolder.lastLayout = layout
                    ghostHolder.lastTopLeft = topLeft

                    withTransform({
                        scale(
                            scaleX = punchScale,
                            scaleY = clampedStretchY * punchScale,
                            pivot = Offset(safeCenterX, safeCenterY),
                        )
                    }) {
                        drawText(
                            textLayoutResult = layout,
                            color = palette.ink,
                            topLeft = topLeft,
                        )
                    }
                } else {
                    val stepElapsedMs = (posMs - activeStep.startMs).coerceAtLeast(0).toFloat()
                    val revealT = if (animationsDisabled) 1f else easeOutCubic((stepElapsedMs / POLARITY_WORD_PUNCH_MS).coerceIn(0f, 1f))
                    val punchScale = 0.96f + 0.04f * revealT
                    val newestWordAlpha = (0.25f + 0.75f * revealT).coerceIn(0f, 1f)

                    val visibleAnnotated =
                        buildAdditiveAnnotatedString(
                            steps = activePhrase.steps,
                            activeStepIdx = activeStepIdx,
                            inkColor = palette.ink,
                            newestAlpha = newestWordAlpha,
                        )

                    val bodyStyle =
                        TextStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = if (activePhrase.isComplexScript) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = phraseFontSp.sp,
                            lineHeight = (phraseFontSp * if (activePhrase.isComplexScript) 1.32f else 1.18f).sp,
                            letterSpacing = if (activePhrase.isComplexScript) 0.em else (-0.025).em,
                            textAlign = TextAlign.Center,
                            color = palette.ink,
                        )

                    val layout =
                        textMeasurer.measure(
                            text = visibleAnnotated,
                            style = bodyStyle,
                            constraints = Constraints(maxWidth = safeWidthPx.toInt().coerceAtLeast(80)),
                        )
                    val topLeft =
                        Offset(
                            x = safeCenterX - layout.size.width * 0.5f,
                            y = safeCenterY - layout.size.height * 0.5f,
                        )

                    // Trigger crisp translucent ghost-echo on line wrap increase or same-polarity phrase shift.
                    val wrappedNewLine =
                        ghostHolder.lastPhraseIdx == phraseIdx &&
                            ghostHolder.lastStepIdx != activeStepIdx &&
                            layout.lineCount > ghostHolder.lastLineCount
                    val samePolarityPhraseShift =
                        ghostHolder.lastPhraseIdx != -1 &&
                            ghostHolder.lastPhraseIdx != phraseIdx &&
                            ghostHolder.lastSurface == surface

                    if ((wrappedNewLine || samePolarityPhraseShift) && !animationsDisabled) {
                        val prevLayout = ghostHolder.lastLayout
                        if (prevLayout != null) {
                            ghostHolder.activeEcho =
                                GhostEchoSnapshot(
                                    layout = prevLayout,
                                    topLeft = ghostHolder.lastTopLeft,
                                    startClock = clockSeconds,
                                    driftSign = if (wrappedNewLine) -1f else 1f,
                                )
                        }
                    }

                    ghostHolder.lastPhraseIdx = phraseIdx
                    ghostHolder.lastStepIdx = activeStepIdx
                    ghostHolder.lastLineCount = layout.lineCount
                    ghostHolder.lastSurface = surface
                    ghostHolder.lastLayout = layout
                    ghostHolder.lastTopLeft = topLeft

                    // Draw translucent ghost echo behind active text (0.24 -> 0 over 160ms FastOutLinearIn).
                    val echo = ghostHolder.activeEcho
                    if (echo != null) {
                        val echoElapsedMs = ((clockSeconds - echo.startClock) * 1000f).coerceAtLeast(0f)
                        if (echoElapsedMs <= POLARITY_GHOST_ECHO_MS) {
                            val rawT = (echoElapsedMs / POLARITY_GHOST_ECHO_MS).coerceIn(0f, 1f)
                            val easedT = FastOutLinearInEasing.transform(rawT)
                            val echoAlpha = 0.24f * (1f - easedT)
                            val driftY = echo.driftSign * with(density) { 6.dp.toPx() } * easedT
                            if (echoAlpha > 0.01f) {
                                drawText(
                                    textLayoutResult = echo.layout,
                                    color = palette.ink.copy(alpha = echoAlpha),
                                    topLeft = Offset(echo.topLeft.x, echo.topLeft.y + driftY),
                                )
                            }
                        } else {
                            ghostHolder.activeEcho = null
                        }
                    }

                    withTransform({
                        scale(scaleX = punchScale, scaleY = punchScale, pivot = Offset(safeCenterX, safeCenterY))
                    }) {
                        drawText(
                            textLayoutResult = layout,
                            topLeft = topLeft,
                        )
                    }
                }
            }
        }
    }
}

private fun buildAdditiveAnnotatedString(
    steps: List<PolarityStep>,
    activeStepIdx: Int,
    inkColor: Color,
    newestAlpha: Float,
): AnnotatedString =
    buildAnnotatedString {
        val lastVisible = activeStepIdx.coerceAtMost(steps.lastIndex)
        for (i in 0..lastVisible) {
            if (i > 0) append(' ')
            val color = if (i == lastVisible) inkColor.copy(alpha = newestAlpha) else inkColor
            pushStyle(SpanStyle(color = color))
            append(steps[i].text)
            pop()
        }
    }

private fun computeAdditiveFontSp(
    phrase: PolarityPhrase,
    safeWidthPx: Float,
    textMeasurer: TextMeasurer,
): Float {
    val candidates = floatArrayOf(34f, 32f, 30f, 28f, 26f)
    for (spSize in candidates) {
        val style =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = if (phrase.isComplexScript) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = spSize.sp,
                lineHeight = (spSize * if (phrase.isComplexScript) 1.32f else 1.18f).sp,
                letterSpacing = if (phrase.isComplexScript) 0.em else (-0.025).em,
                textAlign = TextAlign.Center,
            )
        val measured =
            textMeasurer.measure(
                text = phrase.fullText,
                style = style,
                constraints = Constraints(maxWidth = safeWidthPx.toInt().coerceAtLeast(80)),
            )
        if (measured.lineCount <= 3) return spSize
    }
    return 26f
}

private fun computeImpactSlamFontSp(
    phrase: PolarityPhrase,
    safeWidthPx: Float,
    textMeasurer: TextMeasurer,
): Float {
    val displayStr =
        if (phrase.isComplexScript) phrase.fullText
        else phrase.fullText.uppercase(Locale.ROOT)
    val maxSp = 78f
    val minSp = 44f
    val targetWidth = safeWidthPx * 0.86f
    var sizeSp = maxSp
    while (sizeSp > minSp) {
        val style =
            TextStyle(
                fontFamily = if (phrase.isComplexScript) FontFamily.SansSerif else FontFamily.Serif,
                fontWeight = if (phrase.isComplexScript) FontWeight.Black else FontWeight.Bold,
                fontSize = sizeSp.sp,
                letterSpacing = if (phrase.isComplexScript) 0.em else (-0.04).em,
            )
        val measured =
            textMeasurer.measure(
                text = displayStr,
                style = style,
                maxLines = 1,
                softWrap = false,
            )
        if (measured.size.width <= targetWidth) return sizeSp
        sizeSp -= 3f
    }
    return minSp
}

private fun buildAccentPolarityPalette(
    accentColor: Color?,
    softPolarityEnabled: Boolean,
): PolarityPalette {
    val base = accentColor ?: PolarityFallbackAccent
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(base.toArgb(), hsv)
    // Monochrome / missing artwork falls back cleanly to Electric Cyan (#2EE6F5).
    val vividBg =
        if (accentColor == null || accentColor.alpha <= 0.05f || hsv[1] < 0.18f) {
            PolarityFallbackAccent
        } else {
            hsv[1] = hsv[1].coerceIn(0.68f, 0.94f)
            hsv[2] = hsv[2].coerceIn(0.62f, 0.95f)
            Color(android.graphics.Color.HSVToColor(hsv))
        }

    return if (softPolarityEnabled) {
        // Calm jewel surface (~0.24-0.28 luminance) with crisp light ink for night-safe flips.
        val jewel = lerp(vividBg, Color(0xFF0E131D), 0.56f)
        PolarityPalette(
            bg = jewel,
            ink = Color(0xFFF3F6FA),
            isLightSurface = false,
        )
    } else {
        val isBright = vividBg.luminance() > 0.42f
        val ink = if (isBright) Color(0xFF080A0D) else Color.White
        PolarityPalette(
            bg = vividBg,
            ink = ink,
            isLightSurface = vividBg.luminance() > 0.55f,
        )
    }
}

private fun buildPolarityTimeline(
    lines: List<ISyncedLine>,
    lyricsHash: Int,
): PolarityTimeline {
    if (lines.isEmpty()) return PolarityTimeline(emptyList(), emptyList())

    val phrases = mutableListOf<PolarityPhrase>()
    val instrumentalGaps = mutableListOf<Pair<Int, Int>>()
    var prevNonBlankEndMs = -1
    var lastSlamLineIdx = -99
    var altIndex = 0

    for (lineIdx in lines.indices) {
        val line = lines[lineIdx]
        val rawText = line.lineText().trim()
        if (rawText.isEmpty()) continue

        val lineEndMs = computePolarityLineEndMs(lines, lineIdx)
        if (prevNonBlankEndMs >= 0 && line.start - prevNonBlankEndMs > POLARITY_INSTRUMENTAL_BREAK_MS) {
            instrumentalGaps += prevNonBlankEndMs to line.start
        }

        val words =
            if (line is KaraokeLine && line.syllables.isNotEmpty()) {
                mergePolaritySyllables(line, lineEndMs)
            } else {
                synthesizePolarityWords(rawText, line.start, lineEndMs)
            }
        if (words.isEmpty()) continue

        val lineDurationMs = (lineEndMs - line.start).coerceAtLeast(words.size * 120)
        val msPerWord = lineDurationMs.toFloat() / words.size.coerceAtLeast(1)
        val paced =
            if (msPerWord < POLARITY_FAST_CADENCE_MS && words.size >= 3) {
                groupPolarityFastChunks(words)
            } else {
                words
            }

        val maxWordDurMs = paced.maxOf { (it.second.second - it.second.first).coerceAtLeast(0) }
        val isComplex = polarityHasComplexScript(rawText)
        val isShortPunch = words.size in 1..3 && rawText.length <= 14
        val canSlam = (lineIdx - lastSlamLineIdx) >= POLARITY_SLAM_MIN_SPACING_LINES
        val isImpactSlam = canSlam && (isShortPunch || maxWordDurMs >= 750)

        val rng = PolarityMulberry32((lineIdx * 7919) xor rawText.hashCode() xor lyricsHash)
        val baseSurface: PolaritySurface
        val midLineSurface: PolaritySurface

        if (isImpactSlam) {
            lastSlamLineIdx = lineIdx
            baseSurface = if (rng.nextFloat() < 0.25f) PolaritySurface.ACCENT_FLASH else PolaritySurface.PITCH_BLACK
            midLineSurface = baseSurface
        } else {
            // Alternate rhythmically between Pitch Black and Crisp White, ~1 in 4 Accent Flash.
            baseSurface =
                if (rng.nextFloat() < 0.24f) {
                    PolaritySurface.ACCENT_FLASH
                } else if (altIndex % 2 == 0) {
                    PolaritySurface.PITCH_BLACK
                } else {
                    PolaritySurface.CRISP_WHITE
                }
            altIndex++
            midLineSurface =
                when (baseSurface) {
                    PolaritySurface.PITCH_BLACK -> PolaritySurface.CRISP_WHITE
                    PolaritySurface.CRISP_WHITE -> PolaritySurface.PITCH_BLACK
                    PolaritySurface.ACCENT_FLASH -> PolaritySurface.PITCH_BLACK
                }
        }

        // Allow at most ONE mid-line beat inversion on lines with >= 4 word steps.
        val midInvertIndex =
            if (!isImpactSlam && paced.size >= 4 && rng.nextFloat() < 0.55f) {
                paced.lastIndex
            } else {
                -1
            }

        val steps =
            paced.mapIndexed { idx, (text, timing) ->
                val durMs = (timing.second - timing.first).coerceAtLeast(80)
                PolarityStep(
                    text = text,
                    startMs = timing.first,
                    endMs = timing.second,
                    durationMs = durMs,
                    invertsMidLine = idx >= midInvertIndex && midInvertIndex >= 0,
                )
            }

        phrases +=
            PolarityPhrase(
                lineIndex = lineIdx,
                line = line,
                startMs = line.start,
                endMs = lineEndMs,
                steps = steps,
                isComplexScript = isComplex,
                isImpactSlam = isImpactSlam,
                baseSurface = baseSurface,
                midLineSurface = midLineSurface,
                fullText = steps.joinToString(" ") { it.text },
            )
        prevNonBlankEndMs = lineEndMs
    }

    return PolarityTimeline(phrases = phrases, instrumentalGaps = instrumentalGaps)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawThreeDotInstrumentalPulse(
    center: Offset,
    clockSeconds: Float,
    dotColor: Color,
    density: Density,
) {
    val dotDiameterPx = with(density) { 7.dp.toPx() }
    val dotSpacingPx = with(density) { 14.dp.toPx() }
    val stepPx = dotDiameterPx + dotSpacingPx
    val baseRadiusPx = dotDiameterPx * 0.5f

    for (i in -1..1) {
        val phase = clockSeconds * 3.0f - i * 0.85f
        val wave = 0.5f + 0.5f * sin(phase)
        val scale = 0.85f + 0.27f * wave
        val alpha = 0.25f + 0.67f * wave
        drawCircle(
            color = dotColor.copy(alpha = alpha),
            radius = baseRadiusPx * scale,
            center = Offset(center.x + i * stepPx, center.y),
        )
    }
}

private fun findActivePolarityPhraseIndex(
    phrases: List<PolarityPhrase>,
    posMs: Int,
): Int {
    if (phrases.isEmpty()) return -1
    if (posMs < phrases.first().startMs) return -1
    var lo = 0
    var hi = phrases.lastIndex
    var best = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (phrases[mid].startMs <= posMs) {
            best = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return best
}

private fun findActiveStepIndex(
    steps: List<PolarityStep>,
    posMs: Int,
): Int {
    if (steps.isEmpty()) return 0
    var active = 0
    for (i in steps.indices) {
        if (steps[i].startMs <= posMs) {
            active = i
        } else {
            break
        }
    }
    return active
}

private fun isInsidePolarityGap(
    timeline: PolarityTimeline,
    posMs: Int,
    phraseIdx: Int,
): Boolean {
    if (timeline.phrases.isEmpty() || phraseIdx < 0) return true
    for ((gapStart, gapEnd) in timeline.instrumentalGaps) {
        if (posMs in (gapStart + 1) until gapEnd) return true
    }
    val lastPhrase = timeline.phrases.last()
    return posMs > lastPhrase.endMs + POLARITY_INSTRUMENTAL_BREAK_MS
}

private fun computePolarityLineEndMs(
    lines: List<ISyncedLine>,
    index: Int,
): Int {
    val line = lines[index]
    if (line.end > line.start + 250) return line.end
    val nextStart = lines.getOrNull(index + 1)?.start ?: (line.start + 3400)
    return max(line.start + 950, min(nextStart, line.start + 5600))
}

private fun groupPolarityFastChunks(
    words: List<Pair<String, Pair<Int, Int>>>,
): List<Pair<String, Pair<Int, Int>>> {
    val result = mutableListOf<Pair<String, Pair<Int, Int>>>()
    var i = 0
    while (i < words.size) {
        val cur = words[i]
        val next = words.getOrNull(i + 1)
        val curEndsSentence = cur.first.lastOrNull() in setOf(',', '.', '!', '?', ';', ':', '—')
        val combinedLen = if (next != null) cur.first.length + 1 + next.first.length else Int.MAX_VALUE
        if (next != null && !curEndsSentence && combinedLen <= POLARITY_MAX_FAST_CHUNK_CHARS) {
            result += "${cur.first} ${next.first}" to (cur.second.first to next.second.second)
            i += 2
        } else {
            result += cur
            i += 1
        }
    }
    return result
}

private fun mergePolaritySyllables(
    line: KaraokeLine,
    lineEndMs: Int,
): List<Pair<String, Pair<Int, Int>>> {
    val words = mutableListOf<Pair<String, Pair<Int, Int>>>()
    val buf = StringBuilder()
    var wStart = -1
    var wEnd = -1

    fun flushWord() {
        val cleaned = buf.toString().trim()
        if (cleaned.isNotEmpty()) {
            val start = if (wStart >= 0) wStart else line.start
            val end = if (wEnd > start) wEnd else start + 220
            words += cleaned to (start to end)
        }
        buf.setLength(0)
        wStart = -1
        wEnd = -1
    }

    for (syllable in line.syllables) {
        val part = syllable.content
        if (part.isEmpty()) continue
        if (part.isBlank()) {
            flushWord()
            continue
        }
        if (part.startsWith(" ") && buf.isNotEmpty()) flushWord()
        val trimmedStart = part.trimStart()
        val pieces = trimmedStart.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (pieces.size <= 1) {
            if (wStart < 0) wStart = syllable.start
            wEnd = if (syllable.end > syllable.start) syllable.end else max(wEnd, syllable.start + 160)
            buf.append(part.trim())
            if (part.endsWith(" ")) flushWord()
        } else {
            val sStart = syllable.start
            val sEnd = if (syllable.end > syllable.start) syllable.end else lineEndMs
            val span = (sEnd - sStart).coerceAtLeast(pieces.size * 110)
            val totalLen = pieces.sumOf { it.length.coerceAtLeast(1) }.toFloat()
            var cursor = sStart.toFloat()
            for (pIdx in pieces.indices) {
                val piece = pieces[pIdx]
                val dur = span * (piece.length.coerceAtLeast(1) / totalLen)
                if (pIdx == 0 && buf.isNotEmpty()) {
                    buf.append(piece)
                    wEnd = (cursor + dur).toInt()
                    flushWord()
                } else if (pIdx == pieces.lastIndex && !part.endsWith(" ")) {
                    wStart = cursor.toInt()
                    wEnd = (cursor + dur).toInt()
                    buf.append(piece)
                } else {
                    words += piece to (cursor.toInt() to (cursor + dur).toInt())
                }
                cursor += dur
            }
        }
    }
    flushWord()
    return words
}

private fun synthesizePolarityWords(
    rawText: String,
    startMs: Int,
    endMs: Int,
): List<Pair<String, Pair<Int, Int>>> {
    val parts = rawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return emptyList()
    val span = (endMs - startMs).coerceAtLeast(parts.size * 140)
    val totalWeight = parts.sumOf { it.length.coerceAtLeast(1) }.toFloat()
    val result = ArrayList<Pair<String, Pair<Int, Int>>>(parts.size)
    var cursor = startMs.toFloat()
    for (p in parts) {
        val dur = span * (p.length.coerceAtLeast(1) / totalWeight)
        result += p to (cursor.toInt() to (cursor + dur).toInt())
        cursor += dur
    }
    return result
}

private fun polarityHasComplexScript(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        if (code in 0x0590..0x06FF ||
            code in 0x0900..0x0DFF ||
            code in 0x0E00..0x0E7F ||
            code > 0x024F
        ) {
            return true
        }
    }
    return false
}

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}

private class PolarityMulberry32(seed: Int) {
    private var state: Int = seed

    fun nextFloat(): Float {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
        val out = (t xor (t ushr 14)).toLong() and 0xFFFFFFFFL
        return out.toFloat() / 4294967296f
    }
}
