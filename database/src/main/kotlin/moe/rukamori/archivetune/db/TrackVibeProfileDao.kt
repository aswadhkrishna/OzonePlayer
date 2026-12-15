/*
 * Ozone Player (2026) | Adaptive Vibe Queue Engine
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import moe.rukamori.archivetune.db.entities.TrackVibeProfileEntity

data class ArtistVibeSample(
    val artistName: String,
    val vibeClass: String,
    val energyScore: Int,
    val languageTag: String?,
    val sourceConfidence: Float,
    val updatedAt: Long,
)

@Dao
interface TrackVibeProfileDao {
    @Query("SELECT * FROM track_vibe_profile WHERE songId = :songId LIMIT 1")
    suspend fun getVibeProfile(songId: String): TrackVibeProfileEntity?

    @Query("SELECT * FROM track_vibe_profile WHERE songId IN (:songIds)")
    suspend fun getVibeProfiles(songIds: List<String>): List<TrackVibeProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVibeProfile(profile: TrackVibeProfileEntity)

    @Query("SELECT * FROM track_vibe_profile ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getRecentVibeProfiles(limit: Int = 500): List<TrackVibeProfileEntity>

    @Query(
        """
        SELECT tvp.* FROM track_vibe_profile tvp
        INNER JOIN song_artist_map sam ON tvp.songId = sam.songId
        INNER JOIN artist a ON sam.artistId = a.id
        WHERE LOWER(a.name) = LOWER(:artistName)
        ORDER BY tvp.updatedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun getVibeProfilesForArtist(
        artistName: String,
        limit: Int = 25,
    ): List<TrackVibeProfileEntity>

    @Query(
        """
        SELECT a.name AS artistName, tvp.vibeClass, tvp.energyScore, tvp.languageTag, tvp.sourceConfidence, tvp.updatedAt
        FROM track_vibe_profile tvp
        INNER JOIN song_artist_map sam ON tvp.songId = sam.songId
        INNER JOIN artist a ON sam.artistId = a.id
        WHERE tvp.sourceConfidence >= 0.5
        ORDER BY tvp.updatedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun getRecentArtistVibeSamples(limit: Int = 600): List<ArtistVibeSample>
}
