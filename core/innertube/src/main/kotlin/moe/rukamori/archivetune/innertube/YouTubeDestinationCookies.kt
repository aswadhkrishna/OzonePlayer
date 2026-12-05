/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.innertube

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.YouTubeClient
import java.net.URI
import java.util.Locale

/**
 * Helper for destination-scoped YouTube cookie headers.
 *
 * Each authenticated request destination (`music.youtube.com`, `www.youtube.com`, `s.youtube.com`)
 * retains only the cookie header exposed for that exact destination rather than flattening cookies
 * across sibling `*.youtube.com` hosts into a single shared header.
 */
object YouTubeDestinationCookies {
    val AUTHENTICATED_DESTINATIONS: List<String> =
        listOf(
            YouTubeClient.ORIGIN_YOUTUBE_MUSIC,
            YouTubeClient.ORIGIN_YOUTUBE,
            "https://s.youtube.com",
        )

    private val DNS_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Validates and normalizes [destinationUrl] to its HTTPS origin (`https://host`).
     * Returns `null` for non-HTTPS schemes, malformed/userinfo URLs, deceptive domains,
     * non-YouTube hosts, or the `accounts.youtube.com` sign-in bounce host.
     */
    fun normalizeDestinationOrigin(destinationUrl: String?): String? {
        if (destinationUrl.isNullOrBlank()) return null
        if (destinationUrl.any { it.isWhitespace() }) return null
        val uri =
            try {
                URI.create(destinationUrl)
            } catch (_: Exception) {
                return null
            }
        val scheme = uri.scheme ?: return null
        if (!scheme.equals("https", ignoreCase = true)) return null
        if (uri.userInfo != null || uri.rawUserInfo != null) return null

        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (!isValidAsciiHostname(host)) return null
        if (host != "youtube.com" && !host.endsWith(".youtube.com")) return null
        if (host == "accounts.youtube.com") return null

        return "https://$host"
    }

    /**
     * Sanitizes a single destination's `Cookie` header (e.g. from `CookieManager.getCookie(url)`).
     * Duplicate cookie names within that single destination keep the first occurrence (preserving
     * CookieManager's longest-path-first ordering) without emitting duplicate header keys.
     */
    fun sanitizeSingleDestinationHeader(rawCookieHeader: String?): String? {
        if (rawCookieHeader.isNullOrBlank()) return null

        val resolvedByName = linkedMapOf<String, String>()
        rawCookieHeader
            .split(';')
            .asSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .forEach { part ->
                val separatorIndex = part.indexOf('=')
                if (separatorIndex <= 0) return@forEach
                val name = part.substring(0, separatorIndex).trim()
                if (!isValidCookieName(name)) return@forEach
                val value = part.substring(separatorIndex + 1).trim()
                resolvedByName.putIfAbsent(name, value)
            }

        return resolvedByName
            .takeIf { it.isNotEmpty() }
            ?.entries
            ?.joinToString(separator = "; ") { (name, value) -> "$name=$value" }
    }

    fun normalizeDestinationMap(raw: Map<String, String>): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val normalized = linkedMapOf<String, String>()
        for ((key, value) in raw) {
            val origin = normalizeDestinationOrigin(key) ?: continue
            val sanitizedHeader = sanitizeSingleDestinationHeader(value) ?: continue
            normalized.putIfAbsent(origin, sanitizedHeader)
        }
        return normalized
    }

    fun encode(destinationCookies: Map<String, String>): String {
        val normalized = normalizeDestinationMap(destinationCookies)
        if (normalized.isEmpty()) return ""
        return json.encodeToString(normalized)
    }

    fun decode(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            normalizeDestinationMap(json.decodeFromString<Map<String, String>>(raw))
        }.getOrDefault(emptyMap())
    }

    private fun isValidCookieName(name: String): Boolean {
        if (name.isEmpty()) return false
        return name.none { ch -> ch.isWhitespace() || ch.isISOControl() || ch == ';' || ch == '=' }
    }

    private fun isValidAsciiHostname(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (host.startsWith('.') || host.endsWith('.')) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        return labels.all { label -> DNS_LABEL_REGEX.matches(label) }
    }
}
