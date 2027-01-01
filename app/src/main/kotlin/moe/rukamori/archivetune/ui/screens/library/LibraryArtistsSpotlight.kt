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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import moe.rukamori.archivetune.viewmodels.MostPlayedAlbumUiState

fun LazyListScope.spotlightSection(
    albumUiState: MostPlayedAlbumUiState,
    onOpenAlbum: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
) {
    item(key = "most_played_album_spotlight", contentType = "spotlight") {
        if (albumUiState is MostPlayedAlbumUiState.Success) {
            MostPlayedAlbumSpotlightCard(
                album = albumUiState.album,
                onOpenAlbum = onOpenAlbum,
                onPlayAll = onPlayAll,
                onShuffle = onShuffle,
            )
        }
    }
}

fun LazyListScope.artistsRowSection(
    artists: List<Artist>,
    onOpenArtist: (Artist) -> Unit,
    onSeeAllArtists: () -> Unit,
) {
    if (artists.isNotEmpty()) {
        item(key = "your_artists") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredLibraryReveal(index = 5, key = "overview_artists"),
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
                        text = stringResource(R.string.your_artists),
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
                                .libraryPressScale(onClick = onSeeAllArtists)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(
                        items = artists.take(10),
                        key = { _, item -> "overview_artist_${item.id}" },
                    ) { idx, item ->
                        val artist = item.artist
                        val artUrl = remember(artist.thumbnailUrl) {
                            artist.thumbnailUrl?.takeIf(String::isNotBlank)?.resolveHighResArtworkUrl(targetPx = 544)
                        }
                        Column(
                            modifier =
                                Modifier
                                    .width(80.dp)
                                    .staggeredLibraryReveal(index = idx, key = "ov_art_${item.id}")
                                    .libraryPressScale(onClick = { onOpenArtist(item) }),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(LibraryTokens.SubtleSurface)
                                        .border(1.dp, LibraryTokens.SubtleRim, CircleShape),
                            ) {
                                AsyncImage(
                                    model = artUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(72.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = artist.name,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                color = LibraryTokens.PrimaryText,
                            )
                        }
                    }

                    item(key = "overview_artists_more") {
                        Column(
                            modifier =
                                Modifier
                                    .width(80.dp)
                                    .libraryPressScale(onClick = onSeeAllArtists),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(LibraryTokens.SubtleSurface)
                                        .border(1.dp, LibraryTokens.SubtleRim, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.more_label),
                                    tint = LibraryTokens.WarmIvory.copy(alpha = 0.85f),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.more_label),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }
        }
    }
}
