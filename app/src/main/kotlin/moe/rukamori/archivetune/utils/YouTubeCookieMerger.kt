/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie

/**
 * Represents a single cookie parsed from a specific HTTPS origin, retaining its origin scope
 * prior to header serialization.
 */
data class ScopedCookie(
    val origin: String,
    val name: String,
    val value: String,
)

/**
 * Result of collecting and merging YouTube cookies across approved YouTube origins.
 *
 * [scopedCookies] preserves the per-origin parsed cookies in deterministic precedence order.
 * [cookieHeader] is the serialized single `Cookie` header value expected by `InnerTube` and
 * `PlaybackAuthState`, or `null` if no valid cookies were found.
 */
data class MergedYouTubeCookies(
    val scopedCookies: List<ScopedCookie>,
    val cookieHeader: String?,
) {
    val hasRequiredLoginCookie: Boolean
        get() = hasYouTubeLoginCookie(cookieHeader)
}

/**
 * Collects and merges YouTube WebView cookies across approved YouTube origins without allowing
 * lower-precedence hosts to overwrite higher-precedence origin values.
 *
 * Downstream networking (`InnerTube` / `PlaybackAuthState`) accepts a single `Cookie` header string
 * for requests to `music.youtube.com` and `www.youtube.com`, and parses it into a single-value map
 * via `parseCookieString`. Because HTTP `Cookie` request headers carry no domain or path attributes,
 * emitting duplicate cookie names creates server-side and `parseCookieString` ambiguity.
 *
 * Merge strategy:
 * 1. Query origins in deterministic precedence order:
 *    `https://music.youtube.com` > `https://www.youtube.com` > `https://m.youtube.com` >
 *    `https://youtube.com` > any other approved YouTube destination origin for the current page.
 * 2. Parse each origin into [ScopedCookie] entries, preserving origin attribution.
 * 3. Build the single downstream `Cookie` header using first-origin-wins (`putIfAbsent`) semantics:
 *    identical `(name, value)` entries across origins are deduplicated, conflicting values keep the
 *    highest-precedence origin's value rather than letting later origins overwrite `music.youtube.com`,
 *    and unique cookies from secondary YouTube origins (such as `www.youtube.com`) are preserved.
 *
 * Note: Cookie values and `SAPISID` secrets must never be logged by callers.
 */
object YouTubeCookieMerger {

    val CANONICAL_YOUTUBE_ORIGINS: List<String> =
        listOf(
            "https://music.youtube.com",
            "https://www.youtube.com",
            "https://m.youtube.com",
            "https://youtube.com",
        )

    fun candidateOrigins(currentUrl: String? = null): List<String> {
        val origins = linkedSetOf<String>()
        origins.addAll(CANONICAL_YOUTUBE_ORIGINS)
        val currentOrigin =
            currentUrl
                ?.takeIf(AuthDomainValidator::isYouTubeLoginDestinationUrl)
                ?.let(AuthDomainValidator::extractApprovedYouTubeOrigin)
        if (currentOrigin != null) {
            origins.add(currentOrigin)
        }
        return origins.toList()
    }

    fun parseOriginCookies(
        origin: String,
        rawCookieHeader: String?,
    ): List<ScopedCookie> {
        if (rawCookieHeader.isNullOrBlank()) return emptyList()
        return rawCookieHeader
            .split(';')
            .asSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .mapNotNull { part ->
                val separatorIndex = part.indexOf('=')
                if (separatorIndex <= 0) return@mapNotNull null
                val name = part.substring(0, separatorIndex).trim()
                if (!isValidCookieName(name)) return@mapNotNull null
                val value = part.substring(separatorIndex + 1).trim()
                ScopedCookie(origin = origin, name = name, value = value)
            }.toList()
    }

    fun merge(
        cookiesByOrigin: Map<String, String?>,
        currentUrl: String? = null,
    ): MergedYouTubeCookies {
        val orderedOrigins = candidateOrigins(currentUrl)
        val scopedCookies = buildList {
            for (origin in orderedOrigins) {
                addAll(parseOriginCookies(origin, cookiesByOrigin[origin]))
            }
        }
        return serialize(scopedCookies)
    }

    fun serialize(scopedCookies: List<ScopedCookie>): MergedYouTubeCookies {
        if (scopedCookies.isEmpty()) {
            return MergedYouTubeCookies(scopedCookies = emptyList(), cookieHeader = null)
        }

        // First-origin-wins avoids lower-precedence domains (e.g. youtube.com or www.youtube.com)
        // overwriting music.youtube.com cookies and avoids duplicate cookie names in one header.
        val resolvedByName = linkedMapOf<String, String>()
        for (entry in scopedCookies) {
            resolvedByName.putIfAbsent(entry.name, entry.value)
        }

        val header =
            resolvedByName
                .takeIf { it.isNotEmpty() }
                ?.entries
                ?.joinToString(separator = "; ") { (name, value) -> "$name=$value" }

        return MergedYouTubeCookies(
            scopedCookies = scopedCookies,
            cookieHeader = header,
        )
    }

    private fun isValidCookieName(name: String): Boolean {
        if (name.isEmpty()) return false
        return name.none { ch -> ch.isWhitespace() || ch.isISOControl() || ch == ';' || ch == '=' }
    }
}
