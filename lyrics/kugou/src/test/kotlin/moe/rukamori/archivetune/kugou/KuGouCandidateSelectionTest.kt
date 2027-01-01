/*
 * Ozone Player (2026)
 * Unit tests for KuGou strict candidate validation and keyword normalization
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.kugou

import moe.rukamori.archivetune.kugou.models.SearchLyricsResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class KuGouCandidateSelectionTest {
    @Test
    fun `generateKeyword avoids Chinese comma corruption and preserves Remix tag`() {
        val kw = KuGou.generateKeyword(
            title = "Illuminati (Remix) | Official Video",
            artist = "Sushin Shyam, Dabzee - Topic",
        )
        assertEquals("Illuminati (Remix)", kw.title)
        assertFalse(kw.artist.contains("、"))
        assertEquals("Sushin Shyam", kw.artist)
    }

    @Test
    fun `selectValidatedCandidate refuses unrelated fallback tracks`() {
        val wrongCandidate = SearchLyricsResponse.Candidate(
            id = 100L,
            productFrom = "test",
            duration = 200_000L,
            accesskey = "abc",
            song = "Wrong Song Title",
            singer = "Wrong Singer",
        )
        val tooLongCandidate = SearchLyricsResponse.Candidate(
            id = 101L,
            productFrom = "test",
            duration = 230_000L,
            accesskey = "def",
            song = "Right Song",
            singer = "Right Singer",
        )

        val selected = KuGou.selectValidatedCandidate(
            candidates = listOf(wrongCandidate, tooLongCandidate),
            queryTitle = "Right Song",
            queryArtist = "Right Singer",
            duration = 200,
        )
        assertNull(selected)
    }
}
