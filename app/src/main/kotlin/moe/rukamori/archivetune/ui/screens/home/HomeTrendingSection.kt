/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.PlaybackSource
import moe.rukamori.archivetune.db.entities.FormatEntity
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnDecryptor
import moe.rukamori.archivetune.flaccore.streaming.JioSaavnQualityCache
import moe.rukamori.archivetune.home.HomeAction
import moe.rukamori.archivetune.home.trending.TrendingCategory
import moe.rukamori.archivetune.home.trending.TrendingRepository
import moe.rukamori.archivetune.home.trending.TrendingResolutionResult
import moe.rukamori.archivetune.home.trending.TrendingSource
import moe.rukamori.archivetune.home.trending.TrendingTrack
import moe.rukamori.archivetune.home.trending.TrendingUiState
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.formatIdForSource
import moe.rukamori.archivetune.playback.queues.SeededInfinityQueue
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.ui.component.GridItem
import moe.rukamori.archivetune.ui.component.ItemExplicitBadge
import moe.rukamori.archivetune.ui.component.ItemThumbnail
import moe.rukamori.archivetune.ui.component.shimmer.GridItemPlaceHolder
import moe.rukamori.archivetune.ui.screens.HomeSectionHeader
import moe.rukamori.archivetune.ui.screens.search.onlineSearchResultRoute
import moe.rukamori.archivetune.ui.theme.ozoneClickable

