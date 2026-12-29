/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.ui.screens.onboarding.components.AmbientVinylBackdrop
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingMinimalTopBar
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPalette
import moe.rukamori.archivetune.ui.screens.onboarding.components.SpatialVinylArc
import moe.rukamori.archivetune.ui.screens.onboarding.components.VinylArcArtworkMerger
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import java.util.Locale

private val EntranceEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

@Composable
internal fun WelcomePage(
    uiState: OnboardingUiState,
    pageIndex: Int,
    onStartListening: () -> Unit = {},
    onSkipSetup: (() -> Unit)? = null,
) {
    val accents = OnboardingPalette.AmbientAccents
    var activeSlotIndex by remember { mutableIntStateOf(4) }
    val targetAccent = accents.getOrElse(activeSlotIndex.mod(accents.size)) { OnboardingPalette.DefaultAccent }
    val activeAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "welcomeAmbientAccent",
    )

    // Frame 0: instant offline-ready procedural vinyl deck
    var deckSlots by remember {
        mutableStateOf(VinylArcArtworkMerger.merge(emptyList()))
    }

    // Non-blocking background enrichment with live unauthenticated public charts artwork
    LaunchedEffect(Unit) {
        val remoteUrls = fetchPublicTrendingArtworkUrls()
        if (remoteUrls.isNotEmpty()) {
            deckSlots = VinylArcArtworkMerger.merge(remoteUrls)
        }
    }

    // Staggered entrance animation (0ms -> 600ms, runs once on appear)
    val specAlpha = remember { Animatable(0f) }
    val headlineAlpha = remember { Animatable(0f) }
    val subtitleAlpha = remember { Animatable(0f) }
    val dockAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            specAlpha.animateTo(1f, tween(durationMillis = 360, easing = EntranceEasing))
        }
        launch {
            delay(140L)
            headlineAlpha.animateTo(1f, tween(durationMillis = 380, easing = EntranceEasing))
        }
        launch {
            delay(260L)
            subtitleAlpha.animateTo(1f, tween(durationMillis = 340, easing = EntranceEasing))
        }
        launch {
            delay(220L)
            dockAlpha.animateTo(1f, tween(durationMillis = 380, easing = EntranceEasing))
        }
    }

    // Tactile handover micro-bloom (180ms) before advancing to Step 2
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var isAdvancing by remember { mutableStateOf(false) }
    val exitBloom = remember { Animatable(0f) }
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 14.dp.toPx() }

    // Ensure returning via Back from Step 2 restores Welcome to crisp idle state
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
        AmbientVinylBackdrop(
            activeAccent = activeAccent,
            modifier = Modifier.fillMaxSize(),
        )

        // Smooth bottom vignette for guaranteed WCAG AA contrast beneath typography & dock
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(340.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.38f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.72f),
                        0.72f to OnboardingPalette.CanvasObsidian.copy(alpha = 0.94f),
                        1.0f to OnboardingPalette.CanvasObsidian,
                    ),
                ),
        )

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OnboardingMinimalTopBar(
                currentStep = pageIndex + 1,
                totalSteps = uiState.pages.size,
            )

            Spacer(modifier = Modifier.weight(0.55f))

            SpatialVinylArc(
                slots = deckSlots,
                activeAccent = activeAccent,
                onActiveIndexChanged = { index -> activeSlotIndex = index },
            )

            Spacer(modifier = Modifier.weight(0.45f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "LOSSLESS DSP  ·  KINETIC LYRICS  ·  LIVE ROOMS",
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.5.sp,
                        letterSpacing = 1.6.sp,
                        fontFeatureSettings = "tnum",
                        color = OnboardingPalette.WarmStone,
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        alpha = specAlpha.value
                        translationY = (1f - specAlpha.value) * slideOffsetPx
                    },
                )

                Spacer(modifier = Modifier.height(12.dp))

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
                    modifier = Modifier.graphicsLayer {
                        alpha = headlineAlpha.value
                        translationY = (1f - headlineAlpha.value) * slideOffsetPx
                    },
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Flick the deck to feel the craft. Zero clutter, built for real listeners.",
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = OnboardingPalette.WarmStone,
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.graphicsLayer {
                        alpha = subtitleAlpha.value
                        translationY = (1f - subtitleAlpha.value) * slideOffsetPx
                    },
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = if (onSkipSetup != null) 8.dp else 20.dp)
                    .graphicsLayer {
                        alpha = dockAlpha.value
                        translationY = (1f - dockAlpha.value) * slideOffsetPx
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WelcomePrimaryCta(
                    label = "Start listening",
                    accentGlow = activeAccent,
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

@Composable
private fun WelcomePrimaryCta(
    label: String,
    accentGlow: Color,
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
                ambientColor = accentGlow.copy(alpha = 0.45f),
                spotColor = accentGlow.copy(alpha = 0.35f),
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

private suspend fun fetchPublicTrendingArtworkUrls(): List<String> =
    withContext(Dispatchers.IO) {
        withTimeoutOrNull(4_000L) {
            try {
                val region = Locale.getDefault().country.takeIf { it.isNotBlank() } ?: "US"
                val charts = YouTube.getChartsPage(countryCode = region).getOrNull()
                    ?: return@withTimeoutOrNull emptyList()

                val urls = mutableListOf<String>()
                for (section in charts.sections) {
                    section.items
                        .filterIsInstance<SongItem>()
                        .mapNotNull { it.thumbnail.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 720) }
                        .forEach { urls.add(it) }

                    if (urls.distinct().size < VinylArcArtworkMerger.DECK_SIZE) {
                        val playlist = section.items
                            .filterIsInstance<PlaylistItem>()
                            .firstOrNull {
                                it.title.contains("Trending", ignoreCase = true) ||
                                    it.title.contains("Top", ignoreCase = true)
                            } ?: section.items.filterIsInstance<PlaylistItem>().firstOrNull()
                        if (playlist != null) {
                            YouTube.playlist(playlist.id)
                                .getOrNull()
                                ?.songs
                                ?.mapNotNull { it.thumbnail.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 720) }
                                ?.forEach { urls.add(it) }
                        }
                    }

                    if (urls.distinct().size >= VinylArcArtworkMerger.DECK_SIZE) break
                }

                urls.distinct().take(VinylArcArtworkMerger.DECK_SIZE)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList()
            }
        } ?: emptyList()
    }
