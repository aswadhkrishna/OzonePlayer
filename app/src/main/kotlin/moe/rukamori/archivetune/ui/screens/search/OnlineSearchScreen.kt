/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.innertube.models.*
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.component.YouTubeListItem
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.menu.*
import moe.rukamori.archivetune.viewmodels.OnlineSearchSuggestionViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnlineSearchScreen(
    query: String,
    onQueryChange: (TextFieldValue) -> Unit,
    navController: NavController,
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit,
    pureBlack: Boolean,
    viewModel: OnlineSearchSuggestionViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val haptics = rememberOzoneHaptics()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val coroutineScope = rememberCoroutineScope()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle()
    val recentQueries by RecentSearchStore.queries.collectAsStateWithLifecycle()
    val selectedQuickFilter by SearchQuickFilterBridge.selectedFilter.collectAsStateWithLifecycle()

    val lazyListState = rememberLazyListState()

    LaunchedEffect(context) {
        RecentSearchStore.ensureLoaded(context)
    }

    LaunchedEffect(Unit) {
        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
            .drop(1)
            .collect {
                keyboardController?.hide()
            }
    }

    LaunchedEffect(query) {
        viewModel.updateQuery(query)
    }

    val distinctResultItems = remember(viewState.items) { viewState.items.distinctBy { it.id } }

    val onSearchResultClick: (YTItem) -> Unit =
        remember(mediaMetadata, playerConnection, navController, onDismiss) {
            { item ->
                when (item) {
                    is SongItem -> {
                        if (item.id == mediaMetadata?.id) {
                            playerConnection.player.togglePlayPause()
                        } else {
                            playerConnection.playQueue(
                                YouTubeQueue.radio(item.toMediaMetadata()),
                            )
                            onDismiss()
                        }
                    }

                    is AlbumItem -> {
                        navController.navigate("album/${item.id}")
                        onDismiss()
                    }

                    is ArtistItem -> {
                        navController.navigate("artist/${item.id}")
                        onDismiss()
                    }

                    is PlaylistItem -> {
                        navController.navigate("online_playlist/${item.id}")
                        onDismiss()
                    }
                }
            }
        }

    val onSearchResultMenuClick: (YTItem) -> Unit =
        remember(menuState, navController, coroutineScope, onDismiss) {
            { item ->
                menuState.show {
                    when (item) {
                        is SongItem -> {
                            YouTubeSongMenu(
                                song = item,
                                navController = navController,
                                onDismiss = {
                                    menuState.dismiss()
                                    onDismiss()
                                },
                            )
                        }

                        is AlbumItem -> {
                            YouTubeAlbumMenu(
                                albumItem = item,
                                navController = navController,
                                onDismiss = {
                                    menuState.dismiss()
                                    onDismiss()
                                },
                            )
                        }

                        is ArtistItem -> {
                            YouTubeArtistMenu(
                                artist = item,
                                onDismiss = {
                                    menuState.dismiss()
                                    onDismiss()
                                },
                            )
                        }

                        is PlaylistItem -> {
                            YouTubePlaylistMenu(
                                playlist = item,
                                coroutineScope = coroutineScope,
                                onDismiss = {
                                    menuState.dismiss()
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
        }

    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = lazyListState,
                contentPadding =
                    PaddingValues(
                        top = 12.dp,
                        bottom =
                            WindowInsets.systemBars
                                .only(WindowInsetsSides.Bottom)
                                .asPaddingValues()
                                .calculateBottomPadding() + 28.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(SearchRowSpacing),
                modifier =
                    Modifier
                        .widthIn(max = SearchContentMaxWidth)
                        .fillMaxSize(),
            ) {
                if (query.isBlank()) {
                    if (recentQueries.isNotEmpty()) {
                        item(
                            key = "overlay_recent_chips",
                            contentType = "recent_chips",
                        ) {
                            SearchRecentChipsRow(
                                queries = recentQueries,
                                onQueryClick = { q ->
                                    RecentSearchStore.add(context, q)
                                    onSearch(q)
                                    onDismiss()
                                },
                                onRemoveQuery = { q -> RecentSearchStore.remove(context, q) },
                                onClearAll = { RecentSearchStore.clear(context) },
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }

                    item(
                        key = "overlay_quick_filters",
                        contentType = "quick_filters",
                    ) {
                        SearchQuickFiltersRow(
                            selectedFilter = selectedQuickFilter,
                            onToggleFilter = SearchQuickFilterBridge::toggleFilter,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }

                onlineSearchSuggestions(
                    history = viewState.history,
                    suggestions = viewState.suggestions,
                    pureBlack = pureBlack,
                    onSearch = onSearch,
                    onDismiss = onDismiss,
                    onDeleteHistory = viewModel::deleteHistory,
                    onQueryChange = onQueryChange,
                )

                if (viewState.items.isNotEmpty()) {
                    item(
                        key = "top_results_header",
                        contentType = "section_header",
                    ) {
                        SearchSectionHeader(
                            title = stringResource(R.string.top_results),
                            pureBlack = pureBlack,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                items(
                    items = distinctResultItems,
                    key = { item -> "item_${item.id}" },
                    contentType = { item -> item::class },
                ) { item ->
                    val isActive =
                        when (item) {
                            is SongItem -> mediaMetadata?.id == item.id
                            is AlbumItem -> mediaMetadata?.album?.id == item.id
                            else -> false
                        }
                    OnlineSearchResultRow(
                        item = item,
                        isActive = isActive,
                        isPlaying = isPlaying,
                        onClick = { onSearchResultClick(item) },
                        onMenuClick = { onSearchResultMenuClick(item) },
                    )
                }
            }
        }
    }
}

private val SearchContentMaxWidth = 720.dp
private val SearchRowSpacing = 2.dp
