/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import java.util.Locale

/**
 * Pure Kotlin search descriptor for a Settings entry so search filtering
 * and keyword matching stay fast, deterministic, and unit-testable.
 */
data class SearchableSettingsEntry(
    val key: String,
    val groupTitle: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String> = emptyList(),
)

/**
 * Concise status pill model retained for compatibility with diagnostics tests.
 */
data class EngineStatusPillInfo(
    val label: String,
    val isActive: Boolean,
    val isBypassed: Boolean,
    val isFallback: Boolean,
)

/**
 * User-selectable layout mode for the Settings hub.
 */
enum class SettingsLayoutMode(val storageKey: String) {
    LIST("list"),
    GRID("grid"),
    ;

    companion object {
        fun fromStorageKey(raw: String?): SettingsLayoutMode =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: LIST
    }
}

/**
 * Corner radii (in dp) for Material 3 Expressive segmented card stacks.
 */
data class SegmentedCornerRadii(
    val topStartDp: Int,
    val topEndDp: Int,
    val bottomEndDp: Int,
    val bottomStartDp: Int,
)

/**
 * Computes Material 3 Expressive segmented corner geometry:
 * single item = 24dp all corners, first = 24dp top / 6dp bottom,
 * middle = 6dp all corners, last = 6dp top / 24dp bottom.
 */
fun segmentedCornerRadiiFor(
    index: Int,
    count: Int,
    largeDp: Int = 24,
    smallDp: Int = 6,
): SegmentedCornerRadii =
    when {
        count <= 1 -> SegmentedCornerRadii(largeDp, largeDp, largeDp, largeDp)
        index == 0 -> SegmentedCornerRadii(largeDp, largeDp, smallDp, smallDp)
        index >= count - 1 -> SegmentedCornerRadii(smallDp, smallDp, largeDp, largeDp)
        else -> SegmentedCornerRadii(smallDp, smallDp, smallDp, smallDp)
    }

/**
 * Removes the duplicate Account row while browsing (since Account lives in the
 * top Hero card), while keeping it searchable whenever the user enters a query.
 */
fun <G, I> filterSettingsForDisplay(
    groups: List<G>,
    query: String,
    hiddenWhenBrowsingKeys: Set<String> = setOf("account"),
    groupItems: (G) -> List<I>,
    withItems: (G, List<I>) -> G,
    itemKey: (I) -> String,
    entryOf: (G, I) -> SearchableSettingsEntry,
): List<G> {
    val trimmed = query.trim()
    if (trimmed.isNotEmpty()) {
        return filterSettingsEntries(
            groups = groups,
            query = trimmed,
            groupItems = groupItems,
            withItems = withItems,
            entryOf = entryOf,
        )
    }

    return groups.mapNotNull { group ->
        val visibleItems = groupItems(group).filterNot { item -> itemKey(item) in hiddenWhenBrowsingKeys }
        if (visibleItems.isEmpty()) null else withItems(group, visibleItems)
    }
}

/**
 * Filters Settings groups by case-insensitive multi-token matching against
 * title, subtitle, group title, and alias keywords. Empty groups are omitted.
 */
fun <G, I> filterSettingsEntries(
    groups: List<G>,
    query: String,
    groupItems: (G) -> List<I>,
    withItems: (G, List<I>) -> G,
    entryOf: (G, I) -> SearchableSettingsEntry,
): List<G> {
    val trimmed = query.trim().lowercase(Locale.ROOT)
    if (trimmed.isEmpty()) return groups

    val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return groups

    return groups.mapNotNull { group ->
        val matchingItems =
            groupItems(group).filter { item ->
                val entry = entryOf(group, item)
                val haystack =
                    buildString {
                        append(entry.title.lowercase(Locale.ROOT))
                        append(' ')
                        append(entry.subtitle.lowercase(Locale.ROOT))
                        append(' ')
                        append(entry.groupTitle.lowercase(Locale.ROOT))
                        for (keyword in entry.keywords) {
                            append(' ')
                            append(keyword.lowercase(Locale.ROOT))
                        }
                    }
                tokens.all { token -> haystack.contains(token) }
            }
        if (matchingItems.isEmpty()) null else withItems(group, matchingItems)
    }
}

