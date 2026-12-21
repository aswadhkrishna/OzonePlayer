/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.constants.InstrumentalVisualMode
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus

private const val SANCTUARY_PAUSE_DECEL_SECONDS = 0.38f
private const val SANCTUARY_PLAY_ACCEL_SECONDS = 0.22f
private const val AUTO_SWITCH_TO_IMPACT_HOLD_MS = 2_800L
private const val AUTO_SWITCH_TO_SPACE_HOLD_MS = 6_000L
private const val AUTO_SWITCH_COOLDOWN_MS = 10_000L

internal class SanctuarySharedState {
    var lastFrameNanos: Long = 0L
    var clockSeconds: Float = 0f
    var motionSpeed: Float = 0f

    // Smoothed 4-band reactive features.
    var smoothSubBass: Float = 0f
    var smoothMelody: Float = 0.22f
    var smoothPitch: Float = 0.5f
    var kickPunch: Float = 0f
    var highBurst: Float = 0f
    var lastKickCounter: Long = 0L
    var lastHighCounter: Long = 0L

    // 3 concurrent expanding shockwave rings (Event Horizon).
    val waveRadius = FloatArray(3)
    val waveAlpha = FloatArray(3)
    private var nextWaveSlot: Int = 0

    // Interactive camera / overdrive touch state.
    var tiltX: Float = 0f
    var tiltY: Float = 0f
    var targetTiltX: Float = 0f
    var targetTiltY: Float = 0f
    var diveAmount: Float = 0f
    var isPressed: Boolean = false
    var isOverdrive: Boolean = false
    var pressDownRealtimeMs: Long = 0L
    var lastDragRealtimeMs: Long = 0L
    var pressMovedPx: Float = 0f
    var hapticFiredForPress: Boolean = false

    // Auto-mood hysteresis tracking.
    var activeAutoEngine: InstrumentalVisualMode = InstrumentalVisualMode.EVENT_HORIZON
    var highPunchSinceMs: Long = 0L
    var lowPunchSinceMs: Long = 0L
    var lastAutoSwitchMs: Long = 0L
    private var recentKickTimesMs = LongArray(16)
    private var recentKickHead: Int = 0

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

    fun emitShockwave(nowMs: Long) {
        waveRadius[nextWaveSlot] = 0.36f
        waveAlpha[nextWaveSlot] = 0.92f
        nextWaveSlot = (nextWaveSlot + 1) % 3
        recentKickTimesMs[recentKickHead] = nowMs
        recentKickHead = (recentKickHead + 1) % recentKickTimesMs.size
    }

    fun kicksPerSecond(nowMs: Long): Float {
        val windowMs = 3_000L
        var count = 0
        for (ts in recentKickTimesMs) {
            if (ts > 0L && (nowMs - ts) in 0L..windowMs) count++
        }
        return count / 3.0f
    }

    fun resetMoodForNewTrack() {
        activeAutoEngine = InstrumentalVisualMode.EVENT_HORIZON
        highPunchSinceMs = 0L
        lowPunchSinceMs = 0L
        lastAutoSwitchMs = 0L
        recentKickTimesMs.fill(0L)
        waveAlpha.fill(0f)
    }
}

/**
 * Dual-Engine Full-Bleed Non-Lyrics Sanctuary:
 * - [InstrumentalVisualMode.EVENT_HORIZON]: Interstellar Gargantua gravitational-lensing black hole.
 * - [InstrumentalVisualMode.SONIC_IMPACT]: TouchDesigner beat-locked album artwork displacement.
 * - [InstrumentalVisualMode.AUTO]: Starts in calm `EVENT_HORIZON` and switches with anti-flicker
 *   hysteresis based on rolling 4-band kick density & punch ratio.
 */
