/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import timber.log.Timber
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.update
import moe.rukamori.archivetune.constants.ContentCountryKey
import moe.rukamori.archivetune.constants.ShowTrendingOnHomeKey
import moe.rukamori.archivetune.constants.TrendingRegionKey
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.home.trending.TrendingCategory
import moe.rukamori.archivetune.home.trending.TrendingRepository
import moe.rukamori.archivetune.home.trending.TrendingSource
import moe.rukamori.archivetune.home.trending.TrendingUiState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.aicontentfilter.FilterAiContentUseCase
import moe.rukamori.archivetune.aicontentfilter.LoadAiContentFilterPolicyUseCase
import moe.rukamori.archivetune.auth.SwitchSavedYouTubeAccountUseCase
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.Album
import moe.rukamori.archivetune.db.entities.LocalItem
import moe.rukamori.archivetune.db.entities.SearchHistory
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.home.FilterCommunityPreviewsUseCase
import moe.rukamori.archivetune.home.HomeAction
import moe.rukamori.archivetune.home.HomeScreenState
import moe.rukamori.archivetune.home.LoadCommunityPlaylistPreviewsUseCase
import moe.rukamori.archivetune.home.ObserveHomePresentationPreferencesUseCase
import moe.rukamori.archivetune.home.PrepareCommunityHomePageUseCase
import moe.rukamori.archivetune.home.account.HomeAccountCoordinator
import moe.rukamori.archivetune.home.feed.HomeFeedCoordinator
import moe.rukamori.archivetune.home.quickpicks.HomeQuickPicksManager
import moe.rukamori.archivetune.home.recommendations.HomeLocalRecommendationsUseCase
import moe.rukamori.archivetune.home.recommendations.HomeSimilarRecommendationsUseCase
import moe.rukamori.archivetune.home.state.AccountChannelUiModel
import moe.rukamori.archivetune.home.state.AccountChannelsState
import moe.rukamori.archivetune.home.state.HomeContent
import moe.rukamori.archivetune.home.state.HomeLocalContent
import moe.rukamori.archivetune.home.state.HomeRemoteContent
import moe.rukamori.archivetune.home.state.HomeStateInputs
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.pages.HomePage
import moe.rukamori.archivetune.models.SimilarRecommendation
import moe.rukamori.archivetune.utils.SavedAccount
import moe.rukamori.archivetune.utils.SyncUtils
import moe.rukamori.archivetune.utils.reportException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.graphics.Color
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import moe.rukamori.archivetune.utils.ColorExtractor
import androidx.core.graphics.toColorInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.HideVideoKey
import moe.rukamori.archivetune.constants.OnboardingCompletedKey
import moe.rukamori.archivetune.constants.SpeedDialSongIdsKey
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.personalization.HomeImpressionStore
import moe.rukamori.archivetune.personalization.ListeningSignalsStore
import moe.rukamori.archivetune.personalization.TastePreferencesRepository
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get

