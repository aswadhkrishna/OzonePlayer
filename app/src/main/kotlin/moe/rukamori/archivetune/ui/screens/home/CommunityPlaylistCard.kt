/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.pages.HomePage
import moe.rukamori.archivetune.ui.theme.TestThemeWrapper
import moe.rukamori.archivetune.ui.theme.ThemePreviews

@Composable
internal fun CommunityPlaylistSection(
    section: HomePage.Section,
    mediaContext: HomeFeedMediaContext,
    modifier: Modifier = Modifier,
) {
    CommunityKineticFanSection(
        section = section,
        mediaContext = mediaContext,
        modifier = modifier,
    )
}

@Composable
internal fun CommunityPlaylistCard(
    card: HomePage.Section.FeaturedCard,
    songs: List<SongItem>,
    isPlaying: Boolean,
    activeSongId: String?,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onSecondaryPlay: (() -> Unit)?,
    isSecondaryRadio: Boolean,
    onMore: () -> Unit,
    onPlaySong: (SongItem, Int) -> Unit,
    onSongMenu: (SongItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    CommunityKineticFanCard(
        card = card,
        songs = songs,
        pageOffsetProvider = { 0f },
        actions = FeaturedCardActions(
            onOpen = onOpen,
            onPlay = onPlay,
            onMore = onMore,
        ),
        modifier = modifier,
    )
}

@ThemePreviews
@Composable
private fun CommunityPlaylistCardPreview() {
    TestThemeWrapper {
        val sampleCard = HomePage.Section.FeaturedCard(
            id = "sample_playlist",
            title = "Mollywood Party",
            subtitle = "Dabzee",
            thumbnail = null,
            endpoint = null,
            playEndpoint = null,
            shuffleEndpoint = null,
            radioEndpoint = null,
            itemIds = listOf("s1", "s2"),
        )
        val sampleSongs = listOf(
            SongItem(id = "s1", title = "Midnight Coffee", artists = emptyList(), thumbnail = "thumb1"),
            SongItem(id = "s2", title = "Rainy Window", artists = emptyList(), thumbnail = "thumb2"),
        )
        Box(modifier = Modifier.padding(16.dp)) {
            CommunityPlaylistCard(
                card = sampleCard,
                songs = sampleSongs,
                isPlaying = false,
                activeSongId = null,
                onOpen = {},
                onPlay = {},
                onSecondaryPlay = {},
                isSecondaryRadio = false,
                onMore = {},
                onPlaySong = { _, _ -> },
                onSongMenu = {},
                modifier = Modifier.width(340.dp),
            )
        }
    }
}
