/*
 * ArchiveTune (2026)
 * Â© Rukamori â€” github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.kyant.backdrop.Backdrop
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AppBarHeight
import moe.rukamori.archivetune.innertube.pages.MoodAndGenres
import moe.rukamori.archivetune.search.SearchDiscoveryUiModel
import moe.rukamori.archivetune.ui.component.LocalGlassBackdrop
import moe.rukamori.archivetune.ui.screens.buildYouTubeBrowseRoute
import moe.rukamori.archivetune.viewmodels.SearchDiscoveryScreenState
import moe.rukamori.archivetune.viewmodels.SearchDiscoveryTab
import moe.rukamori.archivetune.viewmodels.SearchDiscoveryViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    navController: NavController,
    onSearchClick: () -> Unit,
    headerScrollConnection: NestedScrollConnection? = null,
    searchActive: Boolean = false,
    glassBackdrop: Backdrop? = LocalGlassBackdrop.current,
    pureBlack: Boolean = false,
    viewModel: SearchDiscoveryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val recentQueries by RecentSearchStore.queries.collectAsStateWithLifecycle()
    val lazyListState = rememberLazyListState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry
            ?.savedStateHandle
            ?.getStateFlow("scrollToTop", false)
            ?.collectAsStateWithLifecycle()

    LaunchedEffect(context) {
        RecentSearchStore.ensureLoaded(context)
    }

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            lazyListState.animateScrollToItem(0)
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val insetsPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTopPadding = maxOf(insetsPadding.calculateTopPadding(), statusBarTop + AppBarHeight)
    val safeBottomPadding = insetsPadding.calculateBottomPadding() + 48.dp
    val listContentPadding = PaddingValues(
        start = insetsPadding.calculateStartPadding(layoutDirection),
        top = safeTopPadding + 4.dp,
        end = insetsPadding.calculateEndPadding(layoutDirection),
        bottom = safeBottomPadding,
    )

    val runSearchQuery: (String) -> Unit = remember(context, navController) {
        { queryText ->
            val trimmed = queryText.trim()
            if (trimmed.isNotEmpty()) {
                RecentSearchStore.add(context, trimmed)
                navController.navigate(onlineSearchResultRoute(trimmed))
            }
        }
    }

    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(
                        // Attach the shell's floating-header connection here so Search's
                        // scroll/fling writes Search's own header state and can't leak elsewhere.
                        if (headerScrollConnection != null) {
                            Modifier.nestedScroll(headerScrollConnection)
                        } else {
                            Modifier
                        },
                    ),
        ) {
            LazyColumn(
                state = lazyListState,
                contentPadding = listContentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                item(
                    key = "search_field",
                    contentType = "search_field",
                ) {
                    SearchEntryField(
                        onClick = onSearchClick,
                        isFocused = searchActive,
                        glassBackdrop = glassBackdrop,
                        pureBlack = pureBlack,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .then(
                                    if (searchActive) {
                                        Modifier.alpha(0f).clearAndSetSemantics {}
                                    } else {
                                        Modifier
                                    },
                                )
                                .animateItem(),
                    )
                }

                item(
                    key = "search_tabs",
                    contentType = "search_tabs",
                ) {
                    SearchDiscoveryTabs(
                        selectedTab = selectedTab,
                        onTabSelected = viewModel::selectTab,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .animateItem(),
                    )
                }

                when (val currentState = state) {
                    SearchDiscoveryScreenState.Loading -> {
                        item(
                            key = "search_loading",
                            contentType = "search_loading",
                        ) {
                            SearchDiscoveryLoading(modifier = Modifier.animateItem())
                        }
                    }

                    SearchDiscoveryScreenState.Empty -> {
                        item(
                            key = "search_empty",
                            contentType = "search_empty",
                        ) {
                            SearchStateMessage(
                                message = stringResource(R.string.no_results_found),
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    is SearchDiscoveryScreenState.Error -> {
                        item(
                            key = "search_error",
                            contentType = "search_error",
                        ) {
                            val baseMessage = currentState.friendlyTitle ?: stringResource(currentState.messageResId)
                            val fullMessage = if (!currentState.details.isNullOrBlank()) {
                                "$baseMessage\n${currentState.details}"
                            } else {
                                baseMessage
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillParentMaxHeight(0.60f)
                                    .padding(bottom = 24.dp)
                                    .animateItem(),
                                contentAlignment = Alignment.Center,
                            ) {
                                SearchStateMessage(
                                    message = fullMessage,
                                    action = {
                                        Button(
                                            onClick = viewModel::retry,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = SearchTokens.WarmIvory,
                                                contentColor = SearchTokens.DeepInk,
                                            ),
                                        ) {
                                            Text(stringResource(R.string.retry_button))
                                        }
                                    },
                                )
                            }
                        }
                    }

                    is SearchDiscoveryScreenState.Success -> {
                        item(
                            key = "search_tab_content",
                            contentType = "search_tab_content",
                        ) {
                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = {
                                    val movingRight = targetState.ordinal > initialState.ordinal
                                    val enterOffset: (Int) -> Int = { fullWidth ->
                                        if (movingRight) fullWidth / 4 else -fullWidth / 4
                                    }
                                    val exitOffset: (Int) -> Int = { fullWidth ->
                                        if (movingRight) -fullWidth / 5 else fullWidth / 5
                                    }
                                    (
                                        slideInHorizontally(
                                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                            initialOffsetX = enterOffset,
                                        ) + fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing))
                                    ) togetherWith (
                                        slideOutHorizontally(
                                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                                            targetOffsetX = exitOffset,
                                        ) + fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing))
                                    )
                                },
                                label = "SearchDiscoveryTabTransition",
                            ) { activeTab ->
                                when (activeTab) {
                                    SearchDiscoveryTab.EXPLORE -> {
                                        ExploreTabContent(
                                            data = currentState.data,
                                            recentQueries = recentQueries,
                                            navController = navController,
                                            onRecentClick = runSearchQuery,
                                            onRemoveRecent = { q -> RecentSearchStore.remove(context, q) },
                                            onClearRecent = { RecentSearchStore.clear(context) },
                                            onTrendingClick = runSearchQuery,
                                        )
                                    }

                                    SearchDiscoveryTab.SUGGESTIONS -> {
                                        SuggestionsTabContent(
                                            data = currentState.data,
                                            navController = navController,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreTabContent(
    data: SearchDiscoveryUiModel,
    recentQueries: List<String>,
    navController: NavController,
    onRecentClick: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onTrendingClick: (String) -> Unit,
) {
    val quickVibes = remember(data.moodAndGenres, data.suggestedSongs, data.trendingAlbums, data.suggestedArtists) {
        buildQuickVibes(data)
    }
    val trendingTerms = remember(data.suggestedSongs, data.trendingAlbums) {
        buildTrendingTerms(data)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (recentQueries.isNotEmpty()) {
            SearchRecentChipsRow(
                queries = recentQueries,
                onQueryClick = onRecentClick,
                onRemoveQuery = onRemoveRecent,
                onClearAll = onClearRecent,
            )
        }

        if (quickVibes.isNotEmpty()) {
            SearchQuickVibesRow(
                vibes = quickVibes,
                onVibeClick = { mood ->
                    mood.endpoint.browseId.takeIf { it.isNotBlank() }?.let { browseId ->
                        navController.navigate(buildYouTubeBrowseRoute(browseId, mood.endpoint.params))
                    }
                },
            )
        }

        if (trendingTerms.isNotEmpty()) {
            SearchTrendingChipsRow(
                terms = trendingTerms,
                onTermClick = onTrendingClick,
            )
        }

        SearchDiscoverySectionHeader(
            title = stringResource(R.string.mood_and_genres),
        )

        SearchMoodAndGenresGrid(
            data = data,
            navController = navController,
        )

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SuggestionsTabContent(
    data: SearchDiscoveryUiModel,
    navController: NavController,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SuggestedArtistsSection(
            artists = data.suggestedArtists,
            navController = navController,
        )

        TrendingAlbumsSection(
            albums = data.trendingAlbums,
            navController = navController,
        )

        SuggestedSongsSection(
            songs = data.suggestedSongs,
            navController = navController,
        )

        Spacer(Modifier.height(16.dp))
    }
}

private val PreferredQuickVibeKeywords = listOf(
    "chill",
    "party",
    "focus",
    "workout",
    "romance",
    "sleep",
    "commute",
    "feel good",
    "energize",
)

private fun buildQuickVibes(data: SearchDiscoveryUiModel): List<QuickVibeItem> {
    if (data.moodAndGenres.isEmpty()) return emptyList()

    val preferred = buildList<MoodAndGenres.Item> {
        PreferredQuickVibeKeywords.forEach { keyword ->
            val match = data.moodAndGenres.firstOrNull { mood ->
                mood.title.lowercase().contains(keyword) && none { it.endpoint == mood.endpoint && it.title == mood.title }
            }
            if (match != null) add(match)
        }
    }
    val remaining = data.moodAndGenres.filter { mood ->
        preferred.none { it.endpoint == mood.endpoint && it.title == mood.title }
    }
    val selected = (preferred + remaining).take(8)

    val fallbackCovers = buildList<String> {
        data.suggestedSongs.forEach { if (it.thumbnail.isNotBlank()) add(it.thumbnail) }
        data.trendingAlbums.forEach { if (it.thumbnail.isNotBlank()) add(it.thumbnail) }
        data.suggestedArtists.forEach { art -> art.thumbnail?.takeIf { it.isNotBlank() }?.let(::add) }
    }.distinct()

    return selected.mapIndexed { index, mood ->
        val fallback = fallbackCovers.getOrNull(index % fallbackCovers.size.coerceAtLeast(1))
        QuickVibeItem(mood = mood, fallbackArtworkUrl = fallback)
    }
}

private fun buildTrendingTerms(data: SearchDiscoveryUiModel): List<String> {
    val raw = buildList<String> {
        data.suggestedSongs.forEach { add(it.title) }
        data.trendingAlbums.forEach { add(it.title) }
    }
    return raw
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= 28 }
        .distinctBy { it.lowercase() }
        .take(8)
}
