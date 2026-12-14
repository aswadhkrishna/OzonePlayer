/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.share

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

private class InMemoryShareDataStore(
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

class SharePromptRepositoryTest {
    private val dayMs = TimeUnit.DAYS.toMillis(1)
    private val startTimeMs = 1_700_000_000_000L

    @Test
    fun freshInstall_isNotEligibleImmediately() = runTest {
        val store = InMemoryShareDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store) { now }

        assertFalse(repo.isEligibleNow())

        // First visit on day 0
        repo.recordHomeVisit()
        val state = repo.currentState()
        assertEquals(1, state.homeVisitCount)
        assertEquals(startTimeMs, state.firstUsageTimestampMs)
        assertFalse(repo.isEligibleNow())
    }

    @Test
    fun visitThreshold_requiresAtLeastFiveHomeVisitsEvenAfterThreeDays() = runTest {
        val store = InMemoryShareDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store) { now }

        // 4 visits across 5 days -> still ineligible
        repeat(4) { index ->
            now = startTimeMs + index * dayMs
            repo.recordHomeVisit()
        }
        now = startTimeMs + 5 * dayMs
        assertEquals(4, repo.currentState().homeVisitCount)
        assertFalse(repo.isEligibleNow())

        // 5th visit -> now eligible
        repo.recordHomeVisit()
        assertEquals(5, repo.currentState().homeVisitCount)
        assertTrue(repo.isEligibleNow())
    }

    @Test
    fun firstShowEligibility_requiresThreeDaysEvenWithFiveVisits() = runTest {
        val store = InMemoryShareDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store) { now }

        // 6 visits within 2 days -> ineligible
        repeat(6) {
            repo.recordHomeVisit()
            now += TimeUnit.HOURS.toMillis(6)
        }
        assertEquals(6, repo.currentState().homeVisitCount)
        assertFalse(repo.isEligibleNow())

        // Just under 3 days -> still ineligible
        now = startTimeMs + 3 * dayMs - 1L
        assertFalse(repo.isEligibleNow())

        // At 3 days -> eligible
        now = startTimeMs + 3 * dayMs
        assertTrue(repo.isEligibleNow())
    }

    @Test
    fun dismissalCooldown_waitsFourteenDaysAndPersistsAcrossRestarts() = runTest {
        val store = InMemoryShareDataStore()
        var now = startTimeMs
        val repoSession1 = SharePromptRepository(dataStore = store) { now }

        repeat(5) { repoSession1.recordHomeVisit() }
        now = startTimeMs + 3 * dayMs
        assertTrue(repoSession1.tryAcquirePopupDisplay())

        // User taps Maybe Later
        now += 5_000L
        val dismissedAt = now
        repoSession1.recordDismissal()

        // Simulate app restart with new repository instance backed by same DataStore
        val repoSession2 = SharePromptRepository(dataStore = store) { now }
        val persisted = repoSession2.currentState()
        assertTrue(persisted.hasInteracted)
        assertEquals(dismissedAt, persisted.lastDismissedTimestampMs)

        // 13 days later -> still blocked
        now = dismissedAt + 14 * dayMs - 1L
        assertFalse(repoSession2.isEligibleNow())
        assertFalse(repoSession2.tryAcquirePopupDisplay())

        // 14 days later -> eligible again
        now = dismissedAt + 14 * dayMs
        assertTrue(repoSession2.isEligibleNow())
        assertTrue(repoSession2.tryAcquirePopupDisplay())
    }

    @Test
    fun successfulShareCooldown_waitsSixtyDaysAndPersistsAcrossRestarts() = runTest {
        val store = InMemoryShareDataStore()
        var now = startTimeMs
        val repoSession1 = SharePromptRepository(dataStore = store) { now }

        repeat(5) { repoSession1.recordHomeVisit() }
        now = startTimeMs + 4 * dayMs
        assertTrue(repoSession1.tryAcquirePopupDisplay())

        // User taps Share Now
        now += 3_000L
        val sharedAt = now
        repoSession1.recordSuccessfulShare(fromPopup = true)

        // Simulate process death & restart
        val repoSession2 = SharePromptRepository(dataStore = store) { now }
        val persisted = repoSession2.currentState()
        assertTrue(persisted.hasInteracted)
        assertEquals(sharedAt, persisted.lastShareTimestampMs)

        // Even after 14 days (dismiss cooldown), 60-day share cooldown still blocks
        now = sharedAt + 15 * dayMs
        assertFalse(repoSession2.isEligibleNow())

        // 59 days + 23h -> still blocked
        now = sharedAt + 60 * dayMs - 1L
        assertFalse(repoSession2.isEligibleNow())

        // 60 days -> eligible again
        now = sharedAt + 60 * dayMs
        assertTrue(repoSession2.isEligibleNow())
    }

    @Test
    fun settingsShare_enforcesSixtyDayCooldownBeforeAutomaticSuggestion() = runTest {
        val store = InMemoryShareDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store) { now }

        repeat(5) { repo.recordHomeVisit() }
        now = startTimeMs + 2 * dayMs
        repo.recordSuccessfulShare(fromPopup = false)

        // Day 4 (>3 days, >=5 visits), but user shared from Settings 2 days ago
        now = startTimeMs + 4 * dayMs
        assertFalse(repo.isEligibleNow())
        assertFalse(repo.currentState().hasInteracted)

        // 60 days after Settings share -> eligible
        now = startTimeMs + 2 * dayMs + 60 * dayMs
        assertTrue(repo.isEligibleNow())
    }

    @Test
    fun tryAcquirePopupDisplay_preventsDuplicateSimultaneousOrImmediateRetries() = runTest {
        val store = InMemoryShareDataStore()
        var now = startTimeMs
        val repo = SharePromptRepository(dataStore = store) { now }

        repeat(5) { repo.recordHomeVisit() }
        now = startTimeMs + 3 * dayMs

        assertTrue(repo.tryAcquirePopupDisplay())
        // Immediate second acquisition (e.g. recomposition / concurrent trigger) is denied
        assertFalse(repo.tryAcquirePopupDisplay())
    }

    @Test
    fun policy_blocksPopupWhenModalPlayerLyricsQueueSearchOrTransitionActive() {
        val state =
            SharePromptState(
                homeVisitCount = 10,
                firstUsageTimestampMs = startTimeMs,
            )
        val now = startTimeMs + 5 * dayMs

        assertTrue(SharePromptPolicy.isEligible(state, now, SharePromptConfig.DEFAULT, SharePromptContext.HOME_CLEAR))

        val blockedCases =
            listOf(
                SharePromptContext.HOME_CLEAR.copy(isOtherModalActive = true),
                SharePromptContext.HOME_CLEAR.copy(isPlayerExpanded = true),
                SharePromptContext.HOME_CLEAR.copy(isLyricsActive = true),
                SharePromptContext.HOME_CLEAR.copy(isQueueVisible = true),
                SharePromptContext.HOME_CLEAR.copy(isSearchActive = true),
                SharePromptContext.HOME_CLEAR.copy(isSplashDone = false),
                SharePromptContext.HOME_CLEAR.copy(isHomeRoute = false),
                SharePromptContext.HOME_CLEAR.copy(isHomeResumed = false),
            )

        blockedCases.forEach { context ->
            assertFalse(
                "Expected prompt to be blocked for $context",
                SharePromptPolicy.isEligible(state, now, SharePromptConfig.DEFAULT, context),
            )
        }
    }
}
