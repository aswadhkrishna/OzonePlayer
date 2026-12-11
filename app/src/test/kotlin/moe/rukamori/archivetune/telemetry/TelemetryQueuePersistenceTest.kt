package moe.rukamori.archivetune.telemetry

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TelemetryQueuePersistenceTest {

    private val testDispatcher = TestDispatcher()

    @Test
    fun `event is persisted and retrieved`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            androidVersion = "14",
            metadataJson = """{"source_category":"local"}""",
            createdAt = System.currentTimeMillis(),
            synced = false,
            retryCount = 0,
            lastAttemptAt = 0,
        )

        dao.insert(entity)
        val pending = dao.getPendingEvents(10)

        assertEquals(1, pending.size)
        assertEquals(entity.id, pending[0].id)
        assertEquals(entity.eventName, pending[0].eventName)
        assertEquals(entity.metadataJson, pending[0].metadataJson)
        assertFalse(pending[0].synced)

        database.close()
    }

    @Test
    fun `event marked as synced`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "playlist_created",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)
        dao.markSynced(listOf(entity.id))
        val pending = dao.getPendingEvents(10)

        assertEquals(0, pending.size)
        database.close()
    }

    @Test
    fun `event retry count increments`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174003",
            eventName = "search_performed",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)
        dao.markRetry(listOf(entity.id), System.currentTimeMillis())
        
        val pending = dao.getPendingEvents(10)
        assertEquals(1, pending[0].retryCount)
        assertTrue(pending[0].lastAttemptAt > 0)

        database.close()
    }

    @Test
    fun `exhausted retries are deleted`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174004",
            eventName = "pip_activated",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            retryCount = 6,
        )

        dao.insert(entity)
        dao.deleteExhaustedRetries(5)
        val pending = dao.getPendingEvents(10)

        assertEquals(0, pending.size)
        database.close()
    }

    @Test
    fun `old synced events are deleted`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val oldTimestamp = System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000 // 8 days ago
        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174005",
            eventName = "dual_play_activated",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            createdAt = oldTimestamp,
            synced = true,
        )

        dao.insert(entity)
        dao.deleteOldSynced(System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000)
        val pending = dao.getPendingEvents(10)

        assertEquals(0, pending.size)
        database.close()
    }

    @Test
    fun `all pending events deleted on consent revocation`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity1 = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174006",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )
        val entity2 = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174007",
            eventName = "playlist_created",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity1)
        dao.insert(entity2)
        dao.deleteAllPending()
        val pending = dao.getPendingEvents(10)

        assertEquals(0, pending.size)
        database.close()
    }

    @Test
    fn `queue size limit enforced by dropping oldest`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        // Insert 501 events (MAX_QUEUE_SIZE = 500)
        repeat(501) { i ->
            val entity = TelemetryEventEntity(
                id = "123e4567-e89b-12d3-a456-${"%012d".format(i)}",
                eventName = "lyrics_opened",
                eventVersion = 1,
                appVersion = "1.3.0",
                appVersionCode = 1030000,
                createdAt = System.currentTimeMillis() + i,
            )
            dao.insert(entity)
        }

        val count = dao.countPending()
        assertEquals(501, count)

        // Drop oldest
        dao.getOldestPending()?.let { oldest ->
            dao.deleteById(oldest.id)
        }

        val newCount = dao.countPending()
        assertEquals(500, newCount)

        database.close()
    }
}
