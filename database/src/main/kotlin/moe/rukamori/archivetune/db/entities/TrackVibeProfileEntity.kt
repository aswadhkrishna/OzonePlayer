/*
 * Ozone Player (2026) | Adaptive Vibe Queue Engine
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "track_vibe_profile")
data class TrackVibeProfileEntity(
    @PrimaryKey val songId: String,
    val vibeClass: String,
    val energyScore: Int,
    val tempoBpm: Float? = null,
    val dynamicRangeScore: Float? = null,
    val languageTag: String? = null,
    val sourceConfidence: Float,
    val updatedAt: Long = System.currentTimeMillis(),
)