/**
 * Alias keywords attached to every Settings row so searches like "eq", "bass",
 * "theme", "proxy", "lrc", or "cache" surface the right destination immediately.
 */
fun defaultSettingsKeywords(key: String): List<String> =
    when (key) {
        "account" -> listOf("login", "sign in", "sync", "profile", "youtube", "google", "discord", "lastfm", "listenbrainz", "spotify")
        "ai_integration" -> listOf("ai", "gemini", "openai", "translate", "smart", "mix", "automate", "prompt", "api")
        "appearance" -> listOf("theme", "dark", "oled", "color", "palette", "font", "icon", "layout", "visual", "style", "blur", "glass", "kemo")
        "lyrics" -> listOf("lrc", "sync", "translation", "romanize", "provider", "karaoke", "preload", "subtitles", "text")
        "lock_screen_lyrics" -> listOf("lockscreen", "lock screen", "lyrics", "clock", "notification", "type garden", "garden", "book highlight", "book")
        "stats" -> listOf("listening", "history", "top", "wrapped", "analytics", "charts", "artists", "songs", "plays")
        "player" -> listOf("eq", "equalizer", "bass", "dsp", "rust", "audio", "sound", "quality", "crossfade", "spatial", "3d", "volume", "boost", "bit", "codec", "playback", "skip silence")
        "content" -> listOf("language", "country", "region", "recommendation", "home", "feed", "explicit")
        "personalization" -> listOf("taste", "mood", "genre", "era", "artist", "for you", "discover", "signals", "onboarding")
        "storage" -> listOf("cache", "download", "offline", "space", "clear", "clean", "files", "folder", "saf", "disk")
        "backup_restore" -> listOf("export", "import", "recover", "database", "backup", "restore", "migrate", "json")
        "internet" -> listOf("proxy", "dns", "vpn", "network", "wifi", "cellular", "potoken", "connection", "stream", "doh")
        "external_sources" -> listOf("subsonic", "opensubsonic", "navidrome", "server", "self-hosted", "jellyfin", "remote")
        "behavior" -> listOf("privacy", "history", "default", "gesture", "swipe", "incognito", "pause")
        "default_links" -> listOf("url", "intent", "open by default", "browser", "youtube", "links", "app links")
        "updates" -> listOf("version", "release", "changelog", "channel", "download", "new", "ota", "beta", "nightly")
        "share_with_friends" -> listOf("share", "invite", "send", "friends", "link")
        "report_issue" -> listOf("bug", "feedback", "crash", "github", "support", "help", "issue")
        "whats_new" -> listOf("new", "release", "highlights", "features", "changelog", "notes")
        "feature_guide" -> listOf("guide", "tour", "tutorial", "help", "walkthrough", "tips", "hints", "dual play", "lyrics", "language")
        "about" -> listOf("credits", "license", "source", "gpl", "author", "contributors", "info", "version", "debug")
        else -> emptyList()
    }

/**
 * Formats raw Rust DSP status data into a compact status pill readout.
 */
fun formatEngineStatusPill(
    statusName: String,
    processedBuffers: Long,
    sampleRateHz: Int,
): EngineStatusPillInfo {
    val normalized = statusName.uppercase(Locale.ROOT)
    val isActive = normalized == "ACTIVE"
    val isBypassed = normalized == "BYPASSED"
    val isFallback = normalized == "FALLBACK"

    val label =
        when {
            isActive && sampleRateHz > 0 -> {
                val khz =
                    if (sampleRateHz % 1000 == 0) {
                        "${sampleRateHz / 1000}k"
                    } else {
                        String.format(Locale.US, "%.1fk", sampleRateHz / 1000f)
                    }
                "DSP $khz"
            }
            isActive -> "DSP ON"
            isBypassed -> "BYPASS"
            isFallback -> "FALLBACK"
            processedBuffers > 0L -> "$processedBuffers buf"
            else -> "IDLE"
        }

    return EngineStatusPillInfo(
        label = label,
        isActive = isActive,
        isBypassed = isBypassed,
        isFallback = isFallback,
    )
}
