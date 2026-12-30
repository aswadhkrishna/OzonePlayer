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

private data class WhatsNewSection(
    val label: String,
    val items: List<WhatsNewHighlight>,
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

    val sections =
        remember {
            listOf(
                WhatsNewSection(
                    label = "AUDIO & DSP",
                    items =
                        listOf(
                            WhatsNewHighlight(
                                iconRes = R.drawable.equalizer,
                                tint = ReleaseOzoneLime,
                                title = "Rust DSP Core & Loudness Boost",
                                description = "Native 32-bit float PCM engine (ozone-dsp) with 15-band EQ, presets, stereo balance, Bit-Perfect bypass, live diagnostics, and 100%–200% Loudness Maximizer with safety guards.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.graphic_eq,
                                tint = Color(0xFF4ADE80),
                                title = "JioSaavn 320kbps & YouTube HD",
                                description = "Strict 320kbps auto-upgrade with fast mobile-data fallback, fixed peak-bitrate caps, cleaner artist credits, and live stream source details in Signal Path.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.headphones,
                                tint = ReleaseIceCyan,
                                title = "Dual Play Stereo Split",
                                description = "Play two different songs at once — Left earbud & Right earbud — with unified deck sheets, Swap Ears, live isolation telemetry, and zero float-output bypass.",
                            ),
                        ),
                ),
                WhatsNewSection(
                    label = "LYRICS & NOW PLAYING",
                    items =
                        listOf(
                            WhatsNewHighlight(
                                iconRes = R.drawable.auto_awesome,
                                tint = Color(0xFFB388FF),
                                title = "Kinetic Lyrics & Over-Artwork Mode",
                                description = "1 Classic + 9 Kinetic word-synced styles (Type Garden, Sakura Garden, Constellation, Kinetic 3D, Polarity Cut, Sonic Glitch) over full-bleed covers, plus Event Horizon & Sonic Impact beat-synced sanctuaries with Hold-to-Feel haptics.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.translate,
                                tint = ReleaseOzoneLime,
                                title = "Live Song Language Switcher",
                                description = "Switch dubbed versions (ML / TA / TE / HI / KN) mid-song without losing your exact timestamp or synced lyrics, with phonetic matching and duration lock.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.lyrics,
                                tint = Color(0xFF7DD3FC),
                                title = "Natural Phonetic Romanizer & Script Guard",
                                description = "Syllable-aware romanizer for ML / TA / HI / TE / KN, 1-tap script toggle beside Like, millisecond TTML word-sync parsing, and tiered language guard blocking conflicting scripts.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.album,
                                tint = Color(0xFFF9A8D4),
                                title = "Hanabira Wave Seekbar & Living Artwork",
                                description = "Kyoto sakura waveform seekbar with 7 artwork-adaptive flavors, orbiting blossoms, burst Like animation, word-chunked mini lyrics, and face-locked Living Artwork motion.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.image,
                                tint = Color(0xFF6EE7B7),
                                title = "Instant HD Artwork Sync",
                                description = "Crisp upgraded album covers synced seamlessly across Now Playing, Dynamic Background, Home Hero, and the Mini Player pill.",
                            ),
                        ),
                ),
                WhatsNewSection(
                    label = "DISCOVERY, SOCIAL & REDESIGN",
                    items =
                        listOf(
                            WhatsNewHighlight(
                                iconRes = R.drawable.queue_music,
                                tint = Color(0xFFFFCA62),
                                title = "Universal Vibe-Matched Queue",
                                description = "Seeded Auto-Smart infinity queue stays locked to your first song's mood, energy, and language with pure radio, live steering, and fresh rotating suggestions.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.search,
                                tint = ReleaseIceCyan,
                                title = "New Home, Explore & Voice Song Finder",
                                description = "Full-bleed hero with glass header parallax, 5-cover folding fan showcase, tilted Mood grid, and custom OLED Voice Search & Song Finder with 7-bar reactive waveform.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.library_music,
                                tint = Color(0xFFC4B5FD),
                                title = "Library, Artist & Playlist Overhaul",
                                description = "Pinned animated Library tabs, compact Vault Bento, parallax ambient Playlist headers, swipe-to-play-next gesture, and Liquid Glass controls across Artist & Playlist.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.radio,
                                tint = Color(0xFF86EFAC),
                                title = "Listen Together LAN Radar & Chat",
                                description = "Redesigned Listen Together Hub with automatic Wi-Fi LAN radar discovery, inline code fallback, and unified warm tonal Chat & Inbox with a live Now Synced bar.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.settings,
                                tint = Color(0xFFFCD34D),
                                title = "Editorial Glass Onboarding & Settings",
                                description = "3D Spatial Vinyl Arc welcome, 8-row blurred album wall, circular artist picker, warm Material You Expressive Settings with List/Grid toggle, grouped Kemo sub-page, and zero-AGSL blurred tab backdrop.",
                            ),
                        ),
                ),
                WhatsNewSection(
                    label = "PERFORMANCE, SECURITY & GUIDE",
                    items =
                        listOf(
                            WhatsNewHighlight(
                                iconRes = R.drawable.bolt,
                                tint = Color(0xFFD2E89B),
                                title = "Cinema-Lite & Android 8–16 Polish",
                                description = "Crash-proof AGSL shaders, upgraded API 26–32 fallbacks, low-power Battery Saver mode, WebP-optimized TypeGarden flowers & slimmer APK, plus Battery Saver, receiver, and coach-tip stability fixes.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.security,
                                tint = Color(0xFF67E8F9),
                                title = "Hardened In-App Updater & Play Protect",
                                description = "Permission check before download, SHA-256 cached APK reuse, atomic .part downloads, background-safe install notifications, V2/V3 signing, and clean GMS-scoped manifests.",
                            ),
                            WhatsNewHighlight(
                                iconRes = R.drawable.sync,
                                tint = ReleaseOzoneLime,
                                title = "What's New, 4-Step Guide & Smart Tips",
                                description = "Version-gated release highlights, interactive 4-step Feature Guide, one-time contextual coach tips, and non-overlapping modal scheduling.",
                            ),
                        ),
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

            // Scrollable scannable feature cards grouped by release area
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
            ) {
                sections.forEachIndexed { index, section ->
                    if (index > 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(
                        text = section.label,
                        color = ReleaseOzoneLime.copy(alpha = 0.85f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                        fontFamily = fontFamily,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                    )
                    section.items.forEach { item ->
                        WhatsNewHighlightCard(item = item)
                    }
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
