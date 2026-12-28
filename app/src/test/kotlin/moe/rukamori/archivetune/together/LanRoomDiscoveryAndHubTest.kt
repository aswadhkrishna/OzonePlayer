/*
 * Ozone Player (2026)
 * JVM Unit Tests for LAN Room Discovery codec/merge/expiry and Together Hub helpers.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanRoomDiscoveryAndHubTest {
    @Test
    fun beaconCodec_roundTripsValidBeacon() {
        val original =
            LanRoomBeacon(
                sid = "12345678-1234-1234-1234-1234567890ab",
                key = "abcdefab-1234-5678-90ab-abcdefabcdef",
                room = "123456",
                host = "Aswadh",
                port = 42117,
                track = "Malare",
                count = 3,
                appr = true,
            )
        val encoded = LanRoomDiscoveryCodec.encodeBeacon(original)
        val decoded = LanRoomDiscoveryCodec.decodeBeacon(encoded)

        assertNotNull(decoded)
        assertEquals(original.sid, decoded?.sid)
        assertEquals(original.key, decoded?.key)
        assertEquals("123456", decoded?.room)
        assertEquals("Aswadh", decoded?.host)
        assertEquals(42117, decoded?.port)
        assertEquals("Malare", decoded?.track)
        assertEquals(3, decoded?.count)
        assertEquals(true, decoded?.appr)
    }

    @Test
    fun beaconCodec_rejectsMalformedMissingOrInvalidPort() {
        assertNull(LanRoomDiscoveryCodec.decodeBeacon(""))
        assertNull(LanRoomDiscoveryCodec.decodeBeacon("OZONE_DISCOVER"))
        assertNull(LanRoomDiscoveryCodec.decodeBeacon("{not-json"))
        assertNull(LanRoomDiscoveryCodec.decodeBeacon("""{"sid":"","key":"k","port":42117}"""))
        assertNull(LanRoomDiscoveryCodec.decodeBeacon("""{"sid":"s","key":"","port":42117}"""))
        assertNull(LanRoomDiscoveryCodec.decodeBeacon("""{"sid":"s","key":"k","port":0}"""))
        assertNull(LanRoomDiscoveryCodec.decodeBeacon("""{"sid":"s","key":"k","port":70000}"""))
    }

    @Test
    fun beaconCodec_truncatesLongTrackAndHostNames() {
        val longHost = "A".repeat(60)
        val longTrack = "Very Long Song Title That Exceeds Forty Characters Easily"
        val sanitizedHost = LanRoomDiscoveryCodec.sanitizeHostName(longHost)
        val truncatedTrack = LanRoomDiscoveryCodec.truncateTrackTitle(longTrack)

        assertTrue(sanitizedHost.length <= LanRoomDiscoveryCodec.MAX_HOST_NAME_CHARS)
        assertTrue(truncatedTrack.length <= LanRoomDiscoveryCodec.MAX_TRACK_TITLE_CHARS)
        assertEquals("Listener", LanRoomDiscoveryCodec.sanitizeHostName("   "))
        assertEquals("", LanRoomDiscoveryCodec.truncateTrackTitle("   "))
    }

    @Test
    fun mergeRoom_deduplicatesByIpPortFiltersSelfAndExpiresStale() {
        val selfIps = setOf("192.168.1.10")
        val now = 10_000L

        val ownRoom =
            DiscoveredLanRoom(
                sessionId = "sid-self",
                sessionKey = "key-self",
                roomCode = "SELF01",
                hostName = "Me",
                hostAddress = "192.168.1.10",
                port = 42117,
                currentTrackTitle = "Track",
                listenerCount = 1,
                requireApproval = true,
                lastSeenMs = now,
                source = LanDiscoverySource.UDP,
            )
        assertTrue(LanRoomDiscoveryCodec.mergeRoom(emptyList(), ownRoom, now, selfIps).isEmpty())

        val first =
            ownRoom.copy(
                sessionId = "sid-1",
                hostName = "Maya",
                hostAddress = "192.168.1.22",
                currentTrackTitle = "",
                source = LanDiscoverySource.NSD,
                lastSeenMs = now,
            )
        val afterFirst = LanRoomDiscoveryCodec.mergeRoom(emptyList(), first, now, selfIps)
        assertEquals(1, afterFirst.size)
        assertEquals(LanDiscoverySource.NSD, afterFirst[0].source)

        // Same IP:port arriving via UDP updates track & upgrades source to BOTH
        val second =
            first.copy(
                currentTrackTitle = "Malare",
                listenerCount = 2,
                source = LanDiscoverySource.UDP,
                lastSeenMs = now + 1_000L,
            )
        val afterSecond = LanRoomDiscoveryCodec.mergeRoom(afterFirst, second, now + 1_000L, selfIps)
        assertEquals(1, afterSecond.size)
        assertEquals("Malare", afterSecond[0].currentTrackTitle)
        assertEquals(2, afterSecond[0].listenerCount)
        assertEquals(LanDiscoverySource.BOTH, afterSecond[0].source)

        // After > 6s of silence, entry expires
        val afterExpiry = LanRoomDiscoveryCodec.pruneStale(afterSecond, now + 8_000L)
        assertTrue(afterExpiry.isEmpty())
    }

    @Test
    fun parseJoinInput_autoDetectsEmptyLanLinkHostPortAndOnlineCode() {
        val empty = TogetherHubHelpers.parseJoinInput("   ")
        assertEquals(JoinInputKind.EMPTY, empty.kind)
        assertFalse(empty.isReadyToJoin)
        assertNull(empty.mode)

        val deepLink = "archivetune://together?host=192.168.1.22&port=42117&sid=s1&key=k1"
        val lan = TogetherHubHelpers.parseJoinInput(deepLink)
        assertEquals(JoinInputKind.LAN_LINK, lan.kind)
        assertEquals(MusicTogetherConnectionMode.LAN, lan.mode)
        assertTrue(lan.isReadyToJoin)

        val ws = TogetherHubHelpers.parseJoinInput("ws://192.168.1.22:42117/together?sid=s1&key=k1")
        assertEquals(JoinInputKind.LAN_LINK, ws.kind)
        assertEquals(MusicTogetherConnectionMode.LAN, ws.mode)
        assertTrue(ws.isReadyToJoin)

        val compact = TogetherHubHelpers.parseJoinInput("192.168.1.22|42117|s1|k1")
        assertEquals(JoinInputKind.LAN_LINK, compact.kind)
        assertEquals(MusicTogetherConnectionMode.LAN, compact.mode)
        assertTrue(compact.isReadyToJoin)

        val bareHostPort = TogetherHubHelpers.parseJoinInput("192.168.1.22:42117")
        assertEquals(JoinInputKind.LAN_HOST_PORT, bareHostPort.kind)
        assertEquals(MusicTogetherConnectionMode.LAN, bareHostPort.mode)
        assertFalse(bareHostPort.isReadyToJoin)

        val onlineCode = TogetherHubHelpers.parseJoinInput("  AB12CD  ")
        assertEquals(JoinInputKind.ONLINE_CODE, onlineCode.kind)
        assertEquals(MusicTogetherConnectionMode.ONLINE, onlineCode.mode)
        assertEquals("AB12CD", onlineCode.normalized)
        assertTrue(onlineCode.isReadyToJoin)
    }

    @Test
    fun sanitizeDisplayName_fallsBackToListenerWhenBlank() {
        assertEquals("Listener", TogetherHubHelpers.sanitizeDisplayName(null))
        assertEquals("Listener", TogetherHubHelpers.sanitizeDisplayName(""))
        assertEquals("Listener", TogetherHubHelpers.sanitizeDisplayName("   \t  "))
        assertEquals("Aswadh K", TogetherHubHelpers.sanitizeDisplayName("  Aswadh   K  "))
    }

    @Test
    fun formatRepeatLabel_neverReturnsRawIntegerStrings() {
        assertEquals("Repeat off", TogetherHubHelpers.formatRepeatLabel(0))
        assertEquals("Repeat one", TogetherHubHelpers.formatRepeatLabel(1))
        assertEquals("Repeat all", TogetherHubHelpers.formatRepeatLabel(2))
        assertEquals("Repeat off", TogetherHubHelpers.formatRepeatLabel(99))
        assertFalse(TogetherHubHelpers.formatRepeatLabel(0).contains("0"))
    }

    @Test
    fun shortInviteCode_extractsCompactCodeForLanAndPreservesOnlineCode() {
        assertEquals("AB12CD", TogetherHubHelpers.shortInviteCode(" AB12CD ", isOnline = true))
        val link = "archivetune://together?host=192.168.1.5&port=42117&sid=9f8e7d6c-1111-2222-3333-444455556666&key=abc"
        assertEquals("9F8E7D", TogetherHubHelpers.shortInviteCode(link, isOnline = false))
    }
}
