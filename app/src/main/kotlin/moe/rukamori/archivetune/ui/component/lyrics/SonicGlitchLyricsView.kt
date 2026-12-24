/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus

private fun detectGlitchBluetoothOutput(context: Context): Boolean =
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

/**
 * Sonic Glitch (`SONIC_GLITCH`) kinetic lyrics mode:
 * Renders Sonic Impact v3 (Aura Edition) full-bleed behind beat-intensity-scaled
 * glitch typography, driven from the exact same ear-synced audio snapshot frame.
 */
@Composable
internal fun SonicGlitchLyricsView(
    lines: List<ISyncedLine>,
    playbackPosition: () -> Int,
    onLineClicked: (ISyncedLine) -> Unit,
    onLinePressed: (ISyncedLine) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    artworkUrl: String? = null,
    accentColor: Color? = null,
    cardCornerRadius: Dp = 0.dp,
    safeTopPadding: Dp = 104.dp,
    safeBottomPadding: Dp = 168.dp,
    isInline: Boolean = false,
    isLockScreen: Boolean = false,
    onToggleUiChrome: () -> Unit = {},
) {
    val context = LocalContext.current
    val animationsDisabled = LocalAnimationsDisabled.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val resolvedAccent = accentColor ?: Color(0xFFFF1744)
    val state = remember { SanctuarySharedState() }

    var isBluetoothOutput by remember(context) {
        mutableStateOf(detectGlitchBluetoothOutput(context))
    }
    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback =
            if (am != null) {
                object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectGlitchBluetoothOutput(context)
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        isBluetoothOutput = detectGlitchBluetoothOutput(context)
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

    // Reference-counted tap so SonicImpactView and SonicGlitchLyricsView never clobber each other.
    DisposableEffect(Unit) {
        OzoneAudioEnergyBus.acquireVisualizerTap()
        onDispose { OzoneAudioEnergyBus.releaseVisualizerTap() }
    }

    LaunchedEffect(isPlaying) {
        OzoneAudioEnergyBus.updatePlaybackState(isPlaying, 1f)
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
    val nextLine = if (!isInline && anchorIndex >= 0 && anchorIndex + 1 < lines.size) lines[anchorIndex + 1] else null

    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    val latestActiveLine = rememberUpdatedState(activeLine)
    val latestOnLineClicked = rememberUpdatedState(onLineClicked)
    val latestOnToggleChrome = rememberUpdatedState(onToggleUiChrome)

    var frameTick by remember { mutableFloatStateOf(0f) }
    var glitchTick by remember { mutableIntStateOf(0) }
    var lyricsBeatImpact by remember { mutableFloatStateOf(0f) }
    var lyricsHighBurst by remember { mutableFloatStateOf(0f) }
    var lyricsGlitchPower by remember { mutableFloatStateOf(0f) }
    var lyricsRecoilSign by remember { mutableFloatStateOf(1f) }
    var touchWakeNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled, touchWakeNonce) {
        if (animationsDisabled || !isLifecycleResumed) {
            state.forceStop()
            lyricsBeatImpact = 0f
            lyricsHighBurst = 0f
            lyricsGlitchPower = 0f
            return@LaunchedEffect
        }
        state.onLoopStart()
        while (true) {
            val shouldContinue =
                withFrameNanos { frameNanos ->
                    val dt = state.computeDt(frameNanos)
                    val nowMs = SystemClock.elapsedRealtime()
                    val targetSpeed = if (latestIsPlaying.value && !latestAnimationsDisabled.value) 1f else 0f
                    state.motionSpeed =
                        if (state.motionSpeed < targetSpeed) (state.motionSpeed + dt * 4.5f).coerceAtMost(targetSpeed)
                        else (state.motionSpeed - dt * 2.8f).coerceAtLeast(targetSpeed)
                    state.clockSeconds += dt * state.motionSpeed

                    val snap = OzoneAudioEnergyBus.readSnapshot(nowMs, isBluetoothOutput)
                    val kickDelta = snap.kickCounter - state.lastKickCounter
                    if (kickDelta > 0L && latestIsPlaying.value && snap.isLive) {
                        state.lastKickCounter = snap.kickCounter
                        val strength = snap.kickStrength.coerceIn(0.45f, 1.0f)
                        state.kickPunch = maxOf(state.kickPunch, strength)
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

                    if (snap.isLive) {
                        state.liveImpact =
                            maxOf(state.kickPunch, snap.bassDrive * 0.85f + snap.bassTransient * 0.45f).coerceIn(0f, 1f)
                        state.liveChops = maxOf(state.highBurst, snap.highTransient * 0.80f).coerceIn(0f, 1f)
                        state.smoothSubBass += (snap.subBass - state.smoothSubBass) * (1f - exp(-dt / 0.06f))
                    } else {
                        state.liveImpact *= exp(-dt * 6f)
                        state.liveChops *= exp(-dt * 8f)
                        state.smoothSubBass *= exp(-dt * 5f)
                    }

                    val targetExcursion =
                        if (snap.isLive) (snap.bassDrive * 0.78f + snap.bassTransient * 0.55f).coerceIn(0f, 1.0f)
                        else 0f
                    state.kickPunch *= exp(-dt * 11.0f)
                    state.highBurst *= exp(-dt * 14.5f)
                    state.stepAuraPhysics(dt, targetExcursion, if (snap.isLive) snap.highTransient else 0f, nowMs)

                    if (!state.isPressed && (nowMs - state.lastDragRealtimeMs) > 2_500L) {
                        state.targetTiltX = sin(state.clockSeconds * 0.18f) * 0.08f
                        state.targetTiltY = cos(state.clockSeconds * 0.14f) * 0.05f
                    }
                    val tiltLerp = 1f - exp(-dt * 5.2f)
                    state.tiltX += (state.targetTiltX - state.tiltX) * tiltLerp
                    state.tiltY += (state.targetTiltY - state.tiltY) * tiltLerp

                    // Lock lyrics beat impact, Aura glitch power, recoil, and 34ms slice tick
                    // to the exact same frame snapshot as SonicImpactView.
                    val combinedImpact = maxOf(state.conePos.coerceAtLeast(0f), state.liveImpact).coerceIn(0f, 1f)
                    val combinedGlitch =
                        maxOf(state.auraGlitchPower, computeBeatGlitchPower(combinedImpact, state.liveChops))
                            .coerceIn(0f, 1f)
                    if (combinedGlitch > 0.06f && state.auraGlitchPower <= 0.06f && (nowMs - state.lastAuraGlitchStepMs) >= 34L) {
                        state.lastAuraGlitchStepMs = nowMs
                        state.auraGlitchTick++
                    }
                    lyricsBeatImpact = combinedImpact
                    lyricsHighBurst = state.liveChops
                    lyricsGlitchPower = combinedGlitch
                    lyricsRecoilSign = state.recoilSign
                    glitchTick = state.auraGlitchTick

                    frameTick =
                        state.clockSeconds +
                            state.conePos * 0.001f +
                            state.liveImpact * 0.001f +
                            state.liveChops * 0.0005f
                    latestIsPlaying.value || state.motionSpeed > 0.001f || state.isPressed || state.liveImpact > 0.01f
                }
            if (!shouldContinue) {
                state.forceStop()
                lyricsBeatImpact = 0f
                lyricsHighBurst = 0f
                lyricsGlitchPower = 0f
                break
            }
        }
    }

    val clipShape =
        remember(cardCornerRadius) {
            if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
        }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().clip(clipShape),
    ) {
        // 1. Full-bleed Subwoofer Thump + Non-Rainbow Aura Glitch artwork background.
        SonicImpactView(
            state = state,
            artworkUrl = artworkUrl,
            accentColor = resolvedAccent,
            frameTick = frameTick,
            topSafePadding = safeTopPadding,
            bottomSafePadding = safeBottomPadding,
            isLockScreen = isLockScreen,
            isPlaying = isPlaying,
            dimForLyricsOverlay = 0.32f,
            onToggleUiChrome = {
                latestOnToggleChrome.value()
                latestActiveLine.value?.let(latestOnLineClicked.value)
            },
            onTouchWake = { touchWakeNonce++ },
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Centered beat-intensity-scaled Glitch Lyrics foreground synced on the exact same frame.
        val activeText = activeLine?.lineText()?.trim().orEmpty()
        val fontSizeSp =
            when {
                isInline && activeText.length <= 18 -> 26f
                isInline && activeText.length <= 36 -> 21f
                isInline -> 18f
                activeText.length <= 18 -> 38f
                activeText.length <= 36 -> 31f
                activeText.length <= 58 -> 26f
                else -> 22f
            }

        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (isInline) 20.dp else 28.dp,
                        end = if (isInline) 20.dp else 28.dp,
                        top = if (isInline) 24.dp else safeTopPadding,
                        bottom = if (isInline) 20.dp else safeBottomPadding,
                    ),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (activeLine != null && activeText.isNotEmpty()) {
                    val syllables = (activeLine as? KaraokeLine)?.syllables
                    BeatGlitchLyricsText(
                        text = activeText,
                        words = syllables,
                        currentPositionMs = playbackPosition().toLong(),
                        beatImpact = if (animationsDisabled) 0f else lyricsBeatImpact,
                        highBurst = if (animationsDisabled) 0f else lyricsHighBurst,
                        recoilSign = lyricsRecoilSign,
                        glitchTick = glitchTick,
                        glitchPowerOverride = if (animationsDisabled) 0f else lyricsGlitchPower,
                        textStyle =
                            TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Black,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.24f).sp,
                                letterSpacing = (-0.5).sp,
                                textAlign = TextAlign.Center,
                            ),
                        baseColor = Color(0xFFF4F5F7),
                        maxLines = 6,
                    )
                }

                val nextText = nextLine?.lineText()?.trim().orEmpty()
                if (!isInline && nextText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = nextText,
                        color = Color.White.copy(alpha = 0.28f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
