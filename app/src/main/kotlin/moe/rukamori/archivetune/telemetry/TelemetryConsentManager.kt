package moe.rukamori.archivetune.telemetry

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.telemetryDataStore by preferencesDataStore("telemetry_consent")

class TelemetryConsentManager(private val context: Context) {
    private val key = booleanPreferencesKey("analytics_enabled")
    val enabled: Flow<Boolean> = context.telemetryDataStore.data.map { it[key] ?: false }
    suspend fun setEnabled(value: Boolean) {
        context.telemetryDataStore.edit { it[key] = value }
    }
}
EOF