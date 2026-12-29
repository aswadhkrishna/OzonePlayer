/*
 * Ozone Player (2026)
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.ui.screens.onboarding

import moe.rukamori.archivetune.ui.screens.onboarding.components.CinematicWallMath
import moe.rukamori.archivetune.ui.screens.onboarding.components.PermissionReadinessInput
import moe.rukamori.archivetune.ui.screens.onboarding.components.RawAlbumArtCandidate
import moe.rukamori.archivetune.ui.screens.onboarding.components.WallArtworkFilter
import moe.rukamori.archivetune.ui.screens.onboarding.components.computePermissionsReadiness
import moe.rukamori.archivetune.ui.screens.onboarding.components.resolveOnboardingBackdropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CinematicWallTest {

    @Test
    fun `computeRowOffsetPx wraps seamlessly for both forward and backward rows with zero NaN`() {
        val cycle = 800f
        val speed = 20f

        // Forward (left, direction = -1f) stays in (-cycle, 0f]
        for (sec in listOf(0f, 10f, 39.99f, 40f, 40.01f, 123.45f)) {
            val offset = CinematicWallMath.computeRowOffsetPx(sec, speed, direction = -1f, cycleWidthPx = cycle)
            assertTrue("offset must be finite", offset.isFinite())
            assertTrue("left offset $offset must be in (-$cycle, 0]", offset > -cycle && offset <= 0f)
        }

        // Backward (right, direction = +1f) stays in [-cycle, 0f)
        for (sec in listOf(0f, 10f, 39.99f, 40f, 40.01f, 123.45f)) {
            val offset = CinematicWallMath.computeRowOffsetPx(sec, speed, direction = 1f, cycleWidthPx = cycle)
            assertTrue("offset must be finite", offset.isFinite())
            assertTrue("right offset $offset must be in [-$cycle, 0)", offset >= -cycle && offset < 0f)
        }

        // Guards degenerate cycleWidth / NaN inputs
        assertEquals(0f, CinematicWallMath.computeRowOffsetPx(5f, speed, -1f, 0f), 0.0001f)
        assertEquals(0f, CinematicWallMath.computeRowOffsetPx(Float.NaN, speed, 1f, cycle), 0.0001f)

        // Exact period equivalence: t = 0 and t = 40s (40 * 20 = 800 == cycle) match identically
        assertEquals(
            CinematicWallMath.computeRowOffsetPx(0f, speed, -1f, cycle),
            CinematicWallMath.computeRowOffsetPx(40f, speed, -1f, cycle),
            0.0001f,
        )
        assertEquals(
            CinematicWallMath.computeRowOffsetPx(0f, speed, 1f, cycle),
            CinematicWallMath.computeRowOffsetPx(40f, speed, 1f, cycle),
            0.0001f,
        )
    }

    @Test
    fun `row distribution alternates direction across all 8 rows and avoids adjacent repeats`() {
        val specs = CinematicWallMath.rowSpecs
        assertEquals(8, specs.size)
        assertEquals(8, CinematicWallMath.ROW_COUNT)
        for (i in specs.indices) {
            val expectedDir = if (i % 2 == 0) -1f else 1f
            assertEquals("row $i direction mismatch", expectedDir, specs[i].direction, 0.0001f)
        }

        val rows = (0 until CinematicWallMath.ROW_COUNT).map { rowIdx ->
            CinematicWallMath.buildRowTileIndices(rowIdx, tilesPerCycle = 8, poolSize = 36)
        }

        for (r in rows.indices) {
            for (c in 0 until rows[r].size - 1) {
                assertNotEquals("horizontal adjacent repeat at row=$r col=$c", rows[r][c], rows[r][c + 1])
            }
            if (r < rows.size - 1) {
                for (c in rows[r].indices) {
                    assertNotEquals("vertical adjacent repeat at row=$r col=$c", rows[r][c], rows[r + 1][c])
                }
            }
        }
    }

    @Test
    fun `WallArtworkFilter rejects ytimg thumbnails and clickbait Bhojpuri keywords`() {
        assertFalse(WallArtworkFilter.isAllowedHost("https://i.ytimg.com/vi/abc123/hqdefault.jpg"))
        assertFalse(WallArtworkFilter.isAllowedHost("https://ytimg.com/vi/xyz/maxresdefault.jpg"))
        assertFalse(WallArtworkFilter.isAllowedHost("https://evil.example.com/cover.jpg"))
        assertFalse(WallArtworkFilter.isAllowedHost("not-a-url"))
        assertTrue(WallArtworkFilter.isAllowedHost("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj"))
        assertTrue(WallArtworkFilter.isAllowedHost("https://music.youtube.com/image/album.png"))

        assertTrue(WallArtworkFilter.isBlockedByKeyword("Khesari Lal New Hit", "Someone"))
        assertTrue(WallArtworkFilter.isBlockedByKeyword("2027 Viral Song", "Artist"))
        assertTrue(WallArtworkFilter.isBlockedByKeyword("Party DJ Remix Nonstop", "DJ"))
        assertTrue(WallArtworkFilter.isBlockedByKeyword("Trending Bhojpuri Arkestra", "Pawan Singh"))
        assertFalse(WallArtworkFilter.isBlockedByKeyword("After Hours", "The Weeknd"))
        assertFalse(WallArtworkFilter.isBlockedByKeyword("Random Access Memories", "Daft Punk"))
    }

    @Test
    fun `filterAndNormalize accepts clean googleusercontent albums normalizes size and deduplicates`() {
        val candidates = listOf(
            RawAlbumArtCandidate("After Hours", "The Weeknd", "https://lh3.googleusercontent.com/afterhours=w544-h544-l90-rj"),
            RawAlbumArtCandidate("After Hours Duplicate", "The Weeknd", "https://lh3.googleusercontent.com/afterhours=w120-h120-l90-rj"),
            RawAlbumArtCandidate("Bad Thumbnail", "Artist", "https://i.ytimg.com/vi/123/hq720.jpg"),
            RawAlbumArtCandidate("Khesari Special 2026", "Khesari", "https://lh3.googleusercontent.com/spam=w544-h544-l90-rj"),
            RawAlbumArtCandidate("Currents", "Tame Impala", "https://lh3.googleusercontent.com/currents=w1080-h1080-s-l90-rj"),
            RawAlbumArtCandidate("Blonde", "Frank Ocean", "https://lh3.googleusercontent.com/blonde"),
            RawAlbumArtCandidate("Empty URL", "Someone", "   "),
        )

        val result = WallArtworkFilter.filterAndNormalize(candidates, targetCount = 10)

        assertEquals(3, result.size)
        assertEquals("https://lh3.googleusercontent.com/afterhours=w240-h240-l90-rj", result[0])
        assertEquals("https://lh3.googleusercontent.com/currents=w240-h240-l90-rj", result[1])
        assertEquals("https://lh3.googleusercontent.com/blonde=w240-h240-l90-rj", result[2])
    }

    @Test
    fun `resolveOnboardingBackdropState unblurs and animates on welcome then blurs and pauses on step 2 plus`() {
        val welcomeApi34 = resolveOnboardingBackdropState(isWelcomePage = true, supportsRenderBlur = true)
        assertEquals(0f, welcomeApi34.blurDp, 0.0001f)
        assertEquals(0f, welcomeApi34.veilAlpha, 0.0001f)
        assertFalse(welcomeApi34.isMotionPaused)

        val welcomeApi30 = resolveOnboardingBackdropState(isWelcomePage = true, supportsRenderBlur = false)
        assertEquals(0f, welcomeApi30.blurDp, 0.0001f)
        assertEquals(0f, welcomeApi30.veilAlpha, 0.0001f)
        assertFalse(welcomeApi30.isMotionPaused)

        val step2Api34 = resolveOnboardingBackdropState(isWelcomePage = false, supportsRenderBlur = true)
        assertTrue("API 31+ should apply blur", step2Api34.blurDp > 0f)
        assertTrue("API 31+ veil alpha should be in 0.70..0.90", step2Api34.veilAlpha in 0.70f..0.90f)
        assertTrue("scroll motion should pause when blurred", step2Api34.isMotionPaused)

        val step2Api30 = resolveOnboardingBackdropState(isWelcomePage = false, supportsRenderBlur = false)
        assertEquals(0f, step2Api30.blurDp, 0.0001f)
        assertTrue("API <=30 veil alpha should be in 0.70..0.90", step2Api30.veilAlpha in 0.70f..0.90f)
        assertTrue("scroll motion should pause on later steps", step2Api30.isMotionPaused)
    }

    @Test
    fun `computePermissionsReadiness counts granted items and filters remaining runtime permissions`() {
        val partial = computePermissionsReadiness(
            listOf(
                PermissionReadinessInput("NOTIFICATIONS", isGranted = true, runtimePermission = null),
                PermissionReadinessInput("LOCAL_AUDIO", isGranted = false, runtimePermission = "READ_MEDIA_AUDIO"),
                PermissionReadinessInput("BLUETOOTH_CONNECT", isGranted = true, runtimePermission = null),
                PermissionReadinessInput("MICROPHONE", isGranted = false, runtimePermission = "RECORD_AUDIO"),
            ),
        )
        assertEquals(2, partial.grantedCount)
        assertEquals(4, partial.totalCount)
        assertFalse(partial.allGranted)
        assertEquals(listOf("READ_MEDIA_AUDIO", "RECORD_AUDIO"), partial.remainingRuntimePermissions)

        val allReady = computePermissionsReadiness(
            listOf(
                PermissionReadinessInput("NOTIFICATIONS", isGranted = true),
                PermissionReadinessInput("LOCAL_AUDIO", isGranted = true),
                PermissionReadinessInput("BLUETOOTH_CONNECT", isGranted = true),
                PermissionReadinessInput("MICROPHONE", isGranted = true),
            ),
        )
        assertEquals(4, allReady.grantedCount)
        assertEquals(4, allReady.totalCount)
        assertTrue(allReady.allGranted)
        assertTrue(allReady.remainingRuntimePermissions.isEmpty())
    }
}
