package moe.rukamori.archivetune.telemetry

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.first

private val Context.identityDataStore by preferencesDataStore("telemetry_identity")

class InstallationIdentityManager(private val context: Context) {
    private val key = stringPreferencesKey("installation_id")
    suspend fun getOrCreate(): String {
        val id = context.identityDataStore.data.first()[key]
        if (id != null) return id
        val newId = UUID.randomUUID().toString()
        context.identityDataStore.edit { it[key] = newId }
        return newId
    }
    suspend fun reset() {
        context.identityDataStore.edit { it.remove(key) }
    }
}
EOF