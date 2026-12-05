/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import moe.rukamori.archivetune.innertube.YouTubeDestinationCookies
import moe.rukamori.archivetune.innertube.models.YouTubeClient
import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie

/**
 * Destination-keyed YouTube cookie headers collected from `CookieManager`.
 *
 * Each entry maps a validated HTTPS YouTube origin (e.g. `https://music.youtube.com` or
 * `https://www.youtube.com`) exclusively to the cookies that `CookieManager.getCookie(origin)`
 * returned for that destination. Host-only cookies are never copied between sibling YouTube
 * origins or flattened into a single shared header.
 */
data class YouTubeDestinationCookieBundle(
    val cookiesByOrigin: Map<String, String>,
) {
    val primaryMusicCookieHeader: String?
        get() = cookiesByOrigin[YouTubeClient.ORIGIN_YOUTUBE_MUSIC]

    fun cookieHeaderFor(destinationUrl: String?): String? {
        val origin =
            destinationUrl
                ?.takeIf(AuthDomainValidator::isYouTubeLoginDestinationUrl)
                ?.let(YouTubeDestinationCookies::normalizeDestinationOrigin)
                ?: return null
        return cookiesByOrigin[origin]
    }

    fun hasRequiredLoginCookieFor(destinationUrl: String?): Boolean =
        hasYouTubeLoginCookie(cookieHeaderFor(destinationUrl))
}

/**
 * Builds destination-specific YouTube `Cookie` headers without flattening sibling hosts.
 *
 * Android's `CookieManager.getCookie(url)` returns the cookies applicable to `url` (including
 * matching parent-domain `.youtube.com` cookies and host-only cookies for that host), ordered
 * most-specific-path first, without exposing `Domain`, `Path`, or `Partitioned` attributes.
 * This helper therefore queries each authenticated API destination independently and stores
 * a separate header per destination origin.
 *
 * Note: Cookie values and `SAPISID` secrets must never be logged by callers.
 */
object YouTubeCookieMerger {
    fun collectForDestinations(
        cookieProvider: (origin: String) -> String?,
        destinations: List<String> = YouTubeDestinationCookies.AUTHENTICATED_DESTINATIONS,
    ): YouTubeDestinationCookieBundle {
        val collected = linkedMapOf<String, String>()
        for (destination in destinations) {
            if (!AuthDomainValidator.isYouTubeLoginDestinationUrl(destination)) continue
            val origin = YouTubeDestinationCookies.normalizeDestinationOrigin(destination) ?: continue
            if (collected.containsKey(origin)) continue

            val rawHeader = cookieProvider(origin)
            val sanitized = YouTubeDestinationCookies.sanitizeSingleDestinationHeader(rawHeader)
            if (sanitized != null) {
                collected[origin] = sanitized
            }
        }
        return YouTubeDestinationCookieBundle(cookiesByOrigin = collected)
    }

    fun headerForDestination(
        destinationUrl: String?,
        cookieProvider: (origin: String) -> String?,
    ): String? {
        if (!AuthDomainValidator.isYouTubeLoginDestinationUrl(destinationUrl)) return null
        val origin = YouTubeDestinationCookies.normalizeDestinationOrigin(destinationUrl) ?: return null
        return YouTubeDestinationCookies.sanitizeSingleDestinationHeader(cookieProvider(origin))
    }
}
