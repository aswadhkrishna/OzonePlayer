/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.search

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class SearchListenMode {
    VOICE,
    SONG,
}

private val AcousticMist = Color(0xFF7CC4D8)
private val ModalBackdrop = Color(0xFF050608).copy(alpha = 0.90f)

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
        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(180, easing = FastOutSlowInEasing)),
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

    fun stopSongRecognition() {
        songJob?.cancel()
        songJob = null
    }

    fun startSongRecognition() {
        stopSongRecognition()
        songState = SongRecognitionState.Listening(amplitude = 0.08f, elapsedSec = 0)
        songJob = scope.launch {
            songEngine.recognizeFromMicrophone().collect { state ->
                songState = state
                if (state is SongRecognitionState.Matched) {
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

    // Start listening when opening or switching modes cleanly.
    LaunchedEffect(mode, hasMicPermission) {
        if (hasMicPermission) {
            activateMode(mode)
        } else {
            voiceController.markPermissionNeeded()
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Auto-submit final voice result after a crisp 220ms confirm tick.
    LaunchedEffect(voiceState.finalText, mode) {
        if (mode == SearchListenMode.VOICE && voiceState.finalText.isNotBlank() && !submittedFinalQuery) {
            submittedFinalQuery = true
            performSearchLightTick(haptic)
            delay(220)
            onVoiceQueryConfirmed(voiceState.finalText)
        }
    }

    // Always release microphone immediately on close/dispose.
    DisposableEffect(Unit) {
        onDispose {
            stopSongRecognition()
            voiceController.destroy()
        }
    }

    val radialVignette = remember(mode) {
        val coreGlow = if (mode == SearchListenMode.SONG) {
            AcousticMist.copy(alpha = 0.14f)
        } else {
            SearchTokens.WarmIvory.copy(alpha = 0.08f)
        }
        Brush.radialGradient(
            colors = listOf(coreGlow, Color.Transparent),
            radius = 680f,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ModalBackdrop)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        // Subtle radial ambient glow behind acoustic core.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(radialVignette),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            // Top bar: Close button + centered dual-mode pill.
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(SearchTokens.SearchSurface)
                        .border(1.dp, SearchTokens.HairlineRim, CircleShape)
                        .clickable {
                            performSearchLightTick(haptic)
                            stopSongRecognition()
                            voiceController.destroy()
                            onDismiss()
                        },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = stringResource(R.string.close),
                        tint = SearchTokens.PrimaryText,
                        modifier = Modifier.size(18.dp),
                    )
                }

                DualModeSwitcherPill(
                    selectedMode = mode,
                    onSelectMode = { next ->
                        if (next != mode) {
                            performSearchLightTick(haptic)
                            submittedFinalQuery = false
                            mode = next
                        }
                    },
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            Spacer(Modifier.height(48.dp))

            // Live Transcript / Status Header.
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 6 }) togetherWith
                        (fadeOut(tween(150)) + slideOutVertically { -it / 6 })
                },
                label = "ListenStatusHeaderMorph",
            ) { currentMode ->
                when (currentMode) {
                    SearchListenMode.VOICE -> VoiceStatusHeader(
                        voiceState = voiceState,
                        hasMicPermission = hasMicPermission,
                    )
                    SearchListenMode.SONG -> SongStatusHeader(
                        songState = songState,
                        hasMicPermission = hasMicPermission,
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // Centerpiece Reactive Acoustic Core.
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    (fadeIn(tween(260)) + scaleIn(initialScale = 0.88f)) togetherWith
                        (fadeOut(tween(180)) + scaleOut(targetScale = 0.88f))
                },
                label = "ListenAcousticCoreMorph",
            ) { currentMode ->
                when (currentMode) {
                    SearchListenMode.VOICE -> {
                        val isListening = voiceState.status is VoiceSearchStatus.Listening
                        HarmonicMicCore(
                            amplitude = voiceState.rmsDb,
                            isActive = isListening,
                            onTap = {
                                performSearchLightTick(haptic)
                                if (!hasMicPermission) {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else if (isListening) {
                                    voiceController.stop()
                                } else {
                                    submittedFinalQuery = false
                                    voiceController.start()
                                }
                            },
                        )
                    }
                    SearchListenMode.SONG -> {
                        val amplitude = when (val s = songState) {
                            is SongRecognitionState.Listening -> s.amplitude
                            is SongRecognitionState.Matching -> 0.36f
                            else -> 0f
                        }
                        val isActive = songState is SongRecognitionState.Listening || songState is SongRecognitionState.Matching
                        SonarRadarCore(
                            amplitude = amplitude,
                            isActive = isActive,
                            onTap = {
                                performSearchLightTick(haptic)
                                if (!hasMicPermission) {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else if (isActive) {
                                    stopSongRecognition()
                                    songState = SongRecognitionState.Idle
                                } else {
                                    startSongRecognition()
                                }
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            // Bottom contextual controls or Matched Song Result Card.
            when (mode) {
                SearchListenMode.VOICE -> {
                    VoiceBottomSection(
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
                        onLocaleSelect = { locale ->
                            performSearchLightTick(haptic)
                            submittedFinalQuery = false
                            voiceController.setLocale(locale)
                        },
                    )
                }

                SearchListenMode.SONG -> {
                    SongBottomSection(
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

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DualModeSwitcherPill(
    selectedMode: SearchListenMode,
    onSelectMode: (SearchListenMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillWidth = 176.dp
    val innerPadding = 3.dp
    val segmentWidth = (pillWidth - innerPadding * 2) / 2
    val targetOffset = if (selectedMode == SearchListenMode.VOICE) 0.dp else segmentWidth
    val indicatorOffset by animateDpAsState(
        targetValue = targetOffset,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "DualModeIndicatorOffset",
    )

    val outerShape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .width(pillWidth)
            .height(38.dp)
            .clip(outerShape)
            .background(SearchTokens.SearchSurface)
            .border(1.dp, SearchTokens.HairlineRim, outerShape)
            .padding(innerPadding),
    ) {
        // Sliding Warm Ivory active capsule.
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxSize()
                .clip(outerShape)
                .background(SearchTokens.WarmIvory),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            ModeSegment(
                label = "Voice",
                iconRes = R.drawable.mic,
                selected = selectedMode == SearchListenMode.VOICE,
                onClick = { onSelectMode(SearchListenMode.VOICE) },
                modifier = Modifier.weight(1f),
            )
            ModeSegment(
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
private fun ModeSegment(
    label: String,
    iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint by animateColorAsState(
        targetValue = if (selected) SearchTokens.DeepInk else SearchTokens.MutedText,
        animationSpec = tween(160),
        label = "ModeSegmentTint",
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
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun VoiceStatusHeader(
    voiceState: VoiceSearchState,
    hasMicPermission: Boolean,
) {
    val liveText = voiceState.finalText.ifBlank { voiceState.partialText }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp),
    ) {
        when {
            !hasMicPermission || voiceState.status is VoiceSearchStatus.PermissionNeeded -> {
                Text(
                    text = "Allow microphone access",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Enable mic permission to search with your voice",
                    color = SearchTokens.MutedText,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }

            voiceState.status is VoiceSearchStatus.Error -> {
                Text(
                    text = voiceState.status.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tap the mic or try again below",
                    color = SearchTokens.MutedText.copy(alpha = 0.78f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }

            liveText.isNotBlank() -> {
                Text(
                    text = if (voiceState.status is VoiceSearchStatus.Processing) "Searching..." else "Listening...",
                    color = SearchTokens.MutedText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(10.dp))
                AnimatedContent(
                    targetState = liveText,
                    transitionSpec = {
                        fadeIn(tween(140)) togetherWith fadeOut(tween(100))
                    },
                    label = "LiveVoiceTranscript",
                ) { text ->
                    Text(
                        text = text,
                        color = SearchTokens.PrimaryText,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp,
                        lineHeight = 30.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            else -> {
                Text(
                    text = if (voiceState.status is VoiceSearchStatus.Processing) "Processing..." else "Listening...",
                    color = SearchTokens.MutedText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Try 'Rifle Club' or an artist name",
                    color = SearchTokens.MutedText.copy(alpha = 0.70f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun SongStatusHeader(
    songState: SongRecognitionState,
    hasMicPermission: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp),
    ) {
        when {
            !hasMicPermission -> {
                Text(
                    text = "Allow microphone access",
                    color = SearchTokens.PrimaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Enable mic permission to identify songs playing nearby",
                    color = SearchTokens.MutedText,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }

            songState is SongRecognitionState.Listening -> {
                Text(
                    text = "Listening for a song...",
                    color = SearchTokens.PrimaryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = VoiceRmsNormalizer.formatElapsedTimer(songState.elapsedSec),
                    color = AcousticMist.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            songState is SongRecognitionState.Matching -> {
                Text(
                    text = "Matching audio print...",
                    color = SearchTokens.PrimaryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = VoiceRmsNormalizer.formatElapsedTimer(songState.elapsedSec),
                    color = AcousticMist.copy(alpha = 0.90f),
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            songState is SongRecognitionState.Matched -> {
                Text(
                    text = "Match found",
                    color = AcousticMist.copy(alpha = 0.92f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                )
            }

            songState is SongRecognitionState.NoMatch -> {
                Text(
                    text = songState.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }

            songState is SongRecognitionState.NeedsConfiguration -> {
                Text(
                    text = songState.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }

            songState is SongRecognitionState.Error -> {
                Text(
                    text = songState.message,
                    color = SearchTokens.PrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }

            else -> {
                Text(
                    text = "Tap the wave to identify a song",
                    color = SearchTokens.MutedText,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun HarmonicMicCore(
    amplitude: Float,
    isActive: Boolean,
    onTap: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "MicCorePressScale",
    )
    val smoothedAmp by animateFloatAsState(
        targetValue = if (isActive) amplitude.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 340f),
        label = "MicCoreAmplitude",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "MicIdleBreath")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "MicBreathPhase",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(220.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onTap,
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = 46.dp.toPx()

            // 3 ultra-thin concentric Warm Ivory acoustic rings driven by volume velocity.
            for (ring in 1..3) {
                val breath = if (isActive) (sin(phase - ring * 0.9f) + 1f) * 0.5f else 0.15f
                val expansion = (14.dp.toPx() * ring) + (smoothedAmp * 18.dp.toPx() * ring * 0.65f) + (breath * 6.dp.toPx())
                val alpha = if (isActive) {
                    (0.32f - ring * 0.08f + smoothedAmp * 0.18f).coerceIn(0.05f, 0.52f)
                } else {
                    0.07f
                }
                drawCircle(
                    color = SearchTokens.WarmIvory.copy(alpha = alpha),
                    radius = baseRadius + expansion,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }

        // Center 92.dp crisp circle with 5-bar symmetrical kinetic waveform.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            SearchTokens.WarmIvory.copy(alpha = if (isActive) 0.14f else 0.05f),
                            SearchTokens.SearchSurface,
                        ),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
        ) {
            Canvas(modifier = Modifier.size(46.dp)) {
                val barCount = 5
                val barWidth = 3.5.dp.toPx()
                val gap = (size.width - barCount * barWidth) / (barCount - 1)
                val centerY = size.height / 2f
                val weights = floatArrayOf(0.42f, 0.78f, 1.0f, 0.78f, 0.42f)

                for (i in 0 until barCount) {
                    val wave = (sin(phase * 2.2f + i * 0.85f) + 1f) * 0.5f
                    val energy = if (isActive) {
                        (0.22f + smoothedAmp * 0.78f * (0.55f + 0.45f * wave)) * weights[i]
                    } else {
                        (0.14f + wave * 0.10f) * weights[i]
                    }
                    val barHeight = (size.height * energy).coerceIn(6.dp.toPx(), size.height * 0.88f)
                    val x = i * (barWidth + gap)
                    drawRoundRect(
                        color = SearchTokens.WarmIvory.copy(alpha = if (isActive) 0.96f else 0.55f),
                        topLeft = Offset(x, centerY - barHeight / 2f),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SonarRadarCore(
    amplitude: Float,
    isActive: Boolean,
    onTap: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "SonarCorePressScale",
    )
    val smoothedAmp by animateFloatAsState(
        targetValue = if (isActive) amplitude.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
        label = "SonarCoreAmplitude",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "SonarSweepTransition")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "SonarSweepAngle",
    )
    val echoProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "SonarEchoProgress",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(228.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onTap,
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = 46.dp.toPx()
            val maxRadius = size.minDimension / 2f - 4.dp.toPx()

            // Restrained acoustic mist backing glow.
            drawCircle(
                color = AcousticMist.copy(alpha = if (isActive) 0.10f + smoothedAmp * 0.08f else 0.04f),
                radius = baseRadius + 46.dp.toPx(),
                center = center,
            )

            // 3 staggered outward sonar echo rings.
            for (i in 0..2) {
                val p = (echoProgress + i / 3f) % 1f
                val r = baseRadius + p * (maxRadius - baseRadius)
                val alpha = if (isActive) (1f - p) * (0.28f + smoothedAmp * 0.16f) else 0.06f
                drawCircle(
                    color = AcousticMist.copy(alpha = alpha.coerceIn(0f, 0.45f)),
                    radius = r,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            // Rotating 110-degree radar sweep arc.
            if (isActive) {
                val sweepRadius = baseRadius + 24.dp.toPx()
                drawArc(
                    color = AcousticMist.copy(alpha = 0.55f),
                    startAngle = sweepAngle,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - sweepRadius, center.y - sweepRadius),
                    size = Size(sweepRadius * 2f, sweepRadius * 2f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // 24 fine radial equalizer tick marks pulsing with live mic energy.
            val tickCount = 24
            val tickStart = baseRadius + 10.dp.toPx()
            for (i in 0 until tickCount) {
                val angleRad = (i * (360.0 / tickCount)) * (PI / 180.0)
                val cosA = cos(angleRad).toFloat()
                val sinA = sin(angleRad).toFloat()
                val harmonic = (sin(angleRad * 3.0 + sweepAngle * PI / 180.0).toFloat() + 1f) * 0.5f
                val len = if (isActive) {
                    (3.dp.toPx() + smoothedAmp * 11.dp.toPx() * (0.4f + 0.6f * harmonic))
                } else {
                    2.5.dp.toPx()
                }
                val start = Offset(center.x + cosA * tickStart, center.y + sinA * tickStart)
                val end = Offset(center.x + cosA * (tickStart + len), center.y + sinA * (tickStart + len))
                drawLine(
                    color = AcousticMist.copy(alpha = if (isActive) 0.45f + smoothedAmp * 0.35f else 0.16f),
                    start = start,
                    end = end,
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        // Center 92.dp frosted disc with clean geometric dual-wave icon (never Shazam logo).
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            AcousticMist.copy(alpha = if (isActive) 0.18f else 0.06f),
                            SearchTokens.SearchSurface,
                        ),
                    ),
                )
                .border(1.dp, AcousticMist.copy(alpha = if (isActive) 0.42f else 0.18f), CircleShape),
        ) {
            Icon(
                painter = painterResource(R.drawable.waves),
                contentDescription = null,
                tint = if (isActive) SearchTokens.WarmIvory else SearchTokens.MutedText,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

@Composable
private fun VoiceBottomSection(
    voiceState: VoiceSearchState,
    hasMicPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRetry: () -> Unit,
    onSystemFallback: () -> Unit,
    onLocaleSelect: (VoiceSearchLocale) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        when {
            !hasMicPermission || voiceState.status is VoiceSearchStatus.PermissionNeeded -> {
                WarmIvoryModalPill(
                    text = "Allow",
                    onClick = onRequestPermission,
                )
                Spacer(Modifier.height(14.dp))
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
                            text = "Use system voice",
                            onClick = onSystemFallback,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        // Frosted segmented locale chip: EN-IN · ML · EN-US.
        val chipShape = RoundedCornerShape(50)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .height(34.dp)
                .clip(chipShape)
                .background(SearchTokens.SearchSurface)
                .border(1.dp, SearchTokens.HairlineRim, chipShape)
                .padding(horizontal = 4.dp),
        ) {
            VoiceSearchLocale.entries.forEach { locale ->
                val selected = voiceState.locale == locale
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(26.dp)
                        .clip(chipShape)
                        .background(if (selected) SearchTokens.WarmIvory else Color.Transparent)
                        .clickable { onLocaleSelect(locale) }
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = locale.shortLabel,
                        color = if (selected) SearchTokens.DeepInk else SearchTokens.MutedText,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = 0.2.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SongBottomSection(
    songState: SongRecognitionState,
    hasMicPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRetry: () -> Unit,
    onSearchAndPlay: (SongMatchResult) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        when {
            !hasMicPermission -> {
                WarmIvoryModalPill(
                    text = "Allow",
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
                    text = "Listen again",
                    onClick = onRetry,
                )
            }

            else -> {
                Text(
                    text = "Play, hum, or hold near a speaker",
                    color = SearchTokens.MutedText,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )
            }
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
    val cardShape = RoundedCornerShape(22.dp)
    val coverShape = RoundedCornerShape(14.dp)
    val subtitle = remember(match.artist, match.album) {
        listOfNotNull(match.artist.takeIf { it.isNotBlank() }, match.album?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
    }

    Column(
        modifier = Modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .clip(cardShape)
            .background(SearchTokens.SearchSurface)
            .border(1.dp, SearchTokens.HairlineRim, cardShape)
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
                    .clip(coverShape)
                    .background(Color(0xFF181C24))
                    .border(1.dp, SearchTokens.SubtleRim, coverShape),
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

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = match.title,
                    color = SearchTokens.PrimaryText,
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
                        color = SearchTokens.MutedText,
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
            modifier = Modifier.fillMaxWidth(),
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
            .clip(RoundedCornerShape(50))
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
            .clip(RoundedCornerShape(50))
            .background(Color.Transparent)
            .border(1.dp, SearchTokens.HairlineRim, RoundedCornerShape(50))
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
