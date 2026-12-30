/*
 * Ozone Player (2026)
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.ui.screens.onboarding

import moe.rukamori.archivetune.home.effects.HomeBackgroundMigrationLogic
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingArtistSelectionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStage3Test {

    @Test
    fun `shouldResetToNone resets unset or MESH only before migration runs`() {
        assertTrue(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = null, alreadyMigrated = false))
        assertTrue(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "", alreadyMigrated = false))
        assertTrue(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "   ", alreadyMigrated = false))
        assertTrue(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "MESH", alreadyMigrated = false))
        assertTrue(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "mesh", alreadyMigrated = false))

        // After migration already ran, user's explicit choice of MESH must be preserved forever
        assertFalse(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "MESH", alreadyMigrated = true))
        assertFalse(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = null, alreadyMigrated = true))

        // Other deliberate user choices must not be overwritten even on first migration
        assertFalse(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "CIRCLES", alreadyMigrated = false))
        assertFalse(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "RINGS", alreadyMigrated = false))
        assertFalse(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "LAVA", alreadyMigrated = false))
        assertFalse(HomeBackgroundMigrationLogic.shouldResetToNone(currentValue = "OFF", alreadyMigrated = false))
    }

    @Test
    fun `artist selection helper toggles clears deduplicates and summarizes cleanly`() {
        val added1 = OnboardingArtistSelectionHelper.toggleId(emptyList(), "ar_1")
        assertEquals(listOf("ar_1"), added1)

        val added2 = OnboardingArtistSelectionHelper.toggleId(added1, "ar_2")
        assertEquals(listOf("ar_1", "ar_2"), added2)

        val removed1 = OnboardingArtistSelectionHelper.toggleId(added2, "ar_1")
        assertEquals(listOf("ar_2"), removed1)

        val summary = OnboardingArtistSelectionHelper.summarize(listOf("ar_1", "ar_2", "ar_1", " "))
        assertEquals(2, summary.selectedCount)
        assertTrue(summary.hasSelection)
        assertEquals(setOf("ar_1", "ar_2"), summary.selectedIds)

        val cleared = OnboardingArtistSelectionHelper.clearIds()
        val emptySummary = OnboardingArtistSelectionHelper.summarize(cleared)
        assertEquals(0, emptySummary.selectedCount)
        assertFalse(emptySummary.hasSelection)
    }
}
