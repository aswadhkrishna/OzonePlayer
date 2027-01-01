/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.home.trending

import moe.rukamori.archivetune.flaccore.streaming.JioSaavnCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OriginalArtworkResolverTest {
    private val resolver = OriginalArtworkResolver()

    @Test
    fun findFlaggedTracks_catchesDuplicateThumbnailsAndCompilationKeywords() {
        val sharedCompilationUrl = "https://c.saavncdn.com/editorial/MalayalamTopTrendingLoveSongs_500x500.jpg"
        val tracks = listOf(
            TrendingTrack(
                id = "jiosaavn_1",
                title = "Uyire",
                artist = "Sid Sriram",
                artworkUrl = sharedCompilationUrl,
                album = "Gauthamante Radham",
                isJioSaavn = true,
            ),
            TrendingTrack(
                id = "jiosaavn_2",
                title = "Pavizha Mazha",
                artist = "K.S. Harisankar",
                artworkUrl = sharedCompilationUrl.replace("500x500", "150x150"),
                album = "Athiran",
                isJioSaavn = true,
            ),
            TrendingTrack(
                id = "jiosaavn_3",
                title = "Darshana",
                artist = "Hesham Abdul Wahab",
                artworkUrl = "https://c.saavncdn.com/111/hridayam_500x500.jpg",
                album = "Best of Malayalam 2022",
                isJioSaavn = true,
            ),
            TrendingTrack(
                id = "jiosaavn_4",
                title = "Illuminati",
                artist = "Sushin Shyam, Dabzee",
                artworkUrl = "https://c.saavncdn.com/222/aavesham_500x500.jpg",
                album = "Aavesham",
                isJioSaavn = true,
            ),
        )

        val flaggedIds = resolver.findFlaggedTracks(tracks).map { it.id }
        assertEquals(listOf("jiosaavn_1", "jiosaavn_2", "jiosaavn_3"), flaggedIds)
    }

    @Test
    fun parseBestItunesArtwork_rejectsCompilationAndUpgradesTo600x600bb() {
        val json = """
            {
              "resultCount": 2,
              "results": [
                {
                  "trackName": "Pavizha Mazha",
                  "artistName": "K. S. Harisankar",
                  "collectionName": "Malayalam Top Trending Love Songs",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music/bad/100x100bb.jpg"
                },
                {
                  "trackName": "Pavizha Mazha",
                  "artistName": "K. S. Harisankar",
                  "collectionName": "Athiran (Original Motion Picture Soundtrack)",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music/good/100x100bb.jpg"
                }
              ]
            }
        """.trimIndent()

        val result = resolver.parseBestItunesArtwork(
            jsonString = json,
            cleanTitle = "Pavizha Mazha",
            rawArtist = "K.S. Harisankar",
        )

        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/good/600x600bb.jpg",
            result,
        )
    }

    @Test
    fun pickBestJioSaavnOriginalArtwork_skipsFlaggedUrlAndUpgrades150To500() {
        val flaggedUrl = "https://c.saavncdn.com/editorial/love_500x500.jpg"
        val flaggedNorm = resolver.normalizeArtworkKey(flaggedUrl)

        val candidates = listOf(
            JioSaavnCandidate(
                id = "c1",
                title = "Uyire",
                subtitle = "Sid Sriram - Top Trending Love Songs",
                album = "Top Trending Love Songs",
                durationSec = 240,
                artists = listOf("Sid Sriram"),
                encryptedMediaUrl = "enc1",
                imageUrl = "https://c.saavncdn.com/editorial/love_150x150.jpg",
            ),
            JioSaavnCandidate(
                id = "c2",
                title = "Uyire",
                subtitle = "Sid Sriram - Gauthamante Radham",
                album = "Gauthamante Radham",
                durationSec = 240,
                artists = listOf("Sid Sriram"),
                encryptedMediaUrl = "enc2",
                imageUrl = "https://c.saavncdn.com/987/gauthamante_150x150.jpg",
            ),
        )

        val result = resolver.pickBestJioSaavnOriginalArtwork(
            candidates = candidates,
            cleanTitle = "Uyire",
            rawArtist = "Sid Sriram",
            flaggedNormUrl = flaggedNorm,
        )

        assertEquals("https://c.saavncdn.com/987/gauthamante_500x500.jpg", result)

        val noneValid = resolver.pickBestJioSaavnOriginalArtwork(
            candidates = listOf(candidates.first()),
            cleanTitle = "Uyire",
            rawArtist = "Sid Sriram",
            flaggedNormUrl = flaggedNorm,
        )
        assertNull(noneValid)
    }
}
