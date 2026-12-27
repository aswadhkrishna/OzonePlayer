/*
 * Ozone Player (2026)
 * Unit tests for LyricsQueryNormalizer
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsQueryNormalizerTest {
    @Test
    fun `cleanQuery strips YouTube movie and channel noise while preserving Remix and Slowed tags`() {
        val movieQuery = LyricsQueryNormalizer.cleanQuery(
            rawTitle = "Kanninima Neele (From \"Anwar\") | Official Video | Prithviraj",
            rawArtist = "Naresh Iyer - Topic, Gopi Sundar VEVO",
        )
        assertEquals("Kanninima Neele", movieQuery.title)
        assertEquals("Naresh Iyer, Gopi Sundar", movieQuery.fullCleanArtist)
        assertEquals("Naresh Iyer", movieQuery.primaryArtist)

        val remixQuery = LyricsQueryNormalizer.cleanQuery(
            rawTitle = "Illuminati (Remix) - Official Audio",
            rawArtist = "Sushin Shyam Official",
        )
        assertEquals("Illuminati (Remix)", remixQuery.title)
        assertTrue("remix" in remixQuery.variantTags)

        val slowedQuery = LyricsQueryNormalizer.cleanQuery(
            rawTitle = "Kudukku (Slowed & Reverb) | Full Song",
            rawArtist = "Vineeth Sreenivasan",
        )
        assertEquals("Kudukku (Slowed & Reverb)", slowedQuery.title)
        assertTrue("slowed" in slowedQuery.variantTags)
        assertTrue("reverb" in slowedQuery.variantTags)
    }

    @Test
    fun `isStrictMatch rejects wrong artist variant mismatch and duration gt 6s`() {
        // Wrong artist with identical title -> rejected
        assertFalse(
            LyricsQueryNormalizer.isStrictMatch(
                queryTitle = "Paradise",
                queryArtist = "Coldplay",
                queryDurationSec = 278,
                candidateTitle = "Paradise",
                candidateArtist = "Bazzi",
                candidateDurationSec = 278,
            ),
        )

        // Original vs Remix mismatch -> rejected
        assertFalse(
            LyricsQueryNormalizer.isStrictMatch(
                queryTitle = "Aavesham",
                queryArtist = "Sushin Shyam",
                queryDurationSec = 200,
                candidateTitle = "Aavesham (Remix)",
                candidateArtist = "Sushin Shyam",
                candidateDurationSec = 200,
            ),
        )

        // Duration mismatch > 6s -> rejected
        assertFalse(
            LyricsQueryNormalizer.isStrictMatch(
                queryTitle = "Kanninima Neele",
                queryArtist = "Gopi Sundar",
                queryDurationSec = 240,
                candidateTitle = "Kanninima Neele",
                candidateArtist = "Gopi Sundar",
                candidateDurationSec = 250,
            ),
        )
    }

    @Test
    fun `isStrictMatch accepts transliterated Indian artist spelling and duration delta le 6s`() {
        assertTrue(
            LyricsQueryNormalizer.isStrictMatch(
                queryTitle = "Kanninima Neele (From \"Anwar\")",
                queryArtist = "Gopi Sundar",
                queryDurationSec = 244,
                candidateTitle = "Kanninima Neele",
                candidateArtist = "Gopi Sunder",
                candidateDurationSec = 240,
            ),
        )
    }
}
