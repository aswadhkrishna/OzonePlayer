package moe.rukamori.archivetune.telemetry

import kotlinx.serialization.Serializable

@Serializable
data class InstallationRequest(
    val installation_id: String,
    val app_version: String,
    val app_version_code: Int,
    val android_version: String? = null,
    val manufacturer: String? = null,
    val model_category: String? = null,
    val screen_category: String? = null,
    val cpu_architecture: String? = null,
    val consent_version: Int,
    val consented: Boolean,
)

@Serializable
data class EventPayload(
    val id: String,
    val event_name: String,
    val event_version: Int,
    val app_version: String,
    val app_version_code: Int,
    val android_version: String? = null,
    val metadata: Map<String, String>? = null,
)

@Serializable
data class EventsRequest(
    val installation_id: String,
    val events: List<EventPayload>,
)

@Serializable
data class CrashPayload(
    val crash_type: String,
    val exception_category: String,
    val stack_trace: String? = null,
    val thread_name: String? = null,
    val app_version: String,
    val app_version_code: Int,
    val android_version: String,
)

@Serializable
data class CrashesRequest(
    val installation_id: String,
    val crashes: List<CrashPayload>,
)

@Serializable
data class ConsentRequest(
    val installation_id: String,
    val consented: Boolean,
    val consent_version: Int,
)

@Serializable
data class DeleteRequest(
    val installation_id: String,
    val confirm: Boolean,
)
EOF