@HiltViewModel
class HomeViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val syncUtils: SyncUtils,
    observeHomePresentationPreferences: ObserveHomePresentationPreferencesUseCase,
    private val prepareCommunityHomePage: PrepareCommunityHomePageUseCase,
    private val loadCommunityPlaylistPreviews: LoadCommunityPlaylistPreviewsUseCase,
    private val filterCommunityPreviews: FilterCommunityPreviewsUseCase,
    private val quickPicksManager: HomeQuickPicksManager,
    private val localRecommendations: HomeLocalRecommendationsUseCase,
    private val similarRecommendationsUseCase: HomeSimilarRecommendationsUseCase,
    private val accountCoordinator: HomeAccountCoordinator,
    private val feedCoordinator: HomeFeedCoordinator,
    private val tastePreferencesRepository: TastePreferencesRepository,
    private val listeningSignalsStore: ListeningSignalsStore,
) : ViewModel() {
    constructor(
        context: Context,
        database: MusicDatabase,
        syncUtils: SyncUtils,
        switchSavedYouTubeAccount: SwitchSavedYouTubeAccountUseCase,
        observeHomePresentationPreferences: ObserveHomePresentationPreferencesUseCase,
        loadAiContentFilterPolicy: LoadAiContentFilterPolicyUseCase,
        filterAiContent: FilterAiContentUseCase,
        prepareCommunityHomePage: PrepareCommunityHomePageUseCase,
        loadCommunityPlaylistPreviews: LoadCommunityPlaylistPreviewsUseCase,
        filterCommunityPreviews: FilterCommunityPreviewsUseCase,
    ) : this(
        context = context,
        database = database,
        syncUtils = syncUtils,
        observeHomePresentationPreferences = observeHomePresentationPreferences,
        prepareCommunityHomePage = prepareCommunityHomePage,
        loadCommunityPlaylistPreviews = loadCommunityPlaylistPreviews,
        filterCommunityPreviews = filterCommunityPreviews,
        quickPicksManager = HomeQuickPicksManager(context, database),
        localRecommendations = HomeLocalRecommendationsUseCase(context, database),
        similarRecommendationsUseCase = HomeSimilarRecommendationsUseCase(context, database, loadAiContentFilterPolicy, filterAiContent),
        accountCoordinator = HomeAccountCoordinator(context, syncUtils, switchSavedYouTubeAccount),
        feedCoordinator = HomeFeedCoordinator(context, database, loadAiContentFilterPolicy, filterAiContent),
        tastePreferencesRepository = TastePreferencesRepository(context),
        listeningSignalsStore = ListeningSignalsStore.getInstance(context),
    )

        private val isRefreshing = MutableStateFlow(false)
        private val isLoading = MutableStateFlow(false)
        private val isInitialLoadComplete = MutableStateFlow(false)
        private val loadError = MutableStateFlow<Int?>(null)
        private val isLoadingMore = MutableStateFlow(false)

        private val quickPicks = quickPicksManager.observe(viewModelScope)
        private val speedDialItems = MutableStateFlow<List<LocalItem>>(emptyList())
        private val forgottenFavorites = MutableStateFlow<List<Song>?>(null)
        private val keepListening = MutableStateFlow<List<LocalItem>?>(null)
        private val similarRecommendations = MutableStateFlow<List<SimilarRecommendation>?>(null)
        private val homePage = MutableStateFlow<HomePage?>(null)
        private val _communitySection = MutableStateFlow<HomePage.Section?>(null)
        val communitySection: StateFlow<HomePage.Section?> = _communitySection.asStateFlow()
        val trendingRepository = TrendingRepository(context)
        private val _trendingUiState = MutableStateFlow<TrendingUiState?>(null)
        val trendingUiState: StateFlow<TrendingUiState?> = _trendingUiState.asStateFlow()
        private var trendingJob: Job? = null
        private var refreshJob: Job? = null
        private val selectedChip = MutableStateFlow<HomePage.Chip?>(null)
        private val previousHomePage = MutableStateFlow<HomePage?>(null)
        private val previousCommunitySection = MutableStateFlow<HomePage.Section?>(null)
        private val communityPreviewGeneration = AtomicLong(0L)
        private var communityPreviewJob: Job? = null
        private val loadedCommunityPreviewCardIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

        private val _allLocalItems = MutableStateFlow<List<LocalItem>>(emptyList())
        val allLocalItems: StateFlow<List<LocalItem>> = _allLocalItems.asStateFlow()
        private val _allYtItems = MutableStateFlow<List<YTItem>>(emptyList())
        val allYtItems: StateFlow<List<YTItem>> = _allYtItems.asStateFlow()

        val accountName: StateFlow<String> = accountCoordinator.accountName
        val accountImageUrl: StateFlow<String?> = accountCoordinator.accountImageUrl
        val accountChannelsState: StateFlow<AccountChannelsState> = accountCoordinator.accountChannelsState

        private val _accountAccentColor = MutableStateFlow<Color?>(null)
        val accountAccentColor: StateFlow<Color?> = _accountAccentColor.asStateFlow()
        private val presentationPreferences = observeHomePresentationPreferences()
        private val showTasteSurveyPrompt =
            context.dataStore.data
                .map { it[OnboardingCompletedKey] }
                .distinctUntilChanged()
                .flatMapLatest { completed ->
                    if (completed == true) {
                        tastePreferencesRepository.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true)
                    } else {
                        flowOf(false)
                    }
                }.stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = false,
                )

    private val localContent =
            combine(
                quickPicks,
                speedDialItems,
                forgottenFavorites,
                keepListening,
            ) { quickPicks, speedDialItems, forgottenFavorites, keepListening ->
                HomeLocalContent(
                    quickPicks = quickPicks.orEmpty(),
                    speedDialItems = speedDialItems,
                    forgottenFavorites = forgottenFavorites.orEmpty(),
                    keepListening = keepListening.orEmpty(),
                )
            }

        private val remoteContent =
            combine(
                homePage,
                similarRecommendations,
                combine(
                    accountCoordinator.accountPlaylists,
                    accountCoordinator.accountName,
                    accountCoordinator.accountImageUrl,
                ) { playlists, name, img -> Triple(playlists, name, img) },
                _communitySection,
                _trendingUiState,
            ) { homePage, similarRecommendations, (accountPlaylists, accountName, accountImageUrl), communitySection, trendingState ->
                HomeRemoteContent(
                    homePage = homePage,
                    similarRecommendations = similarRecommendations.orEmpty(),
                    accountPlaylists = accountPlaylists.orEmpty(),
                    accountName = accountName,
                    accountImageUrl = accountImageUrl,
                    communitySection = communitySection,
                    trendingState = trendingState,
                )
            }

        private val homeContent =
            combine(
                localContent,
                remoteContent,
                selectedChip,
            ) { localContent, remoteContent, selectedChip ->
                HomeContent(
                    local = localContent,
                    remote = remoteContent,
                    selectedChip = selectedChip,
                )
            }

        val screenState: StateFlow<HomeScreenState> =
            combine(
                homeContent,
                presentationPreferences,
                isLoading,
                isInitialLoadComplete,
                loadError,
            ) { content, preferences, isLoading, isInitialLoadComplete, loadError ->
                HomeStateInputs(
                    content = content,
                    preferences = preferences,
                    isLoading = isLoading,
                    isInitialLoadComplete = isInitialLoadComplete,
                    loadError = loadError,
                )
            }.combine(
                combine(isRefreshing, isLoadingMore, showTasteSurveyPrompt) { isRefreshing, isLoadingMore, showSurvey ->
                    Triple(isRefreshing, isLoadingMore, showSurvey)
                },
            ) { inputs, flags ->
                inputs.copy(showTasteSurveyPrompt = flags.third).toScreenState(
                    isRefreshing = flags.first,
                    isLoadingMore = flags.second,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = HomeScreenState.Loading,
            )

        private var chipLoadJob: Job? = null

        private fun updateAllLocalItems() {
            _allLocalItems.value =
                (quickPicks.value.orEmpty() + forgottenFavorites.value.orEmpty() + keepListening.value.orEmpty())
                    .filter { it is Song || it is Album }
        }

        private fun updateAllYtItems() {
            val allItems: List<YTItem> =
                similarRecommendations.value?.flatMap { it.items }.orEmpty() +
                    homePage.value
                        ?.sections
                        ?.flatMap { it.items }
                        .orEmpty() +
                    _communitySection.value?.items.orEmpty()
            _allYtItems.value = allItems
        }

        companion object {
            private const val MIN_COMMUNITY_PREVIEW_ITEMS = 5
            private var cachedHomePage: HomePage? = null
            private var cachedCommunitySection: HomePage.Section? = null
        }

        private fun updateCommunitySection(section: HomePage.Section?, forceLoadPreviews: Boolean = false) {
            val generation = communityPreviewGeneration.incrementAndGet()
            communityPreviewJob?.cancel()
            communityPreviewJob = null
            _communitySection.value = section
            cachedCommunitySection = section
            val currentSection = section ?: return
            val needsPreviewLoad = currentSection.featuredCards.any { card ->
                card.itemIds.size < MIN_COMMUNITY_PREVIEW_ITEMS && card.id !in loadedCommunityPreviewCardIds
            }
            if (!needsPreviewLoad) return

            if (moe.rukamori.archivetune.lowdata.LowDataManager.isLowDataModeActive.value && !forceLoadPreviews) {
                Timber.tag("HomeDebug").d("Low data mode: postponing community playlist preview loading until scrolled")
                return
            }

            communityPreviewJob =
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        val enrichedSection =
                            filterCommunityPreviews(
                                loadCommunityPlaylistPreviews(currentSection),
                            )
                        loadedCommunityPreviewCardIds.addAll(enrichedSection.featuredCards.map { it.id })
                        if (communityPreviewGeneration.get() == generation) {
                            _communitySection.value = enrichedSection
                            cachedCommunitySection = enrichedSection
                            updateAllYtItems()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reportException(e)
                    }
                }
        }

        fun loadCommunityPreviewsOnScroll() {
            val section = _communitySection.value ?: return
            updateCommunitySection(section, forceLoadPreviews = true)
        }

    private suspend fun load(
        isPullToRefresh: Boolean = false,
        refreshSeed: Long = HomeImpressionStore.currentRefreshSeed(),
    ) {
            if (!isPullToRefresh) {
                delay(150.milliseconds)
                if (isLoading.value) return
            } else {
                loadedCommunityPreviewCardIds.clear()
            }
            isLoading.value = true
            loadError.value = null

            try {
                supervisorScope {
                    launch {
                        speedDialItems.value = localRecommendations.loadSpeedDial()
                    }
                    launch {
                        forgottenFavorites.value = localRecommendations.loadForgottenFavorites(refreshSeed)
                    }
                    launch {
                        keepListening.value = localRecommendations.loadKeepListening(refreshSeed)
                    }
                    launch {
                        if (moe.rukamori.archivetune.lowdata.LowDataManager.isLowDataModeActive.value && !isPullToRefresh && cachedHomePage != null) {
                            Timber.tag("HomeDebug").d("Low data mode: using cached feed without network request")
                            homePage.value = cachedHomePage
                            _communitySection.value = cachedCommunitySection
                        } else {
                            feedCoordinator.loadHome()
                                .onSuccess { page ->
                                    val prepared = prepareCommunityHomePage(page, allowStructuralFallback = true)
                                    homePage.value = prepared.homePage
                                    cachedHomePage = prepared.homePage
                                    updateCommunitySection(prepared.communitySection)
                                }.onFailure {
                                    reportException(it)
                                    loadError.value = R.string.error_unknown
                                    updateCommunitySection(null)
                                }
                        }
                    }
                    launch {
                        similarRecommendations.value = similarRecommendationsUseCase(refreshSeed)
                    }
                }

                updateAllLocalItems()
                updateAllYtItems()

                isInitialLoadComplete.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                loadError.value = R.string.error_unknown
            } finally {
                isInitialLoadComplete.value = true
                isLoading.value = false
            }
        }

        private fun loadMoreYouTubeItems(continuation: String?) {
            if (continuation == null || isLoadingMore.value) return

            viewModelScope.launch(Dispatchers.IO) {
                isLoadingMore.value = true
                try {
                    val nextSections = feedCoordinator.loadMore(continuation).getOrNull() ?: return@launch
                    val prepared =
                        prepareCommunityHomePage(
                            homePage = nextSections,
                            allowStructuralFallback = _communitySection.value == null,
                        )
                    if (_communitySection.value == null && prepared.communitySection != null) {
                        updateCommunitySection(prepared.communitySection)
                    }
                    homePage.value =
                        nextSections.copy(
                            chips = homePage.value?.chips,
                            sections = homePage.value?.sections.orEmpty() + prepared.homePage.sections,
                        )
                    updateAllYtItems()
                } finally {
                    isLoadingMore.value = false
                }
            }
        }

        private fun toggleChip(chip: HomePage.Chip?) {
            Timber.tag("HomeDebug").d(
                "toggleChip clicked: title=%s, hasParams=%b",
                chip?.title,
                !chip?.endpoint?.params.isNullOrBlank(),
            )
            chipLoadJob?.cancel()
            if (chip == null || chip == selectedChip.value && previousHomePage.value != null) {
                Timber.tag("HomeDebug").d("toggleChip deselected, restoring previous homePage")
                homePage.value = previousHomePage.value
                updateCommunitySection(previousCommunitySection.value)
                previousHomePage.value = null
                previousCommunitySection.value = null
                selectedChip.value = null
                updateAllYtItems()
                return
            }

            if (selectedChip.value == null) {
                previousHomePage.value = homePage.value
                previousCommunitySection.value = _communitySection.value
            }

            chipLoadJob =
                viewModelScope.launch(Dispatchers.IO) {
                    feedCoordinator.loadHome(chipParams = chip.endpoint?.params)
                        .onSuccess { nextSections ->
                            Timber.tag("HomeDebug").d(
                                "toggleChip SUCCESS: loaded %d sections: %s",
                                nextSections.sections.size,
                                nextSections.sections.map { it.title },
                            )
                            if (nextSections.sections.isEmpty()) {
                                Timber.tag("HomeDebug").w("toggleChip returned empty sections, ignoring")
                                if (selectedChip.value == null) {
                                    previousHomePage.value = null
                                    previousCommunitySection.value = null
                                }
                                return@onSuccess
                            }
                            selectedChip.value = chip
                            val filteredPage = nextSections.copy(chips = homePage.value?.chips)
                            val prepared = prepareCommunityHomePage(filteredPage, allowStructuralFallback = false)
                            homePage.value = prepared.homePage
                            updateCommunitySection(prepared.communitySection)
                            updateAllYtItems()
                        }.onFailure {
                            Timber.tag("HomeDebug").e(it, "toggleChip FAILED")
                            reportException(it)
                            if (selectedChip.value == null) {
                                previousHomePage.value = null
                                previousCommunitySection.value = null
                            }
                        }
                }
        }

        fun onAction(action: HomeAction) {
            when (action) {
                HomeAction.Refresh -> {
                    HomeImpressionStore.nextRefreshEpoch()
                    refresh()
                }
                HomeAction.RefreshForYou -> {
                    HomeImpressionStore.nextRefreshEpoch()
                    val seed = HomeImpressionStore.currentRefreshSeed()
                    viewModelScope.launch(Dispatchers.IO) {
                        supervisorScope {
                            launch {
                                quickPicksManager.refresh(seed)
                                updateAllLocalItems()
                            }
                            launch {
                                forgottenFavorites.value = localRecommendations.loadForgottenFavorites(seed)
                                updateAllLocalItems()
                            }
                            launch {
                                similarRecommendations.value = similarRecommendationsUseCase(seed)
                                updateAllYtItems()
                            }
                        }
                        val state = _trendingUiState.value
                        if (state != null) {
                            loadTrendingData(
                                regionCode = state.regionCode,
                                regionDisplayName = state.regionDisplayName,
                                category = state.selectedCategory,
                                forceRefresh = true,
                            )
                        }
                    }
                }
                HomeAction.DismissTasteSurvey -> {
                    viewModelScope.launch {
                        tastePreferencesRepository.dismissSurvey()
                    }
                }
                is HomeAction.NotInterestedTrack -> {
                    viewModelScope.launch {
                        tastePreferencesRepository.markTrackNotInterested(
                            trackId = action.track.id,
                            artistName = action.track.artist,
                        )
                    }
                }
                is HomeAction.MoreLikeThisTrack -> {
                    viewModelScope.launch {
                        tastePreferencesRepository.addMoreLikeThisSeed(
                            trackId = action.track.id,
                            title = action.track.title,
                            artistName = action.track.artist,
                        )
                    }
                }
                is HomeAction.SelectTrendingSource -> {
                    _trendingUiState.update { current ->
                        current?.copy(selectedSource = action.source)
                    }
                }
                is HomeAction.SelectTrendingCategory -> {
                    _trendingUiState.update { current ->
                        current?.copy(selectedCategory = action.category)
                    }
                    val state = _trendingUiState.value
                    if (state != null) {
                        loadTrendingData(
                            regionCode = state.regionCode,
                            regionDisplayName = state.regionDisplayName,
                            category = action.category,
                            forceRefresh = false,
                        )
                    }
                }
                HomeAction.LoadCommunityPreviews -> loadCommunityPreviewsOnScroll()
                is HomeAction.SelectChip -> toggleChip(action.chip)
                is HomeAction.LoadMore -> loadMoreYouTubeItems(action.continuation)
            }
        }

        private fun loadTrendingData(
            regionCode: String,
            regionDisplayName: String,
            category: TrendingCategory = _trendingUiState.value?.selectedCategory ?: TrendingCategory.FOR_YOU,
            forceRefresh: Boolean,
        ) {
            trendingJob?.cancel()
            trendingJob = viewModelScope.launch(Dispatchers.IO) {
                val tastePrefs = tastePreferencesRepository.currentTastePreferences()
                val feedbackState = tastePreferencesRepository.currentFeedbackState()
                val tasteFingerprint = "${tastePrefs.fingerprint()}_${feedbackState.fingerprint()}"

                val current = _trendingUiState.value ?: TrendingUiState()
                val isSameFingerprint = current.activeTasteFingerprint == tasteFingerprint
                val cachedHeroTracks = trendingRepository.getCachedHeroTrending(regionCode, tasteFingerprint)
                _trendingUiState.value =
                    current.copy(
                        regionCode = regionCode,
                        regionDisplayName = regionDisplayName,
                        selectedCategory = category,
                        hasExplicitTasteProfile = tastePrefs.hasExplicitPreferences,
                        activeTasteFingerprint = tasteFingerprint,
                        heroTracks =
                            when {
                                isSameFingerprint && current.heroTracks.isNotEmpty() -> current.heroTracks
                                cachedHeroTracks.isNotEmpty() -> cachedHeroTracks
                                else -> emptyList()
                            },
                        isLoading = (current.currentTracks.isEmpty() || !isSameFingerprint) && cachedHeroTracks.isEmpty(),
                    )

                // Retrieve user listening history, library & signals for personalization
                val recentSongs: List<Song> = runCatching { database.recentSongs(50).first() }.getOrDefault(emptyList())
                val likedSongs: List<Song> = runCatching { database.likedSongsByCreateDateAsc().first().take(40) }.getOrDefault(emptyList())
                val librarySongs: List<Song> = runCatching { database.songsByPlayTimeAsc().first().take(30) }.getOrDefault(emptyList())
                val allArtists: List<Artist> = runCatching { database.allArtistsByPlayTime().first() }.getOrDefault(emptyList())
                val searchHistory: List<SearchHistory> = runCatching { database.searchHistory("").first() }.getOrDefault(emptyList())
                val searchQueries: List<String> = searchHistory.map { it.query }
                val blockedArtistIds: Set<String> = runCatching { database.getBlockedArtistIds().toSet() }.getOrDefault(emptySet())
                val blockedArtistNames: Set<String> = allArtists
                    .filter { it.artist.blockedAt != null }
                    .map { it.artist.name }
                    .toSet()
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideo = context.dataStore.get(HideVideoKey, false)
                val listeningSignals = listeningSignalsStore.getSnapshot()
                val similarSongs = similarRecommendations.value
                    ?.flatMap { it.items }
                    ?.filterIsInstance<SongItem>()
                    .orEmpty()

                val personalizedDeferred = async {
                    trendingRepository.getPersonalizedForYou(
                        regionCode = regionCode,
                        regionDisplayName = regionDisplayName,
                        tastePreferences = tastePrefs,
                        listeningSignals = listeningSignals,
                        feedbackState = feedbackState,
                        recentSongs = recentSongs,
                        likedSongs = likedSongs,
                        librarySongs = librarySongs,
                        topArtists = allArtists,
                        searchQueries = searchQueries,
                        similarSongs = similarSongs,
                        blockedArtistIds = blockedArtistIds,
                        blockedArtistNames = blockedArtistNames,
                        hideExplicit = hideExplicit,
                        hideVideo = hideVideo,
                        forceRefresh = forceRefresh,
                    )
                }

                val personalized = personalizedDeferred.await()
                val detectedLanguage = personalized.detectedLanguage

                val ytDeferred = async { trendingRepository.getYouTubeTrending(regionCode, category, detectedLanguage, forceRefresh) }
                val jioSaavnDeferred = async { trendingRepository.getJioSaavnTrending(regionCode, category, detectedLanguage, forceRefresh) }
                val appleDeferred = async { trendingRepository.getAppleTrending(regionCode, category, forceRefresh) }

                val ytRaw = ytDeferred.await()
                val jioSaavnRaw = jioSaavnDeferred.await()
                val appleTracks = appleDeferred.await()

                val ytTracks = trendingRepository.personalizeTracks(ytRaw, recentSongs, searchQueries, allArtists)
                val jioSaavnTracks = trendingRepository.personalizeTracks(jioSaavnRaw, recentSongs, searchQueries, allArtists)

                _trendingUiState.value =
                    TrendingUiState(
                        selectedSource = _trendingUiState.value?.selectedSource ?: TrendingSource.YOUTUBE,
                        selectedCategory = category,
                        detectedLanguage = detectedLanguage,
                        youtubeTracks = ytTracks,
                        jioSaavnTracks = jioSaavnTracks,
                        appleTracks = appleTracks,
                        heroTracks = personalized.heroTracks,
                        favouriteArtistTracks = personalized.favouriteArtistTracks,
                        discoverTracks = personalized.discoverTracks,
                        regionalChartTracks = personalized.regionalChartTracks,
                        hasExplicitTasteProfile = tastePrefs.hasExplicitPreferences,
                        activeTasteFingerprint = personalized.tasteFingerprint,
                        isJioSaavnAvailable = jioSaavnTracks.isNotEmpty(),
                        isAppleAvailable = appleTracks.isNotEmpty(),
                        regionCode = regionCode,
                        regionDisplayName = regionDisplayName,
                        isLoading = false,
                    )
                updateAllYtItems()
            }
        }

        private suspend fun rerankOnPreferenceChange(
            regionCode: String,
            regionDisplayName: String,
        ) {
            val tastePrefs = tastePreferencesRepository.currentTastePreferences()
            val feedbackState = tastePreferencesRepository.currentFeedbackState()
            val recentSongs: List<Song> = runCatching { database.recentSongs(50).first() }.getOrDefault(emptyList())
            val likedSongs: List<Song> = runCatching { database.likedSongsByCreateDateAsc().first().take(40) }.getOrDefault(emptyList())
            val allArtists: List<Artist> = runCatching { database.allArtistsByPlayTime().first() }.getOrDefault(emptyList())
            val searchQueries: List<String> = runCatching { database.searchHistory("").first().map { it.query } }.getOrDefault(emptyList())
            val blockedArtistIds: Set<String> = runCatching { database.getBlockedArtistIds().toSet() }.getOrDefault(emptySet())
            val blockedArtistNames: Set<String> = allArtists.filter { it.artist.blockedAt != null }.map { it.artist.name }.toSet()
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideo = context.dataStore.get(HideVideoKey, false)
            val listeningSignals = listeningSignalsStore.getSnapshot()

            val reranked = trendingRepository.rerankCachedCandidatesIfAvailable(
                regionCode = regionCode,
                regionDisplayName = regionDisplayName,
                tastePreferences = tastePrefs,
                listeningSignals = listeningSignals,
                feedbackState = feedbackState,
                recentSongs = recentSongs,
                likedSongs = likedSongs,
                topArtists = allArtists,
                searchQueries = searchQueries,
                blockedArtistIds = blockedArtistIds,
                blockedArtistNames = blockedArtistNames,
                hideExplicit = hideExplicit,
                hideVideo = hideVideo,
            )

            if (reranked != null) {
                _trendingUiState.update { current ->
                    current?.copy(
                        detectedLanguage = reranked.detectedLanguage,
                        heroTracks = reranked.heroTracks,
                        favouriteArtistTracks = reranked.favouriteArtistTracks,
                        discoverTracks = reranked.discoverTracks,
                        regionalChartTracks = reranked.regionalChartTracks,
                        hasExplicitTasteProfile = tastePrefs.hasExplicitPreferences,
                        activeTasteFingerprint = reranked.tasteFingerprint,
                    )
                }
            } else {
                loadTrendingData(
                    regionCode = regionCode,
                    regionDisplayName = regionDisplayName,
                    category = _trendingUiState.value?.selectedCategory ?: TrendingCategory.FOR_YOU,
                    forceRefresh = false,
                )
            }
        }

        private fun refresh() {
            refreshJob?.cancel()
            refreshJob = viewModelScope.launch(Dispatchers.IO) {
                isRefreshing.value = true
                val seed = HomeImpressionStore.currentRefreshSeed()
                try {
                    supervisorScope {
                        launch { load(isPullToRefresh = true, refreshSeed = seed) }
                        launch {
                            quickPicksManager.refresh(seed)
                            updateAllLocalItems()
                        }
                    }
                    val state = _trendingUiState.value
                    if (state != null) {
                        loadTrendingData(
                            regionCode = state.regionCode,
                            regionDisplayName = state.regionDisplayName,
                            category = state.selectedCategory,
                            forceRefresh = true,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    reportException(e)
                } finally {
                    isRefreshing.value = false
                }
            }
        }

        fun switchToAccount(
            account: SavedAccount,
            forceSyncOnSwitch: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                accountCoordinator.switchAccount(account, forceSyncOnSwitch)
            }
        }

        fun switchToAccountChannel(
            channel: AccountChannelUiModel,
            forceSyncOnSwitch: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                accountCoordinator.switchChannel(channel, forceSyncOnSwitch)
            }
        }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            combine(
                context.dataStore.data.map { it[ShowTrendingOnHomeKey] ?: true },
                context.dataStore.data.map { it[TrendingRegionKey] ?: "auto" },
                context.dataStore.data.map { it[ContentCountryKey] ?: "system" },
            ) { showTrending, trendingRegion, contentCountry ->
                Triple(showTrending, trendingRegion, contentCountry)
            }.distinctUntilChanged().collectLatest { (showTrending, trendingRegion, contentCountry) ->
                if (!showTrending) {
                    trendingJob?.cancel()
                    _trendingUiState.value = null
                    return@collectLatest
                }
                val (regionCode, regionDisplayName) =
                    trendingRepository.resolveEffectiveRegion(trendingRegion, contentCountry)
                loadTrendingData(
                    regionCode = regionCode,
                    regionDisplayName = regionDisplayName,
                    category = _trendingUiState.value?.selectedCategory ?: TrendingCategory.FOR_YOU,
                    forceRefresh = false,
                )
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            combine(
                tastePreferencesRepository.tastePreferences.map { it.fingerprint() },
                tastePreferencesRepository.feedbackState.map { it.fingerprint() },
            ) { tasteFp, feedbackFp ->
                "${tasteFp}_$feedbackFp"
            }.distinctUntilChanged().collectLatest { fingerprint ->
                val state = _trendingUiState.value ?: return@collectLatest
                if (state.activeTasteFingerprint == fingerprint || state.regionCode.isBlank()) return@collectLatest
                rerankOnPreferenceChange(
                    regionCode = state.regionCode,
                    regionDisplayName = state.regionDisplayName,
                )
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            quickPicks.collect {
                updateAllLocalItems()
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            load()
        }

        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[SpeedDialSongIdsKey].orEmpty() }
                .distinctUntilChanged()
                .collect {
                    speedDialItems.value = localRecommendations.loadSpeedDial()
                    updateAllLocalItems()
                }
        }

        viewModelScope.launch(Dispatchers.IO) {
            delay(3000.milliseconds)
            syncUtils.cleanupDuplicatePlaylists()
        }

        accountCoordinator.observeCookies(viewModelScope)

        viewModelScope.launch(Dispatchers.IO) {
            val imageLoader = ImageLoader(context)
            accountImageUrl.collectLatest { url ->
                if (url.isNullOrBlank()) {
                    _accountAccentColor.value = null
                    return@collectLatest
                }

                try {
                    val request = ImageRequest.Builder(context)
                        .data(url)
                        .size(96, 96)
                        .allowHardware(false)
                        .build()

                    val result = imageLoader.execute(request)
                    val bitmap = result.image?.toBitmap()

                    if (bitmap != null) {
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                        val hex = ColorExtractor.extractVibrantHex(pixels)
                        val extractedColor = hex?.let {
                            try {
                                Color(it.toColorInt())
                            } catch (_: Exception) {
                                null
                            }
                        }
                        _accountAccentColor.value = extractedColor
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("HomeViewModel").w(e, "Failed to extract avatar color")
                }
            }
        }
    }
    }

