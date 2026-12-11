package moe.rukamori.archivetune.telemetry

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryApiClientContractTest {

    @Test
    fun `requests use the backend paths and Android wire models`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            repeat(4) { server.enqueue(MockResponse().setResponseCode(200).setBody("{}")) }
            val baseUrl = server.url("/").toString().removeSuffix("/")
            val client = TelemetryApiClient(OkHttpClient(), baseUrl)

            assertTrue(client.registerInstallation(
                InstallationRequest(
                    installation_id = "123e4567-e89b-12d3-a456-426614174000",
                    app_version = "1.3.0",
                    app_version_code = 1030000,
                    consent_version = 1,
                    consented = true,
                ),
            ) is TelemetryApiClient.Result.Success)
            val registration = server.takeRequest()
            assertEquals("POST", registration.method)
            assertEquals("/api/telemetry/installation", registration.path)
            assertEquals(
                setOf("installation_id", "app_version", "app_version_code", "consent_version", "consented"),
                org.json.JSONObject(registration.body.readUtf8()).keys().asSequence().toSet(),
            )

            assertTrue(client.submitEvents(
                EventsRequest(
                    installation_id = "123e4567-e89b-12d3-a456-426614174000",
                    events = listOf(
                        EventPayload(
                            id = "123e4567-e89b-12d3-a456-426614174001",
                            event_name = "lyrics_opened",
                            event_version = 1,
                            app_version = "1.3.0",
                            app_version_code = 1030000,
                            metadata = emptyMap(),
                        ),
                    ),
                ),
            ) is TelemetryApiClient.Result.Success)
            val events = server.takeRequest()
            assertEquals("POST", events.method)
            assertEquals("/api/telemetry/events", events.path)

            assertTrue(client.updateConsent(
                ConsentRequest(
                    installation_id = "123e4567-e89b-12d3-a456-426614174000",
                    consented = false,
                    consent_version = 1,
                ),
            ) is TelemetryApiClient.Result.Success)
            val consent = server.takeRequest()
            assertEquals("POST", consent.method)
            assertEquals("/api/telemetry/consent", consent.path)

            assertTrue(client.deleteInstallation(
                DeleteRequest(
                    installation_id = "123e4567-e89b-12d3-a456-426614174000",
                    confirm = true,
                ),
            ) is TelemetryApiClient.Result.Success)
            val deletion = server.takeRequest()
            assertEquals("DELETE", deletion.method)
            assertEquals("/api/telemetry/installation", deletion.path)
            assertTrue(org.json.JSONObject(deletion.body.readUtf8()).getBoolean("confirm"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `server errors remain visible as failures`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(503).setBody("sensitive backend details"))
            val client = TelemetryApiClient(
                OkHttpClient(),
                server.url("/").toString().removeSuffix("/"),
            )

            val result = client.deleteInstallation(
                DeleteRequest(
                    installation_id = "123e4567-e89b-12d3-a456-426614174000",
                    confirm = true,
                ),
            )

            assertEquals(TelemetryApiClient.Result.Failure(503, "server_error"), result)
        } finally {
            server.shutdown()
        }
    }
}
