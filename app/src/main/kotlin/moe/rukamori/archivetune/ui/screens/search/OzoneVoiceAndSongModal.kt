/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.search

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

enum class SearchListenMode {
    VOICE,
    SONG,
}

// Luminous aura palettes for the floating blurred overlay.
private val ScrimBaseColor = Color(0xFF06070B)
private val VoiceAuraPrimary = Color(0xFF4F7CFF)
private val VoiceAuraCore = Color(0xFF7BA4FF)
private val VoiceAuraSecondary = Color(0xFF3B82F6)
private val SongAuraPrimary = Color(0xFF3B82F6)
private val SongAuraSecondary = Color(0xFF6366F1)
private val SongAuraCore = Color(0xFF38BDF8)
private val ErrorAuraSlate = Color(0xFF334155)
private val MatchedFallbackSapphire = Color(0xFF3B62C4)
private val SwitcherSurface = Color(0xFF0E1016).copy(alpha = 0.62f)
private val LocaleSurface = Color(0xFF0E1016).copy(alpha = 0.50f)

/**
 * Pure JVM-safe math helpers driving the 7-bar reactive waveform, ambient aura bloom,
 * and event-by-event micro-interactions at 120fps without recompositions.
 */
internal object AcousticWaveformMath {
    const val BAR_COUNT = 7
    const val CENTER_INDEX = 3
    const val STAGGER_STEP_MS = 26f
    const val MORPH_DURATION_MS = 340f
    const val ERROR_SHAKE_DURATION_MS = 340f
    const val MATCH_RIPPLE_DURATION_MS = 520f
    const val CONFIRM_DURATION_MS = 220f

    val BASE_ENVELOPE = floatArrayOf(0.28f, 0.54f, 0.82f, 1.0f, 0.76f, 0.48f, 0.24f)

    fun barEntranceDelayMs(index: Int): Float = abs(index - CENTER_INDEX) * STAGGER_STEP_MS

    /**
     * Center-out spring pop-in curve with subtle overshoot (~1.12x) settling to 1.0x.
     */
    fun barEntranceScale(
        elapsedMs: Float,
        index: Int,
    ): Float {
        val localMs = elapsedMs - barEntranceDelayMs(index)
        if (localMs <= 0f) return 0f
        val t = (localMs / 340f).coerceIn(0f, 1f)
        val damped = exp(-5.4f * t) * cos(9.2f * t)
        return (1f - damped).coerceIn(0f, 1.25f)
    }

    /**
     * Quick ripple-down morph sweep triggered when toggling Voice <-> Song.
     */
    fun morphSweepFactor(
        elapsedMs: Float,
        index: Int,
    ): Float {
        if (elapsedMs < 0f || elapsedMs > MORPH_DURATION_MS) return 1f
        val distDelay = abs(index - CENTER_INDEX) * 18f
        val local = ((elapsedMs - distDelay) / (MORPH_DURATION_MS - 54f)).coerceIn(0f, 1f)
        if (local <= 0f || local >= 1f) return 1f
        val dip = sin(local * PI).toFloat()
        return (1f - 0.65f * dip).coerceIn(0.35f, 1f)
    }

    /**
     * Damped horizontal micro-shake keyframe (0 -> -8 -> +8 -> -4 -> 0 dp) over 340ms.
     */
    fun errorShakeOffsetDp(elapsedMs: Float): Float {
        if (elapsedMs <= 0f || elapsedMs >= ERROR_SHAKE_DURATION_MS) return 0f
        val p = elapsedMs / ERROR_SHAKE_DURATION_MS
        return when {
            p < 0.20f -> lerpFloat(0f, -8f, p / 0.20f)
            p < 0.45f -> lerpFloat(-8f, 8f, (p - 0.20f) / 0.25f)
            p < 0.72f -> lerpFloat(8f, -4f, (p - 0.45f) / 0.27f)
            else -> lerpFloat(-4f, 0f, (p - 0.72f) / 0.28f)
        }
    }

    /**
     * Normalized 0..1 progress for the single expanding match-celebration ring, or -1 if inactive.
     */
    fun matchRippleProgress(elapsedMs: Float): Float {
        if (elapsedMs < 0f || elapsedMs > MATCH_RIPPLE_DURATION_MS) return -1f
        val t = (elapsedMs / MATCH_RIPPLE_DURATION_MS).coerceIn(0f, 1f)
        // Ease-out cubic so the ring blooms crisply and fades gracefully.
        val inv = 1f - t
        return 1f - inv * inv * inv
    }

    /**
     * Smooth aura bloom scale driven by live mic amplitude (+0% to +28%) plus calm idle breathing.
     */
    fun auraScaleForAmplitude(
        amplitude: Float,
        breathWave: Float,
    ): Float {
        val clampedAmp = amplitude.coerceIn(0f, 1f)
        val clampedBreath = breathWave.coerceIn(0f, 1f)
        return 1f + clampedAmp * 0.28f + clampedBreath * 0.045f
    }

    private fun lerpFloat(
        start: Float,
        stop: Float,
        fraction: Float,
    ): Float = start + (stop - start) * fraction
}

private enum class WaveformVisualPhase {
    LISTENING,
    PROCESSING,
    MATCHED,
    CONFIRMING,
    ERROR,
    IDLE,
}

/**
 * Mutable animation clock updated strictly inside withFrameNanos and read inside Canvas draw phase
 * so every frame renders smoothly at 120Hz with zero composable recompositions.
 */
