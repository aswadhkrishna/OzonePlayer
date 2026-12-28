/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchHelperTest {

    private data class FakeItem(
        val key: String,
        val title: String,
        val subtitle: String,
        val keywords: List<String> = defaultSettingsKeywords(key),
    )

    private data class FakeGroup(
        val title: String,
        val items: List<FakeItem>,
    )

    private val sampleGroups =
        listOf(
            FakeGroup(
                title = "Interface & Appearance",
                items =
                    listOf(
                        FakeItem("appearance", "Appearance", "Themes, layout & visual style"),
                        FakeItem("lyrics", "Lyrics", "Providers, sync & translation"),
                        FakeItem("lock_screen_lyrics", "Lock Screen Lyrics", "Type Garden & Book Highlight"),
                    ),
            ),
            FakeGroup(
                title = "Player & Content",
                items =
                    listOf(
                        FakeItem("player", "Player and audio", "Equalizer, quality, crossfade & DSP"),
                        FakeItem("storage", "Storage", "Cache, downloads & offline files"),
                    ),
            ),
            FakeGroup(
                title = "Network & Services",
                items =
                    listOf(
                        FakeItem("internet", "Internet", "Proxy, DNS & network playback"),
                        FakeItem("external_sources", "External Music Sources", "Subsonic & OpenSubsonic servers"),
                    ),
            ),
        )

    private fun runFilter(query: String): List<FakeGroup> =
        filterSettingsEntries(
            groups = sampleGroups,
            query = query,
            groupItems = { it.items },
            withItems = { group, items -> group.copy(items = items) },
            entryOf = { group, item ->
                SearchableSettingsEntry(
                    key = item.key,
                    groupTitle = group.title,
                    title = item.title,
                    subtitle = item.subtitle,
                    keywords = item.keywords,
                )
            },
        )

    @Test
    fun blankQuery_returnsAllGroupsUnchanged() {
        assertEquals(sampleGroups, runFilter(""))
        assertEquals(sampleGroups, runFilter("   "))
    }

    @Test
    fun keywordAliases_matchExpectedDestinations() {
        assertEquals(listOf("player"), runFilter("eq").flatMap { it.items }.map { it.key })
        assertEquals(listOf("player"), runFilter("bass").flatMap { it.items }.map { it.key })
        assertEquals(listOf("appearance"), runFilter("theme").flatMap { it.items }.map { it.key })
        assertEquals(listOf("internet"), runFilter("proxy").flatMap { it.items }.map { it.key })
        assertEquals(listOf("lyrics"), runFilter("lrc").flatMap { it.items }.map { it.key })
        assertEquals(listOf("storage"), runFilter("cache").flatMap { it.items }.map { it.key })
        assertEquals(listOf("external_sources"), runFilter("navidrome").flatMap { it.items }.map { it.key })
    }

    @Test
    fun multiTokenQuery_matchesAcrossTitleSubtitleAndKeywords() {
        val result = runFilter("  BOOK   lyrics ")
        assertEquals(1, result.size)
        assertEquals(listOf("lock_screen_lyrics"), result.first().items.map { it.key })
    }

    @Test
    fun unmatchedQuery_returnsEmptyList() {
        assertTrue(runFilter("quantumteleport").isEmpty())
    }

    @Test
    fun formatEngineStatusPill_formatsCompactStatuses() {
        val idle = formatEngineStatusPill("IDLE", processedBuffers = 0L, sampleRateHz = 0)
        assertEquals("IDLE", idle.label)
        assertFalse(idle.isActive)

        val idleWithBuffers = formatEngineStatusPill("IDLE", processedBuffers = 42L, sampleRateHz = 0)
        assertEquals("42 buf", idleWithBuffers.label)

        val active48k = formatEngineStatusPill("ACTIVE", processedBuffers = 128L, sampleRateHz = 48_000)
        assertEquals("DSP 48k", active48k.label)
        assertTrue(active48k.isActive)

        val active44k1 = formatEngineStatusPill("ACTIVE", processedBuffers = 128L, sampleRateHz = 44_100)
        assertEquals("DSP 44.1k", active44k1.label)

        val bypassed = formatEngineStatusPill("BYPASSED", processedBuffers = 10L, sampleRateHz = 48_000)
        assertEquals("BYPASS", bypassed.label)
        assertTrue(bypassed.isBypassed)

        val fallback = formatEngineStatusPill("FALLBACK", processedBuffers = 0L, sampleRateHz = 0)
        assertEquals("FALLBACK", fallback.label)
        assertTrue(fallback.isFallback)
    }
}
