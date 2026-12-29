/*
 * Ozone Player (2026)
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeScrollMathTest {

    @Test
    fun `computeHeroScrollProgress returns 0 at rest and 1 past hero transition`() {
        assertEquals(0f, computeHeroScrollProgress(0, 0, 540f), 0.0001f)
        assertEquals(0f, computeHeroScrollProgress(0, -100, 540f), 0.0001f)
        assertEquals(1f, computeHeroScrollProgress(0, 540, 540f), 0.0001f)
        assertEquals(1f, computeHeroScrollProgress(0, 900, 540f), 0.0001f)
        assertEquals(1f, computeHeroScrollProgress(1, 0, 540f), 0.0001f)
        assertEquals(1f, computeHeroScrollProgress(3, 120, 540f), 0.0001f)
        assertEquals(0f, computeHeroScrollProgress(0, 100, 0f), 0.0001f)
    }

    @Test
    fun `computeHeroScrollProgress increases smoothly and monotonically mid-scroll`() {
        val distance = 500f
        var prev = computeHeroScrollProgress(0, 0, distance)
        for (offset in 25..500 step 25) {
            val current = computeHeroScrollProgress(0, offset, distance)
            assertTrue("expected monotonic increase at offset=$offset ($prev -> $current)", current >= prev)
            assertTrue("progress must stay in 0..1", current in 0f..1f)
            prev = current
        }
        val mid = computeHeroScrollProgress(0, 250, distance)
        assertTrue("mid-scroll progress should be strictly fractional, got $mid", mid > 0.1f && mid < 0.9f)
        // FastOutSlowInEasing accelerates past 0.5 at raw 0.5
        assertTrue("eased mid progress should differ smoothly from linear 0.5", mid > 0.5f)
    }

    @Test
    fun `computeHeroParallaxTranslationY clamps cleanly inside hero bounds`() {
        assertEquals(0f, computeHeroParallaxTranslationY(-50f, 1000f), 0.001f)
        assertEquals(140f, computeHeroParallaxTranslationY(500f, 1000f), 0.001f)
        assertEquals(280f, computeHeroParallaxTranslationY(1000f, 1000f), 0.001f)
        assertEquals(280f, computeHeroParallaxTranslationY(2500f, 1000f), 0.001f)
        assertEquals(0f, computeHeroParallaxTranslationY(200f, 0f), 0.001f)
    }

    @Test
    fun `backdrop scale and alpha interpolate monotonically`() {
        assertEquals(1.0f, computeHeroBackdropScale(0f), 0.0001f)
        assertEquals(0.97f, computeHeroBackdropScale(1f), 0.0001f)
        assertEquals(0.985f, computeHeroBackdropScale(0.5f), 0.0001f)

        assertEquals(1.0f, computeHeroBackdropAlpha(0f), 0.0001f)
        assertEquals(0.35f, computeHeroBackdropAlpha(1f), 0.0001f)
        assertEquals(0.675f, computeHeroBackdropAlpha(0.5f), 0.0001f)
    }

    @Test
    fun `computeTopBarDividerAlpha stays hidden until threshold then ramps to 0_10`() {
        assertEquals(0f, computeTopBarDividerAlpha(0f), 0.0001f)
        assertEquals(0f, computeTopBarDividerAlpha(0.50f), 0.0001f)
        assertEquals(0f, computeTopBarDividerAlpha(0.65f), 0.0001f)
        val mid = computeTopBarDividerAlpha(0.825f)
        assertEquals(0.05f, mid, 0.002f)
        assertEquals(0.10f, computeTopBarDividerAlpha(1.0f), 0.0001f)
        assertEquals(0.10f, computeTopBarDividerAlpha(1.5f), 0.0001f)
    }

    @Test
    fun `computeHomeHeaderAlpha fades smoothly away and disables interaction below 0_1`() {
        assertEquals(1.0f, computeHomeHeaderAlpha(0f), 0.0001f)
        assertEquals(0.3f, computeHomeHeaderAlpha(0.5f), 0.0001f)
        assertEquals(0f, computeHomeHeaderAlpha(1f), 0.0001f)
        assertEquals(0f, computeHomeHeaderAlpha(1.5f), 0.0001f)
        assertTrue(computeHomeHeaderInteractionEnabled(computeHomeHeaderAlpha(0f)))
        assertTrue(computeHomeHeaderInteractionEnabled(computeHomeHeaderAlpha(0.5f)))
        assertTrue(!computeHomeHeaderInteractionEnabled(computeHomeHeaderAlpha(0.7f)))
        assertTrue(!computeHomeHeaderInteractionEnabled(computeHomeHeaderAlpha(1f)))
    }
}
