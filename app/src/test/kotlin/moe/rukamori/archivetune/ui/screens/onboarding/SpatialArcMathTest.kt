/*
 * Ozone Player (2026)
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.ui.screens.onboarding

import moe.rukamori.archivetune.ui.screens.onboarding.components.SpatialArcMath
import moe.rukamori.archivetune.ui.screens.onboarding.components.VinylArcArtworkMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialArcMathTest {

    @Test
    fun `center card has neutral transform with zero rotation arc drop and blur`() {
        val t = SpatialArcMath.computeTransform(0f)

        assertEquals(1.0f, t.scale, 0.0001f)
        assertEquals(0.0f, t.rotationYDeg, 0.0001f)
        assertEquals(0.0f, t.verticalArcDropFraction, 0.0001f)
        assertEquals(1.0f, t.alpha, 0.0001f)
        assertEquals(0.0f, t.blurRadiusDp, 0.0001f)
    }

    @Test
    fun `left and right neighbors are symmetric with inward perspective rotation`() {
        val left = SpatialArcMath.computeTransform(-1f)
        val right = SpatialArcMath.computeTransform(1f)

        assertEquals(0.78f, left.scale, 0.0001f)
        assertEquals(left.scale, right.scale, 0.0001f)
        assertEquals(18f, left.rotationYDeg, 0.0001f)
        assertEquals(-18f, right.rotationYDeg, 0.0001f)
        assertEquals(1.0f, left.verticalArcDropFraction, 0.0001f)
        assertEquals(left.verticalArcDropFraction, right.verticalArcDropFraction, 0.0001f)
        assertEquals(left.alpha, right.alpha, 0.0001f)
        assertEquals(left.blurRadiusDp, right.blurRadiusDp, 0.0001f)
        assertTrue("off-center blur should be active", right.blurRadiusDp > 0f)
    }

    @Test
    fun `blur stays zero within dead zone and clamps safely at large offsets`() {
        assertEquals(0f, SpatialArcMath.computeTransform(0.10f).blurRadiusDp, 0.0001f)
        assertEquals(0f, SpatialArcMath.computeTransform(0.15f).blurRadiusDp, 0.0001f)
        assertTrue(SpatialArcMath.computeTransform(0.25f).blurRadiusDp > 0f)

        val farLeft = SpatialArcMath.computeTransform(-5f)
        val farRight = SpatialArcMath.computeTransform(5f)

        assertEquals(0.78f, farLeft.scale, 0.0001f)
        assertEquals(34f, farLeft.rotationYDeg, 0.0001f)
        assertEquals(-34f, farRight.rotationYDeg, 0.0001f)
        assertEquals(2.25f, farRight.verticalArcDropFraction, 0.0001f)
        assertEquals(0.48f, farRight.alpha, 0.0001f)
        assertEquals(3.5f, farRight.blurRadiusDp, 0.0001f)
    }

    @Test
    fun `artwork merger always produces 9 offline slots when remote list is empty`() {
        val slots = VinylArcArtworkMerger.merge(emptyList())

        assertEquals(9, slots.size)
        slots.forEachIndexed { idx, slot ->
            assertEquals(idx, slot.index)
            assertNull(slot.remoteArtworkUrl)
        }
    }

    @Test
    fun `artwork merger filters invalid URLs deduplicates and preserves order`() {
        val raw = listOf(
            null,
            "",
            "   ",
            "ftp://invalid.example.com/art.jpg",
            "not-a-url",
            "https://example.com/1.jpg",
            "  https://example.com/1.jpg  ",
            "http://example.com/2.jpg",
            "https://example.com/3.jpg",
        )
        val slots = VinylArcArtworkMerger.merge(raw)

        assertEquals(9, slots.size)
        assertEquals("https://example.com/1.jpg", slots[0].remoteArtworkUrl)
        assertEquals("http://example.com/2.jpg", slots[1].remoteArtworkUrl)
        assertEquals("https://example.com/3.jpg", slots[2].remoteArtworkUrl)
        for (i in 3 until 9) {
            assertNull("remaining slot $i should stay procedural", slots[i].remoteArtworkUrl)
        }
    }

    @Test
    fun `artwork merger caps valid URLs cleanly at deck size`() {
        val many = (1..15).map { "https://example.com/$it.jpg" }
        val slots = VinylArcArtworkMerger.merge(many)

        assertEquals(9, slots.size)
        assertEquals("https://example.com/1.jpg", slots.first().remoteArtworkUrl)
        assertEquals("https://example.com/9.jpg", slots.last().remoteArtworkUrl)
    }
}
