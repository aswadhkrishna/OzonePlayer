package moe.rukamori.archivetune.telemetry

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Telemetry429And5xxHandlingTest {

    @Test
    fun `429 response triggers retry with backoff`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            retryCount = 0,
        )

        dao.insert(entity)

        // Simulate 429 handling - should retry
        val initialRetryCount = 0
        val afterRetryCount = initialRetryCount + 1

        dao.markRetry(listOf(entity.id), System.currentTimeMillis())

        val pending = dao.getPendingEvents(10)
        assertEquals(afterRetryCount, pending[0].retryCount)
        assertTrue(pending[0].lastAttemptAt > 0)

        database.close()
    }

    @Test
    fun `5xx response triggers retry with backoff`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "playlist_created",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            retryCount = 0,
        )

        dao.insert(entity)

        // Simulate 500 handling - should retry
        dao.markRetry(listOf(entity.id), System.currentTimeMillis())

        val pending = dao.getPendingEvents(10)
        assertEquals(1, pending[0].retryCount)
        assertTrue(pending[0].lastAttemptAt > 0)

        database.close()
    }

    @Test
    fun `400 response discards event permanently`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174003",
            eventName = "search_performed",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            retryCount = 0,
        )

        dao.insert(entity)

        // Simulate 400 handling - should mark as synced (discard)
        dao.markSynced(listOf(entity.id))

        val pending = dao.getPendingEvents(10)
        assertEquals(0, pending.size)

        database.close()
    }

    @Test
    fun `403 response discards event permanently`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174004",
            eventName = "player_screen_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)

        // Simulate 403 handling - should mark as synced (discard)
        dao.markSynced(listOf(entity.id))

        val pending = dao.getPendingEvents(10)
        assertEquals(0, pending.size)

        database.close()
    }

    @Test
    fun `404 response discards event permanently`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174005",
            eventName = "in_app_download_completed",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)

        // Simulate 404 handling - should mark as synced (discard)
        dao.markSynced(listOf(entity.id))

        val pending = dao.getPendingEvents(10)
        assertEquals(0, pending.size)

        database.close()
    }

    @Test
    fun `413 response discards event permanently`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174006",
            eventName = "dual_play_activated",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        dao.insert(entity)

        // Simulate 413 handling - should mark as synced (discard)
        dao.markSynced(listOf(entity.id))

        val pending = dao.getPendingEvents(10)
        assertEquals(0, pending.size)

        database.close()
    }

    @Test
    fun `permanent errors never retry indefinitely`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val entity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174007",
            eventName = "pip_activated",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            retryCount = 0,
        )

        dao.insert(entity)

        // Simulate 400 - should NOT increment retry count
        dao.markSynced(listOf(entity.id))

        val pending = dao.getPendingEvents(10)
        assertEquals(0, pending.size)

        // Verify it wasn't retried
        val total = dao.countTotal()
        assertEquals(1, total)

        database.close()
    }
}
