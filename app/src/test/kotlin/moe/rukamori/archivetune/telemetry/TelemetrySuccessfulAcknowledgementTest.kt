package moe.rukamori.archivetune.telemetry

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TelemetrySuccessfulAcknowledgementTest {

    private val testDispatcher = TestDispatcher()

    @Test
    fun `successful upload marks events as synced`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        // Insert test events
        val entities = (1..5).map { i ->
            TelemetryEventEntity(
                id = "123e4567-e89b-12d3-a456-${"%012d".format(i)}",
                eventName = "lyrics_opened",
                eventVersion = 1,
                appVersion = "1.3.0",
                appVersionCode = 1030000,
            )
        }
        entities.forEach { dao.insert(it) }

        // Simulate successful upload
        val ids = entities.map { it.id }
        dao.markSynced(ids)

        // Verify no pending events
        val pending = dao.getPendingEvents(100)
        assertEquals(0, pending.size)

        // Verify total count still exists (for TTL cleanup)
        val total = dao.countTotal()
        assertEquals(5, total)

        database.close()
    }

    @Test
    fun `cleanup removes old synced events after TTL`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val oldTimestamp = System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000 // 8 days ago
        val recentTimestamp = System.currentTimeMillis() - 1 * 60 * 60 * 1000 // 1 hour ago

        val oldEntity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            createdAt = oldTimestamp,
            synced = true,
        )
        val recentEntity = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "playlist_created",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            createdAt = recentTimestamp,
            synced = true,
        )

        dao.insert(oldEntity)
        dao.insert(recentEntity)

        // Cleanup old synced (7 days TTL)
        dao.deleteOldSynced(System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000)

        val total = dao.countTotal()
        assertEquals(1, total)

        val remaining = dao.getPendingEvents(100)
        assertEquals(0, remaining.size)

        database.close()
    }
}
