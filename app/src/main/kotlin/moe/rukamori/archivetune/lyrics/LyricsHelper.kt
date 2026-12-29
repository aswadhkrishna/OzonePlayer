/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.datastore.preferences.core.Preferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.betterlyrics.BetterLyrics
import moe.rukamori.archivetune.constants.EnableBetterLyricsKey
import moe.rukamori.archivetune.constants.EnableKugouKey
import moe.rukamori.archivetune.constants.EnableLastWaveOriginalsKey
import moe.rukamori.archivetune.constants.EnableLrcLibKey
import moe.rukamori.archivetune.constants.EnableSimpMusicLyricsKey
import moe.rukamori.archivetune.constants.EnableUnisonLyricsKey
import moe.rukamori.archivetune.constants.EnableYouLyPlusLyricsKey
import moe.rukamori.archivetune.constants.LyricsProviderOrderKey
import moe.rukamori.archivetune.constants.PreferredLyricsProvider
import moe.rukamori.archivetune.constants.PreferredLyricsProviderKey
import moe.rukamori.archivetune.constants.deserializeLyricsProviderOrder
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.utils.GlobalLog
import moe.rukamori.archivetune.utils.NetworkConnectivityObserver
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.reportException
import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsHelper
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val networkConnectivity: NetworkConnectivityObserver,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        init {
            LyricsActiveProviderStore.init(context)
            LyricsSyncOffsetStore.init(context)
            scope.launch {
                val preferences = context.dataStore.data.first()
                SharedLyricsEngine.update(preferences)
            }
        }

        private val baseProviders =
            listOf(
                BetterLyricsProvider,
                YouLyPlusLyricsProvider,
                LastWaveOriginalsLyricsProvider,
                LrcLibLyricsProvider,
                KuGouLyricsProvider,
                SimpMusicLyricsProvider,
                UnisonLyricsProvider,
                YouTubeSubtitleLyricsProvider,
                YouTubeLyricsProvider,
            )

        private val providerPreferenceKeys: Map<LyricsProvider, Preferences.Key<Boolean>> =
            mapOf(
                BetterLyricsProvider to EnableBetterLyricsKey,
                YouLyPlusLyricsProvider to EnableYouLyPlusLyricsKey,
                LrcLibLyricsProvider to EnableLrcLibKey,
                KuGouLyricsProvider to EnableKugouKey,
                SimpMusicLyricsProvider to EnableSimpMusicLyricsKey,
                UnisonLyricsProvider to EnableUnisonLyricsKey,
                LastWaveOriginalsLyricsProvider to EnableLastWaveOriginalsKey,
            )

        private val cacheLock = Any()
        private var cacheGeneration = 0L
        private val cache = object : LruCache<RequestKey, CachedResults>(SEARCH_CACHE_BYTES) {
            override fun sizeOf(key: RequestKey, value: CachedResults): Int =
                value.results.sumOf { it.lyrics.length.toLong() * 2L }
                    .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        }
        private val singleLyricsCache = object : LruCache<RequestKey, LyricsLookupOutcome>(SINGLE_CACHE_BYTES) {
            override fun sizeOf(key: RequestKey, value: LyricsLookupOutcome): Int =
                (value.lyrics.length.toLong() * 2L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        }
        private val inFlight = mutableMapOf<RequestKey, CompletableDeferred<LyricsLookupOutcome>>()
        private val providerPermits = Semaphore(MAX_CONCURRENT_PROVIDERS)

        suspend fun getLyrics(
            mediaMetadata: MediaMetadata,
            preferredProviderOnly: Boolean = false,
            forceRefresh: Boolean = false,
        ): String = getLyricsWithOutcome(
            mediaMetadata = mediaMetadata,
            preferredProviderOnly = preferredProviderOnly,
            forceRefresh = forceRefresh,
        ).lyrics

        suspend fun getLyricsWithOutcome(
            mediaMetadata: MediaMetadata,
            preferredProviderOnly: Boolean = false,
            forceRefresh: Boolean = false,
        ): LyricsLookupOutcome = withContext(Dispatchers.IO) {
            val ordered = orderedProviders()
            val providers = if (preferredProviderOnly) ordered.take(1) else ordered
            val request = RequestKey(
                mediaMetadata.id,
                mediaMetadata.title,
                mediaMetadata.artists.joinToString { it.name },
                LyricsLanguageGuard.resolveEffectiveAlbum(mediaMetadata.title, mediaMetadata.album?.title),
                mediaMetadata.duration,
                providers.map { it.name },
            )
            if (forceRefresh) invalidateCache(request)
            getOrFetchLyrics(request, providers)
        }

        private suspend fun getOrFetchLyrics(
            request: RequestKey,
            providers: List<LyricsProvider>,
        ): LyricsLookupOutcome {
            while (true) {
                currentCoroutineContext().ensureActive()
                val candidate = CompletableDeferred<LyricsLookupOutcome>()
                val generation: Long
                val shared: CompletableDeferred<LyricsLookupOutcome>
                synchronized(cacheLock) {
                    singleLyricsCache.get(request)?.let { cachedOutcome ->
                        cachedOutcome.providerName?.let { LyricsActiveProviderStore.set(request.mediaId, it) }
                        return cachedOutcome
                    }
                    generation = cacheGeneration
                    shared = inFlight.getOrPut(request) { candidate }
                }
                if (shared !== candidate) {
                    try {
                        return shared.await()
                    } catch (e: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        continue
                    }
                }

                try {
                    val outcome = if (isNetworkAvailable()) {
                        fetchPriorityLyrics(providers, request)
                    } else {
                        LyricsLookupOutcome(lyrics = LYRICS_NOT_FOUND, isConfirmedMiss = false, providerName = null)
                    }
                    currentCoroutineContext().ensureActive()
                    synchronized(cacheLock) {
                        if (generation == cacheGeneration && outcome.lyrics != LYRICS_NOT_FOUND) {
                            singleLyricsCache.put(request, outcome)
                        }
                    }
                    if (outcome.lyrics != LYRICS_NOT_FOUND && outcome.providerName != null) {
                        LyricsActiveProviderStore.set(request.mediaId, outcome.providerName)
                    }
                    shared.complete(outcome)
                    return outcome
                } catch (e: Throwable) {
                    synchronized(cacheLock) {
                        if (inFlight[request] === shared) inFlight.remove(request)
                    }
                    shared.completeExceptionally(e)
                    throw e
                } finally {
                    synchronized(cacheLock) {
                        if (inFlight[request] === shared) inFlight.remove(request)
                    }
                }
            }
        }

        suspend fun getAllLyrics(
            mediaId: String,
            songTitle: String,
            songArtists: String,
            songAlbum: String?,
            duration: Int,
            forceRefresh: Boolean = false,
            callback: (LyricsResult) -> Unit,
        ): Unit = withContext(Dispatchers.IO) {
            val providers = orderedProviders()
            val expectedLanguage = LyricsLanguageGuard.extractExpectedLanguage(songTitle, songAlbum)
            val effectiveAlbum = LyricsLanguageGuard.resolveEffectiveAlbum(songTitle, songAlbum)
            val request = RequestKey(
                mediaId, songTitle, songArtists, effectiveAlbum, duration, providers.map { it.name },
            )
            if (forceRefresh) invalidateCache(request)
            val generation: Long
            val cached: CachedResults?
            synchronized(cacheLock) {
                generation = cacheGeneration
                cached = cache.get(request)?.takeIf { SystemClock.elapsedRealtime() < it.expiresAt }
            }
            if (cached != null) {
                cached.results.forEach(callback)
                return@withContext
            }
            if (!isNetworkAvailable()) return@withContext

            val results = mutableListOf<IndexedLyrics>()
            coroutineScope {
                val channel = Channel<IndexedLyrics>(Channel.UNLIMITED)
                val producer = launch {
                    try {
                        supervisorScope {
                            providers.forEachIndexed { index, provider ->
                                launch {
                                    providerPermits.withPermit {
                                        try {
                                            val completed = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                                                provider.getAllLyrics(
                                                    mediaId, songTitle, songArtists, effectiveAlbum, duration,
                                                ) { lyrics ->
                                                    val syncType = LrcParser.resolveSyncType(lyrics, provider.name)
                                                    channel.trySend(IndexedLyrics(index, LyricsResult(provider.name, lyrics, syncType)))
                                                }
                                                currentCoroutineContext().ensureActive()
                                                true
                                            }
                                            if (completed == null) logTimeout(provider)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            reportException(e)
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        channel.close()
                    }
                }
                try {
                    for (result in channel) {
                        val normalized = withContext(Dispatchers.Default) {
                            LrcParser.lyricsOrNotFound(result.result.lyrics)
                        }
                        if (normalized == LYRICS_NOT_FOUND) continue
                        val validCandidate = withContext(Dispatchers.Default) {
                            LrcParser.isValidLyricsCandidate(normalized, duration)
                        }
                        if (!validCandidate) continue
                        val scriptCompatible = withContext(Dispatchers.Default) {
                            LyricsLanguageGuard.isScriptCompatible(expectedLanguage, normalized)
                        }
                        if (!scriptCompatible) {
                            runCatching {
                                Log.d(
                                    "LyricsHelper",
                                    "Rejected wrong-script lyrics from ${result.result.providerName} for expected=$expectedLanguage",
                                )
                            }
                            continue
                        }
                        val syncType = LrcParser.resolveSyncType(normalized, result.result.providerName)
                        val entry = result.copy(result = result.result.copy(lyrics = normalized, syncType = syncType))
                        if (results.any { it.result == entry.result }) continue
                        results += entry
                        callback(entry.result)
                    }
                } finally {
                    producer.cancel()
                    channel.cancel()
                }
            }
            if (results.isNotEmpty()) {
                synchronized(cacheLock) {
                    if (generation == cacheGeneration) {
                        cache.put(
                            request,
                            CachedResults(
                                results.sortedWith(
                                    compareByDescending<IndexedLyrics> {
                                        when (it.result.syncType) {
                                            LyricsSyncType.WORD -> 2
                                            LyricsSyncType.LINE -> 1
                                            LyricsSyncType.PLAIN -> 0
                                        }
                                    }.thenBy { it.index }
                                ).map { it.result },
                                SystemClock.elapsedRealtime() + SEARCH_CACHE_TTL_MS,
                            ),
                        )
                    }
                }
            }
        }

        private suspend fun fetchPriorityLyrics(
            providers: List<LyricsProvider>,
            request: RequestKey,
        ): LyricsLookupOutcome = supervisorScope {
            if (providers.isEmpty()) {
                return@supervisorScope LyricsLookupOutcome(LYRICS_NOT_FOUND, isConfirmedMiss = true, providerName = null)
            }
            val hadTimeout = java.util.concurrent.atomic.AtomicBoolean(false)
            val pending = providers.mapIndexed { index, provider ->
                async(Dispatchers.IO) {
                    providerPermits.withPermit {
                        val attempt = fetchProviderLyrics(provider, request)
                        if (attempt.timedOut) {
                            hadTimeout.set(true)
                        }
                        attempt.lyrics?.let { lyrics ->
                            withContext(Dispatchers.Default) {
                                Candidate(
                                    index = index,
                                    providerName = provider.name,
                                    lyrics = lyrics,
                                    quality = lyricsQuality(lyrics, provider.name),
                                )
                            }
                        }
                    }
                }
            }.toMutableList()
            val jobs = pending.toList()
            val completed = BooleanArray(providers.size)
            var best: Candidate? = null
            var deadline = SystemClock.elapsedRealtime() + FETCH_TIMEOUT_MS
            try {
                while (pending.isNotEmpty()) {
                    val remaining = deadline - SystemClock.elapsedRealtime()
                    if (remaining <= 0L) {
                        hadTimeout.set(true)
                        break
                    }
                    val (finished, result) = withTimeoutOrNull(remaining) {
                        select<Pair<Deferred<Candidate?>, Candidate?>> {
                            pending.forEach { deferred ->
                                deferred.onAwait { deferred to it }
                            }
                        }
                    } ?: run {
                        hadTimeout.set(true)
                        break
                    }
                    completed[jobs.indexOf(finished)] = true
                    pending.remove(finished)
                    if (result != null) {
                        val previous = best
                        if (previous == null || result.quality > previous.quality ||
                            (result.quality == previous.quality && result.index < previous.index)
                        ) {
                            best = result
                        }
                        val grace = if (best.quality == WORD_SYNCED_QUALITY) {
                            PROVIDER_PRIORITY_GRACE_MS
                        } else {
                            QUALITY_GRACE_MS
                        }
                        deadline = minOf(deadline, SystemClock.elapsedRealtime() + grace)
                    }
                    val selected = best
                    if (selected?.quality == WORD_SYNCED_QUALITY &&
                        (0 until selected.index).all { completed[it] }
                    ) break
                }
                val winning = best
                if (winning != null) {
                    LyricsLookupOutcome(
                        lyrics = winning.lyrics,
                        isConfirmedMiss = false,
                        providerName = winning.providerName,
                    )
                } else {
                    LyricsLookupOutcome(
                        lyrics = LYRICS_NOT_FOUND,
                        isConfirmedMiss = !hadTimeout.get(),
                        providerName = null,
                    )
                }
            } finally {
                jobs.forEach { it.cancel() }
            }
        }

        private suspend fun fetchProviderLyrics(
            provider: LyricsProvider,
            request: RequestKey,
        ): ProviderAttempt =
            try {
                val expectedLanguage = LyricsLanguageGuard.extractExpectedLanguage(request.title, request.album)
                val effectiveAlbum = LyricsLanguageGuard.resolveEffectiveAlbum(request.title, request.album)
                val result = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                    provider.getLyrics(
                        request.mediaId, request.title, request.artists, effectiveAlbum, request.duration,
                    ).also { currentCoroutineContext().ensureActive() }
                }
                if (result == null) {
                    logTimeout(provider)
                    ProviderAttempt(lyrics = null, timedOut = true)
                } else {
                    result.fold(
                        onSuccess = { lyrics ->
                            val validated = withContext(Dispatchers.Default) {
                                val normalized = LrcParser.lyricsOrNotFound(lyrics)
                                when {
                                    normalized == LYRICS_NOT_FOUND || !LrcParser.isValidLyricsCandidate(normalized, request.duration) -> null
                                    !LyricsLanguageGuard.isScriptCompatible(expectedLanguage, normalized) -> {
                                        runCatching {
                                            Log.d(
                                                "LyricsHelper",
                                                "Rejected wrong-script lyrics from ${provider.name} for expected=$expectedLanguage",
                                            )
                                        }
                                        null
                                    }
                                    else -> normalized
                                }
                            }
                            ProviderAttempt(lyrics = validated, timedOut = false)
                        },
                        onFailure = {
                            if (it is CancellationException) throw it
                            reportException(it)
                            ProviderAttempt(lyrics = null, timedOut = false)
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                ProviderAttempt(lyrics = null, timedOut = false)
            }

        private fun lyricsQuality(lyrics: String, providerName: String? = null): Int =
            when (LrcParser.resolveSyncType(lyrics, providerName)) {
                LyricsSyncType.WORD -> WORD_SYNCED_QUALITY
                LyricsSyncType.LINE -> 1
                LyricsSyncType.PLAIN -> 0
            }

        private fun logTimeout(provider: LyricsProvider) {
            GlobalLog.append(Log.WARN, "LyricsHelper", "Lyrics request timed out: ${provider.name}")
        }

        private fun isNetworkAvailable(): Boolean =
            try {
                networkConnectivity.isCurrentlyConnected()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                true
            }

        internal suspend fun orderedProviders(): List<LyricsProvider> {
            val preferences = context.dataStore.data.first()
            val preferredEnum =
                preferences[PreferredLyricsProviderKey]?.let { stored ->
                    PreferredLyricsProvider.entries.find { it.name == stored }
                }
            val orderStr = preferences[LyricsProviderOrderKey]
            val orderedEnums = deserializeLyricsProviderOrder(orderStr)
            val providerMap: Map<PreferredLyricsProvider, LyricsProvider> =
                mapOf(
                    PreferredLyricsProvider.LRCLIB to LrcLibLyricsProvider,
                    PreferredLyricsProvider.KUGOU to KuGouLyricsProvider,
                    PreferredLyricsProvider.BETTER_LYRICS to BetterLyricsProvider,
                    PreferredLyricsProvider.YOULY_PLUS to YouLyPlusLyricsProvider,
                    PreferredLyricsProvider.LASTWAVE_ORIGINALS to LastWaveOriginalsLyricsProvider,
                    PreferredLyricsProvider.SIMPMUSIC to SimpMusicLyricsProvider,
                    PreferredLyricsProvider.UNISON to UnisonLyricsProvider,
                )
            val preferredFirst = preferredEnum?.let { listOfNotNull(providerMap[it]) }.orEmpty()
            val userOrdered = orderedEnums.mapNotNull { providerMap[it] }
            val rest = baseProviders.filterNot { it in userOrdered || it in preferredFirst }
            return (preferredFirst + userOrdered + rest).distinct().filter { provider ->
                providerPreferenceKeys[provider]?.let { preferences[it] } ?: true
            }
        }

        fun cancelCurrentLyricsJob() {
        }

        fun clearCache() {
            synchronized(cacheLock) {
                cacheGeneration++
                cache.evictAll()
                singleLyricsCache.evictAll()
                inFlight.clear()
            }
        }

        private fun invalidateCache(request: RequestKey) {
            synchronized(cacheLock) {
                cacheGeneration++
                cache.remove(request)
                singleLyricsCache.remove(request)
                inFlight.remove(request)
            }
        }

        private data class RequestKey(
            val mediaId: String,
            val title: String,
            val artists: String,
            val album: String?,
            val duration: Int,
            val providers: List<String>,
        )

        private data class CachedResults(
            val results: List<LyricsResult>,
            val expiresAt: Long,
        )

        private data class IndexedLyrics(
            val index: Int,
            val result: LyricsResult,
        )

        private data class Candidate(
            val index: Int,
            val providerName: String,
            val lyrics: String,
            val quality: Int,
        )

        private data class ProviderAttempt(
            val lyrics: String?,
            val timedOut: Boolean,
        )

        data class LyricsLookupOutcome(
            val lyrics: String,
            val isConfirmedMiss: Boolean,
            val providerName: String? = null,
        )

        companion object {
            private const val SEARCH_CACHE_BYTES = 8 * 1024 * 1024
            private const val SINGLE_CACHE_BYTES = 4 * 1024 * 1024
            private const val MAX_CONCURRENT_PROVIDERS = 6
            private const val FETCH_TIMEOUT_MS = 7_500L
            private const val PROVIDER_TIMEOUT_MS = 5_000L
            private const val QUALITY_GRACE_MS = 1_800L
            private const val PROVIDER_PRIORITY_GRACE_MS = 450L
            private const val SEARCH_CACHE_TTL_MS = 120_000L
            private const val WORD_SYNCED_QUALITY = 2
        }
    }

data class LyricsResult(
    val providerName: String,
    val lyrics: String,
    val syncType: LyricsSyncType = LrcParser.resolveSyncType(lyrics, providerName),
)

object SharedLyricsEngine {
    private val lock = Any()

    @Volatile
    var okHttpClient: OkHttpClient = createOkHttpClient()
        private set

    @Volatile
    var httpClient: HttpClient = createHttpClient(okHttpClient)
        private set

    init {
        BetterLyrics.setClient(httpClient)
    }

    fun createOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .dns(YouTube.dns)
            .proxy(YouTube.streamOkHttpProxy)
            .apply {
                val username = YouTube.proxyUsername
                val password = YouTube.proxyPassword
                if (!username.isNullOrBlank() && !password.isNullOrBlank()) {
                    proxyAuthenticator { _, response ->
                        val credential = Credentials.basic(username, password)
                        response.request
                            .newBuilder()
                            .header("Proxy-Authorization", credential)
                            .build()
                    }
                }
            }
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .writeTimeout(9, TimeUnit.SECONDS)
            .build()

    fun createHttpClient(okHttp: OkHttpClient = createOkHttpClient()): HttpClient =
        HttpClient(OkHttp) {
            engine {
                preconfigured = okHttp
            }
            install(ContentNegotiation) {
                json(
                    Json {
                        isLenient = true
                        ignoreUnknownKeys = true
                        explicitNulls = false
                        coerceInputValues = true
                    }
                )
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 9_000
                connectTimeoutMillis = 6_000
                socketTimeoutMillis = 9_000
            }
            expectSuccess = false
        }

    fun update(preferences: Preferences? = null) {
        synchronized(lock) {
            val oldClient = httpClient
            val newOkHttp = createOkHttpClient()
            val newClient = createHttpClient(newOkHttp)

            okHttpClient = newOkHttp
            httpClient = newClient

            BetterLyrics.setClient(newClient)

            runCatching { oldClient.close() }
        }
    }
}
