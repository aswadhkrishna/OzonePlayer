/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.playlist.auto

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AutoPlaylistSongSortType
import moe.rukamori.archivetune.ui.screens.playlist.CONTENT_TYPE_HEADER
import moe.rukamori.archivetune.ui.screens.playlist.PlaylistUtilityStrip

@Composable
internal fun AutoPlaylistSortHeader(
    sortType: AutoPlaylistSongSortType,
    sortDescending: Boolean,
    onSortTypeChange: (AutoPlaylistSongSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    PlaylistUtilityStrip(
        sortType = sortType,
        sortOptions = AutoPlaylistSongSortType.entries,
        sortTypeLabel = { type ->
            when (type) {
                AutoPlaylistSongSortType.CREATE_DATE -> R.string.sort_by_create_date
                AutoPlaylistSongSortType.NAME -> R.string.sort_by_name
                AutoPlaylistSongSortType.ARTIST -> R.string.sort_by_artist
                AutoPlaylistSongSortType.PLAY_TIME -> R.string.sort_by_play_time
            }
        },
        onSortTypeChange = onSortTypeChange,
        showDescendingToggle = true,
        sortDescending = sortDescending,
        onSortDescendingChange = onSortDescendingChange,
        modifier = modifier,
    )
}

internal fun LazyListScope.autoPlaylistRuleCards(
    sortType: AutoPlaylistSongSortType,
    sortDescending: Boolean,
    onSortTypeChange: (AutoPlaylistSongSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
) {
    item(
        key = "sortHeader",
        contentType = CONTENT_TYPE_HEADER,
    ) {
        AutoPlaylistSortHeader(
            sortType = sortType,
            sortDescending = sortDescending,
            onSortTypeChange = onSortTypeChange,
            onSortDescendingChange = onSortDescendingChange,
        )
    }
}
