/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

@Serializable
data class TrackListeningSignal(
    val trackId: String,
    val artistNames: List<String> = emptyList(),
    val playCount: Int = 0,
    val completedCount: Int = 0,
    val skipCount: Int = 0,
    val totalPlayMs: Long = 0L,
    val lastPlayedEpochMs: Long = 0L,
    val lastCompletedEpochMs: Long = 0L,
    val lastSkippedEpochMs: Long = 0L,
)

@Serializable
data class ArtistListeningSignal(
    val artistKey: String,
    val displayName: String,
    val playCount: Int = 0,
    val completedCount: Int = 0,
    val skipCount: Int = 0,
    val totalPlayMs: Long = 0L,
    val lastPlayedEpochMs: Long = 0L,
)

@Serializable
data class ListeningSignalsSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val resetAtEpochMs: Long = 0L,
    val trackSignals: Map<String, TrackListeningSignal> = emptyMap(),
    val artistSignals: Map<String, ArtistListeningSignal> = emptyMap(),
    val recordedSessionTokens: List<Long> = emptyList(),
) {
    val totalCompletedPlays: Int
        get() = trackSignals.values.sumOf { it.completedCount }

    val totalPlayCount: Int
        get() = trackSignals.values.sumOf { it.playCount }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        val EMPTY = ListeningSignalsSnapshot()
    }
}

/**
 * Local-first behavioural listening signal store persisted in app-private storage
 * (`filesDir/listening_signals_v1.json`).
 *
 * Stores only aggregated playback counts, play duration, completions, and conservative
 * skips per track/artist ID. Never uploads data, never stores sensitive personal info,
 * and can be reset independently of Room library & `event` listen history.
 */
