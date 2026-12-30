/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.utils

private const val PlayerArtworkHighResPx = 1080

enum class YTThumbQuality(
    val value: String,
) {
    MAXRES("maxresdefault"),
    HQ("hqdefault"),
    MQ("mqdefault"),
    DEFAULT("default"),
}

fun buildYTThumbnailUrl(
    videoId: String,
    quality: YTThumbQuality = YTThumbQuality.MAXRES,
): String = "https://i.ytimg.com/vi/$videoId/${quality.value}.jpg"

private val wHPathRegex = Regex("w\\d+-h\\d+")
private val wHParamRegex = Regex("=w(\\d+)-h(\\d+)")
private val sParamRegex = Regex("=s(\\d+)")
private val jioSaavnSizeRegex = Regex("(?<![0-9])(50x50|150x150|250x250)(?![0-9])")
private val appleArtworkSizeRegex = Regex("""(\{w\}x\{h\}|\d+x\d+)bb""", RegexOption.IGNORE_CASE)
private val ytimgLowQualityRegex = Regex("""(/vi(?:_webp)?/[^/]+/)(default|mqdefault)\.(jpg|webp)$""", RegexOption.IGNORE_CASE)

fun String.resize(
    width: Int? = null,
    height: Int? = null,
): String {
    if (width == null && height == null) return this

    val qIdx = indexOf('?')
    val path = if (qIdx >= 0) substring(0, qIdx) else this
    val query = if (qIdx >= 0) substring(qIdx) else ""

    val isGoogleCdn = path.contains("googleusercontent.com") || path.contains("ggpht.com")
    val isJioSaavn = path.contains("saavncdn.com") || path.contains("jiosaavn.com")
    val isAppleMusic = path.contains("mzstatic.com")
    val isYtimg = path.contains("i.ytimg.com") || path.contains("img.youtube.com")

    val w = width ?: height ?: 544
    val h = height ?: width ?: 544
    val maxDim = maxOf(w, h)

    if (isGoogleCdn) {
        if (wHPathRegex.containsMatchIn(path)) {
            return "${path.replace(wHPathRegex, "w$w-h$h")}$query"
        }

        val eqIdx = path.lastIndexOf('=')
        if (eqIdx >= 0) {
            val suffix = path.substring(eqIdx)
            if (wHParamRegex.containsMatchIn(suffix) || sParamRegex.containsMatchIn(suffix)) {
                return "${path.substring(0, eqIdx)}=w$w-h$h-l90-rj$query"
            }
            return this
        }

        return "$path=w$w-h$h-l90-rj$query"
    }

    if (isJioSaavn) {
        if (maxDim >= 250 && jioSaavnSizeRegex.containsMatchIn(path)) {
            return "${path.replace(jioSaavnSizeRegex, "500x500")}$query"
        }
        return this
    }

    if (isAppleMusic) {
        if (maxDim >= 250 && appleArtworkSizeRegex.containsMatchIn(path)) {
            val appleDim = if (maxDim >= 800) 1000 else 600
            return "${path.replace(appleArtworkSizeRegex, "${appleDim}x${appleDim}bb")}$query"
        }
        return this
    }

    if (isYtimg) {
        if (maxDim >= 480) {
            val match = ytimgLowQualityRegex.find(path)
            if (match != null) {
                val upgradedPath = ytimgLowQualityRegex.replace(path, "$1hq720.$3")
                val safeQuery = if (query.contains("sqp=", ignoreCase = true)) "" else query
                return "$upgradedPath$safeQuery"
            }
        }
        return this
    }

    return this
}

fun String.resolveHighResArtworkUrl(targetPx: Int = 544): String {
    val safeTarget = targetPx.coerceAtLeast(1)
    return resize(safeTarget, safeTarget)
}

fun String?.toHighResArtworkUrl(targetPx: Int = 544): String? =
    this?.takeIf { it.isNotBlank() }?.resolveHighResArtworkUrl(targetPx)

fun String.highRes(): String = resize(PlayerArtworkHighResPx, PlayerArtworkHighResPx)

fun getMusicVideoYTThumbnail(
    videoId: String?,
    ytmUrl: String?,
    isMusicVideo: Boolean,
    quality: YTThumbQuality = YTThumbQuality.HQ,
): String? = if (videoId != null && isMusicVideo) buildYTThumbnailUrl(videoId, quality) else ytmUrl
