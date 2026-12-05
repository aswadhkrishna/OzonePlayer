/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import moe.rukamori.archivetune.innertube.PlaybackAuthState
import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie
import moe.rukamori.archivetune.innertube.utils.parseCookieString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeCookieMergerTest {
    @Test
    fun collectForDestinations_musicCookieNotCopiedToWwwUnlessReportedForWww() {
        val cookieManagerMap =
            mapOf(
                "https://music.youtube.com" to "SAPISID=music-only-sapisid; MUSIC_HOST_ONLY=1",
                "https://www.youtube.com" to null,
                "https://s.youtube.com" to null,
            )

        val bundle =
            YouTubeCookieMerger.collectForDestinations(
                cookieProvider = { origin -> cookieManagerMap[origin] },
            )

        assertEquals("SAPISID=music-only-sapisid; MUSIC_HOST_ONLY=1", bundle.cookieHeaderFor("https://music.youtube.com/youtubei/v1/browse"))
        assertNull(bundle.cookieHeaderFor("https://www.youtube.com/youtubei/v1/account/accounts_list"))
        assertNull(bundle.cookieHeaderFor("https://s.youtube.com/api/stats/playback"))
        assertTrue(bundle.hasRequiredLoginCookieFor("https://music.youtube.com"))
        assertFalse(bundle.hasRequiredLoginCookieFor("https://www.youtube.com"))
    }

    @Test
    fun collectForDestinations_hostOnlyTvCookieNeverSentToMusicYouTube() {
        val cookieManagerMap =
            mapOf(
                "https://music.youtube.com" to "SAPISID=music-sapisid",
                "https://www.youtube.com" to "SAPISID=www-sapisid",
                "https://tv.youtube.com" to "TV_HOST_COOKIE=tv-secret; SAPISID=tv-sapisid",
            )

        val bundle =
            YouTubeCookieMerger.collectForDestinations(
                cookieProvider = { origin -> cookieManagerMap[origin] },
            )

        val musicHeader = bundle.cookieHeaderFor("https://music.youtube.com")
        assertNotNull(musicHeader)
        assertFalse(musicHeader!!.contains("TV_HOST_COOKIE"))
        assertFalse(musicHeader.contains("tv-secret"))
        assertFalse(musicHeader.contains("tv-sapisid"))

        val authState =
            PlaybackAuthState(
                cookie = bundle.primaryMusicCookieHeader,
                destinationCookies = bundle.cookiesByOrigin,
            ).normalized()
        assertEquals("SAPISID=music-sapisid", authState.cookieForDestination("https://music.youtube.com/youtubei/v1/next"))
        assertEquals("SAPISID=www-sapisid", authState.cookieForDestination("https://www.youtube.com/youtubei/v1/account/accounts_list"))
        assertNull(authState.cookieForDestination("https://tv.youtube.com/"))
    }

    @Test
    fun collectForDestinations_parentDomainCookieAppearsInApplicableDestinations() {
        val cookieManagerMap =
            mapOf(
                "https://music.youtube.com" to "SAPISID=shared-parent-sapisid; MUSIC_ONLY=m1",
                "https://www.youtube.com" to "SAPISID=shared-parent-sapisid; WWW_ONLY=w1",
                "https://s.youtube.com" to "SAPISID=shared-parent-sapisid",
            )

        val bundle =
            YouTubeCookieMerger.collectForDestinations(
                cookieProvider = { origin -> cookieManagerMap[origin] },
            )

        val musicParsed = parseCookieString(bundle.cookieHeaderFor("https://music.youtube.com")!!)
        val wwwParsed = parseCookieString(bundle.cookieHeaderFor("https://www.youtube.com")!!)
        val statsParsed = parseCookieString(bundle.cookieHeaderFor("https://s.youtube.com")!!)

        assertEquals("shared-parent-sapisid", musicParsed["SAPISID"])
        assertEquals("m1", musicParsed["MUSIC_ONLY"])
        assertNull(musicParsed["WWW_ONLY"])

        assertEquals("shared-parent-sapisid", wwwParsed["SAPISID"])
        assertEquals("w1", wwwParsed["WWW_ONLY"])
        assertNull(wwwParsed["MUSIC_ONLY"])

        assertEquals("shared-parent-sapisid", statsParsed["SAPISID"])
    }

    @Test
    fun collectForDestinations_conflictingSameNameCookiesAcrossHostsAreNotMerged() {
        val cookieManagerMap =
            mapOf(
                "https://music.youtube.com" to "PREF=music-pref; SAPISID=music-sapisid",
                "https://www.youtube.com" to "PREF=www-pref; SAPISID=www-sapisid",
            )

        val bundle =
            YouTubeCookieMerger.collectForDestinations(
                cookieProvider = { origin -> cookieManagerMap[origin] },
            )

        assertEquals("music-pref", parseCookieString(bundle.cookieHeaderFor("https://music.youtube.com")!!)["PREF"])
        assertEquals("www-pref", parseCookieString(bundle.cookieHeaderFor("https://www.youtube.com")!!)["PREF"])
    }

    @Test
    fun headerForDestination_duplicateCookieNamesWithinOneDestinationHandledDeterministically() {
        val header =
            YouTubeCookieMerger.headerForDestination("https://music.youtube.com/explore") { _ ->
                "PREF=most-specific-path; SAPISID=placeholder-sapisid; PREF=less-specific-path"
            }

        assertNotNull(header)
        val emittedNames = header!!.split(";").map { it.trim().substringBefore("=") }
        assertEquals(emittedNames.distinct().size, emittedNames.size)
        assertEquals("most-specific-path", parseCookieString(header)["PREF"])
    }

    @Test
    fun collectForDestinations_missingRequiredLoginCookieForDestinationIsRejected() {
        val bundle =
            YouTubeCookieMerger.collectForDestinations(
                cookieProvider = { origin ->
                    when (origin) {
                        "https://music.youtube.com" -> "VISITOR_INFO1_LIVE=anon; SAPISID="
                        "https://www.youtube.com" -> "SAPISID=www-only-sapisid"
                        else -> null
                    }
                },
            )

        assertFalse(bundle.hasRequiredLoginCookieFor("https://music.youtube.com"))
        assertFalse(hasYouTubeLoginCookie(bundle.primaryMusicCookieHeader))
        assertTrue(bundle.hasRequiredLoginCookieFor("https://www.youtube.com"))
    }

    @Test
    fun headerForDestination_rejectsUnapprovedDeceptiveAndNonHttpsUrls() {
        val invalidUrls =
            listOf(
                null,
                "",
                "http://music.youtube.com/",
                "https://youtube.com.example.org/watch",
                "https://music.youtube.com.attacker.test/",
                "https://accounts.youtube.com/accounts/SetSID",
                "https://evil.com/",
                "javascript:alert(1)",
            )

        var invoked = false
        for (url in invalidUrls) {
            val header =
                YouTubeCookieMerger.headerForDestination(url) {
                    invoked = true
                    "SAPISID=should-never-be-read"
                }
            assertNull("Expected null cookie header for invalid destination: $url", header)
        }
        assertFalse("cookieProvider must not be queried for invalid destinations", invoked)
    }
}
