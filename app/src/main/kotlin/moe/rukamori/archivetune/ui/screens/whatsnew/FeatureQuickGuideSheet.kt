/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens.whatsnew

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalVisualPerformanceMode
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.VisualPerformanceMode
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily

private const val GUIDE_PAGE_COUNT = 4

@Composable
fun FeatureQuickGuideSheet(
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
    onResetHints: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pagerState = rememberPagerState(pageCount = { GUIDE_PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val visualMode = LocalVisualPerformanceMode.current
    val fontFamily = LocalArchiveTuneFontFamily.current
    val shouldAnimate = visualMode == VisualPerformanceMode.FULL
    val isLastPage = pagerState.currentPage == GUIDE_PAGE_COUNT - 1

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ReleaseSurfaceObsidian,
        contentColor = ReleaseWarmIvory,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier =
                    Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
            )
        },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 4.dp, bottom = 20.dp),
        ) {
            // Header row: eyebrow + Skip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
            ) {
                Text(
                    text = "QUICK GUIDE",
                    color = ReleaseOzoneLime,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fontFamily,
                    letterSpacing = 1.2.sp,
                )

                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Skip",
                        color = ReleaseMutedInk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = fontFamily,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 4-page swipeable walkthrough
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = 20.dp),
                pageSpacing = 14.dp,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                when (page) {
                    0 -> GuideCardLanguageSwitch(animate = shouldAnimate)
                    1 -> GuideCardKineticLyrics(animate = shouldAnimate)
                    2 -> GuideCardDualPlay()
                    else -> GuideCardTogetherAndDsp(animate = shouldAnimate)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Animated pill page indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                repeat(GUIDE_PAGE_COUNT) { index ->
                    val selected = index == pagerState.currentPage
                    val pillWidth by animateDpAsState(
                        targetValue = if (selected) 24.dp else 7.dp,
                        animationSpec =
                            if (visualMode == VisualPerformanceMode.REDUCED_MOTION) {
                                snap()
                            } else {
                                tween(durationMillis = 220, easing = FastOutSlowInEasing)
                            },
                        label = "guideDotWidth",
                    )
                    Box(
                        modifier =
                            Modifier
                                .height(7.dp)
                                .width(pillWidth)
                                .clip(CircleShape)
                                .background(
                                    if (selected) ReleaseOzoneLime else Color.White.copy(alpha = 0.20f),
                                ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Footer Back / Next -> Got It controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
            ) {
                if (pagerState.currentPage > 0) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage - 1)
                            }
                        },
                        shape = CircleShape,
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = ReleaseWarmIvory.copy(alpha = 0.80f),
                            ),
                        modifier =
                            Modifier
                                .border(1.dp, ReleaseHairlineBorder, CircleShape)
                                .padding(horizontal = 6.dp),
                    ) {
                        Text(
                            text = "Back",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = fontFamily,
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isLastPage) {
                            onComplete()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    },
                    shape = CircleShape,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = ReleaseOzoneLime,
                            contentColor = ReleaseSurfaceObsidian,
                        ),
                    contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = if (isLastPage) "Got It" else "Next",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = fontFamily,
                    )
                }
            }

            if (onResetHints != null && isLastPage) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TextButton(
                        onClick = onResetHints,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Reset in-app hints",
                            color = ReleaseMutedInk.copy(alpha = 0.88f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = fontFamily,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideCardShell(
    eyebrow: String,
    title: String,
    description: String,
    accent: Color,
    visual: @Composable () -> Unit,
) {
    val cardShape = RoundedCornerShape(24.dp)
    val fontFamily = LocalArchiveTuneFontFamily.current

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(ReleaseCardSurface, cardShape)
                .border(1.dp, ReleaseHairlineBorder, cardShape)
                .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ReleaseSurfaceObsidian)
                    .border(1.dp, ReleaseHairlineBorder, RoundedCornerShape(18.dp))
                    .padding(14.dp),
        ) {
            visual()
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = eyebrow.uppercase(),
            color = accent,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = fontFamily,
            letterSpacing = 1.0.sp,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = title,
            color = ReleaseWarmIvory,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            textAlign = TextAlign.Center,
            fontFamily = fontFamily,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = description,
            color = ReleaseMutedInk,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
            fontFamily = fontFamily,
        )
    }
}

