/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.component.lyrics

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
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
import moe.rukamori.archivetune.constants.HoldToFeelHapticsKey
import moe.rukamori.archivetune.constants.InstrumentalVisualMode
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus
import moe.rukamori.archivetune.utils.rememberPreference

private const val SANCTUARY_PAUSE_DECEL_SECONDS = 0.38f
private const val SANCTUARY_PLAY_ACCEL_SECONDS = 0.22f
private const val AUTO_SWITCH_TO_IMPACT_HOLD_MS = 1_500L
private const val AUTO_SWITCH_TO_SPACE_HOLD_MS = 5_500L
private const val AUTO_SWITCH_COOLDOWN_MS = 6_000L

private fun detectIsBluetoothOutput(context: Context): Boolean =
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

internal class SanctuarySharedState {
    var lastFrameNanos: Long = 0L
    var clockSeconds: Float = 0f
    var motionSpeed: Float = 0f

    // Smoothed 4-band reactive features.
    var smoothSubBass: Float = 0f
    var smoothMelody: Float = 0.22f
    var smoothPitch: Float = 0.5f
    var kickPunch: Float = 0f
    var liveImpact: Float = 0f
    var liveChops: Float = 0f
    var highBurst: Float = 0f
    var lastKickCounter: Long = 0L
    var lastHighCounter: Long = 0L
    var lastFallbackBeatMs: Long = 0L
    var fallbackBeatCount: Long = 0L

    // 3 concurrent expanding shockwave rings (Event Horizon).
    val waveRadius = FloatArray(3)
    val waveAlpha = FloatArray(3)
    private var nextWaveSlot: Int = 0

    // Subwoofer cone excursion spring-damper physics (Sonic Impact v3 Aura).
    var recoilSign: Float = 1f
    var conePos: Float = 0f
    var coneVel: Float = 0f
    var auraGlitchPower: Float = 0f
    var auraGlitchTick: Int = 0
    var lastAuraGlitchStepMs: Long = 0L
    var shakeOffsetX: Float = 0f
    var shakeOffsetY: Float = 0f

    fun triggerAuraKick(nowMs: Long, strength: Float) {
        val s = strength.coerceIn(0.45f, 1.0f)
        recoilSign = -recoilSign
        // Instant stiff outward speaker-cone impulse.
        coneVel += 11.5f * s
        conePos = maxOf(conePos, s * 0.72f)
        shakeOffsetX = recoilSign * 4.5f * s
        shakeOffsetY = -recoilSign * 2.5f * s
        val _unusedNow = nowMs
        if (_unusedNow < 0L) conePos = 0f
    }

    fun stepAuraPhysics(dt: Float, targetExcursion: Float, highTransient: Float, nowMs: Long) {
        val safeDt = if (dt.isFinite()) dt.coerceIn(0f, 0.05f) else 0.016f
        val safeTarget = if (targetExcursion.isFinite()) targetExcursion.coerceIn(0f, 1.15f) else 0f
        val safeHigh = if (highTransient.isFinite()) highTransient.coerceIn(0f, 1.0f) else 0f
        if (!conePos.isFinite() || !coneVel.isFinite()) {
            conePos = 0f
            coneVel = 0f
        }
        // Stiff damped spring: taut THUMP-out -> crisp tight-recoil return.
        val stiffness = 260f
        val damping = 24f
        val force = (safeTarget - conePos) * stiffness - coneVel * damping
        coneVel += force * safeDt
        conePos = (conePos + coneVel * safeDt).coerceIn(-0.08f, 1.15f)
        val shakeDecay = exp(-safeDt * 30.0f)
        shakeOffsetX = (shakeOffsetX * shakeDecay).let { if (it.isFinite()) it else 0f }
        shakeOffsetY = (shakeOffsetY * shakeDecay).let { if (it.isFinite()) it else 0f }

        val raw = (maxOf(conePos.coerceAtLeast(0f), safeHigh * 0.85f) - 0.14f) / 0.86f
        auraGlitchPower = raw.coerceIn(0f, 1.0f)
        if (auraGlitchPower > 0.06f && (nowMs - lastAuraGlitchStepMs) >= 34L) {
            lastAuraGlitchStepMs = nowMs
            auraGlitchTick++
        }
    }

