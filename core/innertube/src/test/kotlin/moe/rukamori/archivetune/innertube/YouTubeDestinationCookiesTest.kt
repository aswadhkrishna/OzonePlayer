/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.innertube

import moe.rukamori.archivetune.innertube.models.YouTubeClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeDestinationCookiesTest {
    @Test
    fun cookieForDestination_returnsOnlyExactOriginCookiesWithoutSiblingFallback() {
        val authState =
            PlaybackAuthState(
                cookie = "SAPISID=music-token; MUSIC_TAG=1",
                destinationCookies =
                    mapOf(
                        "https://music.youtube.com" to "SAPISID=music-token; MUSIC_TAG=1",
                        "https://www.youtube.com" to "SAPISID=www-token; WWW_TAG=1",
                    ),
            ).normalized()

        assertEquals(
            "SAPISID=music-token; MUSIC_TAG=1",
            authState.cookieForDestination("https://music.youtube.com/youtubei/v1/account/account_menu"),
        )
        assertEquals(
            "SAPISID=www-token; WWW_TAG=1",
            authState.cookieForDestination("https://www.youtube.com/youtubei/v1/account/accounts_list"),
        )
        assertNull(authState.cookieForDestination("https://s.youtube.com/api/stats/playback"))
        assertNull(authState.cookieForDestination("https://tv.youtube.com/"))
        assertNull(authState.cookieForDestination("https://youtube.com.attacker.test/"))
        assertNull(authState.cookieForDestination("http://music.youtube.com/"))
    }

    @Test
    fun normalized_manualCookieOverrideClearsStaleDestinationMap() {
        val initial =
            PlaybackAuthState(
                cookie = "SAPISID=old-music",
                destinationCookies =
                    mapOf(
                        "https://music.youtube.com" to "SAPISID=old-music",
                        "https://www.youtube.com" to "SAPISID=old-www",
                    ),
            ).normalized()

        assertEquals(2, initial.destinationCookies.size)

        val overridden = initial.copy(cookie = "SAPISID=pasted-new").normalized()
        assertTrue(overridden.destinationCookies.isEmpty())
        assertEquals("SAPISID=pasted-new", overridden.cookieForDestination(YouTubeClient.ORIGIN_YOUTUBE_MUSIC))

        val cleared = initial.copy(cookie = null).normalized()
        assertTrue(cleared.destinationCookies.isEmpty())
        assertNull(cleared.cookieForDestination(YouTubeClient.ORIGIN_YOUTUBE_MUSIC))
        assertFalse(cleared.hasLoginCookie)
    }

    @Test
    fun encodeAndDecode_roundTripsValidDestinationsAndDropsDeceptiveHosts() {
        val encoded =
            YouTubeDestinationCookies.encode(
                mapOf(
                    "https://music.youtube.com" to "SAPISID=m-val",
                    "https://www.youtube.com" to "SAPISID=w-val",
                    "https://youtube.com.evil.org" to "SAPISID=bad-val",
                    "http://music.youtube.com" to "SAPISID=http-val",
                ),
            )
        val decoded = YouTubeDestinationCookies.decode(encoded)

        assertEquals(2, decoded.size)
        assertEquals("SAPISID=m-val", decoded["https://music.youtube.com"])
        assertEquals("SAPISID=w-val", decoded["https://www.youtube.com"])
        assertNull(decoded["https://youtube.com.evil.org"])
    }
}
