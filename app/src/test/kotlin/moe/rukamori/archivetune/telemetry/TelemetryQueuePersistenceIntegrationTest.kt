package moe.rukamori.archivetune.telemetry

import androidx.room.Room
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TelemetryQueuePersistenceIntegrationTest {

    private lateinit var database: TelemetryDatabase
    private lateinit var dao: TelemetryQueueDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            TelemetryDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.telemetryQueueDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `insert retry acknowledgement and duplicate ids persist through Room`() = runTest {
        val oldest = entity(id = "event-old", createdAt = 100L)
        val newest = entity(id = "event-new", createdAt = 200L)

        assertEquals(1L, dao.insert(oldest))
        dao.insert(oldest.copy(eventName = "playlist_created"))
        dao.insert(newest)

        assertEquals(2, dao.countTotal())
        assertEquals(listOf(oldest, newest), dao.getPendingEvents(limit = 10))
        assertEquals(oldest, dao.getOldestPending())

        assertEquals(1, dao.markRetry(listOf(oldest.id), now = 500L))
        val retried = dao.getPendingEvents(limit = 10).first()
        assertEquals(1, retried.retryCount)
        assertEquals(500L, retried.lastAttemptAt)

        assertEquals(1, dao.markSynced(listOf(oldest.id)))
        assertEquals(listOf(newest), dao.getPendingEvents(limit = 10))
        assertEquals(2, dao.countTotal())

        assertEquals(1, dao.deleteById(newest.id))
        assertEquals(1, dao.countTotal())
        assertTrue(dao.getPendingEvents(limit = 10).isEmpty())
    }

    @Test
    fun `cleanup removes expired exhausted and revoked rows but retains recent synced rows`() = runTest {
        val oldPending = entity(id = "old-pending", createdAt = 100L)
        val recentPending = entity(id = "recent-pending", createdAt = 1_000L)
        val exhaustedPending = entity(id = "exhausted", createdAt = 1_000L, retryCount = 6)
        val oldSynced = entity(id = "old-synced", createdAt = 100L, synced = true)
        val recentSynced = entity(id = "recent-synced", createdAt = 1_000L, synced = true)
        listOf(oldPending, recentPending, exhaustedPending, oldSynced, recentSynced).forEach {
            dao.insert(it)
        }

        assertEquals(1, dao.deleteOldSynced(cutoff = 500L))
        assertEquals(1, dao.deleteExhaustedRetries(maxRetries = 5))
        assertEquals(1, dao.deleteOldEvents(cutoff = 500L))
        assertEquals(listOf(recentPending), dao.getPendingEvents(limit = 10))

        assertEquals(1, dao.deleteAllPending())
        assertEquals(0, dao.countPending())
        assertEquals(1, dao.countTotal())
        assertTrue(dao.getPendingEvents(limit = 10).isEmpty())
        assertEquals(1, dao.deleteById(recentSynced.id))
        assertEquals(0, dao.countTotal())
    }

    @Test
    fun `delete all removes pending and previously synced rows`() = runTest {
        dao.insert(entity(id = "pending", createdAt = 100L))
        dao.insert(entity(id = "synced", createdAt = 200L, synced = true))

        assertEquals(2, dao.deleteAll())
        assertEquals(0, dao.countTotal())
    }

    private fun entity(
        id: String,
        createdAt: Long,
        synced: Boolean = false,
        retryCount: Int = 0,
    ) = TelemetryEventEntity(
        id = id,
        eventName = "lyrics_opened",
        eventVersion = 1,
        appVersion = "1.3.0",
        appVersionCode = 1_030_000,
        metadataJson = null,
        createdAt = createdAt,
        synced = synced,
        retryCount = retryCount,
    )
}
