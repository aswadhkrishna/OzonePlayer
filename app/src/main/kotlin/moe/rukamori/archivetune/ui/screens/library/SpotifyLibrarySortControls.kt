/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.PlaylistSortType
import moe.rukamori.archivetune.spotify.SPOTIFY_LIBRARY_PLAYLIST_SORT_TYPES

@Composable
internal fun SpotifyLibrarySortControls(
    sortType: PlaylistSortType,
    sortDescending: Boolean,
    isGridView: Boolean,
    onSortTypeChange: (PlaylistSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    onGridViewChange: (Boolean) -> Unit,
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val currentSortLabel =
        when (sortType) {
            PlaylistSortType.CUSTOM -> stringResource(R.string.custom_order)
            PlaylistSortType.NAME -> stringResource(if (sortDescending) R.string.sort_z_to_a else R.string.sort_a_to_z)
            PlaylistSortType.SONG_COUNT -> stringResource(R.string.tracks_count_label)
            else -> stringResource(R.string.custom_order)
        }
    val sortDirectionRotation by animateFloatAsState(
        targetValue = if (sortDescending) 0f else 180f,
        label = "SpotifyLibrarySortDirection",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box {
                Row(
                    modifier =
                        Modifier
                            .height(32.dp)
                            .clip(CircleShape)
                            .background(LibraryTokens.SubtleSurface)
                            .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                            .libraryPressScale(onClick = { showSortMenu = true })
                            .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = currentSortLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = LibraryTokens.PrimaryText,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(R.drawable.expand_more),
                        contentDescription = null,
                        tint = LibraryTokens.MutedText,
                        modifier = Modifier.size(15.dp),
                    )
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                ) {
                    SPOTIFY_LIBRARY_PLAYLIST_SORT_TYPES.forEach { type ->
                        val label =
                            when (type) {
                                PlaylistSortType.CUSTOM -> stringResource(R.string.custom_order)
                                PlaylistSortType.NAME -> stringResource(R.string.sort_a_to_z)
                                PlaylistSortType.SONG_COUNT -> stringResource(R.string.tracks_count_label)
                                else -> stringResource(R.string.custom_order)
                            }
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                onSortTypeChange(type)
                                if (type == PlaylistSortType.NAME) onSortDescendingChange(false)
                                showSortMenu = false
                            },
                        )
                    }
                }
            }

            if (sortType != PlaylistSortType.CUSTOM) {
                Box(
                    modifier =
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(LibraryTokens.SubtleSurface)
                            .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                            .libraryPressScale(onClick = { onSortDescendingChange(!sortDescending) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_downward),
                        contentDescription =
                            stringResource(
                                if (sortDescending) R.string.sort_order_descending else R.string.sort_order_ascending,
                            ),
                        tint = LibraryTokens.PrimaryText,
                        modifier =
                            Modifier
                                .size(15.dp)
                                .graphicsLayer { rotationZ = sortDirectionRotation },
                    )
                }
            }
        }

        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(LibraryTokens.SubtleSurface)
                    .border(1.dp, LibraryTokens.SubtleRim, CircleShape)
                    .libraryPressScale(onClick = { onGridViewChange(!isGridView) }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = if (isGridView) R.drawable.queue_music else R.drawable.album),
                contentDescription = stringResource(if (isGridView) R.string.list_view else R.string.grid_view),
                tint = LibraryTokens.PrimaryText,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}
