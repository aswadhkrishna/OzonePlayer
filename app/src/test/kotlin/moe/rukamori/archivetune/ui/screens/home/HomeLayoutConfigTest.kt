/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutConfigTest {
    @Test
    fun phoneHeroTracksCardWidthAndStaysCompact() {
        val narrow = HomeLayoutConfig.homeHeroCarouselHeight(360.dp, 852.dp)
        val typical = HomeLayoutConfig.homeHeroCarouselHeight(393.dp, 852.dp)

        assertTrue(narrow < typical)
        assertTrue(typical <= 400.dp)
    }

    @Test
    fun shortViewportCapsHeroHeight() {
        assertEquals(
            280.dp,
            HomeLayoutConfig.homeHeroCarouselHeight(393.dp, 400.dp),
        )
    }

    @Test
    fun wideHeroRemainsCapped() {
        assertTrue(
            HomeLayoutConfig.homeHeroCarouselHeight(900.dp, 900.dp) <= 480.dp,
        )
    }
}
