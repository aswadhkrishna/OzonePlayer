/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.innertube.pages

import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.MusicCardShelfRenderer
import moe.rukamori.archivetune.innertube.models.MusicResponsiveListItemRenderer
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import moe.rukamori.archivetune.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.filterExplicit
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.innertube.models.splitBySeparator
import moe.rukamori.archivetune.innertube.utils.parseTime
import java.util.Locale

data class SearchSummary(
    val title: String,
    val items: List<YTItem>,
)

data class SearchSummaryPage(
    val summaries: List<SearchSummary>,
) {
    fun filterExplicit(enabled: Boolean) =
        if (enabled) {
            SearchSummaryPage(
                summaries.mapNotNull { s ->
                    SearchSummary(
                        title = s.title,
                        items =
                            s.items.filterExplicit().ifEmpty {
                                return@mapNotNull null
                            },
                    )
                },
            )
        } else {
            this
        }

    fun filterVideo(enabled: Boolean) =
        if (enabled) {
            SearchSummaryPage(
                summaries.mapNotNull { s ->
                    SearchSummary(
                        title = s.title,
                        items = s.items.filterVideo().ifEmpty { return@mapNotNull null },
                    )
                },
            )
        } else {
            this
        }

    /**
     * Promotes the matching plain audio song directly above its music video when YouTube places
     * the music video as the top result on the All tab (InterTune SongsFirst pattern).
     */
    fun songsFirst(): SearchSummaryPage {
        val top = summaries.firstOrNull() ?: return this
        val video = top.items.firstOrNull() as? SongItem ?: return this
        if (!video.isVideoSongResult) return this
        val listedUnder = top.items.drop(1).firstOrNull { it.isAudioCounterpartOf(video) }
        if (listedUnder != null) {
            return copy(
                summaries =
                    listOf(
                        top.copy(items = listOf(listedUnder) + top.items.filter { it !== listedUnder }),
                    ) + summaries.drop(1),
            )
        }
        val songsSection =
            summaries.drop(1).firstOrNull { section ->
                section.items.isNotEmpty() && section.items.all { it.isPlainAudioSong }
            } ?: return this
        val audioSong = songsSection.items.firstOrNull { it.isAudioCounterpartOf(video) } ?: return this
        return copy(
            summaries =
                summaries.mapNotNull { section ->
                    when {
                        section === top -> section.copy(items = listOf(audioSong) + section.items)
                        section === songsSection ->
                            section
                                .copy(items = section.items.filter { it !== audioSong })
                                .takeIf { it.items.isNotEmpty() }
                        else -> section
                    }
                },
        )
    }

    companion object {
        private val TRAILING_QUALIFIER_REGEX = Regex("""\s*[\(\[（][^)\]）]*[\)\]）]""")
        private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
        private const val MUSIC_VIDEO_TYPE_PODCAST_EPISODE = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"

        private val SongItem.musicVideoTypeOrNull: String?
            get() = endpoint?.watchEndpointMusicSupportedConfigs?.watchEndpointMusicConfig?.musicVideoType

        private val SongItem.isVideoSongResult: Boolean
            get() = musicVideoTypeOrNull == MUSIC_VIDEO_TYPE_OMV || musicVideoTypeOrNull == MUSIC_VIDEO_TYPE_UGC

        private val YTItem.isPlainAudioSong: Boolean
            get() = this is SongItem && !isVideoSongResult && musicVideoTypeOrNull != MUSIC_VIDEO_TYPE_PODCAST_EPISODE

        private fun normalizeForMatch(text: String): String =
            text
                .replace(TRAILING_QUALIFIER_REGEX, " ")
                .lowercase(Locale.ROOT)
                .replace(NON_ALNUM_REGEX, " ")
                .trim()

        private fun YTItem.isAudioCounterpartOf(video: SongItem): Boolean {
            if (this !is SongItem || !isPlainAudioSong) return false
            val songTitle = normalizeForMatch(title)
            if (songTitle.isEmpty() || songTitle != normalizeForMatch(video.title)) return false
            val artist = artists.firstOrNull() ?: return false
            val videoArtist = video.artists.firstOrNull() ?: return false
            return if (artist.id != null && videoArtist.id != null) {
                artist.id == videoArtist.id
            } else {
                val a = normalizeForMatch(artist.name)
                a.isNotEmpty() && a == normalizeForMatch(videoArtist.name)
            }
        }

        fun fromMusicCardShelfRenderer(renderer: MusicCardShelfRenderer): YTItem? {
            val subtitle = renderer.subtitle.runs?.splitBySeparator()
            val onTap =
                renderer.onTap.takeIf { it.watchEndpoint != null || it.browseEndpoint != null }
                    ?: renderer.title.runs?.firstOrNull()?.navigationEndpoint
                    ?: return null
            val thumbnail =
                renderer.thumbnail
                    .let {
                        it.musicThumbnailRenderer
                            ?: it.croppedSquareThumbnailRenderer
                            ?: it.musicAnimatedThumbnailRenderer?.backupRenderer
                    }?.getThumbnailUrl()
            return when {
                onTap.watchEndpoint != null -> {
                    val id = onTap.watchEndpoint.videoId ?: return null
                    SongItem(
                        id = id,
                        title =
                            renderer.title.runs
                                ?.firstOrNull()
                                ?.text ?: return null,
                        artists =
                            PageHelper
                                .artistsIn(subtitle?.getOrNull(1))
                                ?.takeIf { it.isNotEmpty() }
                                ?: PageHelper.artists(renderer.subtitle.runs),
                        album =
                            subtitle?.getOrNull(2)?.firstOrNull()?.takeIf { it.navigationEndpoint?.browseEndpoint != null }?.let {
                                Album(
                                    name = it.text,
                                    id = it.navigationEndpoint?.browseEndpoint?.browseId!!,
                                )
                            },
                        duration =
                            subtitle
                                ?.lastOrNull()
                                ?.firstOrNull()
                                ?.text
                                ?.parseTime(),
                        thumbnail = thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                        explicit =
                            renderer.subtitleBadges?.find {
                                it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                            } != null,
                        endpoint = onTap.watchEndpoint,
                    )
                }

                onTap.browseEndpoint?.isArtistEndpoint == true -> {
                    ArtistItem(
                        id = onTap.browseEndpoint.browseId,
                        title =
                            renderer.title.runs
                                ?.firstOrNull()
                                ?.text ?: return null,
                        thumbnail = thumbnail,
                        shuffleEndpoint =
                            renderer.buttons
                                .find { it.buttonRenderer.icon?.iconType == "MUSIC_SHUFFLE" }
                                ?.buttonRenderer
                                ?.command
                                ?.watchPlaylistEndpoint,
                        radioEndpoint =
                            renderer.buttons
                                .find { it.buttonRenderer.icon?.iconType == "MIX" }
                                ?.buttonRenderer
                                ?.command
                                ?.watchPlaylistEndpoint,
                    )
                }

                onTap.browseEndpoint?.isAlbumEndpoint == true -> {
                    AlbumItem(
                        browseId = onTap.browseEndpoint.browseId,
                        playlistId =
                            renderer.buttons
                                .firstNotNullOfOrNull {
                                    it.buttonRenderer.command?.anyWatchEndpoint?.playlistId
                                } ?: return null,
                        title =
                            renderer.title.runs
                                ?.firstOrNull()
                                ?.text ?: return null,
                        artists = PageHelper.artistsIn(subtitle?.getOrNull(1)),
                        year = null,
                        thumbnail = thumbnail ?: return null,
                        explicit =
                            renderer.subtitleBadges?.find {
                                it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                            } != null,
                    )
                }

                onTap.browseEndpoint?.isPlaylistEndpoint == true -> {
                    PlaylistItem(
                        id =
                            onTap.browseEndpoint.browseId
                                .removePrefix("VL"),
                        title =
                            renderer.title.runs
                                ?.joinToString(separator = "") { it.text }
                                ?.takeIf { it.isNotBlank() }
                                ?: renderer.header
                                    ?.musicCardShelfHeaderBasicRenderer
                                    ?.title
                                    ?.runs
                                    ?.joinToString(separator = "") { it.text }
                                ?: return null,
                        author = PageHelper.artistsIn(subtitle?.getOrNull(1))?.firstOrNull(),
                        songCountText = null,
                        thumbnail = thumbnail,
                        playEndpoint =
                            renderer.buttons
                                .find { it.buttonRenderer.icon?.iconType == "PLAY_ARROW" }
                                ?.buttonRenderer
                                ?.command
                                ?.watchPlaylistEndpoint,
                        shuffleEndpoint =
                            renderer.buttons
                                .find { it.buttonRenderer.icon?.iconType == "MUSIC_SHUFFLE" }
                                ?.buttonRenderer
                                ?.command
                                ?.watchPlaylistEndpoint,
                        radioEndpoint = null,
                    )
                }

                else -> {
                    null
                }
            }
        }

        fun fromMusicResponsiveListItemRenderer(
            renderer: MusicResponsiveListItemRenderer,
            cardArtist: Artist? = null,
        ): YTItem? {
            val item = SearchPage.toYTItem(renderer) ?: return null
            if (cardArtist != null && item is SongItem && item.artists.isEmpty()) {
                return item.copy(artists = listOf(cardArtist))
            }
            return item
        }
    }
}