internal fun LazyListScope.homeTrendingSection(
    trendingState: TrendingUiState?,
    mediaContext: HomeFeedMediaContext,
    trendingRepository: TrendingRepository?,
) {
    val state = trendingState?.takeIf { it.isVisible || it.isLoading } ?: return
    val tracks = state.currentTracks

    // If not loading and no tracks to show, hide completely
    if (tracks.isEmpty() && !state.isLoading) return

    val headerTitle =
        when (state.selectedCategory) {
            TrendingCategory.FOR_YOU -> {
                if (!state.detectedLanguage.isNullOrBlank()) {
                    mediaContext.navController.context.getString(R.string.for_you_in, state.detectedLanguage)
                } else {
                    mediaContext.navController.context.getString(R.string.for_you)
                }
            }
            TrendingCategory.GLOBAL -> {
                if (state.regionDisplayName.isNotBlank()) {
                    mediaContext.navController.context.getString(R.string.trending_in, state.regionDisplayName)
                } else {
                    mediaContext.navController.context.getString(R.string.top_charts)
                }
            }
            else -> mediaContext.navController.context.getString(R.string.for_you_in, state.selectedCategory.title)
        }

    sectionSpacer("trending")

    item(
        key = "home_trending_header",
        contentType = "section_header",
    ) {
        TrendingSectionHeaderRow(
            title = headerTitle,
            onChartsClick = {
                mediaContext.navController.navigate("charts_screen")
            },
            onRefreshForYou = {
                mediaContext.onAction(HomeAction.RefreshForYou)
            },
            onEditTaste = {
                mediaContext.navController.navigate("settings/personalization")
            },
            modifier = Modifier.animateItem(),
        )
    }

    item(
        key = "home_trending_chips",
        contentType = "trending_chips",
    ) {
        TrendingFiltersRow(
            selectedCategory = state.selectedCategory,
            selectedSource = state.selectedSource,
            isAppleAvailable = state.isAppleAvailable,
            isJioSaavnAvailable = state.isJioSaavnAvailable,
            onCategorySelected = { category ->
                mediaContext.onAction(HomeAction.SelectTrendingCategory(category))
            },
            onSourceSelected = { source ->
                mediaContext.onAction(HomeAction.SelectTrendingSource(source))
            },
            modifier = Modifier.animateItem(),
        )
    }

    item(
        key = "home_trending_shelf",
        contentType = "media_shelf",
    ) {
        TrendingShelfContent(
            tracks = tracks,
            isLoading = state.isLoading && tracks.isEmpty(),
            sectionTitle = headerTitle,
            selectedSource = state.selectedSource,
            mediaContext = mediaContext,
            trendingRepository = trendingRepository,
            modifier = Modifier.animateItem(),
        )
    }

    val heroIds = state.heroTracks.mapTo(mutableSetOf()) { it.id }
    val currentIds = tracks.mapTo(mutableSetOf()) { it.id }
    val shownIds = heroIds + currentIds

    val favouriteTracks = state.favouriteArtistTracks.filter { it.id !in shownIds }
    if (favouriteTracks.isNotEmpty()) {
        sectionSpacer("for_you_favourite_artists")
        item(
            key = "home_for_you_fav_artists_header",
            contentType = "section_header",
        ) {
            HomeSectionHeader(
                title = mediaContext.navController.context.getString(R.string.your_favourite_artists),
                modifier = Modifier.animateItem(),
            )
        }
        item(
            key = "home_for_you_fav_artists_shelf",
            contentType = "media_shelf",
        ) {
            TrendingShelfContent(
                tracks = favouriteTracks,
                isLoading = false,
                sectionTitle = mediaContext.navController.context.getString(R.string.your_favourite_artists),
                selectedSource = state.selectedSource,
                mediaContext = mediaContext,
                trendingRepository = trendingRepository,
                showRankBadges = false,
                modifier = Modifier.animateItem(),
            )
        }
    }

    val discoverTracks = state.discoverTracks.filter { it.id !in shownIds }
    if (discoverTracks.isNotEmpty()) {
        sectionSpacer("for_you_discover")
        item(
            key = "home_for_you_discover_header",
            contentType = "section_header",
        ) {
            HomeSectionHeader(
                title = mediaContext.navController.context.getString(R.string.discover_something_new),
                modifier = Modifier.animateItem(),
            )
        }
        item(
            key = "home_for_you_discover_shelf",
            contentType = "media_shelf",
        ) {
            TrendingShelfContent(
                tracks = discoverTracks,
                isLoading = false,
                sectionTitle = mediaContext.navController.context.getString(R.string.discover_something_new),
                selectedSource = state.selectedSource,
                mediaContext = mediaContext,
                trendingRepository = trendingRepository,
                showRankBadges = false,
                modifier = Modifier.animateItem(),
            )
        }
    }

    val regionalTracks = state.regionalChartTracks.filter { it.id !in shownIds }
    if (state.selectedCategory != TrendingCategory.GLOBAL && regionalTracks.isNotEmpty()) {
        val regionalTitle =
            if (state.regionDisplayName.isNotBlank()) {
                mediaContext.navController.context.getString(R.string.trending_in_region, state.regionDisplayName)
            } else {
                mediaContext.navController.context.getString(R.string.trending_around_you)
            }
        sectionSpacer("trending_around_you")
        item(
            key = "home_trending_around_you_header",
            contentType = "section_header",
        ) {
            HomeSectionHeader(
                title = regionalTitle,
                onClick = { mediaContext.navController.navigate("charts_screen") },
                modifier = Modifier.animateItem(),
            )
        }
        item(
            key = "home_trending_around_you_shelf",
            contentType = "media_shelf",
        ) {
            TrendingShelfContent(
                tracks = regionalTracks,
                isLoading = false,
                sectionTitle = regionalTitle,
                selectedSource = TrendingSource.YOUTUBE,
                mediaContext = mediaContext,
                trendingRepository = trendingRepository,
                showRankBadges = true,
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TrendingSectionHeaderRow(
    title: String,
    onChartsClick: () -> Unit,
    onRefreshForYou: () -> Unit,
    onEditTaste: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onChartsClick)
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.arrow_forward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        HeaderActionCircleButton(
            icon = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.for_you_refresh),
            onClick = onRefreshForYou,
        )
        HeaderActionCircleButton(
            icon = Icons.Rounded.Tune,
            contentDescription = stringResource(R.string.for_you_edit_taste),
            onClick = onEditTaste,
        )
    }
}

@Composable
private fun HeaderActionCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val border = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, border, CircleShape)
            .ozoneClickable(pressedScale = 0.92f, onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun TrendingFiltersRow(
    selectedCategory: TrendingCategory,
    selectedSource: TrendingSource,
    isAppleAvailable: Boolean,
    isJioSaavnAvailable: Boolean,
    onCategorySelected: (TrendingCategory) -> Unit,
    onSourceSelected: (TrendingSource) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
    ) {
        // Category / Language chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            TrendingCategory.entries.forEach { category ->
                val isSelected = category == selectedCategory
                val selectedTextColor = if (isDark) Color(0xFF0B0C0E) else MaterialTheme.colorScheme.surface
                TrendingChip(
                    text = category.title,
                    isSelected = isSelected,
                    isDark = isDark,
                    leadingIcon = if (category == TrendingCategory.FOR_YOU) {
                        {
                            Icon(
                                painter = painterResource(R.drawable.auto_awesome),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (isSelected) selectedTextColor else Color(0xFFF5F3EE).takeIf { isDark } ?: MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    } else null,
                    onClick = { onCategorySelected(category) },
                )
            }
        }

        // Quiet inline underlined source tabs
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
            TrendingSourceTab(
                text = stringResource(R.string.youtube_music),
                isSelected = selectedSource == TrendingSource.YOUTUBE,
                isDark = isDark,
                onClick = { onSourceSelected(TrendingSource.YOUTUBE) },
            )

            if (isJioSaavnAvailable) {
                TrendingSourceTab(
                    text = stringResource(R.string.jiosaavn),
                    isSelected = selectedSource == TrendingSource.JIOSAAVN,
                    isDark = isDark,
                    onClick = { onSourceSelected(TrendingSource.JIOSAAVN) },
                )
            }

            if (isAppleAvailable) {
                TrendingSourceTab(
                    text = stringResource(R.string.apple_music_top_songs),
                    isSelected = selectedSource == TrendingSource.APPLE,
                    isDark = isDark,
                    onClick = { onSourceSelected(TrendingSource.APPLE) },
                )
            }
        }
    }
}