private class WaveformAnimState {
    val frameTick = mutableLongStateOf(0L)
    var phaseSec: Float = 0f
    var smoothedEnergy: Float = 0f
    var entranceElapsedMs: Float = 0f
    var morphElapsedMs: Float = -1f
    var confirmElapsedMs: Float = -1f
    var matchRippleElapsedMs: Float = -1f
    var errorShakeElapsedMs: Float = -1f
    var ringBufferAccumulator: Float = 0f
    val ampRing = FloatArray(16)
    val barHeights = FloatArray(AcousticWaveformMath.BAR_COUNT) { 0.14f }
}

@Composable
fun OzoneVoiceAndSongModal(
    initialMode: SearchListenMode?,
    onDismiss: () -> Unit,
    onVoiceQueryConfirmed: (String) -> Unit,
    onSongMatchSelected: (SongMatchResult) -> Unit,
    onSystemVoiceFallback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVisible = initialMode != null
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(tween(240, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(190, easing = FastOutSlowInEasing)),
        modifier = modifier,
    ) {
        initialMode?.let { startMode ->
            OzoneVoiceAndSongModalContent(
                startMode = startMode,
                onDismiss = onDismiss,
                onVoiceQueryConfirmed = onVoiceQueryConfirmed,
                onSongMatchSelected = onSongMatchSelected,
                onSystemVoiceFallback = onSystemVoiceFallback,
            )
        }
    }
}

