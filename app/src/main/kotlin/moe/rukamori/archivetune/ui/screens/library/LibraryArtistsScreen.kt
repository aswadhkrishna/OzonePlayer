/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.ArtistFilter
import moe.rukamori.archivetune.constants.ArtistFilterKey
import moe.rukamori.archivetune.constants.ArtistSongSortType
import moe.rukamori.archivetune.constants.ArtistSortDescendingKey
import moe.rukamori.archivetune.constants.ArtistSortType
import moe.rukamori.archivetune.constants.ArtistSortTypeKey
import moe.rukamori.archivetune.constants.YtmSyncKey
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.LibraryEmptyState
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.menu.ArtistMenu
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibraryArtistsViewModel

@Composable
fun LibraryArtistsScreen(
    navController: NavController,
    onDeselect: () -> Unit,
    viewModel: LibraryArtistsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current

    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            ArtistSortTypeKey,
            ArtistSortType.CREATE_DATE,
        )
    val (sortDescending, onSortDescendingChange) = rememberPreference(ArtistSortDescendingKey, true)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)

    var filter by rememberEnumPreference(ArtistFilterKey, ArtistFilter.LIKED)

    LaunchedEffect(Unit) {
        if (ytmSync) {
            withContext(Dispatchers.IO) {
                viewModel.sync()
            }
        }
    }

    val artists by viewModel.allArtists.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

    val topArtist = artists.firstOrNull()

    val uiState =
        LibraryArtistsUiState(
            list = artists,
            isRefreshing = isRefreshing,
            sortType = sortType,
            sortDescending = sortDescending,
            filter = filter,
        )

    val events =
        remember(
            coroutineScope,
            database,
            playerConnection,
            menuState,
            navController,
            viewModel,
            onSortTypeChange,
            onSortDescendingChange,
        ) {
            LibraryArtistsEvents(
                onRefresh = { viewModel.sync() },
                onSort = { type ->
                    onSortTypeChange(type)
                    if (type == ArtistSortType.NAME) onSortDescendingChange(false)
                },
                onSortDescendingChange = onSortDescendingChange,
                onFilterToggle = {
                    filter = if (filter == ArtistFilter.LIKED) ArtistFilter.LIBRARY else ArtistFilter.LIKED
                },
                onPlay = { artistWrapper ->
                    coroutineScope.launch {
                        val songs =
                            database
                                .artistSongs(
                                    artistWrapper.id,
                                    ArtistSongSortType.CREATE_DATE,
                                    true,
                                ).first()
                                .map { it.toMediaItem() }
                        if (songs.isNotEmpty()) {
                            playerConnection?.playQueue(
                                ListQueue(
                                    title = artistWrapper.artist.name,
                                    items = songs,
                                ),
                            )
                        }
                    }
                },
                onOpen = { artistWrapper ->
                    navController.navigate("artist/${artistWrapper.artist.id}")
                },
                onMenu = { artistWrapper ->
                    menuState.show {
                        ArtistMenu(
                            originalArtist = artistWrapper,
                            coroutineScope = coroutineScope,
                            onDismiss = menuState::dismiss,
                        )
                    }
                },
            )
        }

    val bottomInset = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()

    ExpressivePullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = events.onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomInset + 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Single compact full-width Top Artist editorial sleeve (no useless "N total" box)
            if (topArtist != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = KEY_SPOTLIGHT_ROW) {
                    SpotlightSection(
                        topArtist = topArtist,
                        totalArtistsCount = uiState.list.size,
                        onOpenTopArtist = { events.onOpen(topArtist) },
                        onPlayTopArtist = { events.onPlay(topArtist) },
                        onMenuTopArtist = { events.onMenu(topArtist) },
                        onFilterToggle = events.onFilterToggle,
                        modifier = Modifier.staggeredLibraryReveal(index = 0, key = "artist_spotlight"),
                    )
                }
            }

            // Compact 40.dp toolbar row
            item(span = { GridItemSpan(maxLineSpan) }, key = KEY_SUB_HEADER) {
                SortFilterBar(
                    sortType = uiState.sortType,
                    sortDescending = uiState.sortDescending,
                    filter = uiState.filter,
                    onSortTypeChange = events.onSort,
                    onSortDescendingChange = events.onSortDescendingChange,
                    onFilterToggle = events.onFilterToggle,
                )
            }

            // 3-column circular portrait gallery
            if (uiState.list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = KEY_EMPTY_ARTISTS) {
                    LibraryEmptyState(
                        iconRes = R.drawable.person,
                        titleRes = R.string.no_results_found,
                        subtitleRes = R.string.library_artists_subtitle,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                itemsIndexed(
                    items = uiState.list,
                    key = { _, it -> it.id },
                    contentType = { _, _ -> CONTENT_TYPE_ARTIST_ITEM },
                ) { idx, artistWrapper ->
                    ArtistGridCard(
                        artistWrapper = artistWrapper,
                        onClick = { events.onOpen(artistWrapper) },
                        onLongClick = { events.onMenu(artistWrapper) },
                        onPlayClick = { events.onPlay(artistWrapper) },
                        modifier =
                            Modifier
                                .animateItem()
                                .staggeredLibraryReveal(index = idx, key = "art_card_${artistWrapper.id}"),
                    )
                }
            }

            // Show extra artists shelf only when distinct artists exist beyond the top 6
            val extraArtists = if (uiState.list.size > 6) uiState.list.drop(6) else emptyList()
            if (extraArtists.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = KEY_RECENT_ARTISTS_HEADER) {
                    Text(
                        text = stringResource(R.string.recently_played_artists),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = LibraryTokens.PrimaryText,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = KEY_RECENT_ARTISTS_ROW) {
                    RecentArtistsRow(
                        artists = extraArtists,
                        onArtistClick = { events.onOpen(it) },
                    )
                }
            }
        }
    }
}
