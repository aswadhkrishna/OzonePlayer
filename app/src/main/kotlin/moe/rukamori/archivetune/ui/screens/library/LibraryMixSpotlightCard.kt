/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import moe.rukamori.archivetune.viewmodels.MostPlayedAlbumUiModel

private val SleeveBaseSurface = Color(0xFF101216)
private val SleeveDefaultTint = Color(0xFF232838)
private val SleeveWarmIvory = Color(0xFFF5F3EE)
private val SleeveDeepInk = Color(0xFF0B0C0E)
private val SleevePrimaryInk = Color(0xFFF5F4F2)
private val SleeveMutedInk = Color(0xFF9A9FA9)

@Composable
internal fun MostPlayedAlbumSpotlightCard(
    album: MostPlayedAlbumUiModel,
    onOpenAlbum: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberOzoneHaptics()
    val trackCountText = pluralStringResource(R.plurals.n_song, album.trackCount, album.trackCount)
    val artworkUrl = remember(album.thumbnailUrl) {
        album.thumbnailUrl?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
    }

    var targetTint by remember(artworkUrl) { mutableStateOf(SleeveDefaultTint) }
    LaunchedEffect(artworkUrl) {
        val url = artworkUrl ?: return@LaunchedEffect
        val bitmap =
            runCatching {
                context.imageLoader
                    .execute(
                        ImageRequest
                            .Builder(context)
                            .data(url)
                            .size(64, 64)
                            .precision(Precision.INEXACT)
                            .bitmapConfig(Bitmap.Config.ARGB_8888)
                            .allowHardware(false)
                            .build(),
                    ).image
                    ?.toBitmap()
            }.getOrNull() ?: return@LaunchedEffect

        targetTint =
            withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).maximumColorCount(10).generate()
                val rgb =
                    palette.vibrantSwatch?.rgb
                        ?: palette.darkVibrantSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                        ?: return@withContext SleeveDefaultTint
                val hsl = FloatArray(3)
                ColorUtils.colorToHSL(rgb, hsl)
                if (hsl[1] < 0.08f) return@withContext SleeveDefaultTint
                hsl[1] = hsl[1].coerceIn(0.32f, 0.56f)
                hsl[2] = hsl[2].coerceIn(0.16f, 0.24f)
                Color(ColorUtils.HSLToColor(hsl))
            }
    }

    val sleeveTint by animateColorAsState(
        targetValue = targetTint,
        animationSpec = tween(durationMillis = 420),
        label = "OnRepeatSleeveTint",
    )

    val cardInteraction = remember { MutableInteractionSource() }
    val isCardPressed by cardInteraction.collectIsPressedAsState()
    val cardScale by animateFloatAsState(
        targetValue = if (isCardPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "OnRepeatSleeveScale",
    )

    val playInteraction = remember { MutableInteractionSource() }
    val isPlayPressed by playInteraction.collectIsPressedAsState()
    val playScale by animateFloatAsState(
        targetValue = if (isPlayPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "OnRepeatPlayScale",
    )

    val shuffleInteraction = remember { MutableInteractionSource() }
    val isShufflePressed by shuffleInteraction.collectIsPressedAsState()
    val shuffleScale by animateFloatAsState(
        targetValue = if (isShufflePressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "OnRepeatShuffleScale",
    )

    val sleeveShape = RoundedCornerShape(22.dp)
    val coverShape = RoundedCornerShape(14.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .staggeredLibraryReveal(index = 1, key = "overview_on_repeat")
                .height(86.dp)
                .graphicsLayer {
                    scaleX = cardScale
                    scaleY = cardScale
                }
                .clip(sleeveShape)
                .background(SleeveBaseSurface)
                .drawBehind {
                    drawRect(
                        brush =
                            Brush.horizontalGradient(
                                colors =
                                    listOf(
                                        sleeveTint.copy(alpha = 0.72f),
                                        SleeveBaseSurface,
                                    ),
                            ),
                    )
                }
                .border(
                    width = 1.dp,
                    brush =
                        Brush.horizontalGradient(
                            colors =
                                listOf(
                                    sleeveTint.copy(alpha = 0.42f),
                                    Color.White.copy(alpha = 0.08f),
                                ),
                        ),
                    shape = sleeveShape,
                )
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = {
                        haptics.click()
                        onOpenAlbum()
                    },
                )
                .padding(horizontal = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(58.dp)
                    .clip(coverShape)
                    .background(Color(0xFF1A1D24))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), coverShape),
        ) {
            if (artworkUrl != null) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.album),
                    contentDescription = null,
                    tint = SleeveWarmIvory.copy(alpha = 0.55f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = "ON REPEAT",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = SleeveWarmIvory.copy(alpha = 0.62f),
                maxLines = 1,
            )
            Text(
                text = album.title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = SleevePrimaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = trackCountText,
                fontSize = 12.sp,
                color = SleeveMutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = playScale
                            scaleY = playScale
                        }
                        .clip(CircleShape)
                        .background(SleeveWarmIvory)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                            onClick = {
                                haptics.click()
                                onPlayAll()
                            },
                        ),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.play),
                    contentDescription = stringResource(R.string.play),
                    tint = SleeveDeepInk,
                    modifier = Modifier.size(18.dp),
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(34.dp)
                        .graphicsLayer {
                            scaleX = shuffleScale
                            scaleY = shuffleScale
                        }
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(
                            interactionSource = shuffleInteraction,
                            indication = null,
                            onClick = {
                                haptics.click()
                                onShuffle()
                            },
                        ),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.shuffle),
                    contentDescription = stringResource(R.string.shuffle),
                    tint = SleeveWarmIvory,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
