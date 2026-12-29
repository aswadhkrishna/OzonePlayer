/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import moe.rukamori.archivetune.constants.ShowQuickAccessOnHomeKey
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.LocalOzoneColors
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard
import moe.rukamori.archivetune.utils.rememberPreference
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.home.HomeAction
import moe.rukamori.archivetune.home.trending.TrendingRepository
import moe.rukamori.archivetune.home.HomeUiState
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.screens.HomeSectionHeader
import moe.rukamori.archivetune.ui.screens.SpeedDialSection
import moe.rukamori.archivetune.ui.utils.SnapLayoutInfoProvider

@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun HomeContent(
    uiState: HomeUiState,
    mediaMetadata: MediaMetadata?,
    isPlaying: Boolean,
    navController: NavController,
    playerConnection: PlayerConnection,
    menuState: MenuState,
    scope: CoroutineScope,
    lazyListState: LazyListState,
    forgottenFavoritesGridState: LazyGridState,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    trendingRepository: TrendingRepository? = null,
    onHeroScrollProgressChanged: (progress: Float, hasHero: Boolean, scrollOffsetPx: Float) -> Unit = { _, _, _ -> },
) {
    Box(modifier = modifier.fillMaxSize()) {
        ExpressivePullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { onAction(HomeAction.Refresh) },
            modifier = Modifier.fillMaxSize(),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val forgottenItemWidthFactor = if (maxWidth * 0.475f >= 320.dp) 0.475f else 0.9f
                val forgottenItemWidth = maxWidth.coerceAtMost(HomeFeedMaxWidth) * forgottenItemWidthFactor
                val forgottenSnapLayoutInfoProvider =
                    remember(forgottenFavoritesGridState, forgottenItemWidthFactor) {
                        SnapLayoutInfoProvider(
                            lazyGridState = forgottenFavoritesGridState,
                            positionInLayout = { layoutSize, itemSize ->
                                layoutSize * forgottenItemWidthFactor / 2f - itemSize / 2f
                            },
                        )
                    }

                val mediaContext =
                    remember(mediaMetadata, isPlaying, navController, playerConnection, menuState, scope, onAction) {
                        HomeFeedMediaContext(
                            mediaMetadata = mediaMetadata,
                            isPlaying = isPlaying,
                            navController = navController,
                            playerConnection = playerConnection,
                            menuState = menuState,
                            scope = scope,
                            onAction = onAction,
                        )
                    }

                val isFilterActive = uiState.selectedChip != null
                val (showQuickAccessOnHome) = rememberPreference(ShowQuickAccessOnHomeKey, defaultValue = true)

                val insetsPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
                val hasHero = !isFilterActive && (
                    uiState.trendingState?.heroTracks?.isNotEmpty() == true ||
                        uiState.trendingState?.currentTracks?.isNotEmpty() == true
                    )
                val density = LocalDensity.current
                val heroTransitionPx = remember(density) {
                    with(density) { DEFAULT_HERO_SCROLL_TRANSITION_DP.dp.toPx() }
                }
                val heroScrollOffsetPx by remember(lazyListState, heroTransitionPx, hasHero) {
                    derivedStateOf {
                        if (!hasHero) {
                            heroTransitionPx
                        } else if (lazyListState.firstVisibleItemIndex > 0) {
                            heroTransitionPx.coerceAtLeast(10000f)
                        } else {
                            lazyListState.firstVisibleItemScrollOffset.toFloat().coerceAtLeast(0f)
                        }
                    }
                }
                val heroScrollProgress by remember(lazyListState, heroTransitionPx, hasHero) {
                    derivedStateOf {
                        if (!hasHero) {
                            1f
                        } else {
                            computeHeroScrollProgress(
                                firstVisibleItemIndex = lazyListState.firstVisibleItemIndex,
                                firstVisibleItemScrollOffset = lazyListState.firstVisibleItemScrollOffset,
                                transitionDistancePx = heroTransitionPx,
                            )
                        }
                    }
                }

                LaunchedEffect(hasHero, lazyListState, heroTransitionPx) {
                    snapshotFlow { heroScrollProgress to heroScrollOffsetPx }.collect { (progress, offsetPx) ->
                        onHeroScrollProgressChanged(progress, hasHero, offsetPx)
                    }
                }

                val inMemoryArtistAvatars = remember(uiState) {
                    buildMap {
                        collectSpotlightArtists(uiState).forEach { artist ->
                            val thumb = artist.artist.thumbnailUrl
                            if (!thumb.isNullOrBlank()) {
                                put(artist.artist.name.lowercase(), thumb)
                                put(artist.id, thumb)
                            }
                        }
                    }
                }

                LazyColumn(
                    state = lazyListState,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = insetsPadding.calculateLeftPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                        top = if (hasHero) 0.dp else insetsPadding.calculateTopPadding() + 6.dp,
                        end = insetsPadding.calculateRightPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                        bottom = insetsPadding.calculateBottomPadding(),
                    ),
                    modifier =
                        Modifier
                            .widthIn(max = HomeFeedMaxWidth)
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                ) {
                    if (!isFilterActive) {
                        item(
                            key = "home_trending_hero",
                            contentType = "trending_hero",
                        ) {
                            TrendingHeroContent(
                                trendingState = uiState.trendingState,
                                mediaMetadata = mediaMetadata,
                                isPlaying = isPlaying,
                                navController = navController,
                                playerConnection = playerConnection,
                                menuState = menuState,
                                trendingRepository = trendingRepository,
                                inMemoryArtistAvatars = inMemoryArtistAvatars,
                                scrollProgressProvider = { heroScrollProgress },
                                scrollOffsetPxProvider = { heroScrollOffsetPx },
                                onAction = onAction,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    if (!isFilterActive && uiState.showTasteSurveyPrompt) {
                        item(
                            key = "home_taste_survey_card",
                            contentType = "taste_survey_card",
                        ) {
                            ExistingUserTasteSurveyCard(
                                onSetupClick = { navController.navigate("settings/personalization") },
                                onDismissClick = { onAction(HomeAction.DismissTasteSurvey) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    if (!isFilterActive && showQuickAccessOnHome && uiState.quickPicks.isNotEmpty()) {
                        item(
                            key = "home_quick_picks_row",
                            contentType = "quick_picks_row",
                        ) {
                            QuickPicksRowSection(
                                quickPicks = uiState.quickPicks,
                                mediaMetadata = mediaMetadata,
                                isPlaying = isPlaying,
                                navController = navController,
                                playerConnection = playerConnection,
                                menuState = menuState,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    homeTrendingSection(
                        trendingState = uiState.trendingState,
                        mediaContext = mediaContext,
                        trendingRepository = trendingRepository,
                    )

                    homeCommunitySection(
                        uiState = uiState,
                        mediaContext = mediaContext,
                    )

                    if (!isFilterActive) {
                        if (showQuickAccessOnHome && uiState.speedDialItems.isNotEmpty()) {
                            sectionSpacer("speed_dial")
                            item(
                                key = "home_speed_dial_header",
                                contentType = "section_header",
                            ) {
                                HomeSectionHeader(
                                    title = stringResource(R.string.speed_dial),
                                    modifier = Modifier.animateItem(),
                                )
                            }
                            item(
                                key = "home_speed_dial",
                                contentType = "speed_dial",
                            ) {
                                SpeedDialSection(
                                    speedDialItems = uiState.speedDialItems,
                                    mediaMetadata = mediaMetadata,
                                    isPlaying = isPlaying,
                                    navController = navController,
                                    playerConnection = playerConnection,
                                    menuState = menuState,
                                    scope = scope,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }

                        if (uiState.keepListening.isNotEmpty()) {
                            sectionSpacer("keep_listening")
                            item(
                                key = "home_keep_listening_header",
                                contentType = "section_header",
                            ) {
                                HomeSectionHeader(
                                    title = stringResource(R.string.keep_listening),
                                    modifier = Modifier.animateItem(),
                                )
                            }
                            item(
                                key = "home_keep_listening",
                                contentType = "media_shelf",
                            ) {
                                KeepListeningSection(
                                    keepListening = uiState.keepListening,
                                    mediaMetadata = mediaMetadata,
                                    isPlaying = isPlaying,
                                    navController = navController,
                                    playerConnection = playerConnection,
                                    menuState = menuState,
                                    scope = scope,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }

                        val spotlightArtists = collectSpotlightArtists(uiState)
                        if (spotlightArtists.isNotEmpty()) {
                            sectionSpacer("artist_spotlight")
                            item(
                                key = "home_artist_spotlight_header",
                                contentType = "section_header",
                            ) {
                                HomeSectionHeader(
                                    title = stringResource(R.string.artist_spotlight_title),
                                    modifier = Modifier.animateItem(),
                                )
                            }
                            item(
                                key = "home_artist_spotlight",
                                contentType = "artist_spotlight",
                            ) {
                                HomeArtistSpotlightSection(
                                    artists = spotlightArtists,
                                    navController = navController,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }

                        if (uiState.accountPlaylists.isNotEmpty()) {
                            sectionSpacer("account_playlists")
                            item(
                                key = "home_account_playlists",
                                contentType = "media_shelf",
                            ) {
                                Column(modifier = Modifier.animateItem()) {
                                    AccountPlaylistsTitle(
                                        accountName = uiState.accountName,
                                        accountImageUrl = uiState.accountImageUrl,
                                        onClick = { navController.navigate("account") },
                                    )
                                    AccountPlaylistsSection(
                                        accountPlaylists = uiState.accountPlaylists,
                                        mediaMetadata = mediaMetadata,
                                        isPlaying = isPlaying,
                                        navController = navController,
                                        playerConnection = playerConnection,
                                        menuState = menuState,
                                        scope = scope,
                                    )
                                }
                            }
                        }

                        homeForgottenFavoritesSection(
                            uiState = uiState,
                            mediaContext = mediaContext,
                            forgottenItemWidth = forgottenItemWidth,
                            forgottenFavoritesGridState = forgottenFavoritesGridState,
                            forgottenSnapLayoutInfoProvider = forgottenSnapLayoutInfoProvider,
                        )

                        homeSimilarRecommendationsSection(
                            uiState = uiState,
                            mediaContext = mediaContext,
                        )
                    }

                    homeRemoteSections(
                        uiState = uiState,
                        mediaContext = mediaContext,
                    )

                    homeLoadingMoreItem(
                        isLoadingMore = uiState.isLoadingMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExistingUserTasteSurveyCard(
    onSetupClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOzoneColors.current
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .ozoneGlassCard(
                    shape = RoundedCornerShape(22.dp),
                    backgroundColor = colors.glassBackground,
                    borderColor = colors.glassBorder,
                )
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.auto_awesome),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.taste_survey_card_title),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Text(
            text = stringResource(R.string.taste_survey_card_subtitle),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = LocalArchiveTuneFontFamily.current,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onSetupClick,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.taste_survey_action_setup))
            }
            TextButton(
                onClick = onDismissClick,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.taste_survey_action_not_now))
            }
        }
    }
}