@Composable
private fun GuideCardLanguageSwitch(animate: Boolean) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    val pulseAlpha =
        if (animate) {
            val transition = rememberInfiniteTransition(label = "langGuidePulse")
            transition.animateFloat(
                initialValue = 0.65f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "langChipGlow",
            ).value
        } else {
            1f
        }

    GuideCardShell(
        eyebrow = "Live Song Language Switch",
        title = "How to Switch Mid-Beat",
        description = "Open Now Playing → Tap the language chip (ML / TA / HI / TE / KN) → Pick another language to continue from the exact same second with matching lyrics.",
        accent = ReleaseOzoneLime,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MiniLangChip(label = "TA", highlighted = false)
                Icon(
                    painter = painterResource(R.drawable.arrow_forward),
                    contentDescription = null,
                    tint = ReleaseOzoneLime.copy(alpha = pulseAlpha),
                    modifier = Modifier.size(16.dp),
                )
                MiniLangChip(
                    label = "ML",
                    highlighted = true,
                    glowAlpha = pulseAlpha,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, ReleaseHairlineBorder, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "01:24",
                    color = ReleaseMutedInk,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fontFamily,
                )
                Text(
                    text = "→",
                    color = ReleaseOzoneLime,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "01:24",
                    color = ReleaseOzoneLime.copy(alpha = pulseAlpha),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fontFamily,
                )
            }
        }
    }
}

@Composable
private fun MiniLangChip(
    label: String,
    highlighted: Boolean,
    glowAlpha: Float = 1f,
) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    val bg =
        if (highlighted) {
            ReleaseOzoneLime.copy(alpha = 0.16f * glowAlpha)
        } else {
            Color.White.copy(alpha = 0.07f)
        }
    val border =
        if (highlighted) {
            ReleaseOzoneLime.copy(alpha = 0.72f * glowAlpha)
        } else {
            ReleaseHairlineBorder
        }
    val textColor = if (highlighted) ReleaseOzoneLime else ReleaseWarmIvory.copy(alpha = 0.75f)

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .clip(CircleShape)
                .background(bg)
                .border(1.dp, border, CircleShape)
                .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = fontFamily,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
private fun GuideCardKineticLyrics(animate: Boolean) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    val wordAlpha =
        if (animate) {
            val transition = rememberInfiniteTransition(label = "lyricsGuidePulse")
            transition.animateFloat(
                initialValue = 0.55f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "activeWordAlpha",
            ).value
        } else {
            1f
        }

    GuideCardShell(
        eyebrow = "New Kinetic Lyrics",
        title = "1 Classic + 9 Kinetic Styles",
        description = "Tap the Lyrics button on Now Playing (or enable Lyrics-Over-Artwork) → Switch styles anytime from the lyrics style selector for word-by-word beat-synced visuals.",
        accent = Color(0xFFB388FF),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text =
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = ReleaseWarmIvory.copy(alpha = 0.42f))) {
                            append("Feel ")
                        }
                        withStyle(
                            SpanStyle(
                                color = ReleaseOzoneLime.copy(alpha = wordAlpha),
                                fontWeight = FontWeight.ExtraBold,
                            ),
                        ) {
                            append("every ")
                        }
                        withStyle(SpanStyle(color = ReleaseWarmIvory.copy(alpha = 0.90f))) {
                            append("beat")
                        }
                    },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = fontFamily,
                letterSpacing = (-0.3).sp,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StylePreviewPill("Book Highlight", active = false)
                StylePreviewPill("Type Garden", active = true)
                StylePreviewPill("Kinetic 3D", active = false)
            }
        }
    }
}

