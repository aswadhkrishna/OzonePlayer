/*
 * Ozone Player (2026)
 * https://github.com/aswadhkrishna/OzonePlayer
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens.whatsnew

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.screens.onboarding.components.rememberAppLauncherIconBitmap
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily

private data class WhatsNewHighlight(
    @DrawableRes val iconRes: Int,
    val tint: Color,
    val title: String,
    val description: String,
)

@Composable
fun WhatsNewSheet(
    onOpenQuickGuide: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fontFamily = LocalArchiveTuneFontFamily.current
    val appIconBitmap = rememberAppLauncherIconBitmap(targetSizeDp = 50.dp)
    val versionLabel =
        remember {
            val raw = BuildConfig.VERSION_NAME
            if (raw.startsWith("v", ignoreCase = true)) raw else "v$raw"
        }

    val highlights =
        remember {
            listOf(
                WhatsNewHighlight(
                    iconRes = R.drawable.translate,
                    tint = ReleaseOzoneLime,
                    title = "Live Song Language Switcher",
                    description = "Switch dubbed versions (ML / TA / TE / HI / KN) mid-song without losing your exact timestamp or synced lyrics.",
                ),
                WhatsNewHighlight(
                    iconRes = R.drawable.auto_awesome,
                    tint = Color(0xFFB388FF),
                    title = "Kinetic Lyrics & Lyrics-Over-Artwork",
                    description = "Explore 1 Classic + 9 Kinetic word-synced styles right over full-bleed cover art.",
                ),
                WhatsNewHighlight(
                    iconRes = R.drawable.headphones,
                    tint = ReleaseIceCyan,
                    title = "Dual Play Stereo Split",
                    description = "Play two different songs at the same time — one in the Left earbud, one in the Right.",
                ),
                WhatsNewHighlight(
                    iconRes = R.drawable.queue_music,
                    tint = Color(0xFFFFCA62),
                    title = "Smarter Vibe-Matched Queue",
                    description = "Up Next stays locked to your first song's mood, energy, and language with zero vibe clashes.",
                ),
                WhatsNewHighlight(
                    iconRes = R.drawable.image,
                    tint = Color(0xFF4ADE80),
                    title = "Instant HD Artwork Sync",
                    description = "Upgraded album covers flow seamlessly across Now Playing, Dynamic Background, and the Mini Player pill.",
                ),
                WhatsNewHighlight(
                    iconRes = R.drawable.bolt,
                    tint = Color(0xFFD2E89B),
                    title = "Cinema-Lite & Android 8–16 Polish",
                    description = "Crash-proof visuals, low-power Battery Saver mode, grouped Kemo settings, and a blurred Settings backdrop.",
                ),
            )
        }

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
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 18.dp),
        ) {
            // Editorial header with real OzonePlayer launcher icon + version pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ReleaseCardSurface)
                            .border(1.dp, ReleaseHairlineBorder, RoundedCornerShape(14.dp)),
                ) {
                    if (appIconBitmap != null) {
                        Image(
                            bitmap = appIconBitmap,
                            contentDescription = "OzonePlayer",
                            modifier =
                                Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_ozone_wave_logo),
                            contentDescription = "OzonePlayer",
                            tint = ReleaseOzoneLime,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier =
                            Modifier
                                .clip(CircleShape)
                                .background(ReleaseOzoneLime.copy(alpha = 0.12f))
                                .border(1.dp, ReleaseOzoneLime.copy(alpha = 0.36f), CircleShape)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = versionLabel,
                            color = ReleaseOzoneLime,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = fontFamily,
                            letterSpacing = 0.2.sp,
                        )
                        Text(
                            text = "·",
                            color = ReleaseOzoneLime.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "WHAT'S NEW",
                            color = ReleaseOzoneLime.copy(alpha = 0.92f),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = fontFamily,
                            letterSpacing = 0.9.sp,
                        )
                    }

                    Text(
                        text = "Fresh in OzonePlayer",
                        color = ReleaseWarmIvory,
                        fontSize = 23.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        fontFamily = fontFamily,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Scrollable scannable feature cards
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp)
                        .verticalScroll(rememberScrollState()),
            ) {
                highlights.forEach { item ->
                    WhatsNewHighlightCard(item = item)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Primary CTA: Quick Feature Guide →
            Button(
                onClick = onOpenQuickGuide,
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = ReleaseOzoneLime,
                        contentColor = ReleaseSurfaceObsidian,
                    ),
                contentPadding = PaddingValues(vertical = 15.dp, horizontal = 20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Quick Feature Guide",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fontFamily,
                    letterSpacing = (-0.1).sp,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    painter = painterResource(R.drawable.arrow_forward),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Secondary CTA: Start Listening
            TextButton(
                onClick = onDismiss,
                shape = CircleShape,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = ReleaseWarmIvory.copy(alpha = 0.72f),
                    ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Start Listening",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = fontFamily,
                )
            }
        }
    }
}

@Composable
private fun WhatsNewHighlightCard(item: WhatsNewHighlight) {
    val cardShape = RoundedCornerShape(18.dp)
    val iconShape = RoundedCornerShape(12.dp)
    val fontFamily = LocalArchiveTuneFontFamily.current

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(ReleaseCardSurface, cardShape)
                .border(1.dp, ReleaseHairlineBorder, cardShape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(38.dp)
                    .clip(iconShape)
                    .background(item.tint.copy(alpha = 0.14f), iconShape)
                    .border(1.dp, item.tint.copy(alpha = 0.24f), iconShape),
        ) {
            Icon(
                painter = painterResource(item.iconRes),
                contentDescription = null,
                tint = item.tint,
                modifier = Modifier.size(20.dp),
            )
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = item.title,
                color = ReleaseWarmIvory,
                fontSize = 14.5.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = fontFamily,
            )
            Text(
                text = item.description,
                color = ReleaseMutedInk,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontFamily = fontFamily,
            )
        }
    }
}