@Composable
private fun TrendingChip(
    text: String,
    isSelected: Boolean,
    isDark: Boolean,
    leadingIcon: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val bgColor =
        if (isSelected) {
            if (isDark) Color(0xFFF5F3EE) else MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
        }
    val borderColor =
        if (isSelected) Color.Transparent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val textColor =
        if (isSelected) {
            if (isDark) Color(0xFF0B0C0E) else MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .ozoneClickable(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        leadingIcon?.invoke()
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
        )
    }
}

@Composable
private fun TrendingSourceTab(
    text: String,
    isSelected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val activeTextColor = if (isDark) Color(0xFFF5F4F2) else MaterialTheme.colorScheme.onSurface
    val inactiveTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f)
    val indicatorColor = if (isDark) Color(0xFFF5F3EE) else MaterialTheme.colorScheme.onSurface

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .clip(RoundedCornerShape(6.dp))
            .ozoneClickable(pressedScale = 0.96f, onClick = onClick)
            .padding(vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isSelected) activeTextColor else inactiveTextColor,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(CircleShape)
                .background(if (isSelected) indicatorColor else Color.Transparent),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrendingShelfContent(
    tracks: List<TrendingTrack>,
    isLoading: Boolean,
    sectionTitle: String,
    selectedSource: TrendingSource,
    mediaContext: HomeFeedMediaContext,
    trendingRepository: TrendingRepository?,
    showRankBadges: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loadingTrackId by remember { mutableStateOf<String?>(null) }
    var actionTargetTrack by remember { mutableStateOf<TrendingTrack?>(null) }
    val resolvedArtworks = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(tracks, trendingRepository) {
        val repo = trendingRepository ?: return@LaunchedEffect
        tracks.forEach { item ->
            if (item.isJioSaavn) {
                repo.getCachedOriginalArtwork(item.id)?.let { cachedUrl ->
                    resolvedArtworks[item.id] = cachedUrl
                }
            }
        }
        repo.resolveFlaggedJioSaavnArtworks(tracks) { trackId, resolvedUrl ->
            resolvedArtworks[trackId] = resolvedUrl
        }
    }

    actionTargetTrack?.let { selectedTrack ->
        RecommendationActionsDialog(
            track = selectedTrack,
            navController = mediaContext.navController,
            menuState = mediaContext.menuState,
            onAction = mediaContext.onAction,
            onDismiss = { actionTargetTrack = null },
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val cardWidth = HomeLayoutConfig.cardWidth(maxWidth)
        val horizontalInsets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues()
        val layoutDirection = LocalLayoutDirection.current
        val startPadding = horizontalInsets.calculateStartPadding(layoutDirection) + HomeLayoutConfig.shelfHorizontalPadding
        val endPadding = horizontalInsets.calculateEndPadding(layoutDirection) + HomeLayoutConfig.shelfHorizontalPadding

        if (isLoading) {
            LazyRow(
                contentPadding = PaddingValues(start = startPadding, end = endPadding),
                horizontalArrangement = Arrangement.spacedBy(HomeLayoutConfig.shelfSpacing),
            ) {
                items(6) {
                    GridItemPlaceHolder(fillMaxWidth = false)
                }
            }
            return@BoxWithConstraints
        }

        LazyRow(
            contentPadding = PaddingValues(start = startPadding, end = endPadding),
            horizontalArrangement = Arrangement.spacedBy(HomeLayoutConfig.shelfSpacing),
        ) {
            itemsIndexed(
                items = tracks,
                key = { index, track -> "${track.id}_$index" },
            ) { index, rawTrack ->
                val track = resolvedArtworks[rawTrack.id]?.let { rawTrack.copy(artworkUrl = it) } ?: rawTrack
                val isCurrentMedia = mediaContext.mediaMetadata?.id == track.id
                val isResolvingThis = loadingTrackId == track.id

                val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                val cardShape = RoundedCornerShape(16.dp)
                val rimColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

                GridItem(
                    title = {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                    },
                    subtitle = {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    badges = {
                        if (showRankBadges) {
                            val isRankOne = index == 0
                            val rankBg =
                                if (isRankOne) {
                                    if (isDark) Color(0xFFF5F3EE) else MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
                                }
                            val rankFg =
                                if (isRankOne) {
                                    if (isDark) Color(0xFF0B0C0E) else MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(rankBg)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "#${index + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontFeatureSettings = "tnum",
                                        fontSize = 11.sp,
                                    ),
                                    fontWeight = if (isRankOne) FontWeight.Bold else FontWeight.Medium,
                                    color = rankFg,
                                )
                            }
                        }

                        if (track.explicit) {
                            ItemExplicitBadge()
                        }
                    },
                    thumbnailContent = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .aspectRatio(1f)
                                .clip(cardShape)
                                .border(1.dp, rimColor, cardShape),
                        ) {
                            ItemThumbnail(
                                thumbnailUrl = track.artworkUrl,
                                isActive = isCurrentMedia,
                                isPlaying = mediaContext.isPlaying,
                                shape = cardShape,
                                thumbnailRatio = 1f,
                                cropToSquare = true,
                            )
                        }

                        // Loading overlay if resolving Apple song
                        if (isResolvingThis) {
                            Surface(
                                shape = cardShape,
                                color = Color.Black.copy(alpha = 0.55f),
                                modifier = Modifier.matchParentSize(),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.matchParentSize(),
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                        }
                    },
                    thumbnailRatio = 1f,
                    thumbnailHeight = cardWidth,
                    modifier =
                        Modifier
                            .focusable()
                            .combinedClickable(
                                onLongClick = {
                                    actionTargetTrack = track
                                },
                                onClick = {
                                    if (track.isLocal) {
                                        scope.launch {
                                            val song = withContext(Dispatchers.IO) {
                                                mediaContext.playerConnection.database.song(track.id).first()
                                            }
                                            if (song != null) {
                                                mediaContext.playerConnection.playQueue(
                                                    SeededInfinityQueue(
                                                        initialItem = song.toMediaItem(),
                                                        preloadItem = null,
                                                        title = sectionTitle,
                                                    ),
                                                )
                                            }
                                        }
                                    } else if (track.isApple) {
                                        // Apple track resolution
                                        if (isResolvingThis || trendingRepository == null) return@combinedClickable
                                        loadingTrackId = track.id
                                        scope.launch {
                                            try {
                                                when (val res = trendingRepository.resolver.resolveAppleTrack(track)) {
                                                    is TrendingResolutionResult.Success -> {
                                                        val song = res.songItem
                                                        mediaContext.playerConnection.playQueue(
                                                            YouTubeQueue(
                                                                endpoint = song.endpoint ?: WatchEndpoint(videoId = song.id),
                                                                preloadItem = song.toMediaMetadata().copy(spotifyTrackId = track.id),
                                                                followAutomixPreview = true,
                                                                useLogin = false,
                                                            ),
                                                        )
                                                    }

                                                    is TrendingResolutionResult.NotFound -> {
                                                        Toast.makeText(
                                                            context,
                                                            context.getString(R.string.could_not_find_song_try_searching),
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                        val query = "${track.title} ${track.artist}".trim()
                                                        mediaContext.navController.navigate(onlineSearchResultRoute(query))
                                                    }
                                                }
                                            } finally {
                                                loadingTrackId = null
                                            }
                                        }
                                    } else if (track.isJioSaavn) {
                                        // JioSaavn track resolution & playback
                                        if (isResolvingThis || trendingRepository == null) return@combinedClickable
                                        loadingTrackId = track.id
                                        scope.launch {
                                            try {
                                                val db = mediaContext.playerConnection.database
                                                val singleJioItem = withContext(Dispatchers.IO) {
                                                    val enc = track.encryptedMediaUrl
                                                    val rawUrl = if (!enc.isNullOrBlank()) {
                                                        JioSaavnDecryptor.decryptMediaUrl(enc)
                                                    } else null
                                                    if (rawUrl.isNullOrBlank()) return@withContext null

                                                    val itemMediaId = if (track.id.startsWith("jiosaavn_")) track.id else "jiosaavn_${track.id}"
                                                    JioSaavnQualityCache.storeRawUrl(itemMediaId, rawUrl)
                                                    val workingTier = JioSaavnQualityCache.getWorkingTier(itemMediaId)
                                                    val streamUrl = JioSaavnDecryptor.getUrlForTier(rawUrl, workingTier)
                                                    val nominalBitrate = if (workingTier.nominalBitrateKbps > 0) workingTier.nominalBitrateKbps * 1000 else 160000

                                                    val itemMetadata = MediaMetadata(
                                                        id = itemMediaId,
                                                        title = track.title,
                                                        artists = listOf(MediaMetadata.Artist(id = null, name = track.artist)),
                                                        duration = track.durationSeconds ?: -1,
                                                        thumbnailUrl = track.artworkUrl,
                                                        explicit = track.explicit,
                                                    )

                                                    db.insert(itemMetadata)
                                                    val formatEntity = FormatEntity(
                                                        id = formatIdForSource(itemMediaId, PlaybackSource.FLAC),
                                                        itag = 0,
                                                        mimeType = "audio/mp4",
                                                        codecs = "mp4a.40.2",
                                                        bitrate = nominalBitrate,
                                                        sampleRate = 44100,
                                                        contentLength = (nominalBitrate.toLong() / 8L) * (track.durationSeconds ?: 200),
                                                        loudnessDb = null,
                                                        playbackUrl = streamUrl,
                                                        bitsPerSample = 16,
                                                    )
                                                    db.upsert(formatEntity)
                                                    db.upsert(formatEntity.copy(id = itemMediaId))

                                                    MediaItem.Builder()
                                                        .setMediaId(itemMediaId)
                                                        .setUri(streamUrl.toUri())
                                                        .setCustomCacheKey(itemMediaId)
                                                        .setTag(itemMetadata)
                                                        .setMediaMetadata(
                                                            androidx.media3.common.MediaMetadata.Builder()
                                                                .setTitle(track.title)
                                                                .setSubtitle(track.artist)
                                                                .setArtist(track.artist)
                                                                .setArtworkUri(track.artworkUrl?.toUri())
                                                                .setIsPlayable(true)
                                                                .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC)
                                                                .build(),
                                                        )
                                                        .build()
                                                }

                                                if (singleJioItem != null) {
                                                    mediaContext.playerConnection.playQueue(
                                                        SeededInfinityQueue(
                                                            initialItem = singleJioItem,
                                                            preloadItem = null,
                                                            title = sectionTitle,
                                                        ),
                                                    )
                                                } else {
                                                    // Fallback to YouTube matching if JioSaavn stream could not be decrypted
                                                    when (val res = trendingRepository.resolver.resolveTrack(track)) {
                                                        is TrendingResolutionResult.Success -> {
                                                            val song = res.songItem
                                                            mediaContext.playerConnection.playQueue(
                                                                YouTubeQueue(
                                                                    endpoint = song.endpoint ?: WatchEndpoint(videoId = song.id),
                                                                    preloadItem = song.toMediaMetadata().copy(spotifyTrackId = track.id),
                                                                    followAutomixPreview = true,
                                                                    useLogin = false,
                                                                ),
                                                            )
                                                        }
                                                        is TrendingResolutionResult.NotFound -> {
                                                            withContext(Dispatchers.Main) {
                                                                Toast.makeText(
                                                                    context,
                                                                    context.getString(R.string.could_not_find_song_try_searching),
                                                                    Toast.LENGTH_SHORT,
                                                                ).show()
                                                                val query = "${track.title} ${track.artist}".trim()
                                                                mediaContext.navController.navigate(onlineSearchResultRoute(query))
                                                            }
                                                        }
                                                    }
                                                }
                                            } finally {
                                                loadingTrackId = null
                                            }
                                        }
                                    } else {
                                        // YouTube / single trending track: start seeded infinity radio from this track
                                        val singleItem = track.youtubeSongItem?.toMediaItem() ?: track.toMediaItem()
                                        mediaContext.playerConnection.playQueue(
                                            SeededInfinityQueue(
                                                initialItem = singleItem,
                                                preloadItem = null,
                                                title = sectionTitle,
                                                seedVideoIdHint = track.youtubeSongItem?.id ?: track.id,
                                            ),
                                        )
                                    }
                                },
                            ),
                )
            }
        }
    }
}

