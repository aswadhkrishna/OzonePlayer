/*
 * Ozone Player (2026) | Adaptive Vibe Queue Engine
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.queue

import androidx.media3.common.MediaItem
import moe.rukamori.archivetune.db.entities.TrackVibeProfileEntity

enum class SongVibe {
    POWER_DANCE,
    UPBEAT_GROOVE,
    LOVE_ROMANTIC,
    EMOTIONAL_SAD,
    CHILL_LOFI,
    DEVOTIONAL_CLASSICAL,
    NEUTRAL,
    ;

    val isCalmFamily: Boolean
        get() = this == LOVE_ROMANTIC || this == EMOTIONAL_SAD || this == CHILL_LOFI || this == DEVOTIONAL_CLASSICAL

    val isHighEnergyFamily: Boolean
        get() = this == POWER_DANCE || this == UPBEAT_GROOVE

    val defaultEnergyScore: Int
        get() =
            when (this) {
                POWER_DANCE -> 86
                UPBEAT_GROOVE -> 66
                LOVE_ROMANTIC -> 40
                EMOTIONAL_SAD -> 30
                CHILL_LOFI -> 24
                DEVOTIONAL_CLASSICAL -> 28
                NEUTRAL -> 50
            }

    val displayLabel: String
        get() =
            when (this) {
                POWER_DANCE -> "Party"
                UPBEAT_GROOVE -> "Groove"
                LOVE_ROMANTIC -> "Melody"
                EMOTIONAL_SAD -> "Emotional"
                CHILL_LOFI -> "Chill"
                DEVOTIONAL_CLASSICAL -> "Devotional"
                NEUTRAL -> "Balanced"
            }

    companion object {
        fun fromStorage(raw: String?): SongVibe =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEUTRAL
    }
}

enum class VibeLockMode {
    AUTO_SMART,
    MELODY_CHILL,
    PARTY_BEAST,
    OFF,
}

enum class LanguageTag {
    ML,
    TA,
    HI,
    TE,
    EN,
    OTHER,
    ;

    companion object {
        fun fromStorage(raw: String?): LanguageTag? =
            if (raw.isNullOrBlank()) null else entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

data class TrackVibeProfile(
    val songId: String,
    val vibeClass: SongVibe,
    val energyScore: Int,
    val tempoBpm: Float? = null,
    val dynamicRangeScore: Float? = null,
    val languageTag: LanguageTag? = null,
    val sourceConfidence: Float,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    fun toEntity(): TrackVibeProfileEntity =
        TrackVibeProfileEntity(
            songId = songId,
            vibeClass = vibeClass.name,
            energyScore = energyScore.coerceIn(0, 100),
            tempoBpm = tempoBpm,
            dynamicRangeScore = dynamicRangeScore,
            languageTag = languageTag?.name,
            sourceConfidence = sourceConfidence.coerceIn(0f, 1f),
            updatedAt = updatedAt,
        )

    companion object {
        fun fromEntity(entity: TrackVibeProfileEntity): TrackVibeProfile =
            TrackVibeProfile(
                songId = entity.songId,
                vibeClass = SongVibe.fromStorage(entity.vibeClass),
                energyScore = entity.energyScore.coerceIn(0, 100),
                tempoBpm = entity.tempoBpm,
                dynamicRangeScore = entity.dynamicRangeScore,
                languageTag = LanguageTag.fromStorage(entity.languageTag),
                sourceConfidence = entity.sourceConfidence.coerceIn(0f, 1f),
                updatedAt = entity.updatedAt,
            )
    }
}

data class ArtistVibePrior(
    val artistNameNormalized: String,
    val dominantVibe: SongVibe,
    val averageEnergy: Int,
    val dominantLanguage: LanguageTag? = null,
    val sampleCount: Int = 1,
)

data class SessionVibeTarget(
    val targetVibe: SongVibe,
    val targetEnergy: Int,
    val dominantLanguage: LanguageTag? = null,
    val vibeScores: Map<SongVibe, Float> = emptyMap(),
    val lockMode: VibeLockMode = VibeLockMode.AUTO_SMART,
    val rejectedMediaIds: Set<String> = emptySet(),
    val isBeastMode: Boolean = false,
    val mixLanguages: Boolean = false,
)

data class CurationResult(
    val accepted: List<MediaItem>,
    val droppedCount: Int,
    val rawCount: Int,
) {
    val dropRatio: Float
        get() = if (rawCount <= 0) 0f else droppedCount.toFloat() / rawCount.toFloat()
}
