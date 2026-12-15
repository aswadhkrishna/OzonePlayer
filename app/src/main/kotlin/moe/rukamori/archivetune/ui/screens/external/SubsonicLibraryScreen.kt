/*
 * Ozone Player (2026)
 * Minimalist Subsonic / OpenSubsonic / Navidrome library browser for LibraryFilter.SOURCES.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.external

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import moe.rukamori.archivetune.ui.component.GlassDefaults
import moe.rukamori.archivetune.ui.component.GlassScaffold
import moe.rukamori.archivetune.ui.utils.backToMain
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.external.ExternalAlbum
import moe.rukamori.archivetune.external.ExternalArtist
import moe.rukamori.archivetune.external.ExternalPlaylist
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.ExternalTrack
import moe.rukamori.archivetune.external.subsonic.SubsonicRepositoryLocator
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.utils.makeTimeString
import moe.rukamori.archivetune.designsystem.R as DesignR

private val PoppinsFamily = FontFamily(Font(DesignR.font.poppins))
private val RowSurfaceDark = Color(0xFF14161B)
private val EmeraldOk = Color(0xFF00E676)

private enum class SubsonicTab(val label: String) {
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists"),
    SEARCH("Search"),
}

private enum class SubsonicAlbumSort(val apiType: String, val label: String) {
    NEWEST("newest", "Newest"),
    RECENT("recent", "Recent"),
    FREQUENT("frequent", "Frequent"),
    ALPHABETICAL("alphabeticalByName", "A–Z"),
}

private sealed interface SubsonicDrilldown {
    data class Album(val album: ExternalAlbum) : SubsonicDrilldown
    data class Artist(val artist: ExternalArtist) : SubsonicDrilldown
    data class Playlist(val playlist: ExternalPlaylist) : SubsonicDrilldown
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubsonicLibraryScaffoldScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val repository = remember(context) { SubsonicRepositoryLocator.get(context) }
    val state by repository.connectionState.collectAsStateWithLifecycle()

    GlassScaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.effectiveLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    moe.rukamori.archivetune.ui.component.IconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.back_button_desc),
                        )
                    }
                },
                colors = GlassDefaults.topAppBarColors(),
            )
        },
    ) { innerPadding ->
        SubsonicLibraryScreen(
            navController = navController,
            modifier = Modifier
                .padding(top = innerPadding.calculateTopPadding())
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)),
        )
    }
}

@Composable
fun SubsonicLibraryScreen(
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember(context) { SubsonicRepositoryLocator.get(context) }
    val connectionState by repository.connectionState.collectAsStateWithLifecycle()
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val isDark = isSystemInDarkTheme()

    var selectedTab by rememberSaveable { mutableStateOf(SubsonicTab.ALBUMS) }
    var albumSort by rememberSaveable { mutableStateOf(SubsonicAlbumSort.NEWEST) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var albums by remember { mutableStateOf<List<ExternalAlbum>>(emptyList()) }
    var artists by remember { mutableStateOf<List<ExternalArtist>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<ExternalPlaylist>>(emptyList()) }
    var searchTracks by remember { mutableStateOf<List<ExternalTrack>>(emptyList()) }
    var searchAlbums by remember { mutableStateOf<List<ExternalAlbum>>(emptyList()) }

    var drilldown by remember { mutableStateOf<SubsonicDrilldown?>(null) }
    var drilldownTracks by remember { mutableStateOf<List<ExternalTrack>>(emptyList()) }
    var drilldownAlbums by remember { mutableStateOf<List<ExternalAlbum>>(emptyList()) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableStateOf(0) }

    val rowContainerColor = if (isDark) RowSurfaceDark else MaterialTheme.colorScheme.surfaceContainerLow
    val hairlineBorderColor = if (isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    LaunchedEffect(connectionState.isActive, selectedTab, albumSort, refreshNonce) {
        if (!connectionState.isActive || drilldown != null) return@LaunchedEffect
        isLoading = true
        errorMessage = null
        when (selectedTab) {
            SubsonicTab.ALBUMS -> {
                repository.getAlbums(type = albumSort.apiType, size = 50, offset = 0)
                    .onSuccess { albums = it }
                    .onFailure { errorMessage = it.message }
            }
            SubsonicTab.ARTISTS -> {
                repository.getArtists()
                    .onSuccess { artists = it }
                    .onFailure { errorMessage = it.message }
            }
            SubsonicTab.PLAYLISTS -> {
                repository.getPlaylists()
                    .onSuccess { playlists = it }
                    .onFailure { errorMessage = it.message }
            }
            SubsonicTab.SEARCH -> {
                if (searchQuery.isNotBlank()) {
                    repository.search(searchQuery.trim(), count = 30)
                        .onSuccess {
                            searchTracks = it.tracks
                            searchAlbums = it.albums
                        }
                        .onFailure { errorMessage = it.message }
                }
            }
        }
        isLoading = false
    }

    LaunchedEffect(drilldown) {
        val current = drilldown ?: return@LaunchedEffect
        isLoading = true
        errorMessage = null
        when (current) {
            is SubsonicDrilldown.Album -> {
                repository.getAlbumTracks(current.album.id)
                    .onSuccess { (_, tracks) -> drilldownTracks = tracks }
                    .onFailure { errorMessage = it.message }
            }
            is SubsonicDrilldown.Artist -> {
                repository.getArtistAlbums(current.artist.id)
                    .onSuccess { (_, artistAlbums) -> drilldownAlbums = artistAlbums }
                    .onFailure { errorMessage = it.message }
            }
            is SubsonicDrilldown.Playlist -> {
                repository.getPlaylistTracks(current.playlist.id)
                    .onSuccess { (_, tracks) -> drilldownTracks = tracks }
                    .onFailure { errorMessage = it.message }
            }
        }
        isLoading = false
    }

    val playTracks: (String, List<ExternalTrack>, Int) -> Unit = { queueTitle, list, index ->
        if (playerConnection != null && list.isNotEmpty()) {
            val mediaItems = list.map(repository::toMediaItem)
            playerConnection.playQueue(
                ListQueue(
                    title = queueTitle,
                    items = mediaItems,
                    startIndex = index.coerceIn(mediaItems.indices),
                ),
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Minimalist server status strip + settings shortcut
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = rowContainerColor,
                border = BorderStroke(1.dp, hairlineBorderColor),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .clickable { navController.navigate("settings/external_sources") },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (connectionState.isActive) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant),
                    )
                    Text(
                        text = connectionState.effectiveLabel,
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = connectionState.format.subsonicFormat.uppercase(),
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }

            IconButton(
                onClick = {
                    if (drilldown != null) {
                        val current = drilldown
                        drilldown = null
                        drilldown = current
                    } else {
                        refreshNonce++
                    }
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = "Refresh",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (drilldown == null) {
            // Subsonic browse mode tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SubsonicTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    Surface(
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else rowContainerColor,
                        border = BorderStroke(1.dp, hairlineBorderColor),
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { selectedTab = tab },
                    ) {
                        Text(
                            text = tab.label,
                            fontFamily = PoppinsFamily,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 13.sp,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            if (selectedTab == SubsonicTab.ALBUMS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SubsonicAlbumSort.entries.forEach { sort ->
                        val selected = sort == albumSort
                        Text(
                            text = sort.label,
                            fontFamily = PoppinsFamily,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { albumSort = sort }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (selectedTab == SubsonicTab.SEARCH) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = rowContainerColor,
                    border = BorderStroke(1.dp, hairlineBorderColor),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search tracks & albums on ${connectionState.effectiveLabel}",
                                    fontFamily = PoppinsFamily,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { q ->
                                    searchQuery = q
                                    scope.launch {
                                        if (q.trim().length >= 2) {
                                            isLoading = true
                                            repository.search(q.trim(), count = 30)
                                                .onSuccess {
                                                    searchTracks = it.tracks
                                                    searchAlbums = it.albums
                                                    errorMessage = null
                                                }
                                                .onFailure { errorMessage = it.message }
                                            isLoading = false
                                        }
                                    }
                                },
                                singleLine = true,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = TextStyle(
                                    fontFamily = PoppinsFamily,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        } else {
            // Drilldown back bar
            val title = when (val d = drilldown) {
                is SubsonicDrilldown.Album -> d.album.title
                is SubsonicDrilldown.Artist -> d.artist.name
                is SubsonicDrilldown.Playlist -> d.playlist.name
                null -> ""
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        drilldown = null
                        drilldownTracks = emptyList()
                        drilldownAlbums = emptyList()
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back_button_desc),
                    )
                }
                Text(
                    text = title,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (drilldown !is SubsonicDrilldown.Artist && drilldownTracks.isNotEmpty()) {
                    TextButton(
                        onClick = { playTracks(title, drilldownTracks, 0) },
                    ) {
                        Text(
                            text = "Play All",
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
            }
        } else if (!errorMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = errorMessage.orEmpty(),
                    fontFamily = PoppinsFamily,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            val bottomPad = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = bottomPad + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (val current = drilldown) {
                    is SubsonicDrilldown.Album, is SubsonicDrilldown.Playlist -> {
                        val queueTitle = when (current) {
                            is SubsonicDrilldown.Album -> current.album.title
                            is SubsonicDrilldown.Playlist -> current.playlist.name
                            else -> "Subsonic"
                        }
                        itemsIndexed(drilldownTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                            SubsonicTrackRow(
                                track = track,
                                rowContainerColor = rowContainerColor,
                                hairlineBorderColor = hairlineBorderColor,
                                onClick = { playTracks(queueTitle, drilldownTracks, idx) },
                            )
                        }
                    }

                    is SubsonicDrilldown.Artist -> {
                        items(drilldownAlbums, key = { it.id }) { album ->
                            SubsonicAlbumRow(
                                album = album,
                                rowContainerColor = rowContainerColor,
                                hairlineBorderColor = hairlineBorderColor,
                                onClick = { drilldown = SubsonicDrilldown.Album(album) },
                            )
                        }
                    }

                    null -> {
                        when (selectedTab) {
                            SubsonicTab.ALBUMS -> {
                                items(albums, key = { it.id }) { album ->
                                    SubsonicAlbumRow(
                                        album = album,
                                        rowContainerColor = rowContainerColor,
                                        hairlineBorderColor = hairlineBorderColor,
                                        onClick = { drilldown = SubsonicDrilldown.Album(album) },
                                    )
                                }
                            }
                            SubsonicTab.ARTISTS -> {
                                items(artists, key = { it.id }) { artist ->
                                    SubsonicArtistRow(
                                        artist = artist,
                                        rowContainerColor = rowContainerColor,
                                        hairlineBorderColor = hairlineBorderColor,
                                        onClick = { drilldown = SubsonicDrilldown.Artist(artist) },
                                    )
                                }
                            }
                            SubsonicTab.PLAYLISTS -> {
                                items(playlists, key = { it.id }) { playlist ->
                                    SubsonicPlaylistRow(
                                        playlist = playlist,
                                        rowContainerColor = rowContainerColor,
                                        hairlineBorderColor = hairlineBorderColor,
                                        onClick = { drilldown = SubsonicDrilldown.Playlist(playlist) },
                                    )
                                }
                            }
                            SubsonicTab.SEARCH -> {
                                if (searchAlbums.isNotEmpty()) {
                                    items(searchAlbums, key = { "alb_${it.id}" }) { album ->
                                        SubsonicAlbumRow(
                                            album = album,
                                            rowContainerColor = rowContainerColor,
                                            hairlineBorderColor = hairlineBorderColor,
                                            onClick = { drilldown = SubsonicDrilldown.Album(album) },
                                        )
                                    }
                                }
                                itemsIndexed(searchTracks, key = { idx, t -> "trk_${t.id}_$idx" }) { idx, track ->
                                    SubsonicTrackRow(
                                        track = track,
                                        rowContainerColor = rowContainerColor,
                                        hairlineBorderColor = hairlineBorderColor,
                                        onClick = { playTracks("Search: $searchQuery", searchTracks, idx) },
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

@Composable
private fun SubsonicAlbumRow(
    album: ExternalAlbum,
    rowContainerColor: Color,
    hairlineBorderColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowContainerColor,
        border = BorderStroke(1.dp, hairlineBorderColor),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = rememberSubsonicImageModel(album.coverArtUrl),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = album.title,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildString {
                    append(album.artist)
                    album.year?.let { append(" • $it") }
                    if (album.songCount > 0) append(" • ${album.songCount} tracks")
                }
                Text(
                    text = meta,
                    fontFamily = PoppinsFamily,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painter = painterResource(DesignR.drawable.ic_arrow_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SubsonicArtistRow(
    artist: ExternalArtist,
    rowContainerColor: Color,
    hairlineBorderColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowContainerColor,
        border = BorderStroke(1.dp, hairlineBorderColor),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.person),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.albumCount > 0) {
                    Text(
                        text = "${artist.albumCount} albums",
                        fontFamily = PoppinsFamily,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                painter = painterResource(DesignR.drawable.ic_arrow_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SubsonicPlaylistRow(
    playlist: ExternalPlaylist,
    rowContainerColor: Color,
    hairlineBorderColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowContainerColor,
        border = BorderStroke(1.dp, hairlineBorderColor),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = rememberSubsonicImageModel(playlist.coverArtUrl),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.songCount} tracks" + (playlist.owner?.let { " • $it" }.orEmpty()),
                    fontFamily = PoppinsFamily,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painter = painterResource(DesignR.drawable.ic_arrow_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun SubsonicTrackRow(
    track: ExternalTrack,
    rowContainerColor: Color,
    hairlineBorderColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowContainerColor,
        border = BorderStroke(1.dp, hairlineBorderColor),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = rememberSubsonicImageModel(track.coverArtUrl),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = track.title,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildString {
                    append(track.artist)
                    track.album?.let { append(" • $it") }
                }
                Text(
                    text = subtitle,
                    fontFamily = PoppinsFamily,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val badge = track.suffix?.uppercase()
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
            if (track.durationSec > 0) {
                Text(
                    text = makeTimeString(track.durationSec * 1000L),
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
private fun rememberSubsonicImageModel(url: String?): Any? {
    val context = LocalContext.current
    return remember(context, url) {
        if (url.isNullOrBlank()) {
            null
        } else {
            val stableKey = ExternalSourceRedactor.stableCoverArtCacheKey(url)
            if (stableKey != null) {
                ImageRequest.Builder(context)
                    .data(url)
                    .memoryCacheKey(stableKey)
                    .diskCacheKey(stableKey)
                    .build()
            } else {
                url
            }
        }
    }
}
