package moe.rukamori.archivetune.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkUrlResolverTest {
    @Test
    fun googleUserContentUpgradesSmallSizesForCardsAndHero() {
        val raw = "https://lh3.googleusercontent.com/abc123=w120-h120-l90-rj"
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w544-h544-l90-rj",
            raw.resolveHighResArtworkUrl(targetPx = 544),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w1080-h1080-l90-rj",
            raw.resolveHighResArtworkUrl(targetPx = 1080),
        )
    }

    @Test
    fun googleUserContentHandlesSParamsAndNoEqualsWithoutCorruptingQuery() {
        val withS = "https://yt3.ggpht.com/avatar42=s60-c-k-c0x00ffffff-no-rj"
        assertEquals(
            "https://yt3.ggpht.com/avatar42=w544-h544-l90-rj",
            withS.resolveHighResArtworkUrl(targetPx = 544),
        )

        val noEqualsWithQuery = "https://lh3.googleusercontent.com/bareId?authuser=0"
        assertEquals(
            "https://lh3.googleusercontent.com/bareId=w544-h544-l90-rj?authuser=0",
            noEqualsWithQuery.resolveHighResArtworkUrl(targetPx = 544),
        )
    }

    @Test
    fun jioSaavnUpgradesLowResArtworkTo500x500() {
        val raw150 = "https://c.saavncdn.com/123/song_150x150.jpg"
        val raw50 = "https://c.saavncdn.com/123/song_50x50.jpg"
        assertEquals(
            "https://c.saavncdn.com/123/song_500x500.jpg",
            raw150.resolveHighResArtworkUrl(targetPx = 544),
        )
        assertEquals(
            "https://c.saavncdn.com/123/song_500x500.jpg",
            raw50.resolveHighResArtworkUrl(targetPx = 544),
        )
    }

    @Test
    fun appleMusicUpgradesSizesForCardsAndHero() {
        val raw100 = "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/100x100bb.jpg"
        val template = "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/{w}x{h}bb.jpg"
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/600x600bb.jpg",
            raw100.resolveHighResArtworkUrl(targetPx = 544),
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/1000x1000bb.jpg",
            raw100.resolveHighResArtworkUrl(targetPx = 1080),
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/600x600bb.jpg",
            template.resolveHighResArtworkUrl(targetPx = 544),
        )
    }

    @Test
    fun ytimgUpgradesLowQualitySafelyAndPreservesUnrelatedUrls() {
        val defaultThumb = "https://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg"
        val mqWithSqp = "https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg?sqp=-oaymwEW"
        val hqSigned = "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg?sqp=-oaymwEW"
        val unrelated = "https://example.com/150x150/cover.jpg"

        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg",
            defaultThumb.resolveHighResArtworkUrl(targetPx = 544),
        )
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg",
            mqWithSqp.resolveHighResArtworkUrl(targetPx = 544),
        )
        assertEquals(hqSigned, hqSigned.resolveHighResArtworkUrl(targetPx = 544))
        assertEquals(unrelated, unrelated.resolveHighResArtworkUrl(targetPx = 544))
    }
}
