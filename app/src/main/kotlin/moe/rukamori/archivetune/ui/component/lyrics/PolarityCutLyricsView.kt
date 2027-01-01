/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.mutableIntStateOf
import moe.rukamori.archivetune.constants.BeatGlitchLyricsKey
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.utils.rememberPreference
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import java.util.Locale
import kotlin.math.abs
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
internal val PolarityFallbackAccent = Color(0xFF18D6E8)

private val PolarityCuratedFallbacks =
    listOf(
        Color(0xFFFF3B1F), // Swiss Vermilion
        Color(0xFFFFB800), // Warm Amber
        Color(0xFF18D6E8), // Electric Cyan
        Color(0xFFB7F000), // Acid Lime
        Color(0xFF2455FF), // Cobalt Poster
    )

private const val POLARITY_INSTRUMENTAL_BREAK_MS = 3000
private const val POLARITY_FAST_CADENCE_MS = 240f
private const val POLARITY_MAX_FAST_CHUNK_CHARS = 14
private const val POLARITY_RAPID_PUNCH_MS = 75f
private const val POLARITY_WORD_SLIDE_MS = 80f
private const val POLARITY_GHOST_ECHO_MS = 130f
private const val POLARITY_GHOST_MAX_ALPHA = 0.20f
private const val POLARITY_SLAM_PUNCH_MS = 85f
private const val POLARITY_SHUTTER_WIPE_MS = 115f
private const val POLARITY_SEEK_CLEAR_MS = 600
private const val POLARITY_PAUSE_DECEL_SECONDS = 0.30f
private const val POLARITY_PLAY_ACCEL_SECONDS = 0.22f
private const val POLARITY_CORNER_FLEX_MS = 90f

private enum class PolaritySurface {
    PITCH_BLACK,
    CRISP_WHITE,
    ACCENT_FLASH,
}

private enum class PolarityChoreography {
    DONT_BLINK_RAPID,
    EDITORIAL_CONTRAST_BUILD,
    CHUNKED_SERIF_SLAM,
}

