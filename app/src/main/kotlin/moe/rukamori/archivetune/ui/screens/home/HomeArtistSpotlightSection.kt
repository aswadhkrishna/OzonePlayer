/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.home.HomeUiState
import moe.rukamori.archivetune.ui.component.LocalThumbnail
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.player.player_0.PlayerColorExtractor
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.extractThemeColor
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard

internal fun collectSpotlightArtists(uiState: HomeUiState): List<Artist> {
    val fromKeepListening = uiState.keepListening.filterIsInstance<Artist>()
    val fromSimilar = uiState.similarRecommendations.mapNotNull { it.title as? Artist }
    return (fromKeepListening + fromSimilar)
        .distinctBy { it.id }
        .take(8)
}

@Composable
internal fun HomeArtistSpotlightSection(
    artists: List<Artist>,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) return

    val animationsDisabled = LocalAnimationsDisabled.current
    val pagerState = rememberPagerState(pageCount = { artists.size })

    LaunchedEffect(artists.size, pagerState.isScrollInProgress, animationsDisabled) {
        if (artists.size <= 1 || animationsDisabled || pagerState.isScrollInProgress) return@LaunchedEffect
        while (true) {
            delay(5_000L)
            if (!pagerState.isScrollInProgress) {
                val nextPage = (pagerState.currentPage + 1) % artists.size
                pagerState.animateScrollToPage(nextPage)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val artist = artists[page]
            HomeArtistSpotlightCard(
                artist = artist,
                onOpenArtist = { navController.navigate("artist/${artist.id}") },
            )
        }

        if (artists.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                artists.forEachIndexed { index, _ ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (selected) 18.dp else 6.dp,
                        animationSpec = tween(220),
                        label = "SpotlightIndicatorWidth",
                    )
                    Box(
                        modifier =
                            Modifier
                                .padding(horizontal = 3.dp)
                                .height(6.dp)
                                .width(width)
                                .clip(CircleShape)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                                    },
                                ),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeArtistSpotlightCard(
    artist: Artist,
    onOpenArtist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberOzoneHaptics()
    val fontFamily = LocalArchiveTuneFontFamily.current
    val fallbackAccent = MaterialTheme.colorScheme.primary
    var extractedColor by remember(artist.artist.thumbnailUrl) { mutableStateOf(fallbackAccent) }
    val glowColor by animateColorAsState(
        targetValue = extractedColor,
        animationSpec = tween(420),
        label = "HomeSpotlightGlow",
    )

    LaunchedEffect(artist.artist.thumbnailUrl) {
        val url = artist.artist.thumbnailUrl ?: return@LaunchedEffect
        val bitmap =
            runCatching {
                context.imageLoader
                    .execute(
                        ImageRequest
                            .Builder(context)
                            .data(url)
                            .size(PlayerColorExtractor.Config.IMAGE_SIZE, PlayerColorExtractor.Config.IMAGE_SIZE)
                            .allowHardware(false)
                            .build(),
                    ).image
                    ?.toBitmap()
            }.getOrNull() ?: return@LaunchedEffect
        extractedColor = withContext(Dispatchers.Default) { bitmap.extractThemeColor() }
    }

    val shape = RoundedCornerShape(SettingsDimensions.GroupCardCornerRadius)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .ozoneGlassCard(shape = shape)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            glowColor.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                    ),
                )
                .clickable {
                    haptics.lightTap()
                    onOpenArtist()
                },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(64.dp)
                        .shadow(
                            elevation = 10.dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = glowColor.copy(alpha = 0.45f),
                            spotColor = glowColor.copy(alpha = 0.55f),
                        ),
            ) {
                LocalThumbnail(
                    thumbnailUrl = artist.artist.thumbnailUrl,
                    isActive = false,
                    isPlaying = false,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.artist_spotlight_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = artist.artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.songCount > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.n_song, artist.songCount, artist.songCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            FilledTonalIconButton(
                onClick = {
                    haptics.lightTap()
                    onOpenArtist()
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_forward),
                    contentDescription = artist.artist.name,
                )
            }
        }
    }
}
