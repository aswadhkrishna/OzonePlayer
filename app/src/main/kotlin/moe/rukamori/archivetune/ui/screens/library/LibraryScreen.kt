/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalMarqueeEnabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AppBarHeight
import moe.rukamori.archivetune.constants.ChipSortTypeKey
import moe.rukamori.archivetune.constants.LibraryFilter
import moe.rukamori.archivetune.constants.ShowSpotifyPlaylistsKey
import moe.rukamori.archivetune.constants.ShowTagsInLibraryKey
import moe.rukamori.archivetune.db.entities.TagEntity
import moe.rukamori.archivetune.external.subsonic.SubsonicRepositoryLocator
import moe.rukamori.archivetune.spotify.SpotifyAccountViewModel
import moe.rukamori.archivetune.ui.component.TagsManagementDialog
import moe.rukamori.archivetune.ui.haptics.rememberOzoneHaptics
import moe.rukamori.archivetune.ui.screens.external.SubsonicLibraryScreen
import moe.rukamori.archivetune.ui.theme.ozoneClickable
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
fun LibraryScreen(
    navController: NavController,
    spotifyAccountViewModel: SpotifyAccountViewModel = hiltViewModel(),
) {
    val defaultFilter by rememberEnumPreference(ChipSortTypeKey, LibraryFilter.LIBRARY)
    val database = LocalDatabase.current
    val (selectedTagIds, onSelectedTagIdsChange) = rememberPlaylistTagFilterState(database)
    val allTags by database.allTags().collectAsState(initial = emptyList())
    val (showTagsInLibrary) = rememberPreference(ShowTagsInLibraryKey, defaultValue = true)
    val (showSpotifyPlaylists) = rememberPreference(ShowSpotifyPlaylistsKey, defaultValue = true)
    var showTagsManagementDialog by rememberSaveable { mutableStateOf(false) }
    val spotifyState by spotifyAccountViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val subsonicRepo = remember(context) { SubsonicRepositoryLocator.get(context) }
    val subsonicState by subsonicRepo.connectionState.collectAsStateWithLifecycle()
    val activeSelectedTagIds = if (showTagsInLibrary) selectedTagIds else emptySet()
    val libraryFilters =
        remember(showSpotifyPlaylists, subsonicState.isActive) {
            buildList {
                add(LibraryFilter.LIBRARY)
                add(LibraryFilter.PLAYLISTS)
                if (showSpotifyPlaylists) {
                    add(LibraryFilter.SPOTIFY)
                }
                if (subsonicState.isActive) {
                    add(LibraryFilter.SOURCES)
                }
                add(LibraryFilter.SONGS)
                add(LibraryFilter.ARTISTS)
                add(LibraryFilter.ALBUMS)
            }
        }

    if (showTagsManagementDialog) {
        TagsManagementDialog(
            onDismiss = { showTagsManagementDialog = false },
        )
    }

    val pagerState =
        rememberPagerState(
            initialPage = libraryFilters.indexOf(defaultFilter).takeIf { it >= 0 } ?: 0,
        ) { libraryFilters.size }

    val coroutineScope = rememberCoroutineScope()

    val currentFilter = libraryFilters.getOrElse(pagerState.currentPage) { LibraryFilter.LIBRARY }

    val density = LocalDensity.current
    val headerState = rememberLibraryCollapsingHeaderState(LibraryHeaderHeight)

    CompositionLocalProvider(LocalMarqueeEnabled provides false) {
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = AppBarHeight)
                        .nestedScroll(headerState.nestedScrollConnection),
            ) {
                LibraryCollapsingHeader(currentFilter = currentFilter, state = headerState)

                LaunchedEffect(defaultFilter, libraryFilters) {
                    val selectedFilter = defaultFilter.takeIf { it in libraryFilters } ?: LibraryFilter.LIBRARY
                    val selectedPage = libraryFilters.indexOf(selectedFilter).takeIf { it >= 0 } ?: 0
                    if (pagerState.currentPage != selectedPage) {
                        pagerState.scrollToPage(selectedPage)
                    }
                }

                LaunchedEffect(pagerState.currentPage) {
                    headerState.reset()
                }

                if (currentFilter == LibraryFilter.PLAYLISTS) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .clickable { navController.navigate("local_songs") },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.storage),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.local_songs_pill),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .clickable { navController.navigate("auto_playlist/downloaded") },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.offline),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.downloads_pill),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                LibraryMinimalTabBar(
                    selected = currentFilter,
                    filters = libraryFilters,
                    onSelected = { filter ->
                        val page = libraryFilters.indexOf(filter)
                        if (page >= 0) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(page)
                            }
                        }
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 10.dp),
                )

                HorizontalPager(
                    state = pagerState,
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                ) { page ->
                    when (libraryFilters.getOrElse(page) { LibraryFilter.LIBRARY }) {
                        LibraryFilter.LIBRARY -> {
                            LibraryMixScreen(
                                navController = navController,
                                filterContent =
                                    if (showTagsInLibrary) {
                                        {
                                            PlaylistTagFilterRow(
                                                tags = allTags,
                                                selectedTagIds = selectedTagIds,
                                                onSelectedTagIdsChange = onSelectedTagIdsChange,
                                                onManageTagsClick = { showTagsManagementDialog = true },
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                selectedTagIds = activeSelectedTagIds,
                                onTabSelected = { targetFilter ->
                                    coroutineScope.launch {
                                        val targetPage = libraryFilters.indexOf(targetFilter)
                                        pagerState.animateScrollToPage(targetPage.takeIf { it >= 0 } ?: 0)
                                    }
                                },
                            )
                        }

                        LibraryFilter.PLAYLISTS -> {
                            LibraryPlaylistsScreen(
                                navController = navController,
                                filterContent =
                                    if (showTagsInLibrary) {
                                        {
                                            PlaylistTagFilterRow(
                                                tags = allTags,
                                                selectedTagIds = selectedTagIds,
                                                onSelectedTagIdsChange = onSelectedTagIdsChange,
                                                onManageTagsClick = { showTagsManagementDialog = true },
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                selectedTagIds = activeSelectedTagIds,
                            )
                        }

                        LibraryFilter.SPOTIFY -> {
                            LibrarySpotifyPlaylistsScreen(navController = navController)
                        }

                        LibraryFilter.SOURCES -> {
                            SubsonicLibraryScreen(navController = navController)
                        }

                        LibraryFilter.SONGS -> {
                            LibrarySongsScreen(
                                navController = navController,
                                onDeselect = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(0)
                                    }
                                },
                            )
                        }

                        LibraryFilter.ARTISTS -> {
                            LibraryArtistsScreen(
                                navController = navController,
                                onDeselect = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(0)
                                    }
                                },
                            )
                        }

                        LibraryFilter.ALBUMS -> {
                            LibraryAlbumsScreen(
                                navController = navController,
                                onDeselect = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(0)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistTagFilterRow(
    tags: List<TagEntity>,
    selectedTagIds: Set<String>,
    onSelectedTagIdsChange: (Set<String>) -> Unit,
    onManageTagsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "all_playlist_tags", contentType = "playlist_tag_filter_action") {
            PlaylistTagFilterChip(
                label = stringResource(R.string.filter_all),
                selected = selectedTagIds.isEmpty(),
                iconRes = R.drawable.filter_alt,
                onClick = { onSelectedTagIdsChange(emptySet()) },
            )
        }

        items(
            items = tags,
            key = TagEntity::id,
            contentType = { "playlist_tag_filter" },
        ) { tag ->
            PlaylistTagFilterChip(
                label = tag.name,
                selected = tag.id in selectedTagIds,
                accentColor =
                    remember(tag.color) {
                        runCatching { Color(tag.color.toColorInt()) }.getOrDefault(Color.Unspecified)
                    },
                onClick = {
                    val nextSelection =
                        if (tag.id in selectedTagIds) {
                            selectedTagIds - tag.id
                        } else {
                            selectedTagIds + tag.id
                        }
                    onSelectedTagIdsChange(nextSelection)
                },
            )
        }

        item(key = "manage_playlist_tags", contentType = "playlist_tag_filter_action") {
            PlaylistTagFilterChip(
                label = stringResource(R.string.manage_tags),
                selected = false,
                iconRes = R.drawable.add,
                onClick = onManageTagsClick,
            )
        }
    }
}

@Composable
private fun PlaylistTagFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val resolvedAccentColor =
        if (accentColor == Color.Unspecified) {
            MaterialTheme.colorScheme.primary
        } else {
            accentColor
        }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue =
            if (isPressed) {
                0.92f
            } else if (selected) {
                1.05f
            } else {
                1.0f
            },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "PlaylistTagFilterChipScale",
    )
    val containerColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "PlaylistTagFilterChipContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "PlaylistTagFilterChipContentColor",
    )

    Row(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.heightIn(min = 48.dp)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                ).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else {
            Box(
                modifier =
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (selected) contentColor else resolvedAccentColor),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
        )
    }
}