private enum class ShutterDirection {
    LEFT_TO_RIGHT,
    BOTTOM_TO_TOP,
    CENTER_OUT_SPLIT,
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

private data class PolaritySlamChunk(
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val durationMs: Int,
    val surface: PolaritySurface,
)

private data class PolarityPhrase(
    val lineIndex: Int,
    val line: ISyncedLine,
    val startMs: Int,
    val endMs: Int,
    val steps: List<PolarityStep>,
    val slamChunks: List<PolaritySlamChunk>,
    val isComplexScript: Boolean,
    val choreography: PolarityChoreography,
    val focalStepIndex: Int,
    val focalUsesHighlightBlock: Boolean,
    val baseSurface: PolaritySurface,
    val midLineSurface: PolaritySurface,
    val useShutterWipe: Boolean,
    val shutterDirection: ShutterDirection,
    val fullText: String,
)

private data class PolarityTimeline(
    val phrases: List<PolarityPhrase>,
    val instrumentalGaps: List<Pair<Int, Int>>,
)

private data class GhostEchoSnapshot(
    val layout: TextLayoutResult,
    val topLeft: Offset,
    val startPosMs: Int,
    val phraseIdx: Int,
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

private class PolarityTransitionState {
    var lastPhraseIdx: Int = -1
    var lastStepIdx: Int = -1
    var lastLineCount: Int = 0
    var lastPosMs: Int = -1
    var lastSurface: PolaritySurface? = null
    var lastLayout: TextLayoutResult? = null
    var lastTopLeft: Offset = Offset.Zero
    var activeEcho: GhostEchoSnapshot? = null

    var shutterStartPosMs: Int = -1
    var shutterFromSurface: PolaritySurface? = null
    var shutterToSurface: PolaritySurface? = null
    var shutterDirection: ShutterDirection = ShutterDirection.LEFT_TO_RIGHT

    fun clearEcho() {
        activeEcho = null
    }

    fun clearShutter() {
        shutterStartPosMs = -1
        shutterFromSurface = null
        shutterToSurface = null
    }
}

/**
 * **Polarity Cut** (`POLARITY_CUT`) kinetic lyrics mode:
 *
 * Pure Jetpack Compose Swiss Brutalist / Apple "Don't Blink" typography engine (zero AGSL shaders,
 * 60–120fps on all Android versions):
 * - 4 distinct kinetic choreography modes: `DONT_BLINK_RAPID`, `EDITORIAL_CONTRAST_BUILD`,
 *   chunked `CHUNKED_SERIF_SLAM` (never static 6s walls), and razor `SHUTTER_WIPE_CUT` slices.
 * - Living cinema pressure push (`1.00f -> 1.055f`) on held words/slams.
 * - Zero stuck double-text ghosts (strict `<= 0.20f`, `130ms` linear decay, immediate clear on
 *   pause / line change / seek `> 600ms`).
 * - Swiss micro-HUD framing (corner registration crosshairs, counter, tag, progress hairline).
 * - Tactile **Tap-to-Invert** press-and-hold polarity inversion with micro-haptics.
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
    songTitle: String = "",
    softPolarityEnabled: Boolean = false,
    isLockScreen: Boolean = false,
    cardCornerRadius: Dp = 0.dp,
    safeTopPadding: Dp = 104.dp,
    safeBottomPadding: Dp = 196.dp,
    onSurfaceLightChanged: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val view = LocalView.current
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

    val timeline = remember(lyricsHash) { buildPolarityTimeline(lines, lyricsHash) }
    val clockState = remember { PolarityClockState() }
    val transitionState = remember { PolarityTransitionState() }
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    var clockSeconds by remember { mutableFloatStateOf(0f) }
    var isPressInverted by remember { mutableStateOf(false) }

    // Non-rainbow Aura glitch + subwoofer beat thump gated by calm/feel-good auto-intensity gate.
    val beatGlitchEnabled by rememberPreference(BeatGlitchLyricsKey, defaultValue = true)
    val isBluetoothOutput = rememberIsBluetoothAudioOutput()
    var phonkGlitchPower by remember { mutableFloatStateOf(0f) }
    var phonkBeatImpact by remember { mutableFloatStateOf(0f) }
    var phonkRecoilSign by remember { mutableFloatStateOf(1f) }
    var phonkGlitchTick by remember { mutableIntStateOf(0) }
    val polarityTapActive = beatGlitchEnabled && isPlaying && !animationsDisabled && isLifecycleResumed
    DisposableEffect(polarityTapActive) {
        if (polarityTapActive) OzoneAudioEnergyBus.acquireVisualizerTap()
        onDispose { if (polarityTapActive) OzoneAudioEnergyBus.releaseVisualizerTap() }
    }
    LaunchedEffect(polarityTapActive, isBluetoothOutput) {
        if (!polarityTapActive) {
            phonkGlitchPower = 0f
            phonkBeatImpact = 0f
            return@LaunchedEffect
        }
        var lastKick = 0L
        var kickPunch = 0f
        var heavyBeatGate = 0f
        var lastStepMs = 0L
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = frameNanos
                val nowMs = android.os.SystemClock.elapsedRealtime()
                val snap = OzoneAudioEnergyBus.readSnapshot(nowMs, isBluetoothOutput)
                // Calm / feel-good songs (Indrajaalam, Solace) stay 0f pure crisp editorial Polarity Cut;
                // heavy-beat / Phonk tracks (DEVASTATION) open smoothly to 1f.
                val bassMassGate = ((snap.rawSubEnergy - 0.055f) / 0.095f).coerceIn(0f, 1f)
                val rhythmGate = ((snap.punchRatio - 0.36f) / 0.18f).coerceIn(0f, 1f)
                val rawGate = (bassMassGate * 0.55f + rhythmGate * 0.45f).coerceIn(0f, 1f)
                val targetGate = if (snap.isLive) rawGate else 0f
                val gateTau = if (targetGate > heavyBeatGate) 0.6f else 1.2f
                heavyBeatGate =
                    (heavyBeatGate + (targetGate - heavyBeatGate) * (1f - kotlin.math.exp(-dt / gateTau)))
                        .coerceIn(0f, 1f)
                val effectIntensity =
                    if (heavyBeatGate < 0.25f) 0f
                    else ((heavyBeatGate - 0.25f) / 0.75f).coerceIn(0f, 1f)

                if (snap.isLive && effectIntensity > 0.01f) {
                    if (snap.kickCounter > lastKick) {
                        lastKick = snap.kickCounter
                        kickPunch = maxOf(kickPunch, snap.kickStrength)
                        phonkRecoilSign = -phonkRecoilSign
                    } else if (snap.kickCounter < lastKick) {
                        lastKick = snap.kickCounter
                    }
                    val impact = maxOf(kickPunch, snap.bassDrive * 0.85f + snap.bassTransient * 0.45f) * effectIntensity
                    phonkBeatImpact = impact.coerceIn(0f, 1f)
                    phonkGlitchPower = computeBeatGlitchPower(impact, snap.highTransient * effectIntensity)
                    if (phonkGlitchPower > 0.06f && (nowMs - lastStepMs) >= 34L) {
                        lastStepMs = nowMs
                        phonkGlitchTick++
                    }
                } else {
                    if (snap.kickCounter > lastKick || snap.kickCounter < lastKick) {
                        lastKick = snap.kickCounter
                    }
                    phonkBeatImpact *= kotlin.math.exp(-dt * 9f)
                    phonkGlitchPower *= kotlin.math.exp(-dt * 11f)
                }
                kickPunch *= kotlin.math.exp(-dt * 11f)
            }
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            transitionState.clearEcho()
            transitionState.clearShutter()
        }
    }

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
    val accentPalette = remember(accentColor, songTitle, softPolarityEnabled) {
        buildAccentPolarityPalette(accentColor, songTitle, softPolarityEnabled)
    }

    fun paletteFor(surface: PolaritySurface): PolarityPalette =
        when (surface) {
            PolaritySurface.PITCH_BLACK -> blackPalette
            PolaritySurface.CRISP_WHITE -> whitePalette
            PolaritySurface.ACCENT_FLASH -> accentPalette
        }

    fun invertedSurfaceOf(surface: PolaritySurface): PolaritySurface =
        when (surface) {
            PolaritySurface.PITCH_BLACK -> PolaritySurface.CRISP_WHITE
            PolaritySurface.CRISP_WHITE -> PolaritySurface.PITCH_BLACK
            PolaritySurface.ACCENT_FLASH -> PolaritySurface.PITCH_BLACK
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .clip(clipShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        isPressInverted = true
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        waitForUpOrCancellation()
                        isPressInverted = false
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
                .combinedClickable(
                    interactionSource = clickInteractionSource,
                    indication = null,
                    enabled = lines.isNotEmpty(),
                    onClick = {
                        val posMs = playbackPosition()
                        val idx = findActivePolarityPhraseIndex(timeline.phrases, posMs)
                        val target =
                            timeline.phrases.getOrNull(idx)?.line
                                ?: lines.firstOrNull { it.lineText().isNotBlank() }
                        target?.let(onLineClicked)
                    },
                    onLongClick = {
                        val posMs = playbackPosition()
                        val idx = findActivePolarityPhraseIndex(timeline.phrases, posMs)
                        val target =
                            timeline.phrases.getOrNull(idx)?.line
                                ?: lines.firstOrNull { it.lineText().isNotBlank() }
                        target?.let(onLinePressed)
                    },
                ),
    ) {
        val viewportW = if (maxWidth != Dp.Infinity && maxWidth > 0.dp) maxWidth else 360.dp
        val viewportH = if (maxHeight != Dp.Infinity && maxHeight > 0.dp) maxHeight else 640.dp
        val isCompactViewport = viewportH < 480.dp
        val viewportWPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val viewportHPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)
        val safeTopPx = with(density) { safeTopPadding.toPx() }.coerceIn(0f, viewportHPx * 0.36f)
        val safeBottomPx = with(density) { safeBottomPadding.toPx() }.coerceIn(0f, viewportHPx * 0.36f)

        // Pin Swiss HUD labels cleanly to the top/bottom safe header bars so they NEVER overlap lyrics.
        val hudTopY =
            if (isCompactViewport) with(density) { 18.dp.toPx() }
            else (safeTopPx + with(density) { 12.dp.toPx() }).coerceAtMost(viewportHPx * 0.24f)
        val hudBotY =
            if (isCompactViewport) viewportHPx - with(density) { 16.dp.toPx() }
            else (viewportHPx - safeBottomPx - with(density) { 12.dp.toPx() }).coerceAtLeast(viewportHPx * 0.76f)
        val lyricTopPx = hudTopY + with(density) { 26.dp.toPx() }
        val lyricBotPx = hudBotY - with(density) { 22.dp.toPx() }
        val safeHeightPx = (lyricBotPx - lyricTopPx).coerceAtLeast(60f)
        val horizPadPx = with(density) { (if (isCompactViewport) 40.dp else 48.dp).toPx() }
        val safeWidthPx = (viewportWPx - horizPadPx).coerceAtLeast(80f)
        val safeCenterX = viewportWPx * 0.5f
        val safeCenterY = lyricTopPx + safeHeightPx * 0.5f

        val posMs = playbackPosition()
        val phraseIdx = findActivePolarityPhraseIndex(timeline.phrases, posMs)
        val inBreak = isInsidePolarityGap(timeline, posMs, phraseIdx)
        val activePhrase = if (!inBreak && phraseIdx in timeline.phrases.indices) timeline.phrases[phraseIdx] else null
        val activeStepIdx = if (activePhrase != null) findActiveStepIndex(activePhrase.steps, posMs) else 0
        val activeStep = activePhrase?.steps?.getOrNull(activeStepIdx)
        val activeSlamChunk =
            if (activePhrase != null && activePhrase.choreography == PolarityChoreography.CHUNKED_SERIF_SLAM) {
                findActiveSlamChunk(activePhrase.slamChunks, posMs)
            } else {
                null
            }

        val isSeekJump =
            transitionState.lastPosMs >= 0 && abs(posMs - transitionState.lastPosMs) > POLARITY_SEEK_CLEAR_MS
        if (isSeekJump || !isPlaying) {
            transitionState.clearEcho()
        }
        if (isSeekJump || !isPlaying) {
            transitionState.clearShutter()
        }

        val rawSurface =
            when {
                activePhrase == null || inBreak -> PolaritySurface.PITCH_BLACK
                activeSlamChunk != null -> activeSlamChunk.surface
                activeStep?.invertsMidLine == true -> activePhrase.midLineSurface
                else -> activePhrase.baseSurface
            }
        val targetSurface = if (isPressInverted) invertedSurfaceOf(rawSurface) else rawSurface
        val targetPalette = paletteFor(targetSurface)

        // Detect polarity flip and optionally launch a 115ms razor Shutter Wipe.
        val prevSurface = transitionState.lastSurface
        if (!isPressInverted &&
            isPlaying &&
            !animationsDisabled &&
            !isSeekJump &&
            prevSurface != null &&
            prevSurface != targetSurface &&
            activePhrase != null &&
            activePhrase.useShutterWipe
        ) {
            transitionState.shutterStartPosMs = posMs
            transitionState.shutterFromSurface = prevSurface
            transitionState.shutterToSurface = targetSurface
            transitionState.shutterDirection = activePhrase.shutterDirection
        }

        val shutterProgress: Float =
            if (!isPressInverted &&
                isPlaying &&
                !animationsDisabled &&
                transitionState.shutterStartPosMs >= 0 &&
                transitionState.shutterToSurface == targetSurface
            ) {
                val elapsed = (posMs - transitionState.shutterStartPosMs).coerceAtLeast(0).toFloat()
                if (elapsed <= POLARITY_SHUTTER_WIPE_MS) {
                    easeOutCubic((elapsed / POLARITY_SHUTTER_WIPE_MS).coerceIn(0f, 1f))
                } else {
                    transitionState.clearShutter()
                    1f
                }
            } else {
                1f
            }

        val showShutterWipe =
            shutterProgress < 0.995f &&
                transitionState.shutterFromSurface != null &&
                transitionState.shutterToSurface != null

        LaunchedEffect(targetPalette.isLightSurface) {
            latestOnSurfaceLightChanged.value(targetPalette.isLightSurface)
        }
        DisposableEffect(Unit) {
            onDispose { latestOnSurfaceLightChanged.value(false) }
        }

        // Precompute editorial font size for the current phrase (zero jitter on additive builds).
        val editorialFontSp =
            remember(phraseIdx, activePhrase, safeWidthPx, density.density, density.fontScale) {
                if (activePhrase == null) {
                    30f
                } else {
                    computeAdditiveFontSp(
                        phrase = activePhrase,
                        safeWidthPx = safeWidthPx,
                        textMeasurer = textMeasurer,
                    )
                }
            }

        // Clear ghost echo immediately if the active line index changed.
        if (transitionState.lastPhraseIdx != phraseIdx) {
            transitionState.clearEcho()
        }

        val pressPunch = if (isPressInverted) 1.035f else 1f
        val hudTag =
            when {
                activePhrase == null || inBreak -> "SYNC"
                isPressInverted || showShutterWipe -> "CUT"
                activePhrase.choreography == PolarityChoreography.CHUNKED_SERIF_SLAM -> "SLAM"
                activeStep?.invertsMidLine == true -> "INVERT"
                else -> "SYNC"
            }

        val lineProgress =
            if (activePhrase != null && !inBreak) {
                val span = (activePhrase.endMs - activePhrase.startMs).coerceAtLeast(250).toFloat()
                ((posMs - activePhrase.startMs).toFloat() / span).coerceIn(0f, 1f)
            } else {
                0f
            }

        val cornerFlexElapsedMs =
            when {
                activeSlamChunk != null -> (posMs - activeSlamChunk.startMs).coerceAtLeast(0).toFloat()
                activeStep != null -> (posMs - activeStep.startMs).coerceAtLeast(0).toFloat()
                else -> 999f
            }
        val cornerFlexPx =
            if (!animationsDisabled && cornerFlexElapsedMs < POLARITY_CORNER_FLEX_MS) {
                val t = 1f - (cornerFlexElapsedMs / POLARITY_CORNER_FLEX_MS)
                with(density) { 2.dp.toPx() } * t
            } else {
                0f
            }

        // Layer drawing helper:
        // - Background fills 100% opaque edge-to-edge & NEVER scales/shifts (zero album-cover bleed!).
        // - Beat scale-punch & non-rainbow slice glitch apply ONLY to the inner typography canvas!
        @Composable
        fun PolaritySceneLayer(
            palette: PolarityPalette,
            allowEchoUpdate: Boolean,
        ) {
            Box(modifier = Modifier.fillMaxSize().clipToBounds().background(palette.bg)) {
                // Inner typography canvas (strictly clipped inside the opaque card).
                Canvas(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .graphicsLayer {
                                val s = 1.0f + phonkBeatImpact * 0.06f
                                scaleX = s
                                scaleY = s
                            }
                            .beatGlitchEffect(
                                glitchPower = phonkGlitchPower * 0.82f,
                                beatImpact = phonkBeatImpact * 0.65f,
                                recoilSign = phonkRecoilSign,
                                glitchTick = phonkGlitchTick,
                            ),
                ) {
                    if (activePhrase == null || activeStep == null || inBreak) {
                        drawThreeDotInstrumentalPulse(
                            center = Offset(safeCenterX, safeCenterY),
                            clockSeconds = clockSeconds,
                            dotColor = palette.ink,
                            density = density,
                        )
                    } else {
                        when (activePhrase.choreography) {
                            PolarityChoreography.CHUNKED_SERIF_SLAM -> {
                                val chunk = activeSlamChunk ?: activePhrase.slamChunks.firstOrNull()
                                if (chunk != null) {
                                    drawChunkedSerifSlam(
                                        chunk = chunk,
                                        isComplexScript = activePhrase.isComplexScript,
                                        posMs = posMs,
                                        palette = palette,
                                        safeCenterX = safeCenterX,
                                        safeCenterY = safeCenterY,
                                        safeWidthPx = safeWidthPx,
                                        safeHeightPx = safeHeightPx,
                                        pressPunch = pressPunch,
                                        animationsDisabled = animationsDisabled,
                                        textMeasurer = textMeasurer,
                                    )
                                }
                            }
                            PolarityChoreography.DONT_BLINK_RAPID -> {
                                drawDontBlinkRapid(
                                    step = activeStep,
                                    stepIndex = activeStepIdx,
                                    isComplexScript = activePhrase.isComplexScript,
                                    posMs = posMs,
                                    palette = palette,
                                    safeCenterX = safeCenterX,
                                    safeCenterY = safeCenterY,
                                    safeWidthPx = safeWidthPx,
                                    pressPunch = pressPunch,
                                    animationsDisabled = animationsDisabled,
                                    density = density,
                                    textMeasurer = textMeasurer,
                                )
                            }
                            PolarityChoreography.EDITORIAL_CONTRAST_BUILD -> {
                                drawEditorialContrastBuild(
                                    phrase = activePhrase,
                                    phraseIdx = phraseIdx,
                                    activeStepIdx = activeStepIdx,
                                    activeStep = activeStep,
                                    posMs = posMs,
                                    isPlaying = isPlaying,
                                    editorialFontSp = editorialFontSp,
                                    palette = palette,
                                    safeCenterX = safeCenterX,
                                    safeCenterY = safeCenterY,
                                    safeWidthPx = safeWidthPx,
                                    pressPunch = pressPunch,
                                    animationsDisabled = animationsDisabled,
                                    density = density,
                                    textMeasurer = textMeasurer,
                                    transitionState = transitionState,
                                    allowEchoUpdate = allowEchoUpdate,
                                )
                            }
                        }
                    }
                }

                // Stationary Swiss Brutalist Micro-HUD framing pinned outside the lyric area.
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawSwissMicroHud(
                        ink = palette.ink,
                        viewportWidth = size.width,
                        hudTopY = hudTopY,
                        hudBotY = hudBotY,
                        cornerFlexPx = cornerFlexPx,
                        lineNumber = if (phraseIdx >= 0) phraseIdx + 1 else 0,
                        totalLines = timeline.phrases.size,
                        tag = hudTag,
                        lineProgress = lineProgress,
                        isLockScreen = isLockScreen,
                        isCompact = isCompactViewport,
                        density = density,
                        textMeasurer = textMeasurer,
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
            if (showShutterWipe) {
                val fromPalette = paletteFor(transitionState.shutterFromSurface ?: targetSurface)
                PolaritySceneLayer(palette = fromPalette, allowEchoUpdate = false)

                val dir = transitionState.shutterDirection
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                when (dir) {
                                    ShutterDirection.LEFT_TO_RIGHT -> {
                                        clipRect(
                                            left = 0f,
                                            top = 0f,
                                            right = size.width * shutterProgress,
                                            bottom = size.height,
                                        ) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                    ShutterDirection.BOTTOM_TO_TOP -> {
                                        clipRect(
                                            left = 0f,
                                            top = size.height * (1f - shutterProgress),
                                            right = size.width,
                                            bottom = size.height,
                                        ) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                    ShutterDirection.CENTER_OUT_SPLIT -> {
                                        val halfW = size.width * 0.5f * shutterProgress
                                        clipRect(
                                            left = size.width * 0.5f - halfW,
                                            top = 0f,
                                            right = size.width * 0.5f + halfW,
                                            bottom = size.height,
                                        ) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                }
                            },
                ) {
                    PolaritySceneLayer(palette = targetPalette, allowEchoUpdate = true)
                }
            } else {
                PolaritySceneLayer(palette = targetPalette, allowEchoUpdate = true)
            }
        }

        transitionState.lastPhraseIdx = phraseIdx
        transitionState.lastStepIdx = activeStepIdx
        transitionState.lastPosMs = posMs
        transitionState.lastSurface = targetSurface
    }
}

private fun DrawScope.drawChunkedSerifSlam(
    chunk: PolaritySlamChunk,
    isComplexScript: Boolean,
    posMs: Int,
    palette: PolarityPalette,
    safeCenterX: Float,
    safeCenterY: Float,
    safeWidthPx: Float,
    safeHeightPx: Float,
    pressPunch: Float,
    animationsDisabled: Boolean,
    textMeasurer: TextMeasurer,
) {
    val elapsedMs = (posMs - chunk.startMs).coerceAtLeast(0).toFloat()
    val punchT = if (animationsDisabled) 1f else easeOutCubic((elapsedMs / POLARITY_SLAM_PUNCH_MS).coerceIn(0f, 1f))
    val slamKick = 1.10f - 0.10f * punchT

    // Living cinema pressure hold push (1.00f -> 1.055f over the cue's duration).
    val holdProgress =
        if (animationsDisabled) 0f
        else (elapsedMs / chunk.durationMs.coerceAtLeast(300).toFloat()).coerceIn(0f, 1f)
    val pressurePush = 1.00f + 0.055f * holdProgress
    val combinedScale = slamKick * pressurePush * pressPunch

    val displayStr = if (isComplexScript) chunk.text else chunk.text.uppercase(Locale.ROOT)
    val targetStretchY = if (isComplexScript) 1.16f else 1.48f
    val fontSp = computeImpactSlamFontSp(displayStr, isComplexScript, safeWidthPx * 0.90f, textMeasurer)

    val slamStyle =
        TextStyle(
            fontFamily = if (isComplexScript) FontFamily.SansSerif else FontFamily.Serif,
            fontWeight = if (isComplexScript) FontWeight.Black else FontWeight.Bold,
            fontSize = fontSp.sp,
            lineHeight = (fontSp * if (isComplexScript) 1.30f else 1.02f).sp,
            letterSpacing = if (isComplexScript) 0.em else (-0.04).em,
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
    val maxStretch = if (textH > 1f) (safeHeightPx * 0.58f) / textH else targetStretchY
    val clampedStretchY = min(targetStretchY, maxStretch).coerceAtLeast(1.0f)
    val maxWidthScale = if (textW > 1f) (safeWidthPx * 1.02f) / textW else combinedScale
    val clampedScaleX = min(combinedScale, maxWidthScale).coerceAtLeast(0.5f)
    val clampedScaleY = min(clampedStretchY * combinedScale, maxStretch * 1.08f).coerceAtLeast(0.5f)
    val topLeft = Offset(safeCenterX - textW * 0.5f, safeCenterY - textH * 0.5f)

    withTransform({
        scale(
            scaleX = clampedScaleX,
            scaleY = clampedScaleY,
            pivot = Offset(safeCenterX, safeCenterY),
        )
    }) {
        drawText(
            textLayoutResult = layout,
            color = palette.ink,
            topLeft = topLeft,
        )
    }
}

private fun DrawScope.drawDontBlinkRapid(
    step: PolarityStep,
    stepIndex: Int,
    isComplexScript: Boolean,
    posMs: Int,
    palette: PolarityPalette,
    safeCenterX: Float,
    safeCenterY: Float,
    safeWidthPx: Float,
    pressPunch: Float,
    animationsDisabled: Boolean,
    density: Density,
    textMeasurer: TextMeasurer,
) {
    val elapsedMs = (posMs - step.startMs).coerceAtLeast(0).toFloat()
    val punchT = if (animationsDisabled) 1f else easeOutCubic((elapsedMs / POLARITY_RAPID_PUNCH_MS).coerceIn(0f, 1f))
    val springKick = 1.12f - 0.12f * punchT
    val holdProgress =
        if (animationsDisabled) 0f
        else (elapsedMs / step.durationMs.coerceAtLeast(300).toFloat()).coerceIn(0f, 1f)
    val pressurePush = 1.00f + 0.05f * holdProgress
    val microSnapX =
        if (animationsDisabled) 0f
        else (if (stepIndex % 2 == 0) 1f else -1f) * with(density) { 4.dp.toPx() } * (1f - punchT)

    val fontSp = computeRapidFontSp(step.text, isComplexScript, safeWidthPx, textMeasurer)
    val style =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Black,
            fontSize = fontSp.sp,
            lineHeight = (fontSp * if (isComplexScript) 1.30f else 1.06f).sp,
            letterSpacing = if (isComplexScript) 0.em else (-0.045).em,
            textAlign = TextAlign.Center,
            color = palette.ink,
        )
    val layout =
        textMeasurer.measure(
            text = step.text,
            style = style,
            maxLines = 2,
            constraints = Constraints(maxWidth = safeWidthPx.toInt().coerceAtLeast(80)),
        )
    val topLeft =
        Offset(
            x = safeCenterX + microSnapX - layout.size.width * 0.5f,
            y = safeCenterY - layout.size.height * 0.5f,
        )

    val maxWidthScale = if (layout.size.width > 1) (safeWidthPx * 1.02f) / layout.size.width.toFloat() else 1.2f
    val clampedRapidScale = min(springKick * pressurePush * pressPunch, maxWidthScale).coerceAtLeast(0.5f)

    withTransform({
        scale(
            scaleX = clampedRapidScale,
            scaleY = clampedRapidScale,
            pivot = Offset(safeCenterX, safeCenterY),
        )
    }) {
        drawText(
            textLayoutResult = layout,
            color = palette.ink,
            topLeft = topLeft,
        )
    }
}

private fun DrawScope.drawEditorialContrastBuild(
    phrase: PolarityPhrase,
    phraseIdx: Int,
    activeStepIdx: Int,
    activeStep: PolarityStep,
    posMs: Int,
    isPlaying: Boolean,
    editorialFontSp: Float,
    palette: PolarityPalette,
    safeCenterX: Float,
    safeCenterY: Float,
    safeWidthPx: Float,
    pressPunch: Float,
    animationsDisabled: Boolean,
    density: Density,
    textMeasurer: TextMeasurer,
    transitionState: PolarityTransitionState,
    allowEchoUpdate: Boolean,
) {
    val stepElapsedMs = (posMs - activeStep.startMs).coerceAtLeast(0).toFloat()
    val revealT = if (animationsDisabled) 1f else easeOutCubic((stepElapsedMs / POLARITY_WORD_SLIDE_MS).coerceIn(0f, 1f))
    val slideY = (1f - revealT) * with(density) { 8.dp.toPx() }
    val newestWordAlpha = (0.35f + 0.65f * revealT).coerceIn(0f, 1f)

    val visibleAnnotated =
        buildEditorialContrastString(
            phrase = phrase,
            activeStepIdx = activeStepIdx,
            editorialFontSp = editorialFontSp,
            inkColor = palette.ink,
            bgColor = palette.bg,
            newestAlpha = newestWordAlpha,
        )

    val bodyStyle =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = if (phrase.isComplexScript) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = editorialFontSp.sp,
            lineHeight = (editorialFontSp * if (phrase.isComplexScript) 1.30f else 1.20f).sp,
            letterSpacing = if (phrase.isComplexScript) 0.em else (-0.025).em,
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
            y = safeCenterY + slideY - layout.size.height * 0.5f,
        )

    if (allowEchoUpdate) {
        // Trigger whisper-brief ghost echo ONLY on within-phrase line wrap (NEVER across different lines!).
        val wrappedNewLine =
            isPlaying &&
                !animationsDisabled &&
                transitionState.lastPhraseIdx == phraseIdx &&
                transitionState.lastStepIdx != activeStepIdx &&
                layout.lineCount > transitionState.lastLineCount
        if (wrappedNewLine) {
            val prevLayout = transitionState.lastLayout
            if (prevLayout != null) {
                transitionState.activeEcho =
                    GhostEchoSnapshot(
                        layout = prevLayout,
                        topLeft = transitionState.lastTopLeft,
                        startPosMs = posMs,
                        phraseIdx = phraseIdx,
                        driftSign = -1f,
                    )
            }
        }
        transitionState.lastLineCount = layout.lineCount
        transitionState.lastLayout = layout
        transitionState.lastTopLeft = topLeft
    }

    // Draw ghost echo strictly clamped <= 0.20f, decaying linearly to 0f within 130ms of playback progression.
    val echo = transitionState.activeEcho
    if (echo != null && isPlaying && echo.phraseIdx == phraseIdx) {
        val echoElapsedMs = (posMs - echo.startPosMs).coerceAtLeast(0).toFloat()
        if (echoElapsedMs <= POLARITY_GHOST_ECHO_MS) {
            val rawT = (echoElapsedMs / POLARITY_GHOST_ECHO_MS).coerceIn(0f, 1f)
            val echoAlpha = POLARITY_GHOST_MAX_ALPHA * (1f - rawT)
            val driftY = echo.driftSign * with(density) { 5.dp.toPx() } * rawT
            if (echoAlpha > 0.01f) {
                drawText(
                    textLayoutResult = echo.layout,
                    color = palette.ink.copy(alpha = echoAlpha),
                    topLeft = Offset(echo.topLeft.x, echo.topLeft.y + driftY),
                )
            }
        } else {
            transitionState.clearEcho()
        }
    }

    withTransform({
        scale(scaleX = pressPunch, scaleY = pressPunch, pivot = Offset(safeCenterX, safeCenterY))
    }) {
        drawText(
            textLayoutResult = layout,
            topLeft = topLeft,
        )
    }
}

private fun DrawScope.drawSwissMicroHud(
    ink: Color,
    viewportWidth: Float,
    hudTopY: Float,
    hudBotY: Float,
    cornerFlexPx: Float,
    lineNumber: Int,
    totalLines: Int,
    tag: String,
    lineProgress: Float,
    isLockScreen: Boolean,
    isCompact: Boolean,
    density: Density,
    textMeasurer: TextMeasurer,
) {
    val marginX = with(density) { (if (isCompact) 16.dp else 18.dp).toPx() }
    val topY = hudTopY
    val botY = hudBotY
    val leftX = marginX - cornerFlexPx
    val rightX = viewportWidth - marginX + cornerFlexPx
    val crossLen = with(density) { 7.dp.toPx() }
    val strokePx = with(density) { 1.dp.toPx() }
    val crossColor = ink.copy(alpha = 0.28f)

    // 4 Corner Registration Crosshairs (+)
    val corners =
        arrayOf(
            Offset(leftX, topY - cornerFlexPx),
            Offset(rightX, topY - cornerFlexPx),
            Offset(leftX, botY + cornerFlexPx),
            Offset(rightX, botY + cornerFlexPx),
        )
    for (c in corners) {
        drawLine(
            color = crossColor,
            start = Offset(c.x - crossLen * 0.5f, c.y),
            end = Offset(c.x + crossLen * 0.5f, c.y),
            strokeWidth = strokePx,
        )
        drawLine(
            color = crossColor,
            start = Offset(c.x, c.y - crossLen * 0.5f),
            end = Offset(c.x, c.y + crossLen * 0.5f),
            strokeWidth = strokePx,
        )
    }

    // Minimalist phrase progress hairline centered near bottom of safe zone.
    val barW = with(density) { 64.dp.toPx() }
    val barH = with(density) { 1.5.dp.toPx() }
    val barX = (viewportWidth - barW) * 0.5f
    val barY = botY - barH * 0.5f
    drawRoundRect(
        color = ink.copy(alpha = 0.22f),
        topLeft = Offset(barX, barY),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barH, barH),
    )
    if (lineProgress > 0.005f) {
        drawRoundRect(
            color = ink.copy(alpha = 0.72f),
            topLeft = Offset(barX, barY),
            size = Size(barW * lineProgress, barH),
            cornerRadius = CornerRadius(barH, barH),
        )
    }

    // Hide micro-text labels on Lock Screen for calm restraint under the botanical clock.
    if (isLockScreen) return

    val labelOffsetX = with(density) { 12.dp.toPx() }
    if (totalLines > 0) {
        val counterText = String.format(Locale.ROOT, "%02d / %02d", lineNumber.coerceAtLeast(1), totalLines)
        val counterLayout =
            textMeasurer.measure(
                text = counterText,
                style =
                    TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = ink.copy(alpha = 0.42f),
                    ),
            )
        drawText(
            textLayoutResult = counterLayout,
            topLeft = Offset(marginX + labelOffsetX, topY - counterLayout.size.height * 0.5f),
        )
    }

    val tagLayout =
        textMeasurer.measure(
            text = tag,
            style =
                TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.14.em,
                    color = ink.copy(alpha = 0.36f),
                ),
        )
    drawText(
        textLayoutResult = tagLayout,
        topLeft = Offset(viewportWidth - marginX - labelOffsetX - tagLayout.size.width, topY - tagLayout.size.height * 0.5f),
    )
}

private fun buildEditorialContrastString(
    phrase: PolarityPhrase,
    activeStepIdx: Int,
    editorialFontSp: Float,
    inkColor: Color,
    bgColor: Color,
    newestAlpha: Float,
): AnnotatedString =
    buildAnnotatedString {
        val lastVisible = activeStepIdx.coerceAtMost(phrase.steps.lastIndex)
        for (i in 0..lastVisible) {
            if (i > 0) append(' ')
            val isNewest = i == lastVisible
            val isFocal = i == phrase.focalStepIndex
            val alpha = if (isNewest) newestAlpha else 0.78f

            val spanStyle =
                when {
                    isFocal && phrase.focalUsesHighlightBlock ->
                        SpanStyle(
                            color = bgColor,
                            background = inkColor.copy(alpha = if (isNewest) newestAlpha else 1f),
                            fontWeight = FontWeight.Bold,
                        )
                    isFocal && !phrase.isComplexScript ->
                        SpanStyle(
                            color = inkColor.copy(alpha = alpha),
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Bold,
                            fontSize = (editorialFontSp * 1.14f).sp,
                        )
                    else ->
                        SpanStyle(
                            color = inkColor.copy(alpha = alpha),
                        )
                }
            pushStyle(spanStyle)
            append(if (isFocal && phrase.focalUsesHighlightBlock) " ${phrase.steps[i].text} " else phrase.steps[i].text)
            pop()
        }
    }

private fun computeAdditiveFontSp(
    phrase: PolarityPhrase,
    safeWidthPx: Float,
    textMeasurer: TextMeasurer,
): Float {
    val candidates = floatArrayOf(34f, 32f, 30f, 28f, 26f, 24f, 22f, 20f, 18f, 16f)
    val words = phrase.fullText.split(' ').filter { it.isNotEmpty() }
    var firstFitting = 16f
    var foundFit = false
    for (spSize in candidates) {
        val style =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = if (phrase.isComplexScript) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = spSize.sp,
                lineHeight = (spSize * if (phrase.isComplexScript) 1.30f else 1.20f).sp,
                letterSpacing = if (phrase.isComplexScript) 0.em else (-0.025).em,
                textAlign = TextAlign.Center,
            )
        val wordOverflows =
            words.any { word ->
                textMeasurer.measure(text = word, style = style, maxLines = 1, softWrap = false).size.width >
                    safeWidthPx * 0.94f
            }
        if (wordOverflows) continue
        val measured =
            textMeasurer.measure(
                text = phrase.fullText,
                style = style,
                constraints = Constraints(maxWidth = safeWidthPx.toInt().coerceAtLeast(80)),
            )
        if (measured.lineCount <= 3) {
            if (!foundFit) {
                firstFitting = spSize
                foundFit = true
            }
            // Avoid stranding 1-3 character orphan lines when a slightly smaller size balances cleanly.
            val lastLineIdx = (measured.lineCount - 1).coerceAtLeast(0)
            val lastLineStart = measured.getLineStart(lastLineIdx).coerceIn(0, phrase.fullText.length)
            val lastLineEnd = measured.getLineEnd(lastLineIdx, visibleEnd = true).coerceIn(lastLineStart, phrase.fullText.length)
            val lastLineLen = phrase.fullText.substring(lastLineStart, lastLineEnd).trim().length
            if (measured.lineCount == 1 || lastLineLen > 3 || spSize <= firstFitting * 0.85f) {
                return spSize
            }
        }
    }
    return firstFitting
}

private fun computeRapidFontSp(
    text: String,
    isComplexScript: Boolean,
    safeWidthPx: Float,
    textMeasurer: TextMeasurer,
): Float {
    val maxSp = 74f
    val minSp = 18f
    val targetWidth = safeWidthPx * 0.94f
    val words = text.split(' ').filter { it.isNotEmpty() }
    var sizeSp = maxSp
    while (sizeSp > minSp) {
        val style =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                fontSize = sizeSp.sp,
                letterSpacing = if (isComplexScript) 0.em else (-0.045).em,
            )
        val measured =
            textMeasurer.measure(
                text = text,
                style = style,
                maxLines = 1,
                softWrap = false,
            )
        val wordFits =
            words.all { word ->
                textMeasurer.measure(text = word, style = style, maxLines = 1, softWrap = false).size.width <=
                    targetWidth
            }
        if (measured.size.width <= targetWidth && wordFits) return sizeSp
        sizeSp -= 2f
    }
    return minSp
}

private fun computeImpactSlamFontSp(
    displayStr: String,
    isComplexScript: Boolean,
    targetWidthPx: Float,
    textMeasurer: TextMeasurer,
): Float {
    val maxSp = 76f
    val minSp = 18f
    val words = displayStr.split(' ').filter { it.isNotEmpty() }
    var sizeSp = maxSp
    while (sizeSp > minSp) {
        val style =
            TextStyle(
                fontFamily = if (isComplexScript) FontFamily.SansSerif else FontFamily.Serif,
                fontWeight = if (isComplexScript) FontWeight.Black else FontWeight.Bold,
                fontSize = sizeSp.sp,
                letterSpacing = if (isComplexScript) 0.em else (-0.04).em,
            )
        val measured =
            textMeasurer.measure(
                text = displayStr,
                style = style,
                maxLines = 1,
                softWrap = false,
            )
        val wordFits =
            words.all { word ->
                textMeasurer.measure(text = word, style = style, maxLines = 1, softWrap = false).size.width <=
                    targetWidthPx
            }
        if (measured.size.width <= targetWidthPx && wordFits) return sizeSp
        sizeSp -= 2f
    }
    return minSp
}

private fun buildAccentPolarityPalette(
    accentColor: Color?,
    songTitle: String,
    softPolarityEnabled: Boolean,
): PolarityPalette {
    val hsv = FloatArray(3)
    val hasUsableColor =
        if (accentColor != null && accentColor.alpha > 0.05f) {
            android.graphics.Color.colorToHSV(accentColor.toArgb(), hsv)
            hsv[1] >= 0.16f && hsv[2] >= 0.18f
        } else {
            false
        }

    val vividBg =
        if (hasUsableColor) {
            hsv[1] = hsv[1].coerceIn(0.72f, 0.96f)
            hsv[2] = hsv[2].coerceIn(0.68f, 0.95f)
            Color(android.graphics.Color.HSVToColor(hsv))
        } else {
            val seedIdx = abs(songTitle.hashCode()) % PolarityCuratedFallbacks.size
            PolarityCuratedFallbacks[seedIdx]
        }

    return if (softPolarityEnabled) {
        val jewel = lerp(vividBg, Color(0xFF0E131D), 0.56f)
        PolarityPalette(
            bg = jewel,
            ink = Color(0xFFF3F6FA),
            isLightSurface = false,
        )
    } else {
        val lum = vividBg.luminance()
        val ink = if (lum > 0.42f) Color(0xFF080A0D) else Color.White
        PolarityPalette(
            bg = vividBg,
            ink = ink,
            isLightSurface = lum > 0.55f,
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
    var altIndex = 0
    var flipCount = 0
    var lastMode: PolarityChoreography? = null
    var sameModeStreak = 0

    val allModes = PolarityChoreography.entries
    val allDirs = ShutterDirection.entries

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

        val isComplex = polarityHasComplexScript(rawText)
        val rng = PolarityMulberry32((lineIdx * 7919) xor rawText.hashCode() xor lyricsHash)

        // Deterministically rotate across the 3 main visual layouts (never repeating 3 times in a row).
        val preferredMode =
            when {
                words.size <= 3 && rng.nextFloat() < 0.55f -> PolarityChoreography.CHUNKED_SERIF_SLAM
                rng.nextFloat() < 0.25f -> PolarityChoreography.CHUNKED_SERIF_SLAM
                rng.nextFloat() < 0.50f -> PolarityChoreography.DONT_BLINK_RAPID
                else -> PolarityChoreography.EDITORIAL_CONTRAST_BUILD
            }
        val mode =
            if (preferredMode == lastMode && sameModeStreak >= 2) {
                val others = allModes.filter { it != lastMode }
                others[(rng.nextFloat() * others.size).toInt().coerceIn(0, others.lastIndex)]
            } else {
                preferredMode
            }
        if (mode == lastMode) {
            sameModeStreak++
        } else {
            lastMode = mode
            sameModeStreak = 1
        }

        val baseSurface: PolaritySurface =
            if (mode == PolarityChoreography.CHUNKED_SERIF_SLAM) {
                if (rng.nextFloat() < 0.35f) PolaritySurface.ACCENT_FLASH else PolaritySurface.PITCH_BLACK
            } else if (rng.nextFloat() < 0.24f) {
                PolaritySurface.ACCENT_FLASH
            } else if (altIndex % 2 == 0) {
                PolaritySurface.PITCH_BLACK
            } else {
                PolaritySurface.CRISP_WHITE
            }
        altIndex++

        val midLineSurface =
            when (baseSurface) {
                PolaritySurface.PITCH_BLACK -> PolaritySurface.CRISP_WHITE
                PolaritySurface.CRISP_WHITE -> PolaritySurface.PITCH_BLACK
                PolaritySurface.ACCENT_FLASH -> PolaritySurface.PITCH_BLACK
            }

        // Roughly every 2nd polarity flip uses the signature razor Shutter Wipe!
        val useShutterWipe = (flipCount % 2 == 1)
        val shutterDir = allDirs[flipCount % allDirs.size]
        flipCount++

        val midInvertIndex =
            if (mode != PolarityChoreography.CHUNKED_SERIF_SLAM && paced.size >= 3 && rng.nextFloat() < 0.65f) {
                if (mode == PolarityChoreography.DONT_BLINK_RAPID) {
                    (paced.size / 2).coerceIn(1, paced.lastIndex)
                } else {
                    paced.lastIndex
                }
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

        // Split long (> 3 word) CHUNKED_SERIF_SLAM lines into punchy 2-3 word beat chunks!
        val slamChunks =
            if (mode == PolarityChoreography.CHUNKED_SERIF_SLAM) {
                buildSlamChunks(words, baseSurface, midLineSurface)
            } else {
                emptyList()
            }

        // Pick 1 deterministic focal hero word (longest word or final word) for Editorial Contrast Build.
        val focalIdx =
            if (steps.size <= 1) {
                0
            } else {
                var bestIdx = steps.lastIndex
                var bestLen = 0
                for (i in steps.indices) {
                    val len = steps[i].text.count { it.isLetterOrDigit() }
                    if (len > bestLen) {
                        bestLen = len
                        bestIdx = i
                    }
                }
                bestIdx
            }
        val focalUsesHighlightBlock = rng.nextFloat() < 0.45f

        phrases +=
            PolarityPhrase(
                lineIndex = lineIdx,
                line = line,
                startMs = line.start,
                endMs = lineEndMs,
                steps = steps,
                slamChunks = slamChunks,
                isComplexScript = isComplex,
                choreography = mode,
                focalStepIndex = focalIdx,
                focalUsesHighlightBlock = focalUsesHighlightBlock,
                baseSurface = baseSurface,
                midLineSurface = midLineSurface,
                useShutterWipe = useShutterWipe,
                shutterDirection = shutterDir,
                fullText = steps.joinToString(" ") { it.text },
            )
        prevNonBlankEndMs = lineEndMs
    }

    return PolarityTimeline(phrases = phrases, instrumentalGaps = instrumentalGaps)
}

private fun buildSlamChunks(
    words: List<Pair<String, Pair<Int, Int>>>,
    baseSurface: PolaritySurface,
    altSurface: PolaritySurface,
): List<PolaritySlamChunk> {
    if (words.isEmpty()) return emptyList()
    if (words.size <= 3) {
        val start = words.first().second.first
        val end = words.last().second.second
        return listOf(
            PolaritySlamChunk(
                text = words.joinToString(" ") { it.first },
                startMs = start,
                endMs = end,
                durationMs = (end - start).coerceAtLeast(280),
                surface = baseSurface,
            ),
        )
    }

    val chunks = mutableListOf<PolaritySlamChunk>()
    var i = 0
    var chunkIdx = 0
    while (i < words.size) {
        val remaining = words.size - i
        val take =
            when {
                remaining <= 3 -> remaining
                remaining == 4 -> 2
                else -> 3
            }
        val slice = words.subList(i, i + take)
        val start = slice.first().second.first
        val end = slice.last().second.second
        chunks +=
            PolaritySlamChunk(
                text = slice.joinToString(" ") { it.first },
                startMs = start,
                endMs = end,
                durationMs = (end - start).coerceAtLeast(280),
                surface = if (chunkIdx % 2 == 0) baseSurface else altSurface,
            )
        i += take
        chunkIdx++
    }
    return chunks
}

private fun findActiveSlamChunk(
    chunks: List<PolaritySlamChunk>,
    posMs: Int,
): PolaritySlamChunk? {
    if (chunks.isEmpty()) return null
    var active = chunks.first()
    for (c in chunks) {
        if (c.startMs <= posMs) {
            active = c
        } else {
            break
        }
    }
    return active
}

private fun DrawScope.drawThreeDotInstrumentalPulse(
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
