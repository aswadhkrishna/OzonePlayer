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
    fun validate(event: TelemetryEvent): Boolean {
        if (event.eventName !in names) return false
        return event.metadata.isEmpty()
    }
}