@Composable
private fun OzoneVoiceAndSongModalContent(
    startMode: SearchListenMode,
    onDismiss: () -> Unit,
    onVoiceQueryConfirmed: (String) -> Unit,
    onSongMatchSelected: (SongMatchResult) -> Unit,
    onSystemVoiceFallback: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var mode by remember(startMode) { mutableStateOf(startMode) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val voiceController = remember(context) { OzoneVoiceSearchController(context) }
    val voiceState by voiceController.state.collectAsStateWithLifecycle()

    val songEngine = remember { ShazamKitSongRecognitionEngine() }
    var songState by remember { mutableStateOf<SongRecognitionState>(SongRecognitionState.Idle) }
    var songJob by remember { mutableStateOf<Job?>(null) }
    var submittedFinalQuery by remember { mutableStateOf(false) }
    var matchedAuraColor by remember { mutableStateOf<Color?>(null) }
    val animState = remember { WaveformAnimState() }

    val supportsHardwareBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val targetScrimAlpha = if (supportsHardwareBlur) 0.52f else 0.78f
    var entered by remember { mutableStateOf(false) }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (entered) targetScrimAlpha else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "VoiceModalScrimAlpha",
    )
    val auraEntranceScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.45f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 240f),
        label = "VoiceModalAuraEntrance",
    )
    val controlsFloatOffset by animateDpAsState(
        targetValue = if (entered) 0.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 280f),
        label = "VoiceModalControlsFloat",
    )
    val controlsAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "VoiceModalControlsAlpha",
    )

    fun stopSongRecognition() {
        songJob?.cancel()
        songJob = null
    }

    fun closeModal() {
        performSearchLightTick(haptic)
        stopSongRecognition()
        voiceController.destroy()
        onDismiss()
    }

    fun startSongRecognition() {
        stopSongRecognition()
        matchedAuraColor = null
        songState = SongRecognitionState.Listening(amplitude = 0.08f, elapsedSec = 0)
        songJob = scope.launch {
            songEngine.recognizeFromMicrophone().collect { state ->
                songState = state
                if (state is SongRecognitionState.Matched) {
                    animState.matchRippleElapsedMs = 0f
                    performSearchLightTick(haptic)
                    delay(85)
                    performSearchLightTick(haptic)
                }
            }
        }
    }

    fun activateMode(targetMode: SearchListenMode) {
        if (!hasMicPermission) {
            voiceController.stop()
            stopSongRecognition()
            if (targetMode == SearchListenMode.VOICE) {
                voiceController.markPermissionNeeded()
            }
            return
        }
        when (targetMode) {
            SearchListenMode.VOICE -> {
                stopSongRecognition()
                songState = SongRecognitionState.Idle
                matchedAuraColor = null
                voiceController.start()
            }
            SearchListenMode.SONG -> {
                voiceController.stop()
                startSongRecognition()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            activateMode(mode)
        } else {
            voiceController.markPermissionNeeded()
        }
    }

    BackHandler(enabled = true) {
        closeModal()
    }

    LaunchedEffect(Unit) {
        entered = true
    }

    // Start listening when opening or switching modes cleanly.
    LaunchedEffect(mode, hasMicPermission) {
        if (hasMicPermission) {
            activateMode(mode)
        } else {
            voiceController.markPermissionNeeded()
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Auto-submit final voice result after a crisp 220ms converging pulse.
    LaunchedEffect(voiceState.finalText, mode) {
        if (mode == SearchListenMode.VOICE && voiceState.finalText.isNotBlank() && !submittedFinalQuery) {
            submittedFinalQuery = true
            animState.confirmElapsedMs = 0f
            performSearchLightTick(haptic)
            delay(220)
            onVoiceQueryConfirmed(voiceState.finalText)
        }
    }

    // Extract a muted dominant hue from matched song artwork without new dependencies.
    val matchedArtworkUrl = (songState as? SongRecognitionState.Matched)?.result?.artworkUrl
    LaunchedEffect(matchedArtworkUrl) {
        val url = matchedArtworkUrl?.takeIf { it.isNotBlank() }
        if (url == null) {
            matchedAuraColor = if (songState is SongRecognitionState.Matched) MatchedFallbackSapphire else null
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = context.imageLoader
                    .execute(
                        ImageRequest.Builder(context)
                            .data(url)
                            .size(64, 64)
                            .precision(Precision.INEXACT)
                            .bitmapConfig(Bitmap.Config.ARGB_8888)
                            .allowHardware(false)
                            .build(),
                    )
                    .image
                    ?.toBitmap()
                    ?: return@runCatching MatchedFallbackSapphire
                val palette = Palette.from(bitmap).maximumColorCount(10).generate()
                val rgb = palette.vibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                    ?: return@runCatching MatchedFallbackSapphire
                val hsl = FloatArray(3)
                ColorUtils.colorToHSL(rgb, hsl)
                if (hsl[1] < 0.08f) return@runCatching MatchedFallbackSapphire
                hsl[1] = hsl[1].coerceIn(0.42f, 0.72f)
                hsl[2] = hsl[2].coerceIn(0.38f, 0.56f)
                Color(ColorUtils.HSLToColor(hsl))
            }.getOrDefault(MatchedFallbackSapphire)
        }
        matchedAuraColor = extracted
    }

    // Always release microphone immediately on close/dispose.
    DisposableEffect(Unit) {
        onDispose {
            stopSongRecognition()
            voiceController.destroy()
        }
    }

    val isPermissionMissing = !hasMicPermission ||
        (mode == SearchListenMode.VOICE && voiceState.status is VoiceSearchStatus.PermissionNeeded)
    val isErrorState = isPermissionMissing || when (mode) {
        SearchListenMode.VOICE -> voiceState.status is VoiceSearchStatus.Error
        SearchListenMode.SONG -> songState is SongRecognitionState.NoMatch ||
            songState is SongRecognitionState.Error ||
            songState is SongRecognitionState.NeedsConfiguration
    }

    val visualPhase = when {
        submittedFinalQuery -> WaveformVisualPhase.CONFIRMING
        isErrorState -> WaveformVisualPhase.ERROR
        mode == SearchListenMode.SONG && songState is SongRecognitionState.Matched -> WaveformVisualPhase.MATCHED
        mode == SearchListenMode.SONG && songState is SongRecognitionState.Matching -> WaveformVisualPhase.PROCESSING
        mode == SearchListenMode.VOICE && voiceState.status is VoiceSearchStatus.Processing -> WaveformVisualPhase.PROCESSING
        mode == SearchListenMode.VOICE && voiceState.status is VoiceSearchStatus.Listening -> WaveformVisualPhase.LISTENING
        mode == SearchListenMode.SONG && songState is SongRecognitionState.Listening -> WaveformVisualPhase.LISTENING
        else -> WaveformVisualPhase.IDLE
    }

    val liveAmplitude = when (mode) {
        SearchListenMode.VOICE -> if (voiceState.status is VoiceSearchStatus.Listening) voiceState.rmsDb else 0f
        SearchListenMode.SONG -> when (val s = songState) {
            is SongRecognitionState.Listening -> s.amplitude
            is SongRecognitionState.Matching -> 0.42f
            else -> 0f
        }
    }

    // Trigger damped micro-shake when entering error/no-match/permission-needed.
    var prevErrorFlag by remember { mutableStateOf(false) }
    LaunchedEffect(isErrorState, mode) {
        if (isErrorState && !prevErrorFlag) {
            animState.errorShakeElapsedMs = 0f
        }
        prevErrorFlag = isErrorState
    }

    // Smoothly morph aura palette across Voice, Song, Matched, and Error states.
    val primaryTargetColor = when {
        visualPhase == WaveformVisualPhase.MATCHED -> matchedAuraColor ?: MatchedFallbackSapphire
        visualPhase == WaveformVisualPhase.ERROR -> ErrorAuraSlate
        mode == SearchListenMode.SONG -> SongAuraPrimary
        else -> VoiceAuraPrimary
    }
    val secondaryTargetColor = when {
        visualPhase == WaveformVisualPhase.MATCHED -> (matchedAuraColor ?: MatchedFallbackSapphire).copy(alpha = 0.85f)
        visualPhase == WaveformVisualPhase.ERROR -> ErrorAuraSlate
        mode == SearchListenMode.SONG -> SongAuraSecondary
        else -> VoiceAuraSecondary
    }
    val coreTargetColor = when {
        visualPhase == WaveformVisualPhase.MATCHED -> Color.White.copy(alpha = 0.72f)
        visualPhase == WaveformVisualPhase.ERROR -> ErrorAuraSlate
        mode == SearchListenMode.SONG -> SongAuraCore
        else -> VoiceAuraCore
    }

    val animatedPrimaryAura by animateColorAsState(
        targetValue = primaryTargetColor,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "AuraPrimaryColor",
    )
    val animatedSecondaryAura by animateColorAsState(
        targetValue = secondaryTargetColor,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "AuraSecondaryColor",
    )
    val animatedCoreAura by animateColorAsState(
        targetValue = coreTargetColor,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "AuraCoreColor",
    )

    val latestPhase by rememberUpdatedState(visualPhase)
    val latestAmplitude by rememberUpdatedState(liveAmplitude)

    // Single 120fps frame clock driving aura drift, ring-buffer ripples, morph sweeps, shakes, and match ripples.
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) {
                    1f / 60f
                } else {
                    ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                }
                lastNanos = frameNanos
                val dtMs = dt * 1000f

                animState.phaseSec += dt
                animState.entranceElapsedMs = (animState.entranceElapsedMs + dtMs).coerceAtMost(900f)

                if (animState.morphElapsedMs >= 0f) {
                    animState.morphElapsedMs += dtMs
                    if (animState.morphElapsedMs > AcousticWaveformMath.MORPH_DURATION_MS + 60f) {
                        animState.morphElapsedMs = -1f
                    }
                }
                if (animState.confirmElapsedMs >= 0f) {
                    animState.confirmElapsedMs += dtMs
                }
                if (animState.matchRippleElapsedMs >= 0f) {
                    animState.matchRippleElapsedMs += dtMs
                    if (animState.matchRippleElapsedMs > AcousticWaveformMath.MATCH_RIPPLE_DURATION_MS) {
                        animState.matchRippleElapsedMs = -1f
                    }
                }
                if (animState.errorShakeElapsedMs >= 0f) {
                    animState.errorShakeElapsedMs += dtMs
                    if (animState.errorShakeElapsedMs > AcousticWaveformMath.ERROR_SHAKE_DURATION_MS) {
                        animState.errorShakeElapsedMs = -1f
                    }
                }

                val currentPhase = latestPhase
                val targetAmp = when (currentPhase) {
                    WaveformVisualPhase.LISTENING -> latestAmplitude.coerceIn(0f, 1f)
                    WaveformVisualPhase.PROCESSING -> 0.44f
                    else -> 0f
                }
                val attackRate = if (targetAmp > animState.smoothedEnergy) 12f else 5.2f
                animState.smoothedEnergy += (targetAmp - animState.smoothedEnergy) * (attackRate * dt).coerceIn(0f, 1f)

                // Feed amplitude ring buffer (~60Hz spatial shift) so mic energy ripples outward from center bar.
                animState.ringBufferAccumulator += dtMs
                if (animState.ringBufferAccumulator >= 16f) {
                    animState.ringBufferAccumulator %= 16f
                    for (i in animState.ampRing.lastIndex downTo 1) {
                        animState.ampRing[i] = animState.ampRing[i - 1]
                    }
                    animState.ampRing[0] = animState.smoothedEnergy
                }

                // Update per-bar normalized heights (0..1) smoothly with fast attack / velvety release.
                val t = animState.phaseSec
                for (i in 0 until AcousticWaveformMath.BAR_COUNT) {
                    val dist = abs(i - AcousticWaveformMath.CENTER_INDEX)
                    val envelope = AcousticWaveformMath.BASE_ENVELOPE[i]
                    val targetHeight = when (currentPhase) {
                        WaveformVisualPhase.LISTENING -> {
                            val ringSample = animState.ampRing[(dist * 2).coerceAtMost(animState.ampRing.lastIndex)]
                            val ripple = (sin(t * 3.8f - dist * 0.9f) + 1f) * 0.5f
                            val voiceDrive = 0.14f + (ringSample * 0.86f) * (0.64f + 0.36f * ripple)
                            (voiceDrive * (0.35f + 0.65f * envelope)).coerceIn(0.10f, 1f)
                        }
                        WaveformVisualPhase.PROCESSING -> {
                            val ribbon = (sin(t * 6.2f - i * 0.78f) + 1f) * 0.5f
                            (0.20f + ribbon * 0.62f * (0.45f + 0.55f * envelope)).coerceIn(0.16f, 0.92f)
                        }
                        WaveformVisualPhase.MATCHED -> {
                            val settle = (sin(t * 2.2f + i * 0.55f) + 1f) * 0.5f
                            (0.18f + settle * 0.14f) * (0.45f + 0.55f * envelope)
                        }
                        WaveformVisualPhase.ERROR -> {
                            0.14f * (0.60f + 0.40f * envelope)
                        }
                        WaveformVisualPhase.CONFIRMING -> {
                            val p = if (animState.confirmElapsedMs >= 0f) {
                                (animState.confirmElapsedMs / AcousticWaveformMath.CONFIRM_DURATION_MS).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            if (i == AcousticWaveformMath.CENTER_INDEX) 0.56f * (1f - p * 0.65f) else 0.14f * (1f - p)
                        }
                        WaveformVisualPhase.IDLE -> {
                            val idleWave = (sin(t * 2.1f - i * 0.62f) + 1f) * 0.5f
                            (0.12f + idleWave * 0.16f) * (0.42f + 0.58f * envelope)
                        }
                    }

                    val morphFactor = AcousticWaveformMath.morphSweepFactor(animState.morphElapsedMs, i)
                    val modulated = (targetHeight * morphFactor).coerceIn(0.08f, 1f)
                    val prev = animState.barHeights[i]
                    val springRate = if (modulated > prev) 15f else 6.8f
                    animState.barHeights[i] = prev + (modulated - prev) * (springRate * dt).coerceIn(0f, 1f)
                }

                animState.frameTick.longValue = frameNanos
            }
        }
    }

    val scrimInteractionSource = remember { MutableInteractionSource() }
    val waveTapInteractionSource = remember { MutableInteractionSource() }
    val isWavePressed by waveTapInteractionSource.collectIsPressedAsState()
    val wavePressScale by animateFloatAsState(
        targetValue = if (isWavePressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "WaveformPressScale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimBaseColor.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = scrimInteractionSource,
                indication = null,
                onClick = { closeModal() },
            ),
    ) {
        // Subtle radial glow vignette on API < 31 where hardware backdrop blur is unavailable.
        if (!supportsHardwareBlur) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                animatedPrimaryAura.copy(alpha = 0.16f * controlsAlpha),
                                Color.Transparent,
                            ),
                            radius = 780f,
                        ),
                    ),
            )
        }

        // Top-right frosted Close ("X") pill.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 14.dp, end = 20.dp)
                .size(36.dp)
                .graphicsLayer { alpha = controlsAlpha }
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                .clickable { closeModal() },
        ) {
            Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = stringResource(R.string.close),
                tint = SearchTokens.PrimaryText,
                modifier = Modifier.size(17.dp),
            )
        }

        // Main vertical composition: focal waveform positioned slightly above center (~44-46%),
        // followed cleanly by status text, optional match card/action, and bottom thumb-zone switcher.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.weight(0.76f))

            // Luminous Floating 7-Bar Waveform + Multi-Layered Ambient Aura Bloom.
            // Canvas does not clip by default, so the radial aura breathes freely beyond 220.dp
            // while keeping generous vertical room for the Match Card + bottom switcher on all phones.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(220.dp)
                    .graphicsLayer {
                        scaleX = auraEntranceScale
                        scaleY = auraEntranceScale
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Reading frameTick exclusively inside draw scope guarantees 120fps with zero recompositions.
                    val tick = animState.frameTick.longValue
                    val t = animState.phaseSec + (tick and 0L)
                    val energy = animState.smoothedEnergy
                    val breath = (sin(t * 1.45f) + 1f) * 0.5f
                    val auraScale = AcousticWaveformMath.auraScaleForAmplitude(energy, breath)
                    val center = Offset(size.width / 2f, size.height / 2f)

                    val isError = visualPhase == WaveformVisualPhase.ERROR
                    val isProcessing = visualPhase == WaveformVisualPhase.PROCESSING
                    val isConfirming = visualPhase == WaveformVisualPhase.CONFIRMING

                    // Secondary lobe figure-eight drift in idle/listening, smooth orbit while fingerprinting.
                    val driftX = if (isProcessing) {
                        cos(t * 3.1f) * 34.dp.toPx()
                    } else {
                        sin(t * 0.85f) * 26.dp.toPx()
                    }
                    val driftY = if (isProcessing) {
                        sin(t * 3.1f) * 24.dp.toPx()
                    } else {
                        sin(t * 1.7f) * 14.dp.toPx()
                    }
                    val primaryDriftX = cos(t * 0.65f) * 9.dp.toPx()
                    val primaryDriftY = sin(t * 0.52f) * 7.dp.toPx()

                    val primaryRadius = 128.dp.toPx() * auraScale
                    val secondaryRadius = 86.dp.toPx() * (0.96f + energy * 0.24f)
                    val coreRadius = 68.dp.toPx() * (0.94f + energy * 0.28f)

                    val primaryAlpha = (if (isError) 0.30f else 0.55f + energy * 0.14f).coerceIn(0f, 0.72f)
                    val secondaryAlpha = (if (isError) 0.22f else 0.38f + energy * 0.16f).coerceIn(0f, 0.58f)
                    val coreAlpha = (if (isError) 0.16f else 0.40f + energy * 0.16f).coerceIn(0f, 0.60f)

                    // 1. Primary ambient radial glow lobe (smooth falloff to Transparent, zero hard edges).
                    val primaryCenter = Offset(center.x + primaryDriftX, center.y + primaryDriftY)
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to animatedPrimaryAura.copy(alpha = primaryAlpha),
                            0.42f to animatedPrimaryAura.copy(alpha = primaryAlpha * 0.46f),
                            0.74f to animatedPrimaryAura.copy(alpha = primaryAlpha * 0.12f),
                            1.0f to Color.Transparent,
                            center = primaryCenter,
                            radius = primaryRadius,
                        ),
                        radius = primaryRadius,
                        center = primaryCenter,
                    )

                    // 2. Secondary drifting harmonic lobe.
                    val secondaryCenter = Offset(center.x + driftX, center.y + driftY)
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to animatedSecondaryAura.copy(alpha = secondaryAlpha),
                            0.48f to animatedSecondaryAura.copy(alpha = secondaryAlpha * 0.42f),
                            1.0f to Color.Transparent,
                            center = secondaryCenter,
                            radius = secondaryRadius,
                        ),
                        radius = secondaryRadius,
                        center = secondaryCenter,
                    )

                    // 3. Soft inner core halo directly behind the white bars.
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to animatedCoreAura.copy(alpha = coreAlpha),
                            0.55f to animatedCoreAura.copy(alpha = coreAlpha * 0.28f),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = coreRadius,
                        ),
                        radius = coreRadius,
                        center = center,
                    )

                    // 4. Single luminous expanding white ripple on Song Match celebration.
                    val rippleP = AcousticWaveformMath.matchRippleProgress(animState.matchRippleElapsedMs)
                    if (rippleP >= 0f) {
                        val rippleRadius = (46.dp.toPx() * (0.6f + rippleP * 1.8f))
                        val rippleAlpha = (0.55f * (1f - rippleP)).coerceIn(0f, 0.55f)
                        drawCircle(
                            color = Color.White.copy(alpha = rippleAlpha),
                            radius = rippleRadius,
                            center = center,
                            style = Stroke(width = (2.2.dp.toPx() * (1f - rippleP * 0.55f)).coerceAtLeast(0.8.dp.toPx())),
                        )
                    }

                    // 5. Crisp 7-bar reactive white waveform (full pill caps + faint white bloom).
                    val barWidthPx = 6.5.dp.toPx()
                    val gapPx = 7.dp.toPx()
                    val totalBarsWidth = AcousticWaveformMath.BAR_COUNT * barWidthPx +
                        (AcousticWaveformMath.BAR_COUNT - 1) * gapPx
                    val startX = center.x - totalBarsWidth / 2f
                    val minBarHeight = 12.dp.toPx()
                    val maxBarHeight = 68.dp.toPx()
                    val shakePx = AcousticWaveformMath.errorShakeOffsetDp(animState.errorShakeElapsedMs).dp.toPx()

                    val confirmFade = if (isConfirming && animState.confirmElapsedMs >= 0f) {
                        (1f - animState.confirmElapsedMs / AcousticWaveformMath.CONFIRM_DURATION_MS).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    val baseBarAlpha = when {
                        isError -> 0.55f
                        isConfirming -> confirmFade
                        else -> 0.98f
                    }

                    for (i in 0 until AcousticWaveformMath.BAR_COUNT) {
                        val entrancePop = AcousticWaveformMath.barEntranceScale(animState.entranceElapsedMs, i)
                        val normalized = animState.barHeights[i].coerceIn(0f, 1f)
                        val rawHeight = (minBarHeight + (maxBarHeight - minBarHeight) * normalized) * entrancePop
                        val barHeight = rawHeight.coerceAtLeast(if (entrancePop <= 0.01f) 0f else 4.dp.toPx())
                        if (barHeight <= 0.5f) continue

                        val targetX = startX + i * (barWidthPx + gapPx) + shakePx
                        val x = if (isConfirming && animState.confirmElapsedMs >= 0f) {
                            val converge = (animState.confirmElapsedMs / AcousticWaveformMath.CONFIRM_DURATION_MS).coerceIn(0f, 1f)
                            targetX + (center.x - barWidthPx / 2f - targetX) * converge * 0.72f
                        } else {
                            targetX
                        }
                        val topY = center.y - barHeight / 2f

                        // Soft radiating white bloom behind each bar (+4.dp inflated at 0.18f alpha).
                        val bloomPad = 2.dp.toPx()
                        val bloomRadius = (barWidthPx + bloomPad * 2f) / 2f
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.18f * baseBarAlpha),
                            topLeft = Offset(x - bloomPad, topY - bloomPad),
                            size = Size(barWidthPx + bloomPad * 2f, barHeight + bloomPad * 2f),
                            cornerRadius = CornerRadius(bloomRadius, bloomRadius),
                        )

                        // Crisp white pill bar.
                        val pillRadius = barWidthPx / 2f
                        drawRoundRect(
                            color = Color.White.copy(alpha = baseBarAlpha),
                            topLeft = Offset(x, topY),
                            size = Size(barWidthPx, barHeight),
                            cornerRadius = CornerRadius(pillRadius, pillRadius),
                        )
                    }
                }

                // Interactive tap hitbox strictly on the floating waveform to toggle Pause / Retry.
                Box(
                    modifier = Modifier
                        .size(width = 148.dp, height = 116.dp)
                        .graphicsLayer {
                            scaleX = wavePressScale
                            scaleY = wavePressScale
                        }
                        .clickable(
                            interactionSource = waveTapInteractionSource,
                            indication = null,
                            onClick = {
                                performSearchLightTick(haptic)
                                when (mode) {
                                    SearchListenMode.VOICE -> {
                                        if (!hasMicPermission) {
                                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        } else if (voiceState.status is VoiceSearchStatus.Listening) {
                                            voiceController.stop()
                                        } else {
                                            submittedFinalQuery = false
                                            voiceController.start()
                                        }
                                    }
                                    SearchListenMode.SONG -> {
                                        val isActive = songState is SongRecognitionState.Listening ||
                                            songState is SongRecognitionState.Matching
                                        if (!hasMicPermission) {
                                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        } else if (isActive) {
                                            stopSongRecognition()
                                            songState = SongRecognitionState.Idle
                                        } else {
                                            startSongRecognition()
                                        }
                                    }
                                }
                            },
                        ),
                )
            }

            // Status / Live Transcript positioned ~38.dp below the waveform bars.
            Box(
                modifier = Modifier
                    .offset(y = (-24).dp)
                    .graphicsLayer {
                        translationY = controlsFloatOffset.toPx()
                        alpha = controlsAlpha
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 5 }) togetherWith
                            (fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(150, easing = FastOutSlowInEasing)) { -it / 5 })
                    },
                    label = "ListenStatusModeSwap",
                ) { currentMode ->
                    when (currentMode) {
                        SearchListenMode.VOICE -> VoiceStatusSection(
                            voiceState = voiceState,
                            hasMicPermission = hasMicPermission,
                        )
                        SearchListenMode.SONG -> SongStatusSection(
                            songState = songState,
                            hasMicPermission = hasMicPermission,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(0.94f))

            // Contextual inline action pills OR staggered Song Match Result Card.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = controlsFloatOffset.toPx()
                        alpha = controlsAlpha
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (mode) {
                    SearchListenMode.VOICE -> VoiceInlineActions(
                        voiceState = voiceState,
                        hasMicPermission = hasMicPermission,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRetry = {
                            performSearchLightTick(haptic)
                            submittedFinalQuery = false
                            voiceController.start()
                        },
                        onSystemFallback = {
                            stopSongRecognition()
                            voiceController.destroy()
                            onDismiss()
                            onSystemVoiceFallback()
                        },
                    )

                    SearchListenMode.SONG -> SongInlineSection(
                        songState = songState,
                        hasMicPermission = hasMicPermission,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRetry = {
                            performSearchLightTick(haptic)
                            startSongRecognition()
                        },
                        onSearchAndPlay = { match ->
                            performSearchLightTick(haptic)
                            stopSongRecognition()
                            voiceController.destroy()
                            onSongMatchSelected(match)
                        },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Sleek Floating [ Voice | Song ] Switcher Pill in comfortable lower thumb zone.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .graphicsLayer {
                        translationY = controlsFloatOffset.toPx()
                        alpha = controlsAlpha
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                FloatingModeSwitcherPill(
                    selectedMode = mode,
                    onSelectMode = { next ->
                        if (next != mode) {
                            performSearchLightTick(haptic)
                            submittedFinalQuery = false
                            animState.morphElapsedMs = 0f
                            mode = next
                        }
                    },
                )

                // Compact Voice Locale Pill directly below switcher (ONLY in Voice mode).
                AnimatedVisibility(
                    visible = mode == SearchListenMode.VOICE,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(150)) + shrinkVertically(tween(190, easing = FastOutSlowInEasing)),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(12.dp))
                        CompactVoiceLocalePill(
                            selectedLocale = voiceState.locale,
                            onSelectLocale = { locale ->
                                performSearchLightTick(haptic)
                                submittedFinalQuery = false
                                voiceController.setLocale(locale)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(44.dp))
        }
    }
}

@Composable
private fun VoiceStatusSection(
    voiceState: VoiceSearchState,
    hasMicPermission: Boolean,
) {
    val liveText = voiceState.finalText.ifBlank { voiceState.partialText }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    ) {
        when {
            !hasMicPermission || voiceState.status is VoiceSearchStatus.PermissionNeeded -> {
                Text(
                    text = "Allow microphone access",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Enable mic to search with your voice",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }

            voiceState.status is VoiceSearchStatus.Error -> {
                Text(
                    text = voiceState.status.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tap the waveform or retry below",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }

            liveText.isNotBlank() -> {
                AnimatedContent(
                    targetState = liveText,
                    transitionSpec = {
                        (fadeIn(tween(150)) +
                            slideInVertically(tween(170, easing = FastOutSlowInEasing)) { it / 3 } +
                            scaleIn(initialScale = 0.94f, animationSpec = tween(170))) togetherWith
                            fadeOut(tween(100))
                    },
                    label = "LiveVoiceTranscript",
                ) { text ->
                    Text(
                        text = text,
                        color = Color.White,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        lineHeight = 29.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            else -> {
                Text(
                    text = if (voiceState.status is VoiceSearchStatus.Processing) "Searching..." else "Listening...",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Try saying a song or artist",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun SongStatusSection(
    songState: SongRecognitionState,
    hasMicPermission: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    ) {
        when {
            !hasMicPermission -> {
                Text(
                    text = "Allow microphone access",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Enable mic to identify songs playing nearby",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }

            songState is SongRecognitionState.Listening -> {
                Text(
                    text = "Play, sing or hum a song...",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = VoiceRmsNormalizer.formatElapsedTimer(songState.elapsedSec),
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            songState is SongRecognitionState.Matching -> {
                Text(
                    text = "Finding your song...",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = VoiceRmsNormalizer.formatElapsedTimer(songState.elapsedSec),
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            songState is SongRecognitionState.Matched -> {
                Text(
                    text = "Match found",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                )
            }

            songState is SongRecognitionState.NoMatch -> {
                Text(
                    text = songState.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }

            songState is SongRecognitionState.NeedsConfiguration -> {
                Text(
                    text = songState.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }

            songState is SongRecognitionState.Error -> {
                Text(
                    text = songState.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }

            else -> {
                Text(
                    text = "Play, sing or hum a song...",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tap the waveform to listen again",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun FloatingModeSwitcherPill(
    selectedMode: SearchListenMode,
    onSelectMode: (SearchListenMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillWidth = 210.dp
    val innerPadding = 4.dp
    val segmentWidth = (pillWidth - innerPadding * 2) / 2
    val targetFraction = if (selectedMode == SearchListenMode.VOICE) 0f else 1f
    val indicatorFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "FloatingModeIndicatorFraction",
    )

    Box(
        modifier = modifier
            .width(pillWidth)
            .height(46.dp)
            .clip(CircleShape)
            .background(SwitcherSurface)
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .padding(innerPadding),
    ) {
        // Sliding Warm Ivory capsule with subtle velocity-like horizontal stretch mid-glide.
        Box(
            modifier = Modifier
                .width(segmentWidth)
                .fillMaxSize()
                .graphicsLayer {
                    val maxTravelPx = segmentWidth.toPx()
                    val distFromEdge = (0.5f - abs(indicatorFraction - 0.5f)).coerceIn(0f, 0.5f)
                    val stretch = 1f + distFromEdge * 0.22f
                    translationX = indicatorFraction * maxTravelPx
                    scaleX = stretch
                }
                .clip(CircleShape)
                .background(SearchTokens.WarmIvory),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            FloatingModeSegment(
                label = "Voice",
                iconRes = R.drawable.mic,
                selected = selectedMode == SearchListenMode.VOICE,
                onClick = { onSelectMode(SearchListenMode.VOICE) },
                modifier = Modifier.weight(1f),
            )
            FloatingModeSegment(
                label = "Song",
                iconRes = R.drawable.graphic_eq,
                selected = selectedMode == SearchListenMode.SONG,
                onClick = { onSelectMode(SearchListenMode.SONG) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun FloatingModeSegment(
    label: String,
    iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint by animateColorAsState(
        targetValue = if (selected) SearchTokens.DeepInk else Color.White.copy(alpha = 0.68f),
        animationSpec = tween(180),
        label = "FloatingModeSegmentTint",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompactVoiceLocalePill(
    selectedLocale: VoiceSearchLocale,
    onSelectLocale: (VoiceSearchLocale) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(LocaleSurface)
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .padding(horizontal = 3.dp),
    ) {
        VoiceSearchLocale.entries.forEach { locale ->
            val selected = selectedLocale == locale
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(24.dp)
                    .clip(CircleShape)
                    .background(if (selected) SearchTokens.WarmIvory else Color.Transparent)
                    .clickable { onSelectLocale(locale) }
                    .padding(horizontal = 11.dp),
            ) {
                Text(
                    text = locale.shortLabel,
                    color = if (selected) SearchTokens.DeepInk else Color.White.copy(alpha = 0.62f),
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = 0.25.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun VoiceInlineActions(
    voiceState: VoiceSearchState,
    hasMicPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRetry: () -> Unit,
    onSystemFallback: () -> Unit,
) {
    AnimatedVisibility(
        visible = !hasMicPermission ||
            voiceState.status is VoiceSearchStatus.PermissionNeeded ||
            voiceState.status is VoiceSearchStatus.Error,
        enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 4 },
        exit = fadeOut(tween(150)),
    ) {
        when {
            !hasMicPermission || voiceState.status is VoiceSearchStatus.PermissionNeeded -> {
                WarmIvoryModalPill(
                    text = "Allow mic",
                    onClick = onRequestPermission,
                )
            }

            voiceState.status is VoiceSearchStatus.Error -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WarmIvoryModalPill(
                        text = "Try again",
                        onClick = onRetry,
                    )
                    if (voiceState.status.canUseSystemFallback) {
                        GhostModalPill(
                            text = "System voice",
                            onClick = onSystemFallback,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SongInlineSection(
    songState: SongRecognitionState,
    hasMicPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRetry: () -> Unit,
    onSearchAndPlay: (SongMatchResult) -> Unit,
) {
    when {
        !hasMicPermission -> {
            WarmIvoryModalPill(
                text = "Allow mic",
                onClick = onRequestPermission,
            )
        }

        songState is SongRecognitionState.Matched -> {
            SongMatchResultCard(
                match = songState.result,
                onSearchAndPlay = { onSearchAndPlay(songState.result) },
                onListenAgain = onRetry,
            )
        }

        songState is SongRecognitionState.NoMatch ||
            songState is SongRecognitionState.Error ||
            songState is SongRecognitionState.NeedsConfiguration ||
            songState is SongRecognitionState.Idle -> {
            WarmIvoryModalPill(
                text = "Try again",
                onClick = onRetry,
            )
        }
    }
}

@Composable
private fun SongMatchResultCard(
    match: SongMatchResult,
    onSearchAndPlay: () -> Unit,
    onListenAgain: () -> Unit,
) {
    val coverModel = rememberSearchHdArtworkModel(
        url = match.artworkUrl,
        sizeDp = 72.dp,
        targetPx = 544,
        cacheKeyPrefix = "song_match",
    )
    val cardOffsetY = remember(match) { Animatable(36f) }
    val cardAlpha = remember(match) { Animatable(0f) }
    val coverScale = remember(match) { Animatable(0.76f) }
    val infoAlpha = remember(match) { Animatable(0f) }
    val ctaOffset = remember(match) { Animatable(12f) }
    val ctaAlpha = remember(match) { Animatable(0f) }

    LaunchedEffect(match) {
        launch { cardOffsetY.animateTo(0f, spring(dampingRatio = 0.74f, stiffness = 320f)) }
        launch { cardAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
        launch { coverScale.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 380f)) }
        launch {
            delay(70)
            infoAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        }
        launch {
            delay(130)
            launch { ctaOffset.animateTo(0f, spring(dampingRatio = 0.76f, stiffness = 360f)) }
            launch { ctaAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
        }
    }

    val cardShape = RoundedCornerShape(24.dp)
    val coverShape = RoundedCornerShape(14.dp)
    val subtitle = remember(match.artist, match.album) {
        listOfNotNull(match.artist.takeIf { it.isNotBlank() }, match.album?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
    }

    Column(
        modifier = Modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .graphicsLayer {
                translationY = cardOffsetY.value.dp.toPx()
                alpha = cardAlpha.value
            }
            .clip(cardShape)
            .background(Color(0xFF0E1016).copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), cardShape)
            .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .graphicsLayer {
                        scaleX = coverScale.value
                        scaleY = coverScale.value
                    }
                    .clip(coverShape)
                    .background(Color(0xFF181C24))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), coverShape),
            ) {
                if (coverModel != null) {
                    AsyncImage(
                        model = coverModel,
                        contentDescription = match.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.music_note),
                        contentDescription = null,
                        tint = SearchTokens.MutedText,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = infoAlpha.value },
            ) {
                Text(
                    text = match.title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.25).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = ctaOffset.value.dp.toPx()
                    alpha = ctaAlpha.value
                },
        ) {
            WarmIvoryModalPill(
                text = "Search & Play",
                onClick = onSearchAndPlay,
                modifier = Modifier.weight(1f),
            )
            GhostModalPill(
                text = "Listen again",
                onClick = onListenAgain,
            )
        }
    }
}

@Composable
private fun WarmIvoryModalPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(SearchTokens.WarmIvory)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
    ) {
        Text(
            text = text,
            color = SearchTokens.DeepInk,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun GhostModalPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Text(
            text = text,
            color = SearchTokens.PrimaryText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
