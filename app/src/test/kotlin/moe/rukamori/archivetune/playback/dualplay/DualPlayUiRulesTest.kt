/*
 * Ozone Player (2026) | Dual Play UI Rules Unit Tests
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.dualplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DualPlayUiRulesTest {

    @Test
    fun `shouldShowSplitView returns true as soon as enabled and splitViewActive`() {
        assertTrue(DualPlayUiRules.shouldShowSplitView(enabled = true, splitViewActive = true))
        assertFalse(DualPlayUiRules.shouldShowSplitView(enabled = true, splitViewActive = false))
        assertFalse(DualPlayUiRules.shouldShowSplitView(enabled = false, splitViewActive = true))
        assertFalse(DualPlayUiRules.shouldShowSplitView(enabled = false, splitViewActive = false))
    }

    @Test
    fun `deckEarTag reflects target deck and active ear mapping`() {
        assertEquals("DECK A · L", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_A, EarSelection.L))
        assertEquals("DECK A · R", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_A, EarSelection.R))
        assertEquals("DECK A · L+R", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_A, EarSelection.M))
        assertEquals("DECK A · L", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_A, null))

        assertEquals("DECK B · R", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_B, EarSelection.R))
        assertEquals("DECK B · L", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_B, EarSelection.L))
        assertEquals("DECK B · L+R", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_B, EarSelection.M))
        assertEquals("DECK B · R", DualPlayUiRules.deckEarTag(DualPlaySheetTarget.PLAYER_B, null))
    }

    @Test
    fun `deck options and queue titles strictly isolate Deck A and Deck B`() {
        assertEquals("Deck A Options", DualPlayUiRules.deckOptionsTitle(DualPlaySheetTarget.PLAYER_A))
        assertEquals("Deck B Options", DualPlayUiRules.deckOptionsTitle(DualPlaySheetTarget.PLAYER_B))
        assertEquals("Deck A · Up Next", DualPlayUiRules.deckQueueTitle(DualPlaySheetTarget.PLAYER_A))
        assertEquals("Deck B · Up Next", DualPlayUiRules.deckQueueTitle(DualPlaySheetTarget.PLAYER_B))
    }

    @Test
    fun `swapIndicatorLabel reflects normal and swapped ear pairings`() {
        assertEquals("L ⇄ R", DualPlayUiRules.swapIndicatorLabel(EarSelection.L, EarSelection.R))
        assertEquals("R ⇄ L", DualPlayUiRules.swapIndicatorLabel(EarSelection.R, EarSelection.L))
        assertEquals("M ⇄ R", DualPlayUiRules.swapIndicatorLabel(EarSelection.M, EarSelection.R))
    }

    @Test
    fun `resolveNowPlayingSubtitle falls back to album when queue title looks stale`() {
        assertEquals(
            "Single Album",
            DualPlayUiRules.resolveNowPlayingSubtitle(
                queueTitle = "Dheema...",
                album = "Single Album",
                currentTrackTitle = "Chella Magale",
            ),
        )
        assertEquals(
            "Chella Radio",
            DualPlayUiRules.resolveNowPlayingSubtitle(
                queueTitle = "Chella Radio",
                album = "Single Album",
                currentTrackTitle = "Chella Magale",
            ),
        )
        assertEquals(
            "My Playlist",
            DualPlayUiRules.resolveNowPlayingSubtitle(
                queueTitle = "My Playlist",
                album = "Single Album",
                currentTrackTitle = "Chella Magale",
            ),
        )
    }

    @Test
    fun `formatVolumePercent clamps values and formats cleanly`() {
        assertEquals("0%", DualPlayUiRules.formatVolumePercent(-0.2f))
        assertEquals("0%", DualPlayUiRules.formatVolumePercent(0f))
        assertEquals("50%", DualPlayUiRules.formatVolumePercent(0.5f))
        assertEquals("100%", DualPlayUiRules.formatVolumePercent(1f))
        assertEquals("100%", DualPlayUiRules.formatVolumePercent(1.4f))
    }

    @Test
    fun `crossedVolumeDetent fires at 0 50 and 100 percent boundaries`() {
        assertTrue(DualPlayUiRules.crossedVolumeDetent(0.05f, 0f))
        assertTrue(DualPlayUiRules.crossedVolumeDetent(0.45f, 0.50f))
        assertTrue(DualPlayUiRules.crossedVolumeDetent(0.55f, 0.50f))
        assertTrue(DualPlayUiRules.crossedVolumeDetent(0.95f, 1f))
        assertFalse(DualPlayUiRules.crossedVolumeDetent(0.20f, 0.25f))
        assertFalse(DualPlayUiRules.crossedVolumeDetent(0.50f, 0.50f))
    }
}
