/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.pages

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.ui.screens.onboarding.components.CinematicAlbumWall
import moe.rukamori.archivetune.ui.screens.onboarding.components.CuratedWallArtworkProvider
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingMinimalTopBar
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPalette
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

private val EntranceEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val IconSquircleFill = Color(0xFF141110).copy(alpha = 0.88f)
private val IconSpecularRim = Brush.linearGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.30f),
        Color.White.copy(alpha = 0.06f),
        Color.White.copy(alpha = 0.16f),
    ),
)

@Composable
internal fun WelcomePage(
    uiState: OnboardingUiState,
    pageIndex: Int,
    onStartListening: () -> Unit = {},
    onSkipSetup: (() -> Unit)? = null,
) {
    // Frame 0: instant offline-ready 36-tile procedural cinema wall; swaps in official square albums in background
    var albumArtworkUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        val fetched = CuratedWallArtworkProvider.fetchCleanAlbumCovers()
        if (fetched.isNotEmpty()) {
            albumArtworkUrls = fetched
        }
    }

    // Staggered editorial entrance (0ms -> 640ms)
    val heroAlpha = remember { Animatable(0f) }
    val copyAlpha = remember { Animatable(0f) }
    val dockAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch {
            heroAlpha.animateTo(1f, tween(durationMillis = 480, easing = EntranceEasing))
        }
        launch {
            delay(180L)
            copyAlpha.animateTo(1f, tween(durationMillis = 420, easing = EntranceEasing))
        }
        launch {
            delay(280L)
            dockAlpha.animateTo(1f, tween(durationMillis = 400, easing = EntranceEasing))
        }
    }

    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 14.dp.toPx() }
    var isAdvancing by remember { mutableStateOf(false) }
    val exitBloom = remember { Animatable(0f) }

    // Restore crisp idle state if the user navigates back from Step 2
    LaunchedEffect(uiState.currentPage, pageIndex) {
        if (uiState.currentPage == pageIndex) {
            isAdvancing = false
            exitBloom.snapTo(0f)
        }
    }

    fun handlePrimaryAction() {
        if (isAdvancing) return
        isAdvancing = true
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            exitBloom.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
            onStartListening()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OnboardingPalette.CanvasObsidian)
            .graphicsLayer {
                val p = exitBloom.value
                val s = 1f + 0.03f * p
                scaleX = s
                scaleY = s
                alpha = 1f - 0.35f * p
            },
    ) {
        // Full-bleed 5-row alternating infinite scrolling album wall
        CinematicAlbumWall(
            artworkUrls = albumArtworkUrls,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OnboardingMinimalTopBar(
                currentStep = pageIndex + 1,
                totalSteps = uiState.pages.size,
            )

            // Centered OzonePlayer App Icon Hero + Brand Identity
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = heroAlpha.value
                        val s = 0.94f + 0.06f * heroAlpha.value
                        scaleX = s
                        scaleY = s
                    },
                contentAlignment = Alignment.Center,
            ) {
                OzoneIconHeroBadge()
            }

            // Bottom-anchored editorial headline & action dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = if (onSkipSetup != null) 8.dp else 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        alpha = copyAlpha.value
                        translationY = (1f - copyAlpha.value) * slideOffsetPx
                    },
                ) {
                    Text(
                        text = "Your music, untamed.",
                        style = TextStyle(
                            fontFamily = LocalArchiveTuneFontFamily.current,
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            lineHeight = 36.sp,
                            letterSpacing = (-0.8).sp,
                            color = OnboardingPalette.WarmIvory,
                        ),
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Thousands of worlds in lossless craft — zero clutter.",
                        style = TextStyle(
                            fontFamily = LocalArchiveTuneFontFamily.current,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = OnboardingPalette.WarmStone,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }

                Spacer(modifier = Modifier.height(26.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = dockAlpha.value
                            translationY = (1f - dockAlpha.value) * slideOffsetPx
                        },
                ) {
                    WelcomePrimaryCta(
                        label = "Start listening",
                        enabled = !isAdvancing,
                        onClick = ::handlePrimaryAction,
                    )

                    if (onSkipSetup != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    enabled = !isAdvancing,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSkipSetup()
                                    },
                                )
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Skip setup",
                                style = TextStyle(
                                    fontFamily = LocalArchiveTuneFontFamily.current,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.5.sp,
                                    color = OnboardingPalette.WarmStone,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OzoneIconHeroBadge(modifier: Modifier = Modifier) {
    val rippleTransition = rememberInfiniteTransition(label = "ozoneHeroRipples")
    val ripplePhase by rippleTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripplePhase",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(220.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Whisper-quiet concentric breathing acoustic ripple rings
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val maxRadius = min(size.width, size.height) * 0.5f
                val strokePx = 0.75.dp.toPx()

                // Soft warm ambient glow behind squircle
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to OnboardingPalette.DefaultAccent.copy(alpha = 0.24f),
                        0.55f to OnboardingPalette.DefaultAccent.copy(alpha = 0.06f),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = maxRadius * 0.85f,
                    ),
                    radius = maxRadius * 0.85f,
                    center = center,
                )

                for (i in 0 until 3) {
                    val localPhase = (ripplePhase + i.toFloat() / 3f) % 1f
                    val radius = maxRadius * (0.44f + 0.56f * localPhase)
                    val breath = sin(localPhase * PI).toFloat().coerceIn(0f, 1f)
                    val alpha = 0.06f + 0.10f * breath
                    val ringColor = if (i % 2 == 0) {
                        OnboardingPalette.WarmIvory
                    } else {
                        OnboardingPalette.DefaultAccent
                    }
                    drawCircle(
                        color = ringColor.copy(alpha = alpha),
                        radius = radius,
                        center = center,
                        style = Stroke(width = strokePx),
                    )
                }
            }

            // 88dp Liquid Glass obsidian squircle housing actual Ozone waveform icon
            val squircleShape = RoundedCornerShape(26.dp)
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .shadow(
                        elevation = 24.dp,
                        shape = squircleShape,
                        ambientColor = OnboardingPalette.DefaultAccent.copy(alpha = 0.45f),
                        spotColor = OnboardingPalette.DefaultAccent.copy(alpha = 0.35f),
                    )
                    .clip(squircleShape)
                    .background(IconSquircleFill)
                    .border(width = 1.dp, brush = IconSpecularRim, shape = squircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ozone_wave_mono),
                    contentDescription = "Ozone",
                    tint = OnboardingPalette.WarmIvory,
                    modifier = Modifier.size(52.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "O Z O N E",
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 4.sp,
                color = OnboardingPalette.WarmIvory.copy(alpha = 0.90f),
            ),
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "LOSSLESS DSP  ·  KINETIC LYRICS  ·  LIVE ROOMS",
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                letterSpacing = 1.5.sp,
                fontFeatureSettings = "tnum",
                color = OnboardingPalette.WarmStone,
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}

@Composable
private fun WelcomePrimaryCta(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "welcomeCtaScale",
    )
    val pillShape = RoundedCornerShape(50)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = 16.dp,
                shape = pillShape,
                ambientColor = OnboardingPalette.DefaultAccent.copy(alpha = 0.42f),
                spotColor = OnboardingPalette.DefaultAccent.copy(alpha = 0.30f),
            )
            .clip(pillShape)
            .background(OnboardingPalette.WarmIvory)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    letterSpacing = (-0.2).sp,
                    color = OnboardingPalette.CanvasObsidian,
                ),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(R.drawable.ic_arrow_right),
                contentDescription = null,
                tint = OnboardingPalette.CanvasObsidian,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
