/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.rukamori.archivetune.constants.OnboardingCompletedKey
import moe.rukamori.archivetune.onboarding.BuildOnboardingUiStateUseCase
import moe.rukamori.archivetune.onboarding.CompleteOnboardingUseCase
import moe.rukamori.archivetune.onboarding.ObserveOnboardingDataUseCase
import moe.rukamori.archivetune.onboarding.OnboardingPageId
import moe.rukamori.archivetune.onboarding.OnboardingRepository
import moe.rukamori.archivetune.onboarding.OnboardingScreenState
import moe.rukamori.archivetune.onboarding.OnboardingViewModel
import moe.rukamori.archivetune.utils.dataStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

private class FakeAppDataStore(
    initial: Preferences = emptyPreferences(),
) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<Preferences> = state.asStateFlow()

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingPersonalizationFlowTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var dataStore: FakeAppDataStore
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic("moe.rukamori.archivetune.utils.DataStoreKt")
        dataStore = FakeAppDataStore()
        context = mockk(relaxed = true)
        every { context.dataStore } returns dataStore
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun onboardingOrderNavigationSkipBackAndReopenBehavior() = runTest(testDispatcher) {
        val tasteRepo = TastePreferencesRepository(dataStore)
        val onboardingRepo = OnboardingRepository(context)
        val artistRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> =
                    Result.success(
                        listOf(
                            PreferredArtist(id = "UC_SUSHIN", name = "Sushin Shyam"),
                            PreferredArtist(id = "UC_ANIRUDH", name = "Anirudh"),
                        ),
                    )
            },
            localArtistsProvider = { emptyList() },
        )

        val vm = OnboardingViewModel(
            observeOnboardingDataUseCase = ObserveOnboardingDataUseCase(onboardingRepo),
            buildOnboardingUiStateUseCase = BuildOnboardingUiStateUseCase(),
            completeOnboardingUseCase = CompleteOnboardingUseCase(onboardingRepo, tasteRepo),
            tastePreferencesRepository = tasteRepo,
            artistSuggestionsRepository = artistRepo,
        )

        val collectJob = launch { vm.screenState.collect {} }
        advanceUntilIdle()

        val initial = vm.screenState.value as OnboardingScreenState.Success
        assertEquals(
            listOf(
                OnboardingPageId.WELCOME,
                OnboardingPageId.PERMISSIONS,
                OnboardingPageId.MUSIC_LANGUAGES,
                OnboardingPageId.MUSIC_MOODS_GENRES,
                OnboardingPageId.MUSIC_ERAS,
                OnboardingPageId.FAVOURITE_ARTISTS,
                OnboardingPageId.CUSTOMIZATION,
                OnboardingPageId.COMMUNITY,
            ),
            initial.uiState.pages.map { it.id },
        )
        assertEquals(0, initial.uiState.currentPage)

        // Welcome -> Permissions -> Languages
        vm.onNext()
        vm.onNext()
        advanceUntilIdle()
        var state = vm.screenState.value as OnboardingScreenState.Success
        assertEquals(OnboardingPageId.MUSIC_LANGUAGES, state.uiState.pages[state.uiState.currentPage].id)

        // Select Malayalam + primary, move to Moods & Genres, then go Back
        vm.onToggleLanguage("ml")
        vm.onSelectPrimaryLanguage("ml")
        vm.onNext()
        advanceUntilIdle()
        state = vm.screenState.value as OnboardingScreenState.Success
        assertEquals(OnboardingPageId.MUSIC_MOODS_GENRES, state.uiState.pages[state.uiState.currentPage].id)

        vm.onBack()
        advanceUntilIdle()
        state = vm.screenState.value as OnboardingScreenState.Success
        assertEquals(OnboardingPageId.MUSIC_LANGUAGES, state.uiState.pages[state.uiState.currentPage].id)
        assertEquals(listOf("ml"), state.uiState.tasteState.preferences.selectedLanguageCodes)
        assertEquals("ml", state.uiState.tasteState.preferences.primaryLanguageCode)

        // Skip forward to Favourite Artists
        vm.onNext() // Moods & Genres
        vm.onSkipStep() // Eras
        vm.onSkipStep() // Favourite Artists
        advanceUntilIdle()
        state = vm.screenState.value as OnboardingScreenState.Success
        assertEquals(OnboardingPageId.FAVOURITE_ARTISTS, state.uiState.pages[state.uiState.currentPage].id)
        assertEquals(2, state.uiState.tasteState.artistSuggestions.size)

        vm.onToggleFavouriteArtist(state.uiState.tasteState.artistSuggestions.first())
        advanceUntilIdle()
        assertEquals(1, tasteRepo.currentTastePreferences().favouriteArtists.size)

        // Complete onboarding
        vm.complete()
        advanceUntilIdle()
        assertFalse(onboardingRepo.observeShouldShowOnboarding().first())
        assertFalse(tasteRepo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())

        collectJob.cancel()
    }

    @Test
    fun existingUsersAreNotForcedIntoOnboardingAndCanEditFromSettings() = runTest(testDispatcher) {
        dataStore.edit { it[OnboardingCompletedKey] = true }
        val onboardingRepo = OnboardingRepository(context)
        assertFalse(onboardingRepo.observeShouldShowOnboarding().first())

        val tasteRepo = TastePreferencesRepository(dataStore)
        val signalsStore = ListeningSignalsStore(tempFolder.newFile("signals.json"))
        val artistRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> =
                    Result.failure(IOException("Offline"))
            },
            localArtistsProvider = {
                listOf(PreferredArtist(id = "local_1", name = "Local Artist", provider = PreferredArtist.PROVIDER_LOCAL))
            },
        )

        // Dismiss survey first, then reopen via Settings ViewModel
        assertTrue(tasteRepo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())
        tasteRepo.dismissSurvey()
        assertFalse(tasteRepo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())

        val settingsVm = MusicTasteSettingsViewModel(tasteRepo, artistRepo, signalsStore)
        val collectJob = launch { settingsVm.uiState.collect {} }
        advanceUntilIdle()

        // Offline search gracefully falls back to local library artist
        assertEquals(1, settingsVm.uiState.value.artistSuggestions.size)
        assertEquals("Local Artist", settingsVm.uiState.value.artistSuggestions.first().name)
        assertFalse(settingsVm.uiState.value.artistsOfflineOrUnavailable)

        settingsVm.onToggleLanguage("ta")
        settingsVm.onToggleMood("chill")
        advanceUntilIdle()
        assertEquals(listOf("ta"), tasteRepo.currentTastePreferences().selectedLanguageCodes)
        assertEquals(listOf("chill"), tasteRepo.currentTastePreferences().moodIds)

        collectJob.cancel()
    }

    @Test
    fun offlineEmptyArtistSuggestionsDoesNotBlockOnboarding() = runTest(testDispatcher) {
        val tasteRepo = TastePreferencesRepository(dataStore)
        val onboardingRepo = OnboardingRepository(context)
        val artistRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> =
                    Result.failure(IOException("Network unavailable"))
            },
            localArtistsProvider = { emptyList() },
        )

        val vm = OnboardingViewModel(
            observeOnboardingDataUseCase = ObserveOnboardingDataUseCase(onboardingRepo),
            buildOnboardingUiStateUseCase = BuildOnboardingUiStateUseCase(),
            completeOnboardingUseCase = CompleteOnboardingUseCase(onboardingRepo, tasteRepo),
            tastePreferencesRepository = tasteRepo,
            artistSuggestionsRepository = artistRepo,
        )

        val collectJob = launch { vm.screenState.collect {} }
        advanceUntilIdle()

        // Navigate directly to Favourite Artists (index 5)
        repeat(5) { vm.onNext() }
        advanceUntilIdle()

        val state = vm.screenState.value as OnboardingScreenState.Success
        assertEquals(OnboardingPageId.FAVOURITE_ARTISTS, state.uiState.pages[state.uiState.currentPage].id)
        assertTrue(state.uiState.tasteState.artistSuggestions.isEmpty())
        assertTrue(state.uiState.tasteState.artistsOfflineOrUnavailable)

        // User can still advance and complete onboarding without blocking
        vm.onNext()
        vm.onNext()
        advanceUntilIdle()
        val finalState = vm.screenState.value as OnboardingScreenState.Success
        assertEquals(OnboardingPageId.COMMUNITY, finalState.uiState.pages[finalState.uiState.currentPage].id)
        vm.complete()
        advanceUntilIdle()
        assertFalse(onboardingRepo.observeShouldShowOnboarding().first())

        collectJob.cancel()
    }
}
