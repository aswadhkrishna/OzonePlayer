/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistUiHelpersTest {

    @Test
    fun formatCompactDuration_formatsHoursMinutesAndSeconds() {
        assertEquals("", PlaylistUiHelpers.formatCompactDuration(0))
        assertEquals("", PlaylistUiHelpers.formatCompactDuration(-15))
        assertEquals("45s", PlaylistUiHelpers.formatCompactDuration(45))
        assertEquals("1m", PlaylistUiHelpers.formatCompactDuration(60))
        assertEquals("42m", PlaylistUiHelpers.formatCompactDuration(42 * 60 + 18))
        assertEquals("2h", PlaylistUiHelpers.formatCompactDuration(7200))
        assertEquals("2h 16m", PlaylistUiHelpers.formatCompactDuration(2 * 3600 + 16 * 60 + 5))
    }

    @Test
    fun formatPlaylistMetadata_joinsTrackCountAndDurationWithMiddleDot() {
        assertEquals("30 tracks · 2h 16m", PlaylistUiHelpers.formatPlaylistMetadata("30 tracks", 2 * 3600 + 16 * 60))
        assertEquals("5 tracks", PlaylistUiHelpers.formatPlaylistMetadata("5 tracks", 0))
        assertEquals("12m", PlaylistUiHelpers.formatPlaylistMetadata("", 720))
        assertEquals("", PlaylistUiHelpers.formatPlaylistMetadata("", 0))
    }

    @Test
    fun selectCollageThumbnails_returnsFourDistinctUrlsWhenAvailable() {
        val urls = listOf("a", "b", "a", "c", "  ", "d", "e", null)
        assertEquals(listOf("a", "b", "c", "d"), PlaylistUiHelpers.selectCollageThumbnails(urls))
    }

    @Test
    fun selectCollageThumbnails_fallsBackToSingleUrlWhenFewerThanFourDistinct() {
        assertEquals(listOf("cover"), PlaylistUiHelpers.selectCollageThumbnails(listOf("a", "b", "a"), fallbackThumbnail = "cover"))
        assertEquals(listOf("a"), PlaylistUiHelpers.selectCollageThumbnails(listOf("a", "b", "a"), fallbackThumbnail = "  "))
        assertEquals(emptyList<String>(), PlaylistUiHelpers.selectCollageThumbnails(listOf(null, "  "), fallbackThumbnail = null))
    }

    @Test
    fun computeHeaderParallax_interpolatesScaleAlphaAndScrim() {
        val atTop = PlaylistUiHelpers.computeHeaderParallax(0, 0, headerHeightPx = 300f)
        assertEquals(1f, atTop.artworkScale, 0.001f)
        assertEquals(1f, atTop.artworkAlpha, 0.001f)
        assertEquals(0f, atTop.topBarScrimAlpha, 0.001f)
        assertEquals(0f, atTop.artworkTranslationY, 0.001f)

        val mid = PlaylistUiHelpers.computeHeaderParallax(0, 150, headerHeightPx = 300f)
        assertEquals(0.94f, mid.artworkScale, 0.001f)
        assertTrue(mid.artworkTranslationY > 0f)
        assertTrue(mid.topBarScrimAlpha in 0f..1f)

        val scrolledPast = PlaylistUiHelpers.computeHeaderParallax(1, 0, headerHeightPx = 300f)
        assertEquals(PlaylistUiHelpers.ARTWORK_MIN_SCALE, scrolledPast.artworkScale, 0.001f)
        assertEquals(0f, scrolledPast.artworkAlpha, 0.001f)
        assertEquals(1f, scrolledPast.topBarScrimAlpha, 0.001f)
    }

    @Test
    fun swipeHelpers_dampCommitAndScaleCorrectly() {
        assertEquals(0f, PlaylistUiHelpers.computeDampedSwipeOffset(-50f, 108f), 0.001f)
        assertEquals(0f, PlaylistUiHelpers.computeDampedSwipeOffset(0f, 108f), 0.001f)
        val damped = PlaylistUiHelpers.computeDampedSwipeOffset(108f, 108f)
        assertTrue(damped > 0f && damped < 108f)
        val maxClamped = PlaylistUiHelpers.computeDampedSwipeOffset(1000f, 108f)
        assertTrue(maxClamped <= 108f)

        assertFalse(PlaylistUiHelpers.shouldCommitPlayNextSwipe(71.9f, 72f))
        assertTrue(PlaylistUiHelpers.shouldCommitPlayNextSwipe(72f, 72f))
        assertTrue(PlaylistUiHelpers.shouldCommitPlayNextSwipe(95f, 72f))

        assertEquals(PlaylistUiHelpers.SWIPE_REVEAL_MIN_SCALE, PlaylistUiHelpers.computeSwipeRevealScale(0f, 72f), 0.001f)
        assertEquals(PlaylistUiHelpers.SWIPE_REVEAL_MAX_SCALE, PlaylistUiHelpers.computeSwipeRevealScale(72f, 72f), 0.001f)
        assertEquals(PlaylistUiHelpers.SWIPE_REVEAL_MAX_SCALE, PlaylistUiHelpers.computeSwipeRevealScale(120f, 72f), 0.001f)
    }

    @Test
    fun computeStaggerDelayMillis_clampsToFirstEightRows() {
        assertEquals(0, PlaylistUiHelpers.computeStaggerDelayMillis(-1))
        assertEquals(0, PlaylistUiHelpers.computeStaggerDelayMillis(0))
        assertEquals(96, PlaylistUiHelpers.computeStaggerDelayMillis(3))
        assertEquals(256, PlaylistUiHelpers.computeStaggerDelayMillis(8))
        assertEquals(256, PlaylistUiHelpers.computeStaggerDelayMillis(40))
    }

    @Test
    fun isPlaylistActive_matchesQueueTitleCaseInsensitivelyWhenMediaActive() {
        assertTrue(PlaylistUiHelpers.isPlaylistActive("Roadtrip", "roadtrip", "vid123"))
        assertFalse(PlaylistUiHelpers.isPlaylistActive("Roadtrip", "Workout", "vid123"))
        assertFalse(PlaylistUiHelpers.isPlaylistActive("Roadtrip", "Roadtrip", null))
        assertFalse(PlaylistUiHelpers.isPlaylistActive("", "Roadtrip", "vid123"))
        assertFalse(PlaylistUiHelpers.isPlaylistActive(null, "Roadtrip", "vid123"))
    }
}
