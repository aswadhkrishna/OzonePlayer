/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.innertube.pages

import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_ARTIST
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_LIBRARY_ARTIST
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_USER_CHANNEL
import moe.rukamori.archivetune.innertube.models.MusicResponsiveListItemRenderer.FlexColumn
import moe.rukamori.archivetune.innertube.models.Run
import moe.rukamori.archivetune.innertube.models.oddElements
import moe.rukamori.archivetune.innertube.models.splitBySeparator

object PageHelper {
    private val ARTIST_PAGE_TYPES =
        setOf(
            MUSIC_PAGE_TYPE_ARTIST,
            MUSIC_PAGE_TYPE_LIBRARY_ARTIST,
            MUSIC_PAGE_TYPE_USER_CHANNEL,
        )

    private val DURATION_REGEX = Regex("""^\d{1,2}(:\d{2}){1,2}$""")
    private val YEAR_REGEX = Regex("""^(19|20)\d{2}$""")
    private val CARRIES_A_YEAR_REGEX = Regex("""(^|\D)(19|20)\d{2}(\D|$)""")
    private const val NUMBER_PATTERN = """\p{Nd}(?:[\p{Nd}.,'’ ]*\p{Nd})?"""
    private val NUMBER_FIRST_REGEX = Regex("""^$NUMBER_PATTERN(?: \S|[\p{L}.]{1,6} \S|[\p{L}&&[^\p{sc=Latin}]])""")
    private val NUMBER_AFTER_REGEX =
        Regex("""^[^\p{Nd}]*\p{L}[^\p{Nd}]*?(?:[:：] ?$NUMBER_PATTERN| $NUMBER_PATTERN ?\p{L}|[\p{L}\p{M}&&[^\p{sc=Latin}]]$NUMBER_PATTERN\p{L})""")
    private val NUMBER_LAST_REGEX = Regex("""(?:^| )\p{Ll}+ $NUMBER_PATTERN$""")
    private val BULLET = Run(" • ", null)

    private val Run.isArtistLink: Boolean
        get() {
            val pageType =
                navigationEndpoint
                    ?.browseEndpoint
                    ?.browseEndpointContextSupportedConfigs
                    ?.browseEndpointContextMusicConfig
                    ?.pageType
                    ?: return false
            return pageType in ARTIST_PAGE_TYPES
        }

    fun extractRuns(
        columns: List<FlexColumn>,
        typeLike: String,
    ): List<Run> {
        val filteredRuns = mutableListOf<Run>()
        for (column in columns) {
            val runs =
                column.musicResponsiveListItemFlexColumnRenderer.text?.runs
                    ?: continue

            for (run in runs) {
                val typeStr =
                    run.navigationEndpoint
                        ?.watchEndpoint
                        ?.watchEndpointMusicSupportedConfigs
                        ?.watchEndpointMusicConfig
                        ?.musicVideoType
                        ?: run.navigationEndpoint
                            ?.browseEndpoint
                            ?.browseEndpointContextSupportedConfigs
                            ?.browseEndpointContextMusicConfig
                            ?.pageType
                        ?: continue

                if (typeLike in typeStr) {
                    filteredRuns.add(run)
                }
            }
        }
        return filteredRuns
    }

    private fun statesAFact(run: Run): Boolean {
        val text = run.text.trim()
        if (text.isEmpty()) return true
        if (DURATION_REGEX.matches(text) || YEAR_REGEX.matches(text)) return true
        if (text.first().isDigit()) return true
        return CARRIES_A_YEAR_REGEX.containsMatchIn(text) && text.any { it.isLetter() }
    }

    private fun isFact(group: List<Run>): Boolean {
        if (group.isEmpty()) return true
        if (group.all { it.navigationEndpoint != null } && group.none { it.isArtistLink }) return true
        val lone = group.singleOrNull() ?: return false
        return lone.navigationEndpoint == null && statesAFact(lone)
    }

    private fun credited(group: List<Run>): List<Run> {
        val everyOther = group.oddElements()
        val links = group.filter { it.isArtistLink }
        return if (links.any { it !in everyOther }) links else everyOther
    }

    fun readsAsCount(text: String): Boolean {
        val plain =
            buildString {
                for (c in text) {
                    if (Character.getType(c) == Character.FORMAT.toInt()) continue
                    append(if (c.isWhitespace()) ' ' else c)
                }
            }.trim()
        return NUMBER_FIRST_REGEX.containsMatchIn(plain) ||
            NUMBER_AFTER_REGEX.containsMatchIn(plain) ||
            NUMBER_LAST_REGEX.containsMatchIn(plain)
    }

    fun isCount(part: List<Run>): Boolean =
        part.singleOrNull()?.let { it.navigationEndpoint == null && readsAsCount(it.text) } == true

    fun credit(runs: List<Run>?): List<Run>? {
        if (runs == null) return null
        val parts = runs.splitBySeparator()
        if (parts.none { isCount(it) }) return runs.oddElements()
        return parts
            .filterNot { isCount(it) }
            .flatMapIndexed { i, part -> if (i == 0) part else listOf(BULLET) + part }
            .oddElements()
    }

    fun artistsIn(runs: List<Run>?): List<Artist>? =
        credit(runs)?.map {
            Artist(
                name = it.text,
                id = it.navigationEndpoint?.browseEndpoint?.browseId,
            )
        }

    fun artistRuns(byline: List<Run>?): List<Run> {
        if (byline.isNullOrEmpty()) return emptyList()
        val groups = byline.splitBySeparator().filter { it.isNotEmpty() }
        if (groups.isEmpty()) return emptyList()

        groups.firstOrNull { group -> group.any { it.isArtistLink } }?.let { return credited(it) }

        val firstFact = groups.indexOfFirst { isFact(it) }
        val kept = if (firstFact == -1) groups else groups.subList(0, firstFact)
        val creditGroup = kept.lastOrNull() ?: return emptyList()

        val trimmed = groups.drop(kept.size)
        if (kept.size == 1 &&
            trimmed.isNotEmpty() &&
            trimmed.all { group -> group.all { it.navigationEndpoint == null } } &&
            creditGroup.size == 1 &&
            creditGroup[0].navigationEndpoint == null
        ) {
            return emptyList()
        }

        return creditGroup.oddElements()
    }

    fun artists(byline: List<Run>?): List<Artist> =
        artistRuns(byline).map {
            Artist(
                name = it.text,
                id = it.navigationEndpoint?.browseEndpoint?.browseId,
            )
        }

    /**
     * Extracts song artists strictly from flexColumns[1] so play counts / dates in later columns
     * never get misread as artist names (e.g. "431K plays").
     */
    fun songArtists(columns: List<FlexColumn>): List<Artist> {
        val fromByline =
            artists(
                columns
                    .getOrNull(1)
                    ?.musicResponsiveListItemFlexColumnRenderer
                    ?.text
                    ?.runs,
            )
        if (fromByline.isNotEmpty()) return fromByline
        return extractRuns(columns, MUSIC_PAGE_TYPE_ARTIST).map {
            Artist(
                name = it.text,
                id = it.navigationEndpoint?.browseEndpoint?.browseId,
            )
        }
    }
}
