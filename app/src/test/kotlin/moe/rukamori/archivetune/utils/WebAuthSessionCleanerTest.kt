/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class WebAuthSessionCleanerTest {
    private class FakeWebStorage(
        initialOrigins: Set<String>,
    ) : WebStorageAdapter {
        val remainingOrigins = initialOrigins.toMutableSet()
        val deletedOrigins = mutableListOf<String>()

        override fun getOrigins(callback: (Set<String>) -> Unit) {
            callback(remainingOrigins.toSet())
        }

        override fun deleteOrigin(origin: String) {
            deletedOrigins.add(origin)
            remainingOrigins.remove(origin)
        }
    }

    private class FakeCookieStore(
        private val cookiesByUrl: MutableMap<String, String?>,
        private val leaveResidualOnUrls: Set<String> = emptySet(),
    ) : CookieStoreAdapter {
        val setCookieCalls = mutableListOf<Pair<String, String>>()
        var flushCount = 0
        var globalDeleteInvocationCount = 0

        override fun getCookie(url: String): String? = cookiesByUrl[url]

        override fun setCookie(
            url: String,
            value: String,
            callback: () -> Unit,
        ) {
            setCookieCalls.add(url to value)
            val cookieName = value.substringBefore("=")
            if (value.contains("Max-Age=0")) {
                val host = URI.create(url).host.orEmpty()
                cookiesByUrl.keys.toList().forEach { existingUrl ->
                    if (existingUrl in leaveResidualOnUrls) return@forEach
                    val existingHost = URI.create(existingUrl).host.orEmpty()
                    if (
                        existingHost == host ||
                        existingHost.endsWith(".$host") ||
                        value.contains("Domain=.$existingHost")
                    ) {
                        val updated =
                            cookiesByUrl[existingUrl]
                                ?.split(";")
                                ?.map(String::trim)
                                ?.filter { it.isNotBlank() && !it.startsWith("$cookieName=") }
                                ?.joinToString("; ")
                                ?.takeIf(String::isNotBlank)
                        cookiesByUrl[existingUrl] = updated
                    }
                }
            }
            callback()
        }

        override fun flush() {
            flushCount += 1
        }
    }

    @Test
    fun clearScopedSession_youtubeScope_preservesSpotifyAndUnrelatedCookiesWithoutGlobalDeletion() {
        val storage =
            FakeWebStorage(
                setOf(
                    "https://accounts.google.com",
                    "https://music.youtube.com",
                    "https://www.recaptcha.net",
                    "https://open.spotify.com",
                    "https://accounts.spotify.com",
                    "https://example.com",
                ),
            )
        val cookieStore =
            FakeCookieStore(
                mutableMapOf(
                    "https://music.youtube.com" to "SAPISID=yt-token; __Secure-3PAPISID=yt-secure",
                    "https://accounts.google.com" to "__Host-GAPS=google-gaps; SID=google-sid",
                    "https://open.spotify.com" to "sp_dc=spotify-session; sp_key=spotify-key",
                    "https://example.com" to "session=unrelated",
                ),
            )

        var result: WebAuthCleanupResult? = null
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.YOUTUBE,
            clearCookies = true,
        ) {
            result = it
        }

        assertEquals(WebAuthCleanupResult.Complete, result)
        assertEquals(0, cookieStore.globalDeleteInvocationCount)

        // Only YouTube/Google/reCAPTCHA WebStorage origins deleted.
        assertTrue(storage.deletedOrigins.contains("https://accounts.google.com"))
        assertTrue(storage.deletedOrigins.contains("https://music.youtube.com"))
        assertTrue(storage.deletedOrigins.contains("https://www.recaptcha.net"))
        assertEquals(
            setOf("https://open.spotify.com", "https://accounts.spotify.com", "https://example.com"),
            storage.remainingOrigins,
        )

        // Spotify & unrelated cookies remain intact.
        assertEquals("sp_dc=spotify-session; sp_key=spotify-key", cookieStore.getCookie("https://open.spotify.com"))
        assertEquals("session=unrelated", cookieStore.getCookie("https://example.com"))

        // Verify __Host- cookie expiration omitted Domain and included Secure + Path=/
        val hostGapsHeader = cookieStore.setCookieCalls.first { it.second.startsWith("__Host-GAPS=") }.second
        assertFalse(hostGapsHeader.contains("Domain=", ignoreCase = true))
        assertTrue(hostGapsHeader.contains("Path=/"))
        assertTrue(hostGapsHeader.contains("Secure"))
    }

    @Test
    fun clearScopedSession_spotifyScope_preservesYouTubeStorageAndCookiesWithoutGlobalDeletion() {
        val storage =
            FakeWebStorage(
                setOf(
                    "https://accounts.google.com",
                    "https://music.youtube.com",
                    "https://open.spotify.com",
                    "https://accounts.spotify.com",
                ),
            )
        val cookieStore =
            FakeCookieStore(
                mutableMapOf(
                    "https://music.youtube.com" to "SAPISID=yt-token",
                    "https://open.spotify.com" to "sp_dc=spotify-token",
                ),
            )

        var result: WebAuthCleanupResult? = null
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.SPOTIFY,
            clearCookies = true,
        ) {
            result = it
        }

        assertEquals(WebAuthCleanupResult.Complete, result)
        assertEquals(0, cookieStore.globalDeleteInvocationCount)
        assertEquals(setOf("https://accounts.google.com", "https://music.youtube.com"), storage.remainingOrigins)
        assertEquals("SAPISID=yt-token", cookieStore.getCookie("https://music.youtube.com"))
    }

    @Test
    fun clearScopedSession_residualYouTubeCookies_returnsIncompleteWithoutGlobalDeletion() {
        val storage = FakeWebStorage(setOf("https://accounts.google.com", "https://open.spotify.com"))
        val cookieStore =
            FakeCookieStore(
                cookiesByUrl =
                    mutableMapOf(
                        "https://accounts.google.com" to "PARTITIONED_TOKEN=stuck-yt",
                        "https://open.spotify.com" to "sp_dc=spotify-keep",
                    ),
                leaveResidualOnUrls = setOf("https://accounts.google.com"),
            )

        var result: WebAuthCleanupResult? = null
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.YOUTUBE,
            clearCookies = true,
        ) {
            result = it
        }

        assertEquals(
            WebAuthCleanupResult.IncompleteResidualCookies(
                scope = WebAuthScope.YOUTUBE,
                remainingOriginCount = 1,
            ),
            result,
        )
        assertEquals(0, cookieStore.globalDeleteInvocationCount)
        assertEquals("sp_dc=spotify-keep", cookieStore.getCookie("https://open.spotify.com"))
        assertFalse(result.toString().contains("stuck-yt"))
    }

    @Test
    fun clearScopedSession_residualSpotifyCookies_returnsIncompleteWithoutGlobalDeletion() {
        val storage = FakeWebStorage(setOf("https://open.spotify.com", "https://music.youtube.com"))
        val cookieStore =
            FakeCookieStore(
                cookiesByUrl =
                    mutableMapOf(
                        "https://open.spotify.com" to "sp_dc=stuck-spotify",
                        "https://music.youtube.com" to "SAPISID=yt-keep",
                    ),
                leaveResidualOnUrls = setOf("https://open.spotify.com"),
            )

        var result: WebAuthCleanupResult? = null
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.SPOTIFY,
            clearCookies = true,
        ) {
            result = it
        }

        assertEquals(
            WebAuthCleanupResult.IncompleteResidualCookies(
                scope = WebAuthScope.SPOTIFY,
                remainingOriginCount = 1,
            ),
            result,
        )
        assertEquals(0, cookieStore.globalDeleteInvocationCount)
        assertEquals("SAPISID=yt-keep", cookieStore.getCookie("https://music.youtube.com"))
        assertFalse(result.toString().contains("stuck-spotify"))
    }

    @Test
    fun clearScopedSession_clearCookiesFalse_doesNotDeleteCookies() {
        val storage = FakeWebStorage(setOf("https://music.youtube.com", "https://open.spotify.com"))
        val cookieStore =
            FakeCookieStore(
                mutableMapOf(
                    "https://music.youtube.com" to "SAPISID=yt-token",
                    "https://open.spotify.com" to "sp_dc=spotify-token",
                ),
            )

        var result: WebAuthCleanupResult? = null
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.YOUTUBE,
            clearCookies = false,
        ) {
            result = it
        }

        assertEquals(WebAuthCleanupResult.Complete, result)
        assertEquals(0, cookieStore.setCookieCalls.size)
        assertEquals(0, cookieStore.globalDeleteInvocationCount)
        assertEquals("SAPISID=yt-token", cookieStore.getCookie("https://music.youtube.com"))
        assertEquals(setOf("https://open.spotify.com"), storage.remainingOrigins)
    }

    @Test
    fun clearScopedSession_waitsForAsyncStorageAndCookieCallbacksBeforeCompleting() {
        var storageCallback: ((Set<String>) -> Unit)? = null
        var cookieCallback: (() -> Unit)? = null
        var result: WebAuthCleanupResult? = null

        val asyncStorage =
            object : WebStorageAdapter {
                override fun getOrigins(callback: (Set<String>) -> Unit) {
                    storageCallback = callback
                }

                override fun deleteOrigin(origin: String) = Unit
            }

        val asyncCookieStore =
            object : CookieStoreAdapter {
                private var cleared = false

                override fun getCookie(url: String): String? =
                    if (!cleared && url == "https://music.youtube.com") "SAPISID=abc" else null

                override fun setCookie(
                    url: String,
                    value: String,
                    callback: () -> Unit,
                ) {
                    val prev = cookieCallback
                    cookieCallback = {
                        cleared = true
                        prev?.invoke()
                        callback()
                    }
                }

                override fun flush() = Unit
            }

        WebAuthCleanupEngine.clearScopedSession(
            storage = asyncStorage,
            cookieStore = asyncCookieStore,
            scope = WebAuthScope.YOUTUBE,
            clearCookies = true,
        ) {
            result = it
        }

        assertEquals(null, result)
        storageCallback!!.invoke(setOf("https://music.youtube.com"))
        assertEquals(null, result)
        cookieCallback!!.invoke()
        assertEquals(WebAuthCleanupResult.Complete, result)
    }
}