private val LibraryHeaderHeight = 46.dp
private val LibraryEditorialPrimary = Color(0xFFF5F4F2)
private val LibraryEditorialIvory = Color(0xFFF5F3EE)
private val LibraryEditorialMuted = Color(0xFF9A9FA9)

@Composable
private fun LibraryMinimalTabBar(
    selected: LibraryFilter,
    filters: List<LibraryFilter>,
    onSelected: (LibraryFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val haptics = rememberOzoneHaptics()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val activeColor = if (isDark) LibraryEditorialPrimary else MaterialTheme.colorScheme.onBackground
    val indicatorColor = if (isDark) LibraryEditorialIvory else MaterialTheme.colorScheme.onBackground

    LaunchedEffect(selected, filters) {
        val index = filters.indexOf(selected)
        if (index >= 0) {
            listState.animateScrollToItem(index)
        }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        items(
            items = filters,
            key = { it.name },
            contentType = { "library_minimal_tab" },
        ) { filter ->
            val isSelected = filter == selected
            val indicatorFraction by animateFloatAsState(
                targetValue = if (isSelected) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                label = "LibraryTabIndicator",
            )
            val label =
                when (filter) {
                    LibraryFilter.LIBRARY -> stringResource(R.string.filter_library)
                    LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
                    LibraryFilter.SPOTIFY -> stringResource(R.string.spotify_playlists)
                    LibraryFilter.SOURCES -> stringResource(R.string.filter_sources)
                    LibraryFilter.SONGS -> stringResource(R.string.songs)
                    LibraryFilter.ARTISTS -> stringResource(R.string.artists)
                    LibraryFilter.ALBUMS -> stringResource(R.string.albums)
                }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier
                        .width(IntrinsicSize.Max)
                        .clip(CircleShape)
                        .ozoneClickable(pressedScale = 0.96f) {
                            haptics.click()
                            onSelected(filter)
                        }.padding(vertical = 4.dp),
            ) {
                Text(
                    text = label,
                    fontSize = 14.5.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) activeColor else LibraryEditorialMuted,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .graphicsLayer {
                                scaleX = indicatorFraction
                                alpha = indicatorFraction
                            }.clip(CircleShape)
                            .background(indicatorColor),
                )
            }
        }
    }
}

