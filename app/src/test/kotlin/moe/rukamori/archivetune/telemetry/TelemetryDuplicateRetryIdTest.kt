package moe.rukamori.archivetune.telemetry

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TelemetryDuplicateRetryIdTest {

    @Test
    fun `duplicate event IDs are ignored on insert`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        // Insert same ID twice
        dao.insert(entity)
        dao.insert(entity) // Should be ignored due to OnConflictStrategy.IGNORE

        val pending = dao.getPendingEvents(10)
        assertEquals(1, pending.size)

        database.close()
    }

    @Test
    fn `event UUID preserved across retries`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val originalId = "123e4567-e89b-12d3-a456-426614174002"
        val entity = TelemetryEventEntity(
            id = originalId,
            eventName = "search_performed",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)
        
        // Simulate retry
        dao.markRetry(listOf(originalId), System.currentTimeMillis())
        
        val pending = dao.getPendingEvents(10)
        assertEquals(1, pending.size)
        assertEquals(originalId, pending[0].id)
        assertEquals(1, pending[0].retryCount)

        // Simulate another retry
        dao.markRetry(listOf(originalId), System.currentTimeMillis())
        
        val pending2 = dao.getPendingEvents(10)
        assertEquals(1, pending2.size)
        assertEquals(originalId, pending2[0].id)
        assertEquals(2, pending2[0].retryCount)

        database.close()
    }

    @Test
    fn `synced events retain their ID`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val originalId = "123e4567-e89b-12d3-a456-426614174003"
        val entity = TelemetryEventEntity(
            id = originalId,
            eventName = "player_screen_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)
        dao.markSynced(listOf(originalId))

        // Event should still be queryable by ID (though not in pending)
        val allEvents = dao.getPendingEvents(100)
        assertEquals(0, allEvents.size)

        // Verify we can still count total
        val totalCount = dao.countTotal()
        assertEquals(1, totalCount)

        database.close()
    }
}
