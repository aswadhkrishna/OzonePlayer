/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lrclib.models

import kotlinx.serialization.Serializable
import moe.rukamori.archivetune.lyrics.LyricsQueryNormalizer
import kotlin.math.abs

@Serializable
data class Track(
    val id: Int,
    val trackName: String,
    val artistName: String,
    val duration: Double,
    val plainLyrics: String?,
    val syncedLyrics: String?,
)

private const val DEFAULT_DURATION_TOLERANCE_SEC = 6

internal fun List<Track>.bestMatchingFor(duration: Int): Track? =
    bestMatchingFor(duration = duration, trackName = null, artistName = null)

internal fun List<Track>.bestMatchingFor(
    duration: Int,
    trackName: String? = null,
    artistName: String? = null,
): Track? {
    if (isEmpty()) return null

    val qTitle = trackName?.trim().orEmpty()
    val qArtist = artistName?.trim().orEmpty()

    val valid =
        filter { track ->
            val candDuration = track.duration.toInt()
            if (qTitle.isNotBlank()) {
                LyricsQueryNormalizer.isStrictMatch(
                    queryTitle = qTitle,
                    queryArtist = qArtist,
                    queryDurationSec = duration,
                    candidateTitle = track.trackName,
                    candidateArtist = track.artistName,
                    candidateDurationSec = candDuration,
                    maxDurationDeltaSec = DEFAULT_DURATION_TOLERANCE_SEC,
                )
            } else {
                duration <= 0 || candDuration <= 0 || abs(candDuration - duration) <= DEFAULT_DURATION_TOLERANCE_SEC
            }
        }

    if (valid.isEmpty()) return null

    return valid.maxByOrNull { track ->
        val candDuration = track.duration.toInt()
        val syncBonus = if (!track.syncedLyrics.isNullOrBlank()) 10.0 else 0.0
        val metaScore =
            if (qTitle.isNotBlank()) {
                LyricsQueryNormalizer.matchScore(
                    queryTitle = qTitle,
                    queryArtist = qArtist,
                    queryDurationSec = duration,
                    candidateTitle = track.trackName,
                    candidateArtist = track.artistName,
                    candidateDurationSec = candDuration,
                )
            } else if (duration > 0 && candDuration > 0) {
                -abs(candDuration - duration).toDouble() * 0.05
            } else {
                0.0
            }
        syncBonus + metaScore
    }
}
