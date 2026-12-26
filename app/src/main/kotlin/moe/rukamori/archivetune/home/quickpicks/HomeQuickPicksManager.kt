/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.home.quickpicks

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.constants.QuickPicks
import moe.rukamori.archivetune.constants.QuickPicksKey
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.extensions.toEnum
import moe.rukamori.archivetune.personalization.HomeImpressionStore
import moe.rukamori.archivetune.playback.queue.SmartQueueCurator
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.reportException
import javax.inject.Inject
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class HomeQuickPicksManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val database: MusicDatabase,
    ) {
        private val quickPicksMode =
            context.dataStore.data
                .map {
                    it[QuickPicksKey].toEnum(QuickPicks.QUICK_PICKS)
                }.distinctUntilChanged()

        private val _quickPicks = MutableStateFlow<List<Song>?>(null)

        fun observe(scope: CoroutineScope): StateFlow<List<Song>?> {
            scope.launch(Dispatchers.IO) {
                quickPicksMode
                    .flatMapLatest { mode ->
                        when (mode) {
                            QuickPicks.QUICK_PICKS -> {
                                database
                                    .quickPicks()
                                    .distinctUntilSongIdsChanged()
                                    .map { songs ->
                                        quickPicksWithFallback(songs, HomeImpressionStore.currentRefreshSeed())
                                    }
                            }

                            QuickPicks.LAST_LISTEN -> {
                                lastListenQuickPicksFlow()
                            }

                            QuickPicks.DONT_SHOW -> {
                                flowOf(null)
                            }
                        }
                    }.catch { throwable ->
                        reportException(throwable)
                        emit(quickPicksWithFallback(emptyList(), HomeImpressionStore.currentRefreshSeed()))
                    }.collect { picks ->
                        _quickPicks.value = picks
                    }
            }
            return _quickPicks.asStateFlow()
        }

        suspend fun refresh(
            refreshSeed: Long = HomeImpressionStore.currentRefreshSeed(),
        ): List<Song>? =
            withContext(Dispatchers.IO) {
                val picks =
                    when (quickPicksMode.first()) {
                        QuickPicks.QUICK_PICKS -> {
                            val primary = database.quickPicks().first()
                            val recent = database.recentSongs(limit = 60).first()
                            val allFallback = if (primary.size + recent.size < 24) database.allSongs().first() else emptyList()
                            (primary + recent + allFallback).toQuickPickSample(refreshSeed)
                        }

                        QuickPicks.LAST_LISTEN -> {
                            val lastId = database.lastEventSongId().first()
                            val related =
                                if (!lastId.isNullOrBlank() && database.hasRelatedSongs(lastId)) {
                                    database.getRelatedSongs(lastId).first()
                                } else {
                                    emptyList()
                                }
                            val primary = database.quickPicks().first()
                            val recent = database.recentSongs(limit = 40).first()
                            (related + primary + recent).toQuickPickSample(refreshSeed)
                        }

                        QuickPicks.DONT_SHOW -> {
                            null
                        }
                    }
                if (!picks.isNullOrEmpty()) {
                    HomeImpressionStore.recordShown(picks.map { it.id })
                }
                _quickPicks.value = picks
                picks
            }

        private fun List<Song>.toQuickPickSample(refreshSeed: Long): List<Song> {
            val penalties = HomeImpressionStore.penaltiesSnapshot()
            val seenKeys = mutableSetOf<String>()
            val rng = Random(refreshSeed)

            val unique =
                filter { song -> song.artists.none { it.blockedAt != null } }
                    .distinctBy { it.id }
                    .filter { song ->
                        val key = SmartQueueCurator.dedupKey(song.song.title, song.artists.firstOrNull()?.name)
                        key.isBlank() || seenKeys.add(key)
                    }

            val sampled =
                unique
                    .mapIndexed { idx, song ->
                        val base = (unique.size - idx).toFloat() * 0.25f
                        val cooldown = penalties[song.id] ?: 0f
                        val jitter = (rng.nextFloat() * 2f - 1f) * 8f
                        song to (base + cooldown + jitter)
                    }.sortedByDescending { it.second }
                    .take(20)
                    .map { it.first }

            return sampled
        }

        private fun List<Song>.hasSameSongIdsAs(other: List<Song>): Boolean {
            if (size != other.size) return false

            val ids = HashSet<String>(size)
            for (song in this) {
                ids += song.id
            }
            for (song in other) {
                if (!ids.remove(song.id)) return false
            }
            return ids.isEmpty()
        }

        private fun Flow<List<Song>>.distinctUntilSongIdsChanged(): Flow<List<Song>> =
            distinctUntilChanged { old, new -> old.hasSameSongIdsAs(new) }

        private suspend fun quickPicksWithFallback(
            primary: List<Song>,
            refreshSeed: Long,
        ): List<Song> {
            val primaryPicks = primary.toQuickPickSample(refreshSeed)
            if (primaryPicks.size >= 12) return primaryPicks

            val recent = database.recentSongs(limit = 60).first()
            val blended = (primary + recent).toQuickPickSample(refreshSeed)
            if (blended.isNotEmpty()) return blended

            return database.allSongs().first().toQuickPickSample(refreshSeed)
        }

        private fun lastListenQuickPicksFlow(): Flow<List<Song>> =
            database
                .lastEventSongId()
                .distinctUntilChanged()
                .flatMapLatest { lastSongId ->
                    flow {
                        val seed = HomeImpressionStore.currentRefreshSeed()
                        if (!lastSongId.isNullOrBlank() && database.hasRelatedSongs(lastSongId)) {
                            val relatedSongs = database.getRelatedSongs(lastSongId).first().toQuickPickSample(seed)
                            if (relatedSongs.isNotEmpty()) {
                                emit(relatedSongs)
                                return@flow
                            }
                        }

                        emitAll(
                            database
                                .quickPicks()
                                .distinctUntilSongIdsChanged()
                                .map { songs -> quickPicksWithFallback(songs, HomeImpressionStore.currentRefreshSeed()) },
                        )
                    }
                }
    }
