/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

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
    fun merge_duplicateCookieNamesAcrossHosts_preservesHigherPrecedenceOriginWithoutDuplicates() {
        val merged =
            YouTubeCookieMerger.merge(
                cookiesByOrigin =
                    mapOf(
                        "https://music.youtube.com" to "SAPISID=music-sapisid; PREF=tz=UTC&hl=en; YSC=music-ysc",
                        "https://www.youtube.com" to "SAPISID=www-sapisid; YSC=www-ysc; WWW_ONLY=1",
                        "https://youtube.com" to "SAPISID=apex-sapisid; APEX_ONLY=2",
                    ),
                currentUrl = "https://music.youtube.com/explore",
            )

        assertTrue(merged.hasRequiredLoginCookie)
        val header = merged.cookieHeader
        assertNotNull(header)

        // Scoped cookies preserve per-origin attribution before serialization.
        assertTrue(merged.scopedCookies.any { it.origin == "https://music.youtube.com" && it.name == "YSC" && it.value == "music-ysc" })
        assertTrue(merged.scopedCookies.any { it.origin == "https://www.youtube.com" && it.name == "YSC" && it.value == "www-ysc" })

        // Serialized header keeps music.youtube.com value rather than letting www.youtube.com or youtube.com overwrite it.
        val parsed = parseCookieString(header!!)
        assertEquals("music-sapisid", parsed["SAPISID"])
        assertEquals("music-ysc", parsed["YSC"])
        assertEquals("1", parsed["WWW_ONLY"])
        assertEquals("2", parsed["APEX_ONLY"])

        // No duplicate cookie names emitted in the single Cookie header.
        val emittedNames = header.split(";").map { it.trim().substringBefore("=") }
        assertEquals(emittedNames.distinct().size, emittedNames.size)
    }

    @Test
    fun merge_missingRequiredLoginCookies_isRejected() {
        val merged =
            YouTubeCookieMerger.merge(
                cookiesByOrigin =
                    mapOf(
                        "https://music.youtube.com" to "VISITOR_INFO1_LIVE=anon; PREF=f6=400; SAPISID=",
                        "https://www.youtube.com" to "YSC=only-tracking",
                    ),
                currentUrl = "https://music.youtube.com/",
            )

        assertNotNull(merged.cookieHeader)
        assertFalse(merged.hasRequiredLoginCookie)
        assertFalse(hasYouTubeLoginCookie(merged.cookieHeader))
    }

    @Test
    fun merge_acceptsAnyLegitimateYouTubeLoginCookie() {
        val requiredVariants =
            listOf(
                "SAPISID=placeholder-val; PREF=1",
                "__Secure-3PAPISID=placeholder-val",
                "__Secure-1PAPISID=placeholder-val",
                "APISID=placeholder-val",
            )

        for (rawCookie in requiredVariants) {
            val merged =
                YouTubeCookieMerger.merge(
                    cookiesByOrigin = mapOf("https://music.youtube.com" to rawCookie),
                    currentUrl = "https://music.youtube.com/",
                )
            assertTrue("Expected valid login cookie for variant", merged.hasRequiredLoginCookie)
            assertTrue(hasYouTubeLoginCookie(merged.cookieHeader))
        }
    }

    @Test
    fun candidateOrigins_ignoresUnapprovedAndSignInBounceUrls() {
        val originsWithAttack = YouTubeCookieMerger.candidateOrigins("https://youtube.com.evil.example/")
        assertFalse(originsWithAttack.any { it.contains("evil.example") })

        val originsWithBounce = YouTubeCookieMerger.candidateOrigins("https://accounts.youtube.com/accounts/SetSID")
        assertFalse(originsWithBounce.contains("https://accounts.youtube.com"))

        val originsWithTv = YouTubeCookieMerger.candidateOrigins("https://tv.youtube.com/watch")
        assertTrue(originsWithTv.contains("https://tv.youtube.com"))
        assertEquals("https://music.youtube.com", originsWithTv.first())
    }

    @Test
    fun merge_emptyOrMalformedInputs_returnsNullHeader() {
        val merged =
            YouTubeCookieMerger.merge(
                cookiesByOrigin =
                    mapOf(
                        "https://music.youtube.com" to "   ; invalid_entry ; =missing_name",
                    ),
            )
        assertNull(merged.cookieHeader)
        assertFalse(merged.hasRequiredLoginCookie)
    }
}
