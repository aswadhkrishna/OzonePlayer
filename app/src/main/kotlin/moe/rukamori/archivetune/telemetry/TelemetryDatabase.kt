package moe.rukamori.archivetune.telemetry

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import androidx.room.Delete
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "telemetry_events",
    indices = [Index(value = ["createdAt"]), Index(value = ["synced"]), Index(value = ["retryCount"])]
)
data class TelemetryEventEntity(
    @PrimaryKey val id: String,
    val eventName: String,
    val eventVersion: Int,
    val appVersion: String,
    val appVersionCode: Int,
    val androidVersion: String? = null,
    val metadataJson: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false,
    val retryCount: Int = 0,
    val lastAttemptAt: Long = 0,
)

@Dao
interface TelemetryQueueDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: TelemetryEventEntity): Long

    @Query("SELECT * FROM telemetry_events WHERE synced = 0 ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPendingEvents(limit: Int): List<TelemetryEventEntity>

    @Query("UPDATE telemetry_events SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>): Int

    @Query("UPDATE telemetry_events SET retryCount = retryCount + 1, lastAttemptAt = :now WHERE id IN (:ids)")
    suspend fun markRetry(ids: List<String>, now: Long): Int

    @Query("DELETE FROM telemetry_events WHERE synced = 1 AND createdAt < :cutoff")
    suspend fun deleteOldSynced(cutoff: Long): Int

    @Query("DELETE FROM telemetry_events WHERE retryCount > :maxRetries")
    suspend fun deleteExhaustedRetries(maxRetries: Int = 5): Int

    @Query("DELETE FROM telemetry_events WHERE synced = 0")
    suspend fun deleteAllPending(): Int

    @Query("DELETE FROM telemetry_events")
    suspend fun deleteAll(): Int

    @Query("DELETE FROM telemetry_events WHERE createdAt < :cutoff")
    suspend fun deleteOldEvents(cutoff: Long): Int

    @Query("SELECT COUNT(*) FROM telemetry_events WHERE synced = 0")
    suspend fun countPending(): Int

    @Query("SELECT COUNT(*) FROM telemetry_events")
    suspend fun countTotal(): Int

    @Query("SELECT * FROM telemetry_events WHERE synced = 0 ORDER BY createdAt ASC LIMIT 1")
    suspend fun getOldestPending(): TelemetryEventEntity?

    @Query("DELETE FROM telemetry_events WHERE id = :id")
    suspend fun deleteById(id: String): Int
}

@Database(
    entities = [TelemetryEventEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TelemetryDatabase : RoomDatabase() {
    abstract fun telemetryQueueDao(): TelemetryQueueDao

    companion object {
        private const val DB_NAME = "telemetry.db"
        @Volatile private var INSTANCE: TelemetryDatabase? = null

        fun getInstance(context: Context): TelemetryDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    TelemetryDatabase::class.java,
                    DB_NAME
                ).fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