class ListeningSignalsStore(
    private val storageFile: File,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    constructor(context: Context) : this(
        storageFile = File(context.filesDir, FILE_NAME),
    )

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private var cachedSnapshot: ListeningSignalsSnapshot? = null

    suspend fun getSnapshot(): ListeningSignalsSnapshot =
        mutex.withLock {
            loadLocked()
        }

    suspend fun recordSessionOutcome(
        sessionToken: Long,
        trackId: String,
        artistNames: List<String>,
        input: PlaybackSessionEvaluationInput,
    ): PlaybackSignalOutcome {
        val cleanTrackId = trackId.trim()
        if (cleanTrackId.isEmpty()) return PlaybackSignalOutcome.IGNORED

        val outcome = SkipClassifier.classify(input)
        if (outcome == PlaybackSignalOutcome.IGNORED) return outcome

        val now = nowMsProvider()
        val cleanArtists = artistNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        mutex.withLock {
            val current = loadLocked()
            if (sessionToken > 0L && sessionToken in current.recordedSessionTokens) {
                return outcome
            }

            val existingTrack = current.trackSignals[cleanTrackId] ?: TrackListeningSignal(
                trackId = cleanTrackId,
                artistNames = cleanArtists,
            )

            val countsAsPlay = outcome == PlaybackSignalOutcome.COMPLETED ||
                (outcome == PlaybackSignalOutcome.PARTIAL_LISTEN && input.playedMs >= MIN_PARTIAL_PLAY_COUNT_MS)

            val updatedTrack = existingTrack.copy(
                artistNames = if (cleanArtists.isNotEmpty()) cleanArtists else existingTrack.artistNames,
                playCount = existingTrack.playCount + if (countsAsPlay) 1 else 0,
                completedCount = existingTrack.completedCount + if (outcome == PlaybackSignalOutcome.COMPLETED) 1 else 0,
                skipCount = existingTrack.skipCount + if (outcome == PlaybackSignalOutcome.SKIPPED) 1 else 0,
                totalPlayMs = existingTrack.totalPlayMs + input.playedMs.coerceAtLeast(0L),
                lastPlayedEpochMs = now,
                lastCompletedEpochMs = if (outcome == PlaybackSignalOutcome.COMPLETED) now else existingTrack.lastCompletedEpochMs,
                lastSkippedEpochMs = if (outcome == PlaybackSignalOutcome.SKIPPED) now else existingTrack.lastSkippedEpochMs,
            )

            val updatedTracks = current.trackSignals.toMutableMap().apply {
                put(cleanTrackId, updatedTrack)
            }.trimToSize(MAX_TRACK_ENTRIES) { it.lastPlayedEpochMs }

            val updatedArtists = current.artistSignals.toMutableMap()
            cleanArtists.forEach { artistName ->
                val key = artistName.lowercase(Locale.ROOT)
                val existingArtist = updatedArtists[key] ?: ArtistListeningSignal(
                    artistKey = key,
                    displayName = artistName,
                )
                updatedArtists[key] = existingArtist.copy(
                    displayName = artistName,
                    playCount = existingArtist.playCount + if (countsAsPlay) 1 else 0,
                    completedCount = existingArtist.completedCount + if (outcome == PlaybackSignalOutcome.COMPLETED) 1 else 0,
                    skipCount = existingArtist.skipCount + if (outcome == PlaybackSignalOutcome.SKIPPED) 1 else 0,
                    totalPlayMs = existingArtist.totalPlayMs + input.playedMs.coerceAtLeast(0L),
                    lastPlayedEpochMs = now,
                )
            }
            val trimmedArtists = updatedArtists.trimToSize(MAX_ARTIST_ENTRIES) { it.lastPlayedEpochMs }

            val updatedTokens =
                if (sessionToken > 0L) {
                    (current.recordedSessionTokens + sessionToken).takeLast(MAX_TRACKED_TOKENS)
                } else {
                    current.recordedSessionTokens
                }

            val updatedSnapshot = current.copy(
                schemaVersion = ListeningSignalsSnapshot.CURRENT_SCHEMA_VERSION,
                trackSignals = updatedTracks,
                artistSignals = trimmedArtists,
                recordedSessionTokens = updatedTokens,
            )
            cachedSnapshot = updatedSnapshot
            persistLocked(updatedSnapshot)
        }
        return outcome
    }

    suspend fun clearSignals() {
        val now = nowMsProvider()
        mutex.withLock {
            val cleared = ListeningSignalsSnapshot(
                schemaVersion = ListeningSignalsSnapshot.CURRENT_SCHEMA_VERSION,
                resetAtEpochMs = now,
            )
            cachedSnapshot = cleared
            persistLocked(cleared)
        }
    }

    private suspend fun loadLocked(): ListeningSignalsSnapshot {
        cachedSnapshot?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                if (!storageFile.exists()) return@runCatching ListeningSignalsSnapshot.EMPTY
                val text = storageFile.readText()
                if (text.isBlank()) return@runCatching ListeningSignalsSnapshot.EMPTY
                json.decodeFromString<ListeningSignalsSnapshot>(text)
            }.getOrDefault(ListeningSignalsSnapshot.EMPTY)
        }
        cachedSnapshot = loaded
        return loaded
    }

    private suspend fun persistLocked(snapshot: ListeningSignalsSnapshot) {
        withContext(Dispatchers.IO) {
            runCatching {
                storageFile.parentFile?.mkdirs()
                storageFile.writeText(json.encodeToString(snapshot))
            }
        }
    }

    private inline fun <V> MutableMap<String, V>.trimToSize(
        maxEntries: Int,
        crossinline timestampSelector: (V) -> Long,
    ): Map<String, V> {
        if (size <= maxEntries) return toMap()
        return entries
            .sortedByDescending { timestampSelector(it.value) }
            .take(maxEntries)
            .associate { it.key to it.value }
    }

    companion object {
        private const val FILE_NAME = "listening_signals_v1.json"
        private const val MIN_PARTIAL_PLAY_COUNT_MS = 15_000L
        private const val MAX_TRACK_ENTRIES = 600
        private const val MAX_ARTIST_ENTRIES = 300
        private const val MAX_TRACKED_TOKENS = 128

        @Volatile
        private var sharedInstance: ListeningSignalsStore? = null

        fun getInstance(context: Context): ListeningSignalsStore =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: ListeningSignalsStore(context.applicationContext).also { sharedInstance = it }
            }
    }
}
