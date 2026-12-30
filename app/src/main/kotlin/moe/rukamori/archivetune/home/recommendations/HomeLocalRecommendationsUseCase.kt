/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.home.recommendations

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.constants.SpeedDialSongIdsKey
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.Album
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.db.entities.LocalItem
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.personalization.HomeImpressionStore
import moe.rukamori.archivetune.playback.queue.SmartQueueCurator
import moe.rukamori.archivetune.utils.SpeedDialPinType
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import moe.rukamori.archivetune.utils.parseSpeedDialPins
import javax.inject.Inject
import kotlin.random.Random

class HomeLocalRecommendationsUseCase
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val database: MusicDatabase,
    ) {
        suspend fun loadSpeedDial(): List<LocalItem> =
            withContext(Dispatchers.IO) {
                val pins = parseSpeedDialPins(context.dataStore.get(SpeedDialSongIdsKey, ""))
                if (pins.isEmpty()) {
                    return@withContext emptyList()
                }
                val songIds = pins.filter { it.type == SpeedDialPinType.SONG }.map { it.id }
                val albumIds = pins.filter { it.type == SpeedDialPinType.ALBUM }.map { it.id }
                val artistIds = pins.filter { it.type == SpeedDialPinType.ARTIST }.map { it.id }
                val playlistIds = pins.filter { it.type == SpeedDialPinType.PLAYLIST }.map { it.id }

                val songsById = database.getSongsByIds(songIds).associateBy { it.id }
                val albumsById = albumIds.mapNotNull { id -> database.album(id).first() }.associateBy { it.id }
                val artistsById = artistIds.mapNotNull { id -> database.artist(id).first() }.associateBy { it.id }
                val playlistsById = playlistIds.mapNotNull { id -> database.getPlaylistById(id) }.associateBy { it.id }

                pins
                    .mapNotNull { pin ->
                        when (pin.type.value) {
                            SpeedDialPinType.SONG.value -> songsById[pin.id]
                            SpeedDialPinType.ALBUM.value -> albumsById[pin.id]
                            SpeedDialPinType.ARTIST.value -> artistsById[pin.id]
                            SpeedDialPinType.PLAYLIST.value -> playlistsById[pin.id]
                            else -> null
                        }
                    }.filter { item ->
                        when (item) {
                            is Song -> item.artists.none { it.blockedAt != null }
                            is Album -> item.artists.none { it.blockedAt != null }
                            is Artist -> item.artist.blockedAt == null
                            else -> true
                        }
                    }
            }

        suspend fun loadForgottenFavorites(
            refreshSeed: Long = HomeImpressionStore.currentRefreshSeed(),
        ): List<Song> =
            withContext(Dispatchers.IO) {
                val pool = database
                    .forgottenFavorites()
                    .first()
                    .filter { song -> song.artists.none { it.blockedAt != null } }
                if (pool.isEmpty()) return@withContext emptyList()

                val penalties = HomeImpressionStore.penaltiesSnapshot()
                val seenKeys = mutableSetOf<String>()
                val rng = Random(refreshSeed)

                val selected = pool
                    .filter { song ->
                        val key = SmartQueueCurator.dedupKey(song.song.title, song.artists.firstOrNull()?.name)
                        key.isBlank() || seenKeys.add(key)
                    }
                    .mapIndexed { idx, song ->
                        val base = (pool.size - idx).toFloat() * 0.25f
                        val cooldown = penalties[song.id] ?: 0f
                        val jitter = (rng.nextFloat() * 2f - 1f) * 8f
                        song to (base + cooldown + jitter)
                    }
                    .sortedByDescending { it.second }
                    .take(20)
                    .map { it.first }

                HomeImpressionStore.recordShown(selected.map { it.id })
                selected
            }

        suspend fun loadKeepListening(
            refreshSeed: Long = HomeImpressionStore.currentRefreshSeed(),
        ): List<LocalItem> =
            withContext(Dispatchers.IO) {
                val fromTimeStamp = System.currentTimeMillis() - 86400000L * 14L
                val penalties = HomeImpressionStore.penaltiesSnapshot()
                val rng = Random(refreshSeed xor 0x4B454550L)
                val seenSongKeys = mutableSetOf<String>()

                val rawSongs = database.mostPlayedSongs(fromTimeStamp, limit = 30, offset = 0).first()
                val keepListeningSongs =
                    rawSongs
                        .filter { song -> song.artists.none { it.blockedAt != null } }
                        .filter { song ->
                            val key = SmartQueueCurator.dedupKey(song.song.title, song.artists.firstOrNull()?.name)
                            key.isBlank() || seenSongKeys.add(key)
                        }
                        .mapIndexed { idx, song ->
                            val base = (rawSongs.size - idx).toFloat() * 0.25f
                            val cooldown = penalties[song.id] ?: 0f
                            val jitter = (rng.nextFloat() * 2f - 1f) * 7.5f
                            song to (base + cooldown + jitter)
                        }
                        .sortedByDescending { it.second }
                        .take(10)
                        .map { it.first }

                val rawAlbums = database.mostPlayedAlbums(fromTimeStamp, limit = 14, offset = 0).first()
                val keepListeningAlbums =
                    rawAlbums
                        .filter { it.album.thumbnailUrl != null && it.artists.none { artist -> artist.blockedAt != null } }
                        .shuffled(rng)
                        .take(5)

                val rawArtists = database.mostPlayedArtists(fromTimeStamp, limit = 14, offset = 0).first()
                val keepListeningArtists =
                    rawArtists
                        .filter {
                            it.artist.blockedAt == null &&
                                it.artist.isYouTubeArtist &&
                                it.artist.thumbnailUrl != null
                        }
                        .shuffled(rng)
                        .take(5)

                HomeImpressionStore.recordShown(keepListeningSongs.map { it.id })
                (keepListeningSongs + keepListeningAlbums + keepListeningArtists).shuffled(rng)
            }
    }
