package moe.rukamori.archivetune.telemetry

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TelemetryRepositoryIntegrationTest {

    private val testDispatcher = TestDispatcher()

    @Test
    fun `repository enqueues event when consent enabled`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()
        val consentManager = TestConsentManager(enabled = true)
        val identityManager = TestIdentityManager("test-installation-id")
        val apiClient = TestApiClient()

        val repository = TelemetryRepository(
            context = context,
            apiClient = apiClient,
            consentManager = consentManager,
            identityManager = identityManager,
            queueDao = dao,
        )

        val event = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = mapOf("source_category" to "local"),
        )

        val result = repository.enqueueEvent(event)

        assertTrue(result)
        assertEquals(1, dao.countPending())

        database.close()
    }

    @Test
    fun `repository rejects event when consent disabled`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()
        val consentManager = TestConsentManager(enabled = false)
        val identityManager = TestIdentityManager("test-installation-id")
        val apiClient = TestApiClient()

        val repository = TelemetryRepository(
            context = context,
            apiClient = apiClient,
            consentManager = consentManager,
            identityManager = identityManager,
            queueDao = dao,
        )

        val event = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        val result = repository.enqueueEvent(event)

        assertFalse(result)
        assertEquals(0, dao.countPending())

        database.close()
    }

    @Test
    fun `repository rejects invalid event`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()
        val consentManager = TestConsentManager(enabled = true)
        val identityManager = TestIdentityManager("test-installation-id")
        val apiClient = TestApiClient()

        val repository = TelemetryRepository(
            context = context,
            apiClient = apiClient,
            consentManager = consentManager,
            identityManager = identityManager,
            queueDao = dao,
        )

        // Invalid event name
        val event = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174003",
            eventName = "invalid_event",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        val result = repository.enqueueEvent(event)

        assertFalse(result)
        assertEquals(0, dao.countPending())

        database.close()
    }

    @Test
    fun `repository sanitizes event metadata`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, TelemetryDatabase::class.java).build()
        val dao = database.telemetryQueueDao()
        val consentManager = TestConsentManager(enabled = true)
        val identityManager = TestIdentityManager("test-installation-id")
        val apiClient = TestApiClient()

        val repository = TelemetryRepository(
            context = context,
            apiClient = apiClient,
            consentManager = consentManager,
            identityManager = identityManager,
            queueDao = dao,
        )

        // Event with disallowed metadata keys
        val event = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174004",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = mapOf(
                "source_category" to "local",
                "playlist_name" to "My Playlist", // Should be stripped
                "track_title" to "Song Title", // Should be stripped
            ),
        )

        val result = repository.enqueueEvent(event)

        assertTrue(result)
        assertEquals(1, dao.countPending())

        // Verify only allowed metadata was stored
        val pending = dao.getPendingEvents(10)
        val metadataJson = pending[0].metadataJson
        assertTrue(metadataJson != null)
        assertTrue(metadataJson!!.contains("source_category"))
        assertFalse(metadataJson.contains("playlist_name"))
        assertFalse(metadataJson.contains("track_title"))

        database.close()
    }
}

class TestConsentManager(private val initialEnabled: Boolean) : TelemetryConsentManager(
    TestContext(initialEnabled)
) {
    override val enabled = kotlinx.coroutines.flow.flowOf(initialEnabled)
    
    override suspend fun setEnabled(value: Boolean) {
        // No-op for test
    }
}

class TestIdentityManager(private val id: String) : InstallationIdentityManager(
    TestContext()
) {
    override suspend fun getOrCreate(): String = id
    
    override suspend fun reset() {
        // No-op for test
    }
}

class TestApiClient : TelemetryApiClient(
    okhttp3.OkHttpClient.Builder().build()
) {
    // Mock implementations would go here for integration tests
}

class TestContext(private val consentEnabled: Boolean = false) : android.content.Context() {
    private val dataStore = preferencesDataStore("test_telemetry_repo_$consentEnabled")
    private val identityDataStore = preferencesDataStore("test_telemetry_identity_$consentEnabled")
    
    override fun getDatabasePath(name: String): java.io.File = java.io.File("/dev/null")
    override fun getFilesDir(): java.io.File = java.io.File("/dev/null")
    override fun getCacheDir(): java.io.File = java.io.File("/dev/null")
    override fun getApplicationContext(): android.content.Context = this
    override fun getSystemService(name: String): Any = when (name) {
        "datastore" -> if (name == "telemetry_consent") dataStore else identityDataStore
        else -> throw UnsupportedOperationException()
    }
    override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences {
        throw UnsupportedOperationException()
    }
}
