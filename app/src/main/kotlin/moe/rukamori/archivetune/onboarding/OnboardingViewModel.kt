/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.personalization.ArtistSuggestionsRepository
import moe.rukamori.archivetune.personalization.MusicEraOption
import moe.rukamori.archivetune.personalization.MusicTastePreferences
import moe.rukamori.archivetune.personalization.PreferredArtist
import moe.rukamori.archivetune.personalization.TastePreferencesRepository
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        observeOnboardingDataUseCase: ObserveOnboardingDataUseCase,
        private val buildOnboardingUiStateUseCase: BuildOnboardingUiStateUseCase,
        private val completeOnboardingUseCase: CompleteOnboardingUseCase,
        private val tastePreferencesRepository: TastePreferencesRepository,
        private val artistSuggestionsRepository: ArtistSuggestionsRepository,
    ) : ViewModel() {
        private val currentPage = MutableStateFlow(0)
        private val refreshSignals = MutableStateFlow(0)
        private val retrySignals = MutableStateFlow(0)
        private val mutableEvents = MutableSharedFlow<OnboardingEvent>(extraBufferCapacity = 1)
        private var completionJob: Job? = null
        private var artistLoadJob: Job? = null
        private val activeArtistLoadToken = AtomicLong(0L)
        private var activeArtistContextKey: String? = null

        private val artistSearchQuery = MutableStateFlow("")
        private val artistSuggestions = MutableStateFlow<List<PreferredArtist>>(emptyList())
        private val isLoadingArtists = MutableStateFlow(false)
        private val artistsOffline = MutableStateFlow(false)
        private var lastLoadedArtistContextKey: String? = null

        val events = mutableEvents.asSharedFlow()

        private val artistBrowserState =
            combine(
                artistSuggestions,
                artistSearchQuery,
                isLoadingArtists,
                artistsOffline,
            ) { suggestions, query, loading, offline ->
                ArtistBrowserSnapshot(
                    suggestions = suggestions,
                    query = query,
                    isLoading = loading,
                    isOffline = offline,
                )
            }

        private val tasteState: StateFlow<OnboardingTasteUiState> =
            combine(
                retrySignals.flatMapLatest {
                    tastePreferencesRepository.tastePreferences.catch { throwable ->
                        if (throwable is CancellationException) throw throwable
                        emit(MusicTastePreferences.EMPTY)
                    }
                },
                artistBrowserState,
            ) { prefs, browser ->
                OnboardingTasteUiState(
                    preferences = prefs,
                    artistSuggestions = browser.suggestions,
                    artistSearchQuery = browser.query,
                    isLoadingArtists = browser.isLoading,
                    artistsOfflineOrUnavailable = browser.isOffline,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = OnboardingTasteUiState(),
            )

        val screenState: StateFlow<OnboardingScreenState> =
            retrySignals
                .flatMapLatest { attempt ->
                    flow {
                        if (attempt > 0) {
                            emit(OnboardingScreenState.Loading)
                        }
                        emitAll(
                            combine(
                                observeOnboardingDataUseCase(refreshSignals),
                                currentPage,
                                tasteState,
                            ) { data, page, taste ->
                                val uiState = buildOnboardingUiStateUseCase(data, page, taste)
                                if (uiState.pages.isEmpty()) {
                                    OnboardingScreenState.Empty
                                } else {
                                    OnboardingScreenState.Success(uiState)
                                }
                            }.catch { throwable ->
                                if (throwable is CancellationException) throw throwable
                                emit(OnboardingScreenState.Error(R.string.onboarding_error_generic))
                            },
                        )
                    }
                }.stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = OnboardingScreenState.Loading,
                )

        fun retry() {
            retrySignals.update { it + 1 }
        }

        fun onNext() {
            val success = screenState.value as? OnboardingScreenState.Success ?: return
            val lastPage = success.uiState.pages.lastIndex
            if (success.uiState.currentPage < lastPage) {
                val nextIndex = success.uiState.currentPage + 1
                currentPage.value = nextIndex
                if (success.uiState.pages.getOrNull(nextIndex)?.id == OnboardingPageId.FAVOURITE_ARTISTS) {
                    loadArtistSuggestions(force = false)
                }
            } else {
                complete()
            }
        }

        fun onSkipStep() {
            val success = screenState.value as? OnboardingScreenState.Success ?: return
            val currentPageModel = success.uiState.pages.getOrNull(success.uiState.currentPage)
            if (currentPageModel?.id == OnboardingPageId.MUSIC_LANGUAGES &&
                tasteState.value.preferences.selectedLanguageCodes.isEmpty()
            ) {
                viewModelScope.launch {
                    tastePreferencesRepository.saveLanguages(
                        selectedCodes = emptyList(),
                        primaryCode = null,
                        skippedOrNotSure = true,
                    )
                }
            }
            onNext()
        }

        fun onBack() {
            val success = screenState.value as? OnboardingScreenState.Success ?: return
            currentPage.value = (success.uiState.currentPage - 1).coerceAtLeast(0)
        }

        fun onPermissionAction(action: OnboardingPermissionAction) {
            viewModelScope.launch {
                when (action) {
                    is OnboardingPermissionAction.RequestRuntimePermission -> {
                        mutableEvents.emit(OnboardingEvent.RequestPermission(action.permission))
                    }

                    OnboardingPermissionAction.OpenInstallPackagesSettings -> {
                        mutableEvents.emit(OnboardingEvent.OpenInstallPackagesSettings)
                    }
                }
            }
        }

        fun onCommunityAction(action: OnboardingCommunityActionUiModel) {
            viewModelScope.launch {
                mutableEvents.emit(OnboardingEvent.OpenUri(action.url))
            }
        }

        fun onPermissionResult() {
            refreshSignals.update { it + 1 }
        }

        fun onToggleLanguage(code: String) {
            viewModelScope.launch {
                tastePreferencesRepository.updatePreferences { current ->
                    val exists = code in current.selectedLanguageCodes
                    val updatedCodes = if (exists) {
                        current.selectedLanguageCodes - code
                    } else {
                        current.selectedLanguageCodes + code
                    }
                    val updatedPrimary =
                        if (current.primaryLanguageCode == code && exists) {
                            null
                        } else {
                            current.primaryLanguageCode
                        }
                    current.copy(
                        selectedLanguageCodes = updatedCodes,
                        primaryLanguageCode = updatedPrimary,
                        languagesSkippedOrNotSure = false,
                    )
                }
            }
        }

        fun onSelectPrimaryLanguage(code: String) {
            viewModelScope.launch {
                tastePreferencesRepository.updatePreferences { current ->
                    if (code !in current.selectedLanguageCodes) return@updatePreferences current
                    val nextPrimary = if (current.primaryLanguageCode == code) null else code
                    current.copy(primaryLanguageCode = nextPrimary)
                }
            }
        }

        fun onSelectNotSureLanguages() {
            viewModelScope.launch {
                tastePreferencesRepository.saveLanguages(
                    selectedCodes = emptyList(),
                    primaryCode = null,
                    skippedOrNotSure = true,
                )
            }
        }

        fun onToggleMood(moodId: String) {
            viewModelScope.launch {
                tastePreferencesRepository.updatePreferences { current ->
                    val nextMoods = if (moodId in current.moodIds) {
                        current.moodIds - moodId
                    } else {
                        current.moodIds + moodId
                    }
                    current.copy(moodIds = nextMoods)
                }
            }
        }

        fun onToggleGenre(genreId: String) {
            viewModelScope.launch {
                tastePreferencesRepository.updatePreferences { current ->
                    val nextGenres = if (genreId in current.genreIds) {
                        current.genreIds - genreId
                    } else {
                        current.genreIds + genreId
                    }
                    current.copy(genreIds = nextGenres)
                }
            }
        }

        fun onToggleEra(eraId: String) {
            viewModelScope.launch {
                tastePreferencesRepository.updatePreferences { current ->
                    val nextEras =
                        if (eraId == MusicEraOption.NO_PREFERENCE.id) {
                            if (eraId in current.eraIds) emptyList() else listOf(MusicEraOption.NO_PREFERENCE.id)
                        } else {
                            val withoutNoPref = current.eraIds.filterNot { it == MusicEraOption.NO_PREFERENCE.id }
                            if (eraId in withoutNoPref) {
                                withoutNoPref - eraId
                            } else {
                                withoutNoPref + eraId
                            }
                        }
                    current.copy(eraIds = nextEras)
                }
            }
        }

        fun onToggleFavouriteArtist(artist: PreferredArtist) {
            viewModelScope.launch {
                tastePreferencesRepository.updatePreferences { current ->
                    val exists = current.favouriteArtists.any { it.id == artist.id }
                    val nextArtists =
                        if (exists) {
                            current.favouriteArtists.filterNot { it.id == artist.id }
                        } else {
                            current.favouriteArtists + artist
                        }
                    current.copy(favouriteArtists = nextArtists)
                }
            }
        }

        fun onArtistSearchQueryChanged(query: String) {
            if (artistSearchQuery.value == query) return
            artistSearchQuery.value = query
            loadArtistSuggestions(force = true, debounceMs = 300L)
        }

        fun onRetryArtistSuggestions() {
            loadArtistSuggestions(force = true, debounceMs = 0L)
        }

        private fun buildArtistContextKey(
            prefs: MusicTastePreferences,
            query: String,
        ): String = "${prefs.selectedLanguageCodes.sorted()}|${prefs.genreIds.sorted()}|${prefs.eraIds.sorted()}|$query"

        private fun loadArtistSuggestions(
            force: Boolean,
            debounceMs: Long = 0L,
        ) {
            val query = artistSearchQuery.value.trim()
            if (!force) {
                val snapshotKey = buildArtistContextKey(tasteState.value.preferences, query)
                if (snapshotKey == lastLoadedArtistContextKey && artistSuggestions.value.isNotEmpty()) {
                    return
                }
                if (snapshotKey == activeArtistContextKey && artistLoadJob?.isActive == true) {
                    return
                }
            }

            val token = activeArtistLoadToken.incrementAndGet()
            artistLoadJob?.cancel()
            artistLoadJob = viewModelScope.launch {
                try {
                    if (debounceMs > 0L) {
                        delay(debounceMs)
                    }
                    val prefs = tastePreferencesRepository.currentTastePreferences()
                    val contextKey = buildArtistContextKey(prefs, query)
                    if (!force && contextKey == lastLoadedArtistContextKey && artistSuggestions.value.isNotEmpty()) {
                        return@launch
                    }
                    activeArtistContextKey = contextKey
                    isLoadingArtists.value = true
                    val result = artistSuggestionsRepository.loadSuggestions(
                        languageCodes = prefs.selectedLanguageCodes,
                        genreIds = prefs.genreIds,
                        eraIds = prefs.eraIds,
                        searchQuery = query,
                    )
                    ensureActive()
                    if (activeArtistLoadToken.get() != token) return@launch
                    lastLoadedArtistContextKey = contextKey
                    artistSuggestions.value = result.artists
                    artistsOffline.value = result.isOfflineOrUnavailable
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (activeArtistLoadToken.get() == token) {
                        artistsOffline.value = artistSuggestions.value.isEmpty()
                    }
                } finally {
                    if (activeArtistLoadToken.get() == token) {
                        isLoadingArtists.value = false
                        if (activeArtistContextKey != lastLoadedArtistContextKey) {
                            activeArtistContextKey = null
                        }
                    }
                }
            }
        }

        fun complete() {
            if (completionJob?.isActive == true) return

            completionJob =
                viewModelScope.launch {
                    completeOnboardingUseCase()
                }
        }

        private data class ArtistBrowserSnapshot(
            val suggestions: List<PreferredArtist>,
            val query: String,
            val isLoading: Boolean,
            val isOffline: Boolean,
        )
    }
