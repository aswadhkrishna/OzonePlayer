/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthDomainValidatorTest {
    @Test
    fun approvesLegitimateHttpsGoogleYouTubeAndRecaptchaHosts() {
        val validAuthUrls =
            listOf(
                "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com",
                "https://myaccount.google.com/signinoptions",
                "https://accounts.youtube.com/accounts/SetSID",
                "https://music.youtube.com/",
                "https://www.youtube.com/account",
                "https://m.youtube.com/",
                "https://youtube.com/",
                "https://recaptcha.net/recaptcha/api2/anchor",
                "https://www.recaptcha.net/recaptcha/api.js",
            )

        for (url in validAuthUrls) {
            assertTrue("Expected approved auth URL: $url", AuthDomainValidator.isApprovedAuthUrl(url))
        }
    }

    @Test
    fun distinguishesYouTubeDestinationPagesFromSignInBounceHost() {
        assertTrue(AuthDomainValidator.isYouTubeLoginDestinationUrl("https://music.youtube.com/"))
        assertTrue(AuthDomainValidator.isYouTubeLoginDestinationUrl("https://www.youtube.com/"))
        assertTrue(AuthDomainValidator.isYouTubeLoginDestinationUrl("https://m.youtube.com/"))
        assertTrue(AuthDomainValidator.isYouTubeLoginDestinationUrl("https://youtube.com/"))

        assertFalse(AuthDomainValidator.isYouTubeLoginDestinationUrl("https://accounts.youtube.com/accounts/SetSID"))
        assertFalse(AuthDomainValidator.isYouTubeLoginDestinationUrl("https://accounts.google.com/ServiceLogin"))
        assertEquals("https://music.youtube.com", AuthDomainValidator.extractApprovedYouTubeOrigin("https://music.youtube.com/explore"))
        assertNull(AuthDomainValidator.extractApprovedYouTubeOrigin("https://accounts.google.com/ServiceLogin"))
    }

    @Test
    fun rejectsDeceptivePrefixSuffixAndLookalikeDomains() {
        val deceptiveUrls =
            listOf(
                "https://youtube.com.example.org/login",
                "https://google.com.attacker.test/auth",
                "https://accounts.google.com.evil.com/ServiceLogin",
                "https://evil-google.com/",
                "https://notyoutube.com/",
                "https://myrecaptcha.net/",
                "https://accounts.google.com@attacker.com/login",
                "https://user@accounts.google.com/ServiceLogin",
                "https://.google.com/ServiceLogin",
                "https://foo..google.com/ServiceLogin",
                "https://accounts.google.com./ServiceLogin",
                "https://evil.org/redirect?next=https://music.youtube.com",
            )

        for (url in deceptiveUrls) {
            assertFalse("Expected rejected auth URL: $url", AuthDomainValidator.isApprovedAuthUrl(url))
            assertFalse("Expected rejected YouTube URL: $url", AuthDomainValidator.isApprovedYouTubeUrl(url))
            assertFalse("Expected rejected destination URL: $url", AuthDomainValidator.isYouTubeLoginDestinationUrl(url))
        }
    }

    @Test
    fun rejectsNonHttpsSchemesAndMalformedUrls() {
        val nonHttpsUrls =
            listOf(
                null,
                "",
                "   ",
                "http://accounts.google.com/ServiceLogin",
                "http://music.youtube.com/",
                "http://recaptcha.net/",
                "javascript:alert(1)",
                "file:///data/data/com.ozone.player/cache",
                "content://settings/system",
                "intent://music.youtube.com/#Intent;scheme=https;end",
                "data:text/html,<script>alert(1)</script>",
                "https://accounts.google.com/with space",
            )

        for (url in nonHttpsUrls) {
            assertFalse("Expected rejected non-HTTPS URL: $url", AuthDomainValidator.isApprovedAuthUrl(url))
            assertFalse("Expected rejected non-HTTPS YouTube URL: $url", AuthDomainValidator.isApprovedYouTubeUrl(url))
        }
    }
}
