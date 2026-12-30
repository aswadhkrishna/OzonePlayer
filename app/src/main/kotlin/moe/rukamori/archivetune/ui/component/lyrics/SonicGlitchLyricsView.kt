/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalLayoutApi::class)

package moe.rukamori.archivetune.ui.component.lyrics

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.playback.OzoneAudioEnergyBus

private data class SonicKineticWord(
    val text: String,
    val startMs: Int,
    val endMs: Int,
)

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

private fun sonicHasComplexScript(text: String): Boolean {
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

private fun mergeLineToKineticWords(line: KaraokeLine): List<SonicKineticWord> {
    val result = mutableListOf<SonicKineticWord>()
    val buf = StringBuilder()
    var wStart = -1
    var wEnd = -1

    fun flush() {
        val cleaned = buf.toString().trim()
        if (cleaned.isNotEmpty()) {
            val s = if (wStart >= 0) wStart else line.start
            val e = if (wEnd > s) wEnd else s + 220
            result += SonicKineticWord(cleaned, s, e)
        }
        buf.setLength(0)
        wStart = -1
        wEnd = -1
    }

    for (syl in line.syllables) {
        val part = syl.content
        if (part.isEmpty()) continue
        if (part.isBlank()) {
            flush()
            continue
        }
        if (part.startsWith(" ") && buf.isNotEmpty()) flush()
        val pieces = part.trimStart().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (pieces.size <= 1) {
            if (wStart < 0) wStart = syl.start
            wEnd = if (syl.end > syl.start) syl.end else max(wEnd, syl.start + 160)
            buf.append(part.trim())
            if (part.endsWith(" ")) flush()
        } else {
            val sStart = syl.start
            val sEnd = if (syl.end > syl.start) syl.end else max(line.end, sStart + pieces.size * 140)
            val span = (sEnd - sStart).coerceAtLeast(pieces.size * 110)
            val totalLen = pieces.sumOf { it.length.coerceAtLeast(1) }.toFloat()
            var cursor = sStart.toFloat()
            for (i in pieces.indices) {
                val p = pieces[i]
                val dur = span * (p.length.coerceAtLeast(1) / totalLen)
                if (i == 0 && buf.isNotEmpty()) {
                    buf.append(p)
                    wEnd = (cursor + dur).toInt()
                    flush()
                } else if (i == pieces.lastIndex && !part.endsWith(" ")) {
                    wStart = cursor.toInt()
                    wEnd = (cursor + dur).toInt()
                    buf.append(p)
                } else {
                    result += SonicKineticWord(p, cursor.toInt(), (cursor + dur).toInt())
                }
                cursor += dur
            }
        }
    }
    flush()
    return result
}

private fun sonicEaseOutCubic(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

private val SonicLyricDropShadow =
    Shadow(
        color = Color.Black.copy(alpha = 0.85f),
        offset = Offset(0f, 3f),
        blurRadius = 10f,
    )

private val SonicActiveWordBloomShadow =
    Shadow(
        color = Color.White.copy(alpha = 0.55f),
        offset = Offset.Zero,
        blurRadius = 16f,
    )

private val SonicPreviewDropShadow =
    Shadow(
        color = Color.Black.copy(alpha = 0.80f),
        offset = Offset(0f, 2f),
        blurRadius = 8f,
    )

/**
 * Sonic Glitch (`SONIC_GLITCH`) kinetic lyrics mode:
 * Keeps the subwoofer thump & non-rainbow Aura glitch STRICTLY on the background artwork
 * (with automatic feel-good / calm track protection inside [SonicImpactView]), layers a
 * cinema-grade dark scrim for 10/10 readability over bright covers, and renders razor-sharp
 * AMV / editorial kinetic word-pop typography in the foreground.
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
    val visualMode = moe.rukamori.archivetune.LocalVisualPerformanceMode.current
    val animationsDisabled = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.REDUCED_MOTION
    val isCinemaLite = visualMode == moe.rukamori.archivetune.VisualPerformanceMode.CINEMA_LITE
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
    val prevLine = if (!isInline && anchorIndex > 0) lines[anchorIndex - 1] else null
    val nextLine = if (anchorIndex >= 0 && anchorIndex + 1 < lines.size) lines[anchorIndex + 1] else null

    // Track line entrance timestamp for crisp 180ms kinetic slide-up + fade-in.
    var lineEnterWallMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var lastAnchorIndex by remember { mutableIntStateOf(anchorIndex) }
    if (anchorIndex != lastAnchorIndex) {
        lastAnchorIndex = anchorIndex
        lineEnterWallMs = SystemClock.elapsedRealtime()
    }

    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestAnimationsDisabled = rememberUpdatedState(animationsDisabled)
    val latestActiveLine = rememberUpdatedState(activeLine)
    val latestOnLineClicked = rememberUpdatedState(onLineClicked)
    val latestOnToggleChrome = rememberUpdatedState(onToggleUiChrome)

    var frameTick by remember { mutableFloatStateOf(0f) }
    var lyricsBeatImpact by remember { mutableFloatStateOf(0f) }
    var lyricsHeavyGate by remember { mutableFloatStateOf(0f) }
    var lineEnterProgress by remember { mutableFloatStateOf(1f) }
    var touchWakeNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, isLifecycleResumed, animationsDisabled, isCinemaLite, touchWakeNonce) {
        if (animationsDisabled || !isLifecycleResumed) {
            state.forceStop()
            lyricsBeatImpact = 0f
            lyricsHeavyGate = 0f
            lineEnterProgress = 1f
            return@LaunchedEffect
        }
        state.onLoopStart()
        var localHeavyGate = lyricsHeavyGate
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
                    val targetSpeed = if (latestIsPlaying.value && !latestAnimationsDisabled.value) 1f else 0f
                    state.motionSpeed =
                        if (state.motionSpeed < targetSpeed) (state.motionSpeed + dt * 4.5f).coerceAtMost(targetSpeed)
                        else (state.motionSpeed - dt * 2.8f).coerceAtLeast(targetSpeed)
                    state.clockSeconds += dt * state.motionSpeed

                    val snap = OzoneAudioEnergyBus.readSnapshot(nowMs, isBluetoothOutput)
                    val bassMassGate = ((snap.rawSubEnergy - 0.055f) / 0.095f).coerceIn(0f, 1f)
                    val rhythmGate = ((snap.punchRatio - 0.36f) / 0.18f).coerceIn(0f, 1f)
                    val rawGate = (bassMassGate * 0.55f + rhythmGate * 0.45f).coerceIn(0f, 1f)
                    val targetGate =
                        when {
                            state.isOverdrive -> 1f
                            snap.isLive -> rawGate
                            else -> 0f
                        }
                    val gateTau = if (targetGate > localHeavyGate) 0.6f else 1.2f
                    localHeavyGate =
                        (localHeavyGate + (targetGate - localHeavyGate) * (1f - exp(-dt / gateTau)))
                            .coerceIn(0f, 1f)
                    lyricsHeavyGate = localHeavyGate

                    if (snap.isLive) {
                        val pulseDrive = maxOf(snap.bassDrive, snap.bassTransient * 0.90f).coerceIn(0f, 1f)
                        lyricsBeatImpact =
                            if (localHeavyGate > 0.30f) {
                                val scaled = ((localHeavyGate - 0.30f) / 0.70f).coerceIn(0f, 1f)
                                (pulseDrive * scaled).coerceIn(0f, 1f)
                            } else {
                                lyricsBeatImpact * exp(-dt * 10f)
                            }
                    } else {
                        lyricsBeatImpact *= exp(-dt * 8f)
                    }

                    val enterElapsed = (nowMs - lineEnterWallMs).coerceAtLeast(0L).toFloat()
                    lineEnterProgress = sonicEaseOutCubic((enterElapsed / 180f).coerceIn(0f, 1f))

                    if (!state.isPressed && (nowMs - state.lastDragRealtimeMs) > 2_500L) {
                        state.targetTiltX = sin(state.clockSeconds * 0.18f) * 0.08f
                        state.targetTiltY = cos(state.clockSeconds * 0.14f) * 0.05f
                    }
                    val tiltLerp = 1f - exp(-dt * 5.2f)
                    state.tiltX += (state.targetTiltX - state.tiltX) * tiltLerp
                    state.tiltY += (state.targetTiltY - state.tiltY) * tiltLerp

                    frameTick = state.clockSeconds + lyricsBeatImpact * 0.001f
                    latestIsPlaying.value || state.motionSpeed > 0.001f || state.isPressed || lyricsBeatImpact > 0.01f || lineEnterProgress < 0.999f
                }
            if (!shouldContinue) {
                state.forceStop()
                lyricsBeatImpact = 0f
                lineEnterProgress = 1f
                break
            }
        }
    }

    val clipShape =
        remember(cardCornerRadius) {
            if (cardCornerRadius > 0.dp) RoundedCornerShape(cardCornerRadius) else RectangleShape
        }

    // Cinema-grade dark scrim brushes (guaranteed contrast even over bright white covers).
    val verticalScrimBrush =
        remember {
            Brush.verticalGradient(
                0.00f to Color(0xFF050608).copy(alpha = 0.42f),
                0.45f to Color(0xFF050608).copy(alpha = 0.58f),
                0.55f to Color(0xFF050608).copy(alpha = 0.58f),
                1.00f to Color(0xFF050608).copy(alpha = 0.72f),
            )
        }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().clip(clipShape),
    ) {
        val viewportH = maxHeight

        // 1. Full-bleed Subwoofer Thump + Non-Rainbow Aura Glitch artwork background.
        //    Automatically inherits Feel-Good Song Shield inside SonicImpactView.
        SonicImpactView(
            state = state,
            artworkUrl = artworkUrl,
            accentColor = resolvedAccent,
            frameTick = frameTick,
            topSafePadding = safeTopPadding,
            bottomSafePadding = safeBottomPadding,
            isLockScreen = isLockScreen,
            isPlaying = isPlaying,
            dimForLyricsOverlay = 0.08f,
            onToggleUiChrome = {
                latestOnToggleChrome.value()
                latestActiveLine.value?.let(latestOnLineClicked.value)
            },
            onTouchWake = { touchWakeNonce++ },
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Cinema-grade vertical + radial dark scrim so bright album covers never wash out white lyrics.
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(verticalScrimBrush),
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = max(size.width, size.height) * 0.72f
            drawRect(
                brush =
                    Brush.radialGradient(
                        0.0f to Color.Black.copy(alpha = 0.24f),
                        0.6f to Color.Black.copy(alpha = 0.12f),
                        1.0f to Color.Black.copy(alpha = 0.34f),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = radius.coerceAtLeast(1f),
                    ),
            )
        }

        // 3. Razor-sharp AMV / Editorial Kinetic Typography (NEVER smeared, sliced, or double-visioned!).
        val activeText = activeLine?.lineText()?.trim().orEmpty()
        val isComplex = remember(activeText) { sonicHasComplexScript(activeText) }
        val activeWeight = if (isComplex) FontWeight.Bold else FontWeight.ExtraBold
        val fontSizeSp =
            when {
                isInline && activeText.length <= 16 -> 25f
                isInline && activeText.length <= 32 -> 21f
                isInline && activeText.length <= 52 -> 18.5f
                isInline -> 16.5f
                activeText.length <= 18 -> 34f
                activeText.length <= 36 -> 29f
                activeText.length <= 58 -> 24.5f
                else -> 21f
            }
        val activeStyle =
            remember(fontSizeSp, isComplex) {
                TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = activeWeight,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.28f).sp,
                    letterSpacing = if (isComplex) 0.sp else (-0.4).sp,
                    textAlign = TextAlign.Center,
                    shadow = SonicLyricDropShadow,
                )
            }

        val currentPosMs = playbackPosition()
        val lineStartMs = activeLine?.start ?: currentPosMs
        val lineEndMs =
            if (activeLine != null && activeLine.end > activeLine.start + 200) {
                activeLine.end
            } else {
                val nextStart = nextLine?.start ?: (lineStartMs + 3200)
                max(lineStartMs + 900, min(nextStart, lineStartMs + 5600))
            }
        val lineProgress =
            ((currentPosMs - lineStartMs).toFloat() / (lineEndMs - lineStartMs).coerceAtLeast(250).toFloat())
                .coerceIn(0f, 1f)

        val kineticWords =
            remember(activeLine) {
                val kLine = activeLine as? KaraokeLine
                if (kLine != null && kLine.syllables.isNotEmpty()) mergeLineToKineticWords(kLine) else emptyList()
            }

        val enterSlidePx = if (animationsDisabled) 0f else (1f - lineEnterProgress) * 18f
        val enterAlpha = if (animationsDisabled) 1f else (0.20f + 0.80f * lineEnterProgress).coerceIn(0f, 1f)
        val beatScale = if (animationsDisabled) 1f else 1f + lyricsBeatImpact * 0.065f

        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (isInline) 22.dp else 28.dp,
                        end = if (isInline) 22.dp else 28.dp,
                        top = if (isInline) 24.dp else safeTopPadding,
                        bottom = if (isInline) 22.dp else safeBottomPadding,
                    ),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Previous line preview (full-screen only, subtle 0.22f alpha).
                val prevText = prevLine?.lineText()?.trim().orEmpty()
                if (!isInline && prevText.isNotEmpty()) {
                    Text(
                        text = prevText,
                        style =
                            TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                textAlign = TextAlign.Center,
                                shadow = SonicPreviewDropShadow,
                            ),
                        color = Color.White.copy(alpha = 0.22f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                // Active hero lyric line with tactile beat-locked scale pulse (zero smear!).
                if (activeLine != null && activeText.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = beatScale
                                    scaleY = beatScale
                                    translationY = enterSlidePx
                                    alpha = enterAlpha
                                },
                    ) {
                        if (kineticWords.isNotEmpty()) {
                            val wordGap = (fontSizeSp * 0.26f).dp
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(wordGap, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                for (w in kineticWords) {
                                    val isActive = currentPosMs in w.startMs..(w.endMs + 90)
                                    val isPast = currentPosMs > w.endMs + 90
                                    val wordScale =
                                        when {
                                            animationsDisabled -> 1f
                                            isActive -> {
                                                val wp =
                                                    ((currentPosMs - w.startMs).toFloat() /
                                                        (w.endMs - w.startMs).coerceAtLeast(100).toFloat())
                                                        .coerceIn(0f, 1f)
                                                if (wp < 0.35f) 1.0f + (wp / 0.35f) * 0.07f
                                                else 1.07f - ((wp - 0.35f) / 0.65f) * 0.05f
                                            }
                                            isPast -> 1.0f
                                            else -> 0.94f
                                        }
                                    val wordColor =
                                        when {
                                            isActive -> Color.White
                                            isPast -> Color(0xFFF4F6FA).copy(alpha = 0.88f)
                                            else -> Color(0xFFD8DEE8).copy(alpha = 0.36f)
                                        }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier =
                                            Modifier.graphicsLayer {
                                                scaleX = wordScale
                                                scaleY = wordScale
                                            },
                                    ) {
                                        if (isActive) {
                                            // Crisp subtle soft white bloom behind ONLY the active word.
                                            Text(
                                                text = w.text,
                                                style = activeStyle.copy(shadow = SonicActiveWordBloomShadow),
                                                color = Color.White.copy(alpha = 0.40f + lyricsBeatImpact * 0.25f),
                                                maxLines = 1,
                                            )
                                        }
                                        Text(
                                            text = w.text,
                                            style = activeStyle,
                                            color = wordColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        } else {
                            // Line-synced track: smooth luminous left-to-right sweep!
                            val sweepStop = (lineProgress * 1.15f).coerceIn(0.02f, 1f)
                            val sweepSoft = (sweepStop + 0.14f).coerceAtMost(1f)
                            val sweepBrush =
                                remember(sweepStop, sweepSoft) {
                                    Brush.horizontalGradient(
                                        0.0f to Color.White,
                                        sweepStop to Color.White,
                                        sweepSoft to Color(0xFFD8DEE8).copy(alpha = 0.42f),
                                        1.0f to Color(0xFFD8DEE8).copy(alpha = 0.36f),
                                    )
                                }
                            Text(
                                text = activeText,
                                style = activeStyle.copy(brush = sweepBrush),
                                textAlign = TextAlign.Center,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isInline) 12.dp else 16.dp))

                    // Sleek centered 2.dp glowing progress / energy hairline synced with kick.
                    val barMaxWidth = if (isInline) 64.dp else 96.dp
                    Canvas(
                        modifier =
                            Modifier
                                .width(barMaxWidth)
                                .height(2.dp),
                    ) {
                        val trackAlpha = 0.18f + lyricsBeatImpact * 0.14f
                        val radius = CornerRadius(size.height, size.height)
                        drawRoundRect(
                            color = Color.White.copy(alpha = trackAlpha),
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = radius,
                        )
                        val fillW = (size.width * lineProgress).coerceAtLeast(size.height)
                        drawRoundRect(
                            color = Color.White.copy(alpha = (0.72f + lyricsBeatImpact * 0.28f).coerceIn(0f, 1f)),
                            topLeft = Offset((size.width - fillW) * 0.5f, 0f),
                            size = Size(fillW, size.height),
                            cornerRadius = radius,
                        )
                    }
                }

                // Next upcoming line preview (full-screen always; inline only if vertical room permits).
                val nextText = nextLine?.lineText()?.trim().orEmpty()
                val showInlineNext = isInline && viewportH >= 280.dp && activeText.length <= 28
                if (nextText.isNotEmpty() && (!isInline || showInlineNext)) {
                    Spacer(modifier = Modifier.height(if (isInline) 10.dp else 16.dp))
                    Text(
                        text = nextText,
                        style =
                            TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Medium,
                                fontSize = if (isInline) 13.sp else 16.sp,
                                lineHeight = if (isInline) 17.sp else 22.sp,
                                textAlign = TextAlign.Center,
                                shadow = SonicPreviewDropShadow,
                            ),
                        color = Color.White.copy(alpha = if (isInline) 0.42f else 0.46f),
                        maxLines = if (isInline) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
            }
        }
    }
}
