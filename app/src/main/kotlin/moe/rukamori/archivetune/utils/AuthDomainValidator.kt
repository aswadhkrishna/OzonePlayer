/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import java.net.URI
import java.util.Locale

/**
 * Validates URLs for WebView navigation and JavaScript bridge injection.
 * Restricts navigation strictly to approved Google and YouTube authentication endpoints
 * over HTTPS, preventing malicious origins from accessing native JavaScript interfaces
 * or capturing session credentials.
 */
object AuthDomainValidator {

    private val APPROVED_AUTH_HOST_SUFFIXES = listOf(
        "google.com",
        "youtube.com",
        "recaptcha.net",
    )

    private val APPROVED_YOUTUBE_HOST_SUFFIXES = listOf(
        "youtube.com",
    )

    private val DNS_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")

    /**
     * Verifies that [url] is a valid HTTPS URL destined for an explicitly approved
     * Google or YouTube authentication/service host.
     * Rejects non-HTTPS schemes (http, javascript, file, content), null/blank URLs,
     * userinfo spoofing, invalid DNS labels, and unapproved or lookalike domains.
     */
    fun isApprovedAuthUrl(url: String?): Boolean {
        val host = extractValidatedHttpsHost(url) ?: return false
        return isHostApproved(host, APPROVED_AUTH_HOST_SUFFIXES)
    }

    /**
     * Verifies that [url] is an approved HTTPS YouTube domain (e.g. music.youtube.com, www.youtube.com)
     * suitable for YouTube credential extraction script injection.
     */
    fun isApprovedYouTubeUrl(url: String?): Boolean {
        val host = extractValidatedHttpsHost(url) ?: return false
        return isHostApproved(host, APPROVED_YOUTUBE_HOST_SUFFIXES)
    }

    /**
     * Returns true when [url] is a YouTube application destination page (e.g. music.youtube.com,
     * www.youtube.com, m.youtube.com, youtube.com) rather than an intermediate sign-in bounce host
     * such as accounts.youtube.com.
     */
    fun isYouTubeLoginDestinationUrl(url: String?): Boolean {
        val host = extractValidatedHttpsHost(url) ?: return false
        return isHostApproved(host, APPROVED_YOUTUBE_HOST_SUFFIXES) && host != "accounts.youtube.com"
    }

    /**
     * Extracts and normalizes an HTTPS origin (`https://host`) if [url] is an approved YouTube URL.
     */
    fun extractApprovedYouTubeOrigin(url: String?): String? {
        val host = extractValidatedHttpsHost(url) ?: return null
        if (!isHostApproved(host, APPROVED_YOUTUBE_HOST_SUFFIXES)) return null
        return "https://$host"
    }

    private fun extractValidatedHttpsHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        if (url.any { it.isWhitespace() }) return null
        val uri = try {
            URI.create(url)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme ?: return null
        if (!scheme.equals("https", ignoreCase = true)) {
            return null
        }
        // Reject userinfo (`user@host`) and non-standard authority forms to avoid parser differentials.
        if (uri.userInfo != null || uri.rawUserInfo != null) {
            return null
        }
        val rawHost = uri.host ?: return null
        val host = rawHost.lowercase(Locale.ROOT)
        if (!isValidAsciiHostname(host)) {
            return null
        }
        return host
    }

    private fun isValidAsciiHostname(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (host.startsWith('.') || host.endsWith('.')) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        return labels.all { label -> DNS_LABEL_REGEX.matches(label) }
    }

    private fun isHostApproved(host: String, approvedSuffixes: List<String>): Boolean {
        return approvedSuffixes.any { approved ->
            host == approved || host.endsWith(".$approved")
        }
    }

    /**
     * Parses the JSON-encoded string returned by WebView.evaluateJavascript.
     * Unwraps surrounding quotes and decodes escaped characters.
     */
    fun parseJsResult(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isBlank() || text == "null") return ""
        val unwrapped =
            if (text.length >= 2 && text.first() == '"' && text.last() == '"') {
                text.substring(1, text.length - 1)
            } else {
                text
            }
        return unwrapped
            .replace("\\\\", "\\")
            .replace("\\\"", "\"")
            .replace("\\n", "\n")
            .replace("\\u003C", "<")
            .replace("\\u003E", ">")
            .replace("\\u0026", "&")
            .trim()
    }
}
