/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.constants.AlbumFilter
import moe.rukamori.archivetune.constants.AlbumFilterKey
import moe.rukamori.archivetune.constants.AlbumSortDescendingKey
import moe.rukamori.archivetune.constants.AlbumSortType
import moe.rukamori.archivetune.constants.AlbumSortTypeKey
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.LikeSource
import moe.rukamori.archivetune.constants.YtmSyncKey
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibraryAlbumsViewModel

internal data class DerivedAlbumItem(
    val key: String,
    val albumId: String?,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
)

@Composable
fun LibraryAlbumsScreen(
    navController: NavController,
    onDeselect: () -> Unit,
    viewModel: LibraryAlbumsViewModel = hiltViewModel(),
) {
    LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current

    var filter by rememberEnumPreference(AlbumFilterKey, AlbumFilter.LIKED)
    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            AlbumSortTypeKey,
            AlbumSortType.CREATE_DATE,
        )
    val (sortDescending, onSortDescendingChange) = rememberPreference(AlbumSortDescendingKey, true)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)

    var isGridView by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        if (ytmSync) {
            withContext(Dispatchers.IO) {
                viewModel.sync()
            }
        }
    }

    val albums by viewModel.allAlbums.collectAsStateWithLifecycle()
    val likedSongs by database.likedSongsByCreateDateAsc(LikeSource.YTM).collectAsState(initial = emptyList())
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

    val featuredAlbum = albums.firstOrNull()

    val filteredAlbums =
        remember(albums, hideExplicit) {
            if (hideExplicit) albums.filter { !it.album.explicit } else albums
        }

    // Auto-derive albums from liked songs metadata when no albums are explicitly saved (zero DB schema change).
    val derivedAlbums =
        remember(filteredAlbums, likedSongs) {
            if (filteredAlbums.isNotEmpty()) {
                emptyList()
            } else {
                likedSongs.asReversed()
                    .mapNotNull { song ->
                        val title = song.song.albumName?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                        val albumId = song.song.albumId?.takeIf(String::isNotBlank)
                        val key = albumId ?: title.lowercase()
                        DerivedAlbumItem(
                            key = key,
                            albumId = albumId,
                            title = title,
                            artist = song.artists.joinToString(", ") { it.name },
                            thumbnailUrl = song.song.thumbnailUrl?.takeIf(String::isNotBlank),
                        )
                    }
                    .distinctBy { it.key }
            }
        }

    val bottomInset = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.sync() },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AlbumsControlsRow(
                filter = filter,
                sortType = sortType,
                sortDescending = sortDescending,
                isGridView = isGridView,
                onFilterChange = { filter = it },
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                onViewModeChange = { isGridView = it },
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomInset + 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (featuredAlbum != null) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = KEY_FEATURED_ALBUM_CARD) {
                            FeaturedAlbumCard(
                                album = featuredAlbum,
                                navController = navController,
                            )
                        }
                    }

                    when {
                        filteredAlbums.isNotEmpty() -> {
                            itemsIndexed(
                                items = filteredAlbums,
                                key = { _, it -> it.id },
                                contentType = { _, _ -> CONTENT_TYPE_ALBUM_GRID_ITEM },
                            ) { idx, album ->
                                AlbumGridItem(
                                    album = album,
                                    navController = navController,
                                    modifier =
                                        Modifier
                                            .animateItem()
                                            .staggeredLibraryReveal(index = idx, key = "alb_g_${album.id}"),
                                )
                            }
                        }

                        derivedAlbums.isNotEmpty() -> {
                            itemsIndexed(
                                items = derivedAlbums,
                                key = { _, it -> "derived_${it.key}" },
                            ) { idx, derived ->
                                DerivedAlbumGridCard(
                                    album = derived,
                                    onClick = {
                                        derived.albumId?.let { id -> navController.navigate("album/$id") }
                                    },
                                    modifier =
                                        Modifier
                                            .animateItem()
                                            .staggeredLibraryReveal(index = idx, key = "alb_d_${derived.key}"),
                                )
                            }
                        }

                        else -> {
                            item(span = { GridItemSpan(maxLineSpan) }, key = KEY_EMPTY_ALBUMS_GRID) {
                                AlbumsEmptySection()
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
                    verticalArrangement = Arrangement.Top,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        filteredAlbums.isNotEmpty() -> {
                            itemsIndexed(
                                items = filteredAlbums,
                                key = { _, it -> it.id },
                                contentType = { _, _ -> CONTENT_TYPE_ALBUM_LIST_ITEM },
                            ) { idx, album ->
                                AlbumListRow(
                                    album = album,
                                    navController = navController,
                                    modifier =
                                        Modifier
                                            .animateItem()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .staggeredLibraryReveal(index = idx, key = "alb_l_${album.id}"),
                                )
                            }
                        }

                        derivedAlbums.isNotEmpty() -> {
                            itemsIndexed(
                                items = derivedAlbums,
                                key = { _, it -> "derived_list_${it.key}" },
                            ) { idx, derived ->
                                DerivedAlbumListRow(
                                    album = derived,
                                    showDivider = idx < derivedAlbums.lastIndex,
                                    onClick = {
                                        derived.albumId?.let { id -> navController.navigate("album/$id") }
                                    },
                                    modifier =
                                        Modifier
                                            .animateItem()
                                            .staggeredLibraryReveal(index = idx, key = "alb_dl_${derived.key}"),
                                )
                            }
                        }

                        else -> {
                            item(key = KEY_EMPTY_ALBUMS_LIST) {
                                AlbumsEmptySection()
                            }
                        }
                    }
                }
            }
        }
    }
}
