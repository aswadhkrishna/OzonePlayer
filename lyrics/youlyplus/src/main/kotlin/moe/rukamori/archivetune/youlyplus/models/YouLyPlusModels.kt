/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.youlyplus.models

import kotlinx.serialization.Serializable

@Serializable
data class YouLyPlusMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val duration: Int? = null,
    val durationMs: Long? = null,
)

@Serializable
data class YouLyPlusTtmlResponse(
    val ttml: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val duration: Int? = null,
    val metadata: YouLyPlusMetadata? = null,
)

@Serializable
data class YouLyPlusLyricsResponse(
    val type: String? = null,
    val lyrics: List<YouLyPlusLine> = emptyList(),
    val title: String? = null,
    val artist: String? = null,
    val duration: Int? = null,
    val metadata: YouLyPlusMetadata? = null,
)

@Serializable
data class YouLyPlusLine(
    val time: Long? = null,
    val duration: Long? = null,
    val text: String? = null,
    val syllabus: List<YouLyPlusSyllable>? = null,
)

@Serializable
data class YouLyPlusSyllable(
    val time: Long? = null,
    val duration: Long? = null,
    val text: String? = null,
    val isBackground: Boolean = false,
)
