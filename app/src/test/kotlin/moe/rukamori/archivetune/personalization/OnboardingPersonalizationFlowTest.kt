/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var dataStore: FakeAppDataStore
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic("moe.rukamori.archivetune.utils.DataStoreKt")
        mockkStatic(ContextCompat::class)
        dataStore = FakeAppDataStore()
        context = mockk(relaxed = true)
        every { context.dataStore } returns dataStore
        every { ContextCompat.checkSelfPermission(any(), any()) } returns PackageManager.PERMISSION_GRANTED
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private suspend fun OnboardingViewModel.awaitSuccess(
        predicate: (OnboardingScreenState.Success) -> Boolean = { true },
    ): OnboardingScreenState.Success =
        withTimeout(5_000) {
            screenState
                .filterIsInstance<OnboardingScreenState.Success>()
                .first(predicate)
        }

    @Test
    fun onboardingOrderNavigationSkipBackAndReopenBehavior(): Unit = runBlocking {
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

        val initial = vm.awaitSuccess()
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
        vm.awaitSuccess { it.uiState.currentPage == 1 }
        vm.onNext()
        var state = vm.awaitSuccess { it.uiState.currentPage == 2 }
        assertEquals(OnboardingPageId.MUSIC_LANGUAGES, state.uiState.pages[state.uiState.currentPage].id)

        // Select Malayalam + primary, move to Moods & Genres, then go Back
        vm.onToggleLanguage("ml")
        vm.onSelectPrimaryLanguage("ml")
        vm.onNext()
        state = vm.awaitSuccess { it.uiState.currentPage == 3 }
        assertEquals(OnboardingPageId.MUSIC_MOODS_GENRES, state.uiState.pages[state.uiState.currentPage].id)

        vm.onBack()
        state = vm.awaitSuccess {
            it.uiState.currentPage == 2 && it.uiState.tasteState.preferences.primaryLanguageCode == "ml"
        }
        assertEquals(OnboardingPageId.MUSIC_LANGUAGES, state.uiState.pages[state.uiState.currentPage].id)
        assertEquals(listOf("ml"), state.uiState.tasteState.preferences.selectedLanguageCodes)
        assertEquals("ml", state.uiState.tasteState.preferences.primaryLanguageCode)

        // Skip forward to Favourite Artists
        vm.onNext() // Moods & Genres
        vm.awaitSuccess { it.uiState.currentPage == 3 }
        vm.onSkipStep() // Eras
        vm.awaitSuccess { it.uiState.currentPage == 4 }
        vm.onSkipStep() // Favourite Artists
        state = vm.awaitSuccess {
            it.uiState.currentPage == 5 && it.uiState.tasteState.artistSuggestions.isNotEmpty()
        }
        assertEquals(OnboardingPageId.FAVOURITE_ARTISTS, state.uiState.pages[state.uiState.currentPage].id)
        assertEquals(2, state.uiState.tasteState.artistSuggestions.size)

        vm.onToggleFavouriteArtist(state.uiState.tasteState.artistSuggestions.first())
        withTimeout(5_000) {
            tasteRepo.tastePreferences.first { it.favouriteArtists.size == 1 }
        }

        // Complete onboarding
        vm.complete()
        withTimeout(5_000) {
            onboardingRepo.observeShouldShowOnboarding().first { !it }
        }
        assertFalse(tasteRepo.shouldShowHomeSurveyPrompt(isOnboardingCompleted = true).first())
    }

    @Test
    fun existingUsersAreNotForcedIntoOnboardingAndCanEditFromSettings(): Unit = runBlocking {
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
        val loadedState = withTimeout(5_000) {
            settingsVm.uiState.first { it.artistSuggestions.isNotEmpty() }
        }

        // Offline search gracefully falls back to local library artist
        assertEquals(1, loadedState.artistSuggestions.size)
        assertEquals("Local Artist", loadedState.artistSuggestions.first().name)
        assertFalse(loadedState.artistsOfflineOrUnavailable)

        settingsVm.onToggleLanguage("ta")
        settingsVm.onToggleMood("chill")
        val updated = withTimeout(5_000) {
            tasteRepo.tastePreferences.first { it.selectedLanguageCodes == listOf("ta") && it.moodIds == listOf("chill") }
        }
        assertEquals(listOf("ta"), updated.selectedLanguageCodes)
        assertEquals(listOf("chill"), updated.moodIds)
    }

    @Test
    fun offlineEmptyArtistSuggestionsDoesNotBlockOnboarding(): Unit = runBlocking {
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

        vm.awaitSuccess()

        // Navigate directly to Favourite Artists (index 5)
        repeat(5) { idx ->
            vm.onNext()
            vm.awaitSuccess { it.uiState.currentPage == idx + 1 }
        }

        val state = vm.awaitSuccess {
            it.uiState.currentPage == 5 && !it.uiState.tasteState.isLoadingArtists && it.uiState.tasteState.artistsOfflineOrUnavailable
        }
        assertEquals(OnboardingPageId.FAVOURITE_ARTISTS, state.uiState.pages[state.uiState.currentPage].id)
        assertTrue(state.uiState.tasteState.artistSuggestions.isEmpty())
        assertTrue(state.uiState.tasteState.artistsOfflineOrUnavailable)

        // User can still advance and complete onboarding without blocking
        vm.onNext()
        vm.awaitSuccess { it.uiState.currentPage == 6 }
        vm.onNext()
        val finalState = vm.awaitSuccess { it.uiState.currentPage == 7 }
        assertEquals(OnboardingPageId.COMMUNITY, finalState.uiState.pages[finalState.uiState.currentPage].id)
        vm.complete()
        withTimeout(5_000) {
            onboardingRepo.observeShouldShowOnboarding().first { !it }
        }
    }

    @Test
    fun artistSuggestionsRepositoryPropagatesCancellationInsteadOfReturningOffline(): Unit = runBlocking {
        val started = CompletableDeferred<Unit>()
        val neverCompletes = CompletableDeferred<Result<List<PreferredArtist>>>()
        val repo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> {
                    started.complete(Unit)
                    return neverCompletes.await()
                }
            },
            localArtistsProvider = { emptyList() },
        )

        val job = async {
            repo.loadSuggestions(
                languageCodes = listOf("ml"),
                genreIds = emptyList(),
                eraIds = emptyList(),
                searchQuery = "sushin",
            )
        }
        started.await()
        job.cancel()

        var caughtCancellation = false
        try {
            job.await()
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
    }

    @Test
    fun artistSuggestionsRepositoryHandlesEmptyAndGenuineFailure(): Unit = runBlocking {
        val emptyRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> =
                    Result.success(emptyList())
            },
            localArtistsProvider = { emptyList() },
        )
        val emptyResult = emptyRepo.loadSuggestions(emptyList(), emptyList(), emptyList(), searchQuery = "none")
        assertTrue(emptyResult.artists.isEmpty())
        assertFalse(emptyResult.isOfflineOrUnavailable)

        val failingRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> =
                    Result.failure(IOException("Network down"))
            },
            localArtistsProvider = { emptyList() },
        )
        val failedResult = failingRepo.loadSuggestions(emptyList(), emptyList(), emptyList(), searchQuery = "none")
        assertTrue(failedResult.artists.isEmpty())
        assertTrue(failedResult.isOfflineOrUnavailable)
    }

    @Test
    fun onboardingViewModelRapidSearchIgnoresStaleResultsAndDuplicateQueries(): Unit = runBlocking {
        val tasteRepo = TastePreferencesRepository(dataStore)
        val onboardingRepo = OnboardingRepository(context)
        val slowFirstStarted = CompletableDeferred<Unit>()
        val releaseSlowFirst = CompletableDeferred<Unit>()
        val searchCalls = mutableListOf<String>()
        val artistRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> {
                    searchCalls.add(query)
                    if (query == "first") {
                        slowFirstStarted.complete(Unit)
                        releaseSlowFirst.await()
                        return Result.success(listOf(PreferredArtist(id = "stale", name = "Stale Artist")))
                    }
                    if (query == "second") {
                        return Result.success(listOf(PreferredArtist(id = "fresh", name = "Fresh Artist")))
                    }
                    return Result.success(listOf(PreferredArtist(id = "default", name = "Default Artist")))
                }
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

        vm.awaitSuccess()
        repeat(5) { idx ->
            vm.onNext()
            vm.awaitSuccess { it.uiState.currentPage == idx + 1 }
        }
        vm.awaitSuccess { !it.uiState.tasteState.isLoadingArtists }

        vm.onArtistSearchQueryChanged("first")
        testDispatcher.scheduler.advanceTimeBy(350L)
        testDispatcher.scheduler.runCurrent()
        withTimeout(5_000) { slowFirstStarted.await() }
        vm.onArtistSearchQueryChanged("second")
        testDispatcher.scheduler.advanceTimeBy(350L)
        testDispatcher.scheduler.runCurrent()

        val freshState = vm.awaitSuccess {
            !it.uiState.tasteState.isLoadingArtists &&
                it.uiState.tasteState.artistSuggestions.any { a -> a.id == "fresh" }
        }
        assertEquals(listOf("Fresh Artist"), freshState.uiState.tasteState.artistSuggestions.map { it.name })

        releaseSlowFirst.complete(Unit)
        val settledState = vm.awaitSuccess { !it.uiState.tasteState.isLoadingArtists }
        assertEquals(listOf("Fresh Artist"), settledState.uiState.tasteState.artistSuggestions.map { it.name })

        val callsBeforeDuplicate = searchCalls.size
        vm.onArtistSearchQueryChanged("second")
        assertEquals(callsBeforeDuplicate, searchCalls.size)
    }

    @Test
    fun onboardingViewModelRetryRecoversFromTransientErrorAndArtistFailure(): Unit = runBlocking {
        var failOnboardingOnce = true
        val flakyDataStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                if (failOnboardingOnce) {
                    failOnboardingOnce = false
                    throw IOException("Transient DataStore read failure")
                }
                emit(emptyPreferences())
            }

            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                transform(emptyPreferences())
        }
        val flakyContext = mockk<Context>(relaxed = true)
        every { flakyContext.dataStore } returns flakyDataStore

        val tasteRepo = TastePreferencesRepository(dataStore)
        val onboardingRepo = OnboardingRepository(flakyContext)
        var shouldFailArtist = true
        val artistRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> {
                    if (shouldFailArtist) {
                        throw IllegalStateException("Unexpected parse failure")
                    }
                    return Result.success(listOf(PreferredArtist(id = "recovered", name = "Recovered Artist")))
                }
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

        withTimeout(5_000) {
            vm.screenState.filterIsInstance<OnboardingScreenState.Error>().first()
        }

        vm.retry()
        vm.awaitSuccess()

        repeat(5) { idx ->
            vm.onNext()
            vm.awaitSuccess { it.uiState.currentPage == idx + 1 }
        }
        val failedArtistState = vm.awaitSuccess {
            it.uiState.currentPage == 5 && !it.uiState.tasteState.isLoadingArtists && it.uiState.tasteState.artistsOfflineOrUnavailable
        }
        assertTrue(failedArtistState.uiState.tasteState.artistSuggestions.isEmpty())

        shouldFailArtist = false
        vm.onRetryArtistSuggestions()
        val recoveredState = vm.awaitSuccess {
            !it.uiState.tasteState.isLoadingArtists &&
                it.uiState.tasteState.artistSuggestions.any { a -> a.id == "recovered" }
        }
        assertFalse(recoveredState.uiState.tasteState.artistsOfflineOrUnavailable)
    }

    @Test
    fun musicTasteSettingsViewModelHandlesRapidCancellationWithoutStuckLoading(): Unit = runBlocking {
        val tasteRepo = TastePreferencesRepository(dataStore)
        val signalsStore = ListeningSignalsStore(tempFolder.newFile("settings_signals.json"))
        val slowStarted = CompletableDeferred<Unit>()
        val releaseSlow = CompletableDeferred<Unit>()
        val artistRepo = ArtistSuggestionsRepository(
            searchClient = object : ArtistCatalogSearchClient {
                override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> {
                    if (query == "slow") {
                        slowStarted.complete(Unit)
                        releaseSlow.await()
                        return Result.success(listOf(PreferredArtist(id = "stale", name = "Stale")))
                    }
                    return Result.success(listOf(PreferredArtist(id = "ok", name = "Target Artist")))
                }
            },
            localArtistsProvider = { emptyList() },
        )

        val settingsVm = MusicTasteSettingsViewModel(tasteRepo, artistRepo, signalsStore)
        withTimeout(5_000) {
            settingsVm.uiState.first { !it.isLoadingArtists && it.artistSuggestions.isNotEmpty() }
        }

        settingsVm.onArtistSearchQueryChanged("slow")
        testDispatcher.scheduler.advanceTimeBy(350L)
        testDispatcher.scheduler.runCurrent()
        withTimeout(5_000) { slowStarted.await() }
        settingsVm.onArtistSearchQueryChanged("fast")
        testDispatcher.scheduler.advanceTimeBy(350L)
        testDispatcher.scheduler.runCurrent()

        val finalState = withTimeout(5_000) {
            settingsVm.uiState.first {
                !it.isLoadingArtists && it.artistSuggestions.any { artist -> artist.id == "ok" }
            }
        }
        assertEquals(listOf("Target Artist"), finalState.artistSuggestions.map { it.name })
        releaseSlow.complete(Unit)
    }
}
