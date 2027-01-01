/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.personalization.PreferredArtist
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingArtistSelectionHelper
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingContentMaxWidth
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingGlassHeroBadge
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPalette
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily

@Composable
internal fun FavouriteArtistsPage(
    uiState: OnboardingUiState,
    @Suppress("UNUSED_PARAMETER") pageIndex: Int,
    onSearchQueryChange: (String) -> Unit,
    onToggleArtist: (PreferredArtist) -> Unit,
    onRetry: () -> Unit,
) {
    val taste = uiState.tasteState
    val selectedArtists = taste.preferences.favouriteArtists
    val summary = remember(selectedArtists) {
        OnboardingArtistSelectionHelper.summarize(selectedArtists.map { it.id })
    }
    val haptics = LocalHapticFeedback.current
    val countColor by animateColorAsState(
        targetValue = if (summary.hasSelection) {
            OnboardingPalette.OzoneLimeInk
        } else {
            OnboardingPalette.WarmStone
        },
        animationSpec = tween(durationMillis = 260),
        label = "artistSelectedCountColor",
    )

    // Combine selected artists not currently in suggested list so user always sees their picks cleanly
    val displayArtists = remember(taste.artistSuggestions, selectedArtists, taste.artistSearchQuery) {
        if (taste.artistSearchQuery.isNotBlank()) {
            taste.artistSuggestions
        } else {
            (selectedArtists + taste.artistSuggestions).distinctBy { it.id }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = OnboardingContentMaxWidth)
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            OnboardingGlassHeroBadge(
                iconRes = R.drawable.artist,
                contentDescription = null,
                isCompleted = summary.hasSelection,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Favourite artists.",
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    letterSpacing = (-0.6).sp,
                    color = OnboardingPalette.WarmIvory,
                ),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Pick artists to tune your feed — saved locally only.",
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = OnboardingPalette.WarmStone,
                ),
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Compact frosted glass search bar
            FrostedArtistSearchBar(
                query = taste.artistSearchQuery,
                onQueryChange = onSearchQueryChange,
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Compact tabular selection status strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${summary.selectedCount} selected",
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        letterSpacing = 0.4.sp,
                        fontFeatureSettings = "tnum",
                        color = countColor,
                    ),
                )

                AnimatedVisibility(
                    visible = summary.hasSelection,
                    enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.9f),
                    exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.9f),
                ) {
                    val clearShape = RoundedCornerShape(50)
                    Box(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(clearShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(
                                width = 0.75.dp,
                                color = Color.White.copy(alpha = 0.16f),
                                shape = clearShape,
                            )
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedArtists.toList().forEach { onToggleArtist(it) }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Clear",
                            style = TextStyle(
                                fontFamily = LocalArchiveTuneFontFamily.current,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = OnboardingPalette.WarmIvory,
                            ),
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .widthIn(max = OnboardingContentMaxWidth)
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                taste.isLoadingArtists && displayArtists.isEmpty() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LoadingIndicator(
                            color = OnboardingPalette.WarmIvory,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.taste_artists_loading),
                            style = TextStyle(
                                fontFamily = LocalArchiveTuneFontFamily.current,
                                fontSize = 13.5.sp,
                                color = OnboardingPalette.WarmStone,
                            ),
                        )
                    }
                }

                displayArtists.isEmpty() -> {
                    val cardShape = RoundedCornerShape(22.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(cardShape)
                            .background(OnboardingPalette.ElevatedFrostedGlass)
                            .border(
                                width = 0.75.dp,
                                brush = OnboardingPalette.SpecularGlassRim,
                                shape = cardShape,
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(
                                if (taste.artistsOfflineOrUnavailable) {
                                    R.string.taste_artists_offline
                                } else {
                                    R.string.taste_artists_empty
                                },
                            ),
                            style = TextStyle(
                                fontFamily = LocalArchiveTuneFontFamily.current,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                color = OnboardingPalette.WarmStone,
                            ),
                            textAlign = TextAlign.Center,
                        )
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(50))
                                .background(OnboardingPalette.WarmIvory)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRetry()
                                }
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.taste_artists_retry),
                                style = TextStyle(
                                    fontFamily = LocalArchiveTuneFontFamily.current,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = OnboardingPalette.CanvasObsidian,
                                ),
                            )
                        }
                    }
                }

                else -> {
                    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            items(
                                items = displayArtists,
                                key = { artist -> artist.id },
                            ) { artist ->
                                val isSelected = artist.id in summary.selectedIds
                                SpotifyStyleArtistCircle(
                                    artist = artist,
                                    selected = isSelected,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleArtist(artist)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedArtistSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(OnboardingPalette.ElevatedFrostedGlass)
            .border(
                width = 0.75.dp,
                brush = OnboardingPalette.SpecularGlassRim,
                shape = shape,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.search),
            contentDescription = null,
            tint = OnboardingPalette.WarmStone,
            modifier = Modifier.size(18.dp),
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search artists...",
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontSize = 14.sp,
                        color = OnboardingPalette.WarmStone.copy(alpha = 0.80f),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontSize = 14.sp,
                    color = OnboardingPalette.WarmIvory,
                ),
                cursorBrush = SolidColor(OnboardingPalette.OzoneLimeInk),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.clear),
                    tint = OnboardingPalette.WarmIvory,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun SpotifyStyleArtistCircle(
    artist: PreferredArtist,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "artistAvatarScale",
    )
    val ringWidth by animateDpAsState(
        targetValue = if (selected) 2.5.dp else 1.dp,
        animationSpec = tween(durationMillis = 220),
        label = "artistRingWidth",
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) {
            OnboardingPalette.OzoneLimeInk
        } else {
            Color.White.copy(alpha = 0.14f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "artistRingColor",
    )
    val overlayAlpha by animateFloatAsState(
        targetValue = if (selected) 0.22f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "artistTintOverlay",
    )
    val nameColor by animateColorAsState(
        targetValue = if (selected) {
            OnboardingPalette.WarmIvory
        } else {
            OnboardingPalette.WarmIvory.copy(alpha = 0.88f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "artistNameColor",
    )

    val imageRequest = remember(artist.thumbnailUrl, context) {
        if (!artist.thumbnailUrl.isNullOrBlank()) {
            ImageRequest.Builder(context)
                .data(artist.thumbnailUrl)
                .crossfade(300)
                .build()
        } else {
            null
        }
    }
    val initial = remember(artist.name) {
        artist.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♪"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF28231F),
                                Color(0xFF141110),
                            ),
                        ),
                    )
                    .border(
                        width = ringWidth,
                        color = ringColor,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initial,
                    style = TextStyle(
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 26.sp,
                        color = OnboardingPalette.WarmIvory.copy(alpha = 0.85f),
                    ),
                )

                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (overlayAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = overlayAlpha)),
                    )
                }
            }

            // Bouncy Ozone Lime checkmark badge with obsidian cutout rim
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = scaleIn(
                    animationSpec = spring(
                        dampingRatio = 0.48f,
                        stiffness = 520f,
                    ),
                    initialScale = 0.35f,
                ) + fadeIn(tween(150)),
                exit = scaleOut(
                    animationSpec = tween(140),
                    targetScale = 0.4f,
                ) + fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(OnboardingPalette.OzoneLimeInk)
                        .border(
                            width = 2.dp,
                            color = OnboardingPalette.CanvasObsidian,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = OnboardingPalette.CanvasObsidian,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = artist.name,
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                color = nameColor,
            ),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