    // Interactive camera / overdrive touch state.
    var tiltX: Float = 0f
    var tiltY: Float = 0f
    var targetTiltX: Float = 0f
    var targetTiltY: Float = 0f
    var diveAmount: Float = 0f
    var isPressed: Boolean = false
    var isHolding: Boolean = false
    var isOverdrive: Boolean = false
    var pointerX: Float = 0f
    var pointerY: Float = 0f
    var contactRingAlpha: Float = 0f
    var contactRippleProgress: Float = 1f
    var contactRippleAlpha: Float = 0f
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

    fun emitShockwave(nowMs: Long, strength: Float = 0.92f) {
        waveRadius[nextWaveSlot] = 0.36f
        waveAlpha[nextWaveSlot] = (strength.coerceIn(0.28f, 1.0f)) * 0.92f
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
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    var isBluetoothOutput by remember(context) {
        mutableStateOf(detectIsBluetoothOutput(context))
    }
    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback =
            if (am != null) {
                object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectIsBluetoothOutput(context)
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectIsBluetoothOutput(context)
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
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val animationsDisabled = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION
    val isCinemaLite = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE
    val lifecycleOwner = LocalLifecycleOwner.current
    val holdToFeelEnabled by rememberPreference(HoldToFeelHapticsKey, defaultValue = true)
    val hapticsController = rememberMusicHapticsController(enabled = holdToFeelEnabled)
    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    val latestSelectedMode = rememberUpdatedState(selectedMode)
    val latestHoldToFeelEnabled = rememberUpdatedState(holdToFeelEnabled)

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

    DisposableEffect(Unit) {
        OzoneAudioEnergyBus.acquireVisualizerTap()
        onDispose { OzoneAudioEnergyBus.releaseVisualizerTap() }
    }

    LaunchedEffect(songTitle, artworkUrl) {
        state.resetMoodForNewTrack()
        autoEngine = InstrumentalVisualMode.EVENT_HORIZON
    }

    LaunchedEffect(isPlaying) {
        OzoneAudioEnergyBus.updatePlaybackState(isPlaying, 1f)
        if (!isPlaying) {
            state.isHolding = false
            hapticsController.onHoldReleased()
        }
    }

    val horizonPalette = remember(primaryAccent) { deriveEventHorizonPalette(primaryAccent) }
    val impactAccent = primaryAccent ?: Color(0xFFE8EDF5)
    val tapSlopPx = with(density) { 12.dp.toPx() }

    val latestResolvedEngine =
        rememberUpdatedState(
            when (selectedMode) {
                InstrumentalVisualMode.AUTO -> autoEngine
                InstrumentalVisualMode.EVENT_HORIZON -> InstrumentalVisualMode.EVENT_HORIZON
                InstrumentalVisualMode.SONIC_IMPACT -> InstrumentalVisualMode.SONIC_IMPACT
            },
        )

    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled, isCinemaLite, touchWakeNonce) {
        if (animationsDisabled || !isLifecycleResumed) {
            state.forceStop()
            state.isHolding = false
            hapticsController.cancel()
            return@LaunchedEffect
        }
        val touchActive = state.isPressed || state.diveAmount > 0.01f || state.contactRingAlpha > 0.01f
        if (!isPlaying && state.motionSpeed <= 0.001f && !touchActive) {
            state.forceStop()
            hapticsController.cancel()
            return@LaunchedEffect
        }

        state.onLoopStart()
        val minFrameNanos = if (isCinemaLite) 32_000_000L else 0L
        var lastCommitNanos = 0L
        while (true) {
            val shouldContinue =
                withFrameNanos { frameNanos ->
                    if (minFrameNanos > 0L && lastCommitNanos != 0L && (frameNanos - lastCommitNanos) < minFrameNanos) {
                        return@withFrameNanos true
                    }
                    lastCommitNanos = frameNanos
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

                    val snap = OzoneAudioEnergyBus.readSnapshot(nowMs, isBluetoothOutput)
                    val kickDelta = snap.kickCounter - state.lastKickCounter
                    if (kickDelta > 0L && latestIsPlaying.value && snap.isLive) {
                        state.lastKickCounter = snap.kickCounter
                        val strength = snap.kickStrength.coerceIn(0.45f, 1.0f)
                        state.kickPunch = maxOf(state.kickPunch, strength)
                        state.emitShockwave(nowMs, strength)
                        state.triggerAuraKick(nowMs, strength)
                    } else if (snap.kickCounter < state.lastKickCounter) {
                        state.lastKickCounter = snap.kickCounter
                    }

                    val highDelta = snap.highCounter - state.lastHighCounter
                    if (highDelta > 0L && latestIsPlaying.value && snap.isLive) {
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
                        // Direct 1:1 continuous power-curve + transient reactivity (never frozen!).
                        state.liveImpact =
                            maxOf(state.kickPunch, snap.bassDrive * 0.85f + snap.bassTransient * 0.45f)
                                .coerceIn(0f, 1f)
                        state.liveChops =
                            maxOf(state.highBurst, snap.highTransient * 0.80f)
                                .coerceIn(0f, 1f)
                    } else {
                        targetSub = 0f
                        targetMel = 0.08f
                        targetPitch = 0.5f
                        state.liveImpact *= exp(-dt * 6f)
                        state.liveChops *= exp(-dt * 8f)
                    }

                    if (state.motionSpeed > 0.001f) {
                        state.smoothSubBass += (targetSub - state.smoothSubBass) * (1f - exp(-dt / 0.06f))
                        state.smoothMelody += (targetMel - state.smoothMelody) * (1f - exp(-dt / 0.12f))
                        state.smoothPitch += (targetPitch - state.smoothPitch) * (1f - exp(-dt / 0.18f))
                        state.kickPunch *= exp(-dt * 11.0f)
                        state.highBurst *= exp(-dt * 14.5f)
                    }
                    val targetExcursion =
                        if (snap.isLive) (snap.bassDrive * 0.78f + snap.bassTransient * 0.55f).coerceIn(0f, 1.0f)
                        else 0f
                    state.stepAuraPhysics(dt, targetExcursion, if (snap.isLive) snap.highTransient else 0f, nowMs)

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

                    // Stationary press-and-hold (> 160ms, generous 28.dp drift allowance) engages Hold-to-Feel Haptics.
                    // Once isHolding is true, KEEP it true even as the user orbits/drifts their thumb across the screen!
                    val holdDriftLimitPx = with(density) { 28.dp.toPx() }
                    if (state.isPressed) {
                        val heldMs = nowMs - state.pressDownRealtimeMs
                        if (heldMs >= 160L && (state.isHolding || state.pressMovedPx < holdDriftLimitPx)) {
                            state.isHolding = true
                            state.diveAmount = (state.diveAmount + dt * 2.4f).coerceAtMost(1f)
                            state.isOverdrive = true
                            state.contactRingAlpha = (state.contactRingAlpha + dt * 8f).coerceAtMost(1f)
                            if (!state.hapticFiredForPress) {
                                state.hapticFiredForPress = true
                                if (latestIsPlaying.value && latestHoldToFeelEnabled.value) {
                                    hapticsController.onHoldEngaged(nowMs, snap, view)
                                }
                            }
                            if (latestIsPlaying.value && latestHoldToFeelEnabled.value) {
                                val profile =
                                    if (latestResolvedEngine.value == InstrumentalVisualMode.SONIC_IMPACT) {
                                        HapticProfile.IMPACT_SUBWOOFER
                                    } else {
                                        HapticProfile.SPACE_HEARTBEAT
                                    }
                                val pulse = hapticsController.onAudioFrame(nowMs, snap, profile)
                                if (pulse > 0f) {
                                    state.contactRippleProgress = 0f
                                    state.contactRippleAlpha = (0.55f * (0.6f + 0.4f * pulse)).coerceIn(0.32f, 0.58f)
                                }
                            }
                        }
                    } else {
                        if (state.isHolding || state.hapticFiredForPress) {
                            state.isHolding = false
                            state.hapticFiredForPress = false
                            hapticsController.onHoldReleased()
                        }
                        state.diveAmount *= exp(-dt * 3.0f)
                        if (state.diveAmount < 0.005f) state.diveAmount = 0f
                        state.isOverdrive = false
                        // Fade contact ring cleanly to 0 within ~160ms on release.
                        state.contactRingAlpha = (state.contactRingAlpha - dt * 6.25f).coerceAtLeast(0f)
                    }

                    // Advance fingertip contact expanding ripple (32.dp -> 68.dp over 240ms).
                    if (state.contactRippleAlpha > 0.005f) {
                        state.contactRippleProgress = (state.contactRippleProgress + dt / 0.24f).coerceAtMost(1f)
                        state.contactRippleAlpha =
                            (0.55f * (1f - state.contactRippleProgress)).coerceAtLeast(0f)
                    }

                    // Smart Auto-Mood classification with anti-flicker hysteresis.
                    if (latestSelectedMode.value == InstrumentalVisualMode.AUTO && snap.isLive && latestIsPlaying.value) {
                        val canSwitch = (nowMs - state.lastAutoSwitchMs) >= AUTO_SWITCH_COOLDOWN_MS
                        val kps = state.kicksPerSecond(nowMs)
                        if (state.activeAutoEngine == InstrumentalVisualMode.EVENT_HORIZON) {
                            if (snap.punchRatio > 0.44f && kps >= 0.85f) {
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
                            if (snap.punchRatio < 0.28f) {
                                if (state.lowPunchSinceMs == 0L) state.lowPunchSinceMs = nowMs
                                if (canSwitch && (nowMs - state.lowPunchSinceMs) >= 5_000L) {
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

                    frameTick =
                        state.clockSeconds +
                            state.kickPunch * 0.001f +
                            state.diveAmount * 0.001f +
                            state.contactRingAlpha * 0.0005f +
                            state.contactRippleProgress * 0.0005f
                    latestIsPlaying.value ||
                        state.motionSpeed > 0.001f ||
                        state.isPressed ||
                        state.diveAmount > 0.01f ||
                        state.contactRingAlpha > 0.01f ||
                        state.contactRippleAlpha > 0.01f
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
            animationSpec = tween(durationMillis = 500),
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
                        isPlaying = isPlaying,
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

        // Minimalist fingertip contact pulse ring synced to every haptic impulse.
        val ringColor =
            if (resolvedEngine == InstrumentalVisualMode.SONIC_IMPACT) impactAccent else horizonPalette.core
        Canvas(modifier = Modifier.fillMaxSize()) {
            val _tick = frameTick
            val cx = state.pointerX + _tick * 0f
            val cy = state.pointerY
            val baseAlpha = state.contactRingAlpha
            val rippleAlpha = state.contactRippleAlpha
            if (baseAlpha > 0.01f) {
                drawCircle(
                    color = ringColor.copy(alpha = 0.22f * baseAlpha),
                    radius = with(density) { 32.dp.toPx() },
                    center = Offset(cx, cy),
                    style = Stroke(width = with(density) { 1.dp.toPx() }),
                )
            }
            if (rippleAlpha > 0.01f) {
                val rDp = 32f + 36f * state.contactRippleProgress
                drawCircle(
                    color = ringColor.copy(alpha = rippleAlpha),
                    radius = with(density) { rDp.dp.toPx() },
                    center = Offset(cx, cy),
                    style = Stroke(width = with(density) { 1.dp.toPx() }),
                )
            }
        }
    }
}
