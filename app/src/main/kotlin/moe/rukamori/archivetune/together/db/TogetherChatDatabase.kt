/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

enum class TogetherChatRelation(
    val storageKey: String,
    val emoji: String,
    val defaultPriority: Int,
    val accentHex: Long,
) {
    NONE("NONE", "", 0, 0xFF64748B),
    LOVE("LOVE", "❤️", 100, 0xFFE11D48),
    BEST_FRIEND("BEST_FRIEND", "✨", 85, 0xFFF59E0B),
    BROTHER("BROTHER", "💙", 75, 0xFF3B82F6),
    SISTER("SISTER", "💜", 75, 0xFFA855F7),
    FAMILY("FAMILY", "🏠", 70, 0xFF10B981),
    FRIEND("FRIEND", "🤝", 55, 0xFF06B6D4),
    VIP("VIP", "⭐", 90, 0xFFEAB308),
    CUSTOM("CUSTOM", "🏷️", 65, 0xFFEC4899),
    ;

    companion object {
        fun fromKey(key: String?): TogetherChatRelation =
            entries.firstOrNull { it.storageKey.equals(key?.trim(), ignoreCase = true) } ?: NONE
    }
}

@Entity(tableName = "chat_contacts")
data class TogetherChatContactEntity(
    @PrimaryKey val peerKey: String,
    val displayName: String,
    val customNickname: String? = null,
    val relation: String = TogetherChatRelation.NONE.storageKey,
    val customRelationLabel: String? = null,
    val priorityRank: Int = 0,
    val isPinned: Boolean = false,
    val e2eePublicKey: String? = null,
    val safetyCode: String? = null,
    val customWallpaperPath: String? = null,
    val lastSeenAtMs: Long = 0L,
)

@Entity(tableName = "chat_threads")
data class TogetherChatThreadEntity(
    @PrimaryKey val threadId: String,
    val isRoom: Boolean,
    val peerKey: String? = null,
    val title: String,
    val lastMessageId: String? = null,
    val lastSenderName: String? = null,
    val lastSenderIsMe: Boolean = false,
    val lastMessagePreview: String? = null,
    val lastMessageAtMs: Long = 0L,
    val unreadCount: Int = 0,
    val customWallpaperPath: String? = null,
)

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["threadId", "sentAtMs"]),
    ],
)
data class TogetherChatMessageEntity(
    @PrimaryKey val messageId: String,
    val threadId: String,
    val sessionId: String,
    val senderPeerKey: String,
    val senderName: String,
    val text: String,
    val sentAtMs: Long,
    val isFromMe: Boolean,
    val kind: String = "text",
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToPreview: String? = null,
    val sharedTrackJson: String? = null,
    val inviteJson: String? = null,
    val reactionsJson: String = "{}",
)

@Dao
interface TogetherChatDao {
    @Query("SELECT * FROM chat_contacts")
    fun observeContacts(): Flow<List<TogetherChatContactEntity>>

    @Query("SELECT * FROM chat_contacts")
    suspend fun getAllContacts(): List<TogetherChatContactEntity>

    @Query("SELECT * FROM chat_contacts WHERE peerKey = :peerKey LIMIT 1")
    suspend fun getContact(peerKey: String): TogetherChatContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: TogetherChatContactEntity)

    @Query("SELECT * FROM chat_threads ORDER BY lastMessageAtMs DESC")
    fun observeThreads(): Flow<List<TogetherChatThreadEntity>>

    @Query("SELECT * FROM chat_threads")
    suspend fun getAllThreads(): List<TogetherChatThreadEntity>

    @Query("SELECT * FROM chat_threads WHERE threadId = :threadId LIMIT 1")
    suspend fun getThread(threadId: String): TogetherChatThreadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThread(thread: TogetherChatThreadEntity)

    @Query("UPDATE chat_threads SET unreadCount = 0 WHERE threadId = :threadId")
    suspend fun clearThreadUnread(threadId: String)

    @Query("UPDATE chat_threads SET customWallpaperPath = :wallpaperPath WHERE threadId = :threadId")
    suspend fun updateThreadWallpaper(
        threadId: String,
        wallpaperPath: String?,
    )

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY sentAtMs ASC LIMIT :limit")
    suspend fun getMessagesForThread(
        threadId: String,
        limit: Int = 500,
    ): List<TogetherChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY sentAtMs ASC")
    suspend fun getAllMessages(): List<TogetherChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE messageId = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): TogetherChatMessageEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: TogetherChatMessageEntity)

    @Query("UPDATE chat_messages SET reactionsJson = :reactionsJson WHERE messageId = :messageId")
    suspend fun updateReactions(
        messageId: String,
        reactionsJson: String,
    )

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId")
    suspend fun deleteMessagesForThread(threadId: String)

    @Query("DELETE FROM chat_threads WHERE threadId = :threadId")
    suspend fun deleteThread(threadId: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAllMessages()

    @Query("DELETE FROM chat_threads")
    suspend fun clearAllThreads()
}

@Database(
    entities = [
        TogetherChatContactEntity::class,
        TogetherChatThreadEntity::class,
        TogetherChatMessageEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class TogetherChatDatabase : RoomDatabase() {
    abstract fun chatDao(): TogetherChatDao

    companion object {
        private const val DB_NAME = "together_chat.db"

        fun newInstance(context: Context): TogetherChatDatabase =
            Room
                .databaseBuilder(context.applicationContext, TogetherChatDatabase::class.java, DB_NAME)
                .fallbackToDestructiveMigration()
                .build()
    }
}
