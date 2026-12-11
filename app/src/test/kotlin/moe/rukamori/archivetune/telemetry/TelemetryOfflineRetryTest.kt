package moe.rukamori.archivetune.telemetry

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TelemetryOfflineRetryTest {

    @Test
    fun `network error increments retry count and preserves event`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "search_performed",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            retryCount = 0,
        )

        dao.insert(entity)

        // Simulate network error - increment retry count
        dao.markRetry(listOf(entity.id), System.currentTimeMillis())

        val pending = dao.getPendingEvents(10)
        assertEquals(1, pending.size)
        assertEquals(1, pending[0].retryCount)
        assertTrue(pending[0].lastAttemptAt > 0)

        database.close()
    }

    @Test
    fun `event survives multiple retries up to max`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "pip_activated",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            retryCount = 0,
        )

        dao.insert(entity)

        // Simulate 5 retries (max is 5)
        repeat(5) {
            dao.markRetry(listOf(entity.id), System.currentTimeMillis())
        }

        val pending = dao.getPendingEvents(10)
        assertEquals(1, pending.size)
        assertEquals(5, pending[0].retryCount)

        // 6th retry should trigger deletion
        dao.markRetry(listOf(entity.id), System.currentTimeMillis())
        dao.deleteExhaustedRetries(5)

        val pendingAfter = dao.getPendingEvents(10)
        assertEquals(0, pendingAfter.size)

        database.close()
    }

    @Test
    fun `pending events persist across app restarts`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        
        // First "session"
        var database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        var dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174003",
            eventName = "dual_play_activated",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)
        database.close()

        // Second "session" - new database instance
        database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        dao = database.telemetryQueueDao()

        val pending = dao.getPendingEvents(10)
        assertEquals(1, pending.size)
        assertEquals(entity.id, pending[0].id)
        assertEquals(entity.eventName, pending[0].eventName)

        database.close()
    }
}
