/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.entities.Playlist
import moe.rukamori.archivetune.spotify.models.SpotifyPlaylist
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl

fun LazyListScope.playlistsRowSection(
    visiblePlaylists: List<Playlist>,
    visibleSpotifyPlaylists: List<SpotifyPlaylist>,
    isSpotifyActive: Boolean,
    likedSongsTotal: Int,
    onOpenPlaylist: (Playlist) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onPlaySpotifyLiked: () -> Unit,
    onOpenSpotifyPlaylist: (SpotifyPlaylist) -> Unit,
    onSeeAll: () -> Unit,
    onOpenSpotifyLiked: () -> Unit,
) {
    // Suppress duplicate 1-track Spotify "Liked Songs" entries since the real Liked Songs strip sits at the top.
    val dedupedSpotifyPlaylists =
        visibleSpotifyPlaylists.filterNot { playlist ->
            playlist.name.equals("Liked Songs", ignoreCase = true) && (playlist.tracks?.total ?: 0) <= 1
        }
    if (visiblePlaylists.isNotEmpty() || dedupedSpotifyPlaylists.isNotEmpty()) {
        item(key = "your_playlists") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredLibraryReveal(index = 4, key = "overview_playlists"),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.your_playlists),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = LibraryTokens.PrimaryText,
                    )
                    Text(
                        text = stringResource(R.string.see_all),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = LibraryTokens.MutedText,
                        modifier =
                            Modifier
                                .clip(CircleShape)
                                .libraryPressScale(onClick = onSeeAll)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                val cardShape = RoundedCornerShape(16.dp)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(
                        items = visiblePlaylists.take(8),
                        key = { _, playlist -> "playlist_${playlist.id}" },
                        contentType = { _, _ -> "library_playlist" },
                    ) { idx, playlist ->
                        val coverUrl = remember(playlist.thumbnails) {
                            playlist.thumbnails.firstOrNull()?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
                        }
                        Column(
                            modifier =
                                Modifier
                                    .width(128.dp)
                                    .staggeredLibraryReveal(index = idx, key = "pl_${playlist.id}")
                                    .libraryPressScale(
                                        onClick = { onOpenPlaylist(playlist) },
                                        onLongClick = { onPlayPlaylist(playlist) },
                                    ),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier
                                        .size(128.dp)
                                        .clip(cardShape)
                                        .background(LibraryTokens.SubtleSurface)
                                        .border(1.dp, LibraryTokens.SubtleRim, cardShape),
                            ) {
                                if (coverUrl != null) {
                                    AsyncImage(
                                        model = coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(id = R.drawable.queue_music),
                                        contentDescription = null,
                                        tint = LibraryTokens.MutedText.copy(alpha = 0.6f),
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = playlist.playlist.name,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = LibraryTokens.PrimaryText,
                            )
                            Text(
                                text = "${playlist.songCount} ${stringResource(R.string.tracks_label)}",
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = LibraryTokens.MutedText,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    itemsIndexed(
                        items = dedupedSpotifyPlaylists.take(8),
                        key = { _, playlist -> "spotify_playlist_${playlist.id}" },
                        contentType = { _, _ -> "library_spotify_playlist" },
                    ) { idx, playlist ->
                        SpotifyPlaylistCompactCard(
                            playlist = playlist,
                            onClick = { onOpenSpotifyPlaylist(playlist) },
                            modifier = Modifier.staggeredLibraryReveal(
                                index = visiblePlaylists.size.coerceAtMost(6) + idx,
                                key = "sp_${playlist.id}",
                            ),
                        )
                    }

                    item(key = "more_playlists_card") {
                        Column(
                            modifier =
                                Modifier
                                    .width(128.dp)
                                    .libraryPressScale(onClick = onSeeAll),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier
                                        .size(128.dp)
                                        .clip(cardShape)
                                        .background(LibraryTokens.SubtleSurface)
                                        .border(1.dp, LibraryTokens.SubtleRim, cardShape),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.more_playlists_desc),
                                    tint = LibraryTokens.WarmIvory.copy(alpha = 0.85f),
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.more_label),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = LibraryTokens.PrimaryText,
                                maxLines = 1,
                            )
                            Text(
                                text = stringResource(R.string.see_all),
                                fontSize = 12.sp,
                                color = LibraryTokens.MutedText,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
