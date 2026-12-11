package moe.rukamori.archivetune.telemetry

import java.util.UUID

data class TelemetryEvent(
    val id: String = UUID.randomUUID().toString(),
    val eventName: String,
    val eventVersion: Int = 1,
    val appVersion: String,
    val appVersionCode: Int,
    val androidVersion: String? = null,
    val metadata: Map<String, String> = emptyMap(),
)

object AllowedEvents {
    val names = setOf(
        "lyrics_opened","playlist_created","playlist_imported","playlist_exported",
        "in_app_download_completed","dual_play_activated","pip_activated",
        "search_performed","search_result_selected","player_screen_opened"
    )
    val metadataKeys = mapOf(
        "lyrics_opened" to setOf("source_category"),
        "playlist_created" to setOf("creation_method"),
        "playlist_imported" to setOf("format_category"),
        "playlist_exported" to setOf("format_category"),
        "in_app_download_completed" to setOf("download_source_category"),
        "dual_play_activated" to setOf("connection_category"),
        "pip_activated" to setOf("entry_point_category"),
        "search_performed" to setOf("search_mode"),
        "search_result_selected" to setOf("search_mode"),
        "player_screen_opened" to setOf("feature_category"),
    )
    fun validate(event: TelemetryEvent): Boolean {
        if (event.eventName !in names) return false
        val allowed = metadataKeys[event.eventName] ?: emptySet()
        if (!event.metadata.keys.all { it in allowed }) return false
        if (!event.metadata.values.all { it.length in 1..64 }) return false
        return true
    }
}