@Composable
internal fun InstrumentalSanctuaryView(
    isPlaying: Boolean,
    selectedMode: InstrumentalVisualMode,
    modifier: Modifier = Modifier,
    songTitle: String = "",
    artworkUrl: String? = null,
    primaryAccent: Color? = null,
    cardCornerRadius: Dp = 0.dp,
    isLockScreen: Boolean = false,
    safeTopPadding: Dp = 104.dp,
    safeBottomPadding: Dp = 180.dp,
    onToggleUiChrome: () -> Unit = {},
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    val latestSelectedMode = rememberUpdatedState(selectedMode)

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

    val state = remember { SanctuarySharedState() }
    var autoEngine by remember { mutableStateOf(InstrumentalVisualMode.EVENT_HORIZON) }
    var frameTick by remember { mutableFloatStateOf(0f) }
    var touchWakeNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(songTitle, artworkUrl) {
        state.resetMoodForNewTrack()
        autoEngine = InstrumentalVisualMode.EVENT_HORIZON
    }

    val horizonPalette = remember(primaryAccent) { deriveEventHorizonPalette(primaryAccent) }
    val impactAccent = primaryAccent ?: Color(0xFFE8EDF5)
    val tapSlopPx = with(density) { 12.dp.toPx() }

    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled, touchWakeNonce) {
        if (animationsDisabled || !isLifecycleResumed) {
            state.forceStop()
            return@LaunchedEffect
        }
        val touchActive = state.isPressed || state.diveAmount > 0.01f
        if (!isPlaying && state.motionSpeed <= 0.001f && !touchActive) {
            state.forceStop()
            return@LaunchedEffect
        }

        state.onLoopStart()
        while (true) {
            val shouldContinue =
                withFrameNanos { frameNanos ->
                    val dt = state.computeDt(frameNanos)
                    val nowMs = SystemClock.elapsedRealtime()
                    val targetSpeed =
                        if (latestIsPlaying.value && !latestAnimationsDisabled.value) 1f else 0f
                    val rate =
                        if (targetSpeed > state.motionSpeed) 1f / SANCTUARY_PLAY_ACCEL_SECONDS
                        else 1f / SANCTUARY_PAUSE_DECEL_SECONDS
                    state.motionSpeed =
                        if (state.motionSpeed < targetSpeed) {
                            (state.motionSpeed + dt * rate).coerceAtMost(targetSpeed)
                        } else {
                            (state.motionSpeed - dt * rate).coerceAtLeast(targetSpeed)
                        }
                    state.clockSeconds += dt * state.motionSpeed

                    val snap = OzoneAudioEnergyBus.readSnapshot(nowMs)
                    val kickDelta = snap.kickCounter - state.lastKickCounter
                    if (kickDelta > 0L && latestIsPlaying.value) {
                        state.lastKickCounter = snap.kickCounter
                        state.kickPunch = 1.0f
                        state.emitShockwave(nowMs)
                        if (state.isOverdrive) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    } else if (snap.kickCounter < state.lastKickCounter) {
                        state.lastKickCounter = snap.kickCounter
                    }

                    val highDelta = snap.highCounter - state.lastHighCounter
                    if (highDelta > 0L && latestIsPlaying.value) {
                        state.lastHighCounter = snap.highCounter
                        state.highBurst = 1.0f
                    } else if (snap.highCounter < state.lastHighCounter) {
                        state.lastHighCounter = snap.highCounter
                    }

                    val targetSub: Float
                    val targetMel: Float
                    val targetPitch: Float
                    if (snap.isLive) {
                        targetSub = snap.subBass
                        targetMel = snap.melodyEnergy
                        targetPitch = snap.melodyPitch
                    } else if (latestIsPlaying.value) {
                        // Organic fallback when Bit-Perfect USB DAC bypass skips AudioProcessors.
                        val t = state.clockSeconds
                        targetSub = (0.28f + 0.14f * sin(t * 0.8f)).coerceIn(0.14f, 0.48f)
                        targetMel = (0.26f + 0.16f * cos(t * 0.62f + 0.8f)).coerceIn(0.14f, 0.50f)
                        targetPitch = (0.48f + 0.22f * sin(t * 0.52f)).coerceIn(0.20f, 0.80f)
                    } else {
                        targetSub = state.smoothSubBass
                        targetMel = state.smoothMelody
                        targetPitch = state.smoothPitch
                    }

                    if (state.motionSpeed > 0.001f) {
                        state.smoothSubBass += (targetSub - state.smoothSubBass) * (1f - exp(-dt / 0.14f))
                        state.smoothMelody += (targetMel - state.smoothMelody) * (1f - exp(-dt / 0.22f))
                        state.smoothPitch += (targetPitch - state.smoothPitch) * (1f - exp(-dt / 0.28f))
                        state.kickPunch *= exp(-dt * 6.4f) // crisp ~160ms decay
                        state.highBurst *= exp(-dt * 12.5f) // razor ~75ms flash decay
                    }

                    // Advance 3 expanding shockwave rings.
                    for (i in 0..2) {
                        if (state.waveAlpha[i] > 0.005f) {
                            state.waveRadius[i] += dt * (1.15f + state.smoothSubBass * 0.45f) * state.motionSpeed
                            state.waveAlpha[i] *= exp(-dt * 1.45f * state.motionSpeed)
                            if (state.waveRadius[i] > 2.4f) state.waveAlpha[i] = 0f
                        }
                    }

                    // Smooth spring camera tilt + gentle cosmic drift return after 2.5s.
                    if (!state.isPressed && (nowMs - state.lastDragRealtimeMs) > 2_500L) {
                        state.targetTiltX = sin(state.clockSeconds * 0.18f) * 0.10f
                        state.targetTiltY = cos(state.clockSeconds * 0.14f) * 0.06f
                    }
                    val tiltLerp = 1f - exp(-dt * 5.2f)
                    state.tiltX += (state.targetTiltX - state.tiltX) * tiltLerp
                    state.tiltY += (state.targetTiltY - state.tiltY) * tiltLerp

                    // Stationary press-and-hold engages Dive / Overdrive.
                    if (state.isPressed) {
                        val heldMs = nowMs - state.pressDownRealtimeMs
                        if (heldMs > 240L && state.pressMovedPx < tapSlopPx) {
                            state.diveAmount = (state.diveAmount + dt * 2.4f).coerceAtMost(1f)
                            state.isOverdrive = true
                            if (!state.hapticFiredForPress) {
                                state.hapticFiredForPress = true
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                    } else {
                        state.diveAmount *= exp(-dt * 3.0f)
                        if (state.diveAmount < 0.005f) state.diveAmount = 0f
                        state.isOverdrive = false
                    }

                    // Smart Auto-Mood classification with anti-flicker hysteresis.
                    if (latestSelectedMode.value == InstrumentalVisualMode.AUTO && snap.isLive && latestIsPlaying.value) {
                        val canSwitch = (nowMs - state.lastAutoSwitchMs) >= AUTO_SWITCH_COOLDOWN_MS
                        val kps = state.kicksPerSecond(nowMs)
                        if (state.activeAutoEngine == InstrumentalVisualMode.EVENT_HORIZON) {
                            if (snap.punchRatio > 0.60f && kps >= 1.35f) {
                                if (state.highPunchSinceMs == 0L) state.highPunchSinceMs = nowMs
                                if (canSwitch && (nowMs - state.highPunchSinceMs) >= AUTO_SWITCH_TO_IMPACT_HOLD_MS) {
                                    state.activeAutoEngine = InstrumentalVisualMode.SONIC_IMPACT
                                    state.lastAutoSwitchMs = nowMs
                                    state.highPunchSinceMs = 0L
                                    autoEngine = InstrumentalVisualMode.SONIC_IMPACT
                                }
                            } else {
                                state.highPunchSinceMs = 0L
                            }
                        } else {
                            if (snap.punchRatio < 0.36f) {
                                if (state.lowPunchSinceMs == 0L) state.lowPunchSinceMs = nowMs
                                if (canSwitch && (nowMs - state.lowPunchSinceMs) >= AUTO_SWITCH_TO_SPACE_HOLD_MS) {
                                    state.activeAutoEngine = InstrumentalVisualMode.EVENT_HORIZON
                                    state.lastAutoSwitchMs = nowMs
                                    state.lowPunchSinceMs = 0L
                                    autoEngine = InstrumentalVisualMode.EVENT_HORIZON
                                }
                            } else {
                                state.lowPunchSinceMs = 0L
                            }
                        }
                    }

                    frameTick = state.clockSeconds + state.kickPunch * 0.001f + state.diveAmount * 0.001f
                    latestIsPlaying.value || state.motionSpeed > 0.001f || state.isPressed || state.diveAmount > 0.01f
                }
            if (!shouldContinue) {
                state.forceStop()
                break
            }
        }
    }

    val resolvedEngine =
        when (selectedMode) {
            InstrumentalVisualMode.AUTO -> autoEngine
            InstrumentalVisualMode.EVENT_HORIZON -> InstrumentalVisualMode.EVENT_HORIZON
            InstrumentalVisualMode.SONIC_IMPACT -> InstrumentalVisualMode.SONIC_IMPACT
        }

    val clipShape: Shape =
        remember(cardCornerRadius) {
            if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clip(clipShape)
                .background(Color.Black),
    ) {
        Crossfade(
            targetState = resolvedEngine,
            animationSpec = tween(durationMillis = 650),
            label = "SanctuaryEngineCrossfade",
        ) { engine ->
            when (engine) {
                InstrumentalVisualMode.SONIC_IMPACT -> {
                    SonicImpactView(
                        state = state,
                        artworkUrl = artworkUrl,
                        accentColor = impactAccent,
                        frameTick = frameTick,
                        topSafePadding = safeTopPadding,
                        bottomSafePadding = safeBottomPadding,
                        isLockScreen = isLockScreen,
                        onToggleUiChrome = onToggleUiChrome,
                        onTouchWake = { touchWakeNonce++ },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    EventHorizonView(
                        state = state,
                        palette = horizonPalette,
                        frameTick = frameTick,
                        safeCenterYFraction = if (isLockScreen) 0.50f else 0.46f,
                        onToggleUiChrome = onToggleUiChrome,
                        onTouchWake = { touchWakeNonce++ },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
