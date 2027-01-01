/*
 * Ozone Player (2026)
 * Unit tests for LrcLib Track strict matching
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.lrclib

import moe.rukamori.archivetune.lrclib.models.Track
import moe.rukamori.archivetune.lrclib.models.bestMatchingFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LrcLibMatchingTest {
    @Test
    fun `bestMatchingFor rejects unrelated tracks even when duration matches`() {
        val wrongTrack = Track(
            id = 1,
            trackName = "Completely Different Song",
            artistName = "Other Artist",
            duration = 210.0,
            plainLyrics = "[00:10.00] Wrong lyrics\n[00:15.00] Second line",
            syncedLyrics = "[00:10.00] Wrong lyrics\n[00:15.00] Second line",
        )

        val matched = listOf(wrongTrack).bestMatchingFor(
            duration = 210,
            trackName = "Kanninima Neele",
            artistName = "Gopi Sundar",
        )
        assertNull(matched)
    }

    @Test
    fun `bestMatchingFor prefers synced exact match within 6 seconds`() {
        val plain = Track(
            id = 1,
            trackName = "Kanninima Neele",
            artistName = "Gopi Sundar",
            duration = 210.0,
            plainLyrics = "Line 1\nLine 2",
            syncedLyrics = null,
        )
        val synced = Track(
            id = 2,
            trackName = "Kanninima Neele",
            artistName = "Gopi Sunder",
            duration = 214.0,
            plainLyrics = "Line 1\nLine 2",
            syncedLyrics = "[00:10.00] Line 1\n[00:15.00] Line 2",
        )

        val matched = listOf(plain, synced).bestMatchingFor(
            duration = 210,
            trackName = "Kanninima Neele",
            artistName = "Gopi Sundar",
        )
        assertEquals(2, matched?.id)
    }
}
