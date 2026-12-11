/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import android.content.Context
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import moe.rukamori.archivetune.home.trending.TrendingRepository
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.pages.ChartsPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class TrendingCacheAndPipelineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkObject(YouTube)

        val cacheDir = tempFolder.newFolder("cache")
        val filesDir = tempFolder.newFolder("files")
        context = mockk(relaxed = true) {
            every { this@mockk.cacheDir } returns cacheDir
            every { this@mockk.filesDir } returns filesDir
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun heroPipelineAssemblesTwelveUniqueTracksAndIsolatesProfileCaches() = runBlocking {
        val chartSongs = (1..15).map { idx ->
            SongItem(
                id = "yt_$idx",
                title = if (idx % 2 == 0) "Malayalam Track $idx" else "English Track $idx",
                artists = listOf(Artist(name = if (idx % 2 == 0) "Sushin Shyam $idx" else "Pop Artist $idx", id = "a_$idx")),
                thumbnail = "https://example.com/$idx.jpg",
                duration = 200,
            )
        }
        coEvery { YouTube.getChartsPage(any(), any()) } returns Result.success(
            ChartsPage(
                sections = listOf(
                    ChartsPage.ChartSection(
                        title = "Trending",
                        items = chartSongs,
                        chartType = ChartsPage.ChartType.TRENDING,
                    ),
                ),
                continuation = null,
            ),
        )
        coEvery { YouTube.search(any(), any(), any()) } returns Result.success(
            moe.rukamori.archivetune.innertube.pages.SearchResult(items = emptyList(), continuation = null),
        )

        val repo = TrendingRepository(context)
        val prefsMalayalam = MusicTastePreferences(selectedLanguageCodes = listOf("ml"), primaryLanguageCode = "ml")
        val prefsEnglish = MusicTastePreferences(selectedLanguageCodes = listOf("en"), primaryLanguageCode = "en")

        val resultMl = repo.getPersonalizedForYou(
            regionCode = "IN",
            regionDisplayName = "India",
            tastePreferences = prefsMalayalam,
            listeningSignals = ListeningSignalsSnapshot.EMPTY,
            feedbackState = RecommendationFeedbackState.EMPTY,
            recentSongs = emptyList(),
            likedSongs = emptyList(),
            librarySongs = emptyList(),
            topArtists = emptyList(),
            searchQueries = emptyList(),
            similarSongs = emptyList(),
            blockedArtistIds = emptySet(),
            blockedArtistNames = emptySet(),
            hideExplicit = false,
            hideVideo = false,
            forceRefresh = true,
        )

        assertEquals(12, resultMl.heroTracks.size)
        assertEquals(12, resultMl.heroTracks.map { it.id }.toSet().size)

        val resultEn = repo.getPersonalizedForYou(
            regionCode = "IN",
            regionDisplayName = "India",
            tastePreferences = prefsEnglish,
            listeningSignals = ListeningSignalsSnapshot.EMPTY,
            feedbackState = RecommendationFeedbackState.EMPTY,
            recentSongs = emptyList(),
            likedSongs = emptyList(),
            librarySongs = emptyList(),
            topArtists = emptyList(),
            searchQueries = emptyList(),
            similarSongs = emptyList(),
            blockedArtistIds = emptySet(),
            blockedArtistNames = emptySet(),
            hideExplicit = false,
            hideVideo = false,
            forceRefresh = false,
        )

        assertNotEquals(resultMl.tasteFingerprint, resultEn.tasteFingerprint)
        // Profile caches must be isolated: Profile B's cached lookup returns Profile B's fingerprint, not Profile A's
        val cachedForEn = repo.getCachedHeroTrending("IN", resultEn.tasteFingerprint)
        val cachedForMl = repo.getCachedHeroTrending("IN", resultMl.tasteFingerprint)
        assertTrue(cachedForEn.isNotEmpty())
        assertTrue(cachedForMl.isNotEmpty())
        assertNotEquals(cachedForMl.first().id, cachedForEn.first().id)
    }
}
