package moe.rukamori.archivetune.telemetry

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TelemetryConsentEnforcementTest {

    private val testDispatcher = TestDispatcher()

    @Test
    fun `consent defaults to disabled`() = runTest {
        val context = TestContext()
        val manager = TelemetryConsentManager(context)
        
        val enabled = manager.enabled.first()
        assertFalse(enabled)
    }

    @Test
    fun `consent can be enabled`() = runTest {
        val context = TestContext()
        val manager = TelemetryConsentManager(context)
        
        manager.setEnabled(true)
        val enabled = manager.enabled.first()
        assertTrue(enabled)
    }

    @Test
    fun `consent can be disabled after being enabled`() = runTest {
        val context = TestContext()
        val manager = TelemetryConsentManager(context)
        
        manager.setEnabled(true)
        assertTrue(manager.enabled.first())
        
        manager.setEnabled(false)
        assertFalse(manager.enabled.first())
    }

    @Test
    fun `consent persists across manager instances`() = runTest {
        val context = TestContext()
        val manager1 = TelemetryConsentManager(context)
        
        manager1.setEnabled(true)
        assertTrue(manager1.enabled.first())
        
        val manager2 = TelemetryConsentManager(context)
        assertTrue(manager2.enabled.first())
    }
}

class TestContext : android.content.Context() {
    private val dataStore = preferencesDataStore("test_telemetry_consent")
    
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
