package moe.rukamori.archivetune.telemetry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
    fn `event validation rejects disallowed metadata keys`() {
        val eventWithDisallowedMetadata = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174002",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = mapOf(
                "source_category" to "local",
                "playlist_name" to "My Playlist", // Not allowed
                "track_title" to "Song Title", // Not allowed
            ),
        )

        assertFalse(AllowedEvents.validate(eventWithDisallowedMetadata))
    }

    @Test
    fn `event validation rejects metadata values too long`() {
        val eventWithLongValue = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174003",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = mapOf(
                "source_category" to "a".repeat(65), // Too long (>64)
            ),
        )

        assertFalse(AllowedEvents.validate(eventWithLongValue))
    }

    @Test
    fn `event validation rejects empty metadata values`() {
        val eventWithEmptyValue = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174004",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = mapOf(
                "source_category" to "",
            ),
        )

        assertFalse(AllowedEvents.validate(eventWithEmptyValue))
    }

    @Test
    fn `event validation accepts allowed metadata`() {
        val validEvent = TelemetryEvent(
            id = "123e4567-e89b-12d3-a456-426614174005",
            eventName = "lyrics_opened",
            eventVersion = 1,
            appVersion = "1.3.0",
            appVersionCode = 1030000,
            metadata = mapOf("source_category" to "local"),
        )

        assertTrue(AllowedEvents.validate(validEvent))
    }

    @Test
    fn `no media metadata in allowed events`() {
        // Verify no event allows media-related metadata
        val allAllowedKeys = AllowedEvents.metadataKeys.values.flatten().toSet()
        
        assertFalse("track_id" in allAllowedKeys)
        assertFalse("track_title" in allAllowedKeys)
        assertFalse("artist_name" in allAllowedKeys)
        assertFalse("album_name" in allAllowedKeys)
        assertFalse("duration_ms" in allAllowedKeys)
        assertFalse("media_url" in allAllowedKeys)
        assertFalse("file_path" in allAllowedKeys)
        assertFalse("mime_type" in allAllowedKeys)
        assertFalse("bitrate" in allAllowedKeys)
        assertFalse("sample_rate" in allAllowedKeys)
    }

    @Test
    fn `no search queries in allowed events`() {
        val allAllowedKeys = AllowedEvents.metadataKeys.values.flatten().toSet()
        
        assertFalse("search_query" in allAllowedKeys)
        assertFalse("query_text" in allAllowedKeys)
        assertFalse("search_terms" in allAllowedKeys)
    }

    @Test
    fn `no lyrics content in allowed events`() {
        val allAllowedKeys = AllowedEvents.metadataKeys.values.flatten().toSet()
        
        assertFalse("lyrics_text" in allAllowedKeys)
        assertFalse("lyrics_language" in allAllowedKeys)
        assertFalse("lyrics_source" in allAllowedKeys)
    }

    @Test
    fn `no playlist names in allowed events`() {
        val allAllowedKeys = AllowedEvents.metadataKeys.values.flatten().toSet()
        
        assertFalse("playlist_name" in allAllowedKeys)
        assertFalse("playlist_id" in allAllowedKeys)
        assertFalse("track_count" in allAllowedKeys)
    }

    @Test
    fn `no playback history in allowed events`() {
        val allAllowedKeys = AllowedEvents.metadataKeys.values.flatten().toSet()
        
        assertFalse("playback_position" in allAllowedKeys)
        assertFalse("playback_duration" in allAllowedKeys)
        assertFalse("repeat_mode" in allAllowedKeys)
        assertFalse("shuffle_enabled" in allAllowedKeys)
        assertFalse("volume_level" in allAllowedKeys)
    }

    @Test
    fn `no device hardware identifiers in allowed events`() {
        val allAllowedKeys = AllowedEvents.metadataKeys.values.flatten().toSet()
        
        assertFalse("device_id" in allAllowedKeys)
        assertFalse("android_id" in allAllowedKeys)
        assertFalse("serial_number" in allAllowedKeys)
        assertFalse("mac_address" in allAllowedKeys)
        assertFalse("imei" in allAllowedKeys)
        assertFalse("hardware_id" in allAllowedKeys)
        assertFalse("fingerprint" in allAllowedKeys)
    }

    @Test
    fn `no raw exception messages in allowed events`() {
        val allAllowedKeys = AllowedEvents.metadataKeys.values.flatten().toSet()
        
        assertFalse("stack_trace" in allAllowedKeys)
        assertFalse("exception_message" in allAllowedKeys)
        assertFalse("error_details" in allAllowedKeys)
        assertFalse("logcat" in allAllowedKeys)
    }
}
