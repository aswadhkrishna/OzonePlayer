/*
 * Ozone Player (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

import java.net.URI
import java.util.Locale

internal data class RawAlbumArtCandidate(
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
)

/**
 * Pure Kotlin strict aesthetic filter for the Onboarding cinematic album wall.
 * Accepts ONLY official square album art hosts (e.g., lh3.googleusercontent.com),
 * rejects 16:9 ytimg video thumbnails and clickbait/Bhojpuri spam keywords, and
 * normalizes Google artwork URLs to `=w240-h240-l90-rj`.
 */
internal object WallArtworkFilter {
    const val DEFAULT_TARGET_SIZE_PX = 240
    private const val SIZE_SUFFIX_REGEX_PATTERN = """=(?:w\d+-h\d+|s\d+)[^/?#]*$"""
    private val sizeSuffixRegex = Regex(SIZE_SUFFIX_REGEX_PATTERN)

    private val allowedHostSuffixes = listOf(
        "googleusercontent.com",
        "music.youtube.com",
    )

    private val rejectedHostSuffixes = listOf(
        "ytimg.com",
    )

    val blockedKeywords: List<String> = listOf(
        "bhojpuri",
        "khesari",
        "pawan singh",
        "viral",
        "dj remix",
        "full video",
        "official video",
        "whatsapp status",
        "ringtone",
        "mashup",
        "nonstop",
        "2025",
        "2026",
        "2027",
        "arkestra",
        "bolbam",
        "bhakti",
    )

    fun isAllowedHost(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        if (rejectedHostSuffixes.any { suffix -> matchesHostSuffix(host, suffix) }) return false
        return allowedHostSuffixes.any { suffix -> matchesHostSuffix(host, suffix) }
    }

    fun isBlockedByKeyword(title: String, artist: String): Boolean {
        val combined = "$title $artist".lowercase(Locale.US)
        return blockedKeywords.any { token -> combined.contains(token) }
    }

    fun normalizeSquareArtworkUrl(
        url: String,
        sizePx: Int = DEFAULT_TARGET_SIZE_PX,
    ): String {
        val trimmed = url.trim()
        val safeSize = sizePx.coerceIn(64, 1080)
        val targetSuffix = "=w${safeSize}-h${safeSize}-l90-rj"
        return when {
            sizeSuffixRegex.containsMatchIn(trimmed) ->
                sizeSuffixRegex.replace(trimmed, targetSuffix)
            trimmed.contains("googleusercontent.com", ignoreCase = true) && !trimmed.contains("=") ->
                "$trimmed$targetSuffix"
            else -> trimmed
        }
    }

    fun filterAndNormalize(
        candidates: List<RawAlbumArtCandidate>,
        targetCount: Int = 45,
        sizePx: Int = DEFAULT_TARGET_SIZE_PX,
    ): List<String> {
        val safeLimit = targetCount.coerceAtLeast(0)
        if (safeLimit == 0) return emptyList()

        val seen = LinkedHashSet<String>()
        for (candidate in candidates) {
            if (seen.size >= safeLimit) break
            val url = candidate.thumbnailUrl?.trim().orEmpty()
            if (!isAllowedHost(url)) continue
            if (isBlockedByKeyword(candidate.title, candidate.artist)) continue
            seen.add(normalizeSquareArtworkUrl(url, sizePx))
        }
        return seen.toList()
    }

    private fun matchesHostSuffix(host: String, suffix: String): Boolean =
        host == suffix || host.endsWith(".$suffix")
}
