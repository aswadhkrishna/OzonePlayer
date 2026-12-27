/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.home.trending

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.constants.CountryCodeToName
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.pages.ChartsPage
import moe.rukamori.archivetune.lowdata.LowDataManager
import moe.rukamori.archivetune.personalization.CandidateSourceType
import moe.rukamori.archivetune.personalization.ForYouRecommendationEngine
import moe.rukamori.archivetune.personalization.HomeImpressionStore
import moe.rukamori.archivetune.personalization.ListeningSignalsSnapshot
import moe.rukamori.archivetune.personalization.MusicGenreOption
import moe.rukamori.archivetune.personalization.MusicLanguageCatalog
import moe.rukamori.archivetune.personalization.MusicMoodOption
import moe.rukamori.archivetune.personalization.MusicTastePreferences
import moe.rukamori.archivetune.personalization.RecommendationCandidate
import moe.rukamori.archivetune.personalization.RecommendationEngineInput
import moe.rukamori.archivetune.personalization.RecommendationFeedbackState
import moe.rukamori.archivetune.personalization.RecommendationReason
import moe.rukamori.archivetune.personalization.RecommendationReasonType
import moe.rukamori.archivetune.personalization.ScoredRecommendation
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
private data class DiskChartCache(
    val timestamp: Long,
    val tracks: List<CachedTrack>,
    val tasteFingerprint: String = "",
)

@Serializable
private data class CachedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val album: String? = null,
    val durationSeconds: Int? = null,
    val isApple: Boolean = false,
    val isJioSaavn: Boolean = false,
    val isLocal: Boolean = false,
    val explicit: Boolean = false,
    val encryptedMediaUrl: String? = null,
    val languageHint: String? = null,
    val releaseYear: Int? = null,
    val reasonLabel: String? = null,
    val reasonType: String? = null,
    val reasonDetail: String? = null,
)

@Serializable
private data class AppleRssResponse(
    val feed: AppleRssFeed? = null,
)

@Serializable
private data class AppleRssFeed(
    val results: List<AppleRssSong>? = null,
)

@Serializable
private data class AppleRssSong(
    val id: String,
    val name: String,
    val artistName: String,
    val artworkUrl100: String? = null,
)

