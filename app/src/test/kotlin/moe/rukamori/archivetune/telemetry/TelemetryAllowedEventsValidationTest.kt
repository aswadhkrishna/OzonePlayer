package moe.rukamori.archivetune.telemetry

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryAllowedEventsValidationTest {

    @Test
    fun `allowed event names are validated`() {
        val allowedEvents = AllowedEvents.names
        
        assertTrue("lyrics_opened" in allowedEvents)
        assertTrue("playlist_created" in allowedEvents)
        assertTrue("playlist_imported" in allowedEvents)
        assertTrue("playlist_exported" in allowedEvents)
        assertTrue("in_app_download_completed" in allowedEvents)
        assertTrue("dual_play_activated" in allowedEvents)
        assertTrue("pip_activated" in allowedEvents)
        assertTrue("search_performed" in allowedEvents)
        assertTrue("search_result_selected" in allowedEvents)
        assertTrue("player_screen_opened" in allowedEvents)
        
        assertFalse("media_played" in allowedEvents)
        assertFalse("track_selected" in allowedEvents)
        assertFalse("playlist_opened" in allowedEvents)
        assertFalse("search_query" in allowedEvents)
        assertFalse("lyrics_viewed" in allowedEvents)
    }

    @Test
    fun `event validation rejects disallowed event names`() {
        val disallowedEvent = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174001",
            eventName = "media_played",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
        )

        assertFalse(AllowedEvents.validate(disallowedEvent))
    }

    @Test
    fun `event validation follows the backend allowlisted metadata keys`() {
        // Backend allowlist (EVENT_METADATA_KEYS): search_performed permits
        // "search_mode" with a short category value; other keys are rejected.
        val searchEvent = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "search_performed",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = mapOf("search_mode" to "voice"),
        )

        assertTrue(AllowedEvents.validate(searchEvent))
        assertFalse(AllowedEvents.validate(searchEvent.copy(metadata = mapOf("token" to "a1b2c3"))))
        assertFalse(AllowedEvents.validate(searchEvent.copy(metadata = mapOf("source_category" to "local"))))
        assertFalse(AllowedEvents.validate(searchEvent.copy(metadata = mapOf("search_mode" to "x".repeat(65)))))
    }

    @Test
    fun `event validation accepts only an empty metadata map`() {
        val validEvent = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174005",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = emptyMap(),
        )

        assertTrue(AllowedEvents.validate(validEvent))
    }

    @Test
    fun `no media metadata in allowed events`() {
        // Verify no event allows media-related metadata
        val event = testTelemetryEvent(metadata = mapOf("track_title" to "private"))
        assertFalse(AllowedEvents.validate(event))
    }

    @Test
    fun `no search queries in allowed events`() {
        val event = testTelemetryEvent(eventName = "search_performed", metadata = mapOf("search_query" to "private"))
        assertFalse(AllowedEvents.validate(event))
    }

    @Test
    fun `no lyrics content in allowed events`() {
        val event = testTelemetryEvent(eventName = "lyrics_opened", metadata = mapOf("lyrics_text" to "private"))
        assertFalse(AllowedEvents.validate(event))
    }

    @Test
    fun `no playlist names in allowed events`() {
        val event = testTelemetryEvent(eventName = "playlist_created", metadata = mapOf("playlist_name" to "private"))
        assertFalse(AllowedEvents.validate(event))
    }

    @Test
    fun `no playback history in allowed events`() {
        val event = testTelemetryEvent(eventName = "player_screen_opened", metadata = mapOf("volume_level" to "0.5"))
        assertFalse(AllowedEvents.validate(event))
    }

    @Test
    fun `no device hardware identifiers in allowed events`() {
        val event = testTelemetryEvent(metadata = mapOf("device_id" to "private"))
        assertFalse(AllowedEvents.validate(event))
    }

    @Test
    fun `no raw exception messages in allowed events`() {
        val event = testTelemetryEvent(metadata = mapOf("stack_trace" to "private"))
        assertFalse(AllowedEvents.validate(event))
    }
}