@Composable
private fun StylePreviewPill(
    label: String,
    active: Boolean,
) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    Box(
        modifier =
            Modifier
                .clip(CircleShape)
                .background(if (active) Color(0xFFB388FF).copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
                .border(
                    1.dp,
                    if (active) Color(0xFFB388FF).copy(alpha = 0.52f) else ReleaseHairlineBorder,
                    CircleShape,
                )
                .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (active) Color(0xFFD8C2FF) else ReleaseMutedInk,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = fontFamily,
            maxLines = 1,
        )
    }
}

@Composable
private fun GuideCardDualPlay() {
    GuideCardShell(
        eyebrow = "Dual Play",
        title = "Two Songs, One Pair of Earbuds",
        description = "Open Dual Play from the player menu → Load two separate tracks for Deck A (Left) and Deck B (Right) to share earbuds or preview independently.",
        accent = ReleaseIceCyan,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            MiniDualDeckCard(
                channel = "L",
                deckTitle = "Deck A",
                trackLabel = "Left Earbud",
                accent = ReleaseOzoneLime,
                modifier = Modifier.weight(1f),
            )
            MiniDualDeckCard(
                channel = "R",
                deckTitle = "Deck B",
                trackLabel = "Right Earbud",
                accent = ReleaseIceCyan,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MiniDualDeckCard(
    channel: String,
    deckTitle: String,
    trackLabel: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val fontFamily = LocalArchiveTuneFontFamily.current
    val shape = RoundedCornerShape(14.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier =
            modifier
                .clip(shape)
                .background(accent.copy(alpha = 0.08f), shape)
                .border(1.dp, accent.copy(alpha = 0.34f), shape)
                .padding(vertical = 12.dp, horizontal = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(accent),
        ) {
            Text(
                text = channel,
                color = ReleaseSurfaceObsidian,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = fontFamily,
            )
        }
        Text(
            text = deckTitle,
            color = ReleaseWarmIvory,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = fontFamily,
        )
        Text(
            text = trackLabel,
            color = ReleaseMutedInk,
            fontSize = 10.5.sp,
            fontFamily = fontFamily,
        )
    }
}

@Composable
private fun GuideCardTogetherAndDsp(animate: Boolean) {
    val eqPhase =
        if (animate) {
            val transition = rememberInfiniteTransition(label = "dspGuideBars")
            transition.animateFloat(
                initialValue = 0.45f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "eqBreath",
            ).value
        } else {
            0.85f
        }

    GuideCardShell(
        eyebrow = "Listen Together & Audio Engine",
        title = "LAN Rooms · 15-Band Rust DSP",
        description = "Host a low-latency Listen Together room over Wi-Fi, or tune your IEMs with the 15-band Rust DSP equalizer & Space3D.",
        accent = Color(0xFF4ADE80),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Minimal concentric radar ring (zero AGSL)
            Canvas(modifier = Modifier.size(72.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f
                drawCircle(
                    color = Color(0xFF4ADE80).copy(alpha = 0.16f),
                    radius = maxR * (0.86f + 0.10f * eqPhase),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawCircle(
                    color = Color(0xFF4ADE80).copy(alpha = 0.34f),
                    radius = maxR * 0.58f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawCircle(
                    color = ReleaseOzoneLime,
                    radius = maxR * 0.18f,
                    center = center,
                )
            }

            // Compact EQ bars
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.height(54.dp),
            ) {
                val heights = listOf(0.45f, 0.85f, 0.62f, 1.0f, 0.70f, 0.52f)
                heights.forEachIndexed { idx, base ->
                    val dynamic =
                        if (animate && idx % 2 == 0) {
                            (base * (0.72f + 0.28f * eqPhase)).coerceIn(0.28f, 1f)
                        } else if (animate) {
                            (base * (1.0f - 0.24f * (eqPhase - 0.45f))).coerceIn(0.28f, 1f)
                        } else {
                            base
                        }
                    Box(
                        modifier =
                            Modifier
                                .width(6.dp)
                                .height((52 * dynamic).dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == 3) ReleaseOzoneLime else Color(0xFF4ADE80).copy(alpha = 0.72f),
                                ),
                    )
                }
            }
        }
    }
}