class TrendingRepository(
    private val context: Context,
    val matchCache: TrendingMatchCache = TrendingMatchCache(context),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient =
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()

    val resolver = TrendingResolver(
        matchCache = matchCache,
        originalArtworkResolver = OriginalArtworkResolver(httpClient),
    )

    fun getCachedOriginalArtwork(trackId: String): String? =
        resolver.originalArtworkResolver.getCachedArtwork(trackId)

    suspend fun resolveFlaggedJioSaavnArtworks(
        tracks: List<TrendingTrack>,
        onResolved: suspend (trackId: String, artworkUrl: String) -> Unit,
    ) {
        resolver.originalArtworkResolver.resolveFlaggedArtworks(tracks, onResolved)
    }

    private val cacheDir = File(context.cacheDir, "trending").apply { mkdirs() }
    private val recommendationEngine = ForYouRecommendationEngine()

    @Volatile
    private var lastCandidatePool: List<RecommendationCandidate> = emptyList()

    @Volatile
    private var lastCandidateRegion: String = ""

    companion object {
        const val CHART_CACHE_TTL_MS = 6L * 60 * 60 * 1000 // 6 hours
        const val TOP_TRACKS_LIMIT = 24
        const val HERO_TARGET_COUNT = 12
    }

    fun resolveEffectiveRegion(trendingRegionSetting: String, contentCountrySetting: String): Pair<String, String> {
        val rawCode =
            if (trendingRegionSetting.isNotBlank() && trendingRegionSetting != "auto" && trendingRegionSetting != "system") {
                trendingRegionSetting
            } else if (contentCountrySetting.isNotBlank() && contentCountrySetting != "system") {
                contentCountrySetting
            } else {
                Locale.getDefault().country.takeIf { it.isNotBlank() } ?: "US"
            }

        val regionCode = rawCode.uppercase(Locale.US)
        val displayName =
            CountryCodeToName[regionCode]
                ?: Locale("", regionCode).displayCountry.takeIf { it.isNotBlank() }
                ?: regionCode

        return regionCode to displayName
    }

    fun getCachedHeroTrending(
        regionCode: String,
        tasteFingerprint: String = "",
    ): List<TrendingTrack> {
        val fpSuffix = tasteFingerprint.takeIf { it.isNotBlank() }?.let { "_$it" } ?: ""
        val cacheFile = File(cacheDir, "hero_foryou_${regionCode}${fpSuffix}.json")
        val cached = readDiskCache(cacheFile)
            ?.takeIf { tasteFingerprint.isBlank() || it.tasteFingerprint == tasteFingerprint }
            ?: if (tasteFingerprint.isBlank()) {
                readDiskCache(File(cacheDir, "hero_trending_${regionCode}.json"))
                    ?: readDiskCache(File(cacheDir, "hero_trending_latest.json"))
            } else {
                null
            }
        return cached?.tracks?.map { it.toTrendingTrack() }.orEmpty()
    }

    data class PersonalizedFeedResult(
        val heroTracks: List<TrendingTrack>,
        val favouriteArtistTracks: List<TrendingTrack>,
        val discoverTracks: List<TrendingTrack>,
        val regionalChartTracks: List<TrendingTrack>,
        val detectedLanguage: String?,
        val tasteFingerprint: String,
    )

    suspend fun getPersonalizedForYou(
        regionCode: String,
        regionDisplayName: String,
        tastePreferences: MusicTastePreferences,
        listeningSignals: ListeningSignalsSnapshot,
        feedbackState: RecommendationFeedbackState,
        recentSongs: List<moe.rukamori.archivetune.db.entities.Song>,
        likedSongs: List<moe.rukamori.archivetune.db.entities.Song>,
        librarySongs: List<moe.rukamori.archivetune.db.entities.Song>,
        topArtists: List<moe.rukamori.archivetune.db.entities.Artist>,
        searchQueries: List<String>,
        similarSongs: List<SongItem>,
        blockedArtistIds: Set<String>,
        blockedArtistNames: Set<String>,
        hideExplicit: Boolean,
        hideVideo: Boolean,
        forceRefresh: Boolean = false,
    ): PersonalizedFeedResult =
        withContext(Dispatchers.IO) {
            val fingerprint = "${tastePreferences.fingerprint()}_${feedbackState.fingerprint()}"
            val heroCacheFile = File(cacheDir, "hero_foryou_${regionCode}_$fingerprint.json")
            val favCacheFile = File(cacheDir, "fav_foryou_${regionCode}_$fingerprint.json")
            val discoverCacheFile = File(cacheDir, "discover_foryou_${regionCode}_$fingerprint.json")

            val detectedLanguage =
                tastePreferences.primaryLanguageCode?.let { MusicLanguageCatalog.displayNameFor(it) }
                    ?: tastePreferences.selectedLanguageCodes.firstOrNull()?.let { MusicLanguageCatalog.displayNameFor(it) }
                    ?: detectUserTasteLanguage(recentSongs, topArtists, searchQueries)

            val isLowData = LowDataManager.isLowDataModeActive.value
            val now = System.currentTimeMillis()
            val cachedHero = if (forceRefresh) null else readDiskCache(heroCacheFile)?.takeIf { it.tasteFingerprint == fingerprint }
            val isHeroValid = cachedHero != null && (now - cachedHero.timestamp <= CHART_CACHE_TTL_MS)

            if (forceRefresh) {
                lastCandidatePool = emptyList()
            }

            if (!forceRefresh && cachedHero != null && (isLowData || isHeroValid) && cachedHero.tracks.size >= HERO_TARGET_COUNT) {
                val cachedFav = readDiskCache(favCacheFile)?.takeIf { it.tasteFingerprint == fingerprint }?.tracks?.map { it.toTrendingTrack() }.orEmpty()
                val cachedDiscover = readDiskCache(discoverCacheFile)?.takeIf { it.tasteFingerprint == fingerprint }?.tracks?.map { it.toTrendingTrack() }.orEmpty()
                val regional = getYouTubeTrending(regionCode, TrendingCategory.GLOBAL, forceRefresh = false)
                return@withContext PersonalizedFeedResult(
                    heroTracks = cachedHero.tracks.map { it.toTrendingTrack() }.take(HERO_TARGET_COUNT),
                    favouriteArtistTracks = cachedFav,
                    discoverTracks = cachedDiscover,
                    regionalChartTracks = regional,
                    detectedLanguage = detectedLanguage,
                    tasteFingerprint = fingerprint,
                )
            }

            // Assemble candidates concurrently across regional charts, taste-guided search,
            // similar-track seeds, and playable library/local/liked tracks.
            val ytChartDeferred = async {
                runCatching { getYouTubeTrending(regionCode = regionCode, category = TrendingCategory.GLOBAL, forceRefresh = forceRefresh) }
                    .getOrDefault(emptyList())
            }
            val jioDeferred = async {
                runCatching {
                    getJioSaavnTrending(
                        regionCode = regionCode,
                        category = TrendingCategory.FOR_YOU,
                        detectedLanguage = detectedLanguage,
                        forceRefresh = forceRefresh,
                    )
                }.getOrDefault(emptyList())
            }
            val refreshEpoch = HomeImpressionStore.currentRefreshEpoch()
            val refreshSeed = HomeImpressionStore.currentRefreshSeed()
            val tasteQueryDeferred = async {
                if (isLowData && !forceRefresh) {
                    emptyList()
                } else {
                    fetchTasteGuidedCandidates(tastePreferences, detectedLanguage, refreshEpoch)
                }
            }

            val ytChartTracks = ytChartDeferred.await()
            val jioTracks = jioDeferred.await()
            val tasteQueryTracks = tasteQueryDeferred.await()

            val assembled = mutableListOf<RecommendationCandidate>()
            ytChartTracks.forEachIndexed { idx, track ->
                assembled += RecommendationCandidate(
                    track = track,
                    sourceType = CandidateSourceType.YOUTUBE_CHARTS,
                    sourceRank = idx,
                    languageHint = track.languageHint,
                    releaseYear = track.releaseYear,
                )
            }
            jioTracks.forEachIndexed { idx, track ->
                assembled += RecommendationCandidate(
                    track = track,
                    sourceType = CandidateSourceType.JIOSAAVN_CHARTS,
                    sourceRank = idx,
                    languageHint = track.languageHint ?: detectedLanguage,
                    releaseYear = track.releaseYear,
                )
            }
            tasteQueryTracks.forEachIndexed { idx, candidate ->
                assembled += candidate.copy(sourceRank = idx)
            }
            similarSongs.forEachIndexed { idx, song ->
                assembled += RecommendationCandidate(
                    track = song.toTrendingTrack(),
                    sourceType = CandidateSourceType.YOUTUBE_SIMILAR,
                    sourceRank = idx,
                )
            }

            // Local/library/recent/liked playable tracks (keeps offline & personalized rotation alive)
            val libraryPool = (likedSongs + recentSongs + librarySongs).distinctBy { it.id }.take(40)
            libraryPool.forEachIndexed { idx, song ->
                assembled += RecommendationCandidate(
                    track = song.toTrendingTrack(),
                    sourceType = CandidateSourceType.LOCAL_OR_LIBRARY,
                    sourceRank = idx,
                    releaseYear = song.song.year ?: song.album?.year,
                )
            }

            // Apple Music top songs only as supplemental backfill when pool is still small
            if (assembled.distinctBy { it.track.id }.size < 18 && (!isLowData || forceRefresh)) {
                val appleTracks = runCatching { getAppleTrending(regionCode = regionCode, forceRefresh = forceRefresh) }
                    .getOrDefault(emptyList())
                appleTracks.forEachIndexed { idx, track ->
                    assembled += RecommendationCandidate(
                        track = track,
                        sourceType = CandidateSourceType.APPLE_CHARTS,
                        sourceRank = idx,
                    )
                }
            }

            if (assembled.isNotEmpty()) {
                lastCandidatePool = assembled
                lastCandidateRegion = regionCode
            }

            val bundle = recommendationEngine.rank(
                RecommendationEngineInput(
                    candidates = assembled,
                    tastePreferences = tastePreferences,
                    listeningSignals = listeningSignals,
                    feedbackState = feedbackState,
                    recentSongs = recentSongs,
                    likedSongs = likedSongs,
                    topArtists = topArtists,
                    searchQueries = searchQueries,
                    blockedArtistIds = blockedArtistIds,
                    blockedArtistNames = blockedArtistNames,
                    hideExplicit = hideExplicit,
                    hideVideo = hideVideo,
                    regionDisplayName = regionDisplayName,
                    refreshSeed = refreshSeed,
                    recentlyShownPenalties = HomeImpressionStore.penaltiesSnapshot(),
                ),
            )

            val heroTracks = bundle.heroTracks.map { it.toAnnotatedTrendingTrack() }
            val favTracks = bundle.favouriteArtistTracks.map { it.toAnnotatedTrendingTrack() }
            val discoverTracks = bundle.discoverTracks.map { it.toAnnotatedTrendingTrack() }

            if (heroTracks.isNotEmpty()) {
                writeDiskCache(heroCacheFile, heroTracks, tasteFingerprint = fingerprint)
                writeDiskCache(favCacheFile, favTracks, tasteFingerprint = fingerprint)
                writeDiskCache(discoverCacheFile, discoverTracks, tasteFingerprint = fingerprint)
                HomeImpressionStore.recordShown((heroTracks + favTracks + discoverTracks).map { it.id })
            }

            val fallbackHero = if (heroTracks.isNotEmpty()) heroTracks else cachedHero?.tracks?.map { it.toTrendingTrack() }.orEmpty()
            PersonalizedFeedResult(
                heroTracks = fallbackHero,
                favouriteArtistTracks = favTracks,
                discoverTracks = discoverTracks,
                regionalChartTracks = ytChartTracks,
                detectedLanguage = detectedLanguage,
                tasteFingerprint = fingerprint,
            )
        }

    /**
     * Re-ranks already fetched candidates in memory when preferences or feedback change,
     * avoiding redundant network requests on recomposition or feedback taps.
     */
    suspend fun rerankCachedCandidatesIfAvailable(
        regionCode: String,
        regionDisplayName: String,
        tastePreferences: MusicTastePreferences,
        listeningSignals: ListeningSignalsSnapshot,
        feedbackState: RecommendationFeedbackState,
        recentSongs: List<moe.rukamori.archivetune.db.entities.Song>,
        likedSongs: List<moe.rukamori.archivetune.db.entities.Song>,
        topArtists: List<moe.rukamori.archivetune.db.entities.Artist>,
        searchQueries: List<String>,
        blockedArtistIds: Set<String>,
        blockedArtistNames: Set<String>,
        hideExplicit: Boolean,
        hideVideo: Boolean,
    ): PersonalizedFeedResult? =
        withContext(Dispatchers.IO) {
            if (lastCandidateRegion != regionCode || lastCandidatePool.isEmpty()) return@withContext null
            val fingerprint = "${tastePreferences.fingerprint()}_${feedbackState.fingerprint()}"
            val detectedLanguage =
                tastePreferences.primaryLanguageCode?.let { MusicLanguageCatalog.displayNameFor(it) }
                    ?: tastePreferences.selectedLanguageCodes.firstOrNull()?.let { MusicLanguageCatalog.displayNameFor(it) }
                    ?: detectUserTasteLanguage(recentSongs, topArtists, searchQueries)

            val bundle = recommendationEngine.rank(
                RecommendationEngineInput(
                    candidates = lastCandidatePool,
                    tastePreferences = tastePreferences,
                    listeningSignals = listeningSignals,
                    feedbackState = feedbackState,
                    recentSongs = recentSongs,
                    likedSongs = likedSongs,
                    topArtists = topArtists,
                    searchQueries = searchQueries,
                    blockedArtistIds = blockedArtistIds,
                    blockedArtistNames = blockedArtistNames,
                    hideExplicit = hideExplicit,
                    hideVideo = hideVideo,
                    regionDisplayName = regionDisplayName,
                    refreshSeed = HomeImpressionStore.currentRefreshSeed(),
                    recentlyShownPenalties = HomeImpressionStore.penaltiesSnapshot(),
                ),
            )
            val heroTracks = bundle.heroTracks.map { it.toAnnotatedTrendingTrack() }
            val favTracks = bundle.favouriteArtistTracks.map { it.toAnnotatedTrendingTrack() }
            val discoverTracks = bundle.discoverTracks.map { it.toAnnotatedTrendingTrack() }

            if (heroTracks.isNotEmpty()) {
                writeDiskCache(File(cacheDir, "hero_foryou_${regionCode}_$fingerprint.json"), heroTracks, fingerprint)
                writeDiskCache(File(cacheDir, "fav_foryou_${regionCode}_$fingerprint.json"), favTracks, fingerprint)
                writeDiskCache(File(cacheDir, "discover_foryou_${regionCode}_$fingerprint.json"), discoverTracks, fingerprint)
            }

            PersonalizedFeedResult(
                heroTracks = heroTracks,
                favouriteArtistTracks = favTracks,
                discoverTracks = discoverTracks,
                regionalChartTracks = lastCandidatePool
                    .filter { it.sourceType == CandidateSourceType.YOUTUBE_CHARTS }
                    .map { it.track },
                detectedLanguage = detectedLanguage,
                tasteFingerprint = fingerprint,
            )
        }

    private suspend fun fetchTasteGuidedCandidates(
        tastePreferences: MusicTastePreferences,
        detectedLanguage: String?,
        refreshEpoch: Int = 1,
    ): List<RecommendationCandidate> =
        coroutineScope {
            val queries = mutableListOf<Triple<String, String?, String?>>()

            val langPool = buildList {
                tastePreferences.primaryLanguageCode?.let { add(it) }
                tastePreferences.selectedLanguageCodes.forEach { if (it !in this) add(it) }
            }
            val moodTokens = tastePreferences.moodIds
                .flatMap { MusicMoodOption.fromId(it)?.keywordTokens.orEmpty() }
                .distinct()
            val genreTokens = tastePreferences.genreIds
                .flatMap { MusicGenreOption.fromId(it)?.keywordTokens.orEmpty() }
                .distinct()
            val tasteWords = (moodTokens + genreTokens).distinct()

            val primaryLang = if (langPool.isNotEmpty()) langPool[refreshEpoch % langPool.size] else null
            val secondaryLang = if (langPool.size > 1) langPool[(refreshEpoch + 1) % langPool.size] else primaryLang
            val primaryWord = if (tasteWords.isNotEmpty()) tasteWords[refreshEpoch % tasteWords.size] else null
            val secondaryWord = if (tasteWords.size > 1) tasteWords[(refreshEpoch + 1) % tasteWords.size] else primaryWord

            if (primaryLang != null) {
                val langWord = MusicLanguageCatalog.queryKeywordFor(primaryLang)
                val q = listOfNotNull(langWord, primaryWord, "songs").joinToString(" ")
                queries += Triple(q, primaryLang, primaryWord)
            } else if (primaryWord != null) {
                queries += Triple("$primaryWord top songs", null, primaryWord)
            } else if (!detectedLanguage.isNullOrBlank()) {
                queries += Triple("$detectedLanguage hit songs", null, null)
            }

            val favArtists = tastePreferences.favouriteArtists
            if (favArtists.isNotEmpty()) {
                val pickedArtist = favArtists[refreshEpoch % favArtists.size]
                queries += Triple("${pickedArtist.name} songs", pickedArtist.languageHint, primaryWord)
            }

            if (secondaryLang != null && (secondaryLang != primaryLang || secondaryWord != primaryWord)) {
                val langWord = MusicLanguageCatalog.queryKeywordFor(secondaryLang)
                val q = listOfNotNull(langWord, secondaryWord, "music").joinToString(" ")
                queries += Triple(q, secondaryLang, secondaryWord)
            } else if (favArtists.size > 1) {
                val altArtist = favArtists[(refreshEpoch + 1) % favArtists.size]
                queries += Triple("${altArtist.name} top hits", altArtist.languageHint, secondaryWord)
            } else if (secondaryWord != null) {
                queries += Triple("$secondaryWord hits", secondaryLang, secondaryWord)
            }

            queries.distinctBy { it.first }.take(3).map { (query, langCode, moodHint) ->
                async {
                    runCatching {
                        val result = YouTube.search(query = query, filter = SearchFilter.FILTER_SONG, useAccountContext = false)
                            .getOrNull()
                        result?.items
                            ?.filterIsInstance<SongItem>()
                            ?.take(10)
                            ?.mapIndexed { idx, song ->
                                RecommendationCandidate(
                                    track = song.toTrendingTrack(languageHint = langCode),
                                    sourceType = CandidateSourceType.YOUTUBE_TASTE_QUERY,
                                    sourceRank = idx,
                                    languageHint = langCode,
                                    genreOrMoodHints = listOfNotNull(moodHint),
                                )
                            }.orEmpty()
                    }.getOrDefault(emptyList())
                }
            }.flatMap { it.await() }
        }

    private fun SongItem.toTrendingTrack(languageHint: String? = null): TrendingTrack =
        TrendingTrack(
            id = id,
            title = title,
            artist = artists.joinToString(", ") { it.name },
            artworkUrl = normalizeToSquareHighResArtwork(thumbnail),
            durationSeconds = duration,
            isApple = false,
            isJioSaavn = false,
            explicit = explicit,
            languageHint = languageHint,
            youtubeSongItem = this,
        )

    private fun moe.rukamori.archivetune.db.entities.Song.toTrendingTrack(): TrendingTrack =
        TrendingTrack(
            id = id,
            title = song.title,
            artist = artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" },
            artworkUrl = normalizeToSquareHighResArtwork(song.thumbnailUrl),
            durationSeconds = song.duration.takeIf { it > 0 },
            isApple = false,
            isJioSaavn = id.startsWith("jiosaavn_"),
            isLocal = song.isLocal,
            explicit = song.explicit,
            releaseYear = song.year ?: album?.year,
            youtubeSongItem =
                if (!song.isLocal && !id.startsWith("jiosaavn_")) {
                    SongItem(
                        id = id,
                        title = song.title,
                        artists = artists.map {
                            moe.rukamori.archivetune.innertube.models.Artist(name = it.name, id = it.id)
                        },
                        thumbnail = song.thumbnailUrl.orEmpty(),
                        explicit = song.explicit,
                        duration = song.duration.takeIf { it > 0 },
                        endpoint = moe.rukamori.archivetune.innertube.models.WatchEndpoint(videoId = id),
                    )
                } else {
                    null
                },
        )

    private fun ScoredRecommendation.toAnnotatedTrendingTrack(): TrendingTrack =
        track.copy(
            languageHint = detectedLanguageCode ?: track.languageHint,
            reasonLabel = formatReasonLabel(primaryReason),
            reasonType = primaryReason.type.name,
            reasonDetail = primaryReason.detail,
        )

    private fun formatReasonLabel(reason: RecommendationReason): String =
        when (reason.type) {
            RecommendationReasonType.MORE_LIKE_THIS -> "More like ${reason.detail}"
            RecommendationReasonType.FAVOURITE_ARTIST -> "Favourite artist · ${reason.detail}"
            RecommendationReasonType.HIGH_AFFINITY_ARTIST -> "Because you listen to ${reason.detail}"
            RecommendationReasonType.PRIMARY_LANGUAGE,
            RecommendationReasonType.SELECTED_LANGUAGE,
            -> "For you · ${reason.detail}"
            RecommendationReasonType.MOOD_OR_GENRE -> "Matches ${reason.detail} taste"
            RecommendationReasonType.ERA -> "${reason.detail} era pick"
            RecommendationReasonType.REPLAY_OR_LIKED -> "In your rotation"
            RecommendationReasonType.SEARCH_INTEREST -> "From your search · ${reason.detail}"
            RecommendationReasonType.DISCOVERY_PICK -> "Discover something new"
            RecommendationReasonType.REGIONAL_TRENDING -> "Trending in ${reason.detail}"
        }

    suspend fun getHeroTrending(
        regionCode: String,
        recentSongs: List<moe.rukamori.archivetune.db.entities.Song>,
        searchQueries: List<String>,
        forceRefresh: Boolean = false,
    ): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            val cacheFile = File(cacheDir, "hero_trending_${regionCode}.json")
            val fallbackCacheFile = File(cacheDir, "hero_trending_latest.json")
            val isLowData = LowDataManager.isLowDataModeActive.value
            val now = System.currentTimeMillis()

            val cached = readDiskCache(cacheFile) ?: readDiskCache(fallbackCacheFile)
            val isCacheValid = cached != null && (now - cached.timestamp <= CHART_CACHE_TTL_MS)

            if (!forceRefresh && cached != null && (isLowData || isCacheValid)) {
                return@withContext cached.tracks.map { it.toTrendingTrack() }
            }

            // Separate trending source from YouTube Music charts and JioSaavn
            val ytDeferred = async { runCatching { getYouTubeTrending(regionCode = regionCode, forceRefresh = forceRefresh) }.getOrDefault(emptyList()) }
            val jioSaavnDeferred = async { runCatching { getJioSaavnTrending(regionCode = regionCode, forceRefresh = forceRefresh) }.getOrDefault(emptyList()) }

            val ytTracks = ytDeferred.await()
            val jioSaavnTracks = jioSaavnDeferred.await()

            // Merge both trending sources into a combined pool
            val combinedTracks = mutableListOf<TrendingTrack>()
            val seenKeys = mutableSetOf<String>()
            val maxLen = maxOf(ytTracks.size, jioSaavnTracks.size)
            for (i in 0 until maxLen) {
                if (i < ytTracks.size) {
                    val t = ytTracks[i]
                    val key = "${t.title.trim().lowercase(Locale.ROOT)}_${t.artist.trim().lowercase(Locale.ROOT)}"
                    if (seenKeys.add(key)) combinedTracks.add(t)
                }
                if (i < jioSaavnTracks.size) {
                    val t = jioSaavnTracks[i]
                    val key = "${t.title.trim().lowercase(Locale.ROOT)}_${t.artist.trim().lowercase(Locale.ROOT)}"
                    if (seenKeys.add(key)) combinedTracks.add(t)
                }
            }

            if (combinedTracks.isNotEmpty()) {
                val personalized = personalizeTracks(combinedTracks, recentSongs, searchQueries)
                writeDiskCache(cacheFile, personalized)
                writeDiskCache(fallbackCacheFile, personalized)
                return@withContext personalized
            }

            // Fallback to cached if available
            cached?.tracks?.map { it.toTrendingTrack() } ?: emptyList()
        }

    suspend fun getYouTubeTrending(
        regionCode: String,
        category: TrendingCategory = TrendingCategory.FOR_YOU,
        detectedLanguage: String? = null,
        forceRefresh: Boolean = false,
    ): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            val langSlug = if (category == TrendingCategory.FOR_YOU) detectedLanguage?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: "" else ""
            val cacheKey = "yt_${regionCode}_${category.id}${if (langSlug.isNotBlank()) "_$langSlug" else ""}.json"
            val cacheFile = File(cacheDir, cacheKey)
            val isLowData = LowDataManager.isLowDataModeActive.value
            val now = System.currentTimeMillis()

            val cached = readDiskCache(cacheFile)
            val isCacheValid = cached != null && (now - cached.timestamp <= CHART_CACHE_TTL_MS)

            // In low data mode, never auto-refresh if any cache exists unless pull-to-refresh
            if (!forceRefresh && cached != null && (isLowData || isCacheValid)) {
                return@withContext cached.tracks.map { it.toTrendingTrack() }
            }

            // Fetch from YouTube based on category
            val freshTracks = when (category) {
                TrendingCategory.GLOBAL -> fetchYouTubeTrendingFromNetwork(regionCode)
                TrendingCategory.FOR_YOU -> {
                    if (!detectedLanguage.isNullOrBlank()) {
                        val searchTracks = fetchYouTubeTrendingByQuery("$detectedLanguage trending songs")
                        if (searchTracks.isNotEmpty()) searchTracks else fetchYouTubeTrendingFromNetwork(regionCode)
                    } else {
                        fetchYouTubeTrendingFromNetwork(regionCode)
                    }
                }
                else -> {
                    val searchTracks = fetchYouTubeTrendingByQuery("${category.searchKeyword} trending songs")
                    if (searchTracks.isNotEmpty()) searchTracks else fetchYouTubeTrendingFromNetwork(regionCode)
                }
            }

            if (freshTracks.isNotEmpty()) {
                writeDiskCache(cacheFile, freshTracks)
                return@withContext freshTracks
            }

            // Fallback to cached if available
            cached?.tracks?.map { it.toTrendingTrack() } ?: emptyList()
        }

    suspend fun getAppleTrending(
        regionCode: String,
        category: TrendingCategory = TrendingCategory.FOR_YOU,
        forceRefresh: Boolean = false,
    ): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            val cacheFile = File(cacheDir, "apple_chart_${regionCode}.json")
            val isLowData = LowDataManager.isLowDataModeActive.value
            val now = System.currentTimeMillis()

            val cached = readDiskCache(cacheFile)
            val isCacheValid = cached != null && (now - cached.timestamp <= CHART_CACHE_TTL_MS)

            if (!forceRefresh && cached != null && (isLowData || isCacheValid)) {
                return@withContext cached.tracks.map { it.toTrendingTrack() }
            }

            val freshTracks = fetchAppleTrendingFromNetwork(regionCode)
            if (freshTracks.isNotEmpty()) {
                writeDiskCache(cacheFile, freshTracks)
                return@withContext freshTracks
            }

            cached?.tracks?.map { it.toTrendingTrack() } ?: emptyList()
        }

    suspend fun getJioSaavnTrending(
        regionCode: String,
        category: TrendingCategory = TrendingCategory.FOR_YOU,
        detectedLanguage: String? = null,
        forceRefresh: Boolean = false,
    ): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            val langSlug = if (category == TrendingCategory.FOR_YOU) detectedLanguage?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: "" else ""
            val cacheKey = "jiosaavn_${regionCode}_${category.id}${if (langSlug.isNotBlank()) "_$langSlug" else ""}.json"
            val cacheFile = File(cacheDir, cacheKey)
            val isLowData = LowDataManager.isLowDataModeActive.value
            val now = System.currentTimeMillis()

            val cached = readDiskCache(cacheFile)
            val isCacheValid = cached != null && (now - cached.timestamp <= CHART_CACHE_TTL_MS)

            if (!forceRefresh && cached != null && (isLowData || isCacheValid)) {
                return@withContext resolver.originalArtworkResolver.applyCachedArtworks(
                    cached.tracks.map { it.toTrendingTrack() },
                )
            }

            val freshTracks = when (category) {
                TrendingCategory.GLOBAL -> fetchJioSaavnTrendingFromNetwork()
                TrendingCategory.FOR_YOU -> {
                    if (!detectedLanguage.isNullOrBlank()) {
                        fetchJioSaavnTrendingSearch("$detectedLanguage trending songs")
                    } else {
                        fetchJioSaavnTrendingFromNetwork()
                    }
                }
                else -> {
                    fetchJioSaavnTrendingSearch("${category.searchKeyword} trending songs")
                }
            }

            if (freshTracks.isNotEmpty()) {
                writeDiskCache(cacheFile, freshTracks)
                return@withContext resolver.originalArtworkResolver.applyCachedArtworks(freshTracks)
            }

            resolver.originalArtworkResolver.applyCachedArtworks(
                cached?.tracks?.map { it.toTrendingTrack() } ?: emptyList(),
            )
        }

    fun normalizeToSquareHighResArtwork(
        url: String?,
        targetPx: Int = 544,
    ): String? {
        if (url.isNullOrBlank()) return null
        if (LowDataManager.isLowDataModeActive.value) return url
        return url.resolveHighResArtworkUrl(targetPx = targetPx)
    }

    fun detectUserTasteLanguage(
        recentSongs: List<moe.rukamori.archivetune.db.entities.Song>,
        allArtists: List<moe.rukamori.archivetune.db.entities.Artist>,
        searchQueries: List<String>,
    ): String? {
        var malayalamScore = 0
        var tamilScore = 0
        var hindiScore = 0
        var englishScore = 0

        fun checkText(text: String, weight: Int = 3) {
            for (ch in text) {
                when (ch) {
                    in '\u0D00'..'\u0D7F' -> malayalamScore += weight
                    in '\u0B80'..'\u0BFF' -> tamilScore += weight
                    in '\u0900'..'\u097F' -> hindiScore += weight
                }
            }
        }

        recentSongs.forEach { song ->
            checkText(song.song.title, weight = 2)
            song.artists.forEach { checkText(it.name, weight = 3) }
        }
        allArtists.forEach { checkText(it.artist.name, weight = 3) }
        searchQueries.forEach { checkText(it, weight = 2) }

        val allTextTokens = buildList {
            addAll(recentSongs.map { it.song.title.lowercase(Locale.ROOT) })
            addAll(recentSongs.flatMap { it.artists }.map { it.name.lowercase(Locale.ROOT) })
            addAll(allArtists.map { it.artist.name.lowercase(Locale.ROOT) })
            addAll(searchQueries.map { it.lowercase(Locale.ROOT) })
        }

        val malayalamKeywords = listOf(
            "sushin", "hesham", "deepak dev", "shaan rahman", "yesudas", "chithra",
            "mg sreekumar", "vineeth", "sithara", "job kurian", "harisankar", "rex vijayan",
            "jassie gift", "vidyasagar", "mohanlal", "mammootty", "prithviraj", "malayalam",
            "manjari", "sujatha", "alphons", "gopi sundar", "bijibal", "sharreth",
            "stephen devassy", "dabzee", "fejo", "thirumaali", "neeraj madhav", "jakes bejoy",
            "christo xavier", "vishnu vijay", "sanjeev t", "sooraj santhosh", "kallara", "pranavam"
        )
        val tamilKeywords = listOf(
            "anirudh", "a.r. rahman", "ar rahman", "yuvan", "ilaiyaraaja", "ilayaraja",
            "harris jayaraj", "sid sriram", "dhanush", "santhosh narayanan", "d. imman",
            "gv prakash", "tamil", "vijay antony", "hiphop tamizha", "sam c.s.", "sean roldan",
            "pradeep kumar", "dhibu ninan", "shweta mohan", "kollywood"
        )
        val hindiKeywords = listOf(
            "arijit", "pritam", "badshah", "sachin-jigar", "shreya ghoshal", "vishal-shekhar",
            "neha kakkar", "jubin nautiyal", "hindi", "bollywood", "kumar sanu", "alka yagnik",
            "sonu nigam", "udit narayan", "atif aslam", "kk", "armaan malik", "darshan raval",
            "jasleen royal", "amit trivedi", "yo yo honey singh"
        )
        val englishKeywords = listOf(
            "taylor swift", "the weeknd", "ed sheeran", "billie eilish", "drake", "eminem",
            "coldplay", "linkin park", "imagine dragons", "dua lipa", "post malone", "bruno mars",
            "rock", "pop", "hip hop", "metal", "queen", "beatles", "metallica", "travis scott",
            "kanye", "maroon 5", "charlie puth", "shawn mendes", "justin bieber", "kendrick lamar",
            "rihanna", "adele", "lana del rey"
        )

        allTextTokens.forEach { token ->
            if (malayalamKeywords.any { token.contains(it) }) malayalamScore += 5
            if (tamilKeywords.any { token.contains(it) }) tamilScore += 5
            if (hindiKeywords.any { token.contains(it) }) hindiScore += 5
            if (englishKeywords.any { token.contains(it) }) englishScore += 4
        }

        val maxScore = maxOf(malayalamScore, tamilScore, hindiScore, englishScore)
        return if (maxScore >= 4) {
            when (maxScore) {
                malayalamScore -> "Malayalam"
                tamilScore -> "Tamil"
                hindiScore -> "Hindi"
                englishScore -> "English"
                else -> null
            }
        } else {
            null
        }
    }

    fun personalizeTracks(
        tracks: List<TrendingTrack>,
        recentSongs: List<moe.rukamori.archivetune.db.entities.Song>,
        searchQueries: List<String>,
        allArtists: List<moe.rukamori.archivetune.db.entities.Artist> = emptyList(),
    ): List<TrendingTrack> {
        if (tracks.isEmpty()) return emptyList()
        if (recentSongs.isEmpty() && searchQueries.isEmpty() && allArtists.isEmpty()) return tracks

        val recentArtists = recentSongs
            .flatMap { it.artists }
            .map { it.name.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .toSet()

        val topArtistNames = allArtists
            .map { it.artist.name.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .toSet()

        val recentTitleTokens = recentSongs
            .map { it.song.title.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .toSet()

        val cleanQueries = searchQueries
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length >= 2 }
            .toSet()

        val scoredTracks = tracks.mapIndexed { index, track ->
            val trackArtist = track.artist.trim().lowercase(Locale.ROOT)
            val trackTitle = track.title.trim().lowercase(Locale.ROOT)

            // Base ranking preservation: higher trending songs start with slight edge
            val baseScore = 1.0 - (index.toDouble() / tracks.size.coerceAtLeast(1)) * 0.25

            var affinityBoost = 0.0

            // 1. Top artist match from library playtime
            if (topArtistNames.any { top -> trackArtist.contains(top) || top.contains(trackArtist) }) {
                affinityBoost += 0.80
            }

            // 2. Artist match from recent listening history
            if (recentArtists.any { recent -> trackArtist.contains(recent) || recent.contains(trackArtist) }) {
                affinityBoost += 0.50
            }

            // 3. Artist match from recent search history
            if (cleanQueries.any { query -> trackArtist.contains(query) || query.contains(trackArtist) }) {
                affinityBoost += 0.40
            }

            // 4. Title match from search history or recent songs
            if (cleanQueries.any { query -> trackTitle.contains(query) } || recentTitleTokens.contains(trackTitle)) {
                affinityBoost += 0.30
            }

            // 5. Regional language / genre keyword matches
            val languageTokens = listOf("malayalam", "hindi", "tamil", "punjabi", "telugu", "kannada", "english", "rock", "pop", "hip hop", "rap", "edm", "lofi")
            val userInterestedLanguages = languageTokens.filter { lang ->
                cleanQueries.any { it.contains(lang) }
            }
            if (userInterestedLanguages.any { lang -> trackTitle.contains(lang) || trackArtist.contains(lang) }) {
                affinityBoost += 0.25
            }

            track to (baseScore + affinityBoost)
        }

        return scoredTracks.sortedByDescending { it.second }.map { it.first }
    }

    private suspend fun fetchYouTubeTrendingFromNetwork(regionCode: String): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            runCatching {
                val chartsPageResult = YouTube.getChartsPage(countryCode = regionCode)
                val chartsPage = chartsPageResult.getOrNull() ?: return@runCatching emptyList()

                // Strategy 1: Look for direct SongItems in sections
                val songItems = mutableListOf<SongItem>()

                // Gather songs across chart sections so we don't starve at 4-5 items
                for (section in chartsPage.sections) {
                    val directSongs = section.items.filterIsInstance<SongItem>()
                    if (directSongs.isNotEmpty()) {
                        songItems.addAll(directSongs)
                    }
                    if (songItems.distinctBy { it.id }.size < TOP_TRACKS_LIMIT) {
                        val playlistItem =
                            section.items.filterIsInstance<PlaylistItem>().firstOrNull {
                                it.title.contains("Trending", ignoreCase = true) ||
                                    it.title.contains("Top", ignoreCase = true)
                            } ?: section.items.filterIsInstance<PlaylistItem>().firstOrNull()
                        if (playlistItem != null) {
                            val playlistPage = YouTube.playlist(playlistItem.id).getOrNull()
                            if (playlistPage != null && playlistPage.songs.isNotEmpty()) {
                                songItems.addAll(playlistPage.songs)
                            }
                        }
                    }
                    if (songItems.distinctBy { it.id }.size >= TOP_TRACKS_LIMIT) break
                }

                songItems.distinctBy { it.id }.take(TOP_TRACKS_LIMIT).map { song ->
                    TrendingTrack(
                        id = song.id,
                        title = song.title,
                        artist = song.artists.joinToString(", ") { it.name },
                        artworkUrl = normalizeToSquareHighResArtwork(song.thumbnail),
                        durationSeconds = song.duration,
                        isApple = false,
                        isJioSaavn = false,
                        explicit = song.explicit,
                        youtubeSongItem = song,
                    )
                }
            }.getOrDefault(emptyList())
        }

    private suspend fun fetchAppleTrendingFromNetwork(regionCode: String): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(5000L) {
                runCatching {
                    val storefront = regionCode.lowercase(Locale.US)
                    val url = "https://rss.marketingtools.apple.com/api/v2/$storefront/music/most-played/15/songs.json"
                    val request =
                        Request.Builder()
                            .url(url)
                            .header("Accept", "application/json")
                            .header("User-Agent", "OzonePlayer/1.0")
                            .build()

                    val response = httpClient.newCall(request).execute()
                    if (!response.isSuccessful) return@runCatching emptyList()

                    val body = response.body?.string() ?: return@runCatching emptyList()
                    val parsed = json.decodeFromString<AppleRssResponse>(body)
                    val results = parsed.feed?.results.orEmpty()

                    results.take(TOP_TRACKS_LIMIT).map { song ->
                        val artwork = normalizeToSquareHighResArtwork(song.artworkUrl100)

                        TrendingTrack(
                            id = "apple_${song.id}",
                            title = song.name,
                            artist = song.artistName,
                            artworkUrl = artwork,
                            durationSeconds = null,
                            isApple = true,
                            explicit = false,
                        )
                    }
                }.getOrDefault(emptyList())
            } ?: emptyList()
        }

    private suspend fun fetchJioSaavnTrendingFromNetwork(): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(6000L) {
                runCatching {
                    val chartSongs = fetchJioSaavnChartPlaylist()
                    if (chartSongs.isNotEmpty()) {
                        return@runCatching chartSongs
                    }
                    fetchJioSaavnTrendingSearch()
                }.getOrDefault(emptyList())
            } ?: emptyList()
        }

    private fun fetchJioSaavnChartPlaylist(): List<TrendingTrack> {
        return try {
            val chartUrl = "https://www.jiosaavn.com/api.php?__call=content.getCharts&_format=json&_marker=0&api_version=4&ctx=web6dot0"
            val req = Request.Builder().url(chartUrl).header("User-Agent", "Mozilla/5.0").header("Accept", "application/json").build()
            val res = httpClient.newCall(req).execute()
            if (!res.isSuccessful) return emptyList()
            val body = res.body?.string().orEmpty()
            val root = json.parseToJsonElement(body) as? JsonArray ?: return emptyList()
            val firstChartId = (root.firstOrNull() as? JsonObject)?.get("id")?.toString()?.replace("\"", "").orEmpty()
            if (firstChartId.isBlank()) return emptyList()

            val detailsUrl = "https://www.jiosaavn.com/api.php?__call=playlist.getDetails&_format=json&_marker=0&api_version=4&ctx=web6dot0&listid=$firstChartId"
            val detailsReq = Request.Builder().url(detailsUrl).header("User-Agent", "Mozilla/5.0").header("Accept", "application/json").build()
            val detailsRes = httpClient.newCall(detailsReq).execute()
            if (!detailsRes.isSuccessful) return emptyList()
            val detailsBody = detailsRes.body?.string().orEmpty()
            val detailsRoot = json.parseToJsonElement(detailsBody) as? JsonObject ?: return emptyList()
            val songsArray = (detailsRoot["list"] as? JsonArray) ?: (detailsRoot["songs"] as? JsonArray) ?: return emptyList()

            parseJioSaavnSongsJsonArray(songsArray)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchYouTubeTrendingByQuery(query: String): List<TrendingTrack> =
        withContext(Dispatchers.IO) {
            runCatching {
                val searchResult = YouTube.search(query = query, filter = SearchFilter.FILTER_SONG).getOrNull()
                val songItems = searchResult?.items?.filterIsInstance<SongItem>().orEmpty()
                songItems.take(TOP_TRACKS_LIMIT).map { song ->
                    TrendingTrack(
                        id = song.id,
                        title = song.title,
                        artist = song.artists.joinToString(", ") { it.name },
                        artworkUrl = normalizeToSquareHighResArtwork(song.thumbnail),
                        durationSeconds = song.duration,
                        isApple = false,
                        isJioSaavn = false,
                        explicit = song.explicit,
                        youtubeSongItem = song,
                    )
                }
            }.getOrDefault(emptyList())
        }

    private fun fetchJioSaavnTrendingSearch(query: String = "trending songs"): List<TrendingTrack> {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val searchUrl = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=20&p=1&q=$encodedQuery"
            val req = Request.Builder().url(searchUrl).header("User-Agent", "Mozilla/5.0").header("Accept", "application/json").build()
            val res = httpClient.newCall(req).execute()
            if (!res.isSuccessful) return emptyList()
            val body = res.body?.string().orEmpty()
            val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
            val resultsArray = root["results"] as? JsonArray ?: return emptyList()

            parseJioSaavnSongsJsonArray(resultsArray)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseJioSaavnSongsJsonArray(array: JsonArray): List<TrendingTrack> {
        return array.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull
                ?: obj["song"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val title = unescapeHtml(rawTitle)
            val moreInfo = obj["more_info"] as? JsonObject
            val rawSubtitle = unescapeHtml(obj["subtitle"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val rawAlbum = unescapeHtml(moreInfo?.get("album")?.jsonPrimitive?.contentOrNull.orEmpty())
            val album = rawAlbum.ifBlank {
                rawSubtitle.substringAfter(" - ", "").trim()
            }.takeIf { it.isNotBlank() }

            val artistMap = moreInfo?.get("artistMap") as? JsonObject
            val primaryArtists = (artistMap?.get("primary_artists") as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.let(::unescapeHtml) }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                .orEmpty()

            val rawArtist = when {
                primaryArtists.isNotEmpty() -> primaryArtists.joinToString(", ")
                rawSubtitle.isNotBlank() -> rawSubtitle.substringBefore(" - ").trim()
                else -> unescapeHtml(moreInfo?.get("music")?.jsonPrimitive?.contentOrNull.orEmpty())
            }
            val artist = rawArtist.ifBlank { "Unknown Artist" }
            val rawImage = obj["image"]?.jsonPrimitive?.contentOrNull
            val image = normalizeToSquareHighResArtwork(rawImage)
            val duration = moreInfo?.get("duration")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            val encUrl = moreInfo?.get("encrypted_media_url")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
                ?: obj["encrypted_media_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

            if (id.isNotBlank() && title.isNotBlank()) {
                TrendingTrack(
                    id = "jiosaavn_$id",
                    title = title,
                    artist = artist,
                    artworkUrl = image,
                    album = album,
                    durationSeconds = duration,
                    isApple = false,
                    isJioSaavn = true,
                    explicit = false,
                    encryptedMediaUrl = encUrl,
                )
            } else null
        }.take(TOP_TRACKS_LIMIT)
    }

    private fun unescapeHtml(text: String): String {
        return text.replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun readDiskCache(cacheFile: File): DiskChartCache? =
        runCatching {
            if (!cacheFile.exists()) return null
            val text = cacheFile.readText()
            json.decodeFromString<DiskChartCache>(text)
        }.getOrNull()

    private fun writeDiskCache(
        cacheFile: File,
        tracks: List<TrendingTrack>,
        tasteFingerprint: String = "",
    ) {
        runCatching {
            val payload =
                DiskChartCache(
                    timestamp = System.currentTimeMillis(),
                    tasteFingerprint = tasteFingerprint,
                    tracks =
                        tracks.map {
                            CachedTrack(
                                id = it.id,
                                title = it.title,
                                artist = it.artist,
                                artworkUrl = it.artworkUrl,
                                album = it.album,
                                durationSeconds = it.durationSeconds,
                                isApple = it.isApple,
                                isJioSaavn = it.isJioSaavn,
                                isLocal = it.isLocal,
                                explicit = it.explicit,
                                encryptedMediaUrl = it.encryptedMediaUrl,
                                languageHint = it.languageHint,
                                releaseYear = it.releaseYear,
                                reasonLabel = it.reasonLabel,
                                reasonType = it.reasonType,
                                reasonDetail = it.reasonDetail,
                            )
                        },
                )
            cacheFile.writeText(json.encodeToString(payload))
        }
    }

    private fun CachedTrack.toTrendingTrack(): TrendingTrack {
        val resolvedArtwork = normalizeToSquareHighResArtwork(artworkUrl)
        return TrendingTrack(
            id = id,
            title = title,
            artist = artist,
            artworkUrl = resolvedArtwork,
            album = album,
            durationSeconds = durationSeconds,
            isApple = isApple,
            isJioSaavn = isJioSaavn,
            isLocal = isLocal,
            explicit = explicit,
            encryptedMediaUrl = encryptedMediaUrl,
            languageHint = languageHint,
            releaseYear = releaseYear,
            reasonLabel = reasonLabel,
            reasonType = reasonType,
            reasonDetail = reasonDetail,
            youtubeSongItem =
                if (!isApple && !isJioSaavn && !isLocal) {
                    SongItem(
                        id = id,
                        title = title,
                        artists = listOf(moe.rukamori.archivetune.innertube.models.Artist(name = artist, id = null)),
                        thumbnail = resolvedArtwork ?: "",
                        explicit = explicit,
                        duration = durationSeconds,
                        endpoint = moe.rukamori.archivetune.innertube.models.WatchEndpoint(videoId = id),
                    )
                } else {
                    null
                },
        )
    }
}
