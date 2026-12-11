/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutConfigTest {
    @Test
    fun phoneHeroUsesCompactArtworkProportions() {
        assertEquals(
            236.16f,
            HomeLayoutConfig.homeHeroCarouselHeight(360.dp, 852.dp).value,
            0.01f,
        )
        assertEquals(
            259.92f,
            HomeLayoutConfig.homeHeroCarouselHeight(393.dp, 852.dp).value,
            0.01f,
        )
    }

    @Test
    fun shortViewportCapsHeroHeight() {
        assertEquals(
            180.dp,
            HomeLayoutConfig.homeHeroCarouselHeight(393.dp, 400.dp),
        )
    }

    @Test
    fun largerDisplaysKeepHeroWithinResponsiveBounds() {
        assertEquals(
            352.16f,
            HomeLayoutConfig.homeHeroCarouselHeight(600.dp, 852.dp).value,
            0.01f,
        )
        assertEquals(
            400.dp,
            HomeLayoutConfig.homeHeroCarouselHeight(900.dp, 900.dp),
        )
    }
}
