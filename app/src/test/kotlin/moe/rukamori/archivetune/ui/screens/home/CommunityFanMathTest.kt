/*
 * Ozone Player (2026)
 * JVM Unit Tests for Community 5-cover fan parallax math and editorial stat pill parsing.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CommunityFanMathTest {
    @Test
    fun sideCoverTransform_isSymmetricWhenFocusedAtRest() {
        val leftInner = CommunityFanMath.computeSideCoverTransform(0f, -1f, isOuter = false, peekProgress = 1f)
        val rightInner = CommunityFanMath.computeSideCoverTransform(0f, 1f, isOuter = false, peekProgress = 1f)
        assertEquals(-leftInner.translationXDp, rightInner.translationXDp, 0.001f)
        assertEquals(-leftInner.rotationDeg, rightInner.rotationDeg, 0.001f)
        assertEquals(leftInner.scale, rightInner.scale, 0.001f)
        assertEquals(1f, leftInner.alpha, 0.001f)

        val leftOuter = CommunityFanMath.computeSideCoverTransform(0f, -1f, isOuter = true, peekProgress = 1f)
        val rightOuter = CommunityFanMath.computeSideCoverTransform(0f, 1f, isOuter = true, peekProgress = 1f)
        assertTrue(abs(leftOuter.translationXDp) > abs(leftInner.translationXDp))
        assertEquals(-leftOuter.translationXDp, rightOuter.translationXDp, 0.001f)
        assertEquals(-leftOuter.rotationDeg, rightOuter.rotationDeg, 0.001f)
    }

    @Test
    fun sideCoverTransform_reactsSmoothlyToPagerOffset() {
        val atRest = CommunityFanMath.computeSideCoverTransform(0f, 1f, isOuter = true, peekProgress = 1f)
        val swiping = CommunityFanMath.computeSideCoverTransform(0.5f, 1f, isOuter = true, peekProgress = 1f)
        assertTrue(swiping.alpha < atRest.alpha)
        assertTrue(swiping.scale < atRest.scale)
    }

    @Test
    fun parseEditorialSubtitle_extractsStatPillAndKeepsCreatorClean() {
        val parsed = CommunityFanMath.parseEditorialSubtitle("Dabzee • 30K views")
        assertEquals("30K views", parsed.statPill)
        assertEquals("Dabzee", parsed.secondarySubtitle)

        val tracksOnly = CommunityFanMath.parseEditorialSubtitle("42 songs")
        assertEquals("42 songs", tracksOnly.statPill)
        assertNull(tracksOnly.secondarySubtitle)

        val noStats = CommunityFanMath.parseEditorialSubtitle("Malayalam Vibes · Curated")
        assertNull(noStats.statPill)
        assertEquals("Malayalam Vibes · Curated", noStats.secondarySubtitle)

        val blank = CommunityFanMath.parseEditorialSubtitle("   ")
        assertNull(blank.statPill)
        assertNull(blank.secondarySubtitle)
    }
}