@Stable
private class LibraryCollapsingHeaderState(
    private val maxHeaderOffsetPx: Float,
) {
    var headerOffsetPx by mutableFloatStateOf(0f)
        private set

    val progress: Float
        get() = 1f + (headerOffsetPx / maxHeaderOffsetPx)

    val nestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val delta = available.y
                // Scrolling down the page (dragging finger up, delta < 0): collapse header first
                if (delta < 0) {
                    val newOffset = headerOffsetPx + delta
                    val oldOffset = headerOffsetPx
                    headerOffsetPx = newOffset.coerceIn(-maxHeaderOffsetPx, 0f)
                    val consumedY = headerOffsetPx - oldOffset
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val delta = available.y
                // Scrolling up the page (dragging finger down, delta > 0): expand header ONLY if list is at top
                if (delta > 0) {
                    val newOffset = headerOffsetPx + delta
                    val oldOffset = headerOffsetPx
                    headerOffsetPx = newOffset.coerceIn(-maxHeaderOffsetPx, 0f)
                    val consumedY = headerOffsetPx - oldOffset
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }
        }

    fun reset() {
        headerOffsetPx = 0f
    }
}

@Composable
private fun rememberLibraryCollapsingHeaderState(maxHeaderHeight: Dp): LibraryCollapsingHeaderState {
    val density = LocalDensity.current
    val maxHeaderOffsetPx = with(density) { maxHeaderHeight.toPx() }
    return remember(maxHeaderOffsetPx) {
        LibraryCollapsingHeaderState(maxHeaderOffsetPx = maxHeaderOffsetPx)
    }
}

@Composable
private fun LibraryCollapsingHeader(
    currentFilter: LibraryFilter,
    state: LibraryCollapsingHeaderState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val headerHeight = LibraryHeaderHeight + with(density) { state.headerOffsetPx.toDp() }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val headerTitle =
        when (currentFilter) {
            LibraryFilter.LIBRARY -> stringResource(R.string.filter_library)
            LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
            LibraryFilter.SPOTIFY -> stringResource(R.string.spotify_playlists)
            LibraryFilter.SOURCES -> stringResource(R.string.subsonic_library_title)
            LibraryFilter.SONGS -> stringResource(R.string.songs)
            LibraryFilter.ARTISTS -> stringResource(R.string.artists)
            LibraryFilter.ALBUMS -> stringResource(R.string.albums)
            else -> stringResource(R.string.filter_library)
        }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(headerHeight)
                .clipToBounds()
                .graphicsLayer { alpha = state.progress }
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = headerTitle,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = if (isDark) LibraryEditorialPrimary else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}
