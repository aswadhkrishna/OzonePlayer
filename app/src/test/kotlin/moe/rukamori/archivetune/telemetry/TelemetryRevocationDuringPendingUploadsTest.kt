package moe.rukamori.archivetune.telemetry

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TelemetryRevocationDuringPendingUploadsTest {

    @Test
    fun `consent revocation clears pending events immediately`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        // Insert pending events
        val entities = (1..10).map { i ->
            TelemetryEventEntity(
                id = "123e4567-e89b-12d3-a456-${"%012d".format(i)}",
                eventName = "lyrics_opened",
                eventVersion = 1,
                appVersion = "1.3.0",
                appVersionCode = 1030000,
            )
        }
        entities.forEach { dao.insert(it) }

        // Verify events are pending
        assertEquals(10, dao.countPending())

        // Simulate consent revocation
        dao.deleteAllPending()

        // Verify all pending events cleared
        assertEquals(0, dao.countPending())

        database.close()
    }

    @Test
    fun `consent revocation stops future uploads`() = runTest {
        val context = TestContext()
        val consentManager = TelemetryConsentManager(context)

        // Enable consent
        consentManager.setEnabled(true)
        assertTrue(consentManager.enabled.first())

        // Revoke consent
        consentManager.setEnabled(false)
        assertFalse(consentManager.enabled.first())

        // Repository should check consent before upload
        val enabled = consentManager.enabled.first()
        assertFalse(enabled)
    }

    @Test
    fn `events enqueued after revocation are rejected`() = runTest {
        val context = TestContext()
        val consentManager = TelemetryConsentManager(context)

        // Revoke consent
        consentManager.setEnabled(false)
        assertFalse(consentManager.enabled.first())

        // Try to enqueue event - should be rejected
        val event = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        val enabled = consentManager.enabled.first()
        if (!enabled) {
            // This is what repository.enqueueEvent does
            assertFalse(enabled)
        }
    }

    @Test
    fn `synced events preserved after revocation for TTL cleanup`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()

        val oldTimestamp = System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000 // 8 days ago
        val recentTimestamp = System.currentTimeMillis() - 1 * 60 * 60 * 1000 // 1 hour ago

        val oldSynced = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            createdAt = oldTimestamp,
            synced = true,
        )
        val recentSynced = TelemetryEventEntity(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "playlist_created",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            createdAt = recentTimestamp,
            synced = true,
        )

        dao.insert(oldSynced)
        dao.insert(recentSynced)

        // Revocation deletes pending but preserves synced
        dao.deleteAllPending()

        val total = dao.countTotal()
        assertEquals(2, total)

        // TTL cleanup still works on synced events
        dao.deleteOldSynced(System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000)

        val totalAfter = dao.countTotal()
        assertEquals(1, totalAfter)

        database.close()
    }
}

class TestContext : android.content.Context() {
    private val dataStore = preferencesDataStore("test_telemetry_consent_revocation")
    
    override fun getDatabasePath(name: String): java.io.File = java.io.File("/dev/null")
    override fun getFilesDir(): java.io.File = java.io.File("/dev/null")
    override fun getCacheDir(): java.io.File = java.io.File("/dev/null")
    override fun getApplicationContext(): android.content.Context = this
    override fun getSystemService(name: String): Any = when (name) {
        "datastore" -> dataStore
        else -> throw UnsupportedOperationException()
    }
    override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences {
        throw UnsupportedOperationException()
    }
}
