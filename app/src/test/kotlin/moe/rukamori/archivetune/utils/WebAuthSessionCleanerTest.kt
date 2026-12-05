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
        private val leaveResidualOnUrl: String? = null,
    ) : CookieStoreAdapter {
        val setCookieCalls = mutableListOf<Pair<String, String>>()
        var flushCount = 0
        var removeSessionCookiesCount = 0
        var removeAllCookiesCount = 0

        override fun getCookie(url: String): String? = cookiesByUrl[url]

        override fun setCookie(
            url: String,
            value: String,
            callback: () -> Unit,
        ) {
            setCookieCalls.add(url to value)
            if (url != leaveResidualOnUrl) {
                val cookieName = value.substringBefore("=")
                if (value.contains("Max-Age=0")) {
                    // Remove matching cookie name from target URLs on the matching host/domain.
                    val host = java.net.URI.create(url).host.orEmpty()
                    cookiesByUrl.keys.toList().forEach { existingUrl ->
                        if (existingUrl == leaveResidualOnUrl) return@forEach
                        val existingHost = java.net.URI.create(existingUrl).host.orEmpty()
                        if (existingHost == host || existingHost.endsWith(".$host") || value.contains("Domain=.$existingHost")) {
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
            }
            callback()
        }

        override fun flush() {
            flushCount += 1
        }

        override fun removeSessionCookies(callback: () -> Unit) {
            removeSessionCookiesCount += 1
            cookiesByUrl.clear()
            callback()
        }

        override fun removeAllCookies(callback: () -> Unit) {
            removeAllCookiesCount += 1
            cookiesByUrl.clear()
            callback()
        }
    }

    @Test
    fun clearScopedSession_youtubeScope_preservesUnrelatedWebStorageAndCookies() {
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

        var completed = false
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.YOUTUBE,
            clearCookies = true,
        ) {
            completed = true
        }

        assertTrue(completed)
        // Only YouTube/Google/reCAPTCHA WebStorage origins deleted.
        assertTrue(storage.deletedOrigins.contains("https://accounts.google.com"))
        assertTrue(storage.deletedOrigins.contains("https://music.youtube.com"))
        assertTrue(storage.deletedOrigins.contains("https://www.recaptcha.net"))
        assertEquals(
            setOf("https://open.spotify.com", "https://accounts.spotify.com", "https://example.com"),
            storage.remainingOrigins,
        )

        // Targeted cookie cleanup cleared YouTube/Google without global CookieManager wipe.
        assertEquals(0, cookieStore.removeSessionCookiesCount)
        assertEquals(0, cookieStore.removeAllCookiesCount)
        assertEquals("sp_dc=spotify-session; sp_key=spotify-key", cookieStore.getCookie("https://open.spotify.com"))
        assertEquals("session=unrelated", cookieStore.getCookie("https://example.com"))

        // Verify __Host- cookie expiration omitted Domain and included Secure + Path=/
        val hostGapsHeader = cookieStore.setCookieCalls.first { it.second.startsWith("__Host-GAPS=") }.second
        assertFalse(hostGapsHeader.contains("Domain=", ignoreCase = true))
        assertTrue(hostGapsHeader.contains("Path=/"))
        assertTrue(hostGapsHeader.contains("Secure"))
    }

    @Test
    fun clearScopedSession_spotifyScope_preservesYouTubeStorageAndCookies() {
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

        var completed = false
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.SPOTIFY,
            clearCookies = true,
        ) {
            completed = true
        }

        assertTrue(completed)
        assertEquals(setOf("https://accounts.google.com", "https://music.youtube.com"), storage.remainingOrigins)
        assertEquals(0, cookieStore.removeAllCookiesCount)
        assertEquals("SAPISID=yt-token", cookieStore.getCookie("https://music.youtube.com"))
    }

    @Test
    fun clearScopedSession_residualScopedCookie_triggersDocumentedGlobalFallback() {
        val storage = FakeWebStorage(setOf("https://accounts.google.com"))
        val cookieStore =
            FakeCookieStore(
                cookiesByUrl =
                    mutableMapOf(
                        "https://accounts.google.com" to "PARTITIONED_TOKEN=stuck",
                    ),
                leaveResidualOnUrl = "https://accounts.google.com",
            )

        var completed = false
        WebAuthCleanupEngine.clearScopedSession(
            storage = storage,
            cookieStore = cookieStore,
            scope = WebAuthScope.YOUTUBE,
            clearCookies = true,
        ) {
            completed = true
        }

        assertTrue(completed)
        assertEquals(1, cookieStore.removeSessionCookiesCount)
        assertEquals(1, cookieStore.removeAllCookiesCount)
    }

    @Test
    fun clearScopedSession_waitsForAsyncStorageAndCookieCallbacksBeforeCompleting() {
        var storageCallback: ((Set<String>) -> Unit)? = null
        var cookieCallback: (() -> Unit)? = null
        var completed = false

        val asyncStorage =
            object : WebStorageAdapter {
                override fun getOrigins(callback: (Set<String>) -> Unit) {
                    storageCallback = callback
                }

                override fun deleteOrigin(origin: String) = Unit
            }

        val asyncCookieStore =
            object : CookieStoreAdapter {
                override fun getCookie(url: String): String? =
                    if (url == "https://music.youtube.com") "SAPISID=abc" else null

                override fun setCookie(
                    url: String,
                    value: String,
                    callback: () -> Unit,
                ) {
                    // Only capture first or chain callbacks
                    val prev = cookieCallback
                    cookieCallback = {
                        prev?.invoke()
                        callback()
                    }
                }

                override fun flush() = Unit

                override fun removeSessionCookies(callback: () -> Unit) = callback()

                override fun removeAllCookies(callback: () -> Unit) = callback()
            }

        WebAuthCleanupEngine.clearScopedSession(
            storage = asyncStorage,
            cookieStore = asyncCookieStore,
            scope = WebAuthScope.YOUTUBE,
            clearCookies = true,
        ) {
            completed = true
        }

        assertFalse(completed)
        storageCallback!!.invoke(setOf("https://music.youtube.com"))
        assertFalse(completed)
        cookieCallback!!.invoke()
        assertTrue(completed)
    }
}
