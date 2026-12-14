/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.share

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

private class ViewModelTestDataStore(
    initial: Preferences = emptyPreferences(),
) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<Preferences> = state.asStateFlow()

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val updated = transform(state.value)
        state.value = updated
        return updated
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SharePromptViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dayMs = TimeUnit.DAYS.toMillis(1)
    private val startTimeMs = 1_700_000_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun recompositionAndRepeatedHomeVisibility_doNotTriggerDuplicatePopupsOrInflateVisits() = runTest(testDispatcher) {
        val store = ViewModelTestDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store, ioDispatcher = testDispatcher) { now }
        val viewModel = SharePromptViewModel(repo)

        // Simulate 4 prior sessions/visits
        repeat(4) {
            repo.recordHomeVisit()
        }
        now = startTimeMs + 3 * dayMs

        // Entering Home counts once; repeated true calls (recomposition/rotation) do not increment
        viewModel.onHomeDestinationChanged(true)
        viewModel.onHomeDestinationChanged(true)
        viewModel.onHomeDestinationChanged(true)
        advanceUntilIdle()
        assertEquals(5, repo.currentState().homeVisitCount)

        // First evaluation shows popup
        assertTrue(viewModel.evaluateAndShowIfEligible(SharePromptContext.HOME_CLEAR))
        assertTrue(viewModel.showPopup.value)
        val firstShownAt = repo.currentState().lastPopupDisplayTimestampMs

        // Recomposition calling evaluate again must not re-acquire or mutate timestamp
        now += 10_000L
        assertFalse(viewModel.evaluateAndShowIfEligible(SharePromptContext.HOME_CLEAR))
        assertEquals(firstShownAt, repo.currentState().lastPopupDisplayTimestampMs)

        // Dismiss and evaluate again in same session -> stays hidden
        viewModel.onDismissed()
        advanceUntilIdle()
        assertFalse(viewModel.showPopup.value)
        assertFalse(viewModel.evaluateAndShowIfEligible(SharePromptContext.HOME_CLEAR))
        assertFalse(viewModel.showPopup.value)
    }

    @Test
    fun activeModalOrNavigationAway_preventsPopupDisplay() = runTest(testDispatcher) {
        val store = ViewModelTestDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store, ioDispatcher = testDispatcher) { now }
        repeat(5) { repo.recordHomeVisit() }
        now = startTimeMs + 4 * dayMs

        val viewModel = SharePromptViewModel(repo)
        val modalBlocked = SharePromptContext.HOME_CLEAR.copy(isOtherModalActive = true)
        assertFalse(viewModel.evaluateAndShowIfEligible(modalBlocked))
        assertFalse(viewModel.showPopup.value)

        // When modal closes, eligible popup shows
        assertTrue(viewModel.evaluateAndShowIfEligible(SharePromptContext.HOME_CLEAR))
        assertTrue(viewModel.showPopup.value)

        // Navigating away from Home hides any visible popup cleanly
        viewModel.onHomeDestinationChanged(false)
        assertFalse(viewModel.showPopup.value)
    }

    @Test
    fun shareNowAction_hidesPopupAndPersistsCooldownAcrossViewModelRestart() = runTest(testDispatcher) {
        val store = ViewModelTestDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store, ioDispatcher = testDispatcher) { now }
        repeat(5) { repo.recordHomeVisit() }
        now = startTimeMs + 3 * dayMs

        val viewModel = SharePromptViewModel(repo)
        assertTrue(viewModel.evaluateAndShowIfEligible(SharePromptContext.HOME_CLEAR))
        assertTrue(viewModel.showPopup.value)

        now += 2_000L
        viewModel.onShareNowClicked()
        advanceUntilIdle()
        assertFalse(viewModel.showPopup.value)

        // Simulate app restart after 30 days (< 60 days)
        now += 30 * dayMs
        val restartedViewModel = SharePromptViewModel(SharePromptRepository(dataStore = store, ioDispatcher = testDispatcher) { now })
        restartedViewModel.onHomeDestinationChanged(true)
        advanceUntilIdle()
        assertFalse(restartedViewModel.evaluateAndShowIfEligible(SharePromptContext.HOME_CLEAR))
        assertFalse(restartedViewModel.showPopup.value)

        // After 60 days total, eligible again
        now += 30 * dayMs
        assertTrue(restartedViewModel.evaluateAndShowIfEligible(SharePromptContext.HOME_CLEAR))
        assertTrue(restartedViewModel.showPopup.value)
    }
}
