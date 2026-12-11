package moe.rukamori.archivetune.telemetry

import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TelemetryApiSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `InstallationRequest serializes correctly`() {
        val request = InstallationRequest(
            installation_id = "123e4567-e89b-12d3-a456-426614174000",
            app_version = "1.3.0",
            app_version_code = 1030000,
            android_version = "14",
            manufacturer = "Google",
            model_category = "pixel",
            screen_category = "mobile",
            cpu_architecture = "arm64",
            consent_version = 1,
            consented = true,
        )

        val jsonString = json.encodeToString(request)
        val decoded = json.decodeFromString<InstallationRequest>(jsonString)

        assertEquals(request.installation_id, decoded.installation_id)
        assertEquals(request.app_version, decoded.app_version)
        assertEquals(request.app_version_code, decoded.app_version_code)
        assertEquals(request.android_version, decoded.android_version)
        assertEquals(request.manufacturer, decoded.manufacturer)
        assertEquals(request.model_category, decoded.model_category)
        assertEquals(request.screen_category, decoded.screen_category)
        assertEquals(request.cpu_architecture, decoded.cpu_architecture)
        assertEquals(request.consent_version, decoded.consent_version)
        assertEquals(request.consented, decoded.consented)
    }

    @Test
    fun `EventsRequest serializes correctly`() {
        val payload = EventPayload(
            id = "123e4567-e89b-12d3-a456-426614174001",
            event_name = "lyrics_opened",
            event_version = 1,
            app_version = "1.3.0",
            app_version_code = 1030000,
            android_version = "14",
            metadata = mapOf("source_category" to "local"),
        )

        val request = EventsRequest(
            installation_id = "123e4567-e89b-12d3-a456-426614174000",
            events = listOf(payload),
        )

        val jsonString = json.encodeToString(request)
        val decoded = json.decodeFromString<EventsRequest>(jsonString)

        assertEquals(request.installation_id, decoded.installation_id)
        assertEquals(request.events.size, decoded.events.size)
        assertEquals(payload.id, decoded.events[0].id)
        assertEquals(payload.event_name, decoded.events[0].event_name)
        assertEquals(payload.metadata, decoded.events[0].metadata)
    }

    @Test
    fun `CrashesRequest serializes correctly`() {
        val crash = CrashPayload(
            crash_type = "crash",
            exception_category = "NullPointerException",
            stack_trace = "java.lang.NullPointerException at ...",
            thread_name = "main",
            app_version = "1.3.0",
            app_version_code = 1030000,
            android_version = "14",
        )

        val request = CrashesRequest(
            installation_id = "123e4567-e89b-12d3-a456-426614174000",
            crashes = listOf(crash),
        )

        val jsonString = json.encodeToString(request)
        val decoded = json.decodeFromString<CrashesRequest>(jsonString)

        assertEquals(request.installation_id, decoded.installation_id)
        assertEquals(request.crashes.size, decoded.crashes.size)
        assertEquals(crash.crash_type, decoded.crashes[0].crash_type)
        assertEquals(crash.exception_category, decoded.crashes[0].exception_category)
    }

    @Test
    fun `ConsentRequest serializes correctly`() {
        val request = ConsentRequest(
            installation_id = "123e4567-e89b-12d3-a456-426614174000",
            consented = false,
            consent_version = 1,
        )

        val jsonString = json.encodeToString(request)
        val decoded = json.decodeFromString<ConsentRequest>(jsonString)

        assertEquals(request.installation_id, decoded.installation_id)
        assertEquals(request.consented, decoded.consented)
        assertEquals(request.consent_version, decoded.consent_version)
    }

    @Test
    fun `DeleteRequest serializes correctly`() {
        val request = DeleteRequest(
            installation_id = "123e4567-e89b-12d3-a456-426614174000",
            confirm = true,
        )

        val jsonString = json.encodeToString(request)
        val decoded = json.decodeFromString<DeleteRequest>(jsonString)

        assertEquals(request.installation_id, decoded.installation_id)
        assertEquals(request.confirm, decoded.confirm)
    }
}