private fun TrendingTrack.toMediaItem(): MediaItem {
    if (youtubeSongItem != null) return youtubeSongItem.toMediaItem()

    if (isJioSaavn && !encryptedMediaUrl.isNullOrBlank()) {
        val rawUrl = JioSaavnDecryptor.decryptMediaUrl(encryptedMediaUrl)
        val itemMediaId = if (id.startsWith("jiosaavn_")) id else "jiosaavn_$id"
        if (!rawUrl.isNullOrBlank()) {
            JioSaavnQualityCache.storeRawUrl(itemMediaId, rawUrl)
            val workingTier = JioSaavnQualityCache.getWorkingTier(itemMediaId)
            val streamUrl = JioSaavnDecryptor.getUrlForTier(rawUrl, workingTier)
            val itemMetadata = MediaMetadata(
                id = itemMediaId,
                title = title,
                artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
                duration = durationSeconds ?: -1,
                thumbnailUrl = artworkUrl,
                explicit = explicit,
            )
            return MediaItem.Builder()
                .setMediaId(itemMediaId)
                .setUri(streamUrl.toUri())
                .setCustomCacheKey(itemMediaId)
                .setTag(itemMetadata)
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(title)
                        .setSubtitle(artist)
                        .setArtist(artist)
                        .setArtworkUri(artworkUrl?.toUri())
                        .setIsPlayable(true)
                        .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC)
                        .build(),
                )
                .build()
        }
    }

    return MediaMetadata(
        id = id,
        title = title,
        artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
        duration = durationSeconds ?: -1,
        thumbnailUrl = artworkUrl,
        explicit = explicit,
    ).toMediaItem()
}
