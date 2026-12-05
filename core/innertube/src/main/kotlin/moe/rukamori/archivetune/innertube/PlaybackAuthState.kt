/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.innertube

import moe.rukamori.archivetune.innertube.models.YouTubeClient
import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie
import moe.rukamori.archivetune.innertube.utils.sha1
import java.util.Locale

data class PlaybackAuthState(
    val cookie: String? = null,
    val destinationCookies: Map<String, String> = emptyMap(),
    val visitorData: String? = null,
    val dataSyncId: String? = null,
    val poToken: String? = null,
    val poTokenGvs: String? = null,
    val poTokenPlayer: String? = null,
    val webClientPoTokenEnabled: Boolean = false,
) {
    val hasLoginCookie: Boolean
        get() =
            if (destinationCookies.isNotEmpty()) {
                hasLoginCookieForDestination(YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
            } else {
                hasYouTubeLoginCookie(cookie)
            }

    val hasPlaybackLoginContext: Boolean
        get() = hasLoginCookie && !dataSyncId.isNullOrBlank()

    val delegatedSessionId: String?
        get() = dataSyncId
            ?.takeIf { it.contains("||") }
            ?.substringBefore("||")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    val sessionId: String?
        get() = if (hasPlaybackLoginContext) dataSyncId else visitorData

    val fingerprint: String
        get() =
            sha1(
                listOf(
                    cookie.orEmpty(),
                    destinationCookies.entries
                        .sortedBy { it.key }
                        .joinToString(separator = "\u0001") { (origin, header) -> "$origin=$header" },
                    visitorData.orEmpty(),
                    dataSyncId.orEmpty(),
                    poToken.orEmpty(),
                    poTokenGvs.orEmpty(),
                    poTokenPlayer.orEmpty(),
                    webClientPoTokenEnabled.toString(),
                ).joinToString(separator = "\u0000"),
            )

    /**
     * Resolves the `Cookie` header strictly for [destinationUrl]'s exact HTTPS origin.
     * When [destinationCookies] is populated, cookies are never copied or inferred from sibling
     * hosts. When [destinationCookies] is empty (e.g. manual token entry or legacy single-string
     * session), [cookie] is returned only for approved legacy InnerTube API origins.
     */
    fun cookieForDestination(destinationUrl: String): String? {
        val origin = YouTubeDestinationCookies.normalizeDestinationOrigin(destinationUrl) ?: return null
        if (destinationCookies.isNotEmpty()) {
            return destinationCookies[origin]
        }
        return if (origin in YouTubeDestinationCookies.AUTHENTICATED_DESTINATIONS) {
            cookie.normalizeAuthValue()
        } else {
            null
        }
    }

    fun hasLoginCookieForDestination(destinationUrl: String): Boolean =
        hasYouTubeLoginCookie(cookieForDestination(destinationUrl))

    fun normalized(): PlaybackAuthState {
        val normalizedCookie = cookie.normalizeAuthValue()
        val normalizedDestinations = YouTubeDestinationCookies.normalizeDestinationMap(destinationCookies)
        val effectiveDestinations =
            when {
                normalizedCookie == null -> emptyMap()
                normalizedDestinations.isEmpty() -> emptyMap()
                else -> {
                    val musicHeader = normalizedDestinations[YouTubeClient.ORIGIN_YOUTUBE_MUSIC]
                    if (musicHeader != null && musicHeader != normalizedCookie) {
                        // A manual cookie override (e.g. YouTube.cookie = ... or TokenEditorDialog)
                        // invalidates the previous destination map.
                        emptyMap()
                    } else {
                        normalizedDestinations
                    }
                }
            }

        return copy(
            cookie = normalizedCookie,
            destinationCookies = effectiveDestinations,
            visitorData = visitorData.normalizeAuthValue(),
            dataSyncId = dataSyncId.normalizeDataSyncId(),
            poToken = poToken.normalizeAuthValue(),
            poTokenGvs = poTokenGvs.normalizeAuthValue(),
            poTokenPlayer = poTokenPlayer.normalizeAuthValue(),
        )
    }

    fun resolvePlayerPoToken(
        client: YouTubeClient,
        explicitPoToken: String? = null,
    ): String? {
        val explicit = explicitPoToken.normalizeAuthValue()
        if (explicit != null) return explicit
        if (!webClientPoTokenEnabled) return null
        if (!needsServiceIntegrity(client)) return null
        return poTokenPlayer ?: poToken
    }

    fun resolveGvsPoToken(client: YouTubeClient? = null): String? {
        if (client != null && !needsServiceIntegrity(client)) return null
        if (!webClientPoTokenEnabled) return null
        return poTokenGvs ?: poToken
    }

    companion object {
        val EMPTY = PlaybackAuthState()

        internal fun needsServiceIntegrity(client: YouTubeClient): Boolean {
            val name = client.clientName.uppercase(Locale.US)
            return name == "WEB" ||
                name == "WEB_REMIX" ||
                name == "WEB_CREATOR" ||
                name == "MWEB" ||
                name == "WEB_EMBEDDED_PLAYER" ||
                name == "TVHTML5" ||
                name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER" ||
                name == "TVHTML5_SIMPLY"
        }
    }
}

private fun String?.normalizeAuthValue(): String? {
    val trimmed = this?.trim()
    return trimmed?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

private fun String?.normalizeDataSyncId(): String? {
    val normalized = this.normalizeAuthValue()?.decodePercentEscapes()?.trim() ?: return null
    if (normalized.isBlank() || normalized == "||") return null
    return if (normalized.endsWith("||")) {
        normalized.substringBefore("||").trim().takeIf(String::isNotBlank)
    } else {
        normalized
    }
}

private fun String.decodePercentEscapes(): String {
    if (!contains('%')) return this

    val builder = StringBuilder(length)
    var index = 0
    while (index < length) {
        val char = this[index]
        if (char == '%' && index + 2 < length) {
            val high = Character.digit(this[index + 1], 16)
            val low = Character.digit(this[index + 2], 16)
            if (high >= 0 && low >= 0) {
                builder.append(((high shl 4) + low).toChar())
                index += 3
                continue
            }
        }
        builder.append(char)
        index += 1
    }
    return builder.toString()
}
