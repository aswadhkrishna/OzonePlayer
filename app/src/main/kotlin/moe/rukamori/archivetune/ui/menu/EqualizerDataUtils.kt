/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.menu

import moe.rukamori.archivetune.playback.EqProfile
import moe.rukamori.archivetune.playback.EqProfilesPayload
import moe.rukamori.archivetune.playback.EqualizerJson
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor
import kotlin.math.round

internal fun decodeBandLevelsMb(raw: String?): List<Int> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching { EqualizerJson.json.decodeFromString<List<Int>>(raw) }.getOrNull() ?: emptyList()
}

internal fun encodeBandLevelsMb(levelsMb: List<Int>): String =
    runCatching {
        EqualizerJson.json.encodeToString(levelsMb)
    }.getOrNull().orEmpty()

internal fun migrateLegacyEqProfile(profile: EqProfile): EqProfile {
    if (profile.bandLevelsMb.size == GraphicEqAudioProcessor.BAND_COUNT &&
        profile.bandCenterFreqHz.size == GraphicEqAudioProcessor.BAND_COUNT
    ) {
        return profile
    }
    val migratedBands = GraphicEqAudioProcessor.resampleBandsTo15Mb(
        levelsMb = profile.bandLevelsMb,
        sourceFreqsHz = profile.bandCenterFreqHz,
    )
    return profile.copy(
        bandCenterFreqHz = GraphicEqAudioProcessor.BAND_FREQUENCIES_HZ.toList(),
        bandLevelsMb = migratedBands,
    )
}

internal fun normalizeEqProfilesPayload(payload: EqProfilesPayload): EqProfilesPayload =
    payload.copy(profiles = payload.profiles.map(::migrateLegacyEqProfile))

internal fun decodeProfilesPayload(raw: String?): EqProfilesPayload {
    if (raw.isNullOrBlank()) return EqProfilesPayload()
    val decoded = runCatching { EqualizerJson.json.decodeFromString<EqProfilesPayload>(raw) }.getOrNull() ?: return EqProfilesPayload()
    return normalizeEqProfilesPayload(decoded)
}

internal fun encodeProfilesPayload(payload: EqProfilesPayload): String =
    runCatching {
        EqualizerJson.json.encodeToString(payload)
    }.getOrNull().orEmpty()

internal fun resampleLevelsByIndex(
    levelsMb: List<Int>,
    targetCount: Int,
): List<Int> {
    if (targetCount <= 0) return emptyList()
    if (levelsMb.isEmpty()) return List(targetCount) { 0 }
    if (levelsMb.size == targetCount) return levelsMb
    if (targetCount == 1) return listOf(levelsMb.sum() / levelsMb.size)

    val lastIndex = levelsMb.lastIndex.toFloat().coerceAtLeast(1f)
    return List(targetCount) { i ->
        val pos = i.toFloat() * lastIndex / (targetCount - 1).toFloat()
        val lo =
            kotlin.math
                .floor(pos)
                .toInt()
                .coerceIn(0, levelsMb.lastIndex)
        val hi =
            kotlin.math
                .ceil(pos)
                .toInt()
                .coerceIn(0, levelsMb.lastIndex)
        val t = (pos - lo.toFloat()).coerceIn(0f, 1f)
        val a = levelsMb[lo]
        val b = levelsMb[hi]
        (a + ((b - a) * t)).toInt()
    }
}

internal fun formatHz(hz: Int): String {
    if (hz <= 0) return ""
    return if (hz >= 1000) "${(hz / 1000f).let { round(it * 10f) / 10f }}k" else hz.toString()
}

internal fun formatDb(db: Float): String {
    val rounded = round(db * 10f) / 10f
    return "${if (rounded > 0f) "+" else ""}$rounded dB"
}
