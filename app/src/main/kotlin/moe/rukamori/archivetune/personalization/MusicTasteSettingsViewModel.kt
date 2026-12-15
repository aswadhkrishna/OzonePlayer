/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@Immutable
data class MusicTasteSettingsUiState(
    val preferences: MusicTastePreferences = MusicTastePreferences.EMPTY,
    val artistSuggestions: List<PreferredArtist> = emptyList(),
    val artistSearchQuery: String = "",
    val isLoadingArtists: Boolean = false,
    val artistsOfflineOrUnavailable: Boolean = false,
)

@HiltViewModel
class MusicTasteSettingsViewModel @Inject constructor(
    private val tastePreferencesRepository: TastePreferencesRepository,
    private val artistSuggestionsRepository: ArtistSuggestionsRepository,
    private val listeningSignalsStore: ListeningSignalsStore,
) : ViewModel() {
    private val artistSearchQuery = MutableStateFlow("")
    private val artistSuggestions = MutableStateFlow<List<PreferredArtist>>(emptyList())
    private val isLoadingArtists = MutableStateFlow(false)
    private val artistsOffline = MutableStateFlow(false)
    private var artistLoadJob: Job? = null
    private val activeArtistLoadToken = AtomicLong(0L)

    val uiState: StateFlow<MusicTasteSettingsUiState> =
        combine(
            tastePreferencesRepository.tastePreferences.catch { throwable ->
                if (throwable is CancellationException) throw throwable
                emit(MusicTastePreferences.EMPTY)
            },
            artistSuggestions,
            artistSearchQuery,
            isLoadingArtists,
            artistsOffline,
        ) { prefs, suggestions, query, loading, offline ->
            MusicTasteSettingsUiState(
                preferences = prefs,
                artistSuggestions = suggestions,
                artistSearchQuery = query,
                isLoadingArtists = loading,
                artistsOfflineOrUnavailable = offline,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MusicTasteSettingsUiState(),
        )

    init {
        loadArtistSuggestions(debounceMs = 0L)
    }

    fun onToggleLanguage(code: String) {
        viewModelScope.launch {
            tastePreferencesRepository.updatePreferences(markSurveyDone = true) { current ->
                val exists = code in current.selectedLanguageCodes
                val nextCodes = if (exists) current.selectedLanguageCodes - code else current.selectedLanguageCodes + code
                val nextPrimary = if (exists && current.primaryLanguageCode == code) null else current.primaryLanguageCode
                current.copy(
                    selectedLanguageCodes = nextCodes,
                    primaryLanguageCode = nextPrimary,
                    languagesSkippedOrNotSure = false,
                )
            }
            loadArtistSuggestions(debounceMs = 200L)
        }
    }

    fun onSelectPrimaryLanguage(code: String) {
        viewModelScope.launch {
            tastePreferencesRepository.updatePreferences(markSurveyDone = true) { current ->
                if (code !in current.selectedLanguageCodes) return@updatePreferences current
                current.copy(primaryLanguageCode = if (current.primaryLanguageCode == code) null else code)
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
            tastePreferencesRepository.markSurveyCompleted()
        }
    }

    fun onToggleMood(moodId: String) {
        viewModelScope.launch {
            tastePreferencesRepository.updatePreferences(markSurveyDone = true) { current ->
                val next = if (moodId in current.moodIds) current.moodIds - moodId else current.moodIds + moodId
                current.copy(moodIds = next)
            }
        }
    }

    fun onToggleGenre(genreId: String) {
        viewModelScope.launch {
            tastePreferencesRepository.updatePreferences(markSurveyDone = true) { current ->
                val next = if (genreId in current.genreIds) current.genreIds - genreId else current.genreIds + genreId
                current.copy(genreIds = next)
            }
            loadArtistSuggestions(debounceMs = 200L)
        }
    }

    fun onToggleEra(eraId: String) {
        viewModelScope.launch {
            tastePreferencesRepository.updatePreferences(markSurveyDone = true) { current ->
                val next =
                    if (eraId == MusicEraOption.NO_PREFERENCE.id) {
                        if (eraId in current.eraIds) emptyList() else listOf(MusicEraOption.NO_PREFERENCE.id)
                    } else {
                        val cleaned = current.eraIds.filterNot { it == MusicEraOption.NO_PREFERENCE.id }
                        if (eraId in cleaned) cleaned - eraId else cleaned + eraId
                    }
                current.copy(eraIds = next)
            }
            loadArtistSuggestions(debounceMs = 200L)
        }
    }

    fun onToggleFavouriteArtist(artist: PreferredArtist) {
        viewModelScope.launch {
            tastePreferencesRepository.updatePreferences(markSurveyDone = true) { current ->
                val exists = current.favouriteArtists.any { it.id == artist.id }
                val next =
                    if (exists) {
                        current.favouriteArtists.filterNot { it.id == artist.id }
                    } else {
                        current.favouriteArtists + artist
                    }
                current.copy(favouriteArtists = next)
            }
        }
    }

    fun onArtistSearchQueryChanged(query: String) {
        if (artistSearchQuery.value == query) return
        artistSearchQuery.value = query
        loadArtistSuggestions(debounceMs = 300L)
    }

    fun retryArtistSuggestions() {
        loadArtistSuggestions(debounceMs = 0L)
    }

    fun markCompleted() {
        viewModelScope.launch {
            tastePreferencesRepository.markSurveyCompleted()
        }
    }

    fun resetPersonalizationData() {
        viewModelScope.launch {
            tastePreferencesRepository.resetPersonalization(clearExplicitTaste = true)
            listeningSignalsStore.clearSignals()
            artistSearchQuery.value = ""
            loadArtistSuggestions(debounceMs = 0L)
        }
    }

    private fun loadArtistSuggestions(debounceMs: Long) {
        val token = activeArtistLoadToken.incrementAndGet()
        artistLoadJob?.cancel()
        artistLoadJob = viewModelScope.launch {
            try {
                if (debounceMs > 0L) delay(debounceMs)
                val prefs = tastePreferencesRepository.currentTastePreferences()
                isLoadingArtists.value = true
                val result = artistSuggestionsRepository.loadSuggestions(
                    languageCodes = prefs.selectedLanguageCodes,
                    genreIds = prefs.genreIds,
                    eraIds = prefs.eraIds,
                    searchQuery = artistSearchQuery.value,
                )
                ensureActive()
                if (activeArtistLoadToken.get() != token) return@launch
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
                }
            }
        }
    }
